package net.sumox.verdict.world;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Makes players that see the same blocks share one copy of them. Sections nobody uses anymore are garbage collected.
 * Safe to use from any thread.
 */
public final class SectionCache {
    // The hash is only a shortcut. Sections are always compared in full before they are shared.
    private final ConcurrentMap<Integer, Entry> sections = new ConcurrentHashMap<>();
    private final ReferenceQueue<BlockSection> collected = new ReferenceQueue<>();

    /** Returns an equal section that is already in use, or the given one if there is none. */
    public BlockSection share(BlockSection section) {
        removeCollected();
        Entry entry = sections.get(section.hashCode());
        BlockSection existing = entry == null ? null : entry.get();
        if (existing == null) {
            sections.put(section.hashCode(), new Entry(section, collected));
            return section;
        }
        return existing.equals(section) ? existing : section;
    }

    public int size() {
        removeCollected();
        return sections.size();
    }

    private void removeCollected() {
        Reference<? extends BlockSection> reference = collected.poll();
        while (reference != null) {
            Entry entry = (Entry) reference;
            // Does nothing if a new section already took its place.
            sections.remove(entry.hash, entry);
            reference = collected.poll();
        }
    }

    private static final class Entry extends WeakReference<BlockSection> {
        private final int hash;

        private Entry(BlockSection section, ReferenceQueue<BlockSection> queue) {
            super(section, queue);
            this.hash = section.hashCode();
        }
    }
}
