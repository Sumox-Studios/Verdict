package net.sumox.verdict.player;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.User;
import net.sumox.verdict.check.CheckRegistry;
import net.sumox.verdict.client.ClientConnection;
import net.sumox.verdict.client.ClientConnections;
import net.sumox.verdict.depthmask.DepthMask;
import net.sumox.verdict.scheduler.VerdictScheduler;
import net.sumox.verdict.setback.SetbackService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Creates player data on join, keeps its snapshot fresh and removes it on quit. */
public final class PlayerListener implements Listener {
    private final PlayerManager players;
    private final ClientConnections connections;
    private final CheckRegistry checks;
    private final SetbackService setbacks;
    private final DepthMask depthMask;
    private final VerdictScheduler scheduler;

    public PlayerListener(
            PlayerManager players,
            ClientConnections connections,
            CheckRegistry checks,
            SetbackService setbacks,
            DepthMask depthMask,
            VerdictScheduler scheduler) {
        this.players = players;
        this.connections = connections;
        this.checks = checks;
        this.setbacks = setbacks;
        this.depthMask = depthMask;
        this.scheduler = scheduler;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onJoin(PlayerJoinEvent event) {
        track(event.getPlayer());
    }

    /** Paper stops an entity's repeating tasks when it dies, also for players. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onRespawn(PlayerPostRespawnEvent event) {
        Player player = event.getPlayer();
        PlayerData data = players.get(player.getUniqueId());
        if (data != null) {
            ClientConnection connection = connections.get((User) data.connection());
            if (connection != null) {
                startTicking(player, data, connection);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        players.remove(event.getPlayer().getUniqueId());
    }

    /** Starts tracking a player. Does nothing for fake players, which have no connection. */
    public void track(Player player) {
        User user = PacketEvents.getAPI().getPlayerManager().getUser(player);
        if (user == null) {
            return;
        }
        ClientConnection connection = connections.getOrCreate(user, player.getEntityId());
        PlayerData data = new PlayerData(player, user, connection.state(), System.nanoTime());
        players.add(data);
        startTicking(player, data, connection);
    }

    private void startTicking(Player player, PlayerData data, ClientConnection connection) {
        data.setSnapshotTask(scheduler.runForEntityTimer(
                player,
                task -> {
                    if (players.isTracked(data)) {
                        long now = System.nanoTime();
                        data.setSnapshot(PlayerSnapshot.capture(player, checks.all(), now));
                        setbacks.tick(player, data, now);
                        depthMask.tick(player, connection, now);
                        connection.tick(now);
                    } else {
                        task.cancel();
                    }
                },
                1,
                1));
    }
}
