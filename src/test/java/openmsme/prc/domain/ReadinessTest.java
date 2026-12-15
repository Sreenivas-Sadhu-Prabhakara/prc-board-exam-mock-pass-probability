package openmsme.prc.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The readiness index. It is arithmetic the page shows in full; these tests pin
 * the arithmetic so it can never quietly become something that looks like a
 * probability.
 */
class ReadinessTest {

    @Test
    void theIndexIsTheAverageAgainstThePassMark() {
        Verdict v = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                Fixtures.ratings("A", "60", "B", "60"));
        // 60 / 75 x 100 = 80, no subject below the floor of 60
        assertEquals("80.0", v.readiness().base().toPlainString());
        assertEquals("0.0", v.readiness().floorGap().toPlainString());
        assertEquals("80.0", v.readiness().index().toPlainString());
    }

    @Test
    void theIndexIsCappedAtAHundredAndNeverNegative() {
        Verdict high = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                Fixtures.ratings("A", "100", "B", "100"));
        assertEquals("100.0", high.readiness().index().toPlainString());

        Verdict low = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                Fixtures.ratings("A", "0", "B", "0"));
        assertEquals("0.0", low.readiness().index().toPlainString());
    }

    @Test
    void aSubjectUnderTheFloorCostsTheIndexItsWeightedShortfall() {
        Verdict v = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                Fixtures.ratings("A", "90", "B", "50"));
        // average 70 -> base 70/75x100 = 93.3333; floor gap (60-50) x 50% = 5
        assertEquals("93.3", v.readiness().base().toPlainString());
        assertEquals("5.0", v.readiness().floorGap().toPlainString());
        assertEquals("88.3", v.readiness().index().toPlainString());
    }

    @Test
    void theFormulaIsCarriedWithTheNumberAndSaysItIsNotAProbability() {
        Verdict v = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                Fixtures.ratings("A", "80", "B", "80"));
        String f = v.readiness().formula();
        assertTrue(f.contains("weighted average 80.0000"), f);
        assertTrue(f.contains("pass mark 75"), f);
        assertTrue(f.contains("Not a probability, not calibrated"), f);
    }

    @Test
    void aClampedIndexSaysItWasClamped() {
        Verdict v = Scorer.score("test", Fixtures.twoSubject(RuleProfile.NO_ROUNDING),
                Fixtures.ratings("A", "20", "B", "0"));
        // base 13.3, floor shortfall (60-20)x50% + (60-0)x50% = 20 + 30 = 50 -> -36.7, clamped to 0
        assertEquals("0.0", v.readiness().index().toPlainString());
        assertTrue(v.readiness().formula().contains("clamped to 0.0"), v.readiness().formula());
    }
}
