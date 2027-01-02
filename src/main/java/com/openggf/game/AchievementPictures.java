package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomImageCatalogue;
import com.openggf.game.achievements.Achievement;
import com.openggf.graphics.PixelFont;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/** One visit to Extras. Keep small finished pictures, never a cartridge, a disc handle or a level. */
public final class AchievementPictures {
    public interface Picture {
        int WIDTH = 96, HEIGHT = 108;
        void draw(PixelFont font, int left, int top);
    }

    /** The menu can draw the symbols immediately. Only the background loader opens media. */
    public interface Source {
        Map<Achievement, Picture> symbols();
        Map<Achievement, Picture> load(GameId game, SonicConfigurationService config,
                                       RomImageCatalogue catalogue) throws IOException;
    }

    private static final Logger LOG = Logger.getLogger(AchievementPictures.class.getName());
    private final Map<GameId, CompletableFuture<Map<Achievement, Picture>>> games = new EnumMap<>(GameId.class);
    private final Source source;
    private final SonicConfigurationService config;
    private final RomImageCatalogue catalogue;
    private final Set<GameId> available;
    private final Map<Achievement, Picture> fallback;

    AchievementPictures(Source source, SonicConfigurationService config, RomImageCatalogue catalogue,
                        Set<GameId> available) {
        this.source = source;
        this.config = config;
        this.catalogue = catalogue;
        this.available = Set.copyOf(available);
        fallback = source.symbols();
    }

    Picture picture(GameId game, Achievement goal) {
        return request(game).getNow(fallback).get(goal);
    }

    CompletableFuture<Map<Achievement, Picture>> request(GameId game) {
        return games.computeIfAbsent(game, this::start);
    }

    private CompletableFuture<Map<Achievement, Picture>> start(GameId game) {
        if (!available.contains(game)) return CompletableFuture.completedFuture(fallback);
        return CompletableFuture.supplyAsync(() -> {
            try {
                return source.load(game, config, catalogue);
            } catch (IOException | UncheckedIOException | IllegalArgumentException | IllegalStateException missing) {
                // The checklist remains useful if a previously discovered game is no longer connected.
                LOG.fine("Achievement art unavailable for " + game + ": " + missing.getMessage());
                return fallback;
            }
        });
    }
}
