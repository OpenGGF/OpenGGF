package starpost.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import java.util.function.Supplier;
import starpost.ui.Text;

/**
 * The credits, to Sonic 1's credits music over Green Hill's sky, then the valley's second year
 * begins (the game never ends; the hero keeps coming back).
 */
final class CreditsScreen implements Screen {
    private final int score;
    private final boolean egg;
    private final Supplier<Screen> next;
    private long opened;

    CreditsScreen(int score, boolean egg, Supplier<Screen> next) {
        this.score = score;
        this.egg = egg;
        this.next = next;
    }

    private String[] lines(Shell shell) {
        return new String[] {
            "STARPOST VALLEY", "",
            shell.t("title.subtitle"), "", "",
            shell.t("credits.line.0"), shell.t("credits.line.1"), "", "",
            shell.t("credits.line.2"), shell.t("credits.line.3"), shell.t("credits.line.4"), "", "",
            shell.t("credits.line.5"), shell.t("credits.line.6"), "", "",
            shell.t(egg ? "credits.egg.0" : "credits.animals.0"),
            shell.t(egg ? "credits.egg.1" : "credits.animals.1"), "", "",
            shell.t("credits.year_two")
        };
    }

    @Override
    public void enter(Shell shell) {
        opened = shell.ticks;
        shell.music.want("s1", Music.S1_CREDITS);
    }

    @Override
    public void update(Shell shell) {
        long age = shell.ticks - opened;
        if (age > lines(shell).length * 22 + 360 || shell.in.menu && age > 60) {
            shell.go(next.get());
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        int w = canvas.width(), h = canvas.height();
        long age = shell.ticks - opened;
        canvas.drawBackdrop(shell.art.season((int) (age / 400 % 4)).backdrop(0), 0, 0, w, h, 0, age * 0.8, shell.ticks);
        canvas.fill(0, 0, w, h, 0x60000018);
        String[] lines = lines(shell);
        float scroll = h + 10 - age * 0.5f;
        for (int i = 0; i < lines.length; i++) {
            float y = scroll + i * 22;
            if (y < -24 || y > h) {
                continue;
            }
            if (i == 0) {
                shell.art.cardFont.centred(canvas, lines[i], Math.round(y), SceneDraw.plain());
            } else {
                Text.centred(canvas, lines[i], Math.round(y), i % 5 == 2 ? Text.YELLOW : Text.WHITE);
            }
        }
        if (score >= 4 && !egg) {
            Text.right(canvas, shell.t("credits.perfect"), w - 10, h - 16, Text.YELLOW);
        }
    }
}
