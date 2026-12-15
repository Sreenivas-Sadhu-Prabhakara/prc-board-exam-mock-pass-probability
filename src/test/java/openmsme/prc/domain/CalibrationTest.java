package openmsme.prc.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The observed counts. This is the honest substitute for a pass probability, so
 * the tests pin that it stays counts and keeps saying how little it means.
 */
class CalibrationTest {

    private static final Instant NOW = Instant.parse("2026-12-15T02:00:00Z");

    private static Sitting sitting(String id, String a, String b, Sitting.Actual actual) {
        return new Sitting(id, "C1", "test", "Mock", LocalDate.of(2026, 11, 1), NOW,
                Fixtures.ratings("A", a, "B", b), "manual", actual, null, "");
    }

    @Test
    void withNothingRecordedItSaysNothingIsCalibrated() {
        Calibration c = Calibration.of(Fixtures.twoSubject(0), List.of());
        assertEquals(0, c.withOutcome());
        assertTrue(c.note().contains("Nothing in this tool is calibrated"), c.note());
    }

    @Test
    void itCountsTheFourCellsAndFlagsTooFew() {
        List<Sitting> all = List.of(
                sitting("S1", "90", "90", Sitting.Actual.PASSED),   // mock pass, PRC pass
                sitting("S2", "90", "90", Sitting.Actual.FAILED),   // mock pass, PRC fail
                sitting("S3", "50", "50", Sitting.Actual.PASSED),   // mock fail, PRC pass
                sitting("S4", "50", "50", Sitting.Actual.FAILED),   // mock fail, PRC fail
                sitting("S5", "50", "50", Sitting.Actual.UNKNOWN));
        Calibration c = Calibration.of(Fixtures.twoSubject(0), all);
        assertEquals(4, c.withOutcome());
        assertEquals(1, c.awaitingOutcome());
        assertEquals(1, c.mockPassPrcPass());
        assertEquals(1, c.mockPassPrcFail());
        assertEquals(1, c.mockFailPrcPass());
        assertEquals(1, c.mockFailPrcFail());
        assertTrue(c.withOutcome() < Calibration.TOO_FEW);
        assertTrue(c.note().contains("far too few to calibrate"), c.note());
    }

    @Test
    void aSittingThatCannotBeScoredIsCountedSeparatelyNotAsAFail() {
        Sitting broken = new Sitting("S1", "C1", "test", "Mock", LocalDate.of(2026, 11, 1), NOW,
                Fixtures.ratings("A", "90"), "manual", Sitting.Actual.PASSED, null, "");
        Calibration c = Calibration.of(Fixtures.twoSubject(0), List.of(broken));
        assertEquals(0, c.withOutcome());
        assertEquals(1, c.unscorable());
        assertTrue(c.note().contains("could not be scored"), c.note());
    }

    @Test
    void sittingsOfAnotherProfileAreNotCounted() {
        Sitting other = new Sitting("S1", "C1", "elsewhere", "Mock", LocalDate.of(2026, 11, 1), NOW,
                Fixtures.ratings("A", "90", "B", "90"), "manual", Sitting.Actual.PASSED, null, "");
        assertEquals(0, Calibration.of(Fixtures.twoSubject(0), List.of(other)).withOutcome());
    }

    @Test
    void pastTheThresholdItStillRefusesToPublishAProbability() {
        List<Sitting> all = new ArrayList<>();
        for (int i = 0; i < Calibration.TOO_FEW; i++) {
            all.add(sitting("S" + i, "90", "90", Sitting.Actual.PASSED));
        }
        Calibration c = Calibration.of(Fixtures.twoSubject(0), all);
        assertEquals(Calibration.TOO_FEW, c.withOutcome());
        assertTrue(c.note().contains("Still raw counts"), c.note());
        assertTrue(c.note().contains("publishes no probability"), c.note());
    }
}
