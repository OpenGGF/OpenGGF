package com.openggf.android;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;

import com.openggf.platform.text.FontShaper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Android's text stack for one bundled font. Android 10 does not expose glyph IDs, so each
 * cluster of a shaped run is one glyph here: it is drawn with its neighbouring letters as
 * context, which keeps Arabic joining forms while the engine places and caches clusters.
 */
final class AndroidFont implements FontShaper.Font {
    /** A cluster is {@code text[start, end)}; the rest of {@code text} only selects its form. */
    private record Cluster(String text, int start, int end, boolean rtl, Locale language) { }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int pixels;
    private final Map<Cluster, Integer> ids = new HashMap<>();
    private final List<Cluster> clusters = new ArrayList<>();

    AndroidFont(byte[] font, int pixels) throws IOException {
        ByteBuffer data = ByteBuffer.allocateDirect(font.length).put(font);
        data.flip();
        this.pixels = pixels;
        paint.setTypeface(new Typeface.CustomFallbackBuilder(
                new FontFamily.Builder(new Font.Builder(data).build()).build()).build());
        paint.setTextSize(pixels);
    }

    @Override public int ascent() { return (int) Math.ceil(-paint.getFontMetrics().ascent); }
    @Override public int descent() { return (int) Math.ceil(paint.getFontMetrics().descent); }
    @Override public boolean covers(int codePoint) { return paint.hasGlyph(new String(Character.toChars(codePoint))); }

    @Override public FontShaper.Run shape(String text, int start, int end, boolean rtl, Locale language) {
        char[] chars = text.toCharArray();
        float[] advances = new float[end - start];
        paint.setTextLocale(language);
        paint.getTextRunAdvances(chars, start, end - start, start, end - start, rtl, advances, 0);
        // The shaper puts a cluster's whole advance on its first character.
        int[] starts = new int[end - start];
        int count = 0;
        for (int i = 0; i < advances.length; i++) {
            if (i == 0 || advances[i] != 0) starts[count++] = start + i;
        }
        int[] glyphs = new int[count];
        int[] indices = new int[count];
        int[] widths = new int[count];
        for (int i = 0; i < count; i++) {
            int from = starts[i];
            int to = i + 1 < count ? starts[i + 1] : end;
            int slot = rtl ? count - 1 - i : i;
            glyphs[slot] = glyph(text, start, from, to, end, rtl, language);
            indices[slot] = from;
            widths[slot] = Math.round(advances[from - start] * 64);
        }
        return new FontShaper.Run(glyphs, indices, widths);
    }

    private int glyph(String text, int runStart, int from, int to, int runEnd, boolean rtl, Locale language) {
        int before = from;
        int after = to;
        if (Character.UnicodeScript.of(text.codePointAt(from)) == Character.UnicodeScript.ARABIC) {
            // Joining looks past marks to the nearest letter on each side.
            while (before > runStart) {
                int codePoint = text.codePointBefore(before);
                before -= Character.charCount(codePoint);
                if (Character.getType(codePoint) != Character.NON_SPACING_MARK) break;
            }
            while (after < runEnd) {
                int codePoint = text.codePointAt(after);
                after += Character.charCount(codePoint);
                if (Character.getType(codePoint) != Character.NON_SPACING_MARK) break;
            }
        }
        Cluster cluster = new Cluster(text.substring(before, after), from - before, to - before, rtl, language);
        Integer known = ids.get(cluster);
        if (known != null) return known;
        clusters.add(cluster);
        ids.put(cluster, clusters.size()); // zero is the missing glyph
        return clusters.size();
    }

    @Override public FontShaper.Coverage coverage(int glyph) {
        Cluster cluster = clusters.get(glyph - 1);
        paint.setTextLocale(cluster.language());
        float advance = paint.getRunAdvance(cluster.text(), cluster.start(), cluster.end(),
                0, cluster.text().length(), cluster.rtl(), cluster.end());
        // Marks and joining strokes may reach outside the advance box.
        int originX = 2 * pixels;
        int originY = 3 * pixels;
        int width = (int) Math.ceil(advance) + 2 * originX;
        int height = 5 * pixels;
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        new Canvas(bitmap).drawTextRun(cluster.text(), cluster.start(), cluster.end(),
                0, cluster.text().length(), originX, originY, cluster.rtl(), paint);
        int[] drawn = new int[width * height];
        bitmap.getPixels(drawn, 0, width, 0, 0, width, height);
        bitmap.recycle();
        int left = width, right = -1, top = height, bottom = -1;
        for (int i = 0; i < drawn.length; i++) {
            if (drawn[i] >>> 24 == 0) continue;
            left = Math.min(left, i % width);
            right = Math.max(right, i % width);
            top = Math.min(top, i / width);
            bottom = i / width;
        }
        if (right < 0) return new FontShaper.Coverage(0, 0, 0, 0, new byte[0]);
        byte[] alpha = new byte[(right - left + 1) * (bottom - top + 1)];
        for (int y = top, i = 0; y <= bottom; y++) {
            for (int x = left; x <= right; x++) alpha[i++] = (byte) (drawn[y * width + x] >>> 24);
        }
        return new FontShaper.Coverage(right - left + 1, bottom - top + 1, left - originX, top - originY, alpha);
    }
}
