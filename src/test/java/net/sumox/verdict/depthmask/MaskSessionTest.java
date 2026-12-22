package net.sumox.verdict.depthmask;

import static net.sumox.verdict.depthmask.FakeServer.BEDROCK;
import static net.sumox.verdict.depthmask.FakeServer.DEEPSLATE;
import static net.sumox.verdict.depthmask.FakeServer.DIAMONDS;
import static net.sumox.verdict.depthmask.FakeServer.STONE;
import static net.sumox.verdict.depthmask.FakeServer.doubles;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.sumox.verdict.world.BlockSection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.EnumSource;

/** Decodes every packet that leaves the server and compares it with the real world. */
@ParameterizedClass
@EnumSource(names = {"V_26_2", "V_26_3"})
class MaskSessionTest {
    private final ServerVersion version;
    private final FakeServer server;
    private final FakeClient client;
    private final List<FakeChunk> world = new ArrayList<>();

    MaskSessionTest(ServerVersion version) {
        this.version = version;
        server = new FakeServer(version, FakeServer.settings());
        client = server.client();
    }

    private void sendWorld(int radius) {
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                FakeChunk chunk = new FakeChunk(x, z).base();
                world.add(chunk);
                chunk.send(server);
            }
        }
    }

    private FakeChunk home() {
        return world.stream()
                .filter(chunk -> chunk.chunkX() == 0 && chunk.chunkZ() == 0)
                .findFirst()
                .orElseThrow();
    }

    private void assertMasked(FakeChunk chunk) {
        int[][] shown = client.chunks().get(MaskedChunk.key(chunk.chunkX(), chunk.chunkZ()));
        for (int section = 0; section < 4; section++) {
            for (int i = 0; i < BlockSection.SIZE; i++) {
                int expected = section == 0 && i < 256 ? BEDROCK : DEEPSLATE;
                assertEquals(expected, shown[section][i], "section " + section + " index " + i);
            }
        }
        for (int section = 4; section < 24; section++) {
            assertArrayEquals(chunk.blocks()[section], shown[section]);
        }
    }

    private void assertReal(FakeChunk chunk) {
        assertArrayEquals(chunk.blocks(), client.chunks().get(MaskedChunk.key(chunk.chunkX(), chunk.chunkZ())));
    }

    /** The bytes that prove that something real got through. */
    private void assertNoSecrets() {
        world.forEach(this::assertMasked);
        assertTrue(
                client.blockEntities().isEmpty(), () -> client.blockEntities().toString());
        client.blockLight()
                .values()
                .forEach(layers ->
                        layers.forEach((section, layer) -> assertTrue(layer.isEmpty(), "light in section " + section)));
    }

    /** A step of an entity, in 1/4096 of a block. */
    private ByteWriter move(int entity, int x, int y, int z) {
        ByteWriter body = new ByteWriter(16).writeVarInt(entity);
        if (version.isNewerThanOrEquals(ServerVersion.V_26_3)) {
            // Two steps: first up, then to the place it goes to.
            body.writeVarInt(2 << 1 | 1)
                    .writeVarInt(1)
                    .writeShort(0)
                    .writeShort(10)
                    .writeShort(0);
            return body.writeVarInt(1).writeShort(x).writeShort(y - 10).writeShort(z);
        }
        return body.writeShort(x).writeShort(y).writeShort(z).writeByte(1);
    }

    @Test
    void surfacePlayerGetsNothingRealFromBelow() throws Exception {
        server.join(64);
        sendWorld(2);
        server.finishSearch(64);

        assertNoSecrets();
        assertEquals(25 * 4, server.session().report().maskedSections());
        assertEquals(MaskReport.State.MASKED, server.session().report().state());
    }

    @Test
    void clientCalculatesLightAgainForBlocksThatChangedWhileHidden() {
        server.join(64);
        sendWorld(0);
        block(5, -20, 5, DIAMONDS);
        home().set(5, -20, 5, DIAMONDS);
        server.tick(8.5, 10, 8.5, 0, false);
        assertReal(home());

        client.packets().clear();
        server.ticks(5, 10);
        List<PacketType.Play.Server> sent =
                client.packets().stream().map(FakeServer.Sent::type).toList();
        // Another block and the real one, in the same bundle.
        assertEquals(
                List.of(
                        PacketType.Play.Server.BUNDLE,
                        PacketType.Play.Server.MULTI_BLOCK_CHANGE,
                        PacketType.Play.Server.MULTI_BLOCK_CHANGE,
                        PacketType.Play.Server.BUNDLE),
                sent);
        assertReal(home());
    }

    @Test
    void equipmentOfAnUnknownEntityIsNotSent() {
        server.join(64);
        client.packets().clear();

        server.send(
                PacketType.Play.Server.ENTITY_EQUIPMENT,
                new ByteWriter(16).writeVarInt(20).writeByte(0).writeByte(0));
        assertEquals(List.of(), client.packets());
        server.send(
                PacketType.Play.Server.ENTITY_EQUIPMENT,
                new ByteWriter(16).writeVarInt(FakeServer.OWN_ID).writeByte(0).writeByte(0));
        assertEquals(1, client.packets().size());
    }

    @Test
    void changesBelowTheLimitAreNotSent() {
        server.join(64);
        sendWorld(0);
        client.packets().clear();

        block(5, -20, 5, DIAMONDS);
        server.send(
                PacketType.Play.Server.MULTI_BLOCK_CHANGE,
                new ByteWriter(16).writeLong(-1 & 0xFFFFF).writeVarInt(1).writeVarLong((long) DIAMONDS << 12));
        server.send(
                PacketType.Play.Server.BLOCK_ENTITY_DATA,
                new ByteWriter(16).writeLong(position(6, -30, 6)).writeVarInt(9).writeBytes(new byte[] {10, 0}));
        server.send(
                PacketType.Play.Server.BLOCK_BREAK_ANIMATION,
                new ByteWriter(16).writeVarInt(5).writeLong(position(6, -30, 6)).writeByte(3));
        server.send(
                PacketType.Play.Server.BLOCK_ACTION,
                new ByteWriter(16)
                        .writeLong(position(6, -30, 6))
                        .writeByte(1)
                        .writeByte(1)
                        .writeVarInt(9));

        assertEquals(List.of(), client.packets());
        block(5, 20, 5, DIAMONDS);
        assertEquals(DIAMONDS, client.block(5, 20, 5));
    }

    @Test
    void lightUpdatesOnlyShowWhatIsVisible() {
        server.join(64);
        sendWorld(0);
        LightData light = new LightData(26);
        byte[] bright = new byte[LightLayer.SIZE];
        bright[0] = 15;
        light.set(2, null, new LightLayer(bright));
        light.set(8, null, new LightLayer(bright));
        ByteWriter body = new ByteWriter(5000).writeVarInt(0).writeVarInt(0);
        light.write(body, LightFormat.ofServer());
        server.send(PacketType.Play.Server.UPDATE_LIGHT, body);

        assertTrue(client.blockLight().get(0L).get(2).isEmpty());
        assertFalse(client.blockLight().get(0L).get(8).isEmpty());

        server.ticks(2, 20);
        assertFalse(client.blockLight().get(0L).get(2).isEmpty());
    }

    @Test
    void goingDownRevealsEverythingAndGoingUpHidesItAfterTheDelay() throws Exception {
        server.join(64);
        sendWorld(2);
        server.ticks(20, 25);
        world.forEach(this::assertMasked);

        server.ticks(20, 24);
        world.forEach(this::assertReal);
        assertEquals(25, client.blockEntities().size());
        assertFalse(client.blockLight().get(0L).get(3).isEmpty());
        assertEquals(MaskReport.State.REVEALED, server.session().report().state());

        // Going up and down around the limit changes nothing.
        client.packets().clear();
        for (int i = 0; i < 10; i++) {
            server.ticks(100, 40);
            server.ticks(5, 30);
        }
        assertTrue(client.packets().stream().noneMatch(packet -> packet.type() == PacketType.Play.Server.BUNDLE));

        server.ticks(199, 40);
        world.forEach(this::assertReal);
        server.finishSearch(40);
        server.ticks(30, 40);
        assertNoSecrets();
    }

    @Test
    void closeSectionsIgnoreTheLimitPerTick() {
        server.join(64);
        sendWorld(4);
        server.ticks(1, 20);

        for (FakeChunk chunk : world) {
            if (Math.abs(chunk.chunkX()) <= 2 && Math.abs(chunk.chunkZ()) <= 2) {
                assertReal(chunk);
            }
        }
        assertTrue(server.session().report().maskedSections() > 0);
        server.ticks(30, 20);
        world.forEach(this::assertReal);
    }

    @Test
    void fallingRevealsEarlier() {
        server.join(64);
        sendWorld(0);
        server.tick(8.5, 60, 8.5, 1, false);
        assertMasked(home());

        server.tick(8.5, 60, 8.5, 3.7, false);
        assertReal(home());
    }

    @Test
    void fallingRevealsEarlierWhenTheServerDoesNotKnowTheSpeed() {
        server.join(64);
        sendWorld(0);
        for (int y = 64; y >= 49; y -= 3) {
            server.ticks(1, y);
        }
        assertReal(home());
    }

    @Test
    void blockChangesDuringARevealLeaveNoGhostBlocks() {
        server.join(64);
        sendWorld(4);
        FakeChunk far = world.getFirst();
        int x = far.chunkX() * 16 + 5;
        int z = far.chunkZ() * 16 + 5;
        // One change before, some in the middle, and one after the section was sent.
        for (int tick = 0; tick < 30; tick++) {
            int state = tick % 2 == 0 ? DIAMONDS : 0;
            block(x, -20, z, state);
            block(5, -20, 5, state);
            far.set(5, -20, 5, state);
            home().set(5, -20, 5, state);
            server.ticks(1, 20);
        }

        world.forEach(this::assertReal);
    }

    @Test
    void destroyedBlockEntityStaysAway() {
        server.join(64);
        sendWorld(0);
        block(6, -30, 6, STONE);
        server.ticks(2, 10);

        assertTrue(client.blockEntities().isEmpty());
        assertEquals(STONE, client.block(6, -30, 6));
    }

    @Test
    void joiningUndergroundShowsEverythingAtOnce() {
        server.join(-30);
        sendWorld(2);

        world.forEach(this::assertReal);
        assertFalse(client.received(PacketType.Play.Server.MULTI_BLOCK_CHANGE));
    }

    @Test
    void teleportingDownShowsTheDestinationBeforeTheTeleport() {
        server.join(64);
        sendWorld(1);
        client.packets().clear();
        server.teleport(8.5, -29, 8.5);

        world.forEach(this::assertReal);
        assertEquals(
                PacketType.Play.Server.PLAYER_POSITION_AND_LOOK,
                client.packets().getLast().type());
    }

    @Test
    void teleportingUpHidesNewChunksRightAway() {
        server.join(-30);
        sendWorld(0);
        server.teleport(1000, 80, 1000);
        FakeChunk chunk = new FakeChunk(62, 62).base();
        chunk.send(server);

        assertMasked(chunk);
    }

    @Test
    void shaftIsVisibleFromAbove() throws Exception {
        FakeChunk shaft = new FakeChunk(0, 0).base();
        shaft.dig(8, -30, 63, 8);
        world.add(shaft);
        server.join(64);
        shaft.send(server);

        // Without waiting for another thread, so the player never sees it change.
        assertEquals(0, client.block(8, -1, 8));
        assertEquals(DIAMONDS, client.block(5, -30, 5));
        server.finishSearch(64);
        assertEquals(0, client.block(8, -20, 8));
    }

    @Test
    void newShaftIsFoundAndHiddenAgainAfterTheDelay() throws Exception {
        server.join(64);
        sendWorld(1);
        server.finishSearch(64);
        assertEquals(DEEPSLATE, client.block(8, -10, 8));
        for (int y = -30; y < 64; y++) {
            block(8, y, 8, 0);
            home().set(8, y, 8, 0);
        }
        server.finishSearch(64);
        assertEquals(0, client.block(8, -10, 8));

        for (int y = -30; y < 64; y++) {
            block(8, y, 8, STONE);
            home().set(8, y, 8, STONE);
        }
        server.finishSearch(64);
        assertEquals(STONE, client.block(8, -10, 8));
        // Then the whole view is searched again, and the delay of 10 seconds starts.
        server.ticks(20, 64);
        server.finishSearch(64);
        server.ticks(210, 64);
        assertEquals(DEEPSLATE, client.block(8, -10, 8));
    }

    @Test
    void searchFromThePreviousWorldIsIgnored() throws Exception {
        FakeChunk shaft = new FakeChunk(0, 0).base();
        shaft.dig(8, -30, 63, 8);
        server.join(64);
        shaft.send(server);
        // The result is ready, but the player changes worlds before it is used.
        server.ticks(6, 64);
        Thread.sleep(200);
        server.join(64);
        sendWorld(0);

        server.ticks(6, 64);
        assertEquals(DEEPSLATE, client.block(8, -10, 8));
        server.finishSearch(64);
        assertEquals(DEEPSLATE, client.block(8, -10, 8));
    }

    @Test
    void climbingOutNeverHidesAnOpeningThePlayerLooksInto() throws Exception {
        FakeChunk shaft = new FakeChunk(0, 0).base();
        shaft.dig(8, -30, 63, 8);
        FakeChunk closed = new FakeChunk(3, 0).base();
        server.join(20);
        shaft.send(server);
        closed.send(server);

        for (int i = 0; i < 260; i++) {
            server.ticks(1, 64);
            assertEquals(0, client.block(8, -20, 8), "tick " + i);
        }
        server.finishSearch(64);
        server.finishSearch(64);
        assertEquals(0, client.block(8, -20, 8));
        assertMasked(closed);
    }

    @Test
    void caveBehindAnOpeningOfAnotherChunkIsThereWhenItsChunkArrives() {
        FakeChunk ravine = new FakeChunk(0, 0).base();
        FakeChunk cave = new FakeChunk(1, 0).base();
        for (int z = 6; z <= 10; z++) {
            for (int x = 10; x < 16; x++) {
                ravine.dig(x, -20, 63, z);
            }
            cave.dig(0, -20, -5, z);
        }
        server.join(64);
        ravine.send(server);
        cave.send(server);

        assertEquals(0, client.block(16, -10, 8));
    }

    @Test
    void entityThatIsSentTwiceIsInTheRightPlace() {
        server.join(64);
        sendWorld(0);
        spawn(20, 5.5, 1, 5.5);
        server.send(PacketType.Play.Server.ENTITY_RELATIVE_MOVE, move(20, 0, -5 * 4096, 0));
        spawn(20, 5.5, 64, 5.5);
        spawn(21, 5.5, 64, 5.5);
        spawn(21, 5.5, -29, 5.5);

        server.ticks(2, 64);
        assertEquals(Set.of(20), client.entities().keySet());
    }

    @Test
    void worldChangeAfterDisablingIsNotHidden() {
        server.join(64);
        sendWorld(0);
        server.close();
        world.clear();
        server.join(64);
        sendWorld(1);

        world.forEach(this::assertReal);
    }

    @Test
    void bypassAlsoWorksRightAfterAWorldChange() {
        server.join(64);
        server.tick(8.5, 64, 8.5, 0, true);
        server.join(64);
        sendWorld(1);

        world.forEach(this::assertReal);
    }

    @Test
    void entitiesBelowAreHiddenUntilTheReveal() {
        server.join(64);
        sendWorld(0);
        spawn(20, 5.5, -29, 5.5);
        spawn(21, 5.5, 64, 5.5);
        server.ticks(2, 64);
        assertEquals(Set.of(21), client.entities().keySet());

        // Moves 1.5 blocks while hidden.
        client.packets().clear();
        server.send(PacketType.Play.Server.ENTITY_RELATIVE_MOVE, move(20, 6144, 0, 0));
        assertEquals(List.of(), client.packets());

        server.ticks(2, 20);
        assertArrayEquals(new double[] {7, -29, 5.5}, client.entities().get(20));
    }

    @Test
    void entityThatGoesBelowTheLimitDisappearsBeforeItsPositionIsSent() {
        server.join(64);
        sendWorld(0);
        spawn(20, 5.5, 0.5, 5.5);
        client.packets().clear();
        // 7 blocks down.
        server.send(PacketType.Play.Server.ENTITY_RELATIVE_MOVE, move(20, 0, -28672, 0));
        assertEquals(List.of(), client.packets());
        server.ticks(1, 64);
        assertTrue(client.entities().isEmpty());

        server.send(PacketType.Play.Server.ENTITY_RELATIVE_MOVE, move(20, 0, 28672, 0));
        server.ticks(1, 64);
        assertArrayEquals(new double[] {5.5, 0.5, 5.5}, client.entities().get(20));
    }

    @Test
    void bypassSeesEverything() {
        server.join(64);
        sendWorld(0);
        server.tick(8.5, 64, 8.5, 0, true);

        assertReal(home());
    }

    @Test
    void previewIgnoresOpeningsAndEndsBelow() throws Exception {
        server.join(64);
        FakeChunk shaft = new FakeChunk(0, 0).base().dig(8, -30, 63, 8);
        shaft.send(server);
        server.finishSearch(64);
        assertNotEquals(DEEPSLATE, client.block(8, -10, 8));

        assertTrue(server.session().setPreview(true));
        server.ticks(2, 64);
        assertMasked(shaft);

        server.ticks(2, 10);
        assertReal(shaft);
        assertTrue(server.session().takePreviewEnded());
        assertFalse(server.session().setPreview(true));
    }

    @Test
    void otherWorldsAreUntouched() {
        server.enter("minecraft:the_nether");
        server.teleport(8.5, 64, 8.5);
        sendWorld(0);

        assertReal(home());
    }

    @Test
    void showAllRestoresTheRealWorld() {
        server.join(64);
        sendWorld(1);
        spawn(20, 5.5, -29, 5.5);
        server.session().showAll(server.now());
        server.ticks(1, 64);

        world.forEach(this::assertReal);
    }

    @Test
    void brokenPacketShowsEverything() {
        server.join(64);
        sendWorld(0);
        server.send(PacketType.Play.Server.ENTITY_METADATA, new ByteWriter(1).writeByte(-1));
        assertEquals(MaskReport.State.FAILED, server.session().report().state());

        server.ticks(2, 64);
        assertReal(home());
    }

    @Test
    void explosionAndBrokenBlockKeepOnlyTheirSound() {
        server.join(64);
        sendWorld(0);
        client.packets().clear();
        server.send(
                PacketType.Play.Server.EFFECT,
                new ByteWriter(20)
                        .writeInt(2001)
                        .writeLong(position(5, -20, 5))
                        .writeInt(DIAMONDS)
                        .writeByte(0));
        ByteReader effect = new ByteReader(client.packets().getFirst().body());
        assertEquals(2001, effect.readInt());
        effect.readLong();
        assertEquals(DEEPSLATE, effect.readInt());

        // The dust of redstone, for example, which has no sound.
        client.packets().clear();
        server.send(
                PacketType.Play.Server.EFFECT,
                new ByteWriter(20)
                        .writeInt(2005)
                        .writeLong(position(5, -20, 5))
                        .writeInt(1)
                        .writeByte(0));
        assertEquals(List.of(), client.packets());
    }

    @Test
    void riderAppearsTogetherWithItsVehicle() {
        server.join(64);
        sendWorld(0);
        spawn(20, 5.5, -29, 5.5);
        spawn(21, 5.5, -29, 5.5);
        server.send(PacketType.Play.Server.SET_PASSENGERS, passengers(20, 21));
        // Riders don't get packets about their position, so it has to come from the vehicle.
        server.send(PacketType.Play.Server.ENTITY_RELATIVE_MOVE, move(20, 0, 28672, 0));
        assertEquals(Set.of(), client.entities().keySet());

        client.packets().clear();
        server.ticks(1, 10);
        assertEquals(Set.of(20, 21), client.entities().keySet());
        FakeServer.Sent last = client.packets().getLast();
        assertEquals(PacketType.Play.Server.SET_PASSENGERS, last.type());
        assertArrayEquals(passengers(20, 21).toByteArray(), last.body());
    }

    @Test
    void vehicleOfThePlayerStaysVisible() {
        server.join(64);
        sendWorld(0);
        spawn(20, 5.5, 5, 5.5);
        server.send(PacketType.Play.Server.SET_PASSENGERS, passengers(20, FakeServer.OWN_ID));
        server.ticks(1, 64);
        server.send(PacketType.Play.Server.ENTITY_RELATIVE_MOVE, move(20, 0, -28672, 0));
        server.ticks(1, 64);

        assertEquals(Set.of(20), client.entities().keySet());
    }

    @Test
    void entityRemovedWhileHiddenNeverAppears() {
        server.join(64);
        sendWorld(0);
        spawn(20, 5.5, -29, 5.5);
        client.packets().clear();
        server.send(
                PacketType.Play.Server.DESTROY_ENTITIES,
                new ByteWriter(4).writeVarInt(1).writeVarInt(20));
        assertEquals(List.of(), client.packets());

        server.ticks(2, 10);
        assertEquals(Set.of(), client.entities().keySet());
    }

    private static ByteWriter passengers(int vehicle, int rider) {
        return new ByteWriter(8).writeVarInt(vehicle).writeVarInt(1).writeVarInt(rider);
    }

    private void block(int x, int y, int z, int state) {
        server.send(
                PacketType.Play.Server.BLOCK_CHANGE,
                new ByteWriter(16).writeLong(position(x, y, z)).writeVarInt(state));
    }

    private void spawn(int id, double x, double y, double z) {
        ByteWriter body =
                new ByteWriter(64).writeVarInt(id).writeLong(1).writeLong(id).writeVarInt(1);
        doubles(body, x, y, z);
        server.send(
                PacketType.Play.Server.SPAWN_ENTITY,
                body.writeByte(0).writeByte(0).writeByte(0).writeByte(0).writeVarInt(0));
    }

    private static long position(long x, long y, long z) {
        return (x & 0x3FFFFFF) << 38 | (z & 0x3FFFFFF) << 12 | y & 0xFFF;
    }
}
