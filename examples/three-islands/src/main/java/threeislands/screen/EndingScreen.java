package threeislands.screen;

import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneLevelKit;
import java.util.List;
import threeislands.Game;
import threeislands.art.Heroes;
import threeislands.audio.Audio;
import threeislands.core.Hero;
import threeislands.core.Zone;
import threeislands.view.Ui;

/** The credits roll over Angel Island's sky with the party running beneath. */
public final class EndingScreen implements Screen {
    private record CreditLine(String key, String literal, boolean heading) {}

    private final List<CreditLine> credits = List.of(
            new CreditLine(null, "THREE ISLANDS", true),
            new CreditLine(null, "", false),
            new CreditLine("ending.subtitle", null, false),
            new CreditLine(null, "", false),
            new CreditLine(null, "", false),
            new CreditLine("ending.starring", null, true),
            new CreditLine(null, "Sonic the Hedgehog", false),
            new CreditLine(null, "Miles \"Tails\" Prower", false),
            new CreditLine(null, "Knuckles the Echidna", false),
            new CreditLine(null, "", false),
            new CreditLine(null, "", false),
            new CreditLine("ending.featuring", null, true),
            new CreditLine("ending.featuring.south", null, false),
            new CreditLine("ending.featuring.west", null, false),
            new CreditLine("ending.featuring.angel", null, false),
            new CreditLine(null, "", false),
            new CreditLine(null, "", false),
            new CreditLine("ending.rom_note_1", null, false),
            new CreditLine("ending.rom_note_2", null, false),
            new CreditLine(null, "", false),
            new CreditLine(null, "", false),
            new CreditLine("ending.made_by", null, true),
            new CreditLine("ending.contributors", null, false),
            new CreditLine(null, "", false),
            new CreditLine(null, "", false),
            new CreditLine("ending.legal_1", null, false),
            new CreditLine("ending.legal_2", null, false),
            new CreditLine(null, "", false),
            new CreditLine(null, "", false),
            new CreditLine(null, "", false),
            new CreditLine("ending.thanks", null, false));
    private SceneBackdrop sky;
    private long ticks;
    private boolean loaded;

    public EndingScreen(Game game) {
    }

    @Override
    public String name() {
        return "ENDING";
    }

    private int length() {
        return 260 + credits.size() * 18;
    }

    @Override
    public void update(Game game) {
        ticks++;
        game.audio.music("s3k", Audio.MUS_ENDING);
        if (!loaded) {
            loaded = true;
            SceneLevelKit kit = game.art.kit(Zone.ANGEL_ISLAND);
            if (kit != null) sky = kit.backdrop();
        }
        if ((ticks > length() && game.controls.accept()) || (ticks > 120 && game.controls.menu())) game.title();
    }

    @Override
    public void draw(Game game, SceneCanvas c) {
        int w = c.width();
        int h = c.height();
        c.clear(0x0C1830);
        if (sky != null) c.drawBackdrop(sky, Math.max(0, Math.min(sky.image().height() - h, 64)), ticks * 1.5, ticks);
        c.fill(0, 0, w, h, 0x50000020);
        double scroll = ticks * 0.5;
        int rowPitch = 18;
        for (int i = 0; i < credits.size(); i++) {
            int y = (int) (h + i * rowPitch - scroll);
            if (y < -24 || y > h) continue;
            CreditLine entry = credits.get(i);
            String line = entry.key() != null ? game.messages.text(entry.key()) : entry.literal();
            if (!line.isEmpty()) {
                game.font.centered(c, line, w / 2, y, entry.heading() ? Ui.GOLD : Ui.TEXT);
            }
        }
        int x = 70;
        for (Hero hero : game.progress.party()) {
            game.heroes.draw(c, "s3k", hero.id, Heroes.RUN, x, h - 20, false, ticks, SceneDraw.plain(), -1);
            x -= 30;
        }
        if (ticks > length()) {
            String prompt = game.messages.text("ending.press_a");
            game.font.centered(c, prompt, w / 2, h - Math.max(14, game.font.lineHeight(c, prompt)), Ui.GOLD);
        }
    }
}
