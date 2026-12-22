package net.sumox.verdict.exemption;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import net.sumox.verdict.player.PlayerSnapshot;
import org.jspecify.annotations.Nullable;

/** Remembers when each exemption last applied to one player. Not thread-safe, the owner must guard it. */
public final class ExemptionTracker {
    static final long MAX_SNAPSHOT_AGE_NANOS = TimeUnit.SECONDS.toNanos(1);

    private final Map<Exemption, Long> lastActive = new EnumMap<>(Exemption.class);

    /** Records that an exemption applies right now. */
    public void mark(Exemption exemption, long now) {
        lastActive.put(exemption, now);
    }

    /** Records every exemption that follows from the player's state. */
    public void update(@Nullable PlayerSnapshot snapshot, long now) {
        if (snapshot == null || now - snapshot.capturedAt() > MAX_SNAPSHOT_AGE_NANOS) {
            mark(Exemption.UNKNOWN_STATE, now);
            return;
        }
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
     * @param relevant the exemptions the check asks for
     * @param now the current time
     * @param graceNanos how long an exemption keeps applying after it ends
     * @return true if any relevant exemption applies or ended less than the grace time ago
     */
    public boolean isExempt(Set<Exemption> relevant, long now, long graceNanos) {
        for (Map.Entry<Exemption, Long> entry : lastActive.entrySet()) {
            Exemption exemption = entry.getKey();
            if ((exemption.always() || relevant.contains(exemption)) && now - entry.getValue() <= graceNanos) {
                return true;
            }
        }
        return false;
    }
}
