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
        c.draw(top, Math.max(lx, w + 40 - t * 16), 40);
        c.draw(bros, Math.max(lx + top.width() + gap, w + 120 - t * 16), 40);
        String tagline = BrosMessages.fitWidth(c, g.font, g.messages().text("title.tagline"), w - 12);
        int tagH = g.font.lineHeight(c, tagline);
        int tagY = h - Math.max(11, tagH + 1);
        if (t > 40 && (t / 30) % 2 == 0) {
            String press = g.messages().text("title.press_start");
            int pressH = g.font.lineHeight(c, press);
            g.textCentered(c, press, w / 2, Math.min(h - 24, tagY - pressH - 3), 0xFFFFFFFF);
        }
        g.textCentered(c, tagline, w / 2, tagY, 0x80FFFFFF);
    }

    @Override public String name() { return "title"; }
}
