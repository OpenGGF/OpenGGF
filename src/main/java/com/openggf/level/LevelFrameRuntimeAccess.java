package com.openggf.level;

import com.openggf.game.NativeGameStateOps;
import com.openggf.game.internal.CampaignPauseControls.Continuation;
import com.openggf.game.rewind.RewindSnapshottable;

/** Internal level-frame access, outside the creator-facing LevelManager surface. */
public final class LevelFrameRuntimeAccess {
    private LevelFrameRuntimeAccess() {
    }

    public static void updateWithoutHudTimer(LevelManager level) {
        level.updateAfterObjects(false);
    }

    public static boolean waterSurfaceFrozen(LevelManager level) {
        var state = level == null ? null : level.boundaryGameState();
        if (state == null) return false;
        // Surf_Action (1B LZ Water Surface.asm:41-60) and loc_1F28A /
        // loc_1F296 (sonic3k.asm:43243-43256): select the continuous
        // mapping on the Start row, then hold its animation until resume.
        var phase = NativeGameStateOps.campaignPauseContinuation(state);
        return phase == Continuation.ENTER
                || state.isGamePaused() && phase != Continuation.NONE;
    }

    public static int waterSurfaceAnimationFrame(LevelManager level, int frameCounter) {
        return level == null ? frameCounter : frameCounter - level.frozenWaterSurfaceFrames;
    }

    public static void registerWaterSurfaceRewind(LevelManager level, com.openggf.game.rewind.RewindRegistry registry) {
        registry.deregister("water-surface-pause-clock");
        registry.register(new RewindSnapshottable<Integer>() {
            @Override public String key() { return "water-surface-pause-clock"; }
            @Override public Integer capture() { return level.frozenWaterSurfaceFrames; }
            @Override public void restore(Integer snapshot) { level.frozenWaterSurfaceFrames = snapshot; }
            @Override public void resetForMissingSnapshot() { level.frozenWaterSurfaceFrames = 0; }
        });
    }
}
