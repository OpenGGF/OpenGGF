package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/** ROM {@code Child1_MakeRoboHead -> Obj_RobotnikHead}. */
public final class CnzEndBossRobotnikHeadChild extends AbstractObjectInstance
        implements RewindRecreatable {
    private final CnzEndBossRobotnikShipChild ship;
    private boolean pendingDelete;
    private int centreX;
    private int centreY;
    private final S3kBossPilot pilot = new S3kBossPilot();

    CnzEndBossRobotnikHeadChild(CnzEndBossRobotnikShipChild ship) {
        super(new ObjectSpawn(ship.getCentreX(), ship.getCentreY() - 0x1C,
                0, 0, 0, false, 0), "CNZEndBossRobotnikHead");
        this.ship = ship;
    }

    @Override
    public com.openggf.game.mutators.ObjectHeadRole headPresentationRole() {
        return com.openggf.game.mutators.ObjectHeadRole.BOSS;
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        CnzEndBossRobotnikShipChild restoredShip = CnzEndBossRewindLinks.ship(ctx);
        return restoredShip == null ? null : new CnzEndBossRobotnikHeadChild(restoredShip);
    }

    @Override public int getX() { return centreX - 0x10; }
    @Override public int getY() { return centreY - 8; }
    @Override public boolean isPersistent() { return true; }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (pendingDelete || ship.isDestroyed()) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        centreX = ship.getCentreX();
        centreY = ship.getCentreY() - 0x1C;
        // Child_Draw_Sprite2 (sonic3k.asm:178178-178186) defers deletion by one pass.
        pendingDelete = ship.isPendingDelete();
        // CNZ uses the same ship and head as IceCap when the fight is
        // admitted (sonic3k.asm:145920-145924,136475-136481).
        pilot.update(services(), ship.parentHurt(), ship.parentDefeated());
        updateDynamicSpawn(centreX, centreY);
    }

    int frameForTest() { return pilot.frame(); }

    @Override public int getPriorityBucket() { return 5; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (pendingDelete || isDestroyed()) return;
        PatternSpriteRenderer renderer = getRenderer(pilot.artKey());
        if (renderer != null) {
            renderer.drawFrameIndex(pilot.frame(), centreX, centreY, ship.isFacingRight(), false);
        }
    }
}
