package net.sumox.verdict.violation;

import java.util.concurrent.TimeUnit;

/** A level that goes up with each violation and drops over time. Not thread-safe, the owner must guard it. */
public final class ViolationLevel {
    private static final double NANOS_PER_SECOND = TimeUnit.SECONDS.toNanos(1);

    private double decayPerSecond;
    private double level;
    private long updatedAt;

    public ViolationLevel(double decayPerSecond) {
        this.decayPerSecond = decayPerSecond;
    }

    /** Changes how fast the level drops, without changing the level itself. */
    public void setDecayPerSecond(double decayPerSecond) {
        this.decayPerSecond = decayPerSecond;
    }

    /**
     * Adds one violation.
     *
     * @param now the current time
     * @return the new level
     */
    public double increase(long now) {
        double secondsPassed = (now - updatedAt) / NANOS_PER_SECOND;
        // At level 0 there is nothing to decay, and updatedAt may not be set yet.
        level = level > 0 ? Math.max(0, level - secondsPassed * decayPerSecond) + 1 : 1;
        updatedAt = now;
        return level;
    }
}
