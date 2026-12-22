package net.sumox.verdict.player;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.sumox.verdict.check.CheckType;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * A read-only copy of player state that checks may read from any thread.
 *
 * @param capturedAt when it was taken, from {@link System#nanoTime()}
 * @param bypass whether the player has the permission to bypass everything
 * @param bypassedChecks the IDs of the checks the player has a bypass permission for
 * @param receivesAlerts whether the player has the alerts permission
 * @param creativeOrSpectator whether the player is in creative or spectator mode
 * @param flightAllowed whether the player is allowed to fly
 * @param dead whether the player is dead
 * @param inVehicle whether the player is riding something
 * @param mainHand the item in the main hand
 * @param offHand the item in the off hand
 * @param canPlaceInAir whether the hotbar or off hand holds an item that changes blocks without clicking one
 */
public record PlayerSnapshot(
        long capturedAt,
        boolean bypass,
        Set<String> bypassedChecks,
        boolean receivesAlerts,
        boolean creativeOrSpectator,
        boolean flightAllowed,
        boolean dead,
        boolean inVehicle,
        Material mainHand,
        Material offHand,
        boolean canPlaceInAir) {
    public static final String BYPASS_PERMISSION = "verdict.bypass";
    public static final String ALERTS_PERMISSION = "verdict.alerts";

    private static final int HOTBAR_SIZE = 9;

    public PlayerSnapshot {
        bypassedChecks = Set.copyOf(bypassedChecks);
    }

    /** Copies the state of a player. Only call this on the thread that owns the player. */
    public static PlayerSnapshot capture(Player player, List<CheckType> checks, long now) {
        GameMode gameMode = player.getGameMode();
        PlayerInventory inventory = player.getInventory();
        return new PlayerSnapshot(
                now,
                player.hasPermission(BYPASS_PERMISSION),
                bypassedChecks(player, checks),
                player.hasPermission(ALERTS_PERMISSION),
                gameMode == GameMode.CREATIVE || gameMode == GameMode.SPECTATOR,
                player.getAllowFlight(),
                player.isDead(),
                player.isInsideVehicle(),
                inventory.getItemInMainHand().getType(),
                inventory.getItemInOffHand().getType(),
                canPlaceInAir(inventory));
    }

    private static Set<String> bypassedChecks(Player player, List<CheckType> checks) {
        Set<String> bypassed = new HashSet<>();
        for (CheckType check : checks) {
            if (player.hasPermission(check.bypassPermission())) {
                bypassed.add(check.id());
            }
        }
        return bypassed;
    }

    /** Looks at the whole hotbar, because the player can switch slots before the next snapshot. */
    private static boolean canPlaceInAir(PlayerInventory inventory) {
        if (canPlaceInAir(inventory.getItemInOffHand().getType())) {
            return true;
        }
        for (int slot = 0; slot < HOTBAR_SIZE; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item != null && canPlaceInAir(item.getType())) {
                return true;
            }
        }
        return false;
    }

    private static boolean canPlaceInAir(Material material) {
        return material == Material.LILY_PAD
                || material == Material.FROGSPAWN
                || material.name().endsWith("BUCKET");
    }
}
