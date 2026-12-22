package net.sumox.verdict.client;

import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.sumox.verdict.latency.Compensated;
import net.sumox.verdict.latency.TransactionTracker;
import net.sumox.verdict.world.ClientWorld;
import net.sumox.verdict.world.SectionCache;

/**
 * Everything one client knows and claims, at the moment of its latest packet.
 *
 * <p>Belongs to one connection. All access must hold this object's monitor. Packets are handled on the connection's
 * network thread, so the lock is only contended when a command reads the state or another plugin injects packets from
 * its own thread. Nothing in here may touch the real world or its entities.
 */
public final class ClientState {
    public static final int NO_VEHICLE = -1;

    private final UUID uuid;
    private final ClientVersion version;
    private final TransactionTracker transactions = new TransactionTracker();
    private final Movement movement = new Movement();
    private final Teleports teleports = new Teleports();
    private final Knockback knockback = new Knockback(transactions);
    private final ClientWorld world;
    private final Compensated<GameMode> gameMode = new Compensated<>(transactions, GameMode.SURVIVAL);
    private final Compensated<Abilities> abilities = new Compensated<>(transactions, Abilities.DEFAULT);
    private final Compensated<Map<String, Integer>> effects = new Compensated<>(transactions, Map.of());
    private final Compensated<Map<String, Double>> attributes = new Compensated<>(transactions, Map.of());
    private final Compensated<Integer> vehicle = new Compensated<>(transactions, NO_VEHICLE);
    private final Compensated<Integer> heldSlot = new Compensated<>(transactions, 0);

    private int entityId;
    private boolean changedSincePing;
    private boolean broken;
    // Everything up to this ping was applied without waiting for the client.
    private long untrustedUntil = -1;

    public ClientState(UUID uuid, ClientVersion version, int entityId, SectionCache cache) {
        this.uuid = uuid;
        this.version = version;
        this.entityId = entityId;
        this.world = new ClientWorld(transactions, cache);
    }

    // Pings

    /** Starts a new transaction, see {@link TransactionTracker#send}. */
    int nextPing(long now) {
        changedSincePing = false;
        return transactions.send(now);
    }

    /** Remembers that something was sent, so a ping is needed to find out when the client has handled it. */
    void markChanged() {
        changedSincePing = true;
    }

    boolean changedSincePing() {
        return changedSincePing;
    }

    /** Handles an answer to a ping and applies everything the client has handled by now. */
    void pong(int id, long now) {
        if (transactions.receive(id, now)) {
            settle(now);
        }
    }

    private void settle(long now) {
        world.settle(now);
        gameMode.settle();
        abilities.settle();
        effects.settle();
        attributes.settle();
        vehicle.settle();
        heldSlot.settle();
    }

    /**
     * Stops waiting for a client that doesn't answer, so the list of open changes can't grow forever. The state isn't
     * trusted until the client has caught up.
     */
    void giveUpIfTimedOut(long now) {
        if (!transactions.isTimedOut(now)) {
            return;
        }
        untrustedUntil = transactions.lastSent();
        world.settleAll();
        gameMode.settleAll();
        abilities.settleAll();
        effects.settleAll();
        attributes.settleAll();
        vehicle.settleAll();
        heldSlot.settleAll();
        knockback.clear();
    }

    /** Records that reading a packet failed, so this state is wrong from now on. */
    public void markBroken() {
        broken = true;
    }

    public boolean isBroken() {
        return broken;
    }

    /** Whether checks can use this state. If not, the player must not be checked. */
    public boolean isTrusted() {
        return !broken && transactions.mayHaveArrived(untrustedUntil);
    }

    // World changes

    /** Records that the client is entering a world, either on join or on respawn. */
    void enterWorld(int entityId, GameMode mode) {
        this.entityId = entityId;
        world.sendReset();
        gameMode.send(mode);
        effects.send(Map.of());
        vehicle.send(NO_VEHICLE);
        movement.clearHistory();
        knockback.clear();
        markChanged();
    }

    // Effects and attributes

    void sendEffect(String effect, int amplifier) {
        Map<String, Integer> changed = new HashMap<>(effects.latest());
        changed.put(effect, amplifier);
        effects.send(Map.copyOf(changed));
    }

    void sendEffectRemoved(String effect) {
        Map<String, Integer> changed = new HashMap<>(effects.latest());
        changed.remove(effect);
        effects.send(Map.copyOf(changed));
    }

    void sendAttributes(Map<String, Double> values) {
        Map<String, Double> changed = new HashMap<>(attributes.latest());
        changed.putAll(values);
        attributes.send(Map.copyOf(changed));
    }

    public UUID uuid() {
        return uuid;
    }

    public ClientVersion version() {
        return version;
    }

    public int entityId() {
        return entityId;
    }

    public TransactionTracker transactions() {
        return transactions;
    }

    public Movement movement() {
        return movement;
    }

    public Teleports teleports() {
        return teleports;
    }

    public Knockback knockback() {
        return knockback;
    }

    public ClientWorld world() {
        return world;
    }

    public Compensated<GameMode> gameMode() {
        return gameMode;
    }

    public Compensated<Abilities> abilities() {
        return abilities;
    }

    /** Active potion effects by key, with their amplifier. Level 1 of an effect has amplifier 0. */
    public Compensated<Map<String, Integer>> effects() {
        return effects;
    }

    /** Attribute values by key, with modifiers applied. Only holds attributes the server has sent. */
    public Compensated<Map<String, Double>> attributes() {
        return attributes;
    }

    /** The entity ID of the vehicle, or {@link #NO_VEHICLE}. */
    public Compensated<Integer> vehicle() {
        return vehicle;
    }

    /** The selected hotbar slot, from 0 to 8. */
    public Compensated<Integer> heldSlot() {
        return heldSlot;
    }
}
