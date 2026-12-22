package net.sumox.verdict.client;

import com.github.retrooper.packetevents.netty.channel.ChannelHelper;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPing;
import java.util.concurrent.TimeUnit;

/**
 * Links a connection to its {@link ClientState} and sends the pings that keep the state up to date.
 *
 * <p>Pings are only sent on the connection's network thread, because only there it is known what was sent before them.
 */
public final class ClientConnection {
    /** Changes sent within this time of a ping share it, so sending many chunks doesn't send many pings. */
    private static final long SHARE_NANOS = TimeUnit.MILLISECONDS.toNanos(10);

    private static final long IDLE_NANOS = TimeUnit.SECONDS.toNanos(1);

    private final User user;
    private final ClientState state;

    ClientConnection(User user, ClientState state) {
        this.user = user;
        this.state = state;
    }

    public User user() {
        return user;
    }

    /** The state of the client. Hold its monitor while using it. */
    public ClientState state() {
        return state;
    }

    /**
     * Must be called right before a change is recorded, while its packet is being sent. The ping goes out before the
     * packet, so the answer tells from when on the client can have handled it.
     */
    public void beforeChange(long now) {
        if (state.transactions().nanosSinceLastSent(now) > SHARE_NANOS && canPing()) {
            user.writePacketSilently(new WrapperPlayServerPing(state.nextPing(now)));
        }
        state.markChanged();
    }

    /** Sends a ping after changes, or once per second to measure the latency. Call this every tick, on any thread. */
    public void tick(long now) {
        synchronized (state) {
            state.giveUpIfTimedOut(now);
            if (!needsPing(now)) {
                return;
            }
        }
        ChannelHelper.runInEventLoop(user.getChannel(), () -> {
            synchronized (state) {
                long sentAt = System.nanoTime();
                if (needsPing(sentAt) && canPing()) {
                    user.sendPacketSilently(new WrapperPlayServerPing(state.nextPing(sentAt)));
                }
            }
        });
    }

    private boolean needsPing(long now) {
        return state.changedSincePing() || state.transactions().nanosSinceLastSent(now) >= IDLE_NANOS;
    }

    private boolean canPing() {
        return user.getEncoderState() == ConnectionState.PLAY
                && !state.transactions().isFull();
    }
}
