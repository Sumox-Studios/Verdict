package net.sumox.verdict;

import com.github.retrooper.packetevents.PacketEvents;
import io.papermc.paper.ServerBuildInfo;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.util.List;
import java.util.logging.Level;
import net.sumox.verdict.alert.AlertService;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.check.SwingTestCheck;
import net.sumox.verdict.command.VerdictCommand;
import net.sumox.verdict.config.VerdictConfig;
import net.sumox.verdict.packet.PacketListener;
import net.sumox.verdict.platform.Platform;
import net.sumox.verdict.player.PlayerListener;
import net.sumox.verdict.player.PlayerManager;
import net.sumox.verdict.scheduler.VerdictScheduler;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

/** Entry point for the Verdict plugin. */
public final class VerdictPlugin extends JavaPlugin {
    private final Platform platform = Platform.detect(ServerBuildInfo.buildInfo()::isBrandCompatible);
    private final VerdictScheduler scheduler = new VerdictScheduler(this);
    private final List<CheckType> checkTypes =
            Boolean.getBoolean("verdict.testCheck") ? List.of(SwingTestCheck.TYPE) : List.of();
    private final PlayerManager players = new PlayerManager(checkTypes, VerdictConfig.DEFAULTS);
    private @Nullable PacketListener packetListener;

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

        AlertService alerts = new AlertService(players, scheduler, this::verdictConfig, getComponentLogger());
        packetListener = new PacketListener(players, alerts);
        PacketEvents.getAPI().getEventManager().registerListener(packetListener);

        PlayerListener playerListener = new PlayerListener(players, scheduler);
        getServer().getPluginManager().registerEvents(playerListener, this);
        // Only finds players if Verdict is enabled while the server is running.
        getServer().getOnlinePlayers().forEach(playerListener::track);

        getLifecycleManager()
                .registerEventHandler(
                        LifecycleEvents.COMMANDS,
                        event -> event.registrar()
                                .register(new VerdictCommand(this).build(), "Verdict administration commands"));

        if (!checkTypes.isEmpty()) {
            getLogger().warning("The arm swing test check is loaded. Don't use verdict.testCheck on a real server");
        }
        getLogger().info("Enabled on " + platform.displayName());
    }

    @Override
    public void onDisable() {
        if (packetListener != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            packetListener = null;
        }
        players.clear();
        scheduler.cancelAll();
        getLogger().info("Disabled");
    }

    /**
     * Reads config.yml from disk and swaps it in, which clears all violation levels. The current settings stay active
     * if loading fails.
     *
     * @throws IOException if the file cannot be read
     * @throws InvalidConfigurationException if the file is not valid
     */
    public synchronized void reloadVerdictConfig() throws IOException, InvalidConfigurationException {
        VerdictConfig loaded = VerdictConfig.load(getDataPath().resolve("config.yml"), checkTypes);
        config = loaded;
        players.applyConfig(loaded);
    }

    public VerdictConfig verdictConfig() {
        return config;
    }

    public Platform platform() {
        return platform;
    }

    public PlayerManager players() {
        return players;
    }

    public VerdictScheduler scheduler() {
        return scheduler;
    }
}
