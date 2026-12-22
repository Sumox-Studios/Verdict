package net.sumox.verdict.client;

import com.github.retrooper.packetevents.util.Vector3d;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/**
 * Where the client says it is, with its recent movement. Only holds what the client sent, so none of it can be
 * trusted. Not thread-safe, the owner must guard it.
 */
public final class Movement {
    /** How many movement packets are remembered. A moving client sends 20 per second. */
    public static final int HISTORY = 40;

    private final Sample[] history = new Sample[HISTORY];
    private int count;
    private double x;
    private double y;
    private double z;
    private float yaw;
    private float pitch;
    private boolean onGround;
    private boolean horizontalCollision;

    /** Sets the position without adding it to the history, because the client didn't move there itself. */
    void place(double x, double y, double z, float yaw, float pitch) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    void move(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    boolean isAt(Vector3d position) {
        return x == position.getX() && y == position.getY() && z == position.getZ();
    }

    void rotate(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
    }

    /** Finishes a movement packet and adds the result to the history. */
    void finish(boolean onGround, boolean horizontalCollision, boolean teleport, long now) {
        this.onGround = onGround;
        this.horizontalCollision = horizontalCollision;
        history[count % HISTORY] = new Sample(now, x, y, z, yaw, pitch, onGround, teleport);
        count++;
    }

    /** Forgets the history, for example because the player is in another world now. */
    void clearHistory() {
        Arrays.fill(history, null);
        count = 0;
    }

    /**
     * A recent movement packet.
     *
     * @param ago 0 for the newest one, 1 for the one before, and so on
     * @return the movement, or null if there weren't that many since the last world change
     */
    public @Nullable Sample history(int ago) {
        return ago < 0 || ago >= Math.min(count, HISTORY) ? null : history[(count - 1 - ago) % HISTORY];
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    /** What the client claims, so it can be a lie. */
    public boolean onGround() {
        return onGround;
    }

    public boolean horizontalCollision() {
        return horizontalCollision;
    }

    /**
     * The state after one movement packet.
     *
     * @param at when it arrived, from {@link System#nanoTime()}
     * @param teleport whether the client was only confirming a teleport
     */
    public record Sample(
            long at, double x, double y, double z, float yaw, float pitch, boolean onGround, boolean teleport) {}
}
