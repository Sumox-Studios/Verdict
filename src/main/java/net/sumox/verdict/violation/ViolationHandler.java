package net.sumox.verdict.violation;

import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.sumox.verdict.alert.AlertContext;
import net.sumox.verdict.alert.AlertService;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.player.PlayerData;
import net.sumox.verdict.punishment.PunishmentService;
import net.sumox.verdict.setback.SetbackService;

/** Does what a violation asks for. Runs on network threads, so everything else is scheduled. */
public final class ViolationHandler implements PlayerData.CheckObserver {
    private final AlertService alerts;
    private final SetbackService setbacks;
    private final PunishmentService punishments;
    private final ComponentLogger logger;

    public ViolationHandler(
            AlertService alerts, SetbackService setbacks, PunishmentService punishments, ComponentLogger logger) {
        this.alerts = alerts;
        this.setbacks = setbacks;
        this.punishments = punishments;
        this.logger = logger;
    }

    @Override
    public void onViolation(PlayerData data, Violation violation) {
        if (violation.alert()) {
            alerts.send(data, violation, AlertContext.of(data.client()), System.nanoTime());
        }
        if (violation.setback()) {
            setbacks.setback(data);
        }
        punishments.punish(data.name(), violation);
    }

    @Override
    public void onFailure(PlayerData data, CheckType check, RuntimeException error) {
        logger.error(
                "Check {} crashed for {}. Later crashes for this player are not logged",
                check.id(),
                data.name(),
                error);
    }
}
