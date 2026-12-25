package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * Alternating spike child for S3K {@code Obj_MHZEndBoss}.
 *
 * <p>ROM reference: {@code ChildObjDat_76982 -> loc_7665E}. The two children
 * refresh from parent-relative offsets and disarm while the boss flashes.
 * During a dash they take turns drawing and publishing to the touch list.
 */
public final class MhzEndBossSpikeChild extends AbstractObjectInstance
        implements TouchResponseProvider, RewindRecreatable {
    private static final int ACTIVE_COLLISION_FLAGS = 0x8B;
    private static final int DASH_PHASE_FLAG_OFFSET = 0x38;
    private static final int DASH_PHASE_FLAG = 0x40;
    private static final int MAPPING_FRAME = 0x11;
    private static final int RENDER_HALF_WIDTH = 0x10;
    private static final int RENDER_HALF_HEIGHT = 0x10;
    private static final int SHIELD_REACTION_FIRE = 0x10;

    private MhzEndBossInstance parent;
    private int subtype;
    private int xOffset;
    private int yOffset;
    private int x;
    private int y;
    private int collisionFlags;
    private boolean submitted;
    private boolean pendingDelete;

    private MhzEndBossSpikeChild() {
        this(new ObjectSpawn(0, 0, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0));
    }

    /** Pure recreation shell; native parent3 resolves through its captured ObjectRefId. */
    private MhzEndBossSpikeChild(ObjectSpawn spawn) {
        super(spawn, "MHZEndBossSpike");
        subtype = spawn.subtype();
        x = spawn.x();
        y = spawn.y();
    }

    public MhzEndBossSpikeChild(MhzEndBossInstance parent, int subtype, int xOffset, int yOffset) {
        this(new ObjectSpawn(parent.getX() + xOffset, parent.getY() + yOffset,
                Sonic3kObjectIds.MHZ_END_BOSS, subtype, 0, false, 0));
        this.parent = parent;
        this.xOffset = xOffset;
        this.yOffset = yOffset;
        refreshFromParent();
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new MhzEndBossSpikeChild(ctx.spawn());
    }

    @Override
    public boolean isPersistent() {
        // loc_76674 tests the parent status and ends in Draw_Sprite.
        // Those routines have no range cull; update owns native retirement.
        return true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        submitted = false;
        if (pendingDelete || (parent != null && parent.isDestroyed())) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (parent == null) {
            return; // An unhydrated recreation shell has no native authority yet.
        }
        refreshFromParent();
        updateDynamicSpawn(x, y);
        // loc_76674 (sonic3k.asm:157511-157515) branches to loc_766C4
        // after the position refresh, before listing or drawing this spike.
        if (parent.hasRetiredTouchChildren()) {
            pendingDelete = true;
            return;
        }
        // loc_76674 (sonic3k.asm:157511-157519) checks the parent's status
        // bit 6, set and cleared by the hit flash, on BOTH spike slots.
        collisionFlags = parent.getState().invulnerable ? 0 : ACTIVE_COLLISION_FLAGS;
        // loc_76698 (sonic3k.asm:157521-157534) independently selects the
        // slot to list and draw, even while its collision byte is zero.
        boolean oddFrame = (vIntRunCount & 1) != 0;
        submitted = (parent.getCustomFlag(DASH_PHASE_FLAG_OFFSET) & DASH_PHASE_FLAG) != 0
                && (subtype == 0 ? !oddFrame : oddFrame);
    }

    private void refreshFromParent() {
        x = parent.getX() + xOffset;
        y = parent.getY() + yOffset;
    }

    @Override
    public boolean publishesTouchResponseListEntryThisFrame() {
        return submitted;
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
    public int getOnScreenHalfWidth() {
        return RENDER_HALF_WIDTH;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return RENDER_HALF_HEIGHT;
    }

    @Override
    public int getCollisionFlags() {
        return parent == null || pendingDelete || isDestroyed() ? 0 : collisionFlags;
    }

    @Override
    public int getCollisionProperty() {
        return 0;
    }

    @Override
    public int getShieldReactionFlags() {
        return SHIELD_REACTION_FIRE;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile() {
        return TouchResponseProfile.fromProvider(this);
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return TouchResponseProfile.fromProvider(this, multiRegionSource);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!submitted) {
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.MHZ_END_BOSS);
        if (renderer == null) {
            return;
        }
        // ObjDat3_7694C selects palette base 0; body layers use base 1.
        renderer.drawFrameIndexWithPaletteBase(MAPPING_FRAME, x, y, false, false, 0);
    }

    @Override
    public int getPriorityBucket() {
        return 4; // ObjDat3_7694C priority $200
    }
}
