package com.openggf.game.chaotix;

import com.openggf.control.PlayerInputState;

import static com.openggf.control.InputActionMasks.*;

/** Logical controller state, including the hold duration used by the shared camera. */
final class ChaotixPad {
    static final int UP = 1, DOWN = 2, LEFT = 4, RIGHT = 8;
    static final int HOLD = 16, JUMP = 32, RECALL = 64;
    int current, previous, pressed, held;

    // The hub polls at 60 Hz. The PAL version takes five updates in six
    // polls. Retain taps across the skipped poll, but sample holds afresh
    // so that a grab released on the next poll throws immediately.
    static final class Polls {
        static final int SKIP = -1;
        static final int START = 128;
        private final int rate;
        private int credit, taps;

        Polls(boolean pal) {
            rate = pal ? 50 : 60;
        }

        int sample(PlayerInputState pad) {
            credit += rate;
            if (pad.startPressed()) taps |= START;
            if (credit < 60) {
                taps |= buttons(pad.pressedMask(), pad.actionPressedMask());
                return SKIP;
            }
            credit -= 60;
            int result = taps | buttons(pad.heldMask(), pad.actionHeldMask());
            taps = 0;
            return result;
        }

        private static int buttons(int directions, int actions) {
            return (directions & 15) | ((actions & ACTION_A) != 0 ? RECALL : 0)
                    | ((actions & ACTION_B) != 0 ? HOLD : 0) | ((actions & ACTION_C) != 0 ? JUMP : 0);
        }
    }

    // sub_89057C (main.asm:31161-31191).
    void read(int pad) {
        previous = current;
        current = pad;
        pressed = pad & ~previous;
        held = pad == previous ? (held + 1) & 0xFFFF : 1;
    }

    // byte_8905D2. Vertical alone and opposing directions are ordered.
    int direction() {
        if ((current & 12) == 0) return (current & UP) == 0 ? 64 : 192;
        int offset = (current & UP) != 0 ? -32 : (current & DOWN) != 0 ? 32 : 0;
        return (current & LEFT) == 0 ? offset & 255 : 128 - offset;
    }

    int horizontal() {
        if ((current & LEFT) != 0) return -1;
        return (current & RIGHT) != 0 ? 1 : 0;
    }
}
