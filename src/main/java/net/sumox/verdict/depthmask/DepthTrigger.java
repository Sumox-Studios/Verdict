package net.sumox.verdict.depthmask;

/** Decides whether a player is low enough to see everything. Not thread-safe, the owner must guard it. */
final class DepthTrigger {
    private boolean low;
    private boolean above;
    private long aboveSince;

    /**
     * Handles the current height.
     *
     * @param lowest the lowest height the player is at now, or will be at before the client could show it
     * @return whether the player sees everything
     */
    boolean update(double lowest, DepthMaskSettings settings, long now) {
        if (lowest <= settings.revealY()) {
            low = true;
            above = false;
        } else if (lowest <= settings.remaskY()) {
            above = false;
        } else if (!above) {
            above = true;
            aboveSince = now;
        } else if (now - aboveSince >= settings.remaskDelay().toNanos()) {
            low = false;
        }
        return low;
    }

    /** Decides from the destination of a teleport, without waiting for the delay. */
    void arrive(double y, DepthMaskSettings settings) {
        low = y <= settings.remaskY();
        above = false;
    }

    boolean isLow() {
        return low;
    }

    /**
     * The height a falling player can reach.
     *
     * @param y the height now
     * @param perTick how many blocks the player moves down each tick, or 0
     * @param ticks how far to look ahead
     */
    static double predict(double y, double perTick, double ticks) {
        return y - Math.max(0, perTick) * ticks;
    }
}
