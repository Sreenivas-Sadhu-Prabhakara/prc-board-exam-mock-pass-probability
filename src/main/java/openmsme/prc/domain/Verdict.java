package openmsme.prc.domain;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

/**
 * The result of scoring one mock paper under one rule profile.
 *
 * <p>A verdict always carries the arithmetic it came from: every subject with
 * its rating, weight and contribution, and the rules that were applied with the
 * issuance each was taken from. {@code CANNOT_SCORE} is a first-class outcome —
 * a missing rating, an incomplete profile or no profile at all never reads as a
 * pass.
 *
 * <p>A {@code retake} verdict scores only the subjects a candidate is retaking
 * after a deferred result, each against the profile's retake pass mark: it has
 * no weighted average and no readiness index, and {@code belowFloor} lists the
 * subjects under the retake pass mark.
 */
public record Verdict(
        Outcome outcome,
        boolean draft,
        String profileId,
        BigDecimal weightedAverage,
        BigDecimal comparedValue,
        boolean averageMet,
        List<String> belowFloor,
        List<Line> lines,
        List<String> rules,
        List<Finding> findings,
        Readiness readiness,
        boolean retake,
        String band) {

    public enum Outcome {
        /** The ratings meet the general average and no subject is under the floor. */
        PASS("Would pass on these mock ratings"),
        /** The ratings are complete and do not meet the rule. */
        FAIL("Would not pass on these mock ratings"),
        /** Something is missing: the paper cannot be scored at all. */
        CANNOT_SCORE("Cannot be scored");

        private final String label;

        Outcome(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /**
     * One subject's line of the arithmetic. {@code shortfall} is the per-subject
     * diagnostic: how many points of the general average this subject costs,
     * {@code (pass mark - rating) x weight / 100}, zero when the rating is at or
     * above the pass mark. Sorting by it shows where the marks are lost.
     */
    public record Line(String code, String name, BigDecimal rating, BigDecimal weight,
                       BigDecimal contribution, BigDecimal shortfall, boolean belowFloor) {
    }

    /** A full-paper verdict: its band is the readiness band. */
    public Verdict(Outcome outcome, boolean draft, String profileId, BigDecimal weightedAverage,
                   BigDecimal comparedValue, boolean averageMet, List<String> belowFloor, List<Line> lines,
                   List<String> rules, List<Finding> findings, Readiness readiness) {
        this(outcome, draft, profileId, weightedAverage, comparedValue, averageMet, belowFloor, lines, rules,
                findings, readiness, false, readiness == null ? "" : readiness.band());
    }

    public Verdict {
        band = band == null ? "" : band;
        belowFloor = Collections.unmodifiableList(List.copyOf(belowFloor));
        lines = Collections.unmodifiableList(List.copyOf(lines));
        rules = Collections.unmodifiableList(List.copyOf(rules));
        findings = Collections.unmodifiableList(List.copyOf(findings));
    }

    public boolean scored() {
        return outcome != Outcome.CANNOT_SCORE;
    }

    /** A verdict may be shown to a candidate only when it is scored and not DRAFT. */
    public boolean releasable() {
        return scored() && !draft;
    }

    public List<Finding> blockers() {
        return findings.stream().filter(f -> f.severity() == Finding.Severity.BLOCKER).toList();
    }
}
