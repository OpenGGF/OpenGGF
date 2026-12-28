package com.openggf.debug.playback;

import com.openggf.control.InputActionMasks;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Objects;

public final class RecordedInputSnapshots {

    private RecordedInputSnapshots() {
    }

    /** Preserve an explicit jump on older rows. Only A/B/C can supply a missing jump bit. */
    public static int gameplayMask(int inputMask, int actionMask) {
        return InputActionMasks.hasNativeAction(actionMask)
                ? inputMask | AbstractPlayableSprite.INPUT_JUMP : inputMask;
    }

    /** The direction and jump bits that a recorded P1 row supplies to gameplay and trace comparison. */
    public static int player1GameplayMask(Bk2FrameInput frame) {
        return gameplayMask(frame.p1InputMask(), frame.p1ActionMask());
    }

    /** Fixed positions keep the playback and trace overlays aligned as the held buttons change. */
    public static String describeButtons(int input, int action, boolean start) {
        return "" + bit(action, InputActionMasks.ACTION_A, 'A') + bit(action, InputActionMasks.ACTION_B, 'B')
                + bit(action, InputActionMasks.ACTION_C, 'C') + bit(action, InputActionMasks.ACTION_X, 'X')
                + bit(action, InputActionMasks.ACTION_Y, 'Y') + bit(action, InputActionMasks.ACTION_Z, 'Z')
                + bit(input, AbstractPlayableSprite.INPUT_UP, 'U') + bit(input, AbstractPlayableSprite.INPUT_DOWN, 'D')
                + bit(input, AbstractPlayableSprite.INPUT_LEFT, 'L') + bit(input, AbstractPlayableSprite.INPUT_RIGHT, 'R')
                + (start ? 'S' : '.');
    }

    private static char bit(int mask, int flag, char letter) {
        return (mask & flag) != 0 ? letter : '.';
    }

    public static LogicalInputSnapshot fromBk2(Bk2FrameInput current, Bk2FrameInput previous) {
        return fromBk2(current, previous, 0);
    }

    public static LogicalInputSnapshot fromBk2(
            Bk2FrameInput current,
            Bk2FrameInput previous,
            int pendingP1ActionPressMask) {
        Objects.requireNonNull(current, "current");
        Bk2FrameInput previousFrame = previous != null
                ? previous
                : new Bk2FrameInput(current.frameIndex() - 1, 0, 0, false, 0, 0, false, "neutral");
        PlayerInputState p1 = PlayerInputState.of(
                current.p1InputMask(),
                current.p1InputMask() & ~previousFrame.p1InputMask(),
                current.p1ActionMask(),
                (current.p1ActionMask() & ~previousFrame.p1ActionMask())
                        | pendingP1ActionPressMask,
                current.p1StartPressed(),
                current.p1StartPressed() && !previousFrame.p1StartPressed());
        PlayerInputState p2 = PlayerInputState.of(
                current.p2InputMask(),
                current.p2InputMask() & ~previousFrame.p2InputMask(),
                current.p2ActionMask(),
                current.p2ActionMask() & ~previousFrame.p2ActionMask(),
                current.p2StartPressed(),
                current.p2StartPressed() && !previousFrame.p2StartPressed());
        return LogicalInputSnapshot.ofPlayers(p1, p2).withDebugInput(
                current.debugModeTogglePressed(),
                current.debugShiftDown(),
                current.debugControlDown(),
                current.debugAltDown(),
                current.debugSuperDown());
    }
}
