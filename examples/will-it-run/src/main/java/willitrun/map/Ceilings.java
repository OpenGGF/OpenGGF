// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.map;

import willitrun.Doom;
import willitrun.info.Sfx;
import willitrun.world.Sector;

/** p_ceilng.c: crushers and moving ceilings. */
final class Ceilings {
    /** ceiling_e. */
    static final int LOWER_TO_FLOOR = 0, RAISE_TO_HIGHEST = 1, LOWER_AND_CRUSH = 2, CRUSH_AND_RAISE = 3,
            FAST_CRUSH_AND_RAISE = 4, SILENT_CRUSH_AND_RAISE = 5;
    private static final int SPEED = 1 << 16, GAP = 8 << 16;

    private final Doom doom;
    private final Planes planes;
    /** Ceilings that can be stopped and restarted. One that finds this full keeps moving for good, as in the original. */
    final Ceiling[] active = new Ceiling[30];

    Ceilings(Doom doom, Planes planes) {
        this.doom = doom;
        this.planes = planes;
    }

    /** T_MoveCeiling. */
    final class Ceiling extends SectorThinker {
        int type, bottomheight, topheight, speed, crush, direction, tag, olddirection;

        Ceiling(Sector sector) { super(sector); }

        @Override public int kind() { return CEILING; }
        @Override public int[] state() {
            return new int[] {type, bottomheight, topheight, speed, crush, direction, tag, olddirection};
        }
        @Override public void restore(int[] s) {
            type = s[0]; bottomheight = s[1]; topheight = s[2]; speed = s[3];
            crush = s[4]; direction = s[5]; tag = s[6]; olddirection = s[7];
        }

        @Override public void think() {
            if (direction == 0) return; // stopped by a line
            int result = direction > 0
                    ? planes.move(sector, speed, topheight, Planes.NO_CRUSH, true, 1)
                    : planes.move(sector, speed, bottomheight, crush, true, -1);
            if ((doom.game.leveltime & 7) == 0 && type != SILENT_CRUSH_AND_RAISE)
                doom.sound.start(sector, Sfx.sfx_stnmov);
            if (result == Planes.ARRIVED) {
                if (type == SILENT_CRUSH_AND_RAISE) doom.sound.start(sector, Sfx.sfx_pstop);
                if (direction > 0) {
                    if (type == RAISE_TO_HIGHEST) finish(this);
                    else if (type >= CRUSH_AND_RAISE) direction = -1;
                } else if (type >= CRUSH_AND_RAISE) {
                    // Crushing something slowed it down.
                    if (type != FAST_CRUSH_AND_RAISE) speed = SPEED;
                    direction = 1;
                } else if (type != RAISE_TO_HIGHEST) {
                    finish(this);
                }
            } else if (result == Planes.CRUSHED && direction < 0
                    && (type == SILENT_CRUSH_AND_RAISE || type == CRUSH_AND_RAISE || type == LOWER_AND_CRUSH)) {
                speed = SPEED / 8;
            }
        }
    }

    /** EV_DoCeiling. */
    boolean start(int tag, int type) {
        if (type >= CRUSH_AND_RAISE) {
            for (Ceiling c : active) if (c != null && c.tag == tag && c.direction == 0) c.direction = c.olddirection;
        }
        boolean moved = false;
        for (int i = -1; (i = planes.nextTagged(tag, i)) >= 0; ) {
            Sector s = doom.game.level.sectors[i];
            if (s.specialdata != null) continue;
            moved = true;
            Ceiling c = new Ceiling(s);
            doom.game.level.thinkers.add(c);
            s.specialdata = c;
            c.type = type;
            c.tag = s.tag;
            c.speed = type == FAST_CRUSH_AND_RAISE ? SPEED * 2 : SPEED;
            if (type == RAISE_TO_HIGHEST) {
                c.topheight = Planes.highestCeiling(s);
                c.direction = 1;
            } else {
                c.topheight = s.ceilingheight;
                c.bottomheight = s.floorheight + (type == LOWER_TO_FLOOR ? 0 : GAP);
                c.direction = -1;
                if (type >= CRUSH_AND_RAISE) c.crush = Planes.CRUSH;
            }
            for (int slot = 0; slot < active.length; slot++) {
                if (active[slot] == null) {
                    active[slot] = c;
                    break;
                }
            }
        }
        return moved;
    }

    private void finish(Ceiling c) {
        for (int slot = 0; slot < active.length; slot++) {
            if (active[slot] == c) {
                c.sector.specialdata = null;
                doom.game.level.thinkers.remove(c);
                active[slot] = null;
                return;
            }
        }
    }

    /** EV_CeilingCrushStop. */
    void stop(int tag) {
        for (Ceiling c : active) {
            if (c != null && c.tag == tag && c.direction != 0) {
                c.olddirection = c.direction;
                c.direction = 0;
            }
        }
    }
}
