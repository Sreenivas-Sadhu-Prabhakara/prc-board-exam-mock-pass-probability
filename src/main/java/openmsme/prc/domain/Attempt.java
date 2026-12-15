package openmsme.prc.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One candidate's timed sitting of a drawn paper.
 *
 * <p>The clock is the server's, not the browser's: the paper closes at
 * {@code startedAt + limit} whatever the page says, an answer after that is
 * refused and counted, and a paper left open past its limit is submitted with
 * the answers it has. Unanswered questions are wrong, which is how a board
 * paper works.
 */
public final class Attempt {

    private final String id;
    private final String candidateId;
    private final String profileId;
    private final int limitMinutes;
    private final long seed;
    private final Instant startedAt;
    private final List<String> itemIds;
    private final Map<String, Integer> answers = new LinkedHashMap<>();
    private boolean submitted;
    private Instant submittedAt;
    private String sittingId = "";
    private int lateRefused;

    public Attempt(String id, String candidateId, String profileId, int limitMinutes, long seed,
                   Instant startedAt, List<String> itemIds) {
        if (limitMinutes <= 0 || limitMinutes > 24 * 60) {
            throw new IllegalArgumentException("the time limit must be between 1 and 1440 minutes");
        }
        if (itemIds == null || itemIds.isEmpty()) {
            throw new IllegalArgumentException("a paper with no questions cannot be delivered");
        }
        this.id = id;
        this.candidateId = candidateId;
        this.profileId = profileId;
        this.limitMinutes = limitMinutes;
        this.seed = seed;
        this.startedAt = startedAt;
        this.itemIds = Collections.unmodifiableList(new ArrayList<>(itemIds));
    }

    public String id() {
        return id;
    }

    public String candidateId() {
        return candidateId;
    }

    public String profileId() {
        return profileId;
    }

    public int limitMinutes() {
        return limitMinutes;
    }

    public long seed() {
        return seed;
    }

    public Instant startedAt() {
        return startedAt;
    }

    public List<String> itemIds() {
        return itemIds;
    }

    public Map<String, Integer> answers() {
        return Collections.unmodifiableMap(answers);
    }

    public boolean submitted() {
        return submitted;
    }

    public Instant submittedAt() {
        return submittedAt;
    }

    public String sittingId() {
        return sittingId;
    }

    public int lateRefused() {
        return lateRefused;
    }

    public Instant deadline() {
        return startedAt.plus(Duration.ofMinutes(limitMinutes));
    }

    public long remainingSeconds(Instant now) {
        long left = Duration.between(now, deadline()).getSeconds();
        return Math.max(0, left);
    }

    public boolean expired(Instant now) {
        return !now.isBefore(deadline());
    }

    /** Records an answer, or refuses it because the paper is closed. */
    public void answer(String itemId, Integer choice, Instant now) {
        if (submitted) {
            throw new IllegalStateException("paper " + id + " was already submitted; answers are closed");
        }
        if (expired(now)) {
            lateRefused++;
            throw new IllegalStateException("the " + limitMinutes + "-minute limit ran out at " + deadline()
                    + "; this answer was refused. Submit the paper to score what was answered in time.");
        }
        if (!itemIds.contains(itemId)) {
            throw new IllegalArgumentException("question " + itemId + " is not on paper " + id);
        }
        if (choice == null) {
            answers.remove(itemId);
        } else {
            answers.put(itemId, choice);
        }
    }

    /** Closes the paper. {@code sittingId} links the scored result it produced. */
    public void submit(Instant now, String sittingId) {
        if (submitted) {
            throw new IllegalStateException("paper " + id + " was already submitted at " + submittedAt);
        }
        this.submitted = true;
        this.submittedAt = now;
        this.sittingId = sittingId == null ? "" : sittingId;
    }

    public int answered() {
        return answers.size();
    }

    public void restore(Map<String, Integer> saved, boolean wasSubmitted, Instant when, String sitting, int late) {
        answers.clear();
        if (saved != null) {
            answers.putAll(saved);
        }
        this.submitted = wasSubmitted;
        this.submittedAt = when;
        this.sittingId = sitting == null ? "" : sitting;
        this.lateRefused = late;
    }
}
