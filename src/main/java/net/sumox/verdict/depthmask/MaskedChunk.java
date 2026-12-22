package net.sumox.verdict.depthmask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.sumox.verdict.world.BlockSection;
import net.sumox.verdict.world.ChunkView;
import net.sumox.verdict.world.SectionCache;
import org.jspecify.annotations.Nullable;

/**
 * What the server really sent for one chunk, and which part of it the client doesn't know.
 *
 * <p>Sections are counted from the bottom of the world. Not thread-safe, the owner must guard it.
 */
final class MaskedChunk {
    /** One bit per section, and one of them stays free for the sign. */
    static final int MAX_HIDDEN_SECTIONS = 63;
    /** Light is only a detail, so a huge explosion may leave some of it outdated. */
    private static final int MAX_CHANGES = 4096;

    private final int chunkX;
    private final int chunkZ;
    private final ChunkView real;
    // How many sections are below the limit.
    private final int hideable;
    private final FakeSection filler;
    private final int bedrock;
    private final SectionCache cache;
    private final @Nullable LightLayer[] sky;
    private final @Nullable LightLayer[] block;
    private final Map<Integer, HiddenBlockEntity> blockEntities = new HashMap<>();
    // Blocks that changed after the server sent the light around them.
    private final Set<Integer> changedSinceLight = new HashSet<>();
    private long refreshLightAt;
    private final long[] seenUntil;
    private @Nullable Column column;
    private FakeSection bottom;
    private long masked;

    MaskedChunk(
            int chunkX,
            int chunkZ,
            ChunkView real,
            int hideable,
            FakeSection filler,
            int bedrock,
            SectionCache cache,
            long now) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.real = real;
        this.hideable = hideable;
        this.filler = filler;
        this.bottom = filler;
        this.bedrock = bedrock;
        this.cache = cache;
        // The section below the world only exists for light.
        this.sky = new LightLayer[hideable + 1];
        this.block = new LightLayer[hideable + 1];
        this.seenUntil = new long[hideable];
        Arrays.fill(seenUntil, now);
    }

    /** The position of a block in a chunk as one number. */
    static int key(int x, int y, int z) {
        return y << 8 | (z & 15) << 4 | x & 15;
    }

    /** The position of a chunk as one number. */
    static long key(int chunkX, int chunkZ) {
        return (long) chunkX << 32 | chunkZ & 0xFFFFFFFFL;
    }

    int chunkX() {
        return chunkX;
    }

    int chunkZ() {
        return chunkZ;
    }

    int minY() {
        return real.minY();
    }

    int hideable() {
        return hideable;
    }

    /** The hidden sections, as one bit each. */
    long masked() {
        return masked;
    }

    boolean isMasked(int section) {
        return section >= 0 && section < hideable && (masked & 1L << section) != 0;
    }

    /** Whether a height in the world is hidden. Everything below the world counts as its lowest section. */
    boolean isMaskedAt(int y) {
        return isMasked(Math.max(0, y - real.minY() >> 4));
    }

    /** Light has one section more at the bottom, which is hidden together with the lowest one. */
    boolean isLightMasked(int lightSection) {
        return isMasked(Math.max(0, lightSection - 1));
    }

    /** Hides a section. The caller has to tell the client. */
    void mask(int section) {
        if (section == 0) {
            bottom = FakeSection.withBedrock(real.section(0, cache), filler.filler(), bedrock, cache);
        }
        masked |= 1L << section;
    }

    /** Shows a section. The caller has to tell the client. */
    void unmask(int section) {
        masked &= ~(1L << section);
    }

    FakeSection fake(int section) {
        return section == 0 ? bottom : filler;
    }

    BlockSection realSection(int section) {
        return real.section(section, cache);
    }

    /** The height of the highest hidden block, counted from the bottom of the world, plus 1. */
    int fakeTop() {
        return (Long.SIZE - Long.numberOfLeadingZeros(masked)) * 16;
    }

    /** Records that the server changed a block. Returns the old one. */
    int setBlock(int x, int y, int z, int state) {
        int old = real.get(x, y, z);
        if (old == state) {
            return old;
        }
        real.set(x, y, z, state, cache);
        column = null;
        // If the new block has data as well, the server sends it afterwards.
        blockEntities.remove(key(x, y, z));
        if (y - real.minY() >> 4 < hideable && changedSinceLight.size() < MAX_CHANGES) {
            changedSinceLight.add(key(x, y, z));
        }
        return old;
    }

    Map<Integer, HiddenBlockEntity> blockEntities() {
        return blockEntities;
    }

    // Light

    /** Remembers the light below the limit. */
    void storeLight(LightData light) {
        changedSinceLight.removeIf(key -> {
            int section = ((key >> 8) - real.minY() >> 4) + 1;
            return light.sky(section) != null || light.block(section) != null;
        });
        for (int i = 0; i < sky.length; i++) {
            LightLayer newSky = light.sky(i);
            LightLayer newBlock = light.block(i);
            sky[i] = newSky == null ? sky[i] : newSky;
            block[i] = newBlock == null ? block[i] : newBlock;
        }
    }

    /**
     * The light to send for some sections.
     *
     * @param sections one bit per section
     * @param real whether to send the real light, or none at all
     */
    LightData light(long sections, boolean real) {
        LightData light = new LightData(sky.length);
        for (int i = 0; i < sky.length; i++) {
            if ((sections & 1L << Math.max(0, i - 1)) != 0) {
                light.set(i, real ? sky[i] : LightLayer.EMPTY, real ? block[i] : LightLayer.EMPTY);
            }
        }
        return light;
    }

    /**
     * Plans to let the client calculate the light around changed blocks again.
     *
     * <p>The server only sends light once, together with the chunk. After that every client works it out on its own,
     * but a client can't do that for changes it never heard of.
     */
    void planLightRefresh(long time) {
        if (!changedSinceLight.isEmpty() && refreshLightAt == 0) {
            refreshLightAt = Math.max(1, time);
        }
    }

    boolean needsLightRefresh(long now) {
        return refreshLightAt != 0 && now >= refreshLightAt;
    }

    /** The visible blocks that changed after the server sent the light, by section. Ends the plan. */
    Map<Integer, List<Integer>> takeLightRefresh() {
        refreshLightAt = 0;
        Map<Integer, List<Integer>> bySection = new HashMap<>();
        for (int key : changedSinceLight) {
            int section = (key >> 8) - real.minY() >> 4;
            if (!isMasked(section)) {
                bySection.computeIfAbsent(section, unused -> new ArrayList<>()).add(key);
            }
        }
        return bySection;
    }

    // Openings

    /** An immutable copy of the real blocks. */
    Column column() {
        Column result = column;
        if (result == null) {
            BlockSection[] sections = new BlockSection[real.sectionCount()];
            for (int i = 0; i < sections.length; i++) {
                sections[i] = realSection(i);
            }
            result = new Column(chunkX, chunkZ, real.minY(), sections);
            column = result;
        }
        return result;
    }

    void markSeen(int section, long until) {
        seenUntil[section] = until;
    }

    boolean isSeen(int section, long now) {
        return seenUntil[section] - now > 0;
    }

    /** Takes over what was visible through openings when the server sends the same chunk again. */
    void copySeen(MaskedChunk old) {
        System.arraycopy(old.seenUntil, 0, seenUntil, 0, Math.min(old.seenUntil.length, seenUntil.length));
    }
}
