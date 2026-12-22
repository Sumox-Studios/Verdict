package net.sumox.verdict.depthmask;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Map;
import net.sumox.verdict.world.ChunkView;
import net.sumox.verdict.world.SectionCache;
import net.sumox.verdict.world.SharedCache;
import org.junit.jupiter.api.Test;

class ChunkRewriterTest {
    private static final int DEEP_COLUMN = 5;

    private final SectionCache sections = new SectionCache();

    private MaskedChunk chunk(ChunkRewriter packet, int hideable) {
        return new MaskedChunk(
                packet.chunkX(),
                packet.chunkZ(),
                new ChunkView(-64, packet.sections()),
                hideable,
                FakeSection.uniform(FakeServer.DEEPSLATE),
                FakeServer.BEDROCK,
                sections,
                0);
    }

    private ChunkRewriter read(FakeChunk chunk) {
        return new ChunkRewriter(
                chunk.packet(LightFormat.LONGS).toByteArray(), LightFormat.LONGS, sections, new SharedCache<>());
    }

    @Test
    void nothingMaskedMeansNothingChanged() {
        FakeChunk real = new FakeChunk(3, -4).base();
        ChunkRewriter packet = read(real);

        assertArrayEquals(real.packet(LightFormat.LONGS).toByteArray(), packet.write(chunk(packet, 4)));
    }

    @Test
    void readsBlockEntitiesByPosition() {
        ChunkRewriter packet = read(new FakeChunk(3, -4).base());

        assertEquals(1, packet.blockEntities().size());
        assertEquals(9, packet.blockEntities().get(MaskedChunk.key(6, -30, 6)).type());
    }

    @Test
    void heightmapNeverShowsHowDeepAHoleIs() {
        FakeChunk real = new FakeChunk(0, 0).dig(DEEP_COLUMN, -50, 63, 0).dig(DEEP_COLUMN + 1, 10, 63, 0);
        ChunkRewriter packet = read(real);
        MaskedChunk chunk = chunk(packet, 4);
        for (int i = 0; i < 4; i++) {
            chunk.mask(i);
        }
        byte[] written = packet.write(chunk);

        Map<Integer, Integer> expected = Map.of(DEEP_COLUMN, 64, DEEP_COLUMN + 1, 74, 0, 128);
        ByteReader reader = new ByteReader(written);
        reader.readBytes(8);
        reader.readVarInt();
        reader.readVarInt();
        reader.readVarInt();
        long[] values = new long[37];
        for (int i = 0; i < values.length; i++) {
            values[i] = reader.readLong();
        }
        expected.forEach((column, height) ->
                assertEquals(height.longValue(), values[column / 7] >>> column % 7 * 9 & 511, "column " + column));
    }

    @Test
    void refusesInvalidData() {
        byte[] body = new FakeChunk(0, 0).packet(LightFormat.LONGS).toByteArray();
        byte[] cut = Arrays.copyOf(body, body.length / 2);

        assertThrows(
                RuntimeException.class, () -> new ChunkRewriter(cut, LightFormat.LONGS, sections, new SharedCache<>()));
    }
}
