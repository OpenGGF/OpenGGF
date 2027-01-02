package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreateObjectLinks;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * Pilot of the Mushroom Hill ship. ChildObjDat_7699C creates Obj_RobotnikHead4,
 * which uses the Head3 routines and deletes on parent $38 bit 5
 * (sonic3k.asm:157834-157837,136298-136317).
 */
public final class MhzEndBossRobotnikHeadChild extends AbstractObjectInstance implements RewindRecreatable {
    private static final int Y_OFFSET = -0x1C;
    private static final int PARENT_FLAGS_OFFSET = 0x38;
    private static final int DELETE_WHEN_PARENT_FLAG = 0x20;
    private static final int RENDER_HALF_WIDTH = 0x10;
    private static final int RENDER_HALF_HEIGHT = 0x08;

    @RewindTransient(reason = "Structural parent link; position, priority, and hurt state derive from parent boss.")
    private final MhzEndBossInstance parent;
    private int x;
    private int y;
    private final S3kBossPilot pilot = new S3kBossPilot();

    private MhzEndBossRobotnikHeadChild() {
        this(placeholderParentForRewindProbe());
    }

    public MhzEndBossRobotnikHeadChild(MhzEndBossInstance parent) {
        super(new ObjectSpawn(parent.getX(), parent.getY() + Y_OFFSET,
                        Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0),
                "MHZEndBossRobotnikHead");
        this.parent = parent;
        refreshFromParent();
    }

    @Override
    public com.openggf.game.mutators.ObjectHeadRole headPresentationRole() {
        return com.openggf.game.mutators.ObjectHeadRole.BOSS;
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        MhzEndBossInstance liveParent = RewindRecreateObjectLinks.nearestLiveObject(
                ctx, MhzEndBossInstance.class);
        return liveParent != null ? new MhzEndBossRobotnikHeadChild(liveParent) : null;
    }

    private static MhzEndBossInstance placeholderParentForRewindProbe() {
        return new MhzEndBossInstance(new ObjectSpawn(
                -0xC0,
                0,
                Sonic3kObjectIds.MHZ_END_BOSS,
                0,
                0,
                false,
                0));
    }

    @Override
    public boolean isPersistent() {
        // Obj_RobotnikHead4 tests parent $38 bit 5, then Draw_Sprite.
        // Those routines have no range cull; update owns native retirement.
        return true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        refreshFromParent();
        if ((parent.getCustomFlag(PARENT_FLAGS_OFFSET) & DELETE_WHEN_PARENT_FLAG) != 0) {
            setDestroyed(true);
            return;
        }
        pilot.updateHead3(services(), parent.getState().invulnerable, parent.showsDefeatedHead());
        updateDynamicSpawn(x, y);
    }

    private void refreshFromParent() {
        x = parent.getX();
        y = parent.getY() + Y_OFFSET;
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
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) {
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(pilot.artKey());
        if (renderer == null) {
            return;
        }
        boolean flipX = (parent.getState().renderFlags & 1) != 0;
        renderer.drawFrameIndex(pilot.frame(), x, y, flipX, false);
    }

    @Override
    public int getPriorityBucket() {
        return parent.getPriorityBucket();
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
    public boolean isHighPriority() {
        return parent.isHighPriority();
    }
}
