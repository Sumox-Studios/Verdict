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
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;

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
                        || source.getSender().hasPermission(RELOAD_PERMISSION))
                .then(Commands.literal("version")
                        .requires(source -> source.getSender().hasPermission(VERSION_PERMISSION))
                        .executes(this::version))
                .then(Commands.literal("reload")
                        .requires(source -> source.getSender().hasPermission(RELOAD_PERMISSION))
                        .executes(this::reload))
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

    private void reply(CommandSender sender, Component message) {
        sender.sendMessage(plugin.verdictConfig().prefix().append(message));
    }
}
