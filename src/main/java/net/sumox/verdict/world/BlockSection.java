package net.sumox.verdict.world;

import java.util.Arrays;
import java.util.function.ToIntFunction;

/**
 * An immutable 16x16x16 cube of block states, packed the way the server sends it. Safe to share between players and
 * threads.
 */
public final class BlockSection {
    public static final int SIZE = 16 * 16 * 16;

    private static final int INVERSE_SHIFT = 20;

    /** How many values fit in one long, by the bits per value. */
    private static final int[] PER_LONG = new int[Integer.SIZE + 1];

    private static final int[] INVERSE = new int[Integer.SIZE + 1];

    static {
        for (int bits = 1; bits <= Integer.SIZE; bits++) {
            PER_LONG[bits] = Long.SIZE / bits;
            // Rounded up, which gives the exact result for every index in a section.
            INVERSE[bits] = (1 << INVERSE_SHIFT) / PER_LONG[bits] + 1;
        }
    }

    private static final int NO_SUMMARY = -1;
    private static final int[] NO_PALETTE = {};
    private static final long[] NO_DATA = {};

    // Empty if the data holds global IDs.
    private final int[] palette;
    // Empty if the whole section is palette[0].
    private final long[] data;
    private final int bits;
    private final int hash;
    // Only depends on the blocks. Two threads may calculate it at the same time, with the same result.
    private int summary = NO_SUMMARY;

    /**
     * Creates a section. The arrays must not be changed afterwards.
     *
     * @param bits bits per block, or 0 if the whole section is one state
     * @param palette the states the data refers to, or empty if the data holds global IDs
     * @param data the packed blocks, where no block spans two longs
     */
    BlockSection(int bits, int[] palette, long[] data) {
        if (bits == 0 ? palette.length != 1 : data.length != dataLength(bits)) {
            throw new IllegalArgumentException("Section data doesn't match its size");
        }
        this.bits = bits;
        this.palette = palette;
        this.data = data;
        this.hash = 31 * (31 * bits + Arrays.hashCode(palette)) + Arrays.hashCode(data);
    }

    /** Creates a section that is one state everywhere. */
    public static BlockSection uniform(int state) {
        return new BlockSection(0, new int[] {state}, NO_DATA);
    }

    /** Creates a section by asking for the state of every block. */
    public static BlockSection create(StateSource source) {
        int[] states = new int[SIZE];
        for (int i = 0; i < SIZE; i++) {
            states[i] = source.get(i & 15, i >> 8, i >> 4 & 15);
        }
        return of(states);
    }

    /** Packs a list of states, ordered by {@link #index}. */
    static BlockSection of(int[] states) {
        int first = states[0];
        int max = 0;
        boolean uniform = true;
        for (int state : states) {
            uniform &= state == first;
            max = Math.max(max, state);
        }
        if (uniform) {
            return uniform(first);
        }
        int bits = Integer.SIZE - Integer.numberOfLeadingZeros(max);
        int perLong = Long.SIZE / bits;
        long[] data = new long[dataLength(bits)];
        for (int i = 0; i < SIZE; i++) {
            data[i / perLong] |= (long) states[i] << i % perLong * bits;
        }
        return new BlockSection(bits, NO_PALETTE, data);
    }

    /** How many longs a section needs. */
    static int dataLength(int bits) {
        int perLong = Long.SIZE / bits;
        return (SIZE + perLong - 1) / perLong;
    }

    /** The position of a block in the section. Only the lowest 4 bits of each coordinate count. */
    public static int index(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | x & 15;
    }

    public int get(int index) {
        if (bits == 0) {
            return palette[0];
        }
        // The same as a division, but this runs millions of times per second.
        int perLong = PER_LONG[bits];
        int word = index * INVERSE[bits] >>> INVERSE_SHIFT;
        int value = (int) (data[word] >>> (index - word * perLong) * bits & (1L << bits) - 1);
        if (palette.length == 0) {
            return value;
        }
        // The server never sends an index outside the palette, but another plugin could.
        return value < palette.length ? palette[value] : Blocks.UNKNOWN;
    }

    /** Whether every block is certainly the same. */
    public boolean isUniform() {
        return bits == 0;
    }

    /**
     * A number that is calculated from the blocks once and then remembered, for everyone who shares this section.
     *
     * @param function always the same function, with a result of 0 or higher
     */
    public int summary(ToIntFunction<BlockSection> function) {
        int result = summary;
        if (result == NO_SUMMARY) {
            result = function.applyAsInt(this);
            summary = result;
        }
        return result;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BlockSection section
                && hash == section.hash
                && bits == section.bits
                && Arrays.equals(palette, section.palette)
                && Arrays.equals(data, section.data);
    }

    @Override
    public int hashCode() {
        return hash;
    }

    /** Where to get the blocks of a section, with coordinates from 0 to 15. */
    @FunctionalInterface
    public interface StateSource {
        int get(int x, int y, int z);
    }
}
