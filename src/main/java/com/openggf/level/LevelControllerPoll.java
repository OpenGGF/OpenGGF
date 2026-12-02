package com.openggf.level;

import com.openggf.control.PlayerInputState;

/** Engine access to the controller baseline installed by fresh level assembly. */
public final class LevelControllerPoll {
    private LevelControllerPoll() {
    }

    public static boolean isPrimed(LevelManager level) {
        return level != null && level.isInitialControllerPollPrimed();
    }

    public static PlayerInputState sample(LevelManager level, PlayerInputState input) {
        if (!isPrimed(level)) return input;
        return PlayerInputState.of(input.heldMask(), 0, input.actionHeldMask(), 0,
                input.startHeld(), input.startPressed());
    }

    public static void finish(LevelManager level) {
        if (level != null) level.setInitialControllerPollPrimed(false);
    }
}
