package openmsme.prc.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The imported question bank. Empty until the review centre imports its own
 * file; an empty bank is reported as empty, never as a bank with nothing wrong
 * with it.
 *
 * <p>{@code rejected} holds one line for every item the import refused, so a
 * bad file is never silently a smaller bank.
 */
public final class Bank {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final List<Item> items;
    private final List<String> rejected;
    private final String origin;

    public Bank(List<Item> items, List<String> rejected, String origin) {
        this.items = Collections.unmodifiableList(List.copyOf(items == null ? List.of() : items));
        this.rejected = Collections.unmodifiableList(List.copyOf(rejected == null ? List.of() : rejected));
        this.origin = origin == null ? "" : origin;
    }

    public static Bank empty(String origin) {
        return new Bank(List.of(), List.of(), origin);
    }

    public List<Item> items() {
        return items;
    }

    public List<String> rejected() {
        return rejected;
    }

    public String origin() {
        return origin;
    }

    public int size() {
        return items.size();
    }

    public Item item(String id) {
        for (Item i : items) {
            if (i.id().equals(id)) {
                return i;
            }
        }
        return null;
    }

    /** How many items the bank holds per subject code. */
    public Map<String, Integer> countsBySubject() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Item i : items) {
            out.merge(i.subjectCode().toLowerCase(), 1, Integer::sum);
        }
        return out;
    }

    /** A drawn paper: the items served, in order, and everything wrong with the draw. */
    public record Paper(List<Item> items, List<Finding> findings) {
        public boolean deliverable() {
            return findings.stream().noneMatch(f -> f.severity() == Finding.Severity.BLOCKER);
        }
    }

    /**
     * Draws a paper for a profile: for each subject, up to the subject's
     * {@code items} questions, shuffled from {@code seed} so the same seed
     * always draws the same paper.
     */
    public Paper draw(RuleProfile profile, long seed) {
        List<Item> out = new ArrayList<>();
        List<Finding> findings = new ArrayList<>();
        if (items.isEmpty()) {
            findings.add(Finding.blocker("No question bank has been imported, so no mock paper can be"
                    + " delivered. Import the review centre's own bank, or enter subject ratings by hand."));
        }
        int n = 0;
        for (Subject s : profile.subjects()) {
            List<Item> pool = new ArrayList<>();
            for (Item i : items) {
                if (i.subjectCode().equalsIgnoreCase(s.code())) {
                    pool.add(i);
                }
            }
            if (s.items() == 0) {
                findings.add(Finding.warning("Subject " + s.code() + " is set to draw 0 questions, so a"
                        + " delivered paper will produce no rating for it and cannot be scored."
                        + " Set its question count in the rule profile."));
                continue;
            }
            Collections.shuffle(pool, new Random(seed + 31L * n++));
            if (pool.isEmpty()) {
                findings.add(Finding.blocker("The question bank holds no items for subject " + s.code()
                        + " (" + s.name() + "), which carries " + s.weightPercent().text()
                        + "% of the general average."));
            } else if (pool.size() < s.items()) {
                findings.add(Finding.warning("Subject " + s.code() + " asks for " + s.items()
                        + " questions but the bank holds only " + pool.size()
                        + "; the paper serves what there is and the rating is out of " + pool.size() + "."));
            }
            out.addAll(pool.subList(0, Math.min(s.items(), pool.size())));
        }
        return new Paper(Collections.unmodifiableList(out), Collections.unmodifiableList(findings));
    }

    /**
     * Turns the answers to a served paper into one rating per subject:
     * correct / served x 100, to two decimal places, half-up. A subject with no
     * served item gets no rating at all, so the scorer refuses the paper rather
     * than treating the gap as a zero.
     */
    public static Map<String, BigDecimal> ratings(List<Item> served, Map<String, Integer> answers) {
        Map<String, int[]> tally = new LinkedHashMap<>();
        for (Item i : served) {
            int[] t = tally.computeIfAbsent(i.subjectCode(), k -> new int[2]);
            t[0]++;
            if (i.correct(answers.get(i.id()))) {
                t[1]++;
            }
        }
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (Map.Entry<String, int[]> e : tally.entrySet()) {
            int servedCount = e.getValue()[0];
            int correct = e.getValue()[1];
            out.put(e.getKey(), new BigDecimal(correct).multiply(HUNDRED)
                    .divide(new BigDecimal(servedCount), 2, RoundingMode.HALF_UP));
        }
        return out;
    }
}
