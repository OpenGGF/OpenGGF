package threeislands.screen;

import com.openggf.mods.scene.SceneCanvas;
import java.util.List;
import threeislands.Game;
import threeislands.audio.Audio;
import threeislands.view.Ui;

/** The party fell: retry from the last save (a Starpost or a village) or return to the title. */
public final class GameOverScreen implements Screen {
    private int selected;
    private long ticks;

    public GameOverScreen(Game game) {
        game.audio.jingle(Audio.MUS_GAME_OVER);
    }

    @Override
    public String name() {
        return "GAME_OVER";
    }

    @Override
    public void update(Game game) {
        ticks++;
        if (ticks < 30) return;
        if (game.controls.up() || game.controls.down()) {
            selected = 1 - selected;
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.accept()) {
            game.audio.sfx(Audio.SFX_REGISTER);
            if (selected == 0) {
                var save = game.readSave();
                if (save.isPresent()) game.continueGame(save.get());
                else if (!game.hasStoredSave()) game.newGame();
                // A rejected save keeps the warning and Retry available. Only the title can replace it.
            } else {
                game.title();
            }
        }
    }

    @Override
    public void draw(Game game, SceneCanvas c) {
        int w = c.width();
        int h = c.height();
        c.clear(0x02081C);
        int drop = (int) Math.max(0, 60 - ticks * 2);
        String leftWord = game.messages.text("gameover.game");
        String rightWord = game.messages.text("gameover.over");
        int scale = game.font.ownFont(leftWord) && game.font.ownFont(rightWord) ? 3 : 1;
        int word = game.font.width(c, leftWord) * scale;
        game.font.shadowed(c, leftWord, w / 2 - word - 6, 56 - drop, Ui.BAD, scale);
        game.font.shadowed(c, rightWord, w / 2 + 6, 56 + drop, Ui.BAD, scale);
        if (ticks < 30) return;
        List<String> options = List.of(
                game.messages.text("gameover.retry"),
                game.messages.text("gameover.title"));
        int pitch = game.ui.rowPitch(c, options);
        int pw = 160;
        for (String label : options) pw = Math.max(pw, game.font.width(c, label) + 32);
        pw = Math.min(w - 16, pw);
        int ph = options.size() * pitch + 14;
        int px = (w - pw) / 2;
        int py = 122;
        game.ui.window(c, px, py, pw, ph);
        game.ui.list(c, px + 8, py + 7, pw - 16, options.size(), options, null, selected, null, ticks);
    }
}
