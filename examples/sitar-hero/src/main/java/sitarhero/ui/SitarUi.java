package sitarhero.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.TextLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Creator-side pixel UI. On a canvas from {@link NativeType#wrap} ASCII text uses the running
 * game's own ROM lettering; elsewhere ASCII uses the mod's 5x7 font. Any translated string
 * outside those glyph sets falls back to {@link SceneCanvas#text} with {@code textHeight} pitch.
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
            if (c == ' ') continue;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) continue;
            if (COMPACT_PUNCTUATION.indexOf(c) >= 0) continue;
            return false;
        }
        return true;
    }

    public static int width(SceneCanvas c, String text) {
        if (text == null || text.isEmpty()) return 0;
        if (nativeType(c)) return c.textWidth(text);
        return compactCovers(text) ? CompactFont.width(text, 1) : c.textWidth(text);
    }

    public static int lineHeight(SceneCanvas c, String text) {
        if (text == null || text.isEmpty()) return 8;
        if (nativeType(c)) return c.textHeight(text);
        return compactCovers(text) ? 8 : c.textHeight(text);
    }

    /** Whether a line {@code height} high is in one of the tallest scripts, whose text box has empty rows around the letters. */
    private static boolean tall(int height) { return height > 18; }
    /** Whether {@code text} is in one of the tallest scripts: Arabic, Urdu, Hindi, Bengali or Thai. */
    public static boolean tall(SceneCanvas c, String text) { return tall(lineHeight(c, text)); }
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
        int height = lineHeight(c, text);
        return y + (h - rows(height)) / 2 - rise(height);
    }

    /** {@code text} cut with an ellipsis (three dots) to fit {@code pixels}. */
    public static String fit(SceneCanvas c, String text, int pixels) {
        if (text == null || text.isEmpty()) return "";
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
        if (nativeType(c) || !compactCovers(text)) { c.text(text, x, y, color); return; }
        pixels(c, text, x + 1, y + 1, 1, INK); pixels(c, text, x, y, 1, color);
    }
    /**
     * Text laid straight over the venue, with no panel behind it: on a native canvas the
     * menu font gets a one-pixel black rim, so white and yellow words stay legible over
     * clouds, water and grass. The mod's own font and host-shaped Unicode text already carry an ink shadow/outline.
     */
    public static void overlay(SceneCanvas c, String text, int x, int y, int color) {
        if (text == null || text.isEmpty()) return;
        if (nativeType(c) && NativeType.asciiMenu(text)) {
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
        if (nativeType(c)) { text(c, fit(c, text, area), x, y, color); return; }
        if (compactCovers(text)) {
            int count = Math.max(0, area / 10);
            String fitted = text.length() > count
                    ? (count <= 3 ? ".".repeat(count) : text.substring(0, count - 3) + "...") : text;
            c.text(fitted.toUpperCase(Locale.ROOT), x, y, color);
            return;
        }
        c.text(TextLayout.ellipsis(text, Math.max(0, area), c::textWidth), x, y, color);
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
        return forceHost ? c.textWidth(uniformPayload(c, text, true)) : width(c, text);
    }

    public static int heightUniform(SceneCanvas c, String text, boolean forceHost) {
        if (text == null || text.isEmpty()) return 8;
        return forceHost ? c.textHeight(uniformPayload(c, text, true)) : lineHeight(c, text);
    }

    public static String fitUniform(SceneCanvas c, String text, int pixels, boolean forceHost) {
        if (!forceHost) return fit(c, text, pixels);
        if (text == null || text.isEmpty()) return "";
        return TextLayout.ellipsis(text, Math.max(0, pixels), v -> widthUniform(c, v, true));
    }

    public static void drawUniform(SceneCanvas c, String text, int x, int y, int color, boolean forceHost) {
        if (text == null || text.isEmpty()) return;
        if (forceHost) c.text(uniformPayload(c, text, true), x, y, color);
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
                int x = c.width() - 12;
                for (int i = 4; i >= 1; i--) {
                    String s = fit(c, steps[i - 1], 60);
                    int sh = lineHeight(c, s);
                    x -= width(c, s);
                    text(c, s, x, Math.max(3, (29 - sh) / 2), i == step ? GOLD : DIM);
                    x -= 10;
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
            if (widest <= 54 || own > area) Arrays.fill(boxes, Math.min(54, area / 4));
            int x = c.width() - 8 - 3 * 4 - Arrays.stream(boxes).sum();
            for (int i = 1; i <= 4; i++) {
                int boxW = boxes[i - 1];
                String s = fit(c, steps[i - 1], boxW - 4);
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

    public static void cardBand(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(x, y, w, h - 3, CARD_BLUE);
        c.fill(x, y + h - 3, w, 3, CARD_YELLOW);
        c.fill(x, y, 6, h - 3, CARD_RED);
    }

    /** Height in pixels of the footer band that {@link #footer} draws. */
    public static int footerHeight(SceneCanvas c, String first, String second, String languageTag) {
        boolean footHost = !coversBlock(c, first) || (!second.isEmpty() && !coversBlock(c, second));
        int h1 = heightUniform(c, first, footHost);
        int h2 = second.isEmpty() ? 0 : heightUniform(c, second, footHost);
        boolean tall = h1 > 10 || h2 > 10;
        boolean nativeLook = nativeType(c);
        int room = c.width() - 24;
        if (second.isEmpty()) {
            if (nativeLook && widthUniform(c, first, footHost) > room) {
                List<String> lines = SitarMessages.wrapLines(first, room, s -> widthUniform(c, s, footHost), languageTag);
                if (lines.size() >= 2) {
                    int lh = Math.max(10, rows(heightUniform(c, lines.get(0), footHost)) + 1);
                    return Math.max(24, lh * 2 + 4);
                }
            }
            return tall ? rows(h1) + 5 : 14;
        }
        int keys = footerRows(c, second, room, footHost, languageTag).size();
        int extra = 10 * (statusRows(c, first, keys, room, footHost, languageTag).size() + keys - 2);
        return (tall ? rows(h1) + rows(h2) + 5 : nativeLook ? 24 : 26) + extra;
    }

    /**
     * One footer line as the rows it needs: two when it is wider than {@code room}, split between key
     * hints where it has several. The tallest scripts keep one row and are cut instead.
     */
    private static List<String> footerRows(SceneCanvas c, String text, int room, boolean host, String languageTag) {
        if (text.isEmpty()) return List.of();
        if (widthUniform(c, text, host) <= room || heightUniform(c, text, host) > 14) return List.of(fitUniform(c, text, room, host));
        List<String> rows = new ArrayList<>();
        for (String hint : hints(text)) {
            String joined = rows.isEmpty() ? hint : rows.getLast() + "   " + hint;
            if (!rows.isEmpty() && widthUniform(c, joined, host) <= room) rows.set(rows.size() - 1, joined);
            else rows.add(hint);
        }
        if (rows.size() == 1) {
            if (widthUniform(c, rows.getFirst(), host) <= room) return rows;
            rows = SitarMessages.wrapLines(text, room, s -> widthUniform(c, s, host), languageTag);
        }
        String last = String.join(" ", rows.subList(1, rows.size()));
        return rows.size() < 2 ? List.of(fitUniform(c, text, room, host))
                : List.of(fitUniform(c, rows.getFirst(), room, host), fitUniform(c, last, room, host));
    }

    /** The separate hints of a keys line: "ENTER / A: SELECT / ESC / B: BACK" holds two. */
    static List<String> hints(String line) {
        List<String> out = new ArrayList<>();
        Matcher gap = Pattern.compile(" / | {3,}").matcher(line);
        int start = 0, colon = line.indexOf(':');
        while (colon >= 0 && gap.find(colon)) {
            out.add(line.substring(start, gap.start()));
            start = gap.end();
            colon = line.indexOf(':', start);
        }
        out.add(line.substring(start));
        return out;
    }

    /** The status rows above {@code keys} key rows: three rows in all at most. */
    private static List<String> statusRows(SceneCanvas c, String text, int keys, int room, boolean host, String languageTag) {
        return keys > 1 ? List.of(fitUniform(c, text, room, host)) : footerRows(c, text, room, host, languageTag);
    }

    /** The bottom band: a status line, then a second line ({@code second} empty for a one-line band). */
    public static void footer(SceneCanvas c, String first, String second) {
        footer(c, first, second, "en");
    }

    public static void footer(SceneCanvas c, String first, String second, String languageTag) {
        boolean footHost = !coversBlock(c, first) || (!second.isEmpty() && !coversBlock(c, second));
        int h1 = heightUniform(c, first, footHost);
        int h2 = second.isEmpty() ? 0 : heightUniform(c, second, footHost);
        boolean tall = h1 > 10 || h2 > 10;
        boolean nativeLook = nativeType(c);
        int room = c.width() - 24;
        if (second.isEmpty()) {
            if (nativeLook && widthUniform(c, first, footHost) > room) {
                List<String> lines = SitarMessages.wrapLines(first, room, s -> widthUniform(c, s, footHost), languageTag);
                if (lines.size() >= 2) {
                    int height = heightUniform(c, lines.get(0), footHost);
                    int lh = Math.max(10, rows(height) + 1);
                    int bandH = Math.max(24, lh * 2 + 4);
                    int top = 224 - bandH, y = top + 3 - rise(height);
                    c.fill(0, top, c.width(), bandH, 0xE0000024); c.fill(0, top, c.width(), 1, CARD_BLUE);
                    drawUniform(c, lines.get(0), 12, y, DIM, footHost);
                    drawUniform(c, fitUniform(c, lines.get(1), room, footHost), 12, y + lh, DIM, footHost);
                    return;
                }
            }
            int bandH = tall ? rows(h1) + 5 : 14;
            int top = 224 - bandH;
            c.fill(0, top, c.width(), bandH, nativeLook ? 0xE0000024 : 0xF5030B22);
            c.fill(0, top, c.width(), 1, nativeLook ? CARD_BLUE : 0xFF365E95);
            drawUniform(c, fitUniform(c, first, room, footHost), 12, top + (tall ? 2 - rise(h1) : 3), nativeLook ? DIM : CYAN, footHost);
            return;
        }
        List<String> keys = footerRows(c, second, room, footHost, languageTag);
        List<String> status = statusRows(c, first, keys.size(), room, footHost, languageTag);
        int extra = 10 * (status.size() + keys.size() - 2);
        int top = 224 - extra - (tall ? rows(h1) + rows(h2) + 5 : nativeLook ? 24 : 26);
        c.fill(0, top, c.width(), 224 - top, nativeLook ? 0xE0000024 : 0xF5030B22);
        c.fill(0, top, c.width(), 1, nativeLook ? CARD_BLUE : 0xFF365E95);
        int y = top + (tall ? 2 - rise(h1) : nativeLook ? 3 : 4);
        for (String row : status) { drawUniform(c, row, 12, y, nativeLook ? DIM : CYAN, footHost); y += 10; }
        y += tall ? rise(h1) + rows(h1) - 9 - rise(h2) : nativeLook ? 0 : 1;
        for (String row : keys) { drawUniform(c, row, 12, y, CREAM, footHost); y += 10; }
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
        if (nativeType(c)) c.text(NativeType.styled('T', scale, text), x, y, color);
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

    public static void callout(SceneCanvas c, String number, String words, int centreX, int y, double open, boolean warning) {
        boolean digits = !number.isEmpty();
        int numberWidth = digits ? (nativeType(c) ? c.textWidth(NativeType.styled('D', 1, number)) + 8 : CompactFont.width(number, 2) + 6) : 0;
        int wordsH = nativeType(c) ? c.textHeight(NativeType.styled('T', 1, words)) : lineHeight(c, words);
        int bandH = Math.max(22, wordsH + 6);
        int w = Math.min(c.width() - 16, numberWidth + headingWidth(c, words, 1) + 28);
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
        String fittedWords = fit(c, words, Math.max(20, w - 24 - numberWidth));
        heading(c, fittedWords, tx, y + Math.max(2, (bandH - wordsH) / 2), 1, CREAM);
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
