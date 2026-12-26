// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.core;

/** Doom's two table-driven generators. Only the simulation may call {@link #play}: demos depend on its order. */
public final class Rng {
    private final int[] table;
    public int playIndex;
    public int miscIndex;

    public Rng(Tables tables) { table = tables.random; }

    /** P_Random. */
    public int play() { return table[playIndex = (playIndex + 1) & 255]; }

    /** P_SubRandom: two draws in order, first minus second. */
    public int playSub() { int r = play(); return r - play(); }

    /** M_Random, for menus, wipes and sounds. */
    public int misc() { return table[miscIndex = (miscIndex + 1) & 255]; }

    /** M_ClearRandom. */
    public void clear() { playIndex = miscIndex = 0; }
}
