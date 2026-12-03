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
