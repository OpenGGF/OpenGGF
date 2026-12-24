// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

/** Player settings, saved by {@code game} as doom.cfg. Volumes run 0-15. */
public final class Options {
    public int sfxVolume = 8, musicVolume = 8, screenBlocks = 10, gamma;
    public boolean messages = true, alwaysRun, smooth = true;
    /** Pictures and sounds from the player's Sonic ROMs; only offered when there are any. */
    public boolean sonic = true, sonicOffered;
}
