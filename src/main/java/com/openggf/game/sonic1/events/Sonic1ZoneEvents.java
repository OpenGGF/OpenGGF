package com.openggf.game.sonic1.events;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.camera.Camera;
import com.openggf.audio.AudioManager;
import com.openggf.game.GameServices;
import com.openggf.game.GameStateManager;
import com.openggf.game.mutation.ZoneLayoutMutationPipeline;
import com.openggf.game.sonic1.resources.Sonic1PlcService;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.io.IOException;

/**
 * Base class for Sonic 1 per-zone dynamic level events.
 * Each zone has its own event routine counter (ROM: v_dle_routine)
 * that tracks progress through Act 3 boss sequences.
 */
abstract class Sonic1ZoneEvents {
    protected int eventRoutine;
    private Integer pendingPlcId;

    Sonic1ZoneEvents() {
    }

    /**
     * Returns the current Camera singleton. Always call this accessor rather
     * than caching the reference, so it survives singleton replacement.
     */
    protected Camera camera() {
        return GameServices.camera();
    }

    /** Declare the final rectangle before a fast scroll can cross the trigger.
     * The existing level limit supplies the right edge, even when the ship
     * appears a little before it (Marble). */
    protected int bossApproachX(int trigger) {
        int x = bossCameraX() & 0xFFFF;
        if (x + camera().getFastScrollCap() >= trigger) {
            NativeViewportFraming.approachArena(camera(), trigger, camera().getMaxX());
        } else {
            NativeViewportFraming.leaveArena(camera());
        }
        return x;
    }

    /** The act-end routines copy v_screenposx to v_limitleft2, even after
     * the ship starts opening the right wall. Keep that word in ROM space. */
    protected short bossCameraX() {
        var camera = camera();
        return camera.getWidth() > 320 && !LevelFrameRuntimeAccess.onRunwayStrip(levelManager())
                ? NativeViewportFraming.nativeX(camera) : camera.getX();
    }

    protected LevelManager levelManager() {
        return GameServices.level();
    }

    protected AudioManager audio() {
        return GameServices.audio();
    }

    protected GameStateManager gameState() {
        return GameServices.gameState();
    }

    static boolean isScreenLocked() {
        return GameServices.gameState().isScreenLocked();
    }

    protected ZoneLayoutMutationPipeline mutationPipeline() {
        return GameServices.zoneLayoutMutationPipeline();
    }

    protected boolean isRevision00() {
        return gameService(com.openggf.data.RetailRomRevision.class)
                == com.openggf.data.RetailRomRevision.S1_REV00;
    }

    protected <T> T gameService(Class<T> type) {
        return currentGameService(type);
    }

    static <T> T currentGameService(Class<T> type) {
        return GameServices.module().getGameService(type);
    }

    static Camera cameraOrNull() {
        return GameServices.cameraOrNull();
    }

    /** Retries rejected one-shot work without consuming the current DLE frame. */
    protected void retryPendingPlc() {
        if (pendingPlcId == null) return;
        if (publishSonic1Plc(pendingPlcId)) pendingPlcId = null;
    }

    /** Submits an S1 {@code AddPLC} cue while preserving the eager object-art path. */
    protected boolean requestSonic1Plc(int plcId) {
        if (publishSonic1Plc(plcId)) return true;
        pendingPlcId = plcId;
        return false;
    }

    private boolean publishSonic1Plc(int plcId) {
        try {
            Sonic1PlcService plcService = gameService(Sonic1PlcService.class);
            if (plcService != null) {
                plcService.append(plcId);
            }
            return true;
        } catch (IOException | RuntimeException ignored) {
            return false;
        }
    }

    static AbstractPlayableSprite focusedSpriteOrNull() {
        try {
            return GameServices.camera().getFocusedSprite();
        } catch (IllegalStateException ex) {
            return null;
        }
    }

    protected static List<AbstractPlayableSprite> participants(AbstractPlayableSprite main) {
        ArrayList<AbstractPlayableSprite> players = new ArrayList<>();
        if (main != null) {
            players.add(main);
        }
        for (AbstractPlayableSprite sidekick : GameServices.sprites().getRegisteredSidekicks()) {
            if (sidekick != main) {
                players.add(sidekick);
            }
        }
        return players;
    }

    static void lockPlayersForTransition(AbstractPlayableSprite progressionOwner) {
        for (AbstractPlayableSprite participant : participants(progressionOwner)) {
            participant.setControlLocked(true);
        }
    }

    /** Reset event state for a new level. */
    void init() {
        eventRoutine = 0;
        pendingPlcId = null;
    }

    /** Run per-frame event logic for the given act. */
    abstract void update(int act);

    /**
     * Whether this handler's level runs the ROM {@code Level_MainLoop} tail
     * slot, i.e. {@code SignpostArtLoad} (docs/s1disasm/sonic.asm:3035).
     * <p>
     * True for every ordinary level, which the ROM plays from
     * {@code Level_MainLoop}. The ending sequence has its own main loop
     * ({@code End_MainLoop}, docs/s1disasm/sonic.asm:3662-3680), which calls
     * neither {@code RunPLC} nor {@code SignpostArtLoad}.
     */
    boolean runsLevelMainLoopTail() {
        return true;
    }

    protected <T extends ObjectInstance> T spawnObject(Supplier<T> factory) {
        LevelManager lm = levelManager();
        if (lm == null || lm.getObjectManager() == null) {
            return null;
        }
        return lm.getObjectManager().createDynamicObject(factory);
    }

    int getEventRoutine() {
        return eventRoutine;
    }

    void setEventRoutine(int routine) {
        this.eventRoutine = routine;
    }

    /** Rewind sidecar for deferred native PLC publication. */
    final int getPendingPlcIdForRewind() {
        return pendingPlcId == null ? -1 : pendingPlcId;
    }

    /** Restores deferred native PLC publication without replaying owner effects. */
    final void setPendingPlcIdForRewind(int plcId) {
        pendingPlcId = plcId < 0 ? null : plcId;
    }
}
