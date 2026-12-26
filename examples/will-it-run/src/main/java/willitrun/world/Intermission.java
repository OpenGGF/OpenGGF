// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

/** wbstartstruct_t. Episodes and maps are zero-based, as in the original. */
public final class Intermission {
    public int epsd, last, next, maxkills, maxitems, maxsecret, maxfrags, partime, pnum;
    public boolean didsecret;
    public final PlayerStats[] plyr = {new PlayerStats(), new PlayerStats(), new PlayerStats(), new PlayerStats()};

    public static final class PlayerStats {
        public boolean in;
        public int skills, sitems, ssecret, stime;
        public final int[] frags = new int[Defs.MAXPLAYERS];
    }
}
