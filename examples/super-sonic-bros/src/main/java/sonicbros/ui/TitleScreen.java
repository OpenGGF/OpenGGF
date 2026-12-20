package sonicbros.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import sonicbros.sim.Pad;
import sonicbros.view.StageBuilder;

/**
 * The title: the logo over Angel Island's sky, the whole roster lined up on a carved island,
 * and PRESS START. The menu theme starts here.
 */
public final class TitleScreen implements Screen {
    private final Game g;
    private int t;

    public TitleScreen(Game g) {
        this.g = g;
    }

    @Override public void enter() {
        t = 0;
        g.music(Game.MUS_TITLE);
        g.voice("ann-title");
    }

    @Override public void update() {
        t++;
        // Use idle title time to build the stages ahead of the stage select.
        if (t > 20 && t % 2 == 0) g.buildNextStage();
        if (t > 30 && (g.controls.anyPressed(Pad.START | Pad.ATTACK | Pad.JUMP))) {
            g.sfx(Game.SFX_ACCEPT);
            g.go(new MainMenu(g));
        }
    }

    @Override public void draw(SceneCanvas c) {
        int w = g.width();
        int h = g.height();
        StageBuilder.Built s = g.stage(0);
        if (s != null) {
            c.clear(0);
            c.drawBackdrop(s.backdrop(), 220, t * 0.6, t);
            float scale = 0.9f;
            float ix = w / 2f - s.island().width() * scale / 2;
            float iy = 150;
            c.draw(s.island(), ix, iy, SceneDraw.plain().withScale(scale));
            // The roster lined up on the island.
            int n = g.roster.all().size();
            for (int i = 0; i < n; i++) {
                double x = w / 2.0 + (i - (n - 1) / 2.0) * 34;
                double floorY = iy + (-s.islandY()) * scale;
                int bob = (int) (Math.sin((t + i * 13) * 0.07) * 1.5);
                g.drawFighter(c, i, 0, x, floorY + bob * 0, 0.9, x < w / 2.0 ? 1 : -1, 0);
            }
        } else {
            g.menuBackground(c, 0);
        }
        // Logo in the title card's own letters at their native size, sliding in from the right
        // 16 pixels a frame as an act card's words do.
        SceneImage top = g.font.text("SUPER SONIC", 1, 0xFFFFFFFF, 0xFFB4B4D8);
        SceneImage bros = g.font.text("BROS", 1, 0xFFFFE040, 0xFFF08010);
        int gap = 10;
        int lx = (w - top.width() - gap - bros.width()) / 2;
        // A dark drop shadow keeps the white letters readable as the clouds drift behind them.
        float topX = Math.max(lx, w + 40 - t * 16);
        float brosX = Math.max(lx + top.width() + gap, w + 120 - t * 16);
        SceneDraw shadow = SceneDraw.plain().withTint(0xC0101040);
        c.draw(top, topX + 2, 42, shadow);
        c.draw(bros, brosX + 2, 42, shadow);
        c.draw(top, topX, 40);
        c.draw(bros, brosX, 40);
        var m = g.messages();
        String tagText = m.text("title.tagline");
        boolean tagHost = !g.font.coversSmall(tagText);
        var tagLines = BrosMessages.wrapLines(c, g.font, tagText, w - 24, m.languageTag(), tagHost);
        int tagTotalH = 0;
        for (String line : tagLines) tagTotalH += Math.max(10, tagHost ? c.textHeight(line) : g.font.lineHeight(c, line));
        int tagY = h - tagTotalH - 2;
        if (t > 40 && (t / 30) % 2 == 0) {
            String press = m.text("title.press_start");
            int pressH = g.font.lineHeight(c, press);
            g.textCentered(c, press, w / 2, Math.min(h - 36, tagY - pressH - 4), 0xFFFFFFFF);
        }
        int curY = tagY;
        for (String line : tagLines) {
            if (tagHost) {
                c.text(line, w / 2 - c.textWidth(line) / 2, curY, 0x80FFFFFF);
                curY += Math.max(10, c.textHeight(line));
            } else {
                g.textCentered(c, line, w / 2, curY, 0x80FFFFFF);
                curY += Math.max(10, g.font.lineHeight(c, line));
            }
        }
    }

    @Override public String name() { return "title"; }
}
