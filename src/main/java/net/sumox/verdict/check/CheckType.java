package net.sumox.verdict.check;

import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import net.sumox.verdict.exemption.Exemption;

/**
 * Describes a check.
 *
 * @param name what it looks for, like {@code speed}
 * @param variant tells checks with the same name apart, like {@code a}
 * @param category the kind of cheating
 * @param description one sentence for staff
 * @param experimental whether it is new. Experimental checks only send alerts, no matter what the config says
 * @param exemptions the exemptions that turn it off, besides the ones that always apply
 * @param defaults the settings used when the config doesn't set them
 * @param factory creates the check for one player
 */
public record CheckType(
        String name,
        String variant,
        CheckCategory category,
        String description,
        boolean experimental,
        Set<Exemption> exemptions,
        CheckSettings defaults,
        Supplier<Check> factory) {
    // The ID is part of a permission and a config path, where a dot would have a meaning.
    private static final Pattern PART = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    public CheckType {
        if (!PART.matcher(name).matches() || !PART.matcher(variant).matches()) {
            throw new IllegalArgumentException("Invalid check name: " + name + " " + variant);
        }
        exemptions = Set.copyOf(exemptions);
    }

    /** The unique name, used in config.yml and for the permission, like {@code speed-a}. */
    public String id() {
        return name + "-" + variant;
    }

    /** The name for staff, like {@code speed (A)}. */
    public String displayName() {
        return name + " (" + variant.toUpperCase(Locale.ROOT) + ")";
    }

    /** Players with this permission are not checked by this check. */
    public String bypassPermission() {
        return "verdict.bypass." + id();
    }
}
