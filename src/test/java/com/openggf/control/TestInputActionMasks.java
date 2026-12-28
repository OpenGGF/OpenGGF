package com.openggf.control;

import org.junit.jupiter.api.Test;

import static com.openggf.control.InputActionMasks.*;
import static org.junit.jupiter.api.Assertions.*;

class TestInputActionMasks {

    @Test
    void actionBitsUseBk2Convention() {
        assertEquals(0x01, ACTION_A);
        assertEquals(0x02, ACTION_B);
        assertEquals(0x04, ACTION_C);
        assertEquals(0x07, ACTION_ABC);
        assertEquals(0x08, ACTION_X);
        assertEquals(0x10, ACTION_Y);
        assertEquals(0x20, ACTION_Z);
        assertEquals(0x3f, ACTION_ALL);
    }

    @Test
    void actionBitsMapToMegaDriveControllerByteLayout() {
        assertEquals(0x40, toMegaDriveButtonBits(ACTION_A));
        assertEquals(0x10, toMegaDriveButtonBits(ACTION_B));
        assertEquals(0x20, toMegaDriveButtonBits(ACTION_C));
        assertEquals(0x70, toMegaDriveButtonBits(ACTION_ALL));
    }

    @Test
    void onlyTheOriginalActionsCanJumpOrConfirm() {
        for (int actions = 0; actions <= 0xff; actions++) {
            var player = PlayerInputState.of(0, 0, actions, actions, false, false);
            int nativeMask = actions & 7;
            assertEquals(actions & 0x3f, player.actionHeldMask());
            assertEquals(actions & 0x3f, player.actionPressedMask());
            assertEquals(nativeMask != 0, player.heldMask() != 0);
            assertEquals(nativeMask != 0, player.pressedMask() != 0);
            assertEquals(nativeMask != 0, LogicalInputSnapshot.ofPlayers(player, PlayerInputState.neutral()).menuAccept());
            assertEquals(toMegaDriveButtonBits(nativeMask), toMegaDriveButtonBits(actions));
            assertEquals(toMegaDriveButtonBits(nativeMask) | ((actions & 0x38) << 5), toSixButtonBits(actions));
        }
    }
}
