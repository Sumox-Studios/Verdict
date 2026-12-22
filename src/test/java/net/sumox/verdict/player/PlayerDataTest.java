package net.sumox.verdict.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.sumox.verdict.check.Check;
import net.sumox.verdict.check.CheckSettings;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.config.VerdictConfig;
import net.sumox.verdict.exemption.Exemption;
import net.sumox.verdict.violation.Violation;
import org.junit.jupiter.api.Test;

class PlayerDataTest {
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    // Past the grace time after joining at 0.
    private static final long START = 10 * SECOND;

    private final List<Violation> alerts = new ArrayList<>();
    private final List<String> failures = new ArrayList<>();
    private final PlayerData data = new PlayerData(
            TestPlayers.player(UUID.randomUUID()), new Object(), TestPlayers.client(UUID.randomUUID()), 0);
    private final PlayerData.CheckObserver observer = new PlayerData.CheckObserver() {
        @Override
        public void onAlert(PlayerData player, Violation violation) {
            alerts.add(violation);
        }

        @Override
        public void onFailure(PlayerData player, String check, RuntimeException error) {
            failures.add(check);
        }
    };

    private static CheckType type(String name, double alertLevel, Runnable onInspect) {
        return new CheckType(
                name, EnumSet.allOf(Exemption.class), new CheckSettings(true, alertLevel, 0), () -> new Check() {
                    @Override
                    public String inspect(PacketReceiveEvent event, long now) {
                        onInspect.run();
                        return "bad";
                    }

                    @Override
                    public void reset() {}
                });
    }

    private void use(CheckType... types) {
        data.configure(List.of(types), VerdictConfig.DEFAULTS);
    }

    private void receive(long now) {
        data.setSnapshot(TestPlayers.snapshot(now, true));
        data.receive(null, now, observer);
    }

    @Test
    void alertsOnceTheLevelIsReached() {
        use(type("a", 3, () -> {}));

        receive(START);
        receive(START);
        assertEquals(List.of(), alerts);

        receive(START);
        assertEquals(List.of(new Violation("a", 3, "bad")), alerts);
    }

    @Test
    void waitsForTheCooldownBetweenAlerts() {
        use(type("a", 1, () -> {}));

        receive(START);
        receive(START + 3 * SECOND - 1);
        assertEquals(1, alerts.size());

        receive(START + 3 * SECOND);
        assertEquals(2, alerts.size());
    }

    @Test
    void neverFlagsWithoutASnapshot() {
        use(type("a", 1, () -> {}));

        data.receive(null, START, observer);

        assertEquals(List.of(), alerts);
    }

    @Test
    void neverFlagsRightAfterJoiningOrTeleporting() {
        use(type("a", 1, () -> {}));

        receive(SECOND);
        data.teleported(START);
        receive(START + SECOND);

        assertEquals(List.of(), alerts);
    }

    @Test
    void neverFlagsWhileTheClientStateIsWrong() {
        use(type("a", 1, () -> {}));
        data.client().markBroken();

        receive(START);

        assertEquals(List.of(), alerts);
    }

    @Test
    void reloadKeepsViolations() {
        CheckType type = type("a", 2, () -> {});
        use(type);
        receive(START);
        use(type);
        receive(START);

        assertEquals(List.of(new Violation("a", 2, "bad")), alerts);
    }

    @Test
    void disablingACheckForgetsItsViolations() {
        CheckType type = type("a", 2, () -> {});
        use(type);
        receive(START);
        use();
        use(type);
        receive(START);

        assertEquals(List.of(), alerts);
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
        assertEquals(1, alerts.size());
    }

    @Test
    void disabledCheckNeverRuns() {
        CheckType type = type("a", 1, () -> {});
        CheckType disabled = new CheckType("a", type.exemptions(), new CheckSettings(false, 1, 0), type.factory());
        use(disabled);

        receive(START);

        assertEquals(List.of(), alerts);
    }

    @Test
    void alertsNeedPermissionAndCanBeTurnedOff() {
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
