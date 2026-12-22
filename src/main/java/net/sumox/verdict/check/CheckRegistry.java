package net.sumox.verdict.check;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Knows every check. Safe to use from any thread. */
public final class CheckRegistry {
    private final List<CheckType> types = new CopyOnWriteArrayList<>();

    /**
     * Adds a check.
     *
     * @throws IllegalArgumentException if there already is a check with that ID
     */
    public synchronized void register(CheckType type) {
        if (types.stream().anyMatch(existing -> existing.id().equals(type.id()))) {
            throw new IllegalArgumentException("Check already exists: " + type.id());
        }
        types.add(type);
    }

    /** All checks, in the order they were added. */
    public List<CheckType> all() {
        return List.copyOf(types);
    }
}
