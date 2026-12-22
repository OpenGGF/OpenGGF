package survivors;

import com.openggf.level.objects.ObjectServices;
import com.openggf.mods.ModMessages;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.NativeLettering;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.TextLayout;
import java.util.Locale;

/**
 * Every screen-space word the mod draws, in Sonic 2's own lettering where it has the letters,
 * decoded from the player's ROM through {@link NativeLettering}: the yellow HUD labels and counter
 * digits for the status readout, the title-card letters for headings and callouts, and the
 * level-select menu font for everything else. Colours come from the level's live palette, so the
 * text fades with the level and matches the stock HUD exactly; a menu row is highlighted the way
 * the level select does it, by recolouring the font's white.
 *
 * <p>The menu font has English capitals, digits and three signs, so every other language is drawn
 * in the {@link Letters} its script needs.</p>
 */
final class Text {
    private Text() { }

    /**
     * The letters a language's menu text is drawn in. A line is placed by the top of its
     * seven-pixel capitals; {@link #above} and {@link #rows} say what a bar behind it covers.
     */
    enum Letters {
        /** Sonic 2's level-select font: English. */
        ROM(2, 12),
        /** {@link NameFont}, with accents and tails: other alphabets, Chinese, Japanese and Korean. */
        NAME(4, 14),
        /** The host's shaped text: Arabic, Urdu, Hindi, Bengali and Thai join or stack their letters. */
        SHAPED(6, 17);

        final int above, rows;

        Letters(int above, int rows) {
            this.above = above;
            this.rows = rows;
        }
    }

    static Letters letters(ObjectServices s) { return art(s).letters(s.gameService(ModMessages.class)); }

    /** True when {@code text} has letters that join, stack or run from right to left, which only the host's shaped text can draw. */
    static boolean needsShaping(String text) {
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            switch (Character.UnicodeScript.of(c)) {
                case COMMON, LATIN, GREEK, CYRILLIC, HAN, HIRAGANA, KATAKANA, HANGUL, BOPOMOFO -> { }
                default -> { return true; }
            }
        }
        return false;
    }

    /**
     * What is drawn of {@code text}: the direction marks around inserted names count only in shaped
     * text, and Sonic 2's lettering has no comma to group a number's thousands with.
     */
    private static String shown(ObjectServices s, String text) {
        if (text == null || text.isEmpty() || needsShaping(text)) return text == null ? "" : text;
        return letters(s) == Letters.ROM ? visible(text).replace(",", "") : visible(text);
    }

    /** {@code text} without direction marks, for which {@link NameFont} would draw a box. */
    static String visible(String text) {
        var kept = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            if (Character.getType(text.charAt(i)) != Character.FORMAT) kept.append(text.charAt(i));
        }
        return kept.toString();
    }

    /** Menu-font roles. */
    static final int WHITE = 0, YELLOW = 1, GREY = 2, RED = 3, BLUE = 4;

    /** Menu-font cell: eight pixels square. */
    static final int CELL = 8;
    /** Heading and HUD glyph height. */
    static final int TALL = 16;
    /** Capital height of the menu font and of {@link NameFont}. */
    private static final int CAPITALS = 7;
    /** Rows from the top of the host's shaped text to the top of capitals on the same baseline. */
    static final int SHAPED_TOP = 8;

    // Palette indices the ROM lettering uses: 1 outline, 6 body, 7 and 8 shading (s2 Pal_SonicTails line).
    private static final int OUTLINE = 1, BODY = 6, SHADE = 7, DEEP = 8;

    private static LevelOverlayCanvas canvas(ObjectServices s) {
        return new LevelOverlayCanvas(s.graphicsManager(), s.camera().getWidth(), s.camera().getHeight());
    }

    static int hudX(ObjectServices s) {
        return canvas(s).hudOriginX() + 16;
    }

    private static MenuArt art(ObjectServices s) { return s.gameService(MenuArt.class); }

    /** Line 0 of the live level palette, or a neutral copy of Sonic's line outside a level. */
    private static int[] line(ObjectServices s, int line) {
        int[] colours = NativeLettering.levelColours(s, line);
        if (colours == null) {
            colours = new int[16];
            colours[OUTLINE] = 0xFF000000;
            colours[BODY] = 0xFFEEEEEE;
            colours[SHADE] = 0xFFAAAAAA;
            colours[DEEP] = 0xFF888888;
            colours[3] = 0xFF2244CC;
            colours[5] = 0xFF6666EE;
            colours[12] = 0xFFEE0000;
            colours[13] = 0xFF880000;
        }
        return colours;
    }

    /** The HUD label yellow (line 1, as Sonic2HudStaticArtFactory draws SCORE/TIME/RINGS). */
    static int hudYellow(ObjectServices s) {
        int[] colours = NativeLettering.levelColours(s, 1);
        return colours == null ? 0xFFEEEE00 : colours[12];
    }

    private static int[] recolour(ObjectServices s, int role) {
        int[] c = line(s, 0).clone();
        int body, shade;
        switch (role) {
            case YELLOW -> { body = hudYellow(s); shade = darken(body); }
            // Sonic's own palette line: 8 grey, 12/13 red, 5/3 his blues.
            case GREY -> { body = c[SHADE]; shade = c[DEEP]; }
            case RED -> { body = c[12]; shade = c[13]; }
            case BLUE -> { body = c[5]; shade = c[3]; }
            default -> { return c; }
        }
        c[BODY] = body;
        c[SHADE] = shade;
        c[DEEP] = darken(shade);
        return c;
    }

    /** One colour of Sonic's live palette line (line 0). */
    static int colour(ObjectServices s, int index) { return line(s, 0)[index]; }

    static int alpha(int argb, float alpha) {
        return Math.round(Math.clamp(alpha, 0f, 1f) * 255) << 24 | argb & 0xFFFFFF;
    }

    static int darken(int argb) {
        int r = (argb >> 16 & 0xFF) * 2 / 3, g = (argb >> 8 & 0xFF) * 2 / 3, b = (argb & 0xFF) * 2 / 3;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int[] faded(int[] colours, float alpha) {
        if (alpha >= 1f) return colours;
        int a = Math.round(Math.clamp(alpha, 0f, 1f) * 255);
        int[] out = colours.clone();
        for (int i = 1; i < out.length; i++) out[i] = a << 24 | out[i] & 0xFFFFFF;
        return out;
    }

    // ---- Menu font ----

    /**
     * The level-select font keeps to its own charset (A-Z, 0-9, {@code * : .}). Signs it lacks
     * become words, the way Sonic 2's own menus spell things out.
     */
    static String menuText(String text) {
        String t = text.toUpperCase(Locale.ROOT)
                .replaceAll("\\+(\\d+)%", "$1 PERCENT MORE")
                .replaceAll("-(\\d+)%", "$1 PERCENT LESS")
                .replaceAll("(\\d+)%", "$1 PERCENT")
                .replaceAll("\\+(\\d+)", "$1 MORE")
                .replace("'S", "S")
                .replace("/", " OF ")
                .replace(" - ", "  ");
        var out = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == ' ' || c == '*' || c == ':' || c == '.') out.append(c);
            else if (c == '-' || c == '>' || c == '<') out.append(' ');
        }
        return out.toString().replaceAll(" {3,}", "  ");
    }

    static boolean isMenuNative(String text) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!(c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == ' ' || c == '*' || c == ':' || c == '.')) {
                return false;
            }
        }
        return true;
    }

    static boolean isCardNative(String text) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!(c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == ' ' || c == ':')) {
                return false;
            }
        }
        return true;
    }

    private static int roleArgb(ObjectServices s, int role, float alpha) {
        int rgb = switch (role) {
            case YELLOW -> hudYellow(s);
            case GREY -> 0xFFB8C0D0;
            case RED -> 0xFFFF5040;
            case BLUE -> 0xFF7090FF;
            default -> 0xFFFFFFFF;
        };
        return alpha(rgb, alpha);
    }

    static int menuWidth(String text) { return menuText(text).length() * CELL; }

    /** The letters {@code shown} is drawn in: its language's, or shaped text for a name from another script. */
    private static Letters face(ObjectServices s, String shown) {
        if (needsShaping(shown)) return Letters.SHAPED;
        return letters(s) == Letters.ROM && isMenuNative(shown) && art(s).menu(s) != null ? Letters.ROM : Letters.NAME;
    }

    static int menuWidth(ObjectServices s, String text) {
        String shown = shown(s, text);
        return switch (face(s, shown)) {
            case ROM -> shown.length() * CELL;
            case NAME -> NameFont.width(shown);
            case SHAPED -> canvas(s).textWidth(shown);
        };
    }

    static String menuFit(ObjectServices s, String text, int maxWidth) {
        String shown = shown(s, text);
        if (shown.isEmpty() || maxWidth <= 0) return "";
        return switch (face(s, shown)) {
            case ROM -> {
                if (shown.length() * CELL <= maxWidth) yield shown;
                int kept = maxWidth / CELL - 3;
                yield kept < 1 ? "" : shown.substring(0, kept).stripTrailing() + "...";
            }
            case NAME -> NameFont.fit(shown, maxWidth);
            case SHAPED -> TextLayout.ellipsis(shown, maxWidth, canvas(s)::textWidth);
        };
    }

    static void menu(ObjectServices s, String text, int x, int y, int role, float alpha) {
        String shown = shown(s, text);
        if (shown.isEmpty()) return;
        switch (face(s, shown)) {
            case ROM -> art(s).menu(s).draw(canvas(s), shown, x, y, 1, faded(recolour(s, role), alpha));
            case NAME -> name(canvas(s), shown, x, y, 1, roleArgb(s, role, alpha));
            case SHAPED -> canvas(s).text(shown, x, y - SHAPED_TOP, roleArgb(s, role, alpha));
        }
    }

    /** {@link NameFont} letters over a dark shadow, which the ROM's letters and the host's have of their own. */
    static void name(PixelCanvas canvas, String shown, int x, int y, int scale, int argb) {
        nameRuns(canvas, shown, x + 1, y + 1, scale, argb & 0xFF000000);
        nameRuns(canvas, shown, x, y, scale, argb);
    }

    private static void nameRuns(PixelCanvas canvas, String shown, int x, int y, int scale, int argb) {
        NameFont.glyphs(shown, 0, CAPITALS - NameFont.BASELINE,
                (rx, ry, w, h) -> canvas.fill(x + rx * scale, y + ry * scale, w * scale, h * scale, argb));
    }

    static void menuRight(ObjectServices s, String text, int right, int y, int role, float alpha) {
        menu(s, text, right - menuWidth(s, text), y, role, alpha);
    }

    static void menuCentred(ObjectServices s, String text, int y, int role, float alpha) {
        menu(s, text, (s.camera().getWidth() - menuWidth(s, text)) / 2, y, role, alpha);
    }

    // ---- Headings: title-card letters (with the HUD digits for numbers) ----

    /** What a heading is drawn in: title-card letters, {@link NameFont} at either size, or shaped text. */
    private enum CardFace { TITLE_CARD, DOUBLE, SINGLE, SHAPED }

    /** The height of a heading's band: double-size letters with accents and tails need two rows more. */
    static int bandHeight(ObjectServices s) { return letters(s) == Letters.NAME ? 24 : 22; }

    /** The largest letters {@code shown} has, and fits {@code room} pixels in. */
    private static CardFace cardFace(ObjectServices s, String shown, int room) {
        if (needsShaping(shown)) return CardFace.SHAPED;
        if (isCardNative(shown) && art(s).card(s) != null && art(s).digits(s) != null
                && titleCardWidth(s, shown) <= room) return CardFace.TITLE_CARD;
        return NameFont.width(shown) * 2 <= room ? CardFace.DOUBLE : CardFace.SINGLE;
    }

    /** Title-card letters, HUD digits, and eight-pixel spaces. */
    private static int titleCardWidth(ObjectServices s, String shown) {
        int w = 0;
        for (String run : cardRuns(shown)) w += (isDigitRun(run) ? art(s).digits(s) : art(s).card(s)).width(run);
        return w;
    }

    private static int cardWidth(ObjectServices s, CardFace face, String shown) {
        return switch (face) {
            case TITLE_CARD -> titleCardWidth(s, shown);
            case DOUBLE -> NameFont.width(shown) * 2;
            case SINGLE -> NameFont.width(shown);
            case SHAPED -> canvas(s).textWidth(shown);
        };
    }

    /** Pixels a heading takes of {@code room}. */
    static int cardWidth(ObjectServices s, String text, int room) {
        String shown = shown(s, text);
        return Math.min(room, cardWidth(s, cardFace(s, shown, room), shown));
    }

    /**
     * A heading centred in the {@code room} pixels from {@code x}, on the band whose top is
     * {@code y}. Title-card letters keep their native spacing; digits and colons use the HUD
     * counter font.
     */
    static void card(ObjectServices s, String text, int x, int y, int room, float alpha) {
        String shown = shown(s, text);
        if (shown.isEmpty()) return;
        CardFace face = cardFace(s, shown, room);
        var c = canvas(s);
        if (face == CardFace.SINGLE) shown = NameFont.fit(shown, room);
        if (face == CardFace.SHAPED) shown = TextLayout.ellipsis(shown, room, c::textWidth);
        int left = x + (room - cardWidth(s, face, shown)) / 2, band = bandHeight(s), white = alpha(0xFFFFFFFF, alpha);
        switch (face) {
            case TITLE_CARD -> {
                int[] colours = faded(line(s, 0), alpha);
                int cx = left;
                for (String run : cardRuns(shown)) {
                    NativeLettering letters = isDigitRun(run) ? art(s).digits(s) : art(s).card(s);
                    letters.draw(c, run, cx, y + (band - TALL) / 2, 1, colours);
                    cx += letters.width(run);
                }
            }
            case DOUBLE -> name(c, shown, left, y + (band - 2 * CAPITALS) / 2, 2, white);
            case SINGLE -> name(c, shown, left, y + (band - CAPITALS) / 2, 1, white);
            // Shaped letters fill rows 3 to 18 of their box, a little above the middle of the band.
            case SHAPED -> c.text(shown, left, y + 1, white);
        }
    }

    /** Splits a heading into runs of letters and spaces, and runs of digits and colons. */
    private static java.util.List<String> cardRuns(String text) {
        var runs = new java.util.ArrayList<String>();
        var run = new StringBuilder();
        Boolean digits = null;
        for (char k : text.toUpperCase(Locale.ROOT).toCharArray()) {
            boolean digit = k >= '0' && k <= '9' || k == ':';
            if (!digit && !(k >= 'A' && k <= 'Z') && k != ' ') continue;
            if (digits != null && digits != digit && run.length() > 0) { runs.add(run.toString()); run.setLength(0); }
            digits = digit;
            run.append(k);
        }
        if (run.length() > 0) runs.add(run.toString());
        return runs;
    }

    private static boolean isDigitRun(String run) {
        char k = run.charAt(0);
        return k >= '0' && k <= '9' || k == ':';
    }

    // ---- HUD ----

    /** A HUD label (letters of SCORE, TIME, RINGS), yellow, or flashing red like the stock zero-ring warning. */
    static void hudLabel(ObjectServices s, String word, int x, int y, boolean red) {
        NativeLettering labels = art(s).labels(s);
        if (labels == null) return;
        labels.draw(canvas(s), word, x, y, 1, red ? line(s, 0) : line(s, 1));
    }

    /** HUD counter digits, right-aligned to {@code right}. */
    static void hudNumber(ObjectServices s, String digitsText, int right, int y, float alpha) {
        NativeLettering digits = art(s).digits(s);
        if (digits == null) return;
        digits.draw(canvas(s), digitsText, right - digits.width(digitsText), y, 1, faded(line(s, 0), alpha));
    }

    // ---- Panels: Sonic 2's flat menu fills ----

    static void fill(ObjectServices s, int x, int y, int w, int h, int argb) {
        canvas(s).fill(x, y, w, h, argb);
    }
}
