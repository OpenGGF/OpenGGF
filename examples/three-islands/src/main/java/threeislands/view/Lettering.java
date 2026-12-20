package threeislands.view;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.ui.NativeLettering;
import com.openggf.mods.ui.NativeLettering.Face;

/**
 * Sonic 3 &amp; Knuckles' own lettering, decoded from the player's ROM through
 * {@link NativeLettering}, for the screens that copy the stock game's presentation: act title
 * cards, the results tally and battle numbers.
 * <ul>
 * <li>Title-card letters (no J, Q, W or X) in {@code Pal_SonicTails} line 0, the line every card
 * piece selects.</li>
 * <li>HUD counter digits in {@code Pal_AIZ} line 1 (Map_HUD's line): the results tally's and the
 * HUD's numbers.</li>
 * <li>The level-select font in {@code Pal_S2Menu}: line 0 for white rows, line 3's highlight for
 * yellow.</li>
 * </ul>
 * Any face the ROM cannot supply stays null; callers check {@link #titleFits} and the
 * {@code ready} methods and fall back to the mod's own font.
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
        // The level-select font draws 6 for the letter, 7 for its shading and 1 for its shadow.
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

    public boolean menuReady() { return menu != null; }

    /**
     * The few marks the level-select font never needed (! ? ' , - " ;), drawn in its own
     * construction: 3-pixel strokes, one-row bars, the letter colour inside a black edge.
     * Rows are the glyph's 8-pixel cell; '#' is letter, anything else clear.
     */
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

    private int charWidth(char ch) {
        char up = Character.toUpperCase(ch);
        if (ch == ' ') return menu.width(" ");
        if (menu.has(up)) return menu.width(String.valueOf(up));
        String m = mark(ch);
        return m == null ? 0 : m.indexOf('|') < 0 ? m.length() + 2 : m.substring(0, m.indexOf('|')).length() + 2;
    }

    /** Width of {@code text} in the level-select font, with the drawn marks; unknown characters vanish. */
    public int textWidth(String text) {
        if (menu == null) return 0;
        int w = 0;
        for (int i = 0; i < text.length(); i++) w += charWidth(text.charAt(i));
        return w;
    }

    /** Draws {@code text} in the level-select font (lowercase as capitals) with the missing marks. */
    public void text(SceneCanvas c, String text, int x, int y, Ink ink) {
        if (menu == null) return;
        int[] colours = ink(ink);
        int run = 0;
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
            // Edge first, then the letter colour, as the font's own glyphs are built.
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
        text(c, text, centreX - textWidth(text) / 2, y, ink);
    }

    /** Splits {@code text} into lines no wider than {@code width} in the level-select font, at spaces. */
    public java.util.List<String> wrap(String text, int width) {
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String trial = line.length() == 0 ? word : line + " " + word;
            if (line.length() > 0 && textWidth(trial) > width) {
                out.add(line.toString());
                line.setLength(0);
                line.append(word);
            } else {
                line.setLength(0);
                line.append(trial);
            }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    // ------------------------------------------------------------------ plates

    /**
     * A screen plate in the level select's own colours: a dark field edged top and bottom with the
     * menu's blue and its lighter line, sized by the caller to its contents.
     */
    public void plate(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(x, y, w, h, 0xC0000000);
        c.fill(x, y, w, 1, menuEdge);
        c.fill(x, y + 1, w, 1, menuBlue);
        c.fill(x, y + h - 2, w, 1, menuBlue);
        c.fill(x, y + h - 1, w, 1, menuEdge);
    }

    /** The level select's highlight bar behind a chosen row. */
    public void highlight(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(x, y, w, h, (0xA0 << 24) | (menuBlue & 0xFFFFFF));
    }

    public int menuBlue() { return menuBlue; }

    // ------------------------------------------------------------------ HUD labels

    public boolean labelsReady() { return labels != null; }

    public int labelsWidth(String text) { return labels == null ? 0 : labels.width(text); }

    /** The HUD's SCORE / TIME / RINGS letters in its own yellow (Pal_AIZ line 1). */
    public void label(SceneCanvas c, String text, int x, int y) {
        if (labels != null) labels.draw(c, text, x, y, 1, digitColours);
    }

    // ------------------------------------------------------------------ Sonic 2 title card

    /** Whether Sonic 2's own title-card letters can set {@code text}. */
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
