package com.openggf.game.session;

import com.openggf.LevelFrameContext;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameplayObservation;

/** Native coordinator authority, including bonus stages that share the ordinary level executor. */
public final class NativeGameplayPhase {
    private NativeGameplayPhase() { }
    public static GameplayObservation.Phase of(LevelFrameContext context) {
        if(context.bonusStageProvider()!=null && context.bonusStageProvider().getActiveType()!=BonusStageType.NONE)
            return GameplayObservation.Phase.STAGE;
        var leader=context.spriteManager()==null?null:context.spriteManager().getMainPlayable();
        var level = context.levelManager();
        if (level != null && level.isLevelInactiveForTransition()) return GameplayObservation.Phase.TRANSITION;
        if (leader != null && leader.getDead()) {
            var coop = level == null ? null : com.openggf.game.coop.CoopRoster.from(level.getWorldSession());
            if (coop == null || coop.wipe()) return GameplayObservation.Phase.TRANSITION;
        }
        return GameplayObservation.Phase.ACTIVE;
    }
}
