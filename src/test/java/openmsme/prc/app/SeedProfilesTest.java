package openmsme.prc.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.Test;

import openmsme.prc.domain.Bank;
import openmsme.prc.domain.RuleProfile;
import openmsme.prc.domain.RuleProfiles;
import openmsme.prc.domain.Scorer;
import openmsme.prc.domain.Verdict;

/**
 * Guards what this tool is allowed to ship. A seeded number that looks
 * authoritative and is wrong is the worst defect this tool could have, so the
 * build fails if anything is seeded without the issuance it came from, if any
 * subject weighting is seeded at all, or if any shipped profile could score a
 * paper before the review centre has completed and confirmed it.
 */
class SeedProfilesTest {

    private static String resource(String path) throws IOException {
        try (InputStream in = SeedProfilesTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "the shipped file " + path + " is missing");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static RuleProfiles seed() throws IOException {
        return Codec.profiles(Json.parseObject(resource("/data/rule-profiles.json")));
    }

    @Test
    void theShippedRuleFileParsesAndHoldsTheFiveNamedProfessions() throws IOException {
        RuleProfiles ps = seed();
        assertEquals(5, ps.all().size());
        for (String id : java.util.List.of("nursing", "criminology", "cpa", "let", "civil-engineering")) {
            assertNotNull(ps.get(id), "no seeded profile for " + id);
        }
    }

    @Test
    void noSubjectWeightingIsSeededAnywhere() throws IOException {
        for (RuleProfile p : seed().all()) {
            assertTrue(p.subjects().isEmpty(), "profile " + p.id() + " ships a subject weighting."
                    + " This tool has no citable source for PRC subject weights and must ship none:"
                    + " the review centre enters them from the board's own issuance.");
        }
    }

    @Test
    void everySeededFigureNamesTheIssuanceItCameFrom() throws IOException {
        for (RuleProfile p : seed().all()) {
            if (p.passMark().supplied()) {
                assertTrue(p.passMark().sourced(), "the pass mark of " + p.id() + " has no source");
            }
            if (p.floor().supplied()) {
                assertTrue(p.floor().sourced(), "the floor of " + p.id() + " has no source");
            }
        }
    }

    @Test
    void theSeededStatutoryFiguresCiteTheirRepublicAct() throws IOException {
        RuleProfiles ps = seed();
        assertTrue(ps.get("nursing").passMark().source().contains("Republic Act No. 9173"));
        assertTrue(ps.get("nursing").floor().source().contains("Republic Act No. 9173"));
        assertTrue(ps.get("criminology").passMark().source().contains("Republic Act No. 11131"));
        assertTrue(ps.get("criminology").floor().source().contains("Republic Act No. 11131"));
    }

    @Test
    void nothingShippedIsConfirmedAndNothingShippedCanScore() throws IOException {
        for (RuleProfile p : seed().all()) {
            assertFalse(p.confirmed(), "profile " + p.id() + " ships pre-confirmed");
            assertTrue(p.draft(), "profile " + p.id() + " ships without the DRAFT stamp");
            assertFalse(p.complete(), "profile " + p.id() + " ships complete enough to score a paper");
            Verdict v = Scorer.score(p.id(), p, Map.of("ANY", new java.math.BigDecimal("99")));
            assertEquals(Verdict.Outcome.CANNOT_SCORE, v.outcome(),
                    "a shipped profile scored a paper: " + p.id());
        }
    }

    @Test
    void theShippedRoundingParameterIsTheStrictestReadingAndIsUnsourced() throws IOException {
        for (RuleProfile p : seed().all()) {
            assertEquals(RuleProfile.NO_ROUNDING, p.roundTo(), p.id());
            assertFalse(p.rounding().sourced(), "profile " + p.id() + " claims a source for its rounding;"
                    + " PRC's rounding practice is not something this tool can cite");
        }
    }

    @Test
    void theShippedQuestionBankHoldsNoExamContent() throws IOException {
        Bank b = Codec.bank(Json.parseObject(resource("/data/question-bank.example.json")), "example");
        assertTrue(b.rejected().isEmpty(), b.rejected().toString());
        assertFalse(b.items().isEmpty());
        b.items().forEach(i -> {
            assertEquals("EXAMPLE", i.subjectCode(), "the shipped example bank must carry no exam content");
            assertTrue(i.source().contains("not exam content"), i.id() + ": " + i.source());
        });
    }

    @Test
    void theRetakeRulesAreSeededForNursingAndCriminologyOnlyWithTheirSections() throws IOException {
        RuleProfiles ps = seed();
        RuleProfile n = ps.get("nursing");
        assertEquals(0, n.retake().mark().value().compareTo(new java.math.BigDecimal("75")));
        assertTrue(n.retake().mark().source().contains("Republic Act No. 9173") && n.retake().mark().source().contains("Section 15"));
        assertFalse(n.retake().maxSubjects().supplied());
        RuleProfile c = ps.get("criminology");
        assertEquals(0, c.retake().mark().value().compareTo(new java.math.BigDecimal("80")));
        assertEquals(0, c.retake().maxSubjects().value().compareTo(new java.math.BigDecimal("2")));
        assertTrue(c.retake().mark().source().contains("Section 17"));
        assertTrue(c.retake().maxSubjects().sourced());
        assertTrue(c.retake().note().contains("within two years"));
        for (String other : java.util.List.of("cpa", "let", "civil-engineering")) {
            assertFalse(ps.get(other).retake().supplied(), other + " must not inherit a retake rule");
        }
    }

    @Test
    void aProfileSavedBeforeTheRetakeRuleReadsAsNoRuleAndRoundTrips() {
        Map<String, Object> old = Json.parseObject("{\"format\":1,\"profiles\":[{\"id\":\"nursing\",\"passMark\":{\"value\":75,\"source\":\"s\"},"
                + "\"floor\":{\"value\":60,\"source\":\"s\"},\"roundTo\":-1,\"subjects\":[]}]}");
        RuleProfile p = Codec.profiles(old).get("nursing");
        assertFalse(p.retake().supplied());
        RuleProfile again = Codec.profiles(Json.parseObject(Json.write(Codec.profiles(Codec.profiles(old))))).get("nursing");
        assertEquals(p, again);
    }

    @Test
    void aFailedCriminologyRetakeIsNotCalledDeferredBeforeItSaysAllSubjectsMustBeRetaken() throws IOException {
        RuleProfile c = seed().get("criminology");
        RuleProfile withSubject = new RuleProfile(c.id(), c.profession(), c.board(), c.passMark(), c.floor(),
                c.roundTo(), c.rounding(), false, "", "",
                java.util.List.of(new openmsme.prc.domain.Subject("CDI", "Crime Detection and Investigation",
                        new openmsme.prc.domain.Figure(new java.math.BigDecimal("100"), "test"), 0)),
                c.notes(), c.retake());
        Verdict v = Scorer.scoreRetake("criminology", withSubject, Map.of("CDI", new java.math.BigDecimal("79.99")));
        assertEquals(Verdict.Outcome.FAIL, v.outcome());
        String after = v.band().substring(v.band().indexOf("so the retake would not pass."));
        assertFalse(after.startsWith("so the retake would not pass. The result is deferred"), v.band());
        assertTrue(after.contains("scores below 80%, all board subjects must be retaken"), v.band());
    }
}
