package paradise.ui;

import com.openggf.graphics.GraphicsManager;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.TextLayout;

import java.util.Objects;

/**
 * Immutable screen-space drawing view: translation, opacity and a clip to the viewport.
 * Animated panels can slide past an edge or fade without queueing geometry outside the
 * selected logical screen. Every primitive is a {@link GolfText.Rect}. Implements
 * {@link PixelCanvas} so non-ASCII translated strings fall back to host-shaped text.
 */
public final class GolfCanvas implements PixelCanvas {
    private final GraphicsManager graphics;
    private final int width, height, dx, dy, unicodeLineHeight;
    private final float alpha;
    private final boolean forceUnicode;

    public GolfCanvas(GraphicsManager graphics, int width, int height) {
        this(graphics, width, height, 0, 0, 1, 12, false);
    }
    public GolfCanvas(GraphicsManager graphics, int width, int height, int unicodeLineHeight) {
        this(graphics, width, height, 0, 0, 1, unicodeLineHeight, false);
    }
    public GolfCanvas(GraphicsManager graphics, int width, int height, int unicodeLineHeight, boolean forceUnicode) {
        this(graphics, width, height, 0, 0, 1, unicodeLineHeight, forceUnicode);
    }
    private GolfCanvas(GraphicsManager graphics, int width, int height, int dx, int dy, float alpha, int unicodeLineHeight, boolean forceUnicode) {
        this.graphics = Objects.requireNonNull(graphics, "graphics");
        if (width < 1 || height < 1) throw new IllegalArgumentException("Canvas size");
        this.width = width; this.height = height; this.dx = dx; this.dy = dy;
        this.alpha = Math.clamp(alpha, 0f, 1f);
        this.unicodeLineHeight = Math.max(7, unicodeLineHeight);
        this.forceUnicode = forceUnicode;
    }

    @Override public int width() { return width; }
    @Override public int height() { return height; }
    public int unicodeLineHeight() { return unicodeLineHeight; }
    public GolfCanvas offset(int x, int y) { return new GolfCanvas(graphics, width, height, dx + x, dy + y, alpha, unicodeLineHeight, forceUnicode); }
    public GolfCanvas fade(float opacity) { return new GolfCanvas(graphics, width, height, dx, dy, alpha * opacity, unicodeLineHeight, forceUnicode); }
    public GolfCanvas uniformUnicode(boolean enabled) { return new GolfCanvas(graphics, width, height, dx, dy, alpha, unicodeLineHeight, enabled); }

    private static final String ATLAS_EXTRA = "\u00A3\u20AC\u00A9\u00AE\u00B0\u00BF\u00A1\u00AB\u00BB"
            + "\u2018\u2019\u201C\u201D\u00AC\u00D7\u00F7\u00BD\u00BE\u0394\u263A";

    /** Forces ASCII/atlas-only strings onto the proportional host face when uniformUnicode is active. */
    private String hostText(String text) {
        if (!forceUnicode || text == null || text.isEmpty()) return text;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch > 126 && ATLAS_EXTRA.indexOf(ch) < 0) return text;
        }
        return text + "\u2060";
    }

    private boolean useCompact(String text, int scale) {
        return scale > 1 ? GolfText.covers(text) : !forceUnicode && GolfText.covers(text);
    }

    @Override public void fill(int x, int y, int w, int h, int argb) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0 || w <= 0 || h <= 0) return;
        rect(x, y, w, h, argb & 0xFFFFFF, a / 255f);
    }

    public void rect(int x, int y, int w, int h, int rgb, float opacity) {
        int left = Math.max(0, x + dx), top = Math.max(0, y + dy);
        int right = Math.min(width, x + dx + w), bottom = Math.min(height, y + dy + h);
        float a = alpha * opacity;
        if (right > left && bottom > top && a > 0.004f)
            graphics.registerCommand(new GolfText.Rect(left, top, right - left, bottom - top, rgb, Math.min(1f, a)));
    }
    public void rect(int x, int y, int w, int h, int rgb) { rect(x, y, w, h, rgb, 1); }

    public void frame(int x, int y, int w, int h, int rgb) {
        rect(x, y, w, 1, rgb); rect(x, y + h - 1, w, 1, rgb); rect(x, y + 1, 1, h - 2, rgb); rect(x + w - 1, y + 1, 1, h - 2, rgb);
    }

    /** A panel with a soft one-pixel bevel, the HUD's common container. */
    public void panel(int x, int y, int w, int h, int fill, float opacity, int edge) {
        rect(x + 1, y + h, w, 1, 0x06101C, 0.45f * opacity);
        rect(x, y, w, h, fill, opacity);
        rect(x, y, w, 1, edge, 0.9f * opacity);
        rect(x, y + h - 1, w, 1, 0x000000, 0.25f * opacity);
    }

    public int textWidth(String text, int scale) {
        if (text == null || text.isEmpty()) return 0;
        return useCompact(text, scale) ? GolfText.width(text, scale) : PixelCanvas.super.textWidth(hostText(text));
    }

    public int textHeight(String text, int scale) {
        if (text == null || text.isEmpty()) return 7 * scale;
        return useCompact(text, scale) ? 7 * scale : unicodeLineHeight;
    }

    public String fit(String text, int pixels, int scale) {
        if (text == null || text.isEmpty()) return "";
        if (useCompact(text, scale)) return GolfText.fit(text, pixels, scale);
        return TextLayout.ellipsis(text, Math.max(0, pixels), s -> PixelCanvas.super.textWidth(hostText(s)));
    }

    public void text(String text, int x, int y, int scale, int rgb) { text(text, x, y, scale, rgb, 1); }
    public void text(String text, int x, int y, int scale, int rgb, float opacity) {
        if (text == null || text.isEmpty()) return;
        if (useCompact(text, scale)) {
            GolfText.glyphs(text, x, y, scale, (rx, ry, w, h) -> rect(rx, ry, w, h, rgb, opacity));
        } else {
            int a = Math.clamp(Math.round(opacity * 255f), 0, 255);
            if (a > 0) PixelCanvas.super.text(hostText(text), x, y, (a << 24) | (rgb & 0xFFFFFF));
        }
    }
    /** Drop-shadowed text keeps small HUD lettering readable over bright EHZ sky and grass. */
    public void shadowed(String text, int x, int y, int scale, int rgb) {
        if (text == null || text.isEmpty()) return;
        if (useCompact(text, scale)) {
            text(text, x + Math.max(1, scale / 2), y + Math.max(1, scale / 2), scale, 0x0A1A24, 0.85f);
            text(text, x, y, scale, rgb);
        } else {
            // Host-shaped Unicode text already includes a one-pixel dark outline.
            text(text, x, y, scale, rgb);
        }
    }
    public void centered(String text, int y, int scale, int rgb) { text(text, (width - textWidth(text, scale)) / 2, y, scale, rgb); }
    public void centeredShadowed(String text, int y, int scale, int rgb) {
        shadowed(text, (width - textWidth(text, scale)) / 2, y, scale, rgb);
    }
}
