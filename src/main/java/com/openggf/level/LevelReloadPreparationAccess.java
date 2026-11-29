package com.openggf.level;

/**
 * Internal access to host-side preparation for level reloads and act transitions.
 */
public final class LevelReloadPreparationAccess {
    private LevelReloadPreparationAccess() { }

    /**
     * The game has committed to reloading the current act (a death respawn's fade to
     * black has started): decode it on the preparer thread while the screen fades.
     * See {@link LevelManager#prepareCurrentLevelReload()}.
     */
    public static boolean prepareCurrentLevelReload(LevelManager level) {
        return level != null && level.prepareCurrentLevelReload();
    }
    /** Prepares destination ROM data before its seamless act install. */
    public static boolean prepareResidentActTransition(
            LevelManager level, int zone, int act, String mutationKey, boolean omitSecondaryLevelPlc) {
        return level.prepareResidentActTransitionLevelLoad(zone, act, mutationKey, omitSecondaryLevelPlc);
    }

}
