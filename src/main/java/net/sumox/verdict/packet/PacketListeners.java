package net.sumox.verdict.packet;

import com.github.retrooper.packetevents.event.EventManager;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.event.UserDisconnectEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.User;
import java.time.Duration;
import java.util.UUID;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.sumox.verdict.client.ClientConnection;
import net.sumox.verdict.client.ClientConnections;
import net.sumox.verdict.client.ClientState;
import net.sumox.verdict.client.PacketTracker;
import net.sumox.verdict.depthmask.DepthMask;
import net.sumox.verdict.exemption.Exemption;
import net.sumox.verdict.player.PlayerData;
import net.sumox.verdict.player.PlayerManager;
import net.sumox.verdict.player.PlayerSnapshot;
import org.jspecify.annotations.Nullable;

/**
 * Passes packets to the client state first and then to the checks. Runs on network threads, so it must never touch
 * worlds or entities.
 */
public final class PacketListeners {
    private final PlayerManager players;
    private final ClientConnections connections;
    private final PlayerData.CheckObserver observer;
    private final DepthMask depthMask;
    private final ComponentLogger logger;
    private final PacketTracker tracker;
    private final Incoming incoming = new Incoming();
    private final Outgoing outgoing = new Outgoing();

    public PacketListeners(
            PlayerManager players,
            ClientConnections connections,
            PlayerData.CheckObserver observer,
            DepthMask depthMask,
            ComponentLogger logger) {
        this.players = players;
        this.connections = connections;
        this.observer = observer;
        this.depthMask = depthMask;
        this.logger = logger;
        this.tracker = new PacketTracker(connections.sectionCache());
    }

    public void register(EventManager events) {
        events.registerListener(incoming);
        events.registerListener(outgoing);
    }

    public void unregister(EventManager events) {
        events.unregisterListener(incoming);
        events.unregisterListener(outgoing);
    }

    private @Nullable PlayerData find(User user) {
        UUID uuid = user.getUUID();
        return uuid == null ? null : players.get(uuid, user);
    }

    private void track(User user, ClientState state, Runnable action) {
        if (state.isBroken()) {
            return;
        }
        try {
            action.run();
        } catch (RuntimeException e) {
            // An error here must never disconnect the player. Without a correct state, the player can't be checked.
            state.markBroken();
            logger.error(
                    "Could not track a packet of {}. This player isn't checked until they rejoin", user.getName(), e);
        }
    }

    /** Runs before other plugins, because the client did send the packet even if one of them cancels it. */
    private final class Incoming extends PacketListenerAbstract {
        private Incoming() {
            super(PacketListenerPriority.LOWEST);
        }

        @Override
        public void onPacketReceive(PacketReceiveEvent event) {
            User user = event.getUser();
            if (!(event.getPacketType() instanceof PacketType.Play.Client) || user == null) {
                return;
            }
            ClientConnection connection = connections.get(user);
            if (connection == null) {
                return;
            }
            long now = System.nanoTime();
            PlayerData data = find(user);
            PlayerSnapshot snapshot = data == null ? null : data.snapshot();
            boolean mayPlace = snapshot == null || snapshot.canPlaceInAir();
            ClientState state = connection.state();
            synchronized (state) {
                track(user, state, () -> tracker.receive(event, state, mayPlace, now));
                if (data != null) {
                    data.receive(event, now, observer);
                }
            }
        }

        @Override
        public void onUserDisconnect(UserDisconnectEvent event) {
            depthMask.remove(event.getUser());
            connections.remove(event.getUser());
        }
    }

    /** Runs after other plugins, to see and change what is really sent. */
    private final class Outgoing extends PacketListenerAbstract {
        private Outgoing() {
            super(PacketListenerPriority.MONITOR);
        }

        @Override
        public void onPacketSend(PacketSendEvent event) {
            PacketTypeCommon type = event.getPacketType();
            User user = event.getUser();
            if (!(type instanceof PacketType.Play.Server serverType) || user == null || event.isCancelled()) {
                return;
            }
            // Joining is the first packet, long before the player object exists.
            ClientConnection connection = type == PacketType.Play.Server.JOIN_GAME
                    ? connections.getOrCreate(user, -1)
                    : connections.get(user);
            if (connection == null) {
                return;
            }
            long now = System.nanoTime();
            ClientState state = connection.state();
            synchronized (state) {
                // First, because the client state must match what the client really gets.
                depthMask.send(serverType, event, connection, now);
                if (event.isCancelled()) {
                    return;
                }
                track(user, state, () -> tracker.send(event, connection, now));
            }
            // Teleports are exempt until the client confirms them. These have no confirmation of their own.
            if (type == PacketType.Play.Server.RESPAWN
                    || type == PacketType.Play.Server.PLAYER_ROTATION
                    || type == PacketType.Play.Server.FACE_PLAYER) {
                PlayerData data = find(user);
                if (data != null) {
                    data.exempt(Exemption.TELEPORTED, now, Duration.ZERO);
                }
            }
        }
    }
}
