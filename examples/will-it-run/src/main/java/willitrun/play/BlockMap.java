// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.world.Defs.*;

import java.util.Arrays;
import willitrun.core.Fixed;
import willitrun.world.GameState;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Sector;

/**
 * p_maputl.c: which things and lines are where. Holds the original's globals as fields, because a visitor may start
 * another walk (a shot wakes a monster, which moves at once) and the outer code then sees the inner walk's values.
 */
final class BlockMap {
    static final int BLOCK_SHIFT = 23;
    /** The largest radius a block walk allows for beyond a box's own edges. */
    static final int MAXRADIUS = 32 * FRACUNIT;
    static final int ADD_LINES = 1, ADD_THINGS = 2;

    interface LineVisitor { boolean visit(Line line); }
    interface ThingVisitor { boolean visit(Mobj thing); }
    interface TraceVisitor { boolean visit(Intercept hit); }

    /** Something a trace crosses: a line, or a thing when {@code line} is null. */
    static final class Intercept {
        int frac;
        Line line;
        Mobj thing;
    }

    /** Set by {@link #lineOpening}. A one-sided line only clears {@code openRange}, as in the original. */
    int openTop, openBottom, openRange, lowFloor;
    final Divline trace = new Divline();

    private final GameState game;
    private final Divline crossing = new Divline();
    /** Grows past the original's 128: the memory that vanilla overwrote then is not emulated. */
    private Intercept[] intercepts = new Intercept[0];
    private int interceptCount;
    private final LineVisitor addLine = this::addLineIntercept;
    private final ThingVisitor addThing = this::addThingIntercept;

    BlockMap(GameState game) { this.game = game; }

    int blockX(int x) { return (x - game.level.blockOriginX) >> BLOCK_SHIFT; }
    int blockY(int y) { return (y - game.level.blockOriginY) >> BLOCK_SHIFT; }

    /** P_LineOpening: the gap between the two sectors of a line. */
    void lineOpening(Line line) {
        if (line.sidenum[1] == -1) {
            openRange = 0;
            return;
        }
        Sector front = line.frontsector, back = line.backsector;
        openTop = Math.min(front.ceilingheight, back.ceilingheight);
        openBottom = Math.max(front.floorheight, back.floorheight);
        lowFloor = Math.min(front.floorheight, back.floorheight);
        openRange = openTop - openBottom;
    }

    /** P_UnsetThingPosition. The thing keeps its own links, so a walk that is standing on it can go on. */
    void unlink(Mobj thing) {
        if ((thing.flags & MF_NOSECTOR) == 0) {
            if (thing.snext != null) thing.snext.sprev = thing.sprev;
            if (thing.sprev != null) thing.sprev.snext = thing.snext;
            else thing.subsector.sector.thinglist = thing.snext;
        }
        if ((thing.flags & MF_NOBLOCKMAP) == 0) {
            if (thing.bnext != null) thing.bnext.bprev = thing.bprev;
            if (thing.bprev != null) {
                thing.bprev.bnext = thing.bnext;
            } else {
                int block = blockAt(thing);
                if (block >= 0) game.level.blocklinks[block] = thing.bnext;
            }
        }
    }

    /** P_SetThingPosition. */
    void link(Mobj thing) {
        Level level = game.level;
        thing.subsector = level.subsectorAt(thing.x, thing.y);
        if ((thing.flags & MF_NOSECTOR) == 0) {
            Sector sector = thing.subsector.sector;
            thing.sprev = null;
            thing.snext = sector.thinglist;
            if (sector.thinglist != null) sector.thinglist.sprev = thing;
            sector.thinglist = thing;
        }
        if ((thing.flags & MF_NOBLOCKMAP) == 0) {
            int block = blockAt(thing);
            thing.bprev = thing.bnext = null;
            if (block >= 0) {
                Mobj first = level.blocklinks[block];
                thing.bnext = first;
                if (first != null) first.bprev = thing;
                level.blocklinks[block] = thing;
            }
        }
    }

    /** The block a thing's centre is in, or -1 off the map. */
    private int blockAt(Mobj thing) {
        Level level = game.level;
        int x = blockX(thing.x), y = blockY(thing.y);
        return x >= 0 && x < level.blockWidth && y >= 0 && y < level.blockHeight ? y * level.blockWidth + x : -1;
    }

    /**
     * P_BlockLinesIterator: false as soon as the visitor says so. Lines already stamped with the current validcount
     * are skipped, so bump that once before a walk over several blocks.
     */
    boolean lines(int x, int y, LineVisitor visitor) {
        Level level = game.level;
        if (x < 0 || y < 0 || x >= level.blockWidth || y >= level.blockHeight) return true;
        int[] map = level.blockmap;
        for (int at = map[4 + y * level.blockWidth + x] & 0xffff; map[at] != -1; at++) {
            Line line = level.lines[map[at]];
            if (line.validcount == level.validcount) continue;
            line.validcount = level.validcount;
            if (!visitor.visit(line)) return false;
        }
        return true;
    }

    /** P_BlockThingsIterator. */
    boolean things(int x, int y, ThingVisitor visitor) {
        Level level = game.level;
        if (x < 0 || y < 0 || x >= level.blockWidth || y >= level.blockHeight) return true;
        for (Mobj thing = level.blocklinks[y * level.blockWidth + x]; thing != null; thing = thing.bnext)
            if (!visitor.visit(thing)) return false;
        return true;
    }

    /** P_PathTraverse: visits what the trace crosses, nearest first; false when a visitor stopped it. */
    boolean traverse(int x1, int y1, int x2, int y2, int what, TraceVisitor visitor) {
        Level level = game.level;
        level.validcount++;
        interceptCount = 0;
        // Never start exactly on a block edge.
        if (((x1 - level.blockOriginX) & ((1 << BLOCK_SHIFT) - 1)) == 0) x1 += FRACUNIT;
        if (((y1 - level.blockOriginY) & ((1 << BLOCK_SHIFT) - 1)) == 0) y1 += FRACUNIT;
        trace.set(x1, y1, x2 - x1, y2 - y1);

        x1 -= level.blockOriginX;
        y1 -= level.blockOriginY;
        x2 -= level.blockOriginX;
        y2 -= level.blockOriginY;
        int mapX = x1 >> BLOCK_SHIFT, mapY = y1 >> BLOCK_SHIFT;
        int endX = x2 >> BLOCK_SHIFT, endY = y2 >> BLOCK_SHIFT;
        int stepX = Integer.compare(endX, mapX), stepY = Integer.compare(endY, mapY);
        int yStep = stepX == 0 ? 256 * FRACUNIT : Fixed.div(y2 - y1, Math.abs(x2 - x1));
        int xStep = stepY == 0 ? 256 * FRACUNIT : Fixed.div(x2 - x1, Math.abs(y2 - y1));
        int yIntercept = (y1 >> 7) + Fixed.mul(toEdge(x1, stepX), yStep);
        int xIntercept = (x1 >> 7) + Fixed.mul(toEdge(y1, stepY), xStep);

        // The count stops a rounding error from running past the end block.
        for (int count = 0; count < 64; count++) {
            if ((what & ADD_LINES) != 0) lines(mapX, mapY, addLine);
            if ((what & ADD_THINGS) != 0) things(mapX, mapY, addThing);
            if (mapX == endX && mapY == endY) break;
            if (yIntercept >> 16 == mapY) {
                yIntercept += yStep;
                mapX += stepX;
            } else if (xIntercept >> 16 == mapX) {
                xIntercept += xStep;
                mapY += stepY;
            }
        }
        return visitIntercepts(visitor);
    }

    /** The part of a block still ahead of a trace that starts at {@code at}. */
    private static int toEdge(int at, int step) {
        int within = (at >> 7) & (FRACUNIT - 1);
        return step > 0 ? FRACUNIT - within : step < 0 ? within : FRACUNIT;
    }

    /** PIT_AddLineIntercepts. */
    private boolean addLineIntercept(Line line) {
        int s1, s2;
        // Two routines, because each is imprecise where the other is not.
        if (trace.dx > 16 * FRACUNIT || trace.dy > 16 * FRACUNIT || trace.dx < -16 * FRACUNIT || trace.dy < -16 * FRACUNIT) {
            s1 = trace.side(line.v1.x, line.v1.y);
            s2 = trace.side(line.v2.x, line.v2.y);
        } else {
            s1 = Divline.side(trace.x, trace.y, line);
            s2 = Divline.side(trace.x + trace.dx, trace.y + trace.dy, line);
        }
        if (s1 == s2) return true;
        crossing.set(line.v1.x, line.v1.y, line.dx, line.dy);
        add(line, null);
        return true;
    }

    /** PIT_AddThingIntercepts: tests the diagonal of the thing's box that faces the trace. */
    private boolean addThingIntercept(Mobj thing) {
        boolean falling = (trace.dx ^ trace.dy) > 0;
        int r = thing.radius;
        int x1 = thing.x - r, x2 = thing.x + r;
        int y1 = falling ? thing.y + r : thing.y - r, y2 = falling ? thing.y - r : thing.y + r;
        if (trace.side(x1, y1) == trace.side(x2, y2)) return true;
        crossing.set(x1, y1, x2 - x1, y2 - y1);
        add(null, thing);
        return true;
    }

    private void add(Line line, Mobj thing) {
        int frac = trace.intercept(crossing);
        if (frac < 0) return; // behind the start
        if (interceptCount == intercepts.length) {
            intercepts = Arrays.copyOf(intercepts, intercepts.length + 64);
            for (int i = interceptCount; i < intercepts.length; i++) intercepts[i] = new Intercept();
        }
        Intercept hit = intercepts[interceptCount++];
        hit.frac = frac;
        hit.line = line;
        hit.thing = thing;
    }

    /** P_TraverseIntercepts: the first of equals wins, so entry order matters. */
    private boolean visitIntercepts(TraceVisitor visitor) {
        for (int left = interceptCount; left > 0; left--) {
            int nearest = Integer.MAX_VALUE;
            Intercept in = null;
            for (int i = 0; i < interceptCount; i++) {
                if (intercepts[i].frac < nearest) {
                    nearest = intercepts[i].frac;
                    in = intercepts[i];
                }
            }
            if (nearest > FRACUNIT) return true;
            if (!visitor.visit(in)) return false;
            in.frac = Integer.MAX_VALUE;
        }
        return true;
    }
}
