package mansion;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.ui.SceneMenuChrome;
import java.util.List;
import java.util.Locale;

import static com.openggf.mods.ui.MenuTheme.*;
import static mansion.RoomView.wave;

/** The brass fittings belong to the house. Focus, labels, caps and text layout come from the host. */
final class Pages {
    private final Art a;
    private final House h;
    private final RoomView room;
    private final String[] story = new String[House.Line.values().length];
    private final String[] places, sticker, clue, note;
    private final String[] pause = {"ui.return", "ui.map", "ui.book", "ui.lab", "ui.how", "ui.title"};
    private final String[] title = {"ui.continue", "ui.new", "ui.how", "ui.exit"};
    private final String[] lab = {"ui.map", "ui.fit", "ui.book", "ui.title"};
    private final String[] help = {"help.hide", "help.pull", "help.seek"};
    private final String[] lessons = {"help.hide_body", "help.pull_body", "help.seek_body"};
    private final String[] results = {"ui.lab", "ui.book", "ui.title"};
    private Lettering l;

    Pages(Art art, House house, RoomView view) {
        a = art;
        h = house;
        room = view;
        for (House.Line line : House.Line.values()) story[line.ordinal()] = "story." + line.name().toLowerCase(Locale.ROOT);
        places = new String[h.rooms.length];
        for (Room r : h.rooms) places[r.ordinal()] = "place." + r.id;
        sticker = stickerIds("sticker.");
        clue = stickerIds("clue.");
        note = stickerIds("note.");
    }

    private String[] stickerIds(String prefix) {
        String[] names = new String[Journal.STICKERS];
        for (Tug.Guest ghost : Tug.Guest.values()) names[ghost.ordinal()] = prefix + ghost.name().toLowerCase(Locale.ROOT);
        for (Room r : h.rooms) names[Journal.GUESTS + r.ordinal()] = prefix + r.id;
        return names;
    }

    void draw(SceneCanvas c, Lettering letters, boolean edge) {
        l = letters;
        int m = c.width() / 2;
        switch (h.page) {
            case TITLE, LEAVE -> title(c, m);
            case REPLACE, SAVE_ERROR -> confirm(c, m);
            case STORY -> story(c, m, edge);
            case PAUSE -> {
                room.draw(c, l, edge, false);
                panel(c, m - 81, 19, 162, 173);
                header(c, "ui.pause", m, 36, 142);
                for (int i = 0; i < pause.length; i++) choice(c, pause[i], i, m, 60 + i * 22, 135);
                footer(c, "ui.choose");
            }
            case MAP -> map(c, m);
            case LAB -> kitchen(c, m, true);
            case BOOK -> book(c, m);
            case RESULTS -> results(c, m);
            case HOW -> instruction(c, m);
            case ROOM -> room.draw(c, l, edge, true);
        }
    }

    private void title(SceneCanvas c, int m) {
        outside(c, m);
        c.draw(a.logo, m - 155, 4 + wave(h.tick, 124, 2));
        int count = h.hasSave ? 4 : 3;
        int height = count * 18 + 12;
        panel(c, m - 143, 103, 131, height);
        for (int i = 0; i < count; i++) choice(c, title[i + 4 - count], i, m - 78, 118 + 18 * i, 111);
        int bob = wave(h.tick, 67, 3);
        a.guest(c, 0, h.tick % 165 < 6 ? 2 : h.tick / 18 % 2, m + 57, 143 + bob, 48, a.plain);
        a.icon(c, 10, m + 29, 208);
        a.actor(c, Art.LOOK, m + 29, 189, 1);
        if (h.status == com.openggf.mods.state.ModSaveLoadResult.Status.RECOVERED)
            centre(c, "save.recover", m - 76, 194, 148, l.green);
        else if (h.slot.pending()) centre(c, "save.warning", m - 76, 194, 140, l.red);
        else if (h.hasSave) centre(c, places[h.journal.room.ordinal()], m - 76, 194, 140, l.blue);
        else if (!l.language.startsWith("en")) centre(c, "mod.name", m - 76, 183, 146, l.gold);
        cap(c, m - 78, 207, l.key, "ui.choose", 140);
    }

    private void outside(SceneCanvas c, int m) {
        a.plate(c, a.manor);
        for (int i = 0; i < 5; i++) {
            int x = m - 149 + i * 64;
            if ((h.tick + 23 * i) % 127 < 18) a.icon(c, 20, x, 8 + i * 11 % 41);
        }
    }

    private void confirm(SceneCanvas c, int m) {
        boolean error = h.page == House.Page.SAVE_ERROR;
        outside(c, m);
        panel(c, m - 139, 44, 278, 135);
        String warning = switch (h.status) {
            case UNREADABLE, CORRUPT -> "save.damaged";
            case INCOMPATIBLE -> "save.newer";
            default -> "save.replace";
        };
        header(c, error ? "save.warning" : "ui.new", m, 60, 244);
        l.words(error ? "save.failed" : warning, 242).paragraph(c, m - 121, 76, 242, 46, l.normal);
        choice(c, error ? "ui.retry" : "ui.cancel", 0, m, 137, 178);
        choice(c, error ? "ui.later" : "ui.replace", 1, m, 158, 178);
        if (error) cap(c, m, 202, l.key, "ui.choose", 204);
        else footer(c, "ui.choose");
    }

    private void story(SceneCanvas c, int m, boolean edge) {
        if (h.journal.inLab) kitchen(c, m, false);
        else room.draw(c, l, edge, false);
        boolean invitation = h.line == House.Line.INVITATION;
        int top = invitation ? 65 : 11;
        panel(c, m - 151, top, 302, 86);
        panel(c, m - 144, top + 8, 60, 66);
        int x = m - 114, y = top + 42;
        String who = switch (h.line) {
            case INVITATION -> "who.letter";
            case SONIC -> "who.sonic";
            case PORTER -> "who.porter";
            case SCARF -> "who.scarf";
            case LID, SUPPER -> "who.service";
            default -> "who.tails";
        };
        switch (h.line) {
            case INVITATION -> a.letter(c, x, y);
            case SONIC -> a.actor(c, Art.IDLE + h.tick / 12 % 2, x, y, 1);
            case PORTER, SCARF, LID, SUPPER -> {
                int id = h.line == House.Line.PORTER ? 0 : h.line == House.Line.SCARF ? 1 : 2;
                a.guest(c, id, h.tick % 180 < 6 ? 2 : 7, x, y + wave(h.tick, 39, 2), 58, a.flip);
            }
            default -> a.tails(c, x + 4, y, h.tick, 1);
        }
        l.words(who).paragraph(c, m - 74, top + 7, 185, 16, l.gold);
        l.words(story[h.line.ordinal()], 209).paragraph(c, m - 74, top + 25, 209, invitation ? 37 : 53, l.normal);
        if (invitation) centre(c, "story.aunt", m + 47, top + 70, 171, l.blue);
        a.icon(c, 15, m + 136 + wave(h.tick, 32, 2), top + 13);
        cap(c, m, 208, l.key, "ui.more", 178);
    }

    private void kitchen(SceneCanvas c, int m, boolean menu) {
        a.plate(c, a.kitchen);
        int t = h.tick;
        for (int i = 0; i < 3; i++) {
            int d = (t / 2 + i * 10) % 32;
            a.icon(c, 20, m + 85 + wave(t + i * 7, 31, 3), 72 - d, a.faint);
        }
        if (h.journal.sticker(0)) a.guest(c, 0, t / 12 % 2, m - 112, 50 + wave(t, 62, 4), 54, a.flip);
        if (h.journal.sticker(1)) a.guest(c, 1, t / 17 % 2, m + 36, 47 + wave(t, 51, 4), 46, a.plain);
        if (h.journal.sticker(2)) a.guest(c, 2, 7, m + 125, 50 + wave(t, 53, 4), 54, a.plain);
        a.icon(c, 10, m - 55, 144);
        a.icon(c, 10, m + 36, 144);
        a.actor(c, Art.IDLE + (t % 195 < 101 ? 0 : 1 + t / 8 % 4), m - 55, 125, 1);
        a.tails(c, m + 36, 129, t, -1);
        a.horn(c, m - 10, 131, 1, h.journal.hose ? t / 5 % 4 : 0);
        if (!menu) return;
        panel(c, m - 152, 6, 118, 22);
        centre(c, "ui.lab", m - 93, 17, 105, l.gold);
        panel(c, m + 93, 6, 59, 22);
        a.icon(c, 29, m + 107, 17);
        l.number(c, h.journal.bolts(), m + 125, 17);
        l.words("#/5").centre(c, m + 138, 17, 16, l.quiet);
        panel(c, m - 154, 146, 308, 74);
        for (int i = 0; i < lab.length; i++) {
            String name = i == 1 && h.journal.hose ? "ui.fitted" : lab[i];
            choice(c, name, i, m - 90, 159 + i * 16, 111);
        }
        c.fill(m - 28, 154, 1, 56, HEAD);
        String prompt = switch (h.cursor) {
            case 0 -> h.journal.finished() ? "desk.complete" : "desk.map";
            case 1 -> h.journal.hose ? "desk.ready" : h.canBuy() ? "desk.buy" : "desk.need";
            case 2 -> "desk.book";
            default -> "desk.title";
        };
        l.words(prompt, 162).paragraph(c, m - 19, 155, 162, 39, l.normal);
        cap(c, m + 60, 204, l.key, "ui.choose", 152);
        if (h.canBuy() && h.cursor == 1) a.icon(c, 19, m + 3, 122 + wave(t, 15, 3));
    }

    private void map(SceneCanvas c, int m) {
        outside(c, m);
        panel(c, m - 150, 9, 300, 188);
        header(c, "ui.map", m, 24, 264);
        for (int i = 0; i <= h.rooms.length; i++) {
            boolean lab = i == h.rooms.length;
            Room place = lab ? null : h.rooms[i];
            int y = 49 + 23 * i;
            choice(c, lab ? "ui.lab" : places[i], i, m - 40, y, 169);
            if (lab || h.journal.room == place && !h.journal.inLab) {
                if (lab) a.object(c, 4, m + 106, y - 1);
                else a.actor(c, Art.RING, m - 135, y, 1);
            }
            if (!lab) {
                if (h.journal.found(place)) a.icon(c, 19, m + 110, y);
                if (h.journal.clear(place)) a.icon(c, 23, m + 72, y);
                else if (h.journal.open(place)) a.icon(c, 15, m + 72, y);
                else a.icon(c, 29, m + 72, y, a.dim);
                if (i + 1 < h.rooms.length) c.fill(m + 71, y + 9, 2, 6, HEAD);
            }
        }
        String hint = null;
        if (h.cursor < h.rooms.length && !h.journal.open(h.rooms[h.cursor]))
            hint = h.cursor == Room.DINING.ordinal() && h.canBuy() ? "desk.hint" : "desk.lock";
        if (hint != null) l.words(hint, 263).paragraph(c, m - 132, 158, 263, 30, l.blue);
        else if (h.cursor < h.rooms.length) {
            Room r = h.rooms[h.cursor];
            if (h.journal.found(r)) centre(c, "tip.secret", m, 173, 250, l.gold);
            else l.words(clue[Journal.GUESTS + h.cursor], 263).paragraph(c, m - 132, 158, 263, 31, l.quiet);
        } else centre(c, "ui.home", m, 173, 240, l.gold);
        footer(c, "ui.visit");
    }

    private void book(SceneCanvas c, int m) {
        outside(c, m);
        panel(c, m - 153, 8, 306, 188);
        header(c, "ui.book", m, 22, 221);
        int selected = h.cursor;
        for (int i = 0; i < Journal.STICKERS; i++) {
            int x = m - 97 + i % 4 * 64, y = 57 + i / 4 * 52;
            boolean have = h.journal.sticker(i);
            boolean foil = i < Journal.GUESTS && (h.journal.foil & (1 << i)) != 0;
            c.fill(x - 28, y - 24, 56, 49, i == selected ? FOCUS_FILL : HEAD);
            SceneMenuChrome.outline(c, x - 28, y - 24, 56, 49, i == selected ? GOLD : CAP_FACE);
            if (have) {
                a.object(c, 6, x, y);
                if (i < Journal.GUESTS) a.guest(c, i, 7, x, y, 53, a.plain);
                else a.object(c, i - Journal.GUESTS, x, y);
            } else {
                if (i < Journal.GUESTS) a.guest(c, i, 0, x, y, 52, a.shadow);
                else a.icon(c, 30, x, y);
                a.icon(c, 11, x, y);
            }
            if (i == selected) a.icon(c, 15, x - 25 + wave(h.tick, 31, 2), y);
            if (foil) a.icon(c, 19, x + 20, y - 15);
        }
        l.number(c, h.journal.collected(), m + 84, 110);
        centre(c, "#/", m + 95, 110, 10, l.quiet);
        l.number(c, Journal.STICKERS, m + 105, 110);
        boolean have = h.journal.sticker(selected);
        centre(c, have ? sticker[selected] : "ui.lost", m, 145, 252, have ? l.gold : l.blue);
        l.words(have ? note[selected] : clue[selected], 263).paragraph(c, m - 132, 157, 263, 32, l.normal);
        footer(c, "ui.more");
    }

    private void results(SceneCanvas c, int m) {
        outside(c, m);
        panel(c, m - 140, 8, 280, 198);
        header(c, "ui.done", m, 24, 252);
        for (int i = 0; i < Journal.GUESTS; i++) {
            int x = m - 67 + i * 67;
            a.guest(c, i, 7, x, 60 + wave(h.tick + i * 19, 53, 3), 60, a.plain);
            if ((h.journal.foil & (1 << i)) != 0) a.icon(c, 19, x + 21, 45);
        }
        centre(c, "ui.found", m - 18, 98, 126, l.blue);
        l.number(c, h.journal.collected(), m + 53, 98);
        centre(c, "#/", m + 64, 98, 10, l.quiet);
        l.number(c, Journal.STICKERS, m + 75, 98);
        for (int i = 0; i < results.length; i++) choice(c, results[i], i, m, 128 + i * 23, 171);
    }

    private void instruction(SceneCanvas c, int m) {
        outside(c, m);
        panel(c, m - 148, 10, 296, 186);
        header(c, help[h.cursor], m, 26, 276);
        int t = h.tick;
        a.actor(c, h.cursor == 1 ? Art.PUSH + t / 4 % 4 : Art.LOOK, m - 54, 77, 1);
        a.horn(c, m - 40, 81, 1, t / 3 % 4);
        if (h.cursor < 2) {
            int x = m + 49 + wave(t, 95, 12);
            if (h.cursor == 1) {
                for (int i = 0; i < 10; i++) a.bead(c, t % 64 > 30 ? 1 : 0, m - 20 + i * (x - m + 20) / 10, 81 - 2 * i, 4);
                a.icon(c, 12, m - 91, 74, a.flip);
            }
            a.guest(c, h.cursor, t / 10 % 2, x, 64 + wave(t, 48, 3), 64, a.plain);
        } else {
            a.object(c, 2, m + 56, 72);
            a.icon(c, 19, m + 70, 56);
        }
        l.words(lessons[h.cursor], 268).paragraph(c, m - 134, 105, 268, 70, l.normal);
        SceneMenuChrome.dots(c, m, 182, 3, h.cursor);
        footer(c, "ui.more");
    }

    private void panel(SceneCanvas c, int x, int y, int w, int height) {
        c.fill(x + 3, y + 3, w, height, 0xa0000024);
        c.fill(x, y + 2, w, height - 4, INK);
        c.fill(x + 2, y, w - 4, height, INK);
        SceneMenuChrome.outline(c, x + 1, y + 1, w - 2, height - 2, 0xff926d49);
        c.fill(x + 4, y + 1, w - 8, 1, GOLD);
        c.fill(x + 4, y + 3, w - 8, 1, HEAD);
        c.fill(x + 4, y + height - 4, w - 8, 1, HEAD);
        for (int k = 0; k < 4; k++) {
            int sx = x + (k % 2 == 0 ? 1 : w - 5), sy = y + (k / 2 == 0 ? 1 : height - 5);
            c.fill(sx, sy, 4, 4, 0xff924924);
            c.fill(sx, sy, 3, 3, GOLD);
            c.fill(sx, sy, 1, 1, TEXT);
        }
    }

    private void header(SceneCanvas c, String id, int x, int y, int w) {
        c.fill(x - w / 2, y + 9, w, 1, HEAD);
        centre(c, id, x, y, w - 8, l.gold);
    }

    private void centre(SceneCanvas c, String id, int x, int y, int w, SceneDraw style) {
        l.words(id).centre(c, x, y, w, style);
    }

    private void choice(SceneCanvas c, String label, int i, int x, int y, int w) {
        boolean selected = h.cursor == i;
        if (selected) {
            SceneMenuChrome.focus(c, x - w / 2, y - 8, w, 16);
            a.icon(c, 15, x - w / 2 + 8 + wave(h.tick, 29, 1), y);
        }
        centre(c, label, x, y, w - 28, selected ? l.gold : l.normal);
    }

    private void footer(SceneCanvas c, String id) {
        SceneMenuChrome.footer(c, List.of(SceneMenuChrome.hint(l.key, l.label(id)),
                SceneMenuChrome.hint(l.back, l.label("ui.back"))));
    }

    private void cap(SceneCanvas c, int x, int y, String key, String id, int width) {
        int keyW = SceneMenuChrome.capWidth(key);
        Lettering.Words text = l.words(id);
        int w = Math.min(width - keyW - 6, text.image().width());
        int from = x - (keyW + 5 + w) / 2;
        SceneMenuChrome.cap(c, from, y - 5, key);
        text.centre(c, from + 5 + keyW + w / 2, y, w, l.normal);
    }
}
