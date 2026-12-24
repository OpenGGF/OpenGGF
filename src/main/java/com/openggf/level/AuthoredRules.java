package com.openggf.level;

import com.openggf.game.LevelGamestate;
import com.openggf.game.LevelState;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.level.objects.CreationProgress;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import static com.openggf.game.modzone.ModLevelSettings.Rule.*;

/** Per-load settings. All clocks and encounter counts live in the existing rewind owners. */
public final class AuthoredRules {
    private AuthoredRules() { }
    public static void install(AbstractLevel level, ModLevelSettings settings) {
        level.authoredSettings = settings;
    }
    public static ModLevelSettings settings(Level level) {
        return level instanceof AbstractLevel base ? base.authoredSettings : ModLevelSettings.DEFAULT;
    }
    public static boolean disabled(AbstractPlayableSprite sprite, ModLevelSettings.Rule rule) {
        var manager = sprite.currentLevelManagerIfAvailable();
        return manager!=null && settings(manager.getCurrentLevel()).value(rule)==1;
    }
    public static boolean lowGravity(AbstractPlayableSprite sprite) {
        var manager = sprite.currentLevelManagerIfAvailable();
        return manager!=null && settings(manager.getCurrentLevel()).value(LOW_GRAVITY)==1;
    }
    static void start(Level level, LevelState state) {
        var rules=settings(level);
        if (rules.rules().isEmpty()) return;
        if (state instanceof LevelGamestate nativeState) nativeState.getTimer().setLimitSeconds(rules.value(TIME));
    }
    static boolean canFinish(LevelManager manager) {
        var rules=settings(manager.level);
        if (rules.rules().isEmpty()) return true;
        return manager.levelGamestate.getRings()>=rules.value(FINISH_RINGS)
                && CreationProgress.get(manager.objectManager).defeated()>=rules.value(FINISH_ENEMIES);
    }
    static void tick(LevelManager manager, AbstractPlayableSprite player) {
        if (manager.objectManager==null || player==null || player.getDead()) return;
        var progress=CreationProgress.get(manager.objectManager);
        if (progress.finish() && canFinish(manager)) {
            progress.requestFinish(false).install(manager.objectManager);
            manager.objectManager.getObjectServices().advanceToNextLevel();
            return;
        }
        int wind=settings(manager.level).value(WIND);
        if (wind!=0 && player.getAir() && !player.isObjectControlled() && !player.isHurt()
                && wind*player.getXSpeed()<0x500)
            player.setXSpeed((short)(player.getXSpeed()+wind*4));
    }
}
