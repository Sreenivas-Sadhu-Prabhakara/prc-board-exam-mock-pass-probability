package openmsme.prc.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class BankTest {

    private static Item item(String id, String subject, int answer) {
        return new Item(id, subject, "Question " + id, List.of("one", "two", "three"), answer,
                "the centre's own item writer", "");
    }

    private static Bank bank(int perSubject) {
        List<Item> items = new ArrayList<>();
        for (String s : List.of("A", "B")) {
            for (int i = 1; i <= perSubject; i++) {
                items.add(item(s + i, s, i % 3));
            }
        }
        return new Bank(items, List.of(), "test");
    }

    @Test
    void anEmptyBankIsReportedAsEmptyNotAsFine() {
        Bank.Paper p = Bank.empty("none").draw(Fixtures.twoSubject(0), 1);
        assertFalse(p.deliverable());
        assertTrue(p.findings().get(0).message().contains("No question bank has been imported"),
                p.findings().toString());
    }

    @Test
    void aSubjectWithNoItemsBlocksTheDraw() {
        Bank b = new Bank(List.of(item("A1", "A", 0)), List.of(), "test");
        Bank.Paper p = b.draw(Fixtures.twoSubject(0), 7);
        assertFalse(p.deliverable());
        assertTrue(p.findings().stream().anyMatch(f -> f.severity() == Finding.Severity.BLOCKER
                && f.message().contains("no items for subject B")), p.findings().toString());
    }

    @Test
    void aShortSubjectWarnsAndServesWhatThereIs() {
        Bank.Paper p = bank(4).draw(Fixtures.twoSubject(0), 7);
        assertTrue(p.deliverable());
        assertEquals(8, p.items().size());
        assertTrue(p.findings().stream().allMatch(f -> f.severity() == Finding.Severity.WARNING));
        assertTrue(p.findings().stream().anyMatch(f -> f.message().contains("asks for 10 questions but the"
                + " bank holds only 4")), p.findings().toString());
    }

    @Test
    void theSameSeedDrawsTheSamePaper() {
        Bank b = bank(30);
        assertEquals(ids(b.draw(Fixtures.twoSubject(0), 42)), ids(b.draw(Fixtures.twoSubject(0), 42)));
        assertFalse(ids(b.draw(Fixtures.twoSubject(0), 42)).equals(ids(b.draw(Fixtures.twoSubject(0), 43))),
                "a different seed should draw a different paper");
    }

    private static List<String> ids(Bank.Paper p) {
        List<String> out = new ArrayList<>();
        p.items().forEach(i -> out.add(i.id()));
        return out;
    }

    @Test
    void aSubjectSetToZeroQuestionsWarnsBecauseItWillNotBeRated() {
        RuleProfile p = new RuleProfile("z", "Z", "", Fixtures.fig("75", "s"), Fixtures.fig("60", "s"),
                0, Fixtures.fig(null, "s"), true, "R", "2026-12-15",
                List.of(new Subject("A", "A", Fixtures.fig("100", "s"), 0)), "");
        Bank.Paper paper = bank(5).draw(p, 1);
        assertTrue(paper.findings().stream().anyMatch(f -> f.message().contains("set to draw 0 questions")),
                paper.findings().toString());
    }

    @Test
    void ratingsAreCorrectOverServedAsAnExactDecimal() {
        List<Item> served = List.of(item("A1", "A", 0), item("A2", "A", 1), item("A3", "A", 2),
                item("B1", "B", 0));
        Map<String, Integer> answers = new LinkedHashMap<>();
        answers.put("A1", 0);   // right
        answers.put("A2", 2);   // wrong
        answers.put("B1", 0);   // right
        // A3 unanswered: wrong, as on a board paper
        Map<String, BigDecimal> ratings = Bank.ratings(served, answers);
        assertEquals("33.33", ratings.get("A").toPlainString(), "1 of 3, to two places, half-up");
        assertEquals("100.00", ratings.get("B").toPlainString());
    }

    @Test
    void aSubjectWithNoServedItemGetsNoRatingRatherThanAZero() {
        Map<String, BigDecimal> ratings = Bank.ratings(List.of(item("A1", "A", 0)), Map.of("A1", 0));
        assertEquals(List.of("A"), new ArrayList<>(ratings.keySet()));
        // and the scorer must then refuse the paper rather than call the gap a zero
        Verdict v = Scorer.score("test", Fixtures.twoSubject(0), ratings);
        assertEquals(Verdict.Outcome.CANNOT_SCORE, v.outcome());
    }

    @Test
    void aBadItemIsRefusedWithAReasonRatherThanLoaded() {
        assertThrows(IllegalArgumentException.class, () -> new Item("x", "A", "stem", List.of("only one"), 0,
                "src", ""));
        assertThrows(IllegalArgumentException.class, () -> new Item("x", "A", "stem", List.of("a", "b"), 5,
                "src", ""));
        assertThrows(IllegalArgumentException.class, () -> new Item("x", "", "stem", List.of("a", "b"), 0,
                "src", ""));
    }

    @Test
    void countsBySubjectAreReportedSoAnOperatorCanSeeTheGaps() {
        assertEquals(Map.of("a", 3, "b", 3), bank(3).countsBySubject());
    }
}
