package openmsme.prc.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class RegisterTest {

    private static final Instant NOW = Instant.parse("2026-12-15T02:00:00Z");

    private Register seeded() {
        Register r = new Register();
        r.addCandidate("A Candidate", "test", "");
        r.record("C1", "Mock 1", LocalDate.of(2026, 11, 1), Fixtures.ratings("A", "70", "B", "70"), NOW, "manual");
        r.record("C1", "Mock 2", LocalDate.of(2026, 12, 1), Fixtures.ratings("A", "80", "B", "80"), NOW, "manual");
        return r;
    }

    @Test
    void sittingsComeBackOldestFirst() {
        List<Sitting> mine = seeded().sittingsFor("C1");
        assertEquals(List.of("Mock 1", "Mock 2"), List.of(mine.get(0).label(), mine.get(1).label()));
    }

    @Test
    void theDateSatAndTheTimeRecordedAreSeparateFields() {
        Sitting s = seeded().sitting("S1");
        assertEquals(LocalDate.of(2026, 11, 1), s.takenOn());
        assertEquals(NOW, s.recordedAt());
    }

    @Test
    void aMockDatedInTheFutureIsRefused() {
        Register r = seeded();
        assertThrows(IllegalArgumentException.class, () -> r.record("C1", "Mock 3",
                LocalDate.now().plusDays(2), Fixtures.ratings("A", "80", "B", "80"), Instant.now(), "manual"));
    }

    @Test
    void onlyTheRealOutcomeCanBeFilledInLater() {
        Register r = seeded();
        Sitting s = r.setActual("S1", Sitting.Actual.PASSED, LocalDate.of(2026, 12, 10), "board result");
        assertEquals(Sitting.Actual.PASSED, s.actual());
        assertEquals(Fixtures.ratings("A", "70", "B", "70"), s.ratings(), "the ratings are untouched");
        assertThrows(UnsupportedOperationException.class, () -> s.ratings().put("A", null));
    }

    @Test
    void deletingACandidateRemovesEverythingAboutThem() {
        Register r = seeded();
        r.start("C1", 30, 1, NOW, List.of("Q1"));
        r.deleteCandidate("C1");
        assertTrue(r.sittings().isEmpty());
        assertTrue(r.attempts().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> r.candidate("C1"));
    }

    @Test
    void oneOpenPaperPerCandidateAtATime() {
        Register r = seeded();
        r.start("C1", 30, 1, NOW, List.of("Q1"));
        assertThrows(IllegalStateException.class, () -> r.start("C1", 30, 2, NOW, List.of("Q1")));
        r.attempt("A1").submit(NOW, "S3");
        r.start("C1", 30, 3, NOW, List.of("Q1"));
    }

    @Test
    void aMissingRecordIsAnErrorNotAnEmptyAnswer() {
        Register r = new Register();
        assertThrows(IllegalArgumentException.class, () -> r.candidate("C9"));
        assertThrows(IllegalArgumentException.class, () -> r.sitting("S9"));
        assertThrows(IllegalArgumentException.class, () -> r.attempt("A9"));
    }

    @Test
    void aCandidateNeedsANameAndAProfession() {
        Register r = new Register();
        assertThrows(IllegalArgumentException.class, () -> r.addCandidate("", "test", ""));
        assertThrows(IllegalArgumentException.class, () -> r.addCandidate("Name", "", ""));
    }
}
