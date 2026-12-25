// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

/** One entry in the level's think list: a {@link Mobj} or a moving sector, light and so on. */
public abstract class Thinker {
    public Thinker prev, next;
    /** Set by {@link Thinkers#remove}; the list unlinks it when the walk reaches it, as the original does. */
    public boolean removed;

    /** One tic. Never called once removed. */
    public abstract void think();
}
