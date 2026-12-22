package net.sumox.verdict.depthmask;

import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import java.util.function.Function;

/** A packet that is sent as it is, and the tools to read and replace the data of a packet that is being sent. */
final class RawPacket extends PacketWrapper<RawPacket> {
    private final byte[] body;

    RawPacket(PacketTypeCommon type, byte[] body) {
        super(type);
        this.body = body;
    }

    @Override
    public void write() {
        ByteBufHelper.writeBytes(buffer, body);
    }

    /**
     * Copies the data of a packet, without its ID. If another plugin changed the packet, those changes are written to it
     * first.
     */
    static byte[] read(PacketSendEvent event) {
        Object buffer = event.getByteBuf();
        PacketWrapper<?> changed = event.getLastUsedWrapper();
        if (changed != null) {
            ByteBufHelper.clear(buffer);
            changed.writeVarInt(event.getPacketId());
            int start = ByteBufHelper.writerIndex(buffer);
            changed.write();
            ByteBufHelper.readerIndex(buffer, start);
            event.setLastUsedWrapper(null);
        }
        int start = ByteBufHelper.readerIndex(buffer);
        byte[] body = new byte[ByteBufHelper.readableBytes(buffer)];
        ByteBufHelper.readBytes(buffer, body);
        ByteBufHelper.readerIndex(buffer, start);
        return body;
    }

    /** Reads a packet with a wrapper, without causing it to be written again. */
    static <W extends PacketWrapper<?>> W read(PacketSendEvent event, Function<PacketSendEvent, W> wrapper) {
        PacketWrapper<?> previous = event.getLastUsedWrapper();
        Object buffer = event.getByteBuf();
        int start = ByteBufHelper.readerIndex(buffer);
        try {
            return wrapper.apply(event);
        } finally {
            event.setLastUsedWrapper(previous);
            ByteBufHelper.readerIndex(buffer, start);
        }
    }

    /** Replaces the data of a packet. The buffer belongs to one player, so nobody else is affected. */
    static void replace(PacketSendEvent event, byte[] body) {
        Object buffer = event.getByteBuf();
        ByteBufHelper.writerIndex(buffer, ByteBufHelper.readerIndex(buffer));
        ByteBufHelper.writeBytes(buffer, body);
        event.setLastUsedWrapper(null);
    }
}
