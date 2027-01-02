package com.openggf.game.sonic3k.render;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.sonic3k.scroll.SwScrlFbz;
import com.openggf.level.LevelFrameRuntimeAccess;

/**
 * A departing runner leaves the cloud room for the ship. The room's sky and deck use both planes
 * until it has scrolled away, so the interior is drawn over that sky, from the room's end on.
 */
public final class FbzDepartingInterior {
    private FbzDepartingInterior() { }

    public static void draw(SpecialRenderEffectContext context) {
        var level = context.levelManager();
        if (!LevelFrameRuntimeAccess.runwayFloorShown(level)) return;
        int x = LevelFrameRuntimeAccess.shownCameraX(level) + LevelFrameRuntimeAccess.shownTravel(level);
        int inset = CameraPresentationAccess.centredInset(context.camera());
        int y = LevelFrameRuntimeAccess.shownCameraY(level);
        LevelFrameRuntimeAccess.drawPastRoom(level, context.graphicsManager(),
                () -> HczBgHighPriorityTileRenderer.renderView(context, SwScrlFbz.interior(x, y, inset)));
    }
}
