package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import java.util.Map;
import slaytherobotnik.core.CharacterDef;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Gfx;

/** Per-character records from the profile. */
final class RecordsScreen implements Screen {
    @Override
    public void update(Shell shell) {
        if (shell.in.back || shell.in.accept || shell.in.mouse.leftPressed()) {
            shell.sfx(Sounds.SFX_SWITCH);
            shell.go(new TitleScreen());
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas c) {
        Backdrops.menu(c, shell.width(), shell.height(), shell.ticks);
        var f = shell.font;
        String heading = shell.tr("records.title");
        f.drawOutlined(c, heading, (shell.width() - f.width(c, heading, 2)) / 2, 10, Colors.GOLD, 2);
        int pw = 320;
        int x = shell.width() / 2 - pw / 2;
        Gfx.panel(c, x, 36, pw, 144);
        int y = 44;
        String hHero = shell.tr("records.col.hero");
        String hRuns = shell.tr("records.col.runs");
        String hWins = shell.tr("records.col.wins");
        String hBest = shell.tr("records.col.best_floor");
        f.drawShadowed(c, f.ellipsis(c, hHero, 88), x + 10, y, Colors.TEXT_DIM);
        f.drawShadowed(c, f.ellipsis(c, hRuns, 52), x + 104, y, Colors.TEXT_DIM);
        f.drawShadowed(c, f.ellipsis(c, hWins, 52), x + 162, y, Colors.TEXT_DIM);
        f.drawShadowed(c, f.ellipsis(c, hBest, 96), x + 216, y, Colors.TEXT_DIM);
        int headerH = Math.max(14, Math.max(f.lineHeight(c, hHero), f.lineHeight(c, hBest)) + 4);
        y += headerH;
        for (CharacterDef def : shell.catalog.characters()) {
            String name = def.name();
            f.drawShadowed(c, name, x + 10, y, Colors.TEXT);
            f.drawShadowed(c, Integer.toString(shell.profile.get("runs." + def.id())), x + 104, y, Colors.TEXT);
            f.drawShadowed(c, Integer.toString(shell.profile.get("wins." + def.id())), x + 162, y, Colors.GOLD);
            f.drawShadowed(c, Integer.toString(shell.profile.get("floor." + def.id())), x + 216, y, Colors.TEXT);
            y += Math.max(14, f.lineHeight(c, name) + 4);
        }
        y += 8;
        String high = shell.tr("records.high_score", Map.of("score", shell.profile.get("score")));
        f.drawShadowed(c, high, x + 10, y, Colors.GOLD);
        String hint = shell.tr("ui.press_any_button");
        f.drawShadowed(c, hint, (shell.width() - f.width(c, hint)) / 2, 192, Colors.TEXT_DIM);
    }
}
