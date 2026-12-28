package openmsme.prc.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import openmsme.prc.domain.Attempt;
import openmsme.prc.domain.Bank;
import openmsme.prc.domain.Calibration;
import openmsme.prc.domain.Candidate;
import openmsme.prc.domain.Finding;
import openmsme.prc.domain.Item;
import openmsme.prc.domain.Register;
import openmsme.prc.domain.RuleProfile;
import openmsme.prc.domain.RuleProfiles;
import openmsme.prc.domain.Scorer;
import openmsme.prc.domain.Sitting;
import openmsme.prc.domain.Subject;
import openmsme.prc.domain.Verdict;

/**
 * The local web interface and its JSON API, on the JDK's built-in HTTP server.
 * Same-origin only: the interface is served from the jar's resources and talks
 * to /api on the same loopback address. No outbound request of any kind, and no
 * candidate name is ever written to a log line or an export filename.
 */
final class Server {

    private static final int MAX_BODY = 1 << 20;

    private final Store<RuleProfiles> rules;
    private final Store<Register> data;
    private final Path bankPath;
    private final Clock clock;
    private final HttpServer http;
    private volatile Bank bank;
    /** The rule profiles this version ships, to name a saved profile that lacks a rule they now carry. */
    private final RuleProfiles shipped = loadShipped();

    Server(Store<RuleProfiles> rules, Store<Register> data, Path bankPath, Clock clock, InetSocketAddress addr)
            throws IOException {
        this.rules = rules;
        this.data = data;
        this.bankPath = bankPath;
        this.clock = clock;
        this.bank = loadBank(bankPath);
        this.http = HttpServer.create(addr, 0);
        http.createContext("/api/", this::api);
        http.createContext("/", this::asset);
    }

    void start() {
        http.start();
    }

    void stop() {
        http.stop(0);
    }

    InetSocketAddress address() {
        return http.getAddress();
    }

    Bank bank() {
        return bank;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private Instant now() {
        return clock.instant();
    }

    /** Reads the question bank, or returns an empty one that says where it looked. */
    static Bank loadBank(Path path) {
        if (path == null) {
            return Bank.empty("");
        }
        Path abs = path.toAbsolutePath().normalize();
        if (!Files.exists(abs)) {
            return new Bank(List.of(), List.of("No question bank file at " + abs
                    + ". Nothing is loaded: deliver no papers until you import the review centre's own bank,"
                    + " or enter subject ratings by hand."), abs.toString());
        }
        try {
            return Codec.bank(Json.parseObject(Files.readString(abs, StandardCharsets.UTF_8)), abs.toString());
        } catch (IOException | IllegalArgumentException e) {
            return new Bank(List.of(), List.of("The question bank at " + abs + " could not be read: "
                    + e.getMessage() + ". No items are loaded."), abs.toString());
        }
    }

    // ---------- static files ----------

    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8", "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8", "svg", "image/svg+xml");

    private void asset(HttpExchange ex) throws IOException {
        try (ex) {
            if (!"GET".equals(ex.getRequestMethod()) && !"HEAD".equals(ex.getRequestMethod())) {
                send(ex, 405, "text/plain; charset=utf-8", "method not allowed");
                return;
            }
            String p = ex.getRequestURI().getPath();
            if (p.equals("/")) {
                p = "/index.html";
            }
            if (p.contains("..") || p.contains("\\") || !p.matches("/[A-Za-z0-9_./-]+")) {
                send(ex, 404, "text/plain; charset=utf-8", "not found");
                return;
            }
            String ext = p.substring(p.lastIndexOf('.') + 1);
            String type = TYPES.get(ext);
            try (InputStream in = Server.class.getResourceAsStream("/web" + p)) {
                if (in == null || type == null) {
                    send(ex, 404, "text/plain; charset=utf-8", "not found");
                    return;
                }
                send(ex, 200, type, in.readAllBytes());
            }
        }
    }

    // ---------- API ----------

    private void api(HttpExchange ex) throws IOException {
        try (ex) {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            Map<String, String> q = query(ex.getRequestURI().getRawQuery());
            try {
                if (!"GET".equals(method) && !sameOrigin(ex)) {
                    sendError(ex, 403, "cross-origin request refused");
                    return;
                }
                route(ex, method, path, q);
            } catch (IllegalArgumentException e) {
                sendError(ex, 400, e.getMessage());
            } catch (IllegalStateException e) {
                sendError(ex, 409, e.getMessage());
            }
        }
    }

    private void route(HttpExchange ex, String method, String path, Map<String, String> q) throws IOException {
        switch (method + " " + path) {
            case "GET /api/state" -> sendJson(ex, 200, state());
            case "POST /api/profile" -> {
                Map<String, Object> b = body(ex);
                rules.update(ps -> {
                    RuleProfile p = Codec.profile(b);
                    if (ps.get(p.id()) != null) {
                        throw new IllegalStateException("a rule profile \"" + p.id() + "\" already exists");
                    }
                    ps.put(p);
                });
                sendJson(ex, 200, state());
            }
            case "PUT /api/profile" -> {
                Map<String, Object> b = body(ex);
                String id = need(q, "id");
                rules.update(ps -> {
                    if (ps.get(id) == null) {
                        throw new IllegalArgumentException("no rule profile \"" + id + "\"");
                    }
                    RuleProfile p = Codec.profile(b);
                    if (!p.id().equals(id.trim().toLowerCase())) {
                        throw new IllegalArgumentException("a rule profile's id cannot be changed");
                    }
                    ps.put(keepConfirmation(ps.get(id), p));
                });
                sendJson(ex, 200, state());
            }
            case "DELETE /api/profile" -> {
                String id = need(q, "id");
                rules.update(ps -> ps.remove(id));
                sendJson(ex, 200, state());
            }
            case "POST /api/profile/confirm" -> {
                Map<String, Object> b = body(ex);
                String id = need(q, "id");
                boolean on = Codec.bool(b, "confirmed");
                String by = Codec.str(b, "by");
                if (on && by.isBlank()) {
                    throw new IllegalArgumentException("say who is confirming the figures in this profile");
                }
                rules.update(ps -> {
                    RuleProfile p = ps.get(id);
                    if (p == null) {
                        throw new IllegalArgumentException("no rule profile \"" + id + "\"");
                    }
                    if (on && !p.unsourced().isEmpty()) {
                        throw new IllegalStateException("this profile still has figures with no issuance named: "
                                + String.join("; ", p.unsourced())
                                + ". Name the issuance for each before confirming it.");
                    }
                    ps.put(new RuleProfile(p.id(), p.profession(), p.board(), p.passMark(), p.floor(),
                            p.roundTo(), p.rounding(), on, on ? by : "", on ? today().toString() : "",
                            p.subjects(), p.notes(), p.retake()));
                });
                sendJson(ex, 200, state());
            }
            case "POST /api/profile/take-shipped-retake" -> {
                String id = need(q, "id");
                RuleProfile from = shipped.get(id);
                if (from == null || !from.retake().supplied()) {
                    throw new IllegalArgumentException("this version ships no retake rule for \"" + id + "\"");
                }
                rules.update(ps -> {
                    RuleProfile p = ps.get(id);
                    if (p == null) {
                        throw new IllegalArgumentException("no rule profile \"" + id + "\"");
                    }
                    // New figures in the profile: a person has to check them again before release.
                    ps.put(new RuleProfile(p.id(), p.profession(), p.board(), p.passMark(), p.floor(),
                            p.roundTo(), p.rounding(), false, "", "", p.subjects(), p.notes(), from.retake()));
                });
                sendJson(ex, 200, state());
            }
            case "POST /api/candidate" -> {
                Map<String, Object> b = body(ex);
                String id = data.write(r -> r.addCandidate(Codec.str(b, "name"), Codec.str(b, "profileId"),
                        Codec.str(b, "notes")).id());
                sendJson(ex, 200, candidateView(id));
            }
            case "PUT /api/candidate" -> {
                Map<String, Object> b = body(ex);
                String id = need(q, "id");
                data.update(r -> r.updateCandidate(id, Codec.str(b, "name"), Codec.str(b, "profileId"),
                        Codec.str(b, "notes")));
                sendJson(ex, 200, candidateView(id));
            }
            case "DELETE /api/candidate" -> {
                String id = need(q, "id");
                data.update(r -> r.deleteCandidate(id));
                sendJson(ex, 200, Map.of("deleted", id));
            }
            case "GET /api/candidate" -> sendJson(ex, 200, candidateView(need(q, "id")));
            case "POST /api/sitting" -> {
                Map<String, Object> b = body(ex);
                String candidate = need(q, "candidate");
                data.update(r -> r.record(candidate, Codec.str(b, "label"), Codec.date(b, "takenOn"),
                        Codec.ratings(b.get("ratings")), now(), "manual", Codec.bool(b, "retake")));
                sendJson(ex, 200, candidateView(candidate));
            }
            case "PUT /api/sitting" -> {
                Map<String, Object> b = body(ex);
                String id = need(q, "id");
                String candidate = data.write(r -> r.setActual(id, Sitting.Actual.parse(Codec.str(b, "actual")),
                        Codec.date(b, "actualOn"), Codec.str(b, "actualNote")).candidateId());
                sendJson(ex, 200, candidateView(candidate));
            }
            case "DELETE /api/sitting" -> {
                String id = need(q, "id");
                String candidate = data.write(r -> {
                    String c = r.sitting(id).candidateId();
                    r.deleteSitting(id);
                    return c;
                });
                sendJson(ex, 200, candidateView(candidate));
            }
            case "POST /api/score" -> {
                Map<String, Object> b = body(ex);
                String id = Codec.str(b, "profileId");
                RuleProfile p = rules.read(ps -> ps.get(id));
                Map<String, BigDecimal> ratings = Codec.ratings(b.get("ratings"));
                Verdict v = Codec.bool(b, "retake") ? Scorer.scoreRetake(id, p, ratings) : Scorer.score(id, p, ratings);
                sendJson(ex, 200, Codec.verdict(v));
            }
            case "POST /api/paper" -> {
                Map<String, Object> b = body(ex);
                String candidate = need(q, "candidate");
                sendJson(ex, 200, startPaper(candidate, Codec.integer(b, "limitMinutes", 60)));
            }
            case "GET /api/paper" -> sendJson(ex, 200, paperView(need(q, "id")));
            case "POST /api/paper/answer" -> {
                Map<String, Object> b = body(ex);
                String id = need(q, "id");
                data.update(r -> r.attempt(id).answer(Codec.str(b, "item"),
                        b.get("choice") == null ? null : Codec.integer(b, "choice", 0), now()));
                sendJson(ex, 200, paperView(id));
            }
            case "POST /api/paper/submit" -> {
                String id = need(q, "id");
                submit(id);
                sendJson(ex, 200, paperView(id));
            }
            case "DELETE /api/paper" -> {
                String id = need(q, "id");
                data.update(r -> r.deleteAttempt(id));
                sendJson(ex, 200, Map.of("deleted", id));
            }
            case "POST /api/bank/reload" -> {
                bank = loadBank(bankPath);
                sendJson(ex, 200, state());
            }
            case "GET /api/calibration" -> {
                String id = need(q, "profile");
                RuleProfile p = rules.read(ps -> ps.get(id));
                if (p == null) {
                    throw new IllegalArgumentException("no rule profile \"" + id + "\" is loaded");
                }
                sendJson(ex, 200, Codec.calibration(Calibration.of(p, data.read(Register::sittings))));
            }
            case "GET /api/report.csv" -> {
                String csv = reportCsv(need(q, "candidate"));
                // The filename carries no candidate identifier; the rows inside do.
                ex.getResponseHeaders().set("Content-Disposition",
                        "attachment; filename=\"prc-mock-readiness-" + today() + ".csv\"");
                send(ex, 200, "text/csv; charset=utf-8", csv);
            }
            default -> sendError(ex, 404, "no such endpoint: " + method + " " + path);
        }
    }

    // ---------- views ----------

    private Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("today", today().toString());
        m.put("dataFile", data.path().toString());
        m.put("rulesFile", rules.path().toString());
        m.put("bank", Codec.bankView(bank));
        List<Object> ps = new ArrayList<>();
        for (RuleProfile p : rules.read(RuleProfiles::all)) {
            Map<String, Object> view = Codec.profileView(p);
            RuleProfile from = shipped.get(p.id());
            boolean differs = from != null && from.retake().supplied() && !from.retake().equals(p.retake());
            view.put("shippedRetake", differs ? Codec.retake(from.retake()) : null);
            ps.add(view);
        }
        m.put("profiles", ps);
        m.put("candidates", data.read(r -> {
            List<Object> out = new ArrayList<>();
            for (Candidate c : r.candidates()) {
                Map<String, Object> cm = new LinkedHashMap<>();
                cm.put("id", c.id());
                cm.put("name", c.name());
                cm.put("profileId", c.profileId());
                cm.put("notes", c.notes());
                List<Sitting> mine = r.sittingsFor(c.id());
                cm.put("sittings", mine.size());
                Sitting last = mine.isEmpty() ? null : mine.get(mine.size() - 1);
                if (last == null) {
                    cm.put("latest", null);
                } else {
                    Verdict v = score(last);
                    Map<String, Object> lm = new LinkedHashMap<>();
                    lm.put("id", last.id());
                    lm.put("takenOn", String.valueOf(last.takenOn()));
                    lm.put("outcome", v.outcome().name());
                    lm.put("draft", v.draft());
                    lm.put("index", v.readiness() == null ? null : v.readiness().index());
                    cm.put("latest", lm);
                }
                Attempt open = null;
                for (Attempt a : r.attempts()) {
                    if (a.candidateId().equals(c.id()) && !a.submitted()) {
                        open = a;
                    }
                }
                cm.put("openPaper", open == null ? null : open.id());
                out.add(cm);
            }
            return out;
        }));
        return m;
    }

    private Verdict score(Sitting s) {
        return Scorer.score(rules.read(ps -> ps.get(s.profileId())), s);
    }

    /**
     * A save keeps the stored confirmation only when no rule figure changed, and never raises it: only
     * the confirm action does that. Otherwise an edited mark would be released as if checked (trap 15).
     */
    static RuleProfile keepConfirmation(RuleProfile stored, RuleProfile p) {
        boolean same = stored.passMark().equals(p.passMark()) && stored.floor().equals(p.floor())
                && stored.roundTo() == p.roundTo() && stored.rounding().equals(p.rounding())
                && stored.retake().equals(p.retake()) && weights(stored).equals(weights(p));
        boolean on = stored.confirmed() && same;
        return new RuleProfile(p.id(), p.profession(), p.board(), p.passMark(), p.floor(), p.roundTo(),
                p.rounding(), on, on ? stored.confirmedBy() : "", on ? stored.confirmedOn() : "", p.subjects(),
                p.notes(), p.retake());
    }

    private static List<String> weights(RuleProfile p) {
        List<String> out = new ArrayList<>();
        for (Subject s : p.subjects()) {
            out.add(s.code() + "=" + s.weightPercent());
        }
        return out;
    }

    private static RuleProfiles loadShipped() {
        try (InputStream in = Server.class.getResourceAsStream(Main.SEED)) {
            return in == null ? new RuleProfiles()
                    : Codec.profiles(Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
        } catch (IOException | IllegalArgumentException e) {
            return new RuleProfiles(); // a broken jar resource only hides the "take the shipped rule" offer
        }
    }

    private Map<String, Object> candidateView(String id) {
        Map<String, Object> m = new LinkedHashMap<>();
        Candidate c = data.read(r -> r.candidate(id));
        m.put("id", c.id());
        m.put("name", c.name());
        m.put("profileId", c.profileId());
        m.put("notes", c.notes());
        RuleProfile p = rules.read(ps -> ps.get(c.profileId()));
        m.put("profile", p == null ? null : Codec.profileView(p));
        m.put("profileLoaded", p != null);
        List<Object> sittings = new ArrayList<>();
        for (Sitting s : data.read(r -> r.sittingsFor(id))) {
            sittings.add(Codec.sittingView(s, score(s)));
        }
        m.put("sittings", sittings);
        Attempt open = data.read(r -> {
            for (Attempt a : r.attempts()) {
                if (a.candidateId().equals(id) && !a.submitted()) {
                    return a;
                }
            }
            return null;
        });
        m.put("openPaper", open == null ? null : open.id());
        return m;
    }

    private Map<String, Object> startPaper(String candidateId, int limitMinutes) throws IOException {
        Candidate c = data.read(r -> r.candidate(candidateId));
        RuleProfile p = rules.read(ps -> ps.get(c.profileId()));
        if (p == null) {
            throw new IllegalArgumentException("No rule profile loaded for \"" + c.profileId()
                    + "\", so no paper can be drawn for this candidate.");
        }
        if (!p.complete()) {
            throw new IllegalStateException("Rule profile \"" + p.id() + "\" is incomplete ("
                    + String.join("; ", p.problems()) + "), so no paper can be drawn.");
        }
        long seed = now().toEpochMilli();
        Bank.Paper paper = bank.draw(p, seed);
        if (!paper.deliverable()) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("started", false);
            out.put("findings", Codec.findings(paper.findings()));
            return out;
        }
        List<String> ids = new ArrayList<>();
        for (Item i : paper.items()) {
            ids.add(i.id());
        }
        String attemptId = data.write(r -> r.start(candidateId, limitMinutes, seed, now(), ids).id());
        Map<String, Object> out = paperView(attemptId);
        out.put("started", true);
        out.put("drawFindings", Codec.findings(paper.findings()));
        return out;
    }

    /** The items of a paper that the bank can still produce, plus what it cannot. */
    private record Served(List<Item> items, List<String> missing) {
    }

    private Served served(Attempt a) {
        List<Item> items = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String id : a.itemIds()) {
            Item i = bank.item(id);
            if (i == null) {
                missing.add(id);
            } else {
                items.add(i);
            }
        }
        return new Served(items, missing);
    }

    private Map<String, Object> paperView(String id) throws IOException {
        if (data.read(r -> !r.attempt(id).submitted() && r.attempt(id).expired(now()))) {
            submit(id);
        }
        final Attempt a = data.read(r -> r.attempt(id));
        Served s = served(a);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.id());
        m.put("candidateId", a.candidateId());
        m.put("profileId", a.profileId());
        m.put("limitMinutes", a.limitMinutes());
        m.put("startedAt", a.startedAt().toString());
        m.put("deadline", a.deadline().toString());
        m.put("remainingSeconds", new BigDecimal(a.remainingSeconds(now())));
        m.put("expired", a.expired(now()));
        m.put("submitted", a.submitted());
        m.put("submittedAt", a.submittedAt() == null ? "" : a.submittedAt().toString());
        m.put("sittingId", a.sittingId());
        m.put("lateRefused", a.lateRefused());
        m.put("answered", a.answered());
        m.put("count", a.itemIds().size());
        List<Object> items = new ArrayList<>();
        for (Item i : s.items()) {
            Map<String, Object> im = new LinkedHashMap<>();
            im.put("id", i.id());
            im.put("subject", i.subjectCode());
            im.put("stem", i.stem());
            im.put("options", new ArrayList<Object>(i.options()));
            im.put("chosen", a.answers().get(i.id()) == null ? null : new BigDecimal(a.answers().get(i.id())));
            im.put("source", i.source());
            // The correct answer and its rationale are only released once the paper is closed.
            if (a.submitted()) {
                im.put("answer", new BigDecimal(i.answer()));
                im.put("rationale", i.rationale());
            }
            items.add(im);
        }
        m.put("items", items);
        List<Finding> problems = new ArrayList<>();
        if (!s.missing().isEmpty()) {
            problems.add(Finding.blocker("The question bank no longer holds " + s.missing().size()
                    + " of this paper's questions (" + String.join(", ", s.missing())
                    + "). They are left out of the rating, so the rating is out of fewer questions than"
                    + " the paper served. Do not compare it with another paper."));
        }
        m.put("findings", Codec.findings(problems));
        if (a.submitted() && !a.sittingId().isEmpty()) {
            Sitting sitting = data.read(r -> r.sitting(a.sittingId()));
            m.put("result", Codec.sittingView(sitting, score(sitting)));
        }
        return m;
    }

    /** Closes a paper and records what it scored as a sitting. */
    private void submit(String attemptId) throws IOException {
        data.update(r -> {
            Attempt a = r.attempt(attemptId);
            if (a.submitted()) {
                return;
            }
            Map<String, BigDecimal> ratings = Bank.ratings(served(a).items(), a.answers());
            Sitting s = r.record(a.candidateId(), "Delivered paper " + a.id(), today(), ratings, now(),
                    "paper:" + a.id());
            a.submit(now(), s.id());
        });
    }

    private String reportCsv(String candidateId) {
        Candidate c = data.read(r -> r.candidate(candidateId));
        StringBuilder b = new StringBuilder();
        b.append("candidateId,candidateName,profileId,sitting,takenOn,recordedAt,label,source,outcome,draft,")
                .append("weightedAverage,comparedWithPassMark,readinessIndex,prcOutcome,")
                .append("subject,subjectName,rating,weightPercent,contribution,shortfall,belowFloor,paper\n");
        for (Sitting s : data.read(r -> r.sittingsFor(candidateId))) {
            Verdict v = score(s);
            String head = csv(c.id()) + "," + csv(c.name()) + "," + csv(s.profileId()) + "," + csv(s.id()) + ","
                    + csv(String.valueOf(s.takenOn())) + ","
                    + csv(s.recordedAt() == null ? "" : s.recordedAt().toString()) + "," + csv(s.label()) + ","
                    + csv(s.source()) + "," + csv(v.outcome().name()) + "," + v.draft() + ","
                    + csv(v.weightedAverage() == null ? "" : v.weightedAverage().toPlainString()) + ","
                    + csv(v.comparedValue() == null ? "" : v.comparedValue().toPlainString()) + ","
                    + csv(v.readiness() == null ? "" : v.readiness().index().toPlainString()) + ","
                    + csv(s.actual().name());
            // paper: "full", or "retake" when only deferred subjects were sat; then belowFloor means
            // below the retake pass mark and shortfall is the points short of it.
            String paper = s.retake() ? "retake" : "full";
            if (v.lines().isEmpty()) {
                b.append(head).append(",,,,,,,").append(paper).append("\n");
            }
            for (Verdict.Line l : v.lines()) {
                b.append(head).append(",").append(csv(l.code())).append(",").append(csv(l.name())).append(",")
                        .append(l.rating().toPlainString()).append(",").append(l.weight().toPlainString())
                        .append(",").append(l.contribution().toPlainString()).append(",")
                        .append(l.shortfall().toPlainString()).append(",").append(l.belowFloor()).append(",")
                        .append(paper).append("\n");
            }
        }
        return b.toString();
    }

    private static String csv(String s) {
        String v = s == null ? "" : s;
        // A leading =, +, - or @ is quoted and prefixed so a spreadsheet never runs it as a formula.
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    // ---------- plumbing ----------

    private static String need(Map<String, String> q, String key) {
        String v = q.get(key);
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException("this request needs a \"" + key + "\" parameter");
        }
        return v.trim();
    }

    // A page on another site could otherwise POST to this loopback port from the owner's browser.
    private static boolean sameOrigin(HttpExchange ex) {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        String host = ex.getRequestHeaders().getFirst("Host");
        if (origin == null) {
            return true;
        }
        return host != null && (origin.equals("http://" + host) || origin.equals("https://" + host));
    }

    private static Map<String, Object> body(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BODY) {
                    throw new IllegalArgumentException("request body too large");
                }
            }
            String s = out.toString(StandardCharsets.UTF_8);
            return s.isBlank() ? new HashMap<>() : Json.parseObject(s);
        }
    }

    static Map<String, String> query(String raw) {
        Map<String, String> q = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return q;
        }
        for (String part : raw.split("&")) {
            int eq = part.indexOf('=');
            String k = eq < 0 ? part : part.substring(0, eq);
            String v = eq < 0 ? "" : part.substring(eq + 1);
            q.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(v, StandardCharsets.UTF_8));
        }
        return q;
    }

    private static void sendJson(HttpExchange ex, int status, Object body) throws IOException {
        send(ex, status, "application/json; charset=utf-8", Json.write(body));
    }

    private static void sendError(HttpExchange ex, int status, String message) throws IOException {
        sendJson(ex, status, Map.of("error", message == null ? "error" : message));
    }

    private static void send(HttpExchange ex, int status, String type, String body) throws IOException {
        send(ex, status, type, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange ex, int status, String type, byte[] body) throws IOException {
        var h = ex.getResponseHeaders();
        h.set("Content-Type", type);
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Referrer-Policy", "no-referrer");
        h.set("Cache-Control", "no-store");
        h.set("X-Frame-Options", "DENY");
        boolean head = "HEAD".equals(ex.getRequestMethod());
        ex.sendResponseHeaders(status, head ? -1 : body.length);
        if (!head) {
            try (OutputStream out = ex.getResponseBody()) {
                out.write(body);
            }
        }
    }
}
