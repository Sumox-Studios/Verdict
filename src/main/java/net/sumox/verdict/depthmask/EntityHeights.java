package net.sumox.verdict.depthmask;

import java.util.Map;
import java.util.Set;

/** How tall entities are, rounded up. Decides whether a part of them is above the limit. */
final class EntityHeights {
    private static final double DEFAULT = 2;

    private static final Map<String, Double> HEIGHTS = Map.ofEntries(
            Map.entry("item", 0.5),
            Map.entry("experience_orb", 0.5),
            Map.entry("item_frame", 1.0),
            Map.entry("glow_item_frame", 1.0),
            Map.entry("tnt", 1.0),
            Map.entry("falling_block", 1.0),
            Map.entry("bat", 1.0),
            Map.entry("silverfish", 0.5),
            Map.entry("cave_spider", 0.5),
            Map.entry("spider", 1.0),
            Map.entry("axolotl", 0.5),
            Map.entry("glow_squid", 1.0),
            Map.entry("squid", 1.0),
            Map.entry("ravager", 2.5),
            Map.entry("wither_skeleton", 2.5),
            Map.entry("camel", 2.5),
            Map.entry("camel_husk", 2.5),
            Map.entry("iron_golem", 3.0),
            Map.entry("enderman", 3.0),
            Map.entry("warden", 3.0),
            Map.entry("wither", 3.5),
            Map.entry("ghast", 4.0),
            Map.entry("happy_ghast", 4.0),
            Map.entry("elder_guardian", 2.0),
            Map.entry("slime", 2.5),
            Map.entry("magma_cube", 2.5),
            Map.entry("ender_dragon", 8.0),
            Map.entry("giant", 12.0),
            // Paintings are placed by their middle.
            Map.entry("painting", 2.5));

    private static final Set<String> PROJECTILES = Set.of(
            "arrow",
            "spectral_arrow",
            "trident",
            "ender_pearl",
            "snowball",
            "egg",
            "splash_potion",
            "lingering_potion",
            "experience_bottle",
            "fishing_bobber",
            "firework_rocket",
            "wind_charge",
            "fireball",
            "small_fireball",
            "wither_skull");

    private EntityHeights() {}

    static double of(String type) {
        if (type.endsWith("minecart") || type.endsWith("boat") || type.endsWith("raft") || isProjectile(type)) {
            return 1;
        }
        return HEIGHTS.getOrDefault(type, DEFAULT);
    }

    static boolean isProjectile(String type) {
        return PROJECTILES.contains(type);
    }
}
