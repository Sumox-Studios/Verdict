package net.sumox.verdict.depthmask;

import java.util.concurrent.atomic.LongAccumulator;
import java.util.concurrent.atomic.LongAdder;

/** Counts what Depth Mask has done since the server started. Safe to use from any thread. */
public final class MaskStats {
    private final LongAdder shown = new LongAdder();
    private final LongAdder hidden = new LongAdder();
    private final LongAdder bytes = new LongAdder();
    private final LongAdder reveals = new LongAdder();
    private final LongAdder revealNanos = new LongAdder();
    private final LongAccumulator slowestReveal = new LongAccumulator(Math::max, 0);
    private final LongAdder searches = new LongAdder();
    private final LongAdder searchNanos = new LongAdder();
    private final LongAdder failures = new LongAdder();

    void sent(int shownSections, int hiddenSections) {
        shown.add(shownSections);
        hidden.add(hiddenSections);
    }

    void bytes(int count) {
        bytes.add(count);
    }

    void revealed(long nanos) {
        reveals.increment();
        revealNanos.add(nanos);
        slowestReveal.accumulate(nanos);
    }

    void searched(long nanos) {
        searches.increment();
        searchNanos.add(nanos);
    }

    void failed() {
        failures.increment();
    }

    /** How many sections were shown after they had been hidden. */
    public long shown() {
        return shown.sum();
    }

    /** How many sections were hidden again. */
    public long hidden() {
        return hidden.sum();
    }

    /** How many bytes Depth Mask sent itself, before compression. */
    public long bytes() {
        return bytes.sum();
    }

    public long reveals() {
        return reveals.sum();
    }

    /** How long it takes to show everything to a player who goes down, on average. */
    public double averageRevealMillis() {
        return average(revealNanos, reveals);
    }

    public double slowestRevealMillis() {
        return slowestReveal.get() / 1e6;
    }

    public long searches() {
        return searches.sum();
    }

    /** How long looking for openings takes, on average. */
    public double averageSearchMillis() {
        return average(searchNanos, searches);
    }

    /** How many players see everything because of an error. */
    public long failures() {
        return failures.sum();
    }

    private static double average(LongAdder nanos, LongAdder count) {
        long total = count.sum();
        return total == 0 ? 0 : nanos.sum() / 1e6 / total;
    }
}
