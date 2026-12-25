package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/** ROM {@code loc_6B75C}: lower HCZ end-boss housing child. */
final class HczEndBossLowerHousing extends HczEndBossBreakawayPart implements RewindRecreatable {
    private static final int Y_OFFSET = 0x1C;
    private static final int MAPPING_FRAME = 1;

    HczEndBossLowerHousing(HczEndBossInstance boss) {
        // HCZEndBossFlickerChild_ObjData priority $200 (sonic3k.asm:142220-142221), applied by
        // HCZEndBossFlickerChild_Init (sonic3k.asm:141583-141585).
        super(boss, "HCZEndBossLowerHousing", RenderPriority.fromS3kWord(0x200));
    }

    @Override
    public boolean isHighPriority() {
        // CreateChild1_Normal copies the boss's art_tile (sonic3k.asm:177024), whose
        // make_art_tile(ArtTile_HCZEndBoss,1,1) sets bit 15 (sonic3k.asm:142217).
        return true;
    }

    @Override
    public HczEndBossLowerHousing recreateForRewind(RewindRecreateContext ctx) {
        HczEndBossInstance restoredBoss = HczEndBossRewindLinks.nearestBoss(ctx);
        return restoredBoss == null ? null : new HczEndBossLowerHousing(restoredBoss);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (!beginUpdate(vIntRunCount) || updateIfDetached()) {
            return;
        }
        currentX = parent.getX();
        currentY = parent.getY() + Y_OFFSET;
        flipX = ((HczEndBossInstance) parent).isFacingRight();
        updateDynamicSpawn();
        // HCZEndBossFlickerChild_Main (sonic3k.asm:141590-141593) mirrors
        // the parent. Set_IndexedVelocity (sonic3k.asm:179254-179276)
        // uses subtype 6, the fourth velocity pair.
        if (((HczEndBossInstance) parent).partsReleased()) {
            detach(flipX ? -0x200 : 0x200);
        }
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.HCZ_END_BOSS);
        if (renderer != null && renderer.isReady() && visibleThisPass()) {
            renderer.drawFrameIndex(MAPPING_FRAME, currentX, currentY, flipX, false);
        }
    }
}
