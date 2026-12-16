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

/** Drill child which raises parent flag $38 bit 2 after the ROM opening wait. */
final class MgzEndBossKnuxDrillChild extends AbstractObjectInstance implements RewindRecreatable {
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
    private int x;
    private int y;

    MgzEndBossKnuxDrillChild(MgzEndBossKnuxInstance parent) {
        super(new ObjectSpawn(parent.getX(), parent.getY() + 0x2D,
                0, 0, 0, false, 0), "MGZEndBossKnuxDrillChild");
        this.parent = parent;
        this.x = parent.getX();
        this.y = parent.getY() + 0x2D;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        x = parent.getX();
        y = parent.getY() + 0x2D;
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
        } else if (nativeRoutine == 1 && --timer < 0) {
            nativeRoutine = 2;
            timer = INTER_MOTION_TIMER;
        } else if (nativeRoutine == 2 && --timer < 0) {
            var second = parent.generateFa8aMotionSeed();
            parent.beginSecondDrop(second);
            beginTrail(second);
            spawnCollapseChoreography();
            nativeRoutine = 3;
            timer = SECOND_MOTION_TIMER;
        } else if (nativeRoutine == 3 && --timer < 0) {
            nativeRoutine = 4;
            parent.signalDrillChildReady();
        } else if (nativeRoutine == 1 || nativeRoutine == 3) {
            // loc_6CCE6 / loc_6CD32 (sonic3k.asm:143588-143619) reloads
            // four after each emission. The emitter stays at its origin.
            if (--trailTimer < 0) {
                trailTimer = 4;
                spawnChild(() -> new MgzEndBossKnuxDrillTrail(
                        this, originX, originY, stepX, stepY));
            }
        }
        lastParentRoutine = parentRoutine;
        if (parent.isDestroyed()) {
            ObjectLifetimeOps.expireDynamic(this);
        }
    }

    private void beginTrail(MgzEndBossKnuxInstance.MotionSeed seed) {
        originX = seed.baseX();
        originY = seed.baseY();
        trailTimer = 4;
        // sub_6D334 copies the full velocity before the boss halves
        // its own drop speed (sonic3k.asm:144204-144224,144405-144412).
        stepY = seed.angle() < 8 ? 4 : -4;
        boolean flipped = seed.tableOffset() >= 4 && seed.tableOffset() < 12;
        stepX = switch (seed.angle()) {
            case 2 -> flipped ? 4 : -4;
            case 10 -> flipped ? -4 : 4;
            default -> 0;
        };
    }

    boolean trailStopped(boolean upward) {
        return nativeRoutine != (upward ? 3 : 1);
    }

    boolean retireTrail(boolean upward, int trailY) {
        return parent.isDestroyed() || parent.isDefeated() || parent.passedDrillTrail(upward, trailY);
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
        // loc_6CA12 initializes the nested tip itself with word_6D788
        // (sonic3k.asm:143357-143363). Its choreography and art share a slot.
        if (!parent.isDestroyed()) parent.appendCompositeChild(MgzEndBossRenderChild.ROLE_DRILL_HEAD);
    }

    @Override public boolean isHighPriority() { return false; }
    @Override public int getPriorityBucket() { return parent.compositePriority(MgzEndBossRenderChild.ROLE_DRILL_HEAD); }
    @Override public int getX() { return x; }
    @Override public int getY() { return y; }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        MgzEndBossKnuxInstance restoredParent = RewindRecreateObjectLinks.nearestLiveObject(
                ctx, MgzEndBossKnuxInstance.class);
        return restoredParent == null ? null : new MgzEndBossKnuxDrillChild(restoredParent);
    }
}
