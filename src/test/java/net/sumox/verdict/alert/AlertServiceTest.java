package net.sumox.verdict.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.sumox.verdict.config.VerdictConfig;
import net.sumox.verdict.testplugin.SwingTestCheck;
import net.sumox.verdict.violation.Violation;
import org.junit.jupiter.api.Test;

class AlertServiceTest {
    private static Violation violation(String details) {
        return new Violation(SwingTestCheck.TYPE, 4.25, details, true, false, List.of());
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void fillsInThePlaceholders() {
        Component message =
                AlertService.render(VerdictConfig.DEFAULTS.alerts().format(), "Steve", violation("too fast"));

        assertEquals("Steve failed swing (TEST) (level 4.3, too fast)", plain(message));
    }

    @Test
    void doesNotParseTagsInValues() {
        assertEquals(Component.text("<red>hi"), AlertService.render("<details>", "Steve", violation("<red>hi")));
    }

    @Test
    void hoverShowsTheContext() {
        Component hover = AlertService.hover(violation("too fast"), new AlertContext("50 ms", "26.2", "1.0 2.0 3.0"));

        assertEquals("""
                swing (TEST)
                Swings the arm more often than a normal client can.
                Category: Combat
                Level: 4.3
                Details: too fast
                Latency: 50 ms
                Client: 26.2
                Position: 1.0 2.0 3.0""", plain(hover));
    }

    @Test
    void limitsAlertsPerSecondAndCountsTheRest() {
        RateLimiter limiter = new RateLimiter();

        assertEquals(0, limiter.tryAcquire(2, 0));
        assertEquals(0, limiter.tryAcquire(2, 1));
        assertEquals(-1, limiter.tryAcquire(2, 2));
        assertEquals(-1, limiter.tryAcquire(2, 999_999_999));
        assertEquals(2, limiter.tryAcquire(2, 1_000_000_000));
        assertEquals(0, limiter.tryAcquire(2, 1_000_000_001));
    }
}
