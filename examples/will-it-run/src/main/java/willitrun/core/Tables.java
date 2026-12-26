// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.core;

import java.nio.ByteBuffer;

/** Trigonometry, gamma and random tables from {@code willitrun/tables.bin}. Treat the arrays as read-only. */
public final class Tables {
    public static final int SLOPERANGE = 2048;
    /** Sine by fine angle; cosine is the same table a quarter turn on ({@link #cos}). */
    public final int[] finesine = new int[10240];
    public final int[] finetangent = new int[4096];
    /** Slope (0..SLOPERANGE) to binary angle. */
    public final int[] tantoangle = new int[SLOPERANGE + 1];
    public final byte[][] gamma = new byte[5][256];
    public final int[] random = new int[256];

    public Tables(byte[] data) {
        ByteBuffer in = ByteBuffer.wrap(data);
        for (int i = 0; i < finesine.length; i++) finesine[i] = in.getInt();
        for (int i = 0; i < finetangent.length; i++) finetangent[i] = in.getInt();
        for (int i = 0; i < tantoangle.length; i++) tantoangle[i] = in.getInt();
        for (byte[] level : gamma) in.get(level);
        for (int i = 0; i < random.length; i++) random[i] = in.get() & 255;
        if (in.hasRemaining()) throw new IllegalArgumentException("tables.bin has trailing data");
    }

    /** Sine of a binary angle. */
    public int sin(int angle) { return finesine[angle >>> Fixed.ANGLETOFINESHIFT]; }

    /** Cosine of a binary angle. */
    public int cos(int angle) { return finesine[(angle >>> Fixed.ANGLETOFINESHIFT) + 2048]; }

    private static int slopeDiv(int num, int den) {
        if (Integer.compareUnsigned(den, 512) < 0) return SLOPERANGE;
        int ans = Integer.divideUnsigned(num << 3, den >>> 8);
        return Integer.compareUnsigned(ans, SLOPERANGE) <= 0 ? ans : SLOPERANGE;
    }

    /** R_PointToAngle2: the binary angle from (x1, y1) to (x2, y2). */
    public int pointToAngle(int x1, int y1, int x2, int y2) {
        int x = x2 - x1, y = y2 - y1;
        if (x == 0 && y == 0) return 0;
        if (x >= 0) {
            if (y >= 0) return x > y ? tantoangle[slopeDiv(y, x)] : Fixed.ANG90 - 1 - tantoangle[slopeDiv(x, y)];
            y = -y;
            return x > y ? -tantoangle[slopeDiv(y, x)] : Fixed.ANG270 + tantoangle[slopeDiv(x, y)];
        }
        x = -x;
        if (y >= 0) return x > y ? Fixed.ANG180 - 1 - tantoangle[slopeDiv(y, x)] : Fixed.ANG90 + tantoangle[slopeDiv(x, y)];
        y = -y;
        return x > y ? Fixed.ANG180 + tantoangle[slopeDiv(y, x)] : Fixed.ANG270 - 1 - tantoangle[slopeDiv(x, y)];
    }

    /** P_AproxDistance. */
    public static int approxDistance(int dx, int dy) {
        dx = Math.abs(dx);
        dy = Math.abs(dy);
        return dx < dy ? dx + dy - (dx >> 1) : dx + dy - (dy >> 1);
    }
}
