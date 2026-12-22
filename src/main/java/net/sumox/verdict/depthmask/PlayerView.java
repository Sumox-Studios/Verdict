package net.sumox.verdict.depthmask;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * What the server knows about a player, copied so the network thread can use it.
 *
 * @param capturedAt when it was taken, from {@link System#nanoTime()}
 * @param x the X position
 * @param y the height of the player or its vehicle, whichever is lower
 * @param z the Z position
 * @param eyeHeight how far the eyes are above {@code y}
 * @param fallSpeed how many blocks the player or its vehicle moves down per tick, or 0
 * @param yaw where the player looks
 * @param bypass whether nothing may be hidden from this player
 */
record PlayerView(
        long capturedAt, double x, double y, double z, double eyeHeight, double fallSpeed, float yaw, boolean bypass) {
    static final String BYPASS_PERMISSION = "verdict.bypass.depthmask";

    /** Copies the state of a player. Only call this on the thread that owns the player. */
    static PlayerView capture(Player player, long now) {
        Location location = player.getLocation();
        double y = location.getY();
        double speed = player.getVelocity().getY();
        Entity vehicle = player.getVehicle();
        while (vehicle != null) {
            y = Math.min(y, vehicle.getLocation().getY());
            speed = Math.min(speed, vehicle.getVelocity().getY());
            vehicle = vehicle.getVehicle();
        }
        return new PlayerView(
                now,
                location.getX(),
                y,
                location.getZ(),
                location.getY() - y + player.getEyeHeight(),
                Math.max(0, -speed),
                location.getYaw(),
                player.hasPermission(BYPASS_PERMISSION));
    }
}
