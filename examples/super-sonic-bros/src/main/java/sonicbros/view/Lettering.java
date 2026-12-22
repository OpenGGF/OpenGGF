package sonicbros.view;

import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.ui.NativeLettering;
import com.openggf.mods.ui.PixelCanvas;
import java.util.Locale;

/**
 * Sonic 3 &amp; Knuckles' own lettering for every word the mod draws, decoded from the player's
 * ROM through {@link NativeLettering}: the level-select font for small text, the title-card
 * letters (thin strokes; their dark band is left out) for headings, and the HUD's
 * counter digits for numbers. Glyphs keep the ROM's palette indices and take the colours of
 * Sonic's palette line, as the game draws its title cards.
 *
 * <p>The game ships no lowercase, and its cards spell only zone names, so a few marks are made
 * here from its own glyphs: a W from two overlapping Vs and a ! from the I with a gap cut into
 * it. Small-font punctuation the level select lacks ({@code < > - + ! ? % / ( ) , '}) and the
 * HUD's percent sign are drawn in the same palette roles as the glyphs beside them.
 */
final class Lettering {
    private static final int PAL_SONIC_TAILS = 0x0A8A3C; // Pal_SonicTails, line 0

    // Palette roles in the decoded art.
    // Menu font: 6 face, 7 lit edge, 1 outline.  Title card: 1 stroke, C/D shading, F band.
    // HUD digits: 1 face, F shadow.
    private static final int M_FACE = 6, M_EDGE = 7, M_LINE = 1;
    private static final int C_STROKE = 1, C_LIGHT = 12, C_MID = 13, C_BAND = 15;

    final NativeLettering menu, card, digits;
    private final int[] sonicLine;

    private Lettering(NativeLettering menu, NativeLettering card, NativeLettering digits, int[] sonicLine) {
        this.menu = menu;
        this.card = card;
        this.digits = digits;
        this.sonicLine = sonicLine;
    }

    /** The game's lettering, or null when this ROM's game has none. */
    static Lettering load(SceneRomArt rom) {
        if (rom == null) return null;
        NativeLettering menu = NativeLettering.load(rom, NativeLettering.Face.MENU);
        NativeLettering card = NativeLettering.load(rom, NativeLettering.Face.TITLE_CARD);
        NativeLettering digits = NativeLettering.load(rom, NativeLettering.Face.HUD_DIGITS);
        if (menu == null || card == null || digits == null) return null;
        return new Lettering(menu, card, digits, rom.palette(PAL_SONIC_TAILS, 16));
    }

    // ------------------------------------------------------------------ small text

    static final int CELL = 8;

    /** True when every character in {@code text} can be drawn by the ROM level-select font. */
    boolean coversSmall(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 128) return false;
            if (c == ' ') continue;
            char u = Character.toUpperCase(c);
            if (!menu.has(u) && mark(u) == null) return false;
        }
        return true;
    }

    /** True when every character in {@code text} can be drawn by the ROM title-card / HUD-digit faces. */
    boolean coversDisplay(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 128) return false;
            if (c == ' ' || isDigit(c)) continue;
            char u = Character.toUpperCase(c);
            if (u == 'W' || u == '!' || card.has(u) || menu.has(u) || mark(u) != null) continue;
            return false;
        }
        return true;
    }

    /** Upper-cases {@code text}; characters with neither a glyph nor a mark become spaces. */
    String small(String text) {
        String t = text.toUpperCase(Locale.ROOT).replace("&", "AND");
        var out = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            out.append(menu.has(c) || mark(c) != null ? c : ' ');
        }
        return out.toString();
    }

    private final java.util.Map<Character, Integer> advances = new java.util.HashMap<>();
    private final java.util.Map<Character, Integer> lefts = new java.util.HashMap<>();

    /**
     * A glyph's advance: its ink, the outline on its right included, which already separates it
     * from the next; a space advances four. Digits keep their whole cell so counters do not jitter.
     */
    private int advance(char c) {
        if (c == ' ') return 4;
        if (c >= '0' && c <= '9') return CELL - 1;
        measure(c);
        return advances.get(c);
    }

    /** Blank columns at a glyph's left, skipped when it is drawn. */
    private int left(char c) {
        if (c == ' ' || c >= '0' && c <= '9') return 0;
        measure(c);
        return lefts.get(c);
    }

    private void measure(char c) {
        if (advances.containsKey(c)) return;
        Raster r = new Raster(CELL, CELL);
        int[] ink = new int[16];
        java.util.Arrays.fill(ink, 1, 16, 0xFFFFFFFF);
        String[] m = mark(c);
        if (m != null) r.pattern(m, 0, 0, 1, ink);
        else menu.draw(r, String.valueOf(c), 0, 0, 1, ink);
        int right = 0, left = CELL;
        for (int x = 0; x < CELL; x++) for (int y = 0; y < CELL; y++) {
            if (r.px[y * CELL + x] != 0) { right = x + 1; left = Math.min(left, x); }
        }
        if (left >= right) left = 0;
        lefts.put(c, left);
        advances.put(c, Math.max(3, right - left));
    }

    int smallWidth(String text) {
        String t = small(text);
        int w = 0;
        for (int i = 0; i < t.length(); i++) w += advance(t.charAt(i));
        return w;
    }

    /** {@code text} in the level-select font: white face, light-grey edge, black outline, ready to tint. */
    SceneImage smallImage(String text) {
        String t = small(text);
        Raster r = new Raster(Math.max(1, smallWidth(t) + CELL), CELL);
        int[] colours = new int[16];
        colours[M_FACE] = 0xFFFFFFFF;
        colours[M_EDGE] = 0xFFB8B8C8;
        colours[M_LINE] = 0xFF000000;
        int x = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            String[] m = mark(c);
            if (m != null) r.pattern(m, x - left(c), 0, 1, colours);
            else if (c != ' ') menu.draw(r, String.valueOf(c), x - left(c), 0, 1, colours);
            x += advance(c);
        }
        return r.image();
    }

    /**
     * Marks the level-select charset lacks, in its own roles ('6' face, '7' edge, '1' outline),
     * 8x8 with the glyphs' blank top row and outline at the right and foot.
     */
    private static String[] mark(char c) {
        return switch (c) {
            case '<' -> new String[] {"........", "....661.", "...661..", "..661...", "..6671..", "...6671.", "....661.", ".....11."};
            case '>' -> new String[] {"........", "..661...", "...661..", "....661.", "...6671.", "..6671..", "..661...", "..11...."};
            case '-' -> new String[] {"........", "........", "........", ".666661.", ".111111.", "........", "........", "........"};
            case '+' -> new String[] {"........", "...661..", "...661..", ".666661.", ".116611.", "...661..", "...11...", "........"};
            case '!' -> new String[] {"........", "...661..", "...661..", "...661..", "...661..", "...11...", "...661..", "...11..."};
            case '?' -> new String[] {"........", ".66661..", "....661.", "...661..", "..661...", "..11....", "..661...", "..11...."};
            case '%' -> new String[] {"........", ".661.61.", ".11.61..", "...61...", "..61....", ".61.661.", "61..11..", "........"};
            case '/' -> new String[] {"........", ".....61.", "....61..", "...61...", "..61....", ".61.....", "61......", "........"};
            case '(' -> new String[] {"........", "...661..", "..661...", "..661...", "..661...", "..661...", "...661..", "....11.."};
            case ')' -> new String[] {"........", "..661...", "...661..", "...661..", "...661..", "...661..", "..661...", "..11...."};
            case ',' -> new String[] {"........", "........", "........", "........", "........", "...661..", "...61...", "..61...."};
            case '\'' -> new String[] {"........", "...661..", "...61...", "........", "........", "........", "........", "........"};
            default -> null;
        };
    }

    // ------------------------------------------------------------------ display text

    /** True when {@code argb} is white or near it (every channel at least $F0). */
    static boolean white(int argb) {
        return (argb & 0xF0F0F0) == 0xF0F0F0;
    }

    /**
     * {@code text} in title-card letters at {@code scale}, numbers in HUD digits beside them. The
     * stroke takes {@code face} and its shading blends toward {@code shade}, except that a white
     * face keeps the cards' own shading. The letters' band (index F, the card's dark strip under
     * the lower 16 rows) is left transparent: drawn per letter it reads as a broken block behind
     * half of each glyph, as the 2026-12-19 Door 22 review found. A string with no letters is HUD
     * digits alone.
     */
    SceneImage display(String text, int scale, int face, int shade) {
        String t = text.toUpperCase(Locale.ROOT);
        boolean letters = false;
        for (int i = 0; i < t.length(); i++) if (!isDigit(t.charAt(i)) && t.charAt(i) != ' ') letters = true;
        int glyphH = letters ? card.height() : digits.height();
        int digitY = letters ? card.height() - digits.height() : 0;

        int[] cardColours = sonicLine.clone();
        cardColours[C_STROKE] = face;
        // A white face keeps the title cards' own edge shading (Pal_SonicTails $C/$D, a pale
        // lilac): a coloured shade on those one-pixel edges fringes the thin white strokes with its
        // hue (the winner's red read as pink around "SONIC WINS!"). Coloured faces shade toward
        // their own darker tone.
        if (!white(face)) {
            cardColours[C_LIGHT] = BigFont.lerp(face, shade, 0.35);
            cardColours[C_MID] = BigFont.lerp(face, shade, 0.7);
        }
        int band = cardColours[C_BAND];
        cardColours[C_BAND] = 0;
        int[] digitColours = new int[16];
        digitColours[C_STROKE] = BigFont.lerp(face, shade, 0.5);
        digitColours[C_BAND] = letters ? 0xFF000000 : band;

        int w = 0;
        for (int i = 0; i < t.length(); i++) w += advance(t, i);
        Raster r = new Raster(Math.max(1, w * scale), glyphH * scale);
        int x = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            int a = advance(t, i);
            if (isDigit(c)) {
                if (c == '%') r.pattern(percent(), x * scale, digitY * scale, scale, digitColours);
                else digits.draw(r, String.valueOf(c), x * scale, digitY * scale, scale, digitColours);
            } else if (c == 'W') {
                // Two Vs, the second over the first's right stroke.
                card.draw(r, "V", (x + 10) * scale, 0, scale, cardColours);
                card.draw(r, "V", x * scale, 0, scale, cardColours);
            } else if (c == '!') {
                card.draw(r, "I", x * scale, 0, scale, cardColours);
                // Cut the stroke above its foot so the I becomes a !.
                r.recolour(x * scale, 15 * scale, 8 * scale, 3 * scale, 0);
            } else if (c != ' ' && card.has(c)) {
                card.draw(r, String.valueOf(c), x * scale, 0, scale, cardColours);
            } else if (c != ' ' && c != '.' && c != ',') {
                // A sign the cards never needed: the level-select glyph.
                int[] small = new int[16];
                small[M_FACE] = face;
                small[M_EDGE] = cardColours[C_LIGHT];
                small[M_LINE] = band;
                String[] m = mark(c);
                if (m != null) r.pattern(m, x * scale, (glyphH - 12) * scale, scale, small);
                else if (menu.has(c)) menu.draw(r, String.valueOf(c), x * scale, (glyphH - 12) * scale, scale, small);
            }
            x += a;
        }
        return r.image();
    }

    private int advance(String t, int i) {
        char c = t.charAt(i);
        if (isDigit(c)) return 8;
        if (c == 'W') return 26;
        if (c == '!') return 8;
        if (c == ' ') return 8;
        if (card.has(c)) return card.width(String.valueOf(c));
        if (c == '.' || c == ',') return 0;
        // A sign from the level-select font or the marks fills one 8-pixel cell, like a HUD digit:
        // a wider advance left a gap after it ("1/ 3") and pushed a lone "?" off its centre.
        return menu.has(c) || mark(c) != null ? 8 : 0;
    }

    private static boolean isDigit(char c) { return c >= '0' && c <= '9' || c == ':' || c == '%'; }

    /** The HUD has no percent sign: one in the digits' face and shadow, 8x16 like them. */
    private static String[] percent() {
        return new String[] {
                "........", "11f..1f.", "11f.11f.", "fff.1ff.", "...11f..", "...1ff..", "..11f...", "..1ff...",
                ".11f....", ".1ff11f.", "11f.11f.", "1ff.fff.", "ff......", "........", "........", "........"};
    }

    // ------------------------------------------------------------------ raster

    /** A PixelCanvas over an ARGB buffer; later fills land on top. */
    private static final class Raster implements PixelCanvas {
        private final int w, h;
        private final int[] px;

        Raster(int w, int h) {
            this.w = w;
            this.h = h;
            this.px = new int[w * h];
        }

        @Override public int width() { return w; }
        @Override public int height() { return h; }

        @Override
        public void fill(int x, int y, int fw, int fh, int argb) {
            if (argb >>> 24 == 0) return;
            for (int yy = Math.max(0, y); yy < Math.min(h, y + fh); yy++) {
                for (int xx = Math.max(0, x); xx < Math.min(w, x + fw); xx++) px[yy * w + xx] = argb;
            }
        }

        /** Repaints the opaque pixels of a rectangle. */
        void recolour(int x, int y, int fw, int fh, int argb) {
            for (int yy = Math.max(0, y); yy < Math.min(h, y + fh); yy++) {
                for (int xx = Math.max(0, x); xx < Math.min(w, x + fw); xx++) {
                    if (px[yy * w + xx] >>> 24 != 0) px[yy * w + xx] = argb;
                }
            }
        }

        void pattern(String[] rows, int x, int y, int scale, int[] colours) {
            for (int ry = 0; ry < rows.length; ry++) {
                for (int rx = 0; rx < rows[ry].length(); rx++) {
                    int idx = Character.digit(rows[ry].charAt(rx), 16);
                    if (idx > 0) fill(x + rx * scale, y + ry * scale, scale, scale, colours[idx]);
                }
            }
        }

        SceneImage image() { return new SceneImage(w, h, px); }
    }
}
