package com.openggf.level;

import com.openggf.game.rewind.RewindSnapshottable;

/** Internal level-frame access, outside the creator-facing LevelManager surface. */
public final class LevelFrameRuntimeAccess {
    private LevelFrameRuntimeAccess() {
    }

    static void advanceLevelFrameCounter(LevelManager level) {
        level.frameCounter++;
        var updater = level.frameRuntimeUpdater;
        if (updater != null) updater.advanceWaterSurfaceClock();
    }

    static void resetLevelFrameCounter(LevelManager level, int frame) {
        level.frameCounter = frame;
        var updater = level.frameRuntimeUpdater;
        if (updater != null) updater.resetWaterSurfaceClock();
    }

    public static void updateWithoutHudTimer(LevelManager level) {
        level.updateAfterObjects(false);
    }

    public static boolean waterSurfaceFrozen(LevelManager level) {
        return level != null && level.frameRuntimeUpdater.waterSurfaceFrozen;
    }

    public static int waterSurfaceAnimationFrame(LevelManager level, int frameCounter) {
        return level == null ? frameCounter : frameCounter - level.frameRuntimeUpdater.frozenWaterSurfaceFrames;
    }

    public static void registerWaterSurfaceRewind(LevelManager level, com.openggf.game.rewind.RewindRegistry registry) {
        registry.deregister("water-surface-pause-clock");
        var updater = level.frameRuntimeUpdater;
        if (updater == null) return;
        registry.register(new RewindSnapshottable<WaterSurfaceClock>() {
            @Override public String key() { return "water-surface-pause-clock"; }
            @Override public WaterSurfaceClock capture() {
                return new WaterSurfaceClock(updater.frozenWaterSurfaceFrames, updater.waterSurfaceFrozen);
            }
            @Override public void restore(WaterSurfaceClock snapshot) {
                updater.frozenWaterSurfaceFrames = snapshot.frozenFrames();
                updater.waterSurfaceFrozen = snapshot.frozen();
            }
            @Override public void resetForMissingSnapshot() { updater.resetWaterSurfaceClock(); }
        });
    }

    private record WaterSurfaceClock(int frozenFrames, boolean frozen) { }
}
