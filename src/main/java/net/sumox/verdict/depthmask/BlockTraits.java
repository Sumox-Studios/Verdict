package net.sumox.verdict.depthmask;

import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import java.util.BitSet;
import java.util.Locale;
import java.util.regex.Pattern;
import net.sumox.verdict.world.Blocks;
import org.bukkit.block.data.BlockData;

/** Knows which block states nobody can see through. Safe to use from any thread. */
final class BlockTraits {
    // Full blocks that can be seen through, at least with some graphics settings or texture packs.
    private static final Pattern SEE_THROUGH = Pattern.compile(
            ".*(glass|leaves|spawner|vault|grate|roots|ice|shulker_box|slime_block|honey_block|barrier|piston|sensor).*");

    private final BitSet opaque;

    BlockTraits(BitSet opaque) {
        this.opaque = opaque;
    }

    /** Asks the server about every block state. Takes a moment, so do this once. */
    static BlockTraits load(ClientVersion version) {
        BitSet opaque = new BitSet();
        // The states are numbered without gaps, and unknown numbers become air.
        for (int id = 1; ; id++) {
            WrappedBlockState state = WrappedBlockState.getByGlobalId(version, id, false);
            if (state.getGlobalId() != id) {
                return new BlockTraits(opaque);
            }
            BlockData data = SpigotConversionUtil.toBukkitBlockData(state);
            opaque.set(
                    id,
                    data.isOccluding()
                            && !SEE_THROUGH
                                    .matcher(data.getMaterial().name().toLowerCase(Locale.ROOT))
                                    .matches());
        }
    }

    /** Whether a block certainly hides everything behind it. */
    boolean isOpaque(int state) {
        return state > Blocks.AIR && opaque.get(state);
    }

    int opaqueCount() {
        return opaque.cardinality();
    }
}
