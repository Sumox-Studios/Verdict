package net.sumox.verdict.testplugin;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.concurrent.TimeUnit;
import net.sumox.verdict.check.Check;
import net.sumox.verdict.check.CheckSettings;
import net.sumox.verdict.check.CheckType;
import net.sumox.verdict.exemption.Exemption;
import org.jspecify.annotations.Nullable;

/**
 * Counts arm swings to test the core on a real server. Not meant to catch cheaters.
 */
public final class SwingTestCheck implements Check {
    public static final CheckType TYPE = new CheckType(
            "swing-test", EnumSet.allOf(Exemption.class), new CheckSettings(true, 5, 1), SwingTestCheck::new);

    // A normal client swings at most once per tick, so 20 times per second.
    static final int MAX_SWINGS_PER_SECOND = 30;
    private static final long WINDOW_NANOS = TimeUnit.SECONDS.toNanos(1);

    private final Deque<Long> swings = new ArrayDeque<>();

    @Override
    public @Nullable String inspect(PacketReceiveEvent event, long now) {
        PacketTypeCommon type = event.getPacketType();
        // Minecraft 26.3 replaced the swing packet with a punch packet.
        if (type == PacketType.Play.Client.ANIMATION || type == PacketType.Play.Client.PUNCH) {
            return swing(now);
        }
        return null;
    }

    @Nullable
    String swing(long now) {
        swings.addLast(now);
        while (now - swings.getFirst() >= WINDOW_NANOS) {
            swings.removeFirst();
        }
        return swings.size() > MAX_SWINGS_PER_SECOND ? swings.size() + " swings in 1s" : null;
    }

    @Override
    public void reset() {
        swings.clear();
    }
}
