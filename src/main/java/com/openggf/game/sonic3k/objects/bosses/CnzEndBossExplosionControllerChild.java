package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.objects.S3kBossExplosionChild;
import com.openggf.game.sonic3k.objects.S3kExplosionOffsets;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;

import java.util.List;

/** Real {@code Child6_CreateBossExplosion} subtype-4 controller slot. */
public final class CnzEndBossExplosionControllerChild extends AbstractObjectInstance
        implements RewindRecreatable {
    private static final int RANGE = 0x20;
    private final CnzEndBossRobotnikShipChild ship;
    private int centreX;
    private int centreY;
    private boolean pendingDelete;
    private int interval;

    // Both the live ship and a ship recreated without its original construction
    // graph own this one subtype. A parent-only constructor also lets rewind
    // rebuild the controller after it has resolved the surviving ship.
    CnzEndBossExplosionControllerChild(CnzEndBossRobotnikShipChild ship) {
        super(new ObjectSpawn(ship.getCentreX(), ship.getCentreY(), 0, 4, 0, false, 0),
                "CNZEndBossExplosionController");
        this.ship = ship;
        refreshFromShip();
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        CnzEndBossRobotnikShipChild restoredShip = CnzEndBossRewindLinks.ship(ctx);
        return restoredShip == null ? null
                : new CnzEndBossExplosionControllerChild(restoredShip);
    }

    @Override public int getX() { return centreX; }
    @Override public int getY() { return centreY; }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (pendingDelete || ship.isDestroyed()) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        // Obj_WaitForParent (sonic3k.asm:176817-176825) tests the ship's
        // finish bit before the next timer step, even when a draw is due.
        if (ship.isPendingDelete()) {
            pendingDelete = true;
            return;
        }
        refreshFromShip();
        updateDynamicSpawn(centreX, centreY);
        if (--interval >= 0) return;
        // CreateBossExp04 (sonic3k.asm:176800) runs until the parent stops.
        // Obj_BossExpControl1 (sonic3k.asm:176828-176864) resets the interval
        // on every attempt. Only an allocated child spends a random number.
        interval = 2;
        var child = spawnChild(() -> S3kBossExplosionChild.createWithNativeInitSfx(centreX, centreY));
        if (child == null || child.getSlotIndex() < 0) return;
        int random = services().rng().nextRaw();
        child.writeNativePositionWords(centreX + S3kExplosionOffsets.xOffset(random, RANGE),
                centreY + S3kExplosionOffsets.yOffset(random, RANGE));
    }

    private void refreshFromShip() {
        centreX = ship.getCentreX();
        centreY = ship.getCentreY();
    }

    @Override public boolean isPersistent() { return true; }

    @Override public int getPriorityBucket() { return 5; }

    @Override public void appendRenderCommands(List<GLCommand> commands) { }
}
