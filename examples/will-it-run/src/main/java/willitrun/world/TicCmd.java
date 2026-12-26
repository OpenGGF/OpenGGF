// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

/** ticcmd_t: one tic of player input. angleturn is a signed 16-bit value. */
public final class TicCmd {
    public int forwardmove, sidemove, angleturn, buttons;

    public void set(TicCmd o) {
        forwardmove = o.forwardmove;
        sidemove = o.sidemove;
        angleturn = o.angleturn;
        buttons = o.buttons;
    }
}
