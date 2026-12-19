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

    private final NativeLettering title;
    private final NativeLettering digits;
    private final NativeLettering menu;
    private final int[] titleColours;
    private final int[] digitColours;
    private final int[] menuWhite;
    private final int[] menuYellow;

    public Lettering(SceneRomArt rom) {
        title = load(rom, Face.TITLE_CARD);
        digits = load(rom, Face.HUD_DIGITS);
        menu = load(rom, Face.MENU);
        titleColours = rom == null ? new int[16] : rom.palette(PAL_SONIC_TAILS, 16);
        digitColours = rom == null ? new int[16] : rom.palette(PAL_AIZ_LINE_1, 16);
        int[] plain = rom == null ? new int[16] : rom.palette(PAL_S2_MENU, 16);
        int[] lit = rom == null ? new int[16] : rom.palette(PAL_S2_MENU + 3 * 32, 16);
        // The level-select font draws 6 for the letter, 7 for its shading and 1 for its shadow.
        menuWhite = menuLine(plain[6], plain[7], plain[1]);
        menuYellow = menuLine(lit[6], lit[7], plain[1]);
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
}
