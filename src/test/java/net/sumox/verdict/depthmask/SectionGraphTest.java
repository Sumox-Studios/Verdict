package net.sumox.verdict.depthmask;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.sumox.verdict.world.BlockSection;
import org.junit.jupiter.api.Test;

class SectionGraphTest {
    private final SectionGraph graph = new SectionGraph(state -> state != 0);

    @Test
    void solidSectionConnectsNothingAndAirEverything() {
        assertEquals(0, graph.connections(BlockSection.uniform(1)));
        assertEquals(SectionGraph.ALL, graph.connections(BlockSection.uniform(0)));
    }

    @Test
    void tunnelConnectsOnlyItsEnds() {
        int connections = graph.connections(BlockSection.create((x, y, z) -> y == 5 && z == 5 ? 0 : 1));

        assertTrue(SectionGraph.isConnected(connections, SectionGraph.WEST, SectionGraph.EAST));
        for (int a = 0; a < SectionGraph.SIDES; a++) {
            for (int b = a + 1; b < SectionGraph.SIDES; b++) {
                if (a != SectionGraph.WEST || b != SectionGraph.EAST) {
                    assertFalse(SectionGraph.isConnected(connections, a, b), a + " " + b);
                }
            }
        }
    }

    @Test
    void separateTunnelsStaySeparate() {
        int connections =
                graph.connections(BlockSection.create((x, y, z) -> y == 5 && z == 5 || x == 12 && z == 12 ? 0 : 1));

        assertTrue(SectionGraph.isConnected(connections, SectionGraph.WEST, SectionGraph.EAST));
        assertTrue(SectionGraph.isConnected(connections, SectionGraph.UP, SectionGraph.DOWN));
        assertFalse(SectionGraph.isConnected(connections, SectionGraph.UP, SectionGraph.EAST));
    }

    @Test
    void layerOfStoneSeparatesUpAndDown() {
        int connections = graph.connections(BlockSection.create((x, y, z) -> y == 8 ? 1 : 0));

        assertFalse(SectionGraph.isConnected(connections, SectionGraph.UP, SectionGraph.DOWN));
        assertTrue(SectionGraph.isConnected(connections, SectionGraph.UP, SectionGraph.NORTH));
    }
}
