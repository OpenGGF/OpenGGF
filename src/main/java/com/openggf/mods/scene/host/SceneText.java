package com.openggf.mods.scene.host;

import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.HostTextRaster;
import com.openggf.graphics.text.ShapedLine;
import com.openggf.graphics.text.TextFace;
import com.openggf.graphics.text.TextLanguage;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.ui.PixelCanvas;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Owner of mod canvas text ({@code SceneCanvas}/{@code PixelCanvas} {@code text},
 * {@code textWidth} and {@code textHeight}). Text whose every character the outlined menu atlas
 * ({@link SceneFontAtlas}) draws keeps that atlas: 9x10 cells on a 10-pixel advance, exactly as
 * before. Any other string is shaped as a whole by {@link HostText} (bidi, joining, conjuncts,
 * script font fallback) in the active {@link HostTextContext} language with the bold label role
 * at scale 1, rasterized once on the CPU with a one-pixel dark outline in the atlas style, and
 * cached by (text, language). The result is a plain {@link SceneImage}, so recorded
 * {@code SceneDrawOp}s stay replayable without GL state. Engine-internal.
 *
 * <p>Both paths draw inside {@code [x, x + width) x [y, y + height)}.
 */
public final class SceneText {
    private static final int CACHE_LIMIT = 512;
    private static final TextFace ROLE = TextFace.LABEL;

    /**
     * One drawable string: its image (null when nothing inks), its box, and the image's
     * non-transparent pixels as horizontal runs {@code x, y, length, argb} for fill-only canvases.
     */
    record Layout(SceneImage image, int width, int height, int[] runs) { }

    private static final Object LOCK = new Object();
    private static final Map<String, Layout> HOST = lru();
    private static final Map<String, Layout> ATLAS = lru();
    private static TextLanguage hostLanguage;

    private SceneText() { }

    private static <V> Map<String, V> lru() {
        return new LinkedHashMap<>(64, .75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > CACHE_LIMIT;
            }
        };
    }

    /** True when the outlined menu atlas draws every character (spaces advance a blank cell). */
    public static boolean atlasCovers(String text) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ' && !SceneFontAtlas.covers(c)) return false;
        }
        return true;
    }

    /** Width in pixels of what {@code text} draws. */
    public static int width(String text) {
        if (text == null || text.isEmpty()) return 0;
        return atlasCovers(text) ? SceneFontAtlas.width(text) : host(text).width();
    }

    /** Height in pixels of what {@code text} draws: 10 for atlas text, more for taller scripts. */
    public static int height(String text) {
        return text == null || atlasCovers(text) ? SceneFontAtlas.GLYPH_H : host(text).height();
    }

    /**
     * {@code text} as lines no wider than {@code width} when each is drawn on its own: broken
     * where its language allows, with every line in the paragraph's reading direction. A line of
     * plain letters gets an invisible mark, so that the host face draws it like its neighbours
     * and not the wider atlas.
     */
    public static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        for (String line : HostText.shared().wrap(text, Math.max(1, width - 2), ROLE, HostTextContext.current())) {
            lines.add(line.isEmpty() || !atlasCovers(line) ? line : "\u2060" + line);
        }
        return lines;
    }

    /** Draws {@code text} on a fill-only canvas as cached runs, tinted like the scene atlas. */
    public static void fill(PixelCanvas canvas, String text, int x, int y, int argb) {
        if (text == null || text.isEmpty() || (argb >>> 24) == 0) return;
        Layout layout = atlasCovers(text) ? atlas(text) : host(text);
        if (layout == null) return;
        int[] runs = layout.runs();
        for (int i = 0; i < runs.length; i += 4) {
            int tinted = tint(runs[i + 3], argb);
            if ((tinted >>> 24) != 0) canvas.fill(x + runs[i], y + runs[i + 1], runs[i + 2], 1, tinted);
        }
    }

    /** The host-shaped layout of {@code text} in the active host language. */
    static Layout host(String text) {
        TextLanguage language = HostTextContext.current();
        synchronized (LOCK) {
            if (!language.equals(hostLanguage)) {
                HOST.clear();
                hostLanguage = language;
            }
            Layout cached = HOST.get(text);
            if (cached != null) return cached;
        }
        Layout layout = outlined(HostText.shared().shape(text, ROLE, language));
        synchronized (LOCK) {
            if (language.equals(hostLanguage)) HOST.put(text, layout);
        }
        return layout;
    }

    private static Layout atlas(String text) {
        SceneFontAtlas atlas = SceneFontAtlas.shared();
        if (atlas == null) return null;
        synchronized (LOCK) {
            Layout cached = ATLAS.get(text);
            if (cached != null) return cached;
        }
        int width = SceneFontAtlas.width(text);
        int height = SceneFontAtlas.DRAW_H;
        int[] pixels = new int[width * height];
        SceneImage sheet = atlas.image();
        for (int i = 0; i < text.length(); i++) {
            int[] glyph = atlas.glyph(text.charAt(i));
            if (glyph == null) continue;
            int left = i * SceneFontAtlas.ADVANCE;
            for (int y = 0; y < SceneFontAtlas.DRAW_H; y++) {
                for (int x = 0; x < SceneFontAtlas.GLYPH_W && left + x < width; x++) {
                    int pixel = sheet.pixel(glyph[0] + x, glyph[1] + y);
                    if ((pixel >>> 24) != 0) pixels[y * width + left + x] = pixel;
                }
            }
        }
        Layout layout = new Layout(null, width, height, runs(pixels, width, height));
        synchronized (LOCK) {
            ATLAS.put(text, layout);
        }
        return layout;
    }

    /**
     * White coverage over a one-pixel dark ring (the 8-neighbour maximum), composited as one
     * non-premultiplied ARGB image: tinting multiplies the white and leaves the ring dark, as
     * the atlas cells do. The ring adds one pixel on every side of the shaped box.
     */
    private static Layout outlined(ShapedLine line) {
        HostTextRaster.Coverage coverage = HostTextRaster.rasterize(line);
        int width = coverage.width() + 2;
        int height = coverage.height() + 2;
        int[] pixels = new int[width * height];
        boolean ink = false;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int fill = sample(coverage, x - 1, y - 1);
                int ring = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx != 0 || dy != 0) ring = Math.max(ring, sample(coverage, x - 1 + dx, y - 1 + dy));
                    }
                }
                int alpha = fill + (ring * (255 - fill) + 127) / 255;
                if (alpha == 0) continue;
                int grey = (fill * 255 + alpha / 2) / alpha;
                pixels[y * width + x] = alpha << 24 | grey * 0x010101;
                ink = true;
            }
        }
        SceneImage image = ink ? new SceneImage(width, height, pixels) : null;
        return new Layout(image, width, height, runs(pixels, width, height));
    }

    private static int sample(HostTextRaster.Coverage coverage, int x, int y) {
        return x < 0 || y < 0 || x >= coverage.width() || y >= coverage.height() ? 0 : coverage.alphaAt(x, y);
    }

    private static int[] runs(int[] pixels, int width, int height) {
        int count = 0;
        int[] runs = new int[16];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; ) {
                int pixel = pixels[y * width + x];
                if ((pixel >>> 24) == 0) {
                    x++;
                    continue;
                }
                int start = x;
                while (x < width && pixels[y * width + x] == pixel) x++;
                if (count + 4 > runs.length) runs = java.util.Arrays.copyOf(runs, runs.length * 2);
                runs[count++] = start;
                runs[count++] = y;
                runs[count++] = x - start;
                runs[count++] = pixel;
            }
        }
        return java.util.Arrays.copyOf(runs, count);
    }

    /** Multiplies a glyph pixel by a tint, channel by channel, as the scene shader does. */
    static int tint(int pixel, int argb) {
        int a = mul(pixel >>> 24, argb >>> 24);
        int r = mul(pixel >>> 16 & 0xFF, argb >>> 16 & 0xFF);
        int g = mul(pixel >>> 8 & 0xFF, argb >>> 8 & 0xFF);
        int b = mul(pixel & 0xFF, argb & 0xFF);
        return a << 24 | r << 16 | g << 8 | b;
    }

    private static int mul(int a, int b) {
        return (a * b + 127) / 255;
    }
}
