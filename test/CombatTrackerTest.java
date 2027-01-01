import dev.devy.anticheat.CombatTracker;

public class CombatTrackerTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        CombatTracker t = new CombatTracker();
        int streak = 0;
        for (int i = 0; i < 15; i++) streak = t.recordAttack(i * 13, 200, 40, 10);
        check(streak == 15, "streak counts");
        check(t.repeatedDelay(10, 8, 0) == 13, "constant delay flags");
        check(t.repeatedDelay(10, 8, 0) == -1, "flag clears sample");
        t.recordMiss();
        check(t.recordAttack(200, 200, 40, 10) == 1, "miss resets streak");
        check(t.recordAttack(600, 200, 40, 10) == 1, "idle resets streak");

        CombatTracker human = new CombatTracker();
        int tick = 0;
        for (int gap : new int[] {12, 15, 13, 18, 11, 14, 13, 16, 12, 17, 13}) {
            human.recordAttack(tick += gap, 200, 40, 10);
        }
        check(human.repeatedDelay(10, 8, 0) == -1, "varied delays pass");
        System.out.println("all tracker tests passed");
    }
}
