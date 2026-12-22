package net.sumox.verdict.depthmask;

import java.util.Arrays;

/** The immutable light of one section, either from the sky or from blocks. Shared between players. */
final class LightLayer {
    static final int SIZE = 16 * 16 * 16 / 2;

    /** No light at all. */
    static final LightLayer EMPTY = new LightLayer(new byte[0]);

    private final byte[] data;
    private final int hash;

    LightLayer(byte[] data) {
        this.data = data;
        this.hash = Arrays.hashCode(data);
    }

    byte[] data() {
        return data;
    }

    boolean isEmpty() {
        return data.length == 0;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LightLayer layer && hash == layer.hash && Arrays.equals(data, layer.data);
    }

    @Override
    public int hashCode() {
        return hash;
    }
}
