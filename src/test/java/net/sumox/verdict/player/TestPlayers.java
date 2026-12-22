package net.sumox.verdict.player;

import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import java.lang.reflect.Proxy;
import java.util.Set;
import java.util.UUID;
import net.sumox.verdict.client.ClientState;
import net.sumox.verdict.world.SectionCache;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Creates minimal players for tests that don't need a server. */
final class TestPlayers {
    private TestPlayers() {}

    static ClientState client(UUID uuid) {
        return new ClientState(uuid, ClientVersion.V_26_2, 1, new SectionCache());
    }

    static PlayerSnapshot snapshot(long now, boolean receivesAlerts) {
        return new PlayerSnapshot(
                now, false, Set.of(), receivesAlerts, false, false, false, false, Material.AIR, Material.AIR, false);
    }

    static Player player(UUID uuid) {
        return (Player) Proxy.newProxyInstance(
                TestPlayers.class.getClassLoader(),
                new Class<?>[] {Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> uuid;
                    case "getName" -> "Tester";
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
