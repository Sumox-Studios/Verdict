package net.sumox.verdict.punishment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.sumox.verdict.testplugin.SwingTestCheck;
import net.sumox.verdict.violation.Violation;
import org.junit.jupiter.api.Test;

class PunishmentServiceTest {
    @Test
    void fillsInThePlaceholders() {
        Violation violation = new Violation(SwingTestCheck.TYPE, 20, "", false, false, List.of());

        assertEquals(
                "kick Steve swing (TEST) at 20.0",
                PunishmentService.fill("/kick <player> <check> at <level>", "Steve", violation));
    }
}
