package com.openggf.game.coop;

import com.openggf.control.InputActionMasks;
import com.openggf.control.PlayerInputState;

/**
 * All held controls for one admitted simulation tick, in fixed seat order.
 * Bits 0..10 are Up, Down, Left, Right, B, C, A, Start, X, Y, Z.
 * Unused seats are zero. A caller waiting for input must withhold the tick.
 */
public record CoopInputFrame(int p1, int p2, int p3, int p4) {
    public static final CoopInputFrame NEUTRAL = new CoopInputFrame(0, 0, 0, 0);

    public CoopInputFrame {
        if (((p1 | p2 | p3 | p4) & ~0x7ff) != 0) {
            throw new IllegalArgumentException("Co-op controls must fit an eleven-bit pad");
        }
    }

    public int held(int slot) {
        return switch (slot) {
            case 0 -> p1;
            case 1 -> p2;
            case 2 -> p3;
            case 3 -> p4;
            default -> throw new IndexOutOfBoundsException(slot);
        };
    }

    public static int encode(PlayerInputState pad) {
        return (pad.heldMask() & 0xf) | InputActionMasks.toSixButtonBits(pad.actionHeldMask())
                | (pad.startHeld() ? 0x80 : 0);
    }

    public PlayerInputState input(int slot, CoopInputFrame previous) {
        int held = held(slot);
        int pressed = held & ~previous.held(slot);
        return PlayerInputState.of(held & 0xf, pressed & 0xf, actions(held), actions(pressed),
                (held & 0x80) != 0, (pressed & 0x80) != 0);
    }

    public int released(int slot, CoopInputFrame previous) {
        return previous.held(slot) & ~held(slot);
    }

    private static int actions(int pad) {
        return ((pad & 0x40) >>> 6) | ((pad & 0x30) >>> 3) | ((pad & 0x700) >>> 5);
    }
}
