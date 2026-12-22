package net.sumox.verdict.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BlockSectionTest {
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 21, 31})
    void everyBlockIsReadFromItsPlace(int bits) {
        int perLong = Long.SIZE / bits;
        long mask = (1L << bits) - 1;
        long[] data = new long[(BlockSection.SIZE + perLong - 1) / perLong];
        for (int i = 0; i < BlockSection.SIZE; i++) {
            data[i / perLong] |= (i * 31L + 7 & mask) << i % perLong * bits;
        }
        BlockSection section = new BlockSection(bits, new int[0], data);
        for (int i = 0; i < BlockSection.SIZE; i++) {
            assertEquals((int) (i * 31L + 7 & mask), section.get(i));
        }
    }
}
