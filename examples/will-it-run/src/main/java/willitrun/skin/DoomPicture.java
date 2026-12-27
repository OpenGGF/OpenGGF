// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import java.util.Arrays;
import willitrun.core.Wad;

/** Reads and writes Doom's picture format: columns of opaque runs, each run starting at a row below 255. */
final class DoomPicture {
    private static final int LONGEST = 128, LAST_ROW = 254;

    private DoomPicture() { }

    /** {@code left} and {@code top} are the offsets from the picture's corner to the point it is placed by. */
    static byte[] encode(Pic pic, int left, int top, Colours colours) {
        int height = Math.min(pic.height(), LAST_ROW);
        byte[] out = new byte[8 + pic.width() * (4 + 1 + 5 * (height / 2 + 1) + height)];
        i16(out, 0, pic.width());
        i16(out, 2, height);
        i16(out, 4, left);
        i16(out, 6, top);
        int at = 8 + 4 * pic.width();
        for (int x = 0; x < pic.width(); x++) {
            i16(out, 8 + 4 * x, at);
            i16(out, 10 + 4 * x, at >> 16);
            for (int y = 0; y < height; y++) {
                if (!Pic.opaque(pic.at(x, y))) continue;
                int start = y, length = at + 1;
                out[at] = (byte) y;
                at += 3;
                while (y < height && y - start < LONGEST && Pic.opaque(pic.at(x, y))) out[at++] = colours.index(pic.at(x, y++));
                out[length] = (byte) (y - start);
                // The byte each side of a run repeats its end: a scaled column may read one past it.
                out[length + 1] = out[length + 2];
                out[at] = out[at - 1];
                at++;
                y--;
            }
            out[at++] = -1;
        }
        return Arrays.copyOf(out, at);
    }

    /** The same picture with every pixel's colour number looked up in {@code map}. */
    static byte[] recolour(byte[] picture, byte[] map) {
        byte[] out = picture.clone();
        boolean[] done = new boolean[out.length];
        for (int x = 0, width = Wad.i16(out, 0); x < width; x++) {
            int post = Wad.i32(out, 8 + 4 * x);
            while (!done[post] && out[post] != -1) {
                done[post] = true;
                int end = post + Wad.u8(out, post + 1) + 4;
                for (int i = post + 2; i < end; i++) out[i] = map[out[i] & 255];
                post = end;
            }
        }
        return out;
    }

    /** Whether the bytes are a picture; WADs do not say what a lump is. */
    static boolean valid(byte[] b) {
        if (b.length < 13) return false;
        int width = Wad.i16(b, 0), height = Wad.i16(b, 2);
        if (width < 1 || width > 1024 || height < 1 || height > 1024 || b.length < 8 + 4 * width) return false;
        for (int x = 0; x < width; x++) {
            int post = Wad.i32(b, 8 + 4 * x);
            if (post < 8 + 4 * width || post >= b.length) return false;
            while (b[post] != -1) {
                if (post + 1 >= b.length) return false;
                post += Wad.u8(b, post + 1) + 4;
                if (post >= b.length) return false;
            }
        }
        return true;
    }

    private static void i16(byte[] b, int at, int value) {
        b[at] = (byte) value;
        b[at + 1] = (byte) (value >> 8);
    }
}
