package net.sumox.verdict.depthmask;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import org.jspecify.annotations.Nullable;

/**
 * Finds the hidden sections a player above the limit can see through ravines, caves and shafts.
 *
 * <p>First it walks from section to section, the same way the client decides what to draw. That quickly rules out most
 * of the underground, and never something that is visible. Then it follows lines of sight through the openings that are
 * left. Sections next to a visible one count as visible too, because only a few lines are tested. An object is for one
 * search on one thread.
 */
final class OpeningFinder {
    /** After this many steps, every opening that is left counts as visible. */
    private static final int MAX_STEPS = 2_000_000;

    /** How far the player can be from where the server thinks, in blocks. */
    private static final double MARGIN = 1.5;

    /** How far the third person camera is from the head. */
    private static final double CAMERA_DISTANCE = 4;

    /** From this distance in blocks, the few blocks between close cameras make no difference. */
    private static final double FAR = 64;

    private static final int[] STEP_X = {0, 0, 0, 0, -1, 1};
    private static final int[] STEP_Y = {-1, 1, 0, 0, 0, 0};
    private static final int[] STEP_Z = {0, 0, -1, 1, 0, 0};

    // The chunks in a rectangle, because a search looks one up for almost every step.
    private final @Nullable Column[] grid;
    private final int gridX;
    private final int gridZ;
    private final int width;
    private final int length;
    private final SectionGraph graph;
    private final IntPredicate opaque;
    private final int limit;
    private final double maxDistance;
    private int steps;

    /**
     * Creates a finder for one search.
     *
     * @param columns the real chunks, by {@link MaskedChunk#key(int, int)}
     * @param limit the height below which everything is hidden
     * @param maxDistance how far away an opening can be, in blocks, or 0 for no limit
     */
    OpeningFinder(Map<Long, Column> columns, SectionGraph graph, IntPredicate opaque, int limit, double maxDistance) {
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (Column column : columns.values()) {
            minX = Math.min(minX, column.chunkX());
            maxX = Math.max(maxX, column.chunkX());
            minZ = Math.min(minZ, column.chunkZ());
            maxZ = Math.max(maxZ, column.chunkZ());
        }
        this.gridX = minX;
        this.gridZ = minZ;
        this.width = columns.isEmpty() ? 0 : maxX - minX + 1;
        this.length = columns.isEmpty() ? 0 : maxZ - minZ + 1;
        this.grid = new Column[width * length];
        for (Column column : columns.values()) {
            grid[(column.chunkZ() - minZ) * width + column.chunkX() - minX] = column;
        }
        this.graph = graph;
        this.opaque = opaque;
        this.limit = limit;
        this.maxDistance = maxDistance;
    }

    /** A place in the world. */
    record Point(double x, double y, double z) {}

    /** The position of a section, counted in sections of the world. */
    record SectionPosition(int x, int y, int z) {}

    /**
     * The places a player could look from.
     *
     * @param all every camera, starting with the eyes
     * @param far enough of them for openings that are far away
     */
    record Cameras(List<Point> all, List<Point> far) {
        Point eye() {
            return all.getFirst();
        }
    }

    /** All places the player may look from: around the head, and where the third person camera can be. */
    Cameras cameras(List<Point> eyes) {
        List<Point> close = new ArrayList<>();
        List<Point> cameras = new ArrayList<>(eyes);
        Point eye = eyes.getFirst();
        for (int corner = 0; corner < 8; corner++) {
            addIfFree(
                    close,
                    eye,
                    (corner & 1) == 0 ? -MARGIN : MARGIN,
                    (corner & 2) == 0 ? -MARGIN : MARGIN,
                    (corner & 4) == 0 ? -MARGIN : MARGIN);
        }
        // The player can turn faster than a search takes, so look from every side.
        for (int side = 0; side < SectionGraph.SIDES; side++) {
            addIfFree(
                    cameras,
                    eye,
                    STEP_X[side] * CAMERA_DISTANCE,
                    STEP_Y[side] * CAMERA_DISTANCE,
                    STEP_Z[side] * CAMERA_DISTANCE);
        }
        List<Point> all = new ArrayList<>(cameras);
        all.addAll(close);
        return new Cameras(all, cameras);
    }

    /** Adds a camera, or the last free place before it. The client moves the third person camera the same way. */
    private void addIfFree(List<Point> cameras, Point eye, double dx, double dy, double dz) {
        for (double part = 1; part > 0.2; part -= 0.25) {
            Point point = new Point(eye.x() + dx * part, eye.y() + dy * part, eye.z() + dz * part);
            if (!isOpaque(floor(point.x()), floor(point.y()), floor(point.z()))) {
                cameras.add(point);
                return;
            }
        }
    }

    /** Finds everything that is visible from some cameras. */
    Set<SectionPosition> find(Cameras cameras) {
        Set<SectionPosition> visible = new HashSet<>();
        lookStraightDown(cameras.eye(), visible);
        for (Column column : reachableOpenings(cameras.all())) {
            if (maxDistance == 0 || distance(column, cameras.eye()) <= maxDistance + 16) {
                look(column, cameras, visible);
            }
        }
        return withNeighbours(visible);
    }

    /** Finds what is visible through the openings of a single chunk. Quick enough for a network thread. */
    Set<SectionPosition> findThrough(Column column, Cameras cameras) {
        Set<SectionPosition> visible = new HashSet<>();
        look(column, cameras, visible);
        return withNeighbours(visible);
    }

    private static Set<SectionPosition> withNeighbours(Set<SectionPosition> visible) {
        Set<SectionPosition> result = new HashSet<>(visible);
        for (SectionPosition section : visible) {
            for (int side = 0; side < SectionGraph.SIDES; side++) {
                result.add(new SectionPosition(
                        section.x() + STEP_X[side], section.y() + STEP_Y[side], section.z() + STEP_Z[side]));
            }
        }
        return result;
    }

    // Sections

    /**
     * The chunks where the section just below the limit is connected to a camera, without ever going back in the
     * opposite direction.
     */
    private List<Column> reachableOpenings(List<Point> cameras) {
        List<Column> openings = new ArrayList<>();
        Column any = null;
        for (Column column : grid) {
            any = column == null ? any : column;
        }
        if (any == null) {
            return openings;
        }
        int height = any.sections().length;
        int size = grid.length;
        Visits visits = new Visits(size * height);
        for (Point camera : cameras) {
            int x = (floor(camera.x()) >> 4) - gridX;
            int z = (floor(camera.z()) >> 4) - gridZ;
            // Above the world there is only air, so players there start at the top.
            int y = Math.min(height - 1, floor(camera.y()) - any.minY() >> 4);
            if (x >= 0 && x < width && z >= 0 && z * width + x < size && y >= 0) {
                visits.start((z * width + x) * height + y);
            }
        }
        int below = (limit - any.minY() >> 4) - 1;
        while (!visits.queue.isEmpty()) {
            int cell = visits.queue.poll();
            visits.queued.clear(cell);
            int index = cell / height;
            int y = cell % height;
            Column column = grid[index];
            if (column == null) {
                continue;
            }
            if (y == below) {
                // Lines of sight show what is visible from here on.
                if (visits.found.get(index)) {
                    continue;
                }
                visits.found.set(index);
                openings.add(column);
                continue;
            }
            int connections = column.sections()[y].summary(graph::connections);
            for (int side = 0; side < SectionGraph.SIDES; side++) {
                int nextX = index % width + STEP_X[side];
                int nextY = y + STEP_Y[side];
                int nextZ = index / width + STEP_Z[side];
                if (nextX >= 0
                        && nextX < width
                        && nextZ >= 0
                        && nextZ * width < size
                        && nextY >= 0
                        && nextY < height
                        && visits.canLeave(cell, connections, side)) {
                    visits.enter((nextZ * width + nextX) * height + nextY, cell, side);
                }
            }
        }
        return openings;
    }

    /** Which sections were visited, how they were entered and which directions were used on the way. */
    private static final class Visits {
        private static final byte ANY_SIDE = 1 << SectionGraph.SIDES;

        private final byte[] entered;
        private final byte[] directions;
        private final BitSet queued = new BitSet();
        private final BitSet found = new BitSet();
        private final IntQueue queue = new IntQueue();

        private Visits(int size) {
            entered = new byte[size];
            directions = new byte[size];
        }

        private void start(int cell) {
            entered[cell] = ANY_SIDE;
            add(cell);
        }

        private boolean canLeave(int cell, int connections, int side) {
            if ((directions[cell] & 1 << SectionGraph.opposite(side)) != 0) {
                return false;
            }
            if ((entered[cell] & ANY_SIDE) != 0) {
                return true;
            }
            for (int from = 0; from < SectionGraph.SIDES; from++) {
                if (from != side
                        && (entered[cell] & 1 << from) != 0
                        && SectionGraph.isConnected(connections, from, side)) {
                    return true;
                }
            }
            return false;
        }

        private void enter(int cell, int from, int side) {
            int newEntered = entered[cell] | 1 << SectionGraph.opposite(side);
            int newDirections = directions[from] | 1 << side;
            if (entered[cell] != 0) {
                // There can be several ways into a section, so allow what any of them allows.
                newDirections &= directions[cell];
                if (newEntered == entered[cell] && newDirections == directions[cell]) {
                    return;
                }
            }
            entered[cell] = (byte) newEntered;
            directions[cell] = (byte) newDirections;
            add(cell);
        }

        private void add(int cell) {
            if (!queued.get(cell)) {
                queued.set(cell);
                queue.add(cell);
            }
        }
    }

    /** A growing ring of numbers, because boxing thousands of them per search is slow. */
    private static final class IntQueue {
        private int[] values = new int[1024];
        private int head;
        private int size;

        private boolean isEmpty() {
            return size == 0;
        }

        private void add(int value) {
            if (size == values.length) {
                int[] larger = new int[size * 2];
                for (int i = 0; i < size; i++) {
                    larger[i] = values[head + i & size - 1];
                }
                values = larger;
                head = 0;
            }
            values[head + size++ & values.length - 1] = value;
        }

        private int poll() {
            int value = values[head];
            head = head + 1 & values.length - 1;
            size--;
            return value;
        }
    }

    // Lines of sight

    /**
     * Looks down from every place above the player where the third person camera can be. It can hang right over a
     * narrow shaft that the player only stands next to, which the few cameras for longer distances would miss.
     */
    private void lookStraightDown(Point eye, Set<SectionPosition> visible) {
        int reach = (int) CAMERA_DISTANCE + 1;
        for (int x = floor(eye.x()) - reach; x <= floor(eye.x()) + reach; x++) {
            for (int z = floor(eye.z()) - reach; z <= floor(eye.z()) + reach; z++) {
                Column column = column(x >> 4, z >> 4);
                // Most places end here, because the limit is usually inside the ground.
                if (column == null || isOpaque(x, limit - 1, z) || isOpaque(x, limit, z)) {
                    continue;
                }
                int y = Math.max(limit, floor(eye.y()));
                while (y > limit && !isOpaque(x, y, z)) {
                    y--;
                }
                for (; y <= limit && y >= column.minY() && !isOpaque(x, y, z); y--) {
                    if (y < limit) {
                        visible.add(new SectionPosition(x >> 4, y >> 4, z >> 4));
                    }
                }
            }
        }
    }

    private static double distance(Column column, Point eye) {
        return Math.hypot((column.chunkX() << 4) + 8 - eye.x(), (column.chunkZ() << 4) + 8 - eye.z());
    }

    private void look(Column column, Cameras from, Set<SectionPosition> visible) {
        List<Point> cameras = distance(column, from.eye()) > FAR ? from.far() : from.all();
        int blockX = column.chunkX() << 4;
        int blockZ = column.chunkZ() << 4;
        for (int x = blockX; x < blockX + 16; x++) {
            for (int z = blockZ; z < blockZ + 16; z++) {
                if (!opaque.test(column.get(x, limit - 1, z)) && !opaque.test(column.get(x, limit, z))) {
                    for (Point camera : cameras) {
                        trace(camera, x + 0.5, z + 0.5, visible);
                    }
                }
            }
        }
    }

    /**
     * Checks a line from a camera through a place at the limit, and adds every hidden section it gets to.
     *
     * <p>It starts at the limit and goes up to the camera first. Most openings are in caves without a view of the sky,
     * so that ends after a few blocks.
     */
    private void trace(Point camera, double openingX, double openingZ, Set<SectionPosition> visible) {
        double dx = camera.x() - openingX;
        double dy = camera.y() - limit;
        double dz = camera.z() - openingZ;
        if (dy > 0 && follow(openingX, openingZ, dx, dy, dz, null)) {
            follow(openingX, openingZ, -dx, -dy, -dz, visible);
        }
    }

    /**
     * Follows a line that starts at the limit until something is in the way.
     *
     * @param visible gets the sections on the way down, or null when going up to the camera
     * @return whether it got to the end of the line
     */
    private boolean follow(
            double fromX, double fromZ, double dx, double dy, double dz, @Nullable Set<SectionPosition> visible) {
        int x = floor(fromX);
        int y = dy > 0 ? limit : limit - 1;
        int z = floor(fromZ);
        int stepX = dx < 0 ? -1 : 1;
        int stepY = dy < 0 ? -1 : 1;
        int stepZ = dz < 0 ? -1 : 1;
        // How much of the line it takes to cross one block, and to get to the next one.
        double perX = dx == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dx);
        double perY = 1 / Math.abs(dy);
        double perZ = dz == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dz);
        double nextX = dx == 0 ? perX : (dx < 0 ? fromX - x : x + 1 - fromX) * perX;
        double nextY = perY;
        double nextZ = dz == 0 ? perZ : (dz < 0 ? fromZ - z : z + 1 - fromZ) * perZ;
        SectionPosition last = null;
        while (steps++ < MAX_STEPS) {
            Column column = column(x >> 4, z >> 4);
            if (column == null) {
                if (visible != null) {
                    // This chunk didn't arrive yet, and then it must show this part right away.
                    visible.add(new SectionPosition(x >> 4, y >> 4, z >> 4));
                }
                return false;
            }
            if (y < column.minY() || opaque.test(column.get(x, y, z))) {
                return false;
            }
            if (visible == null) {
                if (nextX >= 1 && nextY >= 1 && nextZ >= 1) {
                    return true;
                }
            } else if (last == null || last.x() != x >> 4 || last.y() != y >> 4 || last.z() != z >> 4) {
                last = new SectionPosition(x >> 4, y >> 4, z >> 4);
                visible.add(last);
            }
            if (nextX < nextY && nextX < nextZ) {
                x += stepX;
                nextX += perX;
            } else if (nextY < nextZ) {
                y += stepY;
                nextY += perY;
            } else {
                z += stepZ;
                nextZ += perZ;
            }
        }
        // It takes too long, so assume that the line gets through.
        if (visible != null) {
            visible.add(new SectionPosition(floor(fromX) >> 4, limit - 1 >> 4, floor(fromZ) >> 4));
        }
        return true;
    }

    private boolean isOpaque(int x, int y, int z) {
        Column column = column(x >> 4, z >> 4);
        return column != null && opaque.test(column.get(x, y, z));
    }

    private @Nullable Column column(int chunkX, int chunkZ) {
        int column = chunkX - gridX;
        int row = chunkZ - gridZ;
        return column < 0 || column >= width || row < 0 || row >= length ? null : grid[row * width + column];
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }
}
