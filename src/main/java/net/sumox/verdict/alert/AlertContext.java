package net.sumox.verdict.alert;

import java.util.Locale;
import java.util.concurrent.TimeUnit;
import net.sumox.verdict.client.ClientState;
import net.sumox.verdict.client.Movement;

/**
 * The state of a client at the moment of a violation, for staff.
 *
 * @param latency the round trip time
 * @param version the client's Minecraft version
 * @param position where the client said it was
 */
public record AlertContext(String latency, String version, String position) {
    /** Describes a client. The caller must hold its monitor. */
    public static AlertContext of(ClientState client) {
        long nanos = client.transactions().roundTripNanos();
        Movement movement = client.movement();
        return new AlertContext(
                nanos < 0 ? "unknown" : TimeUnit.NANOSECONDS.toMillis(nanos) + " ms",
                client.version().getReleaseName(),
                String.format(Locale.ROOT, "%.1f %.1f %.1f", movement.x(), movement.y(), movement.z()));
    }
}
