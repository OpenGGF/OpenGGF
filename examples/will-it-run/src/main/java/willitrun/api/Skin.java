// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

import willitrun.core.Screen;
import willitrun.world.Player;

/**
 * Replacement pictures for one level's look, such as art read from a Sonic ROM. It changes what things look like and
 * nothing else: lump numbers, texture names, texture heights and flat numbers stay the WAD's, so the simulation (and
 * a recorded demo) cannot tell. Every method returns null to keep the WAD's own picture.
 */
public interface Skin {
    /** New bytes for a picture, flat, PLAYPAL or COLORMAP lump, in the lump's own format. */
    byte[] lump(int lump);

    /** New pixels for a wall texture of the given size, or for a sky. */
    Wall wall(String texture, int width, int height);

    /**
     * Opaque wall columns: 128 bytes each, top to bottom, left to right. {@code width} is a power of two; a sky may be
     * up to 1024 columns, which is once round the horizon. Other textures keep the width they were asked for.
     */
    record Wall(int width, byte[] columns) { }

    /** What the message line says instead of the WAD's text. */
    default String message(String text) { return text; }

    /**
     * Draws in front of the finished view, where the weapon was, with colour numbers looked up from {@code light} on in
     * the COLORMAP lump. The rectangle is the view's place on the screen; {@code tic} counts since the level began.
     */
    default void overView(Screen to, int left, int top, int width, int height, Player player, int light, int tic) { }
}
