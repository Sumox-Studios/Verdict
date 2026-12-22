package net.sumox.verdict.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import net.sumox.verdict.latency.TransactionTracker;

/**
 * The world as one client sees it, built from the packets the server sent. Never touches the real world, so it works
 * on network threads. Not thread-safe, the owner must guard it.
 *
 * <p>Whenever it isn't certain what the client sees, the answer is {@link Blocks#UNKNOWN} or more than one state.
 * Checks must accept a move if any of the possible states allows it.
 */
public final class ClientWorld {
    // A piston moves at most 12 blocks, which can be up to 12 blocks away, plus the block they move into.
    static final int PISTON_RADIUS = 13;
    // The client animates a piston for 2 ticks. The rest is a safety margin for lag.
    static final long PISTON_NANOS = TimeUnit.MILLISECONDS.toNanos(500);
    static final int MAX_PREDICTIONS = 256;

    private final TransactionTracker transactions;
    private final SectionCache cache;
    private final Map<Long, ChunkView> chunks = new HashMap<>();
    private final Deque<Change> pending = new ArrayDeque<>();
    private final Deque<Prediction> predictions = new ArrayDeque<>();
    private final List<Piston> pistons = new ArrayList<>();

    public ClientWorld(TransactionTracker transactions, SectionCache cache) {
        this.transactions = transactions;
        this.cache = cache;
    }

    // What the server sends

    /** Records that the server is sending a chunk. */
    public void sendChunk(int chunkX, int chunkZ, int minY, BlockSection[] sections) {
        pending.addLast(new ChunkLoad(transactions.lastSent(), chunkX, chunkZ, new ChunkView(minY, sections)));
    }

    public void sendUnload(int chunkX, int chunkZ) {
        pending.addLast(new ChunkUnload(transactions.lastSent(), chunkX, chunkZ));
    }

    /**
     * Records that the server is changing a block.
     *
     * @param state the new state, or {@link Blocks#UNKNOWN} if the client's result can't be predicted
     */
    public void sendBlock(int x, int y, int z, int state) {
        pending.addLast(new BlockChange(transactions.lastSent(), x, y, z, state));
    }

    /** Records that all blocks of a section are replaced at once. */
    public void sendSection(int chunkX, int sectionY, int chunkZ, BlockSection section) {
        pending.addLast(new SectionChange(transactions.lastSent(), chunkX, sectionY, chunkZ, section));
    }

    /** Records that the server is confirming the client's own block changes, up to a sequence number. */
    public void sendAcknowledgement(int sequence) {
        pending.addLast(new Acknowledgement(transactions.lastSent(), sequence));
    }

    /** Records that a piston starts to move. The client moves the blocks itself, so the area is not certain. */
    public void sendPiston(int x, int y, int z) {
        long sentAfter = transactions.lastSent();
        for (Piston piston : pistons) {
            if (piston.x == x && piston.y == y && piston.z == z) {
                // Redstone clocks move the same piston again and again, so extend the time instead.
                piston.lastSentAfter = sentAfter;
                piston.arrived = false;
                return;
            }
        }
        pistons.add(new Piston(sentAfter, x, y, z));
    }

    /** Records that the server is moving the client to a new world, which has no chunks yet. */
    public void sendReset() {
        pending.addLast(new Reset(transactions.lastSent()));
    }

    // What the client does

    /**
     * Records that the client may have changed blocks before asking the server.
     *
     * @param radius how far from the position blocks may have changed
     * @param sequence the number the server will confirm
     */
    public void predict(int x, int y, int z, int radius, int sequence) {
        if (predictions.size() == MAX_PREDICTIONS) {
            predictions.removeFirst();
        }
        predictions.addLast(new Prediction(x, y, z, radius, sequence));
    }

    /** Applies every change the client has certainly handled. */
    public void settle(long now) {
        Change next = pending.peekFirst();
        while (next != null && transactions.hasArrived(next.sentAfter())) {
            apply(next);
            pending.removeFirst();
            next = pending.peekFirst();
        }
        for (Iterator<Piston> iterator = pistons.iterator(); iterator.hasNext(); ) {
            Piston piston = iterator.next();
            if (!piston.arrived && transactions.hasArrived(piston.lastSentAfter)) {
                piston.arrived = true;
                piston.arrivedAt = now;
            } else if (piston.arrived && now - piston.arrivedAt > PISTON_NANOS) {
                iterator.remove();
            }
        }
    }

    /** Applies all changes, even if the client may not have handled them. Used when it stopped answering. */
    public void settleAll() {
        pending.forEach(this::apply);
        pending.clear();
        predictions.clear();
        pistons.clear();
    }

    // Lookups

    /**
     * The block at a position if there is only one the client can see right now.
     *
     * @return the state, or {@link Blocks#UNKNOWN}
     */
    public int get(int x, int y, int z) {
        if (isDisturbed(x, y, z)) {
            return Blocks.UNKNOWN;
        }
        int state = settled(x, y, z);
        for (Change change : pending) {
            if (!transactions.mayHaveArrived(change.sentAfter())) {
                break;
            }
            if (change.affects(x, z) && change.after(state, x, y, z) != state) {
                return Blocks.UNKNOWN;
            }
        }
        return state;
    }

    /**
     * Passes on every state the client can see at a position right now. One of them may be {@link Blocks#UNKNOWN}, and
     * the same state can be passed on more than once.
     */
    public void forEachPossible(int x, int y, int z, IntConsumer action) {
        if (isDisturbed(x, y, z)) {
            action.accept(Blocks.UNKNOWN);
            return;
        }
        int state = settled(x, y, z);
        action.accept(state);
        for (Change change : pending) {
            if (!transactions.mayHaveArrived(change.sentAfter())) {
                return;
            }
            if (change.affects(x, z)) {
                int after = change.after(state, x, y, z);
                if (after != state) {
                    action.accept(after);
                    state = after;
                }
            }
        }
    }

    public int chunkCount() {
        return chunks.size();
    }

    public int pendingCount() {
        return pending.size() + predictions.size() + pistons.size();
    }

    /** Whether the client's own changes or a piston make this position uncertain. */
    private boolean isDisturbed(int x, int y, int z) {
        for (Prediction prediction : predictions) {
            if (near(prediction.x(), prediction.y(), prediction.z(), prediction.radius(), x, y, z)) {
                return true;
            }
        }
        for (Piston piston : pistons) {
            if (transactions.mayHaveArrived(piston.firstSentAfter)
                    && near(piston.x, piston.y, piston.z, PISTON_RADIUS, x, y, z)) {
                return true;
            }
        }
        return false;
    }

    private int settled(int x, int y, int z) {
        ChunkView chunk = chunks.get(key(x >> 4, z >> 4));
        return chunk == null ? Blocks.UNKNOWN : chunk.get(x, y, z);
    }

    private void apply(Change change) {
        switch (change) {
            case ChunkLoad load -> chunks.put(key(load.chunkX(), load.chunkZ()), load.chunk());
            case ChunkUnload unload -> chunks.remove(key(unload.chunkX(), unload.chunkZ()));
            case BlockChange block -> {
                ChunkView chunk = chunks.get(key(block.x() >> 4, block.z() >> 4));
                if (chunk != null) {
                    chunk.set(block.x(), block.y(), block.z(), block.state(), cache);
                }
            }
            case SectionChange all -> {
                ChunkView chunk = chunks.get(key(all.chunkX(), all.chunkZ()));
                if (chunk != null) {
                    chunk.setSection(all.sectionY() - (chunk.minY() >> 4), all.section(), cache);
                }
            }
            case Acknowledgement ack -> predictions.removeIf(prediction -> prediction.sequence() <= ack.sequence());
            case Reset reset -> {
                chunks.clear();
                predictions.clear();
            }
        }
    }

    private static boolean near(int centerX, int centerY, int centerZ, int radius, int x, int y, int z) {
        return Math.abs(centerX - x) <= radius && Math.abs(centerY - y) <= radius && Math.abs(centerZ - z) <= radius;
    }

    private static long key(int chunkX, int chunkZ) {
        return (long) chunkX << 32 | chunkZ & 0xFFFFFFFFL;
    }

    /** Something the server sent that the client may not have handled yet. */
    private sealed interface Change {
        /** The number of the ping that was sent before it. */
        long sentAfter();

        /** Whether this can change a block in the given column. */
        boolean affects(int x, int z);

        /** The block at a position in an affected column after this change. */
        int after(int before, int x, int y, int z);
    }

    private record ChunkLoad(long sentAfter, int chunkX, int chunkZ, ChunkView chunk) implements Change {
        @Override
        public boolean affects(int x, int z) {
            return x >> 4 == chunkX && z >> 4 == chunkZ;
        }

        @Override
        public int after(int before, int x, int y, int z) {
            return chunk.get(x, y, z);
        }
    }

    private record ChunkUnload(long sentAfter, int chunkX, int chunkZ) implements Change {
        @Override
        public boolean affects(int x, int z) {
            return x >> 4 == chunkX && z >> 4 == chunkZ;
        }

        @Override
        public int after(int before, int x, int y, int z) {
            return Blocks.UNKNOWN;
        }
    }

    private record BlockChange(long sentAfter, int x, int y, int z, int state) implements Change {
        @Override
        public boolean affects(int blockX, int blockZ) {
            return blockX == x && blockZ == z;
        }

        @Override
        public int after(int before, int blockX, int blockY, int blockZ) {
            // A change in a chunk that isn't loaded does nothing.
            return blockY == y && before != Blocks.UNKNOWN ? state : before;
        }
    }

    private record SectionChange(long sentAfter, int chunkX, int sectionY, int chunkZ, BlockSection section)
            implements Change {
        @Override
        public boolean affects(int x, int z) {
            return x >> 4 == chunkX && z >> 4 == chunkZ;
        }

        @Override
        public int after(int before, int x, int y, int z) {
            return y >> 4 == sectionY && before != Blocks.UNKNOWN ? section.get(BlockSection.index(x, y, z)) : before;
        }
    }

    private record Acknowledgement(long sentAfter, int sequence) implements Change {
        @Override
        public boolean affects(int x, int z) {
            return false;
        }

        @Override
        public int after(int before, int x, int y, int z) {
            return before;
        }
    }

    private record Reset(long sentAfter) implements Change {
        @Override
        public boolean affects(int x, int z) {
            return true;
        }

        @Override
        public int after(int before, int x, int y, int z) {
            return Blocks.UNKNOWN;
        }
    }

    private record Prediction(int x, int y, int z, int radius, int sequence) {}

    private static final class Piston {
        private final long firstSentAfter;
        private final int x;
        private final int y;
        private final int z;
        private long lastSentAfter;
        private boolean arrived;
        private long arrivedAt;

        private Piston(long sentAfter, int x, int y, int z) {
            this.firstSentAfter = sentAfter;
            this.lastSentAfter = sentAfter;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }
}
