package starpost.art;

import com.openggf.mods.scene.RomSpriteRequest;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneRomArt;
import java.util.HashMap;
import java.util.Map;

/**
 * Sonic &amp; Knuckles' ending-credits lettering: the whole alphabet plus {@code . ( ) & ! ?},
 * 16 pixels high, in one colour. The tiles are ArtNem_CreditsText ("Large Text"); each character
 * is laid out by CreditsText_PlaneMap, four plane words (top left, top right, bottom left, bottom
 * right) of tile index plus flip bits, or two words (top, bottom) for the one-column I, period,
 * brackets and "!". The credits writer (sub_5B36C) advances one 8-pixel column for those and for a
 * space, two for every other character. The letters use colour 1 of their line, which loc_5B1D2
 * sets to $EEE: the same white as Pal_SonicTails' colour 1, which colours them here.
 */
public final class CreditsFont {
    public static final int HEIGHT = 16;
    private static final int ART_NEM_CREDITS_TEXT = 0xDDE34;   // ArtNem_CreditsText
    private static final int CREDITS_TEXT_PLANE_MAP = 0x5B566;  // CreditsText_PlaneMap
    private static final int PAL_SONIC_TAILS = 0x0A8A3C;        // Pal_SonicTails
    private static final int TILES = 0x41;                      // $00-$40, the highest the plane map names
    /** Plane-map entries after Z: period, (, ), &, !, ? (two words for one column, four for two). */
    private static final String EXTRAS = ".()&!?";
    /** The two-column extras; the rest are one column. */
    private static final String WIDE_EXTRAS = "&?";

    private final Map<Character, SceneImage> glyphs = new HashMap<>();

    CreditsFont(SceneRomArt s3k) {
        int[] palette = s3k.palette(PAL_SONIC_TAILS, 16);
        SceneImage strip = s3k.tiles(ART_NEM_CREDITS_TEXT, RomSpriteRequest.Compression.NEMESIS, 0, TILES, 1, false,
                palette);
        byte[] map = s3k.read(CREDITS_TEXT_PLANE_MAP, 26 * 8 + 32);   // A-Z, then 2+2+2+4+2+4 words
        for (int i = 0; i < 26; i++) {
            char c = (char) ('A' + i);
            // I's entry keeps four words, but only its first two are drawn: one column.
            glyphs.put(c, glyph(strip, map, i * 8, c == 'I' ? 1 : 2));
        }
        int offset = 26 * 8;
        for (int i = 0; i < EXTRAS.length(); i++) {
            int columns = WIDE_EXTRAS.indexOf(EXTRAS.charAt(i)) >= 0 ? 2 : 1;
            glyphs.put(EXTRAS.charAt(i), glyph(strip, map, offset, columns));
            offset += columns * 4;
        }
    }

    /** One character from {@code columns * 2} plane words at {@code at}: the top row, then the bottom. */
    private static SceneImage glyph(SceneImage strip, byte[] map, int at, int columns) {
        int width = columns * 8;
        int[] px = new int[width * HEIGHT];
        for (int cell = 0; cell < columns * 2; cell++) {
            int word = (map[at + cell * 2] & 0xFF) << 8 | map[at + cell * 2 + 1] & 0xFF;
            int tile = word & 0x7FF;
            boolean hFlip = (word & 0x800) != 0;
            boolean vFlip = (word & 0x1000) != 0;
            int ox = cell % columns * 8;
            int oy = cell / columns * 8;
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    int sx = tile * 8 + (hFlip ? 7 - x : x);
                    int sy = vFlip ? 7 - y : y;
                    px[(oy + y) * width + ox + x] = strip.pixel(sx, sy);
                }
            }
        }
        return new SceneImage(width, HEIGHT, px);
    }

    /** Whether {@code c} is a space or a character the ROM draws with at least one inked pixel. */
    public boolean has(char c) {
        if (c == ' ') {
            return true;
        }
        SceneImage g = glyphs.get(c);
        if (g == null) {
            return false;
        }
        for (int p : g.pixels()) {
            if (p >>> 24 != 0) {
                return true;
            }
        }
        return false;
    }

    /** True when every character in {@code text} is present in the ROM credits font. */
    public boolean supports(String text) {
        if (text == null || text.isEmpty()) {
            return true;
        }
        for (int i = 0; i < text.length(); i++) {
            if (!has(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    public int width(String text) {
        int w = 0;
        for (char c : text.toCharArray()) {
            SceneImage g = glyphs.get(c);
            w += g == null ? 8 : g.width();
        }
        return w;
    }

    public void draw(SceneCanvas canvas, String text, float x, float y, SceneDraw style) {
        if (!supports(text)) {
            int ix = Math.round(x), iy = Math.round(y) + 3;
            canvas.text(text, ix + 1, iy + 1, 0xC0000000);
            canvas.text(text, ix, iy, 0xFFFFFFFF);
            return;
        }
        float cx = x;
        for (char c : text.toCharArray()) {
            SceneImage g = glyphs.get(c);
            if (g != null) {
                canvas.draw(g, cx, y, style);
            }
            cx += g == null ? 8 : g.width();
        }
    }

    public void centred(SceneCanvas canvas, String text, int y, SceneDraw style) {
        if (!supports(text) || width(text) > canvas.width() - 16) {
            int ix = Math.max(4, (canvas.width() - canvas.textWidth(text)) / 2), iy = y + 3;
            canvas.text(text, ix + 1, iy + 1, 0xC0000000);
            canvas.text(text, ix, iy, 0xFFFFFFFF);
            return;
        }
        draw(canvas, text, (canvas.width() - width(text)) / 2f, y, style);
    }
}
