package net.sumox.verdict.depthmask;

import java.util.function.IntPredicate;
import net.sumox.verdict.world.BlockSection;

/**
 * Finds out which sides of a section can see each other. If two sides aren't connected by see-through blocks, no line
 * of sight can go in through one and out through the other. The reverse isn't certain.
 */
final class SectionGraph {
    static final int DOWN = 0;
    static final int UP = 1;
    static final int NORTH = 2;
    static final int SOUTH = 3;
    static final int WEST = 4;
    static final int EAST = 5;
    static final int SIDES = 6;

    /** Every side is connected to every other side. */
    static final int ALL = (1 << SIDES * SIDES / 2 - SIDES / 2) - 1;

    // A side has 256 blocks, so with this few opaque blocks no side can be cut off.
    private static final int SURELY_CONNECTED = 256;

    private final IntPredicate opaque;

    SectionGraph(IntPredicate opaque) {
        this.opaque = opaque;
    }

    /** One bit per pair of connected sides, see {@link #isConnected}. */
    int connections(BlockSection section) {
        if (section.isUniform()) {
            return opaque.test(section.get(0)) ? 0 : ALL;
        }
        boolean[] closed = new boolean[BlockSection.SIZE];
        int count = 0;
        int lastState = -1;
        boolean lastOpaque = false;
        for (int i = 0; i < closed.length; i++) {
            int state = section.get(i);
            if (state != lastState) {
                lastState = state;
                lastOpaque = opaque.test(state);
            }
            closed[i] = lastOpaque;
            count += lastOpaque ? 1 : 0;
        }
        if (count < SURELY_CONNECTED) {
            return ALL;
        }
        int result = 0;
        int[] queue = new int[BlockSection.SIZE - count];
        for (int i = 0; i < closed.length && result != ALL; i++) {
            if (!closed[i]) {
                result |= pairs(fill(i, closed, queue));
            }
        }
        return result;
    }

    /** Fills an open space and returns the sides it touches, as one bit each. */
    private static int fill(int start, boolean[] closed, int[] queue) {
        int sides = 0;
        int head = 0;
        int tail = 0;
        queue[tail++] = start;
        closed[start] = true;
        while (head < tail) {
            int index = queue[head++];
            for (int side = 0; side < SIDES; side++) {
                int next = neighbour(index, side);
                if (next < 0) {
                    sides |= 1 << side;
                } else if (!closed[next]) {
                    closed[next] = true;
                    queue[tail++] = next;
                }
            }
        }
        return sides;
    }

    private static int neighbour(int index, int side) {
        int x = index & 15;
        int z = index >> 4 & 15;
        int y = index >> 8;
        return switch (side) {
            case DOWN -> y == 0 ? -1 : index - 256;
            case UP -> y == 15 ? -1 : index + 256;
            case NORTH -> z == 0 ? -1 : index - 16;
            case SOUTH -> z == 15 ? -1 : index + 16;
            case WEST -> x == 0 ? -1 : index - 1;
            default -> x == 15 ? -1 : index + 1;
        };
    }

    private static int pairs(int sides) {
        int result = 0;
        for (int a = 0; a < SIDES; a++) {
            for (int b = a + 1; b < SIDES; b++) {
                if ((sides & 1 << a) != 0 && (sides & 1 << b) != 0) {
                    result |= 1 << pair(a, b);
                }
            }
        }
        return result;
    }

    /** Whether two different sides are connected. */
    static boolean isConnected(int connections, int a, int b) {
        return (connections & 1 << pair(Math.min(a, b), Math.max(a, b))) != 0;
    }

    static int opposite(int side) {
        return side ^ 1;
    }

    private static int pair(int smaller, int larger) {
        return larger * (larger - 1) / 2 + smaller;
    }
}
