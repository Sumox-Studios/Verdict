package net.sumox.verdict.check;

import org.jspecify.annotations.Nullable;

/**
 * Looks for one kind of cheat in the packets of one player.
 *
 * <p>Calls never overlap, so a check can keep state in plain fields. Checks run on network threads and must not touch
 * worlds or entities. If it isn't certain that something is wrong, a check must not call {@link #fail}.
 */
public abstract class Check {
    private boolean passed;
    private @Nullable String failure;

    /** Looks at a packet and calls {@link #pass} or {@link #fail}. Does neither if the packet says nothing. */
    protected abstract void inspect(CheckContext context);

    /** Forgets everything seen so far. Called while the player is exempt, because the history then has gaps. */
    protected abstract void reset();

    /** Reports normal behaviour, which empties the buffer again. */
    protected final void pass() {
        passed = true;
    }

    /**
     * Reports suspicious behaviour.
     *
     * @param details what is wrong, for staff
     */
    protected final void fail(String details) {
        failure = details;
    }

    /** Runs the check on a packet. If it both passed and failed, the failure counts. */
    final Outcome run(CheckContext context) {
        passed = false;
        failure = null;
        inspect(context);
        return new Outcome(passed && failure == null, failure);
    }

    /**
     * What a check found out about one packet.
     *
     * @param passed whether it saw normal behaviour
     * @param failure what is wrong, or null
     */
    record Outcome(boolean passed, @Nullable String failure) {}
}
