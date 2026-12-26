// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

public final class Node {
    /** Set in a child number that names a subsector. */
    public static final int SUBSECTOR = 0x8000;
    public int x, y, dx, dy;
    public final int[][] bbox = new int[2][4];
    /** Unsigned 16-bit child numbers. */
    public final int[] children = new int[2];
}
