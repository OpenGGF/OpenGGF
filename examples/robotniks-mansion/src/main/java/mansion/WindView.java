package mansion;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import static mansion.Tug.Phase.*;

/** Short streams spiral round the line. Each uses a single piece of
 * hand-pixelled wind at one of sixteen angles. The curves are in room space. */
final class WindView {
    private final Art a;
    private final House h;
    private final SceneDraw thin, thinFlip, wisp, bright, warm, haze, echo, echoFlip;
    private final int[] sin = new int[128];

    WindView(Art art, House house) {
        a = art;
        h = house;
        thin = a.plain.withTint(0x91dcfaff);
        thinFlip = thin.withFlipX(true);
        wisp = a.plain.withTint(0x9cc5ddff);
        bright = a.plain.withTint(0xdfffffff);
        warm = a.plain.withTint(0xedffffff).withFlash(0xb8ffcc44);
        haze = a.plain.withTint(0xb290deff);
        echo = a.plain.withTint(0x6646ceff);
        echoFlip = echo.withFlipX(true);
        for (int i = 0; i < sin.length; i++) sin[i] = (int) Math.round(64 * Math.sin(Math.PI * i / 64));
    }

    void room(SceneCanvas c, int left) {
        Draught wind = h.props.wind;
        if (wind.strength < 7) return;
        int n = wind.strength < 16 ? 2 : wind.strength < 28 ? 4 : 6;
        int time = wind.beat;
        for (int i = 0; i < n; i++) {
            int side = (i & 1) == 0 ? 1 : -1;
            int k = (time * (i % 3 + 3) + 53 * i) % 256;
            int dist = wind.blast >= 8 ? k : 256 - k;
            int x = wind.eye - left + side * (24 + dist);
            if (x < -32 || x > c.width() + 32 || k < 15 || k >= 248) continue;
            int y = 148 - 12 * i + sin[(time * 2 + 35 * i) & 127] / 6;
            y += (80 - Math.min(80, dist)) * i / 7;
            boolean right = wind.blast >= 8 ? side > 0 : side < 0;
            a.curl(c, (time / 3 + i) % 8, x, y, right ? thin : thinFlip);
        }
    }

    void guest(SceneCanvas c, int left) {
        Tug t = h.tug;
        if (t.phase == HIDDEN || t.phase == POP || t.phase == SIP) return;
        int age = t.age, x = t.x - left, y = t.y;
        boolean windup = t.phase == PULL && t.tow.aboutToKick();
        boolean surge = t.phase == PULL && (t.tow.kicking() || t.tow.sliding());
        int r = (windup ? 50 : 43) + RoomView.wave(h.clock, 29, 3);
        if (t.phase == PEEK) r = Math.min(r, 18 + age);
        if (t.guest.pulls == 4 && t.guest != Tug.Guest.DUET) r += 5;
        boolean gold = t.canHeave() || t.phase == PEEK && age >= t.charge || t.phase == HEAVE;
        if (surge || t.phase == CROSS || t.phase == FLASH) {
            int frame = t.temper > 0 ? 5 : t.phase == FLASH ? 4 : 7;
            int dx = t.phase == CROSS && age < Tug.TURN && age > Tug.SWING ? t.side : -t.side;
            a.guest(c, RoomView.pose(t), frame, x + dx * 14, y + 3,
                    t.guest.pulls == 4 && t.guest != Tug.Guest.DUET ? 76 : 64, t.side > 0 ? echo : echoFlip);
        }
        if (t.phase != PEEK || age >= Tug.FIRST_PEEK) {
            a.halo(c, h.clock / 5 % 4, x, y, 2 * r, gold ? warm : surge ? wisp : haze);
        }
        if (windup || t.phase == FLASH && age < 16 || t.phase == HEAVE && age < 13) {
            int size = windup ? 111 - 4 * (h.clock % 7) : age * 6 + 27;
            a.halo(c, 4 + age / 3 % 2, x, y, size, t.phase == HEAVE ? warm : bright);
        }
    }

    void line(SceneCanvas c, int left) {
        Tug t = h.tug;
        if (t.phase == PEEK || t.phase == HIDDEN || t.phase == POP) return;
        int jet = t.nozzle() - left, dx = t.x - left - jet, dy = t.y - 170;
        boolean snap = t.phase == HEAVE && t.age < 13 || t.phase == FLASH;
        int time = h.props.wind.beat;
        boolean gold = t.canHeave() || t.phase == HEAVE || t.phase == SIP;
        int length = Math.abs(dx) + Math.abs(dy);
        if (length > 20) {
            for (int i = 0; i < 9; i++) {
                int t0 = (time * (snap ? 9 : 6) + i * 29) & 127;
                int p = snap ? t0 : 127 - t0;
                int angle = (i * 57 + time * 3 + p / 2) & 127;
                int width = 8 + p * 21 / 128;
                int lift = sin[angle] * width / 64;
                int u = jet + dx * p / 128 - dy * lift / length;
                int v = 170 + dy * p / 128 + dx * lift / length;
                int curl = sin[(angle + 32) & 127] / 2;
                int frame = compass(dx - dy * curl / 64, dy + dx * curl / 64);
                if (!snap) frame = (frame + 8) & 15;
                a.streak(c, frame, u, v, angle > 63 ? thin : gold ? warm : bright);
            }
        }
        a.prop(c, 256 + time / 2 % 8 * 32, 896, 32, jet + t.side * 6, 170, gold ? warm : bright);
    }

    private static int compass(int dx, int dy) {
        int x = Math.abs(dx), y = Math.abs(dy);
        int n = 5 * y < x ? 0 : 3 * y < 2 * x ? 1 : 2 * y <= 3 * x ? 2 : y < 5 * x ? 3 : 4;
        if (dx < 0) n = 8 - n;
        return dy < 0 ? -n & 15 : n;
    }
}
