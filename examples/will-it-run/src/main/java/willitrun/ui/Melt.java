// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import willitrun.core.Rng;
import willitrun.core.Screen;

/** f_wipe.c: the old picture runs down the screen in two-pixel columns. */
final class Melt {
    /** The original draws 320 random numbers and uses half; wider screens use the rest, then the same ones backwards. */
    private static final int COLUMNS = 320;
    private final int[] fall = new int[COLUMNS];
    private byte[] start = new byte[0];
    private int width, height;
    private boolean active;

    boolean active() { return active; }

    void stop() { active = false; }

    /** wipe_initMelt; {@code picture} is copied. */
    void begin(byte[] picture, int width, int height, Rng rng) {
        if (start.length != picture.length) start = new byte[picture.length];
        System.arraycopy(picture, 0, start, 0, picture.length);
        this.width = width;
        this.height = height;
        fall[0] = -(rng.misc() % 16);
        for (int i = 1; i < COLUMNS; i++) {
            int y = fall[i - 1] + rng.misc() % 3 - 1;
            fall[i] = y > 0 ? 0 : y == -16 ? -15 : y;
        }
        active = true;
        // The first picture of the melt has already moved one tic.
        tick();
    }

    /** wipe_doMelt, one tic. */
    void tick() {
        if (!active) return;
        active = false;
        for (int i = 0; i < Math.min(COLUMNS, (width + 1) / 2); i++) {
            if (fall[i] < 0) fall[i]++;
            else if (fall[i] < height) fall[i] = Math.min(height, fall[i] + (fall[i] < 16 ? fall[i] + 1 : 8));
            else continue;
            active = true;
        }
    }

    /** Lays what is left of the old picture over the new one. */
    void draw(Screen to) {
        if (!active || to.width != width || to.height != height) return;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                int column = x >> 1;
                int from = y - Math.max(0, fall[column < COLUMNS ? column : 2 * COLUMNS - 1 - column]);
                if (from >= 0) to.pixels[row + x] = start[from * width + x];
            }
        }
    }
}
