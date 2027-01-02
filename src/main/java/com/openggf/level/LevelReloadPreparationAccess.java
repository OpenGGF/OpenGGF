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
    /** Starts a detached destination decode during a committed zone-entry fade. */
    public static void prepareZoneEntry(LevelManager level, int zone, int act) {
        level.prepareZoneEntry(zone, act);
    }

    /** Leave the request live for the normal results exit to consume after the fade. */
    public static void prepareResultsReturn(LevelManager level) {
        if (level == null || level.getCurrentLevel() == null) return;
        if (level.getTransitions().hasZoneActRequest()) {
            level.prepareZoneEntry(level.getRequestedZone(), level.getRequestedAct());
        } else {
            level.prepareZoneEntry(level.getCurrentZone(), level.getCurrentAct());
        }
    }

    /** Prepares destination ROM data before its seamless act install. */
    public static boolean prepareResidentActTransition(
            LevelManager level, int zone, int act, String mutationKey, boolean omitSecondaryLevelPlc) {
        return level.prepareResidentActTransitionLevelLoad(zone, act, mutationKey, omitSecondaryLevelPlc);
    }

}
