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
    private static final int RESULT_WIDTH = 272;
    private static final int SPLIT_HEIGHT = 80;
    private static final int SPLITS_PER_PAGE = SPLIT_HEIGHT / NameFont.LINE_HEIGHT;
    private static final int RESULT_BUTTON_Y = FOOTER_Y - 18;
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
        int centre = canvas.width() / 2;
        int left = centre - RESULT_WIDTH / 2;
        int right = left + RESULT_WIDTH;
        // Divide unused row space evenly above and below the table.
        // A short last page keeps the first page's column and TOTAL positions.
        int rows = Math.min(result.splits().size(), SPLITS_PER_PAGE);
        int pitch = Math.min(16, SPLIT_HEIGHT / Math.max(1, rows));
        int headingY = HEADER_H + 9 + (SPLIT_HEIGHT - rows * pitch) / 2;
        String comparison = "Vs. personal best";
        int comparisonX = right - NameFont.width(comparison);
        int comparisonCentre = comparisonX + NameFont.width(comparison) / 2;
        NameFont.draw(canvas, "Encounter", left, headingY, CYAN);
        NameFont.draw(canvas, "Split", centre - NameFont.width("Split") / 2, headingY, CYAN);
        NameFont.draw(canvas, comparison, comparisonX, headingY, CYAN);
        canvas.fill(left, headingY + 14, RESULT_WIDTH, 1, CAP_FACE);

        // Centre the usual single-minute-digit times. Extra minutes grow to
        // the left so the decimal points stay aligned, even across pages.
        int splitRight = centre + NameFont.width("0:00.00") / 2;
        int firstY = headingY + 16;
        int rowY = firstY;
        for (var split : resultSplits(result, page)) {
            resultLine(canvas, left, splitRight, comparisonCentre, rowY, split.encounter().name(), split.frames(),
                    previous.split(split.encounter()), TEXT);
            rowY += pitch;
        }

        int best = result.cleared() ? previous.total() : BossRushRecords.NO_BEST;
        String elapsed = time(result.totalFrames());
        boolean nativeTime = tally != null && BossRushTally.timeWidth(elapsed) <= 76;
        // The band centres on the 16-pixel letters. Leave clearance above
        // it for the finishing cartridge's complete sprite, including the ball.
        int y = firstY + rows * pitch + 6 + Math.max(7, nativeTime ? tally.total().originY() : 0);
        canvas.fill(left - MARGIN, y - 4, RESULT_WIDTH + 2 * MARGIN, 24, HEAD);
        canvas.fill(left - MARGIN, y + 19, RESULT_WIDTH + 2 * MARGIN, 1, GOLD);
        if (nativeTime) {
            tally.drawTime(canvas, elapsed, left, centre, y);
            resultComparison(canvas, comparisonCentre, y + 2, result.totalFrames(), best);
        } else {
            resultLine(canvas, left, splitRight, comparisonCentre, y + 2, "Total", result.totalFrames(), best, GOLD);
        }
        y += 21;
        NameFont.draw(canvas, "Deaths " + result.deaths() + "  /  Retries " + result.retries(), left, y, TEXT);
        String stock = "Rings " + result.rings() + "  /  Shield " + (result.shield() == null ? "no" : "yes");
        NameFont.draw(canvas, stock, right - NameFont.width(stock), y, TEXT);
        if (!saved) {
            String warning = "Record save failed";
            NameFont.draw(canvas, warning, centre - NameFont.width(warning) / 2, RESULT_BUTTON_Y + 1, AMBER);
        }
        resultButton(canvas, "Retry run", left, RESULT_BUTTON_Y, selected == 0);
        resultButton(canvas, "Back", right - 70, RESULT_BUTTON_Y, selected == 1);
        var choose = SceneMenuChrome.hint(confirm, "Choose");
        var leave = SceneMenuChrome.hint(back, "Back");
        SceneMenuChrome.footer(canvas, pages > 1
                ? List.of(SceneMenuChrome.hint("UP/DOWN", "Splits"), choose, leave)
                : List.of(choose, leave));
    }

    private static void resultLine(PixelCanvas canvas, int left, int splitRight, int comparisonCentre, int y,
                                   String label, int frames, int best, int colour) {
        String elapsed = time(frames);
        int timeX = splitRight - NameFont.width(elapsed);
        NameFont.draw(canvas, NameFont.fit(label, timeX - left - 6), left, y, colour);
        NameFont.draw(canvas, elapsed, timeX, y, colour);
        resultComparison(canvas, comparisonCentre, y, frames, best);
    }

    private static void resultComparison(PixelCanvas canvas, int centre, int y, int frames, int best) {
        String comparison = best >= 0 ? delta(frames, best) : "—";
        int x = best >= 0 ? centre + NameFont.width("+0:00.00") / 2 - NameFont.width(comparison)
                : centre - NameFont.width(comparison) / 2;
        NameFont.draw(canvas, comparison, x, y, best >= 0 && frames < best ? GREEN : MUTED);
    }

    private static void resultButton(PixelCanvas canvas, String label, int x, int y, boolean selected) {
        if (selected) {
            SceneMenuChrome.focus(canvas, x, y, 70, 16);
        }
        NameFont.draw(canvas, label, x + (70 - NameFont.width(label)) / 2, y + 1, TEXT);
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
