package mansion;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import static mansion.Tug.Phase.*;

/** One spring, two mirrored folds of silk. All parts live on the actor sheet. */
final class UmbrellaView {
    private UmbrellaView() { }

    static void stand(SceneCanvas c, Art a, House h, int left) {
        Umbrella u = h.props.umbrella;
        Tug t = h.tug;
        int x = Umbrella.X - left;
        int cap = 153 - Math.min(0, u.rise) / 3;
        int top = 107 - u.rise;
        boolean sight = t.stand && t.phase == DODGE && t.volley.shots[0].active();
        boolean live = u.linedUp || t.phase == SNAG;
        SceneDraw ink = live || h.lit() || u.rise > 0 || h.clock < 70 || Light.beam(h, Umbrella.X, 144)
                ? a.plain : a.moon;
        a.icon(c, 10, x, 183, a.faint);
        if (u.rise < 5) {
            int shake = live ? RoomView.wave(h.clock, 8, 1) : 0;
            a.umbrella(c, 0, 32, 32, Math.min(48, cap - top + 2), x - 16 + shake, top, ink);
        } else {
            for (int y = cap - 10; y > top + 12; y -= 10)
                a.umbrella(c, 0, 140, 12, 10, x - 6, y, ink);
            boolean open = u.rise > 13;
            int sy = open ? 80 : 116, height = open ? 36 : 24;
            a.umbrella(c, 0, sy, 32, height, x - 32, top, a.flip);
            a.umbrella(c, 0, sy, 32, height, x, top, ink);
        }
        a.umbrella(c, 0, 0, 32, 185 - cap, x - 16, cap, ink);
        if (sight || t.phase == SNAG && t.age < 18 || h.clock < 70 && u.rise > 7) {
            int beat = h.clock % 24;
            for (int d = -1; d <= 1; d += 2) {
                int edge = x + 21 * d;
                if (sight) {
                    a.umbrella(c, 0, 150, 12, 8, edge - 6, 176 - beat / 3, live ? a.plain : a.moon);
                    if (live) a.umbrella(c, 0, 150, 12, 8, edge - 6, 165 - beat / 3, a.plain);
                }
                if (live || !sight)
                    a.icon(c, beat < 12 ? 19 : 20, x + d * (17 + beat / 2), top + 14 - beat);
            }
        }
    }

    static void scarf(SceneCanvas c, Art a, House h, int left) {
        Tug t = h.tug;
        int tip = 111 - h.props.umbrella.rise;
        int x = Umbrella.X - left;
        int end = t.x - t.side * 22 - left;
        int dy = t.y - 10 - tip;
        // Dodging towards the guest makes him cross the stand first.
        int span = (end - x) * t.side;
        if (span <= 0) return;
        // Catch the red tip of the existing pose, then pull the fold taut.
        int sag = Math.max(0, Umbrella.TAUT - t.age);
        for (int i = 0; i < span; i += 3) {
            int y = tip + i * dy / span + 4 * sag * i * (span - i) / (span * span);
            a.umbrella(c, 12, 140, 4, 8, x + t.side * i - 2, y - 4, a.plain);
        }
        a.umbrella(c, 16, 140, 16, 20, x - 8, tip - 7, t.side > 0 ? a.plain : a.flip);
        if (t.age < Umbrella.TAUT || t.age % 28 <= 4) a.icon(c, 19, x, tip - 6);
    }
}
