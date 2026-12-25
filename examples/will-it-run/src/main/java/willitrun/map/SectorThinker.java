// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.map;

import willitrun.world.Sector;
import willitrun.world.Thinker;

/** Something that changes a sector over time. Its whole state is the sector and a few numbers, for save games. */
public abstract class SectorThinker extends Thinker {
    public static final int DOOR = 0, FLOOR = 1, CEILING = 2, PLAT = 3, FIRE_FLICKER = 4, LIGHT_FLASH = 5, STROBE = 6,
            GLOW = 7;
    final Sector sector;

    SectorThinker(Sector sector) { this.sector = sector; }

    /** DOOR and friends. */
    public abstract int kind();
    public Sector sector() { return sector; }
    public abstract int[] state();
    /** The reverse of {@link #state}. */
    public abstract void restore(int[] state);
}
