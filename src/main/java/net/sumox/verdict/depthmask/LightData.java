package net.sumox.verdict.depthmask;

import java.util.BitSet;
import net.sumox.verdict.world.SharedCache;
import org.jspecify.annotations.Nullable;

/**
 * The light part of a packet. Light has one section more than the world on both ends, so index 0 is below the world.
 *
 * <p>A layer that is null isn't part of the packet, which is not the same as having no light.
 */
final class LightData {
    private final @Nullable LightLayer[] sky;
    private final @Nullable LightLayer[] block;

    LightData(int size) {
        sky = new LightLayer[size];
        block = new LightLayer[size];
    }

    static LightData read(ByteReader reader, LightFormat format, SharedCache<LightLayer> cache) {
        BitSet skyMask = format.read(reader);
        BitSet blockMask = format.read(reader);
        BitSet emptySky = format.read(reader);
        BitSet emptyBlock = format.read(reader);
        int size = Math.max(
                Math.max(skyMask.length(), blockMask.length()), Math.max(emptySky.length(), emptyBlock.length()));
        LightData light = new LightData(size);
        readLayers(reader, light.sky, skyMask, emptySky, cache);
        readLayers(reader, light.block, blockMask, emptyBlock, cache);
        return light;
    }

    private static void readLayers(
            ByteReader reader,
            @Nullable LightLayer[] layers,
            BitSet mask,
            BitSet empty,
            SharedCache<LightLayer> cache) {
        int count = reader.readCount();
        int index = -1;
        for (int i = 0; i < count; i++) {
            index = mask.nextSetBit(index + 1);
            byte[] data = reader.readBytes(reader.readCount());
            if (index < 0 || data.length != LightLayer.SIZE) {
                throw new IllegalArgumentException("Invalid light data");
            }
            layers[index] = cache.share(new LightLayer(data));
        }
        for (int i = empty.nextSetBit(0); i >= 0; i = empty.nextSetBit(i + 1)) {
            if (layers[i] == null) {
                layers[i] = LightLayer.EMPTY;
            }
        }
    }

    void write(ByteWriter writer, LightFormat format) {
        format.write(writer, sections(sky, false));
        format.write(writer, sections(block, false));
        format.write(writer, sections(sky, true));
        format.write(writer, sections(block, true));
        writeLayers(writer, sky);
        writeLayers(writer, block);
    }

    private static BitSet sections(@Nullable LightLayer[] layers, boolean empty) {
        BitSet sections = new BitSet();
        for (int i = 0; i < layers.length; i++) {
            LightLayer layer = layers[i];
            sections.set(i, layer != null && layer.isEmpty() == empty);
        }
        return sections;
    }

    private static void writeLayers(ByteWriter writer, @Nullable LightLayer[] layers) {
        int count = 0;
        for (LightLayer layer : layers) {
            count += layer != null && !layer.isEmpty() ? 1 : 0;
        }
        writer.writeVarInt(count);
        for (LightLayer layer : layers) {
            if (layer != null && !layer.isEmpty()) {
                writer.writeVarInt(layer.data().length).writeBytes(layer.data());
            }
        }
    }

    int size() {
        return sky.length;
    }

    @Nullable
    LightLayer sky(int index) {
        return index < sky.length ? sky[index] : null;
    }

    @Nullable
    LightLayer block(int index) {
        return index < block.length ? block[index] : null;
    }

    void set(int index, @Nullable LightLayer skyLayer, @Nullable LightLayer blockLayer) {
        sky[index] = skyLayer;
        block[index] = blockLayer;
    }

    /** Adds the layers of another object with the same size. */
    void addAll(LightData other) {
        for (int i = 0; i < sky.length; i++) {
            if (other.sky[i] != null || other.block[i] != null) {
                set(i, other.sky[i], other.block[i]);
            }
        }
    }

    boolean isBlank() {
        for (int i = 0; i < sky.length; i++) {
            if (sky[i] != null || block[i] != null) {
                return false;
            }
        }
        return true;
    }
}
