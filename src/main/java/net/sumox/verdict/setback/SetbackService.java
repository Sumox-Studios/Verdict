package net.sumox.verdict.setback;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.sumox.verdict.exemption.Exemption;
import net.sumox.verdict.player.PlayerData;
import net.sumox.verdict.scheduler.VerdictScheduler;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

/** Remembers where players stood safely, and moves them back there. */
public final class SetbackService implements Listener {
    /** A place only counts if the player broke no rule for this long before. */
    private static final Duration CLEAN = Duration.ofSeconds(1);

    /** Farther than this, the place is probably outdated. Moving a player that far would do more harm than good. */
    private static final double MAX_DISTANCE = 64;

    private final Map<UUID, Location> safe = new ConcurrentHashMap<>();
    // Players that are being moved back right now.
    private final Map<UUID, Boolean> moving = new ConcurrentHashMap<>();
    private final VerdictScheduler scheduler;
    private final ComponentLogger logger;

    public SetbackService(VerdictScheduler scheduler, ComponentLogger logger) {
        this.scheduler = scheduler;
        this.logger = logger;
    }

    /** Remembers the player's place if it is safe. Call this every tick on the thread that owns the player. */
    public void tick(Player player, PlayerData data, long now) {
        if (player.isDead() || player.isInsideVehicle() || !data.isCleanSince(now, CLEAN)) {
            return;
        }
        // The client can lie about standing on the ground, so look at the real block.
        Location location = player.getLocation();
        if (location.clone().subtract(0, 0.1, 0).getBlock().getType().isSolid()
                && location.getBlock().isPassable()
                && location.getBlock().getRelative(BlockFace.UP).isPassable()) {
            safe.put(player.getUniqueId(), location);
        }
    }

    /** Moves a player back to their last safe place, if there is one. Safe to call from any thread. */
    public void setback(PlayerData data) {
        if (moving.putIfAbsent(data.uuid(), true) != null) {
            return;
        }
        Runnable done = () -> moving.remove(data.uuid());
        if (scheduler.runForEntity(data.player(), () -> move(data, done), done) == null) {
            done.run();
        }
    }

    private void move(PlayerData data, Runnable done) {
        Player player = data.player();
        Location current = player.getLocation();
        Location target = safe.get(data.uuid());
        if (target == null
                || player.isDead()
                || player.isInsideVehicle()
                || !current.getWorld().equals(target.getWorld())
                || current.distanceSquared(target) > MAX_DISTANCE * MAX_DISTANCE) {
            done.run();
            return;
        }
        Location destination = target.clone();
        destination.setYaw(current.getYaw());
        destination.setPitch(current.getPitch());
        data.exempt(Exemption.SETBACK, System.nanoTime(), Duration.ZERO);
        // The target can be in another region, so this can't be a normal teleport on Folia.
        player.teleportAsync(destination, TeleportCause.PLUGIN).whenComplete((success, error) -> {
            done.run();
            if (error != null) {
                logger.error("Could not move {} back", data.name(), error);
            }
        });
    }

    /** After any other teleport, the old place would undo it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onTeleport(PlayerTeleportEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (!moving.containsKey(uuid)) {
            safe.remove(uuid);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onRespawn(PlayerRespawnEvent event) {
        safe.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        safe.remove(event.getPlayer().getUniqueId());
        moving.remove(event.getPlayer().getUniqueId());
    }
}
