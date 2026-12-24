// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import java.util.Arrays;
import willitrun.Doom;
import willitrun.api.Video;
import willitrun.core.Screen;
import willitrun.core.Wad;

/** v_video.c and i_video.c's palette: pictures, fills and colours. The original stopped on a picture that left the
 * screen; here it is clipped, because wide and tall screens move things around. */
public final class Pictures implements Video {
    private final Doom doom;
    private final Wad wad;
    /** By page, then gamma level. */
    private int[][][] colours;

    public Pictures(Doom doom) {
        this.doom = doom;
        wad = doom.wad;
        reload();
    }

    @Override public void reload() { colours = new int[wad.size(wad.num("PLAYPAL")) / 768][doom.tables.gamma.length][]; }

    @Override public void patch(Screen to, int x, int y, int lump) { draw(to, x, y, wad.lump(lump), false); }
    @Override public void patchFlipped(Screen to, int x, int y, int lump) { draw(to, x, y, wad.lump(lump), true); }
    @Override public int patchWidth(int lump) { return Wad.i16(wad.lump(lump), 0); }
    @Override public int patchHeight(int lump) { return Wad.i16(wad.lump(lump), 2); }
    @Override public int patchLeft(int lump) { return Wad.i16(wad.lump(lump), 4); }
    @Override public int patchTop(int lump) { return Wad.i16(wad.lump(lump), 6); }

    /** V_DrawPatch: a picture is a list of columns, each a list of opaque posts ending with 255. */
    private static void draw(Screen to, int x, int y, byte[] picture, boolean flip) {
        int width = Wad.i16(picture, 0);
        x -= Wad.i16(picture, 4);
        y -= Wad.i16(picture, 6);
        int end = Math.min(width, to.width - x);
        for (int column = Math.max(0, -x); column < end; column++) {
            int post = Wad.i32(picture, 8 + 4 * (flip ? width - 1 - column : column));
            for (; picture[post] != -1; post += Wad.u8(picture, post + 1) + 4) {
                int top = y + Wad.u8(picture, post);
                int from = Math.max(0, -top), until = Math.min(Wad.u8(picture, post + 1), to.height - top);
                int dest = (top + from) * to.width + x + column;
                for (int i = from; i < until; i++, dest += to.width) to.pixels[dest] = picture[post + 3 + i];
            }
        }
    }

    @Override public void fill(Screen to, int x, int y, int width, int height, int colour) {
        int left = Math.max(x, 0), right = Math.min(x + width, to.width), bottom = Math.min(y + height, to.height);
        if (left >= right) return;
        for (int row = Math.max(y, 0); row < bottom; row++)
            Arrays.fill(to.pixels, row * to.width + left, row * to.width + right, (byte) colour);
    }

    @Override public void tile(Screen to, int x, int y, int width, int height, String flat) {
        byte[] source = wad.lump(flat);
        int left = Math.max(x, 0), right = Math.min(x + width, to.width), bottom = Math.min(y + height, to.height);
        for (int row = Math.max(y, 0); row < bottom; row++) {
            int line = (row & 63) << 6, dest = row * to.width + left;
            for (int column = left; column < right; column++) to.pixels[dest++] = source[line + (column & 63)];
        }
    }

    /** I_SetPalette. The VGA card kept six bits per channel, so the bottom two are dropped. */
    @Override public int[] argb(int playpalPage, int gamma) {
        int[] page = colours[playpalPage][gamma];
        if (page == null) {
            byte[] playpal = wad.lump("PLAYPAL"), bright = doom.tables.gamma[gamma];
            page = new int[256];
            for (int i = 0, at = playpalPage * 768; i < 256; i++, at += 3) {
                int red = bright[playpal[at] & 255] & 0xfc, green = bright[playpal[at + 1] & 255] & 0xfc;
                page[i] = 0xff000000 | red << 16 | green << 8 | bright[playpal[at + 2] & 255] & 0xfc;
            }
            colours[playpalPage][gamma] = page;
        }
        return page;
    }
}
