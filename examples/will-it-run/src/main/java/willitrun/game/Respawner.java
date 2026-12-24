// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import willitrun.Doom;
import willitrun.core.Fixed;
import willitrun.info.Sfx;
import willitrun.info.Things;
import willitrun.world.Defs;
import willitrun.world.GameState;
import willitrun.world.MapThing;
import willitrun.world.Mobj;

/** Putting players back into a running multiplayer game, which only recorded demos have here. */
final class Respawner {
    private static final int BODIES = 32;

    private final Doom doom;
    private final MapThing[] starts = new MapThing[Defs.MAXPLAYERS];
    private final List<MapThing> deathmatchStarts = new ArrayList<>();
    /** The last corpses; older ones are taken away. */
    private final Mobj[] bodies = new Mobj[BODIES];
    private int bodyCount;

    Respawner(Doom doom) { this.doom = doom; }

    void levelLoading() { bodyCount = 0; }

    void levelLoaded() {
        Arrays.fill(starts, null);
        deathmatchStarts.clear();
        for (MapThing t : doom.game.level.things) {
            if (t.type >= 1 && t.type <= Defs.MAXPLAYERS) starts[t.type - 1] = t;
            else if (t.type == 11 && deathmatchStarts.size() < 10) deathmatchStarts.add(t);
        }
        if (doom.game.deathmatch == 0) return;
        for (int i = 0; i < Defs.MAXPLAYERS; i++) {
            if (!doom.game.playerInGame[i]) continue;
            doom.game.players[i].mo = null;
            spawnForDeathmatch(i);
        }
    }

    /** The multiplayer half of G_DoReborn. */
    void reborn(int player) {
        GameState g = doom.game;
        g.players[player].mo.player = null; // leave the corpse
        if (g.deathmatch != 0) {
            spawnForDeathmatch(player);
            return;
        }
        if (free(player, starts[player])) {
            doom.actors.spawnPlayer(starts[player]);
            return;
        }
        for (MapThing start : starts) {
            if (start == null || !free(player, start)) continue;
            spawnAt(start, player);
            return;
        }
        // Inside something. Too bad.
        doom.actors.spawnPlayer(starts[player]);
    }

    /** G_DeathMatchSpawnPlayer. */
    private void spawnForDeathmatch(int player) {
        int count = deathmatchStarts.size();
        if (count < 4) throw new IllegalArgumentException("Only " + count + " deathmatch spots, 4 required");
        for (int tries = 0; tries < 20; tries++) {
            MapThing start = deathmatchStarts.get(doom.rng.play() % count);
            if (free(player, start)) {
                spawnAt(start, player);
                return;
            }
        }
        doom.actors.spawnPlayer(starts[player]);
    }

    private void spawnAt(MapThing start, int player) {
        MapThing mine = new MapThing();
        mine.x = start.x;
        mine.y = start.y;
        mine.angle = start.angle;
        mine.options = start.options;
        mine.type = player + 1;
        doom.actors.spawnPlayer(mine);
    }

    /** G_CheckSpot: when the player fits, stores the corpse and leaves teleport fog. */
    private boolean free(int player, MapThing at) {
        GameState g = doom.game;
        int x = at.x << Fixed.FRACBITS, y = at.y << Fixed.FRACBITS;
        Mobj body = g.players[player].mo;
        if (body == null) {
            // First spawn of the level.
            for (int i = 0; i < player; i++) {
                Mobj other = g.players[i].mo;
                if (other != null && other.x == x && other.y == y) return false;
            }
            return true;
        }
        if (!doom.actors.checkPosition(body, x, y)) return false;
        int slot = bodyCount++ % BODIES;
        if (bodyCount > BODIES) doom.actors.removeMobj(bodies[slot]);
        bodies[slot] = body;

        // In the original the angle is signed, so facing west to south-east looks the sine up before its table, in the
        // tangents. The fog lands far away.
        int eighth = Math.floorMod(at.angle / 45, 8);
        int[] sine = doom.tables.finesine, tangent = doom.tables.finetangent;
        int dx = switch (eighth) {
            case 4 -> tangent[2048];
            case 5 -> tangent[3072];
            case 6 -> sine[0];
            case 7 -> sine[1024];
            default -> sine[eighth * 1024 + 2048];
        };
        int dy = eighth < 4 ? sine[eighth * 1024] : tangent[(eighth - 4) * 1024];
        Mobj fog = doom.actors.spawnMobj(x + 20 * dx, y + 20 * dy, g.level.subsectorAt(x, y).sector.floorheight,
                Things.MT_TFOG);
        if (g.console().viewz != 1) doom.sound.start(fog, Sfx.sfx_telept);
        return true;
    }
}
