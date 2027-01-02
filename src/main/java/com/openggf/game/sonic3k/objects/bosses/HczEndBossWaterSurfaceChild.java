package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.level.objects.NativeObjectQueries;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.boss.AbstractBossChild;

import java.util.List;

/** ROM {@code ChildObjDat_6BDCA -> loc_6B456/loc_6B47A}. */
final class HczEndBossWaterSurfaceChild extends AbstractBossChild implements RewindRecreatable {
    private int xOffset;
    private int chuteSlot;
    private boolean initialized;
    private boolean deletionScheduled;
    private int animationTick;

    HczEndBossWaterSurfaceChild(HczEndBossInstance boss, int xOffset) {
        this(boss, xOffset, -1);
    }

    HczEndBossWaterSurfaceChild(HczEndBossInstance boss, int xOffset, int chuteSlot) {
        // HCZEndBossWaterLine_ObjData priority 0 (sonic3k.asm:142236-142237), applied by
        // HCZEndBossWaterLine_Init's SetUp_ObjAttributes3 (sonic3k.asm:141320-141322).
        super(boss, "HCZEndBossWaterSurface", RenderPriority.fromS3kWord(0), 0);
        this.xOffset = xOffset;
        this.chuteSlot = chuteSlot;
    }

    @Override
    public boolean isHighPriority() {
        // HCZEndBoss_WaterLineChildren are created by the platform (sonic3k.asm:141186-141187)
        // or the subtype-0 debris chute (sonic3k.asm:141365) through CreateChild1_Normal, which
        // copies the creator's art_tile (sonic3k.asm:177024): both carry
        // make_art_tile(ArtTile_HCZEndBoss,0,1), bit 15 set (sonic3k.asm:142230, 142245).
        return true;
    }

    @Override
    public HczEndBossWaterSurfaceChild recreateForRewind(RewindRecreateContext ctx) {
        HczEndBossInstance restoredBoss = HczEndBossRewindLinks.nearestBoss(ctx);
        return restoredBoss == null ? null : new HczEndBossWaterSurfaceChild(restoredBoss, xOffset, chuteSlot);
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
        if (chuteSlot >= 0) {
            updateChuteChild();
            return;
        }
        HczEndBossWaterColumn column = activeColumn();
        if (column == null || column.isDestroyed()) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        currentX = column.getX() + xOffset;
        currentY = column.getWaterSurfaceYForChildren() - 4;
        updateDynamicSpawn();
    }

    private void updateChuteChild() {
        if (deletionScheduled) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        // Parent3 identifies the specific bottom segment, not the main
        // moving platform. Child_Draw_Sprite2 sees the parent's release
        // bit in this pass and installs deletion for the following one
        // (sonic3k.asm:141320-141342,178178-178186,179237-179240).
        var chute = NativeObjectQueries.atSlot(services().objectManager(), chuteSlot,
                HczEndBossBladeWaterChute.class);
        if (chute == null || chute.waterLineReleased()) {
            deletionScheduled = true;
            return;
        }
        currentX = chute.getX() + xOffset;
        if (!initialized) {
            currentY = chute.waterLineY();
            initialized = true;
        } else {
            animationTick++;
        }
        updateDynamicSpawn();
    }

    private HczEndBossWaterColumn activeColumn() {
        return com.openggf.level.objects.NativeObjectQueries.firstLive(
                services().objectManager(), HczEndBossWaterColumn.class);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (chuteSlot < 0 || animationTick == 0 || deletionScheduled || isDestroyed()) return;
        var renderer = getRenderer(Sonic3kObjectArtKeys.HCZ_END_BOSS);
        if (renderer != null && renderer.isReady()) {
            // HCZEndBossWaterLine_Anim runs Animate_Raw after init. The
            // first underflow selects the second frame, then $FC restarts
            // the sequence (sonic3k.asm:142333-142334,177432-177443,177456-177472).
            int frame = ((animationTick - 1) & 2) == 0 ? 0x23 : 0x1A;
            renderer.drawFrameIndex(frame, currentX, currentY, false, false, HczEndBossWaterColumn.WATER_PALETTE);
        }
    }
}
