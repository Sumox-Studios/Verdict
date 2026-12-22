package net.sumox.verdict.punishment;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.sumox.verdict.scheduler.VerdictScheduler;
import net.sumox.verdict.violation.Violation;
import org.bukkit.Server;

/** Runs the console commands of a violation. Safe to call from any thread. */
public final class PunishmentService {
    // Normal names, and the ones proxies give to Bedrock players. A space could add arguments to the command.
    private static final Pattern SAFE_NAME = Pattern.compile("[.*+_-]?[A-Za-z0-9_]{1,32}");

    private final Server server;
    private final VerdictScheduler scheduler;
    private final ComponentLogger logger;

    public PunishmentService(Server server, VerdictScheduler scheduler, ComponentLogger logger) {
        this.server = server;
        this.scheduler = scheduler;
        this.logger = logger;
    }

    /** Runs all commands of a violation, in order. */
    public void punish(String player, Violation violation) {
        if (violation.commands().isEmpty()) {
            return;
        }
        if (!SAFE_NAME.matcher(player).matches()) {
            logger.warn(
                    "Did not punish a player with an unusual name for {}",
                    violation.check().id());
            return;
        }
        List<String> commands = violation.commands().stream()
                .map(command -> fill(command, player, violation))
                .toList();
        // Console commands belong to the global region.
        scheduler.runGlobal(() -> commands.forEach(this::run));
    }

    private void run(String command) {
        logger.info("Punishing: /{}", command);
        try {
            if (!server.dispatchCommand(server.getConsoleSender(), command)) {
                logger.warn("Unknown punishment command: /{}", command);
            }
        } catch (RuntimeException e) {
            // The other commands still have to run.
            logger.error("Punishment command failed: /{}", command, e);
        }
    }

    static String fill(String command, String player, Violation violation) {
        String withoutSlash = command.startsWith("/") ? command.substring(1) : command;
        return withoutSlash
                .replace("<player>", player)
                .replace("<check>", violation.check().displayName())
                .replace("<level>", String.format(Locale.ROOT, "%.1f", violation.level()));
    }
}
