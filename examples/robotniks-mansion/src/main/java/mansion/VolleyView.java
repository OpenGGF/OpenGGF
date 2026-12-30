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
            if (s.locked()) {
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
            object(c, p.kind, p.angle, x, p.y, s.age);
        }
    }

    private void cross(SceneCanvas c, int x, int y, int age) {
        a.warning(c, age / 6 % 2 * 48, 64, 48, 16, x, y, a.plain);
    }

    private void object(SceneCanvas c, RoomProps.Kind kind, int angle, int x, int y, int age) {
        boolean bright = age >= Volley.THROW - 12 || age / 7 % 2 == 1;
        if (age < Volley.THROW) {
            a.warning(c, age / 5 % 2 * 64, 0, 64, 64, x, y, a.plain);
            if (age >= Volley.LIFT)
                a.warning(c, 96 + age / 5 % 2 * 16, 64, 16, 24, x, Math.max(40, y - 29), a.plain);
        }
        a.piece(c, kind, angle, x, y + 1, spark, spark);
        a.piece(c, kind, angle, x, y, bright ? hot : warm, bright ? hotBack : warmBack);
    }

    /** The same warning in miniature in the illustrated controls. */
    void lesson(SceneCanvas c, int m, int tick) {
        int age = tick % 112;
        int x = m - 12, slide = Tug.ease(0, 64, age - 34, 24);
        a.actor(c, slide > 0 && slide < 64 ? Art.RUN + age / 4 % 4 : Art.LOOK, x - slide, 75, 1);
        a.horn(c, x - slide + 15, 79, 1, age / 3 % 4);
        int impact = Volley.THROW + Volley.FLIGHT;
        if (age < impact) {
            int n = Math.max(0, age - Volley.THROW);
            if (age >= Volley.LIFT) cross(c, x, 93, age);
            object(c, RoomProps.Kind.POT, RoomView.wave(age, 16, 2) & 15,
                    x + 65 - n * 5, 58 + 2 * n, age);
        } else if (age < impact + 16) a.object(c, 8 + (age - impact) / 2, x, 80);
    }
}
