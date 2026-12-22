package net.sumox.verdict.client;

import com.github.retrooper.packetevents.protocol.teleport.RelativeFlag;
import java.util.ArrayDeque;
import java.util.Deque;

/** Teleports the client hasn't confirmed yet. Not thread-safe, the owner must guard it. */
public final class Teleports {
    // The server waits for a confirmation before it accepts movement, so more than a few means something is wrong.
    private static final int MAX_PENDING = 256;

    private final Deque<Teleport> pending = new ArrayDeque<>();
    private int unexpected;
    private boolean justConfirmed;

    void send(Teleport teleport) {
        if (pending.size() == MAX_PENDING) {
            pending.removeFirst();
        }
        pending.addLast(teleport);
    }

    /**
     * Handles a confirmation from the client and moves the player there.
     *
     * @return whether the server really sent this teleport
     */
    boolean confirm(int id, Movement movement) {
        if (pending.stream().noneMatch(teleport -> teleport.id() == id)) {
            unexpected++;
            return false;
        }
        Teleport teleport;
        do {
            // Relative teleports build on each other, so apply skipped ones too.
            teleport = pending.removeFirst();
            teleport.apply(movement);
        } while (teleport.id() != id);
        justConfirmed = true;
        return true;
    }

    /**
     * Whether this is the first position since a confirmation. Before Minecraft 26.3, the client repeats the position of
     * the teleport in a movement packet. Since then, that position is part of the confirmation.
     */
    boolean consumeConfirmed() {
        boolean result = justConfirmed;
        justConfirmed = false;
        return result;
    }

    void clear() {
        pending.clear();
        justConfirmed = false;
    }

    /** Whether the server is waiting for a confirmation. It ignores all movement until then. */
    public boolean isPending() {
        return !pending.isEmpty();
    }

    public int pendingCount() {
        return pending.size();
    }

    /** How many teleports the client confirmed that Verdict doesn't know about. */
    public int unexpected() {
        return unexpected;
    }

    /**
     * A teleport the server sent.
     *
     * @param id the number the client confirms
     * @param flags which values are added to the client's own values instead of replacing them
     */
    record Teleport(int id, double x, double y, double z, float yaw, float pitch, RelativeFlag flags) {
        private void apply(Movement movement) {
            movement.place(
                    flags.has(RelativeFlag.X) ? movement.x() + x : x,
                    flags.has(RelativeFlag.Y) ? movement.y() + y : y,
                    flags.has(RelativeFlag.Z) ? movement.z() + z : z,
                    flags.has(RelativeFlag.YAW) ? movement.yaw() + yaw : yaw,
                    flags.has(RelativeFlag.PITCH) ? movement.pitch() + pitch : pitch);
        }
    }
}
