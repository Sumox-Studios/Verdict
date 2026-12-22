package net.sumox.verdict.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.io.IOException;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.sumox.verdict.VerdictPlugin;
import net.sumox.verdict.player.PlayerData;
import net.sumox.verdict.player.PlayerSnapshot;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Player;

/** The {@code /verdict} command. */
public final class VerdictCommand {
    private static final String VERSION_PERMISSION = "verdict.command.version";
    private static final String RELOAD_PERMISSION = "verdict.command.reload";

    private final VerdictPlugin plugin;

    public VerdictCommand(VerdictPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Builds the command tree.
     *
     * @return the root {@code /verdict} node
     */
    public LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("verdict")
                .requires(source -> source.getSender().hasPermission(VERSION_PERMISSION)
                        || source.getSender().hasPermission(RELOAD_PERMISSION)
                        || source.getSender().hasPermission(PlayerSnapshot.ALERTS_PERMISSION))
                .then(Commands.literal("version")
                        .requires(source -> source.getSender().hasPermission(VERSION_PERMISSION))
                        .executes(this::version))
                .then(Commands.literal("reload")
                        .requires(source -> source.getSender().hasPermission(RELOAD_PERMISSION))
                        .executes(this::reload))
                .then(Commands.literal("alerts")
                        .requires(source -> source.getSender() instanceof Player player
                                && player.hasPermission(PlayerSnapshot.ALERTS_PERMISSION))
                        .executes(this::alerts))
                .build();
    }

    private int version(CommandContext<CommandSourceStack> context) {
        String version = plugin.getPluginMeta().getVersion();
        String platform = plugin.platform().displayName();
        reply(
                context.getSource().getSender(),
                Component.text("Version " + version + " on " + platform, NamedTextColor.WHITE));
        return Command.SINGLE_SUCCESS;
    }

    private int reload(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        // Reading the file must not block a region thread.
        plugin.scheduler().runAsync(() -> {
            try {
                plugin.reloadVerdictConfig();
                reply(sender, Component.text("Config reloaded", NamedTextColor.GREEN));
            } catch (IOException | InvalidConfigurationException e) {
                plugin.getLogger().log(Level.WARNING, "Could not reload config.yml, keeping the current settings", e);
                reply(sender, Component.text("Reload failed, see the console", NamedTextColor.RED));
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    private int alerts(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        PlayerData data = sender instanceof Player player ? plugin.players().get(player.getUniqueId()) : null;
        if (data == null) {
            reply(sender, Component.text("Verdict isn't tracking you, so you can't get alerts", NamedTextColor.RED));
            return 0;
        }
        reply(
                sender,
                data.toggleAlerts()
                        ? Component.text("Alerts on", NamedTextColor.GREEN)
                        : Component.text("Alerts off until you rejoin", NamedTextColor.YELLOW));
        return Command.SINGLE_SUCCESS;
    }

    private void reply(CommandSender sender, Component message) {
        sender.sendMessage(plugin.verdictConfig().prefix().append(message));
    }
}
