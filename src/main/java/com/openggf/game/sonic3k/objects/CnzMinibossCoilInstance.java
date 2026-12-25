package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.TouchResponseAttackable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseResult;

import java.util.List;

/**
 * CNZ miniboss coil child.
 *
 * <p>The ROM creates this alongside the top piece during Obj_CNZMiniboss init.
 * Collision and raw-animation behavior stay coordinated by the parent/top
 * objects while this child makes the production object graph explicit.
 */
public final class CnzMinibossCoilInstance extends AbstractObjectInstance
        implements TouchResponseProvider, TouchResponseAttackable, SpawnRewindRecreatable {
    private static final int CLOSED_COLLISION_FLAGS = 0x1A;
    private static final int CLOSED_COLLISION_PROPERTY = 0x70;
    private static final int OPEN_COLLISION_FLAGS = 0xA9;

    private CnzMinibossInstance boss;
    private int parentOffsetX;
    private int parentOffsetY;
    private boolean open;
    private boolean publishesTouch;
    private boolean hitPending;
    private int hitRestoreTimer = -1;

    public CnzMinibossCoilInstance(ObjectSpawn spawn) {
        super(spawn, "CNZMinibossCoil");
    }

    public void attachBossForTest(CnzMinibossInstance boss) {
        this.boss = boss;
        if (boss != null) {
            parentOffsetX = getX() - boss.getCentreX();
            parentOffsetY = getY() - boss.getCentreY();
        }
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (boss != null && boss.isDefeatedForChild()) {
            // Obj_CNZMinibossCoilOpen (sonic3k.asm:145338-145346)
            // branches straight to Delete_Current_Sprite.
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        boolean parentOpen = boss != null && boss.isOpenForTopHit();
        // The coil publishes only from its active closed/open routine. The
        // transition to $A9 and the closed setup both return without publishing
        // (sonic3k.asm:145294-145300,145328-145345).
        publishesTouch = false;
        if (open && !parentOpen) {
            open = false;
            hitPending = false;
            hitRestoreTimer = -1;
            return;
        }
        if (!open && parentOpen) {
            open = true;
            return;
        }
        refreshChildPosition();
        if (!open && hitPending) {
            if (hitRestoreTimer < 0) {
                hitRestoreTimer = 0x10;
                if (boss != null) {
                    boss.transferClosedCoilHit();
                }
            }
            if (--hitRestoreTimer >= 0) {
                return;
            }
            hitPending = false;
        }
        publishesTouch = true;
    }

    private void refreshChildPosition() {
        if (boss == null) {
            return;
        }
        updateDynamicSpawn(boss.getCentreX() + parentOffsetX, boss.getCentreY() + parentOffsetY);
    }

    @Override
    public int getCollisionFlags() {
        if (isDestroyed() || (!open && hitPending)) {
            return 0;
        }
        return open ? OPEN_COLLISION_FLAGS : CLOSED_COLLISION_FLAGS;
    }

    @Override
    public int getCollisionProperty() {
        return open ? 0 : CLOSED_COLLISION_PROPERTY;
    }

    @Override
    public boolean publishesTouchResponseListEntryThisFrame() {
        return publishesTouch;
    }

    @Override
    public boolean usesCurrentTouchResponseState() {
        // Both coil routines refresh the child position before tail-calling
        // Add_SpriteToCollisionResponseList. The next player-slot Touch_Loop
        // dereferences that live SST position, not the snapshot from before the
        // preceding object pass (sonic3k.asm:145303-145345).
        return true;
    }

    @Override
    public void onPlayerAttack(PlayableEntity player, TouchResponseResult result) {
        if (open || isDestroyed()) {
            return;
        }
        // Touch_Enemy (sonic3k.asm:20949-20958) clears the touched coil
        // slot. Obj_CNZMinibossCoilClose relays the hit in its own dispatch.
        hitPending = true;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // Raw CNZ miniboss child rendering is handled in the animation slice.
    }
}
