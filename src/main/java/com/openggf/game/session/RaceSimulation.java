package com.openggf.game.session;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenDrawMode;

import static com.openggf.configuration.SonicConfiguration.WIDESCREEN_DRAW_MODE;

/**
 * A race recording carries no display settings. Keep the selected picture size,
 * but use the native camera for placement, culling and gameplay until the host
 * regains control. A caller (including a replay worker) may already have pinned
 * a session setting above the saved preference.
 */
public final class RaceSimulation implements AutoCloseable {
    private final SonicConfigurationService config;
    private final Object previousOverride;

    public RaceSimulation(SonicConfigurationService config) {
        this.config = config;
        previousOverride = config.hasSessionOverride(WIDESCREEN_DRAW_MODE)
                ? config.getConfigValue(WIDESCREEN_DRAW_MODE) : null;
        config.setSessionOverride(WIDESCREEN_DRAW_MODE, WidescreenDrawMode.NATIVE.name());
    }

    /**
     * Start the next race load on the same frame in live play and verification.
     * VInt_Done (sonic3k.asm:558-559) increments V_int_run_count across stock loads.
     * Races have no recorded menu or previous attempt to supply that history. Seed
     * before the loader samples either the engine clock or the outgoing object
     * manager. A retry can also reuse the sprite clock read by level events.
     */
    public void prepareLoad() {
        EngineTiming.vIntRunCounter().seed(0);
        var mode = SessionManager.getCurrentGameplayMode();
        if (mode == null) return;
        var level = mode.getLevelManager();
        var objects = level == null ? null : level.getObjectManager();
        if (objects != null) {
            objects.initVblaCounter(0);
            objects.initVIntRunCounterPhaseOffset(0);
        }
        var sprites = mode.getSpriteManager();
        if (sprites == null) return;
        sprites.setFrameCounter(0);
        // Level_ClrRam (s2.asm:4806-4810) clears player state before the title
        // passes. A reused animator can otherwise select Walk during the omitted
        // presentation using the previous attempt's last ground speed.
        var player = sprites.getMainPlayable();
        if (player != null) player.getAnimationManager().clearGroundMovementAnimSpeed();
    }

    @Override public void close() {
        if (previousOverride == null) config.clearSessionOverride(WIDESCREEN_DRAW_MODE);
        else config.setSessionOverride(WIDESCREEN_DRAW_MODE, previousOverride);
    }
}
