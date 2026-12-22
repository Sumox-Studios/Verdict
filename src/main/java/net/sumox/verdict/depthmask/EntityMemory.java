package net.sumox.verdict.depthmask;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.teleport.RelativeFlag;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityPositionSync;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateAttributes;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/**
 * Remembers every entity the server showed to one player, and keeps the hidden ones from the client.
 *
 * <p>Packets about hidden entities are only remembered. All changes are sent by {@link #update}, so an entity that moves
 * below the limit never gets a packet with its new position. Not thread-safe, the owner must guard it.
 */
final class EntityMemory {
    /** More packets than this about the same thing are merged into one. */
    private static final int MAX_PACKETS = 8;

    private static final int MAX_VEHICLES = 8;
    private static final int MINECART_STEP = 6 * Double.BYTES + 2 + Float.BYTES;
    private static final float ROTATION_FACTOR = 256.0F / 360.0F;

    private final Map<Integer, HiddenEntity> entities = new HashMap<>();
    private final Set<Integer> removed = new HashSet<>();
    private final Space space;
    private final Sender sender;
    private int ownVehicle = HiddenEntity.NONE;
    private boolean changed;

    EntityMemory(Space space, Sender sender) {
        this.space = space;
        this.sender = sender;
    }

    /** Knows which places are hidden. */
    @FunctionalInterface
    interface Space {
        boolean isHidden(double x, double y, double z, double height);
    }

    /** Sends a packet to the client. */
    @FunctionalInterface
    interface Sender {
        void send(PacketType.Play.Server type, byte[] body);
    }

    /** Forgets everything, because the client enters another world. */
    void clear() {
        entities.clear();
        removed.clear();
        ownVehicle = HiddenEntity.NONE;
    }

    int hiddenCount() {
        return (int)
                entities.values().stream().filter(entity -> !entity.isShown()).count();
    }

    /** Must be called when a place was hidden or shown. */
    void markChanged() {
        changed = true;
    }

    /** Sets what the player rides, which is always visible. */
    void setOwnVehicle(int id) {
        if (ownVehicle != id) {
            ownVehicle = id;
            changed = true;
        }
    }

    /** The lowest height of the ender pearls the player threw, or a very high number if there are none. */
    double lowestOwnPearl() {
        double lowest = Double.MAX_VALUE;
        for (HiddenEntity entity : entities.values()) {
            if (entity.isOwnPearl()) {
                lowest = Math.min(lowest, entity.y());
            }
        }
        return lowest;
    }

    // Packets

    /**
     * Handles a packet about an entity.
     *
     * @return whether the client may get it
     */
    boolean handle(PacketType.Play.Server type, PacketSendEvent event, int ownId) {
        ByteReader reader = new ByteReader(RawPacket.read(event));
        if (type == PacketType.Play.Server.SPAWN_ENTITY) {
            return add(reader.slice(0, reader.remaining()), ownId);
        }
        if (type == PacketType.Play.Server.DESTROY_ENTITIES) {
            return remove(event, reader);
        }
        // Two packets are older than the others and write the ID in another way.
        int id = type == PacketType.Play.Server.ENTITY_STATUS || type == PacketType.Play.Server.ATTACH_ENTITY
                ? reader.readInt()
                : reader.readVarInt();
        HiddenEntity entity = entities.get(id);
        if (entity == null) {
            // Paper can send this before the entity itself. The client ignores it, but a cheat could read it.
            return type != PacketType.Play.Server.ENTITY_EQUIPMENT || id == ownId;
        }
        remember(type, event, reader, entity);
        if (entity.isShown() && isHidden(entity)) {
            entity.setShown(false);
            removed.add(entity.id());
            changed = true;
        } else if (!entity.isShown() && !changed) {
            changed = !isHidden(entity);
        }
        return entity.isShown();
    }

    private boolean add(byte[] body, int ownId) {
        HiddenEntity entity = HiddenEntity.read(body, EntityMemory::typeName, ownId);
        HiddenEntity old = entities.put(entity.id(), entity);
        if (old != null) {
            leaveVehicle(old);
        }
        for (HiddenEntity vehicle : entities.values()) {
            if (IntStream.of(vehicle.passengers()).anyMatch(passenger -> passenger == entity.id())) {
                entity.setVehicle(vehicle.id());
            }
        }
        entity.setShown(!isHidden(entity));
        if (entity.isShown()) {
            // The client replaces the old one.
            removed.remove(entity.id());
        } else if (old != null && old.isShown()) {
            removed.add(entity.id());
            changed = true;
        }
        return entity.isShown();
    }

    private static String typeName(int id) {
        EntityType type = EntityTypes.getById(
                PacketEvents.getAPI().getServerManager().getVersion().toClientVersion(), id);
        return type == null ? "" : type.getName().getKey();
    }

    private boolean remove(PacketSendEvent event, ByteReader reader) {
        int count = reader.readCount();
        ByteWriter kept = new ByteWriter(reader.remaining());
        int keptCount = 0;
        for (int i = 0; i < count; i++) {
            int id = reader.readVarInt();
            HiddenEntity entity = entities.remove(id);
            if (entity != null) {
                leaveVehicle(entity);
                for (int passenger : entity.passengers()) {
                    HiddenEntity rider = entities.get(passenger);
                    if (rider != null) {
                        dismount(rider, entity);
                    }
                }
            }
            if (entity == null || entity.isShown() || removed.remove(id)) {
                kept.writeVarInt(id);
                keptCount++;
            }
        }
        if (keptCount == 0) {
            return false;
        }
        if (keptCount < count) {
            RawPacket.replace(
                    event,
                    new ByteWriter(16)
                            .writeVarInt(keptCount)
                            .writeBytes(kept.toByteArray())
                            .toByteArray());
        }
        return true;
    }

    private void leaveVehicle(HiddenEntity entity) {
        HiddenEntity vehicle = entities.get(entity.vehicle());
        if (vehicle != null) {
            vehicle.setPassengers(IntStream.of(vehicle.passengers())
                    .filter(passenger -> passenger != entity.id())
                    .toArray());
        }
    }

    private void remember(PacketType.Play.Server type, PacketSendEvent event, ByteReader reader, HiddenEntity entity) {
        switch (type) {
            case ENTITY_RELATIVE_MOVE -> move(reader, entity);
            case ENTITY_RELATIVE_MOVE_AND_ROTATION -> {
                move(reader, entity);
                entity.rotate(reader.readByte(), reader.readByte());
            }
            case ENTITY_ROTATION -> {
                if (hasGroundFirst()) {
                    reader.readByte();
                }
                entity.rotate(reader.readByte(), reader.readByte());
            }
            case ENTITY_HEAD_LOOK -> entity.setHeadYaw(reader.readByte());
            case ENTITY_POSITION_SYNC -> {
                WrapperPlayServerEntityPositionSync packet =
                        RawPacket.read(event, WrapperPlayServerEntityPositionSync::new);
                Vector3d position = packet.getValues().getPosition();
                entity.place(position.getX(), position.getY(), position.getZ());
                entity.rotate(
                        toByte(packet.getValues().getYaw()),
                        toByte(packet.getValues().getPitch()));
            }
            case ENTITY_TELEPORT -> teleport(RawPacket.read(event, WrapperPlayServerEntityTeleport::new), entity);
            case MOVE_MINECART -> {
                int steps = reader.readCount();
                if (steps > 0) {
                    reader.readBytes(Math.multiplyExact(steps - 1, MINECART_STEP));
                    double x = Double.longBitsToDouble(reader.readLong());
                    double y = Double.longBitsToDouble(reader.readLong());
                    entity.place(x, y, Double.longBitsToDouble(reader.readLong()));
                    reader.readBytes(3 * Double.BYTES);
                    entity.rotate(reader.readByte(), reader.readByte());
                }
            }
            case ENTITY_VELOCITY -> entity.setVelocity(reader.readBytes(reader.remaining()));
            case SET_PASSENGERS -> {
                int[] passengers = new int[reader.readCount()];
                for (int i = 0; i < passengers.length; i++) {
                    passengers[i] = reader.readVarInt();
                }
                setPassengers(entity, passengers);
            }
            case ATTACH_ENTITY -> entity.setLeash(reader.slice(0, Integer.BYTES * 2));
            case ENTITY_METADATA -> {
                entity.metadata().add(reader.slice(0, reader.position() + reader.remaining()));
                merge(entity.metadata(), packets -> mergeMetadata(entity.id(), packets));
            }
            case ENTITY_EQUIPMENT -> {
                entity.equipment().add(reader.slice(0, reader.position() + reader.remaining()));
                merge(entity.equipment(), packets -> mergeEquipment(entity.id(), packets));
            }
            case UPDATE_ATTRIBUTES -> {
                entity.attributes().add(reader.slice(0, reader.position() + reader.remaining()));
                merge(entity.attributes(), packets -> mergeAttributes(entity.id(), packets));
            }
            case ENTITY_EFFECT -> {
                byte[] body = reader.slice(0, reader.position() + reader.remaining());
                entity.effects().put(reader.readVarInt(), body);
            }
            case REMOVE_ENTITY_EFFECT -> entity.effects().remove(reader.readVarInt());
            default -> {
                // Only matters at this moment, like an animation.
            }
        }
    }

    private static boolean hasGroundFirst() {
        return PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_26_3);
    }

    private static void move(ByteReader reader, HiddenEntity entity) {
        // Since 26.3, a packet can hold several steps, and says first how many.
        int steps = hasGroundFirst() ? reader.readVarInt() >>> 1 : 0;
        for (int i = 0; i < Math.max(1, steps); i++) {
            if (steps > 0) {
                reader.readVarInt();
            }
            entity.move(reader.readShort(), reader.readShort(), reader.readShort());
        }
    }

    private static void teleport(WrapperPlayServerEntityTeleport packet, HiddenEntity entity) {
        Vector3d to = packet.getPosition();
        RelativeFlag flags = packet.getRelativeFlags();
        entity.place(
                to.getX() + (flags.has(RelativeFlag.X) ? entity.x() : 0),
                to.getY() + (flags.has(RelativeFlag.Y) ? entity.y() : 0),
                to.getZ() + (flags.has(RelativeFlag.Z) ? entity.z() : 0));
        byte yaw = toByte(packet.getYaw());
        byte pitch = toByte(packet.getPitch());
        entity.rotate((byte) (yaw + (flags.has(RelativeFlag.YAW) ? entity.yaw() : 0)), (byte)
                (pitch + (flags.has(RelativeFlag.PITCH) ? entity.pitch() : 0)));
    }

    private static byte toByte(float angle) {
        return (byte) (angle * ROTATION_FACTOR);
    }

    private void setPassengers(HiddenEntity vehicle, int[] passengers) {
        for (int id : vehicle.passengers()) {
            HiddenEntity old = entities.get(id);
            if (old != null) {
                dismount(old, vehicle);
            }
        }
        for (int id : passengers) {
            HiddenEntity rider = entities.get(id);
            if (rider != null) {
                rider.setVehicle(vehicle.id());
            }
        }
        vehicle.setPassengers(passengers);
        changed = true;
    }

    /** Riders don't get position packets, so they are where the vehicle is until the next one. */
    private static void dismount(HiddenEntity rider, HiddenEntity vehicle) {
        rider.setVehicle(HiddenEntity.NONE);
        rider.place(vehicle.x(), vehicle.y(), vehicle.z());
    }

    /** The position of an entity as a sound would be heard, or null if the client knows the entity. */
    @Nullable
    Vector3d hiddenPosition(int id) {
        HiddenEntity entity = entities.get(id);
        if (entity == null || entity.isShown()) {
            return null;
        }
        HiddenEntity root = root(entity);
        return new Vector3d(root.x(), root.y(), root.z());
    }

    // Merging

    private static void merge(List<byte[]> packets, Function<List<byte[]>, byte[]> merger) {
        if (packets.size() > MAX_PACKETS) {
            byte[] merged = merger.apply(packets);
            packets.clear();
            packets.add(merged);
        }
    }

    private static byte[] mergeMetadata(int id, List<byte[]> packets) {
        Map<Integer, EntityData<?>> latest = new LinkedHashMap<>();
        for (byte[] packet : packets) {
            for (EntityData<?> data : parse(packet, new WrapperPlayServerEntityMetadata(id, List.of()))
                    .getEntityMetadata()) {
                latest.put(data.getIndex(), data);
            }
        }
        return write(new WrapperPlayServerEntityMetadata(id, new ArrayList<>(latest.values())));
    }

    private static byte[] mergeEquipment(int id, List<byte[]> packets) {
        Map<Object, Equipment> latest = new LinkedHashMap<>();
        for (byte[] packet : packets) {
            for (Equipment equipment : parse(packet, new WrapperPlayServerEntityEquipment(id, List.of()))
                    .getEquipment()) {
                latest.put(equipment.getSlot(), equipment);
            }
        }
        return write(new WrapperPlayServerEntityEquipment(id, new ArrayList<>(latest.values())));
    }

    private static byte[] mergeAttributes(int id, List<byte[]> packets) {
        Map<Object, WrapperPlayServerUpdateAttributes.Property> latest = new LinkedHashMap<>();
        for (byte[] packet : packets) {
            for (WrapperPlayServerUpdateAttributes.Property property : parse(
                            packet, new WrapperPlayServerUpdateAttributes(id, List.of()))
                    .getProperties()) {
                latest.put(property.getAttribute().getName(), property);
            }
        }
        return write(new WrapperPlayServerUpdateAttributes(id, new ArrayList<>(latest.values())));
    }

    private static <W extends PacketWrapper<?>> W parse(byte[] body, W wrapper) {
        wrapper.setBuffer(Unpooled.wrappedBuffer(body));
        wrapper.read();
        return wrapper;
    }

    private static byte[] write(PacketWrapper<?> wrapper) {
        ByteBuf buffer = Unpooled.buffer();
        wrapper.setBuffer(buffer);
        wrapper.write();
        byte[] body = new byte[buffer.readableBytes()];
        buffer.readBytes(body);
        return body;
    }

    // Showing and hiding

    private HiddenEntity root(HiddenEntity entity) {
        HiddenEntity root = entity;
        for (int i = 0; i < MAX_VEHICLES; i++) {
            HiddenEntity vehicle = entities.get(root.vehicle());
            if (vehicle == null) {
                break;
            }
            root = vehicle;
        }
        return root;
    }

    private boolean isHidden(HiddenEntity entity) {
        HiddenEntity root = root(entity);
        if (entity.isAlwaysVisible() || root.isAlwaysVisible()) {
            return false;
        }
        HiddenEntity own = entities.get(ownVehicle);
        if (own != null && root(own) == root) {
            return false;
        }
        return space.isHidden(root.x(), root.y(), root.z(), root.height());
    }

    /** Tells the client about every entity that must disappear or appear. */
    void update() {
        if (!changed) {
            return;
        }
        changed = false;
        List<HiddenEntity> appearing = new ArrayList<>();
        for (HiddenEntity entity : entities.values()) {
            boolean hidden = isHidden(entity);
            if (hidden && entity.isShown()) {
                entity.setShown(false);
                removed.add(entity.id());
            } else if (!hidden && !entity.isShown()) {
                appearing.add(entity);
            }
        }
        if (!removed.isEmpty()) {
            ByteWriter writer = new ByteWriter(16).writeVarInt(removed.size());
            removed.forEach(writer::writeVarInt);
            removed.clear();
            sender.send(PacketType.Play.Server.DESTROY_ENTITIES, writer.toByteArray());
        }
        if (appearing.isEmpty()) {
            return;
        }
        Set<HiddenEntity> vehicles = new HashSet<>();
        for (HiddenEntity entity : appearing) {
            entity.setShown(true);
            show(entity);
            vehicles.add(entity);
            HiddenEntity vehicle = entities.get(entity.vehicle());
            if (vehicle != null) {
                vehicles.add(vehicle);
            }
        }
        for (HiddenEntity vehicle : vehicles) {
            if (vehicle.isShown() && vehicle.passengers().length > 0) {
                sender.send(PacketType.Play.Server.SET_PASSENGERS, vehicle.passengersPacket());
            }
        }
        for (HiddenEntity entity : entities.values()) {
            byte[] leash = entity.leash();
            if (leash != null && entity.isShown()) {
                HiddenEntity holder =
                        entities.get(new ByteReader(leash).skipInt().readInt());
                if (vehicles.contains(entity) || holder != null && vehicles.contains(holder)) {
                    sender.send(PacketType.Play.Server.ATTACH_ENTITY, leash);
                }
            }
        }
    }

    private void show(HiddenEntity entity) {
        sender.send(PacketType.Play.Server.SPAWN_ENTITY, entity.spawnPacket());
        entity.metadata().forEach(body -> sender.send(PacketType.Play.Server.ENTITY_METADATA, body));
        entity.attributes().forEach(body -> sender.send(PacketType.Play.Server.UPDATE_ATTRIBUTES, body));
        entity.equipment().forEach(body -> sender.send(PacketType.Play.Server.ENTITY_EQUIPMENT, body));
        entity.effects().values().forEach(body -> sender.send(PacketType.Play.Server.ENTITY_EFFECT, body));
    }
}
