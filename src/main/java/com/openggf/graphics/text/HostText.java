package com.openggf.graphics.text;

import com.openggf.platform.text.Graphemes;

import java.lang.Character.UnicodeScript;
import java.text.Bidi;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The host interface's one text owner. Every width, fit, wrap, draw position, caret and
 * hitbox comes from the same {@link ShapedLine}, so measurement and drawing cannot disagree.
 *
 * <p>Each line is split into bidirectional runs (see {@link #bidi(String, TextLanguage)}),
 * then into script items and extended grapheme clusters. A run
 * uses the first face in its fallback chain that supports its script; clusters that face
 * lacks fall back individually. Scripts that need contextual shaping (Arabic, Indic, Thai
 * and anything outside {@link HostFace#SIMPLE_SCRIPTS}) are drawn only by OpenType faces
 * through HarfBuzz; if none can, the cluster is reported missing and drawn as a box, never
 * as isolated bitmap forms. Plain printable ASCII uses the native face's proportional
 * metrics, or the original fixed cells for overlay text.
 */
public final class HostText {
    private static final Logger LOGGER = Logger.getLogger(HostText.class.getName());
    private static final int CACHE_LIMIT = 4096;
    private static final String ELLIPSIS = "...";
    private static final char LEFT_TO_RIGHT_MARK = '\u200E';
    /**
     * What {@link #wrap} puts before a line that would lose its paragraph's direction. The marks are
     * doubled because a translated message may open with a single one of its own (".bk2 files" in
     * Urdu starts with a left-to-right mark), which must not decide the whole line's direction.
     */
    private static final String LEFT_TO_RIGHT_LINE = "\u200E\u200E";
    private static final String RIGHT_TO_LEFT_LINE = "\u200F\u200F";
    private static final char FIRST_STRONG_ISOLATE = '\u2068';
    private static final char RIGHT_TO_LEFT_ISOLATE = '\u2067';
    /** The bidirectional algorithm's own depth limit: values nested deeper are read as part of the one around them. */
    private static final int MAX_VALUE_DEPTH = 125;
    /** Digits of the Arabic and Urdu interfaces with the separators of decimals, clocks and lap times. */
    private static final String DIGITS = "[0-9\u0660-\u0669\u06F0-\u06F9]"
            + "(?:[.,:'\"\u2019\u2032\u2033]?[0-9\u0660-\u0669\u06F0-\u06F9])*+";
    /** A whole number: "+5%", "-{count}" with an isolated value, "1'23\"45". */
    private static final Pattern NUMBER = Pattern.compile("(?:(?<![\\p{L}\\p{N}\u2069])[+\\-\u2212\u00B1])?(?:"
            + DIGITS + "|\u2068" + DIGITS + "\u2069)[%\u00B0]?");

    private record Key(String text, TextFace role, TextLanguage language) { }
    private record MetricsKey(TextFace role, TextLanguage language) { }
    private record WrapKey(String text, int width, TextFace role, TextLanguage language) { }
    private record Segment(int start, int end, HostFace face, UnicodeScript script) { }

    private static final class Holder {
        static final HostText SHARED = new HostText(FontRegistry.bundled());
    }

    private final FontRegistry registry;
    private final Map<Key, ShapedLine> cache = lru();
    private final Map<MetricsKey, LineMetrics> metrics = lru();
    private final Map<Key, Integer> blockWidths = lru();
    private final Map<WrapKey, List<String>> wraps = lru();
    private final Map<Key, Boolean> truncationWarnings = lru();

    HostText(FontRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    public static HostText shared() {
        return Holder.SHARED;
    }

    /**
     * Host text in another window's own fonts and sizes, such as the desktop editor's. The manifest
     * has the shape of {@code fonts/host-fonts.json}; without a "native" face no pixel lettering is
     * used. {@code scale} multiplies the pixel sizes of its OpenType faces.
     */
    public static HostText withFonts(String manifestResource, double scale) {
        return new HostText(FontRegistry.read(Objects.requireNonNull(manifestResource, "manifestResource"), scale));
    }

    private static <K, V> Map<K, V> lru() {
        return new LinkedHashMap<>(256, .75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > CACHE_LIMIT;
            }
        };
    }

    /** One line; line separators inside {@code text} are treated as invisible. */
    public ShapedLine shape(String text, TextFace role, TextLanguage language) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(language, "language");
        Key key = new Key(text, role, language);
        synchronized (cache) {
            ShapedLine cached = cache.get(key);
            if (cached != null) return cached;
        }
        ShapedLine shaped = shapeUncached(text, role, language);
        synchronized (cache) {
            cache.put(key, shaped);
        }
        return shaped;
    }

    /** Widest line of {@code text} in unscaled pixels. */
    public int width(String text, TextFace role, TextLanguage language) {
        // The shaped line already caches its width. Only multiline blocks need another entry.
        if (singleLine(text)) return shape(text, role, language).width();
        Key key = new Key(text, role, language);
        synchronized (blockWidths) {
            Integer cached = blockWidths.get(key);
            if (cached != null) return cached;
        }
        int width = 0;
        for (String line : lines(text)) width = Math.max(width, shape(line, role, language).width());
        synchronized (blockWidths) {
            blockWidths.put(key, width);
        }
        return width;
    }

    /** Line pitch and overhang for stacking lines of this role in this language. */
    public LineMetrics lineMetrics(TextFace role, TextLanguage language) {
        // Each HostText owns one registry. Scale is applied by the caller after lookup.
        MetricsKey key = new MetricsKey(role, language);
        synchronized (metrics) {
            LineMetrics cached = metrics.get(key);
            if (cached != null) return cached;
        }
        LineMetrics measured = measureLine(role, language);
        synchronized (metrics) {
            metrics.put(key, measured);
        }
        return measured;
    }

    private LineMetrics measureLine(TextFace role, TextLanguage language) {
        NativeFace nativeFace = registry.nativeFace(role);
        LineMetrics metrics = new LineMetrics(nativeFace.cellHeight(), nativeFace.baseline(),
                nativeFace.ascent(), nativeFace.descent());
        for (HostFace face : registry.preferred(role, language)) {
            if (face.available()) metrics = metrics.include(face.ascent(), face.descent());
        }
        return metrics;
    }

    private static boolean singleLine(String text) {
        return text.indexOf('\r') < 0 && text.indexOf('\n') < 0;
    }

    /** Lines of a block, split at CR, LF or CRLF; empty lines are kept. */
    public static List<String> lines(String text) {
        if (singleLine(text)) return List.of(text);
        return List.of(text.split("\\r\\n|\\r|\\n", -1));
    }

    /**
     * {@code text} if it fits, otherwise its longest grapheme-safe prefix followed by "...".
     * When even the ellipsis does not fit, as many dots as do.
     * Truncation warns once per text, role and language while retained in the bounded cache.
     */
    public String fit(String text, int maxWidth, TextFace role, TextLanguage language) {
        if (text == null || maxWidth <= 0) return "";
        int requiredWidth = width(text, role, language);
        if (requiredWidth <= maxWidth) return text;
        warnTruncation(text, maxWidth, requiredWidth, role, language);
        int ellipsis = width(ELLIPSIS, role, language);
        if (ellipsis > maxWidth) return ".".repeat(Math.max(0, maxWidth / Math.max(1, width(".", role, language))));
        List<Integer> boundaries = new ArrayList<>();
        for (int index = Graphemes.next(text, 0); index < text.length(); index = Graphemes.next(text, index)) {
            boundaries.add(index);
        }
        int low = 0;
        int high = boundaries.size() - 1;
        int best = 0;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int end = boundaries.get(middle);
            if (width(text.substring(0, end) + ELLIPSIS, role, language) <= maxWidth) {
                best = end;
                low = middle + 1;
            } else high = middle - 1;
        }
        return text.substring(0, best) + ELLIPSIS;
    }

    /** Custom ellipsis layouts report through the same bounded diagnostic as prefix fitting. */
    public void reportEllipsis(String text, int available, TextFace role, TextLanguage language) {
        if (text == null) return;
        int required = width(text, role, language);
        if (required > available) warnTruncation(text, available, required, role, language);
    }

    private void warnTruncation(String text, int available, int required,
                                TextFace role, TextLanguage language) {
        if (!LOGGER.isLoggable(Level.WARNING)) return;
        // Width is deliberately excluded: resizing and repeated frames must not flood the log.
        synchronized (truncationWarnings) {
            if (truncationWarnings.putIfAbsent(new Key(text, role, language), Boolean.TRUE) != null) return;
        }
        int end = text.offsetByCodePoints(0, Math.min(160, text.codePointCount(0, text.length())));
        String preview = text.substring(0, end)
                .replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t");
        if (end < text.length()) preview += "...";
        LOGGER.warning("UI text truncated with ellipsis: language=" + language.tag() + ", face=" + role
                + ", available=" + available + "px, required=" + required + "px, text=\"" + preview + "\"");
    }

    /**
     * Wraps at Unicode line-break opportunities for the language (spaces, CJK ideographs,
     * Thai words), breaking an over-wide segment between grapheme clusters. Explicit line
     * breaks and blank lines survive; trailing spaces are not drawn.
     */
    public List<String> wrap(String text, int maxWidth, TextFace role, TextLanguage language) {
        Objects.requireNonNull(text, "text");
        if (maxWidth < 1) throw new IllegalArgumentException("Positive text area required");
        WrapKey key = new WrapKey(text, maxWidth, role, language);
        synchronized (wraps) {
            List<String> cached = wraps.get(key);
            if (cached != null) return cached;
        }
        List<String> out = new ArrayList<>();
        BreakIterator breaks = BreakIterator.getLineInstance(language.locale());
        for (String paragraph : lines(text)) {
            if (paragraph.isEmpty()) {
                out.add("");
                continue;
            }
            // Null when the language fixes the direction, so no line needs a mark.
            Boolean paragraphLeftToRight = language.direction() != TextDirection.AUTO ? null
                    : bidi(paragraph, language).baseIsLeftToRight();
            breaks.setText(paragraph);
            int lineStart = 0;
            int fitted = -1;
            int boundary = breaks.following(0);
            while (boundary != BreakIterator.DONE) {
                String candidate = inParagraphDirection(
                        stripTrailing(paragraph.substring(lineStart, boundary)), paragraphLeftToRight, language);
                if (width(candidate, role, language) <= maxWidth) {
                    fitted = boundary;
                    boundary = breaks.following(boundary);
                    continue;
                }
                if (fitted > lineStart) {
                    out.add(inParagraphDirection(
                            stripTrailing(paragraph.substring(lineStart, fitted)), paragraphLeftToRight, language));
                    lineStart = fitted;
                } else {
                    // One unbreakable segment is wider than the area: split between clusters.
                    int end = Graphemes.next(paragraph, lineStart);
                    for (int next = Graphemes.next(paragraph, end); next <= boundary && end < boundary;
                         next = Graphemes.next(paragraph, end)) {
                        if (width(inParagraphDirection(paragraph.substring(lineStart, next), paragraphLeftToRight, language),
                                role, language) > maxWidth) break;
                        end = next;
                        if (next == paragraph.length()) break;
                    }
                    out.add(inParagraphDirection(paragraph.substring(lineStart, end), paragraphLeftToRight, language));
                    lineStart = end;
                }
                fitted = -1;
                if (lineStart >= boundary) boundary = breaks.following(lineStart);
            }
            if (lineStart < paragraph.length()) {
                String rest = stripTrailing(paragraph.substring(lineStart));
                if (!rest.isEmpty() || out.isEmpty()) out.add(inParagraphDirection(rest, paragraphLeftToRight, language));
            }
        }
        List<String> result = List.copyOf(out);
        synchronized (wraps) {
            wraps.put(key, result);
        }
        return result;
    }

    private static String stripTrailing(String text) {
        int end = text.length();
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) end--;
        return text.substring(0, end);
    }

    private ShapedLine shapeUncached(String text, TextFace role, TextLanguage language) {
        NativeFace nativeFace = registry.nativeFace(role);
        LineMetrics metrics = new LineMetrics(nativeFace.cellHeight(), nativeFace.baseline(),
                nativeFace.ascent(), nativeFace.descent());
        boolean defaultRtl = com.ibm.icu.util.ULocale.forLocale(language.locale()).isRightToLeft();
        if (text.isEmpty())
            return new ShapedLine(text, List.of(), 0, metrics, new VisualCarets.Builder().build(text, 0), List.of(), defaultRtl);
        if (registry.nativeLettering() && printableAscii(text) && (!defaultRtl || text.chars().anyMatch(Character::isLetter)))
            return shapeAscii(text, nativeFace, metrics);

        List<PlacedGlyph> glyphs = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        VisualCarets.Builder carets = new VisualCarets.Builder();
        Bidi bidi = bidi(text, language);
        int runCount = bidi.getRunCount();
        Integer[] order = new Integer[runCount];
        byte[] levels = new byte[runCount];
        for (int run = 0; run < runCount; run++) {
            order[run] = run;
            levels[run] = (byte) bidi.getRunLevel(run);
        }
        Bidi.reorderVisually(levels, 0, order, 0, runCount);
        long pen = 0; // 26.6 fixed point
        for (int visual = 0; visual < runCount; visual++) {
            int run = order[visual];
            int start = bidi.getRunStart(run);
            int limit = bidi.getRunLimit(run);
            boolean rtl = (bidi.getRunLevel(run) & 1) != 0;
            List<Segment> segments = itemize(text, start, limit, role, language);
            if (rtl) java.util.Collections.reverse(segments);
            for (Segment segment : segments) {
                pen = emit(text, segment, rtl, language, nativeFace, pen, glyphs, missing, carets);
                if (segment.face() != null) metrics = metrics.include(segment.face().ascent(), segment.face().descent());
            }
        }
        int overhang = 0;
        for (PlacedGlyph glyph : glyphs)
            if (glyph.face() == nativeFace && glyph.kind() != PlacedGlyph.Kind.SYMBOL) overhang = Math.max(overhang, nativeFace.overhang(glyph.glyph()));
        metrics = metrics.include(nativeFace.ascent() + overhang, nativeFace.descent());
        int width = (int) Math.round(pen / 64.0);
        return new ShapedLine(text, glyphs, width, metrics, carets.build(text, width), missing,
                !bidi.baseIsLeftToRight());
    }

    /**
     * Sorts one line into directional runs. The standard algorithm serves left-to-right languages.
     * In an Arabic or Urdu interface it needs marks inside the text for three things that
     * translated messages do all the time, so they are settled here instead:
     * <ul>
     * <li>a number keeps its sign, separators and unit sign in place: "+5%", "1'23\"45";</li>
     * <li>a line with right-to-left letters of its own reads right to left, even when it opens
     * with a key name, number or product name ("D-pad", "F1", "OpenGGF");</li>
     * <li>a line or inserted value that only joins other values ("{zone} {act}") reads right to
     * left when they hold right-to-left letters.</li>
     * </ul>
     * Otherwise inserted values do not count, so an English fallback message that names an Arabic
     * mod stays left to right.
     */
    private static Bidi bidi(String line, TextLanguage language) {
        boolean fixed = language.direction() != TextDirection.AUTO;
        if (language.direction() == TextDirection.LTR) return new Bidi(line, Bidi.DIRECTION_LEFT_TO_RIGHT);
        if (!fixed && !com.ibm.icu.util.ULocale.forLocale(language.locale()).isRightToLeft())
            return new Bidi(line, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT);
        // Characters that sort the way the line's own should, one for one, so positions still agree.
        char[] order = line.toCharArray();
        for (Matcher number = NUMBER.matcher(line); number.find(); )
            Arrays.fill(order, number.start(), number.end(), digitIn(number.group()));
        int direction = direction(order, new int[1], 0);
        if (line.startsWith(LEFT_TO_RIGHT_LINE)) direction = -1;
        return new Bidi(new String(order), fixed || direction >= 0
                ? Bidi.DIRECTION_RIGHT_TO_LEFT : Bidi.DIRECTION_LEFT_TO_RIGHT);
    }

    private static char digitIn(String number) {
        int index = 0;
        while (!Character.isDigit(number.charAt(index))) index++;
        return number.charAt(index);
    }

    /**
     * Direction of the line or inserted value from {@code at[0]} on, which moves to its end:
     * positive for right to left, negative for left to right, zero without letters. Values that
     * read right to left are marked so in {@code order}. A left-to-right mark counts only at the
     * start: others belong to a number or file name.
     */
    private static int direction(char[] order, int[] at, int depth) {
        int first = at[0], own = 0, inner = 0;
        while (at[0] < order.length) {
            int start = at[0], codePoint = Character.codePointAt(order, start);
            at[0] += Character.charCount(codePoint);
            switch (Character.getDirectionality(codePoint)) {
                case Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> own = 1;
                case Character.DIRECTIONALITY_LEFT_TO_RIGHT -> {
                    if (own == 0 && (start == first || codePoint != LEFT_TO_RIGHT_MARK)) own = -1;
                }
                case Character.DIRECTIONALITY_LEFT_TO_RIGHT_ISOLATE, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ISOLATE,
                     Character.DIRECTIONALITY_FIRST_STRONG_ISOLATE -> {
                    if (depth == MAX_VALUE_DEPTH) continue;
                    int inserted = direction(order, at, depth + 1);
                    if (inserted > 0 && codePoint == FIRST_STRONG_ISOLATE) order[start] = RIGHT_TO_LEFT_ISOLATE;
                    if (inserted > 0 || inner == 0) inner = inserted;
                }
                case Character.DIRECTIONALITY_POP_DIRECTIONAL_ISOLATE -> {
                    if (depth > 0) return own != 0 ? own : inner;
                }
                default -> { }
            }
        }
        return own != 0 ? own : inner;
    }

    /**
     * Joins lines returned by {@link #wrap} back into one line. The directional marks wrap put at
     * the start of a later line are dropped: inside the joined line they would split runs (an RLM
     * between "Sega" and "Corporation" reverses the two words). The first line keeps its marks, so
     * the joined line keeps its paragraph's direction, and marks written in the text are kept.
     */
    public static String joinWrapped(List<String> lines) {
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (i > 0) {
                joined.append(' ');
                if (line.startsWith(LEFT_TO_RIGHT_LINE) || line.startsWith(RIGHT_TO_LEFT_LINE))
                    line = line.substring(LEFT_TO_RIGHT_LINE.length());
            }
            joined.append(line);
        }
        return joined.toString();
    }

    /**
     * Each wrapped line is shaped alone and, under {@link TextDirection#AUTO}, takes its base
     * direction from its own characters. A continuation line of an Arabic paragraph that holds
     * only a Latin name and punctuation ("Sega Corporation.") would then be laid out left to
     * right, and in an English paragraph a line that opens with an Arabic name right to left.
     * Such a line gets leading directional marks so it keeps its paragraph's direction. The
     * marks are default-ignorable format characters: they have no width and draw nothing.
     */
    private static String inParagraphDirection(String line, Boolean paragraphLeftToRight, TextLanguage language) {
        if (paragraphLeftToRight == null || line.isEmpty()
                || bidi(line, language).baseIsLeftToRight() == paragraphLeftToRight) return line;
        return (paragraphLeftToRight ? LEFT_TO_RIGHT_LINE : RIGHT_TO_LEFT_LINE) + line;
    }

    private static boolean printableAscii(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 32 || c > 126) return false;
        }
        return true;
    }

    private static ShapedLine shapeAscii(String text, NativeFace face, LineMetrics metrics) {
        int pen = 0;
        List<PlacedGlyph> glyphs = new ArrayList<>(text.length());
        VisualCarets.Builder carets = new VisualCarets.Builder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int advance = face.advance(c);
            carets.add(i, i + 1, pen * 64L, (pen + advance) * 64L, false, null);
            if (c != ' ') glyphs.add(new PlacedGlyph(PlacedGlyph.Kind.NATIVE, face, face.ascii(c), pen, 0, advance, i));
            pen += advance;
        }
        int width = pen;
        return new ShapedLine(text, glyphs, width, metrics, carets.build(text, width), List.of(), false);
    }

    /** Script items of one bidi run, each split into runs of clusters drawn by one face. */
    private List<Segment> itemize(String text, int start, int limit, TextFace role, TextLanguage language) {
        List<int[]> clusters = new ArrayList<>(); // {start, end}
        List<UnicodeScript> scripts = new ArrayList<>();
        BreakIterator characters = BreakIterator.getCharacterInstance();
        characters.setText(text.substring(start, limit));
        int previous = 0;
        for (int next = characters.next(); next != BreakIterator.DONE; next = characters.next()) {
            clusters.add(new int[] {start + previous, start + next});
            scripts.add(clusterScript(text, start + previous, start + next));
            previous = next;
        }
        // Common and inherited clusters (spaces, punctuation, digits) join their neighbours' script.
        UnicodeScript carry = null;
        for (int i = 0; i < scripts.size(); i++) {
            if (scripts.get(i) != UnicodeScript.COMMON) carry = scripts.get(i);
            else if (carry != null) scripts.set(i, carry);
        }
        carry = null;
        for (int i = scripts.size() - 1; i >= 0; i--) {
            if (scripts.get(i) != UnicodeScript.COMMON) carry = scripts.get(i);
            else if (carry != null) scripts.set(i, carry);
        }
        List<HostFace> chain = registry.chain(role, language);
        List<Segment> segments = new ArrayList<>();
        int i = 0;
        while (i < clusters.size()) {
            UnicodeScript script = scripts.get(i);
            int itemEnd = i;
            while (itemEnd < clusters.size() && scripts.get(itemEnd) == script) itemEnd++;
            HostFace primary = null;
            for (HostFace face : chain) {
                if (face.supportsScript(script) && covers(face, text, clusters.get(i))) {
                    primary = face;
                    break;
                }
            }
            for (int c = i; c < itemEnd; c++) {
                int[] cluster = clusters.get(c);
                HostFace chosen = primary != null && covers(primary, text, cluster) ? primary : null;
                if (chosen == null) {
                    UnicodeScript own = clusterScript(text, cluster[0], cluster[1]);
                    for (HostFace face : chain) {
                        // Punctuation may use a simple face even beside a joined script. Letters,
                        // including Common-script joining letters such as tatweel, may not.
                        if (face.supportsScript(own) && (face.supportsScript(script) || independentCommon(text, cluster))
                                && covers(face, text, cluster)) {
                            chosen = face;
                            break;
                        }
                    }
                }
                Segment last = segments.isEmpty() ? null : segments.getLast();
                if (last != null && last.face() == chosen && last.script() == script && last.end() == cluster[0]
                        && chosen != null) {
                    segments.set(segments.size() - 1, new Segment(last.start(), cluster[1], chosen, script));
                } else segments.add(new Segment(cluster[0], cluster[1], chosen, script));
            }
            i = itemEnd;
        }
        return segments;
    }

    private static UnicodeScript clusterScript(String text, int start, int end) {
        for (int i = start; i < end; ) {
            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            UnicodeScript script = UnicodeScript.of(codePoint);
            if (script != UnicodeScript.COMMON && script != UnicodeScript.INHERITED && script != UnicodeScript.UNKNOWN)
                return script;
        }
        return UnicodeScript.COMMON;
    }

    private static boolean independentCommon(String text, int[] cluster) {
        for (int i = cluster[0]; i < cluster[1]; ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (BitmapFaceBase.ignorable(cp)) continue;
            int type = Character.getType(cp);
            if (UnicodeScript.of(cp) != UnicodeScript.COMMON || Character.isLetter(cp)
                    || type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK) return false;
        }
        return true;
    }

    private static boolean covers(HostFace face, String text, int[] cluster) {
        if (!face.available()) return false;
        String value = text.substring(cluster[0], cluster[1]);
        if (face instanceof ShapingFace openType) return openType.covers(value);
        for (int i = 0; i < value.length(); ) {
            int codePoint = value.codePointAt(i);
            i += Character.charCount(codePoint);
            if (!HostFace.SIMPLE_SCRIPTS.contains(UnicodeScript.of(codePoint)) && !BitmapFaceBase.ignorable(codePoint))
                return false;
        }
        return ((BitmapFaceBase) face).cluster(value) != null;
    }

    private long emit(String text, Segment segment, boolean rtl, TextLanguage language, NativeFace nativeFace,
                      long pen, List<PlacedGlyph> glyphs, List<String> missing, VisualCarets.Builder carets) {
        if (segment.face() instanceof ShapingFace openType) {
            ShapingFace.Run run = openType.shape(text, segment.start(), segment.end(), rtl, segment.script(),
                    language.locale());
            if (run != null) {
                long[] pens = new long[run.glyphs().length + 1];
                for (int i = 0; i < run.glyphs().length; i++) {
                    pens[i] = pen;
                    int cluster = run.clusters()[i];
                    int x = (int) Math.round((pen + run.xOffsets()[i]) / 64.0);
                    int y = (int) -Math.round(run.yOffsets()[i] / 64.0);
                    int advance = (int) Math.round(run.advances()[i] / 64.0);
                    if (run.glyphs()[i] == 0) {
                        // .notdef: the font lacks a glyph the shaper needed. Never report success.
                        int end = Graphemes.next(text, cluster);
                        missing.add(text.substring(cluster, Math.min(end, segment.end())));
                        glyphs.add(new PlacedGlyph(PlacedGlyph.Kind.MISSING, openType, 0, x, 0,
                                Math.max(advance, nativeFace.advance()), cluster));
                        pen += Math.max(run.advances()[i], nativeFace.advance() * 64L) - run.advances()[i];
                    } else {
                        glyphs.add(new PlacedGlyph(PlacedGlyph.Kind.BITMAP, openType, run.glyphs()[i], x, y, advance, cluster));
                    }
                    pen += run.advances()[i];
                }
                pen = Math.round(pen / 64.0) * 64; // keep later bitmap glyphs on the pixel grid
                pens[run.glyphs().length] = pen;
                addShapedClusters(text, segment, rtl, openType, run, pens, carets);
                return pen;
            }
        }
        // Bitmap faces and missing clusters: one cluster at a time, visual order within the run.
        List<int[]> clusters = new ArrayList<>();
        for (int index = segment.start(); index < segment.end(); ) {
            int next = Math.min(segment.end(), Graphemes.next(text, index));
            clusters.add(new int[] {index, next});
            index = next;
        }
        if (rtl) java.util.Collections.reverse(clusters);
        for (int[] cluster : clusters) {
            String value = text.substring(cluster[0], cluster[1]);
            int penX = (int) Math.round(pen / 64.0);
            long clusterStart = pen;
            if (!(segment.face() instanceof BitmapFaceBase face)) {
                missing.add(value);
                glyphs.add(new PlacedGlyph(PlacedGlyph.Kind.MISSING, null, 0, penX, 0, nativeFace.advance(), cluster[0]));
                pen += nativeFace.advance() * 64L;
                carets.add(cluster[0], cluster[1], clusterStart, pen, rtl, null);
                continue;
            }
            ClusterGlyphs drawn = face.cluster(rtl ? mirrored(value) : value);
            if (drawn == null) drawn = face.cluster(value);
            int baseX = penX;
            for (int g = 0; g < drawn.glyphs().length; g++) {
                int x = drawn.overlays()[g] ? baseX : (int) Math.round(pen / 64.0);
                if (!drawn.overlays()[g]) baseX = x;
                glyphs.add(new PlacedGlyph(drawn.kinds()[g], face, drawn.glyphs()[g], x, 0, drawn.advances()[g], cluster[0]));
                pen += drawn.advances()[g] * 64L;
            }
            carets.add(cluster[0], cluster[1], clusterStart, pen, rtl, null);
        }
        return pen;
    }

    /**
     * Records each HarfBuzz cluster's drawn extent for carets. Monotone clusters cover the
     * text from their own index to the next larger one in the run. A cluster drawn by a single
     * advancing glyph that spans several characters is a ligature; its GDEF carets, when the
     * font has them, place the boundaries inside it.
     */
    private static void addShapedClusters(String text, Segment segment, boolean rtl, ShapingFace face,
                                          ShapingFace.Run run, long[] pens, VisualCarets.Builder carets) {
        int count = run.glyphs().length;
        int[] values = Arrays.stream(run.clusters()).distinct().sorted().toArray();
        for (int i = 0; i < count; ) {
            int cluster = run.clusters()[i];
            int last = i;
            while (last + 1 < count && run.clusters()[last + 1] == cluster) last++;
            int rank = Arrays.binarySearch(values, cluster);
            int start = rank == 0 ? segment.start() : cluster;
            int end = rank + 1 < values.length ? values[rank + 1] : segment.end();
            long[] ligature = null;
            if (end - start > Character.charCount(text.codePointAt(start))) {
                int advancing = -1;
                for (int g = i; g <= last; g++) {
                    if (run.advances()[g] == 0) continue;
                    advancing = advancing == -1 ? g : -2;
                }
                if (advancing >= 0 && run.glyphs()[advancing] != 0) {
                    int[] offsets = face.ligatureCarets(run.glyphs()[advancing]);
                    if (offsets.length > 0) {
                        ligature = new long[offsets.length];
                        for (int c = 0; c < offsets.length; c++) ligature[c] = pens[advancing] + offsets[c];
                    }
                }
            }
            carets.add(start, end, pens[i], pens[last + 1], rtl, ligature);
            i = last + 1;
        }
    }

    /** Bracket pairs swap in right-to-left runs drawn by bitmap faces (HarfBuzz mirrors its own). */
    private static String mirrored(String cluster) {
        if (cluster.length() != 1) return cluster;
        char c = cluster.charAt(0);
        char mirror = switch (c) {
            case '(' -> ')'; case ')' -> '(';
            case '[' -> ']'; case ']' -> '[';
            case '{' -> '}'; case '}' -> '{';
            case '<' -> '>'; case '>' -> '<';
            case '«' -> '»'; case '»' -> '«';
            case '‹' -> '›'; case '›' -> '‹';
            default -> c;
        };
        return String.valueOf(mirror);
    }
}
