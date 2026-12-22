package net.sumox.verdict.check;

import java.util.Collections;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * The settings every check has.
 *
 * @param enabled whether the check runs
 * @param buffer how many suspicious results in a row are ignored before they count as violations
 * @param alertLevel the violation level at which staff are alerted
 * @param decayPerSecond how fast the violation level drops
 * @param setbackLevel the violation level at which the player is moved back, or 0 to never do that
 * @param punishments the console commands to run by violation level
 */
public record CheckSettings(
        boolean enabled,
        double buffer,
        double alertLevel,
        double decayPerSecond,
        double setbackLevel,
        NavigableMap<Double, List<String>> punishments) {
    public CheckSettings {
        // Neither this map nor its lists can be changed afterwards, because every thread reads them.
        NavigableMap<Double, List<String>> copy = new TreeMap<>();
        punishments.forEach((level, commands) -> copy.put(level, List.copyOf(commands)));
        punishments = Collections.unmodifiableNavigableMap(copy);
    }

    /** Settings for a check that only sends alerts, which is how every new check starts. */
    public static CheckSettings alertOnly(double buffer, double alertLevel, double decayPerSecond) {
        return new CheckSettings(true, buffer, alertLevel, decayPerSecond, 0, new TreeMap<>());
    }
}
