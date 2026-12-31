package com.openggf.control;

/** Window input and standard pad values shared by hosts, using GLFW's numbering. */
final class WindowInputCodes {
    static final int RELEASE = 0;
    static final int PRESS = 1;
    static final int MOUSE_BUTTON_LEFT = 0;
    static final int MOUSE_BUTTON_RIGHT = 1;

    static final int KEY_L = 'L';
    static final int KEY_ESCAPE = 256;
    static final int KEY_ENTER = 257;
    static final int KEY_TAB = 258;
    static final int KEY_RIGHT = 262;
    static final int KEY_LEFT = 263;
    static final int KEY_DOWN = 264;
    static final int KEY_UP = 265;
    static final int KEY_F1 = 290;
    static final int KEY_KP_ENTER = 335;

    static final int GAMEPAD_BUTTON_RIGHT_BUMPER = 5;
    static final int GAMEPAD_BUTTON_BACK = 6;
    static final int GAMEPAD_BUTTON_X = 2;
    static final int GAMEPAD_BUTTON_START = 7;
    static final int GAMEPAD_BUTTON_DPAD_UP = 11;
    static final int GAMEPAD_BUTTON_DPAD_RIGHT = 12;
    static final int GAMEPAD_BUTTON_DPAD_DOWN = 13;
    static final int GAMEPAD_BUTTON_DPAD_LEFT = 14;
    static final int GAMEPAD_BUTTON_LAST = GAMEPAD_BUTTON_DPAD_LEFT;

    private WindowInputCodes() {}
}
