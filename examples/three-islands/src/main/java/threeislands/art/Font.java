package threeislands.art;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.AtlasFont;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import threeislands.view.TextWrap;

/**
 * The game's mixed-case pixel font from {@code text/font.txt}, kept in one white atlas and
 * tinted when drawn. Strings containing characters the atlas lacks fall back to
 * {@link SceneCanvas#text} so every script renders cleanly.
 */
public final class Font {
    public static final int HEIGHT = 9;
    public static final int LINE = 11;
    private final AtlasFont atlas;
    private final Set<Character> glyphs = new HashSet<>();

    public Font(byte[] text) {
        atlas = AtlasFont.parse(text, HEIGHT, AtlasFont.GlyphCase.EXACT_FIRST, '?');
        for (String line : new String(text, StandardCharsets.UTF_8).split("\n")) {
            String header = line.strip();
            if (header.length() == 3 && header.startsWith("= ")) {
                glyphs.add(header.charAt(2));
            }
        }
    }

    /** True when every character in {@code text} can be drawn by the mod's own atlas font. */
    public boolean ownFont(String text) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ' && !glyphs.contains(c) && !glyphs.contains(Character.toUpperCase(c))) {
                return false;
            }
        }
        return true;
    }

    public int width(String text) { return atlas.width(text); }

    public int width(SceneCanvas canvas, String text) {
        return ownFont(text) ? atlas.width(text) : canvas.textWidth(text);
    }

    public int lineHeight(SceneCanvas canvas, String text) {
        return ownFont(text) ? LINE : Math.max(LINE, canvas.textHeight(text) + 1);
    }

    /**
     * How far the letters of {@code text} stand below the y it is drawn at, beyond where the mod's
     * own font puts them: 0 in that font, a few pixels in scripts that carry marks above.
     */
    public int above(SceneCanvas canvas, String text) {
        return ownFont(text) ? 0 : Math.max(0, (canvas.textHeight(text) - HEIGHT - 1) / 2);
    }

    /** {@link #draw} with the letters level with own-font text drawn at {@code y}. */
    public void level(SceneCanvas canvas, String text, int x, int y, int argb) {
        draw(canvas, text, x, y - above(canvas, text), argb);
    }

    public void draw(SceneCanvas canvas, String text, int x, int y, int argb) {
        draw(canvas, text, x, y, argb, 1);
    }

    public void draw(SceneCanvas canvas, String text, int x, int y, int argb, boolean forceCanvas) {
        if (!forceCanvas && ownFont(text)) atlas.draw(canvas, text, x, y, argb, 1);
        else canvas.text(text, x, y, argb);
    }

    public void draw(SceneCanvas canvas, String text, int x, int y, int argb, int scale) {
        if (ownFont(text)) atlas.draw(canvas, text, x, y, argb, scale);
        else canvas.text(text, x, y, argb);
    }

    /** Text with a one-pixel dark drop shadow, for drawing over scenery. */
    public void shadowed(SceneCanvas canvas, String text, int x, int y, int argb) {
        if (ownFont(text)) {
            draw(canvas, text, x + 1, y + 1, 0xC0000000);
            draw(canvas, text, x, y, argb);
        } else {
            canvas.text(text, x, y, argb);
        }
    }

    public void shadowed(SceneCanvas canvas, String text, int x, int y, int argb, int scale) {
        if (ownFont(text)) {
            draw(canvas, text, x + scale, y + scale, 0xC0000000, scale);
            draw(canvas, text, x, y, argb, scale);
        } else {
            canvas.text(text, x, y, argb);
        }
    }

    public void centered(SceneCanvas canvas, String text, int centreX, int y, int argb) {
        shadowed(canvas, text, centreX - width(canvas, text) / 2, y, argb);
    }

    /** Word-wraps {@code text} to {@code maxWidth} pixels using the locale's line breaks. */
    public List<String> wrap(SceneCanvas canvas, String text, int maxWidth, String languageTag) {
        boolean own = ownFont(text);
        return TextWrap.wrap(text, maxWidth, own ? this::width : canvas::textWidth, languageTag);
    }

    /** Legacy space-only wrap retained for pure ASCII callers. */
    public List<String> wrap(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (word.isEmpty()) continue;
            String candidate = line.length() == 0 ? word : line + " " + word;
            if (width(candidate) > maxWidth && line.length() > 0) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines;
    }
}
