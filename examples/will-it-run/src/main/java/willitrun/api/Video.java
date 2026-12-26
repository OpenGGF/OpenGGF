// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

import willitrun.core.Screen;

/** v_video.c: flat pictures. Coordinates are real screen pixels; drawing outside the screen is clipped. */
public interface Video {
    /** V_DrawPatch: a WAD picture, honouring its own offsets. */
    void patch(Screen to, int x, int y, int lump);
    /** V_DrawPatchFlipped. */
    void patchFlipped(Screen to, int x, int y, int lump);
    int patchWidth(int lump);
    int patchHeight(int lump);
    int patchLeft(int lump);
    int patchTop(int lump);
    void fill(Screen to, int x, int y, int width, int height, int colour);
    /** Tiles a 64x64 flat over a rectangle, aligned to the screen's top-left. */
    void tile(Screen to, int x, int y, int width, int height, String flat);
    /** The 256 opaque ARGB colours of a PLAYPAL page at a gamma level (0-4). Cached; do not modify. */
    int[] argb(int playpalPage, int gamma);
    /** Forgets cached colours and pictures after {@link willitrun.core.Wad#skin}. */
    default void reload() { }
}
