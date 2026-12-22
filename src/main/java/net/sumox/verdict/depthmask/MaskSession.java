package net.sumox.verdict.depthmask;

import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.channel.ChannelHelper;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.teleport.RelativeFlag;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntitySoundEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerJoinGame;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerParticle;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerPositionAndLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerRespawn;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSoundEffect;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import net.sumox.verdict.client.ClientConnection;
import net.sumox.verdict.client.ClientState;
import net.sumox.verdict.client.Movement;
import net.sumox.verdict.depthmask.OpeningFinder.Point;
import net.sumox.verdict.depthmask.OpeningFinder.SectionPosition;
import net.sumox.verdict.world.BlockSection;
import net.sumox.verdict.world.Blocks;
import net.sumox.verdict.world.ChunkView;
import org.jspecify.annotations.Nullable;

/**
 * Hides what is below the limit from one player, and shows it when the player gets close.
 *
 * <p>Everything the server sends about the hidden part is remembered here, and only the client doesn't get it. Showing
 * it means sending what was remembered, so the real world is never read. Packets are only sent on the connection's
 * network thread, which keeps them in order: a block that changes while its section is shown is either part of the
 * section already or sent after it.
 *
 * <p>All access must hold the monitor of the connection's {@link ClientState}, unless a method says otherwise.
 */
final class MaskSession {
    private static final long TICK_NANOS = 50_000_000;
    /** How long the client may take to show something, on top of the ping. */
    private static final double REACTION_TICKS = 10;

    private static final double MAX_LEAD_TICKS = 40;
    /** Sections this close to a low player are sent at once, no matter what the limits say. */
    private static final int URGENT_CHUNKS = 2;
    /** A shorter teleport is only a correction, not a new place. */
    private static final double SAME_PLACE = 32;
    /** How far the client's own position may be from what the server knows. */
    private static final double MAX_POSITION_LEAD = 10;

    /**
     * The client applies light in small steps, so new light must not come too early. The second one is for reveals
     * that took a while.
     */
    private static final long LIGHT_REFRESH_NANOS = 4 * TICK_NANOS;

    private static final long LAST_LIGHT_REFRESH_NANOS = 20 * TICK_NANOS;

    /** Higher than any squared distance to a chunk the client can have. */
    private static final double HIDE_ORDER = 1e9;

    private static final int PEARL_MARGIN = 8;
    private static final long SEARCH_NANOS = 5 * TICK_NANOS;
    private static final double SEARCH_DISTANCE = 0.5;
    /** Openings in chunks this close are searched more often than the others. */
    private static final int CLOSE_CHUNKS = 4;

    private static final long FAR_SEARCH_NANOS = 20 * TICK_NANOS;
    private static final double FAR_SEARCH_DISTANCE = 4;
    /** Someone who flies this far doesn't wait for the next regular search. */
    private static final double FAR_SEARCH_NOW_DISTANCE = 8;

    private static final int MOVEMENT_SAMPLES = 5;
    private static final int MAX_SEEN_LATER = 4096;

    // World events with a sound that players can hear from far away.
    private static final int FIRST_SOUND_EVENT = 1000;
    private static final int LAST_SOUND_EVENT = 1999;
    private static final int BLOCK_BROKEN = 2001;
    private static final int POTION_BROKEN = 2002;
    private static final int INSTANT_POTION_BROKEN = 2007;
    private static final int EXPLOSION_SIZE_AT = 3 * Double.BYTES;

    private final ClientConnection connection;
    private final DepthMask owner;
    private final LightFormat lightFormat = LightFormat.ofServer();
    private final Map<Long, MaskedChunk> chunks = new HashMap<>();
    private final EntityMemory entities = new EntityMemory(this::isHidden, this::send);
    private DepthTrigger trigger = new DepthTrigger();
    private DepthMask.Rules rules;

    // Whether anything is hidden in this world.
    private boolean active;
    private boolean positionKnown;
    private boolean failed;
    private boolean preview;
    // Read by the region thread, everything else belongs to the network thread.
    private final AtomicBoolean previewEnded = new AtomicBoolean();
    private @Nullable PlayerView view;
    // The newest ones, to see how fast the player really moves.
    private final Deque<PlayerView> recentViews = new ArrayDeque<>();
    // Stays the same in the next world, where the first chunks come before the next view.
    private boolean bypass;
    private long movedAt;
    private double x;
    private double y;
    private double z;
    private float yaw;

    private boolean searching;
    // Whether the openings are known. Until then, nothing that the player can see already may be hidden.
    private boolean viewSearched;
    private boolean blocksChanged;
    private boolean closeBlocksChanged;
    // Tells a result that is still wanted from one for the previous world.
    private int searches;
    private long searchedAt;
    private long lastLightRefreshAt;
    private @Nullable Point searchedFrom;
    private long farSearchedAt;
    private @Nullable Point farSearchedFrom;
    private Set<SectionPosition> visible = Set.of();
    private Set<SectionPosition> farVisible = Set.of();
    // What is visible in chunks that didn't arrive yet, and until when.
    private final Map<SectionPosition, Long> seenLater = new HashMap<>();

    private long revealStartedAt = -1;
    private long lastRevealNanos = -1;
    private int lastRevealSections;
    private int revealSections;

    MaskSession(ClientConnection connection, DepthMask owner) {
        this.connection = connection;
        this.owner = owner;
        this.rules = owner.rules();
    }

    ClientConnection connection() {
        return connection;
    }

    // Outgoing packets

    /** Handles a packet before it is sent. Can change or cancel it. */
    void handle(PacketType.Play.Server type, PacketSendEvent event, long now) {
        try {
            if (type == PacketType.Play.Server.JOIN_GAME) {
                enterWorld(RawPacket.read(event, WrapperPlayServerJoinGame::new).getWorldName(), now);
            } else if (type == PacketType.Play.Server.RESPAWN) {
                enterWorld(
                        RawPacket.read(event, WrapperPlayServerRespawn::new)
                                .getWorldName()
                                .orElse(""),
                        now);
            } else if (active && !handleActive(type, event, now)) {
                event.setCancelled(true);
            }
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** Shows everything from now on, because hiding the wrong thing is worse than hiding nothing. */
    private void fail(RuntimeException e) {
        if (!failed) {
            failed = true;
            owner.reportFailure(connection.user().getName(), e);
        }
    }

    void enterWorld(String world, long now) {
        rules = owner.rules();
        chunks.clear();
        entities.clear();
        trigger = new DepthTrigger();
        active = rules.settings().enabled() && rules.settings().worlds().contains(world);
        positionKnown = false;
        failed = false;
        endPreview();
        view = null;
        movedAt = now;
        forgetSearch();
        seenLater.clear();
        recentViews.clear();
        searchedAt = now - SEARCH_NANOS;
        searchedFrom = null;
        farSearchedFrom = null;
        visible = Set.of();
        farVisible = Set.of();
        revealStartedAt = -1;
    }

    /** Returns whether the client may get the packet. */
    private boolean handleActive(PacketType.Play.Server type, PacketSendEvent event, long now) {
        switch (type) {
            case PLAYER_POSITION_AND_LOOK -> {
                teleport(RawPacket.read(event, WrapperPlayServerPlayerPositionAndLook::new), now);
                return true;
            }
            case CHUNK_DATA -> {
                chunk(event, now);
                return true;
            }
            case UNLOAD_CHUNK -> {
                // The two numbers are in the opposite order here.
                ByteReader reader = new ByteReader(RawPacket.read(event));
                int chunkZ = reader.readInt();
                chunks.remove(MaskedChunk.key(reader.readInt(), chunkZ));
                return true;
            }
            case UPDATE_LIGHT -> {
                return light(event);
            }
            case BLOCK_CHANGE,
                    MULTI_BLOCK_CHANGE,
                    BLOCK_ENTITY_DATA,
                    BLOCK_ACTION,
                    ADD_TRANSIENT_BLOCK,
                    BLOCK_BREAK_ANIMATION -> {
                return block(type, new ByteReader(RawPacket.read(event)));
            }
            case EFFECT, PARTICLE, EXPLOSION -> {
                return effect(type, event);
            }
            case ENTITY_SOUND_EFFECT -> {
                return entitySound(event);
            }
            case SPAWN_ENTITY,
                    DESTROY_ENTITIES,
                    ENTITY_RELATIVE_MOVE,
                    ENTITY_RELATIVE_MOVE_AND_ROTATION,
                    ENTITY_ROTATION,
                    ENTITY_HEAD_LOOK,
                    ENTITY_POSITION_SYNC,
                    ENTITY_TELEPORT,
                    MOVE_MINECART,
                    ENTITY_VELOCITY,
                    ADD_ENTITY_MOTION,
                    SET_PASSENGERS,
                    ATTACH_ENTITY,
                    ENTITY_METADATA,
                    ENTITY_EQUIPMENT,
                    UPDATE_ATTRIBUTES,
                    ENTITY_EFFECT,
                    REMOVE_ENTITY_EFFECT,
                    ENTITY_ANIMATION,
                    SWING_ANIMATION,
                    ENTITY_STATUS,
                    HURT_ANIMATION,
                    DAMAGE_EVENT,
                    COLLECT_ITEM,
                    PROJECTILE_POWER -> {
                return entities.handle(type, event, connection.state().entityId());
            }
            default -> {
                return true;
            }
        }
    }

    private void teleport(WrapperPlayServerPlayerPositionAndLook packet, long now) {
        Movement movement = connection.state().movement();
        RelativeFlag flags = packet.getRelativeFlags();
        double toX = packet.getX() + (flags.has(RelativeFlag.X) ? movement.x() : 0);
        double toY = packet.getY() + (flags.has(RelativeFlag.Y) ? movement.y() : 0);
        double toZ = packet.getZ() + (flags.has(RelativeFlag.Z) ? movement.z() : 0);
        double dx = toX - x;
        double dy = toY - y;
        double dz = toZ - z;
        boolean samePlace = positionKnown && dx * dx + dy * dy + dz * dz < SAME_PLACE * SAME_PLACE;
        x = toX;
        y = toY;
        z = toZ;
        movedAt = now;
        positionKnown = true;
        recentViews.clear();
        if (samePlace) {
            trigger.update(toY, rules.settings(), now);
        } else {
            trigger.arrive(toY, rules.settings());
        }
        if (trigger.isLow()) {
            // Goes out before the teleport, so the player never sees or touches a hidden block there.
            sendPending(now, true);
        }
    }

    private void chunk(PacketSendEvent event, long now) {
        ChunkRewriter packet = new ChunkRewriter(RawPacket.read(event), lightFormat, owner.sections(), owner.lights());
        int minY = connection.user().getDimensionType().getMinY();
        int hideable = Math.clamp(
                rules.settings().hideBelowY() - minY >> 4,
                0,
                Math.min(packet.sections().length, MaskedChunk.MAX_HIDDEN_SECTIONS));
        MaskedChunk chunk = new MaskedChunk(
                packet.chunkX(),
                packet.chunkZ(),
                new ChunkView(minY, packet.sections()),
                hideable,
                rules.filler(),
                rules.bedrock(),
                owner.sections(),
                now);
        packet.blockEntities().forEach((key, data) -> {
            if (key >> 8 < rules.settings().hideBelowY()) {
                chunk.blockEntities().put(key, data);
            }
        });
        chunk.storeLight(packet.light());
        MaskedChunk old = chunks.put(MaskedChunk.key(chunk.chunkX(), chunk.chunkZ()), chunk);
        if (old != null) {
            chunk.copySeen(old);
        }
        for (int section = 0; section < hideable; section++) {
            Long until = seenLater.remove(
                    new SectionPosition(chunk.chunkX(), (chunk.minY() >> 4) + section, chunk.chunkZ()));
            if (until != null) {
                chunk.markSeen(section, until);
            }
        }
        blocksChanged = true;
        entities.markChanged();
        if (mayHide()) {
            if (rules.settings().openings() && !preview) {
                findOpenings(chunk, now);
            }
            for (int section = 0; section < hideable; section++) {
                if (!mayShow(chunk, section, now)) {
                    chunk.mask(section);
                }
            }
        }
        if (chunk.masked() != 0) {
            RawPacket.replace(event, packet.write(chunk));
        }
    }

    /** Looks through the openings of a new chunk right away, so it doesn't change after the player has seen it. */
    private void findOpenings(MaskedChunk chunk, long now) {
        Map<Long, Column> columns = new HashMap<>();
        chunks.forEach((key, known) -> {
            // Lines can only go through chunks between the player and this one.
            if (isBetween(known.chunkX(), floor(x) >> 4, chunk.chunkX())
                    && isBetween(known.chunkZ(), floor(z) >> 4, chunk.chunkZ())) {
                columns.put(key, known.column());
            }
        });
        OpeningFinder finder = finder(columns);
        // The next search finds out whether it stays visible.
        long until = now + rules.settings().remaskDelay().toNanos();
        finder.findThrough(chunk.column(), finder.cameras(eyes())).forEach(position -> markSeen(position, until));
    }

    private static boolean isBetween(int value, int a, int b) {
        return value >= Math.min(a, b) - 1 && value <= Math.max(a, b) + 1;
    }

    private boolean light(PacketSendEvent event) {
        ByteReader reader = new ByteReader(RawPacket.read(event));
        int chunkX = reader.readVarInt();
        int chunkZ = reader.readVarInt();
        MaskedChunk chunk = chunks.get(MaskedChunk.key(chunkX, chunkZ));
        if (chunk == null) {
            return true;
        }
        LightData light = LightData.read(reader, lightFormat, owner.lights());
        chunk.storeLight(light);
        if (chunk.masked() == 0) {
            return true;
        }
        for (int i = 0; i < light.size(); i++) {
            if (chunk.isLightMasked(i)) {
                light.set(i, null, null);
            }
        }
        if (light.isBlank()) {
            return false;
        }
        ByteWriter writer = new ByteWriter(4096).writeVarInt(chunkX).writeVarInt(chunkZ);
        light.write(writer, lightFormat);
        RawPacket.replace(event, writer.toByteArray());
        return true;
    }

    private boolean block(PacketType.Play.Server type, ByteReader reader) {
        if (type == PacketType.Play.Server.MULTI_BLOCK_CHANGE) {
            long section = reader.readLong();
            int blockX = (int) (section >> 42) << 4;
            int blockY = (int) (section << 44 >> 44) << 4;
            int blockZ = (int) (section << 22 >> 42) << 4;
            MaskedChunk chunk = chunks.get(MaskedChunk.key(blockX >> 4, blockZ >> 4));
            if (chunk == null) {
                return true;
            }
            int count = reader.readCount();
            for (int i = 0; i < count; i++) {
                long block = reader.readVarLong();
                setBlock(
                        chunk,
                        blockX | (int) (block >> 8 & 15),
                        blockY | (int) (block & 15),
                        blockZ | (int) (block >> 4 & 15),
                        (int) (block >>> 12));
            }
            return !chunk.isMaskedAt(blockY);
        }
        if (type == PacketType.Play.Server.BLOCK_BREAK_ANIMATION) {
            reader.readVarInt();
        }
        long position = reader.readLong();
        int blockX = (int) (position >> 38);
        int blockY = (int) (position << 52 >> 52);
        int blockZ = (int) (position << 26 >> 38);
        MaskedChunk chunk = chunks.get(MaskedChunk.key(blockX >> 4, blockZ >> 4));
        if (chunk == null) {
            return true;
        }
        if (type == PacketType.Play.Server.BLOCK_CHANGE) {
            setBlock(chunk, blockX, blockY, blockZ, reader.readVarInt());
        } else if (type == PacketType.Play.Server.BLOCK_ENTITY_DATA
                && blockY < rules.settings().hideBelowY()) {
            int blockEntity = reader.readVarInt();
            byte[] nbt = reader.readBytes(reader.remaining());
            chunk.blockEntities().put(MaskedChunk.key(blockX, blockY, blockZ), new HiddenBlockEntity(blockEntity, nbt));
        }
        return !chunk.isMaskedAt(blockY);
    }

    private void setBlock(MaskedChunk chunk, int blockX, int blockY, int blockZ, int state) {
        int old = chunk.setBlock(blockX, blockY, blockZ, state);
        if (rules.opaque().test(old) != rules.opaque().test(state)) {
            // Other changes can't open or close a view.
            blocksChanged = true;
            closeBlocksChanged |= distance(chunk) <= CLOSE_CHUNKS;
        }
    }

    private boolean effect(PacketType.Play.Server type, PacketSendEvent event) {
        if (type == PacketType.Play.Server.PARTICLE) {
            Vector3d position =
                    RawPacket.read(event, WrapperPlayServerParticle::new).getPosition();
            return !isHidden(position.getX(), position.getY(), position.getZ(), 0);
        }
        byte[] body = RawPacket.read(event);
        ByteReader reader = new ByteReader(body);
        if (type == PacketType.Play.Server.EXPLOSION) {
            if (isHidden(
                    Double.longBitsToDouble(reader.readLong()),
                    Double.longBitsToDouble(reader.readLong()),
                    Double.longBitsToDouble(reader.readLong()),
                    0)) {
                // Keeps the sound and the push, without the size and how many blocks it destroyed.
                RawPacket.replace(
                        event,
                        new ByteWriter(body.length)
                                .writeBytes(body, 0, EXPLOSION_SIZE_AT)
                                .writeInt(0)
                                .writeInt(0)
                                .writeBytes(body, EXPLOSION_SIZE_AT + 2 * Integer.BYTES, body.length)
                                .toByteArray());
            }
            return true;
        }
        int effect = reader.readInt();
        long position = reader.readLong();
        reader.skipInt();
        boolean global = reader.readByte() != 0;
        if (global || !isHidden(position >> 38, position << 52 >> 52, position << 26 >> 38, 0)) {
            return true;
        }
        if (effect == BLOCK_BROKEN) {
            // The sound of a broken block is part of this, but the block itself is a secret.
            RawPacket.replace(
                    event,
                    new ByteWriter(body.length)
                            .writeInt(effect)
                            .writeLong(position)
                            .writeInt(rules.filler().filler())
                            .writeByte(0)
                            .toByteArray());
            return true;
        }
        return effect >= FIRST_SOUND_EVENT && effect <= LAST_SOUND_EVENT
                || effect == POTION_BROKEN
                || effect == INSTANT_POTION_BROKEN;
    }

    /** The client can't play the sound of an entity it doesn't know, so this plays it at the same place instead. */
    private boolean entitySound(PacketSendEvent event) {
        WrapperPlayServerEntitySoundEffect packet = RawPacket.read(event, WrapperPlayServerEntitySoundEffect::new);
        Vector3d position = entities.hiddenPosition(packet.getEntityId());
        if (position == null) {
            return true;
        }
        user().writePacketSilently(new WrapperPlayServerSoundEffect(
                packet.getSound(),
                packet.getSoundCategory(),
                position,
                packet.getVolume(),
                packet.getPitch(),
                packet.getSeed()));
        return false;
    }

    // Rules

    /** Whether hiding is on for this player at all. */
    private boolean mayHide() {
        if (!active || !positionKnown || failed) {
            return false;
        }
        if (preview) {
            return true;
        }
        return connection.state().gameMode().latest() != GameMode.SPECTATOR && !bypass;
    }

    private boolean mayShow(MaskedChunk chunk, int section, long now) {
        if (!mayHide()) {
            return true;
        }
        if (trigger.isLow()) {
            int radius = rules.settings().revealRadius();
            // A chunk that is shown already may be a bit further away, so walking around doesn't toggle it.
            return radius == 0 || distance(chunk) <= (chunk.isMasked(section) ? radius : radius + 1);
        }
        return rules.settings().openings() && !preview && chunk.isSeen(section, now);
    }

    private int distance(MaskedChunk chunk) {
        return Math.max(Math.abs(chunk.chunkX() - (floor(x) >> 4)), Math.abs(chunk.chunkZ() - (floor(z) >> 4)));
    }

    private boolean isHidden(double atX, double atY, double atZ, double height) {
        if (!rules.settings().hideEntities() && height > 0
                || atY >= rules.settings().hideBelowY()) {
            return false;
        }
        MaskedChunk chunk = chunks.get(MaskedChunk.key(floor(atX) >> 4, floor(atZ) >> 4));
        if (chunk == null) {
            return mayHide()
                    && !trigger.isLow()
                    && atY + height < rules.settings().hideBelowY();
        }
        return chunk.isMaskedAt(floor(atY)) && chunk.isMaskedAt(floor(atY + height));
    }

    // Every tick

    /** Runs once per tick on the network thread. */
    void tick(PlayerView latest, long now) {
        if (!active) {
            return;
        }
        try {
            update(latest, now);
            if (!needsOpenings()) {
                forgetSearch();
            }
            sendPending(now, false);
            refreshLight(now);
            entities.setOwnVehicle(connection.state().vehicle().latest());
            entities.update();
            user().flushPackets();
            if (needsOpenings()) {
                search(now);
            }
        } catch (RuntimeException e) {
            if (failed) {
                // Showing everything failed too, so stop touching this connection.
                active = false;
            }
            fail(e);
        }
    }

    /** Whether the player is above, and everything that is visible through openings must stay visible. */
    private boolean needsOpenings() {
        return mayHide() && !trigger.isLow() && rules.settings().openings() && !preview;
    }

    private void forgetSearch() {
        viewSearched = false;
        searching = false;
        searches++;
    }

    private void update(PlayerView latest, long now) {
        if (latest.capturedAt() < movedAt || !positionKnown) {
            // From before a teleport.
            return;
        }
        view = latest;
        bypass = latest.bypass();
        recentViews.addLast(latest);
        if (recentViews.size() > MOVEMENT_SAMPLES + 1) {
            recentViews.removeFirst();
        }
        ClientState state = connection.state();
        Movement movement = state.movement();
        double height = latest.y();
        if (!state.teleports().isPending()) {
            // The client is a bit ahead of the server, but it could also lie.
            height = Math.min(height, Math.max(movement.y(), latest.y() - MAX_POSITION_LEAD));
        }
        x = latest.x();
        y = latest.y();
        z = latest.z();
        yaw = latest.yaw();
        double lowest = DepthTrigger.predict(height, fallSpeed(latest), leadTicks());
        lowest = Math.min(lowest, entities.lowestOwnPearl() - PEARL_MARGIN);
        if (trigger.update(lowest, rules.settings(), now) && preview) {
            endPreview();
        }
    }

    /**
     * How many blocks the player moves down per tick. The server doesn't always know the speed of a player, but it does
     * know the positions. The client's own positions could be a lie to see more.
     */
    private double fallSpeed(PlayerView latest) {
        PlayerView oldest = recentViews.getFirst();
        double ticks = Math.max(1, (double) (latest.capturedAt() - oldest.capturedAt()) / TICK_NANOS);
        return Math.max(latest.fallSpeed(), (oldest.y() - latest.y()) / ticks);
    }

    private double leadTicks() {
        long roundTrip = Math.max(0, connection.state().transactions().roundTripNanos());
        return Math.min(MAX_LEAD_TICKS, REACTION_TICKS + (double) roundTrip / TICK_NANOS);
    }

    private void endPreview() {
        if (preview) {
            preview = false;
            previewEnded.set(true);
        }
    }

    /** Changes that still have to be sent for one chunk. */
    private record Pending(MaskedChunk chunk, long show, long hide, double order) {}

    /** Sends what has to be shown or hidden, as far as the limits allow. */
    private void sendPending(long now, boolean onlyUrgent) {
        List<Pending> pending = new ArrayList<>();
        boolean mayHideNow = viewSearched || !needsOpenings();
        for (MaskedChunk chunk : chunks.values()) {
            long show = 0;
            long hide = 0;
            for (int section = 0; section < chunk.hideable(); section++) {
                boolean shown = mayShow(chunk, section, now);
                if (shown == chunk.isMasked(section) && (shown || mayHideNow)) {
                    show |= shown ? 1L << section : 0;
                    hide |= shown ? 0 : 1L << section;
                }
            }
            if (show != 0 || hide != 0) {
                pending.add(new Pending(chunk, show, hide, order(chunk, show != 0)));
            }
        }
        boolean revealing = pending.stream().anyMatch(change -> change.show() != 0);
        trackReveal(revealing, now);
        if (pending.isEmpty()) {
            return;
        }
        pending.sort(Comparator.comparingDouble(Pending::order));
        int left = onlyUrgent ? 0 : rules.settings().sectionsPerTick();
        for (Pending change : pending) {
            MaskedChunk chunk = change.chunk();
            int size = Long.bitCount(change.show() | change.hide());
            if (change.show() != 0 && trigger.isLow() && distance(chunk) <= URGENT_CHUNKS) {
                owner.budget().force(size);
            } else if (left <= 0 || owner.budget().take(size, totalLimit(change), now) == 0) {
                break;
            }
            left -= size;
            apply(chunk, change.show(), change.hide(), now);
        }
        trackReveal(revealing && isRevealing(now), now);
    }

    /** Hiding only gets half of the limit, so it never keeps other players from seeing something in time. */
    private int totalLimit(Pending change) {
        int total = rules.settings().totalSectionsPerTick();
        return change.show() != 0 ? total : Math.max(1, total / 2);
    }

    private boolean isRevealing(long now) {
        for (MaskedChunk chunk : chunks.values()) {
            for (int section = 0; section < chunk.hideable(); section++) {
                if (chunk.isMasked(section) && mayShow(chunk, section, now)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Measures how long it takes until everything is sent. */
    private void trackReveal(boolean revealing, long now) {
        if (revealing && revealStartedAt < 0) {
            revealStartedAt = now;
            revealSections = 0;
        } else if (!revealing && revealStartedAt >= 0) {
            lastRevealNanos = now - revealStartedAt;
            lastRevealSections = revealSections;
            revealStartedAt = -1;
            // Outdated light of chunks that came later can have replaced what the client calculated.
            lastLightRefreshAt = now + LAST_LIGHT_REFRESH_NANOS;
            if (trigger.isLow()) {
                owner.stats().revealed(lastRevealNanos);
            }
        }
    }

    /** What the player can touch first, then what is in view, then the rest. Hiding can always wait. */
    private double order(MaskedChunk chunk, boolean show) {
        double dx = (chunk.chunkX() << 4) + 8 - x;
        double dz = (chunk.chunkZ() << 4) + 8 - z;
        double distance = dx * dx + dz * dz;
        if (!show) {
            return HIDE_ORDER + distance;
        }
        if (distance(chunk) <= URGENT_CHUNKS) {
            return distance - HIDE_ORDER;
        }
        double angle = Math.toRadians(yaw);
        boolean inFront = dz * Math.cos(angle) - dx * Math.sin(angle) >= 0;
        return inFront ? distance : distance * 4 + 256;
    }

    private void apply(MaskedChunk chunk, long show, long hide, long now) {
        connection.beforeChange(now);
        send(PacketType.Play.Server.BUNDLE, new byte[0]);
        for (int section = 0; section < chunk.hideable(); section++) {
            if ((show & 1L << section) != 0) {
                BlockSection real = chunk.realSection(section);
                sendBlocks(chunk, section, chunk.fake(section).blocks(), real);
                chunk.unmask(section);
            } else if ((hide & 1L << section) != 0) {
                chunk.mask(section);
                sendBlocks(
                        chunk,
                        section,
                        chunk.realSection(section),
                        chunk.fake(section).blocks());
            }
        }
        LightData light = chunk.light(show, true);
        light.addAll(chunk.light(hide, false));
        if (!light.isBlank()) {
            ByteWriter writer = new ByteWriter(4096).writeVarInt(chunk.chunkX()).writeVarInt(chunk.chunkZ());
            light.write(writer, lightFormat);
            send(PacketType.Play.Server.UPDATE_LIGHT, writer.toByteArray());
        }
        if (show != 0) {
            chunk.blockEntities().forEach((key, blockEntity) -> {
                int blockY = key >> 8;
                if ((show & 1L << (blockY - chunk.minY() >> 4)) != 0) {
                    sendBlockEntity(chunk, key, blockY, blockEntity);
                }
            });
        }
        send(PacketType.Play.Server.BUNDLE, new byte[0]);
        if (show != 0) {
            chunk.planLightRefresh(now + LIGHT_REFRESH_NANOS);
        }
        entities.markChanged();
        revealSections += Long.bitCount(show);
        owner.stats().sent(Long.bitCount(show), Long.bitCount(hide));
    }

    /**
     * Changes blocks to something else and back within the same moment. The player can't see that, but the client
     * calculates the light around them again. It would overwrite the result if this came together with the old light.
     */
    private void refreshLight(long now) {
        if (lastLightRefreshAt != 0 && now >= lastLightRefreshAt) {
            lastLightRefreshAt = 0;
            chunks.values().forEach(chunk -> chunk.planLightRefresh(now));
        }
        for (MaskedChunk chunk : chunks.values()) {
            if (!chunk.needsLightRefresh(now)) {
                continue;
            }
            send(PacketType.Play.Server.BUNDLE, new byte[0]);
            chunk.takeLightRefresh().forEach((section, keys) -> {
                BlockSection real = chunk.realSection(section);
                int filler = chunk.fake(section).filler();
                ByteWriter other = new ByteWriter(keys.size() * 4);
                ByteWriter same = new ByteWriter(keys.size() * 4);
                for (int key : keys) {
                    int state = real.get(key & 0xFFF);
                    long place = (key & 15) << 8 | key & 0xF0 | key >> 8 & 15;
                    other.writeVarLong((long) (state == Blocks.AIR ? filler : Blocks.AIR) << 12 | place);
                    same.writeVarLong((long) state << 12 | place);
                }
                sendSection(chunk, section, keys.size(), other);
                sendSection(chunk, section, keys.size(), same);
                for (int key : keys) {
                    HiddenBlockEntity blockEntity = chunk.blockEntities().get(key);
                    if (blockEntity != null) {
                        sendBlockEntity(chunk, key, key >> 8, blockEntity);
                    }
                }
            });
            send(PacketType.Play.Server.BUNDLE, new byte[0]);
        }
    }

    private void sendBlocks(MaskedChunk chunk, int section, BlockSection from, BlockSection to) {
        ByteWriter blocks = new ByteWriter(4096);
        int count = 0;
        for (int i = 0; i < BlockSection.SIZE; i++) {
            int state = to.get(i);
            if (state != from.get(i) && state >= 0) {
                // The index is ordered by height first, and the packet has the height last.
                blocks.writeVarLong((long) state << 12 | (i & 15) << 8 | i & 0xF0 | i >> 8);
                count++;
            }
        }
        if (count == 0) {
            return;
        }
        sendSection(chunk, section, count, blocks);
        connection.state().world().sendSection(chunk.chunkX(), (chunk.minY() >> 4) + section, chunk.chunkZ(), to);
    }

    private void sendSection(MaskedChunk chunk, int section, int count, ByteWriter blocks) {
        int sectionY = (chunk.minY() >> 4) + section;
        byte[] changes = blocks.toByteArray();
        send(
                PacketType.Play.Server.MULTI_BLOCK_CHANGE,
                new ByteWriter(16 + changes.length)
                        .writeLong((chunk.chunkX() & 0x3FFFFFL) << 42
                                | (chunk.chunkZ() & 0x3FFFFFL) << 20
                                | sectionY & 0xFFFFFL)
                        .writeVarInt(count)
                        .writeBytes(changes)
                        .toByteArray());
    }

    private void sendBlockEntity(MaskedChunk chunk, int key, int blockY, HiddenBlockEntity blockEntity) {
        long blockX = chunk.chunkX() << 4 | key & 15;
        long blockZ = chunk.chunkZ() << 4 | key >> 4 & 15;
        send(
                PacketType.Play.Server.BLOCK_ENTITY_DATA,
                new ByteWriter(16 + blockEntity.nbt().length)
                        .writeLong((blockX & 0x3FFFFFF) << 38 | (blockZ & 0x3FFFFFF) << 12 | blockY & 0xFFF)
                        .writeVarInt(blockEntity.type())
                        .writeBytes(blockEntity.nbt())
                        .toByteArray());
    }

    private void send(PacketType.Play.Server type, byte[] body) {
        owner.stats().bytes(body.length);
        user().writePacketSilently(new RawPacket(type, body));
    }

    private User user() {
        return connection.user();
    }

    // Openings

    /**
     * Looks for openings on another thread, if the player moved or blocks changed.
     *
     * <p>Close ones are checked often. For the others a few blocks hardly change what is visible, and the third person
     * cameras around the player cover that already.
     */
    private void search(long now) {
        if (searching || now - searchedAt < SEARCH_NANOS) {
            return;
        }
        List<Point> eyes = eyes();
        Point eye = eyes.getFirst();
        boolean everywhere = !viewSearched
                || hasMoved(farSearchedFrom, eye, FAR_SEARCH_NOW_DISTANCE)
                || now - farSearchedAt >= FAR_SEARCH_NANOS
                        && (blocksChanged || hasMoved(farSearchedFrom, eye, FAR_SEARCH_DISTANCE));
        if (!everywhere && !closeBlocksChanged && !hasMoved(searchedFrom, eye, SEARCH_DISTANCE)) {
            return;
        }
        searching = true;
        int id = ++searches;
        closeBlocksChanged = false;
        searchedAt = now;
        searchedFrom = eye;
        if (everywhere) {
            blocksChanged = false;
            farSearchedAt = now;
            farSearchedFrom = eye;
        }
        Map<Long, Column> columns = new HashMap<>();
        chunks.forEach((key, chunk) -> {
            if (everywhere || distance(chunk) <= CLOSE_CHUNKS) {
                columns.put(key, chunk.column());
            }
        });
        boolean accepted = owner.search(() -> {
            long start = System.nanoTime();
            Set<SectionPosition> found;
            try {
                OpeningFinder finder = finder(columns);
                found = finder.find(finder.cameras(eyes));
            } catch (RuntimeException e) {
                afterSearch(id, () -> fail(e));
                return;
            }
            owner.stats().searched(System.nanoTime() - start);
            afterSearch(id, () -> replaceVisible(found, everywhere, System.nanoTime()));
        });
        if (!accepted) {
            searching = false;
        }
    }

    /** Runs something on the network thread, unless the player is in another world now. */
    private void afterSearch(int id, Runnable action) {
        ChannelHelper.runInEventLoop(user().getChannel(), () -> {
            synchronized (connection.state()) {
                if (id == searches) {
                    searching = false;
                    action.run();
                }
            }
        });
    }

    private static boolean hasMoved(@Nullable Point from, Point to, double distance) {
        return from == null
                || Math.abs(from.x() - to.x()) + Math.abs(from.y() - to.y()) + Math.abs(from.z() - to.z()) > distance;
    }

    /** Keeps the old result for a while, and the new one until the next search says something else. */
    private void replaceVisible(Set<SectionPosition> found, boolean everywhere, long now) {
        long delay = rules.settings().remaskDelay().toNanos();
        for (SectionPosition position : visible) {
            markSeen(position, now + delay);
        }
        if (everywhere) {
            for (SectionPosition position : farVisible) {
                markSeen(position, now + delay);
            }
            farVisible = found;
            viewSearched = true;
        }
        visible = found;
        for (SectionPosition position : visible) {
            markSeen(position, now + Long.MAX_VALUE / 2);
        }
        for (SectionPosition position : farVisible) {
            markSeen(position, now + Long.MAX_VALUE / 2);
        }
    }

    private void markSeen(SectionPosition position, long until) {
        MaskedChunk chunk = chunks.get(MaskedChunk.key(position.x(), position.z()));
        if (chunk == null) {
            if (seenLater.size() >= MAX_SEEN_LATER) {
                seenLater.clear();
            }
            seenLater.put(position, until);
        } else {
            int section = position.y() - (chunk.minY() >> 4);
            if (section >= 0 && section < chunk.hideable()) {
                chunk.markSeen(section, until);
            }
        }
    }

    private OpeningFinder finder(Map<Long, Column> columns) {
        return new OpeningFinder(
                columns,
                rules.graph(),
                rules.opaque(),
                rules.settings().hideBelowY(),
                rules.settings().openingsDistance());
    }

    /** Where the eyes are, and where they will be when the client gets the result. */
    private List<Point> eyes() {
        PlayerView latest = view;
        double eyeHeight = latest == null ? 1.62 : latest.eyeHeight();
        List<Point> eyes = new ArrayList<>();
        eyes.add(new Point(x, y + eyeHeight, z));
        Movement movement = connection.state().movement();
        Movement.Sample newest = movement.history(0);
        Movement.Sample older = movement.history(MOVEMENT_SAMPLES);
        if (newest != null && older != null && newest.at() > older.at()) {
            double ticks = Math.max(MOVEMENT_SAMPLES, (double) (newest.at() - older.at()) / TICK_NANOS);
            double lead = leadTicks() / ticks;
            double dx = (newest.x() - older.x()) * lead;
            double dy = (newest.y() - older.y()) * lead;
            double dz = (newest.z() - older.z()) * lead;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            // Further than this can't be normal movement, but a teleport.
            if (distance > 1 && distance < 5 * MAX_LEAD_TICKS) {
                eyes.add(new Point(x + dx / 2, y + eyeHeight + dy / 2, z + dz / 2));
                eyes.add(new Point(x + dx, y + eyeHeight + dy, z + dz));
            }
        }
        return eyes;
    }

    // Commands and settings

    /** Turns the preview on or off. Returns false if the player is too low for it. */
    boolean setPreview(boolean on) {
        if (on && (!active || failed || trigger.isLow())) {
            return false;
        }
        preview = on;
        return true;
    }

    boolean isPreview() {
        return preview;
    }

    /** Whether the preview stopped by itself since the last call. Safe to call from any thread. */
    boolean takePreviewEnded() {
        return previewEnded.getAndSet(false);
    }

    /** Takes over new settings. If other things have to be hidden, that starts with the next world or join. */
    void applyRules(DepthMask.Rules newRules, long now) {
        if (rules.hidesTheSame(newRules)) {
            rules = newRules;
            return;
        }
        showAll(now);
    }

    /** Shows everything right now and stops hiding until the player enters another world. */
    void showAll(long now) {
        if (!active) {
            return;
        }
        endPreview();
        for (MaskedChunk chunk : chunks.values()) {
            if (chunk.masked() != 0) {
                apply(chunk, chunk.masked(), 0, now);
            }
        }
        entities.markChanged();
        entities.update();
        user().flushPackets();
        active = false;
        chunks.clear();
        entities.clear();
    }

    /** A summary for the commands. */
    MaskReport report() {
        int masked = 0;
        for (MaskedChunk chunk : chunks.values()) {
            masked += Long.bitCount(chunk.masked());
        }
        MaskReport.State state;
        if (failed) {
            state = MaskReport.State.FAILED;
        } else if (!active) {
            state = MaskReport.State.OFF;
        } else if (!mayHide()) {
            state = MaskReport.State.EXEMPT;
        } else if (preview) {
            state = MaskReport.State.PREVIEW;
        } else if (!trigger.isLow()) {
            state = MaskReport.State.MASKED;
        } else {
            state = revealStartedAt >= 0 ? MaskReport.State.REVEALING : MaskReport.State.REVEALED;
        }
        return new MaskReport(
                state, chunks.size(), masked, entities.hiddenCount(), lastRevealNanos, lastRevealSections);
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }
}
