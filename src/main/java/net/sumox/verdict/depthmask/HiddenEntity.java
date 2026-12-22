package net.sumox.verdict.depthmask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** Everything the server sent about one entity, so it can be shown later as if it was never hidden. */
final class HiddenEntity {
    static final int NONE = -1;

    private static final double PRECISION = 4096;
    private static final byte[] NO_VELOCITY = {0};

    private final int id;
    // The ID, UUID and type, the way they are written in packets.
    private final byte[] identity;
    private final int data;
    private final double height;
    private final boolean ownProjectile;
    private final boolean pearl;
    private double x;
    private double y;
    private double z;
    private byte[] velocity;
    private byte pitch;
    private byte yaw;
    private byte headYaw;

    private final List<byte[]> metadata = new ArrayList<>();
    private final List<byte[]> equipment = new ArrayList<>();
    private final List<byte[]> attributes = new ArrayList<>();
    private final Map<Integer, byte[]> effects = new HashMap<>();
    private int[] passengers = {};
    private byte @Nullable [] leash;
    private int vehicle = NONE;
    private boolean shown;

    private HiddenEntity(int id, byte[] identity, int data, String type, boolean ownProjectile, byte[] velocity) {
        this.id = id;
        this.identity = identity;
        this.data = data;
        this.height = EntityHeights.of(type);
        this.ownProjectile = ownProjectile;
        this.pearl = type.equals("ender_pearl");
        this.velocity = velocity;
    }

    /** Reads the packet that adds an entity. */
    static HiddenEntity read(byte[] body, EntityTypeNames names, int ownId) {
        ByteReader reader = new ByteReader(body);
        int id = reader.readVarInt();
        reader.readLong();
        reader.readLong();
        String type = names.name(reader.readVarInt());
        byte[] identity = reader.slice(0, reader.position());
        double x = Double.longBitsToDouble(reader.readLong());
        double y = Double.longBitsToDouble(reader.readLong());
        double z = Double.longBitsToDouble(reader.readLong());
        int start = reader.position();
        reader.skipVelocity();
        byte[] velocity = reader.slice(start, reader.position());
        byte pitch = reader.readByte();
        byte yaw = reader.readByte();
        byte headYaw = reader.readByte();
        int data = reader.readVarInt();
        // The data of a projectile is the ID of who shot it.
        boolean own = data == ownId && EntityHeights.isProjectile(type);
        HiddenEntity entity = new HiddenEntity(id, identity, data, type, own, velocity);
        entity.place(x, y, z);
        entity.pitch = pitch;
        entity.yaw = yaw;
        entity.headYaw = headYaw;
        return entity;
    }

    /** Writes the packet that adds this entity where it is now. */
    byte[] spawnPacket() {
        return new ByteWriter(identity.length + 40)
                .writeBytes(identity)
                .writeLong(Double.doubleToLongBits(x))
                .writeLong(Double.doubleToLongBits(y))
                .writeLong(Double.doubleToLongBits(z))
                .writeBytes(velocity)
                .writeByte(pitch)
                .writeByte(yaw)
                .writeByte(headYaw)
                .writeVarInt(data)
                .toByteArray();
    }

    byte[] passengersPacket() {
        ByteWriter writer = new ByteWriter(16).writeVarInt(id).writeVarInt(passengers.length);
        for (int passenger : passengers) {
            writer.writeVarInt(passenger);
        }
        return writer.toByteArray();
    }

    void place(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    /** Moves by a distance from a packet. Rounds the same way as the client, so the position stays exact. */
    void move(short dx, short dy, short dz) {
        x = add(x, dx);
        y = add(y, dy);
        z = add(z, dz);
    }

    private static double add(double value, short delta) {
        return delta == 0 ? value : (Math.round(value * PRECISION) + delta) / PRECISION;
    }

    void rotate(byte newYaw, byte newPitch) {
        yaw = newYaw;
        pitch = newPitch;
    }

    void setHeadYaw(byte value) {
        headYaw = value;
    }

    void setVelocity(byte[] value) {
        velocity = value.length == 0 ? NO_VELOCITY : value;
    }

    int id() {
        return id;
    }

    double x() {
        return x;
    }

    double y() {
        return y;
    }

    double z() {
        return z;
    }

    double height() {
        return height;
    }

    byte yaw() {
        return yaw;
    }

    byte pitch() {
        return pitch;
    }

    /** The packets with its data, in the order they were sent. */
    List<byte[]> metadata() {
        return metadata;
    }

    List<byte[]> equipment() {
        return equipment;
    }

    List<byte[]> attributes() {
        return attributes;
    }

    /** The packet of each potion effect, by the ID of the effect. */
    Map<Integer, byte[]> effects() {
        return effects;
    }

    int[] passengers() {
        return passengers;
    }

    void setPassengers(int[] ids) {
        passengers = ids;
    }

    /** The packet that connects a lead to it, or null if it never had one. */
    byte @Nullable [] leash() {
        return leash;
    }

    void setLeash(byte[] packet) {
        leash = packet;
    }

    /** The ID of what it rides, or {@link #NONE}. */
    int vehicle() {
        return vehicle;
    }

    void setVehicle(int id) {
        vehicle = id;
    }

    /** Whether the client knows this entity. */
    boolean isShown() {
        return shown;
    }

    void setShown(boolean value) {
        shown = value;
    }

    /** Whether the player shot it. Players notice when their own arrow disappears. */
    boolean isAlwaysVisible() {
        return ownProjectile;
    }

    /** Whether the player will teleport to where it lands. */
    boolean isOwnPearl() {
        return ownProjectile && pearl;
    }

    /** Turns the number of an entity type into its name. */
    @FunctionalInterface
    interface EntityTypeNames {
        String name(int type);
    }
}
