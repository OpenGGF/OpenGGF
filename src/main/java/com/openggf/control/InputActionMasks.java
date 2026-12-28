package com.openggf.control;

/**
 * Logical six-button actions. Only A/B/C reach the original games' controller byte.
 */
public final class InputActionMasks {
    public static final int ACTION_A = 0x01;
    public static final int ACTION_B = 0x02;
    public static final int ACTION_C = 0x04;
    public static final int ACTION_X = 0x08;
    public static final int ACTION_Y = 0x10;
    public static final int ACTION_Z = 0x20;
    public static final int ACTION_ABC = ACTION_A | ACTION_B | ACTION_C;
    public static final int ACTION_XYZ = ACTION_X | ACTION_Y | ACTION_Z;
    public static final int ACTION_ALL = ACTION_ABC | ACTION_XYZ;

    private static final int MD_BUTTON_A = 0x40;
    private static final int MD_BUTTON_B = 0x10;
    private static final int MD_BUTTON_C = 0x20;

    private InputActionMasks() {
    }

    public static int sanitizeActionMask(int mask) {
        return mask & ACTION_ALL;
    }

    public static boolean hasNativeAction(int mask) {
        return (mask & ACTION_ABC) != 0;
    }

    /** Scenes and the HUD keep the native low byte and put X, Y and Z above Start. */
    public static int toSixButtonBits(int actionMask) {
        return toMegaDriveButtonBits(actionMask) | ((actionMask & ACTION_XYZ) << 5);
    }

    public static int toMegaDriveButtonBits(int actionMask) {
        int sanitized = sanitizeActionMask(actionMask);
        int mdBits = 0;
        if ((sanitized & ACTION_A) != 0) {
            mdBits |= MD_BUTTON_A;
        }
        if ((sanitized & ACTION_B) != 0) {
            mdBits |= MD_BUTTON_B;
        }
        if ((sanitized & ACTION_C) != 0) {
            mdBits |= MD_BUTTON_C;
        }
        return mdBits;
    }
}
