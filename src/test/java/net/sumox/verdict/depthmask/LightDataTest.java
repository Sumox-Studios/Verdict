package net.sumox.verdict.depthmask;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import net.sumox.verdict.world.SharedCache;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class LightDataTest {
    @ParameterizedTest
    @EnumSource
    void readsWhatItWrites(LightFormat format) {
        byte[] bright = new byte[LightLayer.SIZE];
        Arrays.fill(bright, (byte) 0xFF);
        LightData light = new LightData(26);
        light.set(0, LightLayer.EMPTY, null);
        light.set(9, new LightLayer(bright), LightLayer.EMPTY);
        light.set(25, null, new LightLayer(bright));
        ByteWriter writer = new ByteWriter(16);
        light.write(writer, format);

        ByteReader reader = new ByteReader(writer.toByteArray());
        LightData read = LightData.read(reader, format, new SharedCache<>());
        assertEquals(0, reader.remaining());
        assertTrue(read.sky(0).isEmpty());
        assertNull(read.block(0));
        assertArrayEquals(bright, read.sky(9).data());
        assertTrue(read.block(9).isEmpty());
        assertNull(read.sky(25));
        assertArrayEquals(bright, read.block(25).data());
    }

    @ParameterizedTest
    @EnumSource
    void refusesMissingData(LightFormat format) {
        assertThrows(
                RuntimeException.class,
                () -> LightData.read(new ByteReader(new byte[] {1, 2, 3}), format, new SharedCache<>()));
    }
}
