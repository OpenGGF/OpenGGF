package openggf.timeattack.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToIntFunction;

/**
 * Script-aware measurement, wrapping and drawing helpers for Time Attack UI.
 *
 * <p>Labels come in two sizes, each with one rule for where its text sits, whatever draws it:</p>
 * <ul>
 * <li>a <em>compact</em> label (badges, card titles, key hints) is placed by the top of its
 * seven-pixel capitals. {@link CompactFont} draws only ASCII capitals, digits and basic punctuation;
 * other left-to-right text uses {@link NameFont}, whose capitals are as tall and as narrow;</li>
 * <li>a <em>body</em> line (rows and sentences) is placed by the top of its row, which is
 * {@link #bodyHeight} pixels high, and uses {@link NameFont}.</li>
 * </ul>
 * <p>Both fonts draw left to right without shaping or bidirectional reordering, so Arabic, Urdu,
 * Devanagari, Bengali and Thai use {@link PixelCanvas#text} in either size. Its box is 20 to 23 pixels
 * high, but the letters keep to {@link #SHAPED_LINE} rows of it, which is what a line takes here. All
 * faces put their letters on the same baseline, so one row may mix them. Line wrapping uses
 * {@link BreakIterator#getLineInstance(Locale)} so Chinese, Japanese and Thai wrap cleanly without
 * spaces.</p>
 */
public final class LocalizedText {
    private static final String COMPACT_PUNCTUATION = " .:-_/+=><!?%[]()*,'&;@$#";
    private static final String ELLIPSIS = "\u2026";
    /** Rows a line of shaped text takes. */
    public static final int SHAPED_LINE = 16;
    /** Rows of {@link CompactFont}'s capitals, and of the capitals in {@link NameFont}. */
    private static final int CAPITALS = 7;
    /** Rows above the capitals in a {@link NameFont} line, for their accents. */
    private static final int NAME_RISE = NameFont.BASELINE - CAPITALS;
    /** Rows from the top of a shaped line to its baseline, and to its Latin capitals. */
    private static final int SHAPED_BASELINE = 12;
    private static final int SHAPED_RISE = SHAPED_BASELINE - CAPITALS;
    /** Has no width or ink, and is not in the outlined menu font, so the host shapes the text it opens. */
    private static final String SHAPED_MARK = "\u2060";

    private LocalizedText() { }

    /**
     * A deferred player-visible message stored as catalog ID + arguments (or literal external text)
     * so cached statuses and notices always resolve in the player's current language at draw time.
     */
    public record Message(String id, Map<String, ?> args, String fallback) {
        public Message {
            id = id == null ? "" : id;
            args = args == null ? Map.of() : Map.copyOf(args);
            fallback = fallback == null ? "" : fallback;
        }

        public static Message empty() {
            return new Message("", Map.of(), "");
        }

        public static Message of(String id, String fallback) {
            return new Message(id, Map.of(), fallback);
        }

        public static Message of(String id, Map<String, ?> args, String fallback) {
            return new Message(id, args, fallback);
        }

        public static Message literal(String text) {
            return text == null || text.isEmpty() ? empty() : new Message("", Map.of(), text);
        }

        public boolean isEmpty() {
            return id.isEmpty() && fallback.isEmpty();
        }

        public String resolve(ModMessages messages) {
            if (isEmpty()) return "";
            if (id.isEmpty() || messages == null) return fallback;
            if (args.isEmpty()) {
                String value = messages.text(id);
                return id.equals(value) ? fallback : value;
            }
            Map<String, ?> resolved = args;
            boolean hasNested = false;
            for (Object value : args.values()) {
                if (value instanceof Message) {
                    hasNested = true;
                    break;
                }
            }
            if (hasNested) {
                Map<String, Object> copy = new java.util.LinkedHashMap<>();
                for (Map.Entry<String, ?> entry : args.entrySet()) {
                    Object value = entry.getValue();
                    copy.put(entry.getKey(), value instanceof Message nested ? nested.resolve(messages) : value);
                }
                resolved = copy;
            }
            String value = messages.text(id, resolved);
            return id.equals(value) ? fallback : value;
        }
    }

    /** Stateless fallback catalog for direct unit tests constructed without a mod context. */
    public static ModMessages identity() {
        return new ModMessages() {
            @Override public String text(String id) { return Objects.requireNonNull(id, "id"); }
            @Override public String text(String id, Map<String, ?> arguments) {
                return Objects.requireNonNull(id, "id");
            }
            @Override public String languageTag() { return "en"; }
        };
    }

    /** Returns {@code messages} or {@link #identity()} when null. */
    public static ModMessages orIdentity(ModMessages messages) {
        return messages != null ? messages : identity();
    }

    /** Locale for {@code languageTag}, defaulting to English when blank. */
    public static Locale localeFor(String languageTag) {
        return languageTag == null || languageTag.isBlank() ? Locale.ENGLISH : Locale.forLanguageTag(languageTag);
    }

    /** True for a language written from right to left. */
    public static boolean rightToLeft(String languageTag) {
        return switch (localeFor(languageTag).getLanguage()) {
            case "ar", "ur", "fa", "he" -> true;
            default -> false;
        };
    }

    /** True when {@link CompactFont} can draw every character of {@code text} without '?' substitution. */
    public static boolean compactCovers(String text) {
        return compactCovers(text, false);
    }

    /**
     * True when {@link CompactFont} (plus {@code "} and {@code \u21C4} when {@code allowHudMarks})
     * covers every character of {@code text}.
     */
    public static boolean compactCovers(String text, boolean allowHudMarks) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (allowHudMarks && (c == '"' || c == '\u21C4')) continue;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) continue;
            if (COMPACT_PUNCTUATION.indexOf(c) >= 0) continue;
            return false;
        }
        return true;
    }

    /**
     * True when {@code text} requires HarfBuzz shaping or bidirectional reordering that
     * {@link NameFont} cannot perform (Arabic, Urdu, Hebrew, Devanagari, Bengali, Thai, etc.).
     */
    public static boolean needsShaping(String text) {
        if (text == null || text.isEmpty()) return false;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            byte dir = Character.getDirectionality(cp);
            if (dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                    || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
                    || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING
                    || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE
                    || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ISOLATE) {
                return true;
            }
            int type = Character.getType(cp);
            if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK || type == Character.FORMAT) {
                return true;
            }
            Character.UnicodeScript script = Character.UnicodeScript.of(cp);
            switch (script) {
                case ARABIC, HEBREW, SYRIAC, THAANA, DEVANAGARI, BENGALI, THAI, LAO, MYANMAR, KHMER,
                     TAMIL, TELUGU, KANNADA, MALAYALAM, GUJARATI, GURMUKHI, ORIYA, SINHALA, TIBETAN -> {
                    return true;
                }
                default -> { }
            }
        }
        return false;
    }

    /**
     * Rows from the top of the box {@link PixelCanvas#text} draws in down to the top of the line, so
     * that the baseline is {@link #SHAPED_BASELINE} rows into the line. The box starts higher above
     * the baseline the taller the letters it holds can get.
     */
    private static int boxRise(String text) {
        int boxBaseline = 9;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            // Thai and Lao sit one row lower: the marks over a tall letter need the line's first row.
            if (c >= '\u0E00' && c < '\u0F00') return 15 - (SHAPED_BASELINE + 1);
            // Hebrew, Arabic, the Indian scripts, and their punctuation.
            if (c >= '\u0590' && c < '\u0E00') boxBaseline = 15;
            // Chinese, Japanese, Korean and symbols.
            else if (c >= '\u2100') boxBaseline = Math.max(boxBaseline, 11);
        }
        return boxBaseline - SHAPED_BASELINE;
    }

    /** {@code text} so that the host's shaped face draws it even where its outlined menu font could. */
    private static String shaped(String text) {
        return needsShaping(text) ? text : SHAPED_MARK + text;
    }

    private static int shapedWidth(PixelCanvas canvas, String text) {
        return (canvas != null ? canvas : new PixelCanvas() {
            @Override public int width() { return 0; }
            @Override public int height() { return 0; }
            @Override public void fill(int x, int y, int width, int height, int argb) { }
        }).textWidth(shaped(text));
    }

    /** Draws a shaped line whose rows start at {@code y}. */
    private static void drawShaped(PixelCanvas canvas, String text, int x, int y, int argb) {
        canvas.text(shaped(text), x, y - boxRise(text), argb);
    }

    /** Width of a compact label. */
    public static int compactWidth(PixelCanvas canvas, String text) {
        return compactWidth(canvas, text, false);
    }

    /**
     * Width of a compact label. With {@code names} it uses {@link NameFont} even where
     * {@link CompactFont} could draw it, so labels side by side share one face; see {@link #anyNames}.
     */
    public static int compactWidth(PixelCanvas canvas, String text, boolean names) {
        if (text == null || text.isEmpty()) return 0;
        if (!names && compactCovers(text)) return CompactFont.width(text, 1);
        return needsShaping(text) ? shapedWidth(canvas, text) : NameFont.width(text);
    }

    /** Whether any of {@code labels} needs more than {@link CompactFont}, so all should share {@link NameFont}. */
    public static boolean anyNames(String... labels) {
        for (String label : labels) if (!compactCovers(label)) return true;
        return false;
    }

    /**
     * Rows a compact label covers: {@code {above, below}}, counted from the top of its capitals.
     * {@code {0, 7}} in {@link CompactFont}; accents, tails and other scripts reach further.
     */
    public static int[] compactRows(String text, boolean names) {
        if (text == null || text.isEmpty() || !names && compactCovers(text)) return new int[] {0, CAPITALS};
        if (needsShaping(text)) return new int[] {SHAPED_RISE, SHAPED_LINE - SHAPED_RISE};
        int[] rows = {0, CAPITALS};
        NameFont.glyphs(text, 0, 0, (x, y, width, height) -> {
            rows[0] = Math.max(rows[0], NAME_RISE - y);
            rows[1] = Math.max(rows[1], y + height - NAME_RISE);
        });
        return rows;
    }

    /** Rows from the capitals of one compact label to those of the next below it: 9, or what their script needs. */
    public static int compactPitch(boolean names, String... labels) {
        int above = 0;
        int below = 0;
        for (String label : labels) {
            if (needsShaping(label)) return SHAPED_LINE;
            int[] rows = compactRows(label, names);
            above = Math.max(above, rows[0]);
            below = Math.max(below, rows[1]);
        }
        return Math.max(CAPITALS + 2, above + below + 1);
    }

    /** Draws a compact label with the top of its capitals at {@code y}. */
    public static void drawCompact(PixelCanvas canvas, String text, int x, int y, int argb) {
        drawCompact(canvas, text, x, y, argb, false);
    }

    /** As {@link #drawCompact(PixelCanvas, String, int, int, int)}, with {@code names} as in {@link #compactWidth}. */
    public static void drawCompact(PixelCanvas canvas, String text, int x, int y, int argb, boolean names) {
        if (text == null || text.isEmpty()) return;
        if (!names && compactCovers(text)) CompactFont.draw(canvas, text.toUpperCase(Locale.ROOT), x, y, 1, argb);
        else if (needsShaping(text)) drawShaped(canvas, text, x, y - SHAPED_RISE, argb);
        else NameFont.draw(canvas, text, x, y - NAME_RISE, argb);
    }

    /** Width of a body line. */
    public static int bodyWidth(PixelCanvas canvas, String text) {
        return bodyWidth(canvas, text, needsShaping(text));
    }

    /** Width of one line of a body block whose lines are all {@code shaped} or all in {@link NameFont}. */
    public static int bodyWidth(PixelCanvas canvas, String text, boolean shaped) {
        if (text == null || text.isEmpty()) return 0;
        return shaped ? shapedWidth(canvas, text) : NameFont.width(text);
    }

    /** Rows a body line takes. */
    public static int bodyHeight(String text) {
        return needsShaping(text) ? SHAPED_LINE : NameFont.LINE_HEIGHT;
    }

    /** Draws a body line whose row starts at {@code y}. */
    public static void drawBody(PixelCanvas canvas, String text, int x, int y, int argb) {
        drawBody(canvas, text, x, y, argb, needsShaping(text));
    }

    /** Draws one line of a body block whose lines are all {@code shaped} or all in {@link NameFont}. */
    public static void drawBody(PixelCanvas canvas, String text, int x, int y, int argb, boolean shaped) {
        if (text == null || text.isEmpty()) return;
        if (shaped) drawShaped(canvas, text, x, y, argb);
        else NameFont.draw(canvas, text, x, y, argb);
    }

    /** Draws a body line in the middle of a row {@code rowHeight} high, on the baseline any other face has there. */
    public static void drawBodyInRow(PixelCanvas canvas, String text, int x, int y, int rowHeight, int argb) {
        drawBody(canvas, text, x, y + rowInset(rowHeight, bodyHeight(text)), argb);
    }

    /**
     * Rows over a body line {@code lineHeight} high in the middle of a row {@code rowHeight} high. An odd
     * line rounds up and an even one down, which puts {@link NameFont} lines and shaped ones on the same
     * baseline in a row of any height.
     */
    public static int rowInset(int rowHeight, int lineHeight) {
        return Math.max(0, (rowHeight - lineHeight + lineHeight % 2) / 2);
    }

    /** Fits {@code text} into {@code maxWidth} using grapheme clusters and an ellipsis. */
    public static String fit(String text, int maxWidth, ToIntFunction<String> width, String languageTag) {
        Objects.requireNonNull(text, "text");
        if (maxWidth <= 0 || text.isEmpty()) return "";
        if (width.applyAsInt(text) <= maxWidth) return text;
        int ellipsisWidth = width.applyAsInt(ELLIPSIS);
        int budget = maxWidth - ellipsisWidth;
        if (budget <= 0) return "";
        BreakIterator graphemes = BreakIterator.getCharacterInstance(localeFor(languageTag));
        graphemes.setText(text);
        int end = 0;
        for (int next = graphemes.next(); next != BreakIterator.DONE; next = graphemes.next()) {
            if (width.applyAsInt(text.substring(0, next)) > budget) break;
            end = next;
        }
        return text.substring(0, end) + ELLIPSIS;
    }

    /** Fits a body string for {@code canvas} within {@code maxWidth}. */
    public static String fitBody(PixelCanvas canvas, String text, int maxWidth, String languageTag) {
        return fitBody(canvas, text, maxWidth, languageTag, needsShaping(text));
    }

    /** Fits one line of a body block whose lines are all {@code shaped} or all in {@link NameFont}. */
    public static String fitBody(PixelCanvas canvas, String text, int maxWidth, String languageTag, boolean shaped) {
        if (!shaped) return NameFont.fit(text, maxWidth);
        return fit(text, maxWidth, s -> bodyWidth(canvas, s, true), languageTag);
    }

    /** Fits a compact label within {@code maxWidth}. */
    public static String fitCompact(PixelCanvas canvas, String text, int maxWidth, String languageTag) {
        return fitCompact(canvas, text, maxWidth, languageTag, false);
    }

    /** As {@link #fitCompact(PixelCanvas, String, int, String)}, with {@code names} as in {@link #compactWidth}. */
    public static String fitCompact(PixelCanvas canvas, String text, int maxWidth, String languageTag, boolean names) {
        if (!names && compactCovers(text)) return CompactFont.fit(text, maxWidth, 1);
        // The ellipsis is not in the compact font, so a cut label is measured in the face that draws it.
        return fit(text, maxWidth, s -> compactWidth(canvas, s, true), languageTag);
    }

    /**
     * Wraps {@code text} into lines no wider than {@code maxWidth} using
     * {@link BreakIterator#getLineInstance(Locale)} so CJK and Thai wrap cleanly without spaces.
     * Explicit newlines are preserved; oversized unbreakable runs split at grapheme boundaries.
     */
    public static List<String> wrap(String text, int maxWidth, ToIntFunction<String> width, String languageTag) {
        Objects.requireNonNull(text, "text");
        if (maxWidth <= 0) return List.of("");
        Locale locale = localeFor(languageTag);
        List<String> result = new ArrayList<>();
        String[] paragraphs = text.split("\n", -1);
        for (String paragraph : paragraphs) {
            if (paragraph.isEmpty()) {
                result.add("");
                continue;
            }
            if (width.applyAsInt(paragraph) <= maxWidth) {
                result.add(paragraph);
                continue;
            }
            BreakIterator breaks = BreakIterator.getLineInstance(locale);
            breaks.setText(paragraph);
            int lineStart = 0;
            int lastBreak = 0;
            int boundary = breaks.first();
            while (boundary != BreakIterator.DONE) {
                if (boundary > lineStart) {
                    String candidate = paragraph.substring(lineStart, boundary).stripTrailing();
                    if (width.applyAsInt(candidate) > maxWidth) {
                        if (lastBreak > lineStart) {
                            result.add(paragraph.substring(lineStart, lastBreak).stripTrailing());
                            lineStart = skipLeadingSpaces(paragraph, lastBreak);
                            lastBreak = lineStart;
                            if (lineStart >= boundary) boundary = breaks.next();
                            continue;
                        }
                        // Single segment exceeds maxWidth: split at grapheme boundaries.
                        String piece = paragraph.substring(lineStart, boundary).stripTrailing();
                        result.addAll(splitByGrapheme(piece, maxWidth, width, locale));
                        lineStart = skipLeadingSpaces(paragraph, boundary);
                        lastBreak = lineStart;
                        boundary = breaks.next();
                        continue;
                    }
                    lastBreak = boundary;
                }
                boundary = breaks.next();
            }
            if (lineStart < paragraph.length()) {
                String rem = paragraph.substring(lineStart).stripTrailing();
                if (width.applyAsInt(rem) <= maxWidth) {
                    result.add(rem);
                } else {
                    result.addAll(splitByGrapheme(rem, maxWidth, width, locale));
                }
            }
        }
        return result.isEmpty() ? List.of("") : result;
    }

    private static int skipLeadingSpaces(String text, int index) {
        int i = index;
        while (i < text.length() && text.charAt(i) == ' ') i++;
        return i;
    }

    private static List<String> splitByGrapheme(String text, int maxWidth, ToIntFunction<String> width, Locale locale) {
        List<String> lines = new ArrayList<>();
        BreakIterator graphemes = BreakIterator.getCharacterInstance(locale);
        graphemes.setText(text);
        int lineStart = 0;
        int prev = 0;
        for (int end = graphemes.next(); end != BreakIterator.DONE; prev = end, end = graphemes.next()) {
            if (prev > lineStart && width.applyAsInt(text.substring(lineStart, end)) > maxWidth) {
                lines.add(text.substring(lineStart, prev));
                lineStart = prev;
            }
        }
        if (lineStart < text.length()) lines.add(text.substring(lineStart));
        return lines.isEmpty() ? List.of("") : lines;
    }
}
