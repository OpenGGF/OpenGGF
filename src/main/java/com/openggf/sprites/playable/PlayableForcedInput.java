package com.openggf.sprites.playable;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_UP;

/**
 * Owns a playable's forced logical pad word: the held byte
 * (Ctrl_*_held_logical) and the separate pressed byte
 * (Ctrl_*_pressed_logical). Only the pressed jump bit is consumed; it supplies
 * the frame's logical jump press.
 */
final class PlayableForcedInput {
    private static final int BUTTONS = INPUT_UP | INPUT_DOWN | INPUT_LEFT | INPUT_RIGHT | INPUT_JUMP;

    private PlayableForcedInput() {
    }

    static void write(AbstractPlayableSprite sprite, int heldMask, int pressedMask) {
        sprite.forcedInputMask = heldMask & BUTTONS;
        sprite.forcedPressedMask = pressedMask & BUTTONS;
        sprite.forceInputRight = (sprite.forcedInputMask & INPUT_RIGHT) != 0;
    }

    /** Clears the forced word together with its one-shot jump and release latches. */
    static void clear(AbstractPlayableSprite sprite) {
        sprite.forcedInputMask = 0;
        sprite.forcedPressedMask = 0;
        sprite.forceInputRight = false;
        sprite.forcedJumpPress = false;
        sprite.suppressNextJumpPress = false;
        sprite.deferredObjectControlRelease = false;
    }

    /**
     * The rewind record keeps one forced-input int: the held mask in the low
     * byte and the pressed mask in the next byte.
     */
    static int pack(AbstractPlayableSprite sprite) {
        return sprite.forcedInputMask | (sprite.forcedPressedMask << 8);
    }

    static void unpack(AbstractPlayableSprite sprite, int packed) {
        sprite.forcedInputMask = packed & 0xFF;
        sprite.forcedPressedMask = (packed >>> 8) & 0xFF;
    }
}
