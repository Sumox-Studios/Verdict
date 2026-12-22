package net.sumox.verdict.check;

import java.util.Set;
import java.util.function.Supplier;
import net.sumox.verdict.exemption.Exemption;

/**
 * Describes a check.
 *
 * @param name the name in alerts, and of its section under {@code checks} in config.yml
 * @param exemptions the exemptions that turn it off, besides the ones that always apply
 * @param defaults the settings used when the config doesn't set them
 * @param factory creates the check for one player
 */
public record CheckType(String name, Set<Exemption> exemptions, CheckSettings defaults, Supplier<Check> factory) {
    public CheckType {
        exemptions = Set.copyOf(exemptions);
    }
}
