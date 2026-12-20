package sitarhero.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.TextLayout;
import java.util.Locale;

/**
 * Creator-side pixel UI. On a canvas from {@link NativeType#wrap} every word is the running
 * game's own ROM lettering: the menu font for text, title-card letters for the wordmark and
 * headings, HUD digits for big numbers, and the game's title-card colours (blue band, yellow
 * strip, red tab) for bars. Elsewhere it keeps the mod's 5x7 font and navy framing.
 */
public final class SitarUi {
    public static final int GOLD = 0xFFFFD45B, CREAM = 0xFFFFF3CB, CYAN = 0xFF69DFFF;
    public static final int DIM = 0xFFA6BEDF, INK = 0xFF08132D, RED = 0xFFFF5969;
    /** Sonic 2's title-card colours (Pal_SonicTails line 0: 2, 3 and 12; the card's yellow $0EE). */
    public static final int CARD_BLUE = 0xFF2424B6, CARD_LIGHT = 0xFF2449DB, CARD_RED = 0xFFFF0000,
            CARD_YELLOW = 0xFFFFFF00;
    /** Menu-font cell: eight pixels square. */
    public static final int CELL = 8;
    private SitarUi() { }

    /** Whether {@code c} draws the game's own lettering. */
    public static boolean nativeType(SceneCanvas c) { return NativeType.isNative(c); }

    public static int width(SceneCanvas c, String text) {
        return nativeType(c) ? c.textWidth(text) : CompactFont.width(text, 1);
    }
    /** {@code text} cut with an ellipsis (three dots) to fit {@code pixels}. */
    public static String fit(SceneCanvas c, String text, int pixels) {
        if (!nativeType(c)) return CompactFont.fit(text, pixels, 1);
        String t = NativeType.menuText(text);
        if (c.textWidth(t) <= pixels) return t;
        // Cut at a word where one fits, as the game's own menus never split a word.
        while (!t.isEmpty() && c.textWidth(t + "...") > pixels) {
            int space = t.lastIndexOf(' ');
            t = (space > 0 ? t.substring(0, space) : t.substring(0, t.length() - 1)).stripTrailing();
        }
        return t + "...";
    }
    public static void text(SceneCanvas c, String text, int x, int y, int color) {
        if (nativeType(c)) { c.text(text, x, y, color); return; }
        pixels(c, text, x + 1, y + 1, 1, INK); pixels(c, text, x, y, 1, color);
    }
    /**
     * Text laid straight over the venue, with no panel behind it: on a native canvas the
     * menu font gets a one-pixel black rim, so white and yellow words stay legible over
     * clouds, water and grass. The mod's own font already carries an ink shadow.
     */
    public static void overlay(SceneCanvas c, String text, int x, int y, int color) {
        if (nativeType(c)) {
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
        if (nativeType(c)) { text(c, fit(c, text, area), x, y, color); return; }
        int count = Math.max(0, area / 10);
        if (text.length() > count) text = count <= 3 ? ".".repeat(count) : text.substring(0, count - 3) + "...";
        c.text(text.toUpperCase(Locale.ROOT), x, y, color);
    }
    public static void wrapped(SceneCanvas c, String text, int x, int y, int area, int color) {
        String t = nativeType(c) ? NativeType.menuText(text) : text;
        for (String line : TextLayout.wrap(t, area, value -> width(c, value))) {
            text(c, line, x, y, color); y += 10;
        }
    }
    public static void frame(SceneCanvas c, int x, int y, int w, int h, int color) {
        c.fill(x, y, w, 1, color); c.fill(x, y + h - 1, w, 1, color);
        c.fill(x, y, 1, h, color); c.fill(x + w - 1, y, 1, h, color);
    }
    public static void panel(SceneCanvas c, int x, int y, int w, int h) {
        if (nativeType(c)) {
            // Sonic 2's menu boxes: flat dark blue under a title-card blue rim.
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
            // The level select marks its row by colour; a card-blue bar with the red tab carries it over art.
            c.fill(x, y, w, h, 0xC02424B6);
            c.fill(x, y, 3, h, CARD_RED);
            c.fill(x, y + h - 1, w, 1, CARD_YELLOW);
            return;
        }
        c.fill(x, y, w, h, 0xFF173B6C); frame(c, x, y, w, h, CYAN);
        c.fill(x + 1, y + 1, 3, h - 2, GOLD);
    }
    /** A row's marker and label without its bar. */
    public static void choiceLabel(SceneCanvas c, String label, int x, int y, int w, int h, boolean selected) {
        if (nativeType(c)) {
            label(c, label, x + 12, y + (h - CELL) / 2, w - 18, selected ? GOLD : CREAM);
            return;
        }
        if (selected) text(c, ">", x + 9, y + (h - 7) / 2, GOLD);
        label(c, label, x + 21, y + (h - 10) / 2, w - 28, selected ? GOLD : CREAM);
    }
    public static void page(SceneCanvas c, int step) {
        page(c, step, "ARCADE");
    }
    public static void page(SceneCanvas c, int step, String section) {
        // A light veil: panels carry the text, so the ROM venue can stay visible around them.
        c.fill(0, 0, c.width(), c.height(), 0x78000D28);
        header(c, step, section);
    }
    /** The top bar alone: logo, then the four selection steps or a section name. */
    public static void header(SceneCanvas c, int step, String section) {
        if (nativeType(c)) {
            cardBand(c, 0, 0, c.width(), 32);
            logo(c, 12, 8, 1);
            if (step > 0) {
                String[] steps = {"ACTOR", "ROLE", "LEVEL", "SONG"};
                int x = c.width() - 12;
                for (int i = 4; i >= 1; i--) {
                    x -= width(c, steps[i - 1]);
                    text(c, steps[i - 1], x, 12, i == step ? GOLD : DIM);
                    x -= 12;
                }
            } else text(c, section, c.width() - 12 - width(c, section), 12, CREAM);
            return;
        }
        c.fill(0, 0, c.width(), 35, 0xF00B2457);
        c.fill(0, 34, c.width(), 1, GOLD);
        logo(c, 12, 9);
        if (step > 0) {
            for (int i = 1; i <= 4; i++) {
                int x = c.width() - 196 + (i - 1) * 47;
                c.fill(x, 10, 41, 16, i == step ? 0xFF173B6C : 0xFF0A1939);
                frame(c, x, 10, 41, 16, i == step ? CYAN : 0xFF365E95);
                center(c, i == 1 ? "ACTOR" : i == 2 ? "ROLE" : i == 3 ? "LEVEL" : "SONG", x, 15, 41, i == step ? GOLD : DIM);
            }
        } else text(c, section, c.width() - 49, 15, CYAN);
    }
    /**
     * Sonic 2's title-card ground across a strip: the blue band with its yellow foot and a red
     * tab at the left edge, the pieces the zone cards are drawn on.
     */
    public static void cardBand(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(x, y, w, h - 3, CARD_BLUE);
        c.fill(x, y + h - 3, w, 3, CARD_YELLOW);
        c.fill(x, y, 6, h - 3, CARD_RED);
    }
    /** The bottom band: a status line, then a second line ({@code second} empty for a one-line band). */
    public static void footer(SceneCanvas c, String first, String second) {
        if (second.isEmpty()) {
            boolean nativeLook = nativeType(c);
            int room = c.width() - 24;
            if (nativeLook && width(c, first) > room) {
                // A long status line takes the key-help line's place instead of being cut short.
                int cut = first.lastIndexOf(' ', first.length() - 1);
                while (cut > 0 && width(c, first.substring(0, cut)) > room) cut = first.lastIndexOf(' ', cut - 1);
                if (cut > 0) {
                    c.fill(0, 200, c.width(), 24, 0xE0000024); c.fill(0, 200, c.width(), 1, CARD_BLUE);
                    text(c, first.substring(0, cut), 12, 203, DIM);
                    text(c, fit(c, first.substring(cut + 1), room), 12, 213, DIM);
                    return;
                }
            }
            c.fill(0, 210, c.width(), 14, nativeLook ? 0xE0000024 : 0xF5030B22);
            c.fill(0, 210, c.width(), 1, nativeLook ? CARD_BLUE : 0xFF365E95);
            if (nativeLook) text(c, fit(c, first, c.width() - 24), 12, 213, DIM);
            else text(c, CompactFont.fit(first, c.width() - 24, 1), 12, 213, CYAN);
            return;
        }
        if (nativeType(c)) {
            c.fill(0, 200, c.width(), 24, 0xE0000024); c.fill(0, 200, c.width(), 1, CARD_BLUE);
            text(c, fit(c, first, c.width() - 24), 12, 203, DIM);
            text(c, fit(c, second, c.width() - 24), 12, 213, CREAM);
            return;
        }
        c.fill(0, 198, c.width(), 26, 0xF5030B22); c.fill(0, 198, c.width(), 1, 0xFF365E95);
        text(c, CompactFont.fit(first, c.width() - 24, 1), 12, 202, CYAN);
        text(c, CompactFont.fit(second, c.width() - 24, 1), 12, 213, CREAM);
    }
    public static void logo(SceneCanvas c, int x, int y) { logo(c, x, y, 2); }
    /**
     * The wordmark at an integer pixel scale: the game's title-card letters where the canvas is
     * native (scale 1 is 16 pixels tall), else the two-tone outlined 5x7 mark.
     */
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
    /** Pixels wide the logo draws at {@code scale}. */
    public static int logoWidth(SceneCanvas c, int scale) {
        return nativeType(c) ? c.textWidth(NativeType.styled('T', Math.max(1, scale - 1), "SITAR HERO"))
                : CompactFont.width("SITAR HERO", scale);
    }
    /** A heading in the title-card letters, {@code 16 * scale} pixels tall; menu font elsewhere. */
    public static void heading(SceneCanvas c, String text, int x, int y, int scale, int color) {
        if (nativeType(c)) c.text(NativeType.styled('T', scale, text), x, y, color);
        else big(c, text, x + CompactFont.width(text, scale + 1) / 2, y, scale + 1, color);
    }
    public static int headingWidth(SceneCanvas c, String text, int scale) {
        return nativeType(c) ? c.textWidth(NativeType.styled('T', scale, text)) : CompactFont.width(text, scale + 1);
    }
    /** HUD counter digits ({@code 0-9 :}), {@code 16 * scale} tall, right-aligned to {@code right}. */
    public static void digits(SceneCanvas c, String number, int right, int y, int scale, int color) {
        if (nativeType(c)) {
            String styled = NativeType.styled('D', scale, number);
            c.text(styled, right - c.textWidth(styled), y, color);
        } else text(c, number, right - CompactFont.width(number, 1), y + 4, color);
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
    /** Large outlined text centred on {@code centreX}, for counts and grades. */
    public static void big(SceneCanvas c, String text, int centreX, int y, int scale, int color) {
        if (nativeType(c)) {
            // Counts are HUD digits; words are title-card letters, at about half the 5x7 scale.
            boolean number = text.chars().allMatch(Character::isDigit);
            String styled = NativeType.styled(number ? 'D' : 'T', Math.max(1, (scale + 1) / 2), text);
            c.text(styled, centreX - c.textWidth(styled) / 2, y, color);
            return;
        }
        int x = centreX - CompactFont.width(text, scale) / 2;
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) pixels(c, text, x + dx, y + dy, scale, INK);
        pixels(c, text, x, y, scale, color);
    }
    /**
     * A title-card callout centred on {@code centreX}: the card's blue band (red for a
     * warning) with its red tab and yellow foot, opening sideways as {@code open} goes 0 to 1,
     * then HUD digits for {@code number} and title-card letters for {@code words}.
     */
    public static void callout(SceneCanvas c, String number, String words, int centreX, int y, double open, boolean warning) {
        boolean digits = !number.isEmpty();
        int numberWidth = digits ? (nativeType(c) ? c.textWidth(NativeType.styled('D', 1, number)) + 8 : CompactFont.width(number, 2) + 6) : 0;
        int w = numberWidth + headingWidth(c, words, 1) + 28;
        int bw = (int) Math.round(w * Math.max(0, Math.min(1, open))), x = centreX - bw / 2;
        if (bw <= 0) return;
        c.fill(x, y, bw, 22, warning ? CARD_RED : CARD_BLUE);
        c.fill(x, y, Math.min(bw, 6), 22, warning ? CARD_YELLOW : CARD_RED);
        c.fill(x, y + 22, bw, 2, CARD_YELLOW);
        if (open < 1) return;
        int tx = centreX - w / 2 + 16;
        if (digits) {
            if (nativeType(c)) c.text(NativeType.styled('D', 1, number), tx, y + 3, CREAM);
            else big(c, number, tx + CompactFont.width(number, 2) / 2, y + 5, 2, GOLD);
            tx += numberWidth;
        }
        heading(c, words, tx, y + 3, 1, CREAM);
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
