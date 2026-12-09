package com.openggf.game.internal;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;

import java.util.function.BooleanSupplier;

import static com.openggf.control.InputActionMasks.ACTION_A;
import static com.openggf.control.InputActionMasks.ACTION_B;
import static com.openggf.control.InputActionMasks.ACTION_C;

/** Cartridge-owned flag and Start source for the campaign PauseGame routine. */
public record CampaignPauseControls(BooleanSupplier unlocked, boolean acceptsPlayerTwoStart) {
    public enum Cheat { NONE, ADVANCE, TITLE }
    public enum Continuation { NONE, ENTER, WAIT, ADVANCE, RESUME, TITLE }

    public boolean startPressed(LogicalInputSnapshot input) {
        return input.player1().startPressed()
                || acceptsPlayerTwoStart && input.player2().startPressed();
    }

    public static Cheat cheat(PlayerInputState pad, boolean unlocked) {
        if (!unlocked) return Cheat.NONE;
        if ((pad.actionPressedMask() & ACTION_A) != 0) return Cheat.TITLE;
        if ((pad.actionHeldMask() & ACTION_B) != 0 || (pad.actionPressedMask() & ACTION_C) != 0) {
            return Cheat.ADVANCE;
        }
        return Cheat.NONE;
    }
}
