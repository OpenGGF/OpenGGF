package com.openggf.mods.ui;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.data.RomImageCatalogue;
import com.openggf.game.AchievementPictures;
import com.openggf.game.AchievementPictures.Picture;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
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
import java.util.logging.Logger;

/** Stage the five cards on the scene canvas, then release the original media. */
public final class AchievementScenes implements AchievementPictures.Source {
    private static final Logger LOG = Logger.getLogger(AchievementScenes.class.getName());

    private static final class Symbols {
        static final Map<Achievement, Picture> CARDS = paint(GameId.S1, null);
    }

    @Override public Map<Achievement, Picture> symbols() {
        return Symbols.CARDS;
    }

    @Override public Map<Achievement, Picture> load(GameId game, SonicConfigurationService config,
                                                    RomImageCatalogue catalogue) throws IOException {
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

    private static Map<Achievement, Picture> paint(GameId game, SceneRomArt art) {
        var result = new EnumMap<Achievement, Picture>(Achievement.class);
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
