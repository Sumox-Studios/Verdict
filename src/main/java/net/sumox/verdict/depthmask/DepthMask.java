package net.sumox.verdict.depthmask;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.channel.ChannelHelper;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.sumox.verdict.client.ClientConnection;
import net.sumox.verdict.world.SectionCache;
import net.sumox.verdict.world.SharedCache;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/**
 * Hides everything below a height from players who are above it, so ESP, freecam and xray only show solid deepslate.
 *
 * <p>Holds what all players share. See {@link MaskSession} for the work per player.
 */
public final class DepthMask {
    private static final int MAX_THREADS = 4;
    private static final long SHOW_ALL_SECONDS = 5;

    private final Map<User, MaskSession> sessions = new ConcurrentHashMap<>();
    private final SectionCache sections;
    private final SharedCache<LightLayer> lights = new SharedCache<>();
    private final SectionBudget budget = new SectionBudget();
    private final MaskStats stats = new MaskStats();
    private final ComponentLogger logger;
    private final ExecutorService searcher = Executors.newFixedThreadPool(
            Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, MAX_THREADS),
            Thread.ofPlatform().daemon().name("Verdict Depth Mask ", 0).factory());
    private @Nullable BlockTraits traits;
    private volatile Rules rules;

    public DepthMask(SectionCache sections, ComponentLogger logger) {
        this.sections = sections;
        this.logger = logger;
        // Nothing is hidden before the settings are loaded.
        this.rules = hideNothing();
    }

    private static Rules hideNothing() {
        IntPredicate nothing = state -> false;
        return new Rules(DepthMaskSettings.OFF, FakeSection.uniform(0), 0, nothing, new SectionGraph(nothing));
    }

    /**
     * The settings together with everything that depends on them.
     *
     * @param settings the settings
     * @param filler what is shown instead of a hidden section
     * @param bedrock the bedrock state
     * @param opaque which blocks nobody can see through
     * @param graph finds out which sides of a section see each other
     */
    record Rules(DepthMaskSettings settings, FakeSection filler, int bedrock, IntPredicate opaque, SectionGraph graph) {
        boolean hidesTheSame(Rules other) {
            return settings.hidesTheSame(other.settings);
        }
    }

    // Settings

    /** Takes over new settings. Can run on any thread. */
    public synchronized void apply(DepthMaskSettings settings) {
        BlockTraits blocks = traits;
        if (blocks == null) {
            blocks = BlockTraits.load(
                    PacketEvents.getAPI().getServerManager().getVersion().toClientVersion());
            traits = blocks;
        }
        Rules loaded = new Rules(
                settings,
                FakeSection.uniform(fakeState(settings.fakeBlock(), blocks)),
                stateOf(Material.BEDROCK.createBlockData().getAsString()),
                blocks::isOpaque,
                new SectionGraph(blocks::isOpaque));
        rules = loaded;
        long now = System.nanoTime();
        sessions.values().forEach(session -> run(session, () -> session.applyRules(loaded, now)));
    }

    private int fakeState(String block, BlockTraits blocks) {
        try {
            int state = stateOf(block);
            if (blocks.isOpaque(state)) {
                return state;
            }
            logger.warn("Depth Mask needs a solid fake-block, so it uses deepslate instead of {}", block);
        } catch (IllegalArgumentException e) {
            logger.warn("Unknown fake-block {}, so Depth Mask uses deepslate", block, e);
        }
        return stateOf(DepthMaskSettings.DEFAULTS.fakeBlock());
    }

    private static int stateOf(String block) {
        return SpigotConversionUtil.fromBukkitBlockData(Bukkit.createBlockData(block))
                .getGlobalId();
    }

    // Players

    /**
     * Handles a packet that is about to be sent, before Verdict records what the client knows. Must run on the
     * connection's network thread, while holding the monitor of its state.
     */
    public void send(PacketType.Play.Server type, PacketSendEvent event, ClientConnection connection, long now) {
        User user = connection.user();
        MaskSession session = sessions.get(user);
        if (session == null) {
            if (type != PacketType.Play.Server.JOIN_GAME && type != PacketType.Play.Server.RESPAWN) {
                // Verdict was enabled after this player joined, and doesn't know what the client has.
                return;
            }
            session = new MaskSession(connection, this);
            sessions.put(user, session);
            if (!ChannelHelper.isOpen(user.getChannel())) {
                // It closed in the meantime, so nothing would remove it later.
                sessions.remove(user);
            }
        }
        session.handle(type, event, now);
    }

    /** Must be called every tick on the thread that owns the player. */
    public void tick(Player player, ClientConnection connection, long now) {
        MaskSession session = sessions.get(connection.user());
        if (session != null) {
            PlayerView view = PlayerView.capture(player, now);
            run(session, () -> session.tick(view, System.nanoTime()));
            if (session.takePreviewEnded()) {
                player.sendMessage(Component.text("The Depth Mask preview is over", NamedTextColor.YELLOW));
            }
        }
    }

    public void remove(User user) {
        sessions.remove(user);
    }

    /** Shows everything to everyone, waits until that is sent, and stops. */
    public void close() {
        // Someone who changes worlds while this waits must not start hiding things again.
        rules = hideNothing();
        searcher.shutdownNow();
        CountDownLatch left = new CountDownLatch(sessions.size());
        sessions.values()
                .forEach(session -> run(session, () -> {
                    try {
                        session.showAll(System.nanoTime());
                    } finally {
                        left.countDown();
                    }
                }));
        try {
            if (!left.await(SHOW_ALL_SECONDS, TimeUnit.SECONDS)) {
                logger.warn("Depth Mask could not show everything to every player in time");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        sessions.clear();
    }

    /** Runs something for one player on its network thread, in order with the packets. */
    private static void run(MaskSession session, Runnable action) {
        ClientConnection connection = session.connection();
        ChannelHelper.runInEventLoop(connection.user().getChannel(), () -> {
            synchronized (connection.state()) {
                action.run();
            }
        });
    }

    // Commands

    /**
     * Turns the preview of a player on or off.
     *
     * @param result gets whether the preview is on now, or null if it isn't possible here
     */
    public void togglePreview(User user, Consumer<@Nullable Boolean> result) {
        MaskSession session = sessions.get(user);
        if (session == null) {
            result.accept(null);
            return;
        }
        run(session, () -> {
            boolean on = !session.isPreview();
            result.accept(session.setPreview(on) ? on : null);
        });
    }

    /** What is hidden from a player, or null if Depth Mask doesn't know the player. */
    public @Nullable MaskReport report(User user) {
        MaskSession session = sessions.get(user);
        if (session == null) {
            return null;
        }
        synchronized (session.connection().state()) {
            return session.report();
        }
    }

    public Iterable<User> users() {
        return sessions.keySet();
    }

    public DepthMaskSettings settings() {
        return rules.settings();
    }

    public MaskStats stats() {
        return stats;
    }

    // For the tests, which have no server

    void useRules(Rules newRules) {
        rules = newRules;
    }

    MaskSession sessionFor(ClientConnection connection) {
        return sessions.computeIfAbsent(connection.user(), user -> new MaskSession(connection, this));
    }

    // For the sessions

    Rules rules() {
        return rules;
    }

    SectionCache sections() {
        return sections;
    }

    SharedCache<LightLayer> lights() {
        return lights;
    }

    SectionBudget budget() {
        return budget;
    }

    /** Looks for openings on another thread. Returns false if that isn't possible anymore. */
    boolean search(Runnable task) {
        try {
            searcher.execute(task);
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }

    void reportFailure(String player, RuntimeException e) {
        stats.failed();
        logger.error("Depth Mask failed for {}, who sees everything until the next world change", player, e);
    }
}
