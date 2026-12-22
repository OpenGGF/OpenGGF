package tractor;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.ui.SceneMenuChrome;

import java.util.List;
import java.util.Map;

import static com.openggf.mods.ui.MenuTheme.*;
import static tractor.TractorScene.HIT;

/** Screen-space menus and pit work. The tractor itself goes through the player's world draw. */
final class Workshop {
    /** Pixels a row label of the shed and a part's name can take. */
    static final int LABEL = 58, PART = 132;
    private static final int LINE = 16;
    private final String[] rows = {"shed.zone", "shed.act", "shed.route", "shed.parts"};
    private final String[] tourMenu = {"pause.resume", "pause.restart", "pause.skip", "pause.exit"};
    private final String[] actMenu = {"pause.resume", "pause.restart", "pause.exit"};
    private final String[] words = {"hud.nitro", "hud.release", "hud.ready", "hud.maximum", "hud.call"};
    private final ModMessages messages;
    private final Farmyard yard = new Farmyard();
    private final Marquee marquee = new Marquee();

    Workshop(ModMessages messages) {
        this.messages = messages;
    }

    void title(SceneCanvas c, Controls keys, Tractor tractor, int tick) {
        int mid = c.width() / 2;
        c.clear(0x161234);
        yard.draw(c, 179, tick * 3, tick);
        marquee.draw(c, tick);
        int arrival = Math.max(0, 49 - tick);
        int x = mid - arrival * arrival * (mid + 84) / (49 * 49);
        if (tractor != null) {
            c.fill(x - 44, 178, 90, 3, 0xff824431);
            c.draw(tractor.picture(), x, 141, SceneDraw.plain().withScale(2));
        }
        String prompt = keys.yes.isEmpty() ? messages.text("title.start")
                : messages.text("title.press", Map.of("key", keys.yes));
        var sign = Lettering.sign(c, prompt);
        int scale = sign.height() > 13 || sign.width() * 2 + 2 * MARGIN > c.width() ? 1 : 2;
        int left = mid - sign.width() * scale / 2, top = 206 - 7 * scale / 2;
        sign.draw(c, left + scale, top + scale, scale, 0xff932849);
        sign.draw(c, left, top, scale, tick / 32 % 2 == 0 ? GOLD : TEXT);
    }

    void shed(SceneCanvas c, Controls keys, Itinerary tour, Tractor tractor, Crew crew, int tick, boolean saved) {
        SceneMenuChrome.page(c, messages.text("title.name"));
        int w = c.width();
        yard.draw(c, 95, tick * 2, tick);
        if (tour.fields.isEmpty()) {
            SceneMenuChrome.notice(c, SceneMenuChrome.Tone.INFO,
                    messages.text("shed.empty"),
                    MARGIN + 4, 116, w - 2 * MARGIN - 8);
            SceneMenuChrome.footer(c, keys.hints(messages, false, null, "action.back"));
            return;
        }
        var field = tour.current();
        if (tractor != null) {
            c.clip(0, HEADER_H, w, 105 - HEADER_H);
            c.draw(tractor.picture(), w / 2, 76, SceneDraw.plain());
            if (tick / 120 % 7 < 6) crew.visit(c, tick % 120, w / 2, 76, 1);
            c.unclip();
        }
        var count = Lettering.sign(c, tour.stops() == 1 ? messages.text("shed.one")
                : messages.text("shed.total", Map.of("count", tour.stops())));
        count.draw(c, w - MARGIN - count.width(), 10, CYAN);
        String[] values = {messages.text(field.area()), field.entry(messages), messages.text(tour.mode.labelKey),
                messages.text(tour.manual ? "shed.manual" : "shed.auto")};
        int x = Math.max(MARGIN + 3, (w - 360) / 2), width = w - 2 * x;
        for (int i = 0; i < rows.length; i++) {
            boolean selected = i == tour.cursor;
            int y = 109 + i * 19;
            if (selected) {
                SceneMenuChrome.focus(c, x, y, width, 15);
                if (i != 1 || field.numbered()) {
                    SceneMenuChrome.arrow(c, x + 70, y + 4, -1);
                    SceneMenuChrome.arrow(c, x + width - 12, y + 4, 1);
                }
            }
            Lettering.line(c, messages.text(rows[i])).fit(c, LABEL).draw(c, x + 9, y + 4, selected ? GOLD : MUTED);
            int available = width - 82 - (i == 0 ? 50 : 15);
            Lettering.line(c, values[i]).fit(c, available).draw(c, x + 82, y + 4, selected ? GOLD : TEXT);
            if (i == 0) {
                var label = Lettering.sign(c, messages.text("badge." + field.game().code));
                int bx = x + width - 34;
                c.fill(bx - 14, y + 1, 28, 13, INK);
                label.draw(c, bx - label.width() / 2, y + 4, CYAN);
            }
        }
        String tip = tractor == null ? "shed.media" : tour.saveFailed ? "shed.save_failed"
                : saved ? "shed.bookmark" : switch (tick / 240 % 3) {
                    case 0 -> "shed.nitro";
                    case 1 -> "shed.first";
                    default -> "shed.pause";
                };
        centre(c, tip.equals("shed.nitro") ? nitroTip(keys) : messages.text(tip), 187,
                tractor == null || tour.saveFailed ? RED : CYAN);
        SceneMenuChrome.footer(c, keys.hints(messages, true, "action.drive", "action.back"));
    }

    void resume(SceneCanvas c, Controls keys, Itinerary tour, Itinerary.Bookmark bookmark, boolean resume) {
        String last = tour.fields.get(bookmark.position()).name(messages);
        var older = Lettering.lines(c, messages.text("resume.continue", Map.of("field", last)), 258);
        var newer = Lettering.lines(c, messages.text("resume.new", Map.of("field", tour.current().name(messages))), 258);
        int x = c.width() / 2 - 140, y = 53 - (extra(older) + extra(newer)) / 2;
        panel(c, x, y, 280, 117 + extra(older) + extra(newer));
        centre(c, messages.text("resume.title"), y + 8, GOLD);
        centre(c, messages.text("resume.stops", Map.of("visited", bookmark.visited(), "total", tour.stops())),
                y + 25, MUTED);
        int second = y + 86 + extra(older);
        SceneMenuChrome.focus(c, x + 8, resume ? y + 48 : second - 5, 264, 24 + extra(resume ? older : newer));
        centre(c, older, y + 53, resume ? GOLD : TEXT);
        centre(c, newer, second, resume ? TEXT : GOLD);
        SceneMenuChrome.footer(c, keys.hints(messages, false, "action.drive", "action.back"));
    }

    void drive(SceneCanvas c, Controls keys, Itinerary tour, TractorRun run, Crew crew, int row) {
        var g = run.garage;
        run.scrap.draw(c, run.handle.viewport(), crew);
        run.drawVisit(c, crew);
        if (run.paused) {
            String[] actions = tour.stops() > 1 ? tourMenu : actMenu;
            int x = c.width() / 2 - 114;
            var name = Lettering.lines(c, tour.current().name(messages), 216);
            panel(c, x, 42 - extra(name), 228, 136 + extra(name));
            centre(c, name, 50 - extra(name), GOLD);
            centre(c, messages.text("pause.status", Map.of("stop", tour.visited + 1, "total", tour.stops(),
                    "clears", tour.clears)), 65, MUTED);
            for (int i = 0; i < actions.length; i++) {
                int y = 87 + i * 21;
                if (row == i) SceneMenuChrome.focus(c, x + 12, y - 2, 204, 16);
                centre(c, messages.text(actions[i]), y, row == i ? GOLD : TEXT);
            }
            centre(c, nitroTip(keys), 185, CYAN);
            SceneMenuChrome.footer(c, keys.hints(messages, false, "action.select", "action.resume"));
        } else if (g.choosing()) {
            choose(c, keys, g, run.tractor, run.screenY(c) >= c.height() / 2);
        } else {
            gauge(c, keys, g);
        }
    }

    private String nitroTip(Controls keys) {
        return messages.text("shed.nitro", Map.of("key", keys.boostLabel));
    }

    private void gauge(SceneCanvas c, Controls keys, Garage g) {
        // A language may need taller or longer words than the signwriter's, the same in every state.
        int extra = 0;
        for (String word : words) extra = Math.max(extra, sign(c, word).height() - 9);
        int top = Lettering.sign(c, messages.text("hud.level", Map.of("level", g.parts.size() + 1))).width()
                + Math.max(sign(c, "hud.maximum").width(), sign(c, "hud.ready").width());
        int bottom = Lettering.sign(c, keys.boostLabel).width() + 4
                + Math.max(sign(c, "hud.nitro").width(), sign(c, "hud.release").width());
        int room = Math.max(75, Math.max(top, bottom) + 4);
        int x = c.width() - 16 - room, drop = extra / 2;
        c.fill(x, 8, room + 8, 31 + 2 * extra, 0xd0040e31);
        Lettering.sign(c, messages.text("hud.level", Map.of("level", g.level()))).draw(c, x + 4, 11 + drop, GOLD);
        var goal = g.installed() >= g.parts.size() ? sign(c, "hud.maximum") : g.waiting() ? sign(c, "hud.ready")
                : Lettering.sign(c, messages.text("hud.progress", Map.of("rings", g.collected(),
                        "goal", g.parts.get(g.installed()).cost())));
        goal.draw(c, x + 4 + room - goal.width(), 11 + drop, TEXT);
        c.fill(x + 4, 21 + extra, room, 2, FOCUS_FILL);
        int progress = g.progress(room);
        if (progress > 0) c.fill(x + 4, 21 + extra, progress, 2, GOLD);
        tank(c, x + 4, 25 + extra + drop, room, 34 + 2 * extra, keys, g.nitro);
        int y = 41 + 2 * extra;
        if (g.spares() != 0) {
            ribbon(c, messages.text("hud.spares", Map.of("count", g.spares())), y, extra, CYAN);
            y += 15 + extra;
        }
        if (g.visiting()) {
            String item = g.time() < Garage.FIT ? "hud.call"
                    : g.time() < Garage.THUMBS ? "hud.upgrade" : "part." + g.part().key(g.cover());
            ribbon(c, messages.text(item), y, extra, g.time() < Garage.FIT ? TEXT : GOLD);
            y += 15 + extra;
        }
        if (g.circleBonus() > 0) {
            ribbon(c, messages.text("hud.circle", Map.of("bonus", g.circleBonus())), y, extra, CYAN);
        }
    }

    private void tank(SceneCanvas c, int x, int y, int room, int bar, Controls keys, Nitro tank) {
        int colour = tank.active() ? GOLD : tank.lift() ? RED : CYAN;
        sign(c, tank.lift() ? "hud.release" : "hud.nitro").draw(c, x, y, colour);
        var key = Lettering.sign(c, keys.boostLabel);
        c.fill(x + room - 4 - key.width(), y - 1, key.width() + 4, 9, colour);
        key.draw(c, x + room - 2 - key.width(), y, INK);
        c.fill(x, bar, room, 2, FOCUS_FILL);
        int fill = tank.fuel() * room / Nitro.CAPACITY;
        if (fill > 0) c.fill(x, bar, fill, 2, colour);
        for (int i = 1; i < 5; i++) c.fill(x + room * i / 5 - 1, bar, 1, 2, INK);
    }

    private Lettering sign(SceneCanvas c, String id) {
        return Lettering.sign(c, messages.text(id));
    }

    private static void ribbon(SceneCanvas c, String text, int y, int extra, int colour) {
        var sign = Lettering.sign(c, text);
        int width = sign.width() + 10;
        c.fill(c.width() - width - 8, y, width, 13 + extra, 0xe0051136);
        sign.draw(c, c.width() - width - 3, y + 3 + extra / 2, colour);
    }

    private void choose(SceneCanvas c, Controls keys, Garage g, Tractor tractor, boolean above) {
        int x = c.width() / 2 - 148;
        int y = above ? 6 : 109;
        panel(c, x, y, 296, 89);
        centre(c, messages.text("parts.question"), y + 4, GOLD);
        for (int i = 0; i < 2; i++) {
            boolean cover = i != 0;
            int left = x + 8 + 142 * i;
            if (g.cover() == cover) SceneMenuChrome.focus(c, left, y + 21, 138, 60);
            c.draw(tractor.part(g.slot(), cover), left + 69, y + 34, SceneDraw.plain());
            centre(c, messages.text("part." + g.part().key(cover)), left + 69, PART, y + 46,
                    g.cover() == cover ? GOLD : TEXT);
            centre(c, messages.text(cover ? "parts.shield" : "parts.harvest"), left + 69, PART, y + 63, CYAN);
        }
        SceneMenuChrome.footer(c, keys.hints(messages, true, "action.fit", null));
    }

    void inspection(SceneCanvas c, Controls keys, Itinerary tour, TractorRun run, Crew crew, int tick, int elapsed) {
        SceneMenuChrome.page(c, messages.text("inspection.title"));
        int t = elapsed - HIT;
        int floor = 140, x = c.width() / 2 - 24;
        yard.draw(c, floor, 0, tick);
        int shake = t >= 0 && t < 9 ? (t % 2 == 0 ? 2 : -2) : 0;
        c.draw(run.tractor.picture(), x + shake, floor - 19, SceneDraw.plain());
        if (run.garage.visiting()) {
            crew.visit(c, run.garage.time(), x, floor - 19, 1);
        } else if (elapsed > 0) {
            int glide = Math.max(0, -t - 16);
            int kx = x + (t < -6 || t > 8 ? 56 : 39) + glide * glide * c.width() / 2400;
            crew.inspect(c, kx, floor - 20 - glide, t);
            if (t >= 0) {
                yard.debris(c, x, floor, t);
                crew.eject(c, run.tractor, x, floor, t);
                if (t < 15) crew.sparks(c, x + 22, floor - 16, t);
            }
        }
        if (run.garage.choosing()) {
            choose(c, keys, run.garage, run.tractor, false);
            return;
        }
        centre(c, messages.text("inspection.cleared", Map.of("field", tour.current().name(messages))),
                c.width() / 2, c.width() - MARGIN, 155, GOLD);
        var g = run.garage;
        String verdict = g.visiting() ? "inspection.finish" : t < 0 ? "inspection.warning"
                : run.scrap.count() != 0 ? "verdict.spikes"
                : g.installed() == 0 ? "verdict.bare" : "verdict." + g.part().key(g.cover());
        centre(c, messages.text(verdict), 173, TEXT);
        if (t >= 0) {
            int scale = t < 3 ? 4 : t < 6 ? 3 : 2;
            var stamp = Lettering.sign(c, messages.text("inspection.failed"));
            while (scale > 1 && (stamp.width() * scale + 12 > c.width() || stamp.height() * scale > 70)) scale--;
            int w = stamp.width() * scale, h = stamp.height() * scale + 10;
            int sx = c.width() / 2 - w / 2, sy = Math.max(HEADER_H, 41 - stamp.above() * scale) + shake;
            c.fill(sx - 6, sy, w + 12, h, 0xff941634);
            c.fill(sx - 4, sy + 2, w + 8, 1, TEXT);
            c.fill(sx - 4, sy + h - 3, w + 8, 1, TEXT);
            stamp.draw(c, sx, sy + 5 + stamp.above() * scale, scale, TEXT);
            centre(c, messages.text("inspection.reset"), 188, RED);
        }
        SceneMenuChrome.footer(c, keys.hints(messages, false, t >= 36 ? "action.continue" : null, "action.shed"));
    }

    void report(SceneCanvas c, Controls keys, Itinerary tour, TractorScene.Page page, int tick) {
        SceneMenuChrome.page(c, messages.text("title.name"));
        yard.draw(c, 92, 0, tick);
        if (page == TractorScene.Page.FINISHED) {
            centre(c, messages.text(tour.clears == tour.stops() ? "report.perfect" : "report.finished"), 115, GOLD);
            centre(c, messages.text("report.total", Map.of("clears", tour.clears, "total", tour.stops(),
                    "rings", tour.harvest)), 138, TEXT);
            centre(c, messages.text("report.wrecks", Map.of("count", tour.clears)), 156, CYAN);
            SceneMenuChrome.footer(c, keys.hints(messages, false, "action.shed", null));
        } else if (page == TractorScene.Page.FAILED) {
            var failure = Lettering.lines(c, messages.text("report.failed",
                    Map.of("field", tour.current().name(messages))), c.width() - 2 * MARGIN);
            centre(c, failure, 117, RED);
            centre(c, messages.text("report.check"), 139 + extra(failure), TEXT);
            if (tour.stops() > 1) centre(c, messages.text("report.skip"), 161 + extra(failure), CYAN);
            SceneMenuChrome.footer(c, keys.hints(messages, false, "action.retry", "action.shed"));
        } else {
            centre(c, messages.text("report.next"), 118, GOLD);
            centre(c, tour.current().name(messages), 140, TEXT);
        }
    }

    private static void panel(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(0, 0, c.width(), c.height(), 0x6502081c);
        c.fill(x - 1, y - 1, w + 2, h + 2, INK);
        c.fill(x, y, w, h, HEAD);
        c.fill(x, y, w, 1, GOLD);
    }

    private static void centre(SceneCanvas c, String text, int y, int colour) {
        centre(c, text, c.width() / 2, c.width() - 2 * MARGIN, y, colour);
    }

    private static void centre(SceneCanvas c, List<Lettering> lines, int y, int colour) {
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            line.draw(c, (c.width() - line.width()) / 2, y + 3 + i * LINE, colour);
        }
    }

    /** Rows a text takes below its first line. */
    private static int extra(List<Lettering> lines) {
        return (lines.size() - 1) * LINE;
    }

    private static void centre(SceneCanvas c, String text, int mid, int room, int y, int colour) {
        var line = Lettering.line(c, text).fit(c, room);
        line.draw(c, mid - line.width() / 2, y + 3, colour);
    }
}
