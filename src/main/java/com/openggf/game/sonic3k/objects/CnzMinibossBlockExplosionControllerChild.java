package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;

import java.util.List;

/**
 * The base uses CreateBossExp00. Impacts and the final top release use
 * CreateBossExp06 (sonic3k.asm:176798-176801). Each controller runs on
 * its own turn after allocation, including the creation pass.
 */
final class CnzMinibossBlockExplosionControllerChild extends AbstractObjectInstance
        implements RewindRecreatable {
    private int timer;
    private int interval;
    private boolean pendingDelete;

    CnzMinibossBlockExplosionControllerChild(int centreX, int centreY) {
        this(new ObjectSpawn(centreX, centreY, 0, 6, 0, false, 0));
    }

    static CnzMinibossBlockExplosionControllerChild forBase(int x, int y) {
        return new CnzMinibossBlockExplosionControllerChild(new ObjectSpawn(x, y, 0, 0, 0, false, 0));
    }

    private CnzMinibossBlockExplosionControllerChild(ObjectSpawn spawn) {
        super(spawn, "CNZMinibossBlockExplosionController");
        timer = spawn.subtype() == 0 ? 0x20 : 4;
        setRomWorldPositioned(false);
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new CnzMinibossBlockExplosionControllerChild(ctx.spawn());
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (pendingDelete) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        // Obj_CreateBossExplosion (sonic3k.asm:176750-176767) enters
        // Obj_Wait with a clear counter. Subsequent calls wait two turns.
        if (--interval >= 0) return;
        if (--timer == 0) {
            // loc_83EC2 (sonic3k.asm:176872-176873) installs the delete routine.
            pendingDelete = true;
            return;
        }
        interval = 2;
        // Obj_BossExpControl1 (sonic3k.asm:176828-176866) attempts
        // allocation before drawing a value, even on the first dispatch.
        var child = spawnChild(() -> S3kBossExplosionChild.createWithNativeInitSfx(getX(), getY()));
        if (child.getSlotIndex() < 0) return;
        int range = spawn.subtype() == 0 ? 0x20 : 0x10;
        int random = services().rng().nextRaw();
        child.writeNativePositionWords(getX() + S3kExplosionOffsets.xOffset(random, range),
                getY() + S3kExplosionOffsets.yOffset(random, range));
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public int getPriorityBucket() {
        return 5;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // Controller SST has no mapping of its own.
    }
}
