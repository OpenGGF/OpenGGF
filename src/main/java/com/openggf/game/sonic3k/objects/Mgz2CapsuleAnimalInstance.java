package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameStateManager;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindCapturedReference;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.AnimalType;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualAnimationSource;
import com.openggf.level.objects.SpawnDefaultArgsRewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * Floating egg-capsule animal ({@code ChildObjDat_86B9A} with inverted parent).
 *
 * <p>ROM: {@code loc_86820} (sonic3k.asm:181904-181910) runs {@code sub_86A7A}
 * (sonic3k.asm:182173-182221), sees parent {@code render_flags} bit 1 set,
 * shifts {@code child_dy} from {@code -4} to {@code +4}, clears {@code y_vel},
 * derives deterministic art/delay/horizontal launch velocity from {@code subtype}
 * without drawing {@code Random_Number}, then enters {@code loc_8689C}
 * (wait with {@code Refresh_ChildPosition}), {@code loc_868B6} (orbit
 * {@code Player_1} via {@code sub_869F6} while {@code _unkFAA8} is active),
 * and {@code loc_868F2} (fly left once results finish). Each post-init routine
 * ends in {@code Sprite_CheckDelete} (sonic3k.asm:179030-179048), which installs
 * {@code Delete_Current_Sprite} (sonic3k.asm:36148-36165) without drawing on a
 * coarse-X miss and frees the slot on the following dispatch.
 */
public final class Mgz2CapsuleAnimalInstance extends AbstractObjectInstance
        implements ObjectVisualAnimationSource, SpawnDefaultArgsRewindRecreatable {
    private static final int PHASE_WAIT = 0;
    private static final int PHASE_ORBIT = 1;
    private static final int PHASE_FLY_OFF = 2;
    private static final int PHASE_PENDING_DELETE = 3;

    private static final int CHILD_Y = -4 + 8;
    private static final int FRAMES_PER_MAPPING = 3;
    private static final int ART_VARIANT_COUNT = 2;

    // loc_86820 word_86B50 priority $280 (sonic3k.asm:182259-182261); loc_8689C
    // promotes to $80 when the wait timer expires (sonic3k.asm:181953-181961).
    private static final int WAIT_PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x280);
    private static final int ACTIVE_PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x80);

    @RewindCapturedReference(reason = "ROM Refresh_ChildPosition reads parent3(a0) x_pos/y_pos during loc_8689C")
    private AbstractS3kFloatingEndEggCapsuleInstance parent;

    private int childDx;
    private int artVariant;
    private int currentX;
    private int currentY;
    private int xSubpixel;
    private int ySubpixel;
    private int xVelocity;
    private int yVelocity;
    private int waitTimer;
    private int mappingFrame;
    private int phase;
    private boolean initialized;
    private boolean hFlip;

    public Mgz2CapsuleAnimalInstance(ObjectSpawn spawn, AbstractS3kFloatingEndEggCapsuleInstance parent) {
        super(spawn, "MGZ2CapsuleAnimal");
        this.parent = parent;
        this.currentX = spawn.x() & 0xFFFF;
        this.currentY = spawn.y() & 0xFFFF;
        // CreateChild1_Normal copies the signed offset (sonic3k.asm:177027-177032).
        this.childDx = parent == null ? 0 : (byte) (currentX - parent.getX());
    }

    private Mgz2CapsuleAnimalInstance() {
        this(new ObjectSpawn(0, 0, Sonic3kObjectIds.EGG_CAPSULE, 0, 0, false, 0), null);
    }

    @Override
    public java.util.Optional<ObjectVisualAnimationSource.Cycle> visualAnimationCycle(int mappingFrame) {
        // loc_86888 (sonic3k.asm:181942-181950) toggles frames 0 and 1 from V_int_run_count bit 3.
        int base = mappingFrame / 3 * 3;
        return java.util.Optional.of(new ObjectVisualAnimationSource.Cycle(
                7, java.util.List.of(base, base + 1)));
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (phase == PHASE_PENDING_DELETE) {
            // Delete_Current_Sprite (sonic3k.asm:36148-36165) frees the slot on the next dispatch.
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (!initialized) {
            initializeNative();
            return;
        }
        if (phase == PHASE_WAIT) {
            // loc_8689C (sonic3k.asm:181953-181961): Refresh_ChildPosition,
            // pre-decrement $2E, switch to loc_868B6 + priority $80 on underflow.
            refreshChildPosition();
            waitTimer = (short) (waitTimer - 1);
            if (waitTimer < 0) {
                phase = PHASE_ORBIT;
            }
            spriteCheckDelete();
            return;
        }
        if (phase == PHASE_ORBIT) {
            // loc_868B6 (sonic3k.asm:181964-181981): chase Player_1 via sub_869F6,
            // MoveSprite2, sub_86B1E flip, then check _unkFAA8 for loc_868F2.
            if (player != null) {
                accelerateTowardPlayer(player);
            }
            moveSprite2();
            hFlip = xVelocity < 0;
            if (resultsComplete()) {
                phase = PHASE_FLY_OFF;
                hFlip = true;
                parent = null;
            }
            finishMovementUpdate(vIntRunCount);
            return;
        }
        // loc_868F2 (sonic3k.asm:181984-181986): subq.w #2,x_pos(a0); bra loc_86888.
        currentX = (currentX - 2) & 0xFFFF;
        finishMovementUpdate(vIntRunCount);
    }

    /**
     * On the creation pass loc_86820 (sonic3k.asm:181904-181910)
     * calls sub_86A7A (sonic3k.asm:182173-182221).
     */
    private void initializeNative() {
        initialized = true;
        int subtype = spawn.subtype() & 0xFF;
        // Inversion adds eight to child_dy, first used by the next refresh.
        yVelocity = 0;
        artVariant = (subtype & 2) >>> 1;
        waitTimer = subtype << 2;
        int parentX;
        if (parent != null && !parent.isDestroyed()) {
            parentX = parent.getX();
        } else {
            parent = null;
            parentX = (currentX - childDx) & 0xFFFF;
        }
        // cmp.w x_pos(a1),d0; bhs.s -> +$200 when animal X >= parent X, else -$200.
        xVelocity = Integer.compareUnsigned(currentX & 0xFFFF, parentX & 0xFFFF) >= 0 ? 0x200 : -0x200;
        // sub_86B1E (sonic3k.asm:182235-182243): bit 0 set iff x_vel < 0.
        hFlip = xVelocity < 0;
        mappingFrame = 2;
    }

    private void refreshChildPosition() {
        if (parent != null && !parent.isDestroyed()) {
            currentX = (parent.getX() + childDx) & 0xFFFF;
            currentY = (parent.getY() + CHILD_Y) & 0xFFFF;
        } else {
            parent = null;
        }
    }

    private void finishMovementUpdate(int vIntRunCount) {
        // loc_86888 (sonic3k.asm:181942-181950): V_int_run_count bit 3 + Sprite_CheckDelete.
        mappingFrame = (vIntRunCount & 8) == 0 ? 1 : 0;
        spriteCheckDelete();
    }

    private void spriteCheckDelete() {
        // Sprite_CheckDelete (sonic3k.asm:179030-179048): on a coarse-X miss,
        // loc_85094 installs Delete_Current_Sprite and returns without Draw_Sprite,
        // leaving this slot occupied (non-drawing) until its next dispatch.
        if (services().camera() != null && !isInRangeAt(currentX)) {
            phase = PHASE_PENDING_DELETE;
            parent = null;
        }
    }

    @Override
    public int getPriorityBucket() {
        return phase == PHASE_WAIT ? WAIT_PRIORITY_BUCKET : ACTIVE_PRIORITY_BUCKET;
    }

    @Override
    public int getOnScreenHalfWidth() {
        return 8;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return 8;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed() || !initialized || phase == PHASE_PENDING_DELETE) {
            return;
        }
        ObjectRenderManager renderManager = getRenderManager();
        if (renderManager == null) {
            return;
        }
        PatternSpriteRenderer renderer = renderManager.getAnimalRenderer();
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        renderer.drawFrameIndex(getFrameIndex(renderManager), currentX, currentY, hFlip, false);
    }

    @Override
    public int getX() {
        return currentX;
    }

    @Override
    public int getY() {
        return currentY;
    }

    @Override
    public boolean isHighPriority() {
        // word_86B16 (sonic3k.asm:182226-182230): make_art_tile(..., 0, 1).
        return true;
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    private boolean resultsComplete() {
        if (parent != null && !parent.isDestroyed()) {
            return parent.isResultsWindowCleared();
        }
        parent = null;
        GameStateManager gameState = services().gameState();
        return gameState != null && gameState.isEndOfLevelFlag();
    }

    private void accelerateTowardPlayer(PlayableEntity player) {
        // loc_868B6 (sonic3k.asm:181964-181972) supplies the targets and limits
        // for sub_869F6 (sonic3k.asm:182090-182127). At the negative Y limit
        // the retry has already negated d1, so the upper check rejects the
        // retry too. Keep the old velocity at either limit.
        int subtype = spawn.subtype() & 0xFF;
        int targetX = player.getCentreX() & 0xFFFF;
        // All nine even subtypes are in [0, 16], so sub.b cannot borrow.
        int targetY = (player.getCentreY() - 0x30 - subtype) & 0xFFFF;
        xVelocity = accelerateToward(currentX, targetX, xVelocity, 0x300, 0x10);
        yVelocity = accelerateToward(currentY, targetY, yVelocity, 0x100, 0x10);
    }

    private static int accelerateToward(int current, int target, int velocity, int limit, int acceleration) {
        int delta = Integer.compareUnsigned(target & 0xFFFF, current & 0xFFFF) >= 0 ? acceleration : -acceleration;
        int next = (short) (velocity + delta);
        if (next > limit || next < -limit) {
            return velocity;
        }
        return next;
    }

    private void moveSprite2() {
        SubpixelMotion.State motion = new SubpixelMotion.State(
                currentX, currentY, xSubpixel, ySubpixel, xVelocity, yVelocity);
        SubpixelMotion.moveSprite2(motion);
        currentX = motion.x & 0xFFFF;
        currentY = motion.y & 0xFFFF;
        xSubpixel = motion.xSub;
        ySubpixel = motion.ySub;
    }

    private int mappingSetIndex(ObjectRenderManager renderManager) {
        int typeA = renderManager.getAnimalTypeA();
        int typeB = renderManager.getAnimalTypeB();
        int animalIndex = artVariant == 0 ? typeA : typeB;
        return AnimalType.fromIndex(animalIndex).mappingSet().ordinal();
    }

    private int getFrameIndex(ObjectRenderManager renderManager) {
        int base = ((mappingSetIndex(renderManager) * ART_VARIANT_COUNT) + artVariant) * FRAMES_PER_MAPPING;
        return base + mappingFrame;
    }
}
