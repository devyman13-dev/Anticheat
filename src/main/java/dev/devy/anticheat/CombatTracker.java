package dev.devy.anticheat;

import java.util.ArrayDeque;
import java.util.Deque;

/** One player's combat history. No Bukkit code here, so it can be tested on its own. */
public final class CombatTracker {

    private final Deque<Integer> delays = new ArrayDeque<>();
    private int streak;
    private int lastAttackTick = -1;

    /** Records an attack and returns the streak length including it. */
    public int recordAttack(int tick, int resetAfterTicks, int maxGapTicks, int sampleSize) {
        if (lastAttackTick >= 0) {
            int gap = tick - lastAttackTick;
            if (gap > resetAfterTicks) {
                streak = 0;
            }
            if (gap > maxGapTicks) {
                delays.clear();
            } else if (gap > 0) {
                delays.addLast(gap);
                while (delays.size() > sampleSize) {
                    delays.removeFirst();
                }
            }
        }
        lastAttackTick = tick;
        return ++streak;
    }

    private final Deque<Boolean> cooldownHits = new ArrayDeque<>();
    private final Deque<Boolean> jumpResets = new ArrayDeque<>();

    /**
     * Records whether an attack landed as soon as the weapon recharged. Returns how many of a
     * full sample did if that reaches minMatching (and clears the sample), otherwise -1.
     */
    public int recordCooldownHit(int gap, double cooldownTicks, int sampleSize, int minMatching) {
        // 12.5 tick cooldown: a gap of 12 or 13 ticks is "instantly"
        boolean instant = gap >= Math.floor(cooldownTicks) && gap <= Math.ceil(cooldownTicks);
        return sample(cooldownHits, instant, sampleSize, minMatching);
    }

    /** Same idea for knockback: did the jump arrive on the first tick possible? */
    public int recordJumpReset(boolean perfect, int sampleSize, int minMatching) {
        return sample(jumpResets, perfect, sampleSize, minMatching);
    }

    private static int sample(Deque<Boolean> samples, boolean value, int size, int minMatching) {
        samples.addLast(value);
        while (samples.size() > size) {
            samples.removeFirst();
        }
        if (samples.size() < size) {
            return -1;
        }
        int matching = (int) samples.stream().filter(b -> b).count();
        if (matching < minMatching) {
            return -1;
        }
        samples.clear();
        return matching;
    }

    public void recordMiss() {
        streak = 0;
    }

    /**
     * Returns the most repeated delay if at least minMatching of a full sample match it
     * (within tolerance), otherwise -1. A hit clears the sample so one run flags once.
     */
    public int repeatedDelay(int sampleSize, int minMatching, int tolerance) {
        if (delays.size() < sampleSize) {
            return -1;
        }
        int best = -1;
        int bestCount = 0;
        for (int candidate : delays) {
            int count = 0;
            for (int other : delays) {
                if (Math.abs(other - candidate) <= tolerance) {
                    count++;
                }
            }
            if (count > bestCount) {
                best = candidate;
                bestCount = count;
            }
        }
        if (bestCount < minMatching) {
            return -1;
        }
        delays.clear();
        return best;
    }
}
