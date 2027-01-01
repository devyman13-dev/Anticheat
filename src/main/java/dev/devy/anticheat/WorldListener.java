package dev.devy.anticheat;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** FastBreak, nuker, fastplace, scaffold, fastuse, fastbow and cheststealer. */
public final class WorldListener implements Listener {

    private static final class State {
        Block digging;
        int digStart;
        int breakTick;
        int breaks;
        int useStart = -100;
        final Deque<Long> places = new ArrayDeque<>();
        final Deque<Long> steals = new ArrayDeque<>();
    }

    private final AntiCheatPlugin plugin;
    private final Map<UUID, State> states = new HashMap<>();

    public WorldListener(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    private State state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), id -> new State());
    }

    /** Adds now and returns how many entries fall in the last windowMs. */
    private static int count(Deque<Long> times, long windowMs) {
        long now = System.currentTimeMillis();
        times.addLast(now);
        while (now - times.getFirst() > windowMs) {
            times.removeFirst();
        }
        return times.size();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDig(BlockDamageEvent event) {
        State state = state(event.getPlayer());
        state.digging = event.getBlock();
        state.digStart = Bukkit.getCurrentTick();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        State state = state(player);
        Block block = event.getBlock();
        int tick = Bukkit.getCurrentTick();

        state.breaks = state.breakTick == tick ? state.breaks + 1 : 1;
        state.breakTick = tick;
        // Tree-feller and vein-miner plugins can trip this; disable it if you run one
        if (state.breaks == 4) {
            plugin.fail(player, "nuker", "Nuker", "4+ blocks in one tick");
        }

        float perTick = block.getBreakSpeed(player);
        if (block.equals(state.digging) && perTick > 0 && perTick < 1) {
            int expected = (int) Math.ceil(1 / perTick);
            int taken = tick - state.digStart;
            if (taken < expected * 0.7 - 2) {
                plugin.fail(player, "fastbreak", "FastBreak",
                        taken + " ticks instead of " + expected);
            }
        }
        state.digging = null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        State state = state(player);
        if (count(state.places, 1000) > 16) {
            plugin.fail(player, "fastplace", "FastPlace", state.places.size() + " blocks per second");
            state.places.clear();
        }
        // Bridging legitimately means looking down at the edge of the block
        Block placed = event.getBlockPlaced();
        if (placed.getY() < player.getLocation().getBlockY()
                && event.getBlockAgainst().getY() == placed.getY()
                && player.getLocation().getPitch() < 30) {
            plugin.fail(player, "scaffold", "Scaffold", "bridging without looking down");
        }
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            Player player = event.getPlayer();
            // Repeated events while holding the button must not restart the timer
            if (!player.isHandRaised()) {
                state(player).useStart = Bukkit.getCurrentTick();
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        int taken = Bukkit.getCurrentTick() - state(player).useStart;
        // Food takes 32 ticks, dried kelp 16
        if (taken < 12) {
            plugin.fail(player, "fastuse", "FastUse", "consumed in " + taken + " ticks");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player player && event.getBow() != null
                && event.getBow().getType() == Material.BOW && event.getForce() >= 1.0f) {
            int drawn = Bukkit.getCurrentTick() - state(player).useStart;
            if (drawn < 15) {
                plugin.fail(player, "fastbow", "FastBow", "full draw in " + drawn + " ticks");
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !event.isShiftClick()
                || event.getView().getTopInventory().getType() != InventoryType.CHEST
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        State state = state(player);
        if (count(state.steals, 400) >= 8) {
            plugin.fail(player, "cheststealer", "ChestStealer", "8 stacks in 400ms");
            state.steals.clear();
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }
}
