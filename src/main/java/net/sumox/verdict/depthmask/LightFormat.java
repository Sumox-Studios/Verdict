package net.sumox.verdict.depthmask;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import java.util.BitSet;

/** How packets list the sections that have light. */
enum LightFormat {
    /** Up to Minecraft 26.2. */
    LONGS {
        @Override
        BitSet read(ByteReader reader) {
            long[] words = new long[reader.readCount()];
            for (int i = 0; i < words.length; i++) {
                words[i] = reader.readLong();
            }
            return BitSet.valueOf(words);
        }

        @Override
        void write(ByteWriter writer, BitSet sections) {
            long[] words = sections.toLongArray();
            writer.writeVarInt(words.length);
            for (long word : words) {
                writer.writeLong(word);
            }
        }
    },
    /** Since Minecraft 26.3. */
    BYTES {
        @Override
        BitSet read(ByteReader reader) {
            return BitSet.valueOf(reader.readBytes(reader.readCount()));
        }

        @Override
        void write(ByteWriter writer, BitSet sections) {
            byte[] bytes = sections.toByteArray();
            writer.writeVarInt(bytes.length).writeBytes(bytes);
        }
    };

    static LightFormat of(ServerVersion version) {
        return version.isNewerThanOrEquals(ServerVersion.V_26_3) ? BYTES : LONGS;
    }

    static LightFormat ofServer() {
        return of(PacketEvents.getAPI().getServerManager().getVersion());
    }

    abstract BitSet read(ByteReader reader);

    abstract void write(ByteWriter writer, BitSet sections);
}
