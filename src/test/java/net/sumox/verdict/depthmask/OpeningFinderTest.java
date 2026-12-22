package net.sumox.verdict.depthmask;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import net.sumox.verdict.depthmask.OpeningFinder.Point;
import net.sumox.verdict.depthmask.OpeningFinder.SectionPosition;
import net.sumox.verdict.world.BlockSection;
import org.junit.jupiter.api.Test;

class OpeningFinderTest {
    private static final IntPredicate OPAQUE = state -> state != 0;
    private static final int MIN_Y = -64;

    private final Map<Long, int[][]> blocks = new HashMap<>();

    /** Solid ground up to a height, with nothing above it. */
    private void ground(int radius, int height) {
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                int[][] sections = new int[24][BlockSection.SIZE];
                for (int y = MIN_Y; y < height; y++) {
                    Arrays.fill(sections[y - MIN_Y >> 4], (y & 15) << 8, ((y & 15) << 8) + 256, 1);
                }
                blocks.put(MaskedChunk.key(x, z), sections);
            }
        }
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, int state) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    blocks.get(MaskedChunk.key(x >> 4, z >> 4))[y - MIN_Y >> 4][BlockSection.index(x, y, z)] = state;
                }
            }
        }
    }

    private Set<SectionPosition> visibleFrom(double x, double y, double z) {
        Map<Long, Column> columns = new HashMap<>();
        blocks.forEach((key, sections) -> columns.put(
                key,
                new Column(
                        (int) (key >> 32),
                        key.intValue(),
                        MIN_Y,
                        Arrays.stream(sections)
                                .map(states ->
                                        BlockSection.create((bx, by, bz) -> states[BlockSection.index(bx, by, bz)]))
                                .toArray(BlockSection[]::new))));
        OpeningFinder finder = new OpeningFinder(columns, new SectionGraph(OPAQUE), OPAQUE, 0, 0);
        return finder.find(finder.cameras(List.of(new Point(x, y, z))));
    }

    @Test
    void solidGroundHasNoOpenings() {
        ground(3, 64);

        assertEquals(Set.of(), visibleFrom(8, 65.6, 8));
    }

    @Test
    void closedCaveIsNotVisible() {
        ground(3, 64);
        fill(0, -20, 0, 15, 20, 15, 0);

        assertEquals(Set.of(), visibleFrom(8, 65.6, 8));
    }

    @Test
    void looksDownAShaftOnlyFromAbove() {
        ground(3, 64);
        fill(8, -40, 8, 8, 63, 8, 0);

        assertTrue(visibleFrom(8.5, 65.6, 8.5).contains(new SectionPosition(0, -3, 0)));
        assertEquals(Set.of(), visibleFrom(30, 65.6, 30));
    }

    @Test
    void looksIntoARavineFromTheEdge() {
        ground(3, 64);
        fill(-40, -30, 0, 40, 63, 20, 0);

        Set<SectionPosition> visible = visibleFrom(8, 65.6, -1);
        assertTrue(visible.contains(new SectionPosition(0, -1, 1)));
        assertFalse(visible.contains(new SectionPosition(0, -4, -2)));
    }

    @Test
    void thirdPersonCameraCanHangOverAShaftNextToThePlayer() {
        ground(3, 64);
        fill(10, -64, 10, 11, 63, 11, 0);

        // Too steep for the eyes, but not for a camera behind and above the player.
        assertTrue(visibleFrom(8.5, 65.6, 8.5).contains(new SectionPosition(0, -4, 0)));
    }

    @Test
    void placesHighAboveTheWorldWork() {
        ground(3, 64);
        fill(8, -40, 8, 8, 63, 8, 0);

        assertTrue(visibleFrom(8.5, 500, 8.5).contains(new SectionPosition(0, -1, 0)));
    }
}
