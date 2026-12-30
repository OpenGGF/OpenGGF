package paradise.ui;

import com.openggf.graphics.GraphicsManager;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.TextLayout;

import java.nio.FloatBuffer;
import java.util.Objects;
import java.util.function.IntUnaryOperator;

/**
 * Immutable screen-space drawing view: translation, opacity and a clip to the viewport.
 * Animated panels can slide past an edge or fade without queueing geometry outside the
 * selected logical screen.
 *
 * <p>Text is placed by the top of its seven-pixel capitals, and comes in three kinds of
 * {@link Letters}. The code-drawn ones and {@link NameFont} have capitals of the same height and
 * width, so one layout serves both; accents and tails reach {@link #ACCENTS} rows beyond them.
 * Shaped text is placed by the top of its line, which is {@link #textHeight} rows high.</p>
 */
public final class GolfCanvas implements PixelCanvas {
    /** COMPACT: English in the code-drawn font. NAME: every other alphabet, and Chinese, Japanese and Korean. SHAPED: joined or right-to-left scripts. */
    public enum Letters { COMPACT, NAME, SHAPED }

    /** The letters of the player's language; {@code shapedLine} is the height of a line of shaped text. */
    public record Lettering(Letters letters, int shapedLine) {
        public Lettering {
            Objects.requireNonNull(letters, "letters");
            if (shapedLine < 1) throw new IllegalArgumentException("Line height");
        }
        public static Lettering compact() { return new Lettering(Letters.COMPACT, GolfMessages.SHAPED_LINE); }
        /** True when lines are placed as in English, by seven-pixel capitals. */
        public boolean capitals() { return letters != Letters.SHAPED; }
    }

    /** Rows an accent takes above the capitals of {@link NameFont}, and a tail below them. */
    public static final int ACCENTS = 3;
    private static final int CAPITALS = 7;

    @FunctionalInterface
    interface Rectangles {
        void rect(int x, int y, int width, int height, int rgb, float alpha);
    }

    /** Presentation storage owned by one menu or course. Pending passes keep their own vertices. */
    public static final class Buffers {
        FloatBuffer spare;

        public GolfCanvas canvas(GraphicsManager graphics, int width, int height, Lettering lettering) {
            return new GolfCanvas(new GolfRectBatch(graphics, height, this), width, height, lettering);
        }
    }

    private final Rectangles target;
    private final int width, height, dx, dy;
    private final float alpha;
    private final Lettering lettering;

    public GolfCanvas(GraphicsManager graphics, int width, int height) {
        this(graphics, width, height, Lettering.compact());
    }
    public GolfCanvas(GraphicsManager graphics, int width, int height, Lettering lettering) {
        this(new GolfRectBatch(graphics, height, new Buffers()), width, height, lettering);
    }
    GolfCanvas(Rectangles target, int width, int height, Lettering lettering) {
        this(target, width, height, 0, 0, 1, lettering);
    }
    private GolfCanvas(Rectangles target, int width, int height, int dx, int dy, float alpha, Lettering lettering) {
        this.target = target;
        if (width < 1 || height < 1) throw new IllegalArgumentException("Canvas size");
        this.width = width; this.height = height; this.dx = dx; this.dy = dy;
        this.alpha = Math.clamp(alpha, 0f, 1f);
        this.lettering = Objects.requireNonNull(lettering, "lettering");
    }

    @Override public int width() { return width; }
    @Override public int height() { return height; }
    public Lettering lettering() { return lettering; }
    /** Rows a one-line panel keeps free above the capitals for accents: none in English. */
    public int accents() { return lettering.letters() == Letters.NAME ? ACCENTS : 0; }
    public GolfCanvas offset(int x, int y) { return new GolfCanvas(target, width, height, dx + x, dy + y, alpha, lettering); }
    public GolfCanvas fade(float opacity) { return new GolfCanvas(target, width, height, dx, dy, alpha * opacity, lettering); }

    /** What is drawn of {@code text}: the direction marks around inserted names count only in shaped text. */
    private static String shown(String text) {
        return text == null ? "" : GolfText.needsShaping(text) ? text : GolfText.visible(text);
    }

    /** Enlarged lettering stays in the code-drawn font where it can; the name font covers the rest. */
    private Letters face(String text, int scale) {
        if (GolfText.needsShaping(text)) return Letters.SHAPED;
        return (scale > 1 || lettering.letters() == Letters.COMPACT) && GolfText.covers(text) ? Letters.COMPACT : Letters.NAME;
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
            target.rect(left, top, right - left, bottom - top, rgb, Math.min(1f, a));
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

    /** The largest scale up to {@code most} at which {@code text} is at most {@code pixels} wide; shaped text has one size. */
    public int scale(String text, int most, int pixels) {
        if (GolfText.needsShaping(text)) return 1;
        // Threefold accents would reach out of the card that holds them.
        for (int scale = GolfText.covers(text) ? most : Math.min(2, most); scale > 1; scale--)
            if (textWidth(text, scale) <= pixels) return scale;
        return 1;
    }

    public int textWidth(String text, int scale) {
        String shown = shown(text);
        return shown.isEmpty() ? 0 : width(face(shown, scale), shown, scale);
    }
    private int width(Letters face, String text, int scale) {
        return switch (face) {
            case COMPACT -> GolfText.width(text, scale);
            case NAME -> NameFont.width(text) * scale;
            case SHAPED -> PixelCanvas.super.textWidth(text);
        };
    }

    public int textHeight(String text, int scale) {
        return GolfText.needsShaping(text) ? lettering.shapedLine() : CAPITALS * scale;
    }

    public String fit(String text, int pixels, int scale) {
        String shown = shown(text);
        if (shown.isEmpty()) return "";
        return switch (face(shown, scale)) {
            case COMPACT -> GolfText.fit(shown, pixels, scale);
            case NAME -> NameFont.fit(shown, Math.max(0, pixels) / scale);
            case SHAPED -> TextLayout.ellipsis(shown, Math.max(0, pixels), s -> PixelCanvas.super.textWidth(s));
        };
    }

    public void text(String text, int x, int y, int scale, int rgb) { text(text, x, y, scale, rgb, 1); }
    public void text(String text, int x, int y, int scale, int rgb, float opacity) {
        String shown = shown(text);
        if (!shown.isEmpty()) draw(face(shown, scale), shown, x, y, scale, rgb, opacity);
    }
    private void draw(Letters face, String text, int x, int y, int scale, int rgb, float opacity) {
        switch (face) {
            case COMPACT -> GolfText.glyphs(text, x, y, scale, (rx, ry, w, h) -> rect(rx, ry, w, h, rgb, opacity));
            case NAME -> NameFont.glyphs(text, 0, CAPITALS - NameFont.BASELINE,
                    (rx, ry, w, h) -> rect(x + rx * scale, y + ry * scale, w * scale, h * scale, rgb, opacity));
            case SHAPED -> {
                int a = Math.clamp(Math.round(opacity * 255f), 0, 255);
                if (a > 0) PixelCanvas.super.text(text, x, y, (a << 24) | (rgb & 0xFFFFFF));
            }
        }
    }
    /** Drop-shadowed text keeps small HUD lettering readable over bright EHZ sky and grass. */
    public void shadowed(String text, int x, int y, int scale, int rgb) {
        String shown = shown(text);
        if (!shown.isEmpty()) shadowed(face(shown, scale), shown, x, y, scale, rgb);
    }
    private void shadowed(Letters face, String text, int x, int y, int scale, int rgb) {
        // Shaped text already includes a one-pixel dark outline.
        if (face != Letters.SHAPED) draw(face, text, x + Math.max(1, scale / 2), y + Math.max(1, scale / 2), scale, 0x0A1A24, 0.85f);
        draw(face, text, x, y, scale, rgb, 1);
    }
    /** Shadowed text that needs no shaping, each letter at the height {@code top} gives for its index. */
    public void spelled(String text, int x, int scale, int rgb, IntUnaryOperator top) {
        String shown = shown(text);
        Letters face = face(shown, scale);
        for (int i = 0, end; i < shown.length(); i = end) {
            end = shown.offsetByCodePoints(i, 1);
            String letter = shown.substring(i, end);
            shadowed(face, letter, x + width(face, shown.substring(0, end), scale) - width(face, letter, scale),
                    top.applyAsInt(i), scale, rgb);
        }
    }
    public void centered(String text, int y, int scale, int rgb) { text(text, (width - textWidth(text, scale)) / 2, y, scale, rgb); }
    public void centeredShadowed(String text, int y, int scale, int rgb) {
        shadowed(text, (width - textWidth(text, scale)) / 2, y, scale, rgb);
    }
}
