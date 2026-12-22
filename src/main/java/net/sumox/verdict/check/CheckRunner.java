package net.sumox.verdict.check;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.sumox.verdict.config.VerdictConfig;
import net.sumox.verdict.exemption.ExemptionTracker;
import net.sumox.verdict.violation.Violation;
import net.sumox.verdict.violation.ViolationLevel;
import org.jspecify.annotations.Nullable;

/** Runs one check for one player and keeps its violation level. Not thread-safe, the owner must guard it. */
public final class CheckRunner {
    private final CheckType type;
    private final Check check;
    private final CheckBuffer buffer = new CheckBuffer();
    private final ViolationLevel level = new ViolationLevel();
    // Levels whose commands already ran, so a level that goes up and down doesn't run them again and again.
    private final Set<Double> punished = new HashSet<>();
    private CheckSettings settings;
    private long graceNanos;
    private long cooldownNanos;
    private boolean setbacks;
    private boolean punishments;
    private boolean alerted;
    private long lastAlertAt;
    private boolean suspicious;
    private long lastSuspiciousAt;
    private boolean crashed;

    CheckRunner(CheckType type, VerdictConfig config) {
        this.type = type;
        this.check = type.factory().get();
        this.settings = config.check(type);
        configure(config);
    }

    /** Changes the settings, but keeps the violation level and what the check has seen so far. */
    void configure(VerdictConfig config) {
        settings = config.check(type);
        graceNanos = config.exemptionGrace().toNanos();
        cooldownNanos = config.alerts().cooldown().toNanos();
        setbacks = config.setbacks() && !type.experimental();
        punishments = config.punishments() && !type.experimental();
        level.setDecayPerSecond(settings.decayPerSecond());
    }

    /**
     * Checks a packet.
     *
     * @return a violation if something has to be done now, otherwise null
     */
    public @Nullable Violation process(CheckContext context, ExemptionTracker exemptions) {
        long now = context.now();
        if (exemptions.isExempt(type, now, graceNanos)) {
            check.reset();
            buffer.clear();
            return null;
        }
        Check.Outcome outcome = check.run(context);
        if (outcome.passed()) {
            buffer.pass();
        }
        String details = outcome.failure();
        if (details == null) {
            return null;
        }
        suspicious = true;
        lastSuspiciousAt = now;
        if (!buffer.fail(settings.buffer())) {
            return null;
        }
        if (level.get(now) == 0) {
            punished.clear();
        }
        double current = level.increase(now);
        boolean alert = current >= settings.alertLevel() && (!alerted || now - lastAlertAt >= cooldownNanos);
        if (alert) {
            alerted = true;
            lastAlertAt = now;
        }
        boolean setback = setbacks && settings.setbackLevel() > 0 && current >= settings.setbackLevel();
        List<String> commands = punishments ? duePunishments(current) : List.of();
        if (!alert && !setback && commands.isEmpty()) {
            return null;
        }
        return new Violation(type, current, details, alert, setback, commands);
    }

    private List<String> duePunishments(double current) {
        List<String> commands = new ArrayList<>();
        settings.punishments().headMap(current, true).forEach((threshold, lines) -> {
            if (punished.add(threshold)) {
                commands.addAll(lines);
            }
        });
        return List.copyOf(commands);
    }

    /**
     * Records that the check crashed and clears its history, which can't be trusted anymore.
     *
     * @return true the first time, so the same error isn't logged for every packet
     */
    public boolean recordFailure() {
        check.reset();
        buffer.clear();
        boolean first = !crashed;
        crashed = true;
        return first;
    }

    /** Whether the check saw anything suspicious in the given time, even if the buffer ignored it. */
    public boolean isSuspicious(long now, long durationNanos) {
        return suspicious && now - lastSuspiciousAt <= durationNanos;
    }

    /** The violation level right now. */
    public double level(long now) {
        return level.get(now);
    }

    public CheckType type() {
        return type;
    }
}
