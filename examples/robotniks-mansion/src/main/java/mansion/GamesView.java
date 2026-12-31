package mansion;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.ui.SceneMenuChrome;

import static com.openggf.mods.ui.MenuTheme.*;
import static mansion.HideAndSeek.Beat.*;
import static mansion.RoomView.wave;

/** The cabinet and its two games. The shelf uses the same three sheets
 * as a catch, including all captions. Only menus rasterise longer text. */
final class GamesView {
    private final Pages p;
    private final Art a;
    private final House h;
    private final Games g;
    private final String[] labels = {"seek.title", "long.title", "feat.title"};
    private final String[] names = new String[Journal.GUESTS];
    private final String[] places = new String[10];
    private final SceneDraw ink, brass, border, wood, gleam;
    private Lettering l;
    private MenuLayout layout;

    GamesView(Pages pages, Art art, House house) {
        p = pages;
        a = art;
        h = house;
        g = h.after.games;
        for (Tug.Guest guest : Tug.Guest.values())
            names[guest.ordinal()] = "sticker." + guest.name().toLowerCase(java.util.Locale.ROOT);
        for (Room r : h.rooms) places[r.ordinal()] = "place." + r.id;
        ink = a.plain.withTint(INK);
        brass = a.plain.withTint(GOLD);
        border = a.plain.withTint(HEAD);
        wood = a.plain.withTint(0xff6d2424);
        gleam = a.plain.withTint(CYAN);
    }

    void draw(SceneCanvas c, Lettering text, MenuLayout menu) {
        l = text;
        layout = menu;
        int m = menu.middle;
        if (h.page == House.Page.SEEK) {
            shelf(c, m);
            return;
        }
        a.plate(c, a.manor);
        switch (h.page) {
            case EXTRAS -> extras(c, m);
            case DOORS -> doors(c, m);
            case LONG_INTRO -> introduction(c, m);
            case SCORE -> score(c, m);
            case CABINET -> cabinet(c, m);
            case BREAK -> {
                p.panel(c, m - 106, 47, 212, 132);
                p.header(c, "ui.pause", m, 69, 174);
                if (h.after.inRun() && h.after.droppingRing()) {
                    int w = layout.compact ? 156 : 182;
                    l.words("long.drop", w).paragraph(c, m - w / 2, 83, w, 41, l.gold);
                } else a.boy(c, m, 102, 36, h.tick, h.after.unlocked() ? a.plain : a.shadow);
                p.choice(c, "ui.return", 0, layout.confirm);
                p.choice(c, h.after.inRun() ? "ui.extras" : "seek.title", 1, layout.confirm);
            }
            default -> throw new IllegalStateException("Unexpected game page");
        }
        if (h.after.slot.pending()) l.save(c, true, m, 11);
        else if (h.page == House.Page.EXTRAS && h.after.recovered())
            p.centre(c, "save.recover", m, 192, 110, l.green);
        p.footer(c, "ui.choose");
    }

    private void extras(SceneCanvas c, int m) {
        int half = layout.compact ? layout.arrow + 16 : 136;
        p.panel(c, m - half, 13, 2 * half, 170);
        p.header(c, "ui.extras", m, 30, half * 2 - 26);
        for (int i = 0; i < labels.length; i++) {
            p.choice(c, labels[i], i, layout.games);
            if (i == 1 && !h.after.unlocked() || i == 2 && !h.journal.sticker(0))
                a.icon(c, 30, m + layout.games.width() / 2 - 5, layout.games.y(i));
            else if (i == 0 && Integer.bitCount(g.stars) == 30 || i == 1 && g.best == 13
                    || i == 2 && h.journal.ribbons() == 24)
                a.star(c, m + layout.games.width() / 2 - 7, layout.games.y(i), 1);
        }
        if (!layout.compact) {
            a.boy(c, m - 106, 78 + wave(h.tick, 66, 2), 46, h.tick, h.after.unlocked() ? a.plain : a.shadow);
            a.star(c, m + 105, 78 + wave(h.tick + 30, 66, 3), 2);
        }
        c.fill(m - half + 9, 117, half * 2 - 18, 1, HEAD);
        String info = switch (h.cursor) {
            case 0 -> "seek.hint";
            case 1 -> !h.after.unlocked() ? "long.lock" : g.active() ? "long.ready" : "long.hint";
            default -> h.journal.sticker(0) ? "ui.stamps" : "ui.guests";
        };
        int w = layout.compact ? Math.min(188, c.width() - 190) : 218;
        l.words(info, w).paragraph(c, m - w / 2, 121, w, 56, l.normal);
    }

    private void introduction(SceneCanvas c, int m) {
        p.panel(c, m - 139, 8, 278, 157);
        p.header(c, "long.title", m, 23, 213);
        int w = layout.compact ? 180 : 232;
        l.words("long.intro", w).paragraph(c, m - w / 2, 42, w, 68, l.normal);
        records(c, m, 128);
        p.button(c, m, "long.begin", true);
    }

    private void records(SceneCanvas c, int m, int top) {
        int w = layout.compact ? 90 : 140;
        p.centre(c, "long.best", m - 13, top, w, l.blue);
        p.centre(c, "long.wins", m - 13, top + 19, w, l.blue);
        l.number(c, g.best, m + w / 2, top);
        l.number(c, g.wins, m + w / 2, top + 19);
    }

    private void doors(SceneCanvas c, int m) {
        int r = layout.compact ? 103 : 132;
        p.panel(c, m - r, 3, 2 * r, 28);
        for (int i = 0; i < 3; i++) {
            int x = m - r + 16 + i * 16;
            if (i < g.rings) a.actor(c, Art.RING, x, 17, 1);
            else a.icon(c, 30, x, 17);
        }
        for (int i = 0; i < 7; i++)
            a.bead(c, i < g.depth ? 1 : 0, m - 27 + 11 * i, 17, i == g.depth ? 5 : 3);
        a.star(c, m + r - 37, 17, 1);
        l.number(c, g.hours(), m + r - 16, 17);
        for (int i = 0; i < (g.finale() ? 1 : 2); i++) {
            int x = g.finale() ? m : layout.doorX(i);
            boolean focus = h.cursor == i;
            int shade = i == 0 ? 0xff24496d : 0xff922449;
            int light = i == 0 ? CYAN : RED;
            c.fill(x - 41, 42, 82, 72, INK);
            c.fill(x - 36, 38, 72, 75, INK);
            c.fill(x - 30, 34, 60, 79, INK);
            c.fill(x - 38, 44, 76, 67, shade);
            c.fill(x - 34, 40, 68, 5, shade);
            c.fill(x - 29, 36, 58, 5, shade);
            c.fill(x - 33, 46, 66, 64, INK);
            c.fill(x - 30, 47, 60, 62, focus ? HEAD : 0xff000024);
            for (int d = -1; d <= 1; d += 2) {
                c.fill(x + d * 36 - 1, 46, 2, 64, focus ? GOLD : light);
                c.fill(x + d * 34 - 4, 106, 8, 5, AMBER);
            }
            a.portrait(c, g.guest(i).ordinal(), focus ? h.tick / 15 % 2 : 2,
                    x, 71 + (focus ? wave(h.tick, 42, 2) : 0), 58);
            c.fill(x - 30, 93, 60, 16, INK);
            for (int j = 0; j <= i; j++) a.star(c, x + (2 * j - i) * 10, 101, 1);
            if (focus) {
                c.fill(x - 41, 112, 82, 2, GOLD);
                a.icon(c, 14, x, 40 + wave(h.tick, 24, 1), a.upsideDown);
            }
        }
        p.panel(c, m - r, 117, r * 2, 48);
        int w = layout.compact ? Math.min(177, c.width() - 182) : 236;
        p.centre(c, names[g.guest(h.cursor).ordinal()], m, 131, w, l.gold);
        p.centre(c, g.finale() ? "long.finale" : g.rule(h.cursor).label, m, 150, w,
                h.cursor == 0 ? l.normal : l.red);
        p.button(c, m, "cue.open", true);
    }

    private void score(SceneCanvas c, int m) {
        p.panel(c, m - 134, 4, 268, 160);
        p.header(c, g.won ? g.score == 13 ? "long.full" : "long.win" : "long.out", m, 19, 210);
        for (int i = 0; i < 13; i++) {
            int x = m + (i - 6) * (layout.compact ? 14 : 17);
            if (i < g.score && h.age > i * 3)
                a.star(c, x, 92 + wave(h.tick + i * 3, 29, 2), 1);
            else a.bead(c, 0, x, 92, 4);
        }
        if (g.won) a.boy(c, m, 57, 44, h.tick, a.plain);
        else a.portrait(c, Tug.Guest.CLOCK.ordinal(), 7, m, 57, 51);
        if (g.won && g.score > g.previous) {
            a.icon(c, 19, m - 29, 53 + wave(h.tick, 28, 8));
            a.icon(c, 20, m + 29, 50 - wave(h.tick, 28, 8));
        }
        p.centre(c, "long.hours", m - 13, 111, 90, l.gold);
        l.number(c, g.score, m + (layout.compact ? 45 : 70), 111);
        records(c, m, 130);
        p.button(c, m, "long.try", true);
    }

    private void cabinet(SceneCanvas c, int m) {
        int w = layout.cabinetW(), dy = layout.cabinetH();
        p.panel(c, m - 5 * w / 2 - 9, 3, 5 * w + 18, 161);
        p.centre(c, "seek.title", m - 20, 17, w * 5 - 57, l.gold);
        a.star(c, m + w * 5 / 2 - 36, 17, 1);
        l.number(c, Integer.bitCount(g.stars), m + w * 5 / 2 - 15, 17);
        for (int i = 0; i < h.rooms.length; i++) {
            int x = layout.cabinetX(i), y = layout.cabinetY(i);
            Room room = h.rooms[i];
            int u = (i < 4 ? i : i + 1) * 72;
            c.drawRegion(a.album, u, g.visited(room) ? 208 : 144, 72, 64,
                    x - w / 2 + 2, y + 1, w - 4, dy - 3, a.plain);
            c.fill(x - 16, y + dy - 14, 32, 11, INK);
            for (int j = 0; j < 3; j++) a.bead(c, (g.stars(room) & 1 << j) != 0 ? 1 : 0,
                    x + (j - 1) * 10, y + dy - 9, 4);
            if (h.cursor == i) {
                SceneMenuChrome.outline(c, x - w / 2, y, w, dy - 1, GOLD);
                a.icon(c, 15, x - w / 2 + 6 + wave(h.tick, 29, 2), y + 13);
            }
        }
        p.centre(c, places[h.cursor], m, layout.compact ? 126 : 145, layout.compact ? 133 : 230, l.gold);
        if (layout.compact) {
            for (int i = 0; i < 3; i++) {
                int x = m + (i - 1) * 23;
                if ((g.stars(h.rooms[h.cursor]) & 1 << i) != 0) a.star(c, x, 148, 1);
                else a.bead(c, 0, x, 148, 4);
            }
        }
        p.button(c, m, "cue.open", true);
    }

    private void shelf(SceneCanvas c, int m) {
        HideAndSeek s = h.after.seek;
        int age = s.ticks;
        boolean dark = s.beat == DARK;
        boolean choosing = s.beat == FIND || s.beat == AGAIN;
        boolean found = s.beat == FOUND;
        boolean last = found && s.round == 2;
        int span = layout.stepWidth(s), width = s.places() * span;
        c.drawRegion(a.rooms[s.room.ordinal()], (800 - c.width()) / 2, dark ? 0 : 224, c.width(), 224,
                0, 0, c.width(), 224, dark ? a.cold : a.dim);
        int left = m - width / 2;
        a.solid(c, left - 5, 49, width + 10, 62, ink);
        a.solid(c, left - 2, 51, width + 4, 57, wood);
        a.solid(c, left - 7, 105, width + 14, 3, brass);
        for (int i = 0; i < s.places(); i++) {
            int x = layout.itemX(s, i);
            boolean active = (choosing || found) && i == s.selected;
            boolean lit = active && s.beat != AGAIN;
            a.solid(c, x - span / 2 + 1, 54, span - 2, 50, lit ? gleam : border);
            a.solid(c, x - span / 2 + 3, 56, span - 6, 46, ink);
            if (dark) {
                if (age > 11 && age < 36 && i == age / 8 % s.places()) a.icon(c, 11, x, 82);
            } else {
                a.shelfPiece(c, s.item(i), span, x, 82 + (lit ? wave(age, 34, 2) : 0),
                        s.missed(i) ? a.shadow : a.plain);
                if (s.missed(i)) a.icon(c, 30, x, 81, a.faint);
                if (active) a.icon(c, 14, x, 60 + wave(age, 26, 2), a.upsideDown);
            }
        }
        int px = m + s.foot * (layout.compact ? 9 : 15) / 8;
        boolean walking = s.foot != s.position(s.selected) * 8;
        a.icon(c, 10, px, 184);
        a.actor(c, walking ? Art.RUN + s.stride / 5 % 4 : Art.LOOK, px, 164, 1, s.facing > 0 ? a.plain : a.flip);
        if (s.beat == LOOK || found || s.beat == AGAIN) {
            int child = m + (px <= m ? 1 : -1) * (layout.compact ? 32 : 65);
            a.boy(c, child, 159 + wave(h.tick, 61, 2), 38, h.tick,
                    !h.after.unlocked() ? a.shadow : found ? a.plain : a.moon);
            if (found) {
                a.shelfPiece(c, s.original(), span, child, 125, a.plain);
                if (s.wrong == 0) a.star(c, m, 125 + wave(h.tick, 29, 2), 1);
            }
        }
        a.solid(c, m - 104, 6, 208, 38, ink);
        a.solid(c, m - 100, 7, 200, 1, brass);
        for (int i = 0; i < 3; i++) {
            boolean scored = (g.stars(s.room) & (1 << i)) != 0;
            a.bead(c, scored ? 1 : 0, m + (i - 1) * 17, 34, i == s.round ? 6 : 4);
        }
        Prompt.Cue cue = dark || s.beat == AGAIN ? null : found ? Prompt.Cue.NEXT
                : choosing ? Prompt.Cue.PICK : Prompt.Cue.READY;
        if (cue != null) {
            a.solid(c, m - 55, 192, 110, 27, ink);
            a.solid(c, m - 52, 193, 104, 1, brass);
            l.cue(c, cue, m, 206);
        }
        if (!dark) {
            House.Tip tip = s.beat == LOOK ? House.Tip.STUDY : s.beat == AGAIN ? House.Tip.OOPS
                    : last ? House.Tip.DONE : found ? House.Tip.SPOTTED : House.Tip.FIND;
            l.tip(c, tip, m, 18);
        }
        if (h.after.slot.pending()) l.save(c, true, m + 71, 34);
    }
}
