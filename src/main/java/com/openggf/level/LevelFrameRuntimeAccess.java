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

    static void advanceWaterSurfaceClock(LevelManager level) {
        var state = level.boundaryGameState();
        var phase = state == null ? Continuation.NONE : NativeGameStateOps.campaignPauseContinuation(state);
        // Surf_Action (1B LZ Water Surface.asm:41-60) and loc_1F28A /
        // loc_1F296 (sonic3k.asm:43243-43256): select the continuous
        // mapping on the Start row, then hold its animation until resume.
        level.waterSurfaceFrozen = phase == Continuation.ENTER
                || phase != Continuation.NONE && state.isGamePaused();
        if (level.waterSurfaceFrozen) level.frozenWaterSurfaceFrames++;
    }

    public static boolean waterSurfaceFrozen(LevelManager level) {
        return level != null && level.waterSurfaceFrozen;
    }

    public static int waterSurfaceAnimationFrame(LevelManager level, int frameCounter) {
        return level == null ? frameCounter : frameCounter - level.frozenWaterSurfaceFrames;
    }

    public static void registerWaterSurfaceRewind(LevelManager level, com.openggf.game.rewind.RewindRegistry registry) {
        registry.deregister("water-surface-pause-clock");
        registry.register(new RewindSnapshottable<WaterSurfaceClock>() {
            @Override public String key() { return "water-surface-pause-clock"; }
            @Override public WaterSurfaceClock capture() {
                return new WaterSurfaceClock(level.frozenWaterSurfaceFrames, level.waterSurfaceFrozen);
            }
            @Override public void restore(WaterSurfaceClock snapshot) {
                level.frozenWaterSurfaceFrames = snapshot.frozenFrames();
                level.waterSurfaceFrozen = snapshot.frozen();
            }
            @Override public void resetForMissingSnapshot() { level.resetWaterSurfaceClock(); }
        });
    }

    private record WaterSurfaceClock(int frozenFrames, boolean frozen) { }
}
