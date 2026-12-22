package net.sumox.verdict.world;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads only the blocks from the section data of a chunk packet, in the format used since Minecraft 26.1. Biomes are
 * skipped.
 */
public final class ChunkParser {
    private static final VarHandle LONG = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.BIG_ENDIAN);
    private static final int[] NO_PALETTE = {};
    private static final int BIOMES_PER_SECTION = 4 * 4 * 4;
    private static final int MAX_BITS = 31;
    // Below this, the palette is always sent and every block takes 4 bits.
    private static final int MIN_BLOCK_PALETTE_BITS = 4;
    private static final int MAX_BLOCK_PALETTE_BITS = 8;
    private static final int MAX_BIOME_PALETTE_BITS = 3;

    private final byte[] bytes;
    private int position;

    private ChunkParser(byte[] bytes) {
        this.bytes = bytes;
    }

    /**
     * Reads all sections, from the bottom of the world to the top.
     *
     * @param bytes the section data
     * @param cache where equal sections are shared
     * @return the sections
     * @throws IllegalArgumentException if the data is not valid
     */
    public static BlockSection[] parse(byte[] bytes, SectionCache cache) {
        return parseLayout(bytes, cache).sections();
    }

    /** Like {@link #parse}, but also tells where each section is. */
    public static Layout parseLayout(byte[] bytes, SectionCache cache) {
        try {
            return new ChunkParser(bytes).layout(cache);
        } catch (IndexOutOfBoundsException e) {
            throw new IllegalArgumentException("Chunk data ends too early", e);
        }
    }

    private Layout layout(SectionCache cache) {
        List<BlockSection> sections = new ArrayList<>();
        List<Integer> biomes = new ArrayList<>();
        List<Integer> ends = new ArrayList<>();
        while (position < bytes.length) {
            // The number of blocks and the number of fluids.
            position += 2 * Short.BYTES;
            sections.add(cache.share(blocks()));
            biomes.add(position);
            skipBiomes();
            ends.add(position);
        }
        return new Layout(
                sections.toArray(BlockSection[]::new),
                biomes.stream().mapToInt(Integer::intValue).toArray(),
                ends.stream().mapToInt(Integer::intValue).toArray());
    }

    /**
     * The sections of a chunk and where they are in the data. A section starts where the one below it ends.
     *
     * @param sections the blocks
     * @param biomes where the biomes of each section start
     * @param ends where each section ends
     */
    public record Layout(BlockSection[] sections, int[] biomes, int[] ends) {}

    private BlockSection blocks() {
        int bits = bits();
        if (bits == 0) {
            return BlockSection.uniform(varInt());
        }
        int[] palette = NO_PALETTE;
        if (bits <= MAX_BLOCK_PALETTE_BITS) {
            bits = Math.max(bits, MIN_BLOCK_PALETTE_BITS);
            palette = new int[count()];
            for (int i = 0; i < palette.length; i++) {
                palette[i] = varInt();
            }
            if (palette.length == 0) {
                throw new IllegalArgumentException("Empty palette");
            }
        }
        long[] data = new long[BlockSection.dataLength(bits)];
        for (int i = 0; i < data.length; i++) {
            data[i] = (long) LONG.get(bytes, position);
            position += Long.BYTES;
        }
        return new BlockSection(bits, palette, data);
    }

    private void skipBiomes() {
        int bits = bits();
        if (bits == 0) {
            varInt();
            return;
        }
        if (bits <= MAX_BIOME_PALETTE_BITS) {
            int length = count();
            for (int i = 0; i < length; i++) {
                varInt();
            }
        }
        int perLong = Long.SIZE / bits;
        position += (BIOMES_PER_SECTION + perLong - 1) / perLong * Long.BYTES;
        if (position > bytes.length) {
            throw new IndexOutOfBoundsException(position);
        }
    }

    private int bits() {
        int bits = bytes[position++];
        if (bits < 0 || bits > MAX_BITS) {
            throw new IllegalArgumentException("Invalid bits per entry: " + bits);
        }
        return bits;
    }

    /** Reads a length. Every entry takes at least one byte, so a longer list can't be valid. */
    private int count() {
        int count = varInt();
        if (count < 0 || count > bytes.length - position) {
            throw new IllegalArgumentException("Invalid palette size: " + count);
        }
        return count;
    }

    private int varInt() {
        int value = 0;
        for (int shift = 0; shift < Integer.SIZE; shift += 7) {
            byte next = bytes[position++];
            value |= (next & 0x7F) << shift;
            if (next >= 0) {
                return value;
            }
        }
        throw new IllegalArgumentException("Number is too long");
    }
}
