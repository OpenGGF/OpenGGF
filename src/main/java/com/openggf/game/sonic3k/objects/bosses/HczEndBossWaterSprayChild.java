package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindCapturedReference;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.boss.AbstractBossChild;

import java.util.List;

/** ROM {@code loc_6B3DE}: independently executed water-column spray child. */
final class HczEndBossWaterSprayChild extends AbstractBossChild implements RewindRecreatable {
    @RewindCapturedReference(reason = "Native parent3 owns this spray's height, throw and release state.")
    private HczEndBossWaterColumn column;
    private boolean initialized;
    private boolean released;
    private int height;

    HczEndBossWaterSprayChild(HczEndBossInstance boss, HczEndBossWaterColumn column) {
        this(boss, column.getX(), column.getY());
        this.column = column;
    }

    private HczEndBossWaterSprayChild(HczEndBossInstance boss, int x, int y) {
        // HCZEndBossColumn_Init (sonic3k.asm:141289-141293) applies
        // HCZEndBossColumn_ObjData's priority $80 (sonic3k.asm:142233-142234).
        super(boss, "HCZEndBossWaterSpray", RenderPriority.fromS3kWord(0x80), 0);
        currentX = x;
        currentY = y;
        updateDynamicSpawn();
    }

    @Override
    public boolean isHighPriority() {
        // HCZEndBossPlatform_StartRise (sonic3k.asm:141198-141207) creates this child
        // through CreateChild1_Normal (sonic3k.asm:177015-177038), which copies art_tile:
        // make_art_tile(ArtTile_HCZEndBoss,0,1), bit 15 set (sonic3k.asm:142230).
        return true;
    }

    @Override
    public HczEndBossWaterSprayChild recreateForRewind(RewindRecreateContext ctx) {
        HczEndBossInstance restoredBoss = HczEndBossRewindLinks.nearestBoss(ctx);
        return restoredBoss == null ? null : new HczEndBossWaterSprayChild(restoredBoss, ctx.spawn().x(), ctx.spawn().y());
    }

    @Override
    protected boolean tracksViaChildComponents() {
        return false;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (!beginUpdate(vIntRunCount)) {
            return;
        }
        if (column == null || column.isDestroyed()) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        // HCZEndBossColumn_Init only sets attributes on the first dispatch
        // (sonic3k.asm:141289-141293).
        if (!initialized) {
            initialized = true;
            return;
        }
        if (!released) {
            released = column.updateSprayPlayers(player, currentX, currentY);
        } else {
            currentX = column.getX();
        }
        int parentHeight = column.getSprayHeight();
        if (height != parentHeight) {
            // HCZEndBossColumn_UpdateAnimByParentHeight refreshes Y only
            // after the player's grab/throw pass (sonic3k.asm:141296-141300,141751-141765).
            height = parentHeight;
            currentY = column.getSprayY();
        }
        updateDynamicSpawn();
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // Folded into HczEndBossWaterColumn's consolidated render pass.
    }
}
