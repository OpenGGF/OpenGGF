package openggf.bossrush;

import com.openggf.mods.run.RunHandle;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.SceneMenuChrome;

import java.util.List;
import java.util.Locale;

import static com.openggf.mods.ui.MenuTheme.*;

final class BossRushPresentation {
    private static final int PLATE_PAD = 5;
    private static final int HUD_ROW_Y = 25;
    private static final int RESULT_PITCH = NameFont.LINE_HEIGHT;
    private static final int SPLITS_PER_PAGE = 8;

    private BossRushPresentation() { }

    record HudRows(String split, String total) { }

    static HudRows liveRows(BossRushEncounter encounter, int split, int total,
                            BossRushRecords.Bests bests, BossRushRun.Split latest) {
        String first = targetLine(encounter.id(), split, bests.split(encounter));
        String completed = latest == null ? ""
                : comparison(latest.encounter().id(), latest.splitDelta()) + comparison("RUN", latest.totalDelta());
        String second = completed.isEmpty() ? targetLine("TOTAL", total, bests.total()) : "TOTAL " + time(total) + completed;
        return new HudRows(first, second);
    }

    static HudRows completedRows(BossRushRun.Split split) {
        return new HudRows(split.encounter().id() + " " + time(split.frames()) + comparison("PB", split.splitDelta()),
                "TOTAL " + time(split.totalFrames()) + comparison("RUN", split.totalDelta()));
    }

    /** The narrow post sits on the far bank. A runner stopped at a low
     * entrance must remain visible against its wall, even at the top of a jump.
     * Keep the wider direction sign below the walking surface. */
    static void drawSupport(PixelCanvas out, com.openggf.mods.run.RunHandle.RunwayJoin join) {
        if (join == null || join.x() < -24 || join.x() >= out.width() + 24) return;
        int x = join.x(), y = join.floorY();
        int height = out.height();
        out.fill(x - 3, 0, 18, height, INK);
        out.fill(x - 1, 0, 14, height, CAP_FACE);
        out.fill(x, 0, 2, height, CAP_EDGE);
        out.fill(x + 11, 0, 1, height, DIM);
        for (int row = Math.floorMod(y - 28, 24) - 24; row < height; row += 24) {
            out.fill(x - 1, row, 14, 2, INK);
            out.fill(x + 2, row + 2, 8, 22, HEAD);
            for (int k = 0; k < 4; k++) {
                out.fill(x + 2 + k * 2, row + 3 + k * 4, 2, 6, FOCUS_FILL);
                out.fill(x + 2 + k * 2, row + 3 + k * 4, 2, 3, DIM);
            }
            out.fill(x - 1, row + 2, 3, 2, DIM);
            out.fill(x + 10, row + 2, 3, 2, DIM);
        }
        out.fill(x - 14, y, 36, 34, INK);
        out.fill(x - 12, y + 2, 32, 30, FOCUS_FILL);
        out.fill(x - 10, y + 4, 28, 26, HEAD);
        out.fill(x - 9, y + 5, 26, 24, INK);
        for (int k = 0; k < 5; k++) {
            out.fill(x - 3 + k * 2, y + 7 + k * 2, 8, 2, GOLD);
            out.fill(x - 3 + k * 2, y + 25 - k * 2, 8, 2, AMBER);
        }
        for (int top = y; top <= y + 32; top += 32) {
            out.fill(x - 16, top, 40, 4, INK);
            out.fill(x - 14, top + 1, 36, 2, DIM);
            out.fill(x - 12, top + 1, 3, 2, TEXT);
            out.fill(x + 16, top + 1, 3, 2, TEXT);
        }
    }

    /** Keep a single run readout while the cartridge changes underneath it. */
    static void drawStatus(LevelOverlayCanvas canvas, int frames, int rings, int lives) {
        int y = 8;
        int x = canvas.hudOriginX() + 12;
        String clock = time(frames);
        String supplies = "RINGS " + rings + "  LIVES " + lives;
        int offset = PLATE_PAD + CompactFont.width(clock, 1) + 10;
        plate(canvas, x, y, offset + CompactFont.width(supplies, 1) + PLATE_PAD, 15);
        CompactFont.draw(canvas, clock, x + PLATE_PAD, y + 4, 1, GOLD);
        CompactFont.draw(canvas, supplies, x + offset, y + 4, 1, TEXT);
    }

    static void drawSplits(LevelOverlayCanvas canvas, HudRows rows) {
        int y = HUD_ROW_Y;
        int x = canvas.hudOriginX() + 12;
        int width = Math.max(CompactFont.width(rows.split(), 1), CompactFont.width(rows.total(), 1)) + 2 * PLATE_PAD;
        plate(canvas, x, y, width, 24);
        CompactFont.draw(canvas, rows.split(), x + PLATE_PAD, y + 4, 1, TEXT);
        CompactFont.draw(canvas, rows.total(), x + PLATE_PAD, y + 14, 1, TEXT);
    }

    private static String targetLine(String label, int frames, int best) {
        String line = label + " " + time(frames);
        return best < 0 ? line : line + "  PB " + time(best);
    }

    private static String comparison(String label, Long frames) {
        if (frames == null) return "";
        return "  " + label + " " + signedTime(frames);
    }

    private static final int BARK = 0xFF361C18;
    private static final int TIMBER = 0xFF884425;
    private static final int SAPWOOD = 0xFFE7A451;

    static void drawRestStop(LevelOverlayCanvas canvas, BossRushRestStop stop, BossRushEncounter next,
                             BossRushRun.Split last, RunHandle.StopView room) {
        // StopView already includes the widescreen inset and camera shake.
        int tip = room.left() + 307;
        if (tip < 0) return;
        String destination = next.name().toUpperCase(Locale.ROOT);
        String detail = "LAST " + time(last.frames());
        if (stop.usesSharedStock()) {
            detail += "  STOCK " + stop.stock().rings() + "R " + stop.stock().shields() + "S";
        }
        int nameWidth = CompactFont.width(destination, 1);
        int detailWidth = CompactFont.width(detail, 1);
        int width = Math.max(nameWidth, detailWidth) + 16;
        int x = tip - 12 - width;
        if (x >= canvas.width()) return;

        // Place the arrow just above the monitor row. The short post
        // travels with the ground and sits beyond the last box.
        int floor = room.floorY();
        int y = Math.max(1, floor - 152);
        int post = room.left() + BossRushRestStop.EXIT_X + 5;
        int top = y + 25;
        int height = floor - top;
        int distance = Math.abs(room.runnerX() - BossRushRestStop.EXIT_X);
        int alpha = Math.clamp((distance - 20) * 16, 0, 255);
        canvas.fill(post - 3, top, 7, height, alpha << 24 | (BARK & 0xFFFFFF));
        canvas.fill(post - 2, top, 4, height, alpha << 24 | (TIMBER & 0xFFFFFF));
        canvas.fill(post - 2, top, 1, height, alpha << 24 | (SAPWOOD & 0xFFFFFF));

        // Bevel the cut edges and step the point a pixel per row.
        canvas.fill(x, y, width, 25, BARK);
        canvas.fill(x + 1, y + 1, width - 1, 23, TIMBER);
        canvas.fill(x + 1, y + 1, width - 1, 2, SAPWOOD);
        canvas.fill(x + 1, y + 12, width - 1, 1, 0xFF63301D);
        canvas.fill(x + 1, y + 22, width - 1, 2, 0xFF572819);
        for (int i = 0; i <= 12; i++) {
            int edge = x + width + i;
            canvas.fill(edge, y + i, 1, 25 - 2 * i, BARK);
            if (i < 12) canvas.fill(edge, y + i + 1, 1, 23 - 2 * i, TIMBER);
            if (i < 12) canvas.fill(edge, y + i + 1, 1, 1, SAPWOOD);
        }
        for (int dy = 6; dy <= 16; dy += 10) {
            canvas.fill(x + 3, y + dy, 3, 3, BARK);
            canvas.fill(x + 3, y + dy, 2, 2, SAPWOOD);
        }
        CompactFont.draw(canvas, destination, x + (width - nameWidth) / 2, y + 4, 1, 0xFFFFF4CD);
        CompactFont.draw(canvas, detail, x + (width - detailWidth) / 2, y + 14, 1, 0xFFFFDC8A);
    }

    private static void plate(PixelCanvas canvas, int x, int y, int width, int height) {
        canvas.fill(x, y, width, height, BODY);
        SceneMenuChrome.outline(canvas, x, y, width, height, CAP_FACE);
    }

    static int resultPages(BossRushRun.Result result) {
        return Math.max(1, Math.ceilDiv(result.splits().size(), SPLITS_PER_PAGE));
    }

    static List<BossRushRun.Split> resultSplits(BossRushRun.Result result, int page) {
        int from = page * SPLITS_PER_PAGE;
        return result.splits().subList(from, Math.min(from + SPLITS_PER_PAGE, result.splits().size()));
    }

    static void drawResults(SceneCanvas canvas, BossRushRun.Result result, BossRushRecords.Bests previous,
                            boolean saved, int selected, int page, String confirm, String back) {
        int pages = resultPages(result);
        String title = result.cleared() ? "BOSS RUSH CLEAR" : "BOSS RUSH  /  GAME OVER";
        SceneMenuChrome.page(canvas, title + (pages > 1 ? "    " + (page + 1) + "/" + pages : ""));
        int left = canvas.width() / 2 - 136;
        int right = left + 272;
        int timeX = left + 92;
        int deltaX = left + 170;
        NameFont.draw(canvas, "Encounter", left, BODY_TOP, MUTED);
        NameFont.draw(canvas, "Split", timeX, BODY_TOP, MUTED);
        NameFont.draw(canvas, "Vs. personal best", deltaX, BODY_TOP, MUTED);
        int y = BODY_TOP + RESULT_PITCH;
        for (var split : resultSplits(result, page)) {
            String label = NameFont.fit(split.encounter().name(), timeX - left - 4);
            resultLine(canvas, left, timeX, deltaX, y, label, split.frames(),
                    previous.split(split.encounter()), TEXT);
            y += RESULT_PITCH;
        }
        canvas.fill(left, y + 1, right - left, 1, CAP_FACE);
        y += 4;
        resultLine(canvas, left, timeX, deltaX, y, "Total", result.totalFrames(),
                result.cleared() ? previous.total() : BossRushRecords.NO_BEST, GOLD);
        y += RESULT_PITCH;
        NameFont.draw(canvas, "Deaths " + result.deaths() + "  /  Retries " + result.retries(), left, y, TEXT);
        NameFont.draw(canvas, "Rings " + result.rings() + "  /  Shield " + (result.shield() == null ? "no" : "yes"),
                deltaX, y, TEXT);
        if (!saved) {
            NameFont.draw(canvas, "Record save failed", left + 90, 188, AMBER);
        }
        resultButton(canvas, "Retry run", left, 187, selected == 0);
        resultButton(canvas, "Back", right - 70, 187, selected == 1);
        var choose = SceneMenuChrome.hint(confirm, "Choose");
        var leave = SceneMenuChrome.hint(back, "Back");
        SceneMenuChrome.footer(canvas, pages > 1
                ? List.of(SceneMenuChrome.hint("UP/DOWN", "Splits"), choose, leave)
                : List.of(choose, leave));
    }

    private static void resultLine(PixelCanvas canvas, int left, int timeX, int deltaX, int y,
                                   String label, int frames, int best, int colour) {
        NameFont.draw(canvas, label, left, y, colour);
        NameFont.draw(canvas, time(frames), timeX, y, colour);
        String comparison = best >= 0 ? delta(frames, best) : "—";
        NameFont.draw(canvas, comparison, deltaX, y, best >= 0 && frames < best ? GREEN : MUTED);
    }

    private static void resultButton(PixelCanvas canvas, String label, int x, int y, boolean selected) {
        if (selected) {
            SceneMenuChrome.focus(canvas, x, y, 70, 16);
        }
        NameFont.draw(canvas, label, x + 8, y + 1, TEXT);
    }

    private static String delta(int frames, int best) {
        return signedTime((long) frames - best);
    }

    private static String signedTime(long frames) {
        return (frames < 0 ? "-" : "+") + time(Math.abs(frames));
    }

    private static String time(long frames) {
        long hundredths = frames * 100 / 60;
        return String.format(Locale.ROOT, "%d:%02d.%02d",
                hundredths / 6000, hundredths / 100 % 60, hundredths % 100);
    }
}
