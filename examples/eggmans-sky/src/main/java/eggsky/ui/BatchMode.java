package eggsky.ui;

import com.openggf.mods.scene.SceneCanvas;
import eggsky.Game;
import eggsky.core.VoiceLine;
import eggsky.Mode;
import eggsky.core.Sound;
import eggsky.game.Production;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Explicit batch selection with a preview before any inventory mutation. */
public final class BatchMode implements Mode {
    private final Mode back;
    private final int output;
    private final int outCount;
    private final int[] inputs;
    private final int[] counts;
    private final boolean craft;
    private int row;
    private int maximum;
    private int age;

    public BatchMode(Mode back, int output, int outCount, int[] inputs, int[] counts, boolean craft) {
        this.back = back;
        this.output = output;
        this.outCount = outCount;
        this.inputs = inputs.clone();
        this.counts = counts.clone();
        this.craft = craft;
    }

    @Override public boolean live() { return false; }
    @Override public void enter(Game g) {
        maximum = Production.maximum(g.player, output, outCount, inputs, counts);
    }
    private int quantity() { return row == 0 ? 1 : row == 1 ? 5 : maximum; }

    @Override public void update(Game g) {
        age++;
        if (g.in.backPressed || g.in.menuPressed && !g.in.confirmPressed) {
            g.setMode(back);
            return;
        }
        int rows = craft ? 4 : 3;
        if (g.in.upRepeat || g.in.downRepeat) {
            row = Math.floorMod(row + (g.in.downRepeat ? 1 : -1), rows);
        }
        if (g.in.confirmPressed && age > 2) {
            if (row == 3) {
                g.player.pinned = g.player.pinned == output ? 0 : output;
                g.toast(g.player.pinned == 0 ? VoiceLine.OBJECTIVE_UNPINNED : VoiceLine.OBJECTIVE_PINNED,
                        g.t(g.player.pinned == 0 ? "menu.tech.unpinned" : "batch.pinned"), Ui.CYAN);
                g.setMode(back);
            } else if (Production.make(g.player, output, outCount, inputs, counts, quantity())) {
                g.toast(craft ? VoiceLine.CRAFTED : VoiceLine.REFINED,
                        g.t(craft ? "batch.crafted" : "batch.refined", Map.of(
                                "count", quantity() * outCount,
                                "item", g.catalog.name(g.messages(), output))), Ui.CYAN);
                g.sound.sfx(Sound.CLANK);
                g.setMode(back);
            } else {
                g.toast(VoiceLine.MATERIALS_MISSING, g.t("batch.failed"), Ui.RED);
                g.sound.sfx(Sound.ERROR);
            }
        }
    }

    /** Notifications replace the dialog's hint line, clear of its title and choices. */
    @Override public eggsky.ui.Toasts.Layout notices(Game g) {
        return eggsky.ui.Toasts.Layout.bottom(28, g.width - 28, 200);
    }

    @Override public void draw(Game g, SceneCanvas c) {
        back.draw(g, c);
        Ui.dim(c, 0xC0);
        Ui.panel(c, 28, 18, g.width - 56, 188);
        Font f = g.font;
        String title = g.t(craft ? "batch.title.craft" : "batch.title.refine",
                Map.of("item", g.catalog.name(g.messages(), output)));
        // Four choices always fit above the footer, however tall the script.
        int lh = Math.max(10, Math.min(14, f.lineHeight(title)));
        f.drawLevel(c, title, 38, 26, Ui.GOLD);
        int n = row == 3 ? 1 : quantity();
        int y = 28 + lh + 4;
        for (int i = 0; i < inputs.length; i++) {
            String line = g.catalog.name(g.messages(), inputs[i]) + " " + g.player.available(inputs[i]) + "/" + counts[i] * n;
            f.drawLevel(c, line, 38, y, g.player.available(inputs[i]) >= counts[i] * n ? Ui.WHITE : Ui.RED);
            y += Math.max(10, Math.min(14, f.lineHeight(line)));
        }
        String outLine = g.t("batch.output", Map.of("output", n * outCount, "max", maximum));
        f.drawLevel(c, outLine, 38, y + 2, Ui.CYAN);
        y += Math.max(12, Math.min(16, f.lineHeight(outLine) + 2));
        String noteLine = g.t("batch.reserved_note");
        f.drawLevel(c, noteLine, 38, y, Ui.DIM);
        y += Math.max(13, Math.min(18, f.lineHeight(noteLine) + 4));
        List<String> options = new ArrayList<>(List.of(
                g.t("batch.make_one"),
                g.t("batch.make_five"),
                g.t("batch.make_max", Map.of("max", maximum))));
        if (craft) {
            options.add(g.t(g.player.pinned == output ? "batch.unpin" : "batch.pin"));
        }
        String foot = g.t("batch.footer");
        int footY = 200 - f.lineHeight(foot);
        int optStep = Math.max(15, Math.min(f.lineHeight(options) + 3, (footY - y) / options.size()));
        for (int i = 0; i < options.size(); i++) {
            if (i == row) Ui.selection(c, 34, y + i * optStep - 2, g.width - 68, optStep - 2, g.ticks);
            f.drawLevel(c, options.get(i), 40, y + i * optStep, i == row ? Ui.WHITE : Ui.DIM);
        }
        f.draw(c, foot, 38, footY, Ui.GREY);
    }
}
