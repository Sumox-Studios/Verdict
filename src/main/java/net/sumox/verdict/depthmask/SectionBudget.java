package net.sumox.verdict.depthmask;

/** Limits how many sections are sent to all players together per tick. Safe to use from any thread. */
final class SectionBudget {
    private static final long TICK_NANOS = 50_000_000;

    private long tick = Long.MIN_VALUE;
    private int used;

    /**
     * Takes a part of the budget.
     *
     * @param wanted how many sections to send
     * @param limit how many all players can get per tick
     * @return how many can be sent now, at most what was wanted
     */
    synchronized int take(int wanted, int limit, long now) {
        long current = now / TICK_NANOS;
        if (current != tick) {
            tick = current;
            used = 0;
        }
        int granted = Math.clamp((long) limit - used, 0, wanted);
        used += granted;
        return granted;
    }

    /** Counts sections that couldn't wait. */
    synchronized void force(int sections) {
        used += sections;
    }
}
