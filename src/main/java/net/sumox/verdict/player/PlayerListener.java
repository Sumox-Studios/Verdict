package net.sumox.verdict.player;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.User;
import net.sumox.verdict.scheduler.VerdictScheduler;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Creates player data on join, keeps its snapshot fresh and removes it on quit. */
public final class PlayerListener implements Listener {
    private final PlayerManager players;
    private final VerdictScheduler scheduler;

    public PlayerListener(PlayerManager players, VerdictScheduler scheduler) {
        this.players = players;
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
            startSnapshots(player, data);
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
        PlayerData data = new PlayerData(player, user, System.nanoTime());
        players.add(data);
        startSnapshots(player, data);
    }

    private void startSnapshots(Player player, PlayerData data) {
        data.setSnapshotTask(scheduler.runForEntityTimer(
                player,
                task -> {
                    if (players.isTracked(data)) {
                        data.setSnapshot(PlayerSnapshot.capture(player, System.nanoTime()));
                    } else {
                        task.cancel();
                    }
                },
                1,
                1));
    }
}
