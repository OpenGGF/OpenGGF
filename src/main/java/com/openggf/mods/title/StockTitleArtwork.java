package com.openggf.mods.title;

import com.openggf.game.sonic2.titlescreen.TitleScreenDataLoader;
import com.openggf.game.sonic2.titlescreen.TitleScreenMappings;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.PatternDesc;
import com.openggf.level.render.SpriteMappingFrame;

import java.util.List;
import java.util.Objects;

/**
 * Supported detached ROM title artwork helper for creator title screens.
 * Owns native title art loading, palette caching, and tile/mapping projection without exposing
 * game-specific title-screen loader or mapping internals.
 */
@com.openggf.game.ModApi
public final class StockTitleArtwork {
    private final int backgroundBase = PatternAtlasRange.RESULTS_SCREENS.base();
    private final int spriteBase = PatternAtlasRange.SPECIAL_STAGE_RESULTS.base();
    private final TitleScreenDataLoader data = new TitleScreenDataLoader();
    private final List<SpriteMappingFrame> frames = TitleScreenMappings.createFrames();
    private final PatternDesc tile = new PatternDesc();

    private StockTitleArtwork() {
    }

    /** Creates a detached Sonic 2 title artwork loader backed by the active Sonic 2 ROM. */
    public static StockTitleArtwork sonic2() {
        return new StockTitleArtwork();
    }

    /** Loads ROM title data and resets cached GPU palettes so re-entry restores them. */
    public void initialize() {
        if (!data.loadData()) {
            throw new IllegalStateException("Sonic 2 title artwork requires the Sonic 2 ROM");
        }
        data.resetCache();
    }

    /** Ensures tile patterns and palettes are uploaded to the GPU and returns the sky backdrop RGB. */
    public int prepareAndGetSkyRgb() {
        data.cacheToGpu();
        var sky = data.getBackgroundPalette().getColor(0);
        return (sky.r & 255) << 16 | (sky.g & 255) << 8 | sky.b & 255;
    }

    /** Draws the scrolling Plane B sky/water background across {@code width} pixels. */
    public void drawScrollingBackground(GraphicsManager graphics, int width, long tick) {
        Objects.requireNonNull(graphics, "graphics");
        data.cacheToGpu();
        int[] map = data.getPlaneBMap();
        int columns = data.getPlaneBWidth();
        int scroll = Math.floorMod(tick, columns * 8);
        graphics.beginPatternBatch();
        for (int y = 0; y < 28; y++) {
            // Keep the sky fixed. Start the first scenery tile offscreen by the partial scroll.
            int rowScroll = y >= 20 ? scroll : 0;
            for (int left = -(rowScroll % 8), x = rowScroll / 8; left < width; left += 8, x++) {
                int sourceX = x % columns;
                int word = map[y * columns + sourceX];
                if (word == 0) continue;
                tile.set(word);
                graphics.renderPatternWithId(backgroundBase + tile.getPatternIndex(), tile, left, y * 8);
            }
        }
        graphics.flushPatternBatch();
    }

    /** Draws the Plane A emblem rows starting at {@code firstRow} (0..22) at {@code scale}. */
    public void drawEmblem(GraphicsManager graphics, float left, float top, int firstRow, float scale) {
        Objects.requireNonNull(graphics, "graphics");
        if (!Float.isFinite(scale) || scale <= 0f) return;
        data.cacheToGpu();
        int[] map = data.getPlaneAMap();
        int planeWidth = data.getPlaneAWidth();
        float tileSize = 8f * scale;
        for (int y = Math.max(0, firstRow); y < 23; y++) {
            for (int x = 0; x < planeWidth; x++) {
                int word = map[y * planeWidth + x];
                if (word == 0 || ((word >> 13) & 3) != 3) continue;
                tile.set(word);
                graphics.renderPatternWithIdScaled(backgroundBase + tile.getPatternIndex(), tile,
                        left + x * tileSize, top + y * tileSize, tileSize, tileSize);
            }
        }
    }

    /** Draws one title sprite mapping frame at {@code scale}, optionally filtering to high-priority pieces. */
    public void drawSpriteFrame(GraphicsManager graphics, int frame, float left, float top,
            int originX, int originY, float scale, boolean priorityOnly) {
        Objects.requireNonNull(graphics, "graphics");
        if (frame < 0 || frame >= frames.size() || !Float.isFinite(scale) || scale <= 0f) return;
        data.cacheToGpu();
        float tileSize = 8f * scale;
        for (var piece : frames.get(frame).pieces()) {
            if (priorityOnly && !piece.priority()) continue;
            for (int x = 0; x < piece.widthTiles(); x++) {
                for (int y = 0; y < piece.heightTiles(); y++) {
                    int sourceX = piece.hFlip() ? piece.widthTiles() - 1 - x : x;
                    int sourceY = piece.vFlip() ? piece.heightTiles() - 1 - y : y;
                    int index = piece.tileIndex() + sourceX * piece.heightTiles() + sourceY;
                    tile.set(index | piece.paletteIndex() << 13 | (piece.hFlip() ? 0x800 : 0)
                            | (piece.vFlip() ? 0x1000 : 0) | (piece.priority() ? 0x8000 : 0));
                    graphics.renderPatternWithIdScaled(spriteBase + index, tile,
                            left + (originX + piece.xOffset() + x * 8) * scale,
                            top + (originY + piece.yOffset() + y * 8) * scale, tileSize, tileSize);
                }
            }
        }
    }
}
