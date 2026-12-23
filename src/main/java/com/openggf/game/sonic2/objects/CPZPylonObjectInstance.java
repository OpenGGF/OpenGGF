package com.openggf.game.sonic2.objects;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.CameraRelativeDraw;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RewindRecreateContext;

import java.util.List;

/** Obj7C, the screen-space steelwork in CPZ's reserved slot $0D. */
@CameraRelativeDraw(CameraRelativeDraw.Use.SCREEN_POSITION)
public class CPZPylonObjectInstance extends AbstractObjectInstance implements RewindRecreatable, ObjectVisualFacing.NonDirectional {
    // RunObjects samples the camera before DeformBgLayer moves it. BuildSprites
    // uses those saved coordinates later in Level_MainLoop (s2.asm:5094-5113).
    private int cameraX;
    private int cameraY;

    public CPZPylonObjectInstance(ObjectSpawn spawn, String name) {
        super(spawn, name);
    }

    @Override
    public CPZPylonObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new CPZPylonObjectInstance(ctx.spawn(), getName());
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        var camera = services().camera();
        cameraX = camera.getX();
        cameraY = camera.getY();
    }

    @Override
    public int getX() { return screenX(cameraX); }

    @Override
    public int getY() { return 0x80 - ((cameraY >> 1) & 0x3F); }

    private static int screenX(int cameraX) {
        // Obj7C_Main (s2.asm:46665-46684) truncates each shift separately.
        // BuildSprites_ScreenSpaceObj (s2.asm:30597-30600) skips the world
        // transform. DrawSprite_Loop (s2.asm:30822-30832) wraps each piece's
        // left edge (all nine start at -16) before the screen bias is removed.
        int x = cameraX & 0x3FF;
        int left = (-(x >> 1) - (x >> 2) - 16) & 0x1FF;
        return Math.max(1, left) - 0x80 + 16;
    }

    @Override
    public boolean isHighPriority() { return false; }

    @Override
    public int getPriorityBucket() { return RenderPriority.MAX; }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        // The reserved slot survives the part of each interval that skips DisplaySprite.
        return true;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        var camera = services().camera();
        int x = CameraPresentationAccess.pictureCameraX(camera);
        int sampledX = cameraX + (x - camera.getX());
        if ((sampledX & 0x3FF) >= 0x2E0) return;
        var renderer = getRenderer(Sonic2ObjectArtKeys.CPZ_PYLON);
        if (renderer == null) return;

        // Obj7C_Init (s2.asm:46656-46663) sets priority in the base tile.
        // Every mapping also sets it. DrawSprite_Loop (s2.asm:30820-30825)
        // adds the words, clearing the bit and adding palette lines 2 and 1.
        renderer.drawFrameIndexForcedPriority(0, x + screenX(sampledX), camera.getY() + getY(),
                false, false, -1, false);
    }
}
