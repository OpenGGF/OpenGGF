package com.openggf.game.sonic3k.dataselect;

import java.util.Map;

/** Adjusts the native Save Screen emerald positions for a host's save cards. */
record HostEmeraldLayoutProfile(int activeEmeraldCount, Map<Integer, Point> offsetsByFrame) {
    private static final Point NO_OFFSET = new Point(0, 0);
    private static final HostEmeraldLayoutProfile NATIVE_SEVEN = new HostEmeraldLayoutProfile(7, Map.of());

    // The slot lists only collected emeralds. Each Map_SaveScreen frame already carries
    // its own position, so the correction follows the frame even when earlier bits are clear.
    private static final HostEmeraldLayoutProfile S1_SIX_RING = new HostEmeraldLayoutProfile(6, Map.of(
            0x13, new Point(25, -32),  // top
            0x11, new Point(-2, 2),    // upper left
            0x12, new Point(2, 2),     // upper right
            0x10, new Point(-22, 38),  // lower left
            0x15, new Point(33, -11),  // lower right
            0x14, new Point(-25, 18)   // bottom
    ));

    HostEmeraldLayoutProfile {
        offsetsByFrame = Map.copyOf(offsetsByFrame);
        if (activeEmeraldCount < 0 || activeEmeraldCount > 7) {
            throw new IllegalArgumentException("activeEmeraldCount out of range: " + activeEmeraldCount);
        }
    }

    static HostEmeraldLayoutProfile defaultSeven() {
        return NATIVE_SEVEN;
    }

    static HostEmeraldLayoutProfile s1SixRing() {
        return S1_SIX_RING;
    }

    Point offsetForFrame(int mappingFrame) {
        return offsetsByFrame.getOrDefault(mappingFrame, NO_OFFSET);
    }

    record Point(int x, int y) {
    }
}
