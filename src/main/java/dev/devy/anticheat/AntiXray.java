package dev.devy.anticheat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * Shows each player fake ores buried in solid rock. Nobody can see them without x-ray, and
 * a player who keeps digging to where they were is flagged. The world is never changed.
 */
public final class AntiXray implements Listener {

    private static final BlockFace[] FACES = {
        BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private static final class State {
        /** Fakes the client currently sees. */
        final Map<Location, Material> shown = new HashMap<>();
        /** Fakes that were uncovered and restored: digging these is the signal. */
        final Map<Location, Boolean> uncovered = new HashMap<>();
        /** One entry per rock block mined: was it a former fake? */
        final Deque<Boolean> mined = new ArrayDeque<>();
    }

    private final AntiCheatPlugin plugin;
    private final Map<UUID, State> states = new HashMap<>();

    public AntiXray(AntiCheatPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::refresh, 40L, 40L);
    }

    private void refresh() {
        if (!plugin.getConfig().getBoolean("antixray.enabled")) {
            states.forEach((id, state) -> {
                Player player = Bukkit.getPlayer(id);
                if (player != null) {
                    state.shown.keySet().forEach(at -> restore(player, at));
                }
            });
            states.clear();
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getGameMode() == GameMode.SURVIVAL && !player.hasPermission("anticheat.bypass")) {
                scatter(player);
            }
        }
    }

    private void scatter(Player player) {
        World world = player.getWorld();
        boolean nether = world.getEnvironment() == World.Environment.NETHER;
        if (world.getEnvironment() == World.Environment.THE_END) {
            return;
        }
        State state = states.computeIfAbsent(player.getUniqueId(), id -> new State());
        Location here = player.getLocation();
        int radius = plugin.getConfig().getInt("antixray.radius");
        int wanted = plugin.getConfig().getInt("antixray.ores-per-player");

        // Forget fakes that are far away, and undo any that became visible (water, pistons...)
        double far = (radius + 16.0) * (radius + 16.0);
        state.shown.keySet().removeIf(at -> {
            if (at.getWorld() != world || at.distanceSquared(here) > far) {
                return true;
            }
            if (hidden(at.getBlock())) {
                return false;
            }
            restore(player, at);
            return true;
        });

        ThreadLocalRandom random = ThreadLocalRandom.current();
        Map<Location, BlockData> changes = new HashMap<>();
        for (int tries = 0; tries < 600 && state.shown.size() < wanted; tries++) {
            int x = here.getBlockX() + random.nextInt(-radius, radius + 1);
            int z = here.getBlockZ() + random.nextInt(-radius, radius + 1);
            int y = here.getBlockY() + random.nextInt(-20, 21);
            if (y <= world.getMinHeight() || y >= (nether ? 120 : 64) || !world.isChunkLoaded(x >> 4, z >> 4)) {
                continue;
            }
            Block block = world.getBlockAt(x, y, z);
            Material fake = fakeFor(block.getType(), y, random);
            Location at = block.getLocation();
            if (fake == null || state.shown.containsKey(at) || state.uncovered.containsKey(at)
                    || at.distanceSquared(here) < 25 || !hidden(block)) {
                continue;
            }
            state.shown.put(at, fake);
            changes.put(at, fake.createBlockData());
        }
        if (!changes.isEmpty()) {
            player.sendMultiBlockChange(changes);
        }
    }

    private static boolean hidden(Block block) {
        World world = block.getWorld();
        for (BlockFace face : FACES) {
            int x = block.getX() + face.getModX();
            int z = block.getZ() + face.getModZ();
            if (!world.isChunkLoaded(x >> 4, z >> 4) || !block.getRelative(face).getType().isOccluding()) {
                return false;
            }
        }
        return true;
    }

    private static Material fakeFor(Material rock, int y, ThreadLocalRandom random) {
        Material[] options;
        if (rock == Material.STONE) {
            options = y < 16
                    ? new Material[] {Material.DIAMOND_ORE, Material.GOLD_ORE, Material.IRON_ORE, Material.REDSTONE_ORE}
                    : new Material[] {Material.IRON_ORE, Material.COPPER_ORE, Material.LAPIS_ORE, Material.COAL_ORE};
        } else if (rock == Material.DEEPSLATE) {
            options = new Material[] {Material.DEEPSLATE_DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
                Material.DEEPSLATE_GOLD_ORE, Material.DEEPSLATE_REDSTONE_ORE, Material.DEEPSLATE_IRON_ORE};
        } else if (rock == Material.NETHERRACK) {
            options = new Material[] {Material.ANCIENT_DEBRIS, Material.NETHER_GOLD_ORE, Material.NETHER_QUARTZ_ORE};
        } else {
            return null;
        }
        return options[random.nextInt(options.length)];
    }

    private static void restore(Player player, Location at) {
        if (at.getWorld() == player.getWorld()) {
            player.sendBlockChange(at, at.getBlock().getBlockData());
        }
    }

    /** These blocks are about to go: show the truth about any fake that touches them. */
    private void uncover(List<Block> removed) {
        states.forEach((id, state) -> {
            Player player = Bukkit.getPlayer(id);
            if (player == null) {
                return;
            }
            for (Block block : removed) {
                for (BlockFace face : FACES) {
                    Location at = block.getRelative(face).getLocation();
                    if (state.shown.remove(at) != null) {
                        state.uncovered.put(at, true);
                        restore(player, at);
                    }
                }
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        Player player = event.getPlayer();
        State state = states.get(player.getUniqueId());
        Material type = block.getType();
        if (state != null && (type == Material.STONE || type == Material.DEEPSLATE || type == Material.NETHERRACK)) {
            Location at = block.getLocation();
            boolean wasFake = state.uncovered.remove(at) != null | state.shown.remove(at) != null;
            state.mined.addLast(wasFake);
            while (state.mined.size() > plugin.getConfig().getInt("antixray.window")) {
                state.mined.removeFirst();
            }
            long hits = state.mined.stream().filter(b -> b).count();
            if (wasFake && hits >= plugin.getConfig().getInt("antixray.flag-after")
                    && !player.hasPermission("anticheat.bypass")) {
                plugin.flag(player, "XRay", hits + " fake ores dug in " + state.mined.size() + " blocks");
                state.mined.clear();
            }
        }
        uncover(List.of(block));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        uncover(new ArrayList<>(event.blockList()));
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }
}
