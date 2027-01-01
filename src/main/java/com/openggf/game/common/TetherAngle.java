package com.openggf.game.common;

import com.openggf.data.RomByteReader;

/** The same angle search occurs in Crackers (sub_41AA) and Chaotix (CalcAngle, main.asm:116271-116337). */
public final class TetherAngle {
    private TetherAngle() {}

    // Choose the upper end of the last interval, including on an
    // exact table match. The two axis cases bypass the tangent table.
    public static int between(RomByteReader tangents, int dx, int dy) {
        if (dx == 0) return dy < 0 ? 0xC0 : 0x40;
        int base = dx < 0 ? 0x80 : 0;
        if (dy == 0) return base;
        // When the slope does not fit a word the tangent search sees the
        // original numerator's low word (loc_41C2 and loc_8F59F4). This matters
        // when a stretched pair passes within one pixel of vertical.
        int rise = Math.abs(dy) << 8;
        int slope = rise / Math.abs(dx);
        if (slope > 0xFFFF) slope = rise & 0xFFFF;
        int low = 0, high = 63;
        while (low + 1 < high) {
            int middle = (low + high) >>> 1;
            if (slope < tangents.readU16BE(middle * 2)) high = middle;
            else low = middle;
        }
        return (base + ((dx ^ dy) < 0 ? -high : high)) & 0xFF;
    }
}
