package openmsme.prc.domain;

import java.math.BigDecimal;

/**
 * One number of a rule profile together with the issuance it was taken from.
 *
 * <p>A figure with no {@code value} has not been supplied yet; a figure with a
 * blank {@code source} is <em>unsourced</em> — the tool shows it as unverified
 * and will not release a verdict that depends on it. Values are
 * {@link BigDecimal} percentage points, never binary floating point.
 */
public record Figure(BigDecimal value, String source) {

    public static final Figure NONE = new Figure(null, "");

    public Figure {
        source = source == null ? "" : source.trim();
    }

    public static Figure of(String value, String source) {
        return new Figure(value == null || value.isBlank() ? null : new BigDecimal(value.trim()), source);
    }

    public boolean supplied() {
        return value != null;
    }

    public boolean sourced() {
        return !source.isEmpty();
    }

    /** The figure as a plain string, or an empty string when it has not been supplied. */
    public String text() {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }
}
