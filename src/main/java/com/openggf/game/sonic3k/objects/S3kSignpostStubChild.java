package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.SpritePassSubmission;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;
import java.util.logging.Logger;

/**
 * Signpost stub/post child object.
 *
 * <p>Simple child that follows the signpost with a Y offset of +0x18,
 * representing the post/pole beneath the spinning sign face.
 * Stops drawing when the parent signals deletion and retires on its next dispatch.
 */
public class S3kSignpostStubChild extends AbstractObjectInstance
        implements RewindRecreatable, RomWorldPositionedObject, SpritePassSubmission {

    private static final Logger LOG = Logger.getLogger(S3kSignpostStubChild.class.getName());

    private static final int Y_OFFSET = 0x18;
    @RewindTransient(reason = "parent signpost is relinked from the restore-time graph during recreate")
    private final S3kSignpostInstance parent;
    private int currentX;
    private int currentY;
    private boolean deletePending;

    public S3kSignpostStubChild(S3kSignpostInstance parent) {
        super(null, "S3kSignpostStub");
        this.parent = parent;
        syncPosition();
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        S3kSignpostInstance liveParent = activeSignpostForRewind(ctx);
        return liveParent == null ? null : new S3kSignpostStubChild(liveParent);
    }

    @Override
    public boolean isPersistent() {
        return true;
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
    public void onCarriedAcrossSeamlessTransition(int offsetX, int offsetY) {
        offsetNativePositionWordsPreserveSubpixel(offsetX, offsetY);
    }

    @Override
    public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
        currentX = (currentX + offsetX) & 0xFFFF;
        currentY = (currentY + offsetY) & 0xFFFF;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (deletePending || parent == null || parent.isDestroyed()) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        // Obj_SignpostStubMain refreshes position before Child_Draw_Sprite
        // sees the parent's status bit 7 and branches to Go_Delete_Sprite
        // instead of drawing (sonic3k.asm:176430-176433,178137-178141).
        syncPosition();
        deletePending = parent.deletePending();
    }

    @Override
    public boolean submitsToSpritePass() {
        return !deletePending && !isDestroyed();
    }

    private static S3kSignpostInstance activeSignpostForRewind(RewindRecreateContext ctx) {
        if (ctx == null || ctx.objectServices() == null) {
            return null;
        }
        ObjectManager objectManager = ctx.objectServices().objectManager();
        if (objectManager == null) {
            return null;
        }
        for (ObjectInstance object : objectManager.getActiveObjects()) {
            if (object instanceof S3kSignpostInstance signpost && !signpost.isDestroyed()) {
                return signpost;
            }
        }
        return null;
    }

    private void syncPosition() {
        if (parent != null) {
            currentX = parent.getWorldX();
            currentY = parent.getWorldY() + Y_OFFSET;
        }
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!submitsToSpritePass()) return;
        PatternSpriteRenderer renderer = getStubRenderer();
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        // Single frame (frame 0) at stub position
        renderer.drawFrameIndex(0, currentX, currentY, false, false);
    }

    private PatternSpriteRenderer getStubRenderer() {
        try {
            var renderManager = services().renderManager();
            if (renderManager != null) {
                return renderManager.getRenderer(Sonic3kObjectArtKeys.SIGNPOST_STUB);
            }
        } catch (Exception e) {
            LOG.fine(() -> "S3kSignpostStubChild.getStubRenderer: " + e.getMessage());
        }
        return null;
    }

    @Override
    public int getPriorityBucket() {
        // Obj_SignpostStubMain -> Child_GetPriority copies the parent's display bucket.
        return parent != null ? parent.getPriorityBucket() : RenderPriority.fromS3kWord(0x300);
    }

    @Override
    public boolean isHighPriority() {
        // Child_GetPriority also copies art_tile bit 15 every frame. Without it the post
        // falls behind high-priority foreground tiles while its sign face stays visible.
        return parent != null && parent.isHighPriority();
    }
}
