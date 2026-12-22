package net.sumox.verdict.alert;

import java.util.Locale;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.config.VerdictConfig;
import net.sumox.verdict.player.PlayerData;
import net.sumox.verdict.player.PlayerManager;
import net.sumox.verdict.scheduler.VerdictScheduler;
import net.sumox.verdict.violation.Violation;

/** Tells staff and the console about violations. Safe to call from any thread. */
public final class AlertService {
    private final PlayerManager players;
    private final VerdictScheduler scheduler;
    private final Supplier<VerdictConfig> config;
    private final ComponentLogger logger;
    private final RateLimiter limiter = new RateLimiter();

    public AlertService(
            PlayerManager players, VerdictScheduler scheduler, Supplier<VerdictConfig> config, ComponentLogger logger) {
        this.players = players;
        this.scheduler = scheduler;
        this.config = config;
        this.logger = logger;
    }

    /**
     * Sends an alert, unless there are too many already.
     *
     * @param context where the player was and how they were connected, for the hover text
     */
    public void send(PlayerData data, Violation violation, AlertContext context, long now) {
        VerdictConfig current = config.get();
        int hidden = limiter.tryAcquire(current.alerts().maxPerSecond(), now);
        if (hidden < 0) {
            return;
        }
        if (hidden > 0) {
            broadcast(current, Component.text(hidden + " more alerts were hidden", NamedTextColor.GRAY));
        }
        Component message =
                render(current.alerts().format(), data.name(), violation).hoverEvent(hover(violation, context));
        broadcast(current, message);
    }

    private void broadcast(VerdictConfig current, Component message) {
        if (current.alerts().console()) {
            logger.info(message);
        }
        Component chat = current.prefix().append(message);
        for (PlayerData staff : players.all()) {
            if (staff.wantsAlerts()) {
                // Staff can be in another region than the flagged player.
                scheduler.runForEntity(staff.player(), () -> staff.player().sendMessage(chat), null);
            }
        }
    }

    static Component render(String format, String player, Violation violation) {
        return MiniMessage.miniMessage()
                .deserialize(
                        format,
                        Placeholder.unparsed("player", player),
                        Placeholder.unparsed("check", violation.check().displayName()),
                        Placeholder.unparsed("level", level(violation)),
                        Placeholder.unparsed("details", violation.details()));
    }

    static Component hover(Violation violation, AlertContext context) {
        CheckType check = violation.check();
        return Component.join(
                JoinConfiguration.newlines(),
                Component.text(
                        check.displayName() + (check.experimental() ? " - experimental" : ""), NamedTextColor.WHITE),
                Component.text(check.description(), NamedTextColor.GRAY),
                line("Category", check.category().displayName()),
                line("Level", level(violation)),
                line("Details", violation.details()),
                line("Latency", context.latency()),
                line("Client", context.version()),
                line("Position", context.position()));
    }

    private static TextComponent line(String name, String value) {
        return Component.text(name + ": ", NamedTextColor.GRAY).append(Component.text(value, NamedTextColor.WHITE));
    }

    private static String level(Violation violation) {
        return String.format(Locale.ROOT, "%.1f", violation.level());
    }
}
