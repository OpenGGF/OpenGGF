// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

public final class Sector {
    public int index;
    public int floorheight, ceilingheight, floorpic, ceilingpic, lightlevel, special, tag;
    /** Heights a tic ago, for drawing between tics only. */
    public int prevFloor, prevCeiling;
    public int soundtraversed;
    public Mobj soundtarget;
    /** Block map box: Defs.BOXTOP, BOXBOTTOM, BOXLEFT, BOXRIGHT. */
    public final int[] blockbox = new int[4];
    /** Where the sector's sounds come from. */
    public int soundX, soundY;
    public int validcount;
    public Mobj thinglist;
    /** The thinker moving this sector, or null. */
    public Thinker specialdata;
    public Line[] lines;
}
