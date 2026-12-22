package net.sumox.verdict.player;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;

/**
 * A read-only copy of player state that checks may read from any thread.
 *
 * @param capturedAt when it was taken, from {@link System#nanoTime()}
 * @param bypass whether the player has the bypass permission
 * @param receivesAlerts whether the player has the alerts permission
 * @param creativeOrSpectator whether the player is in creative or spectator mode
 * @param flightAllowed whether the player is allowed to fly
 * @param dead whether the player is dead
 * @param inVehicle whether the player is riding something
 */
public record PlayerSnapshot(
        long capturedAt,
        boolean bypass,
        boolean receivesAlerts,
        boolean creativeOrSpectator,
        boolean flightAllowed,
        boolean dead,
        boolean inVehicle) {
    public static final String BYPASS_PERMISSION = "verdict.bypass";
    public static final String ALERTS_PERMISSION = "verdict.alerts";

    /** Copies the state of a player. Only call this on the thread that owns the player. */
    public static PlayerSnapshot capture(Player player, long now) {
        GameMode gameMode = player.getGameMode();
        return new PlayerSnapshot(
                now,
                player.hasPermission(BYPASS_PERMISSION),
                player.hasPermission(ALERTS_PERMISSION),
                gameMode == GameMode.CREATIVE || gameMode == GameMode.SPECTATOR,
                player.getAllowFlight(),
                player.isDead(),
                player.isInsideVehicle());
    }
}
