package net.sumox.verdict.check;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import org.jspecify.annotations.Nullable;

/**
 * Looks for one kind of cheat in the packets of one player.
 *
 * <p>Calls never overlap, so a check can keep state in plain fields. Checks run on network threads and must not touch
 * worlds or entities.
 */
public interface Check {
    /**
     * Looks at a packet.
     *
     * @param event the packet
     * @param now the current time from {@link System#nanoTime()}
     * @return what is wrong, or null if the packet is fine or it is not certain
     */
    @Nullable
    String inspect(PacketReceiveEvent event, long now);

    /** Forgets everything seen so far. Called while the player is exempt, because the history then has gaps. */
    void reset();
}
