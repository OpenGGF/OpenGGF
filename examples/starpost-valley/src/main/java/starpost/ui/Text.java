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

    /** Letters of a script taller than Latin (Arabic, Devanagari, Thai) hang this far below their line's top. */
    public static int lift(SceneCanvas canvas, String text) {
        return text == null || isAscii(text) ? 0 : Math.max(0, (canvas.textHeight(text) - 12) / 2);
    }

    /** True for scripts whose letters need about twice a Latin line. */
    public static boolean tall(SceneCanvas canvas, String text) {
        return lift(canvas, text) >= 3;
    }

    /**
     * Text kept in the engine's lettering. The engine draws a line of plain Latin letters in the wider
     * menu font, which takes more room and would mix two fonts in one block.
     */
    public static String hosted(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\u2060' || ch > 0xFF && (ch < 0x2000 || ch > 0x206F)) {
                return text;        // already so, or in letters the menu font lacks
            }
        }
        return text + '\u2060';
    }

    /** {@link #hosted} in every language but English, whose short names keep the wider menu font. */
    public static String lettered(String text, String languageTag) {
        return languageTag == null || languageTag.isEmpty() || languageTag.startsWith("en") ? text : hosted(text);
    }

    /** Text with a one-pixel drop shadow, readable over any background; tall scripts stay level with Latin ones. */
    public static void shadow(SceneCanvas canvas, String text, int x, int y, int argb) {
        int top = y - lift(canvas, text);
        canvas.text(text, x + 1, top + 1, 0xC0000000);
        canvas.text(text, x, top, argb);
    }

    public static void centred(SceneCanvas canvas, String text, int y, int argb) {
        shadow(canvas, text, (canvas.width() - canvas.textWidth(text)) / 2, y, argb);
    }

    public static void right(SceneCanvas canvas, String text, int right, int y, int argb) {
        shadow(canvas, text, right - canvas.textWidth(text), y, argb);
    }

    /** A panel's heading: a title at the left, a note at the right, both in narrower letters when they would meet. */
    public static void heading(SceneCanvas canvas, String title, String note, int x, int y, int width, int titleArgb,
            int noteArgb) {
        if (canvas.textWidth(title) + canvas.textWidth(note) > width - 12) {
            title = hosted(title);
            note = hosted(note);
        }
        shadow(canvas, title, x, y, titleArgb);
        right(canvas, note, x + width, y, noteArgb);
    }

    /** CompactFont when ASCII, falling back to {@link SceneCanvas#text} for non-ASCII scripts. */
    public static void compact(SceneCanvas canvas, String text, int x, int y, int scale, int argb) {
        if (isAscii(text)) {
            com.openggf.mods.ui.CompactFont.draw(canvas, text, x, y, scale, argb);
        } else {
            canvas.text(hosted(text), x, y - lift(canvas, text), argb);
        }
    }

    /** Shadowed CompactFont when ASCII, falling back to {@link #shadow} for non-ASCII scripts. */
    public static void compactShadow(SceneCanvas canvas, String text, int x, int y, int scale, int argb, int shadow) {
        if (isAscii(text)) {
            com.openggf.mods.ui.CompactFont.shadowed(canvas, text, x, y, scale, argb, shadow);
        } else {
            shadow(canvas, hosted(text), x, y, argb);
        }
    }

    /** Width of {@link #compact} text. */
    public static int compactWidth(SceneCanvas canvas, String text, int scale) {
        return isAscii(text)
                ? com.openggf.mods.ui.CompactFont.width(text, scale)
                : canvas.textWidth(hosted(text));
    }

    /** Fitted compact line when ASCII, or fitted canvas text for non-ASCII scripts. */
    public static void compactFit(SceneCanvas canvas, String text, int x, int y, int width, int scale, int argb,
            int shadow) {
        if (isAscii(text)) {
            com.openggf.mods.ui.CompactFont.shadowed(canvas,
                    com.openggf.mods.ui.CompactFont.fit(text, width, scale), x, y, scale, argb, shadow);
        } else {
            shadow(canvas, fit(canvas, hosted(text), width), x, y, argb);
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
        String narrow = hosted(text);
        if (canvas.textWidth(narrow) <= width) {
            return narrow;
        }
        BreakIterator chars = BreakIterator.getCharacterInstance();
        chars.setText(text);
        String best = "";
        for (int end = chars.next(); end != BreakIterator.DONE; end = chars.next()) {
            String candidate = hosted(text.substring(0, end).stripTrailing());
            if (canvas.textWidth(candidate) <= width) {
                best = candidate;
            } else {
                break;
            }
        }
        return best.isEmpty() ? text.substring(0, text.offsetByCodePoints(0, 1)) : best;
    }

    /** Key hints set apart by wide gaps, as rows no wider than {@code width}; a hint is never split. */
    public static List<String> hints(SceneCanvas canvas, String text, int width) {
        List<String> rows = new ArrayList<>();
        String row = "";
        for (String hint : text.split(" {2,}")) {
            String next = row.isEmpty() ? hint : row + "   " + hint;
            if (!row.isEmpty() && canvas.textWidth(hosted(next)) > width) {
                rows.add(hosted(row));
                next = hint;
            }
            row = next;
        }
        rows.add(hosted(row));
        return rows;
    }

    /** One line of description: menu font when it fits, CompactFont for ASCII, fitted menu font otherwise. */
    public static void note(SceneCanvas canvas, String text, int x, int y, int width, int argb) {
        if (canvas.textWidth(text) <= width) {
            shadow(canvas, text, x, y, argb);
        } else if (isAscii(text)) {
            com.openggf.mods.ui.CompactFont.shadowed(canvas, com.openggf.mods.ui.CompactFont.fit(text, width, 1),
                    x, y + 2, 1, argb, 0xFF000000);
        } else {
            shadow(canvas, fit(canvas, hosted(text), width), x, y, argb);
        }
    }

    /**
     * A description at the foot of a panel: {@link #note} when one line holds it, else two lines of the
     * engine's lettering, the second at {@code y} and the first above it.
     */
    public static void notes(SceneCanvas canvas, String text, int x, int y, int width, int argb, String languageTag) {
        List<String> rows = noteRows(canvas, text, width, languageTag);
        if (rows.size() < 2) {
            note(canvas, rows.get(0), x, y, width, argb);
            return;
        }
        shadow(canvas, rows.get(0), x, y - notePitch(canvas, text), argb);
        shadow(canvas, fit(canvas, rows.get(1), width), x, y, argb);
    }

    /** The lines {@link #notes} needs: one when the text fits, or when the compact font takes it. */
    public static List<String> noteRows(SceneCanvas canvas, String text, int width, String languageTag) {
        String line = isAscii(text) ? text : lettered(text, languageTag);
        return isAscii(text) || canvas.textWidth(line) <= width ? List.of(line) : wrap(canvas, text, width, languageTag);
    }

    public static int notePitch(SceneCanvas canvas, String text) {
        return tall(canvas, text) ? 13 : 11;
    }

    /** Splits text into lines no wider than {@code width} pixels (locale-aware BreakIterator). */
    public static List<String> wrap(SceneCanvas canvas, String text, int width) {
        return wrap(canvas, text, width, "");
    }

    /** Locale-aware line wrapping measured via {@link SceneCanvas#textWidth}; the lines share one lettering. */
    public static List<String> wrap(SceneCanvas canvas, String text, int width, String languageTag) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            lines.add("");
            return lines;
        }
        boolean ascii = isAscii(text.replace("\n", ""));
        Locale locale = (languageTag == null || languageTag.isEmpty())
                ? Locale.ROOT : Locale.forLanguageTag(languageTag);
        for (String paragraph : text.split("\n", -1)) {
            if (paragraph.isEmpty() || width <= 0 || lineWidth(canvas, paragraph, ascii) <= width) {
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
                if (!line.isEmpty() && lineWidth(canvas, candidate.stripTrailing(), ascii) > width) {
                    lines.add(line.toString().stripTrailing());
                    line.setLength(0);
                    chunk = chunk.stripLeading();
                }
                if (line.isEmpty() && lineWidth(canvas, chunk.stripTrailing(), ascii) > width) {
                    BreakIterator chars = BreakIterator.getCharacterInstance(locale);
                    chars.setText(chunk);
                    int cs = chars.first();
                    for (int ce = chars.next(); ce != BreakIterator.DONE; cs = ce, ce = chars.next()) {
                        String g = chunk.substring(cs, ce);
                        if (!line.isEmpty() && lineWidth(canvas, line + g, ascii) > width) {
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
        if (!ascii) {
            lines.replaceAll(Text::hosted);
        }
        return lines;
    }

    private static int lineWidth(SceneCanvas canvas, String line, boolean ascii) {
        return canvas.textWidth(ascii ? line : hosted(line));
    }
}
