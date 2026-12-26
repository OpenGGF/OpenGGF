// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

import willitrun.world.Mobj;
import willitrun.world.Sector;

/** s_sound.c. Sounds are {@link willitrun.info.Sfx} constants, songs {@link willitrun.info.Music} constants. */
public interface Sound {
    /** Null plays at full volume (menus, pickups). */
    void start(Mobj origin, int sfx);
    void start(Sector origin, int sfx);
    /** S_StopSound: {@code origin} is a Mobj or Sector. */
    void stop(Object origin);
    /** Silences every effect. */
    void quiet();
    /** S_Start: silences the old level and starts the new one's song. */
    void levelStarted();
    void music(int song, boolean loop);
    void stopMusic();
    void pause();
    void resume();
    /** S_UpdateSounds, once per tic after the simulation. {@code listener} is null outside a level. */
    void update(Mobj listener);
}
