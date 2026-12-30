package mansion;

import static mansion.Tug.Phase.*;

/** The Cloakroom's hat rest. The same patch of brass under the stand
 * lights while the player aims, and trips when the hat lands there. */
final class Umbrella {
    static final int X = 196, HAT = 100, TRACK = 72, TAUT = 24, WINDOW = 78;
    private static final int BOUNCE = 33;
    int rise;
    boolean linedUp;

    static boolean under(int mark) { return Math.abs(mark - X) <= 16; }

    void reset() {
        rise = 0;
        linedUp = false;
    }

    int step(Tug t, int clock) {
        boolean wasLit = linedUp;
        linedUp = t.phase == DODGE && t.volley.hurt == 0 && t.volley.shots[0].active()
                && under(t.volley.shots[0].target);
        if (t.phase == SNAG) {
            // Squash right down to the treadle, overshoot, then settle
            // as the fabric takes the strain.
            rise = Tug.ease(-54, 33, t.age - 2, 10) - Tug.ease(0, 11, t.age - 12, 8);
        } else if (linedUp) {
            // A twitch of the canopy is the same clue as the opening
            // bounce. Keep it visible until the hat actually dives.
            int n = t.volley.shots[0].sinceLock();
            rise = n < 0 ? Math.min(8, rise + 2) : 8 - Tug.ease(0, 16, n, Volley.WARN)
                    - Tug.ease(0, 46, n - Volley.WARN - 4, Volley.FLIGHT - 5);
        } else if (clock < BOUNCE + 36) {
            // Count the hat in on entry. This keeps playing if the player
            // starts shading the lamp straight away, without taking control.
            int n = clock - BOUNCE;
            rise = Tug.ease(0, 25, n, 7) - Tug.ease(0, 25, n - 19, 14);
            if (n == 0) return House.SPRING;
        } else rise -= Math.clamp(rise, -5, 3);
        return linedUp && !wasLit ? House.LATCH : 0;
    }

    static int hatHeight(int clock) {
        int n = clock - BOUNCE;
        if (n < 0) return HAT - Tug.ease(0, 24, n + 26, 17) + Tug.ease(0, 24, n + 9, 9);
        return HAT - Tug.ease(0, 50, n, 11) + Tug.ease(0, 50, n - 13, 25);
    }
}
