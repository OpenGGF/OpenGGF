package openggf.timeattack.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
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
 * <p>{@link CompactFont} draws only ASCII capitals, digits and basic punctuation; any string
 * containing characters outside that set falls back to {@link PixelCanvas#text} so accented
 * Latin, Cyrillic, CJK, Hangul, Arabic, Urdu, Devanagari, Bengali and Thai render cleanly.
 * {@link NameFont} draws left-to-right without shaping or bidirectional reordering; strings
 * containing right-to-left or joined/complex scripts therefore fall back to
 * {@link PixelCanvas#text} as well. Line wrapping uses {@link BreakIterator#getLineInstance(Locale)}
 * so Chinese, Japanese and Thai wrap cleanly without spaces.</p>
 */
public final class LocalizedText {
    private static final String COMPACT_PUNCTUATION = " .:-_/+=><!?%[]()*,'&;@$#";
    private static final String ELLIPSIS = "\u2026";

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

    /** Height of {@code canvas.text(text, ...)} in logical pixels. */
    public static int canvasTextHeight(PixelCanvas canvas, String text) {
        if (canvas instanceof SceneCanvas scene) return scene.textHeight(text);
        return needsShaping(text) ? 20 : 12;
    }

    /** Measured width for a compact-style label (uses {@link CompactFont} for ASCII, canvas text otherwise). */
    public static int compactWidth(PixelCanvas canvas, String text) {
        return compactWidthLine(canvas, text, !compactCovers(text));
    }

    /** Width of a compact-style label with an explicit uniform-font override. */
    public static int compactWidthLine(PixelCanvas canvas, String text, boolean forceCanvas) {
        if (text == null || text.isEmpty()) return 0;
        if (!forceCanvas && compactCovers(text)) return CompactFont.width(text, 1);
        return canvas != null ? canvas.textWidth(text) : NameFont.width(text);
    }

    /** Measured height for a compact-style label. */
    public static int compactHeight(PixelCanvas canvas, String text) {
        if (text == null || text.isEmpty() || compactCovers(text)) return 7;
        return canvasTextHeight(canvas, text);
    }

    /** Draws a compact-style label, falling back to {@link PixelCanvas#text} for non-ASCII scripts. */
    public static void drawCompact(PixelCanvas canvas, String text, int x, int y, int argb) {
        drawCompactLine(canvas, text, x, y, argb, !compactCovers(text));
    }

    /**
     * Draws one line of a compact-style block using a caller-chosen renderer so a multi-line block
     * or row of hints never alternates between {@link CompactFont} and {@link PixelCanvas#text}.
     */
    public static void drawCompactLine(PixelCanvas canvas, String text, int x, int y, int argb, boolean useCanvas) {
        if (text == null || text.isEmpty()) return;
        if (!useCanvas && compactCovers(text)) {
            CompactFont.draw(canvas, text.toUpperCase(Locale.ROOT), x, y, 1, argb);
        } else {
            canvas.text(text, x, y, argb);
        }
    }

    /** Measured width for a body/row string ({@link NameFont} for LTR unshaped scripts, canvas text otherwise). */
    public static int bodyWidth(PixelCanvas canvas, String text) {
        return bodyWidth(canvas, text, needsShaping(text));
    }

    /** Measured width for one line of a body block using a caller-chosen renderer. */
    public static int bodyWidth(PixelCanvas canvas, String text, boolean useCanvas) {
        if (text == null || text.isEmpty()) return 0;
        if (!useCanvas) return NameFont.width(text);
        return canvas != null ? canvas.textWidth(text) : NameFont.width(text);
    }

    /** Measured line height for a body/row string. */
    public static int bodyHeight(PixelCanvas canvas, String text) {
        return bodyHeight(canvas, text, needsShaping(text));
    }

    /** Measured line height for one line of a body block using a caller-chosen renderer. */
    public static int bodyHeight(PixelCanvas canvas, String text, boolean useCanvas) {
        if (text == null || text.isEmpty() || !useCanvas) return NameFont.LINE_HEIGHT;
        return Math.max(NameFont.LINE_HEIGHT, canvasTextHeight(canvas, text));
    }

    /** Draws a body/row string, falling back to {@link PixelCanvas#text} for RTL/joined scripts. */
    public static void drawBody(PixelCanvas canvas, String text, int x, int y, int argb) {
        drawBodyLine(canvas, text, x, y, argb, needsShaping(text));
    }

    /**
     * Draws one line of a body block using a caller-chosen renderer so a multi-line paragraph never
     * alternates between {@link NameFont} and {@link PixelCanvas#text}.
     */
    public static void drawBodyLine(PixelCanvas canvas, String text, int x, int y, int argb, boolean useCanvas) {
        if (text == null || text.isEmpty()) return;
        if (!useCanvas) {
            NameFont.draw(canvas, text, x, y, argb);
        } else {
            canvas.text(text, x, y, argb);
        }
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

    /** Fits one line of a body block using a caller-chosen renderer. */
    public static String fitBody(PixelCanvas canvas, String text, int maxWidth, String languageTag, boolean useCanvas) {
        if (!useCanvas) return NameFont.fit(text, maxWidth);
        return fit(text, maxWidth, s -> bodyWidth(canvas, s, true), languageTag);
    }

    /** Fits a compact string for {@code canvas} within {@code maxWidth}. */
    public static String fitCompact(PixelCanvas canvas, String text, int maxWidth, String languageTag) {
        if (compactCovers(text)) return CompactFont.fit(text, maxWidth, 1);
        return fit(text, maxWidth, s -> compactWidth(canvas, s), languageTag);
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
