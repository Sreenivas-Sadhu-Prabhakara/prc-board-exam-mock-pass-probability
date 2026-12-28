package openmsme.prc.app;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import openmsme.prc.domain.Attempt;
import openmsme.prc.domain.Bank;
import openmsme.prc.domain.Calibration;
import openmsme.prc.domain.Candidate;
import openmsme.prc.domain.Figure;
import openmsme.prc.domain.Finding;
import openmsme.prc.domain.Item;
import openmsme.prc.domain.Readiness;
import openmsme.prc.domain.Register;
import openmsme.prc.domain.Retake;
import openmsme.prc.domain.RuleProfile;
import openmsme.prc.domain.RuleProfiles;
import openmsme.prc.domain.Sitting;
import openmsme.prc.domain.Subject;
import openmsme.prc.domain.Verdict;

/** Converts the domain to and from the plain maps and lists {@link Json} reads and writes. */
final class Codec {

    static final int FORMAT = 1;

    private Codec() {
    }

    // ---------- primitives ----------

    @SuppressWarnings("unchecked")
    static Map<String, Object> asMap(Object o) {
        if (!(o instanceof Map)) {
            throw new IllegalArgumentException("expected an object, got " + kind(o));
        }
        return (Map<String, Object>) o;
    }

    static List<Object> list(Map<String, Object> m, String key) {
        Object v = m.get(key);
        if (v == null) {
            return new ArrayList<>();
        }
        if (!(v instanceof List)) {
            throw new IllegalArgumentException("\"" + key + "\" must be a list, got " + kind(v));
        }
        return (List<Object>) v;
    }

    private static String kind(Object o) {
        return o == null ? "null" : o.getClass().getSimpleName();
    }

    static String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    /** A number as an exact decimal, or null when absent or blank. Never a binary float. */
    static BigDecimal dec(Object v, String what) {
        if (v == null) {
            return null;
        }
        if (v instanceof BigDecimal b) {
            return b;
        }
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(what + " must be a number, not \"" + s + "\"");
        }
    }

    static BigDecimal dec(Map<String, Object> m, String key) {
        return dec(m.get(key), "\"" + key + "\"");
    }

    static int integer(Map<String, Object> m, String key, int fallback) {
        BigDecimal d = dec(m, key);
        return d == null ? fallback : d.intValueExact();
    }

    static boolean bool(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v instanceof Boolean b ? b : "true".equalsIgnoreCase(String.valueOf(v));
    }

    static LocalDate date(Map<String, Object> m, String key) {
        String s = str(m, key).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("\"" + key + "\" must be a date as YYYY-MM-DD, not \"" + s + "\"");
        }
    }

    static Instant instant(Map<String, Object> m, String key) {
        String s = str(m, key).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return Instant.parse(s);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("\"" + key + "\" is not a time this tool wrote");
        }
    }

    static Map<String, BigDecimal> ratings(Object raw) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        for (Map.Entry<String, Object> e : asMap(raw).entrySet()) {
            BigDecimal v = dec(e.getValue(), "the rating for " + e.getKey());
            if (v != null) {
                out.put(e.getKey().trim(), v);
            }
        }
        return out;
    }

    // ---------- rule profiles (the one rule file) ----------

    static Figure figure(Object raw) {
        if (raw == null) {
            return Figure.NONE;
        }
        Map<String, Object> m = asMap(raw);
        return new Figure(dec(m, "value"), str(m, "source"));
    }

    static Map<String, Object> figure(Figure f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("value", f.value());
        m.put("source", f.source());
        return m;
    }

    static RuleProfile profile(Map<String, Object> m) {
        List<Subject> subjects = new ArrayList<>();
        for (Object o : list(m, "subjects")) {
            Map<String, Object> s = asMap(o);
            subjects.add(new Subject(str(s, "code"), str(s, "name"), figure(s.get("weightPercent")),
                    integer(s, "items", 0)));
        }
        return new RuleProfile(str(m, "id"), str(m, "profession"), str(m, "board"),
                figure(m.get("passMark")), figure(m.get("floor")),
                integer(m, "roundTo", RuleProfile.NO_ROUNDING), figure(m.get("rounding")),
                bool(m, "confirmed"), str(m, "confirmedBy"), str(m, "confirmedOn"),
                subjects, str(m, "notes"), retake(m.get("retake")));
    }

    /** A profile saved before the retake rule existed has no "retake" key: it reads as no rule. */
    static Retake retake(Object raw) {
        if (raw == null) {
            return Retake.NONE;
        }
        Map<String, Object> m = asMap(raw);
        return new Retake(figure(m.get("mark")), figure(m.get("maxSubjects")), str(m, "note"));
    }

    static Map<String, Object> retake(Retake r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mark", figure(r.mark()));
        m.put("maxSubjects", figure(r.maxSubjects()));
        m.put("note", r.note());
        return m;
    }

    static Map<String, Object> profile(RuleProfile p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.id());
        m.put("profession", p.profession());
        m.put("board", p.board());
        m.put("passMark", figure(p.passMark()));
        m.put("floor", figure(p.floor()));
        m.put("roundTo", p.roundTo());
        m.put("rounding", figure(p.rounding()));
        m.put("confirmed", p.confirmed());
        m.put("confirmedBy", p.confirmedBy());
        m.put("confirmedOn", p.confirmedOn());
        List<Object> subjects = new ArrayList<>();
        for (Subject s : p.subjects()) {
            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("code", s.code());
            sm.put("name", s.name());
            sm.put("weightPercent", figure(s.weightPercent()));
            sm.put("items", s.items());
            subjects.add(sm);
        }
        m.put("subjects", subjects);
        m.put("notes", p.notes());
        m.put("retake", retake(p.retake()));
        return m;
    }

    static RuleProfiles profiles(Map<String, Object> m) {
        RuleProfiles ps = new RuleProfiles();
        List<RuleProfile> loaded = new ArrayList<>();
        for (Object o : list(m, "profiles")) {
            loaded.add(profile(asMap(o)));
        }
        ps.restore(loaded);
        return ps;
    }

    static Map<String, Object> profiles(RuleProfiles ps) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", FORMAT);
        List<Object> list = new ArrayList<>();
        for (RuleProfile p : ps.all()) {
            list.add(profile(p));
        }
        m.put("profiles", list);
        return m;
    }

    // ---------- the register (personal data) ----------

    static Register register(Map<String, Object> m) {
        List<Candidate> cs = new ArrayList<>();
        for (Object o : list(m, "candidates")) {
            Map<String, Object> c = asMap(o);
            cs.add(new Candidate(str(c, "id"), str(c, "name"), str(c, "profileId"), str(c, "notes")));
        }
        List<Sitting> ss = new ArrayList<>();
        for (Object o : list(m, "sittings")) {
            Map<String, Object> s = asMap(o);
            ss.add(new Sitting(str(s, "id"), str(s, "candidateId"), str(s, "profileId"), str(s, "label"),
                    date(s, "takenOn"), instant(s, "recordedAt"), ratings(s.get("ratings")), str(s, "source"),
                    Sitting.Actual.parse(str(s, "actual")), date(s, "actualOn"), str(s, "actualNote"),
                    bool(s, "retake")));
        }
        List<Attempt> as = new ArrayList<>();
        for (Object o : list(m, "attempts")) {
            Map<String, Object> a = asMap(o);
            List<String> ids = new ArrayList<>();
            for (Object i : list(a, "itemIds")) {
                ids.add(String.valueOf(i));
            }
            Attempt at = new Attempt(str(a, "id"), str(a, "candidateId"), str(a, "profileId"),
                    integer(a, "limitMinutes", 60), (long) integer(a, "seed", 0), instant(a, "startedAt"), ids);
            Map<String, Integer> answers = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : asMap(a.getOrDefault("answers", new LinkedHashMap<>())).entrySet()) {
                BigDecimal v = dec(e.getValue(), "an answer");
                if (v != null) {
                    answers.put(e.getKey(), v.intValueExact());
                }
            }
            at.restore(answers, bool(a, "submitted"), instant(a, "submittedAt"), str(a, "sittingId"),
                    integer(a, "lateRefused", 0));
            as.add(at);
        }
        Register r = new Register();
        r.restore(cs, ss, as, integer(m, "nextCandidate", cs.size() + 1),
                integer(m, "nextSitting", ss.size() + 1), integer(m, "nextAttempt", as.size() + 1));
        return r;
    }

    static Map<String, Object> register(Register r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", FORMAT);
        m.put("nextCandidate", r.nextCandidate());
        m.put("nextSitting", r.nextSitting());
        m.put("nextAttempt", r.nextAttempt());
        List<Object> cs = new ArrayList<>();
        for (Candidate c : r.candidates()) {
            Map<String, Object> cm = new LinkedHashMap<>();
            cm.put("id", c.id());
            cm.put("name", c.name());
            cm.put("profileId", c.profileId());
            cm.put("notes", c.notes());
            cs.add(cm);
        }
        m.put("candidates", cs);
        List<Object> ss = new ArrayList<>();
        for (Sitting s : r.sittings()) {
            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("id", s.id());
            sm.put("candidateId", s.candidateId());
            sm.put("profileId", s.profileId());
            sm.put("label", s.label());
            sm.put("takenOn", String.valueOf(s.takenOn()));
            sm.put("recordedAt", s.recordedAt() == null ? "" : s.recordedAt().toString());
            Map<String, Object> rm = new LinkedHashMap<>();
            s.ratings().forEach(rm::put);
            sm.put("ratings", rm);
            sm.put("source", s.source());
            sm.put("actual", s.actual().name());
            sm.put("actualOn", s.actualOn() == null ? "" : s.actualOn().toString());
            sm.put("actualNote", s.actualNote());
            sm.put("retake", s.retake());
            ss.add(sm);
        }
        m.put("sittings", ss);
        List<Object> as = new ArrayList<>();
        for (Attempt a : r.attempts()) {
            Map<String, Object> am = new LinkedHashMap<>();
            am.put("id", a.id());
            am.put("candidateId", a.candidateId());
            am.put("profileId", a.profileId());
            am.put("limitMinutes", a.limitMinutes());
            am.put("seed", new BigDecimal(a.seed()));
            am.put("startedAt", a.startedAt() == null ? "" : a.startedAt().toString());
            am.put("itemIds", new ArrayList<Object>(a.itemIds()));
            Map<String, Object> ans = new LinkedHashMap<>();
            a.answers().forEach((k, v) -> ans.put(k, new BigDecimal(v)));
            am.put("answers", ans);
            am.put("submitted", a.submitted());
            am.put("submittedAt", a.submittedAt() == null ? "" : a.submittedAt().toString());
            am.put("sittingId", a.sittingId());
            am.put("lateRefused", a.lateRefused());
            as.add(am);
        }
        m.put("attempts", as);
        return m;
    }

    // ---------- the question bank (read only, the centre's own) ----------

    static Bank bank(Map<String, Object> m, String origin) {
        List<Item> items = new ArrayList<>();
        List<String> rejected = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        int n = 0;
        for (Object o : list(m, "items")) {
            n++;
            try {
                Map<String, Object> im = asMap(o);
                List<String> options = new ArrayList<>();
                for (Object opt : list(im, "options")) {
                    options.add(String.valueOf(opt));
                }
                Item item = new Item(str(im, "id"), str(im, "subject"), str(im, "stem"), options,
                        integer(im, "answer", -1), str(im, "source"), str(im, "rationale"));
                if (ids.contains(item.id())) {
                    rejected.add("item " + n + ": the id \"" + item.id() + "\" is used twice");
                    continue;
                }
                ids.add(item.id());
                items.add(item);
            } catch (IllegalArgumentException e) {
                rejected.add("item " + n + ": " + e.getMessage());
            }
        }
        return new Bank(items, rejected, origin);
    }

    // ---------- views for the interface ----------

    static Map<String, Object> profileView(RuleProfile p) {
        Map<String, Object> m = profile(p);
        m.put("problems", new ArrayList<Object>(p.problems()));
        m.put("unsourced", new ArrayList<Object>(p.unsourced()));
        m.put("complete", p.complete());
        m.put("draft", p.draft());
        m.put("weightTotal", p.weightTotal());
        m.put("roundingRule", p.roundingRule());
        return m;
    }

    static Map<String, Object> verdict(Verdict v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("outcome", v.outcome().name());
        m.put("outcomeLabel", v.outcome().label());
        m.put("draft", v.draft());
        m.put("releasable", v.releasable());
        m.put("profileId", v.profileId());
        m.put("weightedAverage", v.weightedAverage());
        m.put("comparedValue", v.comparedValue());
        m.put("averageMet", v.averageMet());
        m.put("belowFloor", new ArrayList<Object>(v.belowFloor()));
        m.put("retake", v.retake());
        m.put("band", v.band());
        List<Object> lines = new ArrayList<>();
        for (Verdict.Line l : v.lines()) {
            Map<String, Object> lm = new LinkedHashMap<>();
            lm.put("code", l.code());
            lm.put("name", l.name());
            lm.put("rating", l.rating());
            lm.put("weight", l.weight());
            lm.put("contribution", l.contribution());
            lm.put("shortfall", l.shortfall());
            lm.put("belowFloor", l.belowFloor());
            lines.add(lm);
        }
        m.put("lines", lines);
        m.put("rules", new ArrayList<Object>(v.rules()));
        List<Object> findings = new ArrayList<>();
        for (Finding f : v.findings()) {
            findings.add(Map.of("severity", f.severity().name(), "message", f.message()));
        }
        m.put("findings", findings);
        Readiness r = v.readiness();
        if (r == null) {
            m.put("readiness", null);
        } else {
            Map<String, Object> rm = new LinkedHashMap<>();
            rm.put("base", r.base());
            rm.put("floorGap", r.floorGap());
            rm.put("index", r.index());
            rm.put("band", r.band());
            rm.put("formula", r.formula());
            m.put("readiness", rm);
        }
        return m;
    }

    static Map<String, Object> sittingView(Sitting s, Verdict v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.id());
        m.put("candidateId", s.candidateId());
        m.put("profileId", s.profileId());
        m.put("label", s.label());
        m.put("takenOn", String.valueOf(s.takenOn()));
        m.put("recordedAt", s.recordedAt() == null ? "" : s.recordedAt().toString());
        Map<String, Object> rm = new LinkedHashMap<>();
        s.ratings().forEach(rm::put);
        m.put("ratings", rm);
        m.put("source", s.source());
        m.put("actual", s.actual().name());
        m.put("actualLabel", s.actual().label());
        m.put("actualOn", s.actualOn() == null ? "" : s.actualOn().toString());
        m.put("actualNote", s.actualNote());
        m.put("retake", s.retake());
        m.put("verdict", verdict(v));
        return m;
    }

    static Map<String, Object> calibration(Calibration c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("profileId", c.profileId());
        m.put("withOutcome", c.withOutcome());
        m.put("awaitingOutcome", c.awaitingOutcome());
        m.put("mockPassPrcPass", c.mockPassPrcPass());
        m.put("mockPassPrcFail", c.mockPassPrcFail());
        m.put("mockFailPrcPass", c.mockFailPrcPass());
        m.put("mockFailPrcFail", c.mockFailPrcFail());
        m.put("unscorable", c.unscorable());
        m.put("tooFew", c.withOutcome() < Calibration.TOO_FEW);
        m.put("note", c.note());
        return m;
    }

    static Map<String, Object> bankView(Bank b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("origin", b.origin());
        m.put("size", b.size());
        Map<String, Object> counts = new LinkedHashMap<>();
        b.countsBySubject().forEach((k, v) -> counts.put(k, new BigDecimal(v)));
        m.put("bySubject", counts);
        m.put("rejected", new ArrayList<Object>(b.rejected()));
        return m;
    }

    static List<Object> findings(List<Finding> fs) {
        List<Object> out = new ArrayList<>();
        for (Finding f : fs) {
            out.add(Map.of("severity", f.severity().name(), "message", f.message()));
        }
        return out;
    }
}
