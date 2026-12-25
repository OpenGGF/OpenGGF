package com.openggf.game;

import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.sprites.art.SpriteArtSet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Immutable sparse overlay over stock playable {@link SpriteArtSet} frames, exposed as an
 * engine-internal game service by patched {@link GameModule}s. Unmapped frames, stock tile
 * storage, palette index, animation scripts, animation profile, and base pattern index stay
 * untouched; disabling or removing an owner drops its overlay without mutating stock art.
 */
public final class PlayableArtOverlay {
    public static final PlayableArtOverlay EMPTY = new PlayableArtOverlay(Map.of());

    private final Map<String, Map<Integer, PlayableSkinValidation.NormalizedPose>> byCharacter;

    private PlayableArtOverlay(Map<String, Map<Integer, PlayableSkinValidation.NormalizedPose>> byCharacter) {
        TreeMap<String, Map<Integer, PlayableSkinValidation.NormalizedPose>> outer = new TreeMap<>();
        byCharacter.forEach((character, poses) -> {
            if (!poses.isEmpty()) {
                outer.put(character, Collections.unmodifiableMap(new TreeMap<>(poses)));
            }
        });
        this.byCharacter = Collections.unmodifiableMap(outer);
    }

    public static PlayableArtOverlay of(Map<PlayableArtOverrideKey, PlayableSkinValidation.NormalizedPose> entries) {
        Objects.requireNonNull(entries, "entries");
        if (entries.isEmpty()) {
            return EMPTY;
        }
        TreeMap<String, Map<Integer, PlayableSkinValidation.NormalizedPose>> grouped = new TreeMap<>();
        entries.forEach((key, pose) -> {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(pose, "pose");
            grouped.computeIfAbsent(key.character(), ignored -> new TreeMap<>())
                    .put(key.frameIndex(), pose);
        });
        return new PlayableArtOverlay(grouped);
    }

    /** Stacks a later-applied overlay on top of this one; later entries win per (character, frame). */
    public PlayableArtOverlay merge(PlayableArtOverlay later) {
        Objects.requireNonNull(later, "later");
        if (this.isEmpty()) return later;
        if (later.isEmpty()) return this;
        TreeMap<String, Map<Integer, PlayableSkinValidation.NormalizedPose>> merged = new TreeMap<>();
        byCharacter.forEach((character, poses) -> merged.put(character, new TreeMap<>(poses)));
        later.byCharacter.forEach((character, poses) ->
                merged.computeIfAbsent(character, ignored -> new TreeMap<>()).putAll(poses));
        return new PlayableArtOverlay(merged);
    }

    public boolean isEmpty() {
        return byCharacter.isEmpty();
    }

    public boolean hasOverridesFor(String characterCode) {
        if (characterCode == null || byCharacter.isEmpty()) {
            return false;
        }
        return byCharacter.containsKey(normalize(characterCode));
    }

    public Map<Integer, PlayableSkinValidation.NormalizedPose> overridesFor(String characterCode) {
        if (characterCode == null) {
            return Map.of();
        }
        return byCharacter.getOrDefault(normalize(characterCode), Map.of());
    }

    /**
     * Returns a new {@link SpriteArtSet} with matching stock poses sparsely replaced, or the exact
     * {@code stockArt} instance when this overlay has no poses for {@code characterCode}.
     * Never mutates {@code stockArt}.
     */
    public SpriteArtSet apply(String characterCode, SpriteArtSet stockArt) {
        Objects.requireNonNull(stockArt, "stockArt");
        Map<Integer, PlayableSkinValidation.NormalizedPose> overrides = overridesFor(characterCode);
        if (overrides.isEmpty()) {
            return stockArt;
        }
        List<SpriteMappingFrame> stockMappings = Objects.requireNonNull(
                stockArt.mappingFrames(), "stockArt mappingFrames");
        List<SpriteDplcFrame> stockDplcs = Objects.requireNonNull(
                stockArt.dplcFrames(), "stockArt dplcFrames");
        Pattern[] stockTiles = stockArt.artTiles() == null ? new Pattern[0] : stockArt.artTiles();
        int frameCount = Math.min(stockMappings.size(), stockDplcs.size());
        int appendedTiles = 0;
        for (Map.Entry<Integer, PlayableSkinValidation.NormalizedPose> entry : overrides.entrySet()) {
            // Stage-specific art can expose fewer poses than the game-wide domain.
            // Retain every matching replacement when a particular stage lacks another pose.
            if (entry.getKey() >= frameCount) continue;
            appendedTiles = Math.addExact(appendedTiles, entry.getValue().tileCount());
        }
        if (appendedTiles == 0) return stockArt;
        int totalTiles = Math.addExact(stockTiles.length, appendedTiles);
        Pattern[] mergedTiles = new Pattern[totalTiles];
        for (int i = 0; i < stockTiles.length; i++) {
            Pattern copy = new Pattern();
            if (stockTiles[i] != null) {
                copy.copyFrom(stockTiles[i]);
            }
            mergedTiles[i] = copy;
        }
        List<SpriteMappingFrame> mergedMappings = new ArrayList<>(stockMappings);
        List<SpriteDplcFrame> mergedDplcs = new ArrayList<>(stockDplcs);
        int mergedBankSize = stockArt.bankSize();
        int cursor = stockTiles.length;
        for (Map.Entry<Integer, PlayableSkinValidation.NormalizedPose> entry : overrides.entrySet()) {
            int frameIndex = entry.getKey();
            if (frameIndex >= frameCount) continue;
            PlayableSkinValidation.NormalizedPose pose = entry.getValue();
            pose.copyTilesTo(mergedTiles, cursor);
            mergedMappings.set(frameIndex, pose.mapping());
            mergedDplcs.set(frameIndex, new SpriteDplcFrame(List.of(
                    new TileLoadRequest(cursor, pose.tileCount(), 0))));
            mergedBankSize = Math.max(mergedBankSize, pose.tileCount());
            cursor += pose.tileCount();
        }
        return new SpriteArtSet(
                mergedTiles,
                List.copyOf(mergedMappings),
                List.copyOf(mergedDplcs),
                stockArt.paletteIndex(),
                stockArt.basePatternIndex(),
                stockArt.frameDelay(),
                mergedBankSize,
                stockArt.animationProfile(),
                stockArt.animationSet());
    }

    private static String normalize(String characterCode) {
        return characterCode.trim().toLowerCase(Locale.ROOT);
    }
}
