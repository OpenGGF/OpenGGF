package com.openggf.android;

import android.view.KeyEvent;

import static android.view.KeyEvent.*;

/** Translates Android physical keys to the engine's GLFW key vocabulary. */
final class AndroidKeys {
    private AndroidKeys() {}

    static int translate(int key) {
        if (key >= KEYCODE_A && key <= KEYCODE_Z) return 'A' + key - KEYCODE_A;
        if (key >= KEYCODE_0 && key <= KEYCODE_9) return '0' + key - KEYCODE_0;
        if (key >= KEYCODE_F1 && key <= KEYCODE_F12) return 290 + key - KEYCODE_F1;
        if (key >= KEYCODE_NUMPAD_0 && key <= KEYCODE_NUMPAD_9) return 320 + key - KEYCODE_NUMPAD_0;
        return switch (key) {
            case KEYCODE_SPACE -> ' ';
            case KEYCODE_APOSTROPHE -> '\'';
            case KEYCODE_COMMA -> ',';
            case KEYCODE_MINUS -> '-';
            case KEYCODE_PERIOD -> '.';
            case KEYCODE_SLASH -> '/';
            case KEYCODE_SEMICOLON -> ';';
            case KEYCODE_EQUALS -> '=';
            case KEYCODE_LEFT_BRACKET -> '[';
            case KEYCODE_BACKSLASH -> '\\';
            case KEYCODE_RIGHT_BRACKET -> ']';
            case KEYCODE_GRAVE -> 96;
            case KEYCODE_ESCAPE -> 256;
            case KEYCODE_ENTER, KEYCODE_DPAD_CENTER -> 257;
            case KEYCODE_TAB -> 258;
            case KEYCODE_DEL -> 259;
            case KEYCODE_INSERT -> 260;
            case KEYCODE_FORWARD_DEL -> 261;
            case KEYCODE_DPAD_RIGHT -> 262;
            case KEYCODE_DPAD_LEFT -> 263;
            case KEYCODE_DPAD_DOWN -> 264;
            case KEYCODE_DPAD_UP -> 265;
            case KEYCODE_PAGE_UP -> 266;
            case KEYCODE_PAGE_DOWN -> 267;
            case KEYCODE_MOVE_HOME -> 268;
            case KEYCODE_MOVE_END -> 269;
            case KEYCODE_NUMPAD_ENTER -> 335;
            case KEYCODE_SHIFT_LEFT -> 340;
            case KEYCODE_CTRL_LEFT -> 341;
            case KEYCODE_ALT_LEFT -> 342;
            case KEYCODE_META_LEFT -> 343;
            case KEYCODE_SHIFT_RIGHT -> 344;
            case KEYCODE_CTRL_RIGHT -> 345;
            case KEYCODE_ALT_RIGHT -> 346;
            case KEYCODE_META_RIGHT -> 347;
            default -> -1;
        };
    }

    static int modifiers(KeyEvent event) {
        return (event.isShiftPressed() ? 1 : 0) | (event.isCtrlPressed() ? 2 : 0)
                | (event.isAltPressed() ? 4 : 0) | (event.isMetaPressed() ? 8 : 0)
                | (event.isCapsLockOn() ? 16 : 0) | (event.isNumLockOn() ? 32 : 0);
    }
}
