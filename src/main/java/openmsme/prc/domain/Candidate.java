package openmsme.prc.domain;

/**
 * One candidate of the review centre.
 *
 * <p>The name is personal data. It stays in the local data file, is never sent
 * anywhere, never appears in a log line, and never appears in the name of an
 * exported file — exports are named by sitting or by profile, and carry the
 * internal {@code id} rather than the name unless the operator asks for the
 * named report.
 */
public record Candidate(String id, String name, String profileId, String notes) {

    public Candidate {
        id = id == null ? "" : id.trim();
        name = name == null ? "" : name.trim();
        profileId = profileId == null ? "" : profileId.trim().toLowerCase();
        notes = notes == null ? "" : notes.trim();
        if (id.isEmpty()) {
            throw new IllegalArgumentException("a candidate needs an id");
        }
        if (name.isEmpty()) {
            throw new IllegalArgumentException("a candidate needs a name (it stays on this machine)");
        }
        if (profileId.isEmpty()) {
            throw new IllegalArgumentException("choose the profession whose rule profile applies");
        }
    }
}
