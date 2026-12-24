package com.openggf.game;

import com.openggf.catalog.StockGameCatalog;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Host-supplied stock playable characters and valid pose frame counts for sparse playable skin
 * validation. Each stock game module publishes its own domain via {@link GameModule#getGameService}.
 */
public record PlayableSkinDomain(Map<String, Integer> characterFrameCounts) {
    public static final PlayableSkinDomain EMPTY = new PlayableSkinDomain(Map.of());
    // Offline validation may visit hundreds of poses. Retain only immutable stock data.
    private static final Map<GameId, PlayableSkinDomain> STOCK = new ConcurrentHashMap<>();

    public PlayableSkinDomain {
        Objects.requireNonNull(characterFrameCounts, "characterFrameCounts");
        TreeMap<String, Integer> copy = new TreeMap<>();
        for (Map.Entry<String, Integer> entry : characterFrameCounts.entrySet()) {
            String character = Objects.requireNonNull(entry.getKey(), "character");
            Integer frameCount = Objects.requireNonNull(entry.getValue(), "frameCount");
            // Validates character syntax via key constructor bounds.
            new PlayableArtOverrideKey(character, 0);
            if (frameCount < 1 || frameCount > PlayableArtOverrideKey.MAX_FRAME_COUNT) {
                throw new IllegalArgumentException(
                        "Invalid playable skin frame count for " + character + ": " + frameCount);
            }
            copy.put(character, frameCount);
        }
        characterFrameCounts = Collections.unmodifiableMap(copy);
    }

    public List<String> characters() {
        return List.copyOf(characterFrameCounts.keySet());
    }

    public boolean containsCharacter(String character) {
        return character != null && characterFrameCounts.containsKey(character);
    }

    public int frameCount(String character) {
        return character == null ? 0 : characterFrameCounts.getOrDefault(character, 0);
    }

    public boolean containsFrame(String character, int frameIndex) {
        return frameIndex >= 0 && frameIndex < frameCount(character);
    }

    /** Resolves the stock playable skin domain owned by a module. */
    public static PlayableSkinDomain forModule(GameModule module) {
        Objects.requireNonNull(module, "module");
        PlayableSkinDomain declared = module.getGameService(PlayableSkinDomain.class);
        return declared == null ? EMPTY : declared;
    }

    /** Resolves the stock playable skin domain for a manifest {@code baseGame} code without opening a ROM. */
    public static PlayableSkinDomain forBaseGame(String baseGame) {
        if (baseGame == null || !StockGameCatalog.isStockCode(baseGame)) {
            return EMPTY;
        }
        return STOCK.computeIfAbsent(GameId.fromCode(baseGame), id -> forModule(GameModuleRegistry.createStockModule(id)));
    }
}
