// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

/** A colour picture with an origin: 0xAARRGGBB pixels row by row, alpha 0 is see-through. Never modified once made. */
public record Pic(int width, int height, int originX, int originY, int[] argb) {
    public Pic {
        if (width < 1 || height < 1 || argb.length != width * height) throw new IllegalArgumentException("Bad picture size");
    }

    static Pic blank(int width, int height) { return new Pic(width, height, 0, 0, new int[width * height]); }

    int at(int x, int y) { return x < 0 || y < 0 || x >= width || y >= height ? 0 : argb[y * width + x]; }

    static boolean opaque(int argb) { return argb >>> 24 != 0; }

    /** A rectangle that wraps round the edges, so a small tile can fill a big one. The origin becomes the corner. */
    Pic tile(int x, int y, int w, int h) {
        int[] out = new int[w * h];
        for (int row = 0; row < h; row++)
            for (int column = 0; column < w; column++)
                out[row * w + column] = argb[Math.floorMod(y + row, height) * width + Math.floorMod(x + column, width)];
        return new Pic(w, h, 0, 0, out);
    }

    Pic flipped() {
        int[] out = new int[argb.length];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) out[y * width + x] = argb[y * width + width - 1 - x];
        return new Pic(width, height, width - originX, originY, out);
    }

    /** Fallen on its back: a quarter turn to the right. */
    Pic toppled() {
        int[] out = new int[argb.length];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) out[x * height + height - 1 - y] = argb[y * width + x];
        return new Pic(height, width, height - 1 - originY, originX, out);
    }

    /** Nearest pixel: these are pixel drawings and must stay so. */
    Pic scaled(double scale) {
        if (scale == 1) return this;
        int w = Math.max(1, (int) Math.round(width * scale)), h = Math.max(1, (int) Math.round(height * scale));
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) out[y * w + x] = argb[y * height / h * width + x * width / w];
        return new Pic(w, h, (int) Math.round(originX * scale), (int) Math.round(originY * scale), out);
    }

    /** Cuts away empty edges; the origin stays on the same spot. */
    Pic trimmed() {
        int left = width, top = height, right = -1, bottom = -1;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                if (opaque(argb[y * width + x])) {
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                    top = Math.min(top, y);
                    bottom = y;
                }
        if (right < 0) return new Pic(1, 1, 0, 0, new int[1]);
        Pic cut = tile(left, top, right - left + 1, bottom - top + 1);
        return new Pic(cut.width, cut.height, originX - left, originY - top, cut.argb);
    }

    /** This picture with another on top, both placed by their origins and the other moved by (dx, dy). */
    Pic with(Pic over, int dx, int dy) {
        int left = Math.min(-originX, dx - over.originX), top = Math.min(-originY, dy - over.originY);
        int right = Math.max(width - originX, dx - over.originX + over.width);
        int bottom = Math.max(height - originY, dy - over.originY + over.height);
        int w = right - left;
        int[] out = new int[w * (bottom - top)];
        paint(out, w, -originX - left, -originY - top);
        over.paint(out, w, dx - over.originX - left, dy - over.originY - top);
        return new Pic(w, bottom - top, -left, -top, out);
    }

    private void paint(int[] out, int w, int x0, int y0) {
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                if (opaque(argb[y * width + x])) out[(y0 + y) * w + x0 + x] = argb[y * width + x];
    }

    /** The same drawing in another drawing's colours, darkest for darkest. Turns Green Hill's soil into its lawn. */
    Pic inColoursOf(Pic other) {
        int[] from = shades(this), to = shades(other), out = argb.clone();
        for (int i = 0; i < out.length; i++) {
            if (!opaque(out[i])) continue;
            int rank = 0;
            while (from[rank] != out[i]) rank++;
            out[i] = to[from.length == 1 ? to.length - 1 : rank * (to.length - 1) / (from.length - 1)];
        }
        return new Pic(width, height, originX, originY, out);
    }

    private static int[] shades(Pic pic) {
        return java.util.Arrays.stream(pic.argb).filter(Pic::opaque).distinct().boxed()
                .sorted(java.util.Comparator.comparingInt(Pic::brightness)).mapToInt(Integer::intValue).toArray();
    }

    static int brightness(int c) { return 3 * (c >> 16 & 255) + 6 * (c >> 8 & 255) + (c & 255); }
}
