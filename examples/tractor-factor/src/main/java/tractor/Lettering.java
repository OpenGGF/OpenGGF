package tractor;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.TextLayout;

import java.lang.Character.UnicodeScript;
import java.util.List;
import java.util.Locale;

/**
 * A string in the first face that has its letters: one of the menu's two pixel faces, or the
 * engine's own lettering for scripts that join, stack or run right to left. Every face is placed
 * by the top of its seven-pixel capitals, with {@code above} more rows over them.
 */
record Lettering(Face face, String text, int width, int above, int height) {
    enum Face { SIGN, NAME, ENGINE }

    private static final String SIGN_LETTERS = " ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.:-_/+=><!?%[]()*,'&;@$#";

    /** Heavy capitals, for the gauge, the badges and the rubber stamp. */
    static Lettering sign(SceneCanvas c, String text) {
        String capitals = text.toUpperCase(Locale.ROOT);
        if (capitals.chars().allMatch(letter -> SIGN_LETTERS.indexOf(letter) >= 0)) return set(c, Face.SIGN, capitals);
        return named(capitals) ? set(c, Face.NAME, capitals) : set(c, Face.ENGINE, text);
    }

    /** A sentence or a menu row. */
    static Lettering line(SceneCanvas c, String text) {
        return set(c, named(text) ? Face.NAME : Face.ENGINE, text);
    }

    /** A sentence in as many lines as it needs. */
    static List<Lettering> lines(SceneCanvas c, String text, int room) {
        return TextLayout.wrap(text, room, part -> line(c, part).width).stream().map(part -> line(c, part)).toList();
    }

    private static boolean named(String text) {
        return text.codePoints().allMatch(c -> NameFont.covers(c) && separate(UnicodeScript.of(c))
                && Character.getType(c) != Character.FORMAT);
    }

    /** Whether a script's letters stand side by side, left to right. */
    private static boolean separate(UnicodeScript script) {
        return switch (script) {
            case COMMON, LATIN, CYRILLIC, GREEK, HAN, HIRAGANA, KATAKANA, HANGUL -> true;
            default -> false;
        };
    }

    private static Lettering set(SceneCanvas c, Face face, String text) {
        return switch (face) {
            case SIGN -> new Lettering(face, text, CompactFont.width(text, 1), 0, 7);
            case NAME -> new Lettering(face, text, NameFont.width(text), NameFont.BASELINE - 7, NameFont.LINE_HEIGHT);
            case ENGINE -> {
                int height = c.textHeight(text);
                yield new Lettering(face, text, c.textWidth(text), (height - 7) / 2, height);
            }
        };
    }

    Lettering fit(SceneCanvas c, int room) {
        if (width <= room) return this;
        return set(c, face, TextLayout.ellipsis(text, room, cut -> set(c, face, cut).width));
    }

    /** Draws with the top-left of the capitals at (x, y). */
    void draw(PixelCanvas c, int x, int y, int argb) {
        switch (face) {
            case SIGN -> CompactFont.draw(c, text, x, y, 1, argb);
            case NAME -> NameFont.draw(c, text, x, y - above, argb);
            case ENGINE -> c.text(text, x, y - above, argb);
        }
    }

    /** The same letters with every pixel {@code scale} times as large. */
    void draw(PixelCanvas c, int x, int y, int scale, int argb) {
        draw(new Enlarged(c, x, y, scale), 0, 0, argb);
    }

    private record Enlarged(PixelCanvas canvas, int left, int top, int scale) implements PixelCanvas {
        @Override public int width() { return canvas.width(); }
        @Override public int height() { return canvas.height(); }
        @Override public void fill(int x, int y, int w, int h, int argb) {
            canvas.fill(left + x * scale, top + y * scale, w * scale, h * scale, argb);
        }
    }
}
