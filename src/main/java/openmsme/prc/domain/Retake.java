package openmsme.prc.domain;

/**
 * What a profession's Act says happens when a candidate reaches the general
 * average but is rated below the floor in some subject: the candidate retakes
 * only those subjects and must reach {@code mark} in each.
 *
 * <p>Only some boards have such a rule (nursing, RA 9173 s. 15; criminology,
 * RA 11131 s. 17), so every part is optional and a profile without one says
 * nothing about what follows. {@code maxSubjects} is the most subjects that may
 * be retaken; more than that below the floor fails the whole examination.
 * {@code note} is the board's further conditions, shown with the next step.
 */
public record Retake(Figure mark, Figure maxSubjects, String note) {

    public static final Retake NONE = new Retake(Figure.NONE, Figure.NONE, "");

    public Retake {
        mark = mark == null ? Figure.NONE : mark;
        maxSubjects = maxSubjects == null ? Figure.NONE : maxSubjects;
        note = note == null ? "" : note.trim();
    }

    /** True when the profile holds a retake rule at all. */
    public boolean supplied() {
        return mark.supplied();
    }
}
