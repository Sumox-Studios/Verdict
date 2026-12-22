package net.sumox.verdict.depthmask;

import net.sumox.verdict.world.BlockSection;
import net.sumox.verdict.world.SectionCache;

/**
 * What is shown instead of a hidden section: one block everywhere, except where the bedrock is.
 *
 * @param blocks the blocks
 * @param filler the block that is used everywhere
 * @param bedrock the bedrock state
 */
record FakeSection(BlockSection blocks, int filler, int bedrock) {
    private static final int PALETTE_BITS = 4;

    static FakeSection uniform(int filler) {
        return new FakeSection(BlockSection.uniform(filler), filler, filler);
    }

    /** Keeps the bedrock of a section, so the bottom of the world looks normal. */
    static FakeSection withBedrock(BlockSection real, int filler, int bedrock, SectionCache cache) {
        return new FakeSection(
                cache.share(BlockSection.create(
                        (x, y, z) -> real.get(BlockSection.index(x, y, z)) == bedrock ? bedrock : filler)),
                filler,
                bedrock);
    }

    int get(int index) {
        return blocks.get(index);
    }

    /** Writes the block part of a chunk section, without the biomes. */
    void write(ByteWriter writer) {
        // No air and no fluids.
        writer.writeShort(BlockSection.SIZE).writeShort(0);
        if (blocks.isUniform()) {
            writer.writeByte(0).writeVarInt(blocks.get(0));
            return;
        }
        writer.writeByte(PALETTE_BITS).writeVarInt(2).writeVarInt(filler).writeVarInt(bedrock);
        for (int start = 0; start < BlockSection.SIZE; start += Long.SIZE / PALETTE_BITS) {
            long packed = 0;
            for (int i = 0; i < Long.SIZE / PALETTE_BITS; i++) {
                packed |= (blocks.get(start + i) == bedrock ? 1L : 0L) << i * PALETTE_BITS;
            }
            writer.writeLong(packed);
        }
    }
}
