package starpost.ui;

import com.openggf.mods.scene.SceneCanvas;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Text and panel drawing in the engine's menu font, with safe fallback for every script. */
public final class Text {
    public static final int WHITE = 0xFFFFFFFF;
    public static final int YELLOW = 0xFFFFDB00;
    public static final int GREY = 0xFFB6B6B6;
    public static final int RED = 0xFFFF4949;
    public static final int GREEN = 0xFF92FF49;
    public static final int BLUE = 0xFF6DB6FF;
    /** The panels' fill and edge: Green Hill's deep night blue and its checker brown. */
    public static final int PANEL = 0xE0101848;
    public static final int EDGE = 0xFFB66D24;
    public static final int EDGE_DARK = 0xFF492400;

    private Text() {
    }

    /** True when every character is printable ASCII supported by {@link com.openggf.mods.ui.CompactFont}. */
    public static boolean isAscii(String text) {
        if (text == null || text.isEmpty()) {
            return true;
        }
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch < 0x20 || ch > 0x7E) {
                return false;
            }
        }
        return true;
    }

    /** True when every line in a multi-line block is ASCII (keeps font consistent across the block). */
    public static boolean allAscii(List<String> lines) {
        if (lines == null) {
            return true;
        }
        for (String line : lines) {
            if (!isAscii(line)) {
                return false;
            }
        }
        return true;
    }

    /** Line pitch for {@code text} in the engine menu font, respecting taller scripts. */
    public static int lineHeight(SceneCanvas canvas, String text) {
        return Math.max(12, canvas.textHeight(text == null ? "" : text) + 2);
    }

    /** Line pitch across a list of lines. */
    public static int lineHeight(SceneCanvas canvas, List<String> lines) {
        int h = 12;
        if (lines != null) {
            for (String line : lines) {
                h = Math.max(h, lineHeight(canvas, line));
            }
        }
        return h;
    }

    /** Text with a one-pixel drop shadow, readable over any background. */
    public static void shadow(SceneCanvas canvas, String text, int x, int y, int argb) {
        canvas.text(text, x + 1, y + 1, 0xC0000000);
        canvas.text(text, x, y, argb);
    }

    public static void centred(SceneCanvas canvas, String text, int y, int argb) {
        shadow(canvas, text, (canvas.width() - canvas.textWidth(text)) / 2, y, argb);
    }

    public static void right(SceneCanvas canvas, String text, int right, int y, int argb) {
        shadow(canvas, text, right - canvas.textWidth(text), y, argb);
    }

    /** CompactFont when ASCII, falling back to {@link SceneCanvas#text} for non-ASCII scripts. */
    public static void compact(SceneCanvas canvas, String text, int x, int y, int scale, int argb) {
        if (isAscii(text)) {
            com.openggf.mods.ui.CompactFont.draw(canvas, text, x, y, scale, argb);
        } else {
            canvas.text(text, x, y, argb);
        }
    }

    /** Shadowed CompactFont when ASCII, falling back to {@link #shadow} for non-ASCII scripts. */
    public static void compactShadow(SceneCanvas canvas, String text, int x, int y, int scale, int argb, int shadow) {
        if (isAscii(text)) {
            com.openggf.mods.ui.CompactFont.shadowed(canvas, text, x, y, scale, argb, shadow);
        } else {
            shadow(canvas, text, x, y, argb);
        }
    }

    /** Width of {@link #compact} text. */
    public static int compactWidth(SceneCanvas canvas, String text, int scale) {
        return isAscii(text)
                ? com.openggf.mods.ui.CompactFont.width(text, scale)
                : canvas.textWidth(text);
    }

    /** Fitted compact line when ASCII, or fitted canvas text for non-ASCII scripts. */
    public static void compactFit(SceneCanvas canvas, String text, int x, int y, int width, int scale, int argb,
            int shadow) {
        if (isAscii(text)) {
            com.openggf.mods.ui.CompactFont.shadowed(canvas,
                    com.openggf.mods.ui.CompactFont.fit(text, width, scale), x, y, scale, argb, shadow);
        } else {
            shadow(canvas, fit(canvas, text, width), x, y, argb);
        }
    }

    /** A framed panel: checker-brown edge, dark fill. */
    public static void panel(SceneCanvas canvas, int x, int y, int w, int h) {
        canvas.fill(x, y, w, h, PANEL);
        canvas.fill(x, y, w, 2, EDGE);
        canvas.fill(x, y + h - 2, w, 2, EDGE_DARK);
        canvas.fill(x, y, 2, h, EDGE);
        canvas.fill(x + w - 2, y, 2, h, EDGE_DARK);
    }

    /**
     * Shortens a name to fit a pixel width cleanly at grapheme boundaries (never splitting
     * combining marks or dropping English-only suffixes).
     */
    public static String fit(SceneCanvas canvas, String text, int width) {
        if (text == null || text.isEmpty() || width <= 0 || canvas.textWidth(text) <= width) {
            return text == null ? "" : text;
        }
        BreakIterator chars = BreakIterator.getCharacterInstance();
        chars.setText(text);
        int lastGood = 0;
        for (int end = chars.next(); end != BreakIterator.DONE; end = chars.next()) {
            String candidate = text.substring(0, end).stripTrailing();
            if (canvas.textWidth(candidate) <= width) {
                lastGood = end;
            } else {
                break;
            }
        }
        if (lastGood == 0) {
            return text.substring(0, text.offsetByCodePoints(0, 1));
        }
        return text.substring(0, lastGood).stripTrailing();
    }

    /** One line of description: menu font when it fits, CompactFont for ASCII, fitted menu font otherwise. */
    public static void note(SceneCanvas canvas, String text, int x, int y, int width, int argb) {
        if (canvas.textWidth(text) <= width) {
            shadow(canvas, text, x, y, argb);
        } else if (isAscii(text)) {
            com.openggf.mods.ui.CompactFont.shadowed(canvas, com.openggf.mods.ui.CompactFont.fit(text, width, 1),
                    x, y + 2, 1, argb, 0xFF000000);
        } else {
            shadow(canvas, fit(canvas, text, width), x, y, argb);
        }
    }

    /** Splits text into lines no wider than {@code width} pixels (locale-aware BreakIterator). */
    public static List<String> wrap(SceneCanvas canvas, String text, int width) {
        return wrap(canvas, text, width, "");
    }

    /** Locale-aware line wrapping measured via {@link SceneCanvas#textWidth}. */
    public static List<String> wrap(SceneCanvas canvas, String text, int width, String languageTag) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            lines.add("");
            return lines;
        }
        Locale locale = (languageTag == null || languageTag.isEmpty())
                ? Locale.ROOT : Locale.forLanguageTag(languageTag);
        for (String paragraph : text.split("\n", -1)) {
            if (paragraph.isEmpty() || width <= 0 || canvas.textWidth(paragraph) <= width) {
                lines.add(paragraph);
                continue;
            }
            BreakIterator br = BreakIterator.getLineInstance(locale);
            br.setText(paragraph);
            StringBuilder line = new StringBuilder();
            int start = br.first();
            for (int end = br.next(); end != BreakIterator.DONE; start = end, end = br.next()) {
                String chunk = paragraph.substring(start, end);
                String candidate = line + chunk;
                if (!line.isEmpty() && canvas.textWidth(candidate.stripTrailing()) > width) {
                    lines.add(line.toString().stripTrailing());
                    line.setLength(0);
                    chunk = chunk.stripLeading();
                }
                if (line.isEmpty() && canvas.textWidth(chunk.stripTrailing()) > width) {
                    BreakIterator chars = BreakIterator.getCharacterInstance(locale);
                    chars.setText(chunk);
                    int cs = chars.first();
                    for (int ce = chars.next(); ce != BreakIterator.DONE; cs = ce, ce = chars.next()) {
                        String g = chunk.substring(cs, ce);
                        if (!line.isEmpty() && canvas.textWidth(line + g) > width) {
                            lines.add(line.toString().stripTrailing());
                            line.setLength(0);
                        }
                        line.append(g);
                    }
                } else {
                    line.append(chunk);
                }
            }
            String tail = line.toString().stripTrailing();
            if (!tail.isEmpty() || lines.isEmpty()) {
                lines.add(tail);
            }
        }
        return lines;
    }
}
