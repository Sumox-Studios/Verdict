package net.sumox.verdict.alert;

import java.util.concurrent.TimeUnit;

/** Allows a number of things per second and counts the rest. Safe to use from any thread. */
final class RateLimiter {
    private static final long WINDOW_NANOS = TimeUnit.SECONDS.toNanos(1);

    private boolean started;
    private long windowStart;
    private int used;
    private int hidden;

    /**
     * Asks to do one thing.
     *
     * @return how many were refused since the last one that was allowed, or -1 if this one is refused as well
     */
    synchronized int tryAcquire(int maxPerSecond, long now) {
        if (!started || now - windowStart >= WINDOW_NANOS) {
            started = true;
            windowStart = now;
            used = 0;
        }
        if (used >= maxPerSecond) {
            hidden++;
            return -1;
        }
        used++;
        int before = hidden;
        hidden = 0;
        return before;
    }
}
