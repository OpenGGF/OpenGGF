// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

import willitrun.info.State;

/** pspdef_t: a weapon sprite layer. {@code state} is null when the layer is off. */
public final class PspDef {
    public State state;
    public int tics, sx, sy;
}
