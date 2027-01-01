package dev.devy.anticheat;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/** Looks at the blocks around a player's hitbox. */
final class Blocks {

    interface Test {
        boolean test(Material material);
    }

    /** True if any block around the hitbox, from yFrom to yTo relative to the feet, matches. */
    static boolean near(Location feet, double yFrom, double yTo, Test test) {
        World world = feet.getWorld();
        for (double x = -0.4; x <= 0.4; x += 0.4) {
            for (double z = -0.4; z <= 0.4; z += 0.4) {
                for (double y = yFrom; ; y += 0.5) {
                    Block block = world.getBlockAt(feet.clone().add(x, Math.min(y, yTo), z));
                    if (test.test(block.getType())) {
                        return true;
                    }
                    if (y >= yTo) {
                        break;
                    }
                }
            }
        }
        return false;
    }

    /** Anything that could be holding the player up (fences are 1.5 tall, hence the depth). */
    static boolean supported(Player player, Location at) {
        return near(at, -1.5, -0.05, m -> !m.isAir() && m != Material.WATER && m != Material.LAVA)
                || !player.getNearbyEntities(1, 1.5, 1).isEmpty();
    }
}
