package net.sumox.verdict.depthmask;

import java.time.Duration;
import java.util.Set;

/**
 * The settings of Depth Mask.
 *
 * @param enabled whether anything is hidden
 * @param worlds the keys of the worlds where it works, like {@code minecraft:overworld}
 * @param hideBelowY everything below this height is hidden, always a multiple of 16
 * @param revealY a player who gets this low sees everything
 * @param remaskY a player has to get above this height before things are hidden again
 * @param remaskDelay how long the player has to stay above it
 * @param fakeBlock the block that is shown instead
 * @param hideEntities whether entities are hidden too
 * @param openings whether players can look into caves from above
 * @param openingsDistance how many blocks away openings are looked for, or 0 for the whole view distance
 * @param revealRadius how many chunks around a low player are revealed, or 0 for the whole view distance
 * @param sectionsPerTick the most sections one player gets per tick
 * @param totalSectionsPerTick the most sections all players get per tick
 */
public record DepthMaskSettings(
        boolean enabled,
        Set<String> worlds,
        int hideBelowY,
        int revealY,
        int remaskY,
        Duration remaskDelay,
        String fakeBlock,
        boolean hideEntities,
        boolean openings,
        int openingsDistance,
        int revealRadius,
        int sectionsPerTick,
        int totalSectionsPerTick) {
    public static final DepthMaskSettings DEFAULTS = new DepthMaskSettings(
            true,
            Set.of("minecraft:overworld"),
            0,
            24,
            32,
            Duration.ofSeconds(10),
            "minecraft:deepslate",
            true,
            true,
            0,
            0,
            32,
            400);

    /** Hides nothing. */
    static final DepthMaskSettings OFF = DEFAULTS.withEnabled(false);

    public DepthMaskSettings {
        worlds = Set.copyOf(worlds);
        if (hideBelowY % 16 != 0) {
            throw new IllegalArgumentException("hide-below-y must be a multiple of 16");
        }
        if (revealY < hideBelowY + 8) {
            // Players could touch hidden blocks otherwise.
            throw new IllegalArgumentException("reveal-y must be at least 8 above hide-below-y");
        }
        if (remaskY < revealY) {
            throw new IllegalArgumentException("remask-y must not be below reveal-y");
        }
        if (revealRadius != 0 && revealRadius < 3) {
            throw new IllegalArgumentException("reveal-radius must be 0 or at least 3");
        }
        if (openingsDistance < 0) {
            throw new IllegalArgumentException("openings.distance must not be negative");
        }
        if (sectionsPerTick < 1 || totalSectionsPerTick < 1) {
            throw new IllegalArgumentException("The limits per tick must be at least 1");
        }
    }

    DepthMaskSettings withEnabled(boolean value) {
        return new DepthMaskSettings(
                value,
                worlds,
                hideBelowY,
                revealY,
                remaskY,
                remaskDelay,
                fakeBlock,
                hideEntities,
                openings,
                openingsDistance,
                revealRadius,
                sectionsPerTick,
                totalSectionsPerTick);
    }

    /** Whether what is already hidden stays correct with other settings. */
    boolean hidesTheSame(DepthMaskSettings other) {
        return enabled == other.enabled
                && worlds.equals(other.worlds)
                && hideBelowY == other.hideBelowY
                && fakeBlock.equals(other.fakeBlock)
                && hideEntities == other.hideEntities;
    }
}
