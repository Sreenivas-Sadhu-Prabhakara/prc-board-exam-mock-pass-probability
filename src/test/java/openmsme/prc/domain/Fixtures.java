package openmsme.prc.domain;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Profiles and ratings the rule tests are built from. No real PRC weighting is asserted anywhere. */
final class Fixtures {

    static final String SRC = "Test fixture, not a real issuance";

    private Fixtures() {
    }

    static Figure fig(String value, String source) {
        return Figure.of(value, source);
    }

    /** Two subjects, 50/50, pass mark 75, floor 60, no rounding, confirmed and fully sourced. */
    static RuleProfile twoSubject(int roundTo) {
        return new RuleProfile("test", "Test profession", "Test board",
                fig("75", SRC), fig("60", SRC), roundTo, fig(null, SRC),
                true, "Registrar", "2026-12-15",
                List.of(new Subject("A", "Subject A", fig("50", SRC), 10),
                        new Subject("B", "Subject B", fig("50", SRC), 10)),
                "");
    }

    /** Four subjects weighted 40/30/20/10 — an uneven weighting, to catch averaging mistakes. */
    static RuleProfile weighted() {
        return new RuleProfile("weighted", "Weighted profession", "Test board",
                fig("75", SRC), fig("60", SRC), RuleProfile.NO_ROUNDING, fig(null, SRC),
                true, "Registrar", "2026-12-15",
                List.of(new Subject("W1", "Heaviest", fig("40", SRC), 40),
                        new Subject("W2", "Heavy", fig("30", SRC), 30),
                        new Subject("W3", "Light", fig("20", SRC), 20),
                        new Subject("W4", "Lightest", fig("10", SRC), 10)),
                "");
    }

    /** Three subjects with a criminology-style retake rule: 80% in a retaken subject, at most 2 retaken. */
    static RuleProfile withRetake(String mark, String maxSubjects, String note) {
        return new RuleProfile("retaker", "Retake profession", "Test board",
                fig("75", SRC), fig("60", SRC), RuleProfile.NO_ROUNDING, fig(null, SRC),
                true, "Registrar", "2026-12-15",
                List.of(new Subject("A", "Subject A", fig("40", SRC), 10),
                        new Subject("B", "Subject B", fig("30", SRC), 10),
                        new Subject("C", "Subject C", fig("30", SRC), 10)),
                "", new Retake(fig(mark, SRC), fig(maxSubjects, SRC), note));
    }

    static Map<String, BigDecimal> ratings(Object... pairs) {
        Map<String, BigDecimal> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put(String.valueOf(pairs[i]), new BigDecimal(String.valueOf(pairs[i + 1])));
        }
        return m;
    }
}
