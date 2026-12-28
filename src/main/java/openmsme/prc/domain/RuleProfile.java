package openmsme.prc.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * How one profession's licensure examination is passed: the general average a
 * candidate must reach, the rating no subject may fall below, the subjects and
 * their weights, and the rounding used when the average is compared with the
 * pass mark.
 *
 * <p>Every number is a {@link Figure} carrying the issuance it came from,
 * because PRC rules differ by profession and change. A profile is
 * {@code confirmed} only when a person at the review centre has checked each
 * figure against the issuance named; until then every verdict scored under it
 * is stamped DRAFT and cannot be released to a candidate.
 *
 * <p>All profiles live in one file — see {@code RuleProfiles} — which is the
 * only place in this tool where a pass mark, a floor or a weight is written.
 */
public record RuleProfile(
        String id,
        String profession,
        String board,
        Figure passMark,
        Figure floor,
        int roundTo,
        Figure rounding,
        boolean confirmed,
        String confirmedBy,
        String confirmedOn,
        List<Subject> subjects,
        String notes,
        Retake retake) {

    /** {@code roundTo} value meaning "compare the unrounded average" — the strictest reading. */
    public static final int NO_ROUNDING = -1;

    /** A profile with no retake rule — how every profile read before the rule existed. */
    public RuleProfile(String id, String profession, String board, Figure passMark, Figure floor, int roundTo,
                       Figure rounding, boolean confirmed, String confirmedBy, String confirmedOn,
                       List<Subject> subjects, String notes) {
        this(id, profession, board, passMark, floor, roundTo, rounding, confirmed, confirmedBy, confirmedOn,
                subjects, notes, Retake.NONE);
    }

    public RuleProfile {
        retake = retake == null ? Retake.NONE : retake;
        id = id == null ? "" : id.trim().toLowerCase();
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,47}")) {
            throw new IllegalArgumentException("profile id \"" + id
                    + "\" must be 1-48 lowercase letters, digits, hyphen or underscore");
        }
        profession = profession == null || profession.isBlank() ? id : profession.trim();
        board = board == null ? "" : board.trim();
        passMark = passMark == null ? Figure.NONE : passMark;
        floor = floor == null ? Figure.NONE : floor;
        rounding = rounding == null ? Figure.NONE : rounding;
        confirmedBy = confirmedBy == null ? "" : confirmedBy.trim();
        confirmedOn = confirmedOn == null ? "" : confirmedOn.trim();
        notes = notes == null ? "" : notes.trim();
        if (roundTo < NO_ROUNDING || roundTo > 6) {
            throw new IllegalArgumentException("roundTo must be between -1 (no rounding) and 6");
        }
        List<Subject> copy = new ArrayList<>(subjects == null ? List.of() : subjects);
        List<String> seen = new ArrayList<>();
        for (Subject s : copy) {
            if (seen.contains(s.code().toLowerCase())) {
                throw new IllegalArgumentException("profile " + id + " lists subject code " + s.code() + " twice");
            }
            seen.add(s.code().toLowerCase());
        }
        subjects = Collections.unmodifiableList(copy);
    }

    public Subject subject(String code) {
        for (Subject s : subjects) {
            if (s.code().equalsIgnoreCase(code)) {
                return s;
            }
        }
        return null;
    }

    /** The sum of the supplied subject weights; subjects with no weight count as nothing. */
    public BigDecimal weightTotal() {
        BigDecimal total = BigDecimal.ZERO;
        for (Subject s : subjects) {
            if (s.weightPercent().supplied()) {
                total = total.add(s.weight());
            }
        }
        return total;
    }

    /**
     * Everything that stops this profile being used to score a paper, in the
     * operator's words. An empty list means the profile can score.
     */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        if (!passMark.supplied()) {
            out.add("no general average (pass mark) has been entered");
        } else if (outside(passMark.value())) {
            out.add("the pass mark " + passMark.text() + " is not between 0 and 100");
        }
        if (floor.supplied() && outside(floor.value())) {
            out.add("the no-grade-below floor " + floor.text() + " is not between 0 and 100");
        }
        if (retake.supplied() && outside(retake.mark().value())) {
            out.add("the pass mark for a retaken subject " + retake.mark().text() + " is not between 0 and 100");
        }
        if (retake.maxSubjects().supplied()) {
            BigDecimal max = retake.maxSubjects().value();
            if (!retake.supplied()) {
                out.add("a limit on retaken subjects needs a pass mark for a retaken subject");
            } else if (max.signum() <= 0 || max.stripTrailingZeros().scale() > 0) {
                out.add("the most subjects that may be retaken must be a whole number of at least 1, not "
                        + retake.maxSubjects().text());
            }
        }
        if (subjects.isEmpty()) {
            out.add("no subjects have been entered");
        }
        for (Subject s : subjects) {
            if (!s.weightPercent().supplied()) {
                out.add("subject " + s.code() + " (" + s.name() + ") has no weight");
            } else if (s.weight().signum() <= 0 || outside(s.weight())) {
                out.add("subject " + s.code() + " has weight " + s.weightPercent().text()
                        + ", which is not above 0 and at most 100");
            }
        }
        if (!subjects.isEmpty() && out.isEmpty()
                && weightTotal().compareTo(new BigDecimal("100")) != 0) {
            out.add("the subject weights add up to " + weightTotal().stripTrailingZeros().toPlainString()
                    + "%, not 100%");
        }
        return out;
    }

    public boolean complete() {
        return problems().isEmpty();
    }

    /** The figures of this profile that name no issuance, by the name shown in the interface. */
    public List<String> unsourced() {
        List<String> out = new ArrayList<>();
        if (passMark.supplied() && !passMark.sourced()) {
            out.add("general average (pass mark)");
        }
        if (floor.supplied() && !floor.sourced()) {
            out.add("no-grade-below floor");
        }
        if (!rounding.sourced()) {
            out.add("rounding used when the average meets the pass mark");
        }
        if (retake.supplied() && !retake.mark().sourced()) {
            out.add("pass mark for a retaken subject");
        }
        if (retake.maxSubjects().supplied() && !retake.maxSubjects().sourced()) {
            out.add("most subjects that may be retaken");
        }
        for (Subject s : subjects) {
            if (s.weightPercent().supplied() && !s.weightPercent().sourced()) {
                out.add("weight of " + s.code() + " (" + s.name() + ")");
            }
        }
        return out;
    }

    /** True when a verdict scored under this profile must be stamped DRAFT. */
    public boolean draft() {
        return !confirmed || !unsourced().isEmpty();
    }

    /** Plain English for the rounding rule, which is this tool's parameter, not PRC's. */
    public String roundingRule() {
        if (roundTo == NO_ROUNDING) {
            return "The weighted average is compared with the pass mark unrounded"
                    + " (computed to 4 decimal places, half-up).";
        }
        return "The weighted average is computed to 4 decimal places and then rounded to " + roundTo
                + " decimal place" + (roundTo == 1 ? "" : "s") + " (half-up) before it is compared"
                + " with the pass mark.";
    }

    private static boolean outside(BigDecimal v) {
        return v.signum() < 0 || v.compareTo(new BigDecimal("100")) > 0;
    }
}
