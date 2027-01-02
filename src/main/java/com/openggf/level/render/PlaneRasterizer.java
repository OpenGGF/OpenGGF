package com.openggf.level.render;

import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.LevelConstants;
import com.openggf.level.Map;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.level.PatternPackedInternalAccess;

/**
 * Draws layout layers into {@code 0xAARRGGBB} pixels on the CPU, for presentation copies of
 * a level (mod scene backdrops and overviews). It follows the hardware's own nesting, as
 * {@code tools.PlaneOpacityProbe} does: layout cell, 128px block, 16x16 chunk descriptor and
 * 8x8 pattern descriptor, each with its H/V flip, then the descriptor's palette line. Colour 0
 * is transparent and finally shows {@code backdropArgb}, as on the VDP. Priority is ignored.
 * Tiles come from a caller-supplied {@link TileSource} (the level's tiles with any presentation
 * overrides), so no level, GPU or live service is modified. A cell naming a block or chunk the
 * level does not have, or a pattern the source lacks, throws rather than rendering garbage.
 */
public final class PlaneRasterizer {
    /** Layout layer 0: the foreground plane. */
    public static final int FOREGROUND = 0;
    /** Layout layer 1: the background plane. */
    public static final int BACKGROUND = 1;

    private PlaneRasterizer() {
    }

    /**
     * The 8x8 tile a plane shows for a pattern index. Presentation copies may vary it by
     * position where the game swaps art as the camera moves; null means no such tile.
     */
    @FunctionalInterface
    public interface TileSource {
        Pattern tile(int layer, int patternIndex, int layoutX);

        /** The same tiles everywhere. */
        static TileSource of(Pattern[] tiles) {
            return (layer, index, x) -> index < tiles.length ? tiles[index] : null;
        }
    }

    /**
     * Rasterises {@code width x height} pixels of {@code layer} starting at layout pixel
     * ({@code x}, {@code y}), both inside the layer's layout.
     */
    public static int[] rasterize(Level level, TileSource patterns, int layer, int x, int y, int width, int height,
            int backdropArgb) {
        int[][] colours = palette(level);
        TileRow row = new TileRow(x, width);
        int[] out = new int[width * height];
        int resolvedTileRow = Integer.MIN_VALUE;
        for (int py = y; py < y + height; py++) {
            if ((py >> 3) != resolvedTileRow) {
                resolvedTileRow = py >> 3;
                row.resolve(level, patterns, layer, resolvedTileRow << 3, false);
            }
            int base = (py - y) * width;
            for (int px = x; px < x + width; px++) {
                int colour = row.colour(px, py, colours);
                out[base + px - x] = colour == 0 ? backdropArgb : colour;
            }
        }
        return out;
    }

    /**
     * Copy the repeated foreground from the live dictionaries. The runway
     * compositor needs the high/low plane distinction even for animated tiles.
     * In this private picture alpha 0 is transparent, 128 high priority, 255 low.
     */
    public static final class ForegroundStrip {
        private final Level level;
        private final int left, width, height;
        private final TileRow row;
        private final TileSource source;
        private final StripBlocks strip;
        private Front front;
        private TileRow frontRow;
        private final int[] pixels;
        private final int[][] colours = new int[8][16];
        // An exact copy of each tile's attributes and four packed words.
        // Animated art can replace a pattern or change it in place.
        private final long[] previous;
        private final short[] usedColours;
        private final int[] changedColours = new int[4];
        private final int[] shifts;
        private final int[][] underwater = new int[8][16];
        private int lastFloor, lastTop, lastWaterline;
        private int stagedUntil = -1;
        private ZonePictureSource.Picture picture;

        @FunctionalInterface
        public interface StripBlocks { Block blockAt(int x, int y); }

        public ForegroundStrip(Level level, int left, int width, int height) {
            this(level, left, width, height, null);
        }

        /** A background plane that covers some of the strip: its column beside the strip's first, and its
         * rows' offset. A {@code reversed} plane is in front except where only the strip has priority.
         * An ordinary one is in front only where it alone has priority. {@code columns} finds the
         * layout column that a plane column shows. */
        public record Front(int left, int dy, boolean reversed, java.util.function.IntUnaryOperator columns) { }

        /** The plane can still be scrolling. The next update repaints the tiles that differ. */
        public void setFront(Front front) {
            var last = this.front;
            this.front = front;
            if (last != null && front != null && last.left() == front.left()) return;
            if (front == null) return;
            frontRow = new TileRow(front.left(), width);
        }

        public ForegroundStrip(Level level, int left, int width, int height, StripBlocks strip) {
            this.strip = strip;
            this.level = level;
            this.left = left;
            this.width = width;
            this.height = height;
            row = new TileRow(left, width);
            source = (layer, index, x) -> level.getPattern(index);
            shifts = new int[height * 2];
            pixels = new int[width * height * 2];
            int tiles = row.tiles.length * (1 + Math.ceilDiv(2 * height, Pattern.PATTERN_HEIGHT));
            previous = new long[5 * tiles];
            usedColours = new short[tiles];
        }

        public ZonePictureSource.Picture update(int floor, int visibleTop, com.openggf.graphics.GraphicsManager graphics) {
            return update(floor, visibleTop, graphics, Integer.MAX_VALUE, 0, null);
        }

        public ZonePictureSource.Picture current() { return picture; }

        /** Last batch of rows is ready. The next pass reconciles the current palette and scroll. */
        public boolean rowsSeeded() { return stagedUntil >= 0 && stagedUntil >= bottom(lastFloor); }

        private int origin(int floor) {
            return Math.max(0, floor - height);
        }

        private int bottom(int floor) {
            return Math.min(floor + height, level.getLayerHeightBlocks(0) * level.getBlockPixelSize());
        }

        /** Seed four native pattern rows per draw while the real plane is
         * still on screen. A partial picture must never satisfy readiness.
         * The final update reconciles every tile, palette line, camera and
         * deformation against that draw, including changes during staging. */
        public ZonePictureSource.Picture stage(int floor, int visibleTop, com.openggf.graphics.GraphicsManager graphics,
                                               int waterline, int cameraX, int[] horizontal) {
            if (picture == null) {
                if (stagedUntil < 0 || floor != lastFloor) {
                    if (stagedUntil >= 0) java.util.Arrays.fill(pixels, 0);
                    lastFloor = floor;
                    // Seed the full window about this bank. The camera can
                    // ease in either direction before the first upload.
                    lastTop = origin(floor);
                    lastWaterline = waterline;
                    updateColours(graphics, colours, false);
                    if (waterline < floor + height) updateColours(graphics, underwater, true);
                    stagedUntil = lastTop & -8;
                }
                if (stagedUntil < bottom(lastFloor)) {
                    int end = Math.min(bottom(lastFloor), stagedUntil + 4 * Pattern.PATTERN_HEIGHT);
                    paint(stagedUntil, end, lastTop, 0, null, true, lastTop, lastWaterline);
                    stagedUntil = end;
                    return null;
                }
            }
            return update(floor, visibleTop, graphics, waterline, cameraX, horizontal);
        }

        public ZonePictureSource.Picture update(int floor, int visibleTop, com.openggf.graphics.GraphicsManager graphics,
                                                int waterline, int cameraX, int[] horizontal) {
            java.util.Arrays.fill(changedColours, 0);
            updateColours(graphics, colours, false);
            if (waterline < floor + height) updateColours(graphics, underwater, true);
            // A plane in front is the sky too. Keep all of it, in case the next camera looks higher.
            int top = front == null ? Math.max(visibleTop, origin(floor)) : origin(floor);
            int end = bottom(floor);
            int oldTop = lastTop;
            int oldWaterline = lastWaterline;
            boolean newBank = floor != lastFloor || picture == null && stagedUntil < end;
            boolean changed = newBank;
            if (newBank) {
                java.util.Arrays.fill(pixels, 0);
            } else if (top > oldTop) {
                // Never expose a higher storey when the camera moves down.
                // Keep the remaining rows and their pattern keys in place.
                int start = (oldTop - floor + height) * width;
                int limit = (Math.min(end, top) - floor + height) * width;
                for (int i = start; i < limit; i++) {
                    changed |= pixels[i] != 0;
                    pixels[i] = 0;
                }
            }
            lastFloor = floor;
            lastTop = top;
            lastWaterline = waterline;
            changed |= paint(top & -8, end, visibleTop, cameraX, horizontal, newBank, oldTop, oldWaterline);
            // The pass consumes each update before the next draw. Identity
            // signals an upload, while this strip owns one reusable buffer.
            if (picture == null || changed) picture = new ZonePictureSource.Picture(width, 2 * height, pixels);
            return picture;
        }

        private boolean paint(int firstY, int end, int visibleTop, int cameraX, int[] horizontal,
                              boolean newBank, int oldTop, int oldWaterline) {
            int top = lastTop, floor = lastFloor, waterline = lastWaterline;
            int slot = ((firstY - (origin(floor) & -8)) / 8) * row.tiles.length * 5;
            boolean changed = false;
            for (int y = firstY; y < end; y += 8) {
                // Preserve the displayed horizontal deformation (e.g. heat
                // haze) as an offset within each row of the repeating period.
                boolean shifted = newBank || top < oldTop && y < oldTop
                        || waterline != oldWaterline && y < Math.max(waterline, oldWaterline)
                        && y + 8 > Math.min(waterline, oldWaterline);
                for (int py = Math.max(top, y); py < Math.min(end, y + 8); py++) {
                    int line = py - visibleTop;
                    int index = py - floor + height;
                    int shift = horizontal != null && line >= 0 && line < horizontal.length
                            ? Math.floorMod(cameraX + (horizontal[line] >> 16), width) : 0;
                    shifted |= shifts[index] != shift;
                    shifts[index] = shift;
                }
                row.resolve(level, source, FOREGROUND, y, false, strip);
                if (front != null && y + front.dy() >= 0) {
                    frontRow.resolve(level, source, BACKGROUND, y + front.dy(), true, null, front.columns());
                    row.cover(frontRow, front.reversed());
                }
                for (int tile = 0; tile < row.tiles.length; tile++) {
                    int attr = row.attributes[tile];
                    int cell = slot / 5;
                    boolean dirty = shifted || previous[slot] != attr;
                    previous[slot++] = attr;
                    boolean replaced = false;
                    for (int word = 0; word < 4; word++) {
                        long packed = PatternPackedInternalAccess.word(row.tiles[tile], word);
                        replaced |= previous[slot] != packed;
                        previous[slot++] = packed;
                    }
                    // A palette cycle can share a line with the entire bank.
                    // Only the tiles that use a changed entry need recolouring.
                    if (replaced) usedColours[cell] = colourMask(slot - 4);
                    int line = (attr >> 2) & 3;
                    if (!dirty && !replaced && (usedColours[cell] & changedColours[line]) == 0) continue;
                    int x = (row.firstTileX + tile) << 3;
                    for (int py = Math.max(top, y); py < Math.min(end, y + 8); py++) {
                        int index = py - floor + height;
                        int offset = index * width;
                        int shift = shifts[index];
                        for (int px = Math.max(left, x); px < Math.min(left + width, x + 8); px++) {
                            int colour = row.colour(px, py, py >= waterline ? underwater : colours);
                            int target = offset + (px - left + shift) % width;
                            changed |= pixels[target] != colour;
                            pixels[target] = colour;
                        }
                    }
                }
            }
            return changed;
        }

        private short colourMask(int first) {
            int mask = 0;
            for (int word = first; word < first + 4; word++) {
                for (long bits = previous[word]; bits != 0; bits >>>= 4) mask |= 1 << (bits & 15);
            }
            return (short) (mask & ~1); // Transparent pixels never sample the palette.
        }

        private void updateColours(com.openggf.graphics.GraphicsManager graphics, int[][] target, boolean submerged) {
            var profile = graphics.getDisplayColorProfile();
            var expansion = graphics.getDisplayColorExpansion();
            for (int line = 0; line < 4; line++) {
                Palette palette = level.getPalette(line);
                for (int i = 1; i < 16; i++) {
                    int argb = com.openggf.graphics.GraphicsSceneInternalAccess.terrainColour(graphics, line, i, submerged);
                    if (argb == 0) {
                        var colour = palette.getColor(i);
                        argb = 0xff000000 | com.openggf.graphics.color.DisplayColorConverter.toPackedRgb(
                                colour.r & 255, colour.g & 255, colour.b & 255, profile, expansion);
                    }
                    if (target[line][i] != argb) changedColours[line] |= 1 << i;
                    target[line][i] = argb;
                    target[line + 4][i] = argb & 0x80ffffff;
                }
            }
        }
    }

    /**
     * How the background repeats behind an overview. It sits at the same world coordinates as
     * the foreground and repeats vertically every {@code height} rows (at most the layout's
     * height). Background rows {@code fixedTop .. fixedBottom - 1} repeat every
     * {@code fixedPeriod} pixels, as the plane does where the game draws them from a fixed X;
     * other rows repeat at the layout's width.
     */
    public record BackgroundWrap(int height, int fixedTop, int fixedBottom, int fixedPeriod) {
        public BackgroundWrap {
            if (height <= 0 || height % Pattern.PATTERN_HEIGHT != 0 || fixedPeriod <= 0
                    || fixedPeriod % Pattern.PATTERN_WIDTH != 0) {
                throw new IllegalArgumentException("Invalid background wrap");
            }
        }

        /** The background layout as it is: no fixed rows. */
        public static BackgroundWrap layout(Level level) {
            int size = level.getBlockPixelSize();
            return new BackgroundWrap(level.getLayerHeightBlocks(BACKGROUND) * size, 0, 0,
                    level.getLayerWidthBlocks(BACKGROUND) * size);
        }
    }

    /**
     * The world rectangle ({@code x}, {@code y}, {@code width}, {@code height}) of the
     * foreground composited over the background (repeating as {@code wrap} says), then shrunk
     * by {@code divisor} with box averaging: each output pixel is the rounded mean colour of
     * its {@code divisor x divisor} block (edge blocks average the pixels they have). Returns
     * {@code ceil(width / divisor) x ceil(height / divisor)} opaque pixels, built row by row
     * without a full-size intermediate image.
     */
    public static int[] compositeOverview(Level level, TileSource patterns, int x, int y, int width, int height,
            int divisor, int backdropArgb, BackgroundWrap wrap) {
        if (divisor < 1) {
            throw new IllegalArgumentException("divisor must be positive");
        }
        int[][] colours = palette(level);
        int blockSize = level.getBlockPixelSize();
        int bgWidth = level.getLayerWidthBlocks(BACKGROUND) * blockSize;
        int bgHeight = Math.min(wrap.height(), level.getLayerHeightBlocks(BACKGROUND) * blockSize);
        int outWidth = Math.ceilDiv(width, divisor);
        int outHeight = Math.ceilDiv(height, divisor);
        int[] out = new int[outWidth * outHeight];
        long[] red = new long[outWidth];
        long[] green = new long[outWidth];
        long[] blue = new long[outWidth];
        int[] count = new int[outWidth];
        TileRow front = new TileRow(x, width);
        TileRow back = new TileRow(0, bgWidth);
        int resolvedTileRow = Integer.MIN_VALUE;
        for (int py = y; py < y + height; py++) {
            int by = Math.floorMod(py, bgHeight);
            int period = by >= wrap.fixedTop() && by < wrap.fixedBottom()
                    ? Math.min(wrap.fixedPeriod(), bgWidth) : bgWidth;
            if ((py >> 3) != resolvedTileRow) {
                resolvedTileRow = py >> 3;
                front.resolve(level, patterns, FOREGROUND, resolvedTileRow << 3, true);
                back.resolve(level, patterns, BACKGROUND, by & ~7, false);
            }
            for (int px = x; px < x + width; px++) {
                int colour = front.colour(px, py, colours);
                if (colour == 0) {
                    colour = back.colour(Math.floorMod(px, period), by, colours);
                }
                if (colour == 0) {
                    colour = backdropArgb;
                }
                int column = (px - x) / divisor;
                red[column] += (colour >> 16) & 0xFF;
                green[column] += (colour >> 8) & 0xFF;
                blue[column] += colour & 0xFF;
                count[column]++;
            }
            int outRow = (py - y) / divisor;
            if (py == y + height - 1 || (py + 1 - y) / divisor != outRow) {
                for (int column = 0; column < outWidth; column++) {
                    int n = count[column];
                    out[outRow * outWidth + column] = 0xFF000000 | (int) ((red[column] + n / 2) / n) << 16
                            | (int) ((green[column] + n / 2) / n) << 8 | (int) ((blue[column] + n / 2) / n);
                }
                java.util.Arrays.fill(red, 0);
                java.util.Arrays.fill(green, 0);
                java.util.Arrays.fill(blue, 0);
                java.util.Arrays.fill(count, 0);
            }
        }
        return out;
    }

    /** One palette entry as opaque {@code 0xFFRRGGBB}. */
    public static int argb(Palette.Color color) {
        return 0xFF000000 | ((color.r & 0xFF) << 16) | ((color.g & 0xFF) << 8) | (color.b & 0xFF);
    }

    /** Palette lines as ARGB; colour 0 of each line is left 0 (transparent). */
    private static int[][] palette(Level level) {
        int[][] colours = new int[4][16];
        for (int line = 0; line < 4; line++) {
            Palette palette = level.getPalette(line);
            for (int i = 1; i < 16; i++) {
                colours[line][i] = argb(palette.getColor(i));
            }
        }
        return colours;
    }

    /**
     * The 8x8 tiles of one tile row across a span of layout X, resolved once per row: the
     * pattern and the combined chunk/pattern flips and palette line of each tile.
     */
    private static final class TileRow {
        private final int firstTileX;
        private final Pattern[] tiles;
        private final int[] attributes;
        private int tileY;

        TileRow(int x, int width) {
            this.firstTileX = x >> 3;
            int count = ((x + width - 1) >> 3) - firstTileX + 1;
            this.tiles = new Pattern[count];
            this.attributes = new int[count];
        }

        void resolve(Level level, TileSource patterns, int layer, int y, boolean lenientOutsideLayout) {
            resolve(level, patterns, layer, y, lenientOutsideLayout, null);
        }

        void resolve(Level level, TileSource patterns, int layer, int y, boolean lenientOutsideLayout,
                     ForegroundStrip.StripBlocks strip) {
            resolve(level, patterns, layer, y, lenientOutsideLayout, strip, java.util.function.IntUnaryOperator.identity());
        }

        void resolve(Level level, TileSource patterns, int layer, int y, boolean lenientOutsideLayout,
                     ForegroundStrip.StripBlocks strip, java.util.function.IntUnaryOperator columns) {
            tileY = y >> 3;
            Map map = level.getMap();
            int blockSize = level.getBlockPixelSize();
            for (int i = 0; i < tiles.length; i++) {
                int x = columns.applyAsInt((firstTileX + i) << 3);
                tiles[i] = null;
                int column = x / blockSize;
                int row = y / blockSize;
                if (column >= level.getLayerWidthBlocks(layer) || row >= level.getLayerHeightBlocks(layer)) {
                    if (lenientOutsideLayout) {
                        continue;
                    }
                    throw unresolved("layout cell", column, x, y);
                }
                int blockId = map.getValue(layer, column, row) & 0xFF;
                if (blockId >= level.getBlockCount()) {
                    throw unresolved("block", blockId, x, y);
                }
                Block block = strip == null ? level.getBlock(blockId) : strip.blockAt(x, y);
                ChunkDesc chunkDesc = block.getChunkDesc((x % blockSize) / LevelConstants.CHUNK_WIDTH,
                        (y % blockSize) / LevelConstants.CHUNK_HEIGHT);
                int chunkId = chunkDesc.getChunkIndex();
                if (chunkId >= level.getChunkCount()) {
                    throw unresolved("chunk", chunkId, x, y);
                }
                // The tile's half of the 16x16 chunk, mirrored by the chunk's own flip.
                int halfX = (x % LevelConstants.CHUNK_WIDTH) / Pattern.PATTERN_WIDTH;
                int halfY = (y % LevelConstants.CHUNK_HEIGHT) / Pattern.PATTERN_HEIGHT;
                if (chunkDesc.getHFlip()) {
                    halfX = 1 - halfX;
                }
                if (chunkDesc.getVFlip()) {
                    halfY = 1 - halfY;
                }
                PatternDesc patternDesc = level.getChunk(chunkId).getPatternDesc(halfX, halfY);
                int patternIndex = patternDesc.getPatternIndex();
                Pattern pattern = patterns.tile(layer, patternIndex, x);
                if (pattern == null) {
                    throw unresolved("pattern", patternIndex, x, y);
                }
                boolean hFlip = chunkDesc.getHFlip() ^ patternDesc.getHFlip();
                boolean vFlip = chunkDesc.getVFlip() ^ patternDesc.getVFlip();
                tiles[i] = pattern;
                attributes[i] = (hFlip ? 1 : 0) | (vFlip ? 2 : 0) | (patternDesc.getPaletteIndex() & 3) << 2
                        | (patternDesc.getPriority() ? 16 : 0);
            }
        }

        /** Lay another plane's tiles over this row where the plane order puts them in front.
         * They are part of the ground then, so the runner stays in front of them. */
        void cover(TileRow over, boolean reversed) {
            for (int i = 0; i < tiles.length; i++) {
                boolean high = (attributes[i] & 16) != 0, overHigh = (over.attributes[i] & 16) != 0;
                if (over.tiles[i] == null || (reversed ? high && !overHigh : high || !overHigh)) continue;
                boolean blank = true;
                for (int word = 0; word < 4; word++) blank &= PatternPackedInternalAccess.word(over.tiles[i], word) == 0;
                if (blank) continue;
                tiles[i] = over.tiles[i];
                attributes[i] = over.attributes[i] & ~16;
            }
        }

        /** The pixel's ARGB colour, or 0 when it is transparent or outside the layout. */
        int colour(int x, int y, int[][] colours) {
            int i = (x >> 3) - firstTileX;
            Pattern tile = tiles[i];
            if (tile == null || (y >> 3) != tileY) {
                return 0;
            }
            int attribute = attributes[i];
            int px = (attribute & 1) != 0 ? 7 - (x & 7) : x & 7;
            int py = (attribute & 2) != 0 ? 7 - (y & 7) : y & 7;
            int index = tile.getPixel(px, py) & 0xF;
            return index == 0 ? 0 : colours[(attribute >> 2) & (colours.length - 1)][index];
        }
    }

    private static IllegalStateException unresolved(String what, int index, int x, int y) {
        return new IllegalStateException("Layout pixel (" + x + ", " + y + ") names missing " + what + " " + index);
    }
}
