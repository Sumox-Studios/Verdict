package net.sumox.verdict.depthmask;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RevealRadiusTest {
    private static final int RADIUS = 3;

    private final FakeServer server = new FakeServer(
            ServerVersion.V_26_2,
            new DepthMaskSettings(
                    true,
                    Set.of("minecraft:overworld"),
                    0,
                    24,
                    32,
                    Duration.ofSeconds(10),
                    "minecraft:deepslate",
                    true,
                    true,
                    0,
                    RADIUS,
                    1000,
                    1000));

    private void assertRevealed(int chunkX, boolean revealed) {
        int block = server.client().block((chunkX << 4) + 5, -30, 5);
        if (revealed) {
            assertNotEquals(FakeServer.DEEPSLATE, block, "chunk " + chunkX);
        } else {
            assertEquals(FakeServer.DEEPSLATE, block, "chunk " + chunkX);
        }
    }

    @Test
    void onlyChunksAroundALowPlayerAreShown() {
        server.join(10);
        for (int x = -2; x <= 8; x++) {
            new FakeChunk(x, 0).base().send(server);
        }
        server.ticks(3, 10);
        assertRevealed(0, true);
        assertRevealed(RADIUS, true);
        assertRevealed(RADIUS + 2, false);

        // Walking on shows what comes closer.
        for (int i = 0; i < 3; i++) {
            server.tick(5 * 16 + 8, 10, 8, 0, false);
        }
        assertRevealed(5, true);
        assertRevealed(5 + RADIUS, true);
    }
}
