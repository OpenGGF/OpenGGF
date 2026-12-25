package eggsky.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.ui.NativeLettering;

/**
 * The game's lettering. With Sonic 3 &amp; Knuckles supplied, text uses that game's own fonts from
 * the ROM: the level-select font for everything small ({@link #draw}), recoloured to the caller's
 * colour with its native drop shadow, and the act title cards' letters for banners and the logo
 * ({@link #drawBig}), in the title card's own palette. Characters those fonts lack (punctuation,
 * and J, Q, W and X on title cards) fall back to a compact 5x7 font built in code, which is also
 * the whole font when no S3K ROM is supplied. Lower case is drawn as capitals.
 */
public final class Font {
    public static final int ADVANCE = 6;
    /** Native advance: the level-select font's 8x8 cells. */
    private static final int NATIVE_ADVANCE = 8;
    /** Pal_SonicTails (sonic3k.asm), palette line 0, which S3K title cards draw their letters with. */
    private static final int PAL_SONIC_TAILS = 0x0A8A3C;
    /** Level-select font palette indices: the letter face and its drop shadow. */
    private static final int MENU_FACE = 6;
    private static final int MENU_SHADOW = 1;
    public static final int HEIGHT = 7;
    private static final String CHARS =
            " ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,:;!?'\"-+/()%[]<>=*#&_$@^~|";
    private static final int CELL_W = 7;
    private static final int CELL_H = 9;
    private final SceneImage atlas;
    /** Plain glyphs without the outline (for big gradient text). */
    private final SceneImage bare;
    private NativeLettering menu;
    private NativeLettering title;
    private int[] titleColours;
    private SceneCanvas canvas;
    private boolean blockCanvas;

    /** Binds the active frame's canvas so text metrics can query SceneCanvas for non-ASCII scripts. */
    public void bind(SceneCanvas c) {
        this.canvas = c;
        this.blockCanvas = false;
    }

    /** Forces all subsequent draws until {@link #endBlock} to use SceneCanvas if {@code text} needs it. */
    public void beginBlock(String text) {
        this.blockCanvas = !ownFont(text);
    }

    /** Forces all subsequent draws until {@link #endBlock} to use SceneCanvas if any line needs it. */
    public void beginBlock(java.util.List<String> lines) {
        boolean own = true;
        if (lines != null) {
            for (String line : lines) {
                if (!ownFont(line)) {
                    own = false;
                    break;
                }
            }
        }
        this.blockCanvas = !own;
    }

    public void endBlock() {
        this.blockCanvas = false;
    }

    private boolean useOwn(String text) {
        return !blockCanvas && ownFont(text);
    }

    /** Text for the canvas: a line this font could draw is held to the script lettering of its block. */
    static String hosted(String text) {
        return ownFont(text) ? text + "\u2060" : text;
    }

    /** True when every character can be drawn by the ROM or built-in 5x7 bitmap font. */
    public static boolean ownFont(String text) {
        if (text == null || text.isEmpty()) {
            return true;
        }
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == ' ') {
                continue;
            }
            if (ch > 0x7E || CHARS.indexOf(Character.toUpperCase(ch)) <= 0) {
                return false;
            }
        }
        return true;
    }

    public Font() {
        int count = CHARS.length();
        int[] px = new int[count * CELL_W * CELL_H];
        int[] plain = new int[count * CELL_W * CELL_H];
        int w = count * CELL_W;
        for (int g = 0; g < count; g++) {
            int[] rows = glyph(CHARS.charAt(g));
            for (int y = 0; y < 7; y++) {
                for (int x = 0; x < 5; x++) {
                    if ((rows[y] >> (4 - x) & 1) != 0) {
                        int ox = g * CELL_W + x + 1;
                        int oy = y + 1;
                        for (int dy = -1; dy <= 1; dy++) {
                            for (int dx = -1; dx <= 1; dx++) {
                                int i = (oy + dy) * w + ox + dx;
                                if (px[i] == 0) {
                                    px[i] = 0xFF000000;
                                }
                            }
                        }
                    }
                }
            }
            for (int y = 0; y < 7; y++) {
                for (int x = 0; x < 5; x++) {
                    if ((rows[y] >> (4 - x) & 1) != 0) {
                        px[(y + 1) * w + g * CELL_W + x + 1] = 0xFFFFFFFF;
                        plain[(y + 1) * w + g * CELL_W + x + 1] = 0xFFFFFFFF;
                    }
                }
            }
        }
        atlas = new SceneImage(w, CELL_H, px);
        bare = new SceneImage(w, CELL_H, plain);
    }

    /** Switches to Sonic 3 &amp; Knuckles' own lettering when its ROM art is supplied. */
    public void useNative(SceneRomArt s3k) {
        if (s3k == null) {
            return;
        }
        menu = NativeLettering.load(s3k, NativeLettering.Face.MENU);
        title = NativeLettering.load(s3k, NativeLettering.Face.TITLE_CARD);
        if (title != null) {
            titleColours = s3k.palette(PAL_SONIC_TAILS, 16).clone();
            titleColours[0] = 0;
        }
    }

    public boolean isNative() {
        return menu != null;
    }

    /** Pixels {@code text} advances at scale 1. */
    public int width(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        if (!useOwn(text)) {
            return canvas != null ? canvas.textWidth(hosted(text)) : text.length() * NATIVE_ADVANCE;
        }
        return menu != null ? text.length() * NATIVE_ADVANCE - 1 : text.length() * ADVANCE - 1;
    }

    /** Glyph height at scale 1. */
    public int height() {
        return menu != null ? menu.height() : HEIGHT;
    }

    /** Glyph height for {@code text} (without extra inter-line spacing). */
    public int textHeight(String text) {
        if (!useOwn(text)) {
            return canvas != null ? Math.max(height(), canvas.textHeight(hosted(text))) : 12;
        }
        return height();
    }

    /** Line pitch (height + spacing) for {@code text}, honouring script height for non-ASCII scripts. */
    public int lineHeight(String text) {
        if (!useOwn(text)) {
            return canvas != null ? Math.max(height() + 2, canvas.textHeight(hosted(text)) + 2) : 14;
        }
        return height() + 2;
    }

    /** Line pitch for any of the given lines. */
    public int lineHeight(java.util.List<String> lines) {
        int h = height() + 2;
        for (String line : lines) {
            h = Math.max(h, lineHeight(line));
        }
        return h;
    }

    /**
     * The y at which {@code text} stands level with this font's own letters drawn at {@code y}: a taller
     * script carries empty rows above its letters.
     */
    public int level(String text, int y) {
        return useOwn(text) || canvas == null ? y : y - Math.max(0, (canvas.textHeight(hosted(text)) - 10) / 2);
    }

    /** The pitch of a list whose names look like {@code sample}, drawn {@link #level} so tall scripts pack closer. */
    public int rowHeight(String sample) {
        return Math.max(11, Math.min(18, lineHeight(sample)));
    }

    /** The pitch of running text drawn {@link #level}: tall scripts close up as far as their marks allow. */
    public int pitch(String text) {
        return Math.max(9, Math.min(17, lineHeight(text)));
    }

    /** {@link #draw} with the letters {@link #level} with this font's own at {@code y}. */
    public void drawLevel(SceneCanvas c, String text, int x, int y, int colour) {
        draw(c, text, x, level(text, y), colour);
    }

    /** {@link #right} with the letters {@link #level} with this font's own at {@code y}. */
    public void rightLevel(SceneCanvas c, String text, int rx, int y, int colour) {
        right(c, text, rx, level(text, y), colour);
    }

    /** Draws lines of running text in one lettering, {@link #pitch} apart; returns the y below them. */
    public int drawLines(SceneCanvas c, java.util.List<String> lines, int x, int y, int colour) {
        beginBlock(lines);
        for (String line : lines) {
            drawLevel(c, line, x, y, colour);
            y += pitch(line);
        }
        endBlock();
        return y;
    }

    /** How many characters fit in {@code pixels}. */
    public int chars(int pixels) {
        return Math.max(1, (pixels + 1) / (menu != null ? NATIVE_ADVANCE : ADVANCE));
    }

    /** How many characters fit where {@code oldChars} of the 5x7 font did. */
    public int fit(int oldChars) {
        return menu != null ? Math.max(1, oldChars * ADVANCE / NATIVE_ADVANCE) : oldChars;
    }

    /** The level-select font's sixteen colours for {@code colour}: the face, and a dark shadow. */
    private static int[] menuColours(int colour) {
        int[] cols = new int[16];
        int a = colour >>> 24;
        int r = (colour >> 16 & 0xFF) * 30 / 100;
        int gg = (colour >> 8 & 0xFF) * 30 / 100;
        int b = (colour & 0xFF) * 40 / 100 + 16;
        cols[MENU_FACE] = colour;
        cols[MENU_SHADOW] = a << 24 | Math.min(255, r) << 16 | Math.min(255, gg) << 8 | Math.min(255, b);
        return cols;
    }

    public void draw(SceneCanvas c, String text, int x, int y, int colour) {
        draw(c, text, x, y, colour, 1);
    }

    /** Text at {@code scale}, top-left at (x, y), outlined. */
    public void draw(SceneCanvas c, String text, float x, float y, int colour, float scale) {
        if (text == null || text.isEmpty()) {
            return;
        }
        this.canvas = c;
        if (!useOwn(text)) {
            int ix = Math.round(x);
            int iy = Math.round(y);
            int a = colour >>> 24;
            int shadow = (a << 24) | 0x060A18;
            c.text(hosted(text), ix + 1, iy + 1, shadow);
            c.text(hosted(text), ix, iy, colour);
            return;
        }
        SceneDraw style = SceneDraw.plain().withScale(scale).withTint(colour);
        if (menu != null) {
            int ns = Math.max(1, Math.min(8, Math.round(scale)));
            int[] cols = menuColours(colour);
            float cx = x;
            for (int i = 0; i < text.length(); i++) {
                char ch = Character.toUpperCase(text.charAt(i));
                if (ch != ' ' && menu.has(ch)) {
                    menu.draw(c, String.valueOf(ch), Math.round(cx), Math.round(y), ns, cols);
                } else {
                    int g = index(ch);
                    if (g > 0) {
                        // A character the native font lacks, centred in its 8x8 cell.
                        c.drawRegion(atlas, g * CELL_W, 0, CELL_W, CELL_H, cx, y, CELL_W * scale, CELL_H * scale, style);
                    }
                }
                cx += NATIVE_ADVANCE * scale;
            }
            return;
        }
        float cx = x;
        for (int i = 0; i < text.length(); i++) {
            int g = index(text.charAt(i));
            if (g > 0) {
                c.drawRegion(atlas, g * CELL_W, 0, CELL_W, CELL_H, cx - scale, y - scale, CELL_W * scale,
                        CELL_H * scale, style);
            }
            cx += ADVANCE * scale;
        }
    }

    public void centre(SceneCanvas c, String text, int cx, int y, int colour) {
        draw(c, text, cx - width(text) / 2, y, colour, 1);
    }

    public void right(SceneCanvas c, String text, int rx, int y, int colour) {
        draw(c, text, rx - width(text), y, colour, 1);
    }

    /**
     * Big banner text centred on {@code cx}: a dark drop shadow, then the glyphs in a vertical
     * gradient from {@code top} to {@code bottom}, drawn as horizontal slices.
     */
    public void drawBig(SceneCanvas c, String text, float cx, float y, int scale, int top, int bottom, int alpha) {
        if (text == null || text.isEmpty()) {
            return;
        }
        this.canvas = c;
        if (!ownFont(text)) {
            int w = width(text);
            int ix = Math.round(cx - w / 2f);
            int iy = Math.round(y);
            int col = (alpha << 24) | (eggsky.core.Colour.lerp(top, bottom, 0.45f) & 0xFFFFFF);
            int shadow = (alpha << 24) | 0x080418;
            c.text(text, ix + 1, iy + 1, shadow);
            c.text(text, ix, iy, col);
            return;
        }
        if (title != null && drawTitleCard(c, text, cx, y, scale, alpha)) {
            return;
        }
        float w = (text == null || text.isEmpty() ? 0 : text.length() * ADVANCE - 1) * scale;
        float x0 = cx - w / 2;
        int dark = (alpha << 24) | 0x080418;
        // Large text is drawn bold: each glyph twice, a fraction of a pixel apart.
        float bold = scale >= 4 ? scale * 0.4f : 0;
        float drop = Math.max(1, scale / 3f);
        for (int pass = 0; pass < 3; pass++) {
            float cxp = x0;
            for (int i = 0; i < text.length(); i++) {
                int g = index(text.charAt(i));
                if (g > 0) {
                    if (pass == 0) {
                        // Drop shadow.
                        c.drawRegion(bare, g * CELL_W + 1, 1, 5, 7, cxp + drop, y + drop, 5 * scale + bold, 7 * scale,
                                SceneDraw.plain().withTint(dark));
                    } else if (pass == 1) {
                        // A one-pixel outline all round.
                        for (int k = 0; k < 4; k++) {
                            float ox = k == 0 ? -1 : k == 1 ? 1 : 0;
                            float oy = k == 2 ? -1 : k == 3 ? 1 : 0;
                            c.drawRegion(bare, g * CELL_W + 1, 1, 5, 7, cxp + ox, y + oy, 5 * scale + bold, 7 * scale,
                                    SceneDraw.plain().withTint(dark));
                        }
                    } else {
                        for (int row = 0; row < 7; row++) {
                            int colour = eggsky.core.Colour.lerp(top, bottom, row / 6f);
                            colour = (alpha << 24) | (colour & 0xFFFFFF);
                            SceneDraw st = SceneDraw.plain().withTint(colour);
                            c.drawRegion(bare, g * CELL_W + 1, 1 + row, 5, 1, cxp, y + row * scale, 5 * scale, scale, st);
                            if (bold > 0) {
                                c.drawRegion(bare, g * CELL_W + 1, 1 + row, 5, 1, cxp + bold, y + row * scale, 5 * scale,
                                        scale, st);
                            }
                        }
                        // A highlight line along the top of each glyph's first row.
                        if (scale >= 3) {
                            c.drawRegion(bare, g * CELL_W + 1, 1, 5, 1, cxp, y, 5 * scale + bold, Math.max(1, scale / 3f),
                                    SceneDraw.plain().withTint((alpha << 24) | 0xFFFFFF));
                        }
                    }
                }
                cxp += ADVANCE * scale;
            }
        }
    }

    /** Width of {@link #drawBig} text at {@code scale}. */
    public int bigWidth(String text, int scale) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        if (!ownFont(text)) {
            return width(text);
        }
        int w = titleWidth(text);
        return w >= 0 ? w * Math.max(1, scale / 2) : (text.length() * ADVANCE - 1) * scale;
    }

    /** Height of {@link #drawBig} text at {@code scale}. */
    public int bigHeight(String text, int scale) {
        if (text == null || text.isEmpty()) {
            return HEIGHT * scale;
        }
        if (!ownFont(text)) {
            return canvas != null ? canvas.textHeight(text) : 14;
        }
        return titleWidth(text) >= 0 ? title.height() * Math.max(1, scale / 2) : HEIGHT * scale;
    }

    /** Pixels {@code text} spans in title-card letters at scale 1, or -1 if the face lacks a letter. */
    public int titleWidth(String text) {
        if (title == null || !ownFont(text)) {
            return -1;
        }
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch != ' ' && ch != '\'' && !title.has(ch)) {
                return -1;
            }
        }
        return title.width(text.replace("'", ""))
                + (text.indexOf('\'') >= 0 ? 6 : 0);
    }

    /**
     * Title-card letters centred on {@code cx}, at half size for {@code scale} 1-2 and full size
     * above. The card face has no apostrophe, so one is drawn in the letters' own white and shade.
     */
    private boolean drawTitleCard(SceneCanvas c, String text, float cx, float y, int scale, int alpha) {
        int w = titleWidth(text);
        if (w < 0) {
            return false;
        }
        int s = Math.max(1, scale / 2);
        int[] cols = titleColours;
        if (alpha < 255) {
            cols = cols.clone();
            for (int i = 1; i < 16; i++) {
                cols[i] = alpha << 24 | (cols[i] & 0xFFFFFF);
            }
        }
        int x = Math.round(cx - w * s / 2f);
        int yy = Math.round(y);
        // The card's shadow band: one continuous strip under the lower two tiles, as the act card
        // lays its name over it, with a cell of band either side.
        c.fill(x - 8 * s, yy + 8 * s, (w + 16) * s, 16 * s, cols[15]);
        int quote = text.indexOf('\'');
        if (quote < 0) {
            title.draw(c, text, x, yy, s, cols);
            return true;
        }
        String before = text.substring(0, quote);
        String after = text.substring(quote + 1);
        title.draw(c, before, x, yy, s, cols);
        int qx = x + title.width(before) * s + s;
        c.fill(qx, yy, 2 * s, 5 * s, cols[1]);
        c.fill(qx + 2 * s, yy, s, 5 * s, cols[15]);
        c.fill(qx, yy + 5 * s, s, 2 * s, cols[1]);
        title.draw(c, after, qx + 5 * s, yy, s, cols);
        return true;
    }

    private static int index(char ch) {
        char u = Character.toUpperCase(ch);
        int i = CHARS.indexOf(u);
        return Math.max(0, i);
    }

    /** Seven rows of five bits. */
    private static int[] glyph(char ch) {
        String s = switch (ch) {
            case 'A' -> "01110 10001 10001 11111 10001 10001 10001";
            case 'B' -> "11110 10001 10001 11110 10001 10001 11110";
            case 'C' -> "01110 10001 10000 10000 10000 10001 01110";
            case 'D' -> "11110 10001 10001 10001 10001 10001 11110";
            case 'E' -> "11111 10000 10000 11110 10000 10000 11111";
            case 'F' -> "11111 10000 10000 11110 10000 10000 10000";
            case 'G' -> "01110 10001 10000 10111 10001 10001 01111";
            case 'H' -> "10001 10001 10001 11111 10001 10001 10001";
            case 'I' -> "01110 00100 00100 00100 00100 00100 01110";
            case 'J' -> "00111 00010 00010 00010 00010 10010 01100";
            case 'K' -> "10001 10010 10100 11000 10100 10010 10001";
            case 'L' -> "10000 10000 10000 10000 10000 10000 11111";
            case 'M' -> "10001 11011 10101 10101 10001 10001 10001";
            case 'N' -> "10001 10001 11001 10101 10011 10001 10001";
            case 'O' -> "01110 10001 10001 10001 10001 10001 01110";
            case 'P' -> "11110 10001 10001 11110 10000 10000 10000";
            case 'Q' -> "01110 10001 10001 10001 10101 10010 01101";
            case 'R' -> "11110 10001 10001 11110 10100 10010 10001";
            case 'S' -> "01111 10000 10000 01110 00001 00001 11110";
            case 'T' -> "11111 00100 00100 00100 00100 00100 00100";
            case 'U' -> "10001 10001 10001 10001 10001 10001 01110";
            case 'V' -> "10001 10001 10001 10001 10001 01010 00100";
            case 'W' -> "10001 10001 10001 10101 10101 10101 01010";
            case 'X' -> "10001 10001 01010 00100 01010 10001 10001";
            case 'Y' -> "10001 10001 10001 01010 00100 00100 00100";
            case 'Z' -> "11111 00001 00010 00100 01000 10000 11111";
            case '0' -> "01110 10001 10011 10101 11001 10001 01110";
            case '1' -> "00100 01100 00100 00100 00100 00100 01110";
            case '2' -> "01110 10001 00001 00010 00100 01000 11111";
            case '3' -> "11111 00010 00100 00010 00001 10001 01110";
            case '4' -> "00010 00110 01010 10010 11111 00010 00010";
            case '5' -> "11111 10000 11110 00001 00001 10001 01110";
            case '6' -> "00110 01000 10000 11110 10001 10001 01110";
            case '7' -> "11111 00001 00010 00100 01000 01000 01000";
            case '8' -> "01110 10001 10001 01110 10001 10001 01110";
            case '9' -> "01110 10001 10001 01111 00001 00010 01100";
            case '.' -> "00000 00000 00000 00000 00000 01100 01100";
            case ',' -> "00000 00000 00000 00000 01100 00100 01000";
            case ':' -> "00000 01100 01100 00000 01100 01100 00000";
            case ';' -> "00000 01100 01100 00000 01100 00100 01000";
            case '!' -> "00100 00100 00100 00100 00100 00000 00100";
            case '?' -> "01110 10001 00001 00010 00100 00000 00100";
            case '\'' -> "00100 00100 01000 00000 00000 00000 00000";
            case '"' -> "01010 01010 10100 00000 00000 00000 00000";
            case '-' -> "00000 00000 00000 11111 00000 00000 00000";
            case '+' -> "00000 00100 00100 11111 00100 00100 00000";
            case '/' -> "00001 00010 00010 00100 01000 01000 10000";
            case '(' -> "00010 00100 01000 01000 01000 00100 00010";
            case ')' -> "01000 00100 00010 00010 00010 00100 01000";
            case '%' -> "11000 11001 00010 00100 01000 10011 00011";
            case '[' -> "01110 01000 01000 01000 01000 01000 01110";
            case ']' -> "01110 00010 00010 00010 00010 00010 01110";
            case '<' -> "00010 00100 01000 10000 01000 00100 00010";
            case '>' -> "01000 00100 00010 00001 00010 00100 01000";
            case '=' -> "00000 00000 11111 00000 11111 00000 00000";
            case '*' -> "00000 10101 01110 11111 01110 10101 00000";
            case '#' -> "01010 01010 11111 01010 11111 01010 01010";
            case '&' -> "01100 10010 10100 01000 10101 10010 01101";
            case '_' -> "00000 00000 00000 00000 00000 00000 11111";
            case '$' -> "00100 01111 10100 01110 00101 11110 00100";
            case '@' -> "01110 10001 10111 10101 10111 10000 01111";
            case '^' -> "00100 01010 10001 00000 00000 00000 00000";
            case '~' -> "00000 00000 01000 10101 00010 00000 00000";
            case '|' -> "00100 00100 00100 00100 00100 00100 00100";
            default -> "00000 00000 00000 00000 00000 00000 00000";
        };
        String[] parts = s.split(" ");
        int[] rows = new int[7];
        for (int i = 0; i < 7; i++) {
            rows[i] = Integer.parseInt(parts[i], 2);
        }
        return rows;
    }
}
