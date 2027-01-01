package dev.devy.anticheat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/** Flight, speed, noslow, nofall, jesus, spider, step, timer, anti-knockback and jump reset. */
public final class MovementListener implements Listener {

    private static final class State {
        final CombatTracker combat = new CombatTracker();
        int exemptUntil;
        int airMoves;
        int sameRise;
        double lastDy;
        boolean wasSupported = true;
        double distance;
        int moves;
        int usingMoves;
        long timerStart;
        int timerCount;
        int timerFast;
        int knockbackTick = -1;
        double knockbackPeak;
    }

    private final AntiCheatPlugin plugin;
    private final Map<UUID, State> states = new HashMap<>();

    public MovementListener(AntiCheatPlugin plugin) {
        this.plugin = plugin;
    }

    private State state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), id -> new State());
    }

    private void exempt(Player player, int ticks) {
        State state = state(player);
        state.exemptUntil = Math.max(state.exemptUntil, Bukkit.getCurrentTick() + ticks);
    }

    private static boolean ignored(Player p) {
        return p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR
                || p.getAllowFlight() || p.isInsideVehicle() || p.isGliding() || p.isRiptiding()
                || p.isDead() || p.hasPotionEffect(PotionEffectType.LEVITATION)
                || p.hasPotionEffect(PotionEffectType.SLOW_FALLING)
                || Bukkit.getTPS()[0] < 18;
    }

    private static boolean unusualBlock(Material m) {
        String n = m.name();
        return m == Material.WATER || m == Material.LAVA || m == Material.COBWEB
                || m == Material.SLIME_BLOCK || m == Material.HONEY_BLOCK || m == Material.POWDER_SNOW
                || m == Material.BUBBLE_COLUMN || m == Material.SCAFFOLDING || Tag.CLIMBABLE.isTagged(m)
                || n.endsWith("_BED") || n.contains("PISTON");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        State state = state(player);
        Location from = event.getFrom();
        Location to = event.getTo();
        double dy = to.getY() - from.getY();
        double horizontal = Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ());
        state.knockbackPeak = Math.max(state.knockbackPeak, dy);

        checkTimer(player, state);

        if (ignored(player) || Bukkit.getCurrentTick() < state.exemptUntil
                || Blocks.near(to, -0.6, 1.8, MovementListener::unusualBlock)) {
            checkJesus(player, from, to, horizontal);
            state.airMoves = 0;
            state.sameRise = 0;
            state.moves = 0;
            state.distance = 0;
            state.usingMoves = 0;
            state.wasSupported = true;
            return;
        }

        boolean supported = Blocks.supported(player, to);
        boolean jumpBoost = player.hasPotionEffect(PotionEffectType.JUMP_BOOST);
        state.airMoves = supported ? 0 : state.airMoves + 1;

        if (state.airMoves > 14 && dy > -0.1 && !jumpBoost) {
            plugin.fail(player, "flight", "Flight", "hovering or rising in the air");
        }

        if (state.airMoves > 2 && dy > 0.1 && Math.abs(dy - state.lastDy) < 0.001) {
            if (++state.sameRise >= 5) {
                state.sameRise = 0;
                plugin.fail(player, "spider", "Spider/Ascend", "rising at a constant speed");
            }
        } else {
            state.sameRise = 0;
        }

        // The client claims it is on the ground while falling through open air
        if (player.isOnGround() && !supported && dy < -0.5) {
            plugin.fail(player, "nofall", "NoFall", "claims ground mid-fall");
        }

        AttributeInstance step = player.getAttribute(Attribute.STEP_HEIGHT);
        if (state.wasSupported && player.isOnGround() && supported && !jumpBoost && dy > 0.65
                && step != null && step.getValue() <= 0.61) {
            plugin.fail(player, "step", "Step", String.format("stepped up %.2f blocks", dy));
        }

        checkSpeed(player, state, to, horizontal);
        checkNoSlow(player, state, to, horizontal);
        state.wasSupported = supported;
        state.lastDy = dy;
    }

    private static boolean boosted(Location at) {
        // Ice, soul speed and low ceilings all make fast movement legitimate
        return Blocks.near(at, -1.5, -0.05, m -> m.name().contains("ICE") || m.name().startsWith("SOUL_"))
                || Blocks.near(at, 2.0, 2.3, m -> !m.isAir());
    }

    private void checkSpeed(Player player, State state, Location to, double horizontal) {
        if (boosted(to)) {
            state.moves = 0;
            state.distance = 0;
            return;
        }
        state.distance += horizontal;
        if (++state.moves < 20) {
            return;
        }
        AttributeInstance speed = player.getAttribute(Attribute.MOVEMENT_SPEED);
        double factor = speed == null ? 1 : Math.max(1, speed.getValue() / 0.13);
        double average = state.distance / state.moves;
        if (average > 0.43 * factor) {
            plugin.fail(player, "speed", "Speed", String.format("%.2f blocks per tick", average));
        }
        state.moves = 0;
        state.distance = 0;
    }

    private void checkNoSlow(Player player, State state, Location to, double horizontal) {
        ItemStack item = player.getActiveItem();
        boolean using = player.isHandRaised() && item != null && !item.getType().isAir()
                && (item.getType().isEdible() || item.getType() == Material.BOW
                        || item.getType() == Material.SHIELD);
        state.usingMoves = using ? state.usingMoves + 1 : 0;
        // Give momentum time to fade, and only judge movement on the ground
        if (state.usingMoves > 12 && player.isOnGround() && horizontal > 0.18 && !boosted(to)
                && !player.hasPotionEffect(PotionEffectType.SPEED)) {
            plugin.fail(player, "noslow", "NoSlow", "full speed while using an item");
        }
    }

    private void checkJesus(Player player, Location from, Location to, double horizontal) {
        if (ignored(player) || player.isSwimming() || player.isInWater() || horizontal < 0.1
                || Math.abs(to.getY() - from.getY()) > 0.02) {
            return;
        }
        boolean onWater = to.clone().subtract(0, 0.1, 0).getBlock().getType() == Material.WATER
                && !Blocks.near(to, -0.6, 0.1, m -> m != Material.WATER && !m.isAir());
        if (onWater && player.getNearbyEntities(1, 1.5, 1).isEmpty()) {
            plugin.fail(player, "jesus", "Jesus", "walking on water");
        }
    }

    // A vanilla client sends at most 20 movement updates a second
    private void checkTimer(Player player, State state) {
        long now = System.currentTimeMillis();
        state.timerCount++;
        if (now - state.timerStart < 1000) {
            return;
        }
        double rate = state.timerCount * 1000.0 / (now - state.timerStart);
        state.timerFast = rate > 23 ? state.timerFast + 1 : 0;
        if (state.timerFast >= 2 && player.getGameMode() != GameMode.SPECTATOR) {
            plugin.fail(player, "timer", "Timer", String.format("%.0f moves per second", rate));
        }
        state.timerStart = now;
        state.timerCount = 0;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent event) {
        Player player = event.getPlayer();
        Vector velocity = event.getVelocity();
        State state = state(player);
        boolean grounded = Blocks.supported(player, player.getLocation());
        exempt(player, 40);

        if (ignored(player) || !grounded || velocity.getY() < 0.2 || state.knockbackTick >= 0
                || Blocks.near(player.getLocation(), 0, 2.4, m -> !m.isAir())) {
            return;
        }
        int now = Bukkit.getCurrentTick();
        int latency = (player.getPing() + 49) / 50;
        state.knockbackPeak = 0;
        // Holding jump already gives "perfect" resets legitimately, so those are not sampled
        if (!player.getCurrentInput().isJump()) {
            state.knockbackTick = now;
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (state.knockbackPeak < 0.05 && !ignored(player)) {
                plugin.fail(player, "velocity", "Velocity/AntiKB", "ignored knockback");
            }
            if (state.knockbackTick == now) {
                state.knockbackTick = -1;
                jumpSample(player, state, false);
            }
        }, latency + 8L);
    }

    @EventHandler
    public void onInput(PlayerInputEvent event) {
        Player player = event.getPlayer();
        State state = state(player);
        if (state.knockbackTick < 0 || !event.getInput().isJump()) {
            return;
        }
        int delay = Bukkit.getCurrentTick() - state.knockbackTick;
        int latency = player.getPing() / 50;
        state.knockbackTick = -1;
        // Earlier than the ping allows means they jumped before seeing the hit
        jumpSample(player, state, delay >= latency && delay <= latency + 1);
    }

    private void jumpSample(Player player, State state, boolean perfect) {
        if (!plugin.enabled("jump-reset") || player.hasPermission("anticheat.bypass")) {
            return;
        }
        int hits = state.combat.recordJumpReset(perfect,
                plugin.getConfig().getInt("checks.jump-reset.sample-size"),
                plugin.getConfig().getInt("checks.jump-reset.min-matching"));
        if (hits > 0) {
            plugin.flag(player, "JumpReset", hits + " frame-perfect jump resets");
        }
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        exempt(event.getPlayer(), 40);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        exempt(event.getPlayer(), 100);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }
}
