package net.sumox.verdict.check;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import net.sumox.verdict.client.ClientState;

/**
 * What a check can look at.
 *
 * @param event the packet from the client. Checks must not change it
 * @param client what the client sees and claims, with this packet already applied
 * @param now the current time from {@link System#nanoTime()}
 */
public record CheckContext(PacketReceiveEvent event, ClientState client, long now) {}
