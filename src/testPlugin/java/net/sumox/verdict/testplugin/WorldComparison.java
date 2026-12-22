package net.sumox.verdict.testplugin;

import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import java.util.HashMap;
import java.util.Map;
import net.sumox.verdict.client.ClientState;
import net.sumox.verdict.world.Blocks;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

/** Compares what Verdict thinks a client sees with the real world. */
final class WorldComparison {
    private int equal;
    private int unknown;
    private int silent;
    private int different;
    // Only deepslate instead of the real block, which is what Depth Mask shows.
    private int hidden;
    private String firstDifference = "none";

    /**
     * Compares all chunks around a player. Only call this on the thread that owns the player.
     *
     * @param radius the number of chunks in each direction
     */
    static WorldComparison compare(Player player, ClientState client, int radius) {
        WorldComparison result = new WorldComparison();
        World world = player.getWorld();
        int centerX = player.getLocation().getBlockX() >> 4;
        int centerZ = player.getLocation().getBlockZ() >> 4;
        // Converting is slow and there are few different blocks.
        Map<BlockData, Integer> ids = new HashMap<>();
        for (int chunkX = centerX - radius; chunkX <= centerX + radius; chunkX++) {
            for (int chunkZ = centerZ - radius; chunkZ <= centerZ + radius; chunkZ++) {
                ChunkSnapshot chunk = world.getChunkAt(chunkX, chunkZ).getChunkSnapshot(false, false, false);
                synchronized (client) {
                    result.compare(chunk, world, client, ids);
                }
            }
        }
        return result;
    }

    private void compare(ChunkSnapshot chunk, World world, ClientState client, Map<BlockData, Integer> ids) {
        int deepslate = ids.computeIfAbsent(
                Material.DEEPSLATE.createBlockData(),
                data -> SpigotConversionUtil.fromBukkitBlockData(data).getGlobalId());
        for (int y = world.getMinHeight(); y < world.getMaxHeight(); y++) {
            for (int i = 0; i < 256; i++) {
                int real = ids.computeIfAbsent(
                        chunk.getBlockData(i & 15, y, i >> 4),
                        data -> SpigotConversionUtil.fromBukkitBlockData(data).getGlobalId());
                int x = chunk.getX() * 16 + (i & 15);
                int z = chunk.getZ() * 16 + (i >> 4);
                int seen = client.world().get(x, y, z);
                if (seen == real) {
                    equal++;
                } else if (isSilent(chunk.getBlockType(i & 15, y, i >> 4))) {
                    silent++;
                } else if (y < 0 && seen == deepslate) {
                    hidden++;
                } else if (seen == Blocks.UNKNOWN) {
                    unknown++;
                } else if (different++ == 0) {
                    firstDifference = x + " " + y + " " + z + " is " + real + ", Verdict has " + seen;
                }
            }
        }
    }

    /** Whether the server changes this block's age without telling the client, so both really are different. */
    private static boolean isSilent(Material material) {
        return material == Material.SUGAR_CANE || material == Material.CACTUS;
    }

    @Override
    public String toString() {
        return "equal=" + equal + " unknown=" + unknown + " silent=" + silent + " hidden=" + hidden + " different="
                + different + " first=" + firstDifference;
    }
}
