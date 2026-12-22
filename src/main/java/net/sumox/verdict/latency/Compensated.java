package net.sumox.verdict.latency;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

/**
 * A value the server controls, as the client sees it. Changes only count once the client has handled them. Not
 * thread-safe, the owner must guard it.
 *
 * @param <T> the type of the value, which must be immutable
 */
public final class Compensated<T> {
    private final TransactionTracker transactions;
    private final Deque<Change<T>> pending = new ArrayDeque<>();
    private T current;

    public Compensated(TransactionTracker transactions, T initial) {
        this.transactions = transactions;
        this.current = initial;
    }

    /** Records that the server is sending a new value right now. */
    public void send(T value) {
        pending.addLast(new Change<>(transactions.lastSent(), value));
    }

    /** Sets the value the client has right now, because the client changed it itself. */
    public void setNow(T value) {
        current = value;
    }

    /** Applies every change the client has certainly handled. */
    public void settle() {
        Change<T> next = pending.peekFirst();
        while (next != null && transactions.hasArrived(next.sentAfter())) {
            current = next.value();
            pending.removeFirst();
            next = pending.peekFirst();
        }
    }

    /** Applies all changes, even if the client may not have handled them. */
    public void settleAll() {
        if (!pending.isEmpty()) {
            current = pending.getLast().value();
            pending.clear();
        }
    }

    /** The last value the client certainly had. It may already have a newer one, see {@link #forEachPossible}. */
    public T get() {
        return current;
    }

    /** The newest value the server sent. */
    public T latest() {
        return pending.isEmpty() ? current : pending.getLast().value();
    }

    /** Whether there is only one value the client can have right now. */
    public boolean isCertain() {
        Change<T> next = pending.peekFirst();
        return next == null || !transactions.mayHaveArrived(next.sentAfter());
    }

    /** Passes on every value the client can have right now, oldest first. */
    public void forEachPossible(Consumer<? super T> action) {
        action.accept(current);
        for (Change<T> change : pending) {
            if (!transactions.mayHaveArrived(change.sentAfter())) {
                return;
            }
            action.accept(change.value());
        }
    }

    public int pendingCount() {
        return pending.size();
    }

    private record Change<T>(long sentAfter, T value) {}
}
