package net.sumox.verdict.client;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.event.ProtocolPacketEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.protocol.world.states.type.StateType;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerAbilities;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerBlockPlacement;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPong;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientTeleportConfirm;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerAcknowledgeBlockChanges;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerAddEntityMotion;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerAddTransientBlock;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockAction;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChangeGameState;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerExplosion;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerJoinGame;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMultiBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerAbilities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerPositionAndLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerRemoveEntityEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerRespawn;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPassengers;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUnloadChunk;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateAttributes;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateAttributes.PropertyModifier;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.IntStream;
import net.sumox.verdict.world.Blocks;
import net.sumox.verdict.world.SectionCache;

/**
 * Keeps a {@link ClientState} up to date from the packets of its connection. Never changes a packet.
 *
 * <p>Must run on the connection's network thread, while holding the state's monitor.
 */
public final class PacketTracker {
    // Breaking half a door also changes the other half, and the client updates the neighbours of both.
    private static final int DIG_RADIUS = 2;
    // The new block is next to the clicked one, can be 2 blocks big, and changes its neighbours.
    private static final int PLACE_RADIUS = 3;
    // Reach from the eyes, seen from the feet, plus the block next to the one the player looks at.
    private static final int USE_RADIUS = 8;

    private final SectionCache cache;

    public PacketTracker(SectionCache cache) {
        this.cache = cache;
    }

    /**
     * Handles a packet from the client.
     *
     * @param mayPlace whether using an item in the air can place something, like a water bucket can
     */
    public void receive(PacketReceiveEvent event, ClientState state, boolean mayPlace, long now) {
        if (!(event.getPacketType() instanceof PacketType.Play.Client type)) {
            return;
        }
        switch (type) {
            case PONG -> state.pong(read(event, WrapperPlayClientPong::new).getId(), now);
            case TELEPORT_CONFIRM ->
                state.teleports()
                        .confirm(
                                read(event, WrapperPlayClientTeleportConfirm::new)
                                        .getTeleportId(),
                                state.movement());
            case PLAYER_FLYING, PLAYER_POSITION, PLAYER_ROTATION, PLAYER_POSITION_AND_ROTATION ->
                moved(read(event, WrapperPlayClientPlayerFlying::new), state, now);
            case HELD_ITEM_CHANGE ->
                state.heldSlot()
                        .setNow(read(event, WrapperPlayClientHeldItemChange::new)
                                .getSlot());
            case PLAYER_ABILITIES -> {
                boolean flying =
                        read(event, WrapperPlayClientPlayerAbilities::new).isFlying();
                Abilities current = state.abilities().get();
                if (!flying || current.flightAllowed()) {
                    state.abilities().setNow(current.withFlying(flying));
                }
            }
            case PLAYER_DIGGING -> {
                WrapperPlayClientPlayerDigging packet = read(event, WrapperPlayClientPlayerDigging::new);
                DiggingAction action = packet.getAction();
                if (action == DiggingAction.START_DIGGING || action == DiggingAction.FINISHED_DIGGING) {
                    predict(state, packet.getBlockPosition(), DIG_RADIUS, packet.getSequence());
                }
            }
            case PLAYER_BLOCK_PLACEMENT -> {
                WrapperPlayClientPlayerBlockPlacement packet = read(event, WrapperPlayClientPlayerBlockPlacement::new);
                predict(state, packet.getBlockPosition(), PLACE_RADIUS, packet.getSequence());
            }
            case USE_ITEM -> {
                if (mayPlace) {
                    Movement at = state.movement();
                    Vector3i feet = new Vector3i(floor(at.x()), floor(at.y()), floor(at.z()));
                    predict(
                            state,
                            feet,
                            USE_RADIUS,
                            read(event, WrapperPlayClientUseItem::new).getSequence());
                }
            }
            default -> {
                // Doesn't change anything Verdict tracks.
            }
        }
    }

    private static void moved(WrapperPlayClientPlayerFlying packet, ClientState state, long now) {
        Location location = packet.getLocation();
        Vector3d position = location.getPosition();
        if (!isFinite(position) || !Float.isFinite(location.getYaw()) || !Float.isFinite(location.getPitch())) {
            // The server kicks for this.
            return;
        }
        Movement movement = state.movement();
        boolean teleport = false;
        if (packet.hasPositionChanged()) {
            teleport = state.teleports().consumeConfirmed() && movement.isAt(position);
            movement.move(position.getX(), position.getY(), position.getZ());
        }
        if (packet.hasRotationChanged()) {
            movement.rotate(location.getYaw(), location.getPitch());
        }
        movement.finish(packet.isOnGround(), packet.isHorizontalCollision(), teleport, now);
        if (!teleport) {
            state.knockback().moved();
        }
    }

    private static void predict(ClientState state, Vector3i position, int radius, int sequence) {
        state.world().predict(position.getX(), position.getY(), position.getZ(), radius, sequence);
    }

    /** Handles a packet that is about to be sent to the client. */
    public void send(PacketSendEvent event, ClientConnection connection, long now) {
        if (!(event.getPacketType() instanceof PacketType.Play.Server type)) {
            return;
        }
        ClientState state = connection.state();
        switch (type) {
            case JOIN_GAME -> {
                WrapperPlayServerJoinGame packet = read(event, WrapperPlayServerJoinGame::new);
                // No ping here, because the client can't answer before it has joined.
                state.teleports().clear();
                state.enterWorld(packet.getEntityId(), packet.getGameMode());
            }
            case RESPAWN -> {
                connection.beforeChange(now);
                state.enterWorld(
                        state.entityId(),
                        read(event, WrapperPlayServerRespawn::new).getGameMode());
            }
            case PLAYER_POSITION_AND_LOOK -> {
                WrapperPlayServerPlayerPositionAndLook packet =
                        read(event, WrapperPlayServerPlayerPositionAndLook::new);
                state.teleports()
                        .send(new Teleports.Teleport(
                                packet.getTeleportId(),
                                packet.getX(),
                                packet.getY(),
                                packet.getZ(),
                                packet.getYaw(),
                                packet.getPitch(),
                                packet.getRelativeFlags()));
            }
            case CHUNK_DATA,
                    UNLOAD_CHUNK,
                    BLOCK_CHANGE,
                    MULTI_BLOCK_CHANGE,
                    ADD_TRANSIENT_BLOCK,
                    BLOCK_ACTION,
                    ACKNOWLEDGE_BLOCK_CHANGES -> sendWorld(type, event, connection, now);
            case ENTITY_VELOCITY, ADD_ENTITY_MOTION, EXPLOSION -> sendPush(type, event, connection, now);
            case CHANGE_GAME_STATE,
                    PLAYER_ABILITIES,
                    HELD_ITEM_CHANGE,
                    ENTITY_EFFECT,
                    REMOVE_ENTITY_EFFECT,
                    UPDATE_ATTRIBUTES,
                    SET_PASSENGERS,
                    DESTROY_ENTITIES -> sendPlayer(type, event, connection, now);
            default -> {
                // Doesn't change anything Verdict tracks.
            }
        }
    }

    private void sendWorld(PacketType.Play.Server type, PacketSendEvent event, ClientConnection connection, long now) {
        ClientState state = connection.state();
        if (type == PacketType.Play.Server.BLOCK_ACTION) {
            WrapperPlayServerBlockAction packet = read(event, WrapperPlayServerBlockAction::new);
            StateType block = packet.getStateType();
            if (block == StateTypes.PISTON || block == StateTypes.STICKY_PISTON) {
                Vector3i position = packet.getBlockPosition();
                connection.beforeChange(now);
                state.world().sendPiston(position.getX(), position.getY(), position.getZ());
            }
            return;
        }
        connection.beforeChange(now);
        switch (type) {
            case CHUNK_DATA -> {
                ChunkPacket packet = readChunk(event);
                state.world()
                        .sendChunk(
                                packet.chunkX(),
                                packet.chunkZ(),
                                connection.user().getDimensionType().getMinY(),
                                packet.sections());
            }
            case UNLOAD_CHUNK -> {
                WrapperPlayServerUnloadChunk packet = read(event, WrapperPlayServerUnloadChunk::new);
                state.world().sendUnload(packet.getChunkX(), packet.getChunkZ());
            }
            case BLOCK_CHANGE -> {
                WrapperPlayServerBlockChange packet = read(event, WrapperPlayServerBlockChange::new);
                Vector3i position = packet.getBlockPosition();
                state.world().sendBlock(position.getX(), position.getY(), position.getZ(), packet.getBlockId());
            }
            case MULTI_BLOCK_CHANGE -> {
                for (WrapperPlayServerMultiBlockChange.EncodedBlock block :
                        read(event, WrapperPlayServerMultiBlockChange::new).getBlocks()) {
                    state.world().sendBlock(block.getX(), block.getY(), block.getZ(), block.getBlockId());
                }
            }
            case ADD_TRANSIENT_BLOCK -> {
                // Falling blocks since 26.3. How long the client shows it isn't known, so wait for a real update.
                Vector3i position =
                        read(event, WrapperPlayServerAddTransientBlock::new).getPosition();
                state.world().sendBlock(position.getX(), position.getY(), position.getZ(), Blocks.UNKNOWN);
            }
            case ACKNOWLEDGE_BLOCK_CHANGES ->
                state.world()
                        .sendAcknowledgement(read(event, WrapperPlayServerAcknowledgeBlockChanges::new)
                                .getSequence());
            default -> throw new IllegalArgumentException("Not a world packet: " + type);
        }
    }

    private static void sendPush(
            PacketType.Play.Server type, PacketSendEvent event, ClientConnection connection, long now) {
        ClientState state = connection.state();
        Vector3d push;
        if (type == PacketType.Play.Server.EXPLOSION) {
            push = read(event, WrapperPlayServerExplosion::new).getKnockback();
        } else if (firstVarInt(event) != state.entityId()) {
            return;
        } else if (type == PacketType.Play.Server.ENTITY_VELOCITY) {
            push = read(event, WrapperPlayServerEntityVelocity::new).getVelocity();
        } else {
            push = read(event, WrapperPlayServerAddEntityMotion::new).getImpulse();
        }
        if (push != null) {
            connection.beforeChange(now);
            boolean added = type != PacketType.Play.Server.ENTITY_VELOCITY;
            state.knockback().send(push.getX(), push.getY(), push.getZ(), added);
        }
    }

    private static void sendPlayer(
            PacketType.Play.Server type, PacketSendEvent event, ClientConnection connection, long now) {
        ClientState state = connection.state();
        switch (type) {
            case CHANGE_GAME_STATE -> {
                WrapperPlayServerChangeGameState packet = read(event, WrapperPlayServerChangeGameState::new);
                if (packet.getReason() == WrapperPlayServerChangeGameState.Reason.CHANGE_GAME_MODE) {
                    connection.beforeChange(now);
                    state.gameMode().send(GameMode.getById((int) packet.getValue()));
                }
            }
            case PLAYER_ABILITIES -> {
                WrapperPlayServerPlayerAbilities packet = read(event, WrapperPlayServerPlayerAbilities::new);
                connection.beforeChange(now);
                state.abilities()
                        .send(new Abilities(packet.isFlying(), packet.isFlightAllowed(), packet.getFlySpeed()));
            }
            case HELD_ITEM_CHANGE -> {
                connection.beforeChange(now);
                state.heldSlot()
                        .send(read(event, WrapperPlayServerHeldItemChange::new).getSlot());
            }
            case ENTITY_EFFECT -> {
                if (firstVarInt(event) == state.entityId()) {
                    WrapperPlayServerEntityEffect packet = read(event, WrapperPlayServerEntityEffect::new);
                    connection.beforeChange(now);
                    state.sendEffect(packet.getPotionType().getName().toString(), packet.getEffectAmplifier());
                }
            }
            case REMOVE_ENTITY_EFFECT -> {
                if (firstVarInt(event) == state.entityId()) {
                    WrapperPlayServerRemoveEntityEffect packet = read(event, WrapperPlayServerRemoveEntityEffect::new);
                    connection.beforeChange(now);
                    state.sendEffectRemoved(packet.getPotionType().getName().toString());
                }
            }
            case UPDATE_ATTRIBUTES -> {
                if (firstVarInt(event) == state.entityId()) {
                    Map<String, Double> values = new HashMap<>();
                    for (WrapperPlayServerUpdateAttributes.Property property :
                            read(event, WrapperPlayServerUpdateAttributes::new).getProperties()) {
                        values.put(property.getAttribute().getName().toString(), valueOf(property));
                    }
                    connection.beforeChange(now);
                    state.sendAttributes(values);
                }
            }
            case SET_PASSENGERS -> {
                WrapperPlayServerSetPassengers packet = read(event, WrapperPlayServerSetPassengers::new);
                boolean riding = contains(packet.getPassengers(), state.entityId());
                if (riding || state.vehicle().latest() == packet.getEntityId()) {
                    connection.beforeChange(now);
                    state.vehicle().send(riding ? packet.getEntityId() : ClientState.NO_VEHICLE);
                }
            }
            case DESTROY_ENTITIES -> {
                int vehicle = state.vehicle().latest();
                if (vehicle != ClientState.NO_VEHICLE
                        && contains(
                                read(event, WrapperPlayServerDestroyEntities::new)
                                        .getEntityIds(),
                                vehicle)) {
                    connection.beforeChange(now);
                    state.vehicle().send(ClientState.NO_VEHICLE);
                }
            }
            default -> throw new IllegalArgumentException("Not a player packet: " + type);
        }
    }

    /** Applies the modifiers in the same order as Minecraft. */
    static double valueOf(WrapperPlayServerUpdateAttributes.Property property) {
        double base = property.getValue();
        double factor = 1;
        double total = 1;
        for (PropertyModifier modifier : property.getModifiers()) {
            switch (modifier.getOperation()) {
                case ADDITION -> base += modifier.getAmount();
                case MULTIPLY_BASE -> factor += modifier.getAmount();
                case MULTIPLY_TOTAL -> total *= 1 + modifier.getAmount();
                default -> throw new IllegalArgumentException("Unknown operation: " + modifier.getOperation());
            }
        }
        return base * factor * total;
    }

    /**
     * Reads a packet without changing it. PacketEvents rebuilds a packet from the last wrapper that was used on it, so
     * this puts the previous one back. Otherwise every packet Verdict looks at would be written again.
     */
    private static <E extends ProtocolPacketEvent, W extends PacketWrapper<?>> W read(
            E event, Function<? super E, W> wrapper) {
        PacketWrapper<?> previous = event.getLastUsedWrapper();
        Object buffer = event.getByteBuf();
        int start = ByteBufHelper.readerIndex(buffer);
        try {
            return wrapper.apply(event);
        } finally {
            event.setLastUsedWrapper(previous);
            ByteBufHelper.readerIndex(buffer, start);
        }
    }

    private ChunkPacket readChunk(PacketSendEvent event) {
        return read(event, chunk -> new ChunkPacket(chunk, cache));
    }

    /** The entity ID in most entity packets. Reading only this is much cheaper than reading the whole packet. */
    private static int firstVarInt(PacketSendEvent event) {
        return read(event, EntityIdPacket::new).entityId;
    }

    private static boolean contains(int[] values, int wanted) {
        return IntStream.of(values).anyMatch(value -> value == wanted);
    }

    private static boolean isFinite(Vector3d vector) {
        return Double.isFinite(vector.getX()) && Double.isFinite(vector.getY()) && Double.isFinite(vector.getZ());
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

    private static final class EntityIdPacket extends PacketWrapper<EntityIdPacket> {
        private final int entityId;

        private EntityIdPacket(PacketSendEvent event) {
            super(event, false);
            entityId = readVarInt();
        }
    }
}
