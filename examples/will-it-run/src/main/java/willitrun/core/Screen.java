// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.core;

/**
 * A picture of palette indices, row by row. 320x200 is the original's size and must stay pixel-exact with it;
 * the mod shows W x 224 (W = 320, 352, 400, 528 or 800), so nothing may assume 320 or 200.
 */
public final class Screen {
    public final int width;
    public final int height;
    public final byte[] pixels;
    /** PLAYPAL page (0-13: pain, pickup and suit tints), set by the status bar. */
    public int palette;

    public Screen(int width, int height) {
        this.width = width;
        this.height = height;
        pixels = new byte[width * height];
    }

    /** Left edge of a centred 320-wide layout. */
    public int left() { return (width - 320) / 2; }

    /** Top edge of a centred 200-high layout (full-screen pictures, menus). The status bar sits at height - 32. */
    public int top() { return (height - 200) / 2; }
}
