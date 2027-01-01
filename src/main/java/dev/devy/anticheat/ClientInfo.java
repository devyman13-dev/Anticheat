package dev.devy.anticheat;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/** Reports what a joining client says about itself. A cheat client can fake all of it. */
public final class ClientInfo implements Listener {

    private final AntiCheatPlugin plugin;

    public ClientInfo(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!plugin.getConfig().getBoolean("client-info.announce-on-join")) {
            return;
        }
        // Brand and channels can arrive a moment after the join
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                plugin.notifyStaff(describe(player));
            }
        }, 60L);
    }

    String describe(Player player) {
        String brand = player.getClientBrandName();
        Set<String> mods = new TreeSet<>();
        for (String channel : player.getListeningPluginChannels()) {
            String namespace = channel.split(":", 2)[0];
            if (!namespace.equals("minecraft") && !namespace.equals("bungeecord")) {
                mods.add(namespace);
            }
        }

        String name = brand == null ? "Unknown" : brand;
        var labels = plugin.getConfig().getConfigurationSection("client-info.names");
        if (brand != null && labels != null) {
            for (Map.Entry<String, Object> label : labels.getValues(false).entrySet()) {
                if (brand.toLowerCase().contains(label.getKey().toLowerCase())) {
                    name = label.getValue().toString();
                    break;
                }
            }
        }

        String text = "&8[&cAC&8] &f" + player.getName() + " &7is on &e" + name
                + " &8(&7brand: " + (brand == null ? "none" : brand) + "&8)";
        if (!mods.isEmpty()) {
            text += " &7mod channels: &f" + String.join(", ", mods);
        }
        for (String flagged : plugin.getConfig().getStringList("client-info.flagged")) {
            String wanted = flagged.toLowerCase();
            if ((brand != null && brand.toLowerCase().contains(wanted)) || mods.contains(wanted)) {
                text += " &c&lFLAGGED: " + flagged;
            }
        }
        return text;
    }
}
