package com.openggf.level.objects;

/** Engine-only notification that a native object left its level comparison loop. */
public final class NativeLevelExitInternalAccess {
    private NativeLevelExitInternalAccess() { }

    /** Queues an end-of-act fade to the native object's explicitly selected destination. */
    public static void requestNamedLevelAdvance(ObjectServices services, int zone, int act) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(NativeLevelExitInternalAccess.class);
        if (caller.getClassLoader() != NativeLevelExitInternalAccess.class.getClassLoader()) {
            throw new SecurityException("Native level advances belong to the engine object owner");
        }
        if (services instanceof DefaultObjectServices owned) {
            com.openggf.level.NativeLevelLoadAccess.requestNamedLevelAdvance(owned.levelManager(), zone, act);
        } else {
            services.requestZoneAndAct(zone, act, true);
        }
    }

    /**
     * Saves the slot at the level the finished act's results lead to. The request is made before the
     * exit fade, while that act is still loaded, so closing the game during the fade or in a giant
     * ring's special stage keeps the finished act. The last act before the credits has no next level
     * and stays the saved one. A run that returns to its host leaves the campaign where it was.
     */
    public static void saveResultsAdvance(ObjectServices services) {
        if (services.runPolicy().returnsToHostOnActCompletion()) return;
        var level = services.levelManager();
        if (level != null && com.openggf.level.NativeLevelLoadAccess.nextLevel(level)
                instanceof com.openggf.game.ZoneProgressionPlan.Successor next) {
            saveNamedLevelAdvance(services, next.zone(), next.act());
        } else {
            services.requestSessionSave(com.openggf.game.save.SaveReason.PROGRESSION_SAVE);
        }
    }

    /** Only a campaign's final boss exit earns a clear. Loading the last act or credits does not. */
    public static void markCampaignClear(ObjectServices services) {
        var world = services.worldSession();
        var save = world == null ? null : world.getSaveSessionContext();
        if (save != null && save.activeSlot().isPresent()) save.markClear();
    }

    /** Saves the slot at the destination a native object's exit names itself. */
    public static void saveNamedLevelAdvance(ObjectServices services, int zone, int act) {
        com.openggf.game.save.SessionSaveRequests.atLevelExit(zone, act,
                () -> services.requestSessionSave(com.openggf.game.save.SaveReason.PROGRESSION_SAVE));
    }

    /**
     * The act's own ROM exit: the level change or ending request an act raises instead of a
     * results tally. Under a run policy that returns to its host on act completion the exit
     * completes the act instead of leaving it: the act-completion signal is raised for the step
     * that is executing, so the host sees the act complete on the frame the shipped game exits,
     * and a host return is requested for the next boundary, where the run ends or retries as it
     * does after a tally. {@code romExit} (the level request, continuation or ending objects) does
     * not run then, so nothing of the next act or the ending is left pending. Under any other
     * policy {@code romExit} runs as the shipped game does.
     *
     * <p>Tallied acts never come here: their results exit already returns to the host. Stage
     * entries share the level-request path with exits (a Super Emerald arena restart, a stage
     * origin restore), so the exit owner names itself here instead of the request path deciding.
     *
     * @return true when the run's host takes over and {@code romExit} did not run
     */
    public static boolean exitAct(ObjectServices services, Runnable romExit) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(NativeLevelExitInternalAccess.class);
        if (caller.getClassLoader() != NativeLevelExitInternalAccess.class.getClassLoader()) {
            throw new SecurityException("Native act exits belong to the engine object owner");
        }
        if (services.runPolicy().returnsToHostOnActCompletion()) {
            services.gameState().setActCompletionSignalActive(true);
            services.requestHostReturn();
            return true;
        }
        romExit.run();
        return false;
    }

    /**
     * Notifies only the world captured by these injected services. Standalone
     * object hosts without an owned comparison context have nothing to close.
     * This changes diagnostic publication ownership, never physical art work.
     *
     * @return whether the current owning context received the notification
     */
    public static boolean endSourceComparisonAtRomModeChange(ObjectServices services) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(NativeLevelExitInternalAccess.class);
        if (caller.getClassLoader() != NativeLevelExitInternalAccess.class.getClassLoader()) {
            throw new SecurityException("Native level exits belong to the engine object owner");
        }
        return services instanceof DefaultObjectServices owned
                && owned.endSourceComparisonAtRomModeChange();
    }
}
