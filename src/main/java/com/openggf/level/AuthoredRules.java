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
    /** Check before relinquishing control. A tally may subsequently spend the rings.
     * Include a final pickup or enemy in the same atomic interaction as its finish action. */
    public static boolean tryGoal(com.openggf.level.objects.ObjectServices services) {
        return tryGoal(services,0,0);
    }

    /** The goal with these gains counted, without telling the player what is missing. */
    public static boolean goalMet(com.openggf.level.objects.ObjectServices services, int rings, int enemies) {
        if (services==null) return true;
        var rules=settings(services.currentLevel());
        if (rules.value(FINISH_RINGS)==0 && rules.value(FINISH_ENEMIES)==0) return true;
        return services.levelGamestate().getRings()+rings>=rules.value(FINISH_RINGS)
                && CreationProgress.get(services.objectManager()).defeated()+enemies>=rules.value(FINISH_ENEMIES);
    }

    public static boolean tryGoal(com.openggf.level.objects.ObjectServices services, int rings, int enemies) {
        if (goalMet(services,rings,enemies)) return true;
        var objects=services.objectManager();
        var progress=CreationProgress.get(objects);
        int now=objects.getFrameCounter();
        if (progress.warningUntil()<=now) progress.warn(now).install(objects);
        return false;
    }

    /** Whether a custom boss holds the screen, so that its music has to play on. */
    public static boolean bossFight(LevelManager manager) {
        return manager!=null && manager.objectManager!=null && manager.level instanceof AbstractLevel base
                && !base.creations().isEmpty() && CreationProgress.get(manager.objectManager).arena()!=null;
    }

    static void tick(LevelManager manager, AbstractPlayableSprite player) {
        if (manager.objectManager==null) return;
        com.openggf.level.objects.creation.CreationArena.release(manager.objectManager.getObjectServices());
        if (player==null || player.getDead()) return;
        var progress=CreationProgress.get(manager.objectManager);
        if (progress.finish()) {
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
