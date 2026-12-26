// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

/** This tic's movement from the host: every device merged. Sampled by the game when it builds a TicCmd. */
public final class Pad {
    public boolean forward, back, turnLeft, turnRight, strafeLeft, strafeRight, run, fire, use;
    /** Analogue sticks, -1..1; positive is right or forward. Zero when unused. */
    public float turn, move, strafe;
    /** 1-8 to choose a weapon this tic, else 0; -1 and -2 are previous and next. */
    public int weapon;
}
