// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

/** event_t. Keys use the original's codes, whatever device they came from. */
public record Event(int type, int key, int character) {
    public static final int KEY_DOWN = 0, KEY_UP = 1;
    public static final int RIGHT = 0xae, LEFT = 0xac, UP = 0xad, DOWN = 0xaf, ESCAPE = 27, ENTER = 13, TAB = 9,
            BACKSPACE = 127, SHIFT = 0x80 + 0x36, CTRL = 0x80 + 0x1d, ALT = 0x80 + 0x38, SPACE = ' ', PAUSE = 0xff,
            EQUALS = '=', MINUS = '-', F1 = 0x80 + 0x3b;

    /** A key with the character it types (0 when none), for save names and cheats. */
    public static Event down(int key, int character) { return new Event(KEY_DOWN, key, character); }
    public static Event up(int key) { return new Event(KEY_UP, key, 0); }
}
