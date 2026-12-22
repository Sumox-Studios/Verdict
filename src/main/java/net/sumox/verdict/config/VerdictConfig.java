package net.sumox.verdict.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sumox.verdict.alert.AlertSettings;
import net.sumox.verdict.check.CheckSettings;
import net.sumox.verdict.check.CheckType;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jspecify.annotations.Nullable;

/**
 * An immutable snapshot of config.yml.
 *
 * @param prefix shown before every chat message
 * @param alerts how alerts look and where they go
 * @param exemptionGrace how long an exemption keeps applying after it ends
 * @param checks the settings per check name
 */
public record VerdictConfig(
        Component prefix, AlertSettings alerts, Duration exemptionGrace, Map<String, CheckSettings> checks) {
    public static final VerdictConfig DEFAULTS = new VerdictConfig(
            MiniMessage.miniMessage().deserialize("<gray>[<red>Verdict</red>]</gray> "),
            new AlertSettings(
                    "<white><player></white> <gray>failed</gray> <white><check></white>"
                            + " <gray>(level <level>, <details>)</gray>",
                    true,
                    Duration.ofSeconds(3)),
            Duration.ofSeconds(3),
            Map.of());

    private static final double MAX_SECONDS = Duration.ofDays(1).toSeconds();

    public VerdictConfig {
        checks = Map.copyOf(checks);
    }

    /** The settings of a check, or its defaults if the config was never loaded. */
    public CheckSettings check(CheckType type) {
        return checks.getOrDefault(type.name(), type.defaults());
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
                seconds(yaml, "alerts.cooldown-seconds", defaultAlerts.cooldown()));

        Map<String, CheckSettings> checks = new HashMap<>();
        for (CheckType type : checkTypes) {
            String path = "checks." + type.name() + ".";
            CheckSettings defaults = type.defaults();
            checks.put(
                    type.name(),
                    new CheckSettings(
                            bool(yaml, path + "enabled", defaults.enabled()),
                            number(yaml, path + "alert-level", defaults.alertLevel()),
                            number(yaml, path + "decay-per-second", defaults.decayPerSecond())));
        }

        String prefix = text(yaml, "messages.prefix", null);
        return new VerdictConfig(
                prefix == null ? DEFAULTS.prefix() : MiniMessage.miniMessage().deserialize(prefix),
                alerts,
                seconds(yaml, "exemptions.grace-seconds", DEFAULTS.exemptionGrace()),
                checks);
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
