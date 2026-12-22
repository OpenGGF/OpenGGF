package sonicbros.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import java.util.Map;
import sonicbros.sim.Pad;
import sonicbros.view.MatchView;
import sonicbros.view.StageBuilder;

/** The ten stages as live previews (and Random); confirm to fight. */
public final class StageScreen implements Screen {
    private static final int COLS = 4;
    private static final int CW = 88;
    private static final int CH = 44;
    private final Game g;
    private int cursor;
    private long t;

    public StageScreen(Game g) {
        this.g = g;
    }

    @Override public void enter() {
        cursor = g.lastStage >= 0 ? g.lastStage : 0;
        g.voice("ann-choose-stage");
    }

    private int count() { return g.stages.size() + 1; }

    @Override public void update() {
        t++;
        g.buildNextStage();
        int n = count();
        int before = cursor;
        if (g.controls.anyRepeated(Pad.LEFT)) cursor = (cursor + n - 1) % n;
        if (g.controls.anyRepeated(Pad.RIGHT)) cursor = (cursor + 1) % n;
        if (g.controls.anyRepeated(Pad.UP)) cursor = cursor - COLS >= 0 ? cursor - COLS : cursor;
        if (g.controls.anyRepeated(Pad.DOWN)) cursor = Math.min(n - 1, cursor + COLS);
        if (cursor != before) g.sfx(Game.SFX_MOVE);
        if (g.controls.anyBack()) { g.sfx(Game.SFX_BACK); g.go(new SelectScreen(g, null)); return; }
        if (g.controls.anyAccept()) {
            int stage = cursor == n - 1 ? (int) ((System.nanoTime() / 1000) % g.stages.size()) : cursor;
            if (cursor != n - 1) g.lastStage = cursor;
            g.sfx(Game.SFX_ACCEPT);
            if (cursor != n - 1) g.voice("ann-stage-" + new String[] {"aiz","hcz","mgz","cnz","icz","lbz","mhz","soz","ssz","dez"}[stage]);
            g.go(new BattleScreen(g, stage));
        }
    }

    private int cellX(int i) { return g.width() / 2 - COLS * (CW + 4) / 2 + (i % COLS) * (CW + 4) + 2; }

    /** The heading's top; the grid starts under its letters. */
    private static final int HEAD_Y = 4;

    /** Height of a stage name under its card. */
    private static final int NAME_H = 10;

    @Override public void draw(SceneCanvas c) {
        int w = g.width();
        ModMessages m = g.messages();
        g.menuBackground(c, 1);
        String heading = m.text("stage.heading");
        g.bigCentered(c, heading, 2, w / 2, HEAD_Y, 0xFFFFFFFF, 0xFFFF9040);
        int n = count();
        String sub = cursor == n - 1
                ? m.text("stage.random_subtitle")
                : m.text("stage.footer", Map.of(
                        "zone", g.stages.get(cursor).name(),
                        "subtitle", BrosMessages.stageSubtitle(m, cursor)));
        sub = BrosMessages.fitWidth(c, g.font, sub, w - 12);
        int sh = g.font.lineHeight(c, sub);
        int footY = g.height() - Math.max(12, sh + 1);
        // The grid starts under the heading's letters (its 2-pixel border clear by 2 pixels): at a fixed
        // y 29 the tiles covered the foot of the ROM card letters. Rows close up only as far as the last
        // row's names need to stay clear of the footer.
        int top = HEAD_Y + g.font.displayBottom(c, heading, 2, 0xFFFFFFFF, 0xFFFF9040) + 4;
        int rows = (n + COLS - 1) / COLS;
        int pitch = rows < 2 ? 0 : Math.min(CH + 13, (footY - 2 - NAME_H - 1 - CH - top) / (rows - 1));
        for (int i = 0; i < n; i++) {
            int x = cellX(i);
            int y = top + (i / COLS) * pitch;
            boolean sel = i == cursor;
            int border = sel ? ((t / 6) % 2 == 0 ? 0xFFFFFFFF : 0xFFFFE040) : 0xFF504060;
            c.fill(x - 2, y - 2, CW + 4, CH + 4, border);
            if (i == n - 1) {
                c.fill(x, y, CW, CH, 0xFF202040);
                g.bigCentered(c, "?", 4, x + CW / 2, y + 10, 0xFFFFFFFF, 0xFFA0A0FF);
            } else if (g.stageReady(i)) {
                StageBuilder.Built b = g.stage(i);
                c.clip(x, y, CW, CH);
                MatchView.preview(c, b, x, y, CW, CH, sel ? t : 0);
                c.unclip();
            } else {
                c.fill(x, y, CW, CH, 0xFF101020);
                g.textCentered(c, "...", x + CW / 2, y + CH / 2 - 5, 0x80FFFFFF);
            }
            String name = i == n - 1 ? m.text("common.random") : g.stages.get(i).name();
            if (g.font.width(c, name) > CW) {
                if (i != n - 1 && name.contains(" ")) name = name.split(" ")[0];
                else name = BrosMessages.fitWidth(c, g.font, name, CW);
            }
            g.textCentered(c, name, x + CW / 2, y + CH + 1, sel ? 0xFFFFE040 : 0xFFC0C0D0);
        }
        g.textCentered(c, sub, w / 2, footY, 0xFFFFFFFF);
    }

    @Override public String name() { return "stage"; }
}
