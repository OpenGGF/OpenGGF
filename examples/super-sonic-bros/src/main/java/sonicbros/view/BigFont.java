package sonicbros.view;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import java.util.HashMap;
import java.util.Map;

/**
 * Every word the mod draws. With a Sonic 3 &amp; Knuckles ROM it is the game's own lettering
 * ({@link Lettering}): the level-select font for small text, title-card letters and HUD digits
 * for display text. Without one (unit tests, a ROM with no lettering) it falls back to a blocky
 * 5x7 alphabet, outlined and drop-shadowed. Each string is rendered once and cached.
 */
public final class BigFont {
    private final Map<String, SceneImage> cache = new HashMap<>();
    private final Map<String, SceneImage> small = new HashMap<>();
    private Lettering lettering;

    /** Switches to the ROM's own lettering when {@code rom} has it. */
    public void useRom(com.openggf.mods.scene.SceneRomArt rom) {
        lettering = Lettering.load(rom);
        cache.clear();
        small.clear();
    }

    /** Advance of the small font, in pixels per character. */
    public static final int SMALL_ADVANCE = 6;

    /** True when the ROM or 5x7 small bitmap font covers every character of {@code text}. */
    public boolean coversSmall(String text) {
        if (text == null || text.isEmpty()) return true;
        if (lettering != null) return lettering.coversSmall(text);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 128) return false;
            if (c == ' ') continue;
            if (glyph(Character.toUpperCase(c)).indexOf('#') < 0) return false;
        }
        return true;
    }

    /** True when the ROM title-card / HUD-digit face or 5x7 display font covers {@code text}. */
    public boolean coversDisplay(String text) {
        if (text == null || text.isEmpty()) return true;
        if (lettering != null) return lettering.coversDisplay(text);
        return coversSmall(text);
    }

    /** Width of {@code text} in the small font (ASCII bitmap path). */
    public int width(String text) {
        if (text.isEmpty()) return 0;
        return lettering != null ? lettering.smallWidth(text) : text.length() * SMALL_ADVANCE + 1;
    }

    /** Width of {@code text} as actually drawn on {@code c} (ROM small font or host Unicode fallback). */
    public int width(SceneCanvas c, String text) {
        if (text == null || text.isEmpty()) return 0;
        return coversSmall(text) ? width(text) : c.textWidth(text);
    }

    /** Vertical line pitch for {@code text} as drawn on {@code c}. */
    public int lineHeight(SceneCanvas c, String text) {
        if (text == null || text.isEmpty() || coversSmall(text)) return 10;
        return Math.max(10, c.textHeight(text));
    }

    /**
     * Draws {@code text} in the small outlined 5x7/ROM font tinted {@code argb}, falling back to
     * {@link SceneCanvas#text} whenever {@code text} contains characters the bitmap font lacks.
     */
    public void draw(SceneCanvas c, String text, int x, int y, int argb) {
        if (text == null || text.isEmpty()) return;
        if (!coversSmall(text)) {
            c.text(text, x, y, argb);
            return;
        }
        if (lettering != null) {
            SceneImage img = small.computeIfAbsent(text, lettering::smallImage);
            c.draw(img, x, y - 1, SceneDraw.plain().withTint(argb));
            return;
        }
        SceneImage img = small.computeIfAbsent(text, this::renderSmall);
        c.draw(img, x - 1, y - 1, SceneDraw.plain().withTint(argb));
    }

    /** Draws small text centred on {@code cx}. */
    public void drawCentered(SceneCanvas c, String text, int cx, int y, int argb) {
        draw(c, text, cx - width(c, text) / 2, y, argb);
    }

    /** Draws large display text left-aligned at {@code (x, y)}, falling back to Unicode text if needed. */
    public void drawDisplay(SceneCanvas c, String text, int scale, int x, int y, int top, int bottom) {
        if (text == null || text.isEmpty()) return;
        if (coversDisplay(text)) {
            SceneImage img = text(text, scale, top, bottom);
            c.draw(img, x, y);
            return;
        }
        c.text(text, x, y + Math.max(0, (16 - c.textHeight(text)) / 2), top);
    }

    /** Draws large display text centred on {@code cx}, falling back to Unicode text if needed. */
    public void drawDisplayCentered(SceneCanvas c, String text, int scale, int cx, int y, int top, int bottom) {
        if (text == null || text.isEmpty()) return;
        if (coversDisplay(text)) {
            SceneImage img = text(text, scale, top, bottom);
            c.draw(img, cx - img.width() / 2f, y);
            return;
        }
        int tw = c.textWidth(text);
        int th = c.textHeight(text);
        int band = lettering != null ? 16 : Math.max(16, 7 * scale);
        c.text(text, cx - tw / 2, y + Math.max(0, (band - th) / 2), top);
    }

    /** Width of display text as actually drawn on {@code c}. */
    public int displayWidth(SceneCanvas c, String text, int scale, int top, int bottom) {
        if (text == null || text.isEmpty()) return 0;
        if (coversDisplay(text)) return text(text, scale, top, bottom).width();
        return c.textWidth(text);
    }

    /**
     * One past the lowest solid row of display text drawn at y = 0: where the letters end, below
     * which a layout may start. ROM card letters leave blank rows at the foot of their cell.
     */
    public int displayBottom(SceneCanvas c, String text, int scale, int top, int bottom) {
        if (text == null || text.isEmpty()) return 0;
        if (coversDisplay(text)) return solidRows(text(text, scale, top, bottom))[1];
        return c.textHeight(text);
    }

    /** First and one-past-last rows of {@code img} holding a fully opaque pixel. */
    public static int[] solidRows(SceneImage img) {
        int first = -1, last = -1;
        for (int y = 0; y < img.height(); y++) {
            for (int x = 0; x < img.width(); x++) {
                if ((img.pixel(x, y) >>> 24) == 0xFF) {
                    if (first < 0) first = y;
                    last = y;
                    break;
                }
            }
        }
        return first < 0 ? new int[] {0, img.height()} : new int[] {first, last + 1};
    }

    /** Height of display text as actually drawn on {@code c}. */
    public int displayHeight(SceneCanvas c, String text, int scale, int top, int bottom) {
        if (text == null || text.isEmpty()) return 0;
        if (coversDisplay(text)) return text(text, scale, top, bottom).height();
        return c.textHeight(text);
    }

    private SceneImage renderSmall(String text) {
        int w = text.length() * SMALL_ADVANCE + 2;
        int h = 9;
        boolean[] mask = new boolean[w * h];
        for (int i = 0; i < text.length(); i++) {
            String g = glyph(Character.toUpperCase(text.charAt(i)));
            for (int gy = 0; gy < 7; gy++) {
                for (int gx = 0; gx < 5; gx++) {
                    if (g.charAt(gy * 5 + gx) == '#') mask[(gy + 1) * w + 1 + i * SMALL_ADVANCE + gx] = true;
                }
            }
        }
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (mask[y * w + x]) { px[y * w + x] = 0xFFFFFFFF; continue; }
                boolean near = false;
                for (int dy = -1; dy <= 1 && !near; dy++) {
                    for (int dx = -1; dx <= 1 && !near; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx >= 0 && ny >= 0 && nx < w && ny < h && mask[ny * w + nx]) near = true;
                    }
                }
                if (near) px[y * w + x] = 0xFF000000;
            }
        }
        return new SceneImage(w, h, px);
    }

    /** 7 rows of 5 columns per glyph, '#' set. */
    static String glyph(char c) {
        return switch (c) {
            case 'A' -> ".###.#...##...#######...##...##...#";
            case 'B' -> "####.#...##...#####.#...##...#####.";
            case 'C' -> ".###.#...##....#....#....#...#.###.";
            case 'D' -> "####.#...##...##...##...##...#####.";
            case 'E' -> "######....#....####.#....#....#####";
            case 'F' -> "######....#....####.#....#....#....";
            case 'G' -> ".###.#...##....#.####...##...#.####";
            case 'H' -> "#...##...##...#######...##...##...#";
            case 'I' -> ".###...#....#....#....#....#...###.";
            case 'J' -> "..###...#....#....#....#.#..#..##..";
            case 'K' -> "#...##..#.#.#..##...#.#..#..#.#...#";
            case 'L' -> "#....#....#....#....#....#....#####";
            case 'M' -> "#...###.###.#.##.#.##...##...##...#";
            case 'N' -> "#...###..##.#.##..###...##...##...#";
            case 'O' -> ".###.#...##...##...##...##...#.###.";
            case 'P' -> "####.#...##...#####.#....#....#....";
            case 'Q' -> ".###.#...##...##...##.#.##..#..##.#";
            case 'R' -> "####.#...##...#####.#.#..#..#.#...#";
            case 'S' -> ".#####....#.....###.....#....#####.";
            case 'T' -> "#####..#....#....#....#....#....#..";
            case 'U' -> "#...##...##...##...##...##...#.###.";
            case 'V' -> "#...##...##...##...##...#.#.#...#..";
            case 'W' -> "#...##...##...##.#.##.#.##.#.#.#.#.";
            case 'X' -> "#...##...#.#.#...#...#.#.#...##...#";
            case 'Y' -> "#...##...#.#.#...#....#....#....#..";
            case 'Z' -> "#####....#...#...#...#...#....#####";
            case '0' -> ".###.#...##..###.#.###..##...#.###.";
            case '1' -> "..#...##....#....#....#....#...###.";
            case '2' -> ".###.#...#....#...#...#...#...#####";
            case '3' -> "####.....#....#.###.....#....#####.";
            case '4' -> "...#...##..#.#.#..#.#####...#....#.";
            case '5' -> "######....####.....#....##...#.###.";
            case '6' -> ".###.#....#....####.#...##...#.###.";
            case '7' -> "#####....#...#...#...#....#....#...";
            case '8' -> ".###.#...##...#.###.#...##...#.###.";
            case '9' -> ".###.#...##...#.####....#....#.###.";
            case '!' -> "..#....#....#....#....#.........#..";
            case '?' -> ".###.#...#....#...#...#.........#..";
            case '.' -> "................................#..";
            case ',' -> "...........................#...#...";
            case '%' -> "##..###..#...#...#...#...#..###..##";
            case ':' -> ".......#....#.........#....#.......";
            case '-' -> "................###................";
            case '+' -> ".......#....#..#####..#....#.......";
            case '\'' -> "..#....#...#.......................";
            case '/' -> "....#....#...#...#...#...#....#....";
            case '<' -> "...#...#...#...#.....#.....#.....#.";
            case '>' -> ".#.....#.....#.....#...#...#...#...";
            case '(' -> "...#...#...#....#....#.....#.....#.";
            case ')' -> ".#.....#.....#....#....#...#...#...";
            case '&' -> ".##..#..#.#.#...#...#.#.##..#..##.#";
            case '^' -> "..#...#.#.#...#....................";
            case '#' -> ".#.#.#####.#.#..#.#.#####.#.#......";
            case '*' -> ".....#.#.#.###.#####.###.#.#.#.....";
            case '=' -> "..........#####.....#####..........";
            case '_' -> "..............................#####";
            default -> "...................................";
        };
    }

    /**
     * Renders {@code text} at {@code scale} pixels per glyph pixel with a {@code top} to
     * {@code bottom} gradient and a dark outline.
     */
    public SceneImage text(String text, int scale, int top, int bottom) {
        String key = text + "|" + scale + "|" + top + "|" + bottom;
        SceneImage found = cache.get(key);
        if (found != null) return found;
        if (lettering != null) {
            // The game's glyphs keep their native size; scale only chooses the 5x7 fallback's size.
            SceneImage img = lettering.display(text, 1, top, bottom);
            cache.put(key, img);
            return img;
        }
        int glyphW = 5 * scale;
        int glyphH = 7 * scale;
        int gap = scale;
        int pad = Math.max(2, scale / 2 + 1);
        int width = Math.max(1, text.length() * (glyphW + gap) - gap) + pad * 2 + 2;
        int height = glyphH + pad * 2 + 2;
        boolean[] mask = new boolean[width * height];
        for (int i = 0; i < text.length(); i++) {
            String g = glyph(Character.toUpperCase(text.charAt(i)));
            int ox = pad + i * (glyphW + gap);
            for (int gy = 0; gy < 7; gy++) {
                for (int gx = 0; gx < 5; gx++) {
                    int idx = gy * 5 + gx;
                    if (idx >= g.length() || g.charAt(idx) != '#') continue;
                    for (int sy = 0; sy < scale; sy++) {
                        for (int sx = 0; sx < scale; sx++) mask[(pad + gy * scale + sy) * width + ox + gx * scale + sx] = true;
                    }
                }
            }
        }
        int[] px = new int[width * height];
        int outline = Math.max(1, scale / 2);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (mask[y * width + x]) {
                    double t = (y - pad) / (double) Math.max(1, glyphH - 1);
                    int c = lerp(top, bottom, Math.max(0, Math.min(1, t)));
                    // A light band near the top of each glyph row gives the lettering some shine.
                    if (((y - pad) % (scale * 7)) < Math.max(1, scale / 2)) c = lerp(c, 0xFFFFFFFF, 0.45);
                    px[y * width + x] = c;
                } else {
                    boolean near = false;
                    for (int dy = -outline; dy <= outline && !near; dy++) {
                        for (int dx = -outline; dx <= outline && !near; dx++) {
                            int nx = x + dx, ny = y + dy;
                            if (nx >= 0 && ny >= 0 && nx < width && ny < height && mask[ny * width + nx]) near = true;
                        }
                    }
                    if (near) px[y * width + x] = 0xFF101020;
                    else if (y > 0 && x > 0 && mask[(y - 1) * width + x - 1]) px[y * width + x] = 0x90000000;
                }
            }
        }
        // Drop shadow down-right.
        int[] shadowed = px.clone();
        int sh = Math.max(1, scale / 2 + 1);
        for (int y = height - 1; y >= sh; y--) {
            for (int x = width - 1; x >= sh; x--) {
                if ((shadowed[y * width + x] >>> 24) == 0 && (px[(y - sh) * width + x - sh] >>> 24) == 0xFF) shadowed[y * width + x] = 0x80000000;
            }
        }
        SceneImage img = new SceneImage(width, height, shadowed);
        cache.put(key, img);
        return img;
    }

    static int lerp(int a, int b, double t) {
        int aa = (a >>> 24) & 255, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int ba = (b >>> 24) & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8)
                | (int) (ab + (bb - ab) * t);
    }
}
