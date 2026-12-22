package net.sumox.verdict.client;

import com.github.retrooper.packetevents.netty.channel.ChannelHelper;
import com.github.retrooper.packetevents.protocol.player.User;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.sumox.verdict.world.SectionCache;
import org.jspecify.annotations.Nullable;

/** Holds the state of all connected clients. Safe to use from any thread. */
public final class ClientConnections {
    private final Map<User, ClientConnection> connections = new ConcurrentHashMap<>();
    private final SectionCache sectionCache = new SectionCache();

    public @Nullable ClientConnection get(User user) {
        return connections.get(user);
    }

    /** Finds a connection, or starts tracking it. A connection is known before its player joins. */
    public ClientConnection getOrCreate(User user, int entityId) {
        ClientConnection connection = connections.computeIfAbsent(
                user,
                key -> new ClientConnection(
                        user, new ClientState(user.getUUID(), user.getClientVersion(), entityId, sectionCache)));
        if (!ChannelHelper.isOpen(user.getChannel())) {
            // It closed in the meantime, so nothing would remove it later.
            connections.remove(user);
        }
        return connection;
    }

    public void remove(User user) {
        connections.remove(user);
    }

    public void clear() {
        connections.clear();
    }

    public SectionCache sectionCache() {
        return sectionCache;
    }

    /** The number of different chunk sections in memory, shared by all players. */
    public int sharedSections() {
        return sectionCache.size();
    }
}
