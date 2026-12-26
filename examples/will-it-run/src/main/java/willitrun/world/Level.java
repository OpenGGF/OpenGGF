// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

/** The loaded map. A new instance per level load. */
public final class Level {
    public Vertex[] vertexes;
    public Sector[] sectors;
    public Side[] sides;
    public Line[] lines;
    public SubSector[] subsectors;
    public Node[] nodes;
    public Seg[] segs;
    public MapThing[] things;
    /** The BLOCKMAP lump as signed words; line lists start at {@code blockmap[4 + y * width + x]}. */
    public int[] blockmap;
    public int blockWidth, blockHeight, blockOriginX, blockOriginY;
    /** First thing in each block. */
    public Mobj[] blocklinks;
    public byte[] reject;
    public final Thinkers thinkers = new Thinkers();
    /** Bumped before every walk that marks lines or sectors as seen. */
    public int validcount = 1;

    /** R_PointOnSide: 0 front, 1 back. */
    public static int pointOnSide(int x, int y, Node node) {
        if (node.dx == 0) return (x <= node.x ? node.dy > 0 : node.dy < 0) ? 1 : 0;
        if (node.dy == 0) return (y <= node.y ? node.dx < 0 : node.dx > 0) ? 1 : 0;
        int dx = x - node.x, dy = y - node.y;
        if ((node.dy ^ node.dx ^ dx ^ dy) < 0) return (node.dy ^ dx) < 0 ? 1 : 0;
        int left = willitrun.core.Fixed.mul(node.dy >> 16, dx);
        int right = willitrun.core.Fixed.mul(dy, node.dx >> 16);
        return right < left ? 0 : 1;
    }

    /** R_PointInSubsector. */
    public SubSector subsectorAt(int x, int y) {
        if (nodes.length == 0) return subsectors[0];
        int n = nodes.length - 1;
        while ((n & Node.SUBSECTOR) == 0) n = nodes[n].children[pointOnSide(x, y, nodes[n])];
        return subsectors[n & ~Node.SUBSECTOR];
    }
}
