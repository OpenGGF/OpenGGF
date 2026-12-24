package com.openggf.graphics.text;

import com.openggf.platform.text.FontShaper;

import java.io.IOException;
import java.io.InputStream;
import java.lang.Character.UnicodeScript;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/** A bundled OpenType font shaped and rasterized by the host platform. */
final class HostShapedFace extends ShapingFace {
    private static final int[] NO_CARETS = new int[0];

    private final Set<UnicodeScript> scripts;
    private final Map<Integer, GlyphBitmap> bitmaps = new HashMap<>();
    private final FontShaper.Font font;

    HostShapedFace(String name, FontShaper shaper, String resource, int pixels, Set<UnicodeScript> scripts) {
        super(name);
        this.scripts = scripts;
        font = open(shaper, resource, pixels);
    }

    private static FontShaper.Font open(FontShaper shaper, String resource, int pixels) {
        try (InputStream in = HostShapedFace.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) throw new IOException("missing resource " + resource);
            return shaper.open(in.readAllBytes(), pixels);
        } catch (IOException e) {
            Logger.getLogger(HostShapedFace.class.getName())
                    .log(Level.WARNING, "Host font " + resource + " is unavailable", e);
            return null;
        }
    }

    @Override boolean available() { return font != null; }
    @Override int ascent() { return font == null ? 0 : font.ascent(); }
    @Override int descent() { return font == null ? 0 : font.descent(); }

    @Override boolean supportsScript(UnicodeScript script) {
        return scripts.contains(script) || script == UnicodeScript.COMMON || script == UnicodeScript.INHERITED;
    }

    @Override synchronized boolean covers(String cluster) {
        return font != null && cluster.codePoints()
                .allMatch(codePoint -> BitmapFaceBase.ignorable(codePoint) || font.covers(codePoint));
    }

    @Override synchronized Run shape(String text, int start, int end, boolean rtl, UnicodeScript script,
                                     Locale language) {
        if (font == null) return null;
        FontShaper.Run run = font.shape(text, start, end, rtl, language);
        int count = run.glyphs().length;
        return new Run(run.glyphs(), run.clusters(), run.advances(), new int[count], new int[count]);
    }

    @Override synchronized GlyphBitmap bitmap(int glyph) {
        return bitmaps.computeIfAbsent(glyph, id -> {
            FontShaper.Coverage drawn = font.coverage(id);
            return new GlyphBitmap(drawn.width(), drawn.height(), drawn.left(), drawn.top(), drawn.alpha());
        });
    }

    /** Hosts do not report ligature carets, so the caller divides a ligature evenly. */
    @Override int[] ligatureCarets(int glyph) { return NO_CARETS; }
}
