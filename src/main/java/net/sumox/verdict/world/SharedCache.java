package net.sumox.verdict.world;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Makes players that see the same data share one copy of it. Values nobody uses anymore are garbage collected.
 * Safe to use from any thread.
 *
 * @param <T> an immutable type with a cheap {@code hashCode} and a full {@code equals}
 */
public class SharedCache<T> {
    // The hash is only a shortcut. Values are always compared in full before they are shared.
    private final ConcurrentMap<Integer, Entry<T>> values = new ConcurrentHashMap<>();
    private final ReferenceQueue<T> collected = new ReferenceQueue<>();

    /** Returns an equal value that is already in use, or the given one if there is none. */
    public T share(T value) {
        removeCollected();
        Entry<T> entry = values.get(value.hashCode());
        T existing = entry == null ? null : entry.get();
        if (existing == null) {
            values.put(value.hashCode(), new Entry<>(value, collected));
            return value;
        }
        return existing.equals(value) ? existing : value;
    }

    public int size() {
        removeCollected();
        return values.size();
    }

    private void removeCollected() {
        Reference<? extends T> reference = collected.poll();
        while (reference != null) {
            Entry<?> entry = (Entry<?>) reference;
            // Does nothing if a new value already took its place.
            values.remove(entry.hash, entry);
            reference = collected.poll();
        }
    }

    private static final class Entry<T> extends WeakReference<T> {
        private final int hash;

        private Entry(T value, ReferenceQueue<T> queue) {
            super(value, queue);
            this.hash = value.hashCode();
        }
    }
}
