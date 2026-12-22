package openggf.bossrush;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.SceneMenuChrome;
import com.openggf.mods.ui.TextLayout;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.openggf.mods.ui.MenuTheme.ARROWS_LR;
import static com.openggf.mods.ui.MenuTheme.CAP_EDGE;
import static com.openggf.mods.ui.MenuTheme.CAP_FACE;
import static com.openggf.mods.ui.MenuTheme.FOOTER_Y;
import static com.openggf.mods.ui.MenuTheme.INK;
import static com.openggf.mods.ui.MenuTheme.MARGIN;
import static com.openggf.mods.ui.MenuTheme.TEXT;

/**
 * Script-aware text, wrapping and footer helpers for Boss Rush.
 * Keeps {@link CompactFont} / {@link NameFont} on simple ASCII/Latin strings (preserving exact
 * pixel layout) and falls back to {@link PixelCanvas#text} with {@link SceneCanvas#textHeight}
 * and {@link BreakIterator} line wrapping for scripts those bitmap faces cannot shape.
 */
final class BossRushText {
    private static final String COMPACT_GLYPHS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 .:-_/+=><!?%[]()*,'&;@$#";

    private BossRushText() { }

    static String msg(ModMessages messages, String id, String fallback) {
        return messages == null ? fallback : messages.text(id);
    }

    static String msg(ModMessages messages, String id, Map<String, Object> args, String fallback) {
        return messages == null ? fallback : messages.text(id, args);
    }

    static String languageTag(ModMessages messages) {
        return messages == null ? "en" : messages.languageTag();
    }

    static boolean compactSafe(String text) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'a' && c <= 'z') c = (char) (c - 32);
            if (COMPACT_GLYPHS.indexOf(c) < 0) return false;
        }
        return true;
    }

    static boolean nameFontSafe(String text) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); i++) {
            int cp = text.codePointAt(i);
            if (Character.isSupplementaryCodePoint(cp)) return false;
            char c = (char) cp;
            if (!NameFont.covers(c)) return false;
            if (needsShapingOrTallPitch(cp)) return false;
        }
        return true;
    }

    private static boolean needsShapingOrTallPitch(int cp) {
        // Arabic, Syriac, Thaana, Devanagari, Bengali, Gurmukhi, Gujarati, Oriya, Tamil,
        // Telugu, Kannada, Malayalam, Sinhala, Thai, Lao, Tibetan, Myanmar, Hebrew,
        // Arabic Presentation Forms, combining marks, and the invisible direction marks around
        // a name inside an Arabic or Urdu message, which the bitmap face draws as labelled boxes.
        int type = Character.getType(cp);
        if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK || type == Character.FORMAT) {
            return true;
        }
        return (cp >= 0x0590 && cp <= 0x06FF)
                || (cp >= 0x0750 && cp <= 0x077F)
                || (cp >= 0x08A0 && cp <= 0x08FF)
                || (cp >= 0x0900 && cp <= 0x0FFF)
                || (cp >= 0xFB50 && cp <= 0xFDFF)
                || (cp >= 0xFE70 && cp <= 0xFEFF);
    }

    static int nameWidth(PixelCanvas canvas, String text) {
        if (text == null || text.isEmpty()) return 0;
        if (nameFontSafe(text)) return NameFont.width(text);
        return canvas.textWidth(text);
    }

    static int nameHeight(PixelCanvas canvas, String text) {
        if (text == null || text.isEmpty() || nameFontSafe(text)) return NameFont.LINE_HEIGHT;
        return Math.max(NameFont.LINE_HEIGHT, sceneTextHeight(canvas, text));
    }

    static String fitName(PixelCanvas canvas, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) return "";
        if (nameFontSafe(text)) return NameFont.fit(text, maxWidth);
        return fitWithMetrics(text, maxWidth, canvas::textWidth);
    }

    private static SceneCanvas metricsCanvas() {
        return new SceneCanvas() {
            @Override public int width() { return 0; }
            @Override public int height() { return 0; }
            @Override public void clear(int rgb) { }
            @Override public void fill(int x, int y, int w, int h, int argb) { }
            @Override public void draw(SceneImage image, float x, float y) { }
            @Override public void draw(SceneImage image, float x, float y, SceneDraw style) { }
            @Override public void draw(SceneSprite sprite, float x, float y, SceneDraw style) { }
            @Override public void drawRegion(SceneImage image, int sx, int sy, int sw, int sh, float dx, float dy, float dw, float dh, SceneDraw style) { }
            @Override public void text(String text, int x, int y, int argb) { }
            @Override public int textWidth(String text) {
                return new PixelCanvas() {
                    @Override public int width() { return 0; }
                    @Override public int height() { return 0; }
                    @Override public void fill(int x, int y, int w, int h, int argb) { }
                }.textWidth(text);
            }
            @Override public void clip(int x, int y, int w, int h) { }
            @Override public void unclip() { }
        };
    }

    private static int sceneTextHeight(PixelCanvas canvas, String text) {
        if (canvas instanceof SceneCanvas scene) {
            return scene.textHeight(text);
        }
        return metricsCanvas().textHeight(text);
    }

    static void drawName(PixelCanvas canvas, String text, int x, int y, int argb) {
        if (text == null || text.isEmpty()) return;
        if (nameFontSafe(text)) {
            NameFont.draw(canvas, text, x, y, argb);
        } else {
            int h = sceneTextHeight(canvas, text);
            int dy = h > NameFont.LINE_HEIGHT ? Math.max(-2, (NameFont.LINE_HEIGHT - h) / 2) : 1;
            canvas.text(text, x, Math.max(0, y + dy), argb);
        }
    }

    static int compactWidth(PixelCanvas canvas, String text) {
        return compactWidthLine(canvas, text, !compactSafe(text));
    }

    static int compactWidthLine(PixelCanvas canvas, String text, boolean forceCanvas) {
        if (text == null || text.isEmpty()) return 0;
        if (!forceCanvas && compactSafe(text)) return CompactFont.width(text, 1);
        return canvas.textWidth(text);
    }

    static int compactHeight(String text) {
        if (text == null || text.isEmpty() || compactSafe(text)) return 7;
        return sceneTextHeight(null, text);
    }

    static void drawCompact(PixelCanvas canvas, String text, int x, int y, int argb) {
        drawCompactLine(canvas, text, x, y, argb, !compactSafe(text));
    }

    static void drawCompactLine(PixelCanvas canvas, String text, int x, int y, int argb, boolean forceCanvas) {
        if (text == null || text.isEmpty()) return;
        if (!forceCanvas && compactSafe(text)) {
            CompactFont.draw(canvas, text, x, y, 1, argb);
        } else {
            canvas.text(text, x, Math.max(0, y - 1), argb);
        }
    }

    static String fitCompact(PixelCanvas canvas, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) return "";
        if (compactSafe(text)) return CompactFont.fit(text, maxWidth, 1);
        return fitWithMetrics(text, maxWidth, canvas::textWidth);
    }

    static String fitCanvas(PixelCanvas canvas, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) return "";
        return fitWithMetrics(text, maxWidth, canvas::textWidth);
    }

    static int notice(PixelCanvas canvas, SceneMenuChrome.Tone tone, String text,
                      int x, int y, int width, String languageTag) {
        boolean useCanvas = !nameFontSafe(text);
        if (!useCanvas && isSpaceDelimitedLocale(languageTag)) {
            return SceneMenuChrome.notice(canvas, tone, text, x, y, width);
        }
        SceneMenuChrome.icon(canvas, tone, x, y + 3);
        int textX = x + 10;
        int textW = Math.max(16, width - 10);
        int colour = SceneMenuChrome.colour(tone);
        int pitch = useCanvas ? Math.max(NameFont.LINE_HEIGHT, sceneTextHeight(canvas, text)) : NameFont.LINE_HEIGHT;
        TextLayout.Metrics metrics = useCanvas ? canvas::textWidth : NameFont::width;
        for (String line : wrap(text, textW, languageTag, metrics)) {
            if (useCanvas) {
                int dy = pitch > NameFont.LINE_HEIGHT ? Math.max(-2, (NameFont.LINE_HEIGHT - pitch) / 2) : 1;
                canvas.text(line, textX, Math.max(0, y + dy), colour);
            } else {
                NameFont.draw(canvas, line, textX, y, colour);
            }
            y += pitch;
        }
        return y;
    }

    private static boolean isSpaceDelimitedLocale(String languageTag) {
        if (languageTag == null) return true;
        String low = languageTag.toLowerCase(Locale.ROOT);
        return !low.startsWith("ja") && !low.startsWith("zh") && !low.startsWith("th");
    }

    static int hintsWidth(PixelCanvas canvas, List<SceneMenuChrome.Hint> hints) {
        if (allCompactHints(hints)) {
            return SceneMenuChrome.hintsWidth(hints);
        }
        int width = 0;
        for (SceneMenuChrome.Hint hint : hints) {
            if (width > 0) width += 10;
            width += SceneMenuChrome.capWidth(hint.key()) + 4 + canvas.textWidth(hint.label());
        }
        return width;
    }

    static void footer(PixelCanvas canvas, List<SceneMenuChrome.Hint> hints) {
        if (allCompactHints(hints)) {
            SceneMenuChrome.footer(canvas, hints);
            return;
        }
        int width = canvas.width();
        canvas.fill(0, FOOTER_Y, width, canvas.height() - FOOTER_Y, INK);
        canvas.fill(0, FOOTER_Y, width, 1, 0xFF1C2960);
        int x = Math.max(MARGIN, width - MARGIN - hintsWidth(canvas, hints));
        int y = FOOTER_Y + 4;
        for (SceneMenuChrome.Hint hint : hints) {
            x += drawCap(canvas, x, y, hint.key());
            String label = hint.label();
            int h = sceneTextHeight(canvas, label);
            int ty = Math.max(FOOTER_Y + 1, FOOTER_Y + (canvas.height() - FOOTER_Y - h) / 2);
            canvas.text(label, x + 4, ty, TEXT);
            x += 4 + canvas.textWidth(label) + 10;
        }
    }

    private static boolean allCompactHints(List<SceneMenuChrome.Hint> hints) {
        for (SceneMenuChrome.Hint h : hints) {
            if (!compactSafe(h.label())) return false;
        }
        return true;
    }

    private static String hintLabel(String raw) {
        return compactSafe(raw) ? raw.toUpperCase(Locale.ROOT) : raw;
    }

    private static int drawCap(PixelCanvas canvas, int x, int y, String key) {
        int w = SceneMenuChrome.capWidth(key);
        canvas.fill(x, y, w, 11, CAP_FACE);
        SceneMenuChrome.outline(canvas, x, y, w, 11, CAP_EDGE);
        if (ARROWS_LR.equals(key)) {
            SceneMenuChrome.arrow(canvas, x + 4, y + 2, -1);
            SceneMenuChrome.arrow(canvas, x + 11, y + 2, 1);
        } else {
            CompactFont.draw(canvas, key, x + (w - CompactFont.width(key, 1)) / 2, y + 2, 1, TEXT);
        }
        return w;
    }

    static List<String> wrap(String text, int maxWidth, String languageTag, TextLayout.Metrics metrics) {
        if (text == null || text.isEmpty()) return List.of();
        if (maxWidth <= 0) return List.of(text);
        Locale locale = Locale.forLanguageTag(languageTag == null || languageTag.isBlank() ? "en" : languageTag);
        var lines = new ArrayList<String>();
        for (String paragraph : text.split("\n", -1)) {
            if (paragraph.isEmpty()) {
                lines.add("");
                continue;
            }
            if (metrics.width(paragraph) <= maxWidth) {
                lines.add(paragraph);
                continue;
            }
            BreakIterator breaks = BreakIterator.getLineInstance(locale);
            breaks.setText(paragraph);
            int lineStart = 0;
            int lastGoodEnd = -1;
            int boundary = breaks.next();
            while (boundary != BreakIterator.DONE) {
                String candidate = trimTrailingSpaces(paragraph.substring(lineStart, boundary));
                if (metrics.width(candidate) <= maxWidth) {
                    lastGoodEnd = boundary;
                    boundary = breaks.next();
                } else if (lastGoodEnd > lineStart) {
                    lines.add(trimTrailingSpaces(paragraph.substring(lineStart, lastGoodEnd)));
                    lineStart = skipLeadingSpaces(paragraph, lastGoodEnd);
                    lastGoodEnd = -1;
                    if (lineStart >= paragraph.length()) break;
                    if (boundary <= lineStart) boundary = breaks.following(lineStart);
                } else {
                    String piece = trimTrailingSpaces(paragraph.substring(lineStart, boundary));
                    lines.addAll(splitByGrapheme(piece, maxWidth, locale, metrics));
                    lineStart = skipLeadingSpaces(paragraph, boundary);
                    lastGoodEnd = -1;
                    if (lineStart >= paragraph.length()) break;
                    boundary = breaks.next();
                }
            }
            if (lineStart < paragraph.length()) {
                String tail = trimTrailingSpaces(paragraph.substring(lineStart));
                if (!tail.isEmpty()) lines.add(tail);
            }
        }
        return lines;
    }

    private static List<String> splitByGrapheme(String word, int maxWidth, Locale locale, TextLayout.Metrics metrics) {
        var out = new ArrayList<String>();
        BreakIterator chars = BreakIterator.getCharacterInstance(locale);
        chars.setText(word);
        int start = 0;
        int lastGood = 0;
        for (int end = chars.next(); end != BreakIterator.DONE; end = chars.next()) {
            if (metrics.width(word.substring(start, end)) <= maxWidth) {
                lastGood = end;
            } else {
                if (lastGood == start) lastGood = end;
                out.add(word.substring(start, lastGood));
                start = lastGood;
                if (metrics.width(word.substring(start, end)) <= maxWidth) {
                    lastGood = end;
                } else {
                    out.add(word.substring(start, end));
                    start = end;
                    lastGood = end;
                }
            }
        }
        if (start < word.length()) out.add(word.substring(start));
        return out;
    }

    private static String fitWithMetrics(String text, int maxWidth, TextLayout.Metrics metrics) {
        if (metrics.width(text) <= maxWidth) return text;
        String ellipsis = "...";
        int ellW = metrics.width(ellipsis);
        if (ellW > maxWidth) return "";
        BreakIterator chars = BreakIterator.getCharacterInstance(Locale.ROOT);
        chars.setText(text);
        int best = 0;
        for (int end = chars.next(); end != BreakIterator.DONE; end = chars.next()) {
            if (metrics.width(text.substring(0, end)) + ellW <= maxWidth) {
                best = end;
            } else {
                break;
            }
        }
        return text.substring(0, best).stripTrailing() + ellipsis;
    }

    private static String trimTrailingSpaces(String s) {
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == ' ') end--;
        return s.substring(0, end);
    }

    private static int skipLeadingSpaces(String s, int index) {
        int i = index;
        while (i < s.length() && s.charAt(i) == ' ') i++;
        return i;
    }
}
