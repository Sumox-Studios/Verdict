package net.sumox.verdict.scheduler;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Runs tasks on the scheduler that owns the data they touch. Works the same on Paper and Folia.
 *
 * <p>Never use {@code BukkitScheduler} in Verdict, it throws on Folia. Tick delays and periods must be at least 1.
 */
public final class VerdictScheduler {
    private final Plugin plugin;

    public VerdictScheduler(Plugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Runs a task on the thread that owns an entity, following it between regions.
     *
     * @param entity the entity the task works with
     * @param task the task to run
     * @param retired run instead if the entity is removed first, or null to do nothing
     * @return the scheduled task, or null if the entity was already removed
     */
    public @Nullable ScheduledTask runForEntity(Entity entity, Runnable task, @Nullable Runnable retired) {
        return entity.getScheduler().run(plugin, scheduled -> task.run(), retired);
    }

    /**
     * Runs a task on the thread that owns an entity after a delay.
     *
     * @param entity the entity the task works with
     * @param task the task to run
     * @param retired run instead if the entity is removed first, or null to do nothing
     * @param delayTicks ticks to wait
     * @return the scheduled task, or null if the entity was already removed
     */
    public @Nullable ScheduledTask runForEntityLater(
            Entity entity, Runnable task, @Nullable Runnable retired, long delayTicks) {
        return entity.getScheduler().runDelayed(plugin, scheduled -> task.run(), retired, delayTicks);
    }

    /**
     * Runs a task again and again on the thread that owns an entity, until it is cancelled or the entity is removed.
     *
     * @param entity the entity the task works with
     * @param task the task to run, which can cancel itself
     * @param delayTicks ticks to wait before the first run
     * @param periodTicks ticks between runs
     * @return the scheduled task, or null if the entity was already removed
     */
    public @Nullable ScheduledTask runForEntityTimer(
            Entity entity, Consumer<ScheduledTask> task, long delayTicks, long periodTicks) {
        return entity.getScheduler().runAtFixedRate(plugin, task, null, delayTicks, periodTicks);
    }

    /** Runs a task on the thread that owns a location. For entities use {@link #runForEntity}. */
    public ScheduledTask runAtLocation(Location location, Runnable task) {
        return plugin.getServer().getRegionScheduler().run(plugin, location, scheduled -> task.run());
    }

    /** Runs a task on the thread that owns a location after a delay in ticks. */
    public ScheduledTask runAtLocationLater(Location location, Runnable task, long delayTicks) {
        return plugin.getServer()
                .getRegionScheduler()
                .runDelayed(plugin, location, scheduled -> task.run(), delayTicks);
    }

    /** Runs a task on the global region, for work that belongs to no entity or location. */
    public ScheduledTask runGlobal(Runnable task) {
        return plugin.getServer().getGlobalRegionScheduler().run(plugin, scheduled -> task.run());
    }

    /** Runs a task on the global region after a delay in ticks. */
    public ScheduledTask runGlobalLater(Runnable task, long delayTicks) {
        return plugin.getServer().getGlobalRegionScheduler().runDelayed(plugin, scheduled -> task.run(), delayTicks);
    }

    /** Runs a task off the tick threads, for file, network and other blocking work. */
    public ScheduledTask runAsync(Runnable task) {
        return plugin.getServer().getAsyncScheduler().runNow(plugin, scheduled -> task.run());
    }

    /** Runs a task off the tick threads after a delay. */
    public ScheduledTask runAsyncLater(Runnable task, Duration delay) {
        return plugin.getServer()
                .getAsyncScheduler()
                .runDelayed(plugin, scheduled -> task.run(), delay.toMillis(), TimeUnit.MILLISECONDS);
    }

    /** Cancels all global and async tasks. The server drops entity and region tasks of disabled plugins itself. */
    public void cancelAll() {
        plugin.getServer().getGlobalRegionScheduler().cancelTasks(plugin);
        plugin.getServer().getAsyncScheduler().cancelTasks(plugin);
    }
}
