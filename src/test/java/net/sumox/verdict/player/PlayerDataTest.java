package net.sumox.verdict.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.sumox.verdict.check.Check;
import net.sumox.verdict.check.CheckCategory;
import net.sumox.verdict.check.CheckContext;
import net.sumox.verdict.check.CheckSettings;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.config.VerdictConfig;
import net.sumox.verdict.depthmask.DepthMaskSettings;
import net.sumox.verdict.exemption.Exemption;
import net.sumox.verdict.violation.Violation;
import org.junit.jupiter.api.Test;

class PlayerDataTest {
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    // Past the grace time after joining at 0.
    private static final long START = 10 * SECOND;

    private final List<Violation> violations = new ArrayList<>();
    private final List<String> failures = new ArrayList<>();
    private final PlayerData data = new PlayerData(
            TestPlayers.player(UUID.randomUUID()), new Object(), TestPlayers.client(UUID.randomUUID()), 0);
    private final PlayerData.CheckObserver observer = new PlayerData.CheckObserver() {
        @Override
        public void onViolation(PlayerData player, Violation violation) {
            violations.add(violation);
        }

        @Override
        public void onFailure(PlayerData player, CheckType check, RuntimeException error) {
            failures.add(check.name());
        }
    };

    /** Always fails. */
    private static CheckType type(String name, double alertLevel, Runnable onInspect) {
        return type(name, false, CheckSettings.alertOnly(0, alertLevel, 0), onInspect);
    }

    private static CheckType type(String name, boolean experimental, CheckSettings settings, Runnable onInspect) {
        return new CheckType(
                name,
                "a",
                CheckCategory.PACKETS,
                "",
                experimental,
                EnumSet.allOf(Exemption.class),
                settings,
                () -> new Check() {
                    @Override
                    protected void inspect(CheckContext context) {
                        onInspect.run();
                        fail("bad");
                    }

                    @Override
                    protected void reset() {}
                });
    }

    private static Violation alert(CheckType type, double level) {
        return new Violation(type, level, "bad", true, false, List.of());
    }

    private void use(CheckType... types) {
        data.configure(List.of(types), VerdictConfig.DEFAULTS);
    }

    private void receive(long now) {
        data.setSnapshot(TestPlayers.snapshot(now, true));
        data.receive(null, now, observer);
    }

    @Test
    void violationsOnceTheLevelIsReached() {
        CheckType type = type("a", 3, () -> {});
        use(type);

        receive(START);
        receive(START);
        assertEquals(List.of(), violations);

        receive(START);
        assertEquals(List.of(alert(type, 3)), violations);
    }

    @Test
    void waitsForTheCooldownBetweenAlerts() {
        use(type("a", 1, () -> {}));

        receive(START);
        receive(START + 3 * SECOND - 1);
        assertEquals(1, violations.size());

        receive(START + 3 * SECOND);
        assertEquals(2, violations.size());
    }

    @Test
    void neverFlagsWithoutASnapshot() {
        use(type("a", 1, () -> {}));

        data.receive(null, START, observer);

        assertEquals(List.of(), violations);
    }

    @Test
    void neverFlagsRightAfterJoiningOrTeleporting() {
        use(type("a", 1, () -> {}));

        receive(SECOND);
        data.exempt(Exemption.TELEPORTED, START, Duration.ZERO);
        receive(START + SECOND);

        assertEquals(List.of(), violations);
    }

    @Test
    void neverFlagsWhileTheClientStateIsWrong() {
        use(type("a", 1, () -> {}));
        data.client().markBroken();

        receive(START);

        assertEquals(List.of(), violations);
    }

    @Test
    void reloadKeepsViolations() {
        CheckType type = type("a", 2, () -> {});
        use(type);
        receive(START);
        use(type);
        receive(START);

        assertEquals(List.of(alert(type, 2)), violations);
    }

    @Test
    void disablingACheckForgetsItsViolations() {
        CheckType type = type("a", 2, () -> {});
        use(type);
        receive(START);
        use();
        use(type);
        receive(START);

        assertEquals(List.of(), violations);
    }

    @Test
    void crashIsReportedOnceAndOtherChecksKeepRunning() {
        use(
                type("broken", 1, () -> {
                    throw new IllegalStateException();
                }),
                type("a", 1, () -> {}));

        receive(START);
        receive(START);

        assertEquals(List.of("broken"), failures);
        assertEquals(1, violations.size());
    }

    private static CheckType punishing(boolean experimental) {
        return type(
                "a",
                experimental,
                new CheckSettings(
                        true, 0, 100, 1, 3, new TreeMap<>(Map.of(2.0, List.of("warn"), 4.0, List.of("kick")))),
                () -> {});
    }

    private static VerdictConfig config(boolean setbacks, boolean punishments) {
        VerdictConfig defaults = VerdictConfig.DEFAULTS;
        return new VerdictConfig(
                defaults.prefix(),
                defaults.alerts(),
                defaults.exemptionGrace(),
                setbacks,
                punishments,
                DepthMaskSettings.DEFAULTS,
                Map.of());
    }

    private List<String> commands() {
        return violations.stream()
                .flatMap(violation -> violation.commands().stream())
                .toList();
    }

    @Test
    void punishesOncePerLevelUntilTheLevelIsGone() {
        data.configure(List.of(punishing(false)), config(false, true));

        for (int i = 0; i < 6; i++) {
            receive(START);
        }
        assertEquals(List.of("warn", "kick"), commands());

        // The level drops to 1 and goes up again, which is no reason to punish twice.
        for (int i = 0; i < 4; i++) {
            receive(START + 5 * SECOND);
        }
        assertEquals(List.of("warn", "kick"), commands());

        receive(START + 60 * SECOND);
        receive(START + 60 * SECOND);
        assertEquals(List.of("warn", "kick", "warn"), commands());
        assertTrue(violations.stream().noneMatch(Violation::setback));
    }

    @Test
    void movesBackFromTheSetbackLevel() {
        data.configure(List.of(punishing(false)), config(true, false));

        receive(START);
        receive(START);
        assertEquals(List.of(), violations);

        receive(START);
        assertTrue(violations.getFirst().setback());
        assertEquals(List.of(), commands());
    }

    @Test
    void setbacksAndPunishmentsAreOffByDefault() {
        use(punishing(false));

        for (int i = 0; i < 6; i++) {
            receive(START);
        }

        assertEquals(List.of(), violations);
    }

    @Test
    void experimentalChecksOnlyAlert() {
        data.configure(List.of(punishing(true)), config(true, true));

        for (int i = 0; i < 6; i++) {
            receive(START);
        }

        assertEquals(List.of(), violations);
    }

    @Test
    void bufferIgnoresTheFirstResults() {
        CheckType type = type("a", false, CheckSettings.alertOnly(2, 1, 0), () -> {});
        use(type);

        receive(START);
        receive(START);
        assertEquals(List.of(), violations);
        // Still suspicious, so this is no safe place to move a player back to.
        assertFalse(data.isCleanSince(START + SECOND, Duration.ofSeconds(1)));
        assertTrue(data.isCleanSince(START + SECOND + 1, Duration.ofSeconds(1)));

        receive(START);
        assertEquals(List.of(alert(type, 1)), violations);
        assertEquals(Map.of(type, 1.0), data.violationLevels(START));
    }

    @Test
    void normalResultsEmptyTheBuffer() {
        boolean[] normal = {false};
        CheckType base = type("a", false, CheckSettings.alertOnly(1, 1, 0), () -> {});
        CheckType type = new CheckType(
                "a", "a", CheckCategory.PACKETS, "", false, base.exemptions(), base.defaults(), () -> new Check() {
                    @Override
                    protected void inspect(CheckContext context) {
                        if (normal[0]) {
                            pass();
                        } else {
                            fail("bad");
                        }
                    }

                    @Override
                    protected void reset() {}
                });
        use(type);

        receive(START);
        normal[0] = true;
        for (int i = 0; i < 4; i++) {
            receive(START);
        }
        normal[0] = false;
        receive(START);
        assertEquals(List.of(), violations);

        receive(START);
        assertEquals(1, violations.size());
    }

    @Test
    void disabledCheckNeverRuns() {
        use(type("a", false, new CheckSettings(false, 0, 1, 0, 0, new TreeMap<>()), () -> {}));

        receive(START);

        assertEquals(List.of(), violations);
    }

    @Test
    void violationsNeedPermissionAndCanBeTurnedOff() {
        assertFalse(data.wantsAlerts());

        data.setSnapshot(TestPlayers.snapshot(START, true));
        assertTrue(data.wantsAlerts());

        assertFalse(data.toggleAlerts());
        assertFalse(data.wantsAlerts());
        assertTrue(data.toggleAlerts());

        data.setSnapshot(TestPlayers.snapshot(START, false));
        assertFalse(data.wantsAlerts());
    }
}
