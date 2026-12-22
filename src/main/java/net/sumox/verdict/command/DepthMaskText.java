package net.sumox.verdict.command;

import com.github.retrooper.packetevents.protocol.player.User;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.sumox.verdict.depthmask.DepthMask;
import net.sumox.verdict.depthmask.DepthMaskSettings;
import net.sumox.verdict.depthmask.MaskReport;
import net.sumox.verdict.depthmask.MaskStats;
import org.jspecify.annotations.Nullable;

/** The texts of {@code /verdict depthmask}. */
final class DepthMaskText {
    private DepthMaskText() {}

    static Map<String, String> status(DepthMask depthMask) {
        DepthMaskSettings settings = depthMask.settings();
        Map<MaskReport.State, Integer> players = new EnumMap<>(MaskReport.State.class);
        int hiddenSections = 0;
        for (User user : depthMask.users()) {
            MaskReport report = depthMask.report(user);
            if (report != null) {
                players.merge(report.state(), 1, Integer::sum);
                hiddenSections += report.maskedSections();
            }
        }
        MaskStats stats = depthMask.stats();
        Map<String, String> values = new LinkedHashMap<>();
        values.put("Enabled", settings.enabled() ? "yes" : "no");
        values.put("Worlds", settings.worlds().stream().sorted().collect(Collectors.joining(", ")));
        values.put(
                "Heights",
                "hides below %d, reveals at %d, hides again above %d"
                        .formatted(settings.hideBelowY(), settings.revealY(), settings.remaskY()));
        values.put(
                "Players",
                players.isEmpty()
                        ? "none"
                        : players.entrySet().stream()
                                .map(entry ->
                                        entry.getValue() + " " + entry.getKey().description())
                                .collect(Collectors.joining(", ")));
        values.put("Hidden sections", String.valueOf(hiddenSections));
        values.put(
                "Sent",
                "%d revealed, %d hidden again, %.1f MB before compression"
                        .formatted(stats.shown(), stats.hidden(), stats.bytes() / 1e6));
        values.put(
                "Full reveals",
                "%d, average %s, slowest %s"
                        .formatted(
                                stats.reveals(),
                                millis(stats.averageRevealMillis()),
                                millis(stats.slowestRevealMillis())));
        values.put(
                "Opening searches", "%d, average %s".formatted(stats.searches(), millis(stats.averageSearchMillis())));
        values.put("Errors", String.valueOf(stats.failures()));
        return values;
    }

    static Map<String, String> debug(MaskReport report) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("State", report.state().description());
        values.put("Masked sections", report.maskedSections() + " in " + report.chunks() + " chunks");
        values.put("Hidden entities", String.valueOf(report.hiddenEntities()));
        values.put(
                "Last reveal",
                report.lastRevealNanos() < 0
                        ? "never"
                        : "%d sections in %s"
                                .formatted(report.lastRevealSections(), millis(report.lastRevealNanos() / 1e6)));
        return values;
    }

    static Component preview(@Nullable Boolean on) {
        if (on == null) {
            return Component.text("The preview only works above the limit, in a masked world", NamedTextColor.RED);
        }
        return on
                ? Component.text(
                        "Preview on. You see the mask without openings until you go down", NamedTextColor.GREEN)
                : Component.text("Preview off", NamedTextColor.YELLOW);
    }

    private static String millis(double value) {
        return String.format(Locale.ROOT, "%.1f ms", value);
    }
}
