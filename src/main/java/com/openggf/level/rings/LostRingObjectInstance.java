package com.openggf.level.rings;

import com.openggf.audio.GameSound;
import com.openggf.camera.Camera;
import com.openggf.game.GameModule;
import com.openggf.game.internal.LostRingDisplayProfile;
import com.openggf.game.internal.SpriteTableBuildProfile;
import com.openggf.game.LevelState;
import com.openggf.game.PlayableEntity;
import com.openggf.game.competition.NativeCompetitionRoster;
import com.openggf.game.internal.ObjectTerrainProbeLayout;
import com.openggf.game.internal.ObjectTerrainProbeLayout.SpriteState;
import com.openggf.game.internal.RingExtraLifeReplacesPickupSound;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.RingRules;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.NativeSpriteSubmissionAccess;
import com.openggf.level.objects.NativeSpriteSubmissionSource;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.physics.ObjectTerrainUtils;

import java.util.List;

/**
 * ROM Obj37 spilled ("lost") ring as a real dynamic object whose per-ring physics
 * runs in the object exec loop at the ROM frame point.
 * <p>
 * Game-agnostic. Carries the same per-ring fixed-point state as the legacy
 * {@link LostRing} twin (xSubpixel / ySubpixel / xVel / yVel / lifetime /
 * phaseOffset / collected). The per-ring bounce math here is relocated verbatim
 * from {@code RingManager.LostRingPool.updatePhysics} (RingManager.java:1245-1247,
 * s2.asm Obj37 RLoss_Move): each frame {@code xSubpixel += xVel; ySubpixel += yVel;
 * yVel += gravity}, then a per-game-cadence floor/ceiling probe (Stage 5).
 * <p>
 * The decelerating spin animation is NOT per-ring -- it lives in the shared
 * {@link SpillAnimationState} owner. Ordinary legacy rings display
 * {@code sharedSpillAnimFrame + phaseOffset}; native converted SSTs copy the
 * shared frame when their own movement routine executes.
 * <p>
 * Collision flags are {@code 0x47} (category $40 SPECIAL + size index $07) while
 * uncollected, mirroring {@code Sonic1RingInstance.java:167}. The
 * {@link #isLostRingCollectible()} marker (NOT the {@code 0x47} byte shape) is the
 * type key the Stage-2 unified touch branch uses so S1 placed rings keep their own
 * listener path.
 */
public class LostRingObjectInstance extends AbstractObjectInstance
        implements TouchResponseProvider, RewindRecreatable, RomWorldPositionedObject,
        NativeSpriteSubmissionSource, SpriteState, ObjectManagerInternalAccess.AnimationStepReceiver {

    /** ROM Obj37 collision_flags while uncollected: $40 SPECIAL + size index $07. */
    public static final int LOST_RING_COLLISION_FLAGS = 0x47;
    /** ROM size index → collision_flags low bits = $07. */
    private static final int COLLISION_SIZE_INDEX = 7;

    /**
     * ROM: Obj37_Init sets y_radius(a1) = 8. RingCheckFloorDist adds y_radius to y_pos before
     * probing, so the floor sensor leaves from the ring's bottom edge
     * (relocated from RingManager.java:1089).
     */
    private static final int RING_Y_RADIUS = 8;
    /** ROM Obj37_Init sets width_pixels(a1) = 8 for BuildSprites' X gate. */
    private static final int RING_RENDER_HALF_WIDTH = 8;
    private int xSubpixel;
    private int ySubpixel;
    private int xVel;
    private int yVel;
    private int lifetime;
    private int phaseOffset;
    private boolean collected;
    private boolean collectionRoutineStarted;
    private int sparkleStartFrame = -1;
    private int inheritedAnimationDelay = -1;
    private int lastFrameCounter;
    private boolean romRenderFlagForFloorProbe = true;
    private boolean deferFirstPhysicsUpdate;
    private int retainedHeightPixels;
    private boolean clearMainPlayerRingsOnFirstUpdate;
    // Native SST parent identity is a stable human slot, not the object-pass player.
    // Scalar capture restores both latches after generic object/actor recreation.
    private int nativeLossOwnerSlot = -1;
    private int nativeCollectorSlot = -1;
    private boolean touchStateAlreadyPostMovement;
    private boolean deferFirstUpdateUntilOwnerPass;
    // Temporary pickup owners keep their own lifetime; native hurt-spill rings retain the shared ROM owner.
    private boolean independentLifetime;
    private int independentInitialLifetime;
    private int pickupDelayTicks;
    private int displayPriorityBucket = 3;
    // Native mapping word: conversion retains it, then each routine2 dispatch copies the global.
    private int retainedMappingFrame = -1;
    private boolean retainedArtPriority;
    private boolean terrainProbeLoopPath;
    private boolean hasRetainedArtPriority;
    private boolean directSharedSpillFrame;
    private boolean nativeDisplaySubmissions;
    /**
     * Rings this owner will spill on its first turn, under
     * {@link com.openggf.game.internal.LostRingSpillAtOwnerTurn}; 0 once it has (or for an ordinary ring). Until then
     * the slot holds only the owner's ID and position: no collision, no drawing, no movement.
     */
    private int pendingSpillRings;
    private int pendingSpillX;
    private int pendingSpillY;
    private int touchLayer = -1;

    /**
     * Shared spin owner; the displayed frame = owner.frame() + phaseOffset. This is
     * GLOBAL state shared across every live spilled ring (not per-ring), captured and
     * restored once via {@link SpillAnimationState#snapshot()}/{@link SpillAnimationState#restore(int[])}
     * by the ring-manager snapshot — so it is excluded from per-ring rewind capture and
     * re-injected by the spawner or generic recreate hook.
     */
    @RewindTransient(reason = "global shared spin owner; captured once via ring-manager snapshot, re-injected on recreate")
    private SpillAnimationState spillAnimation;

    protected LostRingObjectInstance(ObjectSpawn spawn) {
        super(spawn, "Obj37_LostRing");
    }

    /**
     * Test seam: initialise the fixed-point state in place (used by probe-recording subclasses that
     * need to construct via the protected ctor). Mirrors {@link #forTest}'s {@code xSubpixel = x << 8}
     * contract.
     */
    protected final void initFixedPointForTest(int xPixel, int yPixel, int xVel, int yVel,
                                               int phaseOffset, int lifetime) {
        this.xSubpixel = xPixel << 8;
        this.ySubpixel = yPixel << 8;
        this.xVel = xVel;
        this.yVel = yVel;
        this.phaseOffset = phaseOffset;
        this.lifetime = lifetime;
        this.collected = false;
        this.romRenderFlagForFloorProbe = true;
    }

    /**
     * Test factory: build a lost ring directly with fixed-point state, matching the
     * {@link LostRing#reset} contract (xSubpixel = x &lt;&lt; 8). No level / services
     * needed — physics is exercised via {@link #stepPhysicsForTest(int, boolean)}.
     */
    public static LostRingObjectInstance forTest(int xPixel, int yPixel, int xVel, int yVel,
                                                 int phaseOffset, int lifetime) {
        return build(DEFAULT_OBJECT_ID, xPixel, yPixel, xVel, yVel, phaseOffset, lifetime);
    }

    /**
     * The lost ring's object ID where the game names none through
     * {@link com.openggf.game.internal.LostRingObjectId}: Sonic 1's and Sonic 2's {@code $37}.
     */
    public static final int DEFAULT_OBJECT_ID = 0x37;

    private static LostRingObjectInstance build(int objectId, int xPixel, int yPixel, int xVel, int yVel,
                                                int phaseOffset, int lifetime) {
        LostRingObjectInstance ring =
                new LostRingObjectInstance(new ObjectSpawn(xPixel & 0xFFFF, yPixel & 0xFFFF,
                        objectId & 0xFF, 0, 0, false, 0));
        ring.xSubpixel = xPixel << 8;
        ring.ySubpixel = yPixel << 8;
        ring.xVel = xVel;
        ring.yVel = yVel;
        ring.phaseOffset = phaseOffset;
        ring.lifetime = lifetime;
        ring.collected = false;
        ring.romRenderFlagForFloorProbe = true;
        return ring;
    }

    /**
     * The owner a hurt leaves in a slot the object loop has passed, under
     * {@link com.openggf.game.internal.LostRingSpillAtOwnerTurn}: {@code HurtPlayer} writes only its ID and position
     * (Palmtree Panic/Player Object Collision.asm:234-238); {@code ObjLostRing_Init} spills {@code rings} rings from
     * there on its next turn.
     */
    static LostRingObjectInstance pendingSpillOwner(int objectId, int xPixel, int yPixel, int rings,
                                                     int deltaX16_16) {
        // The owner starts with a word-sized position. Apply the current once in
        // the ring's 24.8 units, including the borrow for a negative fraction.
        int displacedX = (xPixel << 8) + (deltaX16_16 >> 8);
        LostRingObjectInstance owner = build(objectId, displacedX >> 8, yPixel, 0, 0, 0, 0);
        owner.xSubpixel = displacedX;
        owner.pendingSpillRings = rings;
        owner.pendingSpillX = displacedX >> 8;
        owner.pendingSpillY = yPixel;
        return owner;
    }

    /** True while this owner waits for its turn to spill (see {@link #pendingSpillOwner}). */
    public boolean isPendingSpillOwner() {
        return pendingSpillRings > 0;
    }

    /** The pending owner turns into the spill's first ring (.DoInit with a1 = a0, Ring/Main.asm:333-395). */
    void beginSpill(int xPixel, int yPixel, int xVel, int yVel, int phaseOffset, int lifetime,
                    SpillAnimationState spillAnimation) {
        this.pendingSpillRings = 0;
        // loc_1A68C uses the owner itself for ring zero. loc_1A6B6 copies
        // only position words to new slots (sonic3k.asm:35594-35599,35614-35624).
        this.xSubpixel = (xPixel << 8) | (xSubpixel & 0xFF);
        this.ySubpixel = yPixel << 8;
        this.xVel = xVel;
        this.yVel = yVel;
        this.phaseOffset = phaseOffset;
        this.lifetime = lifetime;
        this.collected = false;
        this.romRenderFlagForFloorProbe = true;
        this.spillAnimation = spillAnimation;
    }

    /**
     * Production spawn factory: build a spilled ring at the given pixel position with the
     * ROM bounce velocity / phase / lifetime, sharing the {@code spillAnimation} owner.
     * Mirrors the {@link LostRing#reset} fixed-point contract (xSubpixel = x &lt;&lt; 8).
     */
    public static LostRingObjectInstance spawn(int xPixel, int yPixel, int xVel, int yVel,
                                               int phaseOffset, int lifetime,
                                               SpillAnimationState spillAnimation) {
        return spawn(DEFAULT_OBJECT_ID, xPixel, yPixel, xVel, yVel, phaseOffset, lifetime, spillAnimation);
    }

    /** {@link #spawn(int, int, int, int, int, int, SpillAnimationState)} under the game's lost-ring object ID. */
    public static LostRingObjectInstance spawn(int objectId, int xPixel, int yPixel, int xVel, int yVel,
                                               int phaseOffset, int lifetime,
                                               SpillAnimationState spillAnimation) {
        LostRingObjectInstance ring = build(objectId, xPixel, yPixel, xVel, yVel, phaseOffset, lifetime);
        ring.spillAnimation = spillAnimation;
        return ring;
    }

    /**
     * Converts the fixed-point state retained by S3K Obj_Attracted_Ring into
     * Obj_Bouncing_Ring routine 2 state. The native object changes its code
     * pointer in place, so position fractions and both velocities survive.
     */
    public static LostRingObjectInstance fromAttractedRing(
            int xPixel, int yPixel, int xFraction, int yFraction,
            int xVel, int yVel, int phaseOffset, SpillAnimationState spillAnimation) {
        LostRingObjectInstance ring = spawn(
                xPixel, yPixel, xVel, yVel, phaseOffset, 0xFF, spillAnimation);
        ring.xSubpixel = (xPixel << 8) | ((xFraction >>> 8) & 0xFF);
        ring.ySubpixel = (yPixel << 8) | ((yFraction >>> 8) & 0xFF);
        return ring;
    }

    /** Internal conversion shape: native routine2 skips init and retains the SST render words. */
    static LostRingObjectInstance fromAttractedRing(
            int xPixel, int yPixel, int xFraction, int yFraction,
            int xVel, int yVel, int phaseOffset, SpillAnimationState spillAnimation,
            LostRingRenderState renderState) {
        LostRingObjectInstance ring = fromAttractedRing(xPixel, yPixel, xFraction, yFraction,
                xVel, yVel, phaseOffset, spillAnimation);
        // Obj_Attracted_Ring sets both dimensions before the in-place code change
        // (sonic3k.asm:35757-35771). A fresh damage spill starts with height zero.
        ring.retainedHeightPixels = 8;
        ring.displayPriorityBucket = renderState.priorityBucket();
        ring.retainedMappingFrame = renderState.mappingFrame();
        ring.retainedArtPriority = renderState.highPriority();
        ring.hasRetainedArtPriority = true;
        ring.directSharedSpillFrame = true;
        ring.nativeDisplaySubmissions = true;
        return ring;
    }

    /** Inject the shared spill-spin owner (frame source for rendering). */
    public void setSpillAnimation(SpillAnimationState spillAnimation) {
        this.spillAnimation = spillAnimation;
    }

    /** Native Obj_Bouncing_Ring phase is derived from the allocated SST slot. */
    public void setSpillPhaseOffset(int slotIndex) {
        this.phaseOffset = slotIndex & 7;
    }

    /** Creation-SST seam for Obj_Bouncing_Ring callers whose init routine draws before physics. */
    public void deferFirstPhysicsUpdate(int heightPixels) {
        retainedHeightPixels = heightPixels;
        deferFirstPhysicsUpdate = true;
    }

    /**
     * Defers Obj37_Init's Ring_count clear until this owner SST first executes.
     * Used when an object-slot hurt allocates the owner into an earlier slot
     * that Process_Sprites has already passed.
     */
    public void clearMainPlayerRingsOnFirstUpdate() {
        clearMainPlayerRingsOnFirstUpdate = true;
        nativeLossOwnerSlot = -1;
    }

    void clearMainPlayerRingsOnFirstUpdate(AbstractPlayableSprite owner) {
        clearMainPlayerRingsOnFirstUpdate();
        captureNativeLossOwner(owner);
    }

    void captureNativeLossOwner(AbstractPlayableSprite owner) {
        nativeLossOwnerSlot = nativeSlotOf(owner);
    }

    private static int nativeSlotOf(PlayableEntity actor) {
        if (!(actor instanceof AbstractPlayableSprite playable)) return -1;
        var level = playable.currentLevelManagerIfAvailable();
        var roster = level != null ? NativeCompetitionRoster.from(level.getWorldSession()) : null;
        if (roster != null) return roster.slotOf(playable);
        var coop = level == null ? null : com.openggf.game.coop.CoopRoster.from(level.getWorldSession());
        return coop == null ? -1 : coop.slotOf(playable);
    }

    private record Participant(AbstractPlayableSprite player, LevelState state) { }

    // A delayed owner or collector can run under a different update actor. Recover the
    // original participant by the captured slot, never by character or camera focus.
    private Participant participant(int slot) {
        var services = servicesOrNull();
        var world = services != null ? services.worldSession() : null;
        if (world == null && services != null && services.levelManager() != null)
            world = services.levelManager().getWorldSession();
        var roster = NativeCompetitionRoster.from(world);
        if (roster != null) return new Participant(roster.player(slot), roster.levelState(slot));
        var coop = com.openggf.game.coop.CoopRoster.from(world);
        if (coop == null) throw new IllegalStateException("Native lost-ring owner world is unavailable");
        var actor = coop.members().get(slot);
        return new Participant(actor, actor.currentLevelState());
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        LostRingObjectInstance ring = create(ctx.spawn());
        ring.setServices(ctx.objectServices());
        if (ctx.objectServices() != null && ctx.objectServices().ringManager() != null) {
            ring.setSpillAnimation(ctx.objectServices().ringManager().getSpillAnimationState());
        }
        return ring;
    }

    static LostRingObjectInstance temporaryPickup(int x, int y, int xVelocity, int yVelocity,
                                                 int phase, int lifetime, int pickupDelayTicks) {
        if(lifetime<1 || lifetime>600 || pickupDelayTicks<0 || pickupDelayTicks>lifetime)
            throw new IllegalArgumentException("Temporary ring lifetime or pickup delay is outside its bound");
        var ring=spawn(x,y,xVelocity,yVelocity,phase,lifetime,null);
        ring.independentLifetime=true;
        ring.independentInitialLifetime=lifetime;
        ring.pickupDelayTicks=pickupDelayTicks;
        return ring;
    }

    // ── ROM per-ring physics step ─────────────────────────────────────────────

    /**
     * One ROM Obj37 physics step: velocity integrate + gravity, then a per-game-cadence floor (normal
     * gravity) or ceiling (S3K reverse gravity) probe. Relocated verbatim from the retired
     * {@code RingManager.LostRingPool.updatePhysics} per-game branches (RingManager.java:1242-1306,
     * s2.asm Obj37 RLoss_Move / sonic3k.asm Obj_Bouncing_Ring_Reverse_Gravity).
     * <p>
     * The per-game floor-check cadence is read from {@link RingRules#ringFloorCheckMask()}
     * (S1 every 4 frames {@code andi.b #3}; S2/S3K every 8 {@code andi.b #7}); reverse gravity is the
     * ROM {@code Reverse_gravity_flag} runtime state, NOT a zone/game carve-out. {@code floorCheck}
     * skips the world probe entirely (unit-testable pure-integrate path with no loaded level).
     */
    private boolean stepPhysics(int gravity, boolean floorCheck) {
        if (collected) {
            return false;
        }
        // ROM: S3K Reverse_gravity_flag routes Obj37 to Obj_Bouncing_Ring_Reverse_Gravity and
        // swaps the floor probe for a ceiling probe. The flag is only ever set by S3K runtime
        // state, so this is ROM-state driven, not a game-id branch.
        boolean reverseGravity = isReverseGravityActive();

        // ROM (LostRingPool.updatePhysics, RingManager.java:1276-1278 / s2.asm RLoss_Move):
        //   xSubpixel += xVel;  ySubpixel += yVel;  yVel += gravity.
        // Under the flag loc_1A7E8 (sonic3k.asm:35715-35718) swaps MoveSprite2 for
        // MoveSprite_TestGravity2, which integrates -y_vel (:36129-36136), and leaves the
        // `addi.w #$18,y_vel` gravity step POSITIVE. Velocity is never inverted, only the
        // position integration is. Negating the gravity instead and integrating +y_vel is the
        // sign conjugate of that and agrees on position only if the launch velocity is also
        // negated — and the spill loop (:35632-35653) has no flag branch, so it is not. That
        // mirrored the whole spill arc the wrong way; the ROM form below does not.
        xSubpixel += xVel;
        ySubpixel += reverseGravity ? -yVel : yVel;
        yVel += gravity;

        if (!floorCheck) {
            return false;
        }

        // Per-game floor-check cadence: S1 every 4 frames (#3), S2/S3K every 8 (#7). The ROM uses
        // v_vbla_byte (not the gameplay frame counter) for this gate (RingManager.java:1242-1248).
        int floorCheckMask = resolveFloorCheckMask();
        int vblaCounter = resolveVblaCounter() + resolveFloorCheckCounterPhase();
        boolean boundaryChecksOnlyOnCadence =
                lostRingBoundaryChecksOnlyOnProbeCadence();
        // loc_1A75C (sonic3k.asm:35664-35668) and loc_1A7E8 (sonic3k.asm:35715-35719)
        // both skip the probe while y_vel is negative,
        // because positive y_vel always means "falling", toward whichever surface is the floor.
        boolean movingTowardSurface = yVel >= 0;
        if (!movingTowardSurface) {
            return !boundaryChecksOnlyOnCadence;
        }
        if (((vblaCounter + phaseOffset) & floorCheckMask) != 0) {
            return !boundaryChecksOnlyOnCadence;
        }

        // loc_121D0 (s2.asm:25252-25255) is reached only AFTER movement,
        // the falling test and the probe cadence in Obj37_Main (s2.asm:25203-25227).
        // fixBugs=0 retains the shared spill timer; this is an earlier offscreen
        // delete, not a per-ring timer or unconditional competition init delete.
        ObjectServices services = servicesOrNull();
        if (ringFloorProbeRequiresRenderFlag() && !hasRomRenderFlagForFloorProbe()
                && services != null && NativeCompetitionRoster.from(services.worldSession()) != null
                && services.gameModule() != null
                && services.gameModule().getGameService(com.openggf.game.internal.NativeLostRingLifetime.class)
                    == com.openggf.game.internal.NativeLostRingLifetime.DELETE_OFFSCREEN_ON_FLOOR_PROBE) {
            setDestroyed(true);
            return false;
        }

        if (!ringFloorProbeRequiresRenderFlag() || hasRomRenderFlagForFloorProbe()) {
            if (reverseGravity) {
                // S3K reverse gravity: probe the ceiling (top edge, y - y_radius) while rising
                // (RingManager.java:1282-1294, sonic3k.asm RingCheckFloorDist_ReverseGravity).
                int dist = ringCheckCeilingDist(getX(), getY() - RING_Y_RADIUS);
                if (dist < 0) {
                    ySubpixel += (-dist) << 8;
                    yVel -= (yVel >> 2);
                    yVel = -yVel;
                }
            } else {
                // Normal gravity: probe the floor (bottom edge, y + y_radius) while falling
                // (RingManager.java:1296-1305, s2.asm RingCheckFloorDist).
                int dist = ringCheckFloorDist(getX(), getY() + RING_Y_RADIUS);
                if (dist < 0) {
                    ySubpixel += dist << 8;
                    yVel -= (yVel >> 2);
                    yVel = -yVel;
                }
            }
        }
        // S1 RLoss_Bounce and S2 Obj37_Main branch to CheckBoundary from their
        // rising and off-cadence paths. S3K instead branches directly to
        // Add_SpriteToCollisionResponseList and reaches its boundary check only
        // through this cadence path. An off-screen render flag skips only the
        // terrain probe and still falls through to the boundary check.
        return true;
    }

    @Override
    public void inheritAnimationStep(int remainingTicks) {
        // RLoss_Count (_incObj/25, 37 Rings.asm:234-270) initializes a bouncing
        // ring without resetting the animation cursor or its timer.
        if (!independentLifetime && !nativeDisplaySubmissions) inheritedAnimationDelay = remainingTicks;
    }

    /** Object-loop entry: one ring physics step. */
    public void updateMovement() {
        // Deferred Obj37_Init reaches Obj37_Main in this same owner pass.
        if (spillAnimation != null && (directSharedSpillFrame || inheritedAnimationDelay >= 0 || nativeDisplayOwned())) {
            retainedMappingFrame = spillAnimation.frame();
        }
        stepPhysics(0x18 /* GRAVITY */, true);
    }

    /**
     * Object exec-loop entry (ROM Obj37_Main, s2.asm:25203-25245). Drives the per-ring
     * physics step then applies the ROM boundary delete.
     * <p>
     * {@link AbstractObjectInstance#update} is a no-op by default and only
     * {@code AbstractBadnikInstance} overrides it — so without this override the ring
     * stays frozen at its spawn point. The override mirrors {@code Obj37_Main}:
     * <ol>
     *   <li>{@link #updateMovement()} = ObjectMove + gravity + cadence floor/ceiling probe;</li>
     *   <li>When the current game's native control flow reaches
     *       {@code Obj37_CheckBoundary}, delete when the shared
     *       {@code Ring_spill_anim_counter} (the {@link SpillAnimationState#counter()})
     *       reaches 0, OR when {@code y_pos} has passed below
     *       {@code Camera_Max_Y_pos + screen_height}.</li>
     * </ol>
     * The shared counter is the lifetime owner (ROM non-{@code fixBugs} path); it is
     * ticked once per frame by {@code RingManager.LostRingPool}. S1/S2 reach the
     * boundary check every object pass; S3K observes zero only when its native
     * direction/cadence branch next reaches that check.
     */
    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (isDestroyed()) {
            return;
        }
        if (pendingSpillRings > 0) {
            // ObjLostRing_Init on the owner's turn, then straight into ObjLostRing_Main (Ring/Main.asm:332-410).
            ObjectServices services = servicesOrNull();
            RingManager rings = services != null ? services.ringManager() : null;
            if (rings == null) return;
            AbstractPlayableSprite lossOwner = nativeLossOwnerSlot >= 0
                    ? participant(nativeLossOwnerSlot).player()
                    : player instanceof AbstractPlayableSprite playable ? playable : null;
            if (lossOwner == null) return;
            RingManagerInternalAccess.spillFromPendingOwner(rings, this, lossOwner, pendingSpillRings,
                    resolveExecutedFrameCounter(vIntRunCount), pendingSpillX, pendingSpillY);
            if (pendingSpillRings > 0) return;
        }
        if (independentLifetime && !collected && --lifetime < 0) {
            setDestroyed(true);
            return;
        }
        if (pickupDelayTicks>0) pickupDelayTicks--;
        if (deferFirstUpdateUntilOwnerPass) {
            deferFirstUpdateUntilOwnerPass = false;
            return;
        }
        if (clearMainPlayerRingsOnFirstUpdate) {
            if (nativeLossOwnerSlot >= 0) {
                participant(nativeLossOwnerSlot).state().resetRingsForLoss();
            } else if (player instanceof AbstractPlayableSprite playable) {
                playable.setRingCount(0);
            }
            clearMainPlayerRingsOnFirstUpdate = false;
        }
        // ROM Obj37 RLoss_Sparkle/RLoss_Delete advances per ExecuteObjects pass, NOT per
        // VBlank. The object-loop passes the VBlank counter (ObjectManager.java:667), which
        // also ticks on lag frames (ObjectManager.java:2217), so timing the collected-ring
        // sparkle on it deletes the slot early by the number of lag frames during the sparkle.
        // Use the executed-frame counter (objectManager.getFrameCounter()) for the sparkle/
        // delete cadence, mirroring the placed-ring Obj25 path (Sonic1RingInstance.java:145
        // -> RingManager.isCollectedAndSparkleDone). The physics floor-check cadence keeps
        // using v_vbla_byte separately via resolveVblaCounter() (ROM RLoss_Bounce spread).
        int executedFrame = resolveExecutedFrameCounter(vIntRunCount);
        lastFrameCounter = executedFrame;

        // Touch_ChkValue only writes routine=4 and returns. Until this Obj37 SST
        // executes later in the object pass, collision_flags remains $47, so a
        // following player slot sees the same first ring and returns instead of
        // skipping ahead to another overlapping ring.
        if (collected && !collectionRoutineStarted
                && com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(servicesOrNull())) {
            var collector = nativeCollectorSlot >= 0 ? participant(nativeCollectorSlot) : null;
            collectionRoutineStarted = true;
            // ROM Touch_ChkValue only writes routine=4. GiveRing runs when this
            // Obj37 slot next executes (loc_1A7C2), which can be later in the
            // same object pass or on the following frame depending on slot order.
            ObjectServices services = servicesOrNull();
            LevelState pickupState = collector != null ? collector.state()
                    : services != null ? services.levelGamestate() : null;
            GameModule module = pickupState != null && services != null ? services.gameModule() : null;
            boolean replacesPickupSound = module != null
                    && module.getGameService(RingExtraLifeReplacesPickupSound.class) != null;
            int previousLifeFlags = replacesPickupSound ? pickupState.getRingExtraLifeFlags() : 0;
            if (pickupState != null) {
                pickupState.addRings(1);
            } else if (player instanceof AbstractPlayableSprite playable) {
                playable.addRings(1);
            }
            if (services != null) {
                var policies = com.openggf.game.mutators.NativeObjectPolicyAccess.port(services);
                if (policies != null) policies.ringAcquired(collector != null ? collector.player() : player);
                // ObjLostRing_Collect (Level/_Objects/Ring/Main.asm:440-444) calls CollectRing
                // (Level/_Objects/Ring/Main.asm:290-312), which selects one cue.
                if (!replacesPickupSound || (pickupState.getRingExtraLifeFlags() & ~previousLifeFlags) == 0) {
                    services.playSfx(GameSound.RING);
                }
            }
            sparkleStartFrame = executedFrame;
        }
        if (collected && collectedSparkleFinished(executedFrame)) {
            setDestroyed(true);
            return;
        }
        if (deferFirstPhysicsUpdate) {
            deferFirstPhysicsUpdate = false;
            refreshRomRenderFlagForFloorProbe();
            queueNativeDisplaySprite();
            return;
        }

        // loc_1A75C (sonic3k.asm:35664-35667) and loc_1A7E8
        // (sonic3k.asm:35715-35718) copy the GLOBAL spin into this SST before
        // movement. ChangeRingFrame runs later, so BuildSprites must retain
        // that scalar through late global animation, paused draws and rewind.
        if (!collected) {
            // RLoss_Bounce (_incObj/25, 37 Rings.asm:314-315) also copies the
            // global frame before motion. The slot phase only controls floor probes.
            if (directSharedSpillFrame || inheritedAnimationDelay >= 0 || nativeDisplaySubmissions || nativeDisplayOwned()) {
                SpillAnimationState animation = spillAnimation;
                ObjectServices services = servicesOrNull();
                if (animation == null && services != null && services.ringManager() != null) {
                    animation = services.ringManager().getSpillAnimationState();
                }
                retainedMappingFrame = animation != null ? animation.frame() : 0;
            } else {
                retainedMappingFrame = -1;
            }
        }
        boolean checksBoundary = stepPhysics(0x18 /* GRAVITY */, true);
        if (isDestroyed()) return; // loc_121D0 returns through DeleteObject, never DisplaySprite.

        // S1/S2 reach this from every movement branch; S3K reaches it only while
        // moving toward the active surface on the floor-probe cadence phase.
        if (checksBoundary && !independentLifetime && spillAnimation != null && spillAnimation.counter() == 0) {
            setDestroyed(true);
            return;
        }

        // Obj37_CheckBoundary: y_pos below (Camera_Max_Y_pos + screen_height) → delete.
        Camera camera = cameraOrNull();
        if (checksBoundary && camera != null) {
            int boundary = (camera.getMaxY() & 0xFFFF) + (camera.getHeight() & 0xFFFF);
            // FLAG: FixBugs (docs/s1disasm/sonic.asm:20 -- 0 in the shipped ROM).
            // ENGINE IMPLEMENTS: the shipped (FixBugs = 0) branch -- `cmp.w y_pos(a0),d0
            // / blo` is an UNSIGNED word compare, so a scattered ring that rises above
            // the top of the level (y_pos wraps to $Fxxx) also compares "below the
            // boundary" and is deleted (docs/s1disasm/_incObj/25, 37 Rings.asm:346-355).
            // OTHER BRANCH (FixBugs = 1) uses `blt` (signed), keeping such rings alive.
            // S2's Obj37_CheckBoundary uses the same unsigned `blo` with no conditional
            // at all (docs/s2disasm/s2.asm:25245-25248), so the unsigned form is correct
            // for every game this shared class serves.
            if ((getY() & 0xFFFF) > (boundary & 0xFFFF)) {
                setDestroyed(true);
                return;
            }
        }

        if (!collected) {
            ObjectServices services = servicesOrNull();
            int repeat = services == null || services.zoneRuntimeState() == null
                    ? 0 : services.zoneRuntimeState().levelRepeatOffset();
            // loc_1A7B0/loc_1A83C subtract after movement/probing, before Draw_Sprite.
            xSubpixel -= repeat << 8;
        }
        queueNativeDisplaySprite();
    }

    @Override
    public boolean nativeSpriteSubmissionsAuthoritative() { return nativeDisplaySubmissions; }

    private void queueNativeDisplaySprite() {
        if (!nativeDisplaySubmissions) return;
        ObjectServices services = servicesOrNull();
        // The converted S3K routine's genuine successful tails call Draw_Sprite.
        // Its deleted/deferred-owner branches return above without submitting.
        NativeSpriteSubmissionAccess.submitSpilling(services == null ? null : services.objectManager(),
                getSlotIndex(), getPriorityBucket());
    }

    /**
     * ROM Level_MainLoop (s2.asm:5088-5112) runs the object pass, the camera step, and then BuildSprites.
     * BuildSprites_ObjLoop (s2.asm:30542-30578) gates on {@code Camera_X_pos_copy}.
     * BuildSprites_DrawSprite (s2.asm:30613-30627) latches {@code render_flags.on_screen}.
     * Latching at the tail of the object pass instead would
     * read the pre-scroll camera, i.e. a camera one frame stale, which for a ring
     * skirting the screen edge flips the gate on {@link #hasRomRenderFlagForFloorProbe}
     * and skips a floor probe.
     */
    @Override
    public void refreshPostCameraRenderState() {
        refreshRomRenderFlagForFloorProbe();
    }


    @Override
    public boolean usesCustomOutOfRangeCheck() {
        return true;
    }

    @Override
    public boolean isCustomOutOfRange(int cameraX) {
        // ROM Obj37 does not call the shared X-axis out_of_range macro. RLoss_Bounce deletes only
        // when the shared spill animation timer expires or y_pos passes v_limitbtm2 + 224.
        return false;
    }

    private Camera cameraOrNull() {
        ObjectServices services = servicesOrNull();
        return services != null ? services.camera() : null;
    }

    // ── Per-game / runtime-state seams (overridable for unit tests) ────────────

    /**
     * Per-game floor-check cadence mask from {@link RingRules#ringFloorCheckMask()}
     * (S1 {@code #3}, S2/S3K {@code #7}); S2 default when no typed rules are resolvable.
     */
    protected int resolveFloorCheckMask() {
        RingRules rules = resolveRingRules();
        return rules != null
                ? rules.ringFloorCheckMask()
                : GameRules.SONIC_2.ring().ringFloorCheckMask();
    }

    /** ROM {@code Reverse_gravity_flag} runtime state (S3K only ever sets it). */
    protected boolean isReverseGravityActive() {
        ObjectServices services = servicesOrNull();
        return services != null && services.gameState() != null
                && services.gameState().isReverseGravityActive();
    }

    /**
     * S2/S3K Obj37 only calls RingCheckFloorDist while render_flags bit 7 is set
     * (s2.asm:25215-25217; sonic3k.asm Obj_Bouncing_Ring floor path). S1's
     * RLoss_Bounce has no render-flag gate before ObjFloorDist.
     * <p>
     * The bit is latched by the prior BuildSprites pass, not recomputed inside
     * Obj37_Main. Obj37_Init starts with render_flags=$84, then DisplaySprite/
     * BuildSprites or Render_Sprites refreshes bit 7 after each object step using
     * width_pixels=8 and the game's Obj37 Y margin. S1/S2 use the assumed 32 px
     * band; S3K reads height_pixels, which Obj_Bouncing_Ring leaves zero.
     */
    protected boolean hasRomRenderFlagForFloorProbe() {
        // Obj37_Main (s2.asm:25215-25217) reads the prior BuildSprites bit.
        // A native display owner publishes the merged views, rather than the
        // legacy single-camera approximation retained by ordinary worlds.
        return nativeDisplayOwned() ? isWithinSolidContactBounds() : romRenderFlagForFloorProbe;
    }

    private boolean nativeDisplayOwned() {
        ObjectServices services = servicesOrNull();
        var module = services == null ? null : services.gameModule();
        var display = module == null ? null : module.getGameService(
                com.openggf.level.objects.ObjectDrawInternalAccess.NativeDisplayOwner.class);
        return display != null && display.owns(this);
    }

    /** Obj37_Init (s2.asm:25153-25159): bit7 starts set before the first floor probe. */
    void initializeNativeDisplayState(boolean synchronizedSpin) {
        directSharedSpillFrame = synchronizedSpin;
        if (nativeDisplayOwned()) {
            retainedMappingFrame = 0;
            com.openggf.level.objects.ObjectDrawInternalAccess.commitNativeDisplayVisibility(this, true);
        }
    }

    /** Read the actual art request before either native camera performs its own culling. */
    void appendNativeDisplayArt() {
        ObjectServices services = servicesOrNull();
        RingManager rings = services == null ? null : services.ringManager();
        if (!isDestroyed() && rings != null && rings.canRenderRings()) appendRingArt(rings);
    }

    /**
     * Maps the engine's object-loop VBlank clock to the byte observed by the
     * native Obj37 cadence gate. The global V-int clock is aligned directly
     * for all three games; this rule seam remains for games whose native
     * object loop needs a fixed phase in future.
     */
    protected int resolveFloorCheckCounterPhase() {
        RingRules rules = resolveRingRules();
        int gamePhase = rules != null
                ? rules.ringFloorCheckCounterPhase()
                : GameRules.SONIC_2.ring().ringFloorCheckCounterPhase();
        ObjectServices services = servicesOrNull();
        ObjectManager objectManager = services != null ? services.objectManager() : null;
        return gamePhase + (objectManager != null
                ? objectManager.getRingFloorCheckCounterPhase()
                : 0);
    }

    private void refreshRomRenderFlagForFloorProbe() {
        romRenderFlagForFloorProbe = isWithinRenderSpriteBounds(
                RING_RENDER_HALF_WIDTH, Math.max(retainedHeightPixels, resolveLostRingRenderVerticalMargin()));
    }

    /**
     * Vertical extent used by the renderer that latches {@code render_flags} bit 7.
     * S1/S2 use BuildSprites' 32-pixel approximate-height path for Obj37, while
     * S3K Render_Sprites reads {@code height_pixels} (sonic3k.asm:36377-36410).
     * This default is zero for a damage spill. Converted sprites retain their own height.
     */
    protected int resolveLostRingRenderVerticalMargin() {
        RingRules rules = resolveRingRules();
        return rules != null
                ? rules.lostRingRenderVerticalMargin()
                : GameRules.SONIC_2.ring().lostRingRenderVerticalMargin();
    }

    protected boolean ringFloorProbeRequiresRenderFlag() {
        RingRules rules = resolveRingRules();
        return rules == null || rules.ringFloorProbeRequiresRenderFlag();
    }

    /**
     * S3K's rising/off-cadence branches skip the lifetime and bottom-boundary
     * checks (sonic3k.asm:35694-35726). S1 and S2 branch to those checks from
     * both paths (S1 Rings.asm:314-356; s2.asm:25209-25249).
     */
    protected boolean lostRingBoundaryChecksOnlyOnProbeCadence() {
        RingRules rules = resolveRingRules();
        return rules != null
                ? rules.lostRingBoundaryChecksOnlyOnProbeCadence()
                : GameRules.SONIC_2.ring().lostRingBoundaryChecksOnlyOnProbeCadence();
    }

    /**
     * ROM {@code v_vbla_byte} cadence clock (kept aligned across lag frames by ObjectManager so the
     * scattered-ring floor-check cadence matches the trace).
     */
    protected int resolveVblaCounter() {
        ObjectServices services = servicesOrNull();
        ObjectManager objectManager = services != null ? services.objectManager() : null;
        return objectManager != null ? objectManager.getVblaCounter() : 0;
    }

    /**
     * Executed-frame counter ({@code ObjectManager.getFrameCounter()}) used for the collected
     * sparkle/delete cadence so it advances per ExecuteObjects pass (ROM RLoss_Sparkle), not per
     * VBlank. Falls back to the supplied counter when no object manager is resolvable (unit tests).
     */
    protected int resolveExecutedFrameCounter(int fallback) {
        ObjectServices services = servicesOrNull();
        ObjectManager objectManager = services != null ? services.objectManager() : null;
        return objectManager != null ? objectManager.getFrameCounter() : fallback;
    }

    private RingRules resolveRingRules() {
        ObjectServices services = servicesOrNull();
        GameModule module = services != null ? services.gameModule() : null;
        if (module == null) {
            return null;
        }
        try {
            var modulePolicies = module.getPolicies();
            GameRules rules = modulePolicies != null ? modulePolicies.rules() : null;
            if (rules != null) {
                return rules.ring();
            }
        } catch (IllegalArgumentException | IllegalStateException ignored) {
        }
        return null;
    }

    private ObjectServices servicesOrNull() {
        try {
            return services();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    // ── Floor / ceiling distance probes (relocated from RingManager.LostRingPool) ──

    /**
     * ROM RingCheckFloorDist (s2.asm Obj37): probe the floor below {@code (x, y)} using the level's
     * top-solidity sensor. Negative distance means penetration. Relocated from RingManager.java:1313.
     */
    protected int ringCheckFloorDist(int x, int y) {
        ObjectServices objectServices = servicesOrNull();
        var levels = objectServices == null ? null : objectServices.levelManager();
        if (levels == null) return 0;
        var result = levels.getCurrentLevel() instanceof ObjectTerrainProbeLayout
                ? ObjectTerrainUtils.checkObjectFloor(levels, x, y, this)
                : ObjectTerrainUtils.checkFloorDist(levels, objectServices.backgroundPlaneCollisionProvider(),
                        objectServices.useSecondaryTerrainCollisionPath(), x, y);
        if (!result.foundSurface()) {
            return 0;
        }
        return result.distance();
    }

    @Override public boolean terrainProbeLoopPath() { return terrainProbeLoopPath; }
    @Override public void setTerrainProbeLoopPath(boolean onLoopPath) { terrainProbeLoopPath = onLoopPath; }

    @Override
    public void setTerrainProbePriority(boolean high) {
        retainedArtPriority = high;
        hasRetainedArtPriority = true;
    }

    /**
     * ROM RingCheckFloorDist_ReverseGravity (sonic3k.asm): same as the floor probe but strides upward
     * ({@code -$10} → check the tile below when fully solid). Relocated from RingManager.java:1342.
     */
    protected int ringCheckCeilingDist(int x, int y) {
        ObjectServices objectServices = servicesOrNull();
        if (objectServices == null || objectServices.levelManager() == null) {
            return 0;
        }
        com.openggf.physics.TerrainCheckResult result =
                com.openggf.physics.ObjectTerrainUtils.checkReverseGravityRingDist(
                        objectServices.levelManager(),
                        objectServices.backgroundPlaneCollisionProvider(),
                        objectServices.useSecondaryTerrainCollisionPath(), x, y);
        return result.foundSurface() ? result.distance() : 0;
    }

    // ── Type marker + collision ───────────────────────────────────────────────

    /** Type marker consumed by the Stage-2 unified touch branch (NOT the $47 byte shape). */
    public boolean isLostRingCollectible() {
        return pendingSpillRings == 0;
    }

    /** ROM size index $07 → collision_flags low bits. */
    public int getCollisionSizeIndex() {
        return COLLISION_SIZE_INDEX;
    }

    @Override
    public int getCollisionFlags() {
        // ROM Obj37: collision_flags = $47 while collectible; cleared on collection
        // (mirrors Sonic1RingInstance.java:167).
        return collectionRoutineStarted || pickupDelayTicks>0 || pendingSpillRings > 0 || !com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(servicesOrNull())
                ? 0 : LOST_RING_COLLISION_FLAGS;
    }

    @Override
    public int getCollisionProperty() {
        return 0;
    }

    public int touchLayer() {
        return touchLayer;
    }

    void setTouchLayer(int layer) {
        touchLayer = layer;
    }

    public boolean isCollected() {
        return collected;
    }

    /**
     * Obj37_Main publishes the live ring to Collision_response_list, but the
     * collected sparkle routine returns through DisplaySprite without adding a
     * touch entry. Keeping collision_flags at zero is not sufficient here: the
     * S3K list has a fixed 63-entry capacity, so a stale sparkle pointer can
     * displace a later live ring even though TouchResponse would skip it.
     */
    @Override
    public boolean publishesTouchResponseListEntryThisFrame() {
        return !collected && pickupDelayTicks==0 && !isDestroyed()
                && com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(servicesOrNull());
    }

    public void markCollected(int frameCounter) {
        markCollected(frameCounter, null);
    }

    /** Internal touch ingress: ROM Touch_ChkValue retains the first touching actor in parent(a1). */
    public void markCollected(int frameCounter, PlayableEntity collector) {
        if (collected || pickupDelayTicks>0
                || !com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(servicesOrNull())) return;
        nativeCollectorSlot = nativeSlotOf(collector);
        collected = true;
    }

    public void markTouchStateAlreadyPostMovement() {
        touchStateAlreadyPostMovement = true;
    }

    /**
     * The Obj37 owner was allocated behind the current SST cursor, so children
     * allocated eagerly by the engine must wait for that owner's next-pass init.
     */
    public void deferFirstUpdateUntilOwnerPass() {
        deferFirstUpdateUntilOwnerPass = true;
    }

    @Override
    public boolean usesCurrentTouchResponseState() {
        // Obj37_Main calls MoveSprite2 before Add_SpriteToCollisionResponseList.
        // A manager rebuilt across a seamless act handoff inherits the global
        // V-int phase while its local execution counter restarts. Its Obj37
        // snapshot is already the list-published post-movement position;
        // ordinary uninterrupted managers retain the pre-update path.
        return touchStateAlreadyPostMovement;
    }

    public int getSparkleStartFrame() {
        return sparkleStartFrame;
    }

    public int getPhaseOffset() {
        return phaseOffset;
    }

    @Override
    public String traceDebugDetails() {
        return String.format("col=%s life=%d phase=%02X sub=(%04X,%04X) vel=(%04X,%04X) spark=%d",
                collected,
                lifetime,
                phaseOffset & 0xFF,
                xSubpixel & 0xFFFF,
                ySubpixel & 0xFFFF,
                xVel & 0xFFFF,
                yVel & 0xFFFF,
                sparkleStartFrame);
    }

    // ── Position (subpixel-backed; overrides spawn-derived defaults) ───────────

    @Override
    public boolean participatesInRomWorldTransitionOffset() {
        // loc_1A6B6 (sonic3k.asm:35618-35631) sets render_flags=$84; a pending spill owner
        // allocated by HurtCharacter (sonic3k.asm:21116-21122) keeps render_flags=0 until its init runs.
        return !isPendingSpillOwner();
    }

    @Override
    public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
        int nextX = (getX() + offsetX) & 0xFFFF;
        int nextY = (getY() + offsetY) & 0xFFFF;
        xSubpixel = (nextX << 8) | (xSubpixel & 0xFF);
        ySubpixel = (nextY << 8) | (ySubpixel & 0xFF);
        updateDynamicSpawn(nextX, nextY);
    }

    @Override
    public int getX() {
        return (xSubpixel >> 8) & 0xFFFF;
    }

    @Override
    public int getY() {
        return (ySubpixel >> 8) & 0xFFFF;
    }

    // ── Rendering ─────────────────────────────────────────────────────────────

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // BuildSprites/Render_Sprites rejects this SST before mapping expansion.
        // Keep the existing game-specific Obj37 vertical extent, independent of
        // the prior render bit used by the floor probe.
        if (isDestroyed() || pendingSpillRings > 0 || !isWithinRenderSpriteBounds(
                RING_RENDER_HALF_WIDTH, resolveLostRingRenderVerticalMargin())) {
            return;
        }
        ObjectServices services = servicesOrNull();
        RingManager ringManager = services != null ? services.ringManager() : null;
        if (ringManager == null || !ringManager.canRenderRings()) {
            return;
        }

        GraphicsManager graphics = services != null ? services.graphicsManager() : null;
        if (graphics == null) {
            appendRingArt(ringManager);
        } else {
            com.openggf.graphics.SpritePresentation.withLayer(graphics,
                    com.openggf.graphics.SpritePresentation.Layer.RINGS, () -> appendRingArt(ringManager));
        }
    }

    private void appendRingArt(RingManager ringManager) {
        if (collected) {
            if (inheritedAnimationDelay >= 0) drawInheritedSparkle(ringManager);
            else drawSparkle(ringManager);
            return;
        }
        if (retainedMappingFrame >= 0) {
            ringManager.drawRingFrameAt(getX(), getY(), retainedMappingFrame);
            return;
        }

        SpillAnimationState animation = spillAnimation != null
                ? spillAnimation
                : ringManager.getSpillAnimationState();
        int spinFrame = independentLifetime ? (independentInitialLifetime-lifetime)/4 + phaseOffset
                : (animation != null ? animation.frame() : 0) + (directSharedSpillFrame ? 0 : phaseOffset);
        ringManager.drawRingFrameAt(getX(), getY(), spinFrame);
    }

    // RLoss_Sparkle (_incObj/25, 37 Rings.asm:366-373) calls AnimateSprite on
    // the unchanged animation ID. Retain the last bounce picture until the
    // timer underflows, then read entry 1. afRoutine still displays the last
    // picture on the turn immediately before RLoss_Delete.
    private void drawInheritedSparkle(RingManager rings) {
        if (sparkleStartFrame < 0 || rings.getSparkleFrameCount() <= 0) return;
        int elapsed = lastFrameCounter - sparkleStartFrame;
        if (elapsed < inheritedAnimationDelay) {
            rings.drawRingFrameAt(getX(), getY(), Math.max(0, retainedMappingFrame));
            return;
        }
        int step = 1 + (elapsed - inheritedAnimationDelay) / rings.getSparkleFrameDelay();
        rings.drawSparkleAt(getX(), getY(), Math.min(step, rings.getSparkleFrameCount() - 1));
    }

    private LostRingDisplayProfile.Priority layerDisplayPriority() {
        if (touchLayer < 0) return null;
        ObjectServices services = servicesOrNull();
        GameModule module = services != null ? services.gameModule() : null;
        var profile = module != null ? module.getGameService(LostRingDisplayProfile.class) : null;
        return profile != null ? profile.priorityForLayer(touchLayer) : null;
    }

    @Override
    public boolean isHighPriority() {
        if (hasRetainedArtPriority) return retainedArtPriority;
        var priority = layerDisplayPriority();
        if (priority != null) return priority.highPriority();
        ObjectServices services = servicesOrNull();
        GameModule module = services != null ? services.gameModule() : null;
        var profile = SpriteTableBuildProfile.forModule(module);
        return profile == null || profile.lostRingHighPriority();
    }

    @Override
    public int getPriorityBucket() {
        // GiveRing's own slot writes priority$80. A converted attracted ring
        // bypasses Init and keeps priority$100 for its entire uncollected life.
        if (collectionRoutineStarted) return 1;
        var priority = layerDisplayPriority();
        return RenderPriority.clamp(priority != null ? priority.bucket() : displayPriorityBucket);
    }

    private void drawSparkle(RingManager ringManager) {
        if (sparkleStartFrame < 0) return;
        ringManager.drawLostRingSparkle(getX(), getY(), Math.max(0, lastFrameCounter - sparkleStartFrame));
    }

    private boolean collectedSparkleFinished(int frameCounter) {
        if (sparkleStartFrame < 0) {
            return false;
        }
        ObjectServices services = servicesOrNull();
        RingManager ringManager = services != null ? services.ringManager() : null;
        if (ringManager == null || ringManager.getSparkleFrameCount() <= 0) {
            return true;
        }
        int elapsed = Math.max(0, frameCounter - sparkleStartFrame);
        int totalDuration = ringManager.getSparkleFrameCount() * ringManager.getSparkleFrameDelay() + 1;
        if (inheritedAnimationDelay >= 0) totalDuration += inheritedAnimationDelay - ringManager.getSparkleFrameDelay();
        return elapsed >= totalDuration;
    }

    // ── Test accessors (fixed-point, so the sub-pixel carry is exercised exactly) ──

    public static LostRingObjectInstance create(ObjectSpawn spawn) {
        return new LostRingObjectInstance(spawn);
    }

    public int getXSubpixelForTest() {
        return xSubpixel;
    }

    public int getYSubpixelForTest() {
        return ySubpixel;
    }

    public int getXVelForTest() {
        return xVel;
    }

    public int getYVelForTest() {
        return yVel;
    }

    /** Run one physics step with a fixed gravity, skipping world collision when {@code !floorCheck}. */
    public void stepPhysicsForTest(int gravity, boolean floorCheck) {
        stepPhysics(gravity, floorCheck);
    }
}
