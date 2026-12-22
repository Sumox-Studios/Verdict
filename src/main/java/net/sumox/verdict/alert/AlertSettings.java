package net.sumox.verdict.alert;

import java.time.Duration;

/**
 * How alerts look and where they go.
 *
 * @param format the message in MiniMessage format
 * @param console whether alerts are also written to the console
 * @param cooldown the shortest time between two alerts for the same player and check
 * @param maxPerSecond the most alerts per second for all players together
 */
public record AlertSettings(String format, boolean console, Duration cooldown, int maxPerSecond) {}
