package net.sumox.verdict.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.sumox.verdict.config.VerdictConfig;
import net.sumox.verdict.violation.Violation;
import org.junit.jupiter.api.Test;

class AlertServiceTest {
    @Test
    void fillsInThePlaceholders() {
        Component message = AlertService.render(
                VerdictConfig.DEFAULTS.alerts().format(), "Steve", new Violation("speed", 4.25, "too fast"));

        assertEquals(
                "Steve failed speed (level 4.3, too fast)",
                PlainTextComponentSerializer.plainText().serialize(message));
    }

    @Test
    void doesNotParseTagsInValues() {
        Component message = AlertService.render("<details>", "Steve", new Violation("speed", 1, "<red>hi"));

        assertEquals(Component.text("<red>hi"), message);
    }
}
