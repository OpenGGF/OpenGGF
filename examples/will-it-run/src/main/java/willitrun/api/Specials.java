// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Player;

/** Doors, lifts, floors, lights, switches and teleporters: p_spec, p_doors, p_floor and friends. */
public interface Specials {
    /** P_CrossSpecialLine; {@code side} is where the thing came from. */
    void cross(Line line, int side, Mobj thing);
    /** P_ShootSpecialLine. */
    void shoot(Mobj thing, Line line);
    /** P_UseSpecialLine: true when the line did something. */
    boolean use(Mobj thing, Line line, int side);
    /** P_PlayerInSpecialSector. */
    void playerInSector(Player player);
    /** A_BossDeath and A_KeenDie: EV_DoFloor, EV_DoDoor by tag. */
    void lowerFloorToLowest(int tag);
    void raiseFloorToTexture(int tag);
    void openDoor(int tag);
    void openBlazingDoor(int tag);
}
