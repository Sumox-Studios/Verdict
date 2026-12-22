package net.sumox.verdict.player;

import java.lang.reflect.Proxy;
import java.util.UUID;
import org.bukkit.entity.Player;

/** Creates minimal players for tests that don't need a server. */
final class TestPlayers {
    private TestPlayers() {}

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
