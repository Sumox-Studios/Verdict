package net.sumox.verdict.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.teleport.RelativeFlag;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.sumox.verdict.client.Teleports.Teleport;
import net.sumox.verdict.world.SectionCache;
import org.junit.jupiter.api.Test;

class ClientStateTest {
    private final ClientState state = new ClientState(UUID.randomUUID(), ClientVersion.V_26_2, 5, new SectionCache());

    private static Teleport teleport(int id, double x, double y, double z, RelativeFlag flags) {
        return new Teleport(id, x, y, z, 0, 0, flags);
    }

    private void arrive() {
        state.pong(state.nextPing(0), 0);
    }

    @Test
    void teleportMovesThePlayerOnlyOnceConfirmed() {
        state.teleports().send(teleport(1, 10, 64, 10, RelativeFlag.NONE));
        state.teleports()
                .send(teleport(2, 5, 0, 0, RelativeFlag.X.or(RelativeFlag.Y).or(RelativeFlag.Z)));
        assertEquals(0, state.movement().x());

        assertTrue(state.teleports().confirm(1, state.movement()));
        assertEquals(10, state.movement().x());
        assertTrue(state.teleports().isPending());

        assertTrue(state.teleports().confirm(2, state.movement()));
        assertEquals(15, state.movement().x());
        assertEquals(64, state.movement().y());
        assertFalse(state.teleports().isPending());
    }

    @Test
    void madeUpTeleportConfirmationsDoNothing() {
        state.teleports().send(teleport(1, 10, 64, 10, RelativeFlag.NONE));

        assertFalse(state.teleports().confirm(9, state.movement()));
        assertEquals(1, state.teleports().unexpected());
        assertTrue(state.teleports().isPending());
        assertFalse(state.teleports().consumeConfirmed());
    }

    @Test
    void remembersRecentMovement() {
        Movement movement = state.movement();
        assertNull(movement.history(0));

        for (int i = 0; i < Movement.HISTORY + 5; i++) {
            movement.move(i, 0, 0);
            movement.finish(true, false, false, i);
        }

        assertEquals(Movement.HISTORY + 4, movement.history(0).x());
        assertEquals(5, movement.history(Movement.HISTORY - 1).x());
        assertNull(movement.history(Movement.HISTORY));
    }

    @Test
    void effectsBuildOnChangesThatAreStillOpen() {
        state.sendEffect("speed", 1);
        state.sendEffect("jump_boost", 0);
        state.sendEffectRemoved("speed");
        assertEquals(Map.of(), state.effects().get());

        arrive();
        assertEquals(Map.of("jump_boost", 0), state.effects().get());
    }

    @Test
    void knockbackStaysUntilTheClientMovedWithIt() {
        int before = state.nextPing(0);
        state.knockback().send(0, 0.4, 0, false);
        assertTrue(state.knockback().possible().isEmpty());

        state.pong(before, 0);
        state.knockback().moved();
        state.knockback().moved();
        assertEquals(1, state.knockback().possible().size());

        arrive();
        state.knockback().moved();
        assertEquals(1, state.knockback().possible().size());
        state.knockback().moved();
        assertEquals(0, state.knockback().pendingCount());
    }

    @Test
    void respawnResetsWhatTheClientForgets() {
        state.vehicle().send(3);
        state.sendEffect("speed", 1);
        arrive();
        state.enterWorld(5, GameMode.CREATIVE);

        assertEquals(3, state.vehicle().get());
        assertEquals(GameMode.SURVIVAL, state.gameMode().get());

        arrive();
        assertEquals(ClientState.NO_VEHICLE, state.vehicle().get());
        assertEquals(Map.of(), state.effects().get());
        assertEquals(GameMode.CREATIVE, state.gameMode().get());
    }

    @Test
    void silentClientIsNotTrustedUntilItHasCaughtUp() {
        long timeout = TimeUnit.SECONDS.toNanos(31);
        int first = state.nextPing(0);
        state.gameMode().send(GameMode.CREATIVE);
        int second = state.nextPing(0);
        state.giveUpIfTimedOut(1);
        assertTrue(state.isTrusted());

        state.giveUpIfTimedOut(timeout);
        assertFalse(state.isTrusted());
        assertEquals(0, state.gameMode().pendingCount());

        state.pong(first, timeout);
        assertFalse(state.isTrusted());
        state.pong(second, timeout);
        assertTrue(state.isTrusted());
    }
}
