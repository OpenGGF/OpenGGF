package mansion;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import static mansion.Tug.Phase.*;

/** Animated details live between the wall plate and the catch. */
final class PropView {
    private final Art a;
    private final House h;
    private final SceneDraw glow, pupil, white;

    PropView(Art art, House house) {
        a = art;
        h = house;
        glow = a.plain.withTint(0xff47efe6);
        pupil = a.plain.withTint(0xff110022);
        white = a.plain.withTint(0xffffffd9);
    }

    void draw(SceneCanvas c, int left) {
        RoomProps props = h.props;
        Tug t = h.tug;
        int lean = props.rocking;
        Room room = h.place();
        curtains(c, left, room.moon);
        if (room == Room.DINING) curtains(c, left, 123);
        int tilt = Math.min(5, Math.abs(lean) / 32);
        int shift = -Integer.signum(lean) * tilt * 2;
        switch (h.place()) {
            case HALL -> {
                clock(c, props, 220 - left);
                picture(c, left, 352, shift, 65, 0, tilt, lean);
            }
            case CLOAK -> picture(c, left, 220, shift, 56, 1, tilt, lean);
            case TEA -> picture(c, left, 118, shift, 57, 2, tilt, lean);
            case DINING -> picture(c, left, 240, shift, 58, 2, tilt, lean);
        }
        boolean rattle = t.phase == PEEK && t.age > Tug.FIRST_PEEK;
        for (int i = 0; i < props.count; i++) {
            var p = props.pieces[i];
            if (!p.loose && p.fromClock()) continue;
            int x = p.x - left;
            if (x < -24 || x > c.width() + 24) continue;
            int y = p.y;
            if (!p.loose && rattle && Math.abs(p.x - t.home) < 150)
                x += RoomView.wave(h.clock + i, 8, 1);
            if (p.loose) {
                a.icon(c, 10, x, 183, a.faint);
                if (p.impact > 0) a.icon(c, 21, x + p.kind.radius, 172 + p.impact);
                if (p.returning()) a.icon(c, 19 + i % 2, x - 11, y + 5);
            }
            boolean lit = Light.on(h, p.x) || Light.beam(h, p.x, y);
            SceneDraw colour = p.angle >= 8 ? lit ? a.upsideDown : a.blueTurn
                    : lit ? a.plain : p.loose ? a.moon : a.cold;
            a.prop(c, p.angle % 8 * 48, p.kind.ordinal() * 48, 48, x, y, colour);
        }
    }

    private void curtains(SceneCanvas c, int left, int centre) {
        Room room = h.place();
        Draught breeze = h.props.wind;
        int distance = switch (room) {
            case HALL -> 50;
            case CLOAK -> 47;
            case TEA -> 56;
            case DINING -> 46;
        };
        int fabric = room == Room.TEA ? 2 : room == Room.CLOAK ? 1 : 0;
        int height = room == Room.DINING ? 52 : room == Room.TEA ? 71 : 69;
        for (int side = -1; side <= 1; side += 2) {
            int pin = centre + distance * side;
            if (pin - left < -74 || pin - left > c.width() + 74) continue;
            int gust = breeze.strength > 0 ? breeze.windAt(pin)
                    : Integer.signum(breeze.eye - pin) * (breeze.breath / 9);
            a.hem(c, fabric, pin - left, room == Room.DINING ? 74 : 72, height, side, gust,
                    breeze.beat, Light.on(h, pin));
        }
    }

    private void picture(SceneCanvas c, int left, int world, int shift, int y, int id, int tilt, int lean) {
        int x = world - left + shift;
        if (x < -40 || x > c.width() + 40) return;
        boolean lit = Light.on(h, world);
        a.prop(c, 80 * tilt, 640 + id * 80, 80, x, y - tilt / 2,
                lean < 0 ? lit ? a.flip : a.shadowFlip : lit ? a.plain : a.cold);
        // The family portraits quietly wake up to watch the struggle.
        if (lit || h.props.wind.strength < 17 || h.clock % 148 < 6) return;
        int look = Math.clamp((h.tug.x - world) / 37, -1, 1);
        for (int d = -1; d <= 1; d += 2) {
            int ex = x + d * 4 + lean / 120, ey = y - tilt / 2 - (id == 1 ? 5 : 3) + d * lean / 96;
            a.solid(c, ex - 2, ey - 1, 5, 3, glow);
            a.solid(c, ex - 1, ey - 2, 3, 5, white);
            a.solid(c, ex + look, ey - 1, 1, 3, pupil);
        }
    }

    private void clock(SceneCanvas c, RoomProps props, int x) {
        if (x < -48 || x > c.width() + 48) return;
        boolean lit = Light.on(h, 220);
        SceneDraw shade = lit ? a.plain : a.cold;
        int pendulum = Math.clamp(RoomView.wave(h.clock, 112, 2) + props.rocking / 19, -9, 9);
        int arm = Math.abs(pendulum);
        a.prop(c, 384 + arm % 2 * 64, 128 + arm / 2 * 64, 64, x, 109,
                pendulum < 0 ? lit ? a.flip : a.shadowFlip : shade);
        if (props.door >= 4)
            a.prop(c, 384 + h.clock / 6 % 2 * 64, 448, 64, x, 53 + RoomView.wave(h.clock, 20, 3), a.plain);
        a.prop(c, props.door * 64, 576, 64, x, 53, shade);
        if (props.door == 0) {
            int minute = (1 + props.hands / 4) & 15;
            a.prop(c, 384 + minute % 4 * 32, minute / 4 * 32, 32, x, 53, a.plain);
            a.prop(c, 416, 96, 32, x, 53, a.plain);
        }
    }
}
