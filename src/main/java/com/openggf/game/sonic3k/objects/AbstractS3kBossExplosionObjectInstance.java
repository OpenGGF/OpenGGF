package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.*;
import java.util.List;

/** Exact real-SST subtype-zero CreateBossExplosion controller shared by boss defeat owners. */
abstract class AbstractS3kBossExplosionObjectInstance extends AbstractObjectInstance {
    protected int familySlot;
    protected int x;
    protected int y;
    protected int remaining = 0x20;
    protected int waitCounter;

    AbstractS3kBossExplosionObjectInstance(ObjectSpawn spawn, String name) {
        super(spawn, name);
        x = spawn.x();
        y = spawn.y();
    }

    /** Stationary sources enter Obj_Wait immediately. A moving source may
     * spend its first turn installing the callback and its initial position. */
    protected boolean prepareExplosionStep() { return true; }

    @Override
    public final void update(int vIntRunCount, PlayableEntity player) {
        // Obj_BossExpControl1 (sonic3k.asm:176828-176844) counts down
        // before requesting a child. At zero, loc_83EC2 (sonic3k.asm:176872-176873)
        // calls Go_Delete_Sprite (sonic3k.asm:179227-179230), which keeps the
        // controller's slot for the rest of that walk.
        if (remaining == 0) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (!prepareExplosionStep()) return;
        waitCounter = (short) (waitCounter - 1);
        if (waitCounter >= 0) return;

        remaining = (remaining - 1) & 0xFF;
        if (remaining == 0) return;
        waitCounter = 2;
        ObjectManager manager = services().objectManager();
        if (manager == null) return;
        int slot = ObjectLifetimeOps.reserveFindNextFreeChildSlot(manager, getSlotIndex());
        if (slot < 0) return;

        int random = services().rng().nextRaw();
        int explosionX = x + S3kExplosionOffsets.xOffset(random, 0x20);
        int explosionY = y + S3kExplosionOffsets.yOffset(random, 0x20);
        S3kBossExplosionChild child;
        try {
            child = ObjectConstructionContext.with(services(), slot,
                    () -> new S3kBossExplosionChild(explosionX, explosionY));
        } catch (RuntimeException | Error failure) {
            manager.releaseDynamicSlot(slot);
            throw failure;
        }
        ObjectLifetimeOps.addDynamicAtReservedSlot(manager, child, slot);
        services().playSfx(Sonic3kSfx.EXPLODE.id);
    }

    @Override public int getX() { return x; }
    @Override public int getY() { return y; }

    public void offsetNativePositionWordsPreserveSubpixel(int dx, int dy) {
        x = (x + dx) & 0xFFFF;
        y = (y + dy) & 0xFFFF;
    }

    @Override public final void appendRenderCommands(List<GLCommand> commands) { }
}
