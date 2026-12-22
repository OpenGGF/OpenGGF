package com.openggf.mods.ui;

import com.openggf.graphics.text.HostTextContext;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.host.SceneText;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.TextLayout;

import static com.openggf.mods.ui.MenuTheme.*;
import java.lang.Character.UnicodeScript;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Native-grid menu chrome for creator scenes: a navy page, a header band with the bold title over a gold rule,
 * light {@link NameFont} sentences wrapped by measured width, a gold-edged focus band, status icons
 * and a footer of key caps in {@link CompactFont} capitals. Text those two faces cannot draw is
 * lettered by the next one that can: {@link NameFont} capitals for accents, Cyrillic, Chinese,
 * Japanese and Korean, and {@link PixelCanvas#text} for scripts that need shaping. Every width
 * comes from the face that draws the text. Layout and palette roles are shared with the host
 * menu theme.
 */
@com.openggf.game.ModApi
public final class SceneMenuChrome {
    private SceneMenuChrome() { }

    /** A face for one-line labels, placed by the top of its seven-pixel capitals. */
    private enum Face {
        COMPACT(CompactFont::covers) {
            @Override int width(String text) { return CompactFont.width(text, 1); }
            @Override void draw(PixelCanvas canvas, String text, int x, int y, int argb) {
                CompactFont.draw(canvas, text, x, y, 1, argb);
            }
        },
        NAME(NameFont::suits) {
            @Override int width(String text) { return NameFont.width(text); }
            @Override void draw(PixelCanvas canvas, String text, int x, int y, int argb) {
                NameFont.draw(canvas, text, x, y + 7 - NameFont.BASELINE, argb);
            }
        },
        HOST(text -> true) {
            @Override String letters(String text) { return text; }
            @Override int width(String text) { return SceneText.width(text); }
            @Override void draw(PixelCanvas canvas, String text, int x, int y, int argb) {
                canvas.text(text, x, y + (7 - SceneText.height(text)) / 2, argb);
            }
        };

        private final Predicate<String> has;

        Face(Predicate<String> has) { this.has = has; }

        abstract int width(String text);
        abstract void draw(PixelCanvas canvas, String text, int x, int y, int argb);

        /** What to draw for {@code text}: capitals, except where the host letters it. */
        String letters(String text) { return text.toUpperCase(Locale.ROOT); }

        /** The first face that has every one of {@code labels}, so that they match each other. */
        static Face of(List<String> labels) {
            for (Face face : values()) {
                if (labels.stream().allMatch(label -> face.has.test(face.letters(label)))) return face;
            }
            return HOST;
        }

        static Face ofHints(List<Hint> hints) { return of(hints.stream().map(Hint::label).toList()); }
    }

    /** What a notice reports, which picks its icon and colour. */
    @com.openggf.game.ModApi
    public enum Tone { INFO, GOOD, WARNING, ERROR }

    /** One footer hint: a key cap and what it does here. */
    @com.openggf.game.ModApi
    public record Hint(String key, String label) { }

    public static Hint hint(String key, String label) { return new Hint(key, label); }

    /** The page background, body plate and header band with {@code title}. */
    public static void page(SceneCanvas canvas, String title) {
        int width = canvas.width();
        canvas.clear(BACKGROUND);
        for (int y = 0; y < canvas.height(); y += 32) {
            for (int x = ((y / 32) % 2) * 32; x < width; x += 64) {
                canvas.fill(x, y, Math.min(32, width - x), Math.min(32, canvas.height() - y), CHECKER);
            }
        }
        canvas.fill(0, HEADER_H, width, FOOTER_Y - HEADER_H, BODY);
        canvas.fill(0, 0, width, HEADER_H, HEAD);
        canvas.fill(0, HEADER_H - 2, width, 1, GOLD);
        canvas.fill(0, HEADER_H - 1, width, 1, 0xFF664405);
        String heading = TextLayout.ellipsis(title, width - 2 * MARGIN, canvas::textWidth);
        // Scripts with tall marks start higher, so they stay above the rule.
        canvas.text(heading, MARGIN + 1, Math.min(10, HEADER_H - 2 - canvas.textHeight(heading)), GOLD);
    }

    /** The focus band: a blue fill with a one-pixel gold edge whose corners stay open. */
    public static void focus(PixelCanvas canvas, int x, int y, int w, int h) {
        canvas.fill(x, y, w, h, FOCUS_FILL);
        canvas.fill(x + 1, y - 1, w - 2, 1, GOLD);
        canvas.fill(x + 1, y + h, w - 2, 1, GOLD);
        canvas.fill(x - 1, y + 1, 1, h - 2, GOLD);
        canvas.fill(x + w, y + 1, 1, h - 2, GOLD);
    }

    /**
     * Wrapped {@link NameFont} lines from {@code y}, every word whole; returns the next line's y.
     * A text that face cannot draw is set in the canvas text at the pitch its script needs.
     */
    public static int paragraph(PixelCanvas canvas, String text, int x, int y, int width, int argb) {
        if (NameFont.suits(text.replace('\n', ' '))) {
            for (String line : wrap(text, width)) {
                NameFont.draw(canvas, line, x, y, argb);
                y += NameFont.LINE_HEIGHT;
            }
            return y;
        }
        List<String> lines = SceneText.wrap(text, width);
        int pitch = lines.stream().mapToInt(SceneText::height).reduce(NameFont.LINE_HEIGHT, Math::max);
        for (String line : lines) {
            canvas.text(line, x, y, argb);
            y += pitch;
        }
        return y;
    }

    /** {@link NameFont} lines, broken at spaces or, in Chinese and Japanese, between characters. */
    private static List<String> wrap(String text, int width) {
        boolean spaced = text.codePoints().mapToObj(UnicodeScript::of).noneMatch(script ->
                script == UnicodeScript.HAN || script == UnicodeScript.HIRAGANA || script == UnicodeScript.KATAKANA);
        if (spaced) return TextLayout.wrap(text, width, NameFont::width);
        BreakIterator breaks = BreakIterator.getLineInstance(HostTextContext.current().locale());
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            breaks.setText(paragraph);
            int start = 0;
            int fitted = 0;
            for (int end = breaks.next(); end != BreakIterator.DONE; end = breaks.next()) {
                if (fitted > start && NameFont.width(paragraph.substring(start, end).stripTrailing()) > width) {
                    lines.add(paragraph.substring(start, fitted).stripTrailing());
                    start = fitted;
                }
                fitted = end;
            }
            lines.add(paragraph.substring(start).stripTrailing());
        }
        return lines;
    }

    public static int colour(Tone tone) {
        return switch (tone) {
            case INFO -> CYAN;
            case GOOD -> GREEN;
            case WARNING -> AMBER;
            case ERROR -> RED;
        };
    }

    /** An icon and a wrapped sentence in the tone's colour; returns the next line's y. */
    public static int notice(PixelCanvas canvas, Tone tone, String text, int x, int y, int width) {
        icon(canvas, tone, x, y + 3);
        return paragraph(canvas, text, x + 10, y, width - 10, colour(tone));
    }

    /** A 7x7 status icon: i (info), a check (good), ! (warning) or a cross (error). */
    public static void icon(PixelCanvas canvas, Tone tone, int x, int y) {
        int c = colour(tone);
        switch (tone) {
            case INFO -> {
                outline(canvas, x, y, 7, 7, c);
                canvas.fill(x + 3, y + 2, 1, 1, c);
                canvas.fill(x + 3, y + 4, 1, 2, c);
            }
            case GOOD -> {
                canvas.fill(x, y + 3, 1, 2, c);
                canvas.fill(x + 1, y + 4, 1, 2, c);
                canvas.fill(x + 2, y + 5, 1, 2, c);
                for (int i = 0; i < 4; i++) canvas.fill(x + 3 + i, y + 4 - i, 1, 2, c);
            }
            case WARNING -> {
                for (int i = 0; i < 4; i++) canvas.fill(x + 3 - i, y + i * 2, 1 + 2 * i, 2, c);
                canvas.fill(x + 3, y + 2, 1, 3, INK);
                canvas.fill(x + 3, y + 6, 1, 1, INK);
            }
            case ERROR -> {
                for (int i = 0; i < 7; i++) {
                    canvas.fill(x + i, y + i, 1, 1, c);
                    canvas.fill(x + 6 - i, y + i, 1, 1, c);
                }
            }
        }
    }

    /** A solid 4x7 triangle pointing left ({@code direction < 0}) or right. */
    public static void arrow(PixelCanvas canvas, int x, int y, int direction) {
        for (int i = 0; i < 4; i++) {
            canvas.fill(direction < 0 ? x + 3 - i : x + i, y + i, 1, 7 - 2 * i, GOLD);
        }
    }

    /**
     * Which of {@code count} choices shows, centred on {@code centreX}: a dot per choice with a dark
     * ring, the chosen one a wider gold pill.
     */
    public static void dots(PixelCanvas canvas, int centreX, int y, int count, int chosen) {
        int width = 0;
        for (int i = 0; i < count; i++) width += (i == chosen ? 8 : 3) + (i > 0 ? 4 : 0);
        int x = centreX - width / 2;
        for (int i = 0; i < count; i++) {
            int w = i == chosen ? 8 : 3;
            canvas.fill(x - 1, y - 1, w + 2, 5, INK);
            canvas.fill(x, y, w, 3, i == chosen ? GOLD : DIM);
            x += w + 4;
        }
    }

    /** The footer band with key caps at the right, as the engine's menus place them. */
    public static void footer(PixelCanvas canvas, List<Hint> hints) {
        int width = canvas.width();
        canvas.fill(0, FOOTER_Y, width, canvas.height() - FOOTER_Y, INK);
        canvas.fill(0, FOOTER_Y, width, 1, 0xFF1C2960);
        Face face = Face.ofHints(hints);
        int x = width - MARGIN - hintsWidth(hints);
        int y = FOOTER_Y + 4;
        for (Hint hint : hints) {
            x += cap(canvas, x, y, hint.key());
            String label = face.letters(hint.label());
            face.draw(canvas, label, x + 4, y + 2, TEXT);
            x += 4 + face.width(label) + 10;
        }
    }

    public static int hintsWidth(List<Hint> hints) {
        Face face = Face.ofHints(hints);
        int width = 0;
        for (Hint hint : hints) {
            if (width > 0) width += 10;
            width += capWidth(hint.key()) + 4 + face.width(face.letters(hint.label()));
        }
        return width;
    }

    public static int capWidth(String key) {
        if (ARROWS_LR.equals(key)) return 19;
        Face face = Face.of(List.of(key));
        return Math.max(11, face.width(face.letters(key)) + 6);
    }

    /** A key cap, 11 pixels tall, with its top-left at (x, y); returns its width. */
    public static int cap(PixelCanvas canvas, int x, int y, String key) {
        int w = capWidth(key);
        canvas.fill(x, y + 1, w, 10, CAP_SHADOW);
        canvas.fill(x, y, w, 10, CAP_FACE);
        outline(canvas, x, y, w, 10, CAP_EDGE);
        if (ARROWS_LR.equals(key)) {
            triangle(canvas, x + 3, y + 2, true);
            triangle(canvas, x + w - 7, y + 2, false);
        } else {
            Face face = Face.of(List.of(key));
            String letters = face.letters(key);
            face.draw(canvas, letters, x + (w - face.width(letters)) / 2, y + 2, 0xFFFFFFFF);
        }
        return w;
    }

    private static void triangle(PixelCanvas canvas, int x, int y, boolean left) {
        for (int i = 0; i < 4; i++) {
            int span = 7 - 2 * i;
            canvas.fill(left ? x + 3 - i : x + i, y + i, 1, span, 0xFFFFFFFF);
        }
    }

    public static void outline(PixelCanvas canvas, int x, int y, int w, int h, int argb) {
        canvas.fill(x, y, w, 1, argb);
        canvas.fill(x, y + h - 1, w, 1, argb);
        canvas.fill(x, y + 1, 1, h - 2, argb);
        canvas.fill(x + w - 1, y + 1, 1, h - 2, argb);
    }
}
