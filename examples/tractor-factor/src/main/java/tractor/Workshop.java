package tractor;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.SceneMenuChrome;

import static com.openggf.mods.ui.MenuTheme.*;
import static tractor.TractorScene.HIT;

/** Screen-space menus and pit work. The tractor itself goes through the player's world draw. */
final class Workshop {
    private final String[] rows = {"Zone", "Act", "Route", "Parts"};
    private final String[] offences = {
            "Doing 90 in a field of 5.",
            "That is not a registered vegetable.", "That hay was a protected species.",
            "Two sugars in mine, cheers.", "Your exhaust just stung a bus.",
            "No dancing on the hard shoulder.", "Your horn has laid an egg.",
            "You've caused a traffic jam.", "That was my clean shirt.",
            "You're nicking all our wind.", "That hen isn't cleared for takeoff.",
            "Cows belong in a lower orbit.", "Airspace violation. Unlicensed ham."
    };
    private final Farmyard yard = new Farmyard();
    private final Marquee marquee = new Marquee();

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
        String prompt = keys.yes.isEmpty() ? "PRESS START" : "PRESS " + keys.yes;
        CompactFont.shadowed(c, prompt, mid - CompactFont.width(prompt, 2) / 2, 199, 2,
                tick / 32 % 2 == 0 ? GOLD : TEXT, 0xff932849);
    }

    void shed(SceneCanvas c, Controls keys, Itinerary tour, Tractor tractor, Crew crew, int tick, boolean saved) {
        SceneMenuChrome.page(c, "TRACTOR FACTOR");
        int w = c.width();
        yard.draw(c, 95, tick * 2, tick);
        if (tour.fields.isEmpty()) {
            SceneMenuChrome.notice(c, SceneMenuChrome.Tone.INFO,
                    "The shed is empty. Add a supported game on the title screen to start farming.",
                    MARGIN + 4, 116, w - 2 * MARGIN - 8);
            SceneMenuChrome.footer(c, keys.hints(false, null, "Back"));
            return;
        }
        var field = tour.current();
        if (tractor != null) {
            c.clip(0, HEADER_H, w, 105 - HEADER_H);
            c.draw(tractor.picture(), w / 2, 76, SceneDraw.plain());
            if (tick / 120 % 7 < 6) crew.visit(c, tick % 120, w / 2, 76, 1);
            c.unclip();
        }
        String count = tour.stops() == 1 ? "ONE ACT" : tour.stops() + " ACTS";
        CompactFont.draw(c, count, w - MARGIN - CompactFont.width(count, 1), 10, 1, CYAN);
        String[] values = {field.area(), field.entry().isEmpty() ? "Single act" : field.entry(),
                tour.mode.label, tour.manual ? "I pick the parts" : "Tails picks"};
        int x = Math.max(MARGIN + 3, (w - 360) / 2), width = w - 2 * x;
        for (int i = 0; i < rows.length; i++) {
            boolean selected = i == tour.cursor;
            int y = 109 + i * 19;
            if (selected) {
                SceneMenuChrome.focus(c, x, y, width, 15);
                if (i != 1 || !field.entry().isEmpty()) {
                    SceneMenuChrome.arrow(c, x + 70, y + 4, -1);
                    SceneMenuChrome.arrow(c, x + width - 12, y + 4, 1);
                }
            }
            NameFont.draw(c, rows[i], x + 9, y + 1, selected ? GOLD : MUTED);
            NameFont.draw(c, values[i], x + 82, y + 1, selected ? GOLD : TEXT);
            if (i == 0) {
                String label = field.game().shortName;
                int bx = x + width - 34;
                c.fill(bx - 14, y + 1, 28, 13, INK);
                CompactFont.draw(c, label, bx - CompactFont.width(label, 1) / 2, y + 4, 1, CYAN);
            }
        }
        centre(c, tractor == null ? "Check this game's media on the title screen."
                : tour.saveFailed ? "Could not save the last stop."
                : saved ? "Tour in progress. Drive to continue or start fresh."
                : tick / 240 % 2 == 0 ? "Five rings buy your first visit from Tails."
                : "Press Start to pause, retry or leave the field.", 187, tractor == null || tour.saveFailed ? RED : CYAN);
        SceneMenuChrome.footer(c, keys.hints(true, "Drive", "Back"));
    }

    void resume(SceneCanvas c, Controls keys, Itinerary tour, Itinerary.Bookmark bookmark, boolean resume) {
        int x = c.width() / 2 - 140;
        panel(c, x, 53, 280, 117);
        centre(c, "A tractor is still out in the field.", 61, GOLD);
        centre(c, bookmark.visited() + " of " + tour.stops() + " stops visited", 78, MUTED);
        SceneMenuChrome.focus(c, x + 8, resume ? 101 : 134, 264, 24);
        centre(c, "Continue / " + tour.fields.get(bookmark.position()).name(), 106, resume ? GOLD : TEXT);
        centre(c, "New / " + tour.current().name(), 139, resume ? TEXT : GOLD);
        SceneMenuChrome.footer(c, keys.hints(false, "Drive", "Back"));
    }

    void drive(SceneCanvas c, Controls keys, Itinerary tour, TractorRun run, Crew crew, int row) {
        var g = run.garage;
        run.drawVisit(c, crew);
        if (run.paused) {
            String[] actions = tour.stops() > 1
                    ? new String[]{"Resume", "Restart act", "Skip act", "Back to shed"}
                    : new String[]{"Resume", "Restart act", "Back to shed"};
            int x = c.width() / 2 - 114;
            panel(c, x, 42, 228, 136);
            centre(c, tour.current().name(), 50, GOLD);
            centre(c, "Stop " + (tour.visited + 1) + " of " + tour.stops() + "    /    " + tour.clears + " cleared", 65, MUTED);
            for (int i = 0; i < actions.length; i++) {
                int y = 87 + i * 21;
                if (row == i) SceneMenuChrome.focus(c, x + 12, y - 2, 204, 16);
                centre(c, actions[i], y, row == i ? GOLD : TEXT);
            }
            SceneMenuChrome.footer(c, keys.hints(false, "Select", "Resume"));
        } else if (g.choosing()) {
            choose(c, keys, g, run.tractor, run.screenY(c) >= c.height() / 2);
        } else {
            int x = c.width() - 91;
            c.fill(x, 8, 83, 19, 0xd0040e31);
            CompactFont.draw(c, "LV" + g.level(), x + 4, 11, 1, GOLD);
            String goal = g.installed() >= g.parts.size() ? "MAX" : g.waiting() ? "READY" :
                    g.collected() + "/" + g.parts.get(g.installed()).cost();
            CompactFont.draw(c, goal, x + 79 - CompactFont.width(goal, 1), 11, 1, TEXT);
            c.fill(x + 4, 21, 75, 2, FOCUS_FILL);
            int progress = g.progress(75);
            if (progress > 0) c.fill(x + 4, 21, progress, 2, GOLD);
            if (g.spares() != 0) CompactFont.outlined(c, "SPARE X" + g.spares(), x + 29, 30, 1, CYAN, INK);
            if (g.visiting()) {
                String item = g.time() < Garage.FIT ? "TAILS ON CALL" :
                        g.time() < Garage.THUMBS ? "LEVEL UP!" : g.part().name(g.cover());
                ribbon(c, item, 41, g.time() < Garage.FIT ? TEXT : GOLD);
            }
            if (g.circleBonus() > 0) {
                ribbon(c, "CROP CIRCLE +" + g.circleBonus(), g.visiting() ? 56 : 41, CYAN);
            }
        }
    }

    private static void ribbon(SceneCanvas c, String text, int y, int colour) {
        int width = CompactFont.width(text, 1) + 10;
        c.fill(c.width() - width - 8, y, width, 13, 0xe0051136);
        CompactFont.draw(c, text, c.width() - width - 3, y + 3, 1, colour);
    }

    private static void choose(SceneCanvas c, Controls keys, Garage g, Tractor tractor, boolean above) {
        int x = c.width() / 2 - 148;
        int y = above ? 6 : 109;
        panel(c, x, y, 296, 89);
        centre(c, "Tails brought two parts. Pick one.", y + 4, GOLD);
        for (int i = 0; i < 2; i++) {
            boolean cover = i != 0;
            int left = x + 8 + 142 * i;
            if (g.cover() == cover) SceneMenuChrome.focus(c, left, y + 21, 138, 60);
            c.draw(tractor.part(g.slot(), cover), left + 69, y + 34, SceneDraw.plain());
            centredAt(c, g.part().name(cover), left + 69, y + 46, g.cover() == cover ? GOLD : TEXT);
            centredAt(c, cover ? "Shield or spare" : "+5 rings, +1 per 10", left + 69, y + 63, CYAN);
        }
        SceneMenuChrome.footer(c, keys.hints(true, "Fit", null));
    }

    void inspection(SceneCanvas c, Controls keys, Itinerary tour, TractorRun run, Crew crew, int tick, int elapsed) {
        SceneMenuChrome.page(c, "KNUCKLES' SAFETY INSPECTION");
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
        centre(c, tour.current().name() + " cleared", 155, GOLD);
        int offence = run.garage.installed() == 0 ? 0 : run.garage.installed() * 2 - (run.garage.cover() ? 0 : 1);
        centre(c, run.garage.visiting() ? "Tails insists on finishing the job."
                : t < 0 ? "Just a routine check. Hold still." : offences[offence], 173, TEXT);
        if (t >= 0) {
            int scale = t < 3 ? 4 : t < 6 ? 3 : 2;
            int w = CompactFont.width("FAILED", scale);
            int sx = c.width() / 2 - w / 2, sy = 46 + shake;
            c.fill(sx - 6, sy - 5, w + 12, 7 * scale + 10, 0xff941634);
            c.fill(sx - 4, sy - 3, w + 8, 1, TEXT);
            c.fill(sx - 4, sy + 7 * scale + 2, w + 8, 1, TEXT);
            CompactFont.draw(c, "FAILED", sx, sy, scale, TEXT);
            centre(c, "Tractor written off. Back to level 1.", 188, RED);
        }
        SceneMenuChrome.footer(c, keys.hints(false, t >= 36 ? "Continue" : null, "Shed"));
    }

    void report(SceneCanvas c, Controls keys, Itinerary tour, TractorScene.Page page, int tick) {
        SceneMenuChrome.page(c, "TRACTOR FACTOR");
        yard.draw(c, 92, 0, tick);
        if (page == TractorScene.Page.FINISHED) {
            centre(c, tour.clears == tour.stops() ? "Outstanding in your field." : "End of the furrow.", 115, GOLD);
            centre(c, tour.clears + " of " + tour.stops() + " cleared    /    " + tour.harvest + " rings harvested", 138, TEXT);
            centre(c, "Tractors written off by Knuckles    " + tour.clears, 156, CYAN);
            SceneMenuChrome.footer(c, keys.hints(false, "Shed", null));
        } else if (page == TractorScene.Page.FAILED) {
            centre(c, "Could not load " + tour.current().name(), 117, RED);
            centre(c, "Check the game on the title screen.", 139, TEXT);
            if (tour.stops() > 1) centre(c, "Left or right skips this stop.", 161, CYAN);
            SceneMenuChrome.footer(c, keys.hints(false, "Retry", "Shed"));
        } else {
            centre(c, "Next up", 118, GOLD);
            centre(c, tour.current().name(), 140, TEXT);
        }
    }

    private static void panel(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(0, 0, c.width(), c.height(), 0x6502081c);
        c.fill(x - 1, y - 1, w + 2, h + 2, INK);
        c.fill(x, y, w, h, HEAD);
        c.fill(x, y, w, 1, GOLD);
    }

    private static void centre(SceneCanvas c, String text, int y, int colour) {
        centredAt(c, text, c.width() / 2, y, colour);
    }

    private static void centredAt(SceneCanvas c, String text, int mid, int y, int colour) {
        NameFont.draw(c, text, mid - NameFont.width(text) / 2, y, colour);
    }
}
