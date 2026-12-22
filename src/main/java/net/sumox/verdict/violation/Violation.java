package net.sumox.verdict.violation;

/**
 * A failed check that staff should hear about.
 *
 * @param check the name of the check
 * @param level the player's violation level
 * @param details what the check saw
 */
public record Violation(String check, double level, String details) {}
