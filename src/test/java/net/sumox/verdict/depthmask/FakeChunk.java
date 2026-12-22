package net.sumox.verdict.depthmask;

import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import java.util.Arrays;
import java.util.TreeMap;
import net.sumox.verdict.world.BlockSection;

/** The real content of a chunk: stone with some secrets below the limit. */
final class FakeChunk {
    private static final int SECTIONS = 24;
    private static final int GROUND = 64;

    private final int chunkX;
    private final int chunkZ;
    private final int[][] blocks = new int[SECTIONS][BlockSection.SIZE];
    private final TreeMap<Integer, byte[]> blockEntities = new TreeMap<>();
    private final byte[] torchLight = new byte[LightLayer.SIZE];

    FakeChunk(int chunkX, int chunkZ) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        for (int section = 0; section < SECTIONS; section++) {
            Arrays.fill(blocks[section], section * 16 + FakeClient.MIN_Y < GROUND ? FakeServer.STONE : 0);
        }
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                set(x, FakeClient.MIN_Y, z, FakeServer.BEDROCK);
            }
        }
        torchLight[5] = 14;
    }

    FakeChunk set(int x, int y, int z, int state) {
        blocks[y - FakeClient.MIN_Y >> 4][BlockSection.index(x, y, z)] = state;
        return this;
    }

    /** Digs a hole from one height to another, both included. */
    FakeChunk dig(int x, int fromY, int toY, int z) {
        for (int y = fromY; y <= toY; y++) {
            set(x, y, z, 0);
        }
        return this;
    }

    /** Adds a cave with a diamond block and a spawner in it. */
    FakeChunk base() {
        for (int x = 4; x < 12; x++) {
            for (int z = 4; z < 12; z++) {
                dig(x, -30, -26, z);
            }
        }
        set(5, -30, 5, FakeServer.DIAMONDS);
        set(6, -30, 6, FakeServer.SPAWNER);
        // An NBT compound with one byte in it.
        blockEntities.put(MaskedChunk.key(6, -30, 6), new byte[] {10, 1, 0, 1, 'a', 9, 0});
        return this;
    }

    void send(FakeServer server) {
        server.send(PacketType.Play.Server.CHUNK_DATA, packet(LightFormat.ofServer()));
    }

    ByteWriter packet(LightFormat lightFormat) {
        ByteWriter data = new ByteWriter(100_000);
        for (int[] section : blocks) {
            data.writeShort(4096).writeShort(0).writeByte(15);
            for (int start = 0; start < BlockSection.SIZE; start += 4) {
                long packed = 0;
                for (int i = 0; i < 4; i++) {
                    packed |= (long) section[start + i] << i * 15;
                }
                data.writeLong(packed);
            }
            data.writeByte(0).writeVarInt(3);
        }
        byte[] sections = data.toByteArray();
        ByteWriter body = new ByteWriter(sections.length + 5000)
                .writeInt(chunkX)
                .writeInt(chunkZ)
                .writeVarInt(1)
                .writeVarInt(4);
        heightmap(body);
        body.writeVarInt(sections.length).writeBytes(sections).writeVarInt(blockEntities.size());
        blockEntities.forEach((key, nbt) -> body.writeByte((key & 15) << 4 | key >> 4 & 15)
                .writeShort(key >> 8)
                .writeVarInt(9)
                .writeBytes(nbt));
        LightData light = new LightData(SECTIONS + 2);
        for (int i = 0; i < SECTIONS + 2; i++) {
            light.set(i, LightLayer.EMPTY, LightLayer.EMPTY);
        }
        // The section from -32 to -17, where the base is.
        light.set(3, LightLayer.EMPTY, new LightLayer(torchLight));
        light.write(body, lightFormat);
        return body;
    }

    private void heightmap(ByteWriter body) {
        long[] values = new long[37];
        for (int column = 0; column < 256; column++) {
            int top = SECTIONS * 16 - 1;
            while (top >= 0 && blocks[top >> 4][(top & 15) << 8 | column] == 0) {
                top--;
            }
            values[column / 7] |= (top + 1L) << column % 7 * 9;
        }
        body.writeVarInt(values.length);
        for (long value : values) {
            body.writeLong(value);
        }
    }

    int chunkX() {
        return chunkX;
    }

    int chunkZ() {
        return chunkZ;
    }

    int[][] blocks() {
        return blocks;
    }

    TreeMap<Integer, byte[]> blockEntities() {
        return blockEntities;
    }
}
