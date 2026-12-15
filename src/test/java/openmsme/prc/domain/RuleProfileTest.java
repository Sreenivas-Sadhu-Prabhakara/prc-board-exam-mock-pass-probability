package openmsme.prc.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class RuleProfileTest {

    @Test
    void anEmptyProfileNamesEverythingItIsMissing() {
        RuleProfile p = new RuleProfile("cpa", "Accountancy", "Board", Figure.NONE, Figure.NONE,
                RuleProfile.NO_ROUNDING, Figure.NONE, false, "", "", List.of(), "");
        assertFalse(p.complete());
        assertEquals(List.of("no general average (pass mark) has been entered", "no subjects have been entered"),
                p.problems());
        assertTrue(p.draft());
    }

    @Test
    void unsourcedListsOnlyFiguresThatWereActuallySupplied() {
        RuleProfile p = new RuleProfile("x", "X", "", Figure.of("75", ""), Figure.NONE,
                RuleProfile.NO_ROUNDING, Figure.NONE, true, "R", "2026-12-15",
                List.of(new Subject("A", "A", Figure.of("100", ""), 0)), "");
        assertEquals(List.of("general average (pass mark)",
                "rounding used when the average meets the pass mark", "weight of A (A)"), p.unsourced());
    }

    @Test
    void theRoundingRuleIsStatedInWords() {
        assertTrue(Fixtures.twoSubject(RuleProfile.NO_ROUNDING).roundingRule().contains("unrounded"));
        assertTrue(Fixtures.twoSubject(2).roundingRule().contains("2 decimal places"));
        assertTrue(Fixtures.twoSubject(1).roundingRule().contains("1 decimal place"));
    }

    @Test
    void weightTotalIgnoresSubjectsWithNoWeight() {
        RuleProfile p = new RuleProfile("x", "X", "", Figure.of("75", "s"), Figure.NONE, 0, Figure.of(null, "s"),
                false, "", "", List.of(new Subject("A", "A", Figure.of("60", "s"), 0),
                new Subject("B", "B", Figure.NONE, 0)), "");
        assertEquals("60", p.weightTotal().stripTrailingZeros().toPlainString());
        assertTrue(p.problems().contains("subject B (B) has no weight"));
    }

    @Test
    void badInputIsRefusedRatherThanStored() {
        assertThrows(IllegalArgumentException.class, () -> new Subject("has space", "x", Figure.NONE, 0));
        assertThrows(IllegalArgumentException.class, () -> new Subject("A", "x", Figure.NONE, -1));
        assertThrows(IllegalArgumentException.class, () -> new RuleProfile("Has Caps!", "x", "", Figure.NONE,
                Figure.NONE, 0, Figure.NONE, false, "", "", List.of(), ""));
        assertThrows(IllegalArgumentException.class, () -> new RuleProfile("x", "x", "", Figure.NONE,
                Figure.NONE, 9, Figure.NONE, false, "", "", List.of(), ""));
        assertThrows(IllegalArgumentException.class, () -> new RuleProfile("x", "x", "", Figure.NONE,
                Figure.NONE, 0, Figure.NONE, false, "", "",
                List.of(new Subject("A", "A", Figure.NONE, 0), new Subject("a", "A again", Figure.NONE, 0)), ""));
    }

    @Test
    void aPassMarkOutsideTheScaleIsAProblem() {
        RuleProfile p = new RuleProfile("x", "X", "", Figure.of("175", "s"), Figure.of("-1", "s"),
                0, Figure.of(null, "s"), false, "", "",
                List.of(new Subject("A", "A", Figure.of("100", "s"), 0)), "");
        assertTrue(p.problems().contains("the pass mark 175 is not between 0 and 100"));
        assertTrue(p.problems().contains("the no-grade-below floor -1 is not between 0 and 100"));
    }
}
