package mansion;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import static com.openggf.mods.ui.MenuTheme.*;
import static mansion.Tug.Phase.*;

/**
 * A dark room takes one opaque quad. The lamp exposes stepped strips of the
 * matching lit plate in the same texture. No light buffer or blending pass.
 * All moving objects, including the individual beads, share the actor sheet.
 */
final class RoomView {
    private final SceneDraw inkPaint = SceneDraw.plain().withTint(INK);
    private final SceneDraw headPaint = SceneDraw.plain().withTint(HEAD);
    private final SceneDraw goldPaint = SceneDraw.plain().withTint(GOLD);
    private final SceneDraw redPaint = SceneDraw.plain().withTint(RED);
    private final SceneDraw cyanPaint = SceneDraw.plain().withTint(CYAN);
    private final SceneDraw amberPaint = SceneDraw.plain().withTint(AMBER);

    private final SceneDraw[][] dustPaint = new SceneDraw[3][6];

    private final Art a;
    private final House h;
    private final PropView props;
    private final Prompt prompt;
    private final WindView wind;
    private final ArrivalView arrival;
    final VolleyView volley;
    private final SceneDraw[] shade = new SceneDraw[5];
    private Tug t;
    boolean touch;

    RoomView(Art art, House house) {
        a = art;
        h = house;
        props = new PropView(art, house);
        prompt = new Prompt(art, house);
        wind = new WindView(art, house);
        arrival = new ArrivalView(art, house);
        volley = new VolleyView(art);
        shade[0] = a.plain;
        shade[1] = a.plain.withTint(0xffddddff);
        shade[2] = a.plain.withTint(0xffbbbbff);
        shade[3] = a.plain.withTint(0xff9999ee);
        shade[4] = a.plain.withTint(0xff7766cc);
        for (int level = 0; level < 6; level++) {
            int alpha = (42 + level * 42) << 24;
            dustPaint[Dust.BLUE][level] = a.plain.withTint(alpha | 0xa5edff);
            dustPaint[Dust.GOLD][level] = a.plain.withTint(alpha | 0xffed92);
            dustPaint[Dust.VIOLET][level] = a.plain.withTint(alpha | 0xb694dc);
        }
    }

    /** The plate has 160 pixels of spare scenery beyond each door. A touch
     * pad can be on either side, and is still visible at rest. */
    static int camera(House h, int width, boolean touch) {
        Tug t = h.tug;
        int focus = t.phase == HIDDEN ? h.x : t.focus;
        int left = width >= 480 ? (480 - width) / 2 : Math.clamp(focus - width / 2, 0, 480 - width);
        if (touch) {
            int inset = Math.min(144, width * 3 / 8);
            // Leave room for the opening bounce on either pad layout.
            if (t.stand && (t.phase == HIDDEN || t.phase == PEEK || t.phase == FLASH))
                inset = Math.min(inset, Math.max(100, width - 220));
            left = Math.clamp(left, h.x - width + inset, h.x - inset);
        }
        if (h.arrival.staged()) return ArrivalView.camera(h, width, touch, left);
        if (t.phase == DODGE) {
            // Include the grounded targets in the pan, even after Sonic
            // has run away. The player can also turn back for a loose ring.
            Volley v = t.volley;
            int near = h.x, far = h.x;
            if (v.targeting()) {
                near = Math.min(near, v.plate);
                far = Math.max(far, v.plate);
            }
            if (v.loose()) {
                near = Math.min(near, v.ringX);
                far = Math.max(far, v.ringX);
            }
            for (int i = 0; i < v.count; i++) {
                Volley.Shot shot = v.shots[i];
                if (!shot.active()) continue;
                near = Math.min(near, shot.target);
                far = Math.max(far, shot.target);
            }
            int inset = Math.min(touch ? 121 : 28, (width - (far - near)) / 2);
            left = Math.clamp(left, far - width + inset, near - inset);
            if (touch) left = Math.clamp(left, h.x - width + 106, h.x - 106);
        }
        if (touch && t.phase != HIDDEN) {
            // Keep Swoosh's face and the hat between the two columns of
            // buttons. In left-handed mode the C button is at eye level.
            if (t.stand && t.phase == DODGE && t.volley.shots[0].active()) {
                int hat = t.volley.shots[0].windup;
                left = Math.clamp(left, hat - width + 64, hat - 64);
            }
            int margin = t.stand && (t.phase == DODGE || t.phase == SNAG) ? 75 : 42;
            left = Math.clamp(left, t.x - width + margin, t.x - margin);
        }
        int jolt = t.phase == HEAVE && t.age < 5 ? 2 - t.age
                : t.phase == PULL && t.tow.kickStarted() ? t.side * 2 : 0;
        return Math.clamp(left + jolt, -160, 640 - width);
    }

    void draw(SceneCanvas c, Lettering letters, boolean edge, boolean hud) {
        t = h.tug;
        int width = c.width();
        int left = camera(h, width, touch);
        if (h.page == House.Page.STORY && h.showingClue()) {
            // Leave space beside the player for the evidence. The camera
            // stays put while the two pieces of paper come together.
            left = Math.clamp(h.x - width / 2 + h.clueSide() * 52, -160, 640 - width);
        }
        if (h.card > 0 && hud) {
            // Pan from the room's centre to the door. Sonic steps onto
            // the rug only after the watch has cleared his end of the room.
            int pan = Tug.ease((480 - width) / 2, left, 48 - h.card, 48);
            SceneImage room = a.rooms[h.place().ordinal()];
            c.drawRegion(room, 160 + pan, 0, width, 224, 0, 0, width, 224, shade[Math.min(4, h.card / 4)]);
            CallingCard.draw(c, a, letters, h.place(), h.card, touch && width < 480);
            return;
        }
        light(c, left);
        dust(c, left, Dust.BACK);
        props.draw(c, left);
        if (h.arrival.beat != Arrival.Beat.OFF) arrival.scene(c, left);
        wind.room(c, left);
        dust(c, left, Dust.MIDDLE);
        int x = h.x - left;
        if (!h.arrival.staged()) details(c, left);
        if (t.phase == DODGE || t.spark > 0) plate(c, left);
        a.icon(c, 10, x, 185);
        if (!h.lit() && !h.arrival.bare()) haunt(c, left);
        hero(c, x);
        dust(c, left, Dust.FRONT);
        if (h.arrival.staged()) {
            if (t.phase == DODGE) volley.draw(c, h, left);
            arrival.foreground(c, left, letters, hud);
            return;
        }
        if (t.phase != HIDDEN) action(c, left, edge);
        if (t.phase == DODGE) volley.draw(c, h, left);
        if (hud) {
            prompt.draw(c, left, letters, touch);
            hud(c, letters, edge, left);
        }
    }

    private void light(SceneCanvas c, int left) {
        int width = c.width();
        SceneImage room = a.rooms[h.place().ordinal()];
        int source = 160 + left;
        if (h.arrival.beat == Arrival.Beat.WALK) {
            arrival.moonlight(c, room, source);
            return;
        }
        boolean lighting = h.page == House.Page.ROOM && t.phase == POP && h.journal.progress(h.place()) + 1 == h.place().end && t.age >= 8;
        c.drawRegion(room, source, h.lit() ? 224 : 0, width, 224,
                0, 0, width, 224, h.lit() ? a.plain : shade[h.props.wind.strength / 10]);
        if (lighting) {
            int r = (t.age - 8) * 13 + 32;
            int from = Math.max(0, h.x - left - r), to = Math.min(width, h.x - left + r);
            c.drawRegion(room, source + from, 224, to - from, 224, from, 0, to - from, 224, a.plain);
        }
        if (h.arrival.bare() || h.lit() || lighting || t.phase != HIDDEN && t.phase != FLASH || h.missTime > 0) return;
        int length = h.hose() ? 165 : 114;
        boolean burst = t.phase == FLASH && t.age < 16;
        int start = h.x + h.face * (Light.offset(h) - 1);
        int centre = Light.height(h);
        for (int i = 0; i < length; i += 4) {
            int step = Math.min(4, length - i);
            int x0 = h.face > 0 ? start + i : start - i - step;
            int x1 = Math.min(left + width, x0 + step);
            x0 = Math.max(left, x0);
            if (x0 >= x1) continue;
            int d = Math.min(i + step / 2, length - 1);
            int radius = Light.radius(d, length, burst);
            int top = Math.max(0, centre - d / 3 - radius);
            int bottom = Math.min(199, centre - d / 3 + radius);
            c.drawRegion(room, 160 + x0, 224 + top, x1 - x0, bottom - top,
                    x0 - left, top, x1 - x0, bottom - top, a.plain);
        }
    }

    private void dust(SceneCanvas c, int left, int layer) {
        Dust.Mote[] motes = h.props.dust.motes;
        for (int i = 0; i < motes.length; i++) {
            var p = motes[i];
            if (p.life == 0 || p.layer() != layer) continue;
            int x = p.project(p.x, left + c.width() / 2) - left, y = p.project(p.y, 108);
            if (x < 0 || x >= c.width()) continue;
            int spin = wave(h.clock + i * 7, 73 + i % 37, 17);
            int level = Math.clamp((p.light + spin) / 26, 0, 5);
            if (level == 0 && i % 3 != 0) continue;
            int fleck = layer == Dust.BACK ? 0 : layer == Dust.FRONT ? (i % 3 == 0 ? 6 : 5)
                    : spin < -6 ? 1 : spin < 4 ? 2 : 3 + (i & 1);
            if (p.glint > 0 && layer != Dust.FRONT) fleck = 7;
            a.mote(c, fleck, x, y, dustPaint[p.hue][level]);
        }
    }

    private void details(SceneCanvas c, int left) {
        int time = h.clock;
        Room room = h.place();
        int sx = room.secretX - left;
        if (!h.journal.found(room) && h.lit()) {
            int q = time % 83;
            if (q < 28 || h.atSecret() || room == Room.HALL) {
                a.icon(c, q < 13 ? 19 : 20, sx, room.secretY);
                if (q < 28) a.icon(c, 21, sx + 10, room.secretY - 5 + q % 12);
            }
        }
        if (h.shine > 0) {
            int elapsed = 88 - h.shine;
            int y = 111 - Math.min(28, elapsed) + wave(elapsed, 18, 3);
            a.object(c, 6, sx, y);
            a.treasure(c, h.found, sx, y, 64);
            if (elapsed < 24) a.object(c, 8 + elapsed / 3, sx, y);
        }
        if (h.glow > 0) {
            for (int i = 0; i < 10; i++) {
                int x = h.x - left + (i % 2 == 0 ? 1 : -1) * ((54 - h.glow) * 6 + i * 4);
                a.icon(c, 19 + i % 2, x, 43 + (i * 41 + h.glow) % 120);
            }
        }
        if (t.phase != HIDDEN || h.missTime > 0) return;
        if (h.lit() && !h.atRight()) {
            int target = h.journal.found(room) ? 444 : room.secretX;
            int direction = Integer.signum(target - h.x);
            if (target - left < 25 || target - left > c.width() - 25) {
                int edge = 16 + wave(time, 31, 3);
                a.icon(c, 15, direction < 0 ? edge : c.width() - edge, 104, direction < 0 ? a.flip : a.plain);
            }
        }
        if (h.atLeft() || h.atRight() && h.lit())
            a.icon(c, 14, (h.atLeft() ? 36 : 444) - left, 117 + wave(time, 24, 3));
        if (!h.lit()) {
            int dir = t.home < h.x ? -1 : 1;
            int eyes = t.home - left;
            if (eyes < 16 || eyes > c.width() - 16)
                a.icon(c, 15, dir < 0 ? 18 : c.width() - 18, 105, dir < 0 ? a.flip : a.plain);
        }
    }

    /** Two brass wings point inwards. They close around the sight before
     * the prop drops, and spring open into a little fountain on impact. */
    private void plate(SceneCanvas c, int left) {
        Volley v = t.volley;
        if (v.plate == 0 || v.hurt != 0) return;
        Volley.Shot shot = v.shots[t.device == Trick.NOTES ? 1 : 0];
        int x = v.plate - left;
        boolean lit = v.onPlate(shot.target) || t.spark > 0;
        int lift = lit ? 2 : 0;
        int h = 192 + lift;
        a.solid(c, x - 21, 191, 42, 7, inkPaint);
        a.solid(c, x - 20, 194, 40, 3, amberPaint);
        a.solid(c, x - 17, h - 2, 34, 4, goldPaint);
        a.solid(c, x - 15, h - 1, 30, 2, lit ? cyanPaint : amberPaint);
        // The stand has its own jaws, spring and sight. Give it the
        // same brass foot as the mechanisms the player will meet later.
        if (t.stand) return;
        for (int side = -1; side <= 1; side += 2) {
            int tooth = x + side * (lit ? 16 : 21 + wave(t.age, 23, 2));
            a.solid(c, tooth - 2, h - 11, 5, 12, inkPaint);
            a.solid(c, tooth - 1, h - 10, 3, 10, goldPaint);
            a.solid(c, tooth - 1 - side * 2, h - 10, 4, 3, lit ? cyanPaint : amberPaint);
        }
        if (t.spark == 0) {
            if (shot.active() && !shot.locked())
                a.icon(c, lit ? 19 : 14, x, 166 + wave(t.age, 23, 3), a.upsideDown);
            return;
        }
        int elapsed = 42 - t.spark;
        for (int i = 0; i < 7; i++) {
            int n = elapsed - i % 3 * 4;
            if (n < 0 || n >= 30) continue;
            int u = x + (i - 3) * n, y = 181 - n * (37 - n) / 4 - (i % 2) * 9;
            if (t.device == Trick.SUDS) a.bead(c, 0, u, y, 3 + i % 4);
            else if (t.device == Trick.VALVE) a.curl(c, n / 8, u, y, a.faint);
            else if (i == 3) {
                RoomProps.Kind kind = switch (t.device) {
                    case LID -> RoomProps.Kind.POT;
                    case BOOK -> RoomProps.Kind.BOOK;
                    case NOTES -> RoomProps.Kind.SCORE;
                    default -> RoomProps.Kind.BELL;
                };
                a.piece(c, kind, n & 15, u, y, a.plain, a.flip);
            } else a.icon(c, i % 2 == 0 ? 19 : 20, u, y);
        }
    }

    private void haunt(SceneCanvas c, int left) {
        int time = h.clock, x = t.x - left, y = t.y;
        if (t.phase == HIDDEN) {
            if (h.missTime > 0) return;
            if (h.listening()) {
                int echo = Chimes.WHISPER - h.whisper;
                int ghost = Tug.ease(h.x, t.home, echo, Chimes.WHISPER) - left;
                for (int k = 0; k < 6; k++) {
                    int dx = (echo + 6 * k) % 36;
                    a.icon(c, 20, ghost + (k % 2 == 0 ? dx : -dx), 102 - dx, a.moon);
                }
                a.icon(c, 11, ghost, 96 + wave(echo, 59, 3));
                return;
            }
            if (t.obstacle()) a.guest(c, pose(t), time / 14 % 2, x, 104 + wave(time, 31, 1), 64, a.plain);
            else {
                int blink = time % (t.guest == Tug.Guest.MIRROR ? 66 : 126);
                int eyes = blink < 6 || blink >= 12 && blink < 17 ? 31 : 11;
                if (h.glint > 0 && (h.place() == Room.GALLERY || h.place() == Room.BOILER)
                        && t.guest != Tug.Guest.MIRROR) {
                    // Leave the last ripple of the unanswered call around
                    // the real pair of eyes, even through their next blink.
                    int r = 11 + h.glint / 4 + wave(time, 21, 2);
                    a.icon(c, 19, x - r, y + wave(time, 33, 5));
                    a.icon(c, 19, x + r, y - wave(time, 33, 5));
                }
                if (t.guest == Tug.Guest.MIRROR) {
                    int fake = 480 - t.home - left;
                    if (h.reflected()) a.small(c, 12, fake, 89, a.moon);
                    else if (h.glint > 150) {
                        int r = 170 - h.glint;
                        a.icon(c, 20, fake - r, 90 - r);
                        a.icon(c, 20, fake + r, 90 + r);
                    }
                    y = h.place() == Room.BOILER ? 69 : 89;
                }
                a.icon(c, eyes, x + wave(time, 54, 4), y + wave(time, 27, 2));
                if (t.guest == Tug.Guest.DUET)
                    a.icon(c, time % 105 < 10 ? 31 : 11, x + 33, y - 25 + wave(time, 33, 2));
            }
            return;
        }
        if (t.phase == POP) return;
        if (t.guest == Tug.Guest.MIRROR) reflection(c, left);
        if (t.phase == STEAM) steam(c, left);
        if (t.guest == Tug.Guest.CLOCK && !t.key && (t.phase == CHORUS
                || t.chorus() && (t.phase == PULL || t.phase == SLIP)
                || t.hits == t.needed && (t.phase == HEAVE || t.phase == SIP))) helpers(c, left);
        wind.guest(c, left);
        wind.line(c, left);
        if (t.phase != PEEK && t.phase != SIP) line(c, left);
        int age = t.age;
        int frame = switch (t.phase) {
            case PEEK -> age < 16 ? 2 : age >= t.charge ? 3 : time / 10 % 2;
            case FLASH -> t.temper > 0 ? 5 : 4;
            case HEAVE -> 4;
            case SHUSH -> t.guest == Tug.Guest.FOLIO ? 6 : 2;
            case STEAM, CHORUS, DODGE -> t.temper > 0 ? 5 : 3;
            case SIP -> 6;
            case SLIP -> 7;
            case PULL -> t.temper > 0 ? 5
                    : t.canHeave() ? 4 : t.braced() ? 5 : time / 7 % 2;
            default -> time / 7 % 2;
        };
        int size = t.phase == SIP ? 64 - 56 * age / Tug.SIP : t.phase == PEEK ? Math.min(64, 26 + age * 2) : 64;
        if (t.guest.pulls == 4 && t.guest != Tug.Guest.DUET) size += size / 5;
        if (t.phase == PULL && t.tow.aboutToKick()) size += 9;
        int row = pose(t);
        boolean hit = (t.phase == FLASH || t.phase == HEAVE) && age < 4;
        // Swoosh turns to flee as the trailing scarf hooks the finial.
        boolean caught = t.stand && t.phase == SNAG && age >= 10;
        if (caught) {
            frame = age < Umbrella.TAUT ? 3 : 4;
            UmbrellaView.scarf(c, a, h, left);
        }
        SceneDraw style = (t.side > 0) != caught ? hit ? a.flash : a.plain : hit ? a.flashFlip : a.flip;
        if (t.guest == Tug.Guest.DUET) partner(c, left, frame, size, style);
        a.guest(c, row, frame, x, y, size, style);
        if (t.phase == FLASH && age < 15) a.icon(c, 13, x, y - 32);
        if (t.temper > 0 && !t.obstacle()) {
            int n = t.temper <= 2 ? 0 : t.temper < 9 || t.temper / 6 % 2 == 1 ? 2 : 1;
            int tx = x + t.side * (t.guest.browX * size / 64);
            int ty = y + t.guest.browY * size / 64;
            a.prop(c, 480, 640 + n * 32, 32, tx, ty, style);
        }
        if (t.phase == PEEK && age >= t.charge) {
            a.icon(c, 19, x - 25, y - 17 + wave(age, 18, 5));
            a.icon(c, 19, x + 26, y + 2 - wave(age, 18, 4));
        }
        if (!t.obstacle() && t.guest == Tug.Guest.PORTER && t.phase == SIP)
            a.icon(c, 8, t.startX - left, t.startY - 26 + age / 2);
    }

    static int pose(Tug t) {
        if (t.lid) return Art.LID;
        if (t.key) return Art.KEY;
        if (t.guest == Tug.Guest.DUET) {
            int wait = t.phase == HEAVE || t.phase == CROSS && t.age < Tug.TURN ? 1 : 0;
            if (((t.hits - wait) & 1) != 0) return Art.PARTNER;
        }
        return t.guest.ordinal();
    }

    private void partner(SceneCanvas c, int left, int frame, int size, SceneDraw style) {
        // The second dancer drifts in late. Once the two funnels engage,
        // the moving junction follows whichever partner is leading.
        int x = t.x - left, y = t.y;
        int d = t.phase == PEEK ? Tug.ease(76, 36, t.age - 14, 40) : 36;
        int px = x + t.side * d, py = y - 29 + wave(h.clock, 38, 5);
        if (t.phase == CROSS) {
            int rise = Math.max(0, (t.age - 20) * (54 - t.age) / 5);
            py += rise;
        }
        if (t.phase == SIP) {
            px = Tug.ease(px, x, t.age, Tug.SIP);
            py = Tug.ease(py, y, t.age, Tug.SIP);
        }
        // At a door the trailing dancer can run out of room. Rise above
        // the leader instead so both faces stay visible at 320 pixels.
        int edge = size * 2 / 5 + 1;
        int safe = Math.clamp(px, edge, c.width() - edge);
        py = Math.max(edge + 29, py - Math.min(26, Math.abs(safe - px)));
        px = safe;
        if (t.phase == PEEK && t.age < 18) {
            a.icon(c, 11, px, py);
            return;
        }
        if (t.phase != PEEK || t.age >= t.charge) {
            int joint = x - t.side * 18, top = y + 17;
            for (int i = 1; i < 9; i++) {
                int q = i * 2;
                a.bead(c, t.canHeave() ? 1 : 0, joint + (px - joint) * q / 18,
                        top + (py - top) * q / 18 - i * (9 - i), 3);
            }
        }
        int row = pose(t) == Art.PARTNER ? t.guest.ordinal() : Art.PARTNER;
        a.guest(c, row, frame, px, py, size * 4 / 5, style);
    }

    private void reflection(SceneCanvas c, int left) {
        if (t.phase == SIP || t.phase == HEAVE || t.phase == SHUSH) return;
        int ghost = 480 - t.x - left;
        if (Math.abs(ghost - t.x + left) < 46) return;
        int y = t.y + wave(h.clock, 60, 9);
        a.guest(c, t.guest.ordinal(), 0, ghost, y, 56, a.faint);
        a.icon(c, 20, ghost + 14, y + 21, a.moon);
    }

    private void steam(SceneCanvas c, int left) {
        int reach = (t.sonic - t.x) - t.side * 70;
        for (int i = 0; i < 6; i++) {
            int n = (t.age + 7 * i) % 42;
            if (n > t.age) continue;
            int x = t.x + reach * n / 42;
            int y = Tug.ease(t.y + 13, 143, n, 26) + wave(h.clock + i, 15, 3);
            a.panel(c, 1152, i % 4, x - left, y, 22 + n * 3 / 4, n < 30 ? a.moon : a.faint);
        }
    }

    private void helpers(SceneCanvas c, int left) {
        // Two groups leave a gap for Robotnik's reaction in the dial.
        int dial = Math.clamp(240 - left, 102, c.width() - 102);
        for (int i = 0; i < 8; i++) {
            int time = t.phase == CHORUS ? t.age - i * 9 : 30;
            if (time < 0) continue;
            int x = dial + (i % 2 == 0 ? -1 : 1) * (48 + (i / 2 % 2) * 35);
            int y = 49 + 30 * (i / 4) + wave(h.clock + i * 11, 33, 3);
            boolean cheering = t.phase == HEAVE || t.phase == SIP;
            if (t.phase == HEAVE) y += wave(t.age, Tug.HEAVE, 6);
            if (t.phase == SIP) y = Tug.ease(y, -20, t.age - i, Tug.SIP - 7);
            int guest = i == 5 ? Art.PARTNER : i > 5 ? i - 1 : i;
            a.guest(c, guest, time < 17 || cheering ? 7 : 5, x, Tug.ease(3, y, time, 16), 39,
                    x < dial ? a.flip : a.plain);
        }
    }

    private void line(SceneCanvas c, int left) {
        int x1 = h.x - left + h.face * Light.offset(h), dx = t.x - left - x1, dy = t.y - Light.height(h);
        int n = Math.max(5, (Math.abs(dx) + Math.abs(dy)) / 8);
        boolean pull = t.phase == PULL;
        int filled = t.phase == HEAVE || t.canHeave() ? n : pull ? t.tow.progress(n) : 0;
        boolean slipping = t.phase == SLIP || t.stun > 0;
        int sag = t.phase == PULL ? Math.clamp(14 - t.tow.extension(), 0, 20)
                : t.phase == CROSS ? -22 : t.phase == DODGE ? 24
                : t.phase == SNAG ? Tug.ease(24, 0, t.age, Umbrella.TAUT) : 11;
        // The chain runs into the horn as Sonic gains ground and out
        // through his hands when the guest gets the upper hand.
        boolean dragging = pull && t.tow.sliding();
        int turn = dragging ? 7 - h.clock * 3 % 8 : h.clock * 3 % 8;
        for (int i = 0; i < n; i++) {
            int r = 8 * i + 7 - turn, total = n * 8;
            int px = x1 + dx * r / total;
            int py = Light.height(h) + dy * r / total + 4 * sag * r * (total - r) / (total * total);
            int tone = slipping ? 2 : i < filled ? 1 : 0;
            int pulse = t.phase == HEAVE ? Math.abs(t.age - 3 - i * 9 / n) : 9;
            int travelling = dragging ? n - 1 - t.age % n : -1;
            a.bead(c, tone, px, py, pulse <= 2 ? 8 - pulse : i == travelling ? 6 : tone == 1 ? 5 : 4);
            if (pull && i == filled && filled > 0 && !slipping) a.icon(c, 20, px, py);
        }
        if (t.phase == HEAVE && t.age > 2 && t.age < 14) {
            int k = t.age - 2;
            a.icon(c, 22, x1 + dx * k / 11, Light.height(h) + dy * k / 11);
        }
    }

    static int pullingPose(Tug t, int time) {
        // Reverse the native push cycle. The hands stay on the horn while
        // the planted foot travels forward relative to Sonic's retreat.
        return t.dragged ? Art.SKID + time / 6 % 3 : Art.PUSH + 3 - t.tread / Tug.STRIDE;
    }

    private void hero(SceneCanvas c, int x) {
        int time = h.clock;
        int pose;
        if (h.arrival.beat == Arrival.Beat.WALK || h.arrival.beat == Arrival.Beat.TOSS)
            pose = arrival.sonicPose();
        else if (h.missTime > 0 || t.phase == DODGE && t.volley.stunned()) pose = Art.HURT;
        else if (t.phase == DODGE) {
            int stride = t.volley.feet / 7 % 4;
            pose = t.volley.speed == 0 ? Art.LOOK : Art.RUN + (t.volley.speed * h.face < 0 ? 3 - stride : stride);
        }
        else if (t.phase == STEAM && t.steady > 0) pose = Art.DUCK;
        else if (t.phase == SHUSH) pose = Art.IDLE;
        else if (t.phase == HEAVE && t.age > 4 && t.age < 15) pose = Art.SPIN + t.age % 5;
        else if (t.phase == POP || t.phase == PEEK) pose = Art.LOOK;
        else if (t.phase != HIDDEN) pose = pullingPose(t, time);
        else if (Math.abs(h.speed) > 42) pose = Art.RUN + h.foot / 80 % 4;
        else if (h.speed != 0) pose = Art.WALK + h.foot / 72 % 8;
        else pose = Art.IDLE + (time % 236 < 163 ? 0 : 1 + time / 8 % 4);
        int jump = h.missTime > 0 ? h.missTime * (36 - h.missTime) / 15 : 0;
        if (t.phase == DODGE && t.volley.stunned())
            jump = t.volley.hurt * (Volley.HURT - t.volley.hurt) / 5;
        if (t.dragged || t.phase == PULL && t.tow.speed() < -8 || t.phase == HEAVE || Math.abs(h.speed) > 48) {
            int frame = time / 3 % 4;
            int behind = t.phase == PULL && t.tow.speed() < -8 || t.phase == HEAVE ? h.face : -h.face;
            a.icon(c, 24 + frame, x + behind * (16 + frame * 3), 178 - frame, behind < 0 ? a.flip : a.plain);
            if (t.phase == PULL && t.tow.sliding()) {
                for (int i = 0; i < 3; i++) {
                    int k = (time + i * 5) % 13;
                    a.icon(c, 21, x - h.face * (8 + k * 3), 183 - k * (13 - k) / 8);
                }
            }
        }
        int centre = pose == Art.DUCK ? x - h.face * 5 : x;
        a.actor(c, pose, centre, (pose >= Art.SPIN && pose < Art.TAILS ? 171 : 166) - jump, h.face);
        if (!h.arrival.bare() && pose != Art.HURT && !h.lit()) {
            int wheel = t.canHeave() || t.phase == HEAVE ? 4 : time / (t.phase == HIDDEN ? 13 : 2) % 4;
            if (h.hose()) a.coupling(c, x + h.face * 15, Light.height(h), h.face);
            a.horn(c, x + h.face * (Light.offset(h) - 18), Light.height(h), h.face, wheel);
            if (h.gear() >= Journal.REEL)
                a.small(c, 6 + (t.canHeave() ? 1 : 0), x + h.face * (Light.offset(h) - 6),
                        Light.height(h) - 13, h.face > 0 ? a.plain : a.flip);
            if (h.gear() == Journal.WHEEL)
                a.small(c, 8 + time / (t.phase == PEEK ? 2 : 7) % 4, x + h.face * 16, Light.height(h) + 2, a.plain);
        }
    }

    private int hudStart(SceneCanvas c, boolean edge) {
        return Math.max((edge ? 0 : c.width() / 2 - 160) + 7, touch ? 39 : 7);
    }

    private void action(SceneCanvas c, int left, boolean edge) {
        int x = h.x - left, age = t.age;
        int jet = t.nozzle() - left;
        if (t.phase == FLASH && age < 16) a.object(c, 8 + age / 2, jet, 170);
        if (t.phase == POP) {
            if (age < 24) a.object(c, 8 + age / 3, jet, 170);
            if (age < 18 && !t.obstacle() && t.guest == Tug.Guest.PORTER)
                a.icon(c, 8, jet + t.side * (18 - age) * 2, 170 - (18 - age) * 4);
            if (age >= 13 && !t.obstacle()) {
                int id = t.guest.ordinal();
                boolean add = h.page == House.Page.ENCORE || !h.journal.sticker(id) || t.gold && (h.journal.foil & (1 << id)) == 0;
                int progress = Math.min(36, age - 13);
                int y = 108 - progress * (36 - progress) / 18;
                int cx = Math.clamp(x, 39, c.width() - 39);
                if (h.page == House.Page.RUN) {
                    // The stars above the door are the prize, even if
                    // this guest isn't in the current story's album.
                    int payout = h.after.games.choice + 1;
                    for (int i = 0; i < payout; i++) {
                        int start = cx + (i * 2 + 1 - payout) * 15;
                        int n = Math.clamp(age - 27 - i * 6, 0, 26);
                        int sx = Tug.ease(start, hudStart(c, edge) + 57, n, 26);
                        int sy = Tug.ease(y, 16, n, 26) - n * (26 - n) / 12;
                        if (n < 26) a.star(c, sx, sy, 1);
                    }
                    if (t.clean && h.after.games.rings < 3 && !h.after.games.finale())
                        a.actor(c, Art.RING, cx, y + 20, 1);
                } else if (add) {
                    a.object(c, 6, cx, y);
                    a.portrait(c, id, 7, cx, y, 54);
                    if (t.gold) a.badge(c, 1, cx + 20, y - 15, 64);
                } else a.icon(c, 29, cx, y);
                if (age % 25 < 15) a.icon(c, 19, cx + (add ? 21 : 10), y - 17);
            }
        }
        if (t.canHeave()) {
            // The glint expires with the gold pull. A teapot shortens
            // this cue and a tuning fork sustains it.
            if (t.goldAge < t.perfectTime()) {
                a.icon(c, 19, jet, 170);
                a.object(c, 8 + t.goldAge * 7 / t.perfectTime(), jet, 170);
            } else a.icon(c, 20, jet, 170);
        }
    }

    private void hud(SceneCanvas c, Lettering letters, boolean edge, int left) {
        int centre = c.width() / 2;
        int x = hudStart(c, edge);
        int right = c.width() - x;
        int rw = letters.width(h.place()) + 16;
        boolean pulling = t.phase != HIDDEN && t.phase != PEEK && t.phase != POP && t.phase != SIP;
        int gauge = touch && c.width() < 338 ? centre + 7 : centre;
        boolean name = !pulling || right - rw > gauge + 42;
        House.Tip tip = h.tip();
        if (tip == House.Tip.SEARCH || tip == House.Tip.UP) tip = House.Tip.NONE;
        // Room, actors with instruments and HUD, then the translated labels.
        band(c, x, 6, 86, 21, amberPaint);
        if (name) band(c, right - rw, 6, rw, 21, cyanPaint);
        int tipX = centre;
        if (tip != House.Tip.NONE) {
            int w = letters.width(tip) + (touch ? 16 : 20);
            if (touch) tipX = Math.clamp(centre, 74 + w / 2, c.width() - 46 - (w + 1) / 2);
            band(c, tipX - w / 2, 198, w, 23, tip == House.Tip.DODGE ? redPaint
                    : tip == House.Tip.TAP || tip == House.Tip.GOLD || tip == House.Tip.RING ? goldPaint : cyanPaint);
        }
        if (pulling) {
            int w = 80, from = gauge - w / 2;
            band(c, from, 7, w, 23, t.canHeave() ? goldPaint : cyanPaint);
            if (t.phase == SNAG) {
                a.solid(c, from + 5, 24, Math.min(70, 70 * t.age / Umbrella.TAUT), 3, goldPaint);
            } else if (t.phase == PULL) {
                int progress = t.tow.progress(70);
                a.solid(c, from + 5, 24, progress, 3, t.canHeave() ? goldPaint : cyanPaint);
                if (t.canHeave() && !t.lesson) {
                    a.solid(c, from + 5, 24, t.goldAge * 70 / t.window(), 3, redPaint);
                    int limit = from + 5 + t.perfectTime() * 70 / t.window();
                    a.solid(c, limit, 23, 1, 5, headPaint);
                }
            }
        }
        boolean run = h.page == House.Page.RUN;
        int rings = (run ? h.after.games.rings : h.journal.courage) - (t.phase == DODGE && t.volley.loose() ? 1 : 0);
        if (h.page == House.Page.ENCORE) a.icon(c, 19, x + 14, 16);
        else for (int i = 0; i < 3; i++) {
            if (i < rings) a.actor(c, Art.RING, x + 12 + 16 * i, 16, 1);
            else a.icon(c, 30, x + 12 + 16 * i, 16);
        }
        if (run) a.star(c, x + 57, 16, 1);
        else if (h.page != House.Page.ENCORE) a.icon(c, 29, x + 60, 16);
        if (t.fitting != Fitting.BARE && (t.fitting != Fitting.HAT || t.guarded))
            a.treasure(c, t.fitting.source().ordinal(), x + 12, 39, 27);
        int earned = run ? h.after.games.hours() : h.journal.bolts();
        if (run && t.phase == POP && t.age >= 53)
            earned += t.age < 59 ? 1 : 1 + h.after.games.choice;
        if (t.lesson && t.phase == POP && t.age >= Tug.FIRST_BOLT - 34) {
            // Separate the brass nut from Pip's sticker and show where
            // it went. The checkpoint owns the award when the catch ends.
            int dt = t.age - Tug.FIRST_BOLT;
            if (dt < 0) {
                int u = Tug.ease(h.x - left - 24, x + 60, 34 + dt, 34);
                int v = Tug.ease(112, 16, 34 + dt, 34) + dt * (34 + dt) / 12;
                a.icon(c, 29, u, v);
                a.icon(c, 19, u - 8, v + 6);
            } else {
                earned++;
                if (dt < 17) a.icon(c, 20, x + 60, 16);
            }
        }
        if (pulling) {
            for (int i = 0; i < t.needed; i++) {
                int px = gauge - (t.needed - 1) * 8 + i * 16;
                a.bead(c, i < t.hits ? 1 : 0, px, 16, i < t.hits ? 7 : 5);
            }
        }
        if (h.listening()) {
            int d = letters.width(Arrival.Speech.WHISPER);
            band(c, centre - d / 2 - 12, 42, d + 24, 24, redPaint);
            letters.speak(c, Arrival.Speech.WHISPER, centre, 54, letters.normal);
        }
        prompt.caption(c, letters);
        if (h.page == House.Page.ENCORE) letters.practice(c, x + 50, 16);
        else letters.number(c, earned, x + 75, 16);
        if (name) letters.room(c, h.place(), right - rw / 2, 16);
        if (tip != House.Tip.NONE) letters.tip(c, tip, tipX, 209);
        boolean pending = run ? h.after.slot.pending() : h.slot.pending();
        if (pending || h.saveTime > 0) letters.save(c, pending, x + 43, 36);
    }

    private void band(SceneCanvas c, int x, int y, int w, int height, SceneDraw accent) {
        a.solid(c, x + 2, y, w - 4, height, inkPaint);
        a.solid(c, x, y + 2, w, height - 4, inkPaint);
        a.solid(c, x + 3, y + 1, w - 6, 1, accent);
        a.solid(c, x + 3, y + height - 2, w - 6, 1, headPaint);
    }

    static int wave(int time, int period, int r) {
        return Math.abs(Math.floorMod(time, period) * 4 * r / period - 2 * r) - r;
    }
}
