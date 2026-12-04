package com.openggf.level.render;

import com.openggf.graphics.SpriteMaskReplayRole;
import com.openggf.graphics.SpritePiece;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpritePieceRenderer.PieceConsumer;
import com.openggf.level.render.SpritePieceRenderer.PreparedPiece;
import com.openggf.level.render.SpritePieceRenderer.TileConsumer;

/** Expands engine sprite mappings directly to SAT or tile consumers. */
public final class SpriteMappingEmitter {
    private SpriteMappingEmitter() { }

    public static void submitSatPiece(SpriteFramePiece piece, int originX, int originY, int basePatternIndex,
            int defaultPaletteIndex, boolean frameHFlip, boolean frameVFlip, SpriteSatInternalAccess.Engine sat,
            SpriteMaskReplayRole role) {
        if (piece == null) return;
        emit(piece, originX, originY, basePatternIndex, defaultPaletteIndex, frameHFlip, frameVFlip,
                sat.highPriority(), null, null, null, sat, role);
    }

    static void submitSatPieceForcedPriority(SpriteFramePiece piece, int originX, int originY, int basePatternIndex,
            int defaultPaletteIndex, boolean frameHFlip, boolean frameVFlip, SpriteSatInternalAccess.Engine sat,
            boolean priority) {
        if (piece == null) return;
        emit(piece, originX, originY, basePatternIndex, defaultPaletteIndex, frameHFlip, frameVFlip,
                priority || sat.highPriority(), priority, null, null, sat,
                SpriteMaskReplayRole.NORMAL);
    }

    /** Mapping transform shared by the compatibility API and the two synchronous engine sinks. */
    static void emit(SpriteFramePiece piece, int originX, int originY, int basePatternIndex,
            int defaultPaletteIndex, boolean frameHFlip, boolean frameVFlip, boolean globalHighPriority,
            Boolean forcedPriority, PieceConsumer prepared, TileConsumer tiles, SpriteSatInternalAccess.Engine sat,
            SpriteMaskReplayRole role) {
        int widthTiles = piece.widthTiles();
        int heightTiles = piece.heightTiles();
        int widthPixels = widthTiles * Pattern.PATTERN_WIDTH;
        int heightPixels = heightTiles * Pattern.PATTERN_HEIGHT;

        int pieceXOffset = piece.xOffset();
        int pieceYOffset = piece.yOffset();
        boolean pieceHFlip = piece.hFlip();
        boolean pieceVFlip = piece.vFlip();

        if (frameHFlip) {
            pieceXOffset = -pieceXOffset - widthPixels;
            pieceHFlip = !pieceHFlip;
        }
        if (frameVFlip) {
            pieceYOffset = -pieceYOffset - heightPixels;
            pieceVFlip = !pieceVFlip;
        }

        int pieceX = originX + pieceXOffset;
        int pieceY = originY + pieceYOffset;
        // If defaultPaletteIndex is negative, use piece's palette directly (absolute).
        // Otherwise, ADD piece's palette to the default (matching Sonic 2 art_tile behavior
        // where the pattern name word is added to art_tile, including palette bits).
        int paletteIndex;
        if (defaultPaletteIndex < 0) {
            paletteIndex = piece.paletteIndex();
        } else {
            int paletteBankBits = (piece.paletteIndex() & ~0x3) != 0
                    ? piece.paletteIndex() & ~0x3 : defaultPaletteIndex & ~0x3;
            int paletteLineLowBits = (piece.paletteIndex() + defaultPaletteIndex) & 0x3;
            paletteIndex = paletteBankBits | paletteLineLowBits;
        }

        int pattern = basePatternIndex + piece.tileIndex();
        int rawTileWord = piece.tileIndex() & 0x7FF;
        boolean priority = forcedPriority != null ? forcedPriority : piece.priority();
        if (sat != null) {
            sat.submitMappedPiece(pieceX, pieceY, widthTiles, heightTiles, pattern, rawTileWord,
                    paletteIndex, pieceHFlip, pieceVFlip, priority, globalHighPriority, role);
        } else if (tiles != null) {
            SpritePiece.validateSourceWindow(widthTiles, heightTiles, 0, widthTiles, 0, heightTiles);
            // The whole-piece window of SpritePiece.forEachTile, expanded inline:
            // adapting this consumer to that one bound a fresh method reference
            // for every mapping piece of every sprite every frame.
            for (int sourceRow = 0; sourceRow < heightTiles; sourceRow++) {
                int drawRow = pieceVFlip ? heightTiles - 1 - sourceRow : sourceRow;
                for (int sourceCol = 0; sourceCol < widthTiles; sourceCol++) {
                    int drawCol = pieceHFlip ? widthTiles - 1 - sourceCol : sourceCol;
                    tiles.render(pattern + sourceCol * heightTiles + sourceRow, pieceHFlip, pieceVFlip,
                            paletteIndex, pieceX + drawCol * 8, pieceY + drawRow * 8);
                }
            }
        } else {
            prepared.render(new PreparedPiece(
                    pieceX,
                    pieceY,
                    widthTiles,
                    heightTiles,
                    pattern,
                    rawTileWord,
                    paletteIndex,
                    pieceHFlip,
                    pieceVFlip,
                    priority,
                    globalHighPriority,
                    SpriteMaskReplayRole.NORMAL,
                    0,
                    widthTiles,
                    0,
                    heightTiles,
                    null));
        }
    }
}
