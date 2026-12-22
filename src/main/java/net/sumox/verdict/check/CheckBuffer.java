package net.sumox.verdict.check;

/** Ignores the first few suspicious results, so a single lag spike never counts. Not thread-safe. */
final class CheckBuffer {
    /** How much one normal result takes away, compared to 1 that a suspicious result adds. */
    static final double PASS = 0.25;

    private double value;

    /**
     * Adds a suspicious result.
     *
     * @param size how many are ignored
     * @return whether the buffer was already full, so this one counts
     */
    boolean fail(double size) {
        if (value + 1 > size) {
            value = size;
            return true;
        }
        value++;
        return false;
    }

    void pass() {
        value = Math.max(0, value - PASS);
    }

    void clear() {
        value = 0;
    }
}
