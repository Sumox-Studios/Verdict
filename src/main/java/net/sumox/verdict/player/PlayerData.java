package net.sumox.verdict.player;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.sumox.verdict.check.CheckContext;
import net.sumox.verdict.check.CheckRunner;
import net.sumox.verdict.check.CheckSet;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.client.ClientState;
import net.sumox.verdict.config.VerdictConfig;
import net.sumox.verdict.exemption.Exemption;
import net.sumox.verdict.exemption.ExemptionTracker;
import net.sumox.verdict.violation.Violation;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/**
 * Everything Verdict knows about one connected player.
 *
 * <p>Checks and exemptions are guarded by the monitor of the {@link ClientState}, so a check always sees the state that
 * belongs to its packet. Safe to use from any thread.
 */
public final class PlayerData {
    private final Player player;
    private final UUID uuid;
    private final String name;
    private final Object connection;
    private final ClientState client;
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
     * @param client what the client of this connection sees
     * @param now the current time
     */
    public PlayerData(Player player, Object connection, ClientState client, long now) {
        this.player = player;
        this.uuid = player.getUniqueId();
        this.name = player.getName();
        this.connection = connection;
        this.client = client;
        exemptions.mark(Exemption.JOINED, now);
    }

    /** Runs all checks on a packet. */
    public void receive(PacketReceiveEvent event, long now, CheckObserver observer) {
        synchronized (client) {
            exemptions.update(snapshot, now);
            if (!client.isTrusted()) {
                exemptions.mark(Exemption.UNKNOWN_STATE, now);
            }
            if (client.teleports().isPending()) {
                exemptions.mark(Exemption.TELEPORTED, now);
            }
            runChecks(event, now, observer);
        }
    }

    private void runChecks(PacketReceiveEvent event, long now, CheckObserver observer) {
        CheckContext context = new CheckContext(event, client, now);
        for (CheckRunner runner : checks.runners()) {
            try {
                Violation violation = runner.process(context, exemptions);
                if (violation != null) {
                    observer.onViolation(this, violation);
                }
            } catch (RuntimeException e) {
                // A broken check must never disconnect the player or stop the other checks.
                if (runner.recordFailure()) {
                    observer.onFailure(this, runner.type(), e);
                }
            }
        }
    }

    /** Exempts the player for some time. The grace time from the config is added to it. */
    public void exempt(Exemption reason, long now, Duration duration) {
        synchronized (client) {
            exemptions.grant(reason, now, duration.toNanos());
        }
    }

    /** The exemptions that apply right now, and how many nanoseconds each of them still lasts. */
    public Map<Exemption, Long> activeExemptions(long now, Duration grace) {
        synchronized (client) {
            return exemptions.active(now, grace.toNanos());
        }
    }

    /** The violation levels above 0, by check. */
    public Map<CheckType, Double> violationLevels(long now) {
        synchronized (client) {
            Map<CheckType, Double> levels = new LinkedHashMap<>();
            for (CheckRunner runner : checks.runners()) {
                double level = runner.level(now);
                if (level > 0) {
                    levels.put(runner.type(), level);
                }
            }
            return levels;
        }
    }

    /** Whether no check saw anything suspicious for the given time, not even something the buffer ignored. */
    public boolean isCleanSince(long now, Duration duration) {
        synchronized (client) {
            return checks.runners().stream().noneMatch(runner -> runner.isSuspicious(now, duration.toNanos()));
        }
    }

    /** Applies new settings. Checks that stay enabled keep their violation levels. */
    public void configure(List<CheckType> types, VerdictConfig config) {
        synchronized (client) {
            checks = checks.configure(types, config);
        }
    }

    public void setSnapshot(PlayerSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public @Nullable PlayerSnapshot snapshot() {
        return snapshot;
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

    /** What the client sees. Hold its monitor while using it. */
    public ClientState client() {
        return client;
    }

    /** Receives the results of the checks. Called on the player's network thread. */
    public interface CheckObserver {
        void onViolation(PlayerData data, Violation violation);

        void onFailure(PlayerData data, CheckType check, RuntimeException error);
    }
}
