package net.sumox.verdict.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;

class VerdictConfigTest {
    @Test
    void bundledConfigMatchesDefaults() throws Exception {
        Path bundled = Path.of(getClass().getResource("/config.yml").toURI());

        assertEquals(VerdictConfig.DEFAULTS, VerdictConfig.load(bundled));
    }

    @Test
    void readsPrefixAsMiniMessage() throws Exception {
        VerdictConfig config = VerdictConfig.parse("messages:\n  prefix: '<red>AC'\n");

        assertEquals(Component.text("AC", NamedTextColor.RED), config.prefix());
    }

    @Test
    void missingPrefixUsesDefault() throws Exception {
        assertEquals(VerdictConfig.DEFAULTS, VerdictConfig.parse(""));
    }

    @Test
    void rejectsPrefixThatIsNotText() {
        assertThrows(InvalidConfigurationException.class, () -> VerdictConfig.parse("messages:\n  prefix: [a, b]\n"));
    }

    @Test
    void rejectsBrokenYaml() {
        assertThrows(InvalidConfigurationException.class, () -> VerdictConfig.parse("messages: [unclosed"));
    }
}
