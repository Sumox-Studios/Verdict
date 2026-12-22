package net.sumox.verdict.check;

import java.util.List;
import net.sumox.verdict.config.VerdictConfig;

/**
 * The enabled checks of one player, with fresh violation levels.
 *
 * @param runners one runner per enabled check
 */
public record CheckSet(List<CheckRunner> runners) {
    public static final CheckSet EMPTY = new CheckSet(List.of());

    /** Creates the checks that are enabled in the config. */
    public static CheckSet create(List<CheckType> types, VerdictConfig config) {
        return new CheckSet(types.stream()
                .filter(type -> config.check(type).enabled())
                .map(type -> new CheckRunner(
                        type,
                        config.check(type),
                        config.exemptionGrace().toNanos(),
                        config.alerts().cooldown().toNanos()))
                .toList());
    }
}
