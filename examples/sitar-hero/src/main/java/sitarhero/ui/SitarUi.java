package sitarhero.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.TextLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.ToIntFunction;

/**
 * Creator-side pixel UI. On a canvas from {@link NativeType#wrap} ASCII text uses the running
 * game's own ROM lettering; elsewhere ASCII uses the mod's 5x7 font. Any translated string
 * outside those glyph sets falls back to {@link SceneCanvas#text} with {@code textHeight} pitch.
 * A line too wide for its place takes {@link NameFont}'s narrow letters before it is cut.
 */
public final class SitarUi {
    public static final int GOLD = 0xFFFFD45B, CREAM = 0xFFFFF3CB, CYAN = 0xFF69DFFF;
    public static final int DIM = 0xFFA6BEDF, INK = 0xFF08132D, RED = 0xFFFF5969;
    /** Sonic 2's title-card colours (Pal_SonicTails line 0: 2, 3 and 12; the card's yellow $0EE). */
    public static final int CARD_BLUE = 0xFF2424B6, CARD_LIGHT = 0xFF2449DB, CARD_RED = 0xFFFF0000,
            CARD_YELLOW = 0xFFFFFF00;
    /** Menu-font cell: eight pixels square. */
    public static final int CELL = 8;
    private static final String COMPACT_PUNCTUATION = ".:-_/+=><!?%[]()*,'&;@$#";
    private SitarUi() { }

    /** Whether {@code c} draws the game's own lettering. */
    public static boolean nativeType(SceneCanvas c) { return NativeType.isNative(c); }

    public static boolean compactCovers(String text) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ' || c == '\n') continue;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) continue;
            if (COMPACT_PUNCTUATION.indexOf(c) >= 0) continue;
            return false;
        }
        return true;
    }

    public static int width(SceneCanvas c, String text) {
        if (text == null || text.isEmpty()) return 0;
        if (NativeType.narrow(text)) return NameFont.width(NativeType.words(text));
        if (nativeType(c)) return c.textWidth(text);
        return compactCovers(text) ? CompactFont.width(text, 1) : c.textWidth(text);
    }

    public static int lineHeight(SceneCanvas c, String text) {
        if (text == null || text.isEmpty()) return 8;
        if (NativeType.narrow(text)) return lineHeight(c, NativeType.words(text));
        if (nativeType(c)) return c.textHeight(text);
        return compactCovers(text) ? 8 : c.textHeight(text);
    }

    /** Whether a line {@code height} high is in one of the tallest scripts, whose text box has empty rows around the letters. */
    private static boolean tall(int height) { return height > 18; }
    /** Whether {@code text} is in one of the tallest scripts: Arabic, Urdu, Hindi, Bengali or Thai. */
    public static boolean tall(SceneCanvas c, String text) { return tall(lineHeight(c, text)); }
    /** Whether {@code text} needs a roomier row than Latin letters: the {@link #tall} scripts and Chinese, Japanese and Korean. */
    public static boolean high(SceneCanvas c, String text) { return lineHeight(c, text) > 14; }
    /** Rows the letters of a line {@code height} high take. */
    private static int rows(int height) { return tall(height) ? 16 : height; }
    /** Empty rows above those letters. */
    private static int rise(int height) { return tall(height) ? 3 : 0; }
    /** The row under the letters of {@code text} drawn at {@code y}. */
    public static int bottom(SceneCanvas c, String text, int y) {
        int height = lineHeight(c, text);
        return y + rise(height) + rows(height);
    }
    /** Where to draw {@code text} so that its letters sit in the middle of the {@code h} rows from {@code y}. */
    public static int middle(SceneCanvas c, String text, int y, int h) {
        // Block letters stand in one cell, whatever line height the canvas gives them.
        int height = !NativeType.narrow(text) && coversBlock(c, text) ? CELL : lineHeight(c, text);
        return y + (h - rows(height)) / 2 - rise(height);
    }

    /** {@link #middle} for a line of a block drawn in one face. */
    public static int middleUniform(SceneCanvas c, String text, int y, int h, boolean forceHost) {
        int height = heightUniform(c, text, forceHost);
        return y + (h - rows(height)) / 2 - rise(height);
    }

    /**
     * {@code text} in narrow letters for {@code pixels}, or null where those would not help: the
     * joined scripts have none, and the mod's own 5x7 letters are as narrow.
     */
    private static String narrowed(SceneCanvas c, String text, int pixels, boolean forceHost) {
        String words = narrowWords(c, text, forceHost);
        return words == null ? null : NativeType.narrowed(NameFont.fit(words, Math.max(0, pixels)));
    }

    private static String narrowWords(SceneCanvas c, String text, boolean forceHost) {
        if (!forceHost && !nativeType(c) && compactCovers(text) || tall(heightUniform(c, text, forceHost))) return null;
        String words = text.replace("\u2060", "").replace('\u00A0', ' ').replace('\u202F', ' ');
        return !words.isEmpty() && words.codePoints().allMatch(NameFont::covers) ? words : null;
    }

    /** Pixels {@code text} needs to stay whole: {@link #fitUniform} cuts it in any less. */
    public static int leastWidth(SceneCanvas c, String text, boolean forceHost) {
        if (text == null || text.isEmpty()) return 0;
        int usual = widthUniform(c, !forceHost && nativeType(c) ? NativeType.menuText(text) : text, forceHost);
        String words = narrowWords(c, text, forceHost);
        return words == null ? usual : Math.min(usual, NameFont.width(words));
    }

    /** Whether {@code text} fits {@code pixels} in the usual letters. */
    public static boolean fits(SceneCanvas c, String text, int pixels) {
        return width(c, nativeType(c) ? NativeType.menuText(text) : text) <= pixels;
    }

    /** {@code text} to fit {@code pixels}: in narrow letters when the usual ones are too wide, then cut with an ellipsis. */
    public static String fit(SceneCanvas c, String text, int pixels) {
        if (text == null || text.isEmpty()) return "";
        if (NativeType.narrow(text)) return NativeType.narrowed(NameFont.fit(NativeType.words(text), Math.max(0, pixels)));
        String usual = nativeType(c) && NativeType.asciiMenu(text) ? NativeType.menuText(text) : text;
        if (width(c, usual) <= pixels) return usual;
        String narrow = narrowed(c, text, pixels, false);
        if (narrow != null) return narrow;
        if (!nativeType(c)) {
            if (compactCovers(text)) return CompactFont.fit(text, pixels, 1);
            return TextLayout.ellipsis(text, Math.max(0, pixels), c::textWidth);
        }
        if (!NativeType.asciiMenu(text)) {
            return TextLayout.ellipsis(text, Math.max(0, pixels), c::textWidth);
        }
        String t = NativeType.menuText(text);
        if (c.textWidth(t) <= pixels) return t;
        while (!t.isEmpty() && c.textWidth(t + "...") > pixels) {
            int space = t.lastIndexOf(' ');
            t = (space > 0 ? t.substring(0, space) : t.substring(0, t.length() - 1)).stripTrailing();
        }
        return t + "...";
    }

    public static void text(SceneCanvas c, String text, int x, int y, int color) {
        if (text == null || text.isEmpty()) return;
        if (NativeType.narrow(text) && !nativeType(c)) {
            String words = NativeType.words(text);
            NativeType.drawNarrow(c, words, x, y - (compactCovers(words) ? 3 : 1), color, color & 0xFF000000 | INK & 0xFFFFFF);
            return;
        }
        if (nativeType(c) || !compactCovers(text)) { c.text(text, x, y, color); return; }
        pixels(c, text, x + 1, y + 1, 1, INK); pixels(c, text, x, y, 1, color);
    }
    /**
     * Text laid straight over the venue, with no panel behind it: on a native canvas the
     * menu font and narrow letters get a one-pixel black rim, so white and yellow words stay legible
     * over clouds, water and grass. The mod's own font and host-shaped Unicode text already carry an ink shadow/outline.
     */
    public static void overlay(SceneCanvas c, String text, int x, int y, int color) {
        if (text == null || text.isEmpty()) return;
        if (nativeType(c) && (NativeType.narrow(text) || NativeType.asciiMenu(text))) {
            int rim = color & 0xFF000000;
            c.text(text, x - 1, y, rim); c.text(text, x + 1, y, rim);
            c.text(text, x, y - 1, rim); c.text(text, x, y + 1, rim);
        }
        text(c, text, x, y, color);
    }
    public static void center(SceneCanvas c, String text, int x, int y, int area, int color) {
        text(c, text, x + (area - width(c, text)) / 2, y, color);
    }

    public static void label(SceneCanvas c, String text, int x, int y, int area, int color) {
        if (text == null || text.isEmpty()) return;
        if (nativeType(c) || NativeType.narrow(text)) { text(c, fit(c, text, area), x, y, color); return; }
        if (compactCovers(text)) {
            // The wide letters' capitals start two rows down; the 5x7 font takes over when they do not fit.
            if (text.length() * 10 > area && width(c, text) <= area) { text(c, text, x, y + 2, color); return; }
            if (width(c, text) > area) { text(c, fit(c, text, area), x, y + 2, color); return; }
            c.text(text.toUpperCase(Locale.ROOT), x, y, color);
            return;
        }
        text(c, fit(c, text, area), x, y, color);
    }

    /** Pixels {@link #label} needs to draw {@code text} uncut. */
    public static int labelWidth(SceneCanvas c, String text) {
        return !nativeType(c) && compactCovers(text) ? text.length() * 10 : width(c, text);
    }

    public static boolean coversBlock(SceneCanvas c, String text) {
        return nativeType(c) ? NativeType.asciiMenu(text) : compactCovers(text);
    }

    public static String uniformPayload(SceneCanvas c, String text, boolean forceHost) {
        if (!forceHost) return text;
        return nativeType(c) ? NativeType.styled('H', 1, text) : NativeType.hostText(text);
    }

    public static int widthUniform(SceneCanvas c, String text, boolean forceHost) {
        if (text == null || text.isEmpty()) return 0;
        if (NativeType.narrow(text)) return width(c, text);
        return forceHost ? c.textWidth(uniformPayload(c, text, true)) : width(c, text);
    }

    public static int heightUniform(SceneCanvas c, String text, boolean forceHost) {
        if (text == null || text.isEmpty()) return 8;
        if (NativeType.narrow(text)) return heightUniform(c, NativeType.words(text), forceHost);
        return forceHost ? c.textHeight(uniformPayload(c, text, true)) : lineHeight(c, text);
    }

    public static String fitUniform(SceneCanvas c, String text, int pixels, boolean forceHost) {
        if (!forceHost || text != null && NativeType.narrow(text)) return fit(c, text, pixels);
        if (text == null || text.isEmpty()) return "";
        if (widthUniform(c, text, true) <= pixels) return text;
        String narrow = narrowed(c, text, pixels, true);
        if (narrow != null) return narrow;
        return TextLayout.ellipsis(text, Math.max(0, pixels), v -> widthUniform(c, v, true));
    }

    /** Rows that belong together, each to fit {@code pixels}: all in narrow letters when one of them needs those. */
    public static List<String> fitRows(SceneCanvas c, List<String> rows, int pixels, boolean forceHost) {
        boolean whole = rows.stream().allMatch(row -> widthUniform(c, row, forceHost) <= pixels);
        return rows.stream().map(row -> {
            String narrow = whole ? null : narrowed(c, row, pixels, forceHost);
            return narrow != null ? narrow : fitUniform(c, row, pixels, forceHost);
        }).toList();
    }

    public static void drawUniform(SceneCanvas c, String text, int x, int y, int color, boolean forceHost) {
        if (text == null || text.isEmpty()) return;
        // Among host letters, whose capitals start two rows down, narrow ones keep the same baseline.
        if (NativeType.narrow(text)) text(c, text, x, forceHost && coversBlock(c, NativeType.words(text)) ? y + 2 : y, color);
        else if (forceHost) c.text(uniformPayload(c, text, true), x, y, color);
        else text(c, text, x, y, color);
    }

    /** Rows from one line of a paragraph to the next, for lines {@code height} high. */
    private static int linePitch(int height) { return tall(height) ? 18 : Math.max(10, height + 1); }

    public static int wrappedHeight(SceneCanvas c, String text, int area, String languageTag) {
        if (text == null || text.isEmpty()) return 0;
        boolean forceHost = !coversBlock(c, text);
        String source = (!forceHost && nativeType(c)) ? NativeType.menuText(text) : text;
        List<String> lines = SitarMessages.wrapLines(source, area, v -> widthUniform(c, v, forceHost), languageTag);
        int h = 0;
        for (String line : lines) h += linePitch(heightUniform(c, line, forceHost));
        return h;
    }

    public static int wrapped(SceneCanvas c, String text, int x, int y, int area, int color) {
        return wrapped(c, text, x, y, area, color, "en");
    }

    public static int wrapped(SceneCanvas c, String text, int x, int y, int area, int color, String languageTag) {
        if (text == null || text.isEmpty()) return y;
        boolean forceHost = !coversBlock(c, text);
        if (forceHost) {
            // Draw the entire multi-line block uniformly in one host font face.
            List<String> lines = SitarMessages.wrapLines(text, area, v -> widthUniform(c, v, true), languageTag);
            for (String line : lines) {
                int height = heightUniform(c, line, true);
                drawUniform(c, line, x, y - rise(height), color, true);
                y += linePitch(height);
            }
            return y;
        }
        String t = nativeType(c) ? NativeType.menuText(text) : text;
        List<String> lines = SitarMessages.wrapLines(t, area, value -> width(c, value), languageTag);
        for (String line : lines) {
            text(c, line, x, y, color);
            y += linePitch(lineHeight(c, line));
        }
        return y;
    }

    /** {@link #wrapped} for a place {@code room} rows high: in narrow letters when the usual ones need more. */
    public static void wrappedIn(SceneCanvas c, String text, int x, int y, int area, int room, int color, String languageTag) {
        String words = wrappedHeight(c, text, area, languageTag) <= room ? null : narrowWords(c, text, !coversBlock(c, text));
        if (words == null) { wrapped(c, text, x, y, area, color, languageTag); return; }
        for (String line : SitarMessages.wrapLines(words, area, NameFont::width, languageTag)) {
            text(c, NativeType.narrowed(line), x, y, color);
            y += NameFont.LINE_HEIGHT;
        }
    }

    public static void frame(SceneCanvas c, int x, int y, int w, int h, int color) {
        c.fill(x, y, w, 1, color); c.fill(x, y + h - 1, w, 1, color);
        c.fill(x, y, 1, h, color); c.fill(x + w - 1, y, 1, h, color);
    }

    public static void panel(SceneCanvas c, int x, int y, int w, int h) {
        if (nativeType(c)) {
            c.fill(x, y, w, h, 0xD8000024);
            frame(c, x, y, w, h, CARD_BLUE);
            c.fill(x + 1, y + 1, w - 2, 1, CARD_LIGHT);
            return;
        }
        c.fill(x + 2, y + 2, w, h, 0x80000618);
        c.fill(x, y, w, h, 0xE611244D); frame(c, x, y, w, h, 0xFF365E95);
        c.fill(x + 1, y + 1, w - 2, 1, 0xFF476AA2);
    }

    public static void choice(SceneCanvas c, String label, int x, int y, int w, int h, boolean selected) {
        if (selected) highlight(c, x, y, w, h);
        choiceLabel(c, label, x, y, w, h, selected);
    }

    /** The selection bar on its own, so a list can glide it between rows. */
    public static void highlight(SceneCanvas c, int x, int y, int w, int h) {
        if (nativeType(c)) {
            c.fill(x, y, w, h, 0xC02424B6);
            c.fill(x, y, 3, h, CARD_RED);
            c.fill(x, y + h - 1, w, 1, CARD_YELLOW);
            return;
        }
        c.fill(x, y, w, h, 0xFF173B6C); frame(c, x, y, w, h, CYAN);
        c.fill(x + 1, y + 1, 3, h - 2, GOLD);
    }

    /**
     * The {@code rows} of one menu in one face: when one has letters the wide menu font lacks, the
     * host's face draws them all.
     */
    public static List<String> oneFace(SceneCanvas c, List<String> rows) {
        if (nativeType(c) || rows.stream().allMatch(SitarUi::compactCovers)) return rows;
        return rows.stream().map(NativeType::hostText).toList();
    }

    /** A row's marker and label without its bar. */
    public static void choiceLabel(SceneCanvas c, String label, int x, int y, int w, int h, boolean selected) {
        int lh = lineHeight(c, label);
        if (nativeType(c)) {
            int offset = lh <= CELL ? (h - CELL) / 2 : Math.max(0, (h - rows(lh)) / 2) - rise(lh);
            label(c, label, x + 12, y + offset, w - 18, selected ? GOLD : CREAM);
            return;
        }
        if (selected) text(c, ">", x + 9, y + (h - 7) / 2, GOLD);
        int textH = compactCovers(label) ? 10 : lh;
        label(c, label, x + 21, y + Math.max(0, (h - textH) / 2), w - 28, selected ? GOLD : CREAM);
    }

    public static void page(SceneCanvas c, int step, String section, ModMessages m) {
        c.fill(0, 0, c.width(), c.height(), 0x78000D28);
        header(c, step, section, m);
    }

    /** The top bar alone: logo, then the four selection steps or a section name. */
    public static void header(SceneCanvas c, int step, String section, ModMessages m) {
        String[] steps = {
                m.text("header.step.actor"), m.text("header.step.role"),
                m.text("header.step.level"), m.text("header.step.song")
        };
        if (nativeType(c)) {
            cardBand(c, 0, 0, c.width(), 32);
            logo(c, 12, 8, 1);
            if (step > 0) {
                int right = c.width() - 12, room = right - 18 - logoWidth(c, 1);
                List<String> shown = oneLine(c, List.of(steps), room - 18);
                if (shown == null) { currentStep(c, steps[step - 1], step, right, room); return; }
                int gap = Math.min(10, (room - shown.stream().mapToInt(name -> width(c, name)).sum()) / 3), x = right;
                for (int i = 4; i >= 1; i--) {
                    String s = shown.get(i - 1);
                    int sh = lineHeight(c, s);
                    x -= width(c, s);
                    text(c, s, x, Math.max(3, (29 - sh) / 2), i == step ? GOLD : DIM);
                    x -= gap;
                }
            } else {
                String sec = fit(c, section, c.width() - 150);
                int sh = lineHeight(c, sec);
                text(c, sec, c.width() - 12 - width(c, sec), Math.max(3, (29 - sh) / 2), CREAM);
            }
            return;
        }
        c.fill(0, 0, c.width(), 35, 0xF00B2457);
        c.fill(0, 34, c.width(), 1, GOLD);
        logo(c, 12, 9);
        if (step > 0) {
            // Equal boxes; when a word needs more, every box takes its own word's width instead.
            int area = c.width() - 8 - 3 * 4 - (12 + CompactFont.width("SITAR HERO", 2) + 6);
            int[] boxes = new int[4];
            int own = 0, widest = 0;
            for (int i = 0; i < 4; i++) {
                boxes[i] = Math.max(41, width(c, steps[i]) + 6);
                own += boxes[i]; widest = Math.max(widest, boxes[i]);
            }
            List<String> shown = own > area && widest > area / 4 + 2 ? oneLine(c, List.of(steps), area - 16) : null;
            int rim = shown == null ? 0 : Math.min(6, (area - shown.stream().mapToInt(name -> width(c, name)).sum()) / 4);
            if (shown != null) for (int i = 0; i < 4; i++) boxes[i] = width(c, shown.get(i)) + rim;
            else if (widest <= 54 || own > area) Arrays.fill(boxes, Math.min(54, area / 4));
            int x = c.width() - 8 - 3 * 4 - Arrays.stream(boxes).sum();
            for (int i = 1; i <= 4; i++) {
                int boxW = boxes[i - 1];
                String s = shown != null ? shown.get(i - 1) : fit(c, steps[i - 1], boxW - 4);
                int sh = lineHeight(c, s);
                int boxH = Math.max(16, Math.min(24, sh + 4));
                int boxY = (34 - boxH) / 2;
                c.fill(x, boxY, boxW, boxH, i == step ? 0xFF173B6C : 0xFF0A1939);
                frame(c, x, boxY, boxW, boxH, i == step ? CYAN : 0xFF365E95);
                center(c, s, x, boxY + Math.max(1, (boxH - sh) / 2), boxW, i == step ? GOLD : DIM);
                x += boxW + 4;
            }
        } else {
            String sec = fit(c, section, c.width() - 150);
            int sh = lineHeight(c, sec);
            text(c, sec, c.width() - 12 - width(c, sec), Math.max(4, (34 - sh) / 2), CYAN);
        }
    }

    /** A title at the right end of the top bar, on two lines where one would cut it. */
    public static void barTitle(SceneCanvas c, String text, int color, String languageTag) {
        int room = c.width() - 32 - logoWidth(c, 2), bar = nativeType(c) ? 29 : 34;
        boolean host = !coversBlock(c, text);
        List<String> rows = List.of(text);
        if (leastWidth(c, text, host) > room) {
            String words = narrowWords(c, text, host);
            List<String> two = twoLines(!host && nativeType(c) ? NativeType.menuText(text) : text, room,
                    row -> widthUniform(c, row, host), languageTag);
            if (two == null && words != null) two = twoLines(words, room, NameFont::width, languageTag);
            if (two != null) rows = two;
        }
        rows = fitRows(c, rows, room, host);
        int height = rows.stream().mapToInt(row -> heightUniform(c, row, host)).max().orElse(8), pitch = Math.min(14, height + 2);
        int y = rows.size() == 1 ? Math.max(4, (32 - height) / 2) : (bar - pitch - height) / 2;
        for (String row : rows) {
            drawUniform(c, row, c.width() - 12 - widthUniform(c, row, host), y, color, host);
            y += pitch;
        }
    }

    /** {@code text} on two lines of about the same length, or null where {@code room} is too narrow for that. */
    private static List<String> twoLines(String text, int room, ToIntFunction<String> width, String languageTag) {
        for (int area = Math.min(room, width.applyAsInt(text) / 2); ; area = Math.min(room, area + 6)) {
            List<String> rows = SitarMessages.wrapLines(text, area, width, languageTag);
            if (rows.size() < 3 && fit(rows, area, width)) return rows;
            if (area == room) return null;
        }
    }

    /** {@code names} in one face for {@code pixels} in all, or null when even narrow letters are too wide. */
    private static List<String> oneLine(SceneCanvas c, List<String> names, int pixels) {
        boolean host = !names.stream().allMatch(name -> coversBlock(c, name));
        if (names.stream().mapToInt(name -> widthUniform(c, name, host)).sum() <= pixels) return names;
        List<String> narrow = new ArrayList<>();
        for (String name : names) {
            String words = narrowWords(c, name, host);
            if (words == null) return null;
            narrow.add(NativeType.narrowed(words));
        }
        return narrow.stream().mapToInt(name -> width(c, name)).sum() <= pixels ? narrow : null;
    }

    /** The step's name before four pips, where the names of all four would run into the logo. */
    private static void currentStep(SceneCanvas c, String name, int step, int right, int room) {
        int x = right - 4 * 10 + 3;
        for (int i = 1; i <= 4; i++) c.fill(x + (i - 1) * 10, 11, 7, 7, i == step ? GOLD : i < step ? CREAM : CARD_LIGHT);
        String shown = fit(c, name, room - 46);
        text(c, shown, x - 9 - width(c, shown), Math.max(3, (29 - lineHeight(c, shown)) / 2), GOLD);
    }

    public static void cardBand(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(x, y, w, h - 3, CARD_BLUE);
        c.fill(x, y + h - 3, w, 3, CARD_YELLOW);
        c.fill(x, y, 6, h - 3, CARD_RED);
    }

    /** A line of the footer and where it is drawn; {@code keys} for the key hints' rows. */
    private record FootRow(String text, int y, boolean keys) { }
    /** The footer band's first row and its lines, all in the host's letters when {@code host}. */
    private record Foot(int top, boolean host, List<FootRow> rows) { }

    /** Height in pixels of the footer band that {@link #footer} draws. */
    public static int footerHeight(SceneCanvas c, String first, String second, String languageTag) {
        return 224 - foot(c, first, second, languageTag).top();
    }

    /** {@link #footer} for a page that fills the screen: two rows of narrow letters rather than three of the usual ones. */
    public static void lowFooter(SceneCanvas c, String first, String second, String languageTag) {
        Foot foot = foot(c, first, second, languageTag);
        if (foot.rows().size() > 2) {
            Foot narrow = narrowFoot(narrowWords(c, first, foot.host()), narrowWords(c, second, foot.host()),
                    c.width() - 24, foot.host(), languageTag);
            if (narrow != null && narrow.rows().size() == 2) foot = narrow;
        }
        draw(c, foot);
    }

    /**
     * The footer's layout: a status and the key hints, on three rows at most. What does not fit in the
     * usual letters goes in narrow ones; scripts without those leave out key hints.
     */
    private static Foot foot(SceneCanvas c, String first, String second, String languageTag) {
        boolean host = !coversBlock(c, first) || (!second.isEmpty() && !coversBlock(c, second));
        int h1 = heightUniform(c, first, host);
        int h2 = second.isEmpty() ? 0 : heightUniform(c, second, host);
        boolean tall = h1 > 10 || h2 > 10, single = Math.max(h1, h2) > 14;
        boolean nativeLook = nativeType(c);
        int room = c.width() - 24;
        ToIntFunction<String> width = row -> widthUniform(c, row, host);
        List<String> keys = single && !second.isEmpty() ? List.of(second) : footerRows(second, room, width, languageTag);
        List<String> status = keys.size() > 1 || single && !keys.isEmpty() ? List.of(first)
                : footerRows(first, room, width, languageTag);
        if (!fit(status, room, width) || !fit(keys, room, width)) {
            Foot narrow = narrowFoot(narrowWords(c, first, host), second.isEmpty() ? "" : narrowWords(c, second, host),
                    room, host, languageTag);
            if (narrow != null) return narrow;
            if (!keys.isEmpty()) keys = List.of(keptHints(second, room, width));
            status = single && !keys.isEmpty() ? List.of(keptHints(first, room, width)) : footerRows(first, room, width, languageTag);
        }
        List<FootRow> rows = new ArrayList<>();
        if (keys.isEmpty() && status.size() > 1) {
            int lh = Math.max(10, rows(h1) + 1), top = 224 - Math.max(24, lh * 2 + 4), y = top + 3 - rise(h1);
            for (String row : status) { rows.add(new FootRow(fitUniform(c, row, room, host), y, false)); y += lh; }
            return new Foot(top, host, rows);
        }
        int extra = 10 * Math.max(0, status.size() + keys.size() - 2);
        int top = 224 - extra - (keys.isEmpty() ? tall ? rows(h1) + 5 : 14
                : tall ? rows(h1) + rows(h2) + 5 : nativeLook ? 24 : 26);
        int y = top + (tall ? 2 - rise(h1) : nativeLook || keys.isEmpty() ? 3 : 4);
        for (String row : status) { rows.add(new FootRow(fitUniform(c, row, room, host), y, false)); y += 10; }
        y += tall ? rise(h1) + rows(h1) - 9 - rise(h2) : nativeLook ? 0 : 1;
        for (String row : keys) { rows.add(new FootRow(fitUniform(c, row, room, host), y, true)); y += 10; }
        return new Foot(top, host, rows);
    }

    /** The footer in narrow letters, or null where three rows are too few or a line has none of them. */
    private static Foot narrowFoot(String first, String second, int room, boolean host, String languageTag) {
        if (first == null || second == null) return null;
        List<String> keys = footerRows(second, room, NameFont::width, languageTag);
        List<String> status = footerRows(first, room, NameFont::width, languageTag);
        if (status.size() + keys.size() > 3 && !keys.isEmpty()) keys = List.of(keptHints(second, room, NameFont::width));
        if (status.size() + keys.size() > 3 || !fit(status, room, NameFont::width) || !fit(keys, room, NameFont::width)) return null;
        int pitch = NameFont.LINE_HEIGHT - 2, y = 213 - pitch * (status.size() + keys.size() - 1), top = y - 4;
        List<FootRow> rows = new ArrayList<>();
        for (String row : status) { rows.add(new FootRow(NativeType.narrowed(row), narrowTop(row, y, host), false)); y += pitch; }
        for (String row : keys) { rows.add(new FootRow(NativeType.narrowed(row), narrowTop(row, y, host), true)); y += pitch; }
        return new Foot(top, host, rows);
    }

    /** Where {@link #drawUniform} takes narrow {@code words} whose capitals are to start at {@code capitals}. */
    private static int narrowTop(String words, int capitals, boolean host) { return host ? capitals - 2 : capitals; }

    private static boolean fit(List<String> rows, int room, ToIntFunction<String> width) {
        return rows.stream().allMatch(row -> width.applyAsInt(row) <= room);
    }

    /**
     * One footer line as the rows it needs: two when it is wider than {@code room}, split between key
     * hints where it has several.
     */
    private static List<String> footerRows(String text, int room, ToIntFunction<String> width, String languageTag) {
        if (text.isEmpty()) return List.of();
        if (width.applyAsInt(text) <= room) return List.of(text);
        List<String> rows = new ArrayList<>();
        for (String hint : hints(text)) {
            String joined = rows.isEmpty() ? hint : rows.getLast() + "   " + hint;
            if (!rows.isEmpty() && width.applyAsInt(joined) <= room) rows.set(rows.size() - 1, joined);
            else rows.add(hint);
        }
        if (rows.size() == 1 && width.applyAsInt(rows.getFirst()) > room)
            // "ENTER: SAVE" stays together.
            rows = SitarMessages.wrapLines(text.replace(": ", ":\u00A0"), room, row -> width.applyAsInt(row.replace(":\u00A0", ": ")), languageTag)
                    .stream().map(row -> row.replace(":\u00A0", ": ")).toList();
        return rows.size() < 3 ? rows : List.of(rows.getFirst(), String.join(" ", rows.subList(1, rows.size())));
    }

    /** The separate hints of a keys line: "ENTER / A: SELECT / ESC / B: BACK" holds two. */
    static List<String> hints(String line) {
        List<String> out = new ArrayList<>();
        int start = 0, colon = line.indexOf(':');
        while (colon >= 0) {
            int gap = gapAt(line, colon);
            if (gap < 0) break;
            out.add(line.substring(start, gap));
            start = gapEnd(line, gap);
            colon = line.indexOf(':', start);
        }
        out.add(line.substring(start));
        return out;
    }

    /**
     * The first gap between hints at or after {@code from}: " / ", or a run of three or more spaces.
     * Plain scanning, no regular expressions, so a separately installed mod needs nothing the host's
     * native image may have left out.
     */
    private static int gapAt(String line, int from) {
        for (int p = from; p < line.length(); p++) if (gapEnd(line, p) > p) return p;
        return -1;
    }

    /** Where the gap starting at {@code at} ends, or {@code at} itself when no gap starts there. */
    private static int gapEnd(String line, int at) {
        if (line.startsWith(" / ", at)) return at + 3;
        int end = at;
        while (end < line.length() && line.charAt(end) == ' ') end++;
        return end - at >= 3 ? end : at;
    }

    /** A keys line without the hints {@code room} is too narrow for: in a menu, Enter's and Escape's stay longest. */
    static String keptHints(String line, int room, ToIntFunction<String> width) {
        List<String> all = hints(line);
        boolean menu = all.stream().anyMatch(hint -> hint.startsWith("ENTER"));
        String kept = line;
        while (all.size() > 1 && width.applyAsInt(kept) > room) {
            int out = all.size() - 1;
            for (int i = out; menu && i >= 0; i--)
                if (!all.get(i).startsWith("ENTER") && !all.get(i).startsWith("ESC")) { out = i; break; }
            all.remove(out);
            kept = String.join("   ", all);
        }
        return kept;
    }

    /** The bottom band: a status line, then a second line ({@code second} empty for a one-line band). */
    public static void footer(SceneCanvas c, String first, String second) {
        footer(c, first, second, "en");
    }

    public static void footer(SceneCanvas c, String first, String second, String languageTag) {
        draw(c, foot(c, first, second, languageTag));
    }

    private static void draw(SceneCanvas c, Foot foot) {
        boolean nativeLook = nativeType(c);
        c.fill(0, foot.top(), c.width(), 224 - foot.top(), nativeLook ? 0xE0000024 : 0xF5030B22);
        c.fill(0, foot.top(), c.width(), 1, nativeLook ? CARD_BLUE : 0xFF365E95);
        for (FootRow row : foot.rows())
            drawUniform(c, row.text(), 12, row.y(), row.keys() ? CREAM : nativeLook ? DIM : CYAN, foot.host());
    }

    public static void logo(SceneCanvas c, int x, int y) { logo(c, x, y, 2); }
    public static void logo(SceneCanvas c, int x, int y, int scale) {
        String text = "SITAR HERO";
        if (nativeType(c)) {
            int s = Math.max(1, scale - 1);
            c.text(NativeType.styled('T', s, "SITAR"), x, y, CREAM);
            c.text(NativeType.styled('T', s, "HERO"), x + c.textWidth(NativeType.styled('T', s, "SITAR ")), y, GOLD);
            return;
        }
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) pixels(c, text, x + dx, y + dy, scale, INK);
        pixels(c, text, x + 1, y + scale, scale, 0xFF941B2F);
        pixels(c, text, x, y, scale, 0xFFFF7840);
        c.clip(x, y, CompactFont.width(text, scale), 3 * scale + scale / 2); pixels(c, text, x, y, scale, GOLD); c.unclip();
    }

    public static int logoWidth(SceneCanvas c, int scale) {
        return nativeType(c) ? c.textWidth(NativeType.styled('T', Math.max(1, scale - 1), "SITAR HERO"))
                : CompactFont.width("SITAR HERO", scale);
    }

    public static void heading(SceneCanvas c, String text, int x, int y, int scale, int color) {
        if (NativeType.narrow(text)) text(c, text, x, y, color);
        else if (nativeType(c)) c.text(NativeType.styled('T', scale, text), x, y, color);
        else if (compactCovers(text)) big(c, text, x + CompactFont.width(text, scale + 1) / 2, y, scale + 1, color);
        else c.text(text, x, y, color);
    }

    public static int headingWidth(SceneCanvas c, String text, int scale) {
        if (nativeType(c)) return c.textWidth(NativeType.styled('T', scale, text));
        return compactCovers(text) ? CompactFont.width(text, scale + 1) : c.textWidth(text);
    }

    public static void digits(SceneCanvas c, String number, int right, int y, int scale, int color) {
        if (nativeType(c)) {
            String styled = NativeType.styled('D', scale, number);
            c.text(styled, right - c.textWidth(styled), y, color);
        } else text(c, number, right - width(c, number), y + 4, color);
    }
    /** Pixels wide {@link #digits} draws {@code number} at {@code scale}. */
    public static int digitsWidth(SceneCanvas c, String number, int scale) {
        return nativeType(c) ? c.textWidth(NativeType.styled('D', scale, number)) : CompactFont.width(number, 1);
    }
    /** A HUD label word from the letters of SCORE, TIME and RINGS, in the HUD's yellow. */
    public static void hudLabel(SceneCanvas c, String word, int x, int y, int color) {
        if (nativeType(c)) c.text(NativeType.styled('L', 1, word), x, y, color);
        else text(c, word, x, y + 4, color);
    }

    public static int hudLabelWidth(SceneCanvas c, String word) {
        return nativeType(c) ? c.textWidth(NativeType.styled('L', 1, word)) : width(c, word);
    }

    public static int hudLabelHeight(SceneCanvas c, String word) {
        return nativeType(c) ? c.textHeight(NativeType.styled('L', 1, word)) : lineHeight(c, word);
    }

    public static void big(SceneCanvas c, String text, int centreX, int y, int scale, int color) {
        if (nativeType(c)) {
            boolean number = text.chars().allMatch(Character::isDigit);
            String styled = NativeType.styled(number ? 'D' : 'T', Math.max(1, (scale + 1) / 2), text);
            c.text(styled, centreX - c.textWidth(styled) / 2, y, color);
            return;
        }
        if (!compactCovers(text)) {
            c.text(text, centreX - c.textWidth(text) / 2, y, color);
            return;
        }
        int x = centreX - CompactFont.width(text, scale) / 2;
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) pixels(c, text, x + dx, y + dy, scale, INK);
        pixels(c, text, x, y, scale, color);
    }

    /** Pixels a {@link #callout}'s number takes, with the gap after it. */
    private static int calloutNumber(SceneCanvas c, String number) {
        return number.isEmpty() ? 0 : nativeType(c) ? c.textWidth(NativeType.styled('D', 1, number)) + 8 : CompactFont.width(number, 2) + 6;
    }

    /** Whether a {@link #callout}'s words fit the screen in heading letters; longer ones take the menu's. */
    private static boolean calloutHeading(SceneCanvas c, String number, String words, int most) {
        return calloutNumber(c, number) + headingWidth(c, words, 1) + 24 <= most;
    }

    /** Pixels wide the band of an open {@link #callout} is. */
    public static int calloutWidth(SceneCanvas c, String number, String words) {
        return calloutWidth(c, number, words, c.width() - 16);
    }

    /** Pixels wide the band is when it may take at most {@code most}; words too wide for title-card letters take the menu's. */
    private static int calloutWidth(SceneCanvas c, String number, String words, int most) {
        int rest = calloutNumber(c, number) + 28;
        return calloutHeading(c, number, words, most) ? Math.min(most, rest + headingWidth(c, words, 1)) : rest + width(c, fit(c, words, most - rest));
    }

    public static void callout(SceneCanvas c, String number, String words, int centreX, int y, double open, boolean warning) {
        callout(c, number, words, centreX, y, open, warning, c.width() - 16);
    }

    /**
     * A callout kept inside the columns {@code left} to {@code right} (exclusive), as one player's
     * half of a split screen: the band fits that width, then slides off {@code centreX} only as far as
     * it must to stay inside.
     */
    public static void callout(SceneCanvas c, String number, String words, int centreX, int y, double open, boolean warning,
                               int left, int right) {
        int most = right - left - 4;
        int w = calloutWidth(c, number, words, most);
        int centre = Math.max(left + 2 + w / 2, Math.min(right - 2 - (w - w / 2), centreX));
        callout(c, number, words, centre, y, open, warning, most);
    }

    private static void callout(SceneCanvas c, String number, String words, int centreX, int y, double open, boolean warning,
                                int most) {
        boolean digits = !number.isEmpty(), heading = calloutHeading(c, number, words, most);
        int numberWidth = calloutNumber(c, number);
        int wordsH = nativeType(c) && heading ? c.textHeight(NativeType.styled('T', 1, words)) : lineHeight(c, words);
        int bandH = Math.max(22, wordsH + 6);
        int w = calloutWidth(c, number, words, most);
        int bw = (int) Math.round(w * Math.max(0, Math.min(1, open))), x = centreX - bw / 2;
        if (bw <= 0) return;
        c.fill(x, y, bw, bandH, warning ? CARD_RED : CARD_BLUE);
        c.fill(x, y, Math.min(bw, 6), bandH, warning ? CARD_YELLOW : CARD_RED);
        c.fill(x, y + bandH, bw, 2, CARD_YELLOW);
        if (open < 1) return;
        int tx = centreX - w / 2 + 16;
        if (digits) {
            if (nativeType(c)) c.text(NativeType.styled('D', 1, number), tx, y + (bandH - 16) / 2, CREAM);
            else big(c, number, tx + CompactFont.width(number, 2) / 2, y + (bandH - 14) / 2, 2, GOLD);
            tx += numberWidth;
        }
        String fittedWords = fit(c, words, Math.max(20, w - 28 - numberWidth));
        int ty = y + Math.max(2, (bandH - wordsH) / 2);
        if (heading) heading(c, fittedWords, tx, ty, 1, CREAM);
        else text(c, fittedWords, tx, ty, CREAM);
    }

    /**
     * A grade letter on a small title-card band (blue with the yellow foot), 18 pixels tall
     * from {@code y}: the card letters keep S apart from 5, which the menu font does not.
     */
    public static void gradeBadge(SceneCanvas c, String grade, int x, int y) {
        if (!nativeType(c)) { text(c, grade, x, y + 5, GOLD); return; }
        int w = headingWidth(c, grade, 1) + 8;
        c.fill(x, y, w, 16, CARD_BLUE);
        c.fill(x, y + 16, w, 2, CARD_YELLOW);
        heading(c, grade, x + 4, y, 1, CREAM);
    }

    /** A 9x9 pixel star: filled when earned, an outline when not. */
    public static void star(SceneCanvas c, int x, int y, boolean earned) {
        int fill = earned ? (nativeType(c) ? CARD_YELLOW : GOLD) : 0xFF233A63, edge = earned ? 0xFFFFF3CB : DIM;
        c.fill(x + 4, y, 1, 2, edge); c.fill(x + 3, y + 2, 3, 1, fill);
        c.fill(x, y + 3, 9, 2, fill); c.fill(x + 1, y + 5, 7, 1, fill);
        c.fill(x + 2, y + 6, 5, 1, fill); c.fill(x + 1, y + 7, 2, 2, fill); c.fill(x + 6, y + 7, 2, 2, fill);
        c.fill(x, y + 3, 9, 1, edge);
    }

    private static void pixels(SceneCanvas c, String text, int x, int y, int scale, int color) {
        CompactFont.draw(c, text, x, y, scale, color);
    }
}
