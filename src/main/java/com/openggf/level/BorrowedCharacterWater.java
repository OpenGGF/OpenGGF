package com.openggf.level;

import com.openggf.graphics.PaletteView;
import com.openggf.graphics.RenderContext;

/**
 * A live, read-only water row. Palette cycles and rewind change the source colours
 * in place, and the renderer applies fades and display conversion after this view.
 */
record BorrowedCharacterWater(RenderContext donor, Palette dry, Palette water) implements PaletteView {
    @Override public byte red(int index)   { return (byte) (rgb(index) >>> 16); }
    @Override public byte green(int index) { return (byte) (rgb(index) >>> 8); }
    @Override public byte blue(int index)  { return (byte) rgb(index); }

    private int rgb(int index) {
        if (index == 0) return 0; // transparent in both layouts
        var colour = donor.getPalette(0).getColor(index);
        int r = colour.r & 255, g = colour.g & 255, b = colour.b & 255;
        double total = 0, red = 0, green = 0, blue = 0;
        for (int i = 1; i < Palette.PALETTE_SIZE; i++) {
            var from = dry.getColor(i);
            var to = water.getColor(i);
            int dr = r - (from.r & 255), dg = g - (from.g & 255), db = b - (from.b & 255);
            int distanceSquared = dr * dr + dg * dg + db * db;
            if (distanceSquared == 0) return (to.r & 255) << 16 | (to.g & 255) << 8 | (to.b & 255);

            // Between host shades, blend their RGB changes by inverse squared distance.
            // An additive shift can introduce blue even in pure reds and oranges.
            double weight = 1.0 / distanceSquared;
            total += weight;
            red += weight * ((to.r & 255) - (from.r & 255));
            green += weight * ((to.g & 255) - (from.g & 255));
            blue += weight * ((to.b & 255) - (from.b & 255));
        }
        return channel(r + red / total) << 16 | channel(g + green / total) << 8 | channel(b + blue / total);
    }

    private static int channel(double value) {
        return Math.clamp(Math.round(value), 0, 255);
    }
}
