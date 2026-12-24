package com.openggf.graphics.text;

import java.lang.Character.UnicodeScript;
import java.util.Locale;

/** A face that shapes a whole run before its glyphs are placed. */
abstract class ShapingFace extends HostFace {
    record Run(int[] glyphs, int[] clusters, int[] advances, int[] xOffsets, int[] yOffsets) { }

    ShapingFace(String name) { super(name); }

    abstract boolean covers(String cluster);
    abstract Run shape(String text, int start, int end, boolean rtl, UnicodeScript script, Locale language);
    abstract int[] ligatureCarets(int glyph);
}
