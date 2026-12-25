package com.openggf.game.internal;

import com.openggf.control.InputHandler;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.SpecialStageEntryRequest;

import java.util.function.Function;

/** A level select that owns the team and optional mini-game chosen by a native launch. */
public interface NativeLevelSelectLaunch {
    /** Returns null for menus that use the host's existing team and stage routing. */
    Launch nativeLaunch();

    /** The fresh return address and the request resolved when the entry white-out completes. */
    record Special(int returnZone, int returnAct, Function<InputHandler, SpecialStageEntryRequest> request) { }

    record Launch(GameplayLaunchTeam team, BonusStageType bonus, Special special) {
        public Launch(GameplayLaunchTeam team) {
            this(team, null, null);
        }
    }
}
