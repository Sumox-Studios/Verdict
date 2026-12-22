package net.sumox.verdict.packet;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.User;
import net.sumox.verdict.player.PlayerData;
import net.sumox.verdict.player.PlayerManager;
import org.jspecify.annotations.Nullable;

/** Passes packets to the checks. Runs on network threads, so it must never touch worlds or entities. */
public final class PacketListener extends PacketListenerAbstract {
    private final PlayerManager players;
    private final PlayerData.CheckObserver observer;

    public PacketListener(PlayerManager players, PlayerData.CheckObserver observer) {
        super(PacketListenerPriority.LOWEST);
        this.players = players;
        this.observer = observer;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!(event.getPacketType() instanceof PacketType.Play.Client)) {
            return;
        }
        PlayerData data = find(event.getUser());
        if (data != null) {
            data.receive(event, System.nanoTime(), observer);
        }
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        PacketTypeCommon type = event.getPacketType();
        // Every teleport, respawn and world change sends one of these.
        if (type != PacketType.Play.Server.PLAYER_POSITION_AND_LOOK && type != PacketType.Play.Server.RESPAWN) {
            return;
        }
        PlayerData data = find(event.getUser());
        if (data != null) {
            data.teleported(System.nanoTime());
        }
    }

    private @Nullable PlayerData find(@Nullable User user) {
        return user == null ? null : players.get(user.getUUID(), user);
    }
}
