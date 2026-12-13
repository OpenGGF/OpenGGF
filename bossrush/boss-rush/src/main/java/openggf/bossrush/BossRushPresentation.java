package openggf.bossrush;

import com.openggf.game.ShieldType;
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
        int x = canvas.hudOriginX() + 12;
        String clock = time(frames);
        String supplies = "RINGS " + rings + "  LIVES " + lives;
        int offset = PLATE_PAD + CompactFont.width(clock, 1) + 10;
        plate(canvas, x, 8, offset + CompactFont.width(supplies, 1) + PLATE_PAD, 15);
        CompactFont.draw(canvas, clock, x + PLATE_PAD, 12, 1, GOLD);
        CompactFont.draw(canvas, supplies, x + offset, 12, 1, TEXT);
    }

    static void drawSplits(LevelOverlayCanvas canvas, HudRows rows) {
        int x = canvas.hudOriginX() + 12;
        int width = Math.max(CompactFont.width(rows.split(), 1), CompactFont.width(rows.total(), 1)) + 2 * PLATE_PAD;
        plate(canvas, x, HUD_ROW_Y, width, 24);
        CompactFont.draw(canvas, rows.split(), x + PLATE_PAD, HUD_ROW_Y + 4, 1, TEXT);
        CompactFont.draw(canvas, rows.total(), x + PLATE_PAD, HUD_ROW_Y + 14, 1, TEXT);
    }

    private static String targetLine(String label, int frames, int best) {
        String line = label + " " + time(frames);
        return best < 0 ? line : line + "  PB " + time(best);
    }

    private static String comparison(String label, Long frames) {
        if (frames == null) return "";
        return "  " + label + " " + signedTime(frames);
    }

    static void drawRestStop(PixelCanvas canvas, BossRushRestStop stop, BossRushEncounter next,
                             List<BossRushRun.Split> splits, int rings, ShieldType shield, int playerScreenY) {
        var split = splits.get(stop.splitIndex());
        String splitText = split.encounter().name() + " " + time(split.frames());
        if (split.splitDelta() != null) {
            splitText += " " + signedTime(split.splitDelta());
        }
        if (splits.size() > 1 && !stop.choosingElement(shield)) {
            splitText = "<" + splitText + ">";
        }
        String destination = "Next: " + next.name();
        String supplies;
        if (stop.usesSharedStock()) {
            var stock = stop.stock();
            supplies = "Stock: " + ringCount(stock.rings()) + ", " + stock.shields()
                    + (stock.shields() == 1 ? " shield" : " shields");
        } else {
            supplies = "Rings " + rings + " Shield: " + (shield == null ? "none" :
                    shield == ShieldType.BASIC ? "plain" : shieldName(shield));
        }
        String delta = split.totalDelta() == null ? "" : " Run " + signedTime(split.totalDelta());
        String info = destination + "  " + supplies + delta;
        boolean shieldAvailable = stop.shieldAvailable(shield);
        boolean ringsAvailable = stop.ringsAvailable();
        String shieldText = shieldName(stop.offeredShield());
        if (stop.choosingElement(shield)) shieldText = "<" + shieldText + ">";
        int grant = stop.ringGrant();
        String ringText = grant == 0 ? "Rings" : ringCount(grant);
        int actionsWidth = buttonWidth("Continue") + buttonWidth(shieldText) + buttonWidth(ringText) + 4;
        int width = Math.max(NameFont.width(info), NameFont.width(splitText) + 6 + actionsWidth) + 2 * PLATE_PAD;
        // A long arena name, PB deltas and the elemental picker can take four lines at 320.
        boolean stacked = width > canvas.width() - 2 * MARGIN;
        if (stacked) {
            width = Math.max(Math.max(NameFont.width(destination + delta), NameFont.width(supplies)),
                    Math.max(NameFont.width(splitText), actionsWidth)) + 2 * PLATE_PAD;
        }
        int x = canvas.width() - MARGIN - width;
        // Keep the inner edge of either lane clear of the runner's shield as the card grows.
        int height = stacked ? 61 : 31;
        int y = playerScreenY <= canvas.height() / 2 + 8 ? canvas.height() - 72 : 95 - height;
        plate(canvas, x, y, width, height);
        if (stacked) {
            NameFont.draw(canvas, destination + delta, x + PLATE_PAD, y + 1, TEXT);
            NameFont.draw(canvas, supplies, x + PLATE_PAD, y + 16, TEXT);
            y += 30;
        } else {
            NameFont.draw(canvas, info, x + PLATE_PAD, y + 1, TEXT);
        }
        NameFont.draw(canvas, splitText, x + PLATE_PAD, y + (stacked ? 1 : 16), TEXT);
        x += width - PLATE_PAD - actionsWidth;
        x += restButton(canvas, stop, BossRushRestStop.Choice.CONTINUE, "Continue", true, x, y + 15) + 2;
        x += restButton(canvas, stop, BossRushRestStop.Choice.SHIELD, shieldText, shieldAvailable, x, y + 15) + 2;
        restButton(canvas, stop, BossRushRestStop.Choice.RINGS, ringText, ringsAvailable, x, y + 15);
    }

    private static String shieldName(ShieldType shield) {
        return switch (shield) {
            case BASIC -> "Shield";
            case FIRE -> "Fire";
            case LIGHTNING -> "Lightning";
            case BUBBLE -> "Bubble";
        };
    }

    private static String ringCount(int rings) {
        return rings + (rings == 1 ? " ring" : " rings");
    }

    private static int buttonWidth(String label) {
        return NameFont.width(label) + 4;
    }

    private static int restButton(PixelCanvas canvas, BossRushRestStop stop, BossRushRestStop.Choice choice,
                                  String label, boolean enabled, int x, int y) {
        int width = buttonWidth(label);
        boolean selected = stop.selected() == choice;
        if (selected) {
            SceneMenuChrome.focus(canvas, x, y, width, 14);
        }
        NameFont.draw(canvas, label, x + 2, y, enabled ? TEXT : DIM);
        return width;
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
