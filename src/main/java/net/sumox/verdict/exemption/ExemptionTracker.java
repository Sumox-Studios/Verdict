package net.sumox.verdict.exemption;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.player.PlayerSnapshot;
import org.jspecify.annotations.Nullable;

/** Remembers when each exemption last applied to one player. Not thread-safe, the owner must guard it. */
public final class ExemptionTracker {
    static final long MAX_SNAPSHOT_AGE_NANOS = TimeUnit.SECONDS.toNanos(1);

    // When each exemption ends, without the grace time.
    private final Map<Exemption, Long> activeUntil = new EnumMap<>(Exemption.class);
    private Set<String> bypassedChecks = Set.of();

    /** Records that an exemption applies right now. */
    public void mark(Exemption exemption, long now) {
        grant(exemption, now, 0);
    }

    /** Records that an exemption applies for some time. Never shortens one that lasts longer. */
    public void grant(Exemption exemption, long now, long durationNanos) {
        activeUntil.merge(exemption, now + durationNanos, (existing, added) -> added - existing > 0 ? added : existing);
    }

    /** Records every exemption that follows from the player's state. */
    public void update(@Nullable PlayerSnapshot snapshot, long now) {
        if (snapshot == null || now - snapshot.capturedAt() > MAX_SNAPSHOT_AGE_NANOS) {
            mark(Exemption.UNKNOWN_STATE, now);
            return;
        }
        bypassedChecks = snapshot.bypassedChecks();
        if (snapshot.bypass()) {
            mark(Exemption.BYPASS, now);
        }
        if (snapshot.creativeOrSpectator()) {
            mark(Exemption.CREATIVE_OR_SPECTATOR, now);
        }
        if (snapshot.flightAllowed()) {
            mark(Exemption.FLIGHT_ALLOWED, now);
        }
        if (snapshot.dead()) {
            mark(Exemption.DEAD, now);
        }
        if (snapshot.inVehicle()) {
            mark(Exemption.VEHICLE, now);
        }
    }

    /**
     * Whether a check has to skip the player.
     *
     * @param check the check
     * @param now the current time
     * @param graceNanos how long an exemption keeps applying after it ends
     * @return true if the player may bypass the check, or if a relevant exemption applies or ended less than the grace
     *     time ago
     */
    public boolean isExempt(CheckType check, long now, long graceNanos) {
        if (bypassedChecks.contains(check.id())) {
            return true;
        }
        for (Map.Entry<Exemption, Long> entry : activeUntil.entrySet()) {
            Exemption exemption = entry.getKey();
            if ((exemption.always() || check.exemptions().contains(exemption))
                    && now - entry.getValue() <= graceNanos) {
                return true;
            }
        }
        return false;
    }

    /**
     * The exemptions that apply right now.
     *
     * @return how many nanoseconds each of them still lasts, with the grace time
     */
    public Map<Exemption, Long> active(long now, long graceNanos) {
        Map<Exemption, Long> active = new EnumMap<>(Exemption.class);
        activeUntil.forEach((exemption, until) -> {
            long left = until + graceNanos - now;
            if (left >= 0) {
                active.put(exemption, left);
            }
        });
        return active;
    }
}
