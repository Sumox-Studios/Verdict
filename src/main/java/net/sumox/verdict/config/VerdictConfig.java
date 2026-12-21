package net.sumox.verdict.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * An immutable snapshot of config.yml.
 *
 * @param prefix shown before every command reply
 */
public record VerdictConfig(Component prefix) {
    public static final VerdictConfig DEFAULTS =
            new VerdictConfig(MiniMessage.miniMessage().deserialize("<gray>[<red>Verdict</red>]</gray> "));

    private static final String PREFIX_PATH = "messages.prefix";

    /**
     * Loads the settings from a file.
     *
     * @param file the config.yml to read
     * @return the loaded settings
     * @throws IOException if the file cannot be read
     * @throws InvalidConfigurationException if the contents are not valid
     */
    public static VerdictConfig load(Path file) throws IOException, InvalidConfigurationException {
        return parse(Files.readString(file));
    }

    static VerdictConfig parse(String contents) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(contents);

        if (!yaml.contains(PREFIX_PATH)) {
            return DEFAULTS;
        }
        if (!yaml.isString(PREFIX_PATH)) {
            throw new InvalidConfigurationException(PREFIX_PATH + " must be text");
        }
        return new VerdictConfig(MiniMessage.miniMessage().deserialize(yaml.getString(PREFIX_PATH, "")));
    }
}
