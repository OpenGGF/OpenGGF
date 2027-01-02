package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.data.RomImageCatalogue;
import com.openggf.game.achievements.Achievement;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.internal.MediaSceneArt;
import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.host.SceneRomArtFactory;
import com.openggf.mods.scene.host.SceneSurface;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/** One visit to Extras. Keep small finished pictures, never a cartridge, a disc handle or a level. */
final class AchievementPictures {
    private static final Logger LOG = Logger.getLogger(AchievementPictures.class.getName());
    private final Map<GameId, CompletableFuture<Map<Achievement, AchievementCard>>> games =
            new EnumMap<>(GameId.class);
    private final SonicConfigurationService config;
    private final RomImageCatalogue catalogue;
    private final Set<GameId> available;

    AchievementPictures(SonicConfigurationService config, RomImageCatalogue catalogue, Set<GameId> available) {
        this.config = config;
        this.catalogue = catalogue;
        this.available = Set.copyOf(available);
    }

    AchievementCard picture(GameId game, Achievement goal) {
        return request(game).getNow(Symbols.CARDS).get(goal);
    }

    CompletableFuture<Map<Achievement, AchievementCard>> request(GameId game) {
        if (!available.contains(game)) return Symbols.READY;
        return games.computeIfAbsent(game, key -> CompletableFuture.supplyAsync(() -> {
            try {
                return load(key);
            } catch (IOException | UncheckedIOException | IllegalArgumentException | IllegalStateException missing) {
                // The checklist remains useful if a previously discovered game is no longer connected.
                LOG.fine("Achievement art unavailable for " + key + ": " + missing.getMessage());
                return Symbols.CARDS;
            }
        }));
    }

    private Map<Achievement, AchievementCard> load(GameId game) throws IOException {
        var module = GameModuleRegistry.createStockModule(game);
        var media = HostedGameMedia.of(module);
        if (media != null) {
            var source = media.openPlayerAssets(config);
            try {
                var art = module.getGameService(MediaSceneArt.class);
                return paint(game, SceneRomArtFactory.forMedia(art.defaultArt(source)));
            } finally {
                if (source instanceof Closeable file) file.close();
            }
        }
        try (var rom = Rom.fromReader(catalogue.open(game.romGame().identity()), game.code())) {
            return paint(game, SceneRomArtFactory.forModule(module, rom));
        }
    }

    /** A complete goal symbol while media is absent or still being verified. */
    private static final class Symbols {
        static final Map<Achievement, AchievementCard> CARDS = paint(GameId.S1, null);
        static final CompletableFuture<Map<Achievement, AchievementCard>> READY = CompletableFuture.completedFuture(CARDS);
    }

    /** The cartridge or disc's own detached zone picture, as in Slay's windowed backdrops. */
    private static SceneBackdrop scenery(SceneRomArt art, AchievementCard.Setting setting) {
        if (art == null) return null;
        try {
            var background = art.zoneBackdrop(setting.zone(), 0);
            if (background == null || background.image().height() < setting.top() + AchievementCard.HEIGHT
                    || background.image().width() < AchievementCard.WIDTH) return null;
            return background;
        } catch (IllegalStateException | UncheckedIOException missing) {
            LOG.fine("Using the achievement sky without scenery: " + missing.getMessage());
            return null;
        }
    }

    private static Map<Achievement, AchievementCard> paint(GameId game, SceneRomArt art) {
        var result = new EnumMap<Achievement, AchievementCard>(Achievement.class);
        var poses = art == null ? null : art.character(CharacterKey.SONIC.persisted());
        var setting = AchievementCard.Setting.forGame(game);
        var background = scenery(art, setting);
        try (var surface = new SceneSurface()) {
            for (Achievement goal : Achievement.values()) {
                result.put(goal, AchievementCard.stage(surface, setting, goal, poses, background));
            }
        }
        return Map.copyOf(result);
    }
}
