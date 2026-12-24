// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import willitrun.Doom;
import willitrun.map.MapSpecials;

/** Saved games. Not written yet: every slot is empty. */
final class SaveGame {
    static final class Contents {
        int skill, episode, map;
    }

    SaveGame(Doom doom, MapSpecials specials, int wadId) { }

    String[] descriptions() { return new String[6]; }
    boolean write(int slot, String description) { return false; }
    Contents read(int slot) { return null; }
    void restore(Contents save) { }
}
