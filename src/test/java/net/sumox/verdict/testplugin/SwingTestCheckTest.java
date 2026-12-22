package net.sumox.verdict.testplugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class SwingTestCheckTest {
    private final SwingTestCheck check = new SwingTestCheck();

    @Test
    void ignoresSwingingEveryTick() {
        long tick = TimeUnit.MILLISECONDS.toNanos(50);

        for (int i = 0; i < 200; i++) {
            assertNull(check.swing(i * tick));
        }
    }

    @Test
    void flagsTooManySwings() {
        for (int i = 0; i < SwingTestCheck.MAX_SWINGS_PER_SECOND; i++) {
            assertNull(check.swing(i));
        }

        assertEquals("31 swings in 1s", check.swing(100));
    }

    @Test
    void resetForgetsSwings() {
        for (int i = 0; i < SwingTestCheck.MAX_SWINGS_PER_SECOND; i++) {
            check.swing(i);
        }
        check.reset();

        assertNull(check.swing(100));
    }
}
