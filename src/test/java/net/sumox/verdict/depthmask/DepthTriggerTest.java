package net.sumox.verdict.depthmask;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DepthTriggerTest {
    private static final DepthMaskSettings SETTINGS = DepthMaskSettings.DEFAULTS;
    private static final long SECOND = 1_000_000_000;

    private final DepthTrigger trigger = new DepthTrigger();

    @Test
    void revealsAtTheRevealHeight() {
        assertFalse(trigger.update(24.01, SETTINGS, 0));
        assertTrue(trigger.update(24, SETTINGS, 0));
    }

    @Test
    void hidesOnlyAfterStayingAboveForTheWholeDelay() {
        trigger.update(10, SETTINGS, 0);
        assertTrue(trigger.update(33, SETTINGS, SECOND));
        assertTrue(trigger.update(33, SETTINGS, 10 * SECOND));
        // Back below the upper height, so the delay starts again.
        assertTrue(trigger.update(32, SETTINGS, 11 * SECOND));
        assertTrue(trigger.update(33, SETTINGS, 12 * SECOND));
        assertTrue(trigger.update(33, SETTINGS, 21 * SECOND));
        assertFalse(trigger.update(33, SETTINGS, 22 * SECOND));
    }

    @Test
    void betweenTheHeightsNothingChanges() {
        assertFalse(trigger.update(28, SETTINGS, 0));
        trigger.update(20, SETTINGS, 0);
        assertTrue(trigger.update(28, SETTINGS, 1000 * SECOND));
    }

    @Test
    void arrivingDecidesWithoutADelay() {
        trigger.arrive(-30, SETTINGS);
        assertTrue(trigger.isLow());
        trigger.arrive(70, SETTINGS);
        assertFalse(trigger.isLow());
    }

    @Test
    void predictsOnlyDownwards() {
        assertEquals(20, DepthTrigger.predict(60, 4, 10));
        assertEquals(60, DepthTrigger.predict(60, -4, 10));
    }
}
