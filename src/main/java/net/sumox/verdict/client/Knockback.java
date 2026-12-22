package net.sumox.verdict.client;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.sumox.verdict.latency.TransactionTracker;

/** Pushes from the server that can still affect how the client moves. Not thread-safe, the owner must guard it. */
public final class Knockback {
    private final TransactionTracker transactions;
    private final List<Push> pushes = new ArrayList<>();

    Knockback(TransactionTracker transactions) {
        this.transactions = transactions;
    }

    void send(double x, double y, double z, boolean added) {
        pushes.add(new Push(transactions.lastSent(), x, y, z, added));
    }

    /**
     * Handles a movement packet. A push is over after the second movement the client made with it, because the first
     * one can be a packet the client was already sending.
     */
    void moved() {
        for (Iterator<Push> iterator = pushes.iterator(); iterator.hasNext(); ) {
            Push push = iterator.next();
            if (transactions.hasArrived(push.sentAfter) && ++push.movements > 1) {
                iterator.remove();
            }
        }
    }

    void clear() {
        pushes.clear();
    }

    /** The pushes the client may have handled, oldest first. */
    public List<Push> possible() {
        return pushes.stream()
                .filter(push -> transactions.mayHaveArrived(push.sentAfter))
                .toList();
    }

    public int pendingCount() {
        return pushes.size();
    }

    /** A change of the player's velocity by the server. */
    public static final class Push {
        private final long sentAfter;
        private final double x;
        private final double y;
        private final double z;
        private final boolean added;
        private int movements;

        private Push(long sentAfter, double x, double y, double z, boolean added) {
            this.sentAfter = sentAfter;
            this.x = x;
            this.y = y;
            this.z = z;
            this.added = added;
        }

        public double x() {
            return x;
        }

        public double y() {
            return y;
        }

        public double z() {
            return z;
        }

        /** Whether this is added to the velocity, like an explosion. Otherwise it replaces the velocity. */
        public boolean isAdded() {
            return added;
        }
    }
}
