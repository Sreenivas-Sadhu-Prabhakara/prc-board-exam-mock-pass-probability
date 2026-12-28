package openmsme.prc.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Scores one set of subject ratings against one rule profile.
 *
 * <p>This is the whole pass/fail engine. It applies exactly two rules, both from
 * the profile: the weighted general average must reach the pass mark, and no
 * subject may be rated below the floor. Where the profile holds a retake rule,
 * a paper that meets the average with a subject below the floor is told its
 * next step, and a retake paper is scored against the retake pass mark. Both are reported with the numbers they
 * came from, and a verdict is DRAFT until the profile's figures are confirmed.
 *
 * <p>Arithmetic is {@link BigDecimal} throughout — percentage points, never
 * binary floating point. The weighted average is computed to 4 decimal places
 * (half-up) and then rounded to the profile's {@code roundTo} places (half-up)
 * before the comparison; {@code roundTo = -1} compares the unrounded figure.
 */
public final class Scorer {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final int WORKING_SCALE = 4;

    private Scorer() {
    }

    /**
     * @param profileId the profile that was asked for, used in messages when none is loaded
     * @param profile   the loaded profile, or {@code null} if the file holds none by that id
     * @param ratings   subject code to rating in percentage points; keys are matched ignoring case
     */
    public static Verdict score(String profileId, RuleProfile profile, Map<String, BigDecimal> ratings) {
        List<Finding> findings = new ArrayList<>();
        String id = profileId == null ? "" : profileId.trim();

        if (profile == null) {
            findings.add(Finding.blocker("No rule profile loaded for \"" + (id.isEmpty() ? "(none given)" : id)
                    + "\". This tool cannot score a paper for a profession whose pass rule it does not hold."
                    + " Add the profession to the rule profile file with its general average, its"
                    + " no-grade-below floor and its subject weights, each with the issuance it came from."));
            return cannotScore(findings, id);
        }

        for (String problem : profile.problems()) {
            findings.add(Finding.blocker("Rule profile \"" + profile.id() + "\" is incomplete: " + problem + "."));
        }

        List<Verdict.Line> lines = new ArrayList<>();
        for (Subject s : profile.subjects()) {
            BigDecimal rating = lookup(ratings, s.code());
            if (rating == null) {
                findings.add(Finding.blocker("No rating recorded for " + s.code() + " ("
                        + (s.name().isEmpty() ? "unnamed subject" : s.name())
                        + "). A subject with no rating is not a zero and not a pass:"
                        + " enter it, or remove the subject from the profile."));
                continue;
            }
            if (rating.signum() < 0 || rating.compareTo(HUNDRED) > 0) {
                findings.add(Finding.blocker("The rating " + rating.toPlainString() + " for " + s.code()
                        + " is not between 0 and 100."));
                continue;
            }
            if (!s.weightPercent().supplied()) {
                continue; // already reported by problems()
            }
            BigDecimal weight = s.weight();
            BigDecimal contribution = rating.multiply(weight).divide(HUNDRED, WORKING_SCALE, RoundingMode.HALF_UP);
            BigDecimal gap = profile.passMark().supplied() ? profile.passMark().value().subtract(rating) : BigDecimal.ZERO;
            BigDecimal shortfall = gap.signum() <= 0 ? BigDecimal.ZERO.setScale(WORKING_SCALE)
                    : gap.multiply(weight).divide(HUNDRED, WORKING_SCALE, RoundingMode.HALF_UP);
            boolean below = profile.floor().supplied() && rating.compareTo(profile.floor().value()) < 0;
            lines.add(new Verdict.Line(s.code(), s.name(), rating, weight, contribution, shortfall, below));
        }

        for (Map.Entry<String, BigDecimal> e : ratings.entrySet()) {
            if (profile.subject(e.getKey()) == null) {
                findings.add(Finding.warning("A rating was entered for \"" + e.getKey()
                        + "\", which is not a subject of rule profile \"" + profile.id()
                        + "\". It was left out of the average."));
            }
        }

        if (findings.stream().anyMatch(f -> f.severity() == Finding.Severity.BLOCKER)) {
            return cannotScore(findings, profile.id());
        }

        BigDecimal average = BigDecimal.ZERO;
        for (Verdict.Line l : lines) {
            average = average.add(l.contribution());
        }
        average = average.setScale(WORKING_SCALE, RoundingMode.HALF_UP);
        BigDecimal compared = profile.roundTo() == RuleProfile.NO_ROUNDING
                ? average
                : average.setScale(profile.roundTo(), RoundingMode.HALF_UP);
        boolean averageMet = compared.compareTo(profile.passMark().value()) >= 0;

        List<String> below = new ArrayList<>();
        for (Verdict.Line l : lines) {
            if (l.belowFloor()) {
                below.add(l.code());
            }
        }

        Verdict.Outcome outcome = averageMet && below.isEmpty() ? Verdict.Outcome.PASS : Verdict.Outcome.FAIL;
        String band = band(profile, compared, averageMet, below);
        Readiness readiness = Readiness.of(average, profile, lines, band);

        findings.addAll(draftFindings(profile));
        return new Verdict(outcome, profile.draft(), profile.id(), average, compared, averageMet,
                below, lines, rules(profile), findings, readiness);
    }

    private static Verdict cannotScore(List<Finding> findings, String profileId) {
        return new Verdict(Verdict.Outcome.CANNOT_SCORE, true, profileId, null, null, false,
                List.of(), List.of(), List.of(), findings, null);
    }

    private static String band(RuleProfile p, BigDecimal compared, boolean averageMet, List<String> below) {
        String avg = compared.stripTrailingZeros().toPlainString();
        if (!averageMet) {
            return "Weighted general average " + avg + "% is below the pass mark of "
                    + p.passMark().text() + "%.";
        }
        if (!below.isEmpty()) {
            String head = "Weighted general average " + avg + "% reaches the pass mark of " + p.passMark().text()
                    + "%, but " + (below.size() == 1 ? "subject " : "subjects ") + String.join(", ", below)
                    + (below.size() == 1 ? " is" : " are") + " below the floor of " + p.floor().text()
                    + "%, so the paper would not pass.";
            return head + " " + nextStep(p, below);
        }
        return "Weighted general average " + avg + "% reaches the pass mark of " + p.passMark().text()
                + "% and no subject is below the floor of "
                + (p.floor().supplied() ? p.floor().text() + "%" : "(no floor in this profile)") + ".";
    }

    /** What the profile's Act says follows an average met with subjects below the floor. */
    private static String nextStep(RuleProfile p, List<String> below) {
        Retake rt = p.retake();
        if (!rt.supplied()) {
            return "This profile records no rule for what follows, so this tool says nothing about a retake:"
                    + " check the board's own issuance.";
        }
        if (rt.maxSubjects().supplied() && below.size() > rt.maxSubjects().value().intValue()) {
            return "With " + below.size() + " subjects below the floor, more than the " + rt.maxSubjects().text()
                    + " this profile allows to be retaken, this counts as failing the whole examination.";
        }
        boolean one = below.size() == 1;
        return "Next step under this profile's retake rule: retake only " + String.join(", ", below)
                + ", needing at least " + rt.mark().text() + "% in " + (one ? "it" : "each") + "."
                + (rt.note().isEmpty() ? "" : " " + rt.note());
    }

    /** Scores a recorded sitting the way it was sat: a full paper, or a retake of deferred subjects. */
    public static Verdict score(RuleProfile profile, Sitting s) {
        return s.retake() ? scoreRetake(s.profileId(), profile, s.ratings()) : score(s.profileId(), profile, s.ratings());
    }

    /**
     * Scores a retake paper: only the subjects being retaken after a deferred
     * result, each against the profile's retake pass mark. There is no weighted
     * average and no readiness index. A profile with no retake rule cannot score
     * one.
     */
    public static Verdict scoreRetake(String profileId, RuleProfile profile, Map<String, BigDecimal> ratings) {
        List<Finding> findings = new ArrayList<>();
        String id = profileId == null ? "" : profileId.trim();
        if (profile == null) {
            findings.add(Finding.blocker("No rule profile loaded for \"" + (id.isEmpty() ? "(none given)" : id)
                    + "\". This tool cannot score a retake for a profession whose rules it does not hold."));
            return cannotScore(findings, id);
        }
        for (String problem : profile.problems()) {
            findings.add(Finding.blocker("Rule profile \"" + profile.id() + "\" is incomplete: " + problem + "."));
        }
        Retake rt = profile.retake();
        if (!rt.supplied()) {
            findings.add(Finding.blocker("Rule profile \"" + profile.id() + "\" holds no pass mark for a retaken"
                    + " subject, so a retake paper cannot be scored under it. Add one only if the board's own"
                    + " issuance sets it; otherwise score the paper as a full mock."));
        }
        if (ratings.isEmpty()) {
            findings.add(Finding.blocker("A retake paper needs a rating for each subject being retaken."
                    + " Leave the other subjects blank."));
        }
        for (String key : ratings.keySet()) {
            if (profile.subject(key) == null) {
                findings.add(Finding.blocker("A rating was entered for \"" + key + "\", which is not a subject of"
                        + " rule profile \"" + profile.id() + "\"."));
            }
        }
        if (rt.supplied() && rt.maxSubjects().supplied()
                && ratings.size() > rt.maxSubjects().value().intValue()) {
            findings.add(Finding.blocker(ratings.size() + " subjects were entered, but this profile allows at most "
                    + rt.maxSubjects().text() + " to be retaken; more than that below the floor fails the whole"
                    + " examination, so score it as a full mock."));
        }
        List<Verdict.Line> lines = new ArrayList<>();
        List<String> under = new ArrayList<>();
        for (Subject s : profile.subjects()) {
            BigDecimal rating = lookup(ratings, s.code());
            if (rating == null) {
                continue; // not being retaken
            }
            if (rating.signum() < 0 || rating.compareTo(HUNDRED) > 0) {
                findings.add(Finding.blocker("The rating " + rating.toPlainString() + " for " + s.code()
                        + " is not between 0 and 100."));
                continue;
            }
            if (!rt.supplied()) {
                continue;
            }
            BigDecimal gap = rt.mark().value().subtract(rating);
            boolean shortOf = gap.signum() > 0;
            if (shortOf) {
                under.add(s.code());
            }
            lines.add(new Verdict.Line(s.code(), s.name(), rating, s.weight(), BigDecimal.ZERO.setScale(WORKING_SCALE),
                    shortOf ? gap.setScale(WORKING_SCALE) : BigDecimal.ZERO.setScale(WORKING_SCALE), shortOf));
        }
        if (findings.stream().anyMatch(f -> f.severity() == Finding.Severity.BLOCKER)) {
            return cannotScore(findings, profile.id());
        }
        List<String> retaken = new ArrayList<>();
        for (Verdict.Line l : lines) {
            retaken.add(l.code());
        }
        String band = under.isEmpty()
                ? "Every retaken subject (" + String.join(", ", retaken) + ") reaches the retake pass mark of "
                        + rt.mark().text() + "%."
                : (under.size() == 1 ? "Subject " : "Subjects ") + String.join(", ", under)
                        + (under.size() == 1 ? " is" : " are") + " below the retake pass mark of " + rt.mark().text()
                        + "%, so the retake would not pass." + (rt.note().isEmpty() ? "" : " " + rt.note());
        List<String> applied = new ArrayList<>();
        applied.add(retakeRule(profile));
        findings.addAll(draftFindings(profile));
        return new Verdict(under.isEmpty() ? Verdict.Outcome.PASS : Verdict.Outcome.FAIL, profile.draft(),
                profile.id(), null, null, false, under, lines, applied, findings, null, true, band);
    }

    private static String retakeRule(RuleProfile p) {
        Retake rt = p.retake();
        return "A subject below the floor with the general average met is retaken on its own, and needs at least "
                + rt.mark().text() + "% — " + cite(rt.mark())
                + (rt.maxSubjects().supplied() ? " More than " + rt.maxSubjects().text()
                        + " subjects below the floor fails the whole examination — " + cite(rt.maxSubjects()) : "");
    }

    /** The rules applied, each with the issuance the profile names for it. */
    private static List<String> rules(RuleProfile p) {
        List<String> out = new ArrayList<>();
        out.add("General average of at least " + p.passMark().text() + "% — "
                + cite(p.passMark()));
        if (p.floor().supplied()) {
            out.add("No subject rated below " + p.floor().text() + "% — " + cite(p.floor()));
        } else {
            out.add("No no-grade-below rule is set in this profile, so none was applied."
                    + " If this profession has one, add it to the profile.");
        }
        out.add(p.roundingRule() + " — " + cite(p.rounding()));
        if (p.retake().supplied()) {
            out.add(retakeRule(p));
        }
        return out;
    }

    private static List<Finding> draftFindings(RuleProfile p) {
        List<Finding> out = new ArrayList<>();
        for (String what : p.unsourced()) {
            out.add(Finding.warning("The " + what + " in rule profile \"" + p.id()
                    + "\" names no issuance, so it is unverified."));
        }
        if (!p.confirmed()) {
            out.add(Finding.warning("Rule profile \"" + p.id() + "\" has not been confirmed against the"
                    + " board's own issuance. Every verdict under it is a DRAFT and cannot be released"
                    + " to a candidate."));
        }
        return out;
    }

    /** Ratings are matched to subject codes ignoring case, so "NP1" and "np1" are the same subject. */
    private static BigDecimal lookup(Map<String, BigDecimal> ratings, String code) {
        for (Map.Entry<String, BigDecimal> e : ratings.entrySet()) {
            if (e.getKey().trim().equalsIgnoreCase(code)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static String cite(Figure f) {
        return f.sourced() ? f.source() : "NO ISSUANCE NAMED — unverified, check the current rules";
    }
}
