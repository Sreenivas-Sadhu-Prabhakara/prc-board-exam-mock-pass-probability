package openmsme.prc.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The pass/fail engine: the weighted general average and the no-grade-below floor. */
class ScorerTest {

    private static boolean says(Verdict v, String fragment) {
        return v.findings().stream().anyMatch(f -> f.message().contains(fragment));
    }

    // ---------- the table ----------

    static Stream<Arguments> cases() {
        return Stream.of(
                // name, profile, ratings, expected outcome, a fragment the verdict must say
                Arguments.of("clear pass", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                        Fixtures.ratings("A", "82", "B", "78"), Verdict.Outcome.PASS, ""),
                Arguments.of("clear fail on the average", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                        Fixtures.ratings("A", "70", "B", "72"), Verdict.Outcome.FAIL, ""),
                // The case the catalog entry exists for: the average is fine, one subject is not.
                Arguments.of("passes the average, fails on the floor",
                        Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                        Fixtures.ratings("A", "95", "B", "59"), Verdict.Outcome.FAIL, ""),
                Arguments.of("exactly on the floor is not below it", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                        Fixtures.ratings("A", "95", "B", "60"), Verdict.Outcome.PASS, ""),
                Arguments.of("exactly on the pass mark passes", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                        Fixtures.ratings("A", "75", "B", "75"), Verdict.Outcome.PASS, ""),
                // Rounding boundary: 74.995 is below 75 unrounded, 75.00 at two places, half-up.
                Arguments.of("boundary 74.995 with no rounding", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                        Fixtures.ratings("A", "74.99", "B", "75.00"), Verdict.Outcome.FAIL, ""),
                Arguments.of("boundary 74.995 rounded to 2 places", Fixtures.twoSubject(2),
                        Fixtures.ratings("A", "74.99", "B", "75.00"), Verdict.Outcome.PASS, ""),
                Arguments.of("boundary 74.99 rounded to 2 places still fails", Fixtures.twoSubject(2),
                        Fixtures.ratings("A", "74.98", "B", "75.00"), Verdict.Outcome.FAIL, ""),
                Arguments.of("boundary 74.99 rounded to 0 places passes", Fixtures.twoSubject(0),
                        Fixtures.ratings("A", "74.98", "B", "75.00"), Verdict.Outcome.PASS, ""),
                // A profession the centre has not loaded must never read as a pass.
                Arguments.of("no rule profile loaded", null,
                        Fixtures.ratings("A", "99", "B", "99"), Verdict.Outcome.CANNOT_SCORE,
                        "No rule profile loaded"),
                Arguments.of("a subject has no rating", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                        Fixtures.ratings("A", "99"), Verdict.Outcome.CANNOT_SCORE,
                        "No rating recorded for B"),
                Arguments.of("no ratings at all", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                        Fixtures.ratings(), Verdict.Outcome.CANNOT_SCORE, "No rating recorded for A"),
                Arguments.of("a rating outside 0..100", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                        Fixtures.ratings("A", "101", "B", "80"), Verdict.Outcome.CANNOT_SCORE,
                        "is not between 0 and 100"),
                Arguments.of("uneven weighting, pass", Fixtures.weighted(),
                        Fixtures.ratings("W1", "80", "W2", "75", "W3", "70", "W4", "65"),
                        Verdict.Outcome.PASS, ""),
                // 60x40% + 80x30% + 85x20% + 90x10% = 24 + 24 + 17 + 9 = 74: the heaviest subject sinks
                // the average without tripping the floor, which a plain mean would hide.
                Arguments.of("uneven weighting, the heaviest subject sinks it", Fixtures.weighted(),
                        Fixtures.ratings("W1", "60", "W2", "80", "W3", "85", "W4", "90"),
                        Verdict.Outcome.FAIL, ""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void table(String name, RuleProfile profile, Map<String, BigDecimal> ratings,
               Verdict.Outcome expected, String mustSay) {
        Verdict v = Scorer.score(profile == null ? "nursing" : profile.id(), profile, ratings);
        assertEquals(expected, v.outcome(), name + ": " + v.findings());
        if (!mustSay.isEmpty()) {
            assertTrue(says(v, mustSay), name + ": expected a finding saying \"" + mustSay + "\", got "
                    + v.findings());
        }
        if (expected == Verdict.Outcome.CANNOT_SCORE) {
            assertNull(v.readiness(), name + ": an unscorable paper must carry no readiness number");
            assertFalse(v.releasable(), name + ": an unscorable paper must not be releasable");
            assertFalse(v.blockers().isEmpty(), name + ": an unscorable paper must name a blocker");
        }
    }

    // ---------- the arithmetic itself ----------

    @Test
    void weightedAverageIsExactDecimalArithmetic() {
        Verdict v = Scorer.score("weighted", Fixtures.weighted(),
                Fixtures.ratings("W1", "80.1", "W2", "75.2", "W3", "70.3", "W4", "65.4"));
        // 80.1*0.4 + 75.2*0.3 + 70.3*0.2 + 65.4*0.1 = 32.04 + 22.56 + 14.06 + 6.54 = 75.20
        assertEquals("75.2000", v.weightedAverage().toPlainString());
        assertEquals(Verdict.Outcome.PASS, v.outcome());
    }

    @Test
    void theBoundaryValueIsReportedUnroundedAndRounded() {
        Verdict v = Scorer.score("test", Fixtures.twoSubject(2), Fixtures.ratings("A", "74.99", "B", "75.00"));
        assertEquals("74.9950", v.weightedAverage().toPlainString(), "the unrounded average is shown as it is");
        assertEquals("75.00", v.comparedValue().toPlainString(), "and the rounded one is what decided it");
        assertTrue(v.averageMet());
    }

    @Test
    void everyVerdictCarriesTheRuleAndTheNumbers() {
        Verdict v = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                Fixtures.ratings("A", "95", "B", "59"));
        assertEquals(Verdict.Outcome.FAIL, v.outcome());
        assertTrue(v.averageMet(), "the average on its own was met");
        assertEquals(List.of("B"), v.belowFloor());
        assertTrue(v.readiness().band().contains("below the floor of 60%"),
                "the band must name the rule that decided it: " + v.readiness().band());
        assertTrue(v.rules().stream().anyMatch(r -> r.contains("No subject rated below 60%")),
                "the rules applied must be listed: " + v.rules());
        assertTrue(v.rules().stream().allMatch(r -> r.contains(Fixtures.SRC)),
                "each rule must carry its issuance: " + v.rules());
        assertEquals(2, v.lines().size());
        Verdict.Line b = v.lines().get(1);
        assertEquals("29.5000", b.contribution().toPlainString(), "59 x 50% = 29.5 points of the average");
        assertEquals("8.0000", b.shortfall().toPlainString(), "(75 - 59) x 50% = 8 points lost here");
        assertTrue(b.belowFloor());
    }

    @Test
    void aSubjectAtOrAboveThePassMarkCostsNothing() {
        Verdict v = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                Fixtures.ratings("A", "95", "B", "60"));
        assertEquals("0.0000", v.lines().get(0).shortfall().toPlainString());
        assertEquals("7.5000", v.lines().get(1).shortfall().toPlainString());
    }

    // ---------- the profile has to be sound before it scores ----------

    @Test
    void anIncompleteProfileCannotScore() {
        RuleProfile p = new RuleProfile("half", "Half-entered", "", Fixtures.fig("75", Fixtures.SRC),
                Figure.NONE, RuleProfile.NO_ROUNDING, Fixtures.fig(null, Fixtures.SRC), false, "", "",
                List.of(new Subject("A", "Subject A", Figure.NONE, 0)), "");
        Verdict v = Scorer.score("half", p, Fixtures.ratings("A", "99"));
        assertEquals(Verdict.Outcome.CANNOT_SCORE, v.outcome());
        assertTrue(says(v, "has no weight"), v.findings().toString());
    }

    @Test
    void weightsThatDoNotAddToAHundredCannotScore() {
        RuleProfile p = new RuleProfile("lopsided", "Lopsided", "", Fixtures.fig("75", Fixtures.SRC),
                Fixtures.fig("60", Fixtures.SRC), RuleProfile.NO_ROUNDING, Fixtures.fig(null, Fixtures.SRC),
                true, "R", "2026-12-15",
                List.of(new Subject("A", "A", Fixtures.fig("50", Fixtures.SRC), 0),
                        new Subject("B", "B", Fixtures.fig("40", Fixtures.SRC), 0)), "");
        Verdict v = Scorer.score("lopsided", p, Fixtures.ratings("A", "80", "B", "80"));
        assertEquals(Verdict.Outcome.CANNOT_SCORE, v.outcome());
        assertTrue(says(v, "add up to 90%"), v.findings().toString());
    }

    @Test
    void aRatingForAnUnknownSubjectIsReportedAndLeftOut() {
        Verdict v = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                Fixtures.ratings("A", "80", "B", "80", "ZZ", "10"));
        assertEquals(Verdict.Outcome.PASS, v.outcome());
        assertEquals("80.0000", v.weightedAverage().toPlainString());
        assertTrue(v.findings().stream().anyMatch(f -> f.severity() == Finding.Severity.WARNING
                && f.message().contains("\"ZZ\"")), v.findings().toString());
    }

    @Test
    void ratingsMatchSubjectCodesIgnoringCase() {
        Verdict v = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                Fixtures.ratings("a", "80", "b", "80"));
        assertEquals(Verdict.Outcome.PASS, v.outcome());
        assertTrue(v.findings().isEmpty(), v.findings().toString());
    }

    // ---------- the DRAFT gate ----------

    @Test
    void anUnconfirmedProfileStampsEveryVerdictDraft() {
        RuleProfile confirmed = Fixtures.twoSubject(RuleProfile.NO_ROUNDING);
        RuleProfile unconfirmed = new RuleProfile(confirmed.id(), confirmed.profession(), confirmed.board(),
                confirmed.passMark(), confirmed.floor(), confirmed.roundTo(), confirmed.rounding(),
                false, "", "", confirmed.subjects(), "");
        Verdict v = Scorer.score("test", unconfirmed, Fixtures.ratings("A", "90", "B", "90"));
        assertEquals(Verdict.Outcome.PASS, v.outcome());
        assertTrue(v.draft());
        assertFalse(v.releasable(), "a draft verdict must not be releasable to a candidate");
        assertTrue(says(v, "cannot be released"), v.findings().toString());
    }

    @Test
    void anUnsourcedFigureStampsEveryVerdictDraft() {
        RuleProfile p = new RuleProfile("unsourced", "Unsourced", "", Figure.of("75", ""),
                Fixtures.fig("60", Fixtures.SRC), RuleProfile.NO_ROUNDING, Fixtures.fig(null, Fixtures.SRC),
                true, "R", "2026-12-15",
                List.of(new Subject("A", "A", Fixtures.fig("100", Fixtures.SRC), 0)), "");
        Verdict v = Scorer.score("unsourced", p, Fixtures.ratings("A", "90"));
        assertEquals(Verdict.Outcome.PASS, v.outcome());
        assertTrue(v.draft());
        assertTrue(says(v, "names no issuance"), v.findings().toString());
        assertTrue(v.rules().stream().anyMatch(r -> r.contains("NO ISSUANCE NAMED")),
                "the rule list must say the figure is unverified: " + v.rules());
    }

    @Test
    void aConfirmedFullySourcedProfileReleases() {
        Verdict v = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                Fixtures.ratings("A", "90", "B", "90"));
        assertFalse(v.draft());
        assertTrue(v.releasable());
        assertTrue(v.findings().isEmpty(), v.findings().toString());
    }

    @Test
    void cannotScoreIsNeverAPass() {
        for (Verdict v : List.of(
                Scorer.score("nursing", null, Fixtures.ratings("A", "100")),
                Scorer.score("test", Fixtures.twoSubject(2), Fixtures.ratings("A", "100")))) {
            assertNotEquals(Verdict.Outcome.PASS, v.outcome());
            assertFalse(v.scored());
        }
    }

    // ---------- what follows an average met with a subject below the floor ----------

    @Test
    void withoutARetakeRuleTheVerdictClaimsNoNextStep() {
        Verdict v = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING), Fixtures.ratings("A", "95", "B", "59"));
        assertEquals(Verdict.Outcome.FAIL, v.outcome());
        assertTrue(v.band().contains("would not pass"), v.band());
        assertTrue(v.band().contains("records no rule for what follows"), v.band());
        assertFalse(v.band().contains("disqualif"), v.band());
    }

    @Test
    void aRetakeRuleNamesTheSubjectsToRetakeAndTheMarkNeeded() {
        RuleProfile p = Fixtures.withRetake("80", "2", "Deferred: retake once within two years.");
        Verdict v = Scorer.score(p.id(), p, Fixtures.ratings("A", "95", "B", "90", "C", "55"));
        assertEquals(Verdict.Outcome.FAIL, v.outcome(), "the first sitting still does not pass");
        assertTrue(v.band().contains("retake only C, needing at least 80% in it"), v.band());
        assertTrue(v.band().contains("Deferred: retake once within two years."), v.band());
        assertTrue(v.rules().stream().anyMatch(r -> r.contains("needs at least 80%")), v.rules().toString());
    }

    @Test
    void moreSubjectsBelowTheFloorThanMayBeRetakenFailsTheWholeExamination() {
        // pass mark 50 so the average is met with up to three subjects at 59
        RuleProfile wide = new RuleProfile("wide", "Wide", "", Fixtures.fig("50", Fixtures.SRC),
                Fixtures.fig("60", Fixtures.SRC), RuleProfile.NO_ROUNDING, Fixtures.fig(null, Fixtures.SRC), true,
                "R", "2026-12-15", List.of(new Subject("A", "", Fixtures.fig("40", Fixtures.SRC), 1),
                        new Subject("B", "", Fixtures.fig("20", Fixtures.SRC), 1),
                        new Subject("C", "", Fixtures.fig("20", Fixtures.SRC), 1),
                        new Subject("D", "", Fixtures.fig("20", Fixtures.SRC), 1)), "",
                new Retake(Fixtures.fig("80", Fixtures.SRC), Fixtures.fig("2", Fixtures.SRC), ""));
        Verdict twoBelow = Scorer.score("wide", wide, Fixtures.ratings("A", "100", "B", "59", "C", "59", "D", "90"));
        assertTrue(twoBelow.band().contains("retake only B, C"), twoBelow.band());
        Verdict threeBelow = Scorer.score("wide", wide, Fixtures.ratings("A", "100", "B", "59", "C", "59", "D", "59"));
        assertEquals(Verdict.Outcome.FAIL, threeBelow.outcome());
        assertTrue(threeBelow.band().contains("failing the whole examination"), threeBelow.band());
        assertFalse(threeBelow.band().contains("retake only"), threeBelow.band());
    }

    @Test
    void aRetakePaperIsScoredAgainstTheRetakeMarkOnTheBoundary() {
        RuleProfile p = Fixtures.withRetake("80", "2", "Else all subjects are retaken.");
        Verdict at = Scorer.scoreRetake(p.id(), p, Fixtures.ratings("C", "80"));
        assertEquals(Verdict.Outcome.PASS, at.outcome(), at.findings().toString());
        assertTrue(at.retake());
        assertNull(at.weightedAverage());
        assertNull(at.readiness());
        Verdict under = Scorer.scoreRetake(p.id(), p, Fixtures.ratings("C", "79.99"));
        assertEquals(Verdict.Outcome.FAIL, under.outcome(), "79.99 is under a retake mark of 80, though it clears 75");
        assertEquals(List.of("C"), under.belowFloor());
        assertTrue(under.band().contains("Else all subjects are retaken."), under.band());
        Verdict nursingStyle = Scorer.scoreRetake(p.id(), Fixtures.withRetake("75", null, ""), Fixtures.ratings("C", "75"));
        assertEquals(Verdict.Outcome.PASS, nursingStyle.outcome());
        assertEquals(Verdict.Outcome.FAIL,
                Scorer.scoreRetake(p.id(), Fixtures.withRetake("75", null, ""), Fixtures.ratings("C", "74.99")).outcome());
    }

    @Test
    void aRetakePaperCannotBeScoredWithoutTheRuleOrWithTooManyOrUnknownSubjects() {
        Verdict noRule = Scorer.scoreRetake("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING), Fixtures.ratings("B", "90"));
        assertEquals(Verdict.Outcome.CANNOT_SCORE, noRule.outcome());
        assertTrue(says(noRule, "holds no pass mark for a retaken subject"));
        RuleProfile p = Fixtures.withRetake("80", "2", "");
        assertEquals(Verdict.Outcome.CANNOT_SCORE,
                Scorer.scoreRetake(p.id(), p, Fixtures.ratings("A", "90", "B", "90", "C", "90")).outcome());
        assertTrue(says(Scorer.scoreRetake(p.id(), p, Fixtures.ratings("Z", "90")), "not a subject"));
        assertTrue(says(Scorer.scoreRetake(p.id(), p, Fixtures.ratings()), "needs a rating for each subject"));
    }

    @Test
    void anUnsourcedRetakeMarkKeepsTheVerdictDraft() {
        RuleProfile p = new RuleProfile("u", "U", "", Fixtures.fig("75", Fixtures.SRC), Fixtures.fig("60", Fixtures.SRC),
                RuleProfile.NO_ROUNDING, Fixtures.fig(null, Fixtures.SRC), true, "R", "2026-12-15",
                List.of(new Subject("A", "", Fixtures.fig("100", Fixtures.SRC), 1)), "",
                new Retake(Figure.of("80", ""), Figure.NONE, ""));
        assertTrue(p.unsourced().contains("pass mark for a retaken subject"));
        assertTrue(Scorer.scoreRetake("u", p, Fixtures.ratings("A", "90")).draft());
    }

    @Test
    void aSittingIsScoredTheWayItWasSat() {
        RuleProfile p = Fixtures.withRetake("80", "2", "");
        Sitting full = new Sitting("S1", "C1", p.id(), "Mock", java.time.LocalDate.of(2026, 12, 1), null,
                Fixtures.ratings("A", "95", "B", "90", "C", "55"), "manual", Sitting.Actual.UNKNOWN, null, "");
        assertFalse(full.retake(), "a sitting made the old way is a full paper");
        assertFalse(Scorer.score(p, full).retake());
        Sitting retake = new Sitting("S2", "C1", p.id(), "Retake", java.time.LocalDate.of(2026, 12, 1), null,
                Fixtures.ratings("C", "85"), "manual", Sitting.Actual.UNKNOWN, null, "", true);
        assertEquals(Verdict.Outcome.PASS, Scorer.score(p, retake).outcome());
    }
}
