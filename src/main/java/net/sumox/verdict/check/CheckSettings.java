package net.sumox.verdict.check;

/**
 * The settings every check has.
 *
 * @param enabled whether the check runs
 * @param alertLevel the violation level at which staff are alerted
 * @param decayPerSecond how fast the violation level drops
 */
public record CheckSettings(boolean enabled, double alertLevel, double decayPerSecond) {}
