package slaytherobotnik.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.AtlasFont;
import java.nio.charset.StandardCharsets;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The game's small all-caps pixel font, read from {@code art/font.txt} (see that file for the
 * format). Glyphs are packed into one white image, so text is tinted per draw call and
 * batches with everything else.
 *
 * <p>When a translated string contains characters outside {@code art/font.txt} (accented Latin,
 * Cyrillic, CJK, Arabic, Urdu, Devanagari, Bengali, Thai, etc.), drawing and measurement fall
 * back to {@link SceneCanvas#text}, {@link SceneCanvas#textWidth} and
 * {@link SceneCanvas#textHeight}, and wrapping uses {@link BreakIterator#getLineInstance(Locale)}
 * for the active language so CJK and Thai break cleanly.
 *
 * <p>Besides plain text it understands the card markup produced by
 * {@link slaytherobotnik.core.Cards#describe}: {@code <g>..</g>} green, {@code <r>..</r>}
 * red and {@code <k>..</k>} gold keywords, and wraps such text to a width.
 */
public final class SmallFont {
    public static final int HEIGHT = 5;
    public static final int LINE = 7;
    private static final int CACHE_LIMIT = 2048;
    /**
     * Zero-width space ({@code Character.FORMAT}) appended to pure-ASCII lines inside a host-font
     * paragraph so {@link SceneCanvas#text} routes them through the engine's proportional host
     * shaper instead of its fixed-width 10px ASCII atlas, keeping every line of a paragraph in
     * one uniform face.
     */
    private static final String HOST_MARKER = "\u200B";

    private final AtlasFont font;
    private final Set<Character> glyphs = new HashSet<>();
    private final Map<String, Integer> widthCache = new HashMap<>();
    private final Map<String, Integer> heightCache = new HashMap<>();
    private String languageTag = "en";
    private Locale locale = Locale.ENGLISH;
    private Lettering lettering;

    public SmallFont(byte[] fontText) {
        font = AtlasFont.parse(fontText, HEIGHT);
        for (String line : new String(fontText, StandardCharsets.UTF_8).split("\n")) {
            String header = line.strip();
            if (header.length() == 3 && header.startsWith("= ")) {
                glyphs.add(Character.toUpperCase(header.charAt(2)));
            }
        }
    }

    /** Updates the active BCP 47 language tag (clears cached measurements when it changes). */
    public void setLanguage(String tag) {
        String next = (tag == null || tag.isBlank()) ? "en" : tag;
        if (!next.equals(languageTag)) {
            languageTag = next;
            locale = Locale.forLanguageTag(next);
            widthCache.clear();
            heightCache.clear();
        }
    }

    public String languageTag() {
        return languageTag;
    }

    /** The game's own lettering, once the ROM is open: buttons and labels use its menu font where it fits. */
    public Lettering lettering() {
        return lettering;
    }

    public void useLettering(Lettering lettering) {
        this.lettering = lettering;
    }

    /**
     * True when every character in {@code text} other than spaces and line breaks (after stripping markup tags) is in
     * {@code art/font.txt}.
     */
    public boolean ownFont(String text) {
        if (text == null || text.isEmpty()) {
            return true;
        }
        String plain = strip(text);
        for (int i = 0; i < plain.length(); i++) {
            char c = plain.charAt(i);
            // Line breaks are layout, not glyphs: a keyword on its own line ("\nExhaust.") keeps the pixel face.
            if (c != ' ' && c != '\n' && !glyphs.contains(Character.toUpperCase(c))) {
                return false;
            }
        }
        return true;
    }

    /** True when {@code text} contains any right-to-left character (Arabic, Urdu, Hebrew, etc.). */
    public static boolean containsRtl(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            byte dir = Character.getDirectionality(cp);
            if (dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                    || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
                    || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING
                    || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE) {
                return true;
            }
            i += Character.charCount(cp);
        }
        return false;
    }

    private static boolean hasTags(String text) {
        return text != null && text.indexOf('<') >= 0
                && (text.contains("<g>") || text.contains("<r>") || text.contains("<k>"));
    }

    /** Width in pixels of plain or markup text (uses cached host measurement when {@code canvas} is absent). */
    public int width(String text) {
        return width(null, text, 1);
    }

    /** Width in pixels at scale 1, using {@code canvas} for non-ASCII scripts. */
    public int width(SceneCanvas canvas, String text) {
        return width(canvas, text, 1);
    }

    /** True when any non-empty string in {@code texts} contains characters outside {@code art/font.txt}. */
    public boolean needsHost(String... texts) {
        for (String t : texts) {
            if (t != null && !t.isEmpty() && !ownFont(t)) {
                return true;
            }
        }
        return false;
    }

    /** Routes a pure-ASCII string through the engine's proportional host face when inside a host block. */
    private String hostArg(String plain, boolean forceHost) {
        if (!forceHost || plain == null || plain.isEmpty()) {
            return plain == null ? "" : plain;
        }
        return ownFont(plain) ? plain + HOST_MARKER : plain;
    }

    /** Width in pixels at {@code scale}; host-rendered text always renders at scale 1. */
    public int width(SceneCanvas canvas, String text, int scale) {
        return width(canvas, text, scale, false);
    }

    /** Width in pixels at {@code scale}, forcing the engine's proportional host face when {@code forceHost} is true. */
    public int width(SceneCanvas canvas, String text, int scale, boolean forceHost) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        String plain = strip(text);
        if (plain.isEmpty()) {
            return 0;
        }
        if (!forceHost && ownFont(plain)) {
            return font.width(plain) * scale;
        }
        if (hasTags(text) && !containsRtl(plain)) {
            int total = 0;
            for (Run run : splitRuns(text, 0)) {
                total += measurePlainWidth(canvas, hostArg(run.text, true));
            }
            return total;
        }
        return measurePlainWidth(canvas, hostArg(plain, true));
    }

    private int measurePlainWidth(SceneCanvas canvas, String plain) {
        if (plain.isEmpty()) {
            return 0;
        }
        if (canvas != null) {
            int w = canvas.textWidth(plain);
            if (widthCache.size() >= CACHE_LIMIT) {
                widthCache.clear();
            }
            widthCache.put(plain, w);
            return w;
        }
        Integer cached = widthCache.get(plain);
        return cached != null ? cached : plain.length() * 8;
    }

    /** Glyph height in pixels at scale 1 (5 for the bitmap font, 10–22 for host-shaped scripts). */
    public int height(SceneCanvas canvas, String text) {
        return height(canvas, text, 1);
    }

    /** Glyph height in pixels at {@code scale}; host-rendered text always renders at scale 1. */
    public int height(SceneCanvas canvas, String text, int scale) {
        return height(canvas, text, scale, false);
    }

    /** Glyph height in pixels at {@code scale}, forcing the host face when {@code forceHost} is true. */
    public int height(SceneCanvas canvas, String text, int scale, boolean forceHost) {
        if (text == null || text.isEmpty()) {
            return HEIGHT * scale;
        }
        String plain = strip(text);
        if (plain.isEmpty() || (!forceHost && ownFont(plain))) {
            return HEIGHT * scale;
        }
        String measured = hostArg(plain, true);
        if (canvas != null) {
            int h = canvas.textHeight(measured);
            if (heightCache.size() >= CACHE_LIMIT) {
                heightCache.clear();
            }
            heightCache.put(measured, h);
            return h;
        }
        Integer cached = heightCache.get(measured);
        return cached != null ? cached : 15;
    }

    /** Vertical line pitch for stacking lines of {@code text}. */
    public int lineHeight(SceneCanvas canvas, String text) {
        return lineHeight(canvas, text, false);
    }

    /** Vertical line pitch, forcing the host face when {@code forceHost} is true. */
    public int lineHeight(SceneCanvas canvas, String text, boolean forceHost) {
        if (text == null || text.isEmpty()) {
            return LINE;
        }
        String plain = strip(text);
        if (plain.isEmpty() || (!forceHost && ownFont(plain))) {
            return LINE;
        }
        String measured = hostArg(plain, true);
        if (canvas != null) {
            int h = canvas.textHeight(measured);
            if (heightCache.size() >= CACHE_LIMIT) {
                heightCache.clear();
            }
            heightCache.put(measured, h);
            return Math.max(LINE, h);
        }
        Integer cached = heightCache.get(measured);
        return Math.max(LINE, cached != null ? cached : 15);
    }

    /** Tighter vertical step for dense boxes (card banners/names) without clipping glyph ink. */
    public int compactStep(SceneCanvas canvas, String text, boolean forceHost) {
        int h = lineHeight(canvas, text, forceHost);
        if (!forceHost && ownFont(text)) {
            return LINE;
        }
        if (h <= 12) {
            return Math.max(10, h - 1);
        }
        if (h <= 16) {
            return Math.max(12, h - 1);
        }
        return Math.max(15, h - 6);
    }

    private boolean anyNeedsHost(List<String> lines) {
        for (String line : lines) {
            if (!ownFont(line)) {
                return true;
            }
        }
        return false;
    }

    /** Total height of a wrapped list of lines (uniform host pitch if any line needs the host font). */
    public int linesHeight(SceneCanvas canvas, List<String> lines) {
        return linesHeight(canvas, lines, anyNeedsHost(lines));
    }

    /** Total height of a wrapped list of lines with explicit host-font selection. */
    public int linesHeight(SceneCanvas canvas, List<String> lines, boolean forceHost) {
        int total = 0;
        for (String line : lines) {
            total += lineHeight(canvas, line, forceHost);
        }
        return total;
    }

    /**
     * A short pixel-face label (a card name) on the fewest lines, at most {@code maxLines}, that each fit
     * {@code maxWidth} (as drawn, or once squeezed by {@link #fitsSqueezed} when {@code squeeze} is set), breaking
     * only at a space or after a hyphen, never inside a word; among layouts with that many lines, the one whose widest
     * line is narrowest. Null when none fits.
     */
    public List<String> wrapName(String text, int maxWidth, int maxLines, boolean squeeze) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        // Pieces end at a break opportunity: "Self-" + "Doubt+", "Light " + "Speed " + "Attack+".
        List<String> pieces = new ArrayList<>();
        String t = text.trim().replaceAll(" +", " ");
        int start = 0;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if ((ch == ' ' || (ch == '-' && i > start && i + 1 < t.length() && t.charAt(i + 1) != ' '))) {
                pieces.add(t.substring(start, i + 1));
                start = i + 1;
            }
        }
        pieces.add(t.substring(start));
        int n = pieces.size();
        for (int lines = 1; lines <= Math.min(maxLines, n); lines++) {
            List<String> best = null;
            int bestW = Integer.MAX_VALUE;
            // Every way to cut the pieces into `lines` runs (names are a handful of words).
            for (int mask = 0; mask < (1 << (n - 1)); mask++) {
                if (Integer.bitCount(mask) != lines - 1) {
                    continue;
                }
                List<String> out = new ArrayList<>(lines);
                StringBuilder cur = new StringBuilder();
                int widest = 0;
                boolean fits = true;
                for (int i = 0; i < n; i++) {
                    cur.append(pieces.get(i));
                    if (i == n - 1 || (mask & (1 << i)) != 0) {
                        String line = cur.toString().stripTrailing();
                        fits &= squeeze ? fitsSqueezed(line, maxWidth) : width(null, line) <= maxWidth;
                        widest = Math.max(widest, width(null, line));
                        out.add(line);
                        cur.setLength(0);
                    }
                }
                if (fits && widest < bestW) {
                    bestW = widest;
                    best = out;
                }
            }
            if (best != null) {
                return best;
            }
        }
        return null;
    }

    /** True when pixel-face {@code text} fits {@code maxWidth}, squeezing its letter gaps if it must. */
    public boolean fitsSqueezed(String text, int maxWidth) {
        return width(null, text) - Math.max(0, text.length() - 1) <= maxWidth;
    }

    /** Width {@link #drawFitted} uses for pixel-face {@code text} within {@code maxWidth}. */
    public int fittedWidth(String text, int maxWidth) {
        int w = width(null, text);
        return w <= maxWidth ? w : Math.max(w - Math.max(0, text.length() - 1), maxWidth);
    }

    /**
     * Draws pixel-face {@code text} with its 1-pixel drop shadow, narrowing it to {@code maxWidth} when it is wider
     * by dropping just enough letter gaps, spread evenly through the word (the glyphs stay whole).
     */
    public void drawFitted(SceneCanvas canvas, String text, int x, int y, int argb, int maxWidth) {
        int w = width(null, text);
        int gaps = Math.max(0, text.length() - 1);
        if (w <= maxWidth || gaps == 0) {
            drawShadowed(canvas, text, x, y, argb);
            return;
        }
        int drop = Math.min(gaps, w - maxWidth);
        int cx = x;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            font.draw(canvas, ch, cx + 1, y + 1, 0xC0000000, 1);
            font.draw(canvas, ch, cx, y, argb, 1);
            int j = i + 1; // the gap after glyph i
            boolean dropped = j <= gaps && (j * drop) / gaps != ((j - 1) * drop) / gaps;
            cx += font.width(ch) + (dropped ? 0 : 1);
        }
    }

    /** Truncates plain {@code text} with an ellipsis so it fits within {@code maxWidth}. */
    public String ellipsis(SceneCanvas canvas, String text, int maxWidth) {
        return ellipsis(canvas, text, maxWidth, false);
    }

    /**
     * Truncates plain {@code text} so it fits within {@code maxWidth}. Uses ASCII {@code "..."}
     * in the mod's bitmap font and compact {@code "…"} (U+2026) in the host font to preserve
     * more characters when truncation is unavoidable.
     */
    public String ellipsis(SceneCanvas canvas, String text, int maxWidth, boolean forceHost) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        boolean host = forceHost || !ownFont(text);
        if (width(canvas, text, 1, host) <= maxWidth) {
            return text;
        }
        String dots = host ? "\u2026" : "...";
        int dotsW = width(canvas, dots, 1, host);
        if (maxWidth <= dotsW) {
            return dots;
        }
        BreakIterator chars = BreakIterator.getCharacterInstance(locale);
        chars.setText(text);
        int lastGood = 0;
        for (int end = chars.next(); end != BreakIterator.DONE; end = chars.next()) {
            String candidate = text.substring(0, end).stripTrailing() + dots;
            if (width(canvas, candidate, 1, host) > maxWidth) {
                break;
            }
            lastGood = end;
        }
        if (lastGood == 0) {
            return dots;
        }
        return text.substring(0, lastGood).stripTrailing() + dots;
    }

    /** Draws plain text. */
    public void draw(SceneCanvas canvas, String text, int x, int y, int argb) {
        draw(canvas, text, x, y, argb, 1, false);
    }

    /** Draws plain text at an integer scale (host-rendered scripts draw at scale 1 with their built-in outline). */
    public void draw(SceneCanvas canvas, String text, int x, int y, int argb, int scale) {
        draw(canvas, text, x, y, argb, scale, false);
    }

    /** Draws plain text, forcing the proportional host face when {@code forceHost} is true. */
    public void draw(SceneCanvas canvas, String text, int x, int y, int argb, int scale, boolean forceHost) {
        if (text == null || text.isEmpty()) {
            return;
        }
        if (!forceHost && ownFont(text)) {
            font.draw(canvas, text, x, y, argb, scale);
        } else {
            canvas.text(hostArg(text, true), x, y, argb);
        }
    }

    /** Text with a 1-pixel drop shadow, readable over any background. */
    public void drawShadowed(SceneCanvas canvas, String text, int x, int y, int argb) {
        drawShadowed(canvas, text, x, y, argb, 1, false);
    }

    public void drawShadowed(SceneCanvas canvas, String text, int x, int y, int argb, int scale) {
        drawShadowed(canvas, text, x, y, argb, scale, false);
    }

    /** Draws shadowed text, forcing the proportional host face when {@code forceHost} is true. */
    public void drawShadowed(SceneCanvas canvas, String text, int x, int y, int argb, int scale, boolean forceHost) {
        if (text == null || text.isEmpty()) {
            return;
        }
        if (!forceHost && ownFont(text)) {
            font.draw(canvas, text, x + scale, y + scale, 0xC0000000, scale);
            font.draw(canvas, text, x, y, argb, scale);
        } else {
            canvas.text(hostArg(text, true), x, y, argb);
        }
    }

    /** Text with a full 1-pixel outline (for numbers over sprites and headings). */
    public void drawOutlined(SceneCanvas canvas, String text, int x, int y, int argb, int scale) {
        if (text == null || text.isEmpty()) {
            return;
        }
        if (ownFont(text)) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx != 0 || dy != 0) {
                        font.draw(canvas, text, x + dx, y + dy, 0xFF000000, scale);
                    }
                }
            }
            font.draw(canvas, text, x, y, argb, scale);
        } else {
            canvas.text(text, x, y, argb);
        }
    }

    public void drawCentered(SceneCanvas canvas, String text, int centerX, int y, int argb) {
        drawCentered(canvas, text, centerX, y, argb, false);
    }

    public void drawCentered(SceneCanvas canvas, String text, int centerX, int y, int argb, boolean forceHost) {
        drawShadowed(canvas, text, centerX - width(canvas, text, 1, forceHost) / 2, y, argb, 1, forceHost);
    }

    // ------------------------------------------------------------------ markup

    /** Removes {@code <g> <r> <k>} tags. */
    public static String strip(String markup) {
        if (markup == null || markup.indexOf('<') < 0) {
            return markup == null ? "" : markup;
        }
        return markup.replace("<g>", "").replace("</g>", "").replace("<r>", "").replace("</r>", "")
                .replace("<k>", "").replace("</k>", "");
    }

    /** Wraps markup text to {@code maxWidth} using cached widths when {@code canvas} is absent. */
    public List<String> wrap(String markup, int maxWidth) {
        return wrap(null, markup, maxWidth);
    }

    /**
     * Wraps markup text to {@code maxWidth}; newlines force breaks. Uses {@link BreakIterator}
     * on the stripped plain text so Chinese, Japanese and Thai break at legal line boundaries,
     * and falls back to character breaks for a single token wider than {@code maxWidth}.
     * Markup tags stay balanced per line.
     */
    public List<String> wrap(SceneCanvas canvas, String markup, int maxWidth) {
        return wrap(canvas, markup, maxWidth, !ownFont(markup));
    }

    /** Wraps markup text to {@code maxWidth} with explicit host-font selection across all paragraphs. */
    public List<String> wrap(SceneCanvas canvas, String markup, int maxWidth, boolean forceHost) {
        List<String> lines = new ArrayList<>();
        if (markup == null) {
            return lines;
        }
        boolean host = forceHost || !ownFont(markup);
        for (String paragraph : markup.split("\n", -1)) {
            if (paragraph.isEmpty()) {
                lines.add("");
                continue;
            }
            wrapParagraph(canvas, paragraph, Math.max(8, maxWidth), Math.max(8, maxWidth), host, lines);
        }
        return lines;
    }

    /**
     * Wraps plain text using {@code firstWidth} for the first line and {@code restWidth} for
     * subsequent lines (e.g. a card title banner whose first line sits beside the cost gem),
     * capping at {@code maxLines} and ellipsizing the final line only if text still overflows.
     */
    public List<String> wrapBounded(SceneCanvas canvas, String text, int firstWidth, int restWidth,
            int maxLines, boolean forceHost) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        boolean host = forceHost || !ownFont(text);
        wrapParagraph(canvas, text, Math.max(8, firstWidth), Math.max(8, restWidth), host, out);
        if (out.size() <= maxLines || maxLines <= 0) {
            return out;
        }
        // If an unspaced script (e.g. Thai/CJK) overflowed maxLines because BreakIterator left
        // an under-filled first line, pack by grapheme clusters before resorting to ellipsis.
        if (text.indexOf(' ') < 0) {
            List<String> packed = new ArrayList<>();
            char[] noTags = new char[text.length()];
            int tail = breakLongSegment(canvas, text, noTags, 0, text.length(), 0,
                    Math.max(8, firstWidth), Math.max(8, restWidth), host, packed);
            if (tail < text.length()) {
                packed.add(text.substring(tail));
            }
            if (packed.size() <= maxLines) {
                return packed;
            }
            out = packed;
        }
        List<String> bounded = new ArrayList<>(maxLines);
        int consumed = 0;
        for (int i = 0; i < maxLines - 1; i++) {
            String line = out.get(i);
            bounded.add(line);
            int idx = text.indexOf(line, consumed);
            consumed = idx >= 0 ? idx + line.length() : Math.min(text.length(), consumed + line.length());
        }
        String rest = text.substring(Math.min(consumed, text.length())).stripLeading();
        int lastWidth = maxLines == 1 ? firstWidth : restWidth;
        bounded.add(ellipsis(canvas, rest, Math.max(8, lastWidth), host));
        return bounded;
    }

    private void wrapParagraph(SceneCanvas canvas, String paragraph, int firstWidth, int restWidth,
            boolean forceHost, List<String> out) {
        // Parse paragraph into plain characters plus a parallel tag-code array (0=none, 'g', 'r', 'k').
        StringBuilder plainBuf = new StringBuilder(paragraph.length());
        char[] tagAt = new char[paragraph.length()];
        int len = 0;
        char currentTag = 0;
        for (int i = 0; i < paragraph.length(); ) {
            if (paragraph.startsWith("</", i) && i + 3 < paragraph.length() && paragraph.charAt(i + 3) == '>') {
                currentTag = 0;
                i += 4;
            } else if (paragraph.charAt(i) == '<' && i + 2 < paragraph.length() && paragraph.charAt(i + 2) == '>'
                    && isMarkupTag(paragraph.charAt(i + 1))) {
                currentTag = paragraph.charAt(i + 1);
                i += 3;
            } else {
                plainBuf.append(paragraph.charAt(i));
                tagAt[len++] = currentTag;
                i++;
            }
        }
        String plain = plainBuf.toString();
        if (plain.isEmpty()) {
            out.add("");
            return;
        }
        int startCount = out.size();
        BreakIterator brk = BreakIterator.getLineInstance(locale);
        brk.setText(plain);
        int lineStart = 0;
        int lineEnd = 0;
        int segStart = brk.first();
        for (int segEnd = brk.next(); segEnd != BreakIterator.DONE; segStart = segEnd, segEnd = brk.next()) {
            int maxWidth = out.size() == startCount ? firstWidth : restWidth;
            if (lineStart == lineEnd) {
                // Skip leading ASCII spaces on a new line.
                while (segStart < segEnd && plain.charAt(segStart) == ' ') {
                    segStart++;
                }
                if (segStart == segEnd) {
                    lineStart = segEnd;
                    lineEnd = segEnd;
                    continue;
                }
                lineStart = segStart;
            }
            int trimmedEnd = trimRightSpaces(plain, lineStart, segEnd);
            String candidate = rebuildMarkup(plain, tagAt, lineStart, trimmedEnd);
            if (width(canvas, candidate, 1, forceHost) <= maxWidth) {
                lineEnd = segEnd;
            } else if (lineEnd > lineStart) {
                // Start new line with current segment (trimmed on left).
                int nextStart = segStart;
                while (nextStart < segEnd && plain.charAt(nextStart) == ' ') {
                    nextStart++;
                }
                boolean attached = nextStart == segStart && (segStart == 0 || plain.charAt(segStart - 1) != ' ');
                if (attached && nextStart < segEnd
                        && width(canvas, rebuildMarkup(plain, tagAt, nextStart, trimRightSpaces(plain, nextStart, segEnd)),
                                1, forceHost) > restWidth) {
                    // An unspaced script (e.g. Thai) split off a tiny prefix before an overlong stem;
                    // break smoothly across the full span rather than stranding a 1-glyph orphan line.
                    lineStart = breakLongSegment(canvas, plain, tagAt, lineStart, segEnd, startCount,
                            firstWidth, restWidth, forceHost, out);
                    lineEnd = segEnd;
                } else {
                    out.add(rebuildMarkup(plain, tagAt, lineStart, trimRightSpaces(plain, lineStart, lineEnd)));
                    if (nextStart == segEnd) {
                        lineStart = segEnd;
                        lineEnd = segEnd;
                    } else {
                        int nextMax = out.size() == startCount ? firstWidth : restWidth;
                        String single = rebuildMarkup(plain, tagAt, nextStart, trimRightSpaces(plain, nextStart, segEnd));
                        if (width(canvas, single, 1, forceHost) <= nextMax) {
                            lineStart = nextStart;
                            lineEnd = segEnd;
                        } else {
                            lineStart = breakLongSegment(canvas, plain, tagAt, nextStart, segEnd, startCount,
                                    firstWidth, restWidth, forceHost, out);
                            lineEnd = segEnd;
                        }
                    }
                }
            } else {
                // Single segment exceeds maxWidth on an empty line: break by grapheme clusters.
                lineStart = breakLongSegment(canvas, plain, tagAt, lineStart, segEnd, startCount,
                        firstWidth, restWidth, forceHost, out);
                lineEnd = segEnd;
            }
        }
        if (lineEnd > lineStart) {
            int trimmedEnd = trimRightSpaces(plain, lineStart, lineEnd);
            if (trimmedEnd > lineStart) {
                out.add(rebuildMarkup(plain, tagAt, lineStart, trimmedEnd));
            }
        }
    }

    /** Breaks an overlong segment at grapheme boundaries, returning the start index of the remaining tail. */
    private int breakLongSegment(SceneCanvas canvas, String plain, char[] tagAt, int from, int to, int startCount,
            int firstWidth, int restWidth, boolean forceHost, List<String> out) {
        BreakIterator chars = BreakIterator.getCharacterInstance(locale);
        chars.setText(plain.substring(from, to));
        int curStart = from;
        int curEnd = from;
        for (int pos = chars.next(); pos != BreakIterator.DONE; pos = chars.next()) {
            int abs = from + pos;
            int maxWidth = out.size() == startCount ? firstWidth : restWidth;
            String candidate = rebuildMarkup(plain, tagAt, curStart, trimRightSpaces(plain, curStart, abs));
            if (curEnd > curStart && width(canvas, candidate, 1, forceHost) > maxWidth) {
                out.add(rebuildMarkup(plain, tagAt, curStart, trimRightSpaces(plain, curStart, curEnd)));
                curStart = curEnd;
            }
            curEnd = abs;
        }
        return curStart;
    }

    private static int trimRightSpaces(String s, int start, int end) {
        int e = end;
        while (e > start && s.charAt(e - 1) == ' ') {
            e--;
        }
        return e;
    }

    private static boolean isMarkupTag(char ch) {
        return ch == 'g' || ch == 'r' || ch == 'k';
    }

    private static String rebuildMarkup(String plain, char[] tagAt, int start, int end) {
        StringBuilder sb = new StringBuilder(end - start + 12);
        char open = 0;
        for (int i = start; i < end; i++) {
            char t = tagAt[i];
            if (t != open) {
                if (open != 0) {
                    sb.append("</").append(open).append('>');
                }
                if (t != 0) {
                    sb.append('<').append(t).append('>');
                }
                open = t;
            }
            sb.append(plain.charAt(i));
        }
        if (open != 0) {
            sb.append("</").append(open).append('>');
        }
        return sb.toString();
    }

    private record Run(String text, int color) {
    }

    private static List<Run> splitRuns(String markup, int base) {
        List<Run> runs = new ArrayList<>();
        int color = base;
        int i = 0;
        StringBuilder run = new StringBuilder();
        while (i <= markup.length()) {
            boolean end = i == markup.length();
            boolean tag = !end && markup.charAt(i) == '<' && markup.indexOf('>', i) > i;
            if (end || tag) {
                if (run.length() > 0) {
                    runs.add(new Run(run.toString(), color));
                    run.setLength(0);
                }
                if (end) {
                    break;
                }
                int close = markup.indexOf('>', i);
                String name = markup.substring(i + 1, close);
                color = switch (name) {
                    case "g" -> Colors.TEXT_GOOD;
                    case "r" -> Colors.TEXT_BAD;
                    case "k" -> Colors.TEXT_KEYWORD;
                    default -> base;
                };
                i = close + 1;
                continue;
            }
            run.append(markup.charAt(i));
            i++;
        }
        return runs;
    }

    private static int singleTagColor(String markup, int base) {
        int chosen = 0;
        for (Run run : splitRuns(markup, base)) {
            if (!run.text.isBlank()) {
                if (chosen == 0) {
                    chosen = run.color;
                } else if (chosen != run.color) {
                    return base;
                }
            }
        }
        return chosen == 0 ? base : chosen;
    }

    /** Draws one line of markup; {@code base} is the colour outside tags. */
    public void drawMarkup(SceneCanvas canvas, String markup, int x, int y, int base) {
        drawMarkup(canvas, markup, x, y, base, false);
    }

    /** Draws one line of markup, forcing the proportional host face when {@code forceHost} is true. */
    public void drawMarkup(SceneCanvas canvas, String markup, int x, int y, int base, boolean forceHost) {
        if (markup == null || markup.isEmpty()) {
            return;
        }
        String plain = strip(markup);
        if (plain.isEmpty()) {
            return;
        }
        if (!forceHost && ownFont(plain)) {
            int cx = x;
            for (Run run : splitRuns(markup, base)) {
                drawShadowed(canvas, run.text, cx, y, run.color);
                // font.width() already counts a trailing space; +1 is the usual letter gap.
                cx += font.width(run.text) + 1;
            }
            return;
        }
        // Host-shaped scripts: RTL lines must be shaped whole so right-to-left order and joining stay intact.
        if (!hasTags(markup) || containsRtl(plain)) {
            canvas.text(hostArg(plain, true), x, y, singleTagColor(markup, base));
            return;
        }
        int cx = x;
        for (Run run : splitRuns(markup, base)) {
            String shaped = hostArg(run.text, true);
            canvas.text(shaped, cx, y, run.color);
            cx += measurePlainWidth(canvas, shaped);
        }
    }

    /** Draws wrapped markup lines left-aligned at {@code (x, y)} with uniform font selection. Returns the height used. */
    public int drawParagraph(SceneCanvas canvas, List<String> lines, int x, int y, int base) {
        return drawParagraph(canvas, lines, x, y, base, anyNeedsHost(lines));
    }

    /** Draws wrapped markup lines left-aligned at {@code (x, y)} with explicit host-font selection. Returns the height used. */
    public int drawParagraph(SceneCanvas canvas, List<String> lines, int x, int y, int base, boolean forceHost) {
        boolean host = forceHost || anyNeedsHost(lines);
        int cy = y;
        for (String line : lines) {
            drawMarkup(canvas, line, x, cy, base, host);
            cy += lineHeight(canvas, line, host);
        }
        return cy - y;
    }

    /** Draws wrapped markup lines centred on {@code centerX} with uniform font selection. Returns the height used. */
    public int drawParagraphCentered(SceneCanvas canvas, List<String> lines, int centerX, int y, int base) {
        return drawParagraphCentered(canvas, lines, centerX, y, base, anyNeedsHost(lines));
    }

    /** Draws wrapped markup lines centred on {@code centerX} with explicit host-font selection. Returns the height used. */
    public int drawParagraphCentered(SceneCanvas canvas, List<String> lines, int centerX, int y, int base,
            boolean forceHost) {
        boolean host = forceHost || anyNeedsHost(lines);
        int cy = y;
        for (String line : lines) {
            drawMarkup(canvas, line, centerX - width(canvas, line, 1, host) / 2, cy, base, host);
            cy += lineHeight(canvas, line, host);
        }
        return cy - y;
    }

    /** Height that {@link #drawParagraphCenteredFitting} will use for {@code lines} within {@code maxHeight}. */
    public int linesHeightFitting(SceneCanvas canvas, List<String> lines, int maxHeight, boolean forceHost) {
        if (lines.isEmpty()) {
            return 0;
        }
        boolean host = forceHost || anyNeedsHost(lines);
        int full = linesHeight(canvas, lines, host);
        if (!host || lines.size() <= 1 || full <= maxHeight) {
            return full;
        }
        int total = 0;
        for (int i = 0; i < lines.size(); i++) {
            total += i + 1 < lines.size()
                    ? compactStep(canvas, lines.get(i), host)
                    : lineHeight(canvas, lines.get(i), host);
        }
        return total;
    }

    /**
     * Draws wrapped markup lines centred on {@code centerX} inside {@code maxHeight}, switching
     * to {@link #compactStep} when full line pitch would exceed {@code maxHeight} (for tall-script
     * card descriptions). Returns the height used.
     */
    public int drawParagraphCenteredFitting(SceneCanvas canvas, List<String> lines, int centerX, int y,
            int maxHeight, int base, boolean forceHost) {
        if (lines.isEmpty()) {
            return 0;
        }
        boolean host = forceHost || anyNeedsHost(lines);
        boolean compact = host && lines.size() > 1 && linesHeight(canvas, lines, true) > maxHeight;
        int cy = y;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            drawMarkup(canvas, line, centerX - width(canvas, line, 1, host) / 2, cy, base, host);
            cy += (compact && i + 1 < lines.size())
                    ? compactStep(canvas, line, host)
                    : lineHeight(canvas, line, host);
        }
        return cy - y;
    }
}
