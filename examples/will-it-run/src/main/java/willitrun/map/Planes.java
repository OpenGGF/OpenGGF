// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.map;

import willitrun.Doom;
import willitrun.world.Defs;
import willitrun.world.Line;
import willitrun.world.Sector;

/** Moving a floor or ceiling, and looking at the sectors around one. */
final class Planes {
    /** Results of {@link #move}. */
    static final int OK = 0, CRUSHED = 1, ARRIVED = 2;
    /**
     * Stairs never set their crush field, so in the original it held whatever was in memory: hurting what is in the
     * way (non-zero) without pushing on through it (not exactly 1).
     */
    static final int NO_CRUSH = 0, CRUSH = 1, STAIR_CRUSH = 10;

    private final Doom doom;

    Planes(Doom doom) { this.doom = doom; }

    /** T_MovePlane. */
    int move(Sector s, int speed, int destination, int crush, boolean ceiling, int direction) {
        int last = ceiling ? s.ceilingheight : s.floorheight;
        int next = direction < 0 ? last - speed : last + speed;
        boolean arrived = direction < 0 ? next < destination : next > destination;
        boolean blocked = set(s, arrived ? destination : next, crush, ceiling);
        if (arrived) {
            if (blocked) set(s, last, crush, ceiling);
            return ARRIVED;
        }
        // A rising ceiling is never held back.
        if (!blocked || ceiling && direction > 0) return OK;
        if (crush == CRUSH && (ceiling || direction > 0)) return CRUSHED;
        set(s, last, crush, ceiling);
        return CRUSHED;
    }

    private boolean set(Sector s, int height, int crush, boolean ceiling) {
        if (ceiling) s.ceilingheight = height;
        else s.floorheight = height;
        return doom.actors.changeSector(s, crush != NO_CRUSH);
    }

    /** P_FindSectorFromLineTag: the next sector number with this tag after {@code start}, or -1. */
    int nextTagged(int tag, int start) {
        Sector[] sectors = doom.game.level.sectors;
        for (int i = start + 1; i < sectors.length; i++) if (sectors[i].tag == tag) return i;
        return -1;
    }

    /** getNextSector: null for a one-sided line. */
    static Sector across(Line line, Sector from) {
        if ((line.flags & Defs.ML_TWOSIDED) == 0) return null;
        return line.frontsector == from ? line.backsector : line.frontsector;
    }

    static int lowestFloor(Sector s) {
        int height = s.floorheight;
        for (Line l : s.lines) {
            Sector other = across(l, s);
            if (other != null && other.floorheight < height) height = other.floorheight;
        }
        return height;
    }

    static int highestFloor(Sector s) {
        int height = -500 << 16;
        for (Line l : s.lines) {
            Sector other = across(l, s);
            if (other != null && other.floorheight > height) height = other.floorheight;
        }
        return height;
    }

    /** P_FindNextHighestFloor. The original crashes on a 23rd higher neighbour; here it is compared like the rest. */
    static int nextHighestFloor(Sector s) {
        int above = s.floorheight, lowest = Integer.MAX_VALUE, found = 0;
        for (Line l : s.lines) {
            Sector other = across(l, s);
            if (other == null || other.floorheight <= above) continue;
            // Its list holds 20 heights and the 22nd overwrites the height being compared.
            if (found++ == 21) above = other.floorheight;
            lowest = Math.min(lowest, other.floorheight);
        }
        return found == 0 ? s.floorheight : lowest;
    }

    static int lowestCeiling(Sector s) {
        int height = Integer.MAX_VALUE;
        for (Line l : s.lines) {
            Sector other = across(l, s);
            if (other != null && other.ceilingheight < height) height = other.ceilingheight;
        }
        return height;
    }

    static int highestCeiling(Sector s) {
        int height = 0;
        for (Line l : s.lines) {
            Sector other = across(l, s);
            if (other != null && other.ceilingheight > height) height = other.ceilingheight;
        }
        return height;
    }

    /** P_FindMinSurroundingLight, starting from the sector's own. */
    static int darkestNeighbour(Sector s) {
        int light = s.lightlevel;
        for (Line l : s.lines) {
            Sector other = across(l, s);
            if (other != null && other.lightlevel < light) light = other.lightlevel;
        }
        return light;
    }
}
