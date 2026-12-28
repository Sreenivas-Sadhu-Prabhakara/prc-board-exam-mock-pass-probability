package openmsme.prc.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One mock paper a candidate sat, with the rating recorded for each subject.
 *
 * <p>{@code takenOn} is the date the review centre says the mock was sat;
 * {@code recordedAt} is when this tool wrote the row from its own clock. They
 * are separate on purpose and both are shown.
 *
 * <p>Ratings are fixed once recorded — a correction is a new sitting — but the
 * {@code actual} PRC result can be filled in later, because that is the only
 * data a real calibration could ever be built from.
 *
 * <p>{@code retake} marks a paper of only the subjects being retaken after a
 * deferred result; it is scored against the profile's retake pass mark.
 */
public record Sitting(
        String id,
        String candidateId,
        String profileId,
        String label,
        LocalDate takenOn,
        Instant recordedAt,
        Map<String, BigDecimal> ratings,
        String source,
        Actual actual,
        LocalDate actualOn,
        String actualNote,
        boolean retake) {

    /** The real PRC result for the licensure examination this mock was preparing for. */
    public enum Actual {
        UNKNOWN("Not known yet"),
        PASSED("Passed the PRC examination"),
        FAILED("Did not pass the PRC examination");

        private final String label;

        Actual(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public static Actual parse(String s) {
            if (s == null || s.isBlank()) {
                return UNKNOWN;
            }
            for (Actual a : values()) {
                if (a.name().equalsIgnoreCase(s.trim())) {
                    return a;
                }
            }
            throw new IllegalArgumentException("outcome must be UNKNOWN, PASSED or FAILED");
        }
    }

    /** A full mock paper — how every sitting recorded before retakes existed reads. */
    public Sitting(String id, String candidateId, String profileId, String label, LocalDate takenOn,
                   Instant recordedAt, Map<String, BigDecimal> ratings, String source, Actual actual,
                   LocalDate actualOn, String actualNote) {
        this(id, candidateId, profileId, label, takenOn, recordedAt, ratings, source, actual, actualOn,
                actualNote, false);
    }

    public Sitting {
        id = id == null ? "" : id.trim();
        candidateId = candidateId == null ? "" : candidateId.trim();
        profileId = profileId == null ? "" : profileId.trim().toLowerCase();
        label = label == null ? "" : label.trim();
        source = source == null || source.isBlank() ? "manual" : source.trim();
        actual = actual == null ? Actual.UNKNOWN : actual;
        actualNote = actualNote == null ? "" : actualNote.trim();
        if (takenOn == null) {
            throw new IllegalArgumentException("a sitting needs the date the mock was sat");
        }
        Map<String, BigDecimal> copy = new LinkedHashMap<>();
        for (Map.Entry<String, BigDecimal> e : ratings.entrySet()) {
            copy.put(e.getKey().trim(), e.getValue());
        }
        ratings = Collections.unmodifiableMap(copy);
    }

    public Sitting withActual(Actual a, LocalDate on, String note) {
        return new Sitting(id, candidateId, profileId, label, takenOn, recordedAt, ratings, source, a, on, note,
                retake);
    }
}
