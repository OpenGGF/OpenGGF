package com.openggf.level;

import com.openggf.level.scroll.BgTilemapUpdateMode;

/** Selects the same retained tile window for live gameplay and a captured cinematic background. */
final class BackgroundTilemapWindow {
    private BackgroundTilemapWindow() {}

    static boolean select(LevelTilemapManager tiles, int bgCameraX,
            BgTilemapUpdateMode updateMode, boolean fullWidth, boolean persistentPlane, boolean wraps,
            int periodWidth, int contiguousWidth, int loopBandBaseY) {
        if (fullWidth) {
            if (tiles.getBgTilemapBaseX() != 0) {
                tiles.setBgTilemapBaseX(0);
                tiles.setBackgroundTilemapDirty(true);
            }
            periodWidth = contiguousWidth;
        } else if (updateMode == BgTilemapUpdateMode.STATIC_WINDOW && !persistentPlane
                && bgCameraX != Integer.MIN_VALUE && wraps) {
            int newBase = Math.floorDiv(bgCameraX, 16) * 16;
            if (newBase != tiles.getBgTilemapBaseX()) tiles.requestBgWindowBaseX(newBase);
        } else if (updateMode == BgTilemapUpdateMode.STATIC_WINDOW && tiles.getBgTilemapBaseX() != 0) {
            tiles.setBgTilemapBaseX(0);
            tiles.setBackgroundTilemapDirty(true);
        }
        if (periodWidth != tiles.getCurrentBgPeriodWidth()) {
            tiles.setCurrentBgPeriodWidth(periodWidth);
            // Only wrapped backgrounds use the scroll period as their storage
            // width. A full layout keeps the same tiles when the shader starts
            // sampling a wider or narrower part of it.
            if (wraps) {
                tiles.setBackgroundTilemapDirty(true);
            }
        }
        // CNZ1BGE_Boss loops its retained band without exposing the room floor.
        if (loopBandBaseY != tiles.getBgLoopBandBaseY()) {
            tiles.setBgLoopBandBaseY(loopBandBaseY);
            tiles.setBackgroundTilemapDirty(true);
        }
        return fullWidth;
    }
}
