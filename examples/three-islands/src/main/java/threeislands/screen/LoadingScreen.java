package threeislands.screen;

import com.openggf.mods.scene.SceneCanvas;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import threeislands.Game;
import threeislands.core.EnemyKind;
import threeislands.core.Hero;
import threeislands.core.Zone;
import threeislands.field.Stage;
import threeislands.view.Ui;

/**
 * A title card while a zone loads. The work is split into steps run a few per tick: build the
 * level kit, trace the route, decode the block pictures along it, and decode the foes, so the
 * field never stalls on art once play begins.
 */
public final class LoadingScreen implements Screen {
    private final Zone zone;
    private final Screen under;
    private final Consumer<Stage> then;
    private int step;
    private Stage stage;
    private List<Integer> blocks = List.of();
    private int warmed;
    private final List<EnemyKind> foes = new ArrayList<>();
    private int foeIndex;
    private long shown;
    private boolean failed;

    public LoadingScreen(Game game, Zone zone, Screen under, Consumer<Stage> then) {
        this.zone = zone;
        this.under = under;
        this.then = then;
        foes.addAll(zone.enemyKinds());
        foes.addAll(zone.bossKinds());
    }

    @Override
    public String name() {
        return "LOADING";
    }

    @Override
    public void update(Game game) {
        shown++;
        if (failed) {
            if (game.controls.accept() || game.controls.back()) game.swap(under == null ? new TitleScreen(game) : under);
            return;
        }
        long budget = System.nanoTime() + 6_000_000L;
        while (System.nanoTime() < budget && step < 5) {
            switch (step) {
                case 0 -> {
                    stage = game.stage(zone);
                    if (stage == null) {
                        failed = true;
                        return;
                    }
                    blocks = stage.blocksNearRoute(game.width() + 64, 384);
                    step++;
                }
                case 1 -> {
                    if (warmed < blocks.size()) stage.kit.blockImage(blocks.get(warmed++));
                    else step++;
                }
                case 2 -> {
                    if (foeIndex < foes.size()) game.enemies.preload(foes.get(foeIndex++));
                    else step++;
                }
                case 3 -> {
                    for (Hero hero : game.progress.party()) game.art.hero(game.heroes.gameFor(zone.game, hero.id), hero.id);
                    game.art.sprites("s3k:monitor");
                    game.art.sprites("s3k:starpost");
                    game.art.sprites("s3k:ring");
                    game.art.sprites("s3k:explosion");
                    step++;
                }
                default -> step++;
            }
        }
        if (step >= 5) then.accept(stage);
    }

    @Override
    public void draw(Game game, SceneCanvas c) {
        int w = c.width();
        int h = c.height();
        c.clear(0x000010);
        if (under != null) under.draw(game, c);
        String msg = game.messages.text("loading.travel", Map.of("zone", zone.label));
        int lh = game.font.lineHeight(c, msg);
        int boxH = Math.max(34, lh + 22);
        game.ui.window(c, 8, h - boxH - 8, w - 16, boxH);
        game.font.draw(c, msg, 16, h - boxH, Ui.TEXT);
        if (failed) {
            String err = game.messages.text("loading.failed");
            String hint = game.messages.text("loading.failed_hint");
            int elh = game.font.lineHeight(c, err);
            game.font.centered(c, err, w / 2, 148, Ui.BAD);
            game.font.centered(c, hint, w / 2, 148 + elh + 3, Ui.DIM);
            return;
        }
        int total = Math.max(1, blocks.size() + foes.size() + 3);
        int done = Math.min(total, (step >= 1 ? 1 : 0) + warmed + foeIndex + (step >= 4 ? 2 : 0));
        game.ui.bar(c, w / 2 - 80, h - 18, 160, 4, done, total, Ui.GOLD);
    }
}
