package net.sumox.verdict.world;

import java.util.Arrays;

/** One chunk: shared sections, plus the blocks that changed since it was sent. Not thread-safe, the owner must guard it. */
public final class ChunkView {
    // At this size, a new set of sections takes less memory than the separate blocks.
    static final int MAX_OVERRIDES = 512;

    private final int minY;
    private final BlockSection[] sections;
    private BlockOverrides overrides = new BlockOverrides();

    public ChunkView(int minY, BlockSection[] sections) {
        this.minY = minY;
        // Copied because merging replaces sections.
        this.sections = sections.clone();
    }

    public int get(int x, int y, int z) {
        int offset = y - minY;
        if (offset < 0 || offset >= sections.length * 16) {
            return Blocks.AIR;
        }
        int state = overrides.get(key(x, offset, z));
        return state == BlockOverrides.NONE ? sections[offset >> 4].get(BlockSection.index(x, offset, z)) : state;
    }

    public void set(int x, int y, int z, int state, SectionCache cache) {
        int offset = y - minY;
        if (offset < 0 || offset >= sections.length * 16) {
            return;
        }
        overrides.put(key(x, offset, z), state);
        if (overrides.size() >= MAX_OVERRIDES) {
            merge(cache);
        }
    }

    /** The blocks of a section, with every change in it. */
    public BlockSection section(int index, SectionCache cache) {
        if (overrides.size() > 0) {
            merge(cache);
        }
        return sections[index];
    }

    /** Replaces all blocks of a section. */
    void setSection(int index, BlockSection section, SectionCache cache) {
        if (index >= 0 && index < sections.length) {
            if (overrides.size() > 0) {
                merge(cache);
            }
            // Blocks that are still unknown after merging stay unknown until their next update.
            sections[index] = section;
        }
    }

    public int sectionCount() {
        return sections.length;
    }

    public int minY() {
        return minY;
    }

    int overrideCount() {
        return overrides.size();
    }

    private void merge(SectionCache cache) {
        int[][] unpacked = new int[sections.length][];
        BlockOverrides unknown = new BlockOverrides();
        overrides.forEach((key, state) -> {
            if (state == Blocks.UNKNOWN) {
                // Sections can only hold real states.
                unknown.put(key, state);
                return;
            }
            int section = key >> 12;
            if (unpacked[section] == null) {
                unpacked[section] = new int[BlockSection.SIZE];
                Arrays.setAll(unpacked[section], sections[section]::get);
            }
            unpacked[section][key & BlockSection.SIZE - 1] = state;
        });
        for (int i = 0; i < sections.length; i++) {
            if (unpacked[i] != null) {
                for (int index = 0; index < BlockSection.SIZE; index++) {
                    if (unpacked[i][index] == Blocks.UNKNOWN) {
                        unknown.put(i << 12 | index, Blocks.UNKNOWN);
                        unpacked[i][index] = Blocks.AIR;
                    }
                }
                sections[i] = cache.share(BlockSection.of(unpacked[i]));
            }
        }
        overrides = unknown;
    }

    private static int key(int x, int offset, int z) {
        return offset >> 4 << 12 | BlockSection.index(x, offset, z);
    }
}
