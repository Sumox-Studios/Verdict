package net.sumox.verdict.violation;

import java.util.List;
import net.sumox.verdict.check.CheckType;

/**
 * A failed check that something has to be done about.
 *
 * @param check the check
 * @param level the player's violation level
 * @param details what the check saw
 * @param alert whether to tell staff
 * @param setback whether to move the player back
 * @param commands the console commands to run
 */
public record Violation(
        CheckType check, double level, String details, boolean alert, boolean setback, List<String> commands) {}
