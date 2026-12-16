package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.SpawnRewindRecreatable;

import java.util.List;

/**
 * The ship carries one box, the Knuckles controller creates two. Each box
 * creates its own panels on its first dispatch, then the boss after its wait
 * (loc_8CD5C and loc_8D046, sonic3k.asm:192430-192458,192708-192741).
 */
final class LbzMinibossBoxChild extends AbstractObjectInstance
        implements SpawnRewindRecreatable, ObjectVisualFacing.Container {
    private int parentSlot;
    private boolean initialized;
    private boolean opened;
    private int wait = -1;

    LbzMinibossBoxChild(ObjectSpawn spawn) {
        super(spawn, "LBZMinibossBoxChild");
        setRomWorldPositioned(false);
    }

    LbzMinibossBoxChild(AbstractObjectInstance parent, int x, int y, int subtype) {
        this(new ObjectSpawn(x, y, 0, subtype, 0, false, 0));
        parentSlot = parent.getSlotIndex();
    }

    boolean opened() {
        return opened;
    }

    @Override public boolean isPersistent() { return true; }
    @Override public void appendRenderCommands(List<GLCommand> commands) { }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (opened) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (!initialized) {
            initialized = true;
            for (int i = 0; i < LbzMinibossBoxRig.PANEL_COUNT; i++) {
                int index = i;
                if (spawnChild(() -> new LbzMinibossBoxRig.Panel(this, index)).getSlotIndex() < 0) break;
            }
            return;
        }
        var parent = NativeSstSlotAccess.currentOwner(services().objectManager(), parentSlot);
        if (parent instanceof Lbz1RobotnikEventController ship) {
            if (wait < 0) {
                updateDynamicSpawn(ship.getX(), ship.getY() + Lbz1RobotnikEventController.BOX_ANCHOR_Y_OFFSET);
                if (ship.boxDropped()) wait = Lbz1RobotnikEventController.DROPPED_BOX_WAIT;
                return;
            }
            if (--wait >= 0) return;
            ship.openCarriedBox();
        } else if (parent instanceof LbzMinibossBoxKnuxInstance staging) {
            if (wait < 0) {
                if (staging.boxesArmed()) {
                    wait = LbzMinibossBoxKnuxInstance.ARM_WAIT_FRAMES;
                    if (spawn.subtype() == 0) staging.startMinibossMusic();
                }
                return;
            }
            if (--wait >= 0) return;
        } else {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        opened = true;
        services().playSfx(Sonic3kSfx.BOSS_ACTIVATE.id);
        spawnChild(() -> {
            var boss = new LbzMinibossInstance(new ObjectSpawn(
                    getX(), getY(), Sonic3kObjectIds.LBZ_MINIBOSS, spawn.subtype(), 0, false, 0));
            if (parent instanceof LbzMinibossBoxKnuxInstance staging) boss.setKnucklesFightParent(staging);
            return boss;
        });
    }
}
