package net.sumox.verdict.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.sumox.verdict.check.CheckSettings;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.depthmask.DepthMaskSettings;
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
                  max-per-second: 4
                exemptions:
                  grace-seconds: 7
                setbacks:
                  enabled: true
                punishments:
                  enabled: true
                checks:
                  swing-test:
                    enabled: false
                    buffer: 1.5
                    alert-level: 9
                    decay-per-second: 0.25
                    setback-level: 12
                    punishments:
                      20:
                        - kick <player>
                        - say bye
                """);

        assertEquals(Component.text("AC", NamedTextColor.RED), config.prefix());
        assertEquals("<player>", config.alerts().format());
        assertEquals(false, config.alerts().console());
        assertEquals(Duration.ofMillis(500), config.alerts().cooldown());
        assertEquals(Duration.ofSeconds(7), config.exemptionGrace());
        assertEquals(4, config.alerts().maxPerSecond());
        assertEquals(true, config.setbacks());
        assertEquals(true, config.punishments());
        assertEquals(
                new CheckSettings(
                        false, 1.5, 9, 0.25, 12, new TreeMap<>(Map.of(20.0, List.of("kick <player>", "say bye")))),
                config.check(TYPE));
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
                "checks: {swing-test: {punishments: [kick]}}",
                "checks: {swing-test: {punishments: {often: [kick]}}}",
                "checks: {swing-test: {punishments: {0: [kick]}}}",
                "checks: {swing-test: {punishments: {5: kick}}}",
            })
    void rejectsInvalidValues(String contents) {
        assertThrows(InvalidConfigurationException.class, () -> parse(contents));
    }

    @Test
    void readsDepthMask() throws Exception {
        DepthMaskSettings settings = parse("""
                modules:
                  depth-mask:
                    enabled: false
                    worlds: [overworld, 'minecraft:caves']
                    hide-below-y: -16
                    reveal-y: 5
                    remask-y: 9
                    remask-delay-seconds: 2.5
                    fake-block: minecraft:stone
                    hide-entities: false
                    openings:
                      enabled: false
                      distance: 64
                    reveal-radius: 4
                    sections-per-tick:
                      player: 10
                      total: 100
                """).depthMask();

        assertEquals(
                new DepthMaskSettings(
                        false,
                        Set.of("minecraft:overworld", "minecraft:caves"),
                        -16,
                        5,
                        9,
                        Duration.ofMillis(2500),
                        "minecraft:stone",
                        false,
                        false,
                        64,
                        4,
                        10,
                        100),
                settings);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"hide-below-y: 3", "reveal-y: 2", "reveal-y: high", "worlds: [Bad World]", "reveal-radius: 1"})
    void refusesWrongDepthMaskSettings(String line) {
        assertThrows(InvalidConfigurationException.class, () -> parse("modules:\n  depth-mask:\n    " + line + "\n"));
    }
}
