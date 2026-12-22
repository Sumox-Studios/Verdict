package net.sumox.verdict.command;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.client.ClientState;
import net.sumox.verdict.client.Movement;
import net.sumox.verdict.exemption.Exemption;
import net.sumox.verdict.latency.Compensated;
import net.sumox.verdict.latency.TransactionTracker;
import net.sumox.verdict.player.PlayerData;
import net.sumox.verdict.player.PlayerSnapshot;
import net.sumox.verdict.world.Blocks;

/** Describes a player's client state for {@code /verdict debug}. */
final class DebugReport {
    private DebugReport() {}

    /** Creates the lines of the report, by name. Safe to call from any thread. */
    static Map<String, String> create(PlayerData data, int sharedSections, Duration grace, long now) {
        Map<String, String> lines = new LinkedHashMap<>();
        ClientState client = data.client();
        PlayerSnapshot snapshot = data.snapshot();
        synchronized (client) {
            Movement movement = client.movement();
            TransactionTracker transactions = client.transactions();
            lines.put("Client", client.version().getReleaseName() + (client.isTrusted() ? "" : ", state not trusted"));
            lines.put(
                    "Latency",
                    latency(transactions.roundTripNanos()) + ", " + transactions.outstanding() + " pings open, "
                            + transactions.unexpected() + " unexpected answers");
            lines.put(
                    "Position",
                    format("%.3f %.3f %.3f", movement.x(), movement.y(), movement.z())
                            + (movement.onGround() ? ", on ground" : ", in air"));
            lines.put("Rotation", format("%.1f %.1f", movement.yaw(), movement.pitch()));
            lines.put(
                    "Teleports",
                    client.teleports().pendingCount() + " open, "
                            + client.teleports().unexpected() + " unexpected confirmations");
            lines.put("Knockback", client.knockback().pendingCount() + " open");
            lines.put("Game mode", describe(client.gameMode()));
            lines.put("Abilities", describe(client.abilities()));
            lines.put(
                    "Vehicle", client.vehicle().get() == ClientState.NO_VEHICLE ? "none" : describe(client.vehicle()));
            lines.put("Effects", new TreeMap<>(client.effects().get()).toString());
            lines.put("Attributes", new TreeMap<>(client.attributes().get()).toString());
            lines.put(
                    "Held item",
                    "slot " + describe(client.heldSlot())
                            + (snapshot == null ? "" : ", " + snapshot.mainHand() + " and " + snapshot.offHand()));
            int below = client.world().get(floor(movement.x()), floor(movement.y() - 0.01), floor(movement.z()));
            lines.put(
                    "World",
                    client.world().chunkCount() + " chunks, " + client.world().pendingCount()
                            + " open changes, block below: "
                            + (below == Blocks.UNKNOWN ? "unknown" : "state " + below));
        }
        lines.put("Not checked", exemptions(data.activeExemptions(now, grace)));
        lines.put("Violation levels", levels(data.violationLevels(now)));
        lines.put("Shared sections", Integer.toString(sharedSections));
        return lines;
    }

    private static String exemptions(Map<Exemption, Long> active) {
        return active.isEmpty()
                ? "no exemptions"
                : active.entrySet().stream()
                        .map(entry -> format(
                                "%s (%.1f s)",
                                entry.getKey().description(), entry.getValue() / (double) TimeUnit.SECONDS.toNanos(1)))
                        .collect(Collectors.joining(", "));
    }

    private static String levels(Map<CheckType, Double> levels) {
        return levels.isEmpty()
                ? "none"
                : levels.entrySet().stream()
                        .map(entry -> format("%s %.1f", entry.getKey().displayName(), entry.getValue()))
                        .collect(Collectors.joining(", "));
    }

    private static String describe(Compensated<?> value) {
        return value.get() + (value.isCertain() ? "" : " (may already be " + value.latest() + ")");
    }

    private static String latency(long nanos) {
        return nanos < 0 ? "unknown" : TimeUnit.NANOSECONDS.toMillis(nanos) + " ms";
    }

    private static String format(String format, Object... values) {
        return String.format(Locale.ROOT, format, values);
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }
}
