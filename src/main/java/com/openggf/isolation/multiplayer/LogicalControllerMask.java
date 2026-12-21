package com.openggf.isolation.multiplayer;

/**
 * Fixed 8-bit logical Mega Drive controller button mask exchanged over restricted multiplayer.
 *
 * <p>Bit layout aligns with OpenGGF's logical direction bits ({@code 0x01..0x08}), A/B/C action
 * bits ({@code 0x10..0x40}), and Start ({@code 0x80}). All bits outside {@link #ALL_BUTTONS} are
 * stripped by {@link #sanitize(int)} so only fixed logical buttons can cross the boundary.
 */
public final class LogicalControllerMask {
    public static final int NEUTRAL = 0x00;

    public static final int UP = 0x01;
    public static final int DOWN = 0x02;
    public static final int LEFT = 0x04;
    public static final int RIGHT = 0x08;
    public static final int DIRECTION_MASK = UP | DOWN | LEFT | RIGHT;

    public static final int BUTTON_A = 0x10;
    public static final int BUTTON_B = 0x20;
    public static final int BUTTON_C = 0x40;
    public static final int ACTION_MASK = BUTTON_A | BUTTON_B | BUTTON_C;

    public static final int START = 0x80;
    public static final int ALL_BUTTONS = DIRECTION_MASK | ACTION_MASK | START;

    private static final int COMPACT_ACTION_BITS = 0x07;

    private LogicalControllerMask() {
    }

    /** Masks off all non-controller bits, returning a value in {@code [0x00, 0xFF]}. */
    public static int sanitize(int mask) {
        return mask & ALL_BUTTONS;
    }

    /** Returns {@code true} if no bits outside {@link #ALL_BUTTONS} are set. */
    public static boolean isValid(int mask) {
        return (mask & ~ALL_BUTTONS) == 0;
    }

    /**
     * Composes a logical mask from OpenGGF-style direction bits ({@code 0x01..0x08}),
     * compact A/B/C action bits ({@code 0x01..0x04}), and the Start button flag.
     */
    public static int fromComponents(int directionMask, int compactActionMask, boolean startHeld) {
        int dirs = directionMask & DIRECTION_MASK;
        int actions = (compactActionMask & COMPACT_ACTION_BITS) << 4;
        int start = startHeld ? START : 0;
        return dirs | actions | start;
    }

    /** Extracts direction bits ({@code UP=0x01, DOWN=0x02, LEFT=0x04, RIGHT=0x08}). */
    public static int directionMask(int mask) {
        return mask & DIRECTION_MASK;
    }

    /** Extracts compact A/B/C action bits ({@code A=0x01, B=0x02, C=0x04}). */
    public static int compactActionMask(int mask) {
        return (mask & ACTION_MASK) >>> 4;
    }

    /** Returns {@code true} if any of A, B, or C is held. */
    public static boolean anyActionHeld(int mask) {
        return (mask & ACTION_MASK) != 0;
    }

    /** Returns {@code true} if Start is held. */
    public static boolean startHeld(int mask) {
        return (mask & START) != 0;
    }

    /** Returns a compact human-readable description for host UI/CLI diagnostics. */
    public static String describe(int mask) {
        int clean = sanitize(mask);
        if (clean == NEUTRAL) {
            return "NEUTRAL";
        }
        StringBuilder sb = new StringBuilder();
        appendIfSet(sb, clean, UP, "UP");
        appendIfSet(sb, clean, DOWN, "DOWN");
        appendIfSet(sb, clean, LEFT, "LEFT");
        appendIfSet(sb, clean, RIGHT, "RIGHT");
        appendIfSet(sb, clean, BUTTON_A, "A");
        appendIfSet(sb, clean, BUTTON_B, "B");
        appendIfSet(sb, clean, BUTTON_C, "C");
        appendIfSet(sb, clean, START, "START");
        return sb.toString();
    }

    private static void appendIfSet(StringBuilder sb, int mask, int bit, String label) {
        if ((mask & bit) != 0) {
            if (!sb.isEmpty()) {
                sb.append('+');
            }
            sb.append(label);
        }
    }
}
