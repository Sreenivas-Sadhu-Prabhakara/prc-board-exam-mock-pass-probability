package openmsme.prc.domain;

import java.util.Collections;
import java.util.List;

/**
 * One question of the review centre's own question bank.
 *
 * <p><strong>This tool ships no questions.</strong> A board-format bank has to
 * be the centre's own content; a plausible-looking invented question is worse
 * than an empty bank, because a candidate would revise from it. Items are
 * imported from a file the centre writes and owns — see the README — and every
 * item carries the {@code source} the centre attributes it to.
 */
public record Item(String id, String subjectCode, String stem, List<String> options,
                   int answer, String source, String rationale) {

    public Item {
        id = id == null ? "" : id.trim();
        subjectCode = subjectCode == null ? "" : subjectCode.trim();
        stem = stem == null ? "" : stem.trim();
        source = source == null ? "" : source.trim();
        rationale = rationale == null ? "" : rationale.trim();
        if (id.isEmpty()) {
            throw new IllegalArgumentException("an item needs an id");
        }
        if (subjectCode.isEmpty()) {
            throw new IllegalArgumentException("item " + id + " has no subject code");
        }
        if (stem.isEmpty()) {
            throw new IllegalArgumentException("item " + id + " has no question text");
        }
        List<String> copy = List.copyOf(options == null ? List.of() : options);
        if (copy.size() < 2) {
            throw new IllegalArgumentException("item " + id + " needs at least two options");
        }
        if (answer < 0 || answer >= copy.size()) {
            throw new IllegalArgumentException("item " + id + " has answer " + answer
                    + ", which is not one of its " + copy.size() + " options (count from 0)");
        }
        options = Collections.unmodifiableList(copy);
    }

    public boolean correct(Integer chosen) {
        return chosen != null && chosen == answer;
    }
}
