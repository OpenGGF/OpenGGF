package openggf.bossrush;

import com.openggf.mods.ModMessages;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.SceneMenuChrome;

import java.util.List;
import java.util.Locale;
import java.util.Map;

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
        drawRestStop(canvas, stop, next, last, room, null);
    }

    /** Fit the route, split and remaining stock above the goal sign. */
    static void drawRestStop(LevelOverlayCanvas canvas, BossRushRestStop stop, BossRushEncounter next,
                             BossRushRun.Split last, RunHandle.StopView room, ModMessages messages) {
        // The level draws the 48-pixel sign behind the runner. Travel with its
        // right edge and show only complete lines between the HUD and the edge.
        int right = room.left() + SIGN_RIGHT;
        int hudEnd = canvas.hudOriginX() + HUD_CLEARANCE;
        if (right > canvas.width() || right <= hudEnd) return;

        String name = next.name().toUpperCase(Locale.ROOT) + " >";
        String nextWithLabel = BossRushText.msg(messages, "hud.rest_stop.next",
                Map.of("name", next.name().toUpperCase(Locale.ROOT)), "NEXT " + next.name().toUpperCase(Locale.ROOT) + " >");
        // Keep the whole name for the two longest finales, even at 320.
        // Choose once from the room width so scrolling cannot change the text.
        String destination = BossRushText.compactWidth(canvas, nextWithLabel) + 8 <= SIGN_RIGHT - HUD_CLEARANCE
                ? nextWithLabel : name;
        String split = BossRushText.msg(messages, "hud.rest_stop.last",
                Map.of("time", time(last.frames())), "LAST " + time(last.frames()));
        String stock = stop.usesSharedStock()
                ? BossRushText.msg(messages, "hud.rest_stop.stock",
                Map.of("rings", stop.stock().rings(), "shields", stop.stock().shields()),
                "STOCK " + stop.stock().rings() + "R " + stop.stock().shields() + "S") : "";
        int width = 8 + Math.max(BossRushText.compactWidth(canvas, destination),
                Math.max(BossRushText.compactWidth(canvas, split), BossRushText.compactWidth(canvas, stock)));
        int x = right - width;
        if (x < hudEnd) return;

        boolean compactAll = BossRushText.compactSafe(destination) && BossRushText.compactSafe(split)
                && (stock.isEmpty() || BossRushText.compactSafe(stock));
        int linePitch = compactAll ? 10 : Math.max(12, Math.max(BossRushText.compactHeight(destination),
                Math.max(BossRushText.compactHeight(split), BossRushText.compactHeight(stock))));
        // Even the highest mount leaves 40 pixels above its box when framed.
        // Keep four pixels clear of the top of the box as the camera settles.
        int lines = stock.isEmpty() ? 2 : 3;
        int height = compactAll ? (stock.isEmpty() ? 22 : 32) : lines * linePitch + 4;
        int y = Math.max(4, room.floorY() - 124 - height);
        canvas.fill(x, y, width, height, BODY);
        BossRushText.drawCompact(canvas, destination, x + 4, y + 3, GOLD);
        BossRushText.drawCompact(canvas, split, x + 4, y + 3 + linePitch, TEXT);
        if (!stock.isEmpty()) BossRushText.drawCompact(canvas, stock, x + 4, y + 3 + 2 * linePitch, CYAN);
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
        drawResults(canvas, result, previous, saved, selected, page, confirm, back, tally, null);
    }

    static void drawResults(SceneCanvas canvas, BossRushRun.Result result, BossRushRecords.Bests previous,
                            boolean saved, int selected, int page, String confirm, String back,
                            BossRushTally tally, ModMessages messages) {
        int pages = resultPages(result);
        String count = pages > 1 ? "    " + (page + 1) + "/" + pages : "";
        if (tally == null) {
            String title = result.cleared()
                    ? BossRushText.msg(messages, "results.title.clear", "BOSS RUSH CLEAR")
                    : BossRushText.msg(messages, "results.title.game_over", "BOSS RUSH  /  GAME OVER");
            SceneMenuChrome.page(canvas, title + count);
        } else {
            SceneMenuChrome.page(canvas, "");
            tally.drawHeading(canvas, count, messages);
        }
        int centre = canvas.width() / 2;
        int left = centre - RESULT_WIDTH / 2;
        int right = left + RESULT_WIDTH;
        // Divide unused row space evenly above and below the table.
        // A short last page keeps the first page's column and TOTAL positions.
        int rows = Math.min(result.splits().size(), SPLITS_PER_PAGE);
        int pitch = Math.min(16, SPLIT_HEIGHT / Math.max(1, rows));
        int headingY = HEADER_H + 9 + (SPLIT_HEIGHT - rows * pitch) / 2;
        String encounterCol = BossRushText.msg(messages, "results.col.encounter", "Encounter");
        String splitCol = BossRushText.msg(messages, "results.col.split", "Split");
        String comparison = BossRushText.msg(messages, "results.col.vs_best", "Vs. personal best");
        int comparisonW = BossRushText.nameWidth(canvas, comparison);
        int comparisonX = right - comparisonW;
        int comparisonCentre = comparisonX + comparisonW / 2;
        BossRushText.drawName(canvas, encounterCol, left, headingY, CYAN);
        BossRushText.drawName(canvas, splitCol, centre - BossRushText.nameWidth(canvas, splitCol) / 2, headingY, CYAN);
        BossRushText.drawName(canvas, comparison, comparisonX, headingY, CYAN);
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
            String totalLabel = BossRushText.msg(messages, "results.row.total", "Total");
            resultLine(canvas, left, splitRight, comparisonCentre, y + 2, totalLabel, result.totalFrames(), best, GOLD);
        }
        y += 21;
        String deathsLine = BossRushText.msg(messages, "results.stats.deaths_retries",
                Map.of("deaths", result.deaths(), "retries", result.retries()),
                "Deaths " + result.deaths() + "  /  Retries " + result.retries());
        BossRushText.drawName(canvas, deathsLine, left, y, TEXT);
        String stock = result.shield() == null
                ? BossRushText.msg(messages, "results.stats.rings_shield_no", Map.of("rings", result.rings()),
                "Rings " + result.rings() + "  /  Shield no")
                : BossRushText.msg(messages, "results.stats.rings_shield_yes", Map.of("rings", result.rings()),
                "Rings " + result.rings() + "  /  Shield yes");
        BossRushText.drawName(canvas, stock, right - BossRushText.nameWidth(canvas, stock), y, TEXT);
        if (!saved) {
            String warning = BossRushText.msg(messages, "results.save_failed", "Record save failed");
            BossRushText.drawName(canvas, warning, centre - BossRushText.nameWidth(canvas, warning) / 2,
                    RESULT_BUTTON_Y + 1, AMBER);
        }
        String retryLabel = BossRushText.msg(messages, "results.button.retry", "Retry run");
        String backLabel = BossRushText.msg(messages, "results.button.back", "Back");
        int retryW = Math.max(70, BossRushText.nameWidth(canvas, retryLabel) + 12);
        int backW = Math.max(70, BossRushText.nameWidth(canvas, backLabel) + 12);
        resultButton(canvas, retryLabel, left, RESULT_BUTTON_Y, retryW, selected == 0);
        resultButton(canvas, backLabel, right - backW, RESULT_BUTTON_Y, backW, selected == 1);
        var choose = SceneMenuChrome.hint(confirm, BossRushText.msg(messages, "hint.choose", "Choose"));
        var leave = SceneMenuChrome.hint(back, BossRushText.msg(messages, "hint.back", "Back"));
        var splitsHint = SceneMenuChrome.hint("UP/DOWN", BossRushText.msg(messages, "hint.splits", "Splits"));
        List<SceneMenuChrome.Hint> footerHints = pages > 1
                ? List.of(splitsHint, choose, leave)
                : List.of(choose, leave);
        int budget = canvas.width() - 2 * MARGIN;
        if (footerHints.size() > 2 && BossRushText.hintsWidth(canvas, footerHints) > budget) {
            footerHints = List.of(choose, leave);
        }
        BossRushText.footer(canvas, footerHints);
    }

    private static void resultLine(PixelCanvas canvas, int left, int splitRight, int comparisonCentre, int y,
                                   String label, int frames, int best, int colour) {
        String elapsed = time(frames);
        int timeX = splitRight - NameFont.width(elapsed);
        BossRushText.drawName(canvas, BossRushText.fitName(canvas, label, timeX - left - 6), left, y, colour);
        NameFont.draw(canvas, elapsed, timeX, y, colour);
        resultComparison(canvas, comparisonCentre, y, frames, best);
    }

    private static void resultComparison(PixelCanvas canvas, int centre, int y, int frames, int best) {
        String comparison = best >= 0 ? delta(frames, best) : "—";
        int x = best >= 0 ? centre + NameFont.width("+0:00.00") / 2 - NameFont.width(comparison)
                : centre - NameFont.width(comparison) / 2;
        NameFont.draw(canvas, comparison, x, y, best >= 0 && frames < best ? GREEN : MUTED);
    }

    private static void resultButton(PixelCanvas canvas, String label, int x, int y, int width, boolean selected) {
        if (selected) {
            SceneMenuChrome.focus(canvas, x, y, width, 16);
        }
        String fitted = BossRushText.fitName(canvas, label, width - 4);
        BossRushText.drawName(canvas, fitted, x + (width - BossRushText.nameWidth(canvas, fitted)) / 2, y + 1, TEXT);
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
