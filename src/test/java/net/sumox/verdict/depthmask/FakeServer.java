package net.sumox.verdict.depthmask;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.injector.ChannelInjector;
import com.github.retrooper.packetevents.manager.player.PlayerManager;
import com.github.retrooper.packetevents.manager.protocol.ProtocolManager;
import com.github.retrooper.packetevents.manager.server.ServerManager;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.NettyManager;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.util.EventCreationUtil;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import io.github.retrooper.packetevents.impl.netty.NettyManagerImpl;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntPredicate;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.sumox.verdict.client.ClientConnection;
import net.sumox.verdict.client.ClientConnections;
import net.sumox.verdict.client.PacketTracker;

/** Sends packets through Depth Mask and records what really leaves the server. Needs no Minecraft server. */
final class FakeServer {
    static final int STONE = 1;
    static final int DEEPSLATE = 100;
    static final int BEDROCK = 101;
    static final int DIAMONDS = 102;
    static final int SPAWNER = 103;
    static final int OWN_ID = 7;
    static final long SECOND = 1_000_000_000;

    private static final IntPredicate OPAQUE = state -> state > 0 && state != SPAWNER;
    private static ServerVersion version = ServerVersion.V_26_2;
    private static final List<Sent> OUTBOX = new ArrayList<>();

    private final EmbeddedChannel channel = new EmbeddedChannel();
    private final DepthMask depthMask;
    private final FakeClient client = new FakeClient();
    private final ClientConnections connections = new ClientConnections();
    private final PacketTracker tracker = new PacketTracker(connections.sectionCache());
    private final User user;
    private final ClientConnection connection;
    private long now = System.nanoTime();

    static {
        PacketEvents.setAPI(new FakeApi());
    }

    FakeServer(ServerVersion serverVersion, DepthMaskSettings settings) {
        version = serverVersion;
        OUTBOX.clear();
        user = new User(
                channel, ConnectionState.PLAY, version.toClientVersion(), new UserProfile(UUID.randomUUID(), "Tester"));
        connection = connections.getOrCreate(user, OWN_ID);
        depthMask = new DepthMask(connections.sectionCache(), ComponentLogger.logger("test"));
        depthMask.useRules(new DepthMask.Rules(
                settings, FakeSection.uniform(DEEPSLATE), BEDROCK, OPAQUE, new SectionGraph(OPAQUE)));
    }

    static DepthMaskSettings settings() {
        return new DepthMaskSettings(
                true,
                Set.of("minecraft:overworld"),
                0,
                24,
                32,
                Duration.ofSeconds(10),
                "minecraft:deepslate",
                true,
                true,
                0,
                0,
                32,
                400);
    }

    /** A packet the way it leaves the server, without its ID. */
    record Sent(PacketType.Play.Server type, byte[] body) {}

    /** Joins the overworld at a height. */
    FakeServer join(double y) {
        enter("minecraft:overworld");
        teleport(8.5, y, 8.5);
        return this;
    }

    void enter(String world) {
        // The wrappers of these packets need registries, so this starts the session directly.
        MaskSession session = session();
        synchronized (connection.state()) {
            session.enterWorld(world, now);
        }
        client.enterWorld();
    }

    void close() {
        depthMask.close();
        deliver();
    }

    MaskSession session() {
        return depthMask.sessionFor(connection);
    }

    void teleport(double x, double y, double z) {
        ByteWriter body = new ByteWriter(64).writeVarInt(1);
        doubles(body, x, y, z, 0, 0, 0);
        send(
                PacketType.Play.Server.PLAYER_POSITION_AND_LOOK,
                body.writeInt(0).writeInt(0).writeInt(0));
    }

    static ByteWriter doubles(ByteWriter writer, double... values) {
        for (double value : values) {
            writer.writeLong(Double.doubleToLongBits(value));
        }
        return writer;
    }

    void send(PacketType.Play.Server type, ByteWriter body) {
        PacketSendEvent event;
        try {
            event = createEvent(type, body.toByteArray());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        synchronized (connection.state()) {
            depthMask.send(type, event, connection, now);
            if (!event.isCancelled()) {
                tracker.send(event, connection, now);
                ByteBuf buffer = (ByteBuf) event.getByteBuf();
                byte[] sent = new byte[buffer.readableBytes()];
                buffer.readBytes(sent);
                OUTBOX.add(new Sent(type, sent));
            }
        }
        deliver();
    }

    private PacketSendEvent createEvent(PacketType.Play.Server type, byte[] body) throws Exception {
        ByteBuf withId = Unpooled.buffer();
        int id = type.getId(version.toClientVersion());
        while ((id & ~0x7F) != 0) {
            withId.writeByte(id & 0x7F | 0x80);
            id >>>= 7;
        }
        withId.writeByte(id).writeBytes(body);
        return EventCreationUtil.createSendEvent(channel, user, null, withId, false);
    }

    /** Runs a server tick with the player at a height, and waits for the search for openings. */
    void tick(double x, double y, double z, double fallSpeed, boolean bypass) {
        now += SECOND / 20;
        synchronized (connection.state()) {
            session().tick(new PlayerView(now, x, y, z, 1.62, fallSpeed, 0, bypass), now);
        }
        deliver();
    }

    void ticks(int count, double y) {
        for (int i = 0; i < count; i++) {
            tick(8.5, y, 8.5, 0, false);
        }
    }

    /** Lets another thread look for openings, and applies the result. */
    void finishSearch(double y) throws InterruptedException {
        ticks(6, y);
        Thread.sleep(200);
        channel.runPendingTasks();
        ticks(6, y);
    }

    private void deliver() {
        OUTBOX.forEach(client::receive);
        OUTBOX.clear();
    }

    /** Collects what is written without listeners. */
    private static final class FakeProtocol implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getName().equals("writePacketSilently") && args[1] instanceof PacketWrapper<?> wrapper) {
                ByteBuf buffer = Unpooled.buffer();
                wrapper.setBuffer(buffer);
                wrapper.write();
                byte[] body = new byte[buffer.readableBytes()];
                buffer.readBytes(body);
                OUTBOX.add(new Sent(
                        (PacketType.Play.Server) wrapper.getPacketTypeData().getPacketType(), body));
                return null;
            }
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            throw new UnsupportedOperationException(method.getName());
        }
    }

    private static final class FakeApi extends PacketEventsAPI<Object> {
        private final NettyManager netty = new NettyManagerImpl();
        private final ProtocolManager protocol = (ProtocolManager) Proxy.newProxyInstance(
                FakeServer.class.getClassLoader(), new Class<?>[] {ProtocolManager.class}, new FakeProtocol());

        @Override
        public boolean isLoaded() {
            return true;
        }

        @Override
        public void init() {}

        @Override
        public boolean isInitialized() {
            return true;
        }

        @Override
        public boolean isTerminated() {
            return false;
        }

        @Override
        public Object getPlugin() {
            return this;
        }

        @Override
        public ServerManager getServerManager() {
            return () -> version;
        }

        @Override
        public ProtocolManager getProtocolManager() {
            return protocol;
        }

        @Override
        public PlayerManager getPlayerManager() {
            throw new UnsupportedOperationException();
        }

        @Override
        public NettyManager getNettyManager() {
            return netty;
        }

        @Override
        public ChannelInjector getInjector() {
            throw new UnsupportedOperationException();
        }
    }

    FakeClient client() {
        return client;
    }

    long now() {
        return now;
    }
}
