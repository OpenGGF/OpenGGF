// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

public final class Seg {
    public Vertex v1, v2;
    public int offset, angle;
    public Side sidedef;
    public Line linedef;
    /** backsector is null for a one-sided line. */
    public Sector frontsector, backsector;
}
