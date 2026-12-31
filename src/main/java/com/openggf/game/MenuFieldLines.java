package com.openggf.game;

import com.openggf.graphics.PixelFont;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.platform.text.Graphemes;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;

/**
 * Label/value reading lines for details and diagnostic pages. Values wrap by measured
 * {@link MenuChrome#compactWidth} at spaces, Japanese line breaks or path punctuation, never at a fixed
 * character count. Every drawable character survives: joining a field's lines in order
 * reproduces its value, less explicit newlines, which only end a line.
 */
public final class MenuFieldLines {
    public record Field(String label, String value, float[] color) {
        public Field(String label, String value) { this(label, value, MenuChrome.TEXT); }
    }

    /** One drawn row; {@code label} is null on a value's continuation rows. */
    public record Line(String label, String text, float[] color) { }

    private static final String BREAK_AFTER = " /\\_-.,:;";
    private static final int GAP = 8;

    private MenuFieldLines() { }

    /** Label column width for {@code fields}, including the gap before values. */
    public static int labelWidth(List<Field> fields) {
        int width = 0;
        for (Field field : fields) if (field.label() != null) width = Math.max(width, MenuChrome.compactWidth(MenuDetailsScreen.readable(field.label())));
        return width == 0 ? 0 : Math.min(120, width) + GAP;
    }

    public static List<Line> layout(List<Field> fields, int labelWidth, int valueWidth) {
        List<Line> lines = new ArrayList<>();
        for (Field field : fields) {
            List<String> parts = wrap(field.value() == null ? "" : MenuDetailsScreen.readable(field.value()), valueWidth);
            List<String> labels = field.label() == null ? List.of()
                    : wrap(MenuDetailsScreen.readable(field.label()), Math.max(1, labelWidth - GAP));
            for (int i = 0; i < Math.max(parts.size(), labels.size()); i++)
                lines.add(new Line(i < labels.size() ? labels.get(i) : null,
                        i < parts.size() ? parts.get(i) : "", field.color()));
        }
        return lines;
    }

    /** Draws {@code count} lines from {@code first}; values start {@code labelWidth} after {@code x}. */
    public static void draw(PixelFont font, List<Line> lines, int first, int count, int x, int y, int pitch, int labelWidth) {
        for (int i = first; i < Math.min(lines.size(), first + count); i++, y += pitch) {
            Line line = lines.get(i);
            if (line.label() != null) MenuChrome.compact(font, line.label(), x, y, MenuChrome.MUTED);
            else if (i == first) {
                // A page or scroll position that starts mid-value repeats its label, dimmed.
                for (int j = i - 1; j >= 0; j--) {
                    if (lines.get(j).label() == null) continue;
                    MenuChrome.compact(font, lines.get(j).label(), x, y, MenuChrome.DIM);
                    break;
                }
            }
            MenuChrome.compact(font, line.text(), x + labelWidth, y, line.color());
        }
    }

    /** Splits {@code text} into lines no wider than {@code width}; trailing spaces stay on their line. */
    public static List<String> wrap(String text, int width) {
        if (text == null) text = "";
        List<String> lines = new ArrayList<>();
        var locale = HostTextContext.current().locale();
        BreakIterator breaks = null;
        if (locale.getLanguage().equals("ja")) {
            breaks = BreakIterator.getLineInstance(locale);
            breaks.setText(text);
        }
        // Keep all boundaries in the original text. The start of the last cluster is
        // already known, so even an over-wide cluster can stay whole on its own line.
        int lineStart = 0;
        for (int end = 0; end < text.length();) {
            int start = end;
            end = Graphemes.next(text, start);
            int c = text.codePointAt(start);
            if (c == ' ') continue;
            if (c == '\n') {
                lines.add(text.substring(lineStart, start));
                lineStart = end;
                continue;
            }
            while (lineStart < start) {
                String line = text.substring(lineStart, end);
                if (MenuChrome.compactWidth(line.stripTrailing()) <= width) break;
                // A whole identifier moves to the next line at the last space; only an identifier
                // wider than the whole value column breaks inside, after its own punctuation.
                int cut = lineStart + line.lastIndexOf(' ') + 1;
                // A Latin name can run straight into Japanese text. Prefer a later
                // language break there, without changing the rules for path punctuation.
                if (breaks != null) {
                    int boundary = breaks.preceding(end);
                    if (boundary > cut && (japanese(text.codePointAt(boundary))
                            || japanese(text.codePointBefore(boundary)))) cut = boundary;
                }
                if (!Graphemes.isBoundary(text, cut)) cut = lineStart;
                for (int j = end - 1; cut == lineStart && j > lineStart; j--) {
                    if (BREAK_AFTER.indexOf(text.charAt(j - 1)) >= 0 && Graphemes.isBoundary(text, j)) cut = j;
                }
                if (cut == lineStart) cut = start;
                lines.add(text.substring(lineStart, cut));
                lineStart = cut;
            }
        }
        if (lineStart < text.length() || lines.isEmpty()) lines.add(text.substring(lineStart));
        return lines;
    }

    private static boolean japanese(int codePoint) {
        return switch (Character.UnicodeScript.of(codePoint)) {
            case HAN, HIRAGANA, KATAKANA -> true;
            default -> false;
        };
    }
}
