package net.sumox.verdict.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ChunkParserTest {
    private final SectionCache cache = new SectionCache();

    private static int[] randomValues(int limit) {
        return new Random(1).ints(BlockSection.SIZE, 0, limit).toArray();
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 5, 6, 7, 8})
    void readsPalettes(int bits) {
        int[] palette = new Random(2).ints(1 << bits, 0, 30_000).toArray();
        int[] values = randomValues(palette.length);

        BlockSection section =
                ChunkParser.parse(new TestChunks().packed(bits, palette, values).bytes(), cache)[0];

        for (int i = 0; i < BlockSection.SIZE; i++) {
            assertEquals(palette[values[i]], section.get(i));
        }
    }

    @Test
    void readsGlobalIds() {
        int[] values = randomValues(1 << 15);

        BlockSection section = ChunkParser.parse(
                new TestChunks().packed(15, new int[0], values).bytes(), cache)[0];

        for (int i = 0; i < BlockSection.SIZE; i++) {
            assertEquals(values[i], section.get(i));
        }
    }

    @Test
    void readsSectionsInOrderAndSkipsBiomes() {
        byte[] bytes = new TestChunks()
                .uniform(1)
                .uniformWithBiomes(2, 1)
                .uniformWithBiomes(3, 7)
                .uniform(4000)
                .bytes();

        int[] states = Arrays.stream(ChunkParser.parse(bytes, cache))
                .mapToInt(section -> section.get(0))
                .toArray();

        assertEquals("[1, 2, 3, 4000]", Arrays.toString(states));
    }

    @Test
    void sharesEqualSections() {
        byte[] bytes = new TestChunks()
                .packed(4, new int[] {0, 5}, new int[BlockSection.SIZE])
                .bytes();
        int[] other = new int[BlockSection.SIZE];
        other[7] = 1;

        BlockSection first = ChunkParser.parse(bytes, cache)[0];

        assertSame(first, ChunkParser.parse(bytes, cache)[0]);
        assertNotSame(
                first,
                ChunkParser.parse(
                        new TestChunks().packed(4, new int[] {0, 5}, other).bytes(), cache)[0]);
    }

    @Test
    void rejectsBrokenData() {
        byte[] valid = new TestChunks()
                .packed(4, new int[] {0, 5}, new int[BlockSection.SIZE])
                .bytes();

        for (int length = 1; length < valid.length; length++) {
            byte[] cut = Arrays.copyOf(valid, length);
            assertThrows(IllegalArgumentException.class, () -> ChunkParser.parse(cut, cache));
        }
    }

    @Test
    void packsAndUnpacksStates() {
        int[] states = randomValues(20_000);

        BlockSection section = BlockSection.of(states);

        for (int i = 0; i < BlockSection.SIZE; i++) {
            assertEquals(states[i], section.get(i));
        }
    }
}
