package net.sumox.verdict.depthmask;

import java.util.HashMap;
import java.util.Map;
import net.sumox.verdict.world.BlockSection;
import net.sumox.verdict.world.ChunkParser;
import net.sumox.verdict.world.SectionCache;
import net.sumox.verdict.world.SharedCache;

/** Splits a chunk packet into its parts, and writes it again with some sections replaced. */
final class ChunkRewriter {
    private static final int COLUMNS = 16 * 16;

    private final byte[] body;
    private final LightFormat lightFormat;
    private final int chunkX;
    private final int chunkZ;
    // Two numbers per heightmap: its type and where its data starts.
    private final int[] heightmaps;
    private final byte[] data;
    private final ChunkParser.Layout layout;
    // Three numbers per block entity: where it starts, where it ends and its height in the world.
    private final int[] blockEntities;
    private final Map<Integer, HiddenBlockEntity> blockEntityData = new HashMap<>();
    private final LightData light;

    /**
     * Reads a packet.
     *
     * @throws RuntimeException if the packet isn't valid
     */
    ChunkRewriter(byte[] body, LightFormat lightFormat, SectionCache sections, SharedCache<LightLayer> lights) {
        this.body = body;
        this.lightFormat = lightFormat;
        ByteReader reader = new ByteReader(body);
        chunkX = reader.readInt();
        chunkZ = reader.readInt();
        heightmaps = new int[reader.readCount() * 2];
        for (int i = 0; i < heightmaps.length; i += 2) {
            heightmaps[i] = reader.readVarInt();
            heightmaps[i + 1] = reader.position();
            reader.readBytes(reader.readCount() * Long.BYTES);
        }
        data = reader.readBytes(reader.readCount());
        layout = ChunkParser.parseLayout(data, sections);
        blockEntities = new int[reader.readCount() * 3];
        for (int i = 0; i < blockEntities.length; i += 3) {
            blockEntities[i] = reader.position();
            int column = reader.readByte() & 0xFF;
            int y = reader.readShort();
            int type = reader.readVarInt();
            int start = reader.position();
            reader.skipNbt();
            blockEntities[i + 1] = reader.position();
            blockEntities[i + 2] = y;
            if (reader.position() - start > 1) {
                blockEntityData.put(
                        MaskedChunk.key(column >> 4, y, column & 15),
                        new HiddenBlockEntity(type, reader.slice(start, reader.position())));
            }
        }
        light = LightData.read(reader, lightFormat, lights);
    }

    int chunkX() {
        return chunkX;
    }

    int chunkZ() {
        return chunkZ;
    }

    BlockSection[] sections() {
        return layout.sections();
    }

    /** Everything that is saved about the block entities, by {@link MaskedChunk#key}. */
    Map<Integer, HiddenBlockEntity> blockEntities() {
        return blockEntityData;
    }

    LightData light() {
        return light;
    }

    /**
     * Writes the packet with the hidden sections of a chunk replaced. Changes the light of this object.
     *
     * @param chunk the chunk, which knows what is hidden and what is shown instead
     */
    byte[] write(MaskedChunk chunk) {
        ByteWriter writer = new ByteWriter(body.length);
        writer.writeInt(chunkX).writeInt(chunkZ);
        writeHeightmaps(writer, chunk);
        byte[] masked = maskedData(chunk);
        writer.writeVarInt(masked.length).writeBytes(masked);
        writeBlockEntities(writer, chunk);
        for (int index = 0; index < light.size(); index++) {
            if (chunk.isLightMasked(index)) {
                light.set(index, LightLayer.EMPTY, LightLayer.EMPTY);
            }
        }
        light.write(writer, lightFormat);
        return writer.toByteArray();
    }

    /** The surface can be below the limit, for example over a ravine. That would show how deep it is. */
    private void writeHeightmaps(ByteWriter writer, MaskedChunk chunk) {
        writer.writeVarInt(heightmaps.length / 2);
        int height = layout.sections().length * 16;
        // A heightmap holds numbers from 0 to the height of the world.
        int bits = Integer.SIZE - Integer.numberOfLeadingZeros(height);
        int perLong = Long.SIZE / bits;
        long mask = (1L << bits) - 1;
        for (int i = 0; i < heightmaps.length; i += 2) {
            ByteReader reader = new ByteReader(body);
            reader.readBytes(heightmaps[i + 1]);
            long[] values = new long[reader.readCount()];
            for (int j = 0; j < values.length; j++) {
                values[j] = reader.readLong();
            }
            if (values.length == (COLUMNS + perLong - 1) / perLong) {
                for (int column = 0; column < COLUMNS; column++) {
                    int shift = column % perLong * bits;
                    long value = values[column / perLong] >>> shift & mask;
                    int top = chunk.fakeTop();
                    if (value < top && chunk.isMasked((int) Math.max(0, value - 1) >> 4)) {
                        values[column / perLong] = values[column / perLong] & ~(mask << shift) | (long) top << shift;
                    }
                }
            }
            writer.writeVarInt(heightmaps[i]).writeVarInt(values.length);
            for (long value : values) {
                writer.writeLong(value);
            }
        }
    }

    private byte[] maskedData(MaskedChunk chunk) {
        ByteWriter writer = new ByteWriter(data.length);
        int start = 0;
        for (int i = 0; i < layout.sections().length; i++) {
            int end = layout.ends()[i];
            if (chunk.isMasked(i)) {
                chunk.fake(i).write(writer);
                // The biomes stay real, see docs/depth-mask.md.
                writer.writeBytes(data, layout.biomes()[i], end);
            } else {
                writer.writeBytes(data, start, end);
            }
            start = end;
        }
        return writer.toByteArray();
    }

    private void writeBlockEntities(ByteWriter writer, MaskedChunk chunk) {
        ByteWriter kept = new ByteWriter(64);
        int count = 0;
        for (int i = 0; i < blockEntities.length; i += 3) {
            if (!chunk.isMaskedAt(blockEntities[i + 2])) {
                kept.writeBytes(body, blockEntities[i], blockEntities[i + 1]);
                count++;
            }
        }
        writer.writeVarInt(count).writeBytes(kept.toByteArray());
    }
}
