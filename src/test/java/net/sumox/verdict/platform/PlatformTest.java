package net.sumox.verdict.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import net.kyori.adventure.key.Key;
import org.junit.jupiter.api.Test;

class PlatformTest {
    private static final Key PAPER = Key.key("papermc", "paper");
    private static final Key FOLIA = Key.key("papermc", "folia");

    @Test
    void detectsPaper() {
        assertEquals(Platform.PAPER, Platform.detect(Set.of(PAPER)::contains));
    }

    @Test
    void detectsFoliaEvenThoughItIsPaperCompatible() {
        assertEquals(Platform.FOLIA, Platform.detect(Set.of(PAPER, FOLIA)::contains));
    }
}
