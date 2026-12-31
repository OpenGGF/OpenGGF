package mansion;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneImage;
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
    private final GamesView games;
    private final String[] story = new String[House.Line.values().length];
    private final String[] places, sticker, clue, note, feat;
    private final String[] pause = {"ui.return", "ui.map", "ui.book", "ui.lab", "ui.how", "ui.title"};
    private final String[] prologue = {"ui.return", "ui.skip", "ui.how", "ui.title"};
    private final String[] title = {"ui.continue", "ui.new", "ui.how", "ui.extras", "ui.exit"};
    private final String[] lab = {"ui.map", "ui.fit", "ui.book", "fit.title", "ui.title"};
    private final String[] help = {"help.hide", "help.pull", "help.incoming", "help.seek"};
    private final String[] lessons = {"help.hide_body", "help.pull_body", "help.incoming_body", "help.seek_body"};
    private final String[] results = {"ui.lab", "ui.book", "ui.title"};
    private Lettering l;
    private MenuLayout layout;

    Pages(Art art, House house, RoomView view) {
        a = art;
        h = house;
        room = view;
        games = new GamesView(this, art, house);
        for (House.Line line : House.Line.values()) story[line.ordinal()] = "story." + line.name().toLowerCase(Locale.ROOT);
        places = new String[h.rooms.length];
        for (Room r : h.rooms) places[r.ordinal()] = "place." + r.id;
        sticker = stickerIds("sticker.");
        clue = stickerIds("clue.");
        note = stickerIds("note.");
        feat = stickerIds("feat.");
    }

    private String[] stickerIds(String prefix) {
        String[] names = new String[Journal.STICKERS];
        for (Tug.Guest ghost : Tug.Guest.values()) names[ghost.ordinal()] = prefix + ghost.name().toLowerCase(Locale.ROOT);
        for (Room r : h.rooms) names[Journal.GUESTS + r.ordinal()] = prefix + r.id;
        return names;
    }

    void draw(SceneCanvas c, Lettering letters, boolean edge, MenuLayout layout) {
        l = letters;
        this.layout = layout;
        int m = c.width() / 2;
        switch (h.page) {
            case TITLE, LEAVE -> title(c, m);
            case REPLACE, REPLACE_GAMES, SAVE_ERROR -> confirm(c, m);
            case EXTRAS, BREAK, CABINET, SEEK, DOORS, LONG_INTRO, SCORE -> games.draw(c, l, layout);
            case STORY -> story(c, m, edge);
            case BELL -> ringing(c, m);
            case PAUSE -> {
                room.draw(c, l, edge, false);
                String[] options = h.arrival.staged() ? prologue : pause;
                panel(c, m - 81, 19, 162, 41 + 22 * options.length);
                header(c, "ui.pause", m, 36, 142);
                for (int i = 0; i < options.length; i++) choice(c, options[i], i, layout.pause);
                footer(c, "ui.choose");
            }
            case MAP -> map(c, m);
            case LAB -> kitchen(c, m, true);
            case FITTINGS -> fittings(c, m);
            case BOOK -> book(c, m);
            case CHALLENGE -> challenge(c, m);
            case RESULTS -> results(c, m);
            case PHOTO -> snapshot(c, m);
            case POSTCARD -> postcard(c, m);
            case HOW -> instruction(c, m);
            case ROOM, ENCORE, RUN -> room.draw(c, l, edge, true);
        }
    }

    private void title(SceneCanvas c, int m) {
        outside(c, m);
        int sign = layout.compact ? m - 112 : m - 155;
        c.draw(a.logo, sign, 1);
        // The sign holds still. Something inside its O blinks twice.
        int blink = h.tick % 243;
        if (blink >= 146 && blink < 152 || blink >= 161 && blink < 165)
            c.fill(sign + 166, 50, 8, 7, 0xff000024);
        int count = h.hasSave ? 5 : 4;
        int height = count * 16 + 9;
        int menu = layout.title.x();
        int shift = (menu - m + 78) / 2;
        panel(c, menu - 65, 103, 131, height);
        for (int i = 0; i < count; i++) choice(c, title[i + title.length - count], i, layout.title);
        int bob = wave(h.tick, 67, 3);
        // On the narrowest glass keep the porter up by the clock. Either
        // lower corner can contain the D-pad.
        boolean high = room.touch && c.width() < 384;
        a.guest(c, 0, h.tick % 165 < 6 ? 2 : h.tick / 18 % 2, high ? m + 87 : m + 57 + shift,
                (high ? 105 : 143) + bob, high ? 40 : 48, a.plain);
        a.icon(c, 10, m + 29 + shift, 208);
        a.actor(c, Art.LOOK, m + 29 + shift, 189, 1);
        if (h.status == com.openggf.mods.state.ModSaveLoadResult.Status.RECOVERED)
            centre(c, "save.recover", menu, 194, 132, l.green);
        else if (h.slot.pending()) centre(c, "save.warning", menu, 194, 132, l.red);
        else if (h.hasSave) centre(c, switch (h.journal.stop) {
            case ROOM -> places[h.journal.room.ordinal()];
            case LAB -> "ui.lab";
            case SUPPER -> "ui.again";
        }, menu, 194, 132, l.blue);
        else if (!l.language.startsWith("en")) centre(c, "mod.name", menu, 183, 132, l.gold);
        cap(c, menu, 208, l.key, "ui.choose", 132);
    }

    // The scene pad fills the lower corners on a narrow touch screen. The
    // menu artwork can run underneath, but keep the words between the discs.
    private int padLeft(int x) { return room.touch ? Math.max(x, 105) : x; }
    private int padRight(SceneCanvas c, int x) { return room.touch ? Math.min(x, c.width() - 105) : x; }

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
        int w = layout.compact ? Math.min(242, c.width() - 130) : 242;
        boolean records = h.page == House.Page.REPLACE_GAMES;
        header(c, error ? "save.warning" : records ? "ui.extras" : "ui.new", m, 60, w);
        String prompt = error ? h.gameWrite() ? "ui.failed" : "save.failed" : records ? "ui.records" : warning;
        l.words(prompt, w).paragraph(c, m - w / 2, 76, w, 46, l.normal);
        choice(c, error ? "ui.retry" : "ui.cancel", 0, layout.confirm);
        choice(c, error ? "ui.later" : "ui.replace", 1, layout.confirm);
        if (error) cap(c, m, 202, l.key, "ui.choose", 204);
        else footer(c, "ui.choose");
    }

    private void story(SceneCanvas c, int m, boolean edge) {
        boolean invitation = h.line == House.Line.INVITATION;
        boolean call = h.line == House.Line.PART || h.line == House.Line.SECOND || h.line == House.Line.LAST;
        if (invitation) a.plate(c, a.manor);
        else if (h.journal.finished()) supper(c, m);
        else if (h.journal.inLab()) kitchen(c, m, false);
        else room.draw(c, l, edge, false);
        int beside = h.showingClue() ? h.clueSide() * (layout.compact ? 17 : 48) : 0;
        evidence(c, m + beside);
        boolean compact = room.touch && c.width() < 384;
        int wrap = compact ? 184 : 209;
        var body = l.words(story[h.line.ordinal()], wrap);
        int extra = Math.clamp(body.image().height() - (invitation ? 37 : 53), 0, invitation ? 22 : 11);
        int top = invitation && !compact ? 65 - extra / 2 : 11;
        panel(c, m - 151, top, 302, 86 + extra);
        panel(c, m - 144, top + 8 + extra / 2, 60, 66);
        int x = m - 114, y = top + 42 + extra / 2;
        String who = switch (h.line) {
            case INVITATION -> "who.letter";
            case GOGGLES, MISSING, KIND -> "who.sonic";
            case PART, SECOND, LAST -> "who.call";
            case PORTER -> "who.porter";
            case SCARF -> "who.scarf";
            case LID, SUPPER, CAKE -> "who.service";
            case FOLIO -> "who.folio";
            case DUET -> "who.duet";
            case MIRROR -> "who.mirror";
            case STOKER -> "who.stoker";
            case KEY, DOCTOR, BOAST, WARNING, EMPTY, SPOONS -> "who.robotnik";
            case BED, REBUKE, DISHES -> "story.aunt";
            case MINUTES -> "who.both";
            case CRAYON -> "who.boy";
            default -> "who.tails";
        };
        switch (h.line) {
            case INVITATION -> {
                a.letter(c, x, y);
                a.star(c, x + 14, y + 7, 1);
            }
            case GOGGLES, MISSING, KIND -> a.actor(c, Art.IDLE + h.tick / 12 % 2, x, y, 1);
            case KEY, DOCTOR, BOAST, WARNING, EMPTY, SPOONS ->
                    a.pilot(c, x, y + 12, h.line == House.Line.KEY || h.line == House.Line.EMPTY ? 2 : 0);
            case BED, REBUKE, DISHES -> a.panel(c, 1024, h.line == House.Line.REBUKE ? 2 : 1, x, y, 62, a.flip);
            case CRAYON -> a.boy(c, x, y, 54, h.tick, a.plain);
            case MINUTES -> {
                a.actor(c, Art.DOCTOR + 2, x - 7, y - 6, 1);
                a.boy(c, x + 9, y + 8, 36, h.tick, a.plain);
            }
            case PORTER, SCARF, LID, SUPPER, CAKE, FOLIO, DUET, MIRROR, STOKER -> {
                int id = switch (h.line) {
                    case PORTER -> 0;
                    case SCARF -> 1;
                    case FOLIO -> 3;
                    case DUET -> 4;
                    case MIRROR -> 5;
                    case STOKER -> 6;
                    default -> 2;
                };
                a.portrait(c, id, h.tick % 180 < 6 ? 2 : 7, x, y + wave(h.tick, 39, 2), 58);
            }
            default -> a.tails(c, x + 4, y, h.tick, 1);
        }
        if (call) {
            // Tails is at the kitchen bench. The two horns ring in time,
            // one by his portrait and the other in Sonic's hand.
            int bell = h.x - RoomView.camera(h, c.width(), room.touch) + h.face * 12;
            a.horn(c, x + 6, y + 14, 1, h.tick / 5 % 4);
            a.horn(c, bell, 166, h.face, h.tick / 5 % 4);
            for (int i = 0; i < 2; i++) {
                int d = (h.tick + 13 * i) % 26;
                a.icon(c, 19, bell + h.face * (17 + d / 2), 148 - d);
                a.icon(c, 19, x + 22, y - d);
            }
        }
        l.words(who).paragraph(c, m - 74, top + 7, compact ? 169 : 185, 16, l.gold);
        body.paragraph(c, m - 74, top + 25, wrap, (invitation ? 37 : 53) + extra, l.normal);
        if (invitation) centre(c, "story.aunt", m + (compact ? 23 : 47), top + 70 + extra, 171, l.blue);
        a.icon(c, 15, m + (compact ? 116 : 136) + wave(h.tick, 32, 2), top + 13);
        if (h.canReread()) footer(c, "ui.more");
        else l.next(c, m, 208);
    }

    private void supper(SceneCanvas c, int m) {
        SceneImage room = a.rooms[Room.DINING.ordinal()];
        c.drawRegion(room, (800 - c.width()) / 2, 224, c.width(), 224, 0, 0, c.width(), 224, a.plain);
        int t = h.tick;
        // On glass the pad can be on either side. Put the fox in the air
        // over the left shoulder and bring the two faces into the light.
        boolean close = layout.compact && c.width() < 420;
        int runner = m - (close ? 54 : 112), fox = m - (close ? 70 : 64);
        int aunt = m - (close ? 15 : 4), dishes = m + (close ? 24 : 42);
        int doctor = m + (close ? 62 : 97);
        a.icon(c, 10, runner, 185);
        a.icon(c, 10, aunt, 185);
        if (close) a.fox(c, Art.FLY, fox, 130 + wave(t, 52, 3), t, 1, a.plain);
        else {
            a.icon(c, 10, fox, 185);
            a.tails(c, fox, 169, t, 1);
        }
        a.actor(c, Art.LOOK, runner, 166, 1);
        int pose = h.line == House.Line.DISHES ? 1 : h.line == House.Line.KIND ? 3 : 2;
        a.panel(c, 1024, pose, aunt, 155, 64, a.flip);
        a.pilot(c, doctor, (close ? 147 : 160) + wave(t, 48, 3), pose == 1 || pose == 3 ? 2 : 0);
        int stack = pose == 1 ? Math.min(3, h.age / 8) : pose == 3 ? 3 : 0;
        a.panel(c, 1024, 4 + stack, dishes, close ? 168 : 162, 64, a.plain);
        if (h.line.ordinal() >= House.Line.BED.ordinal()) {
            int n = h.line == House.Line.BED ? Math.min(42, h.age) : 42;
            int x = dishes - 4;
            if (n < 40) a.halo(c, n / 14, x, 140, 20 + n, a.moon);
            a.boy(c, x, 141 - n / 3 + wave(t, 59, 2), 18 + n * 3 / 7, t, n < 26 ? a.shadow : a.plain);
            if (h.line == House.Line.MINUTES) {
                a.icon(c, 19, x, 102);
                a.icon(c, 19, doctor, 105);
            }
        }
    }

    /** Clues sit on the rug below the speech panel. The odd point on
     * the star is identical on the library card and the invitation. */
    private void evidence(SceneCanvas c, int m) {
        int t = h.age;
        switch (h.line) {
            case CAKE -> {
                a.treasure(c, Room.DINING.ordinal(), m, 152, 78);
                c.fill(m - 2, 116, 4, 16, 0xffdb4949);
                c.fill(m - 1, 116, 2, 16, TEXT);
                a.icon(c, 19, m, 112 + wave(t, 14, 1));
            }
            case FOLIO, GOGGLES -> {
                int x = m - (h.line == House.Line.FOLIO ? 0 : Tug.ease(0, 26, t, 19));
                c.fill(x - 23, 122, 48, 59, INK);
                c.fill(x - 22, 123, 46, 57, 0xffffdb92);
                c.fill(x - 19, 128, 39, 5, 0xffb62449);
                for (int i = 0; i < 4; i++) c.fill(x - 18, 137 + 6 * i, 36 - 4 * (i % 2), 2, 0xff926d49);
                a.star(c, x + 6, 168, 1);
                if (h.line == House.Line.GOGGLES) {
                    int y = 207 - Tug.ease(0, 55, t, 24);
                    a.letter(c, m + 26, y);
                    a.star(c, m + 36, y + 8, 1);
                    if (t > 26 && t % 56 < 12) a.icon(c, 19, m + 42, y - 1);
                }
            }
            case MIRROR -> {
                // A reflection without a guest standing in front of the mirror.
                c.fill(m - 21, 109, 42, 56, INK);
                c.fill(m - 20, 110, 40, 54, AMBER);
                c.fill(m - 18, 112, 36, 50, 0xff24496d);
                a.boy(c, m, 139, 36, t, a.moon);
                for (int i = 0; i < 16; i++) c.fill(m + i, 129 - i, 3, 1, 0xff92dbff);
            }
            case WARNING -> {
                int x = m + (layout.compact && c.width() < 420 ? 19 : 40);
                a.letter(c, x, 126);
                a.star(c, x + 11, 132, 1);
            }
            default -> { }
        }
    }

    private void ringing(SceneCanvas c, int m) {
        outside(c, m);
        Chimes b = h.chimes;
        int t = h.age;
        boolean ready = b.supper();
        int shake = b.recoil > 0 ? wave(b.recoil, 7, 4) : 0;
        int colour = ready ? 2 : b.recoil > 0 ? 0 : 1;
        c.drawRegion(a.cards, colour * 128, 104, 128, 152, m - 64 + shake, 1, 128, 152, a.plain);
        for (int i = 0; i < 12; i++) {
            int x = m + shake + dial[i], y = 77 - dial[(i + 3) % 12];
            if (ready || b.time * 12 >= i * Chimes.BEAT) a.icon(c, 19, x, y);
            else a.bead(c, 0, x, y, 4);
        }
        if (ready) {
            a.piece(c, RoomProps.Kind.BELL, wave(t, 28, 2) & 15, m, 78, a.plain, a.flip);
            a.star(c, m + 14, 61, 1);
            a.icon(c, 20, m - 16, 62 + wave(t, 27, 3));
        } else {
            a.icon(c, 11, m + shake, 65);
            c.fill(m - 37 + shake, 80, 74, 18, 0xcb000024);
            centre(c, b.calls == 0 ? "story.whisper" : "bell.tails", m + shake, 89, 74, l.normal);
        }
        panel(c, m - 67, 155, 134, 41);
        if (ready) cap(c, m, 175, l.key, "bell.ring", 108);
        else {
            a.small(c, 4 + t / 12 % 2, m - 36, 176, a.plain);
            centre(c, "cue.still", m + 11, 176, 80, l.gold);
        }
    }

    private final int[] dial = {0, 19, 33, 38, 33, 19, 0, -19, -33, -38, -33, -19};

    private String fitting() {
        if (h.journal.finished()) return "ui.again";
        return switch (h.journal.gear) {
            case Journal.HOSE -> "ui.reel";
            case Journal.REEL -> "ui.wheel";
            case Journal.WHEEL -> "ui.fitted";
            default -> lab[1];
        };
    }

    private String workshop() {
        if (h.journal.finished()) return "desk.meal";
        if (h.journal.gear == Journal.WHEEL) return "desk.ready";
        if (!h.canBuy()) return "desk.need";
        return switch (h.journal.gear) {
            case Journal.HOSE -> "desk.reel";
            case Journal.REEL -> "desk.wheel";
            default -> "desk.buy";
        };
    }

    private void kitchen(SceneCanvas c, int m, boolean menu) {
        a.plate(c, a.kitchen);
        int t = h.tick;
        for (int i = 0; i < 3; i++) {
            int d = (t / 2 + i * 10) % 32;
            a.icon(c, 20, m + 85 + wave(t + i * 7, 31, 3), 72 - d, a.faint);
        }
        int visitors = h.journal.collected() - Integer.bitCount(h.journal.secrets);
        for (int i = 0; i < Math.min(4, visitors) && !(menu && layout.compact); i++) {
            // Upstairs either room can come first. An empty page in
            // the album must never send its guest down for tea.
            int seat = (visitors - 1 - i + t / 300) % visitors;
            int id = -1;
            while (seat >= 0) if (h.journal.sticker(++id)) seat--;
            int x = m - 111 + i * 74;
            a.portrait(c, id, t % 173 < 10 ? 2 : t / 16 % 2, x, 53 + wave(t + i * 23, 62, 4), 53);
        }
        a.icon(c, 10, m - 55, 144);
        a.icon(c, 10, m + 36, 144);
        a.actor(c, Art.IDLE + (t % 195 < 101 ? 0 : 1 + t / 8 % 4), m - 55, 125, 1);
        a.tails(c, m + 36, 129, t, -1);
        a.workbench(c, m - 7, 126, h.journal.hose());
        if (h.journal.gear >= Journal.REEL) a.small(c, 6, m + 2, 112, a.plain);
        if (h.journal.gear == Journal.WHEEL) a.small(c, 8 + t / 12 % 4, m - 19, 128, a.plain);
        if (!menu) return;
        int side = room.touch ? Math.min(m - 37, 152) : 152;
        boolean narrow = side < 152;
        if (narrow) {
            panel(c, m - side, 6, 2 * side, 22);
            c.fill(m - side + 115, 10, 1, 14, HEAD);
            c.fill(m + side - 57, 10, 1, 14, HEAD);
            cap(c, m + 29, 17, l.key, "ui.choose", 2 * side - 183);
        } else {
            panel(c, m - side, 6, 118, 22);
            panel(c, m + side - 59, 6, 59, 22);
        }
        centre(c, "ui.lab", m - side + 59, 17, 105, l.gold);
        a.icon(c, 29, m + side - 45, 17);
        l.number(c, h.journal.bolts(), m + side - 27, 17);
        l.words("#/5").centre(c, m + side - 14, 17, 16, l.quiet);
        // On a tablet, give the controls the two corners. Put Tails'
        // advice above the bench and the choices between the pads.
        int panelHalf = layout.compact ? 65 : 154;
        panel(c, m - panelHalf, 135, 2 * panelHalf, 88);
        int right = layout.compact ? m + 94 : m + 143;
        int text = layout.compact ? m - 94 : m - 19;
        for (int i = 0; i < lab.length; i++) {
            String name = i == 1 ? fitting() : lab[i];
            choice(c, name, i, layout.lab);
        }
        if (layout.compact) panel(c, m - 104, 32, 208, 55);
        else c.fill(text - 8, 154, 1, 56, HEAD);
        String prompt = switch (h.cursor) {
            case 0 -> h.journal.finished() ? "desk.complete" : "desk.map";
            case 1 -> workshop();
            case 2 -> h.fullBook() ? "desk.photo" : "desk.book";
            case 3 -> h.journal.fitting == Fitting.BARE ? "fit.bare" : h.journal.fitting.help;
            default -> "desk.title";
        };
        Lettering.Words hint = l.words(prompt, right - text);
        int box = layout.compact ? 41 : 45;
        hint.paragraph(c, text, (layout.compact ? 39 : 153) + Math.max(0, box - hint.image().height()) / 2,
                right - text, box, l.normal);
        if (!layout.compact) cap(c, (text + right) / 2, 207, l.key, "ui.choose", right - text);
        if (h.canBuy() && h.cursor == 1) a.icon(c, 19, m + 3, 122 + wave(t, 15, 3));
        if (h.journal.fitting != Fitting.BARE)
            a.treasure(c, h.journal.fitting.source().ordinal(), m + 3, 103 + wave(t, 52, 2), 28);
    }

    private void fittings(SceneCanvas c, int m) {
        a.plate(c, a.kitchen);
        int w = layout.spacing();
        panel(c, m - w * 5 / 2 - 11, 4, w * 5 + 22, 163);
        header(c, "fit.title", m, 17, w * 5);
        for (int i = 0; i < h.fittings.length; i++) {
            Fitting f = h.fittings[i];
            int x = layout.shelfX(i), y = 56;
            int r = w / 2 - 2;
            c.fill(x - r, y - 22, r * 2, 44, 0xff242449);
            if (h.cursor == i) SceneMenuChrome.focus(c, x - r, y - 22, r * 2, 44);
            int bob = h.cursor == i ? wave(h.tick, 42, 2) : 0;
            if (f == Fitting.BARE) a.horn(c, x - 2, y + bob + 1, 1, h.tick / 6 % 4);
            else if (f.available(h.journal)) a.treasure(c, f.source().ordinal(), x, y + bob, w + 4);
            else {
                a.icon(c, 30, x, y, a.shadow);
                a.icon(c, 11, x, y);
            }
            if (f == h.journal.fitting) a.icon(c, 19, x + r - 5, y - 16);
            c.fill(x - r, y + 21, r * 2, 2, f == h.journal.fitting ? GOLD : HEAD);
        }
        Fitting current = h.fittings[h.cursor];
        boolean found = current.available(h.journal);
        centre(c, found ? current.name : places[current.source().ordinal()], m, 91, w * 4, found ? l.gold : l.blue);
        int width = layout.compact ? Math.min(196, c.width() - 174) : 242;
        String hint = found ? current.help : clue[Journal.GUESTS + current.source().ordinal()];
        l.words(hint, width).paragraph(c, m - width / 2, 102, width, 59, l.normal);
        button(c, m, !found ? "ui.lost" : current == h.journal.fitting ? "fit.on" : "fit.apply", found);
        footer(c, "ui.choose");
    }

    void button(SceneCanvas c, int m, String id, boolean enabled) {
        panel(c, m - 58, 171, 116, 26);
        if (enabled) {
            SceneMenuChrome.focus(c, m - 53, 176, 106, 16);
            a.icon(c, 15, m - 45 + wave(h.tick, 27, 2), 184);
        }
        centre(c, id, m + 4, 184, 85, enabled ? l.gold : l.quiet);
    }

    private void map(SceneCanvas c, int m) {
        outside(c, m);
        panel(c, m - 152, 5, 304, 193);
        boolean kitchen = h.cursor == h.rooms.length;
        int floor = MenuLayout.floor(h);
        int from = MenuLayout.first(floor), count = MenuLayout.count(floor);
        int w = layout.doorWidth(floor);
        header(c, floor == 0 ? "ui.wing1" : floor == 1 ? "ui.wing2" : "ui.wing3", m, 18, 280);
        a.icon(c, 15, m - layout.arrow, 18, a.flip);
        a.icon(c, 15, m + layout.arrow, 18);
        for (int i = from; i < from + count; i++) {
            Room r = h.rooms[i];
            int x = layout.roomX(floor, i);
            boolean open = h.journal.open(r);
            a.miniature(c, i, x, 39, w, h.journal.clear(r), open);
            if (!open) a.badge(c, 0, x, 72, 64);
            else if (!h.journal.clear(r)) a.icon(c, 11, x, 76 + wave(h.tick, 41, 2));
            if (!h.journal.inLab() && r == h.journal.room)
                a.actor(c, Art.RING, x - w / 2 + 14, 61, 1);
            if (h.journal.found(r)) a.icon(c, 19, x + w / 2 - 15, 58);
            if (i == h.cursor) selectRoom(c, x, 39, w);
        }
        SceneMenuChrome.dots(c, m, 108, 3, floor);
        int tile = layout.kitchenX(floor), y = layout.kitchenY();
        a.miniature(c, h.rooms.length, tile, y, w, true, true);
        if (!layout.compact) a.small(c, 0, tile + 39, 156, a.plain);
        if (h.journal.inLab()) a.actor(c, Art.RING, tile - w / 2 + 14, y + (layout.compact ? 13 : 27), 1);
        a.tails(c, tile + 5, y + 44, h.tick, 1);
        if (kitchen) selectRoom(c, tile, y, w);
        String name = kitchen ? "ui.lab" : places[h.cursor];
        int label = layout.compact ? padLeft(m - 110) : m - 53;
        int end = layout.compact ? padRight(c, m + 110) : m + 133;
        centre(c, name, (label + end) / 2, 122, end - label - 1, l.gold);
        c.fill(label, 130, end - label, 1, HEAD);
        String hint;
        Room missing = null;
        if (kitchen) hint = h.canBuy() ? workshop() : "desk.map";
        else {
            Room r = h.rooms[h.cursor];
            if (!h.journal.open(r)) {
                if (r != h.journal.nextRoom() || !h.canBuy()) {
                    missing = h.journal.nextRoom();
                    hint = "desk.lock";
                } else hint = switch (r) {
                    case MUSIC -> "desk.hint_reel";
                    case TOWER -> "desk.hint_wheel";
                    default -> "desk.hint";
                };
            } else if (h.journal.progress(r) == r.first && r == Room.DINING) hint = "desk.lid";
            else if (h.journal.progress(r) == r.first && r == Room.TOWER) hint = "desk.key";
            else if (!h.journal.clear(r)) hint = clue[r.guest(h.journal.progress(r)).ordinal()];
            else hint = h.journal.found(r) ? "tip.secret" : clue[Journal.GUESTS + h.cursor];
        }
        int start = layout.compact ? label : label + 4;
        int space = (layout.compact ? end : m + 125) - start;
        var words = l.words(hint, space);
        words.paragraph(c, start, 135, space, missing == null ? 53 : 40, l.normal);
        if (missing != null) {
            int nameY = Math.min(185, 149 + words.image().height());
            centre(c, places[missing.ordinal()], start + space / 2, nameY, space, l.blue);
        }
        footer(c, "ui.visit");
    }

    private void selectRoom(SceneCanvas c, int x, int y, int w) {
        int left = x - w / 2;
        SceneMenuChrome.outline(c, left, y, w, 63, GOLD);
        SceneMenuChrome.outline(c, left + 1, y + 1, w - 2, 61, AMBER);
        a.icon(c, 15, left + 5 + wave(h.tick, 26, 2), y + 35);
    }

    private void book(SceneCanvas c, int m) {
        outside(c, m);
        panel(c, m - 96, 2, 192, 22);
        centre(c, "ui.book", m, 13, 166, l.gold);
        int paper = layout.bookSize(320), size = layout.bookSize(52);
        c.drawRegion(a.album, 0, 0, 320, 140, m - paper / 2, 22, paper, layout.bookSize(140), a.plain);
        int selected = h.spreads[h.cursor], spread = h.cursor / 6;
        for (int cell = 0; cell < 6; cell++) {
            int i = h.spreads[spread * 6 + cell];
            int x = layout.stickerX(cell), y = layout.stickerY(cell);
            boolean have = h.journal.sticker(i);
            boolean foil = i < Journal.GUESTS && (h.journal.foil & (1 << i)) != 0;
            if (i == selected) {
                int w = layout.bookSize(28), r = layout.bookSize(24);
                SceneMenuChrome.focus(c, x - w, y - r, 2 * w + 1, 2 * r + 1);
                SceneMenuChrome.outline(c, x - w - 1, y - r - 1, 2 * w + 3, 2 * r + 3, INK);
            }
            if (have) {
                a.object(c, 6, x, y, layout.bookSize(64));
                if (i < Journal.GUESTS) a.portrait(c, i, 7, x, y, size);
                else a.treasure(c, i - Journal.GUESTS, x, y + (i == Journal.GUESTS + 3 ? 3 : 0), layout.bookSize(64));
            } else {
                if (i < Journal.GUESTS) a.guest(c, i, 0, x, y, size, a.shadow);
                else a.icon(c, 30, x, y, a.shadow);
                a.icon(c, 11, x, y);
            }
            if (foil) {
                a.badge(c, 1, x + layout.bookSize(20), y - layout.bookSize(12), layout.bookSize(64));
                if ((h.tick + i * 15) % 90 < 11)
                    a.icon(c, 19, x + layout.bookSize(24), y - layout.bookSize(18));
            }
            if (have && i < Journal.GUESTS) {
                int flag = 1 << i, dx = layout.bookSize(17);
                if ((h.journal.clean & flag) != 0) pin(c, x - dx, y + dx, CYAN);
                if ((h.journal.tricks & flag) != 0) pin(c, x + dx, y + dx, GREEN);
            }
        }
        int medal = h.fullBook() ? 6 : Integer.bitCount(h.journal.foil) == Journal.GUESTS ? 5 : 4;
        int page = layout.pageX(), tally = 2 * m - page, y = layout.pageY();
        a.panel(c, 1920, medal, page, y - 20, layout.bookSize(58), a.plain);
        c.fill(page - 20, y - 9, 40, 16, INK);
        a.icon(c, 15, page - 14, y, a.flip);
        a.icon(c, 15, page + 14, y);
        l.number(c, spread + 1, page, y - 1);
        y -= layout.compact ? 1 : 5;
        a.panel(c, 896, 6, tally, y - 21, layout.bookSize(42), a.plain);
        c.fill(tally - 24, y - 8, 48, 16, INK);
        l.number(c, h.journal.collected(), tally - 13, y);
        centre(c, "#/", tally, y, 9, l.quiet);
        l.number(c, Journal.STICKERS, tally + 13, y);
        boolean have = h.journal.sticker(selected);
        int from = padLeft(m - 137), to = padRight(c, m + 136);
        int top = layout.compact ? 121 : 145;
        panel(c, m - 150, top, 300, 201 - top);
        centre(c, have ? sticker[selected] : "ui.lost", (from + to) / 2, top + 11, to - from, have ? l.gold : l.blue);
        String id = have ? note[selected] : clue[selected];
        l.words(id, to - from).paragraph(c, from, top + 20, to - from, 177 - top, l.normal);
        footer(c, h.canPractise() ? "feat.title" : h.fullBook() ? "ui.photo" : "ui.more");
    }

    /** The same enamel pins appear on the sticker, the card and the photograph. */
    private void pin(SceneCanvas c, int x, int y, int colour) {
        c.fill(x - 3, y, 7, 7, INK);
        c.fill(x - 2, y, 2, 6, colour);
        c.fill(x + 1, y, 2, 6, colour);
        c.fill(x - 5, y - 4, 11, 6, INK);
        c.fill(x - 3, y - 6, 7, 10, INK);
        c.fill(x - 4, y - 3, 9, 4, colour);
        c.fill(x - 2, y - 5, 5, 8, colour);
        c.fill(x - 1, y - 3, 3, 4, HEAD);
        c.fill(x - 2, y - 4, 2, 2, TEXT);
    }

    private void challenge(SceneCanvas c, int m) {
        outside(c, m);
        int id = h.spreads[h.cursor];
        int side = layout.arrow + 26;
        panel(c, m - side, 4, 2 * side, 163);
        header(c, "feat.title", m - 21, 17, 2 * side - 66);
        l.number(c, h.journal.ribbons(), m + side - 43, 17);
        centre(c, "#/", m + side - 30, 17, 10, l.quiet);
        l.number(c, Journal.GUESTS * 3, m + side - 16, 17);
        for (int d = -1; d <= 1; d += 2)
            a.icon(c, 15, m + d * (layout.arrow + wave(h.tick, 40, 2)), 51, d < 0 ? a.flip : a.plain);
        a.portrait(c, id, h.tick / 18 % 2, m - layout.arrow + 30, 46 + wave(h.tick, 51, 2), 42);
        centre(c, sticker[id], m + 21, 46, 2 * layout.arrow - 68, l.gold);
        for (int i = 0; i < 3; i++) {
            int y = 73 + i * 20;
            int flags = i == 0 ? h.journal.foil : i == 1 ? h.journal.clean : h.journal.tricks;
            int tint = i == 0 ? GOLD : i == 1 ? CYAN : GREEN;
            boolean earned = (flags & (1 << id)) != 0;
            int edge = layout.compact && i == 2 ? Math.min(side - 10, m - 86) : side - 9;
            int x = m - edge + 6;
            pin(c, x, y, earned ? tint : HEAD);
            if (h.age < 115 && (h.reward & (1 << i)) != 0)
                a.icon(c, 19, x + wave(h.age, 31, 10), y + wave(h.age + 8, 31, 9));
            int width = edge * 2 - 22;
            String goal = i == 0 ? "feat.gold" : i == 1 ? "feat.clean" : feat[id];
            if (i == 2) l.words(goal, width).paragraph(c, x + 14, y - 7, width, 54, earned ? l.green : l.normal);
            else centre(c, goal, m + 10, y, width, earned ? i == 0 ? l.gold : l.blue : l.normal);
        }
        button(c, m, "ui.practice", true);
        footer(c, "ui.practice");
    }

    private void results(SceneCanvas c, int m) {
        outside(c, m);
        panel(c, m - 148, 7, 296, 195);
        header(c, "ui.done", m, 23, 270);
        int spacing = layout.compact ? Math.min(34, (c.width() - 150) / 7) : 34;
        for (int i = 0; i < Journal.GUESTS; i++) {
            int x = m + (2 * i - 7) * spacing / 2;
            int y = 59 + (i % 2 == 0 ? -8 : 9) + wave(h.tick + i * 19, 53, 3);
            a.portrait(c, i, 7, x, y, spacing + 12);
            if ((h.journal.foil & (1 << i)) != 0) a.icon(c, 19, x + 12, y - 14);
        }
        centre(c, "ui.found", m - 33, 101, 124, l.blue);
        l.number(c, h.journal.collected(), m + 41, 101);
        centre(c, "#/", m + 55, 101, 10, l.quiet);
        l.number(c, Journal.STICKERS, m + 69, 101);
        for (int i = 0; i < results.length; i++) {
            String label = i == 0 ? h.fullBook() ? "ui.photo" : "ui.hunt" : results[i];
            choice(c, label, i, layout.results);
        }
        footer(c, "ui.choose");
    }

    /** The camera flashes once. After the exposure everybody holds the pose. */
    private void snapshot(SceneCanvas c, int m) {
        outside(c, m);
        int y = Tug.ease(-180, 12, h.age, 17);
        c.fill(m - 145, y + 3, 296, 183, INK);
        c.fill(m - 148, y, 296, 183, 0xffffedb6);
        c.drawRegion(a.rooms[Room.DINING.ordinal()], 259, 251, 282, 149, m - 141, y + 6, 282, 149, a.plain);
        boolean close = layout.compact && c.width() < 420;
        for (int i = 0; i < Journal.GUESTS; i++) {
            int x = m - (close ? 98 : 117) + i * (close ? 28 : 33);
            int row = y + (close ? 29 : 37) + (i % 2) * (close ? 23 : 34);
            a.portrait(c, i, 7, x, row, close ? 43 : 51);
            if ((h.journal.foil & (1 << i)) != 0) a.icon(c, 19, x + 13, row - 13);
        }
        if (close) {
            a.fox(c, Art.FLY, m - 62, y + 87, 16, 1, a.plain);
            a.actor(c, Art.LOOK, m - 53, y + 130, 1);
            a.panel(c, 1024, 3, m - 15, y + 120, 64, a.flip);
            a.pilot(c, m + 61, y + 112, 2);
            a.panel(c, 1024, 7, m + 24, y + 124, 64, a.plain);
            a.boy(c, m + 17, y + 89, 36, 48, a.plain);
        } else {
            a.actor(c, Art.LOOK, m - 108, y + 130, 1);
            // Freeze the swish with the two white tips apart.
            a.tails(c, m - 66, y + 133, 16, 1);
            a.panel(c, 1024, 3, m - 5, y + 120, 64, a.flip);
            a.pilot(c, m + 86, y + 126, 2);
            a.panel(c, 1024, 7, m + 44, y + 127, 64, a.plain);
            a.boy(c, m + 22, y + 118, 36, 48, a.plain);
        }
        if (h.journal.ribbons() == 24) {
            int x = close ? m + 48 : m - 122;
            pin(c, x - 12, y + 142, GOLD);
            pin(c, x, y + 142, CYAN);
            pin(c, x + 12, y + 142, GREEN);
        }
        c.fill(m - 116, y + 159, 232, 19, INK);
        centre(c, "ui.family", m, y + 169, 216, l.gold);
        for (int d = -1; d <= 1; d += 2) {
            a.icon(c, 19, m + d * 130, y + 168);
            a.icon(c, 20, m + d * 137, y + 161);
        }
        if (h.age >= 18 && h.age < 29)
            c.fill(m - 141, y + 6, 282, 149, ((29 - h.age) * 17 << 24) | 0xffffdb);
        cap(c, m, 209, l.key, "ui.turn", 180);
    }

    private void postcard(SceneCanvas c, int m) {
        a.plate(c, a.kitchen);
        int r = layout.compact ? Math.min(m - 32, 135) : 139;
        int w = layout.compact ? Math.min(181, c.width() - 140) : 212;
        c.fill(m - r + 4, 19, r * 2, 173, INK);
        c.fill(m - r, 15, r * 2, 173, 0xffffdb92);
        SceneMenuChrome.outline(c, m - r + 3, 18, r * 2 - 6, 167, 0xffb66d24);
        for (int x = m - r + 9; x < m + r - 9; x += 14) {
            c.fill(x, 24, 7, 2, 0xffb62449);
            c.fill(x + 7, 24, 6, 2, 0xff244992);
        }
        int ps = layout.compact ? Math.min(m - 94, w / 2) : w / 2;
        var note = l.words("story.postcard", w);
        var sign = l.words("story.ps", 2 * ps);
        // Keep the note at native size where possible. Longer scripts
        // borrow a few rows from the two drawings at the top.
        int post = Math.min(148, 182 - Math.min(47, sign.image().height()));
        int first = Math.clamp(post - note.image().height() - 5, 67, 90);
        c.fill(m - w / 2, first - 5, w, 1, 0xffdb9249);
        int mid = (first + 21) / 2;
        a.boy(c, m - 25, mid, Math.min(44, first - 35), h.tick, a.plain);
        a.star(c, m + 15, mid, 2);
        var ink = a.plain.withTint(INK);
        note.paragraph(c, m - w / 2, first, w, post - first - 3, ink);
        sign.paragraph(c, m - ps, post, 2 * ps, 182 - post, ink);
        footer(c, "ui.more");
    }

    private void instruction(SceneCanvas c, int m) {
        outside(c, m);
        boolean small = layout.compact;
        panel(c, m - 148, small ? 4 : 10, 296, small ? 196 : 186);
        header(c, help[h.cursor], m, small ? 18 : 26, small ? 182 : 276);
        int t = h.tick;
        // Text goes in the widest part of a small touch screen. The
        // demonstration fits down between the two thumbs.
        int drop = small ? 86 : 0;
        int spread = small ? 27 : 54;
        if (h.cursor != 2) {
            a.actor(c, h.cursor == 1 ? Art.PUSH + 3 - t / 4 % 4 : Art.LOOK, m - spread, drop + 77, 1);
            a.horn(c, m - spread + 14, drop + 81, 1, t / 3 % 4);
        }
        if (h.cursor < 2) {
            int x = m + spread - 5 + wave(t, 95, small ? 5 : 12);
            if (h.cursor == 1) {
                int tip = m - spread + 34;
                for (int i = 0; i < 10; i++) a.bead(c, t % 64 > 30 ? 1 : 0,
                        tip + i * (x - tip) / 10, drop + 81 - 2 * i, 4);
                a.icon(c, 12, small ? m - 30 : m - 91, small ? 129 : 74, a.flip);
            }
            a.guest(c, h.cursor, t / 10 % 2, x, drop + 64 + wave(t, 48, 3), small ? 48 : 64, a.plain);
        } else if (h.cursor == 2) room.volley.lesson(c, m, t, small);
        else {
            a.object(c, 2, m + spread + 2, drop + 72);
            a.icon(c, 19, m + spread + 16, drop + 56);
        }
        int w = small ? Math.min(268, c.width() - 124) : 268;
        l.words(lessons[h.cursor], w).paragraph(c, m - w / 2, small ? 31 : 101, w, small ? 83 : 77, l.normal);
        SceneMenuChrome.dots(c, m, small ? 191 : 182, help.length, h.cursor);
        footer(c, "ui.more");
    }

    void panel(SceneCanvas c, int x, int y, int w, int height) {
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

    void header(SceneCanvas c, String id, int x, int y, int w) {
        c.fill(x - w / 2, y + 9, w, 1, HEAD);
        centre(c, id, x, y, w - 8, l.gold);
    }

    void centre(SceneCanvas c, String id, int x, int y, int w, SceneDraw style) {
        l.words(id).centre(c, x, y, w, style);
    }

    void choice(SceneCanvas c, String label, int i, MenuLayout.Rows rows) {
        int x = rows.x(), y = rows.y(i), w = rows.width();
        boolean selected = h.cursor == i;
        if (selected) {
            SceneMenuChrome.focus(c, x - w / 2, y - 8, w, 16);
            a.icon(c, 15, x - w / 2 + 8 + wave(h.tick, 29, 1), y);
        }
        Lettering.Words words = l.words(label);
        int shift = Math.clamp((words.image().width() - w + 29) / 2, 0, 4);
        words.centre(c, x + shift, y, w - 21, selected ? l.gold : l.normal);
    }

    void footer(SceneCanvas c, String id) {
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
