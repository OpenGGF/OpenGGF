package tractor;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.SceneMenuChrome;

import java.util.Map;

import static com.openggf.mods.ui.MenuTheme.*;
import static tractor.TractorScene.HIT;

/** Screen-space menus and pit work. The tractor itself goes through the player's world draw. */
final class Workshop {
    private final String[] rows = {"shed.zone", "shed.act", "shed.route", "shed.parts"};
    private final String[] tourMenu = {"pause.resume", "pause.restart", "pause.skip", "pause.exit"};
    private final String[] actMenu = {"pause.resume", "pause.restart", "pause.exit"};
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
        CompactFont.shadowed(c, prompt, mid - CompactFont.width(prompt, 2) / 2, 199, 2,
                tick / 32 % 2 == 0 ? GOLD : TEXT, 0xff932849);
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
        String count = tour.stops() == 1 ? messages.text("shed.one")
                : messages.text("shed.total", Map.of("count", tour.stops()));
        CompactFont.draw(c, count, w - MARGIN - CompactFont.width(count, 1), 10, 1, CYAN);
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
            NameFont.draw(c, NameFont.fit(messages.text(rows[i]), 58), x + 9, y + 1, selected ? GOLD : MUTED);
            int available = width - 82 - (i == 0 ? 50 : 15);
            NameFont.draw(c, NameFont.fit(values[i], available), x + 82, y + 1, selected ? GOLD : TEXT);
            if (i == 0) {
                String label = messages.text("badge." + field.game().code);
                int bx = x + width - 34;
                c.fill(bx - 14, y + 1, 28, 13, INK);
                CompactFont.draw(c, label, bx - CompactFont.width(label, 1) / 2, y + 4, 1, CYAN);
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
        int x = c.width() / 2 - 140;
        panel(c, x, 53, 280, 117);
        centre(c, messages.text("resume.title"), 61, GOLD);
        centre(c, messages.text("resume.stops", Map.of("visited", bookmark.visited(), "total", tour.stops())),
                78, MUTED);
        SceneMenuChrome.focus(c, x + 8, resume ? 101 : 134, 264, 24);
        String last = tour.fields.get(bookmark.position()).name(messages);
        centre(c, NameFont.fit(messages.text("resume.continue", Map.of("field", last)), 258), 106,
                resume ? GOLD : TEXT);
        centre(c, NameFont.fit(messages.text("resume.new", Map.of("field", tour.current().name(messages))), 258),
                139, resume ? TEXT : GOLD);
        SceneMenuChrome.footer(c, keys.hints(messages, false, "action.drive", "action.back"));
    }

    void drive(SceneCanvas c, Controls keys, Itinerary tour, TractorRun run, Crew crew, int row) {
        var g = run.garage;
        run.scrap.draw(c, run.handle.viewport(), crew);
        run.drawVisit(c, crew);
        if (run.paused) {
            String[] actions = tour.stops() > 1 ? tourMenu : actMenu;
            int x = c.width() / 2 - 114;
            panel(c, x, 42, 228, 136);
            centre(c, NameFont.fit(tour.current().name(messages), 216), 50, GOLD);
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
            int x = c.width() - 91;
            c.fill(x, 8, 83, 31, 0xd0040e31);
            CompactFont.draw(c, messages.text("hud.level", Map.of("level", g.level())), x + 4, 11, 1, GOLD);
            String goal = g.installed() >= g.parts.size() ? messages.text("hud.maximum")
                    : g.waiting() ? messages.text("hud.ready")
                    : messages.text("hud.progress", Map.of("rings", g.collected(),
                            "goal", g.parts.get(g.installed()).cost()));
            CompactFont.draw(c, goal, x + 79 - CompactFont.width(goal, 1), 11, 1, TEXT);
            c.fill(x + 4, 21, 75, 2, FOCUS_FILL);
            int progress = g.progress(75);
            if (progress > 0) c.fill(x + 4, 21, progress, 2, GOLD);
            tank(c, x + 4, keys, g.nitro);
            int y = 41;
            if (g.spares() != 0) {
                ribbon(c, messages.text("hud.spares", Map.of("count", g.spares())), y, CYAN);
                y += 15;
            }
            if (g.visiting()) {
                String item = g.time() < Garage.FIT ? "hud.call"
                        : g.time() < Garage.THUMBS ? "hud.upgrade" : "part." + g.part().key(g.cover());
                ribbon(c, messages.text(item), y, g.time() < Garage.FIT ? TEXT : GOLD);
                y += 15;
            }
            if (g.circleBonus() > 0) {
                ribbon(c, messages.text("hud.circle", Map.of("bonus", g.circleBonus())), y, CYAN);
            }
        }
    }

    private String nitroTip(Controls keys) {
        return messages.text("shed.nitro", Map.of("key", keys.boostLabel));
    }

    private void tank(SceneCanvas c, int x, Controls keys, Nitro tank) {
        int colour = tank.active() ? GOLD : tank.lift() ? RED : CYAN;
        String label = messages.text(tank.lift() ? "hud.release" : "hud.nitro");
        CompactFont.draw(c, label, x, 25, 1, colour);
        int keyWidth = CompactFont.width(keys.boostLabel, 1);
        c.fill(x + 71 - keyWidth, 24, keyWidth + 4, 9, colour);
        CompactFont.draw(c, keys.boostLabel, x + 73 - keyWidth, 25, 1, INK);
        c.fill(x, 34, 75, 2, FOCUS_FILL);
        int fill = tank.fuel() * 75 / Nitro.CAPACITY;
        if (fill > 0) c.fill(x, 34, fill, 2, colour);
        for (int i = 1; i < 5; i++) c.fill(x + 15 * i - 1, 34, 1, 2, INK);
    }

    private static void ribbon(SceneCanvas c, String text, int y, int colour) {
        int width = CompactFont.width(text, 1) + 10;
        c.fill(c.width() - width - 8, y, width, 13, 0xe0051136);
        CompactFont.draw(c, text, c.width() - width - 3, y + 3, 1, colour);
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
            centredAt(c, NameFont.fit(messages.text("part." + g.part().key(cover)), 132),
                    left + 69, y + 46, g.cover() == cover ? GOLD : TEXT);
            centredAt(c, NameFont.fit(messages.text(cover ? "parts.shield" : "parts.harvest"), 132),
                    left + 69, y + 63, CYAN);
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
        centre(c, messages.text("inspection.cleared", Map.of("field", tour.current().name(messages))), 155, GOLD);
        var g = run.garage;
        String verdict = g.visiting() ? "inspection.finish" : t < 0 ? "inspection.warning"
                : run.scrap.count() != 0 ? "verdict.spikes"
                : g.installed() == 0 ? "verdict.bare" : "verdict." + g.part().key(g.cover());
        centre(c, messages.text(verdict), 173, TEXT);
        if (t >= 0) {
            int scale = t < 3 ? 4 : t < 6 ? 3 : 2;
            String stamp = messages.text("inspection.failed");
            while (scale > 1 && CompactFont.width(stamp, scale) + 12 > c.width()) scale--;
            int w = CompactFont.width(stamp, scale);
            int sx = c.width() / 2 - w / 2, sy = 46 + shake;
            c.fill(sx - 6, sy - 5, w + 12, 7 * scale + 10, 0xff941634);
            c.fill(sx - 4, sy - 3, w + 8, 1, TEXT);
            c.fill(sx - 4, sy + 7 * scale + 2, w + 8, 1, TEXT);
            CompactFont.draw(c, stamp, sx, sy, scale, TEXT);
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
            centre(c, messages.text("report.failed", Map.of("field", tour.current().name(messages))), 117, RED);
            centre(c, messages.text("report.check"), 139, TEXT);
            if (tour.stops() > 1) centre(c, messages.text("report.skip"), 161, CYAN);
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
        centredAt(c, NameFont.fit(text, c.width() - 16), c.width() / 2, y, colour);
    }

    private static void centredAt(SceneCanvas c, String text, int mid, int y, int colour) {
        NameFont.draw(c, text, mid - NameFont.width(text) / 2, y, colour);
    }
}
