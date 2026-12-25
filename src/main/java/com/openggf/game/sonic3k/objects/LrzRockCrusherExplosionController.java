package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RomWorldPositionedObject;

/**
 * Independent {@code Child6_CreateBossExplosion} (sonic3k.asm:176979-176982) subtype-0 SST
 * allocated at {@code loc_90310} (sonic3k.asm:197269-197276) via {@code CreateChild6_Simple}
 * (sonic3k.asm:177210-177229) when {@code Obj_LRZRockCrusher} crosses its drop target.
 *
 * <p>{@code Obj_CreateBossExplosion} (sonic3k.asm:176750-176763) installs {@code Obj_Wait}
 * (sonic3k.asm:178040) with callback {@code Obj_BossExpControl1} (sonic3k.asm:176828-176873),
 * which runs independently of the crusher and deletes itself via {@code Go_Delete_Sprite}
 * (sonic3k.asm:179227) with no parent or range check.
 */
final class LrzRockCrusherExplosionController extends AbstractS3kBossExplosionObjectInstance
        implements RewindRecreatable, RomWorldPositionedObject {

    LrzRockCrusherExplosionController(int x, int y) {
        this(new ObjectSpawn(x & 0xFFFF, y & 0xFFFF, 0, 0, 0, false, 0));
    }

    private LrzRockCrusherExplosionController(ObjectSpawn spawn) {
        super(spawn, "LRZRockCrusherExplosionControl");
        // CreateChild6_Simple does not copy render_flags bit 2, and
        // Obj_CreateBossExplosion does not call SetUp_ObjAttributes.
        setRomWorldPositioned(false);
    }

    @Override
    public boolean isPersistent() {
        // Obj_Wait / Obj_BossExpControl1 never call Sprite_OnScreen_Test or MarkObjGone.
        return true;
    }

    @Override
    public LrzRockCrusherExplosionController recreateForRewind(RewindRecreateContext context) {
        return new LrzRockCrusherExplosionController(context.spawn());
    }
}
