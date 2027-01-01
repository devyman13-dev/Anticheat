package dev.devy.anticheat;

import io.papermc.paper.event.player.PlayerArmSwingEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/** Reach, aim angle, multi-target, autoclicker, criticals and autototem. */
public final class CombatListener implements Listener {

    private static final class State {
        final Deque<Long> swings = new ArrayDeque<>();
        int attackTick = -1;
        int target;
        int digTick = -100;
    }

    private final AntiCheatPlugin plugin;
    private final Map<UUID, State> states = new HashMap<>();

    public CombatListener(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    private State state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), id -> new State());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        Entity target = event.getAttacked();
        State state = state(player);
        int tick = Bukkit.getCurrentTick();
        if (state.attackTick == tick && state.target != target.getEntityId()) {
            plugin.fail(player, "multi-target", "KillAura (Multi)", "two targets in one tick");
        }
        state.attackTick = tick;
        state.target = target.getEntityId();

        Vector eye = player.getEyeLocation().toVector();
        BoundingBox box = target.getBoundingBox();
        Vector closest = new Vector(
                Math.max(box.getMinX(), Math.min(eye.getX(), box.getMaxX())),
                Math.max(box.getMinY(), Math.min(eye.getY(), box.getMaxY())),
                Math.max(box.getMinZ(), Math.min(eye.getZ(), box.getMaxZ())));
        double distance = eye.distance(closest);

        AttributeInstance range = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        double limit = (range == null ? 3 : range.getValue())
                + 0.5 + Math.min(player.getPing(), 300) * 0.003;
        boolean spear = player.getInventory().getItemInMainHand().getType().name().endsWith("_SPEAR");
        if (!spear && distance > limit) {
            plugin.fail(player, "reach", "Reach", String.format("%.2f blocks", distance));
        }

        Vector toTarget = box.getCenter().subtract(eye);
        double angle = Math.toDegrees(player.getEyeLocation().getDirection().angle(toTarget));
        if (distance > 1.5 && angle > 90) {
            plugin.fail(player, "angle", "KillAura (Angle)", String.format("%.0f degrees off", angle));
        }
    }

    @EventHandler
    public void onDig(BlockDamageEvent event) {
        state(event.getPlayer()).digTick = Bukkit.getCurrentTick();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerArmSwingEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        State state = state(player);
        Material target = player.getTargetBlockExact(5) == null
                ? Material.AIR : player.getTargetBlockExact(5).getType();
        if (!target.isAir() || Bukkit.getCurrentTick() - state.digTick < 10) {
            return;
        }
        long now = System.currentTimeMillis();
        state.swings.addLast(now);
        while (now - state.swings.getFirst() > 1000) {
            state.swings.removeFirst();
        }
        if (state.swings.size() > 22) {
            plugin.fail(player, "autoclicker", "AutoClicker", state.swings.size() + " clicks per second");
            state.swings.clear();
        }
    }

    // A critical needs a real fall; fake ones hop a tiny amount while standing on a block
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player && event.isCritical()
                && player.getFallDistance() < 0.1
                && Blocks.near(player.getLocation(), -0.08, -0.02, Material::isSolid)
                && !Blocks.near(player.getLocation(), 0, 2.2, m -> !m.isAir())) {
            plugin.fail(player, "criticals", "Criticals", "critical hit without falling");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTotem(EntityResurrectEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.getHand() != EquipmentSlot.OFF_HAND) {
            return;
        }
        // Only counts when the off hand was refilled from elsewhere almost immediately
        if (player.getInventory().getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && player.getInventory().getItemInOffHand().getAmount() > 0
                    && player.getInventory().getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING) {
                plugin.fail(player, "autototem", "AutoTotem", "new totem within 150ms");
            }
        }, 3L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }
}
