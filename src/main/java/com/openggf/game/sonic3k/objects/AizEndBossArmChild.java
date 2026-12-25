package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.objects.boss.AbstractBossChild;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;
import java.util.logging.Logger;

/**
 * AIZ end boss arm/shoulder child (ROM: loc_69622).
 *
 * <p>Two instances spawned: left arm (subtype 0, offset +$14,-4) and right arm
 * (subtype 1, offset -$14,-4). Each arm spawns a propeller child that extends
 * and fires flamethrower projectiles when signaled by the parent boss.
 *
 * <p>State machine (6 routines):
 * <ol start="0">
 *   <li>Init: set attributes, spawn propeller child</li>
 *   <li>Wait for parent reveal (bit 3 of parent $38)</li>
 *   <li>Short delay before arm opens</li>
 *   <li>Animate arm opening (ROM: byte_69DBE)</li>
 *   <li>Wait for fire signal (parent bit 1 of $38)</li>
 *   <li>Wait for retract signal (parent bit 1 cleared)</li>
 * </ol>
 */
public class AizEndBossArmChild extends AbstractBossChild implements RewindRecreatable {
    private static final Logger LOG = Logger.getLogger(AizEndBossArmChild.class.getName());

    private static final int ROUTINE_INIT = 0;
    private static final int ROUTINE_WAIT_REVEAL = 2;
    private static final int ROUTINE_SHORT_DELAY = 4;
    private static final int ROUTINE_ANIMATE_OPEN = 6;
    private static final int ROUTINE_WAIT_FIRE = 8;
    private static final int ROUTINE_WAIT_RETRACT = 10;
    private final AizEndBossInstance boss;
    // Non-final so the generic rewind field capturer reapplies them after the
    // recreate hook passes placeholder 0/0/0.
    private int offsetX;
    private int offsetY;
    private int subtype;
    private int routine;
    private int mappingFrame;
    private int waitTimer;
    private int breakOffWait = -1;
    private boolean breakingOff;
    private boolean flicker;
    private boolean pendingDelete;
    private boolean breakOffFlip;
    private final SubpixelMotion.State motion = new SubpixelMotion.State(0, 0, 0, 0, 0, 0);

    // Propeller child
    private AizEndBossPropellerChild propeller;

    public AizEndBossArmChild(AizEndBossInstance boss, int offsetX, int offsetY, int subtype) {
        super(boss, "AIZEndBossArm", 4, 0);
        this.boss = boss;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.subtype = subtype;
        this.routine = ROUTINE_INIT;
        this.mappingFrame = (subtype == 0) ? 1 : 0x2A;
        this.waitTimer = -1;
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        AizEndBossInstance restoredBoss = AizEndBossRewindLinks.nearestBoss(ctx);
        if (restoredBoss == null) {
            return null;
        }
        AizEndBossArmChild restored = new AizEndBossArmChild(restoredBoss, 0, 0, 0);
        if (ctx.spawn() != null) {
            restored.setPosition(ctx.spawn().x(), ctx.spawn().y());
            restored.updateDynamicSpawn();
        }
        AizEndBossRewindLinks.seedCapturedScalars(restored, ctx);
        restoredBoss.rewindAttachArmChild(restored);
        return restored;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (!shouldUpdate(vIntRunCount)) return;
        if (pendingDelete) {
            setDestroyed(true);
            return;
        }
        if (breakingOff) {
            pendingDelete = AizEndBossDebrisChild.moveOutsideWindow(motion,
                    services().camera().getX(), services().camera().getY());
            setPosition(motion.x, motion.y);
            flicker = !flicker;
            return;
        }
        if (breakOffWait >= 0) {
            if (--breakOffWait < 0) {
                // AIZEndBossChild_BreakOff passes $C to Set_IndexedVelocity
                // (sonic3k.asm:138536-138542,179254-179278). The two arm
                // subtypes select rows 3 and 4, mirrored by render_flags.
                int xVelocity = subtype == 0 ? 0x200 : -0x300;
                motion.x = getX();
                motion.y = getY();
                motion.xVel = breakOffFlip ? -xVelocity : xVelocity;
                motion.yVel = -0x200;
                breakingOff = true;
            }
            return;
        }

        // ROM Refresh_ChildPositionAdjusted negates child_dx when the parent is X-flipped.
        int signedOffsetX = boss.isFacingRight() ? -offsetX : offsetX;
        setPosition(boss.getX() + signedOffsetX, boss.getY() + offsetY);

        if (boss.isDefeatSignal()) {
            // AIZEndBossChild_StartDefeatBreakOff (sonic3k.asm:139052-139066)
            // keeps both slots in Wait_Draw for another 32 dispatches.
            // The propeller sees the defeated arm in its own later slot.
            breakOffWait = 0x1F;
            breakOffFlip = boss.isFacingRight();
            mappingFrame = 1;
            return;
        }

        // If parent is hidden, don't process further
        if (boss.isHidden()) return;

        switch (routine) {
            case ROUTINE_INIT -> {
                // Spawn propeller child (ROM: ChildObjDat_69D26, offset -$1C, 0)
                if (services().objectManager() != null) {
                    propeller = spawnChild(() -> new AizEndBossPropellerChild(boss, this, subtype));
                }
                routine = ROUTINE_WAIT_REVEAL;
            }
            case ROUTINE_WAIT_REVEAL -> {
                // ROM checks parent bit 3, which is latched when the emerge cycle starts.
                if (boss.hasEmergeStarted()) {
                    if (subtype == 0) {
                        routine = ROUTINE_SHORT_DELAY;
                        waitTimer = 4;
                    } else {
                        routine = ROUTINE_WAIT_FIRE;
                    }
                }
            }
            case ROUTINE_SHORT_DELAY -> {
                if (waitTimer > 0) {
                    waitTimer--;
                } else {
                    routine = ROUTINE_ANIMATE_OPEN;
                }
            }
            case ROUTINE_ANIMATE_OPEN -> {
                // ROM: byte_69DBE — animate arm opening
                // Simplified: show open frame then transition
                mappingFrame = 1;
                routine = ROUTINE_WAIT_FIRE;
            }
            case ROUTINE_WAIT_FIRE -> {
                // Wait for parent's fire signal
                if (boss.isPropellerFireRequested()) {
                    routine = ROUTINE_WAIT_RETRACT;
                }
            }
            case ROUTINE_WAIT_RETRACT -> {
                // Wait for parent to clear fire signal
                if (!boss.isPropellerFireRequested()) {
                    routine = ROUTINE_WAIT_REVEAL;
                }
            }
        }
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed() || pendingDelete || flicker
                || (breakOffWait < 0 && !breakingOff && boss.isHidden())) return;

        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) return;

        PatternSpriteRenderer renderer = renderManager.getRenderer(Sonic3kObjectArtKeys.AIZ_END_BOSS);
        if (renderer == null || !renderer.isReady()) return;

        boolean hFlip = breakingOff || breakOffWait >= 0 ? breakOffFlip : boss.isFacingRight();
        renderer.drawFrameIndex(mappingFrame, getX(), getY(), hFlip, false);
    }

    public int getCollisionFlags() {
        return 0; // Arms are not collidable
    }

    @Override
    public boolean isHighPriority() {
        return boss.isHighPriority();
    }

    public AizEndBossPropellerChild getPropeller() {
        return propeller;
    }

    void rewindAttachPropeller(AizEndBossPropellerChild propeller) {
        this.propeller = propeller;
    }

    int rewindSubtype() {
        return subtype;
    }
}
