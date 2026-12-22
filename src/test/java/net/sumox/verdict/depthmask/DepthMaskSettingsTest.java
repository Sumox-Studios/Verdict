package net.sumox.verdict.depthmask;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DepthMaskSettingsTest {
    private static DepthMaskSettings settings(int hideBelowY, int revealY, int remaskY, int radius, int perTick) {
        return new DepthMaskSettings(
                true,
                Set.of(),
                hideBelowY,
                revealY,
                remaskY,
                Duration.ZERO,
                "minecraft:deepslate",
                true,
                true,
                0,
                radius,
                perTick,
                400);
    }

    @Test
    void acceptsOtherHeights() {
        assertDoesNotThrow(() -> settings(-16, -8, -8, 3, 1));
    }

    @Test
    void refusesHeightsThatWouldShowFakeBlocks() {
        assertThrows(IllegalArgumentException.class, () -> settings(5, 24, 32, 0, 32));
        assertThrows(IllegalArgumentException.class, () -> settings(0, 7, 32, 0, 32));
        assertThrows(IllegalArgumentException.class, () -> settings(0, 24, 23, 0, 32));
    }

    @Test
    void refusesLimitsThatCanNotWork() {
        assertThrows(IllegalArgumentException.class, () -> settings(0, 24, 32, 2, 32));
        assertThrows(IllegalArgumentException.class, () -> settings(0, 24, 32, 0, 0));
    }
}
