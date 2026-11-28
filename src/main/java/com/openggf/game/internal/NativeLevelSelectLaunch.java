package com.openggf.game.internal;

import com.openggf.game.BonusStageType;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.SpecialStageEntryRequest;

/** A level select that owns the team and optional mini-game chosen by a native launch. */
public interface NativeLevelSelectLaunch {
    /** Returns null for menus that use the host's existing team and stage routing. */
    Launch nativeLaunch();

    record Launch(GameplayLaunchTeam team, BonusStageType bonus, SpecialStageEntryRequest special) {
        public Launch(GameplayLaunchTeam team) {
            this(team, null, null);
        }
    }
}
