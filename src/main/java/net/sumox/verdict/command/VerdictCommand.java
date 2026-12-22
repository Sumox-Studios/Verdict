package net.sumox.verdict.command;

import com.github.retrooper.packetevents.protocol.player.User;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import java.io.IOException;
import java.util.Map;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.sumox.verdict.VerdictPlugin;
import net.sumox.verdict.depthmask.MaskReport;
import net.sumox.verdict.player.PlayerData;
import net.sumox.verdict.player.PlayerSnapshot;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Player;

/** The {@code /verdict} command. */
public final class VerdictCommand {
    private static final String VERSION_PERMISSION = "verdict.command.version";
    private static final String RELOAD_PERMISSION = "verdict.command.reload";
    private static final String DEPTH_MASK_PERMISSION = "verdict.command.depthmask";
    private static final String ADMIN_PERMISSION = "verdict.admin";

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
                        || source.getSender().hasPermission(ADMIN_PERMISSION)
                        || source.getSender().hasPermission(DEPTH_MASK_PERMISSION)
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
                .then(Commands.literal("debug")
                        .requires(source -> source.getSender().hasPermission(ADMIN_PERMISSION))
                        .then(Commands.argument("player", ArgumentTypes.player())
                                .executes(this::debug)))
                .then(Commands.literal("depthmask")
                        .requires(source -> source.getSender().hasPermission(DEPTH_MASK_PERMISSION))
                        .executes(this::depthMaskStatus)
                        .then(Commands.literal("status").executes(this::depthMaskStatus))
                        .then(Commands.literal("debug")
                                .then(Commands.argument("player", ArgumentTypes.player())
                                        .executes(this::depthMaskDebug)))
                        .then(Commands.literal("preview")
                                .requires(source -> source.getSender() instanceof Player)
                                .executes(this::depthMaskPreview)))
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

    private int debug(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSender sender = context.getSource().getSender();
        Player target = context.getArgument("player", PlayerSelectorArgumentResolver.class)
                .resolve(context.getSource())
                .getFirst();
        // The target can be in another region, so only use what Verdict already knows about it.
        PlayerData data = plugin.players().get(target.getUniqueId());
        if (data == null) {
            reply(sender, Component.text("Verdict isn't tracking that player", NamedTextColor.RED));
            return 0;
        }
        reply(sender, Component.text("State of " + data.name() + "'s client", NamedTextColor.WHITE));
        sendValues(
                sender,
                DebugReport.create(
                        data,
                        plugin.connections().sharedSections(),
                        plugin.verdictConfig().exemptionGrace(),
                        System.nanoTime()));
        return Command.SINGLE_SUCCESS;
    }

    private int depthMaskStatus(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        reply(sender, Component.text("Depth Mask", NamedTextColor.WHITE));
        sendValues(sender, DepthMaskText.status(plugin.depthMask()));
        return Command.SINGLE_SUCCESS;
    }

    private int depthMaskDebug(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSender sender = context.getSource().getSender();
        Player target = context.getArgument("player", PlayerSelectorArgumentResolver.class)
                .resolve(context.getSource())
                .getFirst();
        PlayerData data = plugin.players().get(target.getUniqueId());
        MaskReport report = data == null ? null : plugin.depthMask().report((User) data.connection());
        if (data == null || report == null) {
            reply(sender, Component.text("Depth Mask doesn't know that player", NamedTextColor.RED));
            return 0;
        }
        reply(sender, Component.text("Depth Mask of " + data.name(), NamedTextColor.WHITE));
        sendValues(sender, DepthMaskText.debug(report));
        return Command.SINGLE_SUCCESS;
    }

    private int depthMaskPreview(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        PlayerData data = sender instanceof Player player ? plugin.players().get(player.getUniqueId()) : null;
        if (data == null) {
            reply(sender, Component.text("Verdict isn't tracking you", NamedTextColor.RED));
            return 0;
        }
        plugin.depthMask().togglePreview((User) data.connection(), on -> reply(sender, DepthMaskText.preview(on)));
        return Command.SINGLE_SUCCESS;
    }

    private static void sendValues(CommandSender sender, Map<String, String> values) {
        values.forEach((name, value) -> sender.sendMessage(
                Component.text(name + ": ", NamedTextColor.GRAY).append(Component.text(value, NamedTextColor.WHITE))));
    }

    private void reply(CommandSender sender, Component message) {
        sender.sendMessage(plugin.verdictConfig().prefix().append(message));
    }
}
