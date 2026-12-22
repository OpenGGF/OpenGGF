package com.openggf.graphics.text;

import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.text.FontShaper;

import java.lang.Character.UnicodeScript;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Uses the host's shaper when it has one, and keeps native font classes off the bitmap text path. */
final class LazyOpenTypeFace extends ShapingFace {
    private final String resource;
    private final int pixels;
    private final Set<UnicodeScript> scripts;
    private boolean attempted;
    private ShapingFace delegate;

    LazyOpenTypeFace(String name, String resource, int pixels, Set<UnicodeScript> scripts) {
        super(name);
        this.resource = resource;
        this.pixels = pixels;
        this.scripts = Set.copyOf(scripts);
    }

    private synchronized ShapingFace resolve() {
        if (!attempted) {
            attempted = true;
            try {
                PlatformHost host = PlatformRuntime.host();
                FontShaper shaper = host == null ? null : host.fontShaper();
                delegate = shaper != null ? new HostShapedFace(name, shaper, resource, pixels, scripts)
                        : NativeFaceFactory.create(name, resource, pixels, scripts);
            } catch (LinkageError unavailable) {
                Logger.getLogger(LazyOpenTypeFace.class.getName())
                        .log(Level.WARNING, "OpenType font support is unavailable", unavailable);
            }
        }
        return delegate;
    }

    @Override boolean supportsScript(UnicodeScript script) {
        return scripts.contains(script) || script == UnicodeScript.COMMON || script == UnicodeScript.INHERITED;
    }

    @Override boolean available() { return resolve() != null && delegate.available(); }
    @Override int ascent() { return available() ? delegate.ascent() : 0; }
    @Override int descent() { return available() ? delegate.descent() : 0; }
    @Override boolean covers(String cluster) { return available() && delegate.covers(cluster); }
    @Override GlyphBitmap bitmap(int glyph) { return delegate.bitmap(glyph); }
    @Override int[] ligatureCarets(int glyph) { return delegate.ligatureCarets(glyph); }

    @Override Run shape(String text, int start, int end, boolean rtl, UnicodeScript script, Locale language) {
        return available() ? delegate.shape(text, start, end, rtl, script, language) : null;
    }

    private static final class NativeFaceFactory {
        static ShapingFace create(String name, String resource, int pixels, Set<UnicodeScript> scripts) {
            return new OpenTypeFace(name, resource, pixels, scripts);
        }
    }
}
