// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

/** Named files kept between sessions. Names are 1-64 characters of a-z 0-9 . _ - and hold up to 4 MiB. */
public interface SaveStore {
    /** Null when the file does not exist or cannot be read. */
    byte[] read(String name);
    boolean write(String name, byte[] data);
}
