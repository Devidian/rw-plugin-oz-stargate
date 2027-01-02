package de.omegazirkel.risingworld.stargate.runtime;

import java.util.HashSet;
import java.util.Set;

import de.omegazirkel.risingworld.OZStargate;
import de.omegazirkel.risingworld.stargate.addressbook.AddressBookService;
import de.omegazirkel.risingworld.tools.I18n;
import net.risingworld.api.Server;
import net.risingworld.api.World;
import net.risingworld.api.events.player.PlayerRespawnEvent;
import net.risingworld.api.objects.Player;

/** Read-only Development diagnostic for the next native respawn. */
final class SpawnProbe {
    private final Set<String> watching = new HashSet<>();

    void command(Player player, String[] args, I18n i18n, AddressBookService book) {
        if (!player.isAdmin()) {
            player.sendTextMessage(i18n.get("tc.stargate.inventory.admin_only", player));
            return;
        }
        if (Server.getPort() != 5255 || !"New World".equals(World.getName())) {
            player.sendTextMessage(i18n.get("tc.spawnprobe.dev", player));
            return;
        }
        if (args.length != 2 || !(args[1].equals("show") || args[1].equals("run"))) {
            player.sendTextMessage(i18n.get("tc.spawnprobe.usage", player));
            return;
        }
        var gate = book.spawnGate(player.getUID());
        String target = gate == null ? i18n.get("tc.spawnprobe.native", player) : gate.position().toString();
        report(player, "SpawnProbe Default=" + target + " World=" + Server.getDefaultSpawnPosition64());
        if (args[1].equals("run")) {
            watching.add(player.getUID());
            player.sendTextMessage(i18n.get("tc.spawnprobe.watch", player));
        }
    }

    void stop(Player player) { watching.remove(player.getUID()); }

    void observed(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (watching.remove(player.getUID())) {
            report(player, "SpawnProbe " + event.getSpawnType() + " cancelled=" + event.isCancelled()
                    + " target=" + event.getSpawnPosition() + " World=" + Server.getDefaultSpawnPosition64());
        }
    }

    private void report(Player player, String text) {
        player.sendTextMessage(text);
        OZStargate.logger().info(text);
    }
}
