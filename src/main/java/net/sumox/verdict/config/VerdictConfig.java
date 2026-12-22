package net.sumox.verdict.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sumox.verdict.alert.AlertSettings;
import net.sumox.verdict.check.CheckSettings;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.depthmask.DepthMaskSettings;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jspecify.annotations.Nullable;

/**
 * An immutable snapshot of config.yml.
 *
 * @param prefix shown before every chat message
 * @param alerts how alerts look and where they go
 * @param exemptionGrace how long an exemption keeps applying after it ends
 * @param setbacks whether checks may move players back at all
 * @param punishments whether checks may run commands at all
 * @param depthMask the settings of Depth Mask
 * @param checks the settings per check ID
 */
public record VerdictConfig(
        Component prefix,
        AlertSettings alerts,
        Duration exemptionGrace,
        boolean setbacks,
        boolean punishments,
        DepthMaskSettings depthMask,
        Map<String, CheckSettings> checks) {
    public static final VerdictConfig DEFAULTS = new VerdictConfig(
            MiniMessage.miniMessage().deserialize("<gray>[<red>Verdict</red>]</gray> "),
            new AlertSettings(
                    "<white><player></white> <gray>failed</gray> <white><check></white>"
                            + " <gray>(level <level>, <details>)</gray>",
                    true,
                    Duration.ofSeconds(3),
                    10),
            Duration.ofSeconds(3),
            false,
            false,
            DepthMaskSettings.DEFAULTS,
            Map.of());

    private static final double MAX_SECONDS = Duration.ofDays(1).toSeconds();

    public VerdictConfig {
        checks = Map.copyOf(checks);
    }

    /** The settings of a check, or its defaults if the config was never loaded. */
    public CheckSettings check(CheckType type) {
        return checks.getOrDefault(type.id(), type.defaults());
    }

    /**
     * Loads the settings from a file.
     *
     * @param file the config.yml to read
     * @param checkTypes the checks to read settings for
     * @return the loaded settings
     * @throws IOException if the file cannot be read
     * @throws InvalidConfigurationException if the contents are not valid
     */
    public static VerdictConfig load(Path file, List<CheckType> checkTypes)
            throws IOException, InvalidConfigurationException {
        return parse(Files.readString(file), checkTypes);
    }

    static VerdictConfig parse(String contents, List<CheckType> checkTypes) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(contents);

        AlertSettings defaultAlerts = DEFAULTS.alerts();
        AlertSettings alerts = new AlertSettings(
                text(yaml, "alerts.format", defaultAlerts.format()),
                bool(yaml, "alerts.console", defaultAlerts.console()),
                seconds(yaml, "alerts.cooldown-seconds", defaultAlerts.cooldown()),
                (int) Math.min(Integer.MAX_VALUE, number(yaml, "alerts.max-per-second", defaultAlerts.maxPerSecond())));

        Map<String, CheckSettings> checks = new HashMap<>();
        for (CheckType type : checkTypes) {
            String path = "checks." + type.id() + ".";
            CheckSettings defaults = type.defaults();
            checks.put(
                    type.id(),
                    new CheckSettings(
                            bool(yaml, path + "enabled", defaults.enabled()),
                            number(yaml, path + "buffer", defaults.buffer()),
                            number(yaml, path + "alert-level", defaults.alertLevel()),
                            number(yaml, path + "decay-per-second", defaults.decayPerSecond()),
                            number(yaml, path + "setback-level", defaults.setbackLevel()),
                            punishments(yaml, path + "punishments", defaults.punishments())));
        }

        String prefix = text(yaml, "messages.prefix", null);
        return new VerdictConfig(
                prefix == null ? DEFAULTS.prefix() : MiniMessage.miniMessage().deserialize(prefix),
                alerts,
                seconds(yaml, "exemptions.grace-seconds", DEFAULTS.exemptionGrace()),
                bool(yaml, "setbacks.enabled", DEFAULTS.setbacks()),
                bool(yaml, "punishments.enabled", DEFAULTS.punishments()),
                depthMask(yaml),
                checks);
    }

    private static DepthMaskSettings depthMask(YamlConfiguration yaml) throws InvalidConfigurationException {
        String path = "modules.depth-mask.";
        DepthMaskSettings defaults = DepthMaskSettings.DEFAULTS;
        try {
            return new DepthMaskSettings(
                    bool(yaml, path + "enabled", defaults.enabled()),
                    worlds(yaml, path + "worlds", defaults.worlds()),
                    whole(yaml, path + "hide-below-y", defaults.hideBelowY()),
                    whole(yaml, path + "reveal-y", defaults.revealY()),
                    whole(yaml, path + "remask-y", defaults.remaskY()),
                    seconds(yaml, path + "remask-delay-seconds", defaults.remaskDelay()),
                    Objects.requireNonNull(text(yaml, path + "fake-block", defaults.fakeBlock())),
                    bool(yaml, path + "hide-entities", defaults.hideEntities()),
                    bool(yaml, path + "openings.enabled", defaults.openings()),
                    whole(yaml, path + "openings.distance", defaults.openingsDistance()),
                    whole(yaml, path + "reveal-radius", defaults.revealRadius()),
                    whole(yaml, path + "sections-per-tick.player", defaults.sectionsPerTick()),
                    whole(yaml, path + "sections-per-tick.total", defaults.totalSectionsPerTick()));
        } catch (IllegalArgumentException e) {
            throw new InvalidConfigurationException("modules.depth-mask: " + e.getMessage(), e);
        }
    }

    private static Set<String> worlds(YamlConfiguration yaml, String path, Set<String> fallback)
            throws InvalidConfigurationException {
        if (!yaml.contains(path)) {
            return fallback;
        }
        Set<String> worlds = new HashSet<>();
        for (Object world : yaml.getList(path, List.of())) {
            NamespacedKey key = world instanceof String text ? NamespacedKey.fromString(text) : null;
            if (key == null) {
                throw new InvalidConfigurationException(path + " must list worlds like minecraft:overworld");
            }
            worlds.add(key.toString());
        }
        return worlds;
    }

    private static int whole(YamlConfiguration yaml, String path, int fallback) throws InvalidConfigurationException {
        if (yaml.contains(path) && !yaml.isInt(path)) {
            throw new InvalidConfigurationException(path + " must be a whole number");
        }
        return yaml.getInt(path, fallback);
    }

    private static NavigableMap<Double, List<String>> punishments(
            YamlConfiguration yaml, String path, NavigableMap<Double, List<String>> fallback)
            throws InvalidConfigurationException {
        if (!yaml.contains(path)) {
            return fallback;
        }
        ConfigurationSection section = yaml.getConfigurationSection(path);
        if (section == null) {
            throw new InvalidConfigurationException(path + " must list commands by violation level");
        }
        NavigableMap<Double, List<String>> punishments = new TreeMap<>();
        for (String key : section.getKeys(false)) {
            // Not a decimal number, because Bukkit would read the dot as a path.
            if (!key.matches("[1-9][0-9]{0,8}")) {
                throw new InvalidConfigurationException(path + "." + key + " must be a whole number above 0");
            }
            if (!(section.get(key) instanceof List<?> commands)
                    || !commands.stream().allMatch(String.class::isInstance)) {
                throw new InvalidConfigurationException(path + "." + key + " must be a list of commands");
            }
            punishments.put(
                    Double.valueOf(key),
                    commands.stream().map(String.class::cast).toList());
        }
        return punishments;
    }

    private static @Nullable String text(YamlConfiguration yaml, String path, @Nullable String fallback)
            throws InvalidConfigurationException {
        if (!yaml.contains(path)) {
            return fallback;
        }
        if (!yaml.isString(path)) {
            throw new InvalidConfigurationException(path + " must be text");
        }
        return yaml.getString(path);
    }

    private static boolean bool(YamlConfiguration yaml, String path, boolean fallback)
            throws InvalidConfigurationException {
        if (yaml.contains(path) && !yaml.isBoolean(path)) {
            throw new InvalidConfigurationException(path + " must be true or false");
        }
        return yaml.getBoolean(path, fallback);
    }

    private static double number(YamlConfiguration yaml, String path, double fallback)
            throws InvalidConfigurationException {
        if (!yaml.contains(path)) {
            return fallback;
        }
        if (!(yaml.get(path) instanceof Number number)
                || !Double.isFinite(number.doubleValue())
                || number.doubleValue() < 0) {
            throw new InvalidConfigurationException(path + " must be a number that is 0 or higher");
        }
        return number.doubleValue();
    }

    private static Duration seconds(YamlConfiguration yaml, String path, Duration fallback)
            throws InvalidConfigurationException {
        double seconds = number(yaml, path, fallback.toMillis() / 1000.0);
        if (seconds > MAX_SECONDS) {
            throw new InvalidConfigurationException(path + " must be at most one day");
        }
        return Duration.ofMillis(Math.round(seconds * 1000));
    }
}
