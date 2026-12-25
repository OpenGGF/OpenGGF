package starpost.festivals;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import java.util.ArrayList;
import java.util.List;
import starpost.core.Game;
import starpost.core.Item;
import starpost.core.Kind;
import starpost.scene.Screen;
import starpost.scene.Sfx;
import starpost.scene.Shell;
import starpost.ui.Text;

/**
 * The grange display at the Valley Fair (an overlay): nine places on a plank table to fill from
 * the farmer's monitors (the goods are only shown, and stay the farmer's), then the judge. Up,
 * down, left and right move between the places and the two buttons under them.
 */
final class GrangeScreen implements Screen {
    private final FairScreen fair;
    private int cursor;

    GrangeScreen(FairScreen fair) {
        this.fair = fair;
        while (fair.display.size() < Fair.DISPLAY_SLOTS) {
            fair.display.add(null);
        }
    }

    @Override
    public boolean overlay() {
        return true;
    }

    @Override
    public void update(Shell shell) {
        var in = shell.in;
        if (in.back) {
            shell.pop();
            return;
        }
        if (cursor < Fair.DISPLAY_SLOTS) {
            if (in.leftPressed && cursor % 3 > 0) {
                cursor--;
            } else if (in.rightPressed) {
                cursor = cursor % 3 < 2 ? cursor + 1 : Fair.DISPLAY_SLOTS;     // past the table: the buttons
            } else if (in.upPressed && cursor >= 3) {
                cursor -= 3;
            } else if (in.downPressed) {
                cursor = cursor + 3 < Fair.DISPLAY_SLOTS ? cursor + 3 : Fair.DISPLAY_SLOTS;
            }
        } else if (in.upPressed) {
            cursor = cursor == Fair.DISPLAY_SLOTS ? 7 : Fair.DISPLAY_SLOTS;
        } else if (in.downPressed && cursor == Fair.DISPLAY_SLOTS) {
            cursor = Fair.DISPLAY_SLOTS + 1;
        } else if (in.leftPressed) {
            cursor = 5;                                                      // back to the table's right edge
        }
        if (!in.confirm) {
            return;
        }
        if (cursor == Fair.DISPLAY_SLOTS) {
            shell.pop();
            if (fair.display.stream().allMatch(java.util.Objects::isNull)) {
                // The fair ends with the judging, so an empty table is how a farmer with nothing
                // to show goes home (otherwise the fair could never end).
                shell.push(new Ask(shell.t("fest.grange.ask_empty"), fair::callJudge));
                return;
            }
            fair.callJudge();
        } else if (cursor == Fair.DISPLAY_SLOTS + 1) {
            shell.pop();
        } else {
            choose(shell);
        }
    }

    /** Picks what goes in the chosen place (or clears it). */
    private void choose(Shell shell) {
        Game game = shell.game;
        var m = shell.messages();
        List<String> ids = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        List<Item> icons = new ArrayList<>();
        for (int i = 0; i < game.inventory.size(); i++) {
            String id = game.inventory.id(i);
            if (id == null || ids.contains(id) || !Fair.displayable(game.item(id))) {
                continue;
            }
            int shown = 0;
            for (String d : fair.display) {
                if (id.equals(d)) {
                    shown++;
                }
            }
            if (shown < game.inventory.total(id) || id.equals(fair.display.get(cursor))) {
                ids.add(id);
                labels.add(starpost.core.Msg.itemName(m, game.item(id)));
                icons.add(game.item(id));
            }
        }
        labels.add(shell.t("fest.grange.empty_slot"));
        icons.add(null);
        int slot = cursor;
        shell.push(new Choose(shell.t("fest.grange.what_goes"), labels, icons, i -> {
            if (i < 0) {
                return;
            }
            String id = i < ids.size() ? ids.get(i) : null;
            fair.display.set(slot, id);
            if (id != null && Fair.robomart(id)) {
                fair.captionKey("robotnik", "fest.grange.robo_cola");
            }
            shell.sfx(id == null ? Sfx.SWITCH : Sfx.GRAB);
        }));
    }

    /**
     * The booth: the plank table of nine places on the left, the judge's buttons and the chosen
     * good's name on the right, and the judging's rule underneath.
     */
    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        Game game = shell.game;
        int w = 360, h = 168, x = (canvas.width() - w) / 2, y = 30;
        FestivalScreen.solidPanel(canvas, x, y, w, h);
        Text.shadow(canvas, shell.t("fest.fair.menu.grange"), x + 10, y + 8, Text.YELLOW);
        java.util.Set<Kind> seen = new java.util.HashSet<>();
        for (String d : fair.display) {
            if (d != null) {
                seen.add(game.item(d).kind());
            }
        }
        Text.right(canvas, shell.t("fest.grange.kinds", java.util.Map.of("count", seen.size())), x + w - 10, y + 8, Text.WHITE);
        // The plank table: three rows of three places.
        int tx = x + 18, ty = y + 32;
        canvas.fill(tx - 8, ty - 6, 160, 96, 0xFF924900);
        canvas.fill(tx - 8, ty - 6, 160, 3, 0xFFDB9249);
        canvas.fill(tx - 8, ty + 87, 160, 3, 0xFF6D2400);
        for (int i = 0; i < Fair.DISPLAY_SLOTS; i++) {
            int sx = tx + i % 3 * 48, sy = ty + i / 3 * 30;
            canvas.fill(sx, sy, 40, 24, i == cursor ? 0xFFFFDB00 : 0xFF6D2400);
            canvas.fill(sx + 1, sy + 1, 38, 22, 0xFF492400);
            String id = fair.display.get(i);
            if (id != null) {
                shell.art.icons.draw(canvas, game.item(id), sx + 12, sy + 4, SceneDraw.plain());
            }
        }
        // The buttons, and what the cursor is on.
        int bx = x + 186, by = ty + 2;
        boolean judge = cursor == Fair.DISPLAY_SLOTS, later = cursor == Fair.DISPLAY_SLOTS + 1;
        Text.shadow(canvas, (judge ? "> " : "  ") + shell.t("fest.fair.menu.judge"), bx, by, judge ? Text.YELLOW : Text.WHITE);
        Text.shadow(canvas, (later ? "> " : "  ") + shell.t("fest.not_yet"), bx, by + 14, later ? Text.YELLOW : Text.WHITE);
        String chosen = cursor < Fair.DISPLAY_SLOTS && fair.display.get(cursor) != null
                ? starpost.core.Msg.itemName(shell.messages(), game.item(fair.display.get(cursor)))
                : cursor < Fair.DISPLAY_SLOTS ? shell.t("fest.grange.hint.empty")
                : judge ? shell.t("fest.grange.hint.judge") : shell.t("fest.grange.hint.back");
        List<String> rows = Text.wrap(canvas, chosen, w - (bx - x) - 10, shell.langTag());
        int rPitch = Math.min(13, Text.lineHeight(canvas, rows));
        for (int i = 0; i < Math.min(3, rows.size()); i++) {
            Text.shadow(canvas, rows.get(i), bx, by + 40 + i * rPitch, Text.GREY);
        }
        List<String> rule = Text.wrap(canvas, shell.t("fest.grange.rule"), w - 20, shell.langTag());
        int rulePitch = Math.min(13, Text.lineHeight(canvas, rule));
        for (int i = 0; i < Math.min(2, rule.size()); i++) {
            Text.shadow(canvas, rule.get(i), x + 10, y + h - 30 + i * rulePitch, Text.GREY);
        }
    }
}
