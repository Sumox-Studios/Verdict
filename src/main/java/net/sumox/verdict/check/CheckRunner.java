package net.sumox.verdict.check;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import net.sumox.verdict.exemption.ExemptionTracker;
import net.sumox.verdict.violation.Violation;
import net.sumox.verdict.violation.ViolationLevel;
import org.jspecify.annotations.Nullable;

/** Runs one check for one player and keeps its violation level. Not thread-safe, the owner must guard it. */
public final class CheckRunner {
    private final CheckType type;
    private final Check check;
    private final ViolationLevel level;
    private CheckSettings settings;
    private long graceNanos;
    private long cooldownNanos;
    private boolean alerted;
    private long lastAlertAt;
    private boolean failed;

    CheckRunner(CheckType type, CheckSettings settings, long graceNanos, long cooldownNanos) {
        this.type = type;
        this.check = type.factory().get();
        this.settings = settings;
        this.graceNanos = graceNanos;
        this.cooldownNanos = cooldownNanos;
        this.level = new ViolationLevel(settings.decayPerSecond());
    }

    /** Changes the settings, but keeps the violation level and what the check has seen so far. */
    void configure(CheckSettings settings, long graceNanos, long cooldownNanos) {
        this.settings = settings;
        this.graceNanos = graceNanos;
        this.cooldownNanos = cooldownNanos;
        level.setDecayPerSecond(settings.decayPerSecond());
    }

    /**
     * Checks a packet.
     *
     * @return a violation if staff should be alerted now, otherwise null
     */
    public @Nullable Violation process(PacketReceiveEvent event, ExemptionTracker exemptions, long now) {
        if (exemptions.isExempt(type.exemptions(), now, graceNanos)) {
            check.reset();
            return null;
        }
        String details = check.inspect(event, now);
        if (details == null) {
            return null;
        }
        double current = level.increase(now);
        if (current < settings.alertLevel() || (alerted && now - lastAlertAt < cooldownNanos)) {
            return null;
        }
        alerted = true;
        lastAlertAt = now;
        return new Violation(type.name(), current, details);
    }

    /**
     * Records that the check crashed and clears its history, which can't be trusted anymore.
     *
     * @return true the first time, so the same error isn't logged for every packet
     */
    public boolean recordFailure() {
        check.reset();
        boolean first = !failed;
        failed = true;
        return first;
    }

    CheckType type() {
        return type;
    }

    public String name() {
        return type.name();
    }
}
