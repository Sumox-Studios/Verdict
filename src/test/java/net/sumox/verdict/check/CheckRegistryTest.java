package net.sumox.verdict.check;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Set;
import net.sumox.verdict.testplugin.SwingTestCheck;
import org.junit.jupiter.api.Test;

class CheckRegistryTest {
    private static CheckType type(String name, String variant) {
        return new CheckType(
                name,
                variant,
                CheckCategory.COMBAT,
                "",
                false,
                Set.of(),
                CheckSettings.alertOnly(0, 1, 0),
                SwingTestCheck::new);
    }

    @Test
    void keepsTheOrderAndRefusesDuplicates() {
        CheckRegistry registry = new CheckRegistry();
        CheckType first = type("reach", "a");
        CheckType second = type("reach", "b");
        registry.register(first);
        registry.register(second);

        assertEquals(List.of(first, second), registry.all());
        assertThrows(IllegalArgumentException.class, () -> registry.register(type("reach", "a")));
    }

    @Test
    void idIsSafeForPermissionsAndConfigPaths() {
        assertEquals("verdict.bypass.reach-a", type("reach", "a").bypassPermission());
        assertThrows(IllegalArgumentException.class, () -> type("reach.far", "a"));
        assertThrows(IllegalArgumentException.class, () -> type("Reach", "a"));
    }
}
