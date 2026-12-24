// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

import willitrun.world.MapThing;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;

/** Things and players: p_mobj, p_map, p_maputl, p_enemy, p_inter, p_pspr, p_sight and p_user. */
public interface Actors {
    /** {@code z} for a thing that starts on the floor or hangs from the ceiling. */
    int ONFLOORZ = Integer.MIN_VALUE, ONCEILINGZ = Integer.MAX_VALUE;

    /** Before a level's things spawn: clears body queue, item respawn queue and other per-level state. */
    void levelStarting();
    /** P_MobjThinker. */
    void mobjThinker(Mobj mobj);
    Mobj spawnMobj(int x, int y, int z, int type);
    void removeMobj(Mobj mobj);
    /** P_SetMobjState: false when the state removed the thing. */
    boolean setState(Mobj mobj, int state);
    void spawnMapThing(MapThing thing);
    void spawnPlayer(MapThing thing);
    /** P_RespawnSpecials. */
    void respawnSpecials();
    void playerThink(Player player);
    void setupPsprites(Player player);
    boolean checkPosition(Mobj thing, int x, int y);
    boolean teleportMove(Mobj thing, int x, int y);
    /** P_ChangeSector: true when something no longer fits. */
    boolean changeSector(Sector sector, boolean crunch);
    /** {@code inflictor} and {@code source} may be null. */
    void damage(Mobj target, Mobj inflictor, Mobj source, int damage);
    void linkThing(Mobj mobj);
    void unlinkThing(Mobj mobj);
    /** G_PlayerReborn's starting kit, applied to a cleared player. */
    void reborn(Player player);
    /**
     * Whatever a saved game needs beyond the level, the things and the player, such as the boss brain's next target.
     * {@link #restoreState} puts it back once those are in place.
     */
    default int saveState() { return 0; }
    default void restoreState(int state) { }
}
