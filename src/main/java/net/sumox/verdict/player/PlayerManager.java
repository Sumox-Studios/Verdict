package net.sumox.verdict.player;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.config.VerdictConfig;
import org.jspecify.annotations.Nullable;

/** Holds the data of all connected players. */
public final class PlayerManager {
    private final Map<UUID, PlayerData> players = new ConcurrentHashMap<>();
    private final List<CheckType> checkTypes = new CopyOnWriteArrayList<>();
    private VerdictConfig config;

    public PlayerManager(VerdictConfig config) {
        this.config = config;
    }

    /**
     * Adds a check. It runs once the config is applied again.
     *
     * @throws IllegalArgumentException if there already is a check with that name
     */
    public synchronized void register(CheckType type) {
        if (checkTypes.stream().anyMatch(existing -> existing.name().equals(type.name()))) {
            throw new IllegalArgumentException("Check already exists: " + type.name());
        }
        checkTypes.add(type);
    }

    public List<CheckType> checkTypes() {
        return List.copyOf(checkTypes);
    }

    /** Applies new settings to everyone. Player data and violation levels are kept. */
    public synchronized void applyConfig(VerdictConfig config) {
        this.config = config;
        players.values().forEach(data -> data.configure(checkTypes, config));
    }

    /** Starts tracking a player. Synchronized so a join during a reload can't keep the old settings. */
    public synchronized void add(PlayerData data) {
        data.configure(checkTypes, config);
        players.put(data.uuid(), data);
    }

    public void remove(UUID uuid) {
        players.remove(uuid);
    }

    public void clear() {
        players.clear();
    }

    public @Nullable PlayerData get(UUID uuid) {
        return players.get(uuid);
    }

    /**
     * Finds a player by connection.
     *
     * @param uuid the player's UUID, or null if they haven't logged in yet
     * @param connection the connection a packet belongs to
     * @return the player's data, or null if the player isn't tracked or the packet is from another connection
     */
    public @Nullable PlayerData get(@Nullable UUID uuid, Object connection) {
        PlayerData data = uuid == null ? null : players.get(uuid);
        return data != null && data.connection() == connection ? data : null;
    }

    /** Whether this exact data is still in use. */
    public boolean isTracked(PlayerData data) {
        return players.get(data.uuid()) == data;
    }

    public Collection<PlayerData> all() {
        return players.values();
    }
}
