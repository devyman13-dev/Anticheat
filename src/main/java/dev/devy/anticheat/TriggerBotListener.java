package dev.devy.anticheat;

import io.papermc.paper.event.player.PlayerArmSwingEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class TriggerBotListener implements Listener {

    private static final class State {
        final CombatTracker combat = new CombatTracker();
        boolean attackAwaitingSwing;
        boolean digging;
        int ignoreSwingsUntil;
        int lastCooldownTick = -1;
        Material lastWeapon;
    }

    private final AntiCheatPlugin plugin;
    private final Map<UUID, State> states = new HashMap<>();

    public TriggerBotListener(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    private State state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), id -> new State());
    }

    private static boolean exempt(Player player) {
        GameMode mode = player.getGameMode();
        return mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR
                || player.hasPermission("anticheat.bypass");
    }

    // The client sends the attack first and the arm swing right after it.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        State state = state(player);
        state.attackAwaitingSwing = true;

        FileConfiguration config = plugin.getConfig();
        if (exempt(player) || !(event.getAttacked() instanceof LivingEntity)) {
            return;
        }
        if (config.getBoolean("players-only") && !(event.getAttacked() instanceof Player)) {
            return;
        }

        int sampleSize = config.getInt("checks.same-delay.sample-size");
        int streak = state.combat.recordAttack(
                Bukkit.getCurrentTick(),
                config.getInt("checks.hit-streak.reset-after-seconds") * 20,
                config.getInt("checks.same-delay.max-gap-ticks"),
                sampleSize);

        checkCooldown(player, state);

        int needed = Math.max(1, config.getInt("checks.hit-streak.hits"));
        if (config.getBoolean("checks.hit-streak.enabled") && streak % needed == 0) {
            plugin.flag(player, "TriggerBot (Streak)", streak + " hits, no misses");
        }

        if (config.getBoolean("checks.same-delay.enabled")) {
            int delay = state.combat.repeatedDelay(
                    sampleSize,
                    config.getInt("checks.same-delay.min-matching"),
                    config.getInt("checks.same-delay.tolerance-ticks"));
            if (delay > 0) {
                plugin.flag(player, "TriggerBot (Delay)", "repeated " + (delay * 50) + "ms delay");
            }
        }
    }

    private void checkCooldown(Player player, State state) {
        AttributeInstance speed = player.getAttribute(Attribute.ATTACK_SPEED);
        Material weapon = player.getInventory().getItemInMainHand().getType();
        int tick = Bukkit.getCurrentTick();
        double cooldown = speed == null ? 0 : 20.0 / speed.getValue();
        // Only slow weapons (swords, axes...) and only when the weapon did not change
        if (cooldown >= 8 && weapon == state.lastWeapon && state.lastCooldownTick >= 0
                && tick - state.lastCooldownTick <= 40 && plugin.enabled("cooldown-timing")) {
            int hits = state.combat.recordCooldownHit(tick - state.lastCooldownTick, cooldown,
                    plugin.getConfig().getInt("checks.cooldown-timing.sample-size"),
                    plugin.getConfig().getInt("checks.cooldown-timing.min-matching"));
            if (hits > 0) {
                plugin.flag(player, "TriggerBot (Cooldown)", hits + " hits the instant it recharged");
            }
        }
        state.lastWeapon = weapon;
        state.lastCooldownTick = tick;
    }

    // A swing with no attack before it, and not explained by mining or dropping, is a miss.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerArmSwingEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        State state = state(player);
        if (state.attackAwaitingSwing) {
            state.attackAwaitingSwing = false;
            return;
        }
        if (state.digging || Bukkit.getCurrentTick() <= state.ignoreSwingsUntil) {
            return;
        }
        Block target = player.getTargetBlockExact(5);
        if (target != null && !target.isPassable()) {
            return; // swinging at a block
        }
        state.combat.recordMiss();
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        // Using blocks and items swings the arm too.
        if (action == Action.LEFT_CLICK_BLOCK || action == Action.RIGHT_CLICK_BLOCK
                || action == Action.RIGHT_CLICK_AIR) {
            state(event.getPlayer()).ignoreSwingsUntil = Bukkit.getCurrentTick() + 2;
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        state(event.getPlayer()).ignoreSwingsUntil = Bukkit.getCurrentTick() + 2;
    }

    @EventHandler
    public void onDigStart(BlockDamageEvent event) {
        state(event.getPlayer()).digging = true;
    }

    @EventHandler
    public void onDigStop(BlockDamageAbortEvent event) {
        state(event.getPlayer()).digging = false;
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        State state = state(event.getPlayer());
        state.digging = false;
        state.ignoreSwingsUntil = Bukkit.getCurrentTick() + 6;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
        plugin.forget(event.getPlayer().getUniqueId());
    }
}
