// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import willitrun.Doom;
import willitrun.world.Defs;
import willitrun.world.GameState;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;
import willitrun.world.Thinker;

/** One line of text per level tic, the same as the reference build prints, so two runs can be compared. */
public final class StateDump {
    private static final long FNV_START = 0xcbf29ce484222325L, FNV_PRIME = 0x100000001b3L;

    private StateDump() { }

    /** Null outside a level. */
    public static String line(Doom doom) {
        GameState g = doom.game;
        Player p = g.console();
        if (g.state != Defs.GS_LEVEL || g.level == null || p.mo == null) return null;
        int count = 0;
        long things = FNV_START;
        for (Thinker t = g.level.thinkers.cap.next; t != g.level.thinkers.cap; t = t.next) {
            if (t.removed || !(t instanceof Mobj m)) continue;
            count++;
            things = add(things, m.type);
            things = add(things, m.x);
            things = add(things, m.y);
            things = add(things, m.z);
            things = add(things, m.angle);
            things = add(things, m.momx);
            things = add(things, m.momy);
            things = add(things, m.momz);
            things = add(things, m.health);
            things = add(things, m.flags);
            things = add(things, m.tics);
            things = add(things, state(m));
            things = add(things, m.movedir);
            things = add(things, m.movecount);
            things = add(things, m.reactiontime);
            things = add(things, m.threshold);
        }
        long sectors = FNV_START;
        for (Sector s : g.level.sectors) {
            sectors = add(sectors, s.floorheight);
            sectors = add(sectors, s.ceilingheight);
            sectors = add(sectors, s.lightlevel);
            sectors = add(sectors, s.special);
        }
        return "e" + g.episode + "m" + g.map + " " + g.leveltime + " rnd=" + doom.rng.playIndex + " x=" + p.mo.x
                + " y=" + p.mo.y + " z=" + p.mo.z + " angle=" + p.mo.angle + " health=" + p.health + " armor="
                + p.armorpoints + " ammo=" + p.ammo[0] + "," + p.ammo[1] + "," + p.ammo[2] + "," + p.ammo[3] + " weapon="
                + p.readyweapon + " mobjs=" + count + " " + hex(things) + " sectors=" + hex(sectors);
    }

    /** Every thing and sector, one line each: the reference build's detail tics. */
    public static String detail(Doom doom) {
        StringBuilder out = new StringBuilder();
        int n = 0;
        for (Thinker t = doom.game.level.thinkers.cap.next; t != doom.game.level.thinkers.cap; t = t.next) {
            if (t.removed || !(t instanceof Mobj m)) continue;
            out.append("# ").append(n++).append(" type=").append(m.type).append(" x=").append(m.x).append(" y=").append(m.y)
                    .append(" z=").append(m.z).append(" angle=").append(m.angle).append(" mom=").append(m.momx).append(',')
                    .append(m.momy).append(',').append(m.momz).append(" health=").append(m.health).append(" flags=")
                    .append(Integer.toHexString(m.flags)).append(" tics=").append(m.tics).append(" state=").append(state(m))
                    .append(" movedir=").append(m.movedir).append(" movecount=").append(m.movecount).append(" reaction=")
                    .append(m.reactiontime).append(" threshold=").append(m.threshold).append('\n');
        }
        for (Sector s : doom.game.level.sectors) {
            out.append("# sector ").append(s.index).append(" floor=").append(s.floorheight).append(" ceiling=")
                    .append(s.ceilingheight).append(" light=").append(s.lightlevel).append(" special=").append(s.special)
                    .append('\n');
        }
        return out.toString();
    }

    private static int state(Mobj m) { return m.state == null ? 0 : m.state.index; }

    private static long add(long hash, int value) { return (hash ^ (value & 0xffffffffL)) * FNV_PRIME; }

    private static String hex(long v) {
        String s = Long.toHexString(v);
        return "0".repeat(16 - s.length()) + s;
    }
}
