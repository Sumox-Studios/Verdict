package net.sumox.verdict.violation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class ViolationLevelTest {
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    // nanoTime can be negative and can overflow, so start close to the edge.
    private static final long START = Long.MAX_VALUE - SECOND;

    private final ViolationLevel level = new ViolationLevel();

    ViolationLevelTest() {
        level.setDecayPerSecond(0.5);
    }

    @Test
    void goesUpByOnePerViolation() {
        assertEquals(1, level.increase(START));
        assertEquals(2, level.increase(START));
    }

    @Test
    void dropsOverTime() {
        level.increase(START);
        level.increase(START);

        assertEquals(2, level.increase(START + 2 * SECOND), 1e-9);
    }

    @Test
    void neverDropsBelowZero() {
        level.increase(START);

        assertEquals(1, level.increase(START + 100 * SECOND), 1e-9);
    }
}
