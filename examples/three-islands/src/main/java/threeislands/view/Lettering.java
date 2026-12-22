package threeislands.view;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.mods.ui.NativeLettering;
import com.openggf.mods.ui.NativeLettering.Face;
import com.openggf.mods.ui.SceneMenuChrome;
import java.util.List;

/**
 * Sonic 3 &amp; Knuckles' own lettering, decoded from the player's ROM through
 * {@link NativeLettering}, for the screens that copy the stock game's presentation: act title
 * cards, the results tally and battle numbers. Strings containing characters outside the ROM
 * level-select face and its drawn punctuation marks fall back to {@link SceneCanvas#text} so
 * translated text in any script renders legibly at its script's own line pitch.
 */
public final class Lettering {
    private static final int PAL_SONIC_TAILS = 0x0A8A3C; // Pal_SonicTails, line 0
    private static final int PAL_AIZ_LINE_1 = 0x0A8B7C;  // Pal_AIZ, from line 1
    private static final int PAL_S2_MENU = 0x0A8A7C;    // Pal_S2Menu, the level select's lines

    /** Title-card letters with their shadow band. */
    public static final int TITLE_H = 24;
    /** HUD digit height. */
    public static final int DIGIT_H = 16;

    private static final int S2_PAL_SONIC_TAILS = 0x29E2; // Sonic 2's Pal_BGND line, the card letters' line

    /** Level-select font row pitch: 8-pixel cells, one clear row between lines. */
    public static final int MENU_PITCH = 10;

    private final NativeLettering title;
    private final NativeLettering digits;
    private final NativeLettering labels;
    private final NativeLettering menu;
    private final NativeLettering s2Title;
    private final int[] titleColours;
    private final int[] s2TitleColours;
    private final int[] digitColours;
    private final int[] menuWhite;
    private final int[] menuYellow;
    private final int[] menuGrey;
    private final int[] menuRed;
    /** Pal_S2Menu line 3's blues: the level select's field and its lighter edge. */
    private final int menuBlue;
    private final int menuEdge;

    /** {@code rom} is Sonic 3 &amp; Knuckles' art; {@code s2} Sonic 2's (null when not installed). */
    public Lettering(SceneRomArt rom, SceneRomArt s2) {
        title = load(rom, Face.TITLE_CARD);
        digits = load(rom, Face.HUD_DIGITS);
        labels = load(rom, Face.HUD_LABELS);
        menu = load(rom, Face.MENU);
        s2Title = load(s2, Face.TITLE_CARD);
        s2TitleColours = s2 == null ? new int[16] : s2.palette(S2_PAL_SONIC_TAILS, 16);
        titleColours = rom == null ? new int[16] : rom.palette(PAL_SONIC_TAILS, 16);
        digitColours = rom == null ? new int[16] : rom.palette(PAL_AIZ_LINE_1, 16);
        int[] plain = rom == null ? new int[16] : rom.palette(PAL_S2_MENU, 16);
        int[] lit = rom == null ? new int[16] : rom.palette(PAL_S2_MENU + 3 * 32, 16);
        menuWhite = menuLine(plain[6], plain[7], plain[1]);
        menuYellow = menuLine(lit[6], lit[7], plain[1]);
        menuGrey = menuLine(plain[8], plain[9], plain[1]);
        menuRed = menuLine(plain[12], plain[13], plain[1]);
        menuBlue = rom == null ? 0xFF000090 : lit[13];
        menuEdge = rom == null ? 0xFF006CFC : lit[12];
    }

    private static NativeLettering load(SceneRomArt rom, Face face) {
        if (rom == null) return null;
        try {
            return NativeLettering.load(rom, face);
        } catch (java.io.UncheckedIOException unreadable) {
            return null;
        }
    }

    private static int[] menuLine(int body, int shade, int shadow) {
        int[] c = new int[16];
        c[6] = body;
        c[7] = shade;
        c[1] = shadow;
        return c;
    }

    // ------------------------------------------------------------------ title card

    /** Whether every letter of {@code text} appears on some act title card. */
    public boolean titleFits(String text) {
        if (title == null) return false;
        for (int i = 0; i < text.length(); i++) if (!title.has(text.charAt(i))) return false;
        return true;
    }

    public int titleWidth(String text) { return title == null ? 0 : title.width(text); }

    public void title(SceneCanvas c, String text, int x, int y) {
        title(c, text, x, y, 1);
    }

    public void title(SceneCanvas c, String text, int x, int y, int scale) {
        if (title != null) title.draw(c, text, x, y, scale, titleColours);
    }

    // ------------------------------------------------------------------ digits

    public boolean digitsReady() { return digits != null; }

    public int digitsWidth(String text) { return digits == null ? 0 : digits.width(text); }

    /** HUD digits; {@code body} (0 keeps the ROM colour) recolours the digit face. */
    public void digits(SceneCanvas c, String text, int x, int y, int body, int alpha) {
        if (digits == null) return;
        int[] colours = digitColours.clone();
        if (body != 0) colours[1] = body;
        if (alpha < 255) for (int i = 1; i < 16; i++) colours[i] = alpha << 24 | (colours[i] & 0xFFFFFF);
        digits.draw(c, text, x, y, 1, colours);
    }

    // ------------------------------------------------------------------ menu font

    /** Whether the level-select font has every character of {@code text} (capitals, digits, {@code * : .}). */
    public boolean menuFits(String text) {
        if (menu == null) return false;
        for (int i = 0; i < text.length(); i++) if (!menu.has(text.charAt(i))) return false;
        return true;
    }

    public int menuWidth(String text, int scale) { return menu == null ? 0 : menu.width(text) * scale; }

    public void menu(SceneCanvas c, String text, int x, int y, int scale, boolean yellow) {
        if (menu != null) menu.draw(c, text, x, y, scale, yellow ? menuYellow : menuWhite);
    }

    // ------------------------------------------------------------------ menu text with punctuation

    /** Level-select font colours. */
    public enum Ink { WHITE, YELLOW, GREY, RED }

    private int[] ink(Ink ink) {
        return switch (ink) {
            case WHITE -> menuWhite;
            case YELLOW -> menuYellow;
            case GREY -> menuGrey;
            case RED -> menuRed;
        };
    }

    private int inkArgb(Ink ink) {
        int c = ink(ink)[6];
        if ((c >>> 24) != 0) return c;
        return switch (ink) {
            case WHITE -> 0xFFFCFCFC;
            case YELLOW -> 0xFFFCFC00;
            case GREY -> 0xFFB0B0B0;
            case RED -> 0xFFFC4848;
        };
    }

    public boolean menuReady() { return menu != null; }

    private static String mark(char ch) {
        return switch (ch) {
            case '!' -> "###|###|###|###|...|###";
            case '?' -> "######.|....###|..####.|..###..|.......|..###..";
            case '\'' -> "###|.##";
            case ',' -> ".....|.....|.....|.....|.....|###|.##|##.";
            case '-' -> ".....|.....|.....|#####";
            case '"' -> "###.###|.##..##";
            case ';' -> "...|###|...|...|...|###|.##";
            case '(' -> ".##|##.|##.|##.|##.|.##";
            case ')' -> "##.|.##|.##|.##|.##|##.";
            case '/' -> "....##|...##.|..##..|.##...|##....";
            case '+' -> "..##..|..##..|######|..##..|..##..";
            case '<' -> "...##|..##.|.##..|..##.|...##";
            case '>' -> "##...|.##..|..##.|.##..|##...";
            case '&' -> ".##..|##.##|.##..|##.##|##.##|.####";
            default -> null;
        };
    }

    /** True when every character in {@code text} is covered by the ROM level-select face or its drawn marks. */
    public boolean textFits(String text) {
        if (menu == null || text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == ' ') continue;
            char up = Character.toUpperCase(ch);
            if (!menu.has(up) && mark(ch) == null) return false;
        }
        return true;
    }

    private int charWidth(char ch) {
        char up = Character.toUpperCase(ch);
        if (ch == ' ') return menu.width(" ");
        if (menu.has(up)) return menu.width(String.valueOf(up));
        String m = mark(ch);
        return m == null ? 0 : m.indexOf('|') < 0 ? m.length() + 2 : m.substring(0, m.indexOf('|')).length() + 2;
    }

    /** Width of {@code text} in the level-select font (ASCII/marks only). */
    public int textWidth(String text) {
        if (menu == null) return 0;
        int w = 0;
        for (int i = 0; i < text.length(); i++) w += charWidth(text.charAt(i));
        return w;
    }

    /** Width of {@code text} using the level-select font when covered, otherwise {@link SceneCanvas#textWidth}. */
    public int textWidth(SceneCanvas c, String text) {
        return textFits(text) ? textWidth(text) : c.textWidth(text);
    }

    /** Line pitch for {@code text}: {@value #MENU_PITCH} for ROM lettering, or {@link SceneCanvas#textHeight} + 1. */
    public int lineHeight(SceneCanvas c, String text) {
        return textFits(text) ? MENU_PITCH : Math.max(MENU_PITCH, c.textHeight(text) + 1);
    }

    /** Draws {@code text} in the level-select font when covered, otherwise {@link SceneCanvas#text}. */
    public void text(SceneCanvas c, String text, int x, int y, Ink ink) {
        text(c, text, x, y, ink, false);
    }

    /**
     * How far the letters of {@code text} stand below the y it is drawn at, beyond where the
     * level-select font puts them: 0 in that font, a few pixels in scripts with marks above.
     */
    public int above(SceneCanvas c, String text) {
        return textFits(text) ? 0 : Math.max(0, (c.textHeight(text) - MENU_PITCH) / 2);
    }

    /** {@link #text} with the letters level with level-select text drawn at {@code y}. */
    public void level(SceneCanvas c, String text, int x, int y, Ink ink) {
        text(c, text, x, y - above(c, text), ink);
    }

    /** Draws {@code text}, forcing {@link SceneCanvas#text} when part of a multi-line fallback block. */
    public void text(SceneCanvas c, String text, int x, int y, Ink ink, boolean forceCanvas) {
        if (text == null || text.isEmpty()) return;
        if (forceCanvas || !textFits(text)) {
            c.text(text, x, y, inkArgb(ink));
            return;
        }
        int[] colours = ink(ink);
        int px = x;
        StringBuilder segment = new StringBuilder();
        for (int i = 0; i <= text.length(); i++) {
            char ch = i < text.length() ? text.charAt(i) : 0;
            char up = Character.toUpperCase(ch);
            boolean plain = ch != 0 && (ch == ' ' || menu.has(up));
            if (plain) {
                segment.append(up);
                continue;
            }
            if (segment.length() > 0) {
                menu.draw(c, segment.toString(), px, y, 1, colours);
                px += menu.width(segment.toString());
                segment.setLength(0);
            }
            if (ch == 0) break;
            String m = mark(ch);
            if (m == null) continue;
            String[] rows = m.split("\\|");
            for (int r = 0; r < rows.length; r++) {
                for (int k = 0; k < rows[r].length(); k++) {
                    if (rows[r].charAt(k) == '#') c.fill(px + k - 1 + 1, y + r - 1, 3, 3, colours[1]);
                }
            }
            for (int r = 0; r < rows.length; r++) {
                for (int k = 0; k < rows[r].length(); k++) {
                    if (rows[r].charAt(k) == '#') c.fill(px + k + 1, y + r, 1, 1, colours[6]);
                }
            }
            px += charWidth(ch);
        }
    }

    /** {@link #text} centred on {@code centreX}. */
    public void centred(SceneCanvas c, String text, int centreX, int y, Ink ink) {
        text(c, text, centreX - textWidth(c, text) / 2, y, ink);
    }

    /** Locale-aware wrap to {@code width} pixels using the active font choice. */
    public List<String> wrap(SceneCanvas c, String text, int width, String languageTag) {
        boolean own = textFits(text);
        return TextWrap.wrap(text, width, own ? this::textWidth : c::textWidth, languageTag);
    }

    // ------------------------------------------------------------------ plates

    /** MenuChrome translucent navy plate with a one-pixel crisp edge on all four sides. */
    public void plate(SceneCanvas c, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (w > 2 && h > 2) c.fill(x + 1, y + 1, w - 2, h - 2, Ui.PLATE_FILL);
        SceneMenuChrome.outline(c, x, y, w, h, Ui.PLATE_EDGE);
    }

    /** MenuChrome focus band (blue fill + gold open-corner border), inset cleanly inside (x, y, w, h). */
    public void highlight(SceneCanvas c, int x, int y, int w, int h) {
        if (w > 2 && h > 2) SceneMenuChrome.focus(c, x + 1, y + 1, w - 2, h - 2);
        else c.fill(x, y, w, h, MenuTheme.FOCUS_FILL);
    }

    public int menuBlue() { return MenuTheme.HEAD; }

    // ------------------------------------------------------------------ HUD labels

    public boolean labelsReady() { return labels != null; }

    public int labelsWidth(String text) { return labels == null ? 0 : labels.width(text); }

    /**
     * The HUD's SCORE / TIME / RINGS letters, drawn once in the counter's own style: a solid
     * yellow face (Pal_AIZ line 1, colour 5) edged in the digits' dark olive (colour 15).
     * The letter art also carries a white band (colour 1) and a lilac edge (colour 14);
     * through Pal_AIZ those read as a second, offset copy of the word beside the digits.
     */
    public void label(SceneCanvas c, String text, int x, int y) {
        if (labels != null) labels.draw(c, text, x, y, 1, labelColours());
    }

    /** The colours {@link #label} draws with: face 5 (also band 1) and edge 14, nothing else. */
    public int[] labelColours() {
        int[] colours = new int[16];
        colours[5] = digitColours[5];
        colours[1] = digitColours[5];
        colours[14] = digitColours[15];
        return colours;
    }

    // ------------------------------------------------------------------ Sonic 2 title card

    public boolean s2TitleFits(String text) {
        if (s2Title == null) return false;
        for (int i = 0; i < text.length(); i++) if (!s2Title.has(text.charAt(i))) return false;
        return true;
    }

    public int s2TitleWidth(String text) { return s2Title == null ? 0 : s2Title.width(text); }

    public int s2TitleHeight() { return s2Title == null ? 0 : s2Title.height(); }

    public void s2Title(SceneCanvas c, String text, int x, int y) {
        if (s2Title != null) s2Title.draw(c, text, x, y, 1, s2TitleColours);
    }
}
