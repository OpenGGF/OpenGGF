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
        if (ticks < 60) return;
        if (game.controls.up() || game.controls.down()) {
            selected = 1 - selected;
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.accept()) {
            if (selected == 0) {
                var save = game.readSave();
                if (save.isPresent()) game.continueGame(save.get());
                else game.newGame();
            } else {
                game.title();
            }
        }
    }

    @Override
    public void draw(Game game, SceneCanvas c) {
        int w = c.width();
        int h = c.height();
        c.clear(0x000000);
        int drop = (int) Math.max(0, 60 - ticks * 2);
        String leftWord = game.messages.text("gameover.game");
        String rightWord = game.messages.text("gameover.over");
        int scale = game.font.ownFont(leftWord) && game.font.ownFont(rightWord) ? 3 : 1;
        int word = game.font.width(c, leftWord) * scale;
        game.font.shadowed(c, leftWord, w / 2 - word - 6, 60 - drop, Ui.BAD, scale);
        game.font.shadowed(c, rightWord, w / 2 + 6, 60 + drop, Ui.BAD, scale);
        if (ticks < 60) return;
        List<String> options = List.of(
                game.messages.text("gameover.retry"),
                game.messages.text("gameover.title"));
        int pitch = Math.max(14, game.ui.rowPitch(c, options) + 3);
        for (int i = 0; i < options.size(); i++) {
            int y = 130 + i * pitch;
            String label = options.get(i);
            int x = w / 2 - game.font.width(c, label) / 2;
            game.font.draw(c, label, x, y, i == selected ? Ui.GOLD : Ui.TEXT);
            if (i == selected) game.ui.cursor(c, x - 4, y, ticks);
        }
    }
}
