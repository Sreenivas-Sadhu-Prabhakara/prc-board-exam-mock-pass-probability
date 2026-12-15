package openmsme.prc.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Every rule profile the tool holds, loaded from and saved to the one rule
 * profile file. Nothing else in this tool writes a pass mark, a floor or a
 * subject weight.
 */
public final class RuleProfiles {

    private final List<RuleProfile> profiles = new ArrayList<>();

    public List<RuleProfile> all() {
        return Collections.unmodifiableList(profiles);
    }

    /** The profile with this id, or {@code null} — which callers must treat as "not loaded". */
    public RuleProfile get(String id) {
        if (id == null) {
            return null;
        }
        String key = id.trim().toLowerCase();
        for (RuleProfile p : profiles) {
            if (p.id().equals(key)) {
                return p;
            }
        }
        return null;
    }

    /** Adds the profile, or replaces the one with the same id, keeping its position. */
    public void put(RuleProfile p) {
        for (int i = 0; i < profiles.size(); i++) {
            if (profiles.get(i).id().equals(p.id())) {
                profiles.set(i, p);
                return;
            }
        }
        profiles.add(p);
    }

    public void remove(String id) {
        RuleProfile p = get(id);
        if (p == null) {
            throw new IllegalArgumentException("no rule profile \"" + id + "\" to remove");
        }
        profiles.remove(p);
    }

    public void restore(List<RuleProfile> loaded) {
        profiles.clear();
        for (RuleProfile p : loaded) {
            put(p);
        }
    }
}
