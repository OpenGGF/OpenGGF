package com.openggf.game.internal;

import com.openggf.game.resources.PlcLifecyclePhase;

/** Game-owned VBlank handlers that upload the prepared gameplay sprite table. */
public interface SpriteTablePublication {
    /**
     * Profiles whose completed picture uses the player patterns retired by this
     * service. Collect before gameplay moves the camera or runs objects again.
     */
    interface OnService {
        boolean collectsLevelPicture(PlcLifecyclePhase phase);
    }

    boolean publishesSpriteTable(PlcLifecyclePhase phase);
    boolean updatesHudCounters(PlcLifecyclePhase phase);
    boolean advancesHudTimer(PlcLifecyclePhase phase);
}
