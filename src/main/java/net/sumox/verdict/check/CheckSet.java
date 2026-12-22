package net.sumox.verdict.check;

import java.util.ArrayList;
import java.util.List;
import net.sumox.verdict.config.VerdictConfig;

/**
 * The enabled checks of one player.
 *
 * @param runners one runner per enabled check
 */
public record CheckSet(List<CheckRunner> runners) {
    public static final CheckSet EMPTY = new CheckSet(List.of());

    public CheckSet {
        runners = List.copyOf(runners);
    }

    /**
     * Applies new settings. Checks that stay enabled keep their violation level, the others start again.
     *
     * @param types all checks
     * @param config the new settings
     * @return the checks that are enabled now
     */
    public CheckSet configure(List<CheckType> types, VerdictConfig config) {
        long graceNanos = config.exemptionGrace().toNanos();
        long cooldownNanos = config.alerts().cooldown().toNanos();
        List<CheckRunner> enabled = new ArrayList<>();
        for (CheckType type : types) {
            CheckSettings settings = config.check(type);
            if (!settings.enabled()) {
                continue;
            }
            CheckRunner runner = runners.stream()
                    .filter(existing -> existing.type().equals(type))
                    .findFirst()
                    .orElseGet(() -> new CheckRunner(type, settings, graceNanos, cooldownNanos));
            runner.configure(settings, graceNanos, cooldownNanos);
            enabled.add(runner);
        }
        return new CheckSet(enabled);
    }
}
