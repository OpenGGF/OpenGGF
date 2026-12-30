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
    private final Art a;
    private final House h;
    private final Tug t;

    RoomView(Art art, House house) {
        a = art;
        h = house;
        t = house.tug;
    }

    void draw(SceneCanvas c, Lettering letters, boolean edge, boolean hud) {
        int width = c.width();
        int left = width >= 480 ? (480 - width) / 2 : Math.clamp(h.x - width / 2, 0, 480 - width);
        int jolt = t.phase == HEAVE && t.age < 5 ? 2 - t.age : 0;
        left = Math.clamp(left + jolt, -160, 640 - width);
        light(c, left);
        int x = h.x - left;
        details(c, left);
        a.icon(c, 10, x, 185);
        if (!h.lit()) haunt(c, left);
        hero(c, x);
        if (t.phase != HIDDEN) action(c, left);
        if (hud) hud(c, letters, edge);
    }

    private void light(SceneCanvas c, int left) {
        int width = c.width();
        SceneImage room = a.rooms[h.journal.room.ordinal()];
        int source = 160 + left;
        boolean lighting = h.glow > 0 && h.page == House.Page.ROOM;
        c.drawRegion(room, source, h.lit() && !lighting ? 224 : 0, width, 224,
                0, 0, width, 224, a.plain);
        if (lighting) {
            int r = (54 - h.glow) * 10 + 32;
            int from = Math.max(0, h.x - left - r), to = Math.min(width, h.x - left + r);
            c.drawRegion(room, source + from, 224, to - from, 224, from, 0, to - from, 224, a.plain);
        }
        if (h.lit() || t.phase == PEEK || h.missTime > 0) return;
        int length = h.journal.hose ? 165 : 114;
        boolean burst = t.phase == FLASH && t.age < 16;
        int start = h.x + h.face * (nozzleOffset() - 1);
        int centre = nozzleY();
        for (int i = 0; i < length; i += 7) {
            int x0 = h.face > 0 ? start + i : start - i - 7;
            int x1 = Math.min(left + width, x0 + 7);
            x0 = Math.max(left, x0);
            if (x0 >= x1) continue;
            int radius = 9 + i * (burst ? 6 : 3) / 8;
            if (i > length - 21) radius -= (i - length + 21) * 6 / 5;
            int top = Math.max(0, centre - i / 3 - radius);
            int bottom = Math.min(199, centre - i / 3 + radius);
            c.drawRegion(room, 160 + x0, 224 + top, x1 - x0, bottom - top,
                    x0 - left, top, x1 - x0, bottom - top, a.plain);
        }
    }

    private void details(SceneCanvas c, int left) {
        int time = h.clock;
        if (!h.lit() && h.missTime == 0 && t.phase != PEEK && t.phase != FLASH)
            a.beam(c, h.x - left + h.face * (nozzleOffset() - 1), nozzleY(), h.face, h.journal.hose);
        Room room = h.journal.room;
        int sx = room.secretX - left;
        if (!h.journal.found(room) && h.lit()) {
            int q = time % 83;
            if (q < 28 || h.atSecret()) {
                a.icon(c, q < 13 ? 19 : 20, sx, room.secretY);
                a.icon(c, 21, sx + 10, room.secretY - 5 + q % 12);
            }
        }
        if (h.shine > 0) {
            int elapsed = 88 - h.shine;
            int y = 111 - Math.min(28, elapsed) + wave(elapsed, 18, 3);
            a.object(c, 6, sx, y);
            a.object(c, h.found, sx, y);
            if (elapsed < 24) a.object(c, 8 + elapsed / 3, sx, y);
        }
        if (h.glow > 0) {
            for (int i = 0; i < 10; i++) {
                int x = h.x - left + (i % 2 == 0 ? 1 : -1) * ((54 - h.glow) * 6 + i * 4);
                a.icon(c, 19 + i % 2, x, 43 + (i * 41 + h.glow) % 120);
            }
        }
        if (t.phase != HIDDEN || h.missTime > 0) return;
        if (h.atLeft() || h.atRight() && h.lit())
            a.icon(c, 14, (h.atLeft() ? 36 : 444) - left, 117 + wave(time, 24, 3));
        if (!h.lit()) {
            for (int i = 0; i < 4; i++) {
                int r = (time / 2 + i * 27) % 99;
                a.icon(c, 21, h.x - left + h.face * (nozzleOffset() + r), nozzleY() - 2 - r / 3 + wave(time + 9 * i, 41, 3 + r / 6));
            }
            int dir = t.home < h.x ? -1 : 1;
            int eyes = t.home - left;
            if (eyes < 16 || eyes > c.width() - 16)
                a.icon(c, 15, dir < 0 ? 18 : c.width() - 18, 105, dir < 0 ? a.flip : a.plain);
        }
    }

    private void haunt(SceneCanvas c, int left) {
        int time = h.clock, x = t.x - left, y = t.y;
        if (t.phase == HIDDEN) {
            if (h.missTime > 0) return;
            if (t.lid) a.guest(c, 3, time / 14 % 2, x, 104 + wave(time, 31, 1), 64, a.plain);
            else {
                int blink = time % 126;
                a.icon(c, blink < 6 || blink >= 12 && blink < 17 ? 31 : 11,
                        x + wave(time, 54, 4), y + wave(time, 27, 2));
            }
            return;
        }
        if (t.phase == POP) return;
        if (t.phase != PEEK && t.phase != SIP) line(c, left);
        int age = t.age;
        int frame = switch (t.phase) {
            case PEEK -> age < 16 ? 2 : age > Tug.CLOSE ? 3 : time / 10 % 2;
            case FLASH, HEAVE -> 4;
            case SIP -> 6;
            case SLIP -> 7;
            default -> t.taut() ? 5 : time / 7 % 2;
        };
        int size = t.phase == SIP ? 64 - 56 * age / Tug.SIP : t.phase == PEEK ? Math.min(64, 26 + age * 2) : 64;
        if (t.guest == Tug.Guest.SERVICE) size += size / 5;
        int row = t.lid ? 3 : t.guest.ordinal();
        boolean hit = (t.phase == FLASH || t.phase == HEAVE) && age < 4;
        SceneDraw style = t.side > 0 ? hit ? a.flash : a.plain : hit ? a.flashFlip : a.flip;
        a.guest(c, row, frame, x, y, size, style);
        if (t.phase == FLASH && age < 15) a.icon(c, 13, x, y - 32);
        if (t.phase == PEEK && age >= Tug.CLOSE) {
            a.icon(c, 19, x - 25, y - 17 + wave(age, 18, 5));
            a.icon(c, 19, x + 26, y + 2 - wave(age, 18, 4));
        }
        if (!t.lid && t.guest == Tug.Guest.PORTER && t.phase == SIP)
            a.icon(c, 8, t.startX - left, t.startY - 26 + age / 2);
    }

    private void line(SceneCanvas c, int left) {
        int x1 = h.x - left + h.face * nozzleOffset(), dx = t.x - left - x1, dy = t.y - nozzleY();
        int n = Math.max(5, (Math.abs(dx) + Math.abs(dy)) / 7);
        int tone = t.canHeave() || t.phase == HEAVE ? 1 : t.phase == SLIP || t.stun > 0 ? 2 : 0;
        int sag = t.taut() ? 0 : t.phase == CROSS ? -22 : 11;
        int turn = h.clock * 3 % 8;
        for (int i = 0; i < n; i++) {
            int r = 8 * i + 7 - turn, total = n * 8;
            int px = x1 + dx * r / total;
            int py = nozzleY() + dy * r / total + 4 * sag * r * (total - r) / (total * total);
            int pulse = t.phase == HEAVE ? Math.abs(t.age - 3 - i * 9 / n) : 9;
            a.bead(c, tone, px, py, pulse <= 2 ? 8 - pulse : tone == 1 ? 5 : 4);
        }
        if (t.phase == HEAVE && t.age > 2 && t.age < 14) {
            int k = t.age - 2;
            a.icon(c, 22, x1 + dx * k / 11, nozzleY() + dy * k / 11);
        }
    }

    // The braced pose leans forward, with the leading hand below the nose.
    private int nozzleOffset() {
        return (t.phase == HIDDEN || t.phase == PEEK ? 30 : 34) + (h.journal.hose ? 10 : 0);
    }

    private int nozzleY() {
        return t.phase == HIDDEN || t.phase == PEEK ? 166 : 170;
    }

    private void hero(SceneCanvas c, int x) {
        int time = h.clock;
        int pose;
        boolean skid = t.phase == SLIP || t.phase == PULL && t.grip < 5;
        if (h.missTime > 0) pose = Art.HURT;
        else if (skid) pose = Art.SKID + time / 6 % 3;
        else if (t.phase == HEAVE && t.age > 4 && t.age < 15) pose = Art.SPIN + t.age % 5;
        else if (t.phase == POP || t.phase == PEEK) pose = Art.LOOK;
        else if (t.phase != HIDDEN) pose = Art.PUSH + time / 4 % 4;
        else if (Math.abs(h.speed) > 42) pose = Art.RUN + h.foot / 80 % 4;
        else if (h.speed != 0) pose = Art.WALK + h.foot / 72 % 8;
        else pose = Art.IDLE + (time % 236 < 163 ? 0 : 1 + time / 8 % 4);
        int jump = h.missTime > 0 ? h.missTime * (36 - h.missTime) / 15 : 0;
        if (skid || t.phase == PULL || t.phase == HEAVE || Math.abs(h.speed) > 48) {
            int frame = time / 3 % 4;
            a.icon(c, 24 + frame, x - h.face * (17 + frame * 3), 178 - frame, h.face > 0 ? a.flip : a.plain);
        }
        a.actor(c, pose, x, (pose >= Art.SPIN ? 171 : 166) - jump, h.face);
        if (h.missTime == 0 && !h.lit()) {
            int wheel = t.canHeave() || t.phase == HEAVE ? 4 : time / (t.phase == HIDDEN ? 13 : 2) % 4;
            if (h.journal.hose) a.coupling(c, x + h.face * 15, nozzleY(), h.face);
            a.horn(c, x + h.face * (nozzleOffset() - 18), nozzleY(), h.face, wheel);
        }
    }

    private void action(SceneCanvas c, int left) {
        int x = h.x - left, age = t.age;
        int jet = t.nozzle() - left;
        if (t.phase == FLASH && age < 16) a.object(c, 8 + age / 2, jet, 170);
        if (t.phase == POP) {
            if (age < 24) a.object(c, 8 + age / 3, jet, 170);
            if (age < 18 && !t.lid && t.guest == Tug.Guest.PORTER)
                a.icon(c, 8, jet + t.side * (18 - age) * 2, 170 - (18 - age) * 4);
            if (age >= 13) {
                int y = 108 - (age - 13) * (48 - age) / 18;
                a.icon(c, 29, x, y);
                a.icon(c, 19, x + 10, y - 9);
            }
        }
        if (t.phase == PULL || t.phase == FLASH || t.phase == CROSS) {
            int dir = -t.side;
            if (t.phase == CROSS && age < Tug.CROSS / 2) dir = -dir;
            int arrow = Math.clamp(x + dir * (39 + wave(h.clock, 18, 4)), 14, c.width() - 14);
            a.icon(c, 12, arrow, 134, dir < 0 ? a.flip : a.plain);
            if (t.canHeave()) a.icon(c, 19, jet, 170);
        }
    }

    private void hud(SceneCanvas c, Lettering letters, boolean edge) {
        int centre = c.width() / 2;
        int x = (edge ? 0 : centre - 160) + 7, right = c.width() - x;
        int rw = letters.width(h.journal.room) + 16;
        House.Tip tip = h.tip();
        // All flat plates in one run, followed by the icons and finally the lettering.
        band(c, x, 6, 86, 21, AMBER);
        band(c, right - rw, 6, rw, 21, CYAN);
        if (tip != House.Tip.NONE) {
            int w = letters.width(tip) + 20;
            band(c, centre - w / 2, 198, w, 23, tip == House.Tip.TAP || tip == House.Tip.GOLD ? GOLD : CYAN);
        }
        boolean pulling = t.phase != HIDDEN && t.phase != POP && t.phase != SIP;
        if (pulling) {
            int w = 80, from = centre - w / 2;
            band(c, from, 7, w, 23, t.canHeave() ? GOLD : CYAN);
            if (t.phase == PULL) {
                int progress = Math.min(70, 70 * t.age / t.ready());
                c.fill(from + 5, 24, progress, 3, t.canHeave() ? GOLD : CYAN);
                if (t.taut() && !t.lesson)
                    c.fill(from + 5, 24, (t.age - t.ready()) * 70 / (Tug.YANK - Tug.READY + (t.close ? 9 : 0)), 3, RED);
            }
        }
        for (int i = 0; i < 3; i++) {
            if (i < h.journal.courage) a.actor(c, Art.RING, x + 12 + 16 * i, 16, 1);
            else a.icon(c, 30, x + 12 + 16 * i, 16);
        }
        a.icon(c, 29, x + 60, 16);
        if (pulling) {
            for (int i = 0; i < t.needed; i++) {
                int px = centre - (t.needed - 1) * 8 + i * 16;
                a.bead(c, i < t.hits ? 1 : 0, px, 16, i < t.hits ? 7 : 5);
            }
        }
        letters.number(c, h.journal.bolts(), x + 75, 16);
        letters.room(c, h.journal.room, right - rw / 2, 16);
        if (tip != House.Tip.NONE) letters.tip(c, tip, centre, 209);
        if (h.slot.pending() || h.saveTime > 0) letters.save(c, h.slot.pending(), x + 43, 36);
    }

    private void band(SceneCanvas c, int x, int y, int w, int height, int accent) {
        c.fill(x + 2, y, w - 4, height, INK);
        c.fill(x, y + 2, w, height - 4, INK);
        c.fill(x + 3, y + 1, w - 6, 1, accent);
        c.fill(x + 3, y + height - 2, w - 6, 1, HEAD);
    }

    static int wave(int time, int period, int r) {
        return Math.abs(Math.floorMod(time, period) * 4 * r / period - 2 * r) - r;
    }
}
