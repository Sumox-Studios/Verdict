package net.sumox.verdict.testplugin;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.sumox.verdict.VerdictPlugin;
import net.sumox.verdict.player.PlayerData;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Adds checks and commands that only exist to test Verdict. Never part of the Verdict jar. */
public final class VerdictTestPlugin extends JavaPlugin {
    private static final int CHUNK_RADIUS = 2;

    @Override
    public void onEnable() {
        getPlugin(VerdictPlugin.class).registerCheck(SwingTestCheck.TYPE);
        getLifecycleManager()
                .registerEventHandler(
                        LifecycleEvents.COMMANDS,
                        event -> event.registrar()
                                .register(Commands.literal("verdicttest")
                                        .requires(source -> source.getSender().hasPermission("verdict.admin"))
                                        .then(Commands.literal("disable").executes(this::disableVerdict))
                                        .then(Commands.literal("world")
                                                .then(Commands.argument("player", ArgumentTypes.player())
                                                        .executes(this::compareWorld)))
                                        .then(Commands.literal("grant")
                                                .then(Commands.argument("player", ArgumentTypes.player())
                                                        .then(Commands.argument("permission", StringArgumentType.word())
                                                                .executes(this::grant))))
                                        .build()));
        getLogger().warning("The arm swing test check is loaded. Never use this plugin on a real server");
    }

    /** Gives a permission until the player leaves, so no permission plugin is needed. */
    private int grant(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        Player player = context.getArgument("player", PlayerSelectorArgumentResolver.class)
                .resolve(context.getSource())
                .getFirst();
        String permission = StringArgumentType.getString(context, "permission");
        getPlugin(VerdictPlugin.class)
                .scheduler()
                .runForEntity(
                        player,
                        () -> {
                            player.addAttachment(this, permission, true);
                            getLogger().info("Granted " + permission + " to " + player.getName());
                        },
                        null);
        return Command.SINGLE_SUCCESS;
    }

    /** Stops Verdict while players are online, to see whether they get everything back. */
    private int disableVerdict(CommandContext<CommandSourceStack> context) {
        getServer().getPluginManager().disablePlugin(getPlugin(VerdictPlugin.class));
        return Command.SINGLE_SUCCESS;
    }

    private int compareWorld(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        Player player = context.getArgument("player", PlayerSelectorArgumentResolver.class)
                .resolve(context.getSource())
                .getFirst();
        VerdictPlugin verdict = getPlugin(VerdictPlugin.class);
        PlayerData data = verdict.players().get(player.getUniqueId());
        if (data == null) {
            getLogger().info("World of " + player.getName() + ": not tracked");
            return 0;
        }
        verdict.scheduler()
                .runForEntity(
                        player,
                        () -> getLogger()
                                .info("World of " + player.getName() + ": "
                                        + WorldComparison.compare(player, data.client(), CHUNK_RADIUS)),
                        null);
        return Command.SINGLE_SUCCESS;
    }
}
