package dev.devy.anticheat;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class AntiCheatPlugin extends JavaPlugin {

    private final Map<UUID, Map<String, Integer>> violations = new HashMap<>();
    private final Set<UUID> muted = new HashSet<>();
    private ClientInfo clientInfo;

    private final Map<UUID, Map<String, int[]>> buffers = new HashMap<>();

    boolean enabled(String key) {
        return getConfig().getBoolean("checks." + key + ".enabled");
    }

    /**
     * One suspicious event. Alerts once checks.KEY.buffer of them happen,
     * each within 30 seconds of the one before.
     */
    void fail(Player player, String key, String name, String detail) {
        if (!enabled(key) || player.hasPermission("anticheat.bypass")) {
            return;
        }
        int now = Bukkit.getCurrentTick();
        int[] buffer = buffers.computeIfAbsent(player.getUniqueId(), id -> new HashMap<>())
                .computeIfAbsent(key, k -> new int[2]);
        if (now - buffer[1] > 600) {
            buffer[0] = 0;
        }
        buffer[1] = now;
        if (++buffer[0] >= getConfig().getInt("checks." + key + ".buffer")) {
            buffer[0] = 0;
            flag(player, name, detail);
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(new TriggerBotListener(this), this);
        getServer().getPluginManager().registerEvents(new MovementListener(this), this);
        getServer().getPluginManager().registerEvents(new CombatListener(this), this);
        getServer().getPluginManager().registerEvents(new WorldListener(this), this);
        getServer().getPluginManager().registerEvents(new AntiXray(this), this);
        clientInfo = new ClientInfo(this);
        getServer().getPluginManager().registerEvents(clientInfo, this);
    }

    void flag(Player suspect, String check, String detail) {
        int level = violations
                .computeIfAbsent(suspect.getUniqueId(), id -> new HashMap<>())
                .merge(check, 1, Integer::sum);

        String text = getConfig().getString("alerts.format", "%player% failed %check%")
                .replace("%player%", suspect.getName())
                .replace("%check%", check)
                .replace("%detail%", detail)
                .replace("%vl%", Integer.toString(level))
                .replace("%ping%", Integer.toString(suspect.getPing()));
        notifyStaff(text);
    }

    void notifyStaff(String text) {
        Component message = colored(text);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("anticheat.alerts") && !muted.contains(staff.getUniqueId())) {
                staff.sendMessage(message);
            }
        }
        if (getConfig().getBoolean("alerts.log-to-console")) {
            Bukkit.getConsoleSender().sendMessage(message);
        }
    }

    private static Component colored(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }

    void forget(UUID player) {
        violations.remove(player);
        buffers.remove(player);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase() : "";
        if (sub.equals("alerts") && sender instanceof Player player
                && player.hasPermission("anticheat.alerts")) {
            boolean nowOn = muted.remove(player.getUniqueId());
            if (!nowOn) {
                muted.add(player.getUniqueId());
            }
            player.sendMessage("AntiCheat alerts " + (nowOn ? "on" : "off"));
            return true;
        }
        if (sub.equals("client") && args.length > 1 && sender.hasPermission("anticheat.alerts")) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage("That player is not online");
            } else {
                sender.sendMessage(colored(clientInfo.describe(target)));
            }
            return true;
        }
        if (sub.equals("reload") && sender.hasPermission("anticheat.admin")) {
            reloadConfig();
            sender.sendMessage("AntiCheat config reloaded");
            return true;
        }
        sender.sendMessage("Usage: /" + label + " <alerts|client|reload>");
        return true;
    }
}
