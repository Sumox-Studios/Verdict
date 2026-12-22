package net.sumox.verdict.client;

import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.protocol.world.chunk.BaseChunk;
import com.github.retrooper.packetevents.protocol.world.chunk.Column;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChunkData;
import net.sumox.verdict.world.BlockSection;
import net.sumox.verdict.world.ChunkParser;
import net.sumox.verdict.world.SectionCache;

/**
 * Reads only the blocks of a chunk packet. The PacketEvents wrapper also reads light, biomes and block entities, which
 * costs far more time and memory.
 */
final class ChunkPacket extends PacketWrapper<ChunkPacket> {
    private final int chunkX;
    private final int chunkZ;
    private final BlockSection[] sections;

    ChunkPacket(PacketSendEvent event, SectionCache cache) {
        super(event, false);
        if (event.getLastUsedWrapper() instanceof WrapperPlayServerChunkData changed) {
            // Another plugin may have changed the chunk, and the raw data doesn't show that.
            Column column = changed.getColumn();
            chunkX = column.getX();
            chunkZ = column.getZ();
            sections = copy(column.getChunks(), cache);
            return;
        }
        chunkX = readInt();
        chunkZ = readInt();
        int heightmaps = readVarInt();
        for (int i = 0; i < heightmaps; i++) {
            readVarInt();
            ByteBufHelper.skipBytes(buffer, readVarInt() * Long.BYTES);
        }
        byte[] data = new byte[Math.min(readVarInt(), ByteBufHelper.readableBytes(buffer))];
        ByteBufHelper.readBytes(buffer, data);
        sections = ChunkParser.parse(data, cache);
    }

    private static BlockSection[] copy(BaseChunk[] chunks, SectionCache cache) {
        BlockSection[] result = new BlockSection[chunks.length];
        for (int i = 0; i < chunks.length; i++) {
            BaseChunk chunk = chunks[i];
            result[i] = cache.share(BlockSection.create((x, y, z) -> chunk.getBlockId(x, y, z)));
        }
        return result;
    }

    int chunkX() {
        return chunkX;
    }

    int chunkZ() {
        return chunkZ;
    }

    BlockSection[] sections() {
        return sections;
    }
}
