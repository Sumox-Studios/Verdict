package net.sumox.verdict.alert;

import java.util.Locale;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.sumox.verdict.config.VerdictConfig;
import net.sumox.verdict.player.PlayerData;
import net.sumox.verdict.player.PlayerManager;
import net.sumox.verdict.scheduler.VerdictScheduler;
import net.sumox.verdict.violation.Violation;

/** Tells staff and the console about violations. Safe to call from any thread. */
public final class AlertService implements PlayerData.CheckObserver {
    private final PlayerManager players;
    private final VerdictScheduler scheduler;
    private final Supplier<VerdictConfig> config;
    private final ComponentLogger logger;

    public AlertService(
            PlayerManager players, VerdictScheduler scheduler, Supplier<VerdictConfig> config, ComponentLogger logger) {
        this.players = players;
        this.scheduler = scheduler;
        this.config = config;
        this.logger = logger;
    }

    @Override
    public void onAlert(PlayerData data, Violation violation) {
        VerdictConfig current = config.get();
        Component message = render(current.alerts().format(), data.name(), violation);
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

    @Override
    public void onFailure(PlayerData data, String check, RuntimeException error) {
        logger.error(
                "Check {} crashed for {}. Later crashes for this player are not logged", check, data.name(), error);
    }

    static Component render(String format, String player, Violation violation) {
        return MiniMessage.miniMessage()
                .deserialize(
                        format,
                        Placeholder.unparsed("player", player),
                        Placeholder.unparsed("check", violation.check()),
                        Placeholder.unparsed("level", String.format(Locale.ROOT, "%.1f", violation.level())),
                        Placeholder.unparsed("details", violation.details()));
    }
}
