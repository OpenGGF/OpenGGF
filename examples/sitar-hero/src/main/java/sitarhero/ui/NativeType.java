package sitarhero.ui;

import com.openggf.mods.scene.SceneArt;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneClip;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.ui.NativeLettering;
import com.openggf.mods.ui.NativeLettering.Face;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;
import java.util.Locale;
import java.util.Optional;

/**
 * The running game's own lettering, decoded from the player's ROM through
 * {@link NativeLettering#load(SceneRomArt, Face)}: the menu font for every ASCII line of text,
 * the title-card letters for ASCII headings and the HUD's labels and counter digits for the
 * score. Any string containing characters the ROM face lacks (accented Latin, Cyrillic, CJK,
 * Arabic, Devanagari, Bengali, Thai, Urdu) falls back cleanly to the host {@link SceneCanvas}.
 */
public final class NativeType {
    /** Palette indices the ROM lettering uses: 1 shadow, 6 face, 7 and 8 shading; 12 the HUD label face. */
    private static final int SHADOW = 1, FACE = 6, LIGHT = 7, DEEP = 8, LABEL = 12;
    /** Marks a styled {@code text} call: then a face letter, a scale digit, the text. */
    static final char STYLE = '\u0001';
    /** {@code textWidth} of {@link #PROBE} on a native canvas. */
    static final int NATIVE = Integer.MIN_VALUE + 7;
    static final String PROBE = STYLE + "?";

    private final NativeLettering menu, card, digits, labels;
    private final int[] line;
    /** The game's own colours, from its player palette line. */
    public final int white, grey, red, yellow;

    private NativeType(NativeLettering menu, NativeLettering card, NativeLettering digits, NativeLettering labels,
                       int[] line) {
        this.menu = menu; this.card = card; this.digits = digits; this.labels = labels; this.line = line;
        white = line[FACE]; grey = line[LIGHT]; red = line[12];
        // The HUD labels' yellow: palette entry $0EE, which the player line does not carry.
        yellow = 0xFF000000 | (white & 0xFF0000) | (white & 0xFF00);
    }

    public static NativeType load(SceneArt art) { return load(art.rom()); }

    private static NativeType load(SceneRomArt rom) {
        if (rom == null || !rom.gameId().equals("s2")) return null;
        NativeLettering menu = NativeLettering.load(rom, Face.MENU), card = NativeLettering.load(rom, Face.TITLE_CARD),
                digits = NativeLettering.load(rom, Face.HUD_DIGITS), labels = NativeLettering.load(rom, Face.HUD_LABELS);
        int[] line = rom.characterPalette("sonic");
        if (menu == null || card == null || digits == null || labels == null || line == null || line.length < 16) return null;
        return new NativeType(menu, card, digits, labels, line.clone());
    }

    /** {@code canvas}, drawing this lettering for its {@code text} calls. */
    public SceneCanvas wrap(SceneCanvas canvas) { return new Canvas(canvas); }

    /** Whether {@code c} (or the canvas it transforms) draws native lettering. */
    static boolean isNative(SceneCanvas c) { return c.textWidth(PROBE) == NATIVE; }

    private static final String ATLAS_EXTRA = "\u00A3\u20AC\u00A9\u00AE\u00B0\u00BF\u00A1\u00AB\u00BB"
            + "\u2018\u2019\u201C\u201D\u00AC\u00D7\u00F7\u00BD\u00BE\u0394\u263A";

    /**
     * Marks an ASCII/atlas-only line so host {@link SceneCanvas#text} shapes it with the host
     * font rather than switching back to the fixed-cell atlas mid-block.
     */
    static String hostText(String text) {
        if (text == null || text.isEmpty()) return "";
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch > 126 && ATLAS_EXTRA.indexOf(ch) < 0) return text;
        }
        return text + "\u2060";
    }

    /** {@code text} in {@link NameFont}'s narrow letters, which {@link SitarUi} draws on any canvas. */
    static String narrowed(String text) { return styled('N', 1, text); }
    static boolean narrow(String text) { return text.length() > 3 && text.charAt(0) == STYLE && text.charAt(1) == 'N'; }
    /** The words of a {@link #narrowed} line. */
    static String words(String narrowed) { return narrowed.substring(3); }

    /** Narrow letters on the baseline the usual ones would have, {@code top} rows from the line box's top. */
    static void drawNarrow(SceneCanvas target, String words, int x, int top, int colour, int shadow) {
        NameFont.glyphs(words, x + 1, top + 1, (rx, ry, w, h) -> target.fill(rx, ry, w, h, shadow));
        NameFont.glyphs(words, x, top, (rx, ry, w, h) -> target.fill(rx, ry, w, h, colour));
    }

    /** A styled text string: {@code face} is M(enu), T(itle card), D(igits), L(abels), H(ost) or N(arrow). */
    static String styled(char face, int scale, String text) {
        return STYLE + "" + face + (char) ('0' + Math.max(1, Math.min(8, scale))) + text;
    }

    /** True when every character is plain ASCII that the ROM menu font can represent. */
    static boolean asciiMenu(String text) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c > 126) return false;
        }
        return true;
    }

    /** True when the given ROM face covers every character in {@code text}. */
    private boolean canDraw(char face, String text) {
        if (face == 'H') return false;
        if (text == null || text.isEmpty()) return true;
        if (face == 'M') return asciiMenu(text);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c > 126) return false;
            char upper = Character.toUpperCase(c);
            boolean ok = switch (face) {
                case 'T' -> (upper >= 'A' && upper <= 'Z') || upper == ' ' || upper == '!';
                case 'D' -> (upper >= '0' && upper <= '9') || upper == ':' || upper == ' ';
                case 'L' -> "SCORETIMNG ".indexOf(upper) >= 0;
                default -> true;
            };
            if (!ok) return false;
        }
        return true;
    }

    /**
     * The menu font's charset is A-Z, 0-9 and {@code * : .}: a semicolon ends a clause with a
     * full stop, a percent sign is spelt out, and other signs become spaces or go. Only the slash
     * between two numbers stays, which {@link #slashes} draws.
     */
    static String menuText(String text) {
        if (!asciiMenu(text)) return text;
        String t = text.toUpperCase(Locale.ROOT);
        var out = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == ' ' || c == '*' || c == ':' || c == '.') out.append(c);
            else if (c == '/' && divides(t, i)) out.append(c);
            else if (c == '/' || c == '-' || c == '_' || c == ',') out.append(' ');
            else if (c == ';') out.append('.');
            else if (c == '%') out.append(" PERCENT");
        }
        return out.toString().replaceAll(" {3,}", "  ").strip();
    }

    /** Whether the slash at {@code i} stands between two numbers: in "0/2", or in a line that is just "1 / 14". */
    private static boolean divides(String text, int i) {
        return i > 0 && i + 1 < text.length() && Character.isDigit(text.charAt(i - 1)) && Character.isDigit(text.charAt(i + 1))
                || text.matches("\\d+ / \\d+");
    }

    /** Draws the slashes of a menu-font line, which the ROM's font has no letter for. */
    private void slashes(SceneCanvas target, String words, int x, int y, int scale, int[] colours) {
        for (int i = words.indexOf('/'); i >= 0; i = words.indexOf('/', i + 1)) {
            int left = x + menu.width(words.substring(0, i)) * scale;
            for (int row = 0; row < 7; row++) for (int shadow = 1; shadow >= 0; shadow--)
                target.fill(left + (5 - row * 5 / 7 + shadow) * scale, y + row * scale, (2 - shadow) * scale, scale,
                        colours[shadow == 1 ? SHADOW : FACE]);
        }
    }

    private NativeLettering face(char face) {
        return switch (face) { case 'T' -> card; case 'D' -> digits; case 'L' -> labels; default -> menu; };
    }

    /** Title cards and HUD faces keep their own glyph sets; the menu font takes the rest. */
    private static String filter(char face, String text) {
        String t = text.toUpperCase(Locale.ROOT);
        var out = new StringBuilder();
        for (char c : t.toCharArray()) {
            boolean keep = switch (face) {
                case 'T' -> c >= 'A' && c <= 'Z' || c == ' ';
                case 'D' -> c >= '0' && c <= '9' || c == ':' || c == ' ';
                case 'L' -> "SCORETIMNG ".indexOf(c) >= 0;
                default -> true;
            };
            if (keep) out.append(c);
        }
        return face == 'M' ? menuText(out.toString()) : out.toString();
    }

    int width(char face, int scale, String text) { return face(face).width(filter(face, text)) * scale; }

    /** Sixteen colours with {@code body} as the face: the game's shadow, shading derived from it. */
    private int[] colours(char face, int body) {
        int alpha = body >>> 24;
        body = alpha << 24 | gameColour(body) & 0xFFFFFF;
        int[] c = new int[16];
        int shadow = line[SHADOW] == 0 ? 0xFF000000 : line[SHADOW];
        boolean white = (body & 0xFFFFFF) == (this.white & 0xFFFFFF);
        c[SHADOW] = shadow;
        c[FACE] = body | 0xFF000000;
        c[LIGHT] = white ? line[LIGHT] : body | 0xFF000000;
        c[DEEP] = white ? line[DEEP] : darken(body);
        c[LABEL] = body | 0xFF000000;
        if (alpha < 255) for (int i = 1; i < 16; i++) if (c[i] != 0) c[i] = alpha << 24 | c[i] & 0xFFFFFF;
        return c;
    }

    /** The mod's text colours as the game's own: white, yellow, grey and red. */
    int gameColour(int argb) {
        return switch (argb & 0xFFFFFF) {
            case SitarUi.CREAM & 0xFFFFFF, 0xFFFFFF -> white;
            case SitarUi.GOLD & 0xFFFFFF -> yellow;
            case SitarUi.DIM & 0xFFFFFF -> grey;
            case SitarUi.CYAN & 0xFFFFFF -> white;
            case SitarUi.RED & 0xFFFFFF -> red;
            case SitarUi.INK & 0xFFFFFF -> 0xFF000000;
            default -> argb;
        };
    }

    static int darken(int argb) {
        int r = (argb >> 16 & 0xFF) * 2 / 3, g = (argb >> 8 & 0xFF) * 2 / 3, b = (argb & 0xFF) * 2 / 3;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Draws a styled or plain string, falling back to host canvas text for non-ROM characters. */
    void draw(SceneCanvas target, String text, int x, int y, int argb) {
        char face = 'M';
        int scale = 1;
        String raw = text;
        if (!text.isEmpty() && text.charAt(0) == STYLE && text.length() >= 3) {
            face = text.charAt(1); scale = text.charAt(2) - '0'; raw = text.substring(3);
        }
        if (argb >>> 24 == 0) return;
        if (face == 'N') {
            int alpha = argb & 0xFF000000;
            drawNarrow(target, raw, x, y - (asciiMenu(raw) ? 3 : 1), alpha | gameColour(argb) & 0xFFFFFF, alpha);
            return;
        }
        if (!canDraw(face, raw)) {
            int alpha = argb & 0xFF000000;
            String shaped = face == 'H' ? hostText(raw) : raw;
            target.text(shaped, x, y, alpha | (gameColour(argb) & 0xFFFFFF));
            return;
        }
        PixelCanvas pixels = new PixelCanvas() {
            @Override public int width() { return target.width(); }
            @Override public int height() { return target.height(); }
            @Override public void fill(int fx, int fy, int w, int h, int colour) { target.fill(fx, fy, w, h, colour); }
        };
        String words = filter(face, raw);
        int[] colours = colours(face, argb);
        face(face).draw(pixels, words, x, y, scale, colours);
        if (face == 'M') slashes(target, words, x, y, scale, colours);
    }

    int measure(SceneCanvas target, String text) {
        if (text.equals(PROBE)) return NATIVE;
        if (!text.isEmpty() && text.charAt(0) == STYLE && text.length() >= 3) {
            char face = text.charAt(1);
            int scale = text.charAt(2) - '0';
            String raw = text.substring(3);
            if (face == 'N') return NameFont.width(raw);
            return canDraw(face, raw) ? width(face, scale, raw) : target.textWidth(face == 'H' ? hostText(raw) : raw);
        }
        return canDraw('M', text) ? menu.width(menuText(text)) : target.textWidth(text);
    }

    int height(SceneCanvas target, String text) {
        if (!text.isEmpty() && text.charAt(0) == STYLE && text.length() >= 3) {
            char face = text.charAt(1);
            int scale = text.charAt(2) - '0';
            String raw = text.substring(3);
            if (face == 'N') return height(target, raw);
            return canDraw(face, raw) ? (face == 'M' ? 8 : 16) * scale : target.textHeight(face == 'H' ? hostText(raw) : raw);
        }
        return canDraw('M', text) ? 8 : target.textHeight(text);
    }

    /** A canvas that draws this lettering for {@code text}; everything else passes through. */
    private final class Canvas implements SceneCanvas {
        private final SceneCanvas target;
        Canvas(SceneCanvas target) { this.target = target; }
        @Override public int width() { return target.width(); }
        @Override public int height() { return target.height(); }
        @Override public void clear(int rgb) { target.clear(rgb); }
        @Override public void fill(int x, int y, int w, int h, int argb) { target.fill(x, y, w, h, argb); }
        @Override public void draw(SceneImage image, float x, float y) { target.draw(image, x, y); }
        @Override public void draw(SceneImage image, float x, float y, SceneDraw style) { target.draw(image, x, y, style); }
        @Override public void draw(SceneSprite sprite, float x, float y, SceneDraw style) { target.draw(sprite, x, y, style); }
        @Override public void drawRegion(SceneImage image, int sx, int sy, int sw, int sh, float dx, float dy,
                                         float dw, float dh, SceneDraw style) {
            target.drawRegion(image, sx, sy, sw, sh, dx, dy, dw, dh, style);
        }
        @Override public void text(String text, int x, int y, int argb) { NativeType.this.draw(target, text, x, y, argb); }
        @Override public int textWidth(String text) { return measure(target, text); }
        @Override public int textHeight(String text) { return NativeType.this.height(target, text); }
        @Override public void clip(int x, int y, int w, int h) { target.clip(x, y, w, h); }
        @Override public void unclip() { target.unclip(); }
        @Override public Optional<SceneClip> clipBounds() { return target.clipBounds(); }
    }
}
