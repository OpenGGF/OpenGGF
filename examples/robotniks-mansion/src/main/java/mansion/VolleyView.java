package mansion;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;

/** Only a piece under a guest's spell gets the red outline, sight and cross. */
final class VolleyView {
    private final Art a;
    private final SceneDraw warm, hot, warmBack, hotBack, spark, trail, red, white;

    VolleyView(Art art) {
        a = art;
        warm = a.plain.withTint(0xffffb6b6).withFlash(0x77ff0024);
        hot = a.plain.withTint(0xffff9292).withFlash(0xb6ff0024);
        warmBack = warm.withFlipX(true).withFlipY(true);
        hotBack = hot.withFlipX(true).withFlipY(true);
        spark = a.plain.withFlash(0xffff2424);
        trail = hot.withAlpha(0.42f);
        red = a.plain.withTint(0xffff2449);
        white = a.plain.withTint(0xffffffb6);
    }

    void draw(SceneCanvas c, House h, int left) {
        Volley v = h.tug.volley;
        if (v.hurt != 0) {
            int ring = v.ringX - left;
            if (v.hurt < 16) a.object(c, 8 + v.hurt / 2, ring, 158);
            if (h.tug.lesson) return;
            if (v.deflected) {
                int n = v.hurt;
                a.piece(c, RoomProps.Kind.RED_HAT, (n / 2) & 15, ring - n * h.face,
                        142 - n * (34 - n) / 6, a.plain, a.flip);
                return;
            }
            if (v.reclaimed > 0) {
                int r = v.reclaimed;
                for (int d = -1; d <= 1; d += 2)
                    a.icon(c, 19, ring + d * r, v.ringY - r * 2);
            } else {
                if (v.hurt < Volley.BOUNCE - 24 || v.hurt / 4 % 2 == 0)
                    a.actor(c, Art.RING + v.hurt / 4 % 4, ring, v.ringY, 1);
                a.icon(c, 14, ring, v.ringY - 19 + RoomView.wave(h.clock, 22, 2), a.upsideDown);
            }
            return;
        }
        for (int i = 0; i < h.props.count; i++) {
            var p = h.props.pieces[i];
            var s = p.shot;
            if (s == null) continue;
            int x = p.x - left, mark = s.target - left;
            if (h.tug.device.ready(h.tug) && !s.locked()) {
                // Open sights follow the shoes. Only a fixed target gets
                // the solid red cross and the full dotted flight path.
                int gap = 22 - 12 * s.age / Umbrella.TRACK;
                for (int d = -1; d <= 1; d += 2) {
                    int edge = mark + d * gap;
                    a.solid(c, edge - 1, 185, 3, 7, red);
                    a.solid(c, d < 0 ? edge : edge - 6, 189, 7, 3, red);
                    a.solid(c, edge, 186, 1, 5, white);
                }
                for (int k = 1; k < 8; k++) {
                    int px = x + (mark - x) * k / 8, py = p.y + (165 - p.y) * k / 8;
                    a.solid(c, px, py, 2, 2, k == s.age / 3 % 8 ? white : red);
                }
            } else if (s.locked()) {
                cross(c, mark, 188, s.age);
                if (!s.flying()) {
                    // Dotted line follows the dart's path, behind the object
                    // and stopping just above Sonic's shoes.
                    for (int k = 1; k < 8; k++) {
                        int u = x + (mark - x) * k / 8;
                        int y = p.y + (167 - p.y) * k / 8;
                        a.solid(c, u - 2, y - 2, 4, 4, red);
                        if ((k - s.age / 3) % 3 == 0) a.solid(c, u - 1, y - 1, 2, 2, white);
                    }
                }
            }
            if (s.flying()) {
                for (int n = 2; n > 0; n--) {
                    int tail = x + (x - mark) * n / 4;
                    a.piece(c, p.kind, p.angle, tail, p.y - 10 * n, trail, trail);
                }
            }
            object(c, p.kind, p.angle, x, p.y, s.age, s.sinceLock());
        }
        for (int i = 0; i < v.count; i++) {
            Volley.Shot shot = v.shots[i];
            int landed = shot.sinceLanding();
            if (landed >= 0 && landed < 14) {
                int mark = shot.target - left;
                // A low, outward puff marks the spot after the cross goes
                // out, even when the horn is in front of the fallen object.
                for (int side = -1; side <= 1; side += 2) {
                    a.icon(c, landed < 6 ? 19 : 20, mark + side * (5 + landed * 2),
                            183 - landed * (17 - landed) / 6);
                    a.solid(c, mark + side * (8 + landed * 3) - 2, 184 - landed / 2,
                            5 - landed / 3, 2, white);
                }
            }
        }
    }

    private void cross(SceneCanvas c, int x, int y, int age) {
        a.warning(c, age / 6 % 2 * 48, 64, 48, 16, x, y, a.plain);
    }

    private void object(SceneCanvas c, RoomProps.Kind kind, int angle, int x, int y, int age, int sinceLock) {
        boolean bright = sinceLock >= Volley.WARN - 12 || age / 7 % 2 == 1;
        if (sinceLock < Volley.WARN) {
            a.warning(c, age / 5 % 2 * 64, 0, 64, 64, x, y, a.plain);
            if (sinceLock >= 0)
                a.warning(c, 96 + age / 5 % 2 * 16, 64, 16, 24, x, Math.max(40, y - 29), a.plain);
        }
        a.piece(c, kind, angle, x, y + 1, spark, spark);
        a.piece(c, kind, angle, x, y, bright ? hot : warm, bright ? hotBack : warmBack);
    }

    /** The same warning in miniature in the illustrated controls. */
    void lesson(SceneCanvas c, int m, int tick, boolean compact) {
        int age = tick % 112;
        int x = compact ? m + 3 : m - 12, drop = compact ? 86 : 0;
        int stride = compact ? 38 : 64;
        int slide = Tug.ease(0, stride, age - 34, 24);
        a.actor(c, slide > 0 && slide < stride ? Art.RUN + age / 4 % 4 : Art.LOOK, x - slide, drop + 75, 1);
        a.horn(c, x - slide + 15, drop + 79, 1, age / 3 % 4);
        int impact = Volley.THROW + Volley.FLIGHT;
        if (age < impact) {
            int n = Math.max(0, age - Volley.THROW);
            if (age >= Volley.LIFT) cross(c, x, drop + 93, age);
            int distance = compact ? 27 : 65;
            object(c, RoomProps.Kind.POT, RoomView.wave(age, 16, 2) & 15,
                    x + distance - n * distance / (Volley.FLIGHT - 2), drop + 58 + 2 * n, age, age - Volley.LIFT);
        } else if (age < impact + 16) a.object(c, 8 + (age - impact) / 2, x, drop + 80);
    }
}
