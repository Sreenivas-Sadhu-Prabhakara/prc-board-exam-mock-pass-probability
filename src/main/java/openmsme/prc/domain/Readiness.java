package openmsme.prc.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * A readiness index for one mock paper.
 *
 * <p><strong>This is not a pass probability.</strong> It is arithmetic on the
 * mock ratings the review centre entered, and it is not calibrated against any
 * PRC outcome, because this tool ships with no outcome data to calibrate
 * against. The whole formula is carried in {@link #formula()} and shown beside
 * the number, so a candidate can see exactly what produced it.
 *
 * <pre>
 *   base     = min(100, weighted average / pass mark x 100)
 *   floorGap = sum over subjects rated below the floor of (floor - rating) x weight / 100
 *   index    = base - floorGap, clamped to 0..100, to one decimal place
 * </pre>
 */
public record Readiness(BigDecimal base, BigDecimal floorGap, BigDecimal index, String band, String formula) {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    static Readiness of(BigDecimal weightedAverage, RuleProfile profile, List<Verdict.Line> lines, String band) {
        BigDecimal passMark = profile.passMark().value();
        // A pass mark of 0 would divide by zero; nothing can be short of it.
        BigDecimal base = passMark.signum() == 0 ? HUNDRED
                : weightedAverage.multiply(HUNDRED).divide(passMark, 4, RoundingMode.HALF_UP);
        if (base.compareTo(HUNDRED) > 0) {
            base = HUNDRED;
        }
        BigDecimal gap = BigDecimal.ZERO;
        for (Verdict.Line l : lines) {
            if (l.belowFloor()) {
                gap = gap.add(profile.floor().value().subtract(l.rating())
                        .multiply(l.weight()).divide(HUNDRED, 4, RoundingMode.HALF_UP));
            }
        }
        BigDecimal raw = base.subtract(gap);
        BigDecimal index = raw.signum() < 0 ? BigDecimal.ZERO : raw;
        String formula = "index = min(100, weighted average " + weightedAverage.toPlainString()
                + " / pass mark " + profile.passMark().text() + " x 100) = " + round(base)
                + ", minus floor shortfall " + round(gap) + " = " + round(raw)
                + (raw.compareTo(index) == 0 ? "" : ", clamped to " + round(index))
                + ". Not a probability, not calibrated against PRC outcomes.";
        return new Readiness(round(base), round(gap), round(index), band, formula);
    }

    private static BigDecimal round(BigDecimal v) {
        return v.setScale(1, RoundingMode.HALF_UP);
    }
}
