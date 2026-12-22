package net.sumox.verdict.latency;

import java.util.concurrent.TimeUnit;

/**
 * Numbers the pings Verdict sends to one player and matches the answers.
 *
 * <p>The client handles packets in order and answers a ping when it reaches it. So an answer proves that the client
 * has also handled everything sent before that ping, and nothing in an earlier client packet can depend on something
 * sent after it. Not thread-safe, the owner must guard it.
 */
public final class TransactionTracker {
    /** An unanswered ping older than this means the client's state can't be known anymore. */
    static final long TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(30);

    // The upper half marks a ping as ours, because other plugins can send pings too.
    private static final int MARKER = 0x5644;
    // Must be a power of two and well below 65536, so the lower half of an ID is never ambiguous.
    private static final int CAPACITY = 4096;

    private final long[] sentAt = new long[CAPACITY];
    private long lastSent;
    private long lastReceived;
    private long roundTripNanos = -1;
    private int unexpected;

    /**
     * Starts a new transaction. The caller has to send a ping with the returned ID right away.
     *
     * @param now the current time
     * @return the ID for the ping packet
     */
    public int send(long now) {
        if (isFull()) {
            throw new IllegalStateException("Too many unanswered pings");
        }
        lastSent++;
        sentAt[(int) (lastSent & CAPACITY - 1)] = now;
        return MARKER << 16 | (int) (lastSent & 0xFFFF);
    }

    /**
     * Handles an answer from the client.
     *
     * @param id the ID in the answer
     * @param now the current time
     * @return true if this answered one of our pings
     */
    public boolean receive(int id, long now) {
        if (id >>> 16 != MARKER) {
            return false;
        }
        int answered = (id - (int) lastReceived) & 0xFFFF;
        if (answered == 0 || answered > outstanding()) {
            unexpected++;
            return false;
        }
        // A normal client never skips one. If it happens, it still must have handled the earlier packets.
        unexpected += answered - 1;
        lastReceived += answered;
        roundTripNanos = now - sentAt[(int) (lastReceived & CAPACITY - 1)];
        return true;
    }

    /** The number of the newest ping, or 0. Something sent now is handled by the client after this ping. */
    public long lastSent() {
        return lastSent;
    }

    /** Whether something sent after the given ping may have been handled by the client. */
    public boolean mayHaveArrived(long sentAfter) {
        return lastReceived >= sentAfter;
    }

    /** Whether something sent after the given ping was certainly handled by the client. */
    public boolean hasArrived(long sentAfter) {
        return lastReceived > sentAfter;
    }

    public int outstanding() {
        return (int) (lastSent - lastReceived);
    }

    /** Whether no more pings can be sent until the client answers. */
    public boolean isFull() {
        return outstanding() >= CAPACITY - 1;
    }

    /** Whether the client has left a ping unanswered for too long. */
    public boolean isTimedOut(long now) {
        return outstanding() > 0 && (isFull() || now - oldestSentAt() > TIMEOUT_NANOS);
    }

    /** How long ago the newest ping was sent, or a very long time if there is none. */
    public long nanosSinceLastSent(long now) {
        return lastSent == 0 ? Long.MAX_VALUE : now - sentAt[(int) (lastSent & CAPACITY - 1)];
    }

    /** The last measured round trip time, or -1 if nothing was answered yet. */
    public long roundTripNanos() {
        return roundTripNanos;
    }

    /** How many answers were skipped, repeated or made up. A normal client never does this. */
    public int unexpected() {
        return unexpected;
    }

    private long oldestSentAt() {
        return sentAt[(int) (lastReceived + 1 & CAPACITY - 1)];
    }
}
