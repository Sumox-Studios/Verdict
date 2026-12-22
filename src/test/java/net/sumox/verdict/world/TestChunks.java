package net.sumox.verdict.world;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

/** Writes section data the way the server does. */
public final class TestChunks {
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();

    /** Adds a section that is one state. */
    public TestChunks uniform(int state) {
        counts();
        out.write(0);
        varInt(state);
        return uniformBiome();
    }

    /** Adds a section with packed blocks. An empty palette means that the values are global IDs. */
    public TestChunks packed(int bits, int[] palette, int[] values) {
        counts();
        out.write(bits);
        if (bits <= 8) {
            varInt(palette.length);
            for (int state : palette) {
                varInt(state);
            }
        }
        longs(bits, values);
        return uniformBiome();
    }

    /** Replaces nothing, but adds a section with packed biomes, which have to be skipped. */
    public TestChunks uniformWithBiomes(int state, int biomeBits) {
        counts();
        out.write(0);
        varInt(state);
        out.write(biomeBits);
        if (biomeBits <= 3) {
            varInt(2);
            varInt(300);
            varInt(1);
        }
        longs(biomeBits, new int[64]);
        return this;
    }

    public byte[] bytes() {
        return out.toByteArray();
    }

    private void counts() {
        out.writeBytes(new byte[] {1, 2, 3, 4});
    }

    private TestChunks uniformBiome() {
        out.write(0);
        varInt(200);
        return this;
    }

    private void longs(int bits, int[] values) {
        int perLong = 64 / bits;
        for (int start = 0; start < values.length; start += perLong) {
            long packed = 0;
            for (int i = start; i < Math.min(values.length, start + perLong); i++) {
                packed |= (long) values[i] << (i - start) * bits;
            }
            out.writeBytes(ByteBuffer.allocate(Long.BYTES).putLong(packed).array());
        }
    }

    private void varInt(int value) {
        int rest = value;
        while ((rest & ~0x7F) != 0) {
            out.write(rest & 0x7F | 0x80);
            rest >>>= 7;
        }
        out.write(rest);
    }
}
