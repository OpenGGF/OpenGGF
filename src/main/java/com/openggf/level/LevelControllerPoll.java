package com.openggf.level;

/** Engine access to the controller baseline installed by fresh level assembly. */
public final class LevelControllerPoll {
    private LevelControllerPoll() {
    }

    public static boolean isPrimed(LevelManager level) {
        return level != null && level.isInitialControllerPollPrimed();
    }

    public static void finish(LevelManager level) {
        if (level != null) level.setInitialControllerPollPrimed(false);
    }
}
