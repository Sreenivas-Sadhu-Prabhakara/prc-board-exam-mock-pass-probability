package openmsme.prc.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The review centre's candidates, the mock papers they sat, and the papers
 * currently open. All of it is personal data and all of it stays in the one
 * local data file.
 *
 * <p>A sitting's ratings are never edited: a correction is a new sitting, so the
 * trend a candidate is shown is the trend that was actually recorded. Only the
 * real PRC outcome may be filled in afterwards. A candidate can be deleted
 * outright, with every sitting and open paper of theirs, so the centre can
 * honour a request to be removed.
 */
public final class Register {

    private final List<Candidate> candidates = new ArrayList<>();
    private final List<Sitting> sittings = new ArrayList<>();
    private final List<Attempt> attempts = new ArrayList<>();
    private int nextCandidate = 1;
    private int nextSitting = 1;
    private int nextAttempt = 1;

    public List<Candidate> candidates() {
        return Collections.unmodifiableList(candidates);
    }

    public List<Sitting> sittings() {
        return Collections.unmodifiableList(sittings);
    }

    public List<Attempt> attempts() {
        return Collections.unmodifiableList(attempts);
    }

    public int nextCandidate() {
        return nextCandidate;
    }

    public int nextSitting() {
        return nextSitting;
    }

    public int nextAttempt() {
        return nextAttempt;
    }

    // ---------- candidates ----------

    public Candidate candidate(String id) {
        for (Candidate c : candidates) {
            if (c.id().equals(id)) {
                return c;
            }
        }
        throw new IllegalArgumentException("no candidate " + id);
    }

    public Candidate addCandidate(String name, String profileId, String notes) {
        Candidate c = new Candidate("C" + nextCandidate++, name, profileId, notes);
        candidates.add(c);
        return c;
    }

    public Candidate updateCandidate(String id, String name, String profileId, String notes) {
        Candidate old = candidate(id);
        Candidate c = new Candidate(old.id(), name, profileId, notes);
        candidates.set(candidates.indexOf(old), c);
        return c;
    }

    /** Removes the candidate and everything recorded about them. */
    public void deleteCandidate(String id) {
        Candidate c = candidate(id);
        sittings.removeIf(s -> s.candidateId().equals(id));
        attempts.removeIf(a -> a.candidateId().equals(id));
        candidates.remove(c);
    }

    // ---------- sittings ----------

    public Sitting sitting(String id) {
        for (Sitting s : sittings) {
            if (s.id().equals(id)) {
                return s;
            }
        }
        throw new IllegalArgumentException("no sitting " + id);
    }

    public Sitting record(String candidateId, String label, LocalDate takenOn,
                          Map<String, BigDecimal> ratings, Instant recordedAt, String source) {
        return record(candidateId, label, takenOn, ratings, recordedAt, source, false);
    }

    public Sitting record(String candidateId, String label, LocalDate takenOn,
                          Map<String, BigDecimal> ratings, Instant recordedAt, String source, boolean retake) {
        Candidate c = candidate(candidateId);
        if (takenOn != null && recordedAt != null && takenOn.isAfter(LocalDate.ofInstant(recordedAt,
                java.time.ZoneId.systemDefault()))) {
            throw new IllegalArgumentException("the date the mock was sat (" + takenOn + ") is in the future");
        }
        Sitting s = new Sitting("S" + nextSitting++, c.id(), c.profileId(), label, takenOn, recordedAt,
                ratings, source, Sitting.Actual.UNKNOWN, null, "", retake);
        sittings.add(s);
        return s;
    }

    public Sitting setActual(String sittingId, Sitting.Actual actual, LocalDate on, String note) {
        Sitting old = sitting(sittingId);
        Sitting s = old.withActual(actual, on, note);
        sittings.set(sittings.indexOf(old), s);
        return s;
    }

    public void deleteSitting(String id) {
        Sitting s = sitting(id);
        sittings.remove(s);
    }

    /** A candidate's sittings, oldest first by the date they were sat. */
    public List<Sitting> sittingsFor(String candidateId) {
        List<Sitting> out = new ArrayList<>();
        for (Sitting s : sittings) {
            if (s.candidateId().equals(candidateId)) {
                out.add(s);
            }
        }
        out.sort((a, b) -> {
            int byDate = a.takenOn().compareTo(b.takenOn());
            return byDate != 0 ? byDate : a.id().compareTo(b.id());
        });
        return out;
    }

    // ---------- delivered papers ----------

    public Attempt attempt(String id) {
        for (Attempt a : attempts) {
            if (a.id().equals(id)) {
                return a;
            }
        }
        throw new IllegalArgumentException("no paper " + id);
    }

    public Attempt start(String candidateId, int limitMinutes, long seed, Instant now, List<String> itemIds) {
        Candidate c = candidate(candidateId);
        for (Attempt a : attempts) {
            if (a.candidateId().equals(candidateId) && !a.submitted()) {
                throw new IllegalStateException("candidate " + candidateId + " already has paper " + a.id()
                        + " open; submit or discard it first");
            }
        }
        Attempt a = new Attempt("A" + nextAttempt++, c.id(), c.profileId(), limitMinutes, seed, now, itemIds);
        attempts.add(a);
        return a;
    }

    public void deleteAttempt(String id) {
        attempts.remove(attempt(id));
    }

    public void restore(List<Candidate> c, List<Sitting> s, List<Attempt> a,
                        int nextC, int nextS, int nextA) {
        candidates.clear();
        candidates.addAll(c);
        sittings.clear();
        sittings.addAll(s);
        attempts.clear();
        attempts.addAll(a);
        nextCandidate = Math.max(1, nextC);
        nextSitting = Math.max(1, nextS);
        nextAttempt = Math.max(1, nextA);
    }
}
