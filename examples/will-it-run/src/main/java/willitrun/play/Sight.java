// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.world.Defs.ML_TWOSIDED;

import willitrun.core.Fixed;
import willitrun.world.GameState;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Node;
import willitrun.world.Sector;
import willitrun.world.Seg;
import willitrun.world.SubSector;

/** p_sight.c: can one thing see another? Walks the BSP from eye to target, narrowing the slopes that still fit. */
final class Sight {
    private final GameState game;
    private final Divline trace = new Divline();
    private final Divline wall = new Divline();
    private int targetX, targetY, eyeZ, topSlope, bottomSlope;

    Sight(GameState game) { this.game = game; }

    /** P_CheckSight. */
    boolean check(Mobj from, Mobj to) {
        Level level = game.level;
        int pair = from.subsector.sector.index * level.sectors.length + to.subsector.sector.index;
        if ((level.reject[pair >> 3] & 1 << (pair & 7)) != 0) return false;
        level.validcount++;
        eyeZ = from.z + from.height - (from.height >> 2);
        topSlope = to.z + to.height - eyeZ;
        bottomSlope = to.z - eyeZ;
        trace.set(from.x, from.y, to.x - from.x, to.y - from.y);
        targetX = to.x;
        targetY = to.y;
        return crossNode(level.nodes.length == 0 ? Node.SUBSECTOR : level.nodes.length - 1);
    }

    /** P_CrossBSPNode. */
    private boolean crossNode(int number) {
        if ((number & Node.SUBSECTOR) != 0) return crossSubsector(game.level.subsectors[number & ~Node.SUBSECTOR]);
        Node node = game.level.nodes[number];
        int side = side(trace.x, trace.y, node.x, node.y, node.dx, node.dy);
        if (side == 2) side = 0; // "on" crosses both sides
        if (!crossNode(node.children[side])) return false;
        if (side == side(targetX, targetY, node.x, node.y, node.dx, node.dy)) return true;
        return crossNode(node.children[side ^ 1]);
    }

    /** P_CrossSubsector. */
    private boolean crossSubsector(SubSector sub) {
        Level level = game.level;
        for (int i = 0; i < sub.numlines; i++) {
            Seg seg = level.segs[sub.firstline + i];
            Line line = seg.linedef;
            if (line.validcount == level.validcount) continue;
            line.validcount = level.validcount;
            if (side(line.v1.x, line.v1.y, trace) == side(line.v2.x, line.v2.y, trace)) continue;
            wall.set(line.v1.x, line.v1.y, line.v2.x - line.v1.x, line.v2.y - line.v1.y);
            if (side(trace.x, trace.y, wall) == side(targetX, targetY, wall)) continue;
            if (line.backsector == null || (line.flags & ML_TWOSIDED) == 0) return false;

            Sector front = seg.frontsector, back = seg.backsector;
            if (front.floorheight == back.floorheight && front.ceilingheight == back.ceilingheight) continue;
            int openTop = Math.min(front.ceilingheight, back.ceilingheight);
            int openBottom = Math.max(front.floorheight, back.floorheight);
            if (openBottom >= openTop) return false;
            int frac = trace.intercept(wall);
            if (front.floorheight != back.floorheight)
                bottomSlope = Math.max(bottomSlope, Fixed.div(openBottom - eyeZ, frac));
            if (front.ceilingheight != back.ceilingheight)
                topSlope = Math.min(topSlope, Fixed.div(openTop - eyeZ, frac));
            if (topSlope <= bottomSlope) return false;
        }
        return true;
    }

    private static int side(int px, int py, Divline line) { return side(px, py, line.x, line.y, line.dx, line.dy); }

    /** P_DivlineSide: 0 front, 1 back, 2 on the line. Whole map units only, unlike the other side tests. */
    private static int side(int px, int py, int x, int y, int dx, int dy) {
        if (dx == 0) {
            if (px == x) return 2;
            return (px <= x ? dy > 0 : dy < 0) ? 1 : 0;
        }
        if (dy == 0) {
            if (px == y) return 2; // the original compares x here; monsters' sight depends on it
            return (py <= y ? dx < 0 : dx > 0) ? 1 : 0;
        }
        int left = (dy >> 16) * ((px - x) >> 16);
        int right = ((py - y) >> 16) * (dx >> 16);
        return right < left ? 0 : left == right ? 2 : 1;
    }
}
