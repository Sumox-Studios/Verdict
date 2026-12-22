package net.sumox.verdict.depthmask;

import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.sumox.verdict.world.BlockSection;
import net.sumox.verdict.world.ChunkParser;
import net.sumox.verdict.world.SectionCache;
import net.sumox.verdict.world.SharedCache;

/** Decodes packets the way the Minecraft client does, without using the code that wrote them. */
final class FakeClient {
    static final int MIN_Y = -64;

    private final Map<Long, int[][]> chunks = new HashMap<>();
    private final Map<String, byte[]> blockEntities = new TreeMap<>();
    private final Map<Long, Map<Integer, LightLayer>> blockLight = new HashMap<>();
    private final Map<Integer, double[]> entities = new HashMap<>();
    private final List<FakeServer.Sent> packets = new ArrayList<>();

    void enterWorld() {
        chunks.clear();
        blockEntities.clear();
        blockLight.clear();
        entities.clear();
    }

    int block(int x, int y, int z) {
        int[][] chunk = chunks.get(MaskedChunk.key(x >> 4, z >> 4));
        return chunk[y - MIN_Y >> 4][BlockSection.index(x, y, z)];
    }

    /** Whether any received packet of a type contains some bytes. */
    boolean received(PacketType.Play.Server type) {
        return packets.stream().anyMatch(packet -> packet.type() == type);
    }

    void receive(FakeServer.Sent packet) {
        packets.add(packet);
        ByteReader reader = new ByteReader(packet.body());
        switch (packet.type()) {
            case CHUNK_DATA -> chunk(packet.body());
            case MULTI_BLOCK_CHANGE -> {
                long section = reader.readLong();
                int x = (int) (section >> 42) << 4;
                int y = (int) (section << 44 >> 44) << 4;
                int z = (int) (section << 22 >> 42) << 4;
                int count = reader.readVarInt();
                for (int i = 0; i < count; i++) {
                    long value = reader.readVarLong();
                    set(x + (int) (value >> 8 & 15), y + (int) (value & 15), z + (int) (value >> 4 & 15), value >> 12);
                }
            }
            case BLOCK_CHANGE -> {
                long position = reader.readLong();
                set(x(position), y(position), z(position), reader.readVarInt());
            }
            case BLOCK_ENTITY_DATA -> {
                long position = reader.readLong();
                reader.readVarInt();
                blockEntities.put(
                        x(position) + " " + y(position) + " " + z(position), reader.readBytes(reader.remaining()));
            }
            case UPDATE_LIGHT -> light(reader.readVarInt(), reader.readVarInt(), reader);
            case SPAWN_ENTITY -> {
                int id = reader.readVarInt();
                reader.readBytes(16);
                reader.readVarInt();
                entities.put(id, new double[] {
                    Double.longBitsToDouble(reader.readLong()),
                    Double.longBitsToDouble(reader.readLong()),
                    Double.longBitsToDouble(reader.readLong())
                });
            }
            case DESTROY_ENTITIES -> {
                int count = reader.readVarInt();
                for (int i = 0; i < count; i++) {
                    entities.remove(reader.readVarInt());
                }
            }
            default -> {
                // Only recorded.
            }
        }
    }

    private void chunk(byte[] body) {
        ByteReader reader = new ByteReader(body);
        int chunkX = reader.readInt();
        int chunkZ = reader.readInt();
        int heightmaps = reader.readVarInt();
        for (int i = 0; i < heightmaps; i++) {
            reader.readVarInt();
            reader.readBytes(reader.readVarInt() * 8);
        }
        BlockSection[] sections = ChunkParser.parse(reader.readBytes(reader.readVarInt()), new SectionCache());
        int[][] blocks = new int[sections.length][BlockSection.SIZE];
        for (int i = 0; i < sections.length; i++) {
            for (int index = 0; index < BlockSection.SIZE; index++) {
                blocks[i][index] = sections[i].get(index);
            }
        }
        chunks.put(MaskedChunk.key(chunkX, chunkZ), blocks);
        int count = reader.readVarInt();
        for (int i = 0; i < count; i++) {
            int column = reader.readByte() & 0xFF;
            int y = reader.readShort();
            reader.readVarInt();
            int start = reader.position();
            reader.skipNbt();
            blockEntities.put(
                    (chunkX * 16 + (column >> 4)) + " " + y + " " + (chunkZ * 16 + (column & 15)),
                    reader.slice(start, reader.position()));
        }
        light(chunkX, chunkZ, reader);
        if (reader.remaining() != 0) {
            throw new AssertionError(reader.remaining() + " bytes left in the chunk packet");
        }
    }

    private void light(int chunkX, int chunkZ, ByteReader reader) {
        LightData light = LightData.read(reader, LightFormat.ofServer(), new SharedCache<>());
        Map<Integer, LightLayer> layers =
                blockLight.computeIfAbsent(MaskedChunk.key(chunkX, chunkZ), key -> new HashMap<>());
        for (int i = 0; i < light.size(); i++) {
            LightLayer layer = light.block(i);
            if (layer != null) {
                layers.put(i, layer);
            }
        }
    }

    private void set(int x, int y, int z, long state) {
        chunks.get(MaskedChunk.key(x >> 4, z >> 4))[y - MIN_Y >> 4][BlockSection.index(x, y, z)] = (int) state;
        // A block entity disappears together with its block.
        blockEntities.remove(x + " " + y + " " + z);
    }

    private static int x(long position) {
        return (int) (position >> 38);
    }

    private static int y(long position) {
        return (int) (position << 52 >> 52);
    }

    private static int z(long position) {
        return (int) (position << 26 >> 38);
    }

    Map<Long, int[][]> chunks() {
        return chunks;
    }

    Map<String, byte[]> blockEntities() {
        return blockEntities;
    }

    Map<Long, Map<Integer, LightLayer>> blockLight() {
        return blockLight;
    }

    Map<Integer, double[]> entities() {
        return entities;
    }

    List<FakeServer.Sent> packets() {
        return packets;
    }
}
