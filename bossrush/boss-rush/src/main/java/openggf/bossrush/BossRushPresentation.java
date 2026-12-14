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
    private static final int RESULT_PITCH = NameFont.LINE_HEIGHT;
    private static final int SPLITS_PER_PAGE = 8;
    // Keep the name clear of the campaign HUD even with multi-digit minutes.
    private static final int HUD_CLEARANCE = 164;
    private static final int SIGN_RIGHT = BossRushRestStop.EXIT_X + 24;

    private BossRushPresentation() { }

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

    /** Fit the route, split and remaining stock above the goal sign. */
    static void drawRestStop(LevelOverlayCanvas canvas, BossRushRestStop stop, BossRushEncounter next,
                             BossRushRun.Split last, RunHandle.StopView room) {
        // The level draws the 48-pixel sign behind the runner. Travel with its
        // right edge and show only complete lines between the HUD and the edge.
        int right = room.left() + SIGN_RIGHT;
        int hudEnd = canvas.hudOriginX() + HUD_CLEARANCE;
        if (right > canvas.width() || right <= hudEnd) return;

        String name = next.name().toUpperCase(Locale.ROOT) + " >";
        // Keep the whole name for the two longest finales, even at 320.
        // Choose once from the room width so scrolling cannot change the text.
        String destination = CompactFont.width("NEXT " + name, 1) + 8 <= SIGN_RIGHT - HUD_CLEARANCE
                ? "NEXT " + name : name;
        String split = "LAST " + time(last.frames());
        String stock = stop.usesSharedStock()
                ? "STOCK " + stop.stock().rings() + "R " + stop.stock().shields() + "S" : "";
        int width = 8 + Math.max(CompactFont.width(destination, 1),
                Math.max(CompactFont.width(split, 1), CompactFont.width(stock, 1)));
        int x = right - width;
        if (x < hudEnd) return;

        // Even the highest mount leaves 40 pixels above its box when framed.
        // Keep four pixels clear of the top of the box as the camera settles.
        int height = stock.isEmpty() ? 22 : 32;
        int y = Math.max(4, room.floorY() - 124 - height);
        canvas.fill(x, y, width, height, BODY);
        CompactFont.draw(canvas, destination, x + 4, y + 3, 1, GOLD);
        CompactFont.draw(canvas, split, x + 4, y + 13, 1, TEXT);
        if (!stock.isEmpty()) CompactFont.draw(canvas, stock, x + 4, y + 23, 1, CYAN);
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
        drawResults(canvas, result, previous, saved, selected, page, confirm, back, null);
    }

    static void drawResults(SceneCanvas canvas, BossRushRun.Result result, BossRushRecords.Bests previous,
                            boolean saved, int selected, int page, String confirm, String back, BossRushTally tally) {
        int pages = resultPages(result);
        String count = pages > 1 ? "    " + (page + 1) + "/" + pages : "";
        if (tally == null) {
            String title = result.cleared() ? "BOSS RUSH CLEAR" : "BOSS RUSH  /  GAME OVER";
            SceneMenuChrome.page(canvas, title + count);
        } else {
            SceneMenuChrome.page(canvas, "");
            tally.drawHeading(canvas, count);
        }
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
        int best = result.cleared() ? previous.total() : BossRushRecords.NO_BEST;
        String elapsed = time(result.totalFrames());
        // Two four-pixel separators and eight pixels per digit, with room for the PB column.
        if (tally != null && (elapsed.length() - 1) * 8 <= deltaX - timeX - 4) {
            tally.drawTime(canvas, elapsed, left, timeX, y);
            resultComparison(canvas, deltaX, y + 1, result.totalFrames(), best);
            y += 16;
        } else {
            resultLine(canvas, left, timeX, deltaX, y, "Total", result.totalFrames(), best, GOLD);
            y += RESULT_PITCH;
        }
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
        resultComparison(canvas, deltaX, y, frames, best);
    }

    private static void resultComparison(PixelCanvas canvas, int deltaX, int y, int frames, int best) {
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
