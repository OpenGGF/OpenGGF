package survivors;

import com.openggf.level.objects.ObjectServices;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.mods.ui.NativeLettering;
import com.openggf.mods.ui.NativeLettering.Face;
import java.util.Locale;

/**
 * Sonic 2's own lettering for every screen-space word the mod draws, decoded from the player's
 * ROM through {@link NativeLettering}: the yellow HUD labels and counter digits for the status
 * readout, the title-card letters for headings and callouts, and the level-select menu font for
 * everything else. Colours come from the level's live palette, so the text fades with the level
 * and matches the stock HUD exactly; a menu row is highlighted the way the level select does it,
 * by recolouring the font's white.
 */
final class Text {
    private Text() { }

    /** Menu-font roles. */
    static final int WHITE = 0, YELLOW = 1, GREY = 2, RED = 3, BLUE = 4;

    /** Menu-font cell: eight pixels square. */
    static final int CELL = 8;
    /** Heading and HUD glyph height. */
    static final int TALL = 16;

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

    static int menuWidth(ObjectServices s, String text) {
        if (text == null || text.isEmpty()) return 0;
        if (isMenuNative(text) && art(s).menu(s) != null) return text.length() * CELL;
        return canvas(s).textWidth(text);
    }

    static String menuFit(ObjectServices s, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) return "";
        if (menuWidth(s, text) <= maxWidth) return text;
        String dots = "...";
        int dotsW = menuWidth(s, dots);
        if (dotsW >= maxWidth) return "";
        int end = text.length();
        while (end > 1 && menuWidth(s, text.substring(0, end)) + dotsW > maxWidth) end--;
        return text.substring(0, end).stripTrailing() + dots;
    }

    static void menu(ObjectServices s, String text, int x, int y, int role, float alpha) {
        if (text == null || text.isEmpty()) return;
        NativeLettering font = isMenuNative(text) ? art(s).menu(s) : null;
        if (font != null) {
            font.draw(canvas(s), text, x, y, 1, faded(recolour(s, role), alpha));
        } else {
            canvas(s).text(text, x, y - 1, roleArgb(s, role, alpha));
        }
    }

    static void menuRight(ObjectServices s, String text, int right, int y, int role, float alpha) {
        menu(s, text, right - menuWidth(s, text), y, role, alpha);
    }

    static void menuCentred(ObjectServices s, String text, int y, int role, float alpha) {
        menu(s, text, (s.camera().getWidth() - menuWidth(s, text)) / 2, y, role, alpha);
    }

    // ---- Title-card letters (with the HUD digits for numbers) ----

    /** Width of a heading: title-card letters, HUD digits, and eight-pixel spaces. */
    static int cardWidth(ObjectServices s, String text) {
        if (text == null || text.isEmpty()) return 0;
        NativeLettering letters = isCardNative(text) ? art(s).card(s) : null;
        NativeLettering digits = art(s).digits(s);
        if (letters == null || digits == null) return canvas(s).textWidth(text);
        int w = 0;
        for (String run : cardRuns(text)) w += (isDigitRun(run) ? digits : letters).width(run);
        return w;
    }

    /** A heading in title-card letters with their native spacing; digits and colons use the HUD counter font, other signs are dropped. */
    static void card(ObjectServices s, String text, int x, int y, float alpha) {
        if (text == null || text.isEmpty()) return;
        NativeLettering letters = isCardNative(text) ? art(s).card(s) : null;
        NativeLettering digits = art(s).digits(s);
        if (letters == null || digits == null) {
            canvas(s).text(text, x, y + 3, alpha(0xFFFFFFFF, alpha));
            return;
        }
        int[] colours = faded(line(s, 0), alpha);
        var c = canvas(s);
        int cx = x;
        for (String run : cardRuns(text)) {
            NativeLettering face = isDigitRun(run) ? digits : letters;
            face.draw(c, run, cx, y, 1, colours);
            cx += face.width(run);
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

    static void cardCentred(ObjectServices s, String text, int y, float alpha) {
        card(s, text, (s.camera().getWidth() - cardWidth(s, text)) / 2, y, alpha);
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
