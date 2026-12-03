package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.TouchActorContextPolicy;
import com.openggf.level.objects.TouchAttackBouncePolicy;
import com.openggf.level.objects.TouchCategoryDecodeMode;
import com.openggf.level.objects.TouchOverlapStopPolicy;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchShieldDeflectCapability;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/** A ChildObjDat_6EDE4 parent lobe or ChildObjDat_6EDDC arm lobe. */
final class CnzEndBossFieldChild extends AbstractObjectInstance
        implements TouchResponseProvider, RewindRecreatable {
    private static final TouchResponseProfile TOUCH_RESPONSE_PROFILE = new TouchResponseProfile(
            TouchCategoryDecodeMode.NORMAL, false, true, true,
            TouchShieldDeflectCapability.NONE, 0x20, TouchAttackBouncePolicy.STANDARD_ENEMY_KILL,
            TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
            TouchOverlapStopPolicy.STOP_AFTER_FIRST_OVERLAP_FOR_MAIN_ONLY);

    private enum Phase { SETUP, SETUP_DELAY, ACTIVE }

    private final CnzEndBossInstance boss;
    private final CnzEndBossArmChild arm;
    private final int xOffset;
    private int centreX;
    private int centreY;
    private Phase phase = Phase.SETUP;
    private boolean touchPublished;
    private boolean retirementPending;
    private int frame = 6;
    private int animationIndex;
    private int renderFlip;
    // byte_6EE2C (sonic3k.asm:146810-146811) advances the frames before
    // loc_6EB34 (sonic3k.asm:146466-146474) publishes frame 9 and the flip.
    private static final int[] FRAMES = {6, 9, 7, 9};

    CnzEndBossFieldChild(CnzEndBossInstance boss, int xOffset) {
        this(boss, null, xOffset, xOffset < 0 ? 0 : 2);
    }

    CnzEndBossFieldChild(CnzEndBossInstance boss, CnzEndBossArmChild arm) {
        this(boss, arm, 0, arm.getSpawn().subtype());
    }

    private CnzEndBossFieldChild(CnzEndBossInstance boss, CnzEndBossArmChild arm,
                                int xOffset, int subtype) {
        super(new ObjectSpawn(parentX(boss, arm) + xOffset, parentY(boss, arm) + yOffset(arm),
                0, subtype, 0, false, 0), "CNZEndBossField");
        this.boss = boss;
        this.arm = arm;
        this.xOffset = xOffset;
        refreshPosition();
    }

    private static int parentX(CnzEndBossInstance boss, CnzEndBossArmChild arm) {
        return arm == null ? boss.getCentreX() : arm.getCentreX();
    }

    private static int parentY(CnzEndBossInstance boss, CnzEndBossArmChild arm) {
        return arm == null ? boss.getCentreY() : arm.getCentreY();
    }

    private static int yOffset(CnzEndBossArmChild arm) {
        return arm == null ? 0x54 : 0x4C;
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        CnzEndBossArmChild restoredArm = ctx.capturedParent(CnzEndBossArmChild.class);
        if (restoredArm != null) {
            return new CnzEndBossFieldChild(restoredArm.owningBoss(), restoredArm);
        }
        CnzEndBossInstance restoredBoss = ctx.hasKnownConstructionFamily()
                ? ctx.capturedParent(CnzEndBossInstance.class) : CnzEndBossRewindLinks.boss(ctx);
        return restoredBoss == null ? null
                : new CnzEndBossFieldChild(restoredBoss, ctx.spawn().subtype() == 0 ? -0x0C : 0x0C);
    }

    @Override public int getX() { return centreX - 0x10; }
    @Override public int getY() { return centreY - 0x40; }
    public int getCentreX() { return centreX; }
    public int getCentreY() { return centreY; }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (retirementPending) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        // loc_6EADA/loc_6EB0C (sonic3k.asm:146440-146463) return before
        // collision publication, with an extra setup pass for subtype bit 1.
        switch (phase) {
            case SETUP -> phase = (getSpawn().subtype() & 2) != 0 ? Phase.SETUP_DELAY : Phase.ACTIVE;
            case SETUP_DELAY -> phase = Phase.ACTIVE;
            case ACTIVE -> {
                refreshPosition();
                boss.playGravityMachineSfx(vIntRunCount);
                advanceAnimation();
                touchPublished = true;
                updateDynamicSpawn(centreX, centreY);
            }
        }
        // sub_6EC1E (sonic3k.asm:146567-146578) schedules the delete.
        // The active dispatch still tail-calls Draw_And_Touch_Sprite.
        retirementPending = arm == null
                ? !boss.magneticFieldActive() || boss.defeatStarted() || boss.isDestroyed()
                : !arm.fieldActive();
    }

    private void refreshPosition() {
        centreX = parentX(boss, arm) + xOffset;
        centreY = parentY(boss, arm) + yOffset(arm);
    }

    private void advanceAnimation() {
        frame = FRAMES[animationIndex++];
        if (animationIndex == FRAMES.length) {
            animationIndex = 0;
            renderFlip = (renderFlip + 1) & 3;
        }
    }

    @Override public int getCollisionFlags() { return phase == Phase.SETUP || isDestroyed() ? 0 : 0xAB; }
    @Override public int getCollisionProperty() { return 0; }
    @Override public int getShieldReactionFlags() { return TOUCH_RESPONSE_PROFILE.shieldReactionFlags(); }
    @Override public TouchResponseProfile getTouchResponseProfile() { return TOUCH_RESPONSE_PROFILE; }
    @Override public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return TOUCH_RESPONSE_PROFILE;
    }
    @Override public boolean publishesTouchResponseListEntryThisFrame() { return touchPublished; }
    @Override public TouchRegion[] getMultiTouchRegions() {
        return new TouchRegion[] {new TouchRegion(centreX, centreY, getCollisionFlags(), getShieldReactionFlags())};
    }
    @Override public int getPriorityBucket() { return 1; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!touchPublished) return;
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.CNZ_END_BOSS);
        if (renderer != null && renderer.isReady()) {
            renderer.drawFrameIndex(frame, centreX, centreY, (renderFlip & 1) != 0, (renderFlip & 2) != 0);
        }
    }
}
