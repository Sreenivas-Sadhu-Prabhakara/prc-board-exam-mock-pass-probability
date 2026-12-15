package openmsme.prc.domain;

import java.math.BigDecimal;

/**
 * One examination subject of a rule profile: the code used in score entry and
 * in the question bank, the name printed on reports, and the weight the board
 * gives it in the general average.
 *
 * <p>{@code items} is how many questions of this subject a delivered mock paper
 * draws from the question bank. It is the review centre's own choice, not a
 * rule, so it carries no source.
 */
public record Subject(String code, String name, Figure weightPercent, int items) {

    public Subject {
        code = code == null ? "" : code.trim();
        name = name == null ? "" : name.trim();
        weightPercent = weightPercent == null ? Figure.NONE : weightPercent;
        if (code.isEmpty()) {
            throw new IllegalArgumentException("a subject needs a code");
        }
        if (!code.matches("[A-Za-z0-9_-]{1,32}")) {
            throw new IllegalArgumentException("subject code \"" + code
                    + "\" must be 1-32 letters, digits, hyphen or underscore");
        }
        if (items < 0) {
            throw new IllegalArgumentException("items for subject " + code + " cannot be negative");
        }
    }

    public BigDecimal weight() {
        return weightPercent.value();
    }
}
