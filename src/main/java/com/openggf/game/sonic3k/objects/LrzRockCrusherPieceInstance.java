package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseAttackable;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * {@code loc_9039A} (sonic3k.asm:197308-197443, ROM {@code $9039A}), the eight pieces
 * {@code ChildObjDat_90626} hangs off {@code Obj_LRZRockCrusher}.
 *
 * <p>{@code CreateChild1_Normal} (sonic3k.asm:177015-177045) gives child {@code n} the subtype
 * {@code 2n} and the offset pair from the table: {@code (-$1C,$1C)}, {@code ($1C,$1C)},
 * {@code (-$24,$1C)}, {@code ($24,$1C)} for the lower four and the same X offsets with
 * {@code -$24} for the upper four (sonic3k.asm:197550-197567). {@code loc_903CC}
 * (sonic3k.asm:197330-197342) then runs {@code SetUp_ObjAttributes3} from {@code word_90614}
 * ({@code priority $200}, a {@code $C x $14} box, {@code mapping_frame} 1, {@code collision_flags}
 * {@code $8B}), and the pieces whose subtype is {@code $8} or more -- the upper row -- take
 * {@code mapping_frame} 2 and {@code collision_flags} {@code $12} instead.
 *
 * <p>The shake is {@code loc_90436} (sonic3k.asm:197366-197398). {@code $40(a0)} is a per-frame
 * delta added to {@code child_dy}, {@code $2E(a0)} its remaining frames, and {@code byte_904AC}
 * holds the four {@code (frames, delta)} pairs {@code (1,8)}, {@code (3,-4)}, {@code (3,-4)},
 * {@code (7,2)}. On every second lower-row visit with {@code $38(a0)} bit 2 set
 * ({@code bchg #1,$38(a0)}), {@code CreateChild3_NormalRepeated} spawns two {@code loc_904BA}
 * rock chips from {@code ChildObjDat_90658} (sonic3k.asm:197568-197571) before
 * {@code Refresh_ChildPosition}. The pair is chosen by {@code (subtype & 8) >> 1} plus {@code 2}
 * on every other visit ({@code bchg #2,$38(a0)}), so the upper and lower rows read different
 * halves of the table and each row alternates between its two pairs.
 *
 * <p>{@code $39(a0)} counts two shake bursts and {@code loc_90490} (sonic3k.asm:197400-197408)
 * then returns the piece to routine 4 with {@code $2E = (subtype & 8) >> 1 + 4}.
 */
public final class LrzRockCrusherPieceInstance extends AbstractObjectInstance
        implements TouchResponseProvider, TouchResponseAttackable, RewindRecreatable {

    /** {@code word_90614}: {@code dc.w $200} (sonic3k.asm:197542). */
    private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x0200);
    /** {@code dc.b $C,$14}: width and height (:197543). */
    private static final int HALF_WIDTH = 0x0C;
    private static final int HALF_HEIGHT = 0x14;
    /** {@code dc.b 1,$8B}: the lower row's frame and collision (:197543). */
    private static final int LOWER_FRAME = 1;
    private static final int LOWER_COLLISION_FLAGS = 0x8B;
    /** {@code move.b #2,mapping_frame / move.b #$12,collision_flags} (sonic3k.asm:197336-197337). */
    private static final int UPPER_FRAME = 2;
    private static final int UPPER_COLLISION_FLAGS = 0x12;
    /** {@code byte_904AC} (sonic3k.asm:197410-197414): four {@code (frames, delta)} pairs. */
    private static final int[][] SHAKE_TABLE = {{1, 8}, {3, -4}, {3, -4}, {7, 2}};
    /** {@code move.b #2,$39(a0)} (sonic3k.asm:197363). */
    private static final int SHAKE_BURSTS = 2;
    /** {@code ChildObjDat_90658} (sonic3k.asm:197568-197571): two {@code loc_904BA} chips at {@code (0,$C)}. */
    private static final int CHIP_COUNT = 2;
    private static final int CHIP_SPAWN_DY = 0x0C;

    /** Set_IndexedVelocity(d0=0): Obj_VelocityIndex rows selected by even subtype. */
    private static final int[][] DEBRIS_VELOCITIES = {
            {-0x100, -0x100}, {0x100, -0x100}, {-0x200, -0x200}, {0x200, -0x200},
            {-0x300, -0x200}, {0x300, -0x200}, {-0x200, -0x200}, {0, -0x200}
    };
    private boolean detached, pendingDelete, flicker, detachedHighPriority;
    private boolean visible = true;
    private int debrisXFixed, debrisYFixed, debrisXVelocity, debrisYVelocity;

    /** ROM {@code subtype(a0)} = the child index times two. */
    private int subtype;
    /** sub_905A8's $20 timer; Touch_Enemy clears collision until it expires. */
    private int hitFlashTimer;
    private boolean hitCollisionDisabled;
    /** ROM {@code child_dx(a0)} / {@code child_dy(a0)}. */
    private int childDx;
    private int childDy;
    /** ROM {@code mapping_frame(a0)} and {@code collision_flags(a0)} as {@code loc_903CC} set them. */
    private int mappingFrame;
    private int collisionFlags;
    /** ROM {@code $2E(a0)}: the shake pair's remaining frames, and the routine-4 wait. */
    private int timer;
    /** ROM {@code $39(a0)}: shake bursts left. */
    private int bursts;
    /** ROM {@code $40(a0)}: the per-frame {@code child_dy} delta. */
    private int delta;
    /** ROM {@code $38(a0)} bit 1: toggled on each lower-row bit-2 visit; releases chips when clear. */
    private boolean chipBurstCooldown;
    /** ROM {@code $38(a0)} bit 2: which half of each row's table pair is next. */
    private boolean alternate;
    /** ROM {@code routine(a0)}: 2 = wait for the parent, 4 = countdown, 6 = shake, 8 = done. */
    private int routine = 2;
    /** ROM {@code $46(a0)}: the parent this piece reads through {@code Refresh_ChildPosition}. */
    @RewindTransient(reason = "parent3 link restored by ObjectRefId in restoreRewindState")
    private LrzRockCrusherObjectInstance parent;

    private record ParentLink(ObjectRefId parentId) implements PerObjectRewindSnapshot.ObjectSubclassRewindExtra {}

    LrzRockCrusherPieceInstance(int subtype, int childDx, int childDy) {
        super(new ObjectSpawn(0, 0, Sonic3kObjectIds.SPIKER, subtype, 0, false, 0),
                "LRZRockCrusherPiece");
        this.subtype = subtype & 0xFF;
        this.childDx = (byte) childDx;
        this.childDy = (byte) childDy;
        boolean upper = this.subtype >= 8;
        this.mappingFrame = upper ? UPPER_FRAME : LOWER_FRAME;
        this.collisionFlags = upper ? UPPER_COLLISION_FLAGS : LOWER_COLLISION_FLAGS;
        // andi.b #4,d0 / move.b d0,$2E(a0) (sonic3k.asm:197340-197341).
        this.timer = this.subtype & 4;
    }

    void attachTo(LrzRockCrusherObjectInstance owner) {
        this.parent = owner;
    }

    @Override
    public LrzRockCrusherPieceInstance recreateForRewind(RewindRecreateContext ctx) {
        return ObjectConstructionContext.construct(ctx.objectServices(),
                () -> new LrzRockCrusherPieceInstance(ctx.spawn().subtype(), 0, 0));
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (pendingDelete) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (detached) {
            updateDebris();
            return;
        }
        switch (routine) {
            // loc_903F4 (sonic3k.asm:197343-197348): wait for the parent's $38 bit 2.
            case 2 -> {
                if (parent != null && parent.piecesReleased()) {
                    routine = 4;
                    // loc_903F4 falls directly into loc_90408; it does not
                    // wait for another object pass to decrement the delay.
                    advanceReleaseCountdown();
                }
            }
            case 4 -> advanceReleaseCountdown();
            case 6 -> shake();
            default -> {
                // loc_904B4 (:197417): position only.
            }
        }
        refreshPosition();
        if (hitCollisionDisabled) {
            hitFlashTimer = LrzRockCrusherObjectInstance.advanceHitFlash(services(), hitFlashTimer);
            if (hitFlashTimer == 0) hitCollisionDisabled = false;
        }
        // loc_903BA tails Child_DrawTouch_Sprite_FlickerMove after the routine
        // and hit flash; it tests the parent's status bit 7 (sonic3k.asm:178227-178232).
        // loc_90338 sets that bit when the falling crusher's $2E reaches $40
        // (sonic3k.asm:197279-197283), long before Go_Delete_Sprite also sets it.
        // loc_849D8 then clears this child's touch and installs Obj_FlickerMove.
        if (parent != null && (parent.flickering() || parent.isDestroyed())) {
            detachedHighPriority = parent.isHighPriority();
            detached = true;
            parent = null; // Obj_FlickerMove no longer reads parent3; retain only copied art priority.
            collisionFlags = 0;
            debrisXFixed = getCentreX() << 16;
            debrisYFixed = getCentreY() << 16;
            int[] velocity = DEBRIS_VELOCITIES[subtype / 2];
            debrisXVelocity = velocity[0];
            debrisYVelocity = velocity[1];
            // loc_849D8 draws this pass; movement/flicker starts next pass.
        }
    }

    private void updateDebris() {
        // Obj_FlickerMove: MoveSprite adds the old signed velocity, then $38 gravity.
        debrisXFixed += debrisXVelocity << 8;
        debrisYFixed += debrisYVelocity << 8;
        debrisYVelocity = (short) (debrisYVelocity + 0x38);
        updateDynamicSpawn(debrisXFixed >>> 16, debrisYFixed >>> 16);
        var camera = services().camera();
        int coarseBack = (camera.getX() - 0x80) & 0xFF80;
        if ((((getCentreX() & 0xFF80) - coarseBack) & 0xFFFF) > 0x280
                || ((getCentreY() - camera.getY() + 0x80) & 0xFFFF) > 0x200) {
            // Go_Delete_Sprite_3 installs deletion for the next object pass.
            pendingDelete = true;
            visible = false;
            return;
        }
        visible = flicker;
        flicker = !flicker; // BCHG/BEQ: first movement pass skips drawing.
    }

    /** loc_90408, including its fallthrough to loc_90426/loc_90436. */
    private void advanceReleaseCountdown() {
        timer = (byte) (timer - 1);
        if (timer < 0) {
            routine = 6;
            bursts = SHAKE_BURSTS;
            delta = 0;
            shake();
        } else if (parent != null && parent.piecesFinished()) {
            routine = 8;
        }
    }

    /** {@code loc_90436} (sonic3k.asm:197366-197398). */
    private void shake() {
        // move.b $40(a0),d0 / add.b d0,$43(a0): the delta lands on child_dy, a BYTE.
        childDy = (byte) (childDy + delta);
        timer = (byte) (timer - 1);
        if (timer >= 0) {
            return;
        }
        bursts--;
        if (bursts < 0) {
            // loc_90490 (sonic3k.asm:197400-197408).
            routine = 4;
            timer = ((subtype & 8) >> 1) + 4;
            return;
        }
        // loc_90436 (sonic3k.asm:197373-197381): lower row only, on the $38 bit-2 half,
        // and every second such visit via bchg #1,$38(a0). Runs before Refresh_ChildPosition.
        int rowMask = subtype & 8;
        if (rowMask == 0 && alternate) {
            boolean wasSet = chipBurstCooldown;
            chipBurstCooldown = !wasSet;
            if (!wasSet) {
                spawnChips();
            }
        }
        // loc_9046E (sonic3k.asm:197383-197395): lsr.w #1,d3 / bchg #2,$38(a0) / beq -> d1 = 0
        // when the bit WAS clear, 2 when it was set. d3 is then a BYTE offset into byte_904AC,
        // whose entries are (frames, delta) PAIRS, so the pair index is d3 / 2 and never leaves 0..3.
        int rowByteOffset = rowMask >> 1;
        boolean wasSet = alternate;
        alternate = !alternate;
        int byteOffset = rowByteOffset + (wasSet ? 2 : 0);
        int[] pair = SHAKE_TABLE[byteOffset / 2];
        timer = pair[0];
        delta = pair[1];
    }

    /**
     * {@code CreateChild3_NormalRepeated} on {@code ChildObjDat_90658}
     * (sonic3k.asm:177092-177123,197568-197571): allocates two {@code loc_904BA} children
     * after this piece's slot at the piece's pre-refresh position {@code (x_pos, y_pos + $C)}
     * with subtypes {@code 0} and {@code 2}. Stops immediately if an allocation fails.
     */
    private void spawnChips() {
        int chipX = getCentreX();
        int chipY = (getCentreY() + CHIP_SPAWN_DY) & 0xFFFF;
        for (int i = 0; i < CHIP_COUNT; i++) {
            final int chipSubtype = i * 2;
            LrzRockDebrisInstance chip = spawnChild(
                    () -> LrzRockDebrisInstance.forCrusher(chipX, chipY, chipSubtype));
            if (chip == null || chip.getSlotIndex() < 0) {
                break;
            }
        }
    }

    /** {@code Refresh_ChildPosition} (sonic3k.asm:177372-177385). */
    private void refreshPosition() {
        if (parent == null) {
            return;
        }
        updateDynamicSpawn((parent.getCentreX() + childDx) & 0xFFFF,
                (parent.getCentreY() + childDy) & 0xFFFF);
    }

    @Override
    public PerObjectRewindSnapshot captureRewindState(RewindCaptureContext context) {
        ObjectRefId id = context.identityTable().map(table -> table.encodeObject(parent)).orElse(null);
        return super.captureRewindState(context).withObjectSubclassExtra(new ParentLink(id));
    }

    @Override
    public void restoreRewindState(PerObjectRewindSnapshot snapshot, RewindCaptureContext context) {
        super.restoreRewindState(snapshot, context);
        if (snapshot.objectSubclassExtra() instanceof ParentLink link) {
            parent = link.parentId() == null ? null
                    : (LrzRockCrusherObjectInstance) context.requireIdentityTable()
                            .resolveObject(link.parentId(), true);
        }
    }

    /** ROM {@code child_dy(a0)}. */
    public int childDy() {
        return childDy;
    }

    /** ROM {@code $2E(a0)}. */
    public int timer() {
        return timer;
    }

    /** ROM {@code $40(a0)}. */
    public int delta() {
        return delta;
    }

    /** ROM {@code routine(a0)}. */
    public int routine() {
        return routine;
    }

    public int getCentreX() {
        return getSpawn().x() & 0xFFFF;
    }

    public int getCentreY() {
        return getSpawn().y() & 0xFFFF;
    }

    @Override
    public int getCollisionFlags() {
        return hitCollisionDisabled ? 0 : collisionFlags;
    }

    @Override
    public void onPlayerAttack(PlayableEntity player, TouchResponseResult result) {
        // Touch_Enemy saves/clears collision_flags before sub_905A8 sees the hit.
        // The shared touch controller owns the player's rebound. A second hit
        // must not restart this object's native lockout.
        if (subtype >= 8 && !hitCollisionDisabled) hitCollisionDisabled = true;
    }

    @Override
    public int getCollisionProperty() {
        // move.b #-1,collision_property(a0) for the upper row (sonic3k.asm:197313-197315): the ROM's
        // "cannot be hurt" marker, the same value the parent carries.
        return subtype >= 8 ? -1 : 0;
    }

    @Override
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }

    @Override
    public boolean isHighPriority() {
        // The child copies art_tile from the parent (CreateChild1_Normal, sonic3k.asm:177015-177024).
        return detached ? detachedHighPriority : parent != null && parent.isHighPriority();
    }

    @Override
    public int getOnScreenHalfWidth() {
        return HALF_WIDTH;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return HALF_HEIGHT;
    }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        return true;
    }

    @Override
    public boolean isCustomOutOfRange(int cameraX) {
        return false;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!visible || isDestroyed()) return;
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.LRZ_ROCK_CRUSHER);
        if (renderer == null) {
            return;
        }
        renderer.drawFrameIndex(mappingFrame, getX(), getY(), false, false);
    }
}
