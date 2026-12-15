package openmsme.prc.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * What the review centre has actually observed: for the mock sittings of one
 * profile where a real PRC result was later recorded, how the mock verdict and
 * the real result lined up.
 *
 * <p>These are counts, nothing else. No percentage, no fitted model, no
 * probability — this tool deliberately refuses to turn a handful of outcomes
 * into one. The counts exist because they are the only data from which a real
 * calibration could ever be built, and because they let a centre see for itself
 * whether its mock tracks the examination at all.
 */
public record Calibration(String profileId, int withOutcome, int awaitingOutcome,
                          int mockPassPrcPass, int mockPassPrcFail,
                          int mockFailPrcPass, int mockFailPrcFail,
                          int unscorable, String note) {

    /** Below this many recorded outcomes, the counts say almost nothing. */
    public static final int TOO_FEW = 30;

    public static Calibration of(RuleProfile profile, List<Sitting> all) {
        String id = profile == null ? "" : profile.id();
        List<Sitting> mine = new ArrayList<>();
        for (Sitting s : all) {
            if (s.profileId().equals(id)) {
                mine.add(s);
            }
        }
        int pp = 0;
        int pf = 0;
        int fp = 0;
        int ff = 0;
        int unscorable = 0;
        int awaiting = 0;
        for (Sitting s : mine) {
            if (s.actual() == Sitting.Actual.UNKNOWN) {
                awaiting++;
                continue;
            }
            Verdict v = Scorer.score(id, profile, s.ratings());
            boolean prcPass = s.actual() == Sitting.Actual.PASSED;
            switch (v.outcome()) {
                case PASS -> {
                    if (prcPass) {
                        pp++;
                    } else {
                        pf++;
                    }
                }
                case FAIL -> {
                    if (prcPass) {
                        fp++;
                    } else {
                        ff++;
                    }
                }
                default -> unscorable++;
            }
        }
        int n = pp + pf + fp + ff;
        return new Calibration(id, n, awaiting, pp, pf, fp, ff, unscorable, note(n, unscorable));
    }

    private static String note(int n, int unscorable) {
        StringBuilder b = new StringBuilder();
        if (n == 0) {
            b.append("No PRC result has been recorded against any mock sitting for this profile."
                    + " Nothing in this tool is calibrated: the readiness index is arithmetic on the"
                    + " mock ratings you entered and on nothing else.");
        } else if (n < TOO_FEW) {
            b.append(n).append(" recorded outcome").append(n == 1 ? "" : "s")
                    .append(" — far too few to calibrate a pass probability from."
                            + " These are raw counts for the centre to look at, not a model.");
        } else {
            b.append(n).append(" recorded outcomes. Still raw counts: this tool fits no model and"
                    + " publishes no probability. See the README for what a real calibration would take.");
        }
        if (unscorable > 0) {
            b.append(" ").append(unscorable).append(" sitting").append(unscorable == 1 ? "" : "s")
                    .append(" with a recorded outcome could not be scored under the current profile"
                            + " and were left out of the counts.");
        }
        return b.toString();
    }
}
