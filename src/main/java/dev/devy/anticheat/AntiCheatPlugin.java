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

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(new TriggerBotListener(this), this);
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
        Component message = LegacyComponentSerializer.legacyAmpersand().deserialize(text);

        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("anticheat.alerts") && !muted.contains(staff.getUniqueId())) {
                staff.sendMessage(message);
            }
        }
        if (getConfig().getBoolean("alerts.log-to-console")) {
            Bukkit.getConsoleSender().sendMessage(message);
        }
    }

    void forget(UUID player) {
        violations.remove(player);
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
        if (sub.equals("reload") && sender.hasPermission("anticheat.admin")) {
            reloadConfig();
            sender.sendMessage("AntiCheat config reloaded");
            return true;
        }
        sender.sendMessage("Usage: /" + label + " <alerts|reload>");
        return true;
    }
}
