package sonicbros.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import java.util.Map;
import sonicbros.sim.FighterDef;

/** Lifetime records: matches played and each fighter's picks, wins, KOs and falls. */
public final class RecordsScreen implements Screen {
    private final Game g;
    private long t;

    public RecordsScreen(Game g) {
        this.g = g;
    }

    @Override public void update() {
        t++;
        if (t > 10 && (g.controls.anyAccept() || g.controls.anyBack())) {
            g.sfx(Game.SFX_BACK);
            g.go(new MainMenu(g));
        }
    }

    @Override public void draw(SceneCanvas c) {
        int w = g.width();
        ModMessages m = g.messages();
        g.menuBackground(c, 0);
        g.bigCentered(c, m.text("records.heading"), 3, w / 2, 6, 0xFFFFFFFF, 0xFF80B0FF);
        var r = g.records;
        String summary = BrosMessages.fitWidth(c, g.font, m.text("records.summary", Map.of(
                "matches", r.get("matches"),
                "wins", r.get("human.wins"),
                "kos", r.get("best.kos"),
                "damage", r.get("best.damage"))), w - 24);
        g.font.draw(c, summary, 14, 32, 0xFFFFE040);
        int x0 = 14;
        int y0 = 32 + Math.max(18, g.font.lineHeight(c, summary) + 4);
        String colFighter = m.text("records.col.fighter");
        String[] cols = {
                m.text("records.col.played"),
                m.text("records.col.wins"),
                m.text("records.col.kos"),
                m.text("records.col.falls")
        };
        int[] colRight = new int[4];
        int right = w - 20;
        for (int ci = 3; ci >= 0; ci--) {
            colRight[ci] = right;
            right -= Math.max(46, g.font.width(c, cols[ci]) + 8);
        }
        g.font.draw(c, colFighter, x0 + 30, y0, 0xFFA0A0C0);
        for (int ci = 0; ci < 4; ci++) {
            g.font.draw(c, cols[ci], colRight[ci] - g.font.width(c, cols[ci]), y0, 0xFFA0A0C0);
        }
        int rowTop = y0 + Math.max(14, g.font.lineHeight(c, colFighter) + 2);
        int rowStep = Math.min(22, Math.max(18, (g.height() - rowTop - 4) / g.roster.all().size()));
        int i = 0;
        for (FighterDef d : g.roster.all()) {
            int y = rowTop + i * rowStep;
            c.fill(x0, y - 2, w - 28, rowStep - 2, i % 2 == 0 ? 0x60101830 : 0x40101830);
            c.draw(g.art.portrait(d.id, 0, 16), x0 + 6, y);
            int ty = y + Math.max(2, (rowStep - 2 - g.font.lineHeight(c, d.name)) / 2 - 1);
            g.font.draw(c, d.name, x0 + 30, ty, 0xFFFFFFFF);
            String[] vals = {
                    Long.toString(r.get(d.id + ".plays")),
                    Long.toString(r.get(d.id + ".wins")),
                    Long.toString(r.get(d.id + ".kos")),
                    Long.toString(r.get(d.id + ".falls"))
            };
            int[] vcols = {0xFFE0E0E0, 0xFFA0FFA0, 0xFFFFE080, 0xFFFF9090};
            for (int ci = 0; ci < 4; ci++) {
                g.font.draw(c, vals[ci], colRight[ci] - g.font.width(c, vals[ci]), ty, vcols[ci]);
            }
            i++;
        }
    }

    @Override public String name() { return "records"; }
}
