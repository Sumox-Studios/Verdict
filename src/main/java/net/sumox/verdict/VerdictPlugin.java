package net.sumox.verdict;

import io.papermc.paper.ServerBuildInfo;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.util.logging.Level;
import net.sumox.verdict.command.VerdictCommand;
import net.sumox.verdict.config.VerdictConfig;
import net.sumox.verdict.platform.Platform;
import net.sumox.verdict.scheduler.VerdictScheduler;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.plugin.java.JavaPlugin;

/** Entry point for the Verdict plugin. */
public final class VerdictPlugin extends JavaPlugin {
    private final Platform platform = Platform.detect(ServerBuildInfo.buildInfo()::isBrandCompatible);
    private final VerdictScheduler scheduler = new VerdictScheduler(this);

    // Read from any region thread on Folia, so it is volatile and the value is immutable.
    private volatile VerdictConfig config = VerdictConfig.DEFAULTS;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            reloadVerdictConfig();
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().log(Level.SEVERE, "Could not load config.yml, using the default settings", e);
        }

        getLifecycleManager()
                .registerEventHandler(
                        LifecycleEvents.COMMANDS,
                        event -> event.registrar()
                                .register(new VerdictCommand(this).build(), "Verdict administration commands"));

        getLogger().info("Enabled on " + platform.displayName());
    }

    @Override
    public void onDisable() {
        scheduler.cancelAll();
        getLogger().info("Disabled");
    }

    /**
     * Reads config.yml from disk and swaps it in. The current settings stay active if loading fails.
     *
     * @throws IOException if the file cannot be read
     * @throws InvalidConfigurationException if the file is not valid
     */
    public synchronized void reloadVerdictConfig() throws IOException, InvalidConfigurationException {
        config = VerdictConfig.load(getDataPath().resolve("config.yml"));
    }

    public VerdictConfig verdictConfig() {
        return config;
    }

    public Platform platform() {
        return platform;
    }

    public VerdictScheduler scheduler() {
        return scheduler;
    }
}
