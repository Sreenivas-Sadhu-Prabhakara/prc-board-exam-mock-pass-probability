package openmsme.prc.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import openmsme.prc.domain.Register;
import openmsme.prc.domain.RuleProfiles;

class ServerTest {

    @TempDir
    Path dir;

    private Server server;
    private String base;
    private final HttpClient client = HttpClient.newHttpClient();

    private static final String PROFILE = """
            {"id":"test","profession":"Test profession","board":"Test board",
             "passMark":{"value":75,"source":"Test issuance"},
             "floor":{"value":60,"source":"Test issuance"},
             "roundTo":-1,"rounding":{"value":null,"source":"Test issuance"},
             "confirmed":false,"confirmedBy":"","confirmedOn":"",
             "subjects":[{"code":"A","name":"Subject A","weightPercent":{"value":60,"source":"Test issuance"},"items":5},
                         {"code":"B","name":"Subject B","weightPercent":{"value":40,"source":"Test issuance"},"items":5}],
             "notes":""}""";

    @BeforeEach
    void start() throws IOException {
        Clock clock = Clock.fixed(Instant.parse("2026-12-15T06:00:00Z"), ZoneOffset.UTC);
        server = new Server(
                Store.open(dir.resolve("rules.json"), Codec::profiles, Codec::profiles, new RuleProfiles()),
                Store.open(dir.resolve("data.json"), Codec::register, Codec::register, new Register()),
                dir.resolve("bank.json"), clock, new InetSocketAddress("127.0.0.1", 0));
        server.start();
        base = "http://127.0.0.1:" + server.address().getPort();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private HttpResponse<String> call(String method, String path, String body) throws Exception {
        HttpRequest.Builder r = HttpRequest.newBuilder(URI.create(base + path));
        r.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));
        return client.send(r.build(), HttpResponse.BodyHandlers.ofString());
    }

    private Map<String, Object> json(HttpResponse<String> r) {
        return Json.parseObject(r.body());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object o) {
        return (List<Object>) o;
    }

    private void seedProfile() throws Exception {
        assertEquals(200, call("POST", "/api/profile", PROFILE).statusCode());
        assertEquals(200, call("POST", "/api/profile/confirm?id=test",
                "{\"confirmed\":true,\"by\":\"Registrar\"}").statusCode());
    }

    @Test
    void theInterfaceAndItsAssetsAreServed() throws Exception {
        HttpResponse<String> r = call("GET", "/", null);
        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("<title>"));
        assertEquals("nosniff", r.headers().firstValue("X-Content-Type-Options").orElse(""));
        assertEquals(200, call("GET", "/assets/app.js", null).statusCode());
        assertEquals(404, call("GET", "/../pom.xml", null).statusCode());
        assertEquals(404, call("GET", "/api/nope", null).statusCode());
    }

    @Test
    void aProfileMustBeSourcedBeforeItCanBeConfirmed() throws Exception {
        String unsourced = PROFILE.replace("\"source\":\"Test issuance\"", "\"source\":\"\"");
        assertEquals(200, call("POST", "/api/profile", unsourced).statusCode());
        HttpResponse<String> r = call("POST", "/api/profile/confirm?id=test",
                "{\"confirmed\":true,\"by\":\"Registrar\"}");
        assertEquals(409, r.statusCode());
        assertTrue(r.body().contains("no issuance named"), r.body());
    }

    @Test
    void aSittingIsScoredWithItsRuleAndItsNumbers() throws Exception {
        seedProfile();
        assertEquals(200, call("POST", "/api/candidate",
                "{\"name\":\"A Candidate\",\"profileId\":\"test\"}").statusCode());
        HttpResponse<String> r = call("POST", "/api/sitting?candidate=C1",
                "{\"label\":\"Mock 1\",\"takenOn\":\"2026-12-01\",\"ratings\":{\"A\":95,\"B\":59}}");
        assertEquals(200, r.statusCode());
        Map<String, Object> v = map(map(list(json(r).get("sittings")).get(0)).get("verdict"));
        assertEquals("FAIL", v.get("outcome"));
        assertEquals(Boolean.TRUE, v.get("averageMet"), "the average alone was met");
        assertEquals(List.of("B"), v.get("belowFloor"));
        assertTrue(String.valueOf(map(v.get("readiness")).get("band")).contains("below the floor of 60%"));
        assertTrue(String.valueOf(v.get("rules")).contains("Test issuance"));
    }

    @Test
    void aMissingSubjectRatingComesBackAsCannotScore() throws Exception {
        seedProfile();
        call("POST", "/api/candidate", "{\"name\":\"A Candidate\",\"profileId\":\"test\"}");
        HttpResponse<String> r = call("POST", "/api/sitting?candidate=C1",
                "{\"label\":\"Mock 1\",\"takenOn\":\"2026-12-01\",\"ratings\":{\"A\":95}}");
        Map<String, Object> v = map(map(list(json(r).get("sittings")).get(0)).get("verdict"));
        assertEquals("CANNOT_SCORE", v.get("outcome"));
        assertEquals(null, v.get("readiness"));
        assertTrue(r.body().contains("No rating recorded for B"), r.body());
    }

    @Test
    void aCandidateWhoseProfessionHasNoProfileIsNeverAPass() throws Exception {
        call("POST", "/api/candidate", "{\"name\":\"A Candidate\",\"profileId\":\"cpa\"}");
        HttpResponse<String> r = call("POST", "/api/sitting?candidate=C1",
                "{\"label\":\"Mock 1\",\"takenOn\":\"2026-12-01\",\"ratings\":{\"A\":99,\"B\":99}}");
        assertEquals(200, r.statusCode());
        assertEquals(Boolean.FALSE, json(r).get("profileLoaded"));
        Map<String, Object> v = map(map(list(json(r).get("sittings")).get(0)).get("verdict"));
        assertEquals("CANNOT_SCORE", v.get("outcome"));
        assertTrue(r.body().contains("No rule profile loaded"), r.body());
    }

    @Test
    void theScratchScorerNeedsNoCandidate() throws Exception {
        seedProfile();
        HttpResponse<String> r = call("POST", "/api/score",
                "{\"profileId\":\"test\",\"ratings\":{\"A\":80,\"B\":80}}");
        assertEquals(200, r.statusCode());
        assertEquals("PASS", json(r).get("outcome"));
        assertEquals(Boolean.TRUE, json(r).get("releasable"));
        assertEquals(0, json(r).get("weightedAverage").toString().indexOf("80.0000"));
    }

    @Test
    void noPaperIsDeliveredWithoutAQuestionBank() throws Exception {
        seedProfile();
        call("POST", "/api/candidate", "{\"name\":\"A Candidate\",\"profileId\":\"test\"}");
        HttpResponse<String> r = call("POST", "/api/paper?candidate=C1", "{\"limitMinutes\":30}");
        assertEquals(200, r.statusCode());
        assertEquals(Boolean.FALSE, json(r).get("started"));
        assertTrue(r.body().contains("No question bank has been imported"), r.body());
    }

    @Test
    void anExportFilenameCarriesNoCandidateIdentifier() throws Exception {
        seedProfile();
        call("POST", "/api/candidate", "{\"name\":\"Juana Dela Cruz\",\"profileId\":\"test\"}");
        call("POST", "/api/sitting?candidate=C1",
                "{\"label\":\"Mock 1\",\"takenOn\":\"2026-12-01\",\"ratings\":{\"A\":80,\"B\":80}}");
        HttpResponse<String> r = call("GET", "/api/report.csv?candidate=C1", null);
        assertEquals(200, r.statusCode());
        String disposition = r.headers().firstValue("Content-Disposition").orElse("");
        assertEquals("attachment; filename=\"prc-mock-readiness-2026-12-15.csv\"", disposition);
        assertFalse(disposition.contains("Juana"));
        assertFalse(disposition.contains("C1"));
        assertTrue(r.body().startsWith("candidateId,candidateName,"), r.body());
        assertTrue(r.body().contains("\"Juana Dela Cruz\""), "the rows themselves carry the name");
    }

    @Test
    void theRealOutcomeCanBeRecordedAndCounted() throws Exception {
        seedProfile();
        call("POST", "/api/candidate", "{\"name\":\"A Candidate\",\"profileId\":\"test\"}");
        call("POST", "/api/sitting?candidate=C1",
                "{\"label\":\"Mock 1\",\"takenOn\":\"2026-12-01\",\"ratings\":{\"A\":80,\"B\":80}}");
        assertEquals(200, call("PUT", "/api/sitting?id=S1",
                "{\"actual\":\"PASSED\",\"actualOn\":\"2026-12-10\"}").statusCode());
        HttpResponse<String> r = call("GET", "/api/calibration?profile=test", null);
        assertEquals(200, r.statusCode());
        assertEquals(java.math.BigDecimal.ONE, json(r).get("withOutcome"));
        assertEquals(Boolean.TRUE, json(r).get("tooFew"));
        assertTrue(r.body().contains("far too few to calibrate"), r.body());
    }

    @Test
    void deletingACandidateRemovesTheirData() throws Exception {
        seedProfile();
        call("POST", "/api/candidate", "{\"name\":\"A Candidate\",\"profileId\":\"test\"}");
        call("POST", "/api/sitting?candidate=C1",
                "{\"label\":\"Mock 1\",\"takenOn\":\"2026-12-01\",\"ratings\":{\"A\":80,\"B\":80}}");
        assertEquals(200, call("DELETE", "/api/candidate?id=C1", null).statusCode());
        assertEquals(400, call("GET", "/api/candidate?id=C1", null).statusCode());
    }

    @Test
    void aCrossOriginWriteIsRefused() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/api/candidate"))
                .header("Origin", "https://example.invalid")
                .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"X\",\"profileId\":\"test\"}")).build();
        assertEquals(403, client.send(req, HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    void theStateSaysWhereEverythingLivesAndThatTheBankIsEmpty() throws Exception {
        Map<String, Object> s = json(call("GET", "/api/state", null));
        assertEquals("2026-12-15", s.get("today"));
        assertTrue(String.valueOf(s.get("dataFile")).endsWith("data.json"));
        assertTrue(String.valueOf(s.get("rulesFile")).endsWith("rules.json"));
        Map<String, Object> bank = map(s.get("bank"));
        assertEquals(java.math.BigDecimal.ZERO, bank.get("size"));
        assertTrue(String.valueOf(bank.get("rejected")).contains("No question bank file at"),
                String.valueOf(bank.get("rejected")));
    }

    /** A nursing profile saved by an earlier version: no retake rule in the file. */
    private static final String OLD_NURSING = """
            {"id":"nursing","profession":"Nursing","board":"",
             "passMark":{"value":75,"source":"RA 9173"},"floor":{"value":60,"source":"RA 9173"},
             "roundTo":-1,"rounding":{"value":null,"source":"x"},"confirmed":false,"confirmedBy":"","confirmedOn":"",
             "subjects":[{"code":"A","name":"","weightPercent":{"value":100,"source":"x"},"items":1}],"notes":""}""";

    @Test
    void aSavedProfileWithoutTheShippedRetakeRuleIsToldAndCanTakeItInOneAction() throws Exception {
        assertEquals(200, call("POST", "/api/profile", OLD_NURSING).statusCode());
        assertEquals(200, call("POST", "/api/profile/confirm?id=nursing", "{\"confirmed\":true,\"by\":\"R\"}").statusCode());
        Map<String, Object> view = map(list(json(call("GET", "/api/state", null)).get("profiles")).get(0));
        Map<String, Object> offer = map(view.get("shippedRetake"));
        assertEquals("75", String.valueOf(map(offer.get("mark")).get("value")));
        assertEquals(Boolean.TRUE, view.get("confirmed"), "nothing changes until the centre takes the rule");

        Map<String, Object> after = map(list(json(call("POST", "/api/profile/take-shipped-retake?id=nursing", null))
                .get("profiles")).get(0));
        assertEquals(null, after.get("shippedRetake"));
        assertEquals(Boolean.FALSE, after.get("confirmed"), "new figures must be checked again before release");
        assertEquals("75", String.valueOf(map(map(after.get("retake")).get("mark")).get("value")));
        assertEquals(400, call("POST", "/api/profile/take-shipped-retake?id=test", null).statusCode());
    }

    @Test
    void aRetakeSittingIsStoredAsOneAndScoredAgainstTheRetakeMark() throws Exception {
        String withRetake = PROFILE.replace("\"notes\":\"\"}", "\"notes\":\"\",\"retake\":{\"mark\":{\"value\":80,\"source\":\"Test issuance\"},"
                + "\"maxSubjects\":{\"value\":null,\"source\":\"\"},\"note\":\"\"}}");
        assertEquals(200, call("POST", "/api/profile", withRetake).statusCode());
        String cand = String.valueOf(json(call("POST", "/api/candidate", "{\"name\":\"Ana\",\"profileId\":\"test\"}")).get("id"));
        Map<String, Object> v = json(call("POST", "/api/sitting?candidate=" + cand,
                "{\"label\":\"Retake\",\"takenOn\":\"2026-12-14\",\"retake\":true,\"ratings\":{\"B\":\"79.5\"}}"));
        Map<String, Object> s = map(list(v.get("sittings")).get(0));
        assertEquals(Boolean.TRUE, s.get("retake"));
        assertEquals("FAIL", map(s.get("verdict")).get("outcome"));
        assertTrue(String.valueOf(map(s.get("verdict")).get("band")).contains("below the retake pass mark of 80%"));
        String csv = call("GET", "/api/report.csv?candidate=" + cand, null).body();
        assertTrue(csv.lines().skip(1).allMatch(l -> l.endsWith(",retake")), csv);
    }

    @Test
    void aSaveThatChangesAFigureDropsTheConfirmationAndASaveNeverRaisesIt() throws Exception {
        seedProfile();
        // the editor sends the profile back; nothing changed, so the confirmation stands
        assertEquals(200, call("PUT", "/api/profile?id=test", PROFILE).statusCode());
        Map<String, Object> p = map(list(json(call("GET", "/api/state", null)).get("profiles")).get(0));
        assertEquals(Boolean.TRUE, p.get("confirmed"), "an unchanged save keeps the confirmation");
        assertEquals("Registrar", p.get("confirmedBy"));
        // a changed pass mark, sent with the confirmed flag the editor still holds
        String edited = PROFILE.replace("\"passMark\":{\"value\":75", "\"passMark\":{\"value\":70")
                .replace("\"confirmed\":false", "\"confirmed\":true");
        p = map(list(json(call("PUT", "/api/profile?id=test", edited)).get("profiles")).get(0));
        assertEquals(Boolean.FALSE, p.get("confirmed"), "a changed figure must be checked again before release");
        assertEquals("", p.get("confirmedBy"));
        // and a save cannot confirm: only the confirm action does
        p = map(list(json(call("PUT", "/api/profile?id=test", edited)).get("profiles")).get(0));
        assertEquals(Boolean.FALSE, p.get("confirmed"));
    }
}

