package com.openggf.platform.text;

import java.io.IOException;
import java.util.Locale;

/**
 * A host's own OpenType shaper. Hosts without the desktop HarfBuzz and FreeType natives supply
 * one so scripts with joined or reordered letters still use the bundled fonts.
 */
public interface FontShaper {
    Font open(byte[] font, int pixels) throws IOException;

    /** One font at one pixel size. Callers serialize access. */
    interface Font {
        /** Whole pixels above and below the baseline. */
        int ascent();
        int descent();
        boolean covers(int codePoint);

        /** Shapes {@code text[start, end)} as one directional run. */
        Run shape(String text, int start, int end, boolean rtl, Locale language);

        /** Coverage for a glyph that {@link #shape} returned. */
        Coverage coverage(int glyph);
    }

    /**
     * Glyphs from left to right. Clusters are UTF-16 indices into the shaped text, and
     * advances are 26.6 fixed point. Glyph zero means the font could not draw the cluster.
     */
    record Run(int[] glyphs, int[] clusters, int[] advances) { }

    /** Row-major alpha from the top row. {@code top} is negative above the baseline. */
    record Coverage(int width, int height, int left, int top, byte[] alpha) { }
}
