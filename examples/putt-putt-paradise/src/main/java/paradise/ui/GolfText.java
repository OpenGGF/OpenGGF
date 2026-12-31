package paradise.ui;

import com.openggf.mods.ui.CompactFont;

import java.util.Objects;

/** Small code-drawn 5x7 font and screen primitives. No bitmap/ROM payloads or camera mutation. */
public final class GolfText {
    public static final int CREAM = 0xFFF3CB;
    public static final int GOLD = 0xFFD45B;
    public static final int INK = 0x123C48;
    public static final int BLUE = 0x205B73;
    public static final int GREEN = 0x278B69;
    public static final int CYAN = 0x61D7ED;
    public static final int PINK = 0xFA72AC;

    private static final String COMPACT_PUNCTUATION = ".:-_/+=><!?%[]()*,'&;@$#";

    private GolfText() { }

    /** True when every character in {@code text} has a native {@link CompactFont} glyph. */
    public static boolean covers(String text) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ') continue;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) continue;
            if (COMPACT_PUNCTUATION.indexOf(c) >= 0) continue;
            return false;
        }
        return true;
    }

    /**
     * True when {@code text} has letters that join, stack or run from right to left (Arabic, Urdu, Hindi,
     * Bengali, Thai), which only the host's shaped text can draw.
     */
    public static boolean needsShaping(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            switch (Character.UnicodeScript.of(c)) {
                case COMMON, LATIN, GREEK, CYRILLIC, HAN, HIRAGANA, KATAKANA, HANGUL, BOPOMOFO -> { }
                default -> { return true; }
            }
        }
        return false;
    }

    /** {@code text} without invisible characters such as direction marks, for which bitmap fonts draw a box. */
    public static String visible(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.getType(text.charAt(i)) != Character.FORMAT) continue;
            var kept = new StringBuilder(text.length());
            text.codePoints().filter(c -> Character.getType(c) != Character.FORMAT).forEach(kept::appendCodePoint);
            return kept.toString();
        }
        return text;
    }

    public static void panel(GolfCanvas target, int x, int y, int width, int height, int rgb, float alpha) {
        if (width <= 0 || height <= 0 || alpha <= 0) return;
        target.rect(x, y, width, height, rgb, alpha);
    }

    public static void frame(GolfCanvas target, int x, int y, int width, int height, int rgb) {
        panel(target, x, y, width, 1, rgb, 1); panel(target, x, y + height - 1, width, 1, rgb, 1);
        panel(target, x, y, 1, height, rgb, 1); panel(target, x + width - 1, y, 1, height, rgb, 1);
    }

    public static void line(GolfCanvas target, int x1, int y1, int x2, int y2, int rgb) {
        int dx = Math.abs(x2 - x1), sx = x1 < x2 ? 1 : -1;
        int dy = -Math.abs(y2 - y1), sy = y1 < y2 ? 1 : -1, error = dx + dy;
        while (true) {
            panel(target, x1, y1, 1, 1, rgb, 1);
            if (x1 == x2 && y1 == y2) break;
            int twice = 2 * error;
            if (twice >= dy) { error += dy; x1 += sx; }
            if (twice <= dx) { error += dx; y1 += sy; }
        }
    }

    public static int width(String text, int scale) {
        return CompactFont.width(text, scale);
    }

    public static String fit(String text, int pixels, int scale) {
        return CompactFont.fit(text, pixels, scale);
    }

    public static void draw(GolfCanvas target, String text, int x, int y) { draw(target, text, x, y, 1, CREAM); }

    public static void draw(GolfCanvas target, String text, int x, int y, int scale, int rgb) {
        Objects.requireNonNull(target, "target");
        glyphs(text, x, y, scale, (rx, ry, width, height) -> panel(target, rx, ry, width, height, rgb, 1));
    }

    /** Receives one horizontal run of lit glyph pixels. */
    @FunctionalInterface
    public interface RunSink { void run(int x, int y, int width, int height); }

    /** Rasterizes code-drawn glyph rows into runs; callers choose clipping, colour and alpha. */
    public static void glyphs(String text, int x, int y, int scale, RunSink sink) {
        CompactFont.glyphs(text, x, y, scale, sink::run);
    }

    public static void centered(GolfCanvas target, String text, int viewportWidth, int y, int scale, int rgb) {
        draw(target, text, (viewportWidth - width(text, scale)) / 2, y, scale, rgb);
    }

    public static void meter(GolfCanvas target, int x, int y, int width, int value, int maximum) {
        if (maximum < 1) throw new IllegalArgumentException("Positive meter maximum required");
        panel(target, x, y, width, 8, INK, 1);
        int fill = (width - 2) * Math.clamp(value, 0, maximum) / maximum;
        panel(target, x + 1, y + 1, fill, 6, GOLD, 1);
        frame(target, x, y, width, 8, CREAM);
    }
}
