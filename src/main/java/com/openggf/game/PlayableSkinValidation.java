package com.openggf.game;

import com.openggf.catalog.StockGameCatalog;
import com.openggf.level.Pattern;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Shared validation and tile-packing normalization for data-only sparse playable skin poses.
 * Reuses the validated GGFS v1 container produced by the existing art pipeline and constrains
 * piece geometry, palette offset, priority, and tile budget so stock animation, active palette,
 * priority, alignment, flips, physics, and neighbouring frames stay intact.
 */
public final class PlayableSkinValidation {
    /** Maximum packed 8x8 tiles permitted in one sparse playable pose replacement. */
    public static final int MAX_POSE_TILES = 64;
    /** Hardware VDP sprite piece width/height limit in 8x8 tiles. */
    public static final int MAX_PIECE_TILES = 4;

    private PlayableSkinValidation() { }

    /** Validates a {@code playable:<character>:<frameIndex>} key against the host game's stock domain. */
    public static PlayableArtOverrideKey validateKey(String baseGame, String rawKey) {
        PlayableArtOverrideKey parsed = PlayableArtOverrideKey.parse(rawKey);
        if (baseGame == null || !StockGameCatalog.isStockCode(baseGame)) {
            throw new IllegalArgumentException(
                    "Playable skin overrides require a stock patch baseGame ("
                            + String.join(", ", StockGameCatalog.stockCodes()) + ")");
        }
        PlayableSkinDomain domain = PlayableSkinDomain.forBaseGame(baseGame);
        if (!domain.containsCharacter(parsed.character())) {
            throw new IllegalArgumentException(
                    "Playable character '" + parsed.character() + "' is not supported by " + baseGame
                            + " (supported: " + String.join(", ", domain.characters()) + ")");
        }
        if (!domain.containsFrame(parsed.character(), parsed.frameIndex())) {
            throw new IllegalArgumentException(
                    "Playable pose frame index " + parsed.frameIndex() + " is out of range for "
                            + baseGame + " " + parsed.character()
                            + " (valid: 0.." + (domain.frameCount(parsed.character()) - 1) + ")");
        }
        return parsed;
    }

    /** Returns {@code true} when {@code rawKey} is a valid playable skin key for {@code baseGame}. */
    public static boolean isValidKey(String baseGame, String rawKey) {
        if (!PlayableArtOverrideKey.isPlayableKey(rawKey)) return false;
        try {
            validateKey(baseGame, rawKey);
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    /** Validates playable-pose invariants on an already-parsed GGFS v1 sheet. */
    public static void validateSheet(BakedSheetReader.BakedSheet sheet) {
        validateAndNormalize(sheet);
    }

    /**
     * Validates a single-pose GGFS v1 sheet and packs every piece's tiles consecutively into
     * bank-local offsets {@code 0..tileCount-1}.
     */
    public static NormalizedPose validateAndNormalize(BakedSheetReader.BakedSheet sheet) {
        Objects.requireNonNull(sheet, "sheet");
        if (sheet.frames().size() != 1) {
            throw new IllegalArgumentException(
                    "Playable pose sheet must contain exactly 1 frame, found " + sheet.frames().size());
        }
        if (sheet.palette().isPresent() && sheet.palette().get().line() != 0) {
            throw new IllegalArgumentException(
                    "Playable pose sheet paletteLine must be 0 to preserve the active playable palette");
        }
        List<SpriteMappingPiece> pieces = sheet.frames().getFirst().mapping().pieces();
        if (pieces.isEmpty()) {
            throw new IllegalArgumentException("Playable pose frame must contain at least one mapping piece");
        }
        Pattern[] sourcePatterns = sheet.patterns();
        List<Pattern> packedTiles = new ArrayList<>();
        List<SpriteMappingPiece> normalizedPieces = new ArrayList<>(pieces.size());
        for (SpriteMappingPiece piece : pieces) {
            if (piece.widthTiles() < 1 || piece.widthTiles() > MAX_PIECE_TILES
                    || piece.heightTiles() < 1 || piece.heightTiles() > MAX_PIECE_TILES) {
                throw new IllegalArgumentException(
                        "Playable pose piece dimensions must be 1.." + MAX_PIECE_TILES
                                + " tiles (found " + piece.widthTiles() + "x" + piece.heightTiles() + ")");
            }
            if (piece.paletteIndex() != 0) {
                throw new IllegalArgumentException(
                        "Playable pose piece paletteIndex must be 0 to preserve the active playable palette");
            }
            if (piece.priority()) {
                throw new IllegalArgumentException(
                        "Playable pose piece priority must be false to preserve native sprite priority");
            }
            int tileCount = piece.widthTiles() * piece.heightTiles();
            if (piece.tileIndex() < 0 || (long) piece.tileIndex() + tileCount > sourcePatterns.length) {
                throw new IllegalArgumentException("Playable pose piece tile span exceeds pattern count");
            }
            if (packedTiles.size() + tileCount > MAX_POSE_TILES) {
                throw new IllegalArgumentException(
                        "Playable pose exceeds maximum tile budget of " + MAX_POSE_TILES + " tiles");
            }
            int bankSlot = packedTiles.size();
            for (int i = 0; i < tileCount; i++) {
                Pattern copy = new Pattern();
                copy.copyFrom(sourcePatterns[piece.tileIndex() + i]);
                packedTiles.add(copy);
            }
            normalizedPieces.add(new SpriteMappingPiece(
                    piece.xOffset(),
                    piece.yOffset(),
                    piece.widthTiles(),
                    piece.heightTiles(),
                    bankSlot,
                    piece.hFlip(),
                    piece.vFlip(),
                    0,
                    false));
        }
        return new NormalizedPose(
                packedTiles.toArray(Pattern[]::new),
                new SpriteMappingFrame(List.copyOf(normalizedPieces)));
    }

    /** Validated, bank-normalized creator pose ready to merge into a stock {@code SpriteArtSet}. */
    public static final class NormalizedPose {
        private final Pattern[] tiles;
        private final SpriteMappingFrame mapping;

        // Only validateAndNormalize can supply these newly packed, private tiles.
        private NormalizedPose(Pattern[] tiles, SpriteMappingFrame mapping) {
            this.tiles = tiles;
            this.mapping = mapping;
        }

        int tileCount() { return tiles.length; }
        SpriteMappingFrame mapping() { return mapping; }

        void copyTilesTo(Pattern[] destination, int offset) {
            for (Pattern tile : tiles) {
                Pattern copy = new Pattern();
                copy.copyFrom(tile);
                destination[offset++] = copy;
            }
        }
    }
}
