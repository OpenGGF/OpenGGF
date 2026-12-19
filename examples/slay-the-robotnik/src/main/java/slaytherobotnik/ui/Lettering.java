package slaytherobotnik.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.ui.NativeLettering;
import com.openggf.mods.ui.NativeLettering.Face;

/**
 * Sonic 3 &amp; Knuckles' own lettering for the mod's headings, HUD and menu labels, decoded from
 * the player's ROM through {@link NativeLettering}:
 * <ul>
 * <li>the act title card's letters for headings and turn banners, in {@code Pal_SonicTails} line 0
 * (the line every title-card piece selects);</li>
 * <li>the HUD's yellow labels and counter digits, in {@code Pal_AIZ} line 1 (Map_HUD's line);</li>
 * <li>the level-select font for short labels, in {@code Pal_S2Menu}: line 0 for plain rows, line 3
 * for the highlighted row, as the level select shows them.</li>
 * </ul>
 * The title card has no J, Q, W or X, and the menu font only capitals, digits and {@code * : .};
 * callers check {@link #titleFits} or {@link #menuFits} and fall back to the small font.
 */
public final class Lettering {
    /** Menu-font colourings. */
    public enum Tone { WHITE, YELLOW, GREY, RED, GREEN }

    private static final int PAL_SONIC_TAILS = 0x0A8A3C; // Pal_SonicTails line 0
    private static final int PAL_AIZ = 0x0A8B7C;         // Pal_AIZ, from line 1
    private static final int PAL_S2_MENU = 0x0A8A7C;     // Pal_S2Menu, the level select's four lines

    /** Title-card letter height (two tiles of letter over a tile of shadow band). */
    public static final int TITLE_H = 24;
    /** HUD label and digit height. */
    public static final int HUD_H = 16;
    /** Menu-font cell. */
    public static final int CELL = 8;

    private final NativeLettering title;
    private final NativeLettering hudLabels;
    private final NativeLettering hudDigits;
    private final NativeLettering menu;
    private final int[] titleColours;
    private final int[] hudColours;
    private final int[][] menuColours = new int[Tone.values().length][];

    /** Decodes every face from {@code rom}; faces the ROM cannot supply stay null. */
    public Lettering(SceneRomArt rom) {
        title = rom == null ? null : NativeLettering.load(rom, Face.TITLE_CARD);
        hudLabels = rom == null ? null : NativeLettering.load(rom, Face.HUD_LABELS);
        hudDigits = rom == null ? null : NativeLettering.load(rom, Face.HUD_DIGITS);
        menu = rom == null ? null : NativeLettering.load(rom, Face.MENU);
        titleColours = rom == null ? new int[16] : rom.palette(PAL_SONIC_TAILS, 16);
        hudColours = rom == null ? new int[16] : rom.palette(PAL_AIZ, 16);
        int[] plain = rom == null ? new int[16] : rom.palette(PAL_S2_MENU, 16);
        int[] lit = rom == null ? new int[16] : rom.palette(PAL_S2_MENU + 3 * 32, 16);
        // The font draws 6 for the letter, 7 for its shading and 1 for the drop shadow.
        menuColours[Tone.WHITE.ordinal()] = menuLine(plain[6], plain[7], plain[1]);
        menuColours[Tone.YELLOW.ordinal()] = menuLine(lit[6], Colors.mix(lit[6], Colors.BLACK, 0.3f), plain[1]);
        menuColours[Tone.GREY.ordinal()] = menuLine(plain[8], plain[9], plain[1]);
        menuColours[Tone.RED.ordinal()] = menuLine(plain[12], plain[13], plain[1]);
        menuColours[Tone.GREEN.ordinal()] = menuLine(0xFF6CFC48, 0xFF24B424, plain[1]);
    }

    private static int[] menuLine(int body, int shade, int shadow) {
        int[] c = new int[16];
        c[6] = body;
        c[7] = shade;
        c[1] = shadow;
        return c;
    }

    public boolean ready() {
        return title != null && hudLabels != null && hudDigits != null && menu != null;
    }

    // ------------------------------------------------------------------ title card

    /** Whether every letter of {@code text} is on some act title card. */
    public boolean titleFits(String text) {
        if (title == null) return false;
        for (int i = 0; i < text.length(); i++) {
            if (!title.has(text.charAt(i))) return false;
        }
        return true;
    }

    public int titleWidth(String text) {
        return title == null ? 0 : title.width(text);
    }

    /** Draws title-card letters with their shadow band, faded by {@code alpha}. */
    public void title(SceneCanvas c, String text, int x, int y, float alpha) {
        if (title != null) title.draw(c, text, x, y, 1, faded(titleColours, alpha));
    }

    // ------------------------------------------------------------------ HUD

    public int hudLabelWidth(String text) {
        return hudLabels == null ? 0 : hudLabels.width(text);
    }

    public int hudDigitsWidth(String text) {
        return hudDigits == null ? 0 : hudDigits.width(text);
    }

    /** Draws HUD labels (only the letters of SCORE, TIME and RINGS exist). */
    public void hudLabel(SceneCanvas c, String text, int x, int y) {
        if (hudLabels != null) hudLabels.draw(c, text, x, y, 1, hudColours);
    }

    /** Draws HUD counter digits; {@code flash} recolours the digit body red, as the ring count does at zero. */
    public void hudDigits(SceneCanvas c, String text, int x, int y, boolean flash) {
        if (hudDigits == null) return;
        int[] colours = hudColours;
        if (flash) {
            colours = hudColours.clone();
            colours[1] = hudColours[9];
        }
        hudDigits.draw(c, text, x, y, 1, colours);
    }

    // ------------------------------------------------------------------ menu font

    /** Whether the menu font has every character of {@code text} (it draws lowercase as capitals). */
    public boolean menuFits(String text) {
        if (menu == null) return false;
        for (int i = 0; i < text.length(); i++) {
            if (!menu.has(text.charAt(i))) return false;
        }
        return true;
    }

    public int menuWidth(String text) {
        return menu == null ? 0 : menu.width(text);
    }

    public void menu(SceneCanvas c, String text, int x, int y, Tone tone) {
        menu(c, text, x, y, tone, 1f);
    }

    public void menu(SceneCanvas c, String text, int x, int y, Tone tone, float alpha) {
        if (menu != null) menu.draw(c, text, x, y, 1, faded(menuColours[tone.ordinal()], alpha));
    }

    private static int[] faded(int[] colours, float alpha) {
        if (alpha >= 1f) return colours;
        int[] out = new int[colours.length];
        for (int i = 0; i < colours.length; i++) {
            out[i] = colours[i] == 0 ? 0 : Colors.alpha(colours[i], alpha * ((colours[i] >>> 24) / 255f));
        }
        return out;
    }
}
