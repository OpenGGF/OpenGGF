package mansion;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;

import static mansion.Arrival.*;
import static mansion.RoomProps.Kind.*;
import static mansion.RoomView.wave;
import static mansion.Tug.ease;

/** Blocking for the hall. Everything in front of the wall is on the
 * ordinary actor sheet, including the borrowed parts and their shadows. */
final class ArrivalView {
    private final Art a;
    private final House h;
    private final Arrival scene;
    private final SceneDraw ink, blue, ivory, gold, brass, cord, black, blackBack, rim, rimBack;
    private final SceneDraw after, eclipse, low, moon, flare, afterLight, moonbeam, blackout;
    private final SceneDraw[] haze = new SceneDraw[8];

    ArrivalView(Art art, House house) {
        a = art;
        h = house;
        scene = h.arrival;
        ink = a.plain.withTint(0xf2090024);
        blue = a.plain.withTint(0xff6ddbff);
        ivory = a.plain.withTint(0xffffffdb);
        gold = a.plain.withTint(0xffffdb49);
        brass = a.plain.withTint(0xffdb6d00);
        cord = a.plain.withTint(0xff6d2449);
        black = a.plain.withFlash(0xff090021);
        blackBack = black.withFlipX(true);
        rim = a.plain.withFlash(0xff49246d);
        rimBack = rim.withFlipX(true);
        after = a.plain.withFlash(0xffffb624).withAlpha(0.36f);
        eclipse = a.plain.withTint(0xff24246d);
        low = a.plain.withTint(0xff6d6db6);
        moon = a.plain.withTint(0xff4949b6);
        flare = a.plain.withFlash(0x5b6d92ff);
        for (int i = 0; i < haze.length; i++)
            haze[i] = a.plain.withTint(((i + 1) * 12 << 24) | 0x6d92db);
        afterLight = a.plain.withTint(0x55ffb624);
        moonbeam = a.plain.withTint(0x3d6d92ff);
        blackout = a.plain.withTint(0xbc000012);
    }

    static int camera(House h, int width, boolean touch, int normal) {
        int t = h.arrival.time;
        int centre = width >= 480 ? 240 : 194;
        int desk = centre - width / 2;
        if (touch) {
            // Keep the rug still as Sonic runs. The farthest backswing
            // needs a little more room than the left end of the runway.
            desk = Math.max(desk, 368 - width);
        }
        // The walk is on the floor. Pan right only after Tails flies
        // above the pad. Leave a clear lane for every red mark and shot.
        int stop = touch ? Math.min(centre - width / 2, BENCH_X - 121) : centre - width / 2;
        int pan = switch (h.arrival.beat) {
            case WALK -> {
                int enter = Math.min(stop, h.arrival.foxX() - (touch ? 121 : 32));
                // Follow the third shadow just far enough to keep its eyes
                // clear of the upper action button on a narrow touch screen.
                int reveal = touch ? Math.max(enter, 336 - width) : enter;
                yield ease(enter, reveal, t - COUNT + 24, 85);
            }
            case BUILD -> ease(touch ? Math.max(stop, 336 - width) : stop, desk, t - 10, 30);
            case TOSS -> ease(desk, normal, t - RECEIVE, 21);
            case EXIT -> {
                int end = Math.min(stop, touch ? -82 : 0);
                yield t < 215 ? ease(normal, end, t, 68) : ease(end, normal, t - 215, 55);
            }
            default -> desk;
        };
        return Math.clamp(pan, -160, 640 - width);
    }

    /** A cloud moves off the moon. On the third count the shutters close. */
    void moonlight(SceneCanvas c, SceneImage plate, int source) {
        int t = scene.time;
        SceneDraw style = t < 16 ? low : t < 62 ? a.plain : t < 70 ? low
                : t < THIRD ? moon : t < THIRD + 4 ? flare : t < DARK ? low : eclipse;
        c.drawRegion(plate, source, t >= 62 && t < DARK ? 224 : 0, c.width(), 224,
                0, 0, c.width(), 224, style);
    }

    int sonicPose() {
        int t = scene.time;
        if (scene.beat == Beat.TOSS) {
            if (t < RECEIVE - 7) return Art.LOOK;
            return t < RECEIVE + 10 ? Art.RECEIVE : Art.HANDS;
        }
        if (t < 89) return Art.WALK + t / 4 % 8;
        if (t < CALL + 14 || t >= ANSWER - 6 && t < COUNT + 32) return Art.IDLE;
        return t < DARK ? Art.LOOK : Art.DUCK;
    }

    void scene(SceneCanvas c, int left) {
        int t = scene.time, x = scene.foxX() - left;
        switch (scene.beat) {
            case WALK -> {
                door(c, left, 32 - ease(0, 32, t - 37, 18), false);
                int pose = t >= 12 && t < 66 ? Art.FOX_WALK + (t - 12) / 4 % 8
                        : t >= DARK ? Art.BEND : Art.TAILS;
                int face = t >= CALL + 7 && t < ANSWER + 17 ? -1 : 1;
                if (t >= 62 && t < DARK) shadows(c, left, pose, face);
                desk(c, left, 0);
                a.icon(c, 10, x, 185);
                fox(c, pose, x, 169, face);
            }
            case BUILD -> build(c, left);
            case TOSS -> {
                int pose = t < 14 ? Art.BEND : t < RELEASE ? Art.RAISE : t < RELEASE + 21 ? Art.POINT : Art.TAILS;
                fox(c, pose, x, 111, 1);
            }
            case FIRST_CATCH -> {
                int face = h.x >= BENCH_X ? 1 : -1;
                int pose = h.tug.phase == Tug.Phase.POP ? Art.RAISE : h.lit() ? Art.TAILS : Art.BEND;
                fox(c, pose, x, 111, face);
            }
            case EXIT -> {
                door(c, left, ease(0, 32, t - 180, 18) - ease(0, 32, t - 223, 18), true);
                if (t >= 223) return;
                int y = 111 + ease(0, 58, t - 157, 33) - arc(t - 157, 33, 31);
                if (t >= 190) {
                    a.icon(c, 10, x, 185);
                    int step = ease(0, 20, t - 204, 18);
                    a.fox(c, Art.FOX_WALK + t / 3 % 8, x, y - step, h.clock, 1, step < 12 ? a.flip : a.shadowFlip);
                } else if (t >= 157) fox(c, Art.JUMP, x, y, -1);
                else fox(c, t < 64 ? Art.POINT : Art.TAILS, x, y, h.x < BENCH_X ? -1 : 1);
            }
            default -> { }
        }
    }

    private void door(SceneCanvas c, int left, int open, boolean leaving) {
        if (open < 1) return;
        int x = 20 - left;
        a.doorway(c, x, open, leaving);
        a.solid(c, x + open, 80, 1, 84, leaving ? gold : blue);
        for (int i = 0; i < 6; i++)
            a.solid(c, x - i * 2, 164 + i * 4, open + 4 * i, 4, leaving ? afterLight : moonbeam);
    }

    private void fox(SceneCanvas c, int pose, int x, int y, int face) {
        a.fox(c, pose, x, y, h.clock, 1, face > 0 ? a.plain : a.flip);
    }

    private void shadows(SceneCanvas c, int left, int foxPose, int face) {
        int t = scene.time;
        int x = scene.foxX() - left - 12, y = 119;
        // Only the wall catches the light. The two projections share
        // the stride and the exact turn of each actor's head.
        for (int row = 0; row < 27; row++) {
            int level = Math.min(Math.min(row, 26 - row), Math.min(7, (t - 62) / 3));
            int start = 53 - left - row;
            a.solid(c, start, 34 + 5 * row, 234 + 4 * row, 5, haze[level]);
        }
        a.fox(c, foxPose, x + 1, y, h.clock, 2, face > 0 ? rim : rimBack);
        a.fox(c, foxPose, x, y, h.clock, 2, face > 0 ? black : blackBack);
        int sx = h.x - left + 2;
        // The late shadow takes two more steps after both friends stop.
        if (t >= COUNT - 34) {
            int walk = t - COUNT + 34;
            int odd = sx + ease(0, 90, walk, 92);
            int rise = ease(0, 14, walk - 51, 51);
            int frame = walk < 92 ? walk / 13 % 2 : t < THIRD ? 2 : 7;
            int cy = 112 - rise + wave(walk, 25, 2);
            a.guest(c, 0, frame, odd + 1, cy, 92, rim);
            a.guest(c, 0, frame, odd, cy, 92, black);
            if (t >= THIRD + 5 && t < DARK - 6) a.icon(c, 11, odd - 8, cy - 5);
        }
        a.actor(c, sonicPose(), sx + 1, 114, 2, h.face > 0 ? rim : rimBack);
        a.actor(c, sonicPose(), sx, 114, 2, h.face > 0 ? black : blackBack);
    }

    private static int arc(int elapsed, int length, int height) {
        int n = Math.clamp(elapsed, 0, length);
        return 4 * height * n * (length - n) / (length * length);
    }

    private void build(SceneCanvas c, int left) {
        int t = scene.time, x = scene.foxX() - left;
        int y = 169 - ease(0, 58, t - 5, 27) - arc(t - 5, 27, 36) - arc(t - 215, 55, 33);
        int pose;
        if (t < 5) pose = Art.TAILS;
        else if (t < 32) pose = t < 23 ? Art.RISE : Art.FLY;
        else if (t >= 216 && t < 270) pose = t < 243 ? Art.RISE : Art.FLY;
        else if (t >= 121 && t < 159 || t >= 340) pose = Art.RAISE;
        else if (t < 47 || t >= 108 && t < 176 || t >= 211 && t < 289) pose = Art.POINT;
        else if (t % 34 < 10) pose = Art.BEND;
        else {
            // Hover just over the fittings, dipping to pick up the next one.
            pose = Art.FLY;
            y -= arc(t % 34 - 10, 24, 5);
        }
        fox(c, pose, x, y, t >= 211 && t < 259 ? -1 : 1);
        desk(c, left, t);
        if (t > 25) a.icon(c, t % 104 < 9 ? 31 : 11, 220 - left, 104 + wave(t, 32, 3));
        if (t >= 70 && t < 113 || t >= 179 && t < 213 || t >= 289 && t < 356) {
            for (int i = 0; i < 4; i++) {
                int d = (t + i * 5) % 17;
                a.icon(c, 19 + i % 2, 133 - left + (i % 2 == 0 ? -1 : 1) * d,
                        116 - arc(d, 17, 14 + 4 * i));
            }
        }
    }

    /** The desk lamp loses its glass, the clock spits a cog and the
     * cut bell cord recoils. The three pieces stay on the bench. */
    private void desk(SceneCanvas c, int left, int t) {
        int base = 154 - left;
        a.solid(c, base - 6, 125, 13, 3, brass);
        a.solid(c, base - 1, 115, 3, 10, brass);
        a.solid(c, base - 1, 116, 1, 9, gold);
        a.solid(c, base - 5, 114, 11, 3, gold);
        int rope = 72 - left;
        a.solid(c, rope - 1, 33, 3, 34 - ease(0, 30, t - 242, 14), cord);
        a.solid(c, rope, 33, 1, 34 - ease(0, 30, t - 242, 14), gold);
        int work = 134 - left;
        if (t >= 299) {
            a.airborne(c, 0, work + 2, 115, t % 13 < 3 && t < 353 ? a.flash : a.plain);
            return;
        }
        int glass = ease(base, work - 5, t - 41, 34);
        int height = 108 + ease(0, 12, t - 41, 34) - arc(t - 41, 34, 14);
        a.bead(c, 1, glass, height, 9);
        a.bead(c, 0, glass, height, 7);
        a.solid(c, glass - 3, height - 4, 3, 3, ivory);
        if (t < 41) a.icon(c, 19, base + 8, 99 + wave(h.clock, 40, 3));
        if (t >= 114) {
            int x = ease(220 - left, work, t - 114, 66);
            int y = ease(53, 116, t - 114, 66) - arc(t - 114, 66, 15);
            a.piece(c, COG, t < 180 ? t / 2 % 8 : 0, x, y, a.plain, a.upsideDown);
        }
        int bell = ease(rope, work + 10, t - 244, 50);
        // Toss it up over the spinning tails before it lands on the bench.
        int drop = ease(77, 116, t - 244, 50) - arc(t - 244, 50, 48);
        a.piece(c, BELL, t < 244 ? 0 : (16 - Math.min(4, (t - 244) / 10)) & 15, bell, drop, a.plain, a.upsideDown);
    }

    void foreground(SceneCanvas c, int left, Lettering l, boolean hud) {
        if (scene.beat == Beat.TOSS) toss(c, left);
        if (scene.beat == Beat.WALK && scene.time >= DARK) {
            a.solid(c, 0, 0, c.width(), 224, blackout);
            if (scene.time < DARK + 19 || scene.time > WAKE - 13)
                a.icon(c, 11, (scene.time < DARK + 19 ? 268 : 220) - left, 99);
        }
        if (!hud) return;
        Speech line = scene.speech();
        if (scene.beat == Beat.BUILD && line == null) progress(c, l, left);
        else if (line != null) speak(c, line, l);
        else if (scene.beat == Beat.WALK && scene.time < CALL - 16) {
            int mid = c.width() / 2, w = l.width(Room.HALL) + 22;
            ribbon(c, mid, 22, w, 24, brass);
            l.room(c, Room.HALL, mid, 22);
        }
    }

    private void toss(SceneCanvas c, int left) {
        int t = scene.time;
        if (t < RELEASE) {
            int x = ease(136, BENCH_X, t - 4, 24) - left;
            a.airborne(c, 0, x, ease(115, 84, t - 4, 24), a.plain);
        } else if (t < RECEIVE) {
            int flight = RECEIVE - RELEASE;
            for (int step = 3; step >= 0; step--) {
                int n = t - RELEASE - step * 2;
                if (n < 0) continue;
                int x = BENCH_X - left + (h.x - BENCH_X) * n / flight;
                int y = 84 + 50 * n / flight - arc(n, flight, 40);
                a.airborne(c, n * 8 / flight, x, y, step == 0 ? a.plain : after);
                if (step > 0) a.icon(c, 19, x - step * 2, y - step * 3);
            }
        } else {
            int n = t - RECEIVE, x = h.x - left;
            int y = ease(134, 166, n - 8, 12);
            if (n < 16) a.object(c, 8 + n / 2, x, y);
            a.airborne(c, 0, x + ease(0, 16, n - 8, 12), y, n < 3 ? a.flash : a.plain);
            for (int d = -1; d <= 1; d += 2)
                a.icon(c, 20, x + d * (n + 10), 131 - arc(n, 22, 21));
        }
    }

    private void progress(SceneCanvas c, Lettering l, int left) {
        int t = scene.time;
        int x = c.width() / 2;
        ribbon(c, x, 20, 128, 28, gold);
        a.bead(c, 0, x + 4, 20, 8);
        a.piece(c, COG, 0, x + 26, 20, t >= 184 ? a.plain : a.shadow, a.plain);
        a.piece(c, BELL, 0, x + 48, 20, t >= 299 ? a.plain : a.shadow, a.plain);
        boolean warn = false;
        if (scene.knocks > 0 && h.tug.volley.aiming(t)) {
            for (int i = 0; i < h.tug.volley.count; i++) {
                Volley.Shot s = h.tug.volley.shots[i];
                if (s.active() && !s.flying()) {
                    int safe = s.target > 199 ? -1 : 1;
                    warn = !s.locked() || Math.abs(h.x - s.target) <= Volley.RADIUS;
                    if (warn && s.locked()) a.cue(c, t / 8 % 2, h.x - left + safe * 29, 141, safe);
                    break;
                }
            }
        }
        if (warn) ribbon(c, x, 209, l.width(House.Tip.DODGE) + 14, 24, brass);
        l.builder(c, x - 31, 20);
        if (warn) l.tip(c, House.Tip.DODGE, x, 209);
    }

    private void speak(SceneCanvas c, Speech line, Lettering l) {
        boolean unknown = line == Speech.WHISPER || line == Speech.THREE;
        boolean sonic = line == Speech.SONIC;
        int w = l.width(line) + (unknown ? 58 : 76);
        int x = c.width() / 2, y = 30;
        if (unknown) {
            y += wave(h.clock, 54, 2);
            ribbon(c, x, y, w, 26, blue);
            a.icon(c, 19, x - w / 2 + 14, y);
            a.icon(c, 19, x + w / 2 - 14, y);
        } else {
            ribbon(c, x, y, w, 46, sonic ? blue : gold);
            int px = x - w / 2 + 31;
            a.solid(c, px + 26, y - 18, 1, 36, sonic ? blue : brass);
            if (sonic) a.actor(c, Art.IDLE, px, y, 1);
            else if (line == Speech.IDEA) fox(c, Art.FLY, px + 7, y + 4 + wave(h.clock, 34, 1), 1);
            else a.tails(c, px + 6, y, h.clock, 1);
            x += 27;
        }
        l.speak(c, line, x, y, unknown ? l.blue : l.normal);
    }

    private void ribbon(SceneCanvas c, int middle, int y, int w, int height, SceneDraw trim) {
        int x = middle - w / 2, top = y - height / 2;
        a.solid(c, x + 3, top, w - 6, height, ink);
        a.solid(c, x, top + 3, w, height - 6, ink);
        for (int k = 0; k < 2; k++) {
            a.solid(c, x + 4, top + 1 + k * (height - 3), w - 8, 1, trim);
            int dx = x + 1 + k * (w - 3);
            a.solid(c, dx, top + 4, 1, height - 8, trim);
            a.solid(c, dx - k, y - 1, 2, 3, ivory);
        }
    }
}
