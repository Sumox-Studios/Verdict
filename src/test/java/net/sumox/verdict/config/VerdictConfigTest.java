package net.sumox.verdict.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.sumox.verdict.check.CheckSettings;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.testplugin.SwingTestCheck;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class VerdictConfigTest {
    private static final CheckType TYPE = SwingTestCheck.TYPE;

    private static VerdictConfig parse(String contents) throws InvalidConfigurationException {
        return VerdictConfig.parse(contents, List.of(TYPE));
    }

    @Test
    void bundledConfigMatchesDefaults() throws Exception {
        Path bundled = Path.of(getClass().getResource("/config.yml").toURI());

        assertEquals(VerdictConfig.DEFAULTS, VerdictConfig.load(bundled, List.of()));
    }

    @Test
    void emptyConfigUsesDefaults() throws Exception {
        VerdictConfig config = parse("");

        assertEquals(VerdictConfig.DEFAULTS.prefix(), config.prefix());
        assertEquals(VerdictConfig.DEFAULTS.alerts(), config.alerts());
        assertEquals(TYPE.defaults(), config.check(TYPE));
    }

    @Test
    void readsEverySetting() throws Exception {
        VerdictConfig config = parse("""
                messages:
                  prefix: '<red>AC'
                alerts:
                  format: '<player>'
                  console: false
                  cooldown-seconds: 0.5
                exemptions:
                  grace-seconds: 7
                checks:
                  swing-test:
                    enabled: false
                    alert-level: 9
                    decay-per-second: 0.25
                """);

        assertEquals(Component.text("AC", NamedTextColor.RED), config.prefix());
        assertEquals("<player>", config.alerts().format());
        assertEquals(false, config.alerts().console());
        assertEquals(Duration.ofMillis(500), config.alerts().cooldown());
        assertEquals(Duration.ofSeconds(7), config.exemptionGrace());
        assertEquals(new CheckSettings(false, 9, 0.25), config.check(TYPE));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "messages: {prefix: [a, b]}",
                "messages: [unclosed",
                "alerts: {format: 5}",
                "alerts: {console: maybe}",
                "alerts: {cooldown-seconds: -1}",
                "exemptions: {grace-seconds: .nan}",
                "exemptions: {grace-seconds: 1.0e+300}",
                "checks: {swing-test: {alert-level: high}}",
            })
    void rejectsInvalidValues(String contents) {
        assertThrows(InvalidConfigurationException.class, () -> parse(contents));
    }
}
