package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.rings.RingManager;

import java.util.List;

/** A falling sign's independently dispatched, orbiting ring sparkle. */
public final class S3kSignpostSparkleChild extends AbstractObjectInstance
        implements SpawnRewindRecreatable, RomWorldPositionedObject {

    private int worldX;
    private int worldY;
    private int anchorX;
    private int velocity;
    private boolean highPriority;
    private boolean initialized;
    private int wait;

    public S3kSignpostSparkleChild(int x, int y) {
        super(null, "S3kSignpostSparkle");
        worldX = x & 0xFFFF;
        worldY = y & 0xFFFF;
    }

    public S3kSignpostSparkleChild(ObjectSpawn spawn) {
        this(spawn != null ? spawn.x() : 0, spawn != null ? spawn.y() : 0);
    }

    @Override public int getX() { return worldX; }
    @Override public int getY() { return worldY; }
    @Override public boolean isPersistent() { return true; }
    @Override public boolean isHighPriority() { return highPriority; }

    // ObjDat_SignpostSparkle (sonic3k.asm:176550-176554).
    @Override public int getOnScreenHalfWidth() { return 8; }
    @Override public int getOnScreenHalfHeight() { return 8; }

    @Override
    public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
        // The transition offsets x_pos/y_pos, leaving the saved $3A word alone.
        worldX = (worldX + offsetX) & 0xFFFF;
        worldY = (worldY + offsetY) & 0xFFFF;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (!initialized) {
            // Obj_SignpostSparkle (sonic3k.asm:176382-176398) falls straight
            // through to movement. Only the first dispatch reads P1's art bit.
            initialized = true;
            PlayableEntity p1 = services().playerQuery().mainPlayerOrNull();
            if (p1 == null) p1 = player;
            highPriority = p1 != null && p1.isHighPriority();
            worldY = (worldY + S3kSignpostInstance.romSparkleYOffset(services().rng())) & 0xFFFF;
            anchorX = worldX;
            velocity = 0x1000;
            wait = 0x20;
        } else if (wait < 0) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }

        // Obj_SignpostSparkleMain (sonic3k.asm:176400-176419) compares
        // unsigned X words. The velocity stays a whole number of pixels.
        velocity = (short) (velocity + (worldX < anchorX ? 0x400 : -0x400));
        worldX = (worldX + (velocity >> 8)) & 0xFFFF;
        // Obj_Wait (sonic3k.asm:178040-178048) calls Go_Delete_Sprite on
        // underflow. The caller still draws on that pass.
        wait--;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!initialized || isDestroyed()) return;
        RingManager rings = services().ringManager();
        if (rings == null) return;
        // AniRaw_SignpostSparkle (sonic3k.asm:176572-176573) uses frames
        // 4..7 with delay 1. Animate_RawNoSST (sonic3k.asm:177432-177453)
        // advances before the first read, so frame 5 draws first and $FC
        // returns to frame 4. The wait and animation tick on the same passes.
        int passes = 0x20 - wait;
        int frameOffset = ((passes + 1) / 2) & 3;
        rings.drawFrameIndex(rings.getSparkleStartIndex() + frameOffset, worldX, worldY);
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.fromS3kWord(velocity < 0 ? 0x380 : 0x280);
    }
}
