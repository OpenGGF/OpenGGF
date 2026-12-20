package towerdefense.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.AtlasFont;
import java.nio.charset.StandardCharsets;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Original text glyphs shared with Slay; framework owns parsing, atlas packing and metrics.
 * Strings outside the bitmap font's glyph set fall back to {@link SceneCanvas#text} so every
 * OpenGGF locale draws with full shaping, joining and right-to-left order.
 */
public final class PixelFont {
    private static final int HEIGHT = 5;
    private final AtlasFont font;
    private final Set<Character> glyphs = new HashSet<>();

    public PixelFont(byte[] bytes) {
        font = AtlasFont.parse(bytes, HEIGHT);
        for (String line : new String(bytes, StandardCharsets.UTF_8).split("\n")) {
            String header = line.strip();
            if (header.length() == 3 && header.startsWith("= ")) {
                glyphs.add(Character.toUpperCase(header.charAt(2)));
            }
        }
    }

    public boolean ownFont(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ' && !glyphs.contains(Character.toUpperCase(c))) return false;
        }
        return true;
    }

    public int width(String text) { return font.width(text); }

    public int width(SceneCanvas canvas, String text, int scale) {
        return ownFont(text) ? font.width(text) * scale : canvas.textWidth(text);
    }

    public int lineHeight(SceneCanvas canvas, String text, int scale) {
        return ownFont(text) ? HEIGHT * scale + 3 : Math.max(10, canvas.textHeight(text));
    }

    public void text(SceneCanvas canvas, String text, int x, int y, int color) { text(canvas, text, x, y, color, 1); }

    public void text(SceneCanvas canvas, String text, int x, int y, int color, int scale) {
        if (ownFont(text)) font.draw(canvas, text, x, y, color, scale);
        else canvas.text(text, x, y, color);
    }

    public void centered(SceneCanvas canvas, String text, int cx, int y, int color, int scale) {
        if (ownFont(text)) {
            int x = cx - font.width(text) * scale / 2;
            font.draw(canvas, text, x + scale, y + scale, 0xFF10151E, scale);
            font.draw(canvas, text, x, y, color, scale);
        } else {
            int w = canvas.textWidth(text);
            int x = Math.max(2, Math.min(canvas.width() - w - 2, cx - w / 2));
            canvas.text(text, x, y, color);
        }
    }

    public List<String> wrap(SceneCanvas canvas, String text, int maxWidth, int scale, String languageTag) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            if (paragraph.isEmpty()) {
                lines.add("");
                continue;
            }
            BreakIterator breaks = BreakIterator.getLineInstance(Locale.forLanguageTag(languageTag));
            breaks.setText(paragraph);
            StringBuilder current = new StringBuilder();
            int start = breaks.first();
            for (int end = breaks.next(); end != BreakIterator.DONE; start = end, end = breaks.next()) {
                String token = paragraph.substring(start, end);
                String candidate = (current.toString() + token).stripTrailing();
                if (!current.isEmpty() && width(canvas, candidate, scale) > maxWidth) {
                    lines.add(current.toString().stripTrailing());
                    current.setLength(0);
                    current.append(token.stripLeading());
                } else {
                    current.append(token);
                }
            }
            if (!current.isEmpty()) lines.add(current.toString().stripTrailing());
        }
        return lines;
    }
}
