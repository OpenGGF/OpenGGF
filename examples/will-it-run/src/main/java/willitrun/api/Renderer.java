// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

import willitrun.core.Screen;
import willitrun.world.Player;

/** r_main.c: the player's view. Never changes simulation state and never draws from {@code Rng.play}. */
public interface Renderer {
    /** After a level loads: sky, sprites and light tables. */
    void levelLoaded();
    /**
     * Draws the view. {@code blocks} is the original's screen size (3-11; 10 leaves only the status bar, 11 is full
     * screen). {@code frac} (0..FRACUNIT) blends from last tic's positions to this one's; FRACUNIT is the original.
     */
    void view(Player player, Screen to, int blocks, int frac);
    /** R_FillBackScreen and R_DrawViewBorder: the frame around a reduced view. */
    void border(Screen to, int blocks);
}
