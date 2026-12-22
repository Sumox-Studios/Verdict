package net.sumox.verdict.player;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.util.UUID;
import net.sumox.verdict.check.CheckRunner;
import net.sumox.verdict.check.CheckSet;
import net.sumox.verdict.exemption.Exemption;
import net.sumox.verdict.exemption.ExemptionTracker;
import net.sumox.verdict.violation.Violation;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/**
 * Everything Verdict knows about one connected player.
 *
 * <p>Packets arrive in order on the player's network thread. The lock is only contended if another plugin injects
 * packets from its own thread, or during a config reload.
 */
public final class PlayerData {
    private final Player player;
    private final UUID uuid;
    private final String name;
    private final Object connection;
    private final ExemptionTracker exemptions = new ExemptionTracker();
    private @Nullable ScheduledTask snapshotTask;
    private CheckSet checks = CheckSet.EMPTY;

    private volatile @Nullable PlayerSnapshot snapshot;
    private volatile boolean alertsEnabled = true;

    /**
     * Creates the data for a player that just joined.
     *
     * @param player the player
     * @param connection identifies this connection, so packets of an older one are ignored
     * @param now the current time
     */
    public PlayerData(Player player, Object connection, long now) {
        this.player = player;
        this.uuid = player.getUniqueId();
        this.name = player.getName();
        this.connection = connection;
        exemptions.mark(Exemption.JOINED, now);
    }

    /** Runs all checks on a packet. */
    public synchronized void receive(PacketReceiveEvent event, long now, CheckObserver observer) {
        exemptions.update(snapshot, now);
        for (CheckRunner runner : checks.runners()) {
            try {
                Violation violation = runner.process(event, exemptions, now);
                if (violation != null) {
                    observer.onAlert(this, violation);
                }
            } catch (RuntimeException e) {
                // A broken check must never disconnect the player or stop the other checks.
                if (runner.recordFailure()) {
                    observer.onFailure(this, runner.name(), e);
                }
            }
        }
    }

    /** Records that the server moved the player. */
    public synchronized void teleported(long now) {
        exemptions.mark(Exemption.TELEPORTED, now);
    }

    /** Replaces the checks, which also clears all violation levels. */
    public synchronized void setChecks(CheckSet checks) {
        this.checks = checks;
    }

    public void setSnapshot(PlayerSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    /** Sets the task that keeps the snapshot fresh, and cancels the previous one. */
    synchronized void setSnapshotTask(@Nullable ScheduledTask task) {
        if (snapshotTask != null) {
            snapshotTask.cancel();
        }
        snapshotTask = task;
    }

    /** Whether alerts should be sent to this player. */
    public boolean wantsAlerts() {
        PlayerSnapshot current = snapshot;
        return alertsEnabled && current != null && current.receivesAlerts();
    }

    /**
     * Turns this player's alerts on or off until they leave.
     *
     * @return true if alerts are now on
     */
    public synchronized boolean toggleAlerts() {
        alertsEnabled = !alertsEnabled;
        return alertsEnabled;
    }

    public Player player() {
        return player;
    }

    public UUID uuid() {
        return uuid;
    }

    public String name() {
        return name;
    }

    public Object connection() {
        return connection;
    }

    /** Receives the results of the checks. Called on the player's network thread. */
    public interface CheckObserver {
        void onAlert(PlayerData data, Violation violation);

        void onFailure(PlayerData data, String check, RuntimeException error);
    }
}
