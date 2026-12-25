package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreateObjectLinks;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * Drill tip child ({@code loc_6C9E8}, sonic3k.asm:143336-143530) which drives the
 * Knuckles MGZ2 attack choreography, raises parent flag {@code $38} bit 2 at
 * {@code loc_6CC0E}, and detaches into {@code Obj_FlickerMove} via
 * {@code Child_DrawTouch_Sprite_FlickerMove} when {@code ROLE_ANGLED} sets status bit 7.
 */
final class MgzEndBossKnuxDrillChild extends MgzEndBossLoosePart implements RewindRecreatable {
    private static final int FIRST_MOTION_TIMER = 0x37;
    private static final int INTER_MOTION_TIMER = 0x1F;
    private static final int SECOND_MOTION_TIMER = 0x2F;
    private final MgzEndBossKnuxInstance parent;
    private int timer;
    private int lastParentRoutine = 0x04;
    private int nativeRoutine;
    private int trailTimer;
    private int originX;
    private int originY;
    private int stepX;
    private int stepY;
    private boolean flipX;
    private int detachedFrame;

    MgzEndBossKnuxDrillChild(MgzEndBossKnuxInstance parent) {
        super(new ObjectSpawn(parent.getX(), parent.getY() + 0x2D,
                0, 0, 0, false, 0), "MGZEndBossKnuxDrillChild");
        this.parent = parent;
    }

    @Override
    public boolean isPersistent() {
        // loc_6C9E8 is never range-culled in ROM; during loc_6CC32 it parks at y-$80
        // above the arena and later retires via Obj_FlickerMove -> Go_Delete_Sprite_3.
        return true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (updateIfReleased()) return;
        if (parent.isDestroyed()) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        int parentRoutine = parent.getNativeRoutineForTesting();
        // loc_6CACA, loc_6CBB2 and loc_6CBCE install a new Obj_Wait
        // continuation. Its first decrement belongs to the next object pass
        // (sonic3k.asm:143416-143438,143486-143520).
        if (parentRoutine == 0x04 && lastParentRoutine != 0x04) {
            nativeRoutine = 1;
            timer = FIRST_MOTION_TIMER;
            var first = parent.generateFa82MotionSeed();
            parent.beginFirstDrop(first);
            beginTrail(first);
            spawnCollapseChoreography();
        } else if (nativeRoutine == 1) {
            // loc_6CB38 (sonic3k.asm:143448-143451) runs MoveSprite2 before Obj_Wait.
            x += stepX;
            y += stepY;
            if (--timer < 0) {
                nativeRoutine = 2;
                timer = INTER_MOTION_TIMER;
            } else if (--trailTimer < 0) {
                // loc_6CCE6 / loc_6CD32 (sonic3k.asm:143588-143619) reloads
                // four after each emission. The emitter stays at its origin.
                trailTimer = 4;
                spawnChild(() -> new MgzEndBossKnuxDrillTrail(
                        this, originX, originY, stepX, stepY));
            }
        } else if (nativeRoutine == 2) {
            if (--timer < 0) {
                var second = parent.generateFa8aMotionSeed();
                parent.beginSecondDrop(second);
                beginTrail(second);
                spawnCollapseChoreography();
                nativeRoutine = 3;
                timer = SECOND_MOTION_TIMER;
            }
        } else if (nativeRoutine == 3) {
            // loc_6CB38 (sonic3k.asm:143448-143451) runs MoveSprite2 before Obj_Wait;
            // loc_6CC0E (sonic3k.asm:143512-143519) then subtracts $80 from y_pos.
            x += stepX;
            y += stepY;
            if (--timer < 0) {
                nativeRoutine = 4;
                parent.signalDrillChildReady();
                y -= 0x80;
            } else if (--trailTimer < 0) {
                trailTimer = 4;
                spawnChild(() -> new MgzEndBossKnuxDrillTrail(
                        this, originX, originY, stepX, stepY));
            }
        } else if (nativeRoutine == 0) {
            int[] pose = parent.captureDetachedPartPose(MgzEndBossRenderChild.ROLE_DRILL_HEAD);
            x = pose[1];
            y = pose[2];
            flipX = parent.isBossFlippedX();
        }
        updateDynamicSpawn(x, y);
        lastParentRoutine = parentRoutine;

        // loc_6C9E8 (sonic3k.asm:143336-143342) dispatches before
        // Child_DrawTouch_Sprite_FlickerMove (sonic3k.asm:178227-178232)
        // tests the angled part's status bit 7 on the same pass.
        if (parent.isAngledPartDetached()) {
            enterFlickerMove();
        }
    }

    private void beginTrail(MgzEndBossKnuxInstance.MotionSeed seed) {
        originX = seed.baseX();
        originY = seed.baseY();
        x = originX;
        y = originY;
        trailTimer = 4;
        // sub_6D334 copies the full velocity before the boss halves
        // its own drop speed (sonic3k.asm:144204-144224,144405-144412).
        stepY = seed.angle() < 8 ? 4 : -4;
        flipX = seed.tableOffset() >= 4 && seed.tableOffset() < 12;
        stepX = switch (seed.angle()) {
            case 2 -> flipX ? 4 : -4;
            case 10 -> flipX ? -4 : 4;
            default -> 0;
        };
    }

    private void enterFlickerMove() {
        int[] pose = parent.captureDetachedPartPose(MgzEndBossRenderChild.ROLE_DRILL_HEAD);
        detachedFrame = pose[0];
        // Child_DrawTouch_Sprite_FlickerMove (d0=0, subtype=0) -> loc_849D8 -> Set_IndexedVelocity
        // (sonic3k.asm:178212-178217,179254-179272): (-$100,-$100), negating x_vel when flipped.
        startFlight(flipX ? 0x100 : -0x100, -0x100, true);
    }

    boolean trailStopped(boolean upward) {
        return nativeRoutine != (upward ? 3 : 1);
    }

    boolean passedTrail(boolean upward, int trailY) {
        return parent.passedDrillTrail(upward, trailY);
    }

    boolean isAngledPartDetached() {
        return parent.isAngledPartDetached();
    }

    boolean isBossDefeated() {
        return parent.isDefeated();
    }

    /** loc_6CACA/loc_6CBCE both create ChildObjDat_6D83E with the seed handoff. */
    private void spawnCollapseChoreography() {
        int cameraY = services().camera().getY();
        boolean highBand = originY > cameraY + 0x70;
        int emitterY = cameraY + (highBand ? 0xC8 : 0x18);
        spawnChild(() -> new MgzEndBossKnuxCollapseEmitter(originX, emitterY, highBand));
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (pendingDelete || parent.isDestroyed()) {
            return;
        }
        if (isDetached()) {
            if (visibleThisFrame) {
                parent.drawDetachedDrillPart(detachedFrame, x, y, flipX);
            }
            return;
        }
        // loc_6CA12 initializes the nested tip itself with word_6D788
        // (sonic3k.asm:143357-143363). Its choreography and art share a slot.
        parent.appendCompositeChild(MgzEndBossRenderChild.ROLE_DRILL_HEAD);
    }

    @Override public boolean isHighPriority() { return false; }
    @Override public int getPriorityBucket() { return parent.compositePriority(MgzEndBossRenderChild.ROLE_DRILL_HEAD); }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        MgzEndBossKnuxInstance restoredParent = RewindRecreateObjectLinks.nearestLiveObject(
                ctx, MgzEndBossKnuxInstance.class);
        return restoredParent == null ? null : new MgzEndBossKnuxDrillChild(restoredParent);
    }
}
