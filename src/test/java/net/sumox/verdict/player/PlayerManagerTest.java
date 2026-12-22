package net.sumox.verdict.player;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.sumox.verdict.check.CheckRegistry;
import net.sumox.verdict.config.VerdictConfig;
import org.junit.jupiter.api.Test;

class PlayerManagerTest {
    private final PlayerManager players = new PlayerManager(new CheckRegistry(), VerdictConfig.DEFAULTS);
    private final UUID uuid = UUID.randomUUID();

    private PlayerData join(Object connection) {
        PlayerData data = new PlayerData(TestPlayers.player(uuid), connection, TestPlayers.client(uuid), 0);
        players.add(data);
        return data;
    }

    @Test
    void findsPlayersByConnection() {
        Object connection = new Object();
        PlayerData data = join(connection);

        assertSame(data, players.get(uuid, connection));
        assertNull(players.get(null, connection));
    }

    @Test
    void rejoinReplacesTheOldData() {
        Object oldConnection = new Object();
        Object newConnection = new Object();
        PlayerData oldData = join(oldConnection);
        PlayerData newData = join(newConnection);

        assertNull(players.get(uuid, oldConnection));
        assertSame(newData, players.get(uuid, newConnection));
        assertFalse(players.isTracked(oldData));
    }

    @Test
    void quitAndDisableRemoveData() {
        PlayerData first = join(new Object());
        players.remove(uuid);
        assertFalse(players.isTracked(first));

        join(new Object());
        players.clear();
        assertTrue(players.all().isEmpty());
    }
}
