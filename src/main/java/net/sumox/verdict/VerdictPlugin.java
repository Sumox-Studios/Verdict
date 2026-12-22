package net.sumox.verdict;

import com.github.retrooper.packetevents.PacketEvents;
import io.papermc.paper.ServerBuildInfo;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.util.logging.Level;
import net.sumox.verdict.alert.AlertService;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.client.ClientConnections;
import net.sumox.verdict.command.VerdictCommand;
import net.sumox.verdict.config.VerdictConfig;
import net.sumox.verdict.packet.PacketListeners;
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
    private final PlayerManager players = new PlayerManager(VerdictConfig.DEFAULTS);
    private final ClientConnections connections = new ClientConnections();
    private @Nullable PacketListeners packetListeners;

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
        packetListeners = new PacketListeners(players, connections, alerts, getComponentLogger());
        packetListeners.register(PacketEvents.getAPI().getEventManager());

        PlayerListener playerListener = new PlayerListener(players, connections, scheduler);
        getServer().getPluginManager().registerEvents(playerListener, this);
        // Only finds players if Verdict is enabled while the server is running.
        getServer().getOnlinePlayers().forEach(playerListener::track);

        getLifecycleManager()
                .registerEventHandler(
                        LifecycleEvents.COMMANDS,
                        event -> event.registrar()
                                .register(new VerdictCommand(this).build(), "Verdict administration commands"));

        getLogger().info("Enabled on " + platform.displayName());
    }

    @Override
    public void onDisable() {
        if (packetListeners != null) {
            packetListeners.unregister(PacketEvents.getAPI().getEventManager());
            packetListeners = null;
        }
        players.clear();
        connections.clear();
        scheduler.cancelAll();
        getLogger().info("Disabled");
    }

    /**
     * Reads config.yml from disk and swaps it in. Player data and violation levels are kept. The current settings stay
     * active if loading fails.
     *
     * @throws IOException if the file cannot be read
     * @throws InvalidConfigurationException if the file is not valid
     */
    public synchronized void reloadVerdictConfig() throws IOException, InvalidConfigurationException {
        VerdictConfig loaded = VerdictConfig.load(getDataPath().resolve("config.yml"), players.checkTypes());
        config = loaded;
        players.applyConfig(loaded);
    }

    /**
     * Adds a check and reads its settings from config.yml. Only for Verdict's own test plugin, this is not a stable API.
     *
     * @throws IllegalArgumentException if there already is a check with that name
     */
    public synchronized void registerCheck(CheckType type) {
        players.register(type);
        try {
            reloadVerdictConfig();
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().log(Level.SEVERE, "Could not load config.yml, using the default settings for new checks", e);
            players.applyConfig(config);
        }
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

    public ClientConnections connections() {
        return connections;
    }

    public VerdictScheduler scheduler() {
        return scheduler;
    }
}
