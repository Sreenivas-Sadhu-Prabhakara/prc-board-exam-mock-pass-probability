package openmsme.prc.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

/** The timer. The paper closes on the server's clock, not the browser's. */
class AttemptTest {

    private static final Instant START = Instant.parse("2026-12-15T01:00:00Z");

    private static Attempt attempt(int minutes) {
        return new Attempt("A1", "C1", "test", minutes, 1, START, List.of("Q1", "Q2"));
    }

    @Test
    void answersInsideTheLimitAreKept() {
        Attempt a = attempt(60);
        a.answer("Q1", 2, START.plusSeconds(10));
        assertEquals(2, a.answers().get("Q1"));
        assertEquals(1, a.answered());
        assertEquals(3540, a.remainingSeconds(START.plusSeconds(60)));
    }

    @Test
    void anAnswerAfterTheDeadlineIsRefusedAndCounted() {
        Attempt a = attempt(30);
        Instant late = START.plusSeconds(30 * 60 + 1);
        assertTrue(a.expired(late));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> a.answer("Q1", 1, late));
        assertTrue(e.getMessage().contains("30-minute limit ran out"), e.getMessage());
        assertEquals(1, a.lateRefused());
        assertTrue(a.answers().isEmpty(), "nothing is recorded from a refused answer");
    }

    @Test
    void theDeadlineItselfIsAlreadyClosed() {
        Attempt a = attempt(30);
        assertTrue(a.expired(START.plusSeconds(30 * 60)));
        assertEquals(0, a.remainingSeconds(START.plusSeconds(30 * 60 + 500)));
    }

    @Test
    void aQuestionNotOnThePaperIsRefused() {
        Attempt a = attempt(60);
        assertThrows(IllegalArgumentException.class, () -> a.answer("Q9", 0, START.plusSeconds(1)));
    }

    @Test
    void answersCloseOnSubmissionAndTheSittingIsLinked() {
        Attempt a = attempt(60);
        a.answer("Q1", 0, START.plusSeconds(5));
        a.submit(START.plusSeconds(10), "S1");
        assertTrue(a.submitted());
        assertEquals("S1", a.sittingId());
        assertThrows(IllegalStateException.class, () -> a.answer("Q2", 1, START.plusSeconds(11)));
        assertThrows(IllegalStateException.class, () -> a.submit(START.plusSeconds(12), "S2"));
    }

    @Test
    void clearingAnAnswerRemovesIt() {
        Attempt a = attempt(60);
        a.answer("Q1", 0, START.plusSeconds(1));
        a.answer("Q1", null, START.plusSeconds(2));
        assertFalse(a.answers().containsKey("Q1"));
    }

    @Test
    void anImpossiblePaperIsRefusedAtTheStart() {
        assertThrows(IllegalArgumentException.class,
                () -> new Attempt("A", "C1", "test", 0, 1, START, List.of("Q1")));
        assertThrows(IllegalArgumentException.class,
                () -> new Attempt("A", "C1", "test", 60, 1, START, List.of()));
    }
}
