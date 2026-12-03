package com.openggf.game.sonic2.objects;

import com.openggf.level.objects.ObjectVisualFacing;

import com.openggf.game.PlayableEntity;
import com.openggf.camera.Camera;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * Object 7C - CPZ Pylon.
 * <p>
 * A large decorative pylon that renders behind the stage tiles and player,
 * but in front of the background art. Uses parallax scrolling.
 * <p>
 * Based on disassembly from s2.asm lines 46164-46212:
 * - Art: ArtNem_CPZMetalThings at ROM 0x825AE
 * - Mappings: 1 frame with 9 sprite pieces (4x4 tiles each), arranged vertically
 * - All pieces use tile 0 with alternating vertical flip for symmetry
 * - Priority: 7 (highest - renders first/furthest back)
 * <p>
 * Parallax behavior (from disassembly):
 * - Visibility: (Camera_X_pos & 0x3FF) < 0x2E0
 * - X pixel = -3 * (Camera_X_pos & 0x3FF) / 4  (moves left as camera moves right)
 * - Y pixel = 0x100 - ((Camera_Y_pos / 2) & 0x3F)
 * <p>
 * This object is NOT loaded from level object data - it is created automatically
 * when CPZ loads and uses camera-relative positioning.
 */
@com.openggf.level.objects.CameraRelativeDraw(com.openggf.level.objects.CameraRelativeDraw.Use.SCREEN_POSITION)
public class CPZPylonObjectInstance extends AbstractObjectInstance implements RewindRecreatable, ObjectVisualFacing.NonDirectional {
    // Obj7C is foreground parallax scenery with no horizontal facing.

    // Maximum camera X value (masked) for visibility
    private static final int VISIBILITY_THRESHOLD = 0x2E0;

    // Camera X mask for parallax calculation
    private static final int CAMERA_X_MASK = 0x3FF;

    // Camera Y mask after shift
    private static final int CAMERA_Y_MASK = 0x3F;

    // Base Y offset for the pylon
    private static final int BASE_Y = 0x100;

    public CPZPylonObjectInstance(ObjectSpawn spawn, String name) {
        super(spawn, name);
    }

    @Override
    public CPZPylonObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new CPZPylonObjectInstance(ctx.spawn(), getName());
    }

    @Override
    public int getX() {
        return screenX(services().camera().getX());
    }

    private static int screenX(int cameraX) {
        // X position uses parallax: -3 * (cameraX & 0x3FF) / 4
        int masked = cameraX & CAMERA_X_MASK;
        // Original: asr.w #1,d1 -> d1/2; move.w d1,d0; asr.w #1,d1 -> d1/4; add.w d1,d0 -> 3/4; neg.w d0
        int x = (masked >> 1) + (masked >> 2);  // 3/4 of masked value
        return -x;
    }

    @Override
    public int getY() {
        // Y position: 0x100 - ((cameraY / 2) & 0x3F)
        Camera camera = services().camera();
        int cameraY = camera.getY();
        int yOffset = (cameraY >> 1) & CAMERA_Y_MASK;
        return BASE_Y - yOffset;
    }

    @Override
    public boolean isHighPriority() {
        // Render in LOW priority pass (after low-pri tiles, before high-pri tiles)
        // This matches VDP high-priority sprite behavior
        return false;
    }

    @Override
    public int getPriorityBucket() {
        // Bucket 7 renders first (furthest back) in the render loop
        return RenderPriority.MAX;
    }

    /**
     * Checks if the pylon should be visible based on camera position.
     */
    private static boolean isVisible(int cameraX) {
        return (cameraX & CAMERA_X_MASK) < VISIBILITY_THRESHOLD;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        // No update logic needed - pylon is purely decorative
    }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        // Obj7C_Main (s2.asm:46665-46684) skips drawing outside its parallax
        // interval. The reserved slot stays occupied for the duration of the act.
        return true;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        Camera camera = services().camera();
        // Parallax from the camera the drawn picture shows (a held widescreen picture's
        // centre); equals Camera_X_pos otherwise. Draw-only.
        int cameraX = com.openggf.camera.CameraPresentationAccess.pictureCameraX(camera);
        if (!isVisible(cameraX)) {
            return;
        }

        PatternSpriteRenderer renderer = getRenderer(Sonic2ObjectArtKeys.CPZ_PYLON);
        if (renderer == null) return;

        int cameraY = camera.getY();

        // Calculate screen position using correct parallax formulas
        int screenX = screenX(cameraX);
        int screenY = getY();

        // Convert to world position for rendering
        // Screen coordinates are relative to camera, so:
        // worldX = cameraX + screenX
        // worldY = cameraY + screenY
        int worldX = cameraX + screenX;
        int worldY = cameraY + screenY;

        // Render frame 0 (the single frame containing all 9 pieces)
        renderer.drawFrameIndex(0, worldX, worldY, false, false);
    }
}
