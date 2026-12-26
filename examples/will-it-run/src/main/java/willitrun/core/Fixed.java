// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.core;

/** 16.16 fixed point and 32-bit binary angles, both plain ints. Compare angles with Integer.compareUnsigned. */
public final class Fixed {
    public static final int FRACBITS = 16;
    public static final int FRACUNIT = 1 << FRACBITS;
    public static final int ANG45 = 0x20000000;
    public static final int ANG90 = 0x40000000;
    public static final int ANG180 = 0x80000000;
    public static final int ANG270 = 0xc0000000;
    public static final int FINEANGLES = 8192;
    public static final int FINEMASK = FINEANGLES - 1;
    public static final int ANGLETOFINESHIFT = 19;

    private Fixed() { }

    public static int mul(int a, int b) {
        return (int) (((long) a * b) >> FRACBITS);
    }

    public static int div(int a, int b) {
        if ((Math.abs(a) >> 14) >= Math.abs(b)) return (a ^ b) < 0 ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        return (int) (((long) a << FRACBITS) / b);
    }
}
