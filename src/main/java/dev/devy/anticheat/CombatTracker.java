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
