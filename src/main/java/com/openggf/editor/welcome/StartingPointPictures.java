package com.openggf.editor.welcome;

import com.openggf.data.Rom;
import com.openggf.editor.welcome.EditorStarterTemplates.Outcome;
import com.openggf.editor.welcome.EditorStarterTemplates.Template;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.internal.StockActs;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.level.Level;
import com.openggf.platform.image.PixelImage;

import java.io.IOException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/**
 * Real pictures of the starting points in the look of an act. Each is made from the player's ROM
 * when it is asked for, one at a time and in the background, and kept. The level that is open and
 * the game it belongs to do not notice.
 */
public final class StartingPointPictures {
    private static final Logger LOGGER = Logger.getLogger(StartingPointPictures.class.getName());
    /** Pictures that are kept: some 60 KB each. */
    private static final int KEPT = 120;

    /** Opens the player's ROM of a game. */
    @FunctionalInterface
    public interface Roms { Rom open(GameId game) throws IOException; }

    /**
     * What a starting point turned out to be.
     *
     * @param picture null when it could not be made
     * @param outcome null when nobody knows, because the ROM cannot be read
     */
    record Shown(PixelImage picture, Outcome outcome) { }

    private record Key(GameId game, int zone, int act, Template template) { }

    /** The act read last. The starting points of one act are asked for one after another. */
    private record Source(GameId game, int zone, int act, GameModule module, Level level) { }

    private record Made(Source source, Shown shown) { }

    private final Roms roms;
    private final Map<GameId, List<StockActs.Act>> acts = new EnumMap<>(GameId.class);
    private final Map<Key, Shown> kept = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, Shown> eldest) { return size() > KEPT; }
    };
    private Key wanted;
    private CompletableFuture<Made> work;
    private Source source;

    public StartingPointPictures(Roms roms) { this.roms = Objects.requireNonNull(roms, "roms"); }

    /** The acts of a game by name; empty for a game whose levels only work on their own disc. */
    List<StockActs.Act> acts(GameId game) {
        return acts.computeIfAbsent(game, id -> {
            var stock = GameModuleRegistry.createStockModule(id).getGameService(StockActs.class);
            return stock == null ? List.of() : stock.all();
        });
    }

    /** What is known so far, or null. */
    Shown shown(GameId game, StockActs.Act act, Template template) {
        collect();
        return kept.get(new Key(game, act.zone(), act.act(), template));
    }

    /** Starts on a picture unless it is there already or another one is being made. */
    void make(GameId game, StockActs.Act act, Template template) {
        if (work != null || shown(game, act, template) != null) return;
        var key = new Key(game, act.zone(), act.act(), template);
        var last = source;
        wanted = key;
        work = CompletableFuture.supplyAsync(() -> make(key, last));
    }

    boolean busy() { collect(); return work != null; }

    private void collect() {
        if (work == null || !work.isDone()) return;
        if (work.isCompletedExceptionally()) {
            LOGGER.log(java.util.logging.Level.WARNING, "No picture of " + wanted, work.exceptionNow());
            kept.put(wanted, new Shown(null, null));
        } else {
            source = work.resultNow().source();
            kept.put(wanted, work.resultNow().shown());
        }
        work = null;
    }

    private Made make(Key key, Source last) {
        Source from;
        try { from = read(key, last); }
        catch (IOException noRom) {
            LOGGER.info("No picture of " + key + ": " + noRom.getMessage());
            return new Made(last, new Shown(null, null));
        }
        try {
            var start = EditorStarterTemplates.start(from.module(), from.level(), key.zone(), key.act(), "picture", key.template(), null);
            var project = start.document();
            var picture = key.template() == Template.STOCK_COPY
                    ? ProjectThumbnailRenderer.render(project.metadata(), project.level(), project.creations())
                    : ProjectThumbnailRenderer.renderFeature(project.metadata(), project.level(), project.creations(), backdrop(from, project.metadata().settings()));
            return new Made(from, new Shown(picture, start.outcome()));
        } catch (IOException | IllegalArgumentException | IllegalStateException doesNotWork) {
            LOGGER.log(java.util.logging.Level.INFO, "Cannot be made: " + key, doesNotWork);
            return new Made(from, new Shown(null, Outcome.IMPOSSIBLE));
        }
    }

    /** Asks the level's own scrolling, which has a state of its own and no part in the level that is open. */
    private ProjectThumbnailRenderer.Backdrop backdrop(Source from, ModLevelSettings settings) throws IOException {
        var scroll = from.module().getModLevelSettingsProvider().create(settings, roms.open(from.game())).scroll();
        return (cameraX, cameraY, left) -> {
            int[] words = new int[left.length];
            scroll.init(from.act(), cameraX, cameraY);
            scroll.update(words, cameraX, cameraY, 0, from.act());
            for (int line = 0; line < left.length; line++) left[line] = -(short) words[line];
            return scroll.getVscrollFactorBG();
        };
    }

    private Source read(Key key, Source last) throws IOException {
        if (last != null && last.game() == key.game() && last.zone() == key.zone() && last.act() == key.act()) return last;
        // A module of its own: the one of the open level is not to be shared between threads.
        var module = last != null && last.game() == key.game() ? last.module() : GameModuleRegistry.createStockModule(key.game());
        var stock = module.getGameService(StockActs.class);
        return new Source(key.game(), key.zone(), key.act(), module, stock.read(roms.open(key.game()), key.zone(), key.act()));
    }
}
