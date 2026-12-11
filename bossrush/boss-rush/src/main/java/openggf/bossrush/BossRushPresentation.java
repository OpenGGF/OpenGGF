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
    private static final int HUD_ROW_Y = 66;
    private static final int RESULT_PITCH = 13;

    private BossRushPresentation() { }

    static void drawSplits(LevelOverlayCanvas canvas, BossRushEncounter encounter, int split, int total,
                           BossRushRecords.Bests bests) {
        String first = hudLine(encounter.id(), split, bests.split(encounter));
        String second = hudLine("TOTAL", total, bests.total());
        int x = canvas.hudOriginX() + 12;
        int width = Math.max(CompactFont.width(first, 1), CompactFont.width(second, 1)) + 2 * PLATE_PAD;
        plate(canvas, x, HUD_ROW_Y, width, 24);
        CompactFont.draw(canvas, first, x + PLATE_PAD, HUD_ROW_Y + 4, 1, TEXT);
        CompactFont.draw(canvas, second, x + PLATE_PAD, HUD_ROW_Y + 14, 1, TEXT);
    }

    private static String hudLine(String label, int frames, int best) {
        String line = label + " " + time(frames);
        return best < 0 ? line : line + "  PB " + delta(frames, best);
    }

    static void drawRestStop(PixelCanvas canvas, BossRushRestStop stop, BossRushEncounter next,
                             List<BossRushRun.Split> splits, int rings, ShieldType shield) {
        var split = splits.get(stop.splitIndex());
        String splitText = split.encounter().id() + " " + time(split.frames());
        if (splits.size() > 1) {
            splitText = "< " + splitText + " >";
        }
        String info = "NEXT " + next.id() + "   R:" + rings + " SH:" + (shield == null ? "-" : "Y")
                + "   " + splitText;
        boolean shieldAvailable = stop.shieldAvailable(shield);
        boolean ringsAvailable = stop.ringsAvailable();
        String shieldText = shieldAvailable ? "Take shield" : stop.shieldTaken() ? "Shield taken" : "Shield held";
        String ringText = ringsAvailable ? "Take " + stop.ringGrant() + " rings" : "Rings taken";
        int actionsWidth = buttonWidth("Continue") + buttonWidth(shieldText) + buttonWidth(ringText) + 8;
        int width = Math.max(CompactFont.width(info, 1), actionsWidth) + 2 * PLATE_PAD;
        int x = canvas.width() - MARGIN - width;
        // Below the game's top HUD and status plates, clear of the runner and terrain.
        int y = 64;
        plate(canvas, x, y, width, 30);
        CompactFont.draw(canvas, info, x + PLATE_PAD, y + 4, 1, TEXT);
        x += PLATE_PAD;
        x += restButton(canvas, stop, BossRushRestStop.Choice.CONTINUE, "Continue", true, x, y + 13) + 4;
        x += restButton(canvas, stop, BossRushRestStop.Choice.SHIELD, shieldText, shieldAvailable, x, y + 13) + 4;
        restButton(canvas, stop, BossRushRestStop.Choice.RINGS, ringText, ringsAvailable, x, y + 13);
    }

    private static int buttonWidth(String label) {
        return NameFont.width(label) + 12;
    }

    private static int restButton(PixelCanvas canvas, BossRushRestStop stop, BossRushRestStop.Choice choice,
                                  String label, boolean enabled, int x, int y) {
        int width = buttonWidth(label);
        boolean selected = stop.selected() == choice;
        if (selected) {
            SceneMenuChrome.focus(canvas, x, y, width, 14);
        }
        NameFont.draw(canvas, label, x + 6, y, enabled ? TEXT : DIM);
        return width;
    }

    private static void plate(PixelCanvas canvas, int x, int y, int width, int height) {
        canvas.fill(x, y, width, height, BODY);
        SceneMenuChrome.outline(canvas, x, y, width, height, CAP_FACE);
    }

    static void drawResults(SceneCanvas canvas, BossRushRun.Result result, BossRushRecords.Bests previous,
                            boolean saved, int selected, List<SceneMenuChrome.Hint> hints) {
        SceneMenuChrome.page(canvas, result.cleared() ? "BOSS RUSH CLEAR" : "BOSS RUSH  /  GAME OVER");
        int left = canvas.width() / 2 - 136;
        int right = left + 272;
        int timeX = left + 92;
        int deltaX = left + 170;
        NameFont.draw(canvas, "Encounter", left, BODY_TOP, MUTED);
        NameFont.draw(canvas, "Split", timeX, BODY_TOP, MUTED);
        NameFont.draw(canvas, "Vs. personal best", deltaX, BODY_TOP, MUTED);
        int y = BODY_TOP + RESULT_PITCH;
        for (var split : result.splits()) {
            resultLine(canvas, left, timeX, deltaX, y, split.encounter().id(), split.frames(),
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
        SceneMenuChrome.footer(canvas, hints);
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
        return (frames < best ? "-" : "+") + time(Math.abs(frames - best));
    }

    private static String time(int frames) {
        long hundredths = frames * 100L / 60;
        return String.format(Locale.ROOT, "%d:%02d.%02d",
                hundredths / 6000, hundredths / 100 % 60, hundredths % 100);
    }
}
