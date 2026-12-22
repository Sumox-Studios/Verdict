package net.sumox.verdict.exemption;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import net.sumox.verdict.check.CheckCategory;
import net.sumox.verdict.check.CheckSettings;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.player.PlayerSnapshot;
import net.sumox.verdict.testplugin.SwingTestCheck;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ExemptionTrackerTest {
    private static final long GRACE = TimeUnit.SECONDS.toNanos(3);
    private static final long NOW = 1000;
    private static final Set<Exemption> ALL = EnumSet.allOf(Exemption.class);

    private final ExemptionTracker tracker = new ExemptionTracker();

    private static PlayerSnapshot snapshot(Exemption exemption) {
        return new PlayerSnapshot(
                NOW,
                exemption == Exemption.BYPASS,
                Set.of(),
                false,
                exemption == Exemption.CREATIVE_OR_SPECTATOR,
                exemption == Exemption.FLIGHT_ALLOWED,
                exemption == Exemption.DEAD,
                exemption == Exemption.VEHICLE,
                Material.AIR,
                Material.AIR,
                false);
    }

    private static CheckType check(Set<Exemption> exemptions) {
        return new CheckType(
                "speed",
                "a",
                CheckCategory.MOVEMENT,
                "",
                false,
                exemptions,
                CheckSettings.alertOnly(0, 1, 0),
                SwingTestCheck::new);
    }

    @Test
    void bypassCanApplyToASingleCheck() {
        tracker.update(
                new PlayerSnapshot(
                        NOW,
                        false,
                        Set.of("speed-a"),
                        false,
                        false,
                        false,
                        false,
                        false,
                        Material.AIR,
                        Material.AIR,
                        false),
                NOW);

        assertTrue(tracker.isExempt(check(Set.of()), NOW, GRACE));
        assertFalse(tracker.isExempt(SwingTestCheck.TYPE, NOW, GRACE));
    }

    @Test
    void lastsForTheGivenTime() {
        tracker.grant(Exemption.SETBACK, NOW, 500);
        tracker.mark(Exemption.SETBACK, NOW + 100);

        assertEquals(Map.of(Exemption.SETBACK, GRACE), tracker.active(NOW + 500, GRACE));
        assertTrue(tracker.isExempt(check(ALL), NOW + 500 + GRACE, GRACE));
        assertFalse(tracker.isExempt(check(ALL), NOW + 501 + GRACE, GRACE));
    }

    @Test
    void normalPlayerIsChecked() {
        tracker.update(snapshot(null), NOW);

        assertFalse(tracker.isExempt(check(ALL), NOW, GRACE));
    }

    @Test
    void missingStateIsAlwaysExempt() {
        tracker.update(null, NOW);

        assertTrue(tracker.isExempt(check(Set.of()), NOW, GRACE));
    }

    @Test
    void outdatedStateIsAlwaysExempt() {
        long later = NOW + ExemptionTracker.MAX_SNAPSHOT_AGE_NANOS + 1;
        tracker.update(snapshot(null), later);

        assertTrue(tracker.isExempt(check(Set.of()), later, GRACE));
    }

    @Test
    void bypassAppliesToEveryCheck() {
        tracker.update(snapshot(Exemption.BYPASS), NOW);

        assertTrue(tracker.isExempt(check(Set.of()), NOW, GRACE));
    }

    @ParameterizedTest
    @EnumSource(names = {"CREATIVE_OR_SPECTATOR", "FLIGHT_ALLOWED", "DEAD", "VEHICLE"})
    void playerStateAppliesOnlyToChecksThatAskForIt(Exemption exemption) {
        tracker.update(snapshot(exemption), NOW);

        assertTrue(tracker.isExempt(check(Set.of(exemption)), NOW, GRACE));
        assertFalse(tracker.isExempt(check(EnumSet.complementOf(EnumSet.of(exemption))), NOW, GRACE));
    }

    @ParameterizedTest
    @EnumSource(names = {"JOINED", "TELEPORTED"})
    void endsAfterTheGraceTime(Exemption exemption) {
        tracker.mark(exemption, NOW);

        assertTrue(tracker.isExempt(check(Set.of(exemption)), NOW + GRACE, GRACE));
        assertFalse(tracker.isExempt(check(Set.of(exemption)), NOW + GRACE + 1, GRACE));
    }
}
