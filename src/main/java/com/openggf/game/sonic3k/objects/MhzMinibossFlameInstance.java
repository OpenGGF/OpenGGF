package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.TouchActorContextPolicy;
import com.openggf.level.objects.TouchAttackBouncePolicy;
import com.openggf.level.objects.TouchCategoryDecodeMode;
import com.openggf.level.objects.TouchOverlapStopPolicy;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchShieldDeflectCapability;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * MHZ miniboss flame child spawned by {@code ChildObjDat_75E84} / {@code loc_757C0}.
 */
final class MhzMinibossFlameInstance extends AbstractObjectInstance
        implements TouchResponseProvider, RewindRecreatable, RomWorldPositionedObject {
    private static final int COLLISION_FLAGS = 0x9A;
    private static final int COLLISION_PROPERTY = 0x16;
    // loc_757C0 (sonic3k.asm:156160-156164) sets shield_reaction bit 4.
    private static final TouchResponseProfile TOUCH_PROFILE = new TouchResponseProfile(
            TouchCategoryDecodeMode.NORMAL, false, true, false,
            TouchShieldDeflectCapability.NONE, 1 << 4, TouchAttackBouncePolicy.STANDARD_ENEMY_KILL,
            TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
            TouchOverlapStopPolicy.STOP_AFTER_FIRST_OVERLAP_FOR_ALL_ACTORS);
    private static final int[] RAW_MAPPING_FRAME = {
            0x16, 0x16, 0x16, 0x16, 0x16, 0x17, 0x16, 0x16, 0x16, 0x16, 0x16,
            0x16, 0x16, 0x16, 0x16, 0x16, 0x16, 0x16, 0x16, 0x16, 0x16, 0x16
    };
    private static final int[] PRIORITY_BUCKET = {
            5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 3, 3, 3, 3, 3, 5, 5, 5, 3, 5, 5
    };
    private static final int[][] OFFSETS = {
            { 0x0B, 0x1C, 0x01, 0x1C },
            { 0x0B, 0x1C, 0x01, 0x1C },
            { 0x0B, 0x1C, 0x01, 0x1C },
            { 0x0B, 0x1C, 0x01, 0x1C },
            { -0x08, 0x1C, -0x01, 0x1C },
            { -0x18, 0x12, -0x11, 0x12 },
            { -0x08, 0x1C, -0x01, 0x1C },
            { -0x08, 0x1C, -0x01, 0x1C },
            { -0x11, 0x1C, -0x0A, 0x1C },
            { -0x08, 0x1C, -0x01, 0x1C },
            { -0x11, 0x1C, -0x0A, 0x1C },
            { -0x08, 0x1C, 0x0B, 0x1C },
            { -0x08, 0x1B, 0x0B, 0x1B },
            { -0x08, 0x1C, 0x0B, 0x1C },
            { -0x08, 0x1C, 0x0B, 0x1C },
            { -0x08, 0x1C, 0x0B, 0x1C },
            { -0x08, 0x1C, -0x01, 0x1C },
            { -0x10, 0x1C, -0x09, 0x1C },
            { -0x11, 0x1C, -0x0A, 0x1C },
            { -0x08, 0x1C, 0x0B, 0x1C },
            { 0x0C, 0x1C, 0x06, 0x1C },
            { 0x0B, 0x1C, 0x01, 0x1C }
    };

    private MhzMinibossInstance parent;
    // Non-final so the generic field capturer reapplies it after a rewind
    // recreate (childIndex 0/1 is not spawn-derivable: both flames share subtype 0).
    private int childIndex;
    private int x;
    private int y;
    private int mappingFrame;
    private int priorityBucket;
    private boolean flickerHidden;
    private boolean drewOnPreviousDispatch;
    private boolean visibleOnLastDraw;

    MhzMinibossFlameInstance(MhzMinibossInstance parent, int childIndex) {
        this(new ObjectSpawn(parent.getX(), parent.getY(), Sonic3kObjectIds.MHZ_MINIBOSS, 0, 0, false, 0),
                parent, childIndex);
    }

    MhzMinibossFlameInstance(ObjectSpawn spawn, MhzMinibossInstance parent, int childIndex) {
        super(spawn, "MHZMinibossFlame");
        this.parent = parent;
        this.childIndex = childIndex & 1;
        refreshFromParent();
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        MhzMinibossInstance liveParent = findNearestLiveParentForRewind(ctx);
        if (liveParent == null) {
            return null;
        }
        return new MhzMinibossFlameInstance(ctx.spawn(), liveParent, 0);
    }

    @Override
    public int getX() {
        return x;
    }

    @Override
    public int getY() {
        return y;
    }

    @Override
    public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
        // loc_757C0 (sonic3k.asm:156160-156164) sets render_flags bit 2
        // via SetUp_ObjAttributes2 (sonic3k.asm:176995-177005).
        x = (x + offsetX) & 0xFFFF;
        y = (y + offsetY) & 0xFFFF;
        updateDynamicSpawn(x, y);
    }

    @Override
    public boolean isPersistent() {
        // The flame follows the parent during offscreen waits and retires
        // on the parent's defeat mark, not by distance.
        return true;
    }

    @Override
    public int getCollisionFlags() {
        return visibleAndTouchable() ? COLLISION_FLAGS : 0;
    }

    @Override
    public int getCollisionProperty() {
        return COLLISION_PROPERTY;
    }

    @Override
    public int getShieldReactionFlags() {
        return TOUCH_PROFILE.shieldReactionFlags();
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return TOUCH_PROFILE;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (parent == null || parent.isDestroyed()) {
            setDestroyed(true);
            return;
        }
        // On a skipped draw Render_Sprites leaves bit 7 unchanged
        // (sonic3k.asm:36374-36378), so keep the preceding submitted bit.
        if (drewOnPreviousDispatch) {
            visibleOnLastDraw = isWithinSolidContactBounds();
        }
        refreshFromParent();
        flickerHidden = (vIntRunCount & 1) != 0;
        drewOnPreviousDispatch = visibleAndTouchable();
        // loc_757D6 (sonic3k.asm:156166-156189) reads the previous render bit
        // on every sixteenth interrupt and uses AllocateObject from the lowest slot.
        if (drewOnPreviousDispatch && (vIntRunCount & 0x0F) == 0 && visibleOnLastDraw) {
            spawnFreeChild(() -> new MhzMinibossLeafInstance(
                    new ObjectSpawn(x, y, 0, 0, 0, false, y)));
        }
        // The even branch checks the parent's defeat bit after the leaf
        // allocation. Both branches then mark this slot for its next dispatch
        // (sonic3k.asm:156187-156198, 178144-178149).
        if (parent.getState().defeated) {
            parent = null;
        }
    }

    @Override public int getOnScreenHalfWidth() { return 0x0C; }
    @Override public int getOnScreenHalfHeight() { return 0x0C; }

    private void refreshFromParent() {
        int parentFrame = Math.max(0, Math.min(parent.getMappingFrameForChildSprites(), RAW_MAPPING_FRAME.length - 1));
        mappingFrame = RAW_MAPPING_FRAME[parentFrame];
        priorityBucket = PRIORITY_BUCKET[parentFrame];
        int offsetIndex = childIndex * 2;
        int dx = OFFSETS[parentFrame][offsetIndex];
        int dy = OFFSETS[parentFrame][offsetIndex + 1];
        x = parent.getX() + dx;
        y = parent.getY() + dy;
    }

    private boolean visibleAndTouchable() {
        // loc_757D6 branches around Child_DrawTouch_Sprite on odd
        // V_int_run_count+3 frames, so the flame is absent from both the draw
        // list and Collision_response_list on its flicker-hidden phase.
        return parent != null && !parent.isDestroyed() && !flickerHidden
                && (parent.getCustomFlag(0x38) & 0x40) == 0;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!visibleAndTouchable() || flickerHidden) {
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.MHZ_MINIBOSS);
        if (renderer == null) {
            return;
        }
        // word_75E5E gives the flame palette base 0; the shared body sheet uses 1.
        renderer.drawFrameIndex(mappingFrame, x, y, false, false, 0);
    }

    @Override
    public int getPriorityBucket() {
        return priorityBucket;
    }

    private static MhzMinibossInstance findNearestLiveParentForRewind(RewindRecreateContext ctx) {
        if (ctx == null || ctx.objectServices() == null || ctx.objectServices().objectManager() == null) {
            return null;
        }
        ObjectSpawn spawn = ctx.spawn();
        MhzMinibossInstance best = null;
        long bestDistance = Long.MAX_VALUE;
        for (ObjectInstance instance : ctx.objectServices().objectManager().getActiveObjects()) {
            if (!(instance instanceof MhzMinibossInstance candidate) || candidate.isDestroyed()) {
                continue;
            }
            if (spawn == null) {
                return candidate;
            }
            long dx = candidate.getX() - spawn.x();
            long dy = candidate.getY() - spawn.y();
            long distance = dx * dx + dy * dy;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }
}
