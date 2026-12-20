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

    /** True when every non-space character in {@code text} (after stripping markup tags) is in {@code art/font.txt}. */
    public boolean ownFont(String text) {
        if (text == null || text.isEmpty()) {
            return true;
        }
        String plain = strip(text);
        for (int i = 0; i < plain.length(); i++) {
            char c = plain.charAt(i);
            if (c != ' ' && !glyphs.contains(Character.toUpperCase(c))) {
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

    /** Width in pixels at {@code scale}; host-rendered text always renders at scale 1. */
    public int width(SceneCanvas canvas, String text, int scale) {
        return width(canvas, text, scale, false);
    }

    private int width(SceneCanvas canvas, String text, int scale, boolean forceHost) {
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
                total += measurePlainWidth(canvas, run.text);
            }
            return total;
        }
        return measurePlainWidth(canvas, plain);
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
        if (text == null || text.isEmpty()) {
            return HEIGHT * scale;
        }
        String plain = strip(text);
        if (plain.isEmpty() || ownFont(plain)) {
            return HEIGHT * scale;
        }
        if (canvas != null) {
            int h = canvas.textHeight(plain);
            if (heightCache.size() >= CACHE_LIMIT) {
                heightCache.clear();
            }
            heightCache.put(plain, h);
            return h;
        }
        Integer cached = heightCache.get(plain);
        return cached != null ? cached : 15;
    }

    /** Vertical line pitch for stacking lines of {@code text}. */
    public int lineHeight(SceneCanvas canvas, String text) {
        return lineHeight(canvas, text, false);
    }

    private int lineHeight(SceneCanvas canvas, String text, boolean forceHost) {
        if (text == null || text.isEmpty()) {
            return LINE;
        }
        String plain = strip(text);
        if (plain.isEmpty() || (!forceHost && ownFont(plain))) {
            return LINE;
        }
        if (canvas != null) {
            int h = canvas.textHeight(plain);
            if (heightCache.size() >= CACHE_LIMIT) {
                heightCache.clear();
            }
            heightCache.put(plain, h);
            return Math.max(LINE, h);
        }
        Integer cached = heightCache.get(plain);
        return Math.max(LINE, cached != null ? cached : 15);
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
        boolean forceHost = anyNeedsHost(lines);
        int total = 0;
        for (String line : lines) {
            total += lineHeight(canvas, line, forceHost);
        }
        return total;
    }

    /** Truncates plain {@code text} with {@code "..."} so it fits within {@code maxWidth}. */
    public String ellipsis(SceneCanvas canvas, String text, int maxWidth) {
        if (text == null || text.isEmpty() || width(canvas, text) <= maxWidth) {
            return text == null ? "" : text;
        }
        String dots = "...";
        int dotsW = width(canvas, dots);
        if (maxWidth <= dotsW) {
            return dots;
        }
        BreakIterator chars = BreakIterator.getCharacterInstance(locale);
        chars.setText(text);
        int lastGood = 0;
        for (int end = chars.next(); end != BreakIterator.DONE; end = chars.next()) {
            String candidate = text.substring(0, end).stripTrailing() + dots;
            if (width(canvas, candidate) > maxWidth) {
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
        draw(canvas, text, x, y, argb, 1);
    }

    /** Draws plain text at an integer scale (host-rendered scripts draw at scale 1 with their built-in outline). */
    public void draw(SceneCanvas canvas, String text, int x, int y, int argb, int scale) {
        if (text == null || text.isEmpty()) {
            return;
        }
        if (ownFont(text)) {
            font.draw(canvas, text, x, y, argb, scale);
        } else {
            canvas.text(text, x, y, argb);
        }
    }

    /** Text with a 1-pixel drop shadow, readable over any background. */
    public void drawShadowed(SceneCanvas canvas, String text, int x, int y, int argb) {
        drawShadowed(canvas, text, x, y, argb, 1);
    }

    public void drawShadowed(SceneCanvas canvas, String text, int x, int y, int argb, int scale) {
        if (text == null || text.isEmpty()) {
            return;
        }
        if (ownFont(text)) {
            font.draw(canvas, text, x + scale, y + scale, 0xC0000000, scale);
            font.draw(canvas, text, x, y, argb, scale);
        } else {
            canvas.text(text, x, y, argb);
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
        drawShadowed(canvas, text, centerX - width(canvas, text) / 2, y, argb);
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
        List<String> lines = new ArrayList<>();
        if (markup == null) {
            return lines;
        }
        for (String paragraph : markup.split("\n", -1)) {
            if (paragraph.isEmpty()) {
                lines.add("");
                continue;
            }
            wrapParagraph(canvas, paragraph, Math.max(8, maxWidth), lines);
        }
        return lines;
    }

    private void wrapParagraph(SceneCanvas canvas, String paragraph, int maxWidth, List<String> out) {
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
        boolean forceHost = !ownFont(plain);
        BreakIterator brk = BreakIterator.getLineInstance(locale);
        brk.setText(plain);
        int lineStart = 0;
        int lineEnd = 0;
        int segStart = brk.first();
        for (int segEnd = brk.next(); segEnd != BreakIterator.DONE; segStart = segEnd, segEnd = brk.next()) {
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
                out.add(rebuildMarkup(plain, tagAt, lineStart, trimRightSpaces(plain, lineStart, lineEnd)));
                // Start new line with current segment (trimmed on left).
                int nextStart = segStart;
                while (nextStart < segEnd && plain.charAt(nextStart) == ' ') {
                    nextStart++;
                }
                if (nextStart == segEnd) {
                    lineStart = segEnd;
                    lineEnd = segEnd;
                } else {
                    String single = rebuildMarkup(plain, tagAt, nextStart, trimRightSpaces(plain, nextStart, segEnd));
                    if (width(canvas, single, 1, forceHost) <= maxWidth) {
                        lineStart = nextStart;
                        lineEnd = segEnd;
                    } else {
                        lineStart = breakLongSegment(canvas, plain, tagAt, nextStart, segEnd, maxWidth, forceHost, out);
                        lineEnd = segEnd;
                    }
                }
            } else {
                // Single segment exceeds maxWidth on an empty line: break by grapheme clusters.
                lineStart = breakLongSegment(canvas, plain, tagAt, lineStart, segEnd, maxWidth, forceHost, out);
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
    private int breakLongSegment(SceneCanvas canvas, String plain, char[] tagAt, int from, int to, int maxWidth,
            boolean forceHost, List<String> out) {
        BreakIterator chars = BreakIterator.getCharacterInstance(locale);
        chars.setText(plain.substring(from, to));
        int curStart = from;
        int curEnd = from;
        for (int pos = chars.next(); pos != BreakIterator.DONE; pos = chars.next()) {
            int abs = from + pos;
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

    private void drawMarkup(SceneCanvas canvas, String markup, int x, int y, int base, boolean forceHost) {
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
            canvas.text(plain, x, y, singleTagColor(markup, base));
            return;
        }
        int cx = x;
        for (Run run : splitRuns(markup, base)) {
            canvas.text(run.text, cx, y, run.color);
            cx += measurePlainWidth(canvas, run.text);
        }
    }

    /** Draws wrapped markup lines left-aligned at {@code (x, y)} with uniform font selection. Returns the height used. */
    public int drawParagraph(SceneCanvas canvas, List<String> lines, int x, int y, int base) {
        boolean forceHost = anyNeedsHost(lines);
        int cy = y;
        for (String line : lines) {
            drawMarkup(canvas, line, x, cy, base, forceHost);
            cy += lineHeight(canvas, line, forceHost);
        }
        return cy - y;
    }

    /** Draws wrapped markup lines centred on {@code centerX} with uniform font selection. Returns the height used. */
    public int drawParagraphCentered(SceneCanvas canvas, List<String> lines, int centerX, int y, int base) {
        boolean forceHost = anyNeedsHost(lines);
        int cy = y;
        for (String line : lines) {
            drawMarkup(canvas, line, centerX - width(canvas, line, 1, forceHost) / 2, cy, base, forceHost);
            cy += lineHeight(canvas, line, forceHost);
        }
        return cy - y;
    }
}
