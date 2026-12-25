package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindCapturedReference;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.SpawnDefaultArgsRewindRecreatable;

import java.util.List;

/**
 * One of the two propeller slots above the route-8 floating {@code Obj_EggCapsule}.
 *
 * <p>{@code loc_86592} creates both with {@code ChildObjDat_86B6C} (sonic3k.asm:182273-182278)
 * at {@code child_dx=-$14/+$14}, {@code child_dy=-$24}. The initial attributes come
 * from {@code word_86B56} (sonic3k.asm:182262-182264). Each pass at {@code loc_86810}
 * (sonic3k.asm:181897-181901) follows the parent, advances {@code byte_86BF6}
 * (sonic3k.asm:182323-182324) and draws without collision.
 */
public final class S3kFloatingEggCapsulePropeller extends AbstractObjectInstance
        implements SpawnDefaultArgsRewindRecreatable, ObjectVisualFacing.NonDirectional {
    private static final int CHILD_DY = -0x24;
    // byte_86BF6: delay 0, frames 6..9, $FC restart (sonic3k.asm:182323-182324).
    private static final int[] ANIMATION = {0, 6, 7, 8, 9, 0xFC};
    // word_86B56: priority $200, width $14, height 4, frame 6 (sonic3k.asm:182262-182264).
    private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x200);
    private static final int INITIAL_FRAME = 6;

    @RewindCapturedReference(reason = "ROM Refresh_ChildPosition reads parent3(a0) x_pos/y_pos in loc_86810")
    private AbstractS3kFloatingEndEggCapsuleInstance parent;

    private int childDx;
    private int currentX;
    private int currentY;
    private int mappingFrame;
    private int animFrame;
    private int animFrameTimer;
    private boolean initialized;

    public S3kFloatingEggCapsulePropeller(ObjectSpawn spawn, AbstractS3kFloatingEndEggCapsuleInstance parent) {
        super(spawn, "FloatingEggCapsulePropeller");
        this.parent = parent;
        this.currentX = spawn.x() & 0xFFFF;
        this.currentY = spawn.y() & 0xFFFF;
        // CreateChild1_Normal stores the signed table offset (sonic3k.asm:177027-177032).
        this.childDx = parent == null ? 0 : (byte) (currentX - parent.getX());
    }

    private S3kFloatingEggCapsulePropeller() {
        this(new ObjectSpawn(0, 0, Sonic3kObjectIds.EGG_CAPSULE, 0, 0, false, 0), null);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (parent == null || parent.isDestroyed()) {
            // Child_Draw_Sprite deletes the child with its parent (sonic3k.asm:178137-178141).
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (!initialized) {
            // SetUp_ObjAttributes3 writes frame 6; the fresh SST's anim
            // timer and index are zero. loc_86802 falls into loc_86810.
            initialized = true;
            mappingFrame = INITIAL_FRAME;
        }
        currentX = (parent.getX() + childDx) & 0xFFFF;
        currentY = (parent.getY() + CHILD_DY) & 0xFFFF;
        animateRawNoSst();
    }

    /** Animate_RawNoSST (sonic3k.asm:177432-177453) with the restart command only. */
    private void animateRawNoSst() {
        animFrameTimer = (byte) (animFrameTimer - 1);
        if (animFrameTimer >= 0) {
            return;
        }
        animFrame = (animFrame + 1) & 0xFF;
        int command = ANIMATION[1 + animFrame];
        if (command < 0x80) {
            animFrameTimer = ANIMATION[0];
            mappingFrame = command;
            return;
        }
        // $FC AnimateRaw_Restart, then clr.b anim_frame.
        mappingFrame = ANIMATION[1];
        animFrameTimer = ANIMATION[0];
        animFrame = 0;
    }

    int mappingFrame() {
        return mappingFrame;
    }

    @Override
    public int getX() {
        return currentX;
    }

    @Override
    public int getY() {
        return currentY;
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override public int getOnScreenHalfWidth() { return 0x14; }
    @Override public int getOnScreenHalfHeight() { return 4; }
    @Override public int getPriorityBucket() { return PRIORITY_BUCKET; }
    // CreateChild1_Normal copies ObjDat_EggCapsule's high-priority art_tile.
    @Override public boolean isHighPriority() { return true; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!initialized || isDestroyed()) {
            return;
        }
        var renderer = getRenderer(Sonic3kObjectArtKeys.EGG_CAPSULE);
        if (renderer != null && renderer.isReady()) {
            // Neither CreateChild1_Normal nor loc_86802 sets a flip bit.
            renderer.drawFrameIndex(mappingFrame, currentX, currentY, false, false);
        }
    }
}
