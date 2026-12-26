// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

public final class Line {
    public int index;
    public Vertex v1, v2;
    public int dx, dy, flags, special, tag;
    /** Side numbers; [1] is -1 for a one-sided line. */
    public final int[] sidenum = new int[2];
    public final int[] bbox = new int[4];
    /** Defs.ST_HORIZONTAL and friends. */
    public int slopetype;
    public Sector frontsector, backsector;
    public int validcount;
}
