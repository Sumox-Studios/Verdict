package net.sumox.verdict.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashSet;
import java.util.Set;
import net.sumox.verdict.latency.TransactionTracker;
import org.junit.jupiter.api.Test;

class ClientWorldTest {
    private static final int STONE = 1;
    private static final int GLASS = 562;
    private static final int MIN_Y = -64;

    private final TransactionTracker transactions = new TransactionTracker();
    private final SectionCache cache = new SectionCache();
    private final ClientWorld world = new ClientWorld(transactions, cache);
    private long now;

    /** Makes the client handle everything sent so far. */
    private void arrive() {
        transactions.receive(transactions.send(now), now);
        world.settle(now);
    }

    private void loadStone(int chunkX, int chunkZ) {
        BlockSection[] sections = {BlockSection.uniform(STONE), BlockSection.uniform(Blocks.AIR)};
        world.sendChunk(chunkX, chunkZ, MIN_Y, sections);
    }

    private Set<Integer> possible(int x, int y, int z) {
        Set<Integer> states = new HashSet<>();
        world.forEachPossible(x, y, z, states::add);
        return states;
    }

    @Test
    void unloadedChunksAreUnknownAndNotAir() {
        assertEquals(Blocks.UNKNOWN, world.get(0, 0, 0));
        assertEquals(Set.of(Blocks.UNKNOWN), possible(0, 0, 0));

        loadStone(0, 0);
        arrive();
        assertEquals(STONE, world.get(15, MIN_Y, 15));
        assertEquals(Blocks.AIR, world.get(15, MIN_Y + 16, 15));
        assertEquals(Blocks.UNKNOWN, world.get(16, MIN_Y, 15));

        world.sendUnload(0, 0);
        arrive();
        assertEquals(Blocks.UNKNOWN, world.get(15, MIN_Y, 15));
    }

    @Test
    void outsideTheBuildHeightIsAir() {
        loadStone(0, 0);
        arrive();

        assertEquals(Blocks.AIR, world.get(0, MIN_Y - 1, 0));
        assertEquals(Blocks.AIR, world.get(0, MIN_Y + 32, 0));
    }

    @Test
    void negativeCoordinatesFindTheRightChunk() {
        loadStone(-1, -2);
        arrive();
        world.sendBlock(-1, MIN_Y + 3, -17, GLASS);
        arrive();

        assertEquals(GLASS, world.get(-1, MIN_Y + 3, -17));
        assertEquals(STONE, world.get(-2, MIN_Y + 3, -17));
        assertEquals(STONE, world.get(-16, MIN_Y, -32));
        assertEquals(Blocks.UNKNOWN, world.get(-17, MIN_Y, -32));
    }

    @Test
    void blocksInTransitCanBeBothStates() {
        loadStone(0, 0);
        arrive();
        int before = transactions.send(now);
        world.sendBlock(1, MIN_Y, 1, GLASS);
        int after = transactions.send(now);

        assertEquals(STONE, world.get(1, MIN_Y, 1));

        transactions.receive(before, now);
        world.settle(now);
        assertEquals(Blocks.UNKNOWN, world.get(1, MIN_Y, 1));
        assertEquals(Set.of(STONE, GLASS), possible(1, MIN_Y, 1));
        assertEquals(STONE, world.get(2, MIN_Y, 1));

        transactions.receive(after, now);
        world.settle(now);
        assertEquals(GLASS, world.get(1, MIN_Y, 1));
        assertEquals(Set.of(GLASS), possible(1, MIN_Y, 1));
    }

    @Test
    void replacedSectionsCanBeBothUntilTheyArrive() {
        loadStone(0, 0);
        arrive();
        world.sendSection(0, MIN_Y >> 4, 0, BlockSection.uniform(GLASS));

        assertEquals(Set.of(STONE, GLASS), possible(5, MIN_Y + 5, 5));
        assertEquals(Blocks.UNKNOWN, world.get(5, MIN_Y + 5, 5));
        assertEquals(Blocks.AIR, world.get(5, MIN_Y + 16, 5));
        arrive();
        assertEquals(GLASS, world.get(5, MIN_Y + 5, 5));
    }

    @Test
    void chunksInTransitMayStillBeMissing() {
        loadStone(0, 0);

        assertEquals(Set.of(Blocks.UNKNOWN, STONE), possible(0, MIN_Y, 0));
        assertEquals(Blocks.UNKNOWN, world.get(0, MIN_Y, 0));
    }

    @Test
    void newWorldForgetsEverything() {
        loadStone(0, 0);
        arrive();
        world.sendReset();

        assertEquals(Set.of(STONE, Blocks.UNKNOWN), possible(0, MIN_Y, 0));

        arrive();
        assertEquals(0, world.chunkCount());
    }

    @Test
    void ownChangesAreUnknownUntilConfirmed() {
        loadStone(0, 0);
        arrive();
        world.predict(5, MIN_Y, 5, 1, 7);

        assertEquals(Blocks.UNKNOWN, world.get(6, MIN_Y, 5));
        assertEquals(STONE, world.get(7, MIN_Y, 5));

        world.sendAcknowledgement(6);
        arrive();
        assertEquals(Blocks.UNKNOWN, world.get(5, MIN_Y, 5));

        world.sendBlock(5, MIN_Y, 5, Blocks.AIR);
        world.sendAcknowledgement(7);
        assertEquals(Blocks.UNKNOWN, world.get(5, MIN_Y, 5));
        arrive();
        assertEquals(Blocks.AIR, world.get(5, MIN_Y, 5));
        assertEquals(STONE, world.get(6, MIN_Y, 5));
    }

    @Test
    void movingPistonsMakeTheAreaUnknownForAShortTime() {
        loadStone(0, 0);
        arrive();
        world.sendPiston(0, MIN_Y, 0);
        arrive();
        assertEquals(Blocks.UNKNOWN, world.get(ClientWorld.PISTON_RADIUS, MIN_Y, 0));
        assertEquals(STONE, world.get(ClientWorld.PISTON_RADIUS + 1, MIN_Y, 0));

        now += ClientWorld.PISTON_NANOS;
        world.sendPiston(0, MIN_Y, 0);
        arrive();
        now += ClientWorld.PISTON_NANOS;
        arrive();
        assertEquals(Blocks.UNKNOWN, world.get(0, MIN_Y, 0));

        now++;
        arrive();
        assertEquals(STONE, world.get(0, MIN_Y, 0));
    }

    @Test
    void oneClientsChangesDoNotAffectAnother() {
        ClientWorld other = new ClientWorld(transactions, cache);
        BlockSection[] sections = {cache.share(BlockSection.uniform(STONE))};
        world.sendChunk(0, 0, MIN_Y, sections);
        other.sendChunk(0, 0, MIN_Y, sections);
        for (int i = 0; i < BlockSection.SIZE; i++) {
            world.sendBlock(i & 15, MIN_Y + (i >> 8), i >> 4 & 15, GLASS);
        }
        arrive();
        other.settle(now);

        assertEquals(GLASS, world.get(3, MIN_Y + 3, 3));
        assertEquals(STONE, other.get(3, MIN_Y + 3, 3));
    }

    @Test
    void manyChangesKeepEveryBlockCorrect() {
        loadStone(0, 0);
        for (int i = 0; i < ChunkView.MAX_OVERRIDES * 3; i++) {
            int state = i % 5 == 0 ? Blocks.UNKNOWN : 100 + i;
            world.sendBlock(i & 15, MIN_Y + (i >> 8), i >> 4 & 15, state);
        }
        arrive();

        for (int i = 0; i < ChunkView.MAX_OVERRIDES * 3; i++) {
            int state = i % 5 == 0 ? Blocks.UNKNOWN : 100 + i;
            assertEquals(state, world.get(i & 15, MIN_Y + (i >> 8), i >> 4 & 15));
        }
        assertEquals(STONE, world.get(0, MIN_Y + 15, 0));
        assertEquals(Blocks.AIR, world.get(0, MIN_Y + 16, 0));
    }
}
