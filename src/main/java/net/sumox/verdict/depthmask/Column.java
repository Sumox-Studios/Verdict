package net.sumox.verdict.depthmask;

import net.sumox.verdict.world.BlockSection;
import net.sumox.verdict.world.Blocks;

/**
 * An immutable copy of the real blocks of a chunk, so another thread can look for openings in it.
 *
 * @param chunkX the X position of the chunk
 * @param chunkZ the Z position of the chunk
 * @param minY the lowest height in the world
 * @param sections the blocks, from bottom to top. Must not be changed
 */
record Column(int chunkX, int chunkZ, int minY, BlockSection[] sections) {
    int get(int x, int y, int z) {
        int section = y - minY >> 4;
        return section < 0 || section >= sections.length
                ? Blocks.AIR
                : sections[section].get(BlockSection.index(x, y, z));
    }
}
