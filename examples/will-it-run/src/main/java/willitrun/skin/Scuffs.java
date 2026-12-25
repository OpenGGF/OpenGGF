// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

/**
 * The dirt a fight leaves on Sonic: the less health, the more marks, always in the same places. The marks become part
 * of a picture when it is made, and pictures are kept, so a dirty Sonic costs no more to draw than a clean one.
 */
final class Scuffs {
    /** The state he is in just before he falls. */
    static final int WORST = 4;
    private static final int DIRT = 0x7a5430, RIM = 0x543824;

    /** Its middle in sixteenths of the figure, its reach in pixels, and the level that brings it. */
    private record Mark(double x, double y, double across, double down, int from) { }

    /** Made when asked for, as the mod validator allows no static objects; that is once per picture. */
    private static Mark[] marks() {
        return new Mark[] {
                new Mark(4, 6.5, 3, 1.9, 1), new Mark(12.5, 3.5, 2.4, 1.7, 1),
                new Mark(8.5, 1.5, 2.6, 1.5, 2), new Mark(3, 10.5, 2.6, 1.9, 2), new Mark(12.5, 10.8, 2.2, 1.6, 2),
                new Mark(6.5, 12.5, 2.6, 1.6, 3), new Mark(14, 7.2, 1.8, 2.2, 3), new Mark(1.5, 4, 2.4, 1.7, 3),
                new Mark(10, 14.2, 2.8, 1.8, 4), new Mark(5.5, 3, 2.2, 1.6, 4), new Mark(10.5, 5.8, 1.7, 1.4, 4), new Mark(2, 14, 2.6, 1.8, 4)};
    }

    private Scuffs() { }

    /** 0 for unhurt to 4, in the steps the status bar's face takes. */
    static int level(int health) { return (100 - Math.clamp(health, 0, 100)) * 5 / 101; }

    /** The same picture with the marks of a level on it. */
    static Pic on(Pic clean, int level) {
        if (level <= 0) return clean;
        int w = clean.width(), h = clean.height();
        int[] out = clean.argb().clone();
        for (Mark mark : marks()) {
            if (mark.from > level) continue;
            double middleX = mark.x * w / 16, middleY = mark.y * h / 16;
            for (int y = Math.max(0, (int) (middleY - mark.down * 1.2)); y < Math.min(h, middleY + mark.down * 1.2); y++)
                for (int x = Math.max(0, (int) (middleX - mark.across * 1.2)); x < Math.min(w, middleX + mark.across * 1.2); x++) {
                    double dx = (x + 0.5 - middleX) / mark.across, dy = (y + 0.5 - middleY) / mark.down;
                    // The last part frays the edge.
                    double far = dx * dx + dy * dy + (x * 7 + y * 13) % 8 / 20.0;
                    if (far < 1.3 && takesDirt(clean.argb()[y * w + x], y < h * 0.55)) out[y * w + x] = dirty(clean.argb()[y * w + x], far < 0.95 ? DIRT : RIM);
                }
        }
        return new Pic(w, h, clean.originX(), clean.originY(), out);
    }

    /** Not the outline, and not the whites of his eyes. */
    private static boolean takesDirt(int c, boolean upper) {
        int red = c >> 16 & 255, green = c >> 8 & 255, blue = c & 255;
        return Pic.opaque(c) && Math.max(red, Math.max(green, blue)) >= 70 && !(upper && Math.min(red, Math.min(green, blue)) > 170);
    }

    /** Some of the colour underneath still shows. */
    private static int dirty(int c, int dirt) {
        int out = 0xff;
        for (int shift = 16; shift >= 0; shift -= 8) out = out << 8 | ((c >> shift & 255) + 4 * (dirt >> shift & 255)) / 5;
        return out;
    }
}
