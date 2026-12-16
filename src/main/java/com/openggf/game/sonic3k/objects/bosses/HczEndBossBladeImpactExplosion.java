package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.objects.HczImpactExplosionAnimation;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.boss.AbstractBossChild;

import java.util.List;

/** HCZ end-boss blade impact explosion (ROM loc_6B77C / loc_6B7A2). */
public final class HczEndBossBladeImpactExplosion extends AbstractBossChild
        implements TouchResponseProvider, RewindRecreatable {
    private static final int HURT_COLLISION = 0x8B;
    private static final int NON_HURTING_FRAME = 3;

    private final HczEndBossInstance boss;
    private final HczImpactExplosionAnimation animation = new HczImpactExplosionAnimation();

    public HczEndBossBladeImpactExplosion(HczEndBossInstance boss, int x, int y) {
        // HCZEndBossExplosion_ObjData priority $80 (sonic3k.asm:142248-142251), applied by
        // HCZEndBossExplosion_Init (sonic3k.asm:141596-141598).
        super(boss, "HCZEndBossBladeImpactExplosion", RenderPriority.fromS3kWord(0x80), 0);
        this.boss = boss;
        currentX = x;
        currentY = y;
        updateDynamicSpawn();
    }

    @Override
    public boolean isHighPriority() {
        // HCZEndBossExplosion_ObjData art make_art_tile(ArtTile_Explosion,0,1) sets bit 15
        // (sonic3k.asm:142250).
        return true;
    }

    @Override
    public HczEndBossBladeImpactExplosion recreateForRewind(RewindRecreateContext ctx) {
        HczEndBossInstance restoredBoss = HczEndBossRewindLinks.nearestBoss(ctx);
        return restoredBoss == null
                ? null
                : new HczEndBossBladeImpactExplosion(restoredBoss, currentX, currentY);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (!beginUpdate(vIntRunCount)) {
            return;
        }
        if (boss.isDefeatSignal() || !animation.advance(services())) {
            ObjectLifetimeOps.expireDynamic(this);
        }
    }

    @Override
    public int getCollisionFlags() {
        return animation.mappingFrame() < NON_HURTING_FRAME && !isDestroyed() ? HURT_COLLISION : 0;
    }

    @Override
    public int getCollisionProperty() {
        return 0;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile() {
        return TouchResponseProfile.fromProvider(this);
    }

    @Override
    public boolean requiresRenderFlagForTouch() {
        // loc_6B7A2 calls Add_SpriteToCollisionResponseList directly before
        // Draw_Sprite; it is not gated by a display/render flag.
        return false;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed() || services().renderManager().getExplosionRenderer() == null) {
            return;
        }
        services().renderManager().getExplosionRenderer()
                .drawFrameIndex(animation.mappingFrame(), currentX, currentY, false, false);
    }
}
