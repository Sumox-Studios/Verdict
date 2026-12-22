package net.sumox.verdict.testplugin;

import com.mojang.brigadier.Command;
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
                                        .then(Commands.literal("world")
                                                .then(Commands.argument("player", ArgumentTypes.player())
                                                        .executes(this::compareWorld)))
                                        .build()));
        getLogger().warning("The arm swing test check is loaded. Never use this plugin on a real server");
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
