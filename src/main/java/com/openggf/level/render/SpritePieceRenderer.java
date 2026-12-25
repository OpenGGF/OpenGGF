package com.openggf.level.render;

import com.openggf.graphics.SpriteMaskReplayRole;
import com.openggf.graphics.SpritePiece;
import com.openggf.level.Pattern;

import java.util.List;

/**
 * Shared sprite-piece renderer for pattern-based sprites.
 */
public final class SpritePieceRenderer {
    private SpritePieceRenderer() {
    }

    @com.openggf.game.ModApi
    public record PreparedPiece(
            int x,
            int y,
            int widthTiles,
            int heightTiles,
            int firstPatternIndex,
            int rawTileWordLow11,
            int paletteIndex,
            boolean hFlip,
            boolean vFlip,
            boolean piecePriority,
            boolean globalHighPriority,
            SpriteMaskReplayRole maskReplayRole,
            int startColTile,
            int colCountTiles,
            int startRowTile,
            int rowCountTiles,
            String debugSource
    ) {
        public PreparedPiece {
            SpritePiece.validateSourceWindow(widthTiles, heightTiles,
                    startColTile, colCountTiles, startRowTile, rowCountTiles);
        }

        public PreparedPiece(
                int x,
                int y,
                int widthTiles,
                int heightTiles,
                int firstPatternIndex,
                int rawTileWordLow11,
                int paletteIndex,
                boolean hFlip,
                boolean vFlip,
                boolean piecePriority,
                boolean globalHighPriority,
                int startRowTile,
                int rowCountTiles
        ) {
            this(x, y, widthTiles, heightTiles, firstPatternIndex, rawTileWordLow11, paletteIndex,
                    hFlip, vFlip, piecePriority, globalHighPriority,
                    SpriteMaskReplayRole.NORMAL, 0, widthTiles, startRowTile, rowCountTiles, null);
        }

        public int endXExclusive() {
            return x + (widthTiles * Pattern.PATTERN_WIDTH);
        }

        public int endYExclusive() {
            return y + (heightTiles * Pattern.PATTERN_HEIGHT);
        }

        public PreparedPiece clipRect(
                int clippedStartColTile,
                int clippedColCountTiles,
                int clippedStartRowTile,
                int clippedRowCountTiles
        ) {
            return new PreparedPiece(
                    x,
                    y,
                    widthTiles,
                    heightTiles,
                    firstPatternIndex,
                    rawTileWordLow11,
                    paletteIndex,
                    hFlip,
                    vFlip,
                    piecePriority,
                    globalHighPriority,
                    maskReplayRole,
                    clippedStartColTile,
                    clippedColCountTiles,
                    clippedStartRowTile,
                    clippedRowCountTiles,
                    debugSource);
        }

        public PreparedPiece clipRows(int clippedStartRowTile, int clippedRowCountTiles) {
            return clipRect(startColTile, colCountTiles, clippedStartRowTile, clippedRowCountTiles);
        }

        public PreparedPiece withMaskReplayRole(SpriteMaskReplayRole overriddenMaskReplayRole) {
            return new PreparedPiece(
                    x,
                    y,
                    widthTiles,
                    heightTiles,
                    firstPatternIndex,
                    rawTileWordLow11,
                    paletteIndex,
                    hFlip,
                    vFlip,
                    piecePriority,
                    globalHighPriority,
                    overriddenMaskReplayRole,
                    startColTile,
                    colCountTiles,
                    startRowTile,
                    rowCountTiles,
                    debugSource);
        }

        public PreparedPiece withPriorityFlags(boolean overriddenPiecePriority, boolean overriddenGlobalHighPriority) {
            return new PreparedPiece(
                    x,
                    y,
                    widthTiles,
                    heightTiles,
                    firstPatternIndex,
                    rawTileWordLow11,
                    paletteIndex,
                    hFlip,
                    vFlip,
                    overriddenPiecePriority,
                    overriddenGlobalHighPriority,
                    maskReplayRole,
                    startColTile,
                    colCountTiles,
                    startRowTile,
                    rowCountTiles,
                    debugSource);
        }

        public PreparedPiece withDebugSource(String overriddenDebugSource) {
            return new PreparedPiece(
                    x,
                    y,
                    widthTiles,
                    heightTiles,
                    firstPatternIndex,
                    rawTileWordLow11,
                    paletteIndex,
                    hFlip,
                    vFlip,
                    piecePriority,
                    globalHighPriority,
                    maskReplayRole,
                    startColTile,
                    colCountTiles,
                    startRowTile,
                    rowCountTiles,
                    overriddenDebugSource);
        }
    }

    @FunctionalInterface
    public interface TileConsumer {
        void render(int patternIndex, boolean hFlip, boolean vFlip, int paletteIndex, int drawX, int drawY);
    }

    @FunctionalInterface
    public interface PieceConsumer {
        void render(PreparedPiece piece);
    }

    /**
     * Renders a single sprite piece without wrapping in a list.
     */
    public static void renderPiece(
            SpriteFramePiece piece,
            int originX,
            int originY,
            int basePatternIndex,
            int defaultPaletteIndex,
            boolean frameHFlip,
            boolean frameVFlip,
            TileConsumer consumer
    ) {
        if (piece == null || consumer == null) {
            return;
        }
        SpriteMappingEmitter.emit(piece, originX, originY, basePatternIndex, defaultPaletteIndex, frameHFlip, frameVFlip,
                false, null, null, consumer, null, null);
    }

    public static void renderPieces(
            List<? extends SpriteFramePiece> pieces,
            int originX,
            int originY,
            int basePatternIndex,
            int defaultPaletteIndex,
            boolean frameHFlip,
            boolean frameVFlip,
            TileConsumer consumer
    ) {
        if (pieces == null || consumer == null) {
            return;
        }
        for (SpriteFramePiece piece : pieces) {
            renderPiece(piece, originX, originY, basePatternIndex, defaultPaletteIndex, frameHFlip, frameVFlip,
                    consumer);
        }
    }

    public static void preparePiece(
            SpriteFramePiece piece,
            int originX,
            int originY,
            int basePatternIndex,
            int defaultPaletteIndex,
            boolean frameHFlip,
            boolean frameVFlip,
            boolean globalHighPriority,
            PieceConsumer consumer
    ) {
        if (piece == null || consumer == null) {
            return;
        }
        SpriteMappingEmitter.emit(piece, originX, originY, basePatternIndex, defaultPaletteIndex, frameHFlip, frameVFlip,
                globalHighPriority, null, consumer, null, null, null);
    }

    public static void renderPreparedPiece(PreparedPiece piece, TileConsumer consumer) {
        if (piece == null || consumer == null) {
            return;
        }
        SpritePiece.forEachTile(consumer::render, piece.x(), piece.y(), piece.widthTiles(), piece.heightTiles(),
                piece.firstPatternIndex(), piece.paletteIndex(), piece.hFlip(), piece.vFlip(),
                piece.startColTile(), piece.colCountTiles(), piece.startRowTile(), piece.rowCountTiles());
    }

    public static FrameBounds computeFrameBounds(
            List<? extends SpriteFramePiece> pieces,
            boolean frameHFlip,
            boolean frameVFlip
    ) {
        if (pieces == null || pieces.isEmpty()) {
            return new FrameBounds(0, 0, -1, -1);
        }
        boolean first = true;
        int minX = 0;
        int minY = 0;
        int maxX = 0;
        int maxY = 0;
        for (SpriteFramePiece piece : pieces) {
            int widthPixels = piece.widthTiles() * Pattern.PATTERN_WIDTH;
            int heightPixels = piece.heightTiles() * Pattern.PATTERN_HEIGHT;
            int pieceXOffset = piece.xOffset();
            int pieceYOffset = piece.yOffset();

            if (frameHFlip) {
                pieceXOffset = -pieceXOffset - widthPixels;
            }
            if (frameVFlip) {
                pieceYOffset = -pieceYOffset - heightPixels;
            }

            int left = pieceXOffset;
            int top = pieceYOffset;
            int right = pieceXOffset + widthPixels - 1;
            int bottom = pieceYOffset + heightPixels - 1;

            if (first) {
                minX = left;
                minY = top;
                maxX = right;
                maxY = bottom;
                first = false;
            } else {
                minX = Math.min(minX, left);
                minY = Math.min(minY, top);
                maxX = Math.max(maxX, right);
                maxY = Math.max(maxY, bottom);
            }
        }
        if (first) {
            return new FrameBounds(0, 0, -1, -1);
        }
        return new FrameBounds(minX, minY, maxX, maxY);
    }

    @com.openggf.game.ModApi
    public record FrameBounds(int minX, int minY, int maxX, int maxY) {
        public int width() {
            return maxX >= minX ? maxX - minX + 1 : 0;
        }

        public int height() {
            return maxY >= minY ? maxY - minY + 1 : 0;
        }
    }
}
