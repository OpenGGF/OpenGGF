// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.info;

/** sfxinfo_t. The lump is "DS" + name; {@code link} is another {@link Sfx} constant or -1. */
public final class SfxInfo {
    public String name;
    public int priority, link, pitch, volume;
}
