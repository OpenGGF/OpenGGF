// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.map;

import java.util.Arrays;
import willitrun.Doom;
import willitrun.info.Sfx;
import willitrun.world.Defs;
import willitrun.world.Line;
import willitrun.world.Sector;

/** p_plats.c: lifts. */
final class Plats {
    /** plattype_e. */
    static final int PERPETUAL_RAISE = 0, DOWN_WAIT_UP_STAY = 1, RAISE_AND_CHANGE = 2, RAISE_TO_NEAREST_AND_CHANGE = 3,
            BLAZE_DOWN_WAIT_UP_STAY = 4;
    private static final int UP = 0, DOWN = 1, WAITING = 2, STOPPED = 3;
    private static final int SPEED = 1 << 16, WAIT = 3 * Defs.TICRATE;

    private final Doom doom;
    private final Planes planes;
    /** Lifts that can be stopped and restarted. The original gives up with an error at a 31st; this grows. */
    Plat[] active = new Plat[30];

    Plats(Doom doom, Planes planes) {
        this.doom = doom;
        this.planes = planes;
    }

    /** T_PlatRaise. */
    final class Plat extends SectorThinker {
        int type, speed, low, high, wait, count, status, oldstatus, tag;

        Plat(Sector sector) { super(sector); }

        @Override public int kind() { return PLAT; }
        @Override public int[] state() {
            return new int[] {type, speed, low, high, wait, count, status, oldstatus, tag};
        }
        @Override public void restore(int[] s) {
            type = s[0]; speed = s[1]; low = s[2]; high = s[3]; wait = s[4];
            count = s[5]; status = s[6]; oldstatus = s[7]; tag = s[8];
        }

        @Override public void think() {
            switch (status) {
                case UP -> {
                    boolean changes = type == RAISE_AND_CHANGE || type == RAISE_TO_NEAREST_AND_CHANGE;
                    int result = planes.move(sector, speed, high, Planes.NO_CRUSH, false, 1);
                    if (changes && (doom.game.leveltime & 7) == 0) doom.sound.start(sector, Sfx.sfx_stnmov);
                    if (result == Planes.CRUSHED) {
                        count = wait;
                        status = DOWN;
                        doom.sound.start(sector, Sfx.sfx_pstart);
                    } else if (result == Planes.ARRIVED) {
                        rest();
                        if (type != PERPETUAL_RAISE) finish(this);
                    }
                }
                case DOWN -> {
                    if (planes.move(sector, speed, low, Planes.NO_CRUSH, false, -1) == Planes.ARRIVED) rest();
                }
                case WAITING -> {
                    if (--count != 0) return;
                    status = sector.floorheight == low ? UP : DOWN;
                    doom.sound.start(sector, Sfx.sfx_pstart);
                }
                default -> { }
            }
        }

        private void rest() {
            count = wait;
            status = WAITING;
            doom.sound.start(sector, Sfx.sfx_pstop);
        }
    }

    /** EV_DoPlat. {@code rise} is only used by RAISE_AND_CHANGE. */
    boolean start(Line line, int type, int rise) {
        if (type == PERPETUAL_RAISE) {
            for (Plat p : active) if (p != null && p.tag == line.tag && p.status == STOPPED) p.status = p.oldstatus;
        }
        boolean moved = false;
        for (int i = -1; (i = planes.nextTagged(line.tag, i)) >= 0; ) {
            Sector s = doom.game.level.sectors[i];
            if (s.specialdata != null) continue;
            moved = true;
            Plat p = new Plat(s);
            doom.game.level.thinkers.add(p);
            s.specialdata = p;
            p.type = type;
            p.tag = line.tag;
            if (type == RAISE_AND_CHANGE || type == RAISE_TO_NEAREST_AND_CHANGE) {
                p.speed = SPEED / 2;
                s.floorpic = doom.game.level.sides[line.sidenum[0]].sector.floorpic;
                p.status = UP;
                if (type == RAISE_AND_CHANGE) {
                    p.high = s.floorheight + (rise << 16);
                } else {
                    p.high = Planes.nextHighestFloor(s);
                    s.special = 0; // no more damage
                }
                doom.sound.start(s, Sfx.sfx_stnmov);
            } else {
                p.speed = type == PERPETUAL_RAISE ? SPEED : type == DOWN_WAIT_UP_STAY ? SPEED * 4 : SPEED * 8;
                p.low = Planes.lowestFloor(s);
                p.high = type == PERPETUAL_RAISE ? Math.max(Planes.highestFloor(s), s.floorheight) : s.floorheight;
                p.wait = WAIT;
                p.status = type == PERPETUAL_RAISE ? doom.rng.play() & 1 : DOWN;
                doom.sound.start(s, Sfx.sfx_pstart);
            }
            add(p);
        }
        return moved;
    }

    private void add(Plat p) {
        int slot = 0;
        while (slot < active.length && active[slot] != null) slot++;
        if (slot == active.length) active = Arrays.copyOf(active, slot * 2);
        active[slot] = p;
    }

    private void finish(Plat p) {
        p.sector.specialdata = null;
        doom.game.level.thinkers.remove(p);
        for (int slot = 0; slot < active.length; slot++) if (active[slot] == p) active[slot] = null;
    }

    /** EV_StopPlat. */
    void stop(int tag) {
        for (Plat p : active) {
            if (p != null && p.status != STOPPED && p.tag == tag) {
                p.oldstatus = p.status;
                p.status = STOPPED;
            }
        }
    }
}
