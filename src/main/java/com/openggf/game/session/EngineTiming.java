package com.openggf.game.session;

import com.openggf.game.timing.VIntRunCounter;

/**
 * Engine-internal access to timing owners held by {@link EngineContext}. Kept out
 * of {@code EngineContext}'s public (Mod API) surface: creator code never reads the
 * power-on {@code V_int_run_count}.
 */
public final class EngineTiming {

    /**
     * Start the next race load on the same frame in live play and verification.
     * VInt_Done (sonic3k.asm:558-559) increments V_int_run_count across stock loads.
     * Races have no recorded menu or previous attempt to supply that history. Seed
     * before the loader samples either the engine clock or the outgoing object
     * manager. A retry can also reuse the sprite clock read by level events.
     */
    public static void resetForRaceLoad() {
        vIntRunCounter().seed(0);
        var mode = SessionManager.getCurrentGameplayMode();
        if (mode == null) return;
        var level = mode.getLevelManager();
        var objects = level == null ? null : level.getObjectManager();
        if (objects != null) {
            objects.initVblaCounter(0);
            objects.initVIntRunCounterPhaseOffset(0);
        }
        if (mode.getSpriteManager() != null) mode.getSpriteManager().setFrameCounter(0);
    }

    private EngineTiming() {
    }

    /** The power-on {@code V_int_run_count} owner of {@code context}. */
    public static VIntRunCounter vIntRunCounter(EngineContext context) {
        return context.vIntRunCounter();
    }

    /** The power-on {@code V_int_run_count} owner of the current engine context. */
    public static VIntRunCounter vIntRunCounter() {
        return EngineServices.current().vIntRunCounter();
    }
}
