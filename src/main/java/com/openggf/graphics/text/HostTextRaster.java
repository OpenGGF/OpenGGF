package com.openggf.graphics.text;

import com.openggf.graphics.MenuGlyphs;

import java.util.Objects;

/**
 * CPU coverage of one {@link ShapedLine}, for surfaces that draw host text as pixels instead of
 * through {@code MenuPixelFont}'s GL glyph pages (mod scene images and level-overlay fills).
 * Every glyph kind is placed exactly as {@code MenuPixelFont.drawLine} places it at scale 1:
 * native atlas cells, rasterized OpenType/bitmap glyphs, native symbols and missing-glyph boxes.
 * Engine-internal.
 */
public final class HostTextRaster {
    private HostTextRaster() { }

    /**
     * Coverage (0-255, row-major from the top) over the rectangle whose top-left is
     * ({@code left}, {@code top}) relative to the line's pen origin on its nominal cell top. The
     * rectangle holds the line's advance box ({@code 0 .. width}), its line metrics
     * ({@code -above .. cellHeight + below}) and every inked pixel.
     */
    public record Coverage(int left, int top, int width, int height, byte[] alpha) {
        public int alphaAt(int x, int y) {
            return alpha[y * width + x] & 0xFF;
        }
    }

    public static Coverage rasterize(ShapedLine line) {
        Objects.requireNonNull(line, "line");
        LineMetrics metrics = line.metrics();
        boolean full = metrics.cellHeight() == MenuGlyphs.FULL_HEIGHT;
        int cellWidth = full ? MenuGlyphs.FULL_ADVANCE : MenuGlyphs.ADVANCE;
        int baseline = metrics.baseline();
        int left = 0;
        int right = line.width();
        int top = -metrics.above();
        int bottom = metrics.cellHeight() + metrics.below();
        for (PlacedGlyph glyph : line.glyphs()) {
            int[] box = box(glyph, baseline, cellWidth, metrics.cellHeight());
            if (box == null) continue;
            left = Math.min(left, box[0]);
            top = Math.min(top, box[1]);
            right = Math.max(right, box[0] + box[2]);
            bottom = Math.max(bottom, box[1] + box[3]);
        }
        int width = Math.max(0, right - left);
        int height = Math.max(0, bottom - top);
        byte[] alpha = new byte[width * height];
        for (PlacedGlyph glyph : line.glyphs()) {
            int[] box = box(glyph, baseline, cellWidth, metrics.cellHeight());
            if (box == null) continue;
            int ox = box[0] - left;
            int oy = box[1] - top;
            switch (glyph.kind()) {
                case NATIVE, BITMAP -> {
                    GlyphBitmap bitmap = glyph.coverage();
                    for (int y = 0; y < bitmap.height(); y++) {
                        for (int x = 0; x < bitmap.width(); x++) {
                            plot(alpha, width, ox + x, oy + y, bitmap.alpha()[y * bitmap.width() + x] & 0xFF);
                        }
                    }
                }
                case SYMBOL -> {
                    int[] rows = MenuGlyphs.symbolRows(glyph.glyph());
                    for (int y = 0; y < rows.length; y++) {
                        for (int x = 0; x < 5; x++) {
                            if ((rows[y] & (1 << (4 - x))) != 0) plot(alpha, width, ox + x, oy + y, 255);
                        }
                    }
                }
                case MISSING -> {
                    for (int y = 0; y < box[3]; y++) {
                        for (int x = 0; x < box[2]; x++) {
                            if (y == 0 || y == box[3] - 1 || x == 0 || x == box[2] - 1) {
                                plot(alpha, width, ox + x, oy + y, 255);
                            }
                        }
                    }
                }
            }
        }
        return new Coverage(left, top, width, height, alpha);
    }

    /** {x, y, w, h} relative to the pen origin on the cell top, or null for an empty glyph. */
    private static int[] box(PlacedGlyph glyph, int baseline, int cellWidth, int cellHeight) {
        return switch (glyph.kind()) {
            case NATIVE, BITMAP -> {
                GlyphBitmap bitmap = glyph.coverage();
                yield bitmap.empty() ? null : new int[] {glyph.x() + bitmap.left(),
                        baseline + glyph.y() + bitmap.top(), bitmap.width(), bitmap.height()};
            }
            case SYMBOL -> new int[] {glyph.x() + (cellWidth - 5) / 2, glyph.y() + (cellHeight - 7) / 2, 5, 7};
            case MISSING -> new int[] {glyph.x(), baseline - 7, Math.max(3, glyph.advance() - 1), 7};
        };
    }

    private static void plot(byte[] alpha, int width, int x, int y, int value) {
        int index = y * width + x;
        if (value > (alpha[index] & 0xFF)) alpha[index] = (byte) value;
    }
}
