package com.openggf.sprites.playable;

import com.openggf.control.InputActionMasks;
import com.openggf.audio.AudioManager;
import com.openggf.audio.GameSound;
import com.openggf.camera.Camera;
import com.openggf.game.AbstractLevelEventManager;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GameModule;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.internal.NativeTimedRun;
import com.openggf.game.rules.CollisionRules;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.ObjectInteractionRules;
import com.openggf.game.rules.SidekickCpuRules;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.level.LevelManager;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.PerObjectRewindSnapshot.SidekickCpuRewindExtra;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.physics.Direction;
import com.openggf.sprites.managers.SpriteManager;

/**
 * CPU-controlled sidekick follower with daisy-chain support.
 */
@com.openggf.game.ModApi
public class SidekickCpuController {
    // ROM subtracts $44 bytes from Sonic_Pos_Record_Index in TailsCPU_Normal/Flying.
    // That index points at the next free 4-byte slot, while engine historyPos points
    // at the latest written slot, so the equivalent engine lookback is 16 frames.
    static final int ROM_FOLLOW_DELAY_FRAMES = 16;
    /** Fallback used when the sidekick sprite has no typed rules resolved yet
     *  (e.g. unit tests that bypass the full game-module bootstrap). Matches the S2
     *  value so existing S2 behaviour is preserved. */
    private static final int DEFAULT_HORIZONTAL_SNAP_THRESHOLD =
            GameRules.SONIC_2.sidekickCpu().sidekickFollowSnapThreshold();
    /** Fallback used when the sidekick sprite has no typed rules resolved yet
     *  (e.g. unit tests that bypass the full game-module bootstrap). Matches the
     *  S2 placeholder so existing S2 traces/tests are unaffected. */
    private static final int DEFAULT_DESPAWN_X =
            GameRules.SONIC_2.sidekickCpu().sidekickDespawnX();
    /** {@code cmpi.w #$40,d2} distance gate (s2.asm:39359, sonic3k.asm:26804). */
    private static final int JUMP_DISTANCE_TRIGGER = 0x40;
    /** {@code cmpi.w #$20,d3} height gate (s2.asm:39366, sonic3k.asm:26812). */
    private static final int JUMP_HEIGHT_THRESHOLD = 0x20;
    /** Player_2 spawn offset from Player_1 (s2.asm:5192-5195, sonic3k.asm:8396-8399). */
    private static final int LEVEL_START_X_OFFSET = -0x20;
    private static final int LEVEL_START_Y_OFFSET = 4;
    /** {@code cmpi.w #$12C,(Tails_respawn_counter).w} (s2.asm:39431); S3K 5*60 (sonic3k.asm:26869). */
    private static final int DESPAWN_TIMEOUT = 300;
    /** {@code move.w #600,(Tails_control_counter).w} (s2.asm:39075); S3K 10*60 (sonic3k.asm:26398). */
    private static final int MANUAL_CONTROL_FRAMES = 600;
    private static final int MULTI_SIDEKICK_RESPAWN_APPROACH_ANCHOR_FRAMES = 12;
    private static final int MULTI_SIDEKICK_RESPAWN_FALLBACK_FRAMES = 64;
    /**
     * ROM {@code interact(a0)} defaults to SST slot 0 = MainCharacter
     * (s2.constants.asm:1101), whose id is {@code ObjID_Sonic} = 0x01
     * (s2.constants.asm:603). An un-ridden CPU Tails therefore dereferences
     * id 0x01 in {@code TailsCPU_CheckDespawn}'s {@code cmp.b id(a3),d0}
     * (s2.asm:39419), not "empty". The engine uses slot -1 for never-ridden,
     * so the despawn comparator substitutes this concrete default id.
     */
    private static final int ROM_DEFAULT_INTERACT_OBJECT_ID = 0x01;
    /**
     * When a once-ridden interact slot's object is deleted off-screen, ROM
     * {@code DeleteObject} zeroes the whole object RAM (s2.asm:30324-30339), so
     * {@code TailsCPU_CheckDespawn}'s {@code cmp.b id(a3),d0} (s2.asm:39419)
     * reads id 0 from the freed slot and the mismatch fires the despawn. The
     * engine collapses the freed slot to {@code -1}; the despawn comparator
     * substitutes this concrete zero (distinct from the never-ridden default
     * {@link #ROM_DEFAULT_INTERACT_OBJECT_ID} = 0x01).
     */
    private static final int ROM_DELETED_INTERACT_SLOT_ID = 0x00;
    private final int flyAnimId;
    private final int flyAscendAnimId;
    private final int flyTiredAnimId;
    private final int swimAnimId;
    private final int swimAscendAnimId;
    private final int swimTiredAnimId;
    private final int duckAnimId;
    private static final int INPUT_START = 0x20;
    private static final int DIRECTIONAL_INPUT_MASK = AbstractPlayableSprite.INPUT_UP
            | AbstractPlayableSprite.INPUT_DOWN
            | AbstractPlayableSprite.INPUT_LEFT
            | AbstractPlayableSprite.INPUT_RIGHT;
    private static final int MANUAL_HELD_MASK = AbstractPlayableSprite.INPUT_UP
            | AbstractPlayableSprite.INPUT_DOWN
            | AbstractPlayableSprite.INPUT_LEFT
            | AbstractPlayableSprite.INPUT_RIGHT
            | AbstractPlayableSprite.INPUT_JUMP;
    private static final int RESPAWN_BYPASS_MASK = AbstractPlayableSprite.INPUT_JUMP | INPUT_START;

    @com.openggf.game.ModApi
    public enum State {
        INIT,
        SPAWNING,
        APPROACHING,
        NORMAL,
        PANIC,
        MGZ_RESCUE_WAIT,       // ROM Tails_CPU_routine $12: clear Ctrl_2_logical while physics continues
        CARRY_INIT,            // ROM carry init; MGZ boss transition uses Tails_CPU_routine $14
        CARRYING,              // ROM routine 0x0E / 0x20 - per-frame carry body
        // ROM Tails_CPU_routine $10 (loc_1408A, sonic3k.asm:26993-27012). Entered
        // when a throwaway carrier Tails drops a solo Sonic at the CNZ1/MHZ1 intro
        // (SpawnLevelMainSprites loc_68D8 spawns Obj_Tails into Player_2 for
        // Player_mode==1; loc_14068 routes the landing to $10 instead of routine 6).
        // Tails flies up-and-right off-screen, then deletes its own object slot.
        CARRY_FLYOFF,
        CATCH_UP_FLIGHT,       // ROM routine 0x02 (Tails_Catch_Up_Flying, sonic3k.asm:26514)
        FLIGHT_AUTO_RECOVERY,  // ROM routine 0x04 (Tails_FlySwim_Unknown, sonic3k.asm:26574)
        DORMANT_MARKER,        // ROM routine 0x0A (locret_13FC0); AIZ1 intro waits off-screen
        // ROM Tails OBJECT routine 0x06 (death state, dispatch loc_1578E in
        // sonic3k.asm:29303). Entered the frame Player_LevelBound calls
        // Kill_Character (sonic3k.asm:21172) on the sidekick.
        DEAD_FALLING
    }

    /**
     * Why despawn was invoked. Selects between the
     * Kill_Character-equivalent flow (LEVEL_BOUNDARY) that zeroes velocities
     * and runs a one-frame death routine before warping to the despawn
     * marker, and the simpler immediate-warp paths used by off-screen
     * timeout, S2 object-id-mismatch, and explicit cleanup callers.
     */
    @com.openggf.game.ModApi
    public enum DespawnCause {
        LEVEL_BOUNDARY,
        OFF_SCREEN_TIMEOUT,
        FREED_INTERACT_SLOT,
        OBJECT_ID_MISMATCH,
        EXPLICIT
    }

    private static final int SETTLED_FRAME_THRESHOLD = 15;

    @RewindTransient(reason = "owning sidekick reference is structural and restored from the live playable graph")
    private final AbstractPlayableSprite sidekick;
    @RewindTransient(reason = "sidekick leader link is structural and persists in the live daisy-chain graph")
    private AbstractPlayableSprite leader;
    @RewindTransient(reason = "respawn strategy is structural runtime behavior selected by the live controller setup")
    private SidekickRespawnStrategy respawnStrategy;

    private State state = State.INIT;
    /** Presentation-only latch while a level-event dormant marker owns the intro. */
    private boolean initialPresentationSuppressed;
    private boolean initialPresentationWasHidden;
    private int despawnCounter;
    private int frameCounter;
    private int controlCounter;
    @RewindTransient(reason = "frame-local ownership marker is cleared before every CPU tick and on restore")
    private boolean manualInputAppliedThisTick;
    // Engine-internal approach/spawn frame counter for the multi-sidekick respawn
    // cadence. Kept SEPARATE from controlCounter, which models ROM
    // Tails_control_counter ($F702) — the manual-control timer set to 600 on P2
    // input and counted down, never incremented per frame (s2.asm:39069-39075).
    private int approachFrameCount;
    private int controller2Held;
    private int controller2Logical;
    private boolean inputUp;
    private boolean inputDown;
    private boolean inputLeft;
    private boolean inputRight;
    private boolean inputJump;
    private boolean inputJumpPress;
    private int diagnosticGeneratedPressedInput;
    private boolean jumpingFlag;
    private int minXBound = Integer.MIN_VALUE;
    private int maxXBound = Integer.MIN_VALUE;
    private int minYBound = Integer.MIN_VALUE;
    private int maxYBound = Integer.MIN_VALUE;
    /**
     * Engine mirror of ROM {@code Tails_interact_ID} (s2.constants.asm): the id
     * byte snapshotted from the live object in the sidekick's persistent
     * {@code interact(a0)} slot, refreshed each non-despawning frame by
     * {@link #refreshInteractIdSnapshot}. {@code -1} means "no snapshot taken
     * yet" (sidekick has never stood on an object), which suppresses the
     * slot-id-mismatch despawn compare until a real id is observed.
     */
    private int lastInteractObjectId = -1;
    /**
     * S3K mirror of ROM {@code Tails_CPU_interact}: word 0 of the stood-on
     * object SST, sampled by {@code sub_13EFC} during Tails CPU control
     * (docs/skdisasm/sonic3k.asm:26856-26883). This is intentionally a CPU
     * global latch rather than a live projection of the final post-collision
     * ride state.
     */
    private int diagnosticS3kInteractWord;
    private int normalFrameCount;
    private int sidekickCount = 1;
    private int deadFallingRomCpuRoutine = -1;
    // The native dead-fall dispatch owns the whole tick, including the tick
    // that writes the despawn marker and changes the object routine to control.
    // Cleared at the start of the next CPU update.
    private boolean deferredDespawnDeadFallContinuingThisFrame;
    private boolean levelStartLeaderHistoryPrefillPending;
    private boolean bootstrapPreludePlacementApplied;
    /**
     * Leader centre coordinates captured at level-load time
     * ({@link #captureLevelStartLeaderAnchor()}, invoked from
     * {@code LevelManager.spawnSidekicks} — the engine analogue of ROM
     * {@code SpawnLevelMainSprites_SpawnPlayers}, sonic3k.asm:8391-8401). ROM
     * places the CPU sidekick at {@code Player_1 - $20, +4} and prefills
     * {@code Sonic_Pos_Record_Buf} while the leader still sits at its spawn
     * position, BEFORE the first {@code LevelLoop}/{@code Obj01} physics tick
     * moves it. The engine's {@link #updateInit()} placement is deferred to the
     * sidekick controller's first tick, which on a mid-run zone entry happens
     * AFTER the leader has already moved a pixel under held input; using the
     * live leader centre there shifts the spawn anchor (and the delayed-follow
     * Pos_table prefill) by that movement. Anchoring to the captured spawn
     * coordinates reproduces the ROM placement regardless of when the controller
     * first ticks. {@link Integer#MIN_VALUE} means "not captured" — fall back to
     * the live leader centre (the historical behaviour for paths that never run
     * {@code spawnSidekicks}, e.g. focused unit tests).
     */
    private int levelStartLeaderCentreX = Integer.MIN_VALUE;
    private int levelStartLeaderCentreY = Integer.MIN_VALUE;
    /**
     * Models S3K's negative Ctrl_2_locked byte. Tails_Control skips
     * Tails_CPU_Control only when the byte is negative; positive locks still
     * call the CPU routine (sonic3k.asm:26236-26245).
     */
    private boolean controller2SignedLocked;
    private boolean nativeEndingPosePending;
    private NormalStepDiagnostics latestNormalStepDiagnostics;
    private int diagnosticCtrl2HeldLatch;
    private int diagnosticCtrl2PressedLatch;
    private int diagnosticPreObjectCtrl2Frame = -1;
    private int diagnosticPreObjectCtrl2Held;
    private int diagnosticPreObjectCtrl2Pressed;

    // =====================================================================
    // Tails-carry-Sonic support (S3K-only; null trigger = feature disabled)
    // =====================================================================
    @RewindTransient(reason = "carry trigger is level/runtime-owned behavior installed by the live game module")
    private SidekickCarryTrigger carryTrigger;
    /**
     * True only for a throwaway carrier spawned for a solo (no-sidekick) leader's
     * intro carry — ROM SpawnLevelMainSprites loc_68D8 writes Obj_Tails into the
     * Player_2 slot when Player_mode==1 at CNZ1/MHZ1 (sonic3k.asm:8222-8229). When
     * such a carrier drops its cargo on landing, ROM loc_14068 selects routine $10
     * (fly off + self-delete) instead of routine 6 (normal follow), so the engine
     * routes the release to {@link State#CARRY_FLYOFF} and removes the temporary
     * sprite once it leaves the screen. Structural (set at construction), so it is
     * not part of the rewind snapshot.
     */
    @RewindTransient(reason = "transient-carrier marker is structural, set when the throwaway intro Tails is spawned")
    private boolean transientCarrySidekick;
    /** Set once the CARRY_FLYOFF carrier has left the screen and been removed
     *  (ROM loc_140AC clears the object pointer). Comparison/test visibility only. */
    private boolean transientFlyoffDespawned;
    private boolean mgzCarryIntroAscend;
    private int mgzCarryFlapTimer;
    private boolean mgzReleasedChaseLatched;
    private short mgzReleasedChaseXAccel;
    private short mgzReleasedChaseYAccel;

    // =====================================================================
    // Tails flight/catch-up state (ROM Tails_CPU_flight_timer + steering state)
    // =====================================================================
    private int flightTimer;
    private int catchUpTargetX;
    private int catchUpTargetY;

    public SidekickCpuController(AbstractPlayableSprite sidekick) {
        this(sidekick, null);
    }

    public SidekickCpuController(AbstractPlayableSprite sidekick, AbstractPlayableSprite leader) {
        this.sidekick = sidekick;
        this.leader = leader;
        if (sidekick.getCpuController() == null) {
            sidekick.setCpuController(this);
        }
        this.respawnStrategy = createDefaultRespawnStrategy();
        this.flyAnimId = sidekick.resolveAnimationId(CanonicalAnimation.FLY);
        this.flyAscendAnimId = sidekick.resolveAnimationId(CanonicalAnimation.TAILS_FLY_ASCEND);
        this.flyTiredAnimId = sidekick.resolveAnimationId(CanonicalAnimation.TAILS_FLY_TIRED);
        this.swimAnimId = sidekick.resolveAnimationId(CanonicalAnimation.TAILS_SWIM);
        this.swimAscendAnimId = sidekick.resolveAnimationId(CanonicalAnimation.TAILS_SWIM_ASCEND);
        this.swimTiredAnimId = sidekick.resolveAnimationId(CanonicalAnimation.TAILS_SWIM_TIRED);
        this.duckAnimId = sidekick.resolveAnimationId(CanonicalAnimation.DUCK);
    }

    private SidekickRespawnStrategy createDefaultRespawnStrategy() {
        SecondaryAbility ability = sidekick.getSecondaryAbility();
        if (ability == SecondaryAbility.FLY) return new TailsRespawnStrategy(this);
        if (ability == SecondaryAbility.GLIDE) return new KnucklesRespawnStrategy(this);
        return new SonicRespawnStrategy(this);
    }

    // A mapped FLY can be a spring pose. Keep the old controller dispatch for
    // manual P2, published races (including native time attack) and both ends of a recording.
    private boolean usesAerialRecovery() {
        SecondaryAbility ability = sidekick.getSecondaryAbility();
        if (ability == SecondaryAbility.FLY || ability == SecondaryAbility.GLIDE) return true;
        if (isUnderManualControl()) return true;
        LevelManager level = sidekick.currentLevelManagerIfAvailable();
        ObjectManager objects = level != null ? level.getObjectManager() : null;
        if (objects != null && GameplayRunRouting.usesLegacyPartnerTouches(objects.getObjectServices())) return true;
        GameModule module = sidekick.currentGameModule();
        NativeTimedRun timed = module != null ? module.getGameService(NativeTimedRun.class) : null;
        return timed != null && timed.active();
    }

    boolean waitsForDeadLeader() {
        return followingDeadLeader() && !usesAerialRecovery();
    }

    private boolean followingDeadLeader() {
        if (leader == null) return false;
        if (leader.getDead()) return true;
        if (sidekickCount <= 1) return false;
        var root = getRootLeader();
        return root != null && root.getDead();
    }

    private boolean usesS3kCatchUpMarker() {
        return respawnStrategy.usesS3kCatchUpMarker(sidekick);
    }

    private SidekickCpuRules sidekickCpuRulesOrNull() {
        GameRules rules = sidekick.getGameRules();
        if (rules != null && rules.sidekickCpu() != null) {
            return rules.sidekickCpu();
        }
        return null;
    }

    private ObjectInteractionRules objectInteractionRulesOrNull() {
        GameRules rules = sidekick.getGameRules();
        if (rules != null && rules.objectInteraction() != null) {
            return rules.objectInteraction();
        }
        return null;
    }

    private CollisionRules collisionRulesOrNull() {
        GameRules rules = sidekick.getGameRules();
        if (rules != null && rules.collision() != null) {
            return rules.collision();
        }
        return null;
    }

    public void update(int frameCount) {
        updateAtLevelEpoch(resolveCpuFrameCounter(frameCount));
    }

    /** A native uncounted pass owns a real zero, even when object dispatch has advanced. */
    void updateAtLevelEpoch(int levelEpoch) {
        diagnosticPreObjectCtrl2Frame = -1;
        this.frameCounter = levelEpoch;
        deferredDespawnDeadFallContinuingThisFrame = false;
        manualInputAppliedThisTick = false;

        // Kill_Character can be reached outside Tails_Check_Screen_Boundaries
        // (for example Obj_InvisibleHurtBlockVertical's sub_1F734). In that
        // case the playable sprite has already entered object routine 6, but
        // the CPU controller did not originate the kill and still holds its
        // prior state. Adopt the native dead-object dispatch on the following
        // CPU tick so Obj02_Dead/sub_123C2 owns the fall/marker transition just
        // as it does for a boundary kill (sonic3k.asm:21172-21195,26131-26136,
        // 29277-29285; s2.asm:40736-40759).
        if (sidekick.getDead() && state != State.DEAD_FALLING) {
            int romCpuRoutine = romCpuRoutineForState(state);
            deadFallingRomCpuRoutine = romCpuRoutine >= 0 ? romCpuRoutine : 0x06;
            state = State.DEAD_FALLING;
            normalFrameCount = 0;
        }
        if (state == State.DEAD_FALLING) {
            clearInputs();
            updateDeadFalling();
            return;
        }
        if (sidekick.isDrowningPreDeath() && drownInstallsDedicatedRoutine()) {
            // S3K's drown installs routine $C (loc_15810). Tails_CPU_Control is
            // reached only from the routine-2 control path, so the drowning
            // sidekick runs no CPU step: no input, no facing write
            // (sonic3k.asm:26180-26190, 29314-29330).
            clearInputs();
            return;
        }

        if (controller2SignedLocked) {
            carryController().setParentagePending(false);
            if (nativeEndingPosePending
                    && sidekick.isObjectControlled()
                    && !sidekick.isObjectControlAllowsCpu()) {
                mirrorRawController2LogicalForEndingPose();
            }
            beginNormalStepDiagnostics("ctrl2_signed_lock_skip");
            return;
        }

        boolean releasedCarryCooldown =
                state == State.CARRYING
                        && carryTrigger != null
                        && !carryController().isCarryingMainCharacter();

        if (leader == null) {
            clearInputs();
            carryController().setParentagePending(false);
            return;
        }

        clearInputs();
        carryController().setParentagePending(false);
        var world = sidekick.currentLevelManagerIfAvailable() != null
                ? sidekick.currentLevelManagerIfAvailable().getWorldSession() : null;
        var encounter = com.openggf.game.session.WorldSessionPolicyAccess.getService(world,
                com.openggf.game.mutators.NativeCompanionControlSource.class);
        var steering = encounter != null ? encounter.inputFor(sidekick) : java.util.Optional.<com.openggf.control.PlayerInputState>empty();
        if (steering.isPresent()) {
            var input = steering.orElseThrow();
            inputUp = (input.heldMask() & AbstractPlayableSprite.INPUT_UP) != 0;
            inputDown = (input.heldMask() & AbstractPlayableSprite.INPUT_DOWN) != 0;
            inputLeft = (input.heldMask() & AbstractPlayableSprite.INPUT_LEFT) != 0;
            inputRight = (input.heldMask() & AbstractPlayableSprite.INPUT_RIGHT) != 0;
            inputJump = InputActionMasks.hasNativeAction(input.actionHeldMask());
            inputJumpPress = InputActionMasks.hasNativeAction(input.actionPressedMask());
            diagnosticCtrl2HeldLatch = input.heldMask();
            diagnosticCtrl2PressedLatch = input.pressedMask();
            beginNormalStepDiagnostics("leased_native_carry");
            return;
        }
        if (releasedCarryCooldown) {
            // The release-side logical direction remains visible through the
            // current Tails body, then the following CPU pass publishes an
            // empty Ctrl_2_logical while loc_14534 counts down.
            diagnosticCtrl2HeldLatch = 0;
            diagnosticCtrl2PressedLatch = 0;
        }
        if ((logicalController2Held() & MANUAL_HELD_MASK) != 0) {
            controlCounter = MANUAL_CONTROL_FRAMES;
        }

        // A walking partner has no equivalent of TailsCPU_Flying. Release the pad
        // and let normal movement, platforms and gravity finish the current motion.
        // A scripted jump-in still owns its rise until it hands back to physics.
        if ((state == State.NORMAL || state == State.PANIC || state == State.SPAWNING
                || (state == State.APPROACHING && respawnStrategy.approachMovementUsesPhysics()))
                && waitsForDeadLeader()) {
            // loc_13D4A (sonic3k.asm:26696-26705) cancels both fields before
            // releasing Down. Otherwise normal movement fires the charged dash.
            sidekick.setSpindash(false);
            sidekick.setSpindashCounter((short) 0);
            clearController2LogicalLatch();
            return;
        }

        switch (state) {
            case INIT                 -> updateInit();
            case SPAWNING             -> updateSpawning();
            case APPROACHING          -> updateApproaching();
            case NORMAL               -> updateNormal();
            case PANIC                -> updatePanic();
            // loc_140C6 clears the full Ctrl_2_logical word, including the
            // trace-visible held/pressed latches (sonic3k.asm:27016-27018).
            case MGZ_RESCUE_WAIT      -> clearController2LogicalLatch();
            case CARRY_INIT           -> updateCarryInit();
            case CARRYING             -> updateCarrying();
            case CARRY_FLYOFF         -> updateCarryFlyoff();
            case CATCH_UP_FLIGHT      -> updateCatchUpFlight();
            case FLIGHT_AUTO_RECOVERY -> updateFlightAutoRecovery();
            case DORMANT_MARKER       -> clearInputs();
            case DEAD_FALLING         -> updateDeadFalling();
        }
    }

    private int resolveCpuFrameCounter(int fallbackFrameCount) {
        LevelManager levelManager = sidekick.currentLevelManager();
        SidekickCpuRules rules = sidekickCpuRulesOrNull();
        if (rules != null && rules.sidekickCpuUsesLevelFrameCounter() && fallbackFrameCount > 0) {
            // ROM increments Level_frame_counter before object/player CPU slots
            // (s2.asm:5092, sonic3k.asm:7921). SpriteManager passes that
            // already-incremented cadence into the normal sprite CPU path; the
            // LevelManager copy is stored later in the engine frame and can be
            // one tick stale for Tails' $3F jump gate.
            return fallbackFrameCount;
        }
        if (rules != null && rules.sidekickCpuUsesLevelFrameCounter()
                && levelManager != null && levelManager.getFrameCounter() > 0) {
            // S3K Tails CPU reads (Level_frame_counter).w inside sprite CPU
            // handlers such as Tails_Catch_Up_Flying (sonic3k.asm:26514-26571).
            // Bootstrap paths that do not pass a sprite-frame cadence preload
            // LevelManager with the already visible ROM counter for the current
            // frame.
            return levelManager.getFrameCounter();
        }
        if (fallbackFrameCount > 0) {
            // ROM increments Level_frame_counter before object/player CPU slots
            // (s2.asm:5092, sonic3k.asm:7921). SpriteManager passes that
            // already-incremented cadence; LevelManager stores it later in the
            // engine frame and is one tick stale for Tails' $3F jump gate.
            return fallbackFrameCount;
        }
        if (levelManager != null && levelManager.getFrameCounter() > 0) {
            return levelManager.getFrameCounter();
        }
        if (levelManager != null && levelManager.getObjectManager() != null
                && levelManager.getObjectManager().getFrameCounter() > 0) {
            // Legacy object-manager update paths mirror the same cadence source
            // here when the level counter has not been initialized yet.
            return levelManager.getObjectManager().getFrameCounter();
        }
        return fallbackFrameCount;
    }

    /**
     * Returns the ROM-visible {@code Level_frame_counter} value that the S3K Tails
     * CPU gates read. ROM increments {@code Level_frame_counter} before
     * {@code Process_Sprites} (sonic3k.asm:7921-7926) and the sprite CPU gates read
     * the already-incremented low byte directly: {@code loc_13E7C} reads
     * {@code (Level_frame_counter).w & $FF} (sonic3k.asm:26800), {@code loc_13E9C}
     * reads {@code (Level_frame_counter+1).b & $3F} (sonic3k.asm:26815), and
     * {@code loc_13FFA} reads {@code (Level_frame_counter+1).b & $1F}
     * (sonic3k.asm:26958) — the {@code +1} is the odd-byte address of the word's low
     * byte, not a numeric increment.
     *
     * <p>Both counter sources now carry the post-increment value:
     * {@link #resolveCpuFrameCounter} yields the sprite cadence directly, and the
     * {@code LevelManager} copy is advanced at the loop top by
     * {@code LevelFrameStep}, as the ROM does, so neither needs an adjustment
     * here.
     */
    private int romVisibleLevelFrameCounter() {
        return frameCounter;
    }

    private int resolvePanicPhaseCounter() {
        // ROM TailsCPU_Panic reads the low byte at Level_frame_counter+1; the
        // "+1" is the 68000 byte address within the word, not a frame increment
        // (S3K loc_13F74/loc_13F94 sonic3k.asm:26907-26922; S2 TailsCPU_Panic
        // s2.asm:39476-39490).
        return romVisibleLevelFrameCounter();
    }

    public void setController2Input(int held, int logical) {
        controller2Held = held;
        controller2Logical = logical;
    }

    // loc_13830 (sonic3k.asm:26237-26247) leaves the logical pad alone under
    // a positive lock. Tails_CPU_Control (sonic3k.asm:26394-26404) samples
    // this word. Objects reading the physical controller still see raw input.
    private int logicalController2Held() {
        return sidekick.controller.retainsLockedControllerInput()
                ? sidekick.getLogicalInputState() : controller2Held;
    }

    private int logicalController2Pressed() {
        if (!sidekick.controller.retainsLockedControllerInput()) return controller2Logical;
        return sidekick.isLogicalJumpPressActive() ? AbstractPlayableSprite.INPUT_JUMP : 0;
    }

    /**
     * Returns whether the RAW player-2 controller jump button was just-pressed
     * this frame (the engine equivalent of the {@code (Ctrl_2)} press low byte).
     * <p>
     * This is the manual second-controller input fed in via
     * {@link #setController2Input(int, int)} -- NOT the AI follow-steering jump
     * the controller synthesizes for the sidekick's own movement (the equivalent
     * of {@code Ctrl_2_Logical}, which the CPU writes from the delayed leader
     * input history). In 1-player Sonic+Tails mode no second controller is
     * plugged in, so {@code (Ctrl_2)} press bits are 0 every frame.
     * <p>
     * ROM objects that gate on the raw controller word for the Sidekick -- e.g.
     * Obj7F (MCZ vine switch, s2.asm:56491 {@code move.w (Ctrl_2).w,d0}) -- must
     * read this, not the buffered CPU jump, so the vine never releases Tails on
     * the leader's replayed follow jump.
     */
    public boolean isRawController2JumpJustPressed() {
        return (controller2Logical & AbstractPlayableSprite.INPUT_JUMP) != 0;
    }

    /** Returns held bits from the raw Player-2 controller word, excluding CPU-generated input. */
    public boolean isRawController2InputHeld(int inputMask) {
        return (controller2Held & inputMask) != 0;
    }

    public void setController2SignedLocked(boolean locked) {
        controller2SignedLocked = locked;
    }

    /**
     * Queues Check_TailsEndPose's Set_PlayerEndingPose tail-call for the next
     * Player_2 control slot. The capsule/signpost object runs later in the SST
     * list, after Tails has already moved for the current frame.
     */
    public void queueNativeEndingPoseForNextPlayerSlot() {
        nativeEndingPosePending = true;
    }

    /** Cancels only an ending-pose request whose native owner has relinquished control. */
    public void cancelQueuedNativeEndingPose() {
        nativeEndingPosePending = false;
    }

    void lockController2WithScriptedLogicalInput(int heldMask, int pressedMask) {
        controller2SignedLocked = true;
        diagnosticCtrl2HeldLatch = heldMask & 0xFF;
        diagnosticCtrl2PressedLatch = pressedMask & 0xFF;
        consumePublishedController2LogicalInput();
    }

    public void clearController2LogicalLatch() {
        // ROM objects that write Ctrl_2_locked often also clear Ctrl_2_logical
        // at the same site. Keep this separate from setController2SignedLocked:
        // a signed lock by itself preserves the previous logical word.
        diagnosticCtrl2HeldLatch = 0;
        diagnosticCtrl2PressedLatch = 0;
        clearInputs();
    }

    /** ROM {@code clr.w Tails_CPU_idle_timer}: return native P2 authority to CPU immediately. */
    public void clearManualControlTimer() {
        controlCounter = 0;
        manualInputAppliedThisTick = false;
    }

    public boolean isController2SignedLocked() {
        return controller2SignedLocked;
    }

    public void mirrorRawController2LogicalForEndingPose() {
        // Check_TailsEndPose clears Ctrl_2_locked, then Player_2's next
        // Tails_Control pass copies raw Ctrl_2 into Ctrl_2_logical before
        // Set_PlayerEndingPose's object_control=$81 freezes movement
        // (docs/skdisasm/sonic3k.asm:26236-26243,182010-182079).
        diagnosticPreObjectCtrl2Frame = frameCounter;
        diagnosticPreObjectCtrl2Held = diagnosticCtrl2HeldLatch & 0xFF;
        diagnosticPreObjectCtrl2Pressed = diagnosticCtrl2PressedLatch & 0xFF;
        diagnosticCtrl2HeldLatch = controller2Held & MANUAL_HELD_MASK;
        diagnosticCtrl2PressedLatch = controller2Logical & MANUAL_HELD_MASK;
    }

    /**
     * Comparison-only trace replay diagnostic for the latest normal CPU step.
     * It is never used to drive gameplay state.
     */
    public NormalStepDiagnostics getLatestNormalStepDiagnostics() {
        return latestNormalStepDiagnostics;
    }

    public int getCurrentCpuFrameCounter() {
        return frameCounter;
    }

    /**
     * Comparison-only diagnostic mirror of ROM Tails CPU globals. These
     * accessors are intentionally read-only and are used by trace replay to
     * report CPU-state divergence before it echoes into position drift.
     */
    public int getDiagnosticControlCounter() {
        return controlCounter;
    }

    /** Returns whether Player 2 currently owns this sidekick's existing manual-control window. */
    public boolean isUnderManualControl() {
        return controlCounter != 0 || manualInputAppliedThisTick;
    }

    public int getDiagnosticRespawnCounter() {
        if (state == State.APPROACHING) {
            return respawnStrategy.diagnosticRespawnCounter(despawnCounter);
        }
        if (state == State.FLIGHT_AUTO_RECOVERY) {
            return flightTimer;
        }
        return despawnCounter;
    }

    public int getDiagnosticInteractId() {
        if (usesS3kPointerInteract()) {
            // S3K Tails_CPU_interact is a RAM word copied from a stood-on
            // object's routine pointer and cleared with object RAM
            // (docs/skdisasm/sonic3k.asm:5447,7653,26856-26883). The engine's
            // lastInteractObjectId is the S2 id-snapshot model, so S3K projects
            // the CPU-latched ROM code-pointer high word when known.
            return diagnosticS3kInteractWord & 0xFFFF;
        }
        return lastInteractObjectId;
    }

    private boolean usesS3kPointerInteract() {
        ObjectInteractionRules rules = objectInteractionRulesOrNull();
        return rules != null
                && rules.sidekickDespawnUsesRidingInstanceLoss()
                && !rules.sidekickDespawnUsesObjectIdMismatch();
    }

    private Integer currentS3kInteractWord() {
        int slot = sidekick.getInteractSlotIndex();
        LevelManager levelManager = sidekick.currentLevelManagerIfAvailable();
        if (slot >= 0 && levelManager != null && levelManager.getObjectManager() != null) {
            // sub_13EFC dereferences interact(a0) on every comparison/refresh.
            // The old Java owner may have unloaded and its SST may now contain
            // a different object with the same code-pointer high word.
            for (ObjectInstance occupant : levelManager.getObjectManager().getActiveObjects()) {
                if (occupant instanceof com.openggf.level.objects.AbstractObjectInstance object
                        && callObject(occupant, object::getSlotIndex) == slot
                        && !callObject(occupant, occupant::isDestroyed)) {
                    return occupant instanceof RomObjectCodePointerProvider provider
                            ? callObject(occupant, provider::romObjectCodePointerHighWord) & 0xFFFF
                            : null; // A live provider-less SST is unknown, never a freed slot.
                }
            }
            return 0; // Delete_Referenced_Sprite clears word zero of an empty SST.
        }
        // Synthetic/isolated contacts without a managed SST retain their existing
        // owner projection. Production assigned slots always take the live read above.
        ObjectInstance instance = sidekick.getLatchedSolidObjectInstance();
        if (instance == null || isLatchedRideSlotFreed(instance)) {
            return null;
        }
        if (instance instanceof RomObjectCodePointerProvider provider) {
            return callObject(instance, provider::romObjectCodePointerHighWord) & 0xFFFF;
        }
        return null;
    }

    /** {@code Tails_CPU_routine} value for the fly/swim carry state. */
    private static final int ROM_CPU_ROUTINE_FLY_SWIM = 0x04;

    public int getDiagnosticRomCpuRoutine() {
        if (state == State.DEAD_FALLING && deadFallingRomCpuRoutine >= 0) {
            return deadFallingRomCpuRoutine;
        }
        return romCpuRoutineForState(state);
    }

    /**
     * Whether the ROM's {@code Tails_CPU_routine} currently holds 4 -- the
     * {@code Tails_FlySwim_Unknown} entry of {@code Tails_CPU_Control_Index}
     * (docs/skdisasm/sonic3k.asm:26408-26411), the state Tails is in while a
     * carry/flight owner is driving him.
     *
     * <p>Several object routines read that word directly to decide whether
     * Player 2 participates at all, rather than testing anything about the
     * sidekick's own position or air state. It is a state of the CPU
     * controller, so it is answered here rather than re-read at each site.
     */
    public boolean isInRomFlySwimCpuRoutine() {
        return getDiagnosticRomCpuRoutine() == ROM_CPU_ROUTINE_FLY_SWIM;
    }

    public int getDiagnosticGeneratedHeldInput() {
        // Return the live Ctrl_2_logical latch, not the earlier NORMAL-step
        // sample. Later object slots can overwrite/clear the global after the
        // CPU pass (for example AIZ loc_863C0), while the detailed normal-step
        // diagnostic intentionally retains the value generated inside CPU code.
        return diagnosticCtrl2HeldLatch & 0xFF;
    }

    /**
     * Returns whether the S3K carry routine has published a non-zero generated
     * Ctrl_2_logical word for the current object pass. This is the live ROM
     * carry state used by later object owners; it is not raw controller input
     * or trace comparison data.
     */
    public boolean hasPublishedCarryInput() {
        return state == State.CARRYING
                && carryController().isCarryingMainCharacter()
                && (diagnosticCtrl2HeldLatch & MANUAL_HELD_MASK) != 0;
    }

    public int getDiagnosticGeneratedPressedInput() {
        return diagnosticCtrl2PressedLatch & 0xFF;
    }

    public int getDiagnosticNormalStepHeldInput() {
        if (diagnosticPreObjectCtrl2Frame >= 0) {
            return diagnosticPreObjectCtrl2Held;
        }
        NormalStepDiagnostics diagnostics = latestNormalStepDiagnostics;
        if (diagnostics != null && diagnostics.frameCounter() == frameCounter) {
            return diagnostics.generatedInput() & 0xFF;
        }
        return -1;
    }

    public int getDiagnosticNormalStepPressedInput() {
        if (diagnosticPreObjectCtrl2Frame >= 0) {
            return diagnosticPreObjectCtrl2Pressed;
        }
        NormalStepDiagnostics diagnostics = latestNormalStepDiagnostics;
        if (diagnostics != null && diagnostics.frameCounter() == frameCounter) {
            return diagnostics.generatedPressedInput() & 0xFF;
        }
        return -1;
    }

    public int getDiagnosticFollowHistorySlot() {
        NormalStepDiagnostics d = latestNormalStepDiagnostics;
        return d != null && d.frameCounter() == frameCounter
                ? d.followHistorySlot()
                : -1;
    }

    public int getDiagnosticJumpingFlag() {
        return jumpingFlag ? 1 : 0;
    }

    public String formatLatestNormalStepDiagnostics() {
        return SidekickNormalStepDiagnosticRecorder.format(latestNormalStepDiagnostics);
    }

    public void recordDiagnosticPostPhysics() {
        if (latestNormalStepDiagnostics != null
                && latestNormalStepDiagnostics.frameCounter() == frameCounter) {
            latestNormalStepDiagnostics = SidekickNormalStepDiagnosticRecorder.recordPostPhysics(
                    latestNormalStepDiagnostics, frameCounter, diagnosticStatusByte(), diagnosticObjectControlByte(),
                    sidekick.getXSpeed(), sidekick.getYSpeed(), sidekick.getGSpeed(), sidekick.getCentreX(),
                    (short) sidekick.getXSubpixelRaw(), sidekick.getAngle());
        }
        applyPendingNativeEndingPoseAfterPhysics();
    }

    private void applyPendingNativeEndingPoseAfterPhysics() {
        if (!nativeEndingPosePending) {
            return;
        }
        nativeEndingPosePending = false;
        controller2SignedLocked = false;
        ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
        sidekick.setControlLocked(false);
        sidekick.setSpindash(false);
        sidekick.setPushing(false);
        sidekick.setXSpeed((short) 0);
        sidekick.setYSpeed((short) 0);
        sidekick.setGSpeed((short) 0);
        int victoryAnimation = sidekick.resolveAnimationId(CanonicalAnimation.VICTORY);
        if (victoryAnimation >= 0) {
            sidekick.setAnimationId(victoryAnimation);
        }
    }

    private NormalStepDiagnostics beginNormalStepDiagnostics(String branch) {
        latestNormalStepDiagnostics = SidekickNormalStepDiagnosticRecorder.begin(
                frameCounter, state, branch, diagnosticStatusByte(), diagnosticObjectControlByte(),
                sidekick.getXSpeed(), sidekick.getYSpeed(), sidekick.getGSpeed(), sidekick.getCentreX(),
                (short) sidekick.getXSubpixelRaw(), sidekick.getAngle());
        return latestNormalStepDiagnostics;
    }

    private void finishNormalStepDiagnostics(NormalStepDiagnostics base,
                                             String branch,
                                             int followDelayFrames,
                                             int followHistorySlot,
                                             int recordedInput,
                                             int recordedStatus,
                                             int dx,
                                             int dy,
                                             boolean skipFollowSteering,
                                             int appliedFollowNudge) {
        finishNormalStepDiagnosticsWithCtrl2(base, branch,
                followDelayFrames, followHistorySlot, recordedInput, recordedStatus,
                dx, dy, diagnosticGeneratedInput(), diagnosticGeneratedPressedInput,
                skipFollowSteering, appliedFollowNudge);
    }

    private void finishNormalStepDiagnosticsWithCtrl2(NormalStepDiagnostics base,
                                                      String branch,
                                                      int followDelayFrames,
                                                      int followHistorySlot,
                                                      int recordedInput,
                                                      int recordedStatus,
                                                      int dx,
                                                      int dy,
                                                      int generatedInput,
                                                      int generatedPressedInput,
                                                      boolean skipFollowSteering,
                                                      int appliedFollowNudge) {
        diagnosticCtrl2HeldLatch = generatedInput & 0xFF;
        diagnosticCtrl2PressedLatch = generatedPressedInput & 0xFF;
        latestNormalStepDiagnostics = SidekickNormalStepDiagnosticRecorder.recordCpuResult(
                base,
                branch,
                followDelayFrames,
                followHistorySlot,
                recordedInput,
                recordedStatus,
                dx,
                dy,
                diagnosticCtrl2HeldLatch,
                diagnosticCtrl2PressedLatch,
                diagnosticStatusByte(),
                diagnosticObjectControlByte(),
                sidekick.getXSpeed(),
                sidekick.getYSpeed(),
                sidekick.getGSpeed(),
                sidekick.getCentreX(),
                (short) sidekick.getXSubpixelRaw(),
                sidekick.getAngle(),
                appliedFollowNudge,
                inputJumpPress,
                skipFollowSteering);
    }

    private int diagnosticGeneratedInput() {
        int input = 0;
        if (inputUp) input |= AbstractPlayableSprite.INPUT_UP;
        if (inputDown) input |= AbstractPlayableSprite.INPUT_DOWN;
        if (inputLeft) input |= AbstractPlayableSprite.INPUT_LEFT;
        if (inputRight) input |= AbstractPlayableSprite.INPUT_RIGHT;
        if (inputJump) input |= AbstractPlayableSprite.INPUT_JUMP;
        return input;
    }

    private int diagnosticStatusByte() {
        int status = 0;
        if (sidekick.getDirection() == Direction.LEFT) status |= AbstractPlayableSprite.STATUS_FACING_LEFT;
        if (sidekick.getAir()) status |= AbstractPlayableSprite.STATUS_IN_AIR;
        if (sidekick.getRolling()) status |= AbstractPlayableSprite.STATUS_ROLLING;
        if (sidekick.isOnObject()) status |= AbstractPlayableSprite.STATUS_ON_OBJECT;
        if (sidekick.getPushing()) status |= AbstractPlayableSprite.STATUS_PUSHING;
        if (sidekick.isInWater()) status |= AbstractPlayableSprite.STATUS_UNDERWATER;
        return status;
    }

    private int diagnosticObjectControlByte() {
        int objectControl = 0;
        if (sidekick.isObjectControlled()) objectControl |= 0x80;
        if (sidekick.isObjectControlAllowsCpu()) objectControl |= 0x40;
        if (sidekick.isObjectControlSuppressesMovement()) objectControl |= 0x01;
        return objectControl;
    }

    @com.openggf.game.ModApi
    public record NormalStepDiagnostics(
            int frameCounter,
            State state,
            String followBranch,
            int preStatus,
            int preObjectControl,
            short preXVel,
            short preYVel,
            short preGroundVel,
            short preCpuX,
            short preCpuXSubpixel,
            byte preAngle,
            int followDelayFrames,
            int followHistorySlot,
            int recordedInput,
            int recordedStatus,
            int dx,
            int dy,
            int generatedInput,
            int generatedPressedInput,
            int postCpuStatus,
            int postCpuObjectControl,
            short postCpuXVel,
            short postCpuYVel,
            short postCpuGroundVel,
            short postCpuX,
            short postCpuXSubpixel,
            byte postCpuAngle,
            int appliedFollowNudge,
            boolean inputJumpPress,
            int postPhysicsStatus,
            int postPhysicsObjectControl,
            short postPhysicsXVel,
            short postPhysicsYVel,
            short postPhysicsGroundVel,
            short postPhysicsX,
            short postPhysicsXSubpixel,
            byte postPhysicsAngle,
            boolean skipFollowSteering,
            boolean postPhysicsRecorded) {

        boolean hasCpuResult() {
            return followDelayFrames != -1 || followHistorySlot != -1 || dx != -1 || dy != -1;
        }

        NormalStepDiagnostics withCpuResult(String branch,
                                            int followDelayFrames,
                                            int followHistorySlot,
                                            int recordedInput,
                                            int recordedStatus,
                                            int dx,
                                            int dy,
                                            int generatedInput,
                                            int generatedPressedInput,
                                            int postCpuStatus,
                                            int postCpuObjectControl,
                                            short postCpuXVel,
                                            short postCpuYVel,
                                            short postCpuGroundVel,
                                            short postCpuX,
                                            short postCpuXSubpixel,
                                            byte postCpuAngle,
                                            int appliedFollowNudge,
                                            boolean inputJumpPress,
                                            boolean skipFollowSteering) {
            return new NormalStepDiagnostics(frameCounter, state, branch,
                    preStatus, preObjectControl, preXVel, preYVel, preGroundVel,
                    preCpuX, preCpuXSubpixel, preAngle,
                    followDelayFrames, followHistorySlot,
                    recordedInput, recordedStatus,
                    dx, dy, generatedInput, generatedPressedInput,
                    postCpuStatus, postCpuObjectControl, postCpuXVel, postCpuYVel, postCpuGroundVel,
                    postCpuX, postCpuXSubpixel, postCpuAngle, appliedFollowNudge,
                    inputJumpPress,
                    postPhysicsStatus, postPhysicsObjectControl, postPhysicsXVel, postPhysicsYVel,
                    postPhysicsGroundVel, postPhysicsX, postPhysicsXSubpixel, postPhysicsAngle,
                    skipFollowSteering, postPhysicsRecorded);
        }

        NormalStepDiagnostics withPostPhysics(int postPhysicsStatus,
                                              int postPhysicsObjectControl,
                                              short postPhysicsXVel,
                                              short postPhysicsYVel,
                                              short postPhysicsGroundVel,
                                              short postPhysicsX,
                                              short postPhysicsXSubpixel,
                                              byte postPhysicsAngle) {
            return new NormalStepDiagnostics(frameCounter, state, followBranch,
                    preStatus, preObjectControl, preXVel, preYVel, preGroundVel,
                    preCpuX, preCpuXSubpixel, preAngle,
                    followDelayFrames, followHistorySlot,
                    recordedInput, recordedStatus,
                    dx, dy, generatedInput, generatedPressedInput,
                    postCpuStatus, postCpuObjectControl, postCpuXVel, postCpuYVel, postCpuGroundVel,
                    postCpuX, postCpuXSubpixel, postCpuAngle, appliedFollowNudge,
                    inputJumpPress,
                    postPhysicsStatus, postPhysicsObjectControl, postPhysicsXVel, postPhysicsYVel,
                    postPhysicsGroundVel, postPhysicsX, postPhysicsXSubpixel, postPhysicsAngle,
                    skipFollowSteering, true);
        }
    }

    private void updateInit() {
        // S3K Tails-carry hook (null trigger = no-op, keeps S1/S2 behaviour).
        if (carryTrigger != null && leader != null) {
            LevelManager lm = sidekick.currentLevelManager();
            if (lm != null) {
                int zone = lm.getCurrentZone();
                int act = lm.getCurrentAct();
                PlayerCharacter pc = resolvePlayerCharacter();
                if (carryTrigger.shouldEnterCarry(zone, act, pc)
                        && (!(carryTrigger instanceof com.openggf.game.internal.ScriptedCarryAdmission admission)
                            || admission.admitsScriptedCarrier(sidekick, leader))
                        && carryTrigger.isLeaderAtIntroPosition(leader)) {
                    // ROM loc_13A10 (sonic3k.asm:26454) for CNZ act 0:
                    //   move.w #$C,(Tails_CPU_routine).w
                    //   rts
                    // The INIT handler sets routine=0x0C and RETURNS. It does
                    // NOT fall through into loc_13FC2 (the 0x0C body). That
                    // body (which writes x_vel=$100) only runs on the NEXT
                    // tick. The same-frame fall-through that DOES exist is
                    // 0x0C -> 0x0E (loc_13FC2 -> loc_13FFA, no rts at the
                    // end of loc_13FC2); see updateCarryInit() which mirrors
                    // that fall-through by calling updateCarrying() directly.
                    carryTrigger.applyInitialPlacement(sidekick, leader);
                    // CNZ loc_13A5A sets status=$02 before returning
                    // (sonic3k.asm:26450-26455). The 0x0C body waits until
                    // the next CPU tick, but the current Tails object tick
                    // still runs airborne movement with its +$38 gravity.
                    sidekick.setAir(true);
                    sidekick.setXSpeed((short) 0);
                    sidekick.setYSpeed((short) 0);
                    sidekick.setGSpeed((short) 0);
                    state = State.CARRY_INIT;
                    return;
                }
            }
        }

        if (shouldEnterLevelEventDormantMarker()) {
            // Keep the presentation decision at the same ROM owner boundary as
            // the gameplay marker. A level rebind can clear the setup-only
            // hidden latch before this first routine-0 dispatch; loc_13A10
            // (sonic3k.asm:26429-26437) still suppresses Player_2 before
            // object_control=$83 parks her at the dormant sentinel.
            suppressInitialLevelEventPresentationIfNeeded();
            // ROM Tails_Init (sonic3k.asm:26141-26196) plus the loc_13A10
            // dormant-marker block (sonic3k.asm:26429-26437) run inside one
            // ROM tick: SpawnLevelMainSprites installs the Tails object,
            // Tails_Init seeds default fields, then Tails_Control dispatches
            // Tails_CPU_Control with routine 0, which calls sub_13ECA and
            // overwrites Tails_CPU_routine with $A, all in the same tick, so
            // the placement and the marker are applied together here.
            initializeLevelStartSidekickPlacementIfNeeded();
            applyLevelEventDormantMarker();
            return;
        }

        // Setup can precede the checkpoint bind. The live routine-0 decision
        // above owns whether loc_13A10 enters the dormant intro; its starpost
        // branch bypasses that intro (sonic3k.asm:26429-26437,26498-26511).
        // Retire only our setup suppression when that branch is no longer
        // admitted, retaining the caller's original hidden state.
        restoreInitialLevelEventPresentation();

        if (preservesAssembledSpawnState()) {
            // The game-owned routine-zero branch skips placement, kinematic,
            // and object-control writes. Initial Process_Sprites already owns
            // player placement and history; this branch only enters normal CPU
            // follow and clears its flight timer, without same-tick steering.
            state = State.NORMAL;
            flightTimer = 0;
            return;
        }

        initializeLevelStartSidekickPlacementIfNeeded();
        state = State.NORMAL;
        // Routine 0 sets up and returns; the follow routine first runs on the
        // next pass. S2 TailsCPU_Init ends in rts (s2.asm:39094-39103) behind
        // the TailsCPU_States dispatch (s2.asm:39078-39088); every S3K loc_13A10
        // path ends in rts (sonic3k.asm:26429-26511).
    }

    private boolean preservesAssembledSpawnState() {
        GameModule module = sidekick.currentGameModule();
        LevelManager level = sidekick.currentLevelManager();
        if (module == null || level == null) return false;
        var policy = module.getGameService(
                com.openggf.game.internal.SidekickCpuInitializationPolicy.class);
        if (policy == null) return false;
        var checkpoint = level.getCheckpointState();
        return policy.preservesSpawnState(level.getCurrentZone(), level.getCurrentAct(),
                checkpoint == null ? 0 : checkpoint.getStarPostActivationMark());
    }

    private void initializeLevelStartSidekickPlacement() {
        // Default updateInit path: keep the legacy "fill with current Sonic
        // centre" behaviour. Native title-card prelude paths that have already
        // reproduced the ROM Pos_table pre-fill go through
        // applyLevelStartSidekickPlacementForBootstrap() first.
        applyLevelStartSidekickPlacement(false, false);
    }

    /**
     * Level-start-ownership-aware variant of
     * {@link #initializeLevelStartSidekickPlacement()}. Production level
     * assembly can adopt an already-established ROM Pos_table prefill through
     * {@link #adoptLevelStartLeaderHistoryPrefill()}, while trace bootstrap can
     * establish its own prefill through
     * {@link #applyLevelStartSidekickPlacementForBootstrap()}. The next INIT
     * must not overwrite either owner's ring; ordinary paths retain the legacy
     * reset.
     */
    private void initializeLevelStartSidekickPlacementIfNeeded() {
        if (sidekickCount > 1 && leader.isCpuControlled()) {
            // Only the first follower has a native placement and prefill.
            // Applying the spawn offset to each successive CPU leader can
            // put the tail left of zero, which the unsigned level bounds
            // then clamp to the far end of the new act. Use the same spawn
            // anchor for the whole team, keeping the chain for normal play.
            var main = getRootLeader();
            resetLevelStartFollower(
                    levelStartLeaderCentreX != Integer.MIN_VALUE ? levelStartLeaderCentreX : main.getCentreX(),
                    levelStartLeaderCentreY != Integer.MIN_VALUE ? levelStartLeaderCentreY : main.getCentreY());
            leader.resetPositionAndStatTableHistory();
        } else if (levelStartLeaderHistoryPrefillPending) {
            levelStartLeaderHistoryPrefillPending = false;
            applyLevelStartSidekickPlacement(false, true);
        } else if (bootstrapPreludePlacementApplied) {
            applyLevelStartSidekickPlacementSkipPrefill();
        } else {
            applyLevelStartSidekickPlacement(false, false);
        }
    }

    /**
     * Public bootstrap entry point used by S2 trace-replay setup (before the
     * title-card prelude runs). Establishes the ROM-accurate Pos_table
     * pre-fill on the leader and re-anchors each sidekick before the
     * sidekick-only prelude begins ticking, so the prelude's first
     * leader-record write goes to slot 0 of the freshly seeded ring rather
     * than overwriting the pre-fill from the inside of {@code updateInit}.
     */
    public void applyLevelStartSidekickPlacementForBootstrap() {
        applyLevelStartSidekickPlacement(true, false);
    }

    private void applyLevelStartSidekickPlacement(
            boolean useRomAccuratePrefill, boolean preserveExistingLeaderPrefill) {
        // S2 InitPlayers (s2.asm:5192-5195) and S3K SpawnLevelMainSprites
        // (s3.asm:6370-6373, sonic3k.asm:8396-8399) place Player_2 with centre
        // coordinates at Player_1 - $20 X, +4 Y. The engine's level-load
        // reanchor path uses sprite top-left coordinates, so correct the first
        // native CPU tick before follow AI reads the sidekick position.
        //
        // ROM runs this placement inside SpawnLevelMainSprites at level-load,
        // while the leader is still at its spawn position, BEFORE the first
        // LevelLoop physics tick moves it. The engine defers this to the
        // sidekick controller's first updateInit tick, which on a mid-run zone
        // entry can land AFTER the leader has already moved a pixel under held
        // input — so anchor to the leader's captured spawn centre when
        // available rather than the live (already-moved) centre.
        int anchorX = levelStartLeaderCentreX != Integer.MIN_VALUE
                ? levelStartLeaderCentreX
                : leader.getCentreX();
        int anchorY = levelStartLeaderCentreY != Integer.MIN_VALUE
                ? levelStartLeaderCentreY
                : leader.getCentreY();
        resetLevelStartFollower(anchorX, anchorY);
        // Preserve zone-event-set in-air state. S3K MGZ1 / HCZ1 / LRZ1
        // set status_InAir on the sidekick during applyZonePlayerState
        // (ROM sonic3k.asm:8164-8237 mirrors loc_6886 / loc_68A6 setting
        // Status_InAir on Player_2). Resetting to false here would
        // override the falling-intro state before physics applies the
        // first gravity tick. Leave the air state as set by level load.

        if (useRomAccuratePrefill) {
            // ROM Obj01_Init (s2.asm:36201-36217, sonic3k.asm:21972-21976)
            // temporarily applies the same Tails-spawn offset to Sonic's centre,
            // fills Sonic_Pos_Record_Buf 64 times via Sonic_RecordPos, then
            // restores Sonic's centre. The result is a pre-fill ring containing
            // the sidekick's spawn position rather than Sonic's actual spawn —
            // so the first ~16 frames of TailsCPU_Normal read targetX =
            // Tails' own x_pos (dx = 0, no follow acceleration). The S2
            // trace-replay bootstrap uses this branch so the prelude's first
            // 16 leader-record writes layer on top of the sidekick-offset
            // pre-fill rather than the live Sonic centre.
            //
            // This branch synthesizes the ROM-accurate prefill when trace
            // bootstrap explicitly requests it. Ordinary production assembly
            // and standalone metadata repositioning create the equivalent
            // prefill through LevelManager; their exact-leader ownership token
            // instead selects preserveExistingLeaderPrefill=true.
            leader.prefillPositionHistoryWithCentre(
                    (short) (anchorX + LEVEL_START_X_OFFSET),
                    (short) (anchorY + LEVEL_START_Y_OFFSET));
        } else if (!preserveExistingLeaderPrefill && !transientCarrySidekick) {
            // A temporary carrier joins after Sonic_Init_Continued
            // (sonic3k.asm:21972-21977) filled the ring. Keep it and the
            // first live sample even when the carrier missed the prefill token.
            // The ROM CPU routine reads Sonic's delayed position buffer
            // (S2 s2.asm:38808-38815, S3K sonic3k.asm:26604-26605).
            // Trace/bootstrap level placement can move the leader after sprite
            // construction, so seed the engine's native buffer before the first
            // follow read instead of reading trace sidekick state back in.
            leader.resetPositionHistory();
        }
        bootstrapPreludePlacementApplied = true;
    }

    /**
     * Lighter-weight placement refresh used when the bootstrap path has
     * already populated the leader's Pos_table pre-fill. Re-anchors a
     * regular follower and clears transient CPU counters
     * WITHOUT touching the leader's Pos_table — the bootstrap pre-fill plus
     * the prelude's per-frame Sonic_RecordPos writes are the authoritative
     * source for the ring at this point.
     */
    private void applyLevelStartSidekickPlacementSkipPrefill() {
        resetLevelStartFollower(leader.getCentreX(), leader.getCentreY());
        sidekick.setAir(false);
    }

    private void resetLevelStartFollower(int anchorX, int anchorY) {
        // loc_68D8 (sonic3k.asm:8222-8229) already placed the temporary
        // carrier at the leader. If pickup is bypassed, loc_13AF4
        // (sonic3k.asm:26498-26511) resets motion without moving either actor.
        if (!transientCarrySidekick) {
            sidekick.setCentreXPreserveSubpixel((short) (anchorX + LEVEL_START_X_OFFSET));
            sidekick.setCentreYPreserveSubpixel((short) (anchorY + LEVEL_START_Y_OFFSET));
        }

        controlCounter = 0;

        approachFrameCount = 0;
        despawnCounter = 0;
        normalFrameCount = 0;
        jumpingFlag = false;
        lastInteractObjectId = -1; // ROM Tails_interact_ID unset until next UpdateObjInteract
        diagnosticS3kInteractWord = 0;
        sidekick.setControlLocked(false);
        ObjectControlState.none().applyTo(sidekick);
        sidekick.setXSpeed((short) 0);
        sidekick.setYSpeed((short) 0);
        sidekick.setGSpeed((short) 0);
    }

    private boolean shouldEnterLevelEventDormantMarker() {
        // The level-event provider owns the ROM's Current_zone_and_act and
        // Tails_CPU_star_post_flag decision. Do not pre-filter it through the
        // sidekick physics rules: those rules describe later catch-up/respawn
        // behavior and can be stale during a live level rebind even though the
        // already-created Player_2 object still has a valid provider branch.
        // ROM loc_13A10 (sonic3k.asm:26429-26437): when Tails_CPU_Control runs
        // with routine=0 (uninitialized Tails) and Current_zone_and_act=0
        // (AIZ Act 1), the special AIZ1 dormant-marker branch fires
        // unconditionally — call sub_13ECA (write x_pos=$7F00/y_pos=0), set
        // Tails_CPU_routine=$A, object_control=$83. The Last_star_post_hit
        // Tails_CPU_star_post_flag test (sonic3k.asm:26430-26431) diverts to
        // loc_13AF4 instead. ROM does not gate on Level_started_flag here.
        LevelEventProvider provider = levelEventProvider();
        return provider != null && provider.shouldEnterSidekickDormantMarker(sidekick);
    }

    private void applyLevelEventDormantMarker() {
        // ROM loc_13A10 (sonic3k.asm:26429-26437) special-cases
        // Current_zone_and_act=0: call sub_13ECA, then overwrite
        // Tails_CPU_routine with $0A and object_control with $83.
        state = State.DORMANT_MARKER;
        despawnCounter = 0;
        controlCounter = 0;
        approachFrameCount = 0;
        flightTimer = 0;
        normalFrameCount = 0;
        jumpingFlag = false;
        sidekick.setAir(true);
        sidekick.setCentreXPreserveSubpixel(resolveDespawnX());
        sidekick.setCentreYPreserveSubpixel((short) 0);
        sidekick.setDoubleJumpFlag(0);
        sidekick.setControlLocked(true);
        ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
        // loc_13A10 writes object_control=$83 after sub_13ECA without writing
        // anim or mapping_frame. Bit 1 then skips Animate_Tails, retaining the
        // zeroed fresh-slot display state until the later routine-2 catch-up
        // trigger (sonic3k.asm:26429-26437,26297-26312).
        sidekick.setForcedAnimationId(-1);
        sidekick.setAnimationId(0);
        sidekick.setMappingFrame(0);
        sidekick.setObjectMappingFrameControl(true);
        lastInteractObjectId = -1; // ROM Tails_interact_ID unset until next UpdateObjInteract
        diagnosticS3kInteractWord = 0;
    }

    /**
     * Suppresses only the setup presentation for a sidekick whose level-event
     * provider owns a dormant-marker intro. The first ordinary CPU dispatch
     * still owns the gameplay marker itself (sonic3k.asm:26429-26437).
     */
    public void suppressInitialLevelEventPresentationIfNeeded() {
        if (initialPresentationSuppressed || !shouldEnterLevelEventDormantMarker()) {
            return;
        }
        initialPresentationWasHidden = sidekick.isHidden();
        initialPresentationSuppressed = true;
        sidekick.setHidden(true);
    }

    /**
     * Applies the AIZ1 level-event dormant marker during level bootstrap, before
     * visual trace playback can render skipped pre-LevelLoop frames.
     */
    public void applyLevelEventDormantMarkerForBootstrap() {
        initializeLevelStartSidekickPlacementIfNeeded();
        applyLevelEventDormantMarker();
    }

    /**
     * Returns true during a deferred-despawn dead-fall dispatch, including
     * the marker write on its final tick. The S2 {@code Obj02_Dead}
     * (docs/s2disasm/s2.asm:40736-40742) executes
     * {@code jsr (ObjectMoveAndFall).l} but does NOT call
     * {@code Tails_DoLevelCollision} — Tails simply falls without colliding
     * with terrain or moving solids. The kill frame itself (frame N) runs
     * through ROM {@code Obj02_MdAir} (s2.asm:39606-39621) which DOES call
     * {@code Tails_DoLevelCollision} as its final step, so it stays in the
     * engine's post-kill collision pass.
     */
    public boolean isDeferredDespawnDeadFallContinuingThisFrame() {
        return deferredDespawnDeadFallContinuingThisFrame;
    }

    public boolean deadFallBypassesScreenYWrapValue() {
        SidekickCpuRules rules = sidekickCpuRulesOrNull();
        // S3K loc_157C8 (sonic3k.asm:29323-29327) still runs after sub_123C2
        // changes routine to $02. The mask belongs to the next Tails_Control
        // dispatch, loc_1388C (sonic3k.asm:26272-26276).
        return rules != null && rules.sidekickDeathUsesDeferredDespawn()
                && (sidekick.getDead() || deferredDespawnDeadFallContinuingThisFrame);
    }

    /**
     * S2 can also enter Tails' routine-6 dead fall through generic damage /
     * crush paths that set the sprite's {@code dead} flag without routing the
     * CPU controller through {@link State#DEAD_FALLING}. ROM still dispatches
     * those frames through {@code Obj02_Dead}: when
     * {@code y_pos > Tails_Max_Y_pos + $100}, it branches to
     * {@code TailsCPU_Despawn} before the same frame's
     * {@code ObjectMoveAndFall} (s2.asm:40736-40759, 39043-39052).
     */
    public boolean applyDeferredGenericDeadDespawnIfCrossed() {
        SidekickCpuRules rules = sidekickCpuRulesOrNull();
        if (rules == null || !rules.sidekickDeathUsesDeferredDespawn() || !sidekick.getDead()) {
            return false;
        }
        int killPlane = getMaxYBound(Integer.MIN_VALUE);
        if (killPlane == Integer.MIN_VALUE || sidekick.getCentreY() <= killPlane + 0x100) {
            return false;
        }
        deferredDespawnDeadFallContinuingThisFrame = true;
        short oldXSpeed = sidekick.getXSpeed();
        short oldYSpeed = sidekick.getYSpeed();
        applyDespawnMarker();
        sidekick.move(oldXSpeed, oldYSpeed);
        sidekick.setYSpeed((short) (oldYSpeed + 0x38));
        return true;
    }

    /**
     * Per-game snap threshold for the follow-AI input override in updateNormal().
     *
     * <p>Read from the sidekick's typed CPU rules (ROM parity). Falls back
     * to the S2 default (0x10) when no rules are resolved yet - this only
     * happens in unit tests that construct a standalone {@code AbstractPlayableSprite}
     * without a game module, and those tests assert the existing S2 threshold.
     */
    private int resolveFollowSnapThreshold() {
        SidekickCpuRules rules = sidekickCpuRulesOrNull();
        if (rules == null) {
            return DEFAULT_HORIZONTAL_SNAP_THRESHOLD;
        }
        return rules.sidekickFollowSnapThreshold();
    }

    /**
     * Per-game off-screen marker X-position written by {@link #triggerDespawn()}.
     *
     * <p>Read from the sidekick's typed CPU rules (ROM parity). Falls back
     * to the S2 placeholder ({@code 0x4000}) when no rules are resolved
     * yet — this only happens in unit tests that construct a standalone
     * {@code AbstractPlayableSprite} without a game module, and those tests
     * assert the existing S2 placeholder value.
     */
    private short resolveDespawnX() {
        SidekickCpuRules rules = sidekickCpuRulesOrNull();
        if (rules == null) {
            return (short) DEFAULT_DESPAWN_X;
        }
        return (short) rules.sidekickDespawnX();
    }

    /**
     * Whether the sidekick CPU post-kill flow defers the despawn warp until
     * the body falls below the death-routine marker threshold.
     *
     * <p>Read from the sidekick's typed CPU rules (ROM parity). Falls
     * back to {@code false} (immediate-warp semantics) when no rules are
     * resolved. This matches the historical engine behaviour and
     * the existing unit-test assertions in
     * {@code TestSidekickCpuDespawnParity}, which were calibrated against
     * the immediate-warp baseline.
     */
    private boolean resolveSidekickDeathUsesDeferredDespawn() {
        SidekickCpuRules rules = sidekickCpuRulesOrNull();
        if (rules == null) {
            return false;
        }
        return rules.sidekickDeathUsesDeferredDespawn();
    }

    private PlayerCharacter resolvePlayerCharacter() {
        GameModule gameModule = sidekick.currentGameModule();
        if (gameModule != null) {
            LevelEventProvider lep = gameModule.getLevelEventProvider();
            if (lep instanceof AbstractLevelEventManager alem) {
                return alem.getPlayerCharacter();
            }
        }
        return PlayerCharacter.SONIC_AND_TAILS;
    }

    private void updateSpawning() {
        // S2 TailsCPU_Spawning only tests the raw/manual Ctrl_2 logical button
        // word and does not synthesize follow input (docs/s2disasm/s2.asm:
        // 39103-39130). The generated Ctrl_2 trace view therefore returns to
        // manual input on the first routine-2 frame after TailsCPU_Despawn.
        diagnosticCtrl2HeldLatch = controller2Held & MANUAL_HELD_MASK;
        diagnosticCtrl2PressedLatch = controller2Logical & MANUAL_HELD_MASK;

        // Multi-sidekick respawn keeps the daisy-chain cadence: a lower sidekick
        // waits for its direct leader to become a usable anchor before entering.
        // If that leader never becomes usable, the timeout path falls back to the
        // effective leader so the chain cannot deadlock.
        AbstractPlayableSprite target = resolveRespawnStartTarget();
        if (target == null || target.getDead()) {
            if (target == null) {
                approachFrameCount++;
            }
            return;
        }
        if ((controller2Logical & RESPAWN_BYPASS_MASK) != 0) {
            respawnToApproaching(target);
            return;
        }
        if ((frameCounter & 0x3F) != 0) {
            return;
        }
        // Per-game grounded-leader gate: S2 TailsCPU_Spawning checks for
        // grounded / not in water / not roll-jumping (s2.asm:38751-38762);
        // S3K Tails_Catch_Up_Flying does NOT (sonic3k.asm:26514-26526) —
        // it only honours the 64-frame gate, leader.object_control bit 7,
        // and leader.Status_Super. Without gating, CNZ's catch-up handover
        // never fires because Sonic stays airborne after the carry release
        // and the engine's SPAWNING state would block forever.
        SidekickCpuRules rules = sidekickCpuRulesOrNull();
        boolean strictGate = rules == null || rules.sidekickSpawningRequiresGroundedLeader();
        if (target.isObjectControlled() || (strictGate && target.isObjectControlSuppressesMovement())) {
            return;
        }
        if (strictGate) {
            if (target.getAir() || target.getRollingJump() || target.isInWater() || target.isPreventTailsRespawn()) {
                return;
            }
        }
        respawnToApproaching(target);
    }

    private AbstractPlayableSprite resolveRespawnStartTarget() {
        if (sidekickCount <= 1 || leader == null || !leader.isCpuControlled()) {
            return getEffectiveLeader();
        }
        SidekickCpuController leaderController = leader.getCpuController();
        if (leaderController == null) {
            return leader;
        }
        if (isUsableRespawnAnchor(leaderController)) {
            return leader;
        }
        if (leaderController.state == State.APPROACHING) {
            return null;
        }
        if (approachFrameCount >= MULTI_SIDEKICK_RESPAWN_FALLBACK_FRAMES) {
            return getEffectiveLeader();
        }
        return null;
    }

    private static boolean isUsableRespawnAnchor(SidekickCpuController leaderController) {
        return leaderController.isSettled()
                || (leaderController.state == State.APPROACHING
                && leaderController.approachFrameCount >= MULTI_SIDEKICK_RESPAWN_APPROACH_ANCHOR_FRAMES);
    }

    private void respawnToApproaching(AbstractPlayableSprite target) {
        boolean started = respawnStrategy.beginApproach(sidekick, target);
        if (!started) {
            return; // Strategy can't start — stay in SPAWNING
        }
        clearRespawnEntryAnimationState();
        state = State.APPROACHING;
        controlCounter = 0;
        approachFrameCount = 0;
        despawnCounter = 0;
        normalFrameCount = 0;
        // S2 TailsCPU_Respawn writes routine/target words without clearing Tails_CPU_jumping.
        syncApproachTargetDiagnostics();
    }

    private void syncApproachTargetDiagnostics() {
        catchUpTargetX = respawnStrategy.diagnosticTargetX(catchUpTargetX & 0xFFFF) & 0xFFFF;
        catchUpTargetY = respawnStrategy.diagnosticTargetY(catchUpTargetY & 0xFFFF) & 0xFFFF;
    }

    /**
     * Engine extension: true while a walk-in sidekick is jumping in because it
     * found no terrain floor ({@link SonicRespawnStrategy}). The sidekick takes
     * no damage until it lands.
     */
    boolean isRespawnEntryDamageImmune() {
        return state == State.APPROACHING
                && respawnStrategy instanceof SonicRespawnStrategy walkIn
                && walkIn.isJumpingIn();
    }

    /** A jump-in that found nothing to land on waits off screen for the next attempt. */
    void returnFailedJumpInToSpawning() {
        applyDespawnMarker();
    }

    void returnApproachToSpawningAfterFlyingTimeout() {
        state = State.SPAWNING;
        controlCounter = 0;
        approachFrameCount = 0;
        despawnCounter = 0;
        normalFrameCount = 0;
    }

    // TailsCPU_Flying (s2.asm:39142-39159) and TailsCPU_CheckDespawn
    // (s2.asm:39409-39439) share Tails_respawn_counter. Keep its value
    // here with the other CPU words that survive a rewind.
    int approachDespawnCounter() {
        return despawnCounter;
    }

    void resetDespawnCounter() {
        despawnCounter = 0;
    }

    int incrementDespawnCounter() {
        return ++despawnCounter;
    }

    void setApproachTarget(int targetX, int targetY) {
        catchUpTargetX = targetX & 0xFFFF;
        catchUpTargetY = targetY & 0xFFFF;
    }

    int approachTargetX() {
        return catchUpTargetX & 0xFFFF;
    }

    int approachTargetY() {
        return catchUpTargetY & 0xFFFF;
    }

    // loc_13D34 (sonic3k.asm:26680-26688) and loc_1BC68 (s2.asm:39238-39245)
    // take the leader's current path and art priority when flight releases
    // control. For a glide or jump entry this is the start of the fall,
    // before either foot tests the floor, not the landing.
    static void inheritRespawnPlane(AbstractPlayableSprite sidekick, AbstractPlayableSprite leader) {
        sidekick.setTopSolidBit(leader.getTopSolidBit());
        sidekick.setLrbSolidBit(leader.getLrbSolidBit());
        sidekick.setHighPriority(leader.isHighPriority());
    }

    private void updateApproaching() {
        approachFrameCount++;

        if (!respawnStrategy.handlesApproachDespawn() && checkDespawn()) {
            return;
        }

        AbstractPlayableSprite effectiveLeader = resolveApproachLeader();
        if (effectiveLeader == null) {
            return;
        }
        int previousCentreX = sidekick.getCentreX();
        boolean approachComplete = respawnStrategy.updateApproaching(sidekick, effectiveLeader, frameCounter);
        AbstractPlayableSprite completionLeader = effectiveLeader;
        if (!approachComplete && respawnStrategy.approachMovementUsesPhysics()) {
            AbstractPlayableSprite mainLeader = getRootLeader();
            if (mainLeader != null
                    && mainLeader != effectiveLeader
                    && crossedOrReachedMainLeaderDuringApproach(previousCentreX, mainLeader)) {
                approachComplete = true;
                completionLeader = mainLeader;
            }
        }
        syncApproachTargetDiagnostics();
        if (approachComplete) {
            respawnStrategy.onApproachComplete(sidekick, completionLeader);
            clearRespawnAnimationState();
            sidekick.setForcedAnimationId(-1);
            sidekick.setControlLocked(false);
            ObjectControlState.none().applyTo(sidekick);
            sidekick.setXSpeed((short) 0);
            sidekick.setYSpeed((short) 0);
            sidekick.setGSpeed((short) 0);
            sidekick.setMoveLockTimer(0);
            sidekick.setHurt(false);
            sidekick.setAir(true);
            state = State.NORMAL;
            controlCounter = 0;
            approachFrameCount = 0;
            normalFrameCount = 0;
            despawnCounter = Math.max(0, respawnStrategy.consumeApproachDespawnCarryFrames());
        }
    }

    AbstractPlayableSprite getRootLeader() {
        AbstractPlayableSprite current = leader;
        AbstractPlayableSprite root = null;
        int maxSteps = sidekickCount + 1;
        while (current != null && maxSteps-- > 0) {
            root = current;
            if (!current.isCpuControlled()) {
                return current;
            }
            SidekickCpuController ctrl = current.getCpuController();
            if (ctrl == null) {
                return current;
            }
            current = ctrl.getLeader();
        }
        return root;
    }

    private AbstractPlayableSprite resolveActiveFollowLeader() {
        if (sidekickCount > 1 && leader != null && leader.isCpuControlled()) {
            SidekickCpuController leaderController = leader.getCpuController();
            if (leaderController == null || leaderController.hasWarmNormalFollowHistory()) {
                return leader;
            }
        }
        return getEffectiveLeader();
    }

    private boolean hasWarmNormalFollowHistory() {
        return state == State.NORMAL && normalFrameCount >= ROM_FOLLOW_DELAY_FRAMES;
    }

    private AbstractPlayableSprite resolveApproachLeader() {
        return respawnStrategy.approachMovementUsesPhysics()
                ? getEffectiveLeader()
                : resolveActiveFollowLeader();
    }

    private boolean crossedOrReachedMainLeaderDuringApproach(int previousCentreX, AbstractPlayableSprite mainLeader) {
        if (sidekickCount <= 1 || leader == null || !leader.isCpuControlled()) {
            return false;
        }
        int mainX = mainLeader.getCentreX();
        int previousDx = previousCentreX - mainX;
        int currentDx = sidekick.getCentreX() - mainX;
        return Math.abs(currentDx) <= 32
                || previousDx == 0
                || currentDx == 0
                || (previousDx < 0 && currentDx > 0)
                || (previousDx > 0 && currentDx < 0);
    }

    private void clearRespawnEntryAnimationState() {
        // Knuckles' strategy publishes the first glide mapping during beginApproach.
        if (!(respawnStrategy instanceof KnucklesRespawnStrategy)) {
            sidekick.setObjectMappingFrameControl(false);
        }
        sidekick.clearDrowningDeathState();
    }

    private void clearRespawnAnimationState() {
        sidekick.setObjectMappingFrameControl(false);
        sidekick.clearDrowningDeathState();
    }

    /**
     * ROM CPU routine 6, the ground follow routine: S2 {@code TailsCPU_Normal}
     * (s2.asm:39260-39391) and S3K {@code loc_13D4A}/{@code loc_13D78}
     * (sonic3k.asm:26696-26838). The engine reads the leader's delayed
     * {@code Pos_table}/{@code Stat_table} entry through the leader's history
     * ring and writes the resulting {@code Ctrl_2_logical} word as this
     * controller's input booleans.
     */
    private void updateNormal() {
        normalFrameCount++;
        NormalStepDiagnostics diagnostics = beginNormalStepDiagnostics("entry");

        if (leader.getDead()) {
            // TailsCPU_Normal (s2.asm:39261-39262) tests
            // cmpi.b #6,(MainCharacter+routine).w with an unsigned blo; S3K
            // loc_13D4A (sonic3k.asm:26697-26698) uses the same test. Only routine >= 6 (dead)
            // takes the flight branch; the hurt routine (4) keeps following.
            flightTimer = 0;
            SidekickCpuRules sidekickRules = sidekickCpuRulesOrNull();
            if (respawnStrategy instanceof TailsRespawnStrategy tailsStrategy
                    && (sidekickRules == null || !sidekickRules.sidekickRespawnEntersCatchUpFlight())) {
                // S2 routine 4 is TailsCPU_Flying (s2.asm:39264-39270).
                tailsStrategy.beginDeadLeaderFlight(sidekick, leader);
                state = State.APPROACHING;
                controlCounter = 0;
                approachFrameCount = 0;
                normalFrameCount = 0;
                // TailsCPU_Normal carries the timer, target and jumping flag into flight.
                finishNormalStepDiagnostics(diagnostics, "leader_dead", -1, -1,
                        0, 0, 0, 0, false, 0);
                return;
            }
            // loc_13D4A (sonic3k.asm:26696-26705) cancels the charge and
            // replaces the whole status byte with InAir. The write leaves
            // the old collision box, water physics and velocities alone.
            sidekick.setSpindash(false);
            sidekick.setSpindashCounter((short) 0);
            ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
            sidekick.clearRollingFlagPreserveRadii();
            sidekick.clearUnderwaterStatusPreserveWaterPhysics();
            sidekick.setRollingJump(false);
            sidekick.setOnObject(false);
            sidekick.setPushing(false);
            sidekick.setDirection(Direction.RIGHT);
            sidekick.setPreventTailsRespawn(false);
            sidekick.setAir(true);
            sidekick.setDoubleJumpFlag(1);
            sidekick.setForcedAnimationId(flyAnimId);
            state = State.FLIGHT_AUTO_RECOVERY;
            finishNormalStepDiagnostics(diagnostics, "leader_dead", -1, -1,
                    0, 0, 0, 0, false, 0);
            return;
        }
        ObjectInteractionRules objectRules = objectInteractionRulesOrNull();
        if (sidekick.isHurt()
                && objectRules != null
                && objectRules.sidekickNormalCpuSkipsHurtRoutine()) {
            // Neither game reaches the CPU routine from the hurt object routine:
            // S2 Obj02_Index (s2.asm:38884-38895) sends routine 4 to the hurt
            // routine Obj02_Hurt (s2.asm:41063-41075), which never reaches the CPU
            // control; S3K Tails_Index (sonic3k.asm:26125-26138) sends routine 4
            // to loc_1569C instead of the control routine. The respawn timer therefore
            // does not tick, and Ctrl_2_logical keeps its last CPU-written word.
            finishNormalStepDiagnosticsWithCtrl2(diagnostics, "sidekick_hurt_object_routine", -1, -1,
                    0, 0, 0, 0,
                    diagnosticCtrl2HeldLatch, diagnosticCtrl2PressedLatch, false, 0);
            return;
        }
        // The despawn check: S2 TailsCPU_Normal_SonicOK (s2.asm:39274),
        // S3K loc_13D78 (sonic3k.asm:26709).
        if (checkDespawn()) {
            finishNormalStepDiagnostics(diagnostics, "despawn", -1, -1,
                    0, 0, 0, 0, false, 0);
            return;
        }
        // tst.w (Tails_control_counter).w; bne.w TailsCPU_Normal_HumanControl
        // (s2.asm:39275-39276); S3K Tails_CPU_idle_timer -> loc_13EBE
        // (sonic3k.asm:26710-26711).
        if (controlCounter != 0) {
            applyManualControl();
            finishNormalStepDiagnostics(diagnostics, "manual_control", -1, -1,
                    logicalController2Held(), 0, 0, 0, false, 0);
            return;
        }
        // tst.b obj_control(a0); bmi.w (s2.asm:39277-39278, sonic3k.asm:26712-26713).
        // Only bit 7 skips the CPU; the engine carries bits 0-6 as
        // objectControlAllowsCpu (see AbstractPlayableSprite#setObjectControlAllowsCpu).
        if (sidekick.isObjectControlled() && !sidekick.isObjectControlAllowsCpu()) {
            finishNormalStepDiagnostics(diagnostics, "object_control_bit7", -1, -1,
                    0, 0, 0, 0, false, 0);
            return;
        }
        if (leader.isWallCling()) {
            // S3K only: tst.b status_tertiary(a1); bmi.w loc_13EBE
            // (sonic3k.asm:26714-26715). S2 TailsCPU_Normal has no such test and
            // the engine sets this status only for S3K owners.
            finishNormalStepDiagnostics(diagnostics, "leader_status_tertiary_bit7", -1, -1,
                    0, 0, 0, 0, false, 0);
            return;
        }

        // tst.w move_lock(a0) / tst.w inertia(a0) -> routine 8, then the rest
        // of this routine still runs this frame (s2.asm:39279-39283,
        // sonic3k.asm:26716-26720).
        if (sidekick.getMoveLockTimer() > 0 && sidekick.getGSpeed() == 0) {
            state = State.PANIC;
            normalFrameCount = 0;
        }

        AbstractPlayableSprite effectiveLeader = resolveActiveFollowLeader();
        if (effectiveLeader == null) {
            finishNormalStepDiagnostics(diagnostics, "no_effective_leader", -1, -1,
                    0, 0, 0, 0, false, 0);
            return;
        }
        // d2/d3 = delayed Pos_table x/y, d1 = delayed Ctrl_1_logical word,
        // d4 = delayed status byte, all from index-$44 (s2.asm:39285-39295,
        // sonic3k.asm:26723-26741).
        short recordedInput = effectiveLeader.getInputHistory(ROM_FOLLOW_DELAY_FRAMES);
        boolean recordedJumpPress = delayedJumpPress(effectiveLeader, recordedInput);
        byte recordedStatus = effectiveLeader.getStatusHistory(ROM_FOLLOW_DELAY_FRAMES);
        int targetX = effectiveLeader.getCentreX(ROM_FOLLOW_DELAY_FRAMES);
        int targetY = effectiveLeader.getCentreY(ROM_FOLLOW_DELAY_FRAMES);

        // S3K loc_13DA6: subi.w #$20,d2 unless the leader has Status_OnObj or
        // ground_vel >= $400 (sonic3k.asm:26730-26734). S2 has no bias
        // (sidekickFollowLeadOffset = 0). The CPU reads the leader's live bit:
        // only object solid calls write it, and they run after both player
        // slots, so it still holds the previous frame's objects' value.
        SidekickCpuRules sidekickRules = sidekickCpuRulesOrNull();
        int leadOffset = sidekickRules != null ? sidekickRules.sidekickFollowLeadOffset() : 0;
        boolean leaderStatusOnObject = effectiveLeader.isOnObject();
        boolean leaderFast = effectiveLeader.getGSpeed() >= 0x400;
        if (leadOffset > 0 && !leaderStatusOnObject && !leaderFast) {
            targetX -= leadOffset;
        }

        int dx = targetX - sidekick.getCentreX();
        int dy = targetY - sidekick.getCentreY();
        inputLeft = (recordedInput & AbstractPlayableSprite.INPUT_LEFT) != 0;
        inputRight = (recordedInput & AbstractPlayableSprite.INPUT_RIGHT) != 0;
        inputUp = (recordedInput & AbstractPlayableSprite.INPUT_UP) != 0;
        inputDown = (recordedInput & AbstractPlayableSprite.INPUT_DOWN) != 0;
        inputJump = (recordedInput & AbstractPlayableSprite.INPUT_JUMP) != 0;
        inputJumpPress = recordedJumpPress;
        diagnosticGeneratedPressedInput =
                delayedDirectionalPress(effectiveLeader, recordedInput)
                        | (recordedJumpPress ? AbstractPlayableSprite.INPUT_JUMP : 0);

        // Push bypass: btst #pushing,status(a0); btst #pushing,d4 in
        // TailsCPU_Normal_SonicOK (s2.asm:39297-39300) and S3K loc_13DD0
        // (sonic3k.asm:26742-26745) branch straight to the auto-jump cadence
        // gate, skipping steering, the jump-flag carry and the distance/height
        // gates.
        boolean pushBypass = sidekick.getPushing()
                && (recordedStatus & AbstractPlayableSprite.STATUS_PUSHING) == 0;
        int appliedFollowNudge = 0;
        boolean reachesJumpTrigger;
        if (pushBypass) {
            reachesJumpTrigger = true;
        } else {
            // S2 TailsCPU_Normal_FollowLeft/FollowRight compare against $10
            // (s2.asm:39310,39325); S3K loc_13DF2/loc_13E26 against $30
            // (sonic3k.asm:26752,26769). At or past the threshold, d1's left/right
            // bits in both bytes are replaced with the follow direction.
            int snapThreshold = resolveFollowSnapThreshold();
            // S3K loc_13E0A/loc_13E34 skip the x_pos nudge while object_control
            // bit 0 is set (sonic3k.asm:26762-26763,26779-26780); S2 has no test.
            boolean nudgeBlockedByObjectControlBit0 = sidekickRules != null
                    && sidekickRules.sidekickFollowNudgeBlockedByObjectControlBit0()
                    && sidekick.isObjectControlSuppressesMovement();
            if (dx < 0) {
                if (-dx >= snapThreshold) {
                    inputLeft = true;
                    inputRight = false;
                    diagnosticGeneratedPressedInput = (diagnosticGeneratedPressedInput
                            & ~(AbstractPlayableSprite.INPUT_LEFT | AbstractPlayableSprite.INPUT_RIGHT))
                            | AbstractPlayableSprite.INPUT_LEFT;
                }
                // tst.w inertia(a0); btst #x_flip; subq.w #1,x_pos(a0)
                // (s2.asm:39315-39320, sonic3k.asm:26758-26764).
                if (sidekick.getGSpeed() != 0
                        && sidekick.getDirection() == Direction.LEFT
                        && !nudgeBlockedByObjectControlBit0) {
                    sidekick.shiftX(-1);
                    appliedFollowNudge = -1;
                }
            } else if (dx > 0) {
                if (dx >= snapThreshold) {
                    inputRight = true;
                    inputLeft = false;
                    diagnosticGeneratedPressedInput = (diagnosticGeneratedPressedInput
                            & ~(AbstractPlayableSprite.INPUT_LEFT | AbstractPlayableSprite.INPUT_RIGHT))
                            | AbstractPlayableSprite.INPUT_RIGHT;
                }
                // addq.w #1,x_pos(a0) when facing right (s2.asm:39330-39335,
                // sonic3k.asm:26775-26781).
                if (sidekick.getGSpeed() != 0
                        && sidekick.getDirection() == Direction.RIGHT
                        && !nudgeBlockedByObjectControlBit0) {
                    sidekick.shiftX(1);
                    appliedFollowNudge = 1;
                }
            } else if ((recordedStatus & AbstractPlayableSprite.STATUS_FACING_LEFT) != 0) {
                // TailsCPU_Normal_Stand / loc_13E50 copy d4 bit 0 into the facing
                // bit (s2.asm:39339-39344, sonic3k.asm:26786-26790).
                sidekick.setDirection(Direction.LEFT);
            } else {
                sidekick.setDirection(Direction.RIGHT);
            }

            // TailsCPU_Normal_FilterAction / loc_13E64: a set Tails_CPU_jumping
            // ORs A/B/C into d1's held byte; airborne it sends at once, grounded
            // it clears the flag (s2.asm:39348-39354, sonic3k.asm:26793-26798).
            boolean sendImmediately = false;
            if (jumpingFlag) {
                inputJump = true;
                if (sidekick.getAir()) {
                    sendImmediately = true;
                } else {
                    jumpingFlag = false;
                }
            }
            // Distance gate unless (Level_frame_counter & $FF) == 0, then the
            // target must be at least $20 above (s2.asm:39356-39367,
            // sonic3k.asm:26801-26813).
            reachesJumpTrigger = !sendImmediately
                    && ((frameCounter & 0xFF) == 0 || Math.abs(dx) < JUMP_DISTANCE_TRIGGER)
                    && dy <= -JUMP_HEIGHT_THRESHOLD;
        }

        // TailsCPU_Normal_FilterAction_Part2 / loc_13E9C: on the $3F cadence and
        // when not ducking, press and hold A/B/C and set Tails_CPU_jumping
        // (s2.asm:39369-39376, sonic3k.asm:26815-26822).
        if (reachesJumpTrigger
                && (frameCounter & 0x3F) == 0
                && sidekick.getAnimationId() != duckAnimId) {
            inputJump = true;
            inputJumpPress = true;
            diagnosticGeneratedPressedInput |= AbstractPlayableSprite.INPUT_JUMP;
            jumpingFlag = true;
        }

        String followBranch = pushBypass ? "current_push_bypass"
                : leaderStatusOnObject ? "leader_on_object"
                : leaderFast ? "leader_fast"
                : "follow_steering";
        // TailsCPU_Normal_SendAction / loc_13EB8: move.w d1,(Ctrl_2_logical).w
        // (s2.asm:39380-39382, sonic3k.asm:26824-26826).
        finishNormalStepDiagnosticsWithCtrl2(diagnostics, followBranch,
                ROM_FOLLOW_DELAY_FRAMES,
                effectiveLeader.getHistorySlotIndex(ROM_FOLLOW_DELAY_FRAMES),
                recordedInput & 0xFFFF,
                recordedStatus & 0xFF,
                dx,
                dy,
                diagnosticGeneratedInput(),
                diagnosticGeneratedPressedInput,
                pushBypass,
                appliedFollowNudge);
    }

    private int delayedDirectionalPress(AbstractPlayableSprite effectiveLeader, short recordedInput) {
        // The engine history stores held bits; Ctrl_1_logical's pressed byte for
        // directions is the held edge against the previous sample.
        short previousInput = effectiveLeader.getInputHistory(ROM_FOLLOW_DELAY_FRAMES + 1);
        return (recordedInput & ~previousInput) & DIRECTIONAL_INPUT_MASK;
    }

    private boolean delayedJumpPress(AbstractPlayableSprite effectiveLeader, short recordedInput) {
        // d1's low byte is the delayed Ctrl_1_logical pressed byte, copied
        // unchanged into Ctrl_2_logical (s2.asm:39294-39296,39380-39382;
        // sonic3k.asm:26739-26741,26824-26826).
        return (recordedInput & AbstractPlayableSprite.INPUT_JUMP) != 0
                && effectiveLeader.getJumpPressHistory(ROM_FOLLOW_DELAY_FRAMES);
    }

    private <T> T callObject(ObjectInstance instance, java.util.function.Supplier<T> callback) {
        LevelManager levelManager = sidekick.currentLevelManagerIfAvailable();
        ObjectManager manager = levelManager != null ? levelManager.getObjectManager() : null;
        return manager == null ? callback.get()
                : com.openggf.level.objects.ObjectCallbackDispatch.call(manager, instance, callback);
    }

    private LevelEventProvider levelEventProvider() {
        GameModule module = sidekick.currentGameModule();
        return module != null ? module.getLevelEventProvider() : null;
    }

    private void updatePanic() {
        ObjectInteractionRules objectRules = objectInteractionRulesOrNull();
        SidekickCpuRules sidekickRules = sidekickCpuRulesOrNull();
        if (sidekick.getDead()
                || (sidekick.isHurt()
                && objectRules != null
                && objectRules.sidekickNormalCpuSkipsHurtRoutine())) {
            // S2/S3K hurt/dead sidekick object routines bypass the CPU control
            // dispatcher entirely, so PANIC must freeze the same respawn timer
            // and Ctrl_2 logical latch as NORMAL instead of running
            // TailsCPU_CheckDespawn (S2 s2.asm:38883-38891; S3K
            // sonic3k.asm:26131-26136).
            return;
        }
        diagnosticCtrl2HeldLatch = logicalController2Held() & MANUAL_HELD_MASK;
        diagnosticCtrl2PressedLatch = logicalController2Pressed() & MANUAL_HELD_MASK;
        boolean usesSpawningMarker = respawnStrategy instanceof TailsRespawnStrategy
                && !usesS3kCatchUpMarker();
        if (!usesSpawningMarker) {
            refreshPanicDiagnosticInputBeforeDespawn();
        }
        if (checkDespawn()) {
            if (!usesSpawningMarker) {
                return;
            }
            // TailsCPU_Panic resumes after TailsCPU_CheckDespawn (s2.asm:39458-39482).
            // TailsCPU_Despawn has already written the marker position and Fly
            // animation (s2.asm:39397-39405), so use them for the panic input.
            sidekick.setAnimationId(flyAnimId);
        }
        if (controlCounter != 0) {
            applyManualControl();
            return;
        }
        if (sidekick.getMoveLockTimer() > 0) {
            return;
        }

        // ROM tests spin_dash_flag here. S3K AutoSpin shares that byte in ROM,
        // while the engine stores the AutoSpin state in pinballMode; S2's
        // separate pinball_mode byte must not take this branch (s2.asm:39458,
        // sonic3k.asm:26898).
        boolean panicSpinDashFlagSet = panicSpinDashFlagSet(sidekickRules);
        if (!panicSpinDashFlagSet) {
            if (sidekick.getGSpeed() != 0) {
                return;
            }
            // TailsCPU_Panic subtracts leader x from sidekick x after clearing
            // facing; equality does not set carry, so it sets the left-facing bit.
            sidekick.setDirection(leader.getCentreX() <= sidekick.getCentreX() ? Direction.LEFT : Direction.RIGHT);
            inputDown = true;
            setPanicDiagnosticInput(AbstractPlayableSprite.INPUT_DOWN);
            int phase = resolvePanicPhaseCounter() & 0x7F;
            if (phase == 0) {
                clearInputs();
                setPanicDiagnosticInput(0);
                state = State.NORMAL;
                normalFrameCount = 0;
                return;
            }
            if (sidekick.getAnimationId() == duckAnimId) {
                inputJump = true;
                inputJumpPress = true;
                setPanicDiagnosticInput(AbstractPlayableSprite.INPUT_DOWN | AbstractPlayableSprite.INPUT_JUMP);
            }
            return;
        }

        inputDown = true;
        setPanicDiagnosticInput(AbstractPlayableSprite.INPUT_DOWN);
        int phase = resolvePanicPhaseCounter() & 0x7F;
        if (phase == 0) {
            clearInputs();
            setPanicDiagnosticInput(0);
            state = State.NORMAL;
            normalFrameCount = 0;
            return;
        }
        if ((phase & 0x1F) == 0) {
            inputJump = true;
            inputJumpPress = true;
            setPanicDiagnosticInput(AbstractPlayableSprite.INPUT_DOWN | AbstractPlayableSprite.INPUT_JUMP);
        }
    }

    private void refreshPanicDiagnosticInputBeforeDespawn() {
        if (controlCounter != 0 || sidekick.getMoveLockTimer() > 0) {
            return;
        }
        int input = 0;
        SidekickCpuRules rules = sidekickCpuRulesOrNull();
        if (!panicSpinDashFlagSet(rules)) {
            if (sidekick.getGSpeed() == 0) {
                input = AbstractPlayableSprite.INPUT_DOWN;
                if (sidekick.getAnimationId() == duckAnimId) {
                    input |= AbstractPlayableSprite.INPUT_JUMP;
                }
            }
        } else {
            input = AbstractPlayableSprite.INPUT_DOWN;
            int phase = resolvePanicPhaseCounter() & 0x7F;
            if ((phase & 0x1F) == 0) {
                input |= AbstractPlayableSprite.INPUT_JUMP;
            }
        }
        setPanicDiagnosticInput(input);
    }

    private boolean panicSpinDashFlagSet(SidekickCpuRules rules) {
        return sidekick.getSpindash()
                || (rules != null
                && rules.sidekickPanicTreatsPinballModeAsSpindashFlag()
                && sidekick.getPinballMode());
    }

    private void setPanicDiagnosticInput(int input) {
        diagnosticCtrl2HeldLatch = input & MANUAL_HELD_MASK;
        diagnosticCtrl2PressedLatch = input & MANUAL_HELD_MASK;
    }

    private void mirrorCarryDiagnosticInput() {
        // Carry routines write the same word into the held and pressed halves of
        // Ctrl_2_logical (for example loc_13FFA's Right pulse). The trace binder
        // normalizes directional press bits away, but keeping the raw mirror here
        // makes the comparison-only latch match the ROM global that drove flight.
        int input = diagnosticGeneratedInput() & MANUAL_HELD_MASK;
        diagnosticCtrl2HeldLatch = input;
        diagnosticCtrl2PressedLatch = input;
    }

    /** ROM routine 0x0C. Mirrors sub_1459E (pickup) then falls through to 0x20. */
    private void updateCarryInit() {
        boolean mgzBossTransitionCarry = carryTrigger.usesMgzBossTransitionControl();
        // Tails's per-carry state
        if (mgzBossTransitionCarry) {
            // loc_140CE writes status=Status_InAir as a literal byte. Besides
            // entering air, that clears the stale carrier standing bit and
            // facing/roll/water bits left by the deleted collapse SST.
            sidekick.clearRollingFlagPreserveRadii();
            sidekick.clearUnderwaterStatusPreserveWaterPhysics();
            sidekick.setOnObject(false);
            sidekick.setPushing(false);
            sidekick.setDirection(Direction.RIGHT);
            LevelManager levelManager = sidekick.currentLevelManagerIfAvailable();
            if (levelManager != null && levelManager.getObjectManager() != null) {
                levelManager.getObjectManager().clearRidingObject(sidekick);
            }
        }
        sidekick.setAir(true);
        sidekick.setXSpeed(carryTrigger.carryInitXVel());
        sidekick.setYSpeed((short) 0);
        sidekick.setGSpeed((short) 0);
        sidekick.setDoubleJumpFlag(1);
        sidekick.setDoubleJumpProperty((byte) 0xF0);
        // CNZ carry setup (loc_13A5A -> loc_13FC2) does not set
        // object_control on Tails; the CPU routine drives Ctrl_2_logical, and
        // that input must remain visible to Tails_Move_FlySwim.
        sidekick.setControlLocked(false);
        sidekick.setForcedAnimationId(flyAnimId);
        // Both native init routines call sub_1459E unconditionally before
        // setting Flying_carrying_Sonic_flag. In particular, MGZ may publish
        // CPU routine $14 while a proximity regrab is already active; that
        // second initialization must still reset Sonic's shared raw-animation
        // frame/timer bytes as well as refreshing the velocity latches.
        carryController().forceScriptedCarry(mgzBossTransitionCarry
                ? TailsCarryController.CarryContext.MGZ_BOSS
                : TailsCarryController.CarryContext.CNZ);

        // Initialize the latch
        mgzCarryIntroAscend = mgzBossTransitionCarry;
        carryController().setCooldown(0);

        state = State.CARRYING;
        // ROM 0x0C -> 0x20 fall-through: one tick of the body this same frame.
        updateCarrying();
    }

    /** ROM routines 0x0E / 0x20 body. Runs each carry frame. */
    private void updateCarrying() {
        // ROM order inside Tails_Carry_Sonic:

        // Tails's hurt/death/drown object routines bypass Tails_CPU_Control and
        // immediately clear Player_1 object_control plus Flying_carrying_Sonic_flag
        // before running hurt/death motion (sonic3k.asm:29220, 29312, 29356).
        if (sidekick.isHurt() || sidekick.getDead() || PlayableSpriteInternalAccess.hasPrimaryDrowningRoutine(sidekick)) {
            releaseCarryForCarrierDisabled();
            return;
        }

        if (carryTrigger.usesMgzBossTransitionControl() && !carryController().isCarryingMainCharacter()) {
            updateMgzReleasedCarry();
            return;
        }

        // ROM routine $E with Flying_carrying_Sonic_flag clear: after a mid-air
        // jump-out / external-velocity / hurt release, Tails stays in routine $E
        // and runs the loc_14534 cooldown/regrab loop. Persistent Tails returns to
        // follow only when Sonic lands; throwaway intro carriers fly off instead.
        if (!carryController().isCarryingMainCharacter()) {
            updateReleasedCarry();
            return;
        }

        boolean mgzBossTransitionCarry = carryTrigger.usesMgzBossTransitionControl();
        if (mgzBossTransitionCarry) {
            // ROM routine $18 runs as part of Tails_FlyingSwimming before the
            // later Tails_Carry_Sonic release checks. In particular, a leader
            // jump-out still advances Tails_CPU_auto_fly_timer and publishes
            // Ctrl_2_logical on its release frame.
            updateMgzBossTransitionCarryInput();
            mirrorCarryDiagnosticInput();
        }

        // 1. Hurt/dead (Sonic routine >= 4)
        if (leader.isHurt() || leader.getDead() || PlayableSpriteInternalAccess.hasPrimaryDrowningRoutine(leader)) {
            carryController().setParentagePending(false);
            releaseCarry(carryTrigger.carryLatchReleaseCooldownFrames());
            return;
        }

        // 2. External velocity change (release path C: latch mismatch)
        if (!carryController().velocityLatchMatches(leader)) {
            carryController().setParentagePending(false);
            releaseCarry(carryTrigger.carryLatchReleaseCooldownFrames());
            return;
        }

        // 3. A/B/C just-pressed (release path B)
        if (leader.isJumpJustPressed()) {
            // Tails_FlyingSwimming consumes the already-latched Ctrl_2_logical
            // before Tails_Carry_Sonic observes Ctrl_1_pressed and releases
            // Sonic. The engine prepares the release before carrier movement,
            // so restore that pre-body logical input after update() cleared its
            // transient booleans.
            consumePublishedController2LogicalInput();
            carryController().setParentagePending(false);
            performJumpRelease();
            return;
        }

        // 4. Ground release (release path A): Sonic in-air bit clear
        if (!leader.getAir()) {
            // ROM loc_14016 (sonic3k.asm:26963-26986) runs BEFORE Tails_Carry_Sonic
            // branches to loc_1445A. It resets Tails's own airborne state so the
            // same tick runs Tails_FlyingSwimming from a freshly-zeroed velocity
            // (y_vel=0, then Tails_Move_FlySwim's +$08 gravity):
            //   move.w #0, x_vel(a0)     ; Tails
            //   move.w #0, y_vel(a0)     ; Tails
            //   move.w #0, ground_vel(a0); Tails
            //   move.b #1<<Status_InAir, status(a0)  ; Tails stays airborne
            // double_jump_flag(a0) is deliberately NOT cleared here; the flight
            // physics persist until Tails actually lands.
            sidekick.setXSpeed((short) 0);
            sidekick.setYSpeed((short) 0);
            sidekick.setGSpeed((short) 0);
            sidekick.setAir(true);

            // ROM loc_1445A (sonic3k.asm:27308): move.w #-$100, y_vel(a1)
            // Small upward impulse on the carried Sonic before clearing
            // object_control, matching ROM fall-through into loc_14460/loc_14466.
            leader.setYSpeed((short) -0x100);
            // loc_1445A falls through loc_1446A (sonic3k.asm:27308-27320).
            // The intro's cooldown is independent of the routine written by loc_14016.
            if (mgzBossTransitionCarry) {
                releaseCarry(0);
            } else {
                releaseCarry(carryTrigger.carryLatchReleaseCooldownFrames(),
                        transientCarrySidekick ? State.CARRY_FLYOFF : State.NORMAL);
                if (!transientCarrySidekick) {
                    carryController().retainIntroFlightAfterRelease();
                }
            }
            return;
        }

        if (mgzBossTransitionCarry) {
            runCpuCarryParentagePassBeforeMovement();
            return;
        }

        // Synthetic input injection. ROM loc_13FFA reads the post-increment
        // (Level_frame_counter+1).b & $1F low byte (sonic3k.asm:26958); the engine
        // recovers that ROM-visible value via romVisibleLevelFrameCounter() rather
        // than an unconditional +1, so the cadence matches whether the counter
        // source is the post-increment sprite cadence or the stale stored copy.
        // CNZ pulses Right every 32 frames; other carry triggers may pulse A/B/C.
        if ((romVisibleLevelFrameCounter() & carryTrigger.carryInputInjectMask()) == 0) {
            if (carryTrigger.carryInjectsJump()) {
                inputJump = true;
                inputJumpPress = true;
            } else {
                inputRight = true;
            }
        }

        // ROM loc_13FC2 writes x_vel=$100 only when carry starts. The
        // loc_13FFA body only injects a right press every 32 frames, letting
        // normal Tails flight movement raise x_vel ($118/$130/$148...).
        mirrorCarryDiagnosticInput();
        runCpuCarryParentagePassBeforeMovement();
    }

    private void runCpuCarryParentagePassBeforeMovement() {
        // The CPU routine carries Sonic before Player 2 movement. The native
        // flight body can run a second carry pass after collision, depending
        // on the gameplay mode.
        carryController().updateAfterTailsCollision(0);
        var admission = carryTrigger instanceof com.openggf.game.internal.ScriptedCarryAdmission nativeAdmission
                ? nativeAdmission : null;
        carryController().setParentagePending(carryController().isCarryingMainCharacter()
                && (admission == null || admission.runsPostMovementCarry(resolvePlayerCharacter())));
    }

    private void updateMgzBossTransitionCarryInput() {
        // ROM loc_14106 ($16): keep flight timer full and pulse A/B/C every
        // eight frames until Tails reaches Camera_Y+$90. loc_14106 reads the
        // post-increment (Level_frame_counter+1).b & 7 low byte
        // (sonic3k.asm:27036), recovered here via romVisibleLevelFrameCounter().
        sidekick.setDoubleJumpProperty((byte) 0xF0);
        if (mgzCarryIntroAscend) {
            if ((romVisibleLevelFrameCounter() & 0x07) == 0) {
                inputJump = true;
                inputJumpPress = true;
            }
            Camera camera = sidekick.currentCamera();
            if (camera != null
                    && ((camera.getY() & 0xFFFF) + 0x90) >= (sidekick.getCentreY() & 0xFFFF)) {
                mgzCarryIntroAscend = false;
            }
            return;
        }

        // ROM loc_14164 ($18): P1 has coarse control over carrier Tails.
        inputLeft = leader.isLeftPressed();
        inputRight = leader.isRightPressed();
        int threshold = leader.isDownPressed() ? 0xC0
                : leader.isUpPressed() ? 0x20
                : 0x58;
        mgzCarryFlapTimer++;
        if (mgzCarryFlapTimer >= threshold) {
            mgzCarryFlapTimer = 0;
            inputJump = true;
            inputJumpPress = true;
        }
    }

    /**
     * The native player-2 CPU slot runs before the later touch-response pass
     * that changes Tails to his hurt routine. Inline engine touch can expose
     * that hurt routine at the start of the next CPU update instead. Preserve
     * the already-owed routine-$18 timer/logical-input publication without
     * applying carry movement to the hurt sprite.
     */
    private void updateMgzReleasedCarry() {
        sidekick.setAir(true);
        sidekick.setDoubleJumpProperty((byte) 0xF0);
        sidekick.setForcedAnimationId(flyAnimId);
        carryController().setParentagePending(false);

        // ROM loc_142E2 runs Tails's released rescue/chase body before
        // falling through to Tails_Carry_Sonic's cooldown/proximity probe.
        updateMgzReleasedCarryChase();
        mirrorCarryDiagnosticInput();

        // ROM loc_14534: if byte 1(a2) is nonzero, decrement and return
        // only while it remains nonzero. When the decrement reaches zero, the
        // same frame continues into the proximity pickup test.
        if (carryController().cooldown() > 0) {
            if (carryController().decrementCooldown() > 0) {
                // The later Tails_FlyingSwimming call reaches loc_14534 a
                // second time after carrier movement on this same frame.
                carryController().setParentagePending(true);
                return;
            }
        }

        if (canRegrabLeaderInPickupRange()) {
            pickupLeaderForCarry();
            mgzReleasedChaseLatched = false;
            return;
        }

        // When the pre-body position is outside the window, retain a second
        // loc_14542 probe for the live post-movement carrier position.
        carryController().setParentagePending(true);
    }

    /**
     * ROM routine $E body with {@code Flying_carrying_Sonic_flag} clear, for the
     * solo-leader throwaway carrier (sonic3k.asm loc_13FFA -> loc_14016 ->
     * Tails_Carry_Sonic -> loc_14534). After Sonic is dropped mid-air (jump-out,
     * external velocity change, or carrier hurt), Tails stays in routine $E:
     *
     * <ul>
     *   <li>loc_14016: if Sonic has landed, the routine transitions to $10 (fly
     *       off) regardless of the carry flag — handled here by entering
     *       {@link State#CARRY_FLYOFF}.</li>
     *   <li>loc_13FFA: a Right pulse on the carry cadence keeps Tails drifting.</li>
     *   <li>loc_14534: the cooldown byte counts down; once it reaches zero the
     *       loc_14542 proximity test can re-grab Sonic (sub_1459E) and resume the
     *       carry.</li>
     * </ul>
     *
     * The throwaway carrier therefore never enters the NORMAL follow AI: its only
     * exits are a regrab (back to CARRYING) or, once Sonic lands, the fly-off.
     */
    private void updateReleasedCarry() {
        // loc_13FFA/loc_14016 (sonic3k.asm:26955-26986) leave the flight timer running.
        sidekick.setAir(true);
        sidekick.setForcedAnimationId(flyAnimId);

        // loc_14016 (sonic3k.asm:26963-26986) clears the carrier's drift
        // before selecting normal follow or the solo intro's fly-off.
        if (leader == null || !leader.getAir()) {
            sidekick.setXSpeed((short) 0);
            sidekick.setYSpeed((short) 0);
            sidekick.setGSpeed((short) 0);
            if (transientCarrySidekick) {
                // The final $0E pass still reaches loc_14534 (sonic3k.asm:27379-27383).
                carryController().decrementCooldown();
                enterCarryFlyoff();
            } else {
                state = State.NORMAL;
                normalFrameCount = 0;
                carryController().setCooldown(0);
                sidekick.setControlLocked(false);
                sidekick.setForcedAnimationId(-1);
            }
            return;
        }

        // ROM loc_13FFA: pulse Right on the carry cadence so Tails keeps drifting.
        // Reads the post-increment (Level_frame_counter+1).b low byte
        // (sonic3k.asm:26958), recovered via romVisibleLevelFrameCounter().
        if ((romVisibleLevelFrameCounter() & carryTrigger.carryInputInjectMask()) == 0) {
            inputRight = true;
        }
        mirrorCarryDiagnosticInput();

        // ROM loc_14534: while the cooldown byte is nonzero, decrement and wait.
        // It only falls through to the regrab test on the frame it reaches zero.
        if (carryController().cooldown() > 0) {
            if (carryController().decrementCooldown() > 0) {
                return;
            }
        }

        // ROM loc_14542: proximity test -> sub_1459E re-parents Sonic and the
        // carry resumes (Flying_carrying_Sonic_flag set again), playing sfx_Grab.
        if (canRegrabLeaderInPickupRange()) {
            pickupLeaderForCarry();
            playGrabSfx();
            carryController().setCarrying(true);
            carryController().setParentagePending(true);
        }
    }

    /** ROM loc_14542: {@code moveq #sfx_Grab,d0 / jsr Play_SFX} on a successful regrab. */
    private void playGrabSfx() {
        AudioManager audioManager = sidekick.currentAudioManager();
        if (audioManager != null) {
            audioManager.playSfx(GameSound.GRAB);
        }
    }

    private void releaseCarryForCarrierDisabled() {
        boolean mgzBossTransitionCarry = carryTrigger != null && carryTrigger.usesMgzBossTransitionControl();
        carryController().releaseAfterCarrierHurt();
        mgzCarryIntroAscend = false;
        mgzReleasedChaseLatched = false;
        if (!mgzBossTransitionCarry) {
            state = State.NORMAL;
            normalFrameCount = 0;
        }
    }

    private boolean canRegrabLeaderInPickupRange() {
        int dxWindow = signedWord(leader.getCentreX() - sidekick.getCentreX() + 0x10);
        if (dxWindow < 0 || dxWindow >= 0x20) {
            return false;
        }
        int dyWindow = signedWord(leader.getCentreY() - sidekick.getCentreY() - 0x20);
        if (dyWindow < 0 || dyWindow >= 0x10) {
            return false;
        }
        return !leader.isObjectControlled()
                && !leader.isHurt()
                && !leader.getDead()
                && !leader.isDebugMode()
                && !leader.getSpindash();
    }

    private void updateMgzReleasedCarryChase() {
        if (!mgzReleasedChaseLatched) {
            boolean leaderOnScreen = leader.hasRenderFlagOnScreenState()
                    ? leader.isRenderFlagOnScreen()
                    : isSpriteCurrentlyVisible(leader);
            if (leaderOnScreen && leader.getYSpeed() < 0x0300) {
                sidekick.setXSpeed((short) 0);
                if (sidekick.getYSpeed() >= 0x0200) {
                    inputJump = true;
                    inputJumpPress = true;
                } else {
                    mgzCarryFlapTimer++;
                    if (mgzCarryFlapTimer >= 0x58) {
                        mgzCarryFlapTimer = 0;
                        inputJump = true;
                        inputJumpPress = true;
                    }
                }
                return;
            }

            mgzReleasedChaseLatched = true;
            int dy = Math.abs(signedWord(leader.getCentreY() - sidekick.getCentreY()));
            int quarterDy = dy >> 2;
            mgzReleasedChaseYAccel = (short) (quarterDy + (quarterDy >> 1));
            int dx = Math.abs(signedWord(leader.getCentreX() - sidekick.getCentreX()));
            mgzReleasedChaseXAccel = (short) (dx >> 2);
            return;
        }

        int xAccel = mgzReleasedChaseXAccel;
        int sidekickX = sidekick.getCentreX() & 0xFFFF;
        int leaderX = leader.getCentreX() & 0xFFFF;
        if (sidekickX >= leaderX) {
            sidekick.setDirection(Direction.LEFT);
            xAccel = -xAccel;
        } else {
            sidekick.setDirection(Direction.RIGHT);
        }
        sidekick.setXSpeed((short) (sidekick.getXSpeed() + xAccel));

        int probeY = signedWord(sidekick.getCentreY() - 0x10);
        int leaderY = signedWord(leader.getCentreY());
        if (probeY < leaderY) {
            sidekick.setYSpeed((short) (sidekick.getYSpeed() + mgzReleasedChaseYAccel));
        }
    }

    private boolean isSpriteCurrentlyVisible(AbstractPlayableSprite sprite) {
        Camera camera = sprite.currentCamera();
        return camera != null && camera.isOnScreen(sprite);
    }

    private void pickupLeaderForCarry() {
        carryController().forceScriptedCarry(carryTrigger.usesMgzBossTransitionControl()
                ? TailsCarryController.CarryContext.MGZ_BOSS
                : TailsCarryController.CarryContext.CNZ);
    }

    private int signedWord(int value) {
        return (short) value;
    }

    // sub_13ECA (sonic3k.asm:26840-26849), loc_13B50 (sonic3k.asm:26527-26551)
    // and loc_13CD2 (sonic3k.asm:26656-26691) change object_control while
    // preserving the independent Ctrl_2_locked owner.
    private void setRecoveryControlLock(boolean locked) {
        if (!sidekick.controller.retainsLockedControllerInput()) {
            sidekick.setControlLocked(locked);
        }
    }

    /**
     * ROM {@code Tails_Catch_Up_Flying} (sonic3k.asm:26514). Entered when
     * {@code Tails_CPU_routine == 2}. Waits on either (a) the sidekick's Ctrl_2
     * A/B/C/START press, or (b) a 64-frame gate firing while Sonic's
     * object_control sign bit and prevent-respawn status bit are clear. On trigger, teleports Tails to
     * (Sonic.x, Sonic.y - 0xC0), sets routine = 4, and enters flight AI.
     */
    private void updateCatchUpFlight() {
        // ROM Tails_Catch_Up_Flying (sonic3k.asm:26514-26571)
        boolean trigger = false;
        // Routine 2 does not write a delayed leader word into Ctrl_2_logical.
        // After the marker frame, expose only live Player 2 logical input;
        // in one-player traces this clears the normal-routine latch that
        // Kill_Character/sub_13ECA left visible for the previous sample.
        diagnosticCtrl2HeldLatch = logicalController2Held() & MANUAL_HELD_MASK;
        diagnosticCtrl2PressedLatch = logicalController2Pressed() & MANUAL_HELD_MASK;
        // move.w (Level_frame_counter).w,d0; andi.w #$3F,d0 (sonic3k.asm:26518-26519).
        int catchUpFrameCounter = frameCounter;

        // Ctrl_2_logical A/B/C/START press → immediate trigger
        if ((logicalController2Pressed() & (AbstractPlayableSprite.INPUT_JUMP | INPUT_START)) != 0) {
            trigger = true;
        } else {
            // Tails_Catch_Up_Flying (sonic3k.asm:26514-26528) checks bit 7
            // of both object_control and the leader's status byte.
            if ((catchUpFrameCounter & 0x3F) == 0
                    && (!leader.isObjectControlled() || leader.isObjectControlAllowsCpu())
                    && !leader.isPreventTailsRespawn()) {
                trigger = true;
            }
        }

        if (!trigger) {
            // ROM routine 2's wait path only returns: Tails_Catch_Up_Flying
            // branches to locret_13BF6 without writing object_control until
            // the catch-up trigger fires (sonic3k.asm:26514-26540), so a later
            // object write such as the CNZ cylinder release (sonic3k.asm:68111-68117)
            // is preserved.
            return;
        }
        // sonic3k.asm:26527 (loc_13B50) — teleport and enter FLIGHT_AUTO_RECOVERY.
        int targetX = leader.getCentreX() & 0xFFFF;
        int targetY = leader.getCentreY() & 0xFFFF;
        catchUpTargetX = targetX;
        catchUpTargetY = targetY;
        sidekick.setCentreXPreserveSubpixel((short) targetX);
        SidekickCpuRules rules = sidekickCpuRulesOrNull();
        int catchUpYOffset = rules != null
                ? rules.sidekickCatchUpYOffset()
                : GameRules.SONIC_3K.sidekickCpu().sidekickCatchUpYOffset();
        // subi.w #$C0,d0, then addi.w #2*$C0,d0 under Reverse_gravity_flag
        // (loc_13B50, sonic3k.asm:26534-26537): the flag mirrors the offset.
        var gameState = sidekick.currentGameStateOrNull();
        int yOffset = com.openggf.physics.ReverseGravity.mirrorYDelta(
                gameState != null && gameState.isReverseGravityActive(), -catchUpYOffset);
        sidekick.setCentreYPreserveSubpixel((short) (targetY + yOffset));
        sidekick.setXSpeed((short) 0);
        sidekick.setYSpeed((short) 0);
        sidekick.setGSpeed((short) 0);
        sidekick.setAir(true);
        sidekick.setRolling(false);
        sidekick.setRollingJump(false);
        sidekick.setJumping(false);
        sidekick.setPushing(false);
        sidekick.setOnObject(false);
        clearRecoveryGroundingCache();
        sidekick.setMoveLockTimer(0);
        clearRespawnAnimationState();
        // Shipped FixBugs=0 loc_13B78 clears invulnerability_timer at the
        // catch-up teleport (sonic3k.asm:26540-26571). A retained hurt blink
        // skips Draw_Sprite, leaving the previous render_flags bit cached and
        // incorrectly extending the next routine-4 off-screen timer.
        if (usesS3kCatchUpMarker()) {
            sidekick.setInvulnerableFrames(0);
        }
        // loc_13B50 clears the complete tumble selector before installing the
        // recovery flight state. A later object may write flip_angle without
        // writing flip_type, so retaining an old barber-pole type changes its
        // next native Anim_Tumble mapping (sonic3k.asm:26527-26548).
        sidekick.setFlipType(0);
        sidekick.setFlipsRemaining(0);
        sidekick.setFlipSpeed(0);
        publishRecoveryFlightAnimation(flyAnimId);
        setRecoveryControlLock(true);
        ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
        // ROM loc_13B50 (sonic3k.asm:26542-26548) writes double_jump_flag=0,
        // status=2, and object_control=$81. Movement remains owned by the CPU
        // flight routine; normal air physics must not be used to carry Tails.
        // status=#2 also clears Status_Facing, so the catch-up snap resets Tails
        // to face right; routine 4 (Tails_FlySwim_Unknown) then re-derives facing
        // from x_pos vs target each frame (sonic3k.asm:26549,26606-26629). Without
        // this, the off-screen LEFT facing held during routine 2 leaks into the
        // first routine-4 frame where x_pos == target (no facing write).
        sidekick.setDirection(Direction.RIGHT);
        sidekick.setDoubleJumpFlag(0);
        // ROM loc_13B50 also clears the spindash charge before installing the
        // flight state: `move.b d0,spin_dash_flag(a0)` (written twice) and
        // `move.w d0,spin_dash_counter(a0)` (sonic3k.asm:26562-26564).
        // Catch-up flight can fire while Tails is mid-charge, and the flag is
        // read at the TOP of Tails_Spindash (:28736), which only runs from the
        // grounded routine. Without this clear the charge survives the whole
        // recovery flight and the first grounded frame after landing takes the
        // release path with a decayed counter, launching Tails at the speed
        // table's index-0 entry instead of leaving him running.
        sidekick.setSpindash(false);
        sidekick.setSpindashCounter((short) 0);

        flightTimer = 0;
        state = State.FLIGHT_AUTO_RECOVERY;
    }

    /**
     * ROM {@code Tails_FlySwim_Unknown} (sonic3k.asm:26574). Entered when
     * {@code Tails_CPU_routine == 4}. Per-frame: increments Tails_CPU_flight_timer;
     * after 5*60 frames off-screen, falls back to {@code CATCH_UP_FLIGHT}.
     * Otherwise computes the 16-frame delayed Sonic position, steers Tails toward
     * it (X step &le; 0xC, Y step = 1 plus optional -0x20 lead), and transitions
     * to {@code NORMAL} (routine 0x06) once Tails is close enough to Sonic and
     * Sonic isn't hurt/dead.
     */
    private void updateFlightAutoRecovery() {
        // Routine 4 dispatches loc_1569C directly. Even if Tails was
        // recovering in flight when hurt, only that routine moves him and
        // the CPU input word survives (sonic3k.asm:26125-26138,29214-29244).
        if (sidekick.isHurt()) {
            ObjectInteractionRules rules = objectInteractionRulesOrNull();
            if (rules != null && rules.sidekickNormalCpuSkipsHurtRoutine()) {
                return;
            }
        }
        // ROM Tails_FlySwim_Unknown (sonic3k.asm:26574-26693).
        SidekickCpuRules rules = sidekickCpuRulesOrNull();
        final int AUTO_LAND_FRAMES = rules != null
                ? rules.sidekickFlightAutoLandFrames()
                : GameRules.SONIC_3K.sidekickCpu().sidekickFlightAutoLandFrames();
        final int MAX_X_STEP = rules != null
                ? rules.sidekickFlightMaxXStep()
                : GameRules.SONIC_3K.sidekickCpu().sidekickFlightMaxXStep();
        final int Y_STEP = rules != null
                ? rules.sidekickFlightYStep()
                : GameRules.SONIC_3K.sidekickCpu().sidekickFlightYStep();
        final int LEAD_SUPPRESS = rules != null
                ? rules.sidekickFlightLeadSuppressGSpeed()
                : GameRules.SONIC_3K.sidekickCpu().sidekickFlightLeadSuppressGSpeed();
        final int LEAD_OFFSET = rules != null
                ? rules.sidekickFlightLeadXOffset()
                : GameRules.SONIC_3K.sidekickCpu().sidekickFlightLeadXOffset();
        final int FLIGHT_FUEL = (8 * 60) / 2;   // ROM loc_13C3A:26552 double_jump_property reload

        // 1. Off-screen timer. The ROM check is `tst.b render_flags(a0); bmi.s loc_13C3A`.
        //    Engine: hasRenderFlagOnScreenState() + isRenderFlagOnScreen() mirrors the bit.
        boolean onScreen = sidekick.hasRenderFlagOnScreenState()
                ? sidekick.isRenderFlagOnScreen()
                : isCurrentlyVisible();
        if (!onScreen) {
            flightTimer++;
            if (flightTimer >= AUTO_LAND_FRAMES) {
                // ROM sonic3k.asm:26580-26587 — reset and bounce back to CATCH_UP.
                // S2 uses the same word writes at s2.asm:38769-38775. These
                // write x_pos/y_pos only, preserving x_sub/y_sub for the later
                // MoveSprite position add.
                flightTimer = 0;
                sidekick.setCentreXPreserveSubpixel((short) 0);
                sidekick.setCentreYPreserveSubpixel((short) 0);
                ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
                // Tails_FlySwim_Unknown (sonic3k.asm:26574-26588) and
                // TailsCPU_Flying (s2.asm:39142-39155) write status=$02.
                // Status writes do not resize the body or restore water physics.
                sidekick.clearRollingFlagPreserveRadii();
                sidekick.clearUnderwaterStatusPreserveWaterPhysics();
                sidekick.setRollingJump(false);
                sidekick.setOnObject(false);
                sidekick.setPushing(false);
                sidekick.setDirection(Direction.RIGHT);
                sidekick.setAir(true);
                sidekick.setDoubleJumpFlag(1);
                sidekick.setDoubleJumpProperty((byte) FLIGHT_FUEL);
                publishRecoveryFlightAnimation(flyAnimId);
                state = State.CATCH_UP_FLIGHT;
                return;
            }
        } else {
            // ROM loc_13C3A (sonic3k.asm:26591-26595): every on-screen frame
            // resets the flight timer, refuels double_jump_property, and ORs
            // Status_InAir to keep Tails in flight recovery even if terrain
            // collision touched the flag on the previous movement tick.
            // (8*60)/2 = 240. The refuel is what keeps Tails's flapping
            // animation + flight state active indefinitely while on-screen.
            flightTimer = 0;
            sidekick.setDoubleJumpProperty((byte) FLIGHT_FUEL);
            sidekick.setAir(true);
            // loc_13C3A calls Tails_Set_Flying_Animation every on-screen
            // recovery tick. That routine selects the underwater $25-$28
            // family from live Status_Underwater rather than retaining the
            // entry-time Fly byte (sonic3k.asm:26591-26595,27686-27757).
            int recoveryAnimation = resolveRecoveryFlightAnimation();
            publishRecoveryFlightAnimation(recoveryAnimation);
        }

        // 3. Target = Sonic's 16-frame-delayed position. ROM
        //    Tails_FlySwim_Unknown reads Pos_table directly
        //    (sonic3k.asm:26604-26605) with NO lead offset — the `subi.w #$20, d2`
        //    adjustment lives only in the NORMAL follow AI at loc_13DA6
        //    (sonic3k.asm:26730-26734). An earlier iteration of this body
        //    mis-applied that offset here and produced a chronic -0x20 X drift.
        int targetX = leader.getCentreX(ROM_FOLLOW_DELAY_FRAMES) & 0xFFFF;
        // S2 clamps the sampled position-history Y to Water_Level_1-$10
        // (s2.asm:39162-39176); S3K copies Pos_table Y verbatim
        // (sonic3k.asm:26598-26605). Keep the shared controller driven by the
        // typed per-game ROM rule rather than the current zone or water state.
        int delayedTargetY = leader.getCentreY(ROM_FOLLOW_DELAY_FRAMES) & 0xFFFF;
        int targetY = rules != null
                && rules.sidekickFlightClampsTargetYToWater()
                ? clampTargetYToWater(delayedTargetY)
                : delayedTargetY;
        catchUpTargetX = targetX;
        catchUpTargetY = targetY;

        // 4. X steer: dx = Tails.x - target.x. Track residual distance AFTER
        //    the step (ROM d0 is zeroed in the overshoot-clamp branch at
        //    loc_13CA6/loc_13CAA, so the close-enough check uses the
        //    post-step value, not the pre-step value).
        int dx = (sidekick.getCentreX() & 0xFFFF) - targetX;
        int residualX = dx;
        if (dx != 0) {
            int absDx = Math.abs(dx);
            int step = absDx >> 4;
            if (step > MAX_X_STEP) {
                step = MAX_X_STEP;
            }
            // ROM sonic3k.asm:26620-26626: move.b x_vel(a1), d1 reads the HIGH
            // byte of Sonic's 16-bit x_vel (big-endian 68000). Engine x_vel is
            // stored in subpixels (256/px), so the ROM's "pixel velocity" byte
            // is (xSpeed >> 8) & 0xFF. Use the signed 8-bit absolute value.
            int sonicPixelXVel = (leader.getXSpeed() >> 8);
            int sonicXVelMag = Math.abs((byte) sonicPixelXVel);
            step += sonicXVelMag + 1;   // ROM addq.w #1, d2
            if (step >= absDx) {
                step = absDx;           // Clamp to |dx| — overshoot branch
                residualX = 0;          //   (loc_13CA6 / loc_13CAA clear d0)
            }
            int newX = (dx > 0)
                    ? (sidekick.getCentreX() & 0xFFFF) - step
                    : (sidekick.getCentreX() & 0xFFFF) + step;
            sidekick.setDirection(dx > 0 ? Direction.LEFT : Direction.RIGHT);
            sidekick.setCentreXPreserveSubpixel((short) newX);
        }

        // 5. Y steer: +/-1 per frame. ROM branches on the signed word result
        // of y_pos - Tails_CPU_target_Y (`sub.w` followed by `bmi`;
        // sonic3k.asm:26654-26662). This matters when catch-up starts above
        // the level top: $FFD9 is a negative Y, not a huge unsigned value.
        int dy = signedWord((sidekick.getCentreY() & 0xFFFF) - targetY);
        int residualY = dy;
        if (dy != 0) {
            int newY = (dy > 0)
                    ? (sidekick.getCentreY() & 0xFFFF) - Y_STEP
                    : (sidekick.getCentreY() & 0xFFFF) + Y_STEP;
            sidekick.setCentreYPreserveSubpixel((short) newY);
        }

        // 6. Transition to NORMAL when close enough AND the delayed Stat_table
        //    sample allows it. ROM reads byte 2 from the same delayed
        //    Stat_table slot as the target position (S3K sonic3k.asm:26663-26670;
        //    S2 s2.asm:38871-38876), not live Sonic object_control. This matters
        //    while Sonic is riding ROM object-controlled carriers such as MGZ's
        //    top platform: the delayed status byte can be clear while live
        //    object_control is still nonzero.
        boolean closeEnough = residualX == 0 && residualY == 0;
        byte delayedStatus = leader.getStatusHistory(ROM_FOLLOW_DELAY_FRAMES);
        int statusBlockerMask = rules != null
                ? rules.sidekickFlyLandStatusBlockerMask()
                : GameRules.SONIC_2.sidekickCpu().sidekickFlyLandStatusBlockerMask();
        boolean delayedStatusAllowsLand = (delayedStatus & statusBlockerMask) == 0;
        boolean leaderRoutineAllowsLand = rules == null
                || !rules.sidekickFlyLandRequiresLeaderAlive()
                || !leader.getDead();

        if (closeEnough && delayedStatusAllowsLand && leaderRoutineAllowsLand) {
            // ROM sonic3k.asm:26671-26688 — return to NORMAL (routine 0x06).
            ObjectControlState.none().applyTo(sidekick);
            setRecoveryControlLock(false);
            sidekick.setXSpeed((short) 0);
            sidekick.setYSpeed((short) 0);
            sidekick.setGSpeed((short) 0);
            sidekick.setMoveLockTimer(0);
            sidekick.setForcedAnimationId(-1);
            if (usesS3kCatchUpMarker()) {
                // loc_13CD2 falls through loc_13AF4 and writes raw anim=Walk
                // during the routine 4 -> 6 handoff itself. The following
                // normal movement pulse is not the owner of this byte
                // (sonic3k.asm:26498-26512,26671-26688).
                sidekick.setAnimationId(0);
            }
            // loc_13CD2 masks status to underwater then sets in-air. Preserve
            // radii and the native interact pointer; these are not TouchFloor.
            // S2 loc_1BC68 clears these same bits with literal status=2. Its
            // additional underwater clear remains an inherited separate gap.
            sidekick.clearRollingFlagPreserveRadii();
            sidekick.setPushing(false);
            sidekick.setOnObject(false);
            clearRecoveryGroundingCache();
            sidekick.setAir(true);
            sidekick.setDirection(Direction.RIGHT);
            inheritRespawnPlane(sidekick, leader);
            // ROM loc_1384A (sonic3k.asm:26253): while object_control bit 0 is
            // set (FLIGHT_AUTO_RECOVERY keeps it high), double_jump_flag is
            // cleared every frame by the dispatcher. On the NORMAL transition
            // the engine just cleared object_control, so the dispatcher's
            // auto-clear won't fire next tick; without this explicit write,
            // doubleJumpFlag would still be 1 and
            // PlayableSpriteMovement.applyGravity() would keep applying the
            // +0x08 flight gravity to a grounded Tails in NORMAL.
            sidekick.setDoubleJumpFlag(0);
            // Tails_CPU_flight_timer is one shared ROM word: routine 4 counts
            // flight recovery in it and routine 6 immediately reuses the same
            // value in TailsCPU_CheckDespawn. Landing does not clear the word.
            despawnCounter = flightTimer;
            state = State.NORMAL;
            normalFrameCount = 0;
            return;
        }

        // 7. Otherwise keep object_control locked to keep flight AI active.
        // loc_13D42 writes the complete byte as $81, so bit 1 from a later
        // object's prior $03 write is cleared before Animate_Tails runs
        // (sonic3k.asm:26686-26692).
        ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
        sidekick.setObjectMappingFrameControl(false);
    }

    /** Native recovery status resets invalidate engine support, not object SST bits. */
    private void clearRecoveryGroundingCache() {
        LevelManager levelManager = sidekick.currentLevelManagerIfAvailable();
        if (levelManager != null && levelManager.getObjectManager() != null) {
            // A prior support can survive while object_control skips solid cleanup.
            // Keeping that cache after Status_OnObj is cleared makes pre-movement
            // recovery incorrectly ground the player before its first air dispatch.
            // clearRidingObject deliberately preserves object-owned standing bits
            // and the player's stale native interact slot for their native owners.
            levelManager.getObjectManager().clearRidingObject(sidekick);
        }
    }

    private void publishRecoveryFlightAnimation(int animationId) {
        sidekick.setAnimationId(animationId);
        // S3K Tails_Set_Flying_Animation writes anim only at its CPU call site.
        // Later object slots can replace it (wire-cage capture or spring launch),
        // and off-screen loc_13C50 skips the next animation write altogether.
        // The native catch-up path already suppresses movement; its animation
        // profile preserves this byte without a persistent forced owner.
        sidekick.setForcedAnimationId(usesS3kCatchUpMarker() ? -1 : animationId);
    }

    private int resolveRecoveryFlightAnimation() {
        if (!sidekick.isInWater() || swimAnimId < 0) {
            if ((sidekick.getDoubleJumpProperty() & 0xFF) == 0 && flyTiredAnimId >= 0) {
                return flyTiredAnimId;
            }
            if (sidekick.getYSpeed() < 0 && flyAscendAnimId >= 0) {
                return flyAscendAnimId;
            }
            return flyAnimId;
        }
        if ((sidekick.getDoubleJumpProperty() & 0xFF) == 0 && swimTiredAnimId >= 0) {
            return swimTiredAnimId;
        }
        if (sidekick.getYSpeed() < 0 && swimAscendAnimId >= 0) {
            return swimAscendAnimId;
        }
        return swimAnimId;
    }

    /**
     * Finishes the Tails-carry body after Tails has run current-frame movement.
     *
     * <p>ROM {@code Tails_FlyingSwimming} runs {@code Tails_Move_FlySwim},
     * input acceleration, {@code MoveSprite_TestGravity2}, and
     * {@code Tails_DoLevelCollision} before calling {@code Tails_Carry_Sonic}.
     * The controller update only prepares carry input/release checks; this hook
     * mirrors the later {@code Tails_Carry_Sonic} parentage/probe timing.
     */
    public void finishCarryAfterCarrierMovement() {
        if (!carryController().parentagePending() || state != State.CARRYING
                || leader == null || carryTrigger == null) {
            return;
        }
        if (!carryController().isCarryingMainCharacter()) {
            carryController().setParentagePending(false);
            // Tails_CPU_Control reaches loc_14534 before movement, and
            // Tails_FlyingSwimming reaches it again afterwards. Count the
            // second native cooldown tick at this post-movement hook.
            if (carryController().cooldown() > 0
                    && carryController().decrementCooldown() > 0) {
                return;
            }
            if (carryController().cooldown() == 0 && canRegrabLeaderInPickupRange()) {
                pickupLeaderForCarry();
                // This loc_14542 pickup occurs after Sonic's normal Animate
                // pass and after the carrier body. Until release, the later
                // Tails_Carry_Sonic raw pass exclusively owns mapping_frame
                // and its shared timer/frame bytes.
                leader.setObjectMappingFrameControl(true);
                mgzReleasedChaseLatched = false;
            }
            return;
        }
        carryController().updateAfterTailsCollision(0);
    }

    private void performJumpRelease() {
        // ROM loc_14410/loc_1441C overwrites x_vel only when the high byte of
        // Ctrl_1 carries left/right. A/B/C-only releases preserve the carried
        // player's existing x_vel.
        short xMag = carryTrigger.carryReleaseJumpXVel();
        if (leader.isLeftPressed()) {
            leader.setXSpeed((short) -xMag);
        } else if (leader.isRightPressed()) {
            leader.setXSpeed(xMag);
        }
        leader.setYSpeed(carryTrigger.carryReleaseJumpYVel());
        leader.setAir(true);
        var collision = leader.currentCollisionSystemOrNull();
        if (collision != null) {
            collision.clearRidingObjectForJump(leader);
        }
        leader.setJumping(true);
        // ROM loc_14428 writes y_radius=$0E/x_radius=7, anim=2, and sets
        // Status_Roll without adjusting y_pos. setRolling(true) would also
        // shrink the engine sprite box and move the centre by 5px, exposing the
        // radius-cluster divergence on CNZ/MHZ intro jump-out frames.
        leader.applyRollingRadii(false);
        leader.setRollingFlagPreserveRadii(true);
        leader.setRollingJump(false);
        // loc_14404 first publishes the short $12 delay, then replaces it
        // with $3C when any direction is held in Ctrl_1's high byte. Only
        // Left/Right alter x_vel; Up/Down still select the longer delay.
        boolean directionHeld = leader.isUpPressed() || leader.isDownPressed()
                || leader.isLeftPressed() || leader.isRightPressed();
        releaseCarry(directionHeld
                ? carryTrigger.carryLatchReleaseCooldownFrames()
                : carryTrigger.carryJumpReleaseCooldownFrames());
    }

    private void consumePublishedController2LogicalInput() {
        int held = diagnosticCtrl2HeldLatch & MANUAL_HELD_MASK;
        inputUp = (held & AbstractPlayableSprite.INPUT_UP) != 0;
        inputDown = (held & AbstractPlayableSprite.INPUT_DOWN) != 0;
        inputLeft = (held & AbstractPlayableSprite.INPUT_LEFT) != 0;
        inputRight = (held & AbstractPlayableSprite.INPUT_RIGHT) != 0;
        inputJump = (held & AbstractPlayableSprite.INPUT_JUMP) != 0;
        inputJumpPress = (diagnosticCtrl2PressedLatch & AbstractPlayableSprite.INPUT_JUMP) != 0;
    }

    private void releaseCarry(int cooldownFrames) {
        boolean mgzBossTransitionCarry = carryTrigger != null && carryTrigger.usesMgzBossTransitionControl();
        State nextState = mgzBossTransitionCarry || cooldownFrames > 0 || transientCarrySidekick
                ? State.CARRYING : State.NORMAL;
        releaseCarry(cooldownFrames, nextState);
        if (!mgzBossTransitionCarry && cooldownFrames == 0) {
            sidekick.setAnimationId(flyAnimId);
        }
    }

    private void releaseCarry(int cooldownFrames, State nextState) {
        carryController().releaseWithCooldown(cooldownFrames);
        sidekick.setControlLocked(false);
        mgzCarryIntroAscend = false;
        mgzReleasedChaseLatched = false;
        state = nextState;
        if (nextState == State.CARRYING) {
            // Tails_FlyingSwimming (sonic3k.asm:27610-27627) skips the second
            // carry pass for solo Sonic. His temporary carrier starts counting
            // down on the next CPU pass, never on the jump-out itself.
            carryController().setParentagePending(cooldownFrames > 0 && !transientCarrySidekick);
            sidekick.setAir(true);
            if (carryTrigger != null && carryTrigger.usesMgzBossTransitionControl()) {
                sidekick.setDoubleJumpProperty((byte) 0xF0);
            }
            sidekick.setForcedAnimationId(flyAnimId);
        } else if (nextState == State.CARRY_FLYOFF) {
            enterCarryFlyoff();
        } else {
            sidekick.setForcedAnimationId(-1);
            normalFrameCount = 0;
        }
    }

    /**
     * Selects routine $10 for the next CPU pass. The current flight state and
     * timer survive until loc_1408A (sonic3k.asm:26993-26999) refreshes the timer.
     */
    private void enterCarryFlyoff() {
        state = State.CARRY_FLYOFF;
        transientFlyoffDespawned = false;
        flightTimer = 0;
        controlCounter = 0;
        approachFrameCount = 0;
        despawnCounter = 0;
        normalFrameCount = 0;
        jumpingFlag = false;
        carryController().setCarrying(false);
        carryController().setParentagePending(false);
        sidekick.setAir(true);
        sidekick.setControlLocked(false);
        sidekick.setForcedAnimationId(flyAnimId);
        ObjectControlState.none().applyTo(sidekick);
    }

    /**
     * ROM Tails_CPU_routine $10 body (loc_1408A, sonic3k.asm:26993-27012). The ROM
     * pulses A/B/C + Right into Ctrl_2 every 16 frames so Tails flaps up and to the
     * right; once {@code render_flags} reports it off-screen, loc_140AC clears the
     * object code pointer (deleting the slot).
     */
    private void updateCarryFlyoff() {
        // ROM loc_1408A (sonic3k.asm:26993-27012): each frame clear Ctrl_2_logical
        // and top up the flight timer; then every 16 frames (andi.b #$F) pulse
        // A/B/C + Right into Ctrl_2 so Tails flaps up and drifts right through the
        // normal Tails_FlyingSwimming flight physics. There is no direct position
        // write — the old fixed +6px/-4px-per-frame step made the carrier shoot
        // off far faster than the ROM's flight-paced bob.
        sidekick.setAir(true);
        sidekick.setForcedAnimationId(flyAnimId);
        sidekick.setDoubleJumpProperty((byte) 0xF0);

        if ((frameCounter & 0xF) == 0) {
            inputJump = true;        // A/B/C — flight flap (upward thrust)
            inputJumpPress = true;
            inputRight = true;       // drift right
        }

        // ROM loc_140AC: once render_flags reports the carrier off-screen, clear
        // its object pointer (delete the slot).
        boolean onScreen = sidekick.hasRenderFlagOnScreenState()
                ? sidekick.isRenderFlagOnScreen()
                : isCurrentlyVisible();
        if (!onScreen) {
            completeCarryFlyoffDespawn();
        }
    }

    /**
     * ROM loc_140AC (sonic3k.asm:27003-27009) clears the carrier's object code
     * pointer once it is off-screen, freeing the slot. The engine removes the
     * temporary sidekick from the {@link SpriteManager} so it never respawns.
     */
    private void completeCarryFlyoffDespawn() {
        transientFlyoffDespawned = true;
        // The leader link is structural (not captured): keep it, so history that
        // still contains this carrier re-admits the same sprite with its chain.
        // The owning SpriteManager observes this flag after running the
        // controller and removes the throwaway carrier from its temporary
        // sidekick roster (see SpriteManager.update). The controller does not
        // reach back into global services to mutate the sprite roster.
    }

    private void applyManualControl() {
        manualInputAppliedThisTick = true;
        int held = logicalController2Held();
        int pressed = logicalController2Pressed();
        inputUp = (held & AbstractPlayableSprite.INPUT_UP) != 0;
        inputDown = (held & AbstractPlayableSprite.INPUT_DOWN) != 0;
        inputLeft = (held & AbstractPlayableSprite.INPUT_LEFT) != 0;
        inputRight = (held & AbstractPlayableSprite.INPUT_RIGHT) != 0;
        inputJump = (held & AbstractPlayableSprite.INPUT_JUMP) != 0;
        inputJumpPress = (pressed & AbstractPlayableSprite.INPUT_JUMP) != 0;
        diagnosticGeneratedPressedInput = pressed & MANUAL_HELD_MASK;
        controlCounter--;
    }

    private void enterApproachingState() {
        AbstractPlayableSprite target = getEffectiveLeader();
        if (target == null) {
            triggerDespawn(DespawnCause.EXPLICIT);
            return;
        }
        sidekick.setSpindash(false);
        sidekick.setSpindashCounter((short) 0);
        boolean started = respawnStrategy.beginApproach(sidekick, target);
        if (!started) {
            triggerDespawn(DespawnCause.EXPLICIT);
            return;
        }
        state = State.APPROACHING;
        despawnCounter = 0;
        controlCounter = 0;
        approachFrameCount = 0;
        normalFrameCount = 0;
    }

    int clampTargetYToWater(int targetY) {
        LevelManager levelManager = sidekick.currentLevelManager();
        if (levelManager == null) {
            return targetY;
        }
        WaterSystem waterSystem = sidekick.currentWaterSystem();
        // TailsCPU_Respawn / TailsCPU_Flying clamp target_y against
        // Water_Level_1, the gameplay waterline used by Sonic_Water, not the
        // non-oscillated base/current water register.
        // WaterSystem is keyed by the effective ROM feature zone/act, not the
        // zone-registry progression index (CPZ is progression 1 but ROM zone
        // $0D). Match LevelWaterCoordinator's player-water-state lookup.
        int waterY = waterSystem.getGameplayWaterLevelY(
                levelManager.getFeatureZoneId(), levelManager.getFeatureActId());
        if (waterY == 0) {
            return targetY;
        }
        return Math.min(targetY, waterY - 0x10);
    }

    /**
     * ROM {@code TailsCPU_CheckDespawn} (docs/s2disasm/s2.asm:39403-39446) with
     * the slot-based {@code interact(a0)} model.
     *
     * <p>ROM control flow:
     * <pre>
     *   if on_screen:                            ResetRespawnTimer; UpdateObjInteract; rts
     *   else if NOT on_object:                   TickRespawnTimer
     *   else (off-screen, on_object):
     *       a3 = Object_RAM[interact(a0)]        (live slot dereference)
     *       if Tails_interact_ID != id(a3):      Despawn
     *       else:                                fall to TickRespawnTimer
     *   TickRespawnTimer:
     *       respawn_counter++
     *       if respawn_counter < $12C:           UpdateObjInteract; rts
     *       else:                                Despawn
     *   UpdateObjInteract:
     *       Tails_interact_ID = id(Object_RAM[interact(a0)])
     * </pre>
     *
     * <p>The id snapshot ({@link #lastInteractObjectId} = {@code Tails_interact_ID})
     * is refreshed every non-despawning frame from the LIVE object currently in
     * the persistent {@code interact} slot, NOT from the (instance-resolved)
     * latch id. The off-screen compare therefore fires only when the slot's live
     * object id changed between consecutive frames (the slot was recycled to a
     * different object) and stays quiet when the same object persists. An emptied
     * once-ridden engine slot ({@link ObjectManager#objectIdInSlot} returns
     * {@code -1}) maps back to ROM's zeroed object id, so the compare sees the
     * same id change ROM sees after {@code DeleteObject} clears the slot.
     *
     * <p>S3K {@code sub_13EFC} (sonic3k.asm:26856-26883) instead compares
     * the live slot's code-pointer high word with {@code Tails_CPU_interact}.
     * Same-word replacements survive; changed words and a newly emptied slot
     * can despawn. The released-instance fallback is retained only for contacts
     * without a resolvable managed SST. Unknown live providers are not treated
     * as empty slots. S2 continues to use its byte-id comparison independently.
     */
    private boolean checkDespawn() {
        // _btst #render_flags.on_screen,render_flags(a0) (s2.asm:39410);
        // S3K tst.b render_flags(a0) (sonic3k.asm:26857).
        boolean onScreen = sidekick.hasRenderFlagOnScreenState()
                ? sidekick.isRenderFlagOnScreen()
                : isCurrentlyVisible();
        ObjectInteractionRules rules = objectInteractionRulesOrNull();

        // RAW id of the LIVE object currently occupying the persistent
        // interact(a0) slot. -1 == slot empty in the engine (covers BOTH
        // never-ridden, interactSlotIndex < 0, AND a since-deleted occupant,
        // interactSlotIndex >= 0 but no live object).
        int rawLiveSlotId = rawInteractSlotObjectId();

        // ROM TailsCPU_UpdateObjInteract writes Tails_interact_ID = id(slot)
        // (s2.asm:39435-39446) every non-despawning frame. For the never-ridden
        // case ROM dereferences default slot 0 = ObjID_Sonic 0x01, so the
        // snapshot must be seeded with that concrete value (this is what makes
        // a later off-screen first-landing on a different-id object mismatch).
        // For a ridden-then-emptied slot ROM writes the zeroed object id. The
        // off-screen mismatch path still compares before this refresh, so a
        // deleted ride slot despawns before the zero write can mask it.
        int snapshotSeedId = romEffectiveInteractSlotId(rawLiveSlotId);

        if (onScreen) {
            // ROM TailsCPU_ResetRespawnTimer -> TailsCPU_UpdateObjInteract.
            despawnCounter = 0;
            refreshInteractIdSnapshot(snapshotSeedId);
            return false;
        }

        boolean useRidingInstanceLossDespawn = rules != null
                && rules.sidekickDespawnUsesRidingInstanceLoss();
        boolean useSlotIdMismatchDespawn = rules == null
                || rules.sidekickDespawnUsesObjectIdMismatch();

        if (sidekick.isOnObject()) {
            // S3K sub_13EFC compares live code words, including zero after
            // Delete_Referenced_Sprite and changed words after slot reuse.
            // Use the captured release marker only when no live SST word can
            // be resolved (legacy/synthetic contacts). A recycled occupied slot
            // is not freed merely because the old Java owner was released.
            LevelManager contactLevel = sidekick.currentLevelManagerIfAvailable();
            boolean managedSlotReadable = sidekick.getInteractSlotIndex() >= 0
                    && contactLevel != null && contactLevel.getObjectManager() != null;
            if (useRidingInstanceLossDespawn && !managedSlotReadable
                    && currentS3kInteractWord() == null && rawLiveSlotId < 0) {
                if ((sidekick.getLatchedSolidObjectId() & 0xFF) != 0
                        && sidekick.isLatchedSolidObjectReleased()) {
                    triggerDespawn(DespawnCause.FREED_INTERACT_SLOT);
                    return true;
                }
            }

            // S3K sub_13EFC's off-screen + on-object branch (sonic3k.asm:26865-26866)
            // does `cmp.w (a3),d0` comparing word 0 of the stood-on object's code
            // longword against the Tails_CPU_interact latch. A DIFFERENT word (Tails
            // switched to a different-code object while off-screen) despawns through
            // sub_13ECA. This is the general word-change trigger; the riding-instance
            // loss above is the special case where the slot's word was zeroed by
            // Delete_Referenced_Sprite. sub_13ECA preserves the latch, but sets
            // object_control/off-object so no compare runs post-despawn until the
            // next on-object landing re-latches through refreshInteractIdSnapshot
            // below. Compared BEFORE the fall-through refreshInteractIdSnapshot so
            // the latch still holds the previous on-object frame's word (ROM
            // compare-then-latch).
            //
            // ROM performs `cmp.w (a3),d0` UNCONDITIONALLY once the off-screen +
            // Status_OnObj branch is taken -- there is no "latch already armed"
            // precondition. Tails_CPU_interact is zeroed with the rest of the CPU
            // block at level init (clearRAM Tails_CPU_interact,$100,
            // sonic3k.asm:5447,7653) and the refresh at loc_13F2E only runs on a
            // frame where Tails is ALREADY on an object, so the FIRST off-screen
            // on-object CPU frame always compares 0 against a live object code high
            // word (>= 3) and mismatches. That is the ROM's real behaviour: landing
            // on anything while off-screen hands Tails straight to sub_13ECA.
            boolean useInteractWordChangeDespawn = rules != null
                    && rules.sidekickDespawnUsesInteractCodeWordChange();
            if (useInteractWordChangeDespawn) {
                Integer currentWord = currentS3kInteractWord();
                if (currentWord != null
                        && (currentWord & 0xFFFF) != (diagnosticS3kInteractWord & 0xFFFF)) {
                    triggerDespawn(currentWord == 0 ? DespawnCause.FREED_INTERACT_SLOT
                            : DespawnCause.OBJECT_ID_MISMATCH);
                    return true;
                }
            }

            // S2: cmp.b id(a3),d0 — latched Tails_interact_ID snapshot vs the
            // live id byte ROM dereferences at interact(a0). romEffectiveInteractSlotId
            // resolves the single unified ROM model across all three cases:
            //   never-ridden (slot < 0)        -> ROM default slot 0 = 0x01,
            //   slot occupied by a live object -> that object's id,
            //   slot once-ridden then emptied  -> ROM zeroed slot id 0.
            // (docs/s2disasm/s2.asm:39403-39429,35980-36006,30324-30339;
            //  s2.constants.asm:603,1101). The lastInteractObjectId >= 0
            // precondition still excludes the never-stood-on-anything snapshot,
            // preserving the EHZ1 guard semantics. Gated to S2's id-mismatch model.
            if (useSlotIdMismatchDespawn) {
                int romLiveSlotId = romEffectiveInteractSlotId(rawLiveSlotId);
                if (lastInteractObjectId >= 0
                        && romLiveSlotId != lastInteractObjectId) {
                    triggerDespawn(DespawnCause.OBJECT_ID_MISMATCH);
                    return true;
                }
            }
        }

        // ROM TailsCPU_TickRespawnTimer.
        despawnCounter++;
        if (despawnCounter >= DESPAWN_TIMEOUT) {
            triggerDespawn(DespawnCause.OFF_SCREEN_TIMEOUT);
            return true;
        }
        // ROM falls through to TailsCPU_UpdateObjInteract.
        refreshInteractIdSnapshot(snapshotSeedId);
        return false;
    }

    /**
     * Engine read of the persistent {@code interact(a0)} slot: the live
     * occupant's id byte, or {@code -1} when the engine slot is empty (never
     * ridden, or ridden and since freed). {@link #romEffectiveInteractSlotId}
     * converts it to the byte ROM reads through
     * {@code a3 = Object_RAM + interact(a0)*object_size; id(a3)}
     * (s2.asm:39415-39425,39442-39451).
     */
    private int rawInteractSlotObjectId() {
        int slot = sidekick.getInteractSlotIndex();
        if (slot == AbstractPlayableSprite.SYNTHETIC_INTERACT_SLOT) {
            int latchedId = sidekick.getLatchedSolidObjectId() & 0xFF;
            return latchedId != 0 ? latchedId : -1;
        }
        if (slot < 0) {
            return -1;
        }
        LevelManager levelManager = sidekick.currentLevelManagerIfAvailable();
        if (levelManager == null || levelManager.getObjectManager() == null) {
            return -1;
        }
        return levelManager.getObjectManager().objectIdInSlot(slot);
    }

    /**
     * The id byte ROM reads from the {@code interact(a0)} slot, used both by
     * {@code TailsCPU_CheckDespawn}'s {@code cmp.b id(a3),d0} and by
     * {@code TailsCPU_UpdateObjInteract}'s {@code Tails_interact_ID} write
     * (s2.asm:39415-39425,39442-39451). The engine's single empty value
     * covers two ROM states:
     * <ul>
     *   <li>never ridden: {@code interact(a0)} is still 0, i.e. MainCharacter,
     *       whose id is {@code ObjID_Sonic} = $01;</li>
     *   <li>ridden, then freed: {@code DeleteObject} cleared the slot's RAM
     *       (s2.asm:30330-30340), so the id read is $00.</li>
     * </ul>
     */
    private int romEffectiveInteractSlotId(int rawLiveSlotId) {
        if (rawLiveSlotId >= 0) {
            return rawLiveSlotId;
        }
        return sidekick.getInteractSlotIndex() < 0
                ? ROM_DEFAULT_INTERACT_OBJECT_ID
                : ROM_DELETED_INTERACT_SLOT_ID;
    }

    /**
     * ROM {@code TailsCPU_UpdateObjInteract} (s2.asm:39441-39451):
     * {@code Tails_interact_ID = id(slot)}. S3K {@code loc_13F2E} refreshes
     * {@code Tails_CPU_interact} from word 0 of the stood-on object only while
     * Status_OnObj is set (sonic3k.asm:26879-26883).
     */
    private void refreshInteractIdSnapshot(int snapshotSeedId) {
        lastInteractObjectId = snapshotSeedId;
        if (usesS3kPointerInteract() && sidekick.isOnObject()) {
            Integer interactWord = currentS3kInteractWord();
            if (interactWord != null) {
                diagnosticS3kInteractWord = interactWord;
            }
        }
    }

    public void refreshS3kInteractLatchFromCurrentRide() {
        if (!usesS3kPointerInteract()) {
            return;
        }
        Integer interactWord = currentS3kInteractWord();
        if (interactWord != null) {
            diagnosticS3kInteractWord = interactWord;
        }
    }

    private boolean isLatchedRideSlotFreed(ObjectInstance instance) {
        if (callObject(instance, instance::isDestroyed)) {
            return true;
        }
        LevelManager levelManager = sidekick.currentLevelManagerIfAvailable();
        if (levelManager == null || levelManager.getObjectManager() == null) {
            return false;
        }
        ObjectManager objectManager = levelManager.getObjectManager();
        return !objectManager.getActiveObjects().contains(instance);
    }

    private boolean isCurrentlyVisible() {
        Camera camera = sidekick.currentCamera();
        return camera != null && camera.isOnScreen(sidekick);
    }

    /**
     * Legacy entry point. Existing callers default to
     * EXPLICIT (immediate marker warp).
     */
    public void despawn() {
        despawn(DespawnCause.EXPLICIT);
    }

    /**
     * Trigger a sidekick despawn with explicit cause. LEVEL_BOUNDARY
     * mirrors ROM Kill_Character (sonic3k.asm:21172): Frame N zeroes
     * velocities and enters DEAD_FALLING; Frame N+1 (updateDeadFalling)
     * runs sub_123C2 -> sub_13ECA equivalent (warp + +$38 gravity).
     * Other causes go straight to applyDespawnMarker.
     */
    public void despawn(DespawnCause cause) {
        sidekick.setDead(false);
        sidekick.setDeathCountdown(0);
        triggerDespawn(cause);
    }

    private void triggerDespawn(DespawnCause cause) {
        if (cause == DespawnCause.LEVEL_BOUNDARY) {
            // ROM Kill_Character writes routine = 6 (Obj02_Dead), so subsequent
            // Tails_LevelBound calls from MdAir/MdJump no longer dispatch to
            // the airborne path; the dispatcher routes routine 6 to Obj02_Dead
            // (s2.asm:38652-38656). ROM Obj02_Dead does NOT call
            // Tails_LevelBound -- only Obj02_CheckGameOver's kill-plane test
            // (s2.asm:40736-40759). For S3K, sub_13ECA writes object_control
            // bit 7 in the same frame (sonic3k.asm:26844-26847), which
            // short-circuits all subsequent boundary checks via
            // isObjectControlSuppressesMovement.
            //
            // The engine routes both games' bottom-kill through
            // PlayableSpriteMovement.doLevelBoundary, which re-fires
            // despawn(LEVEL_BOUNDARY) every frame while tails_y exceeds the
            // kill plane. For S2's deferred-despawn flow (the kill plane stays
            // above Tails until he falls past Tails_Max_Y_pos + $100) this
            // would clobber the per-frame ObjectMoveAndFall gravity step with
            // a fresh y_vel = -$700 every tick. Mirror ROM by treating the
            // initial DEAD_FALLING entry as terminal: once the kill has
            // begun, additional LEVEL_BOUNDARY triggers are no-ops until the
            // dispatcher returns to a non-dead routine.
            if (state == State.DEAD_FALLING) {
                return;
            }
            if (isRespawnEntryDamageImmune()) {
                // Engine extension: a jump-in that falls past the bottom of the
                // level has not rejoined play, so it returns to the spawn wait
                // without the death bounce.
                ((SonicRespawnStrategy) respawnStrategy).cancelJumpIn();
                applyDespawnMarker();
                return;
            }
            beginLevelBoundaryKill();
            return;
        }
        // sub_13EFC (sonic3k.asm:26856-26873) branches to the same marker
        // routine on timeout and on a changed or freed ride. Save its caller
        // before sub_13ECA replaces the CPU routine and clears the idle timer.
        boolean resumePanic = state == State.PANIC && (cause == DespawnCause.OFF_SCREEN_TIMEOUT
                || cause == DespawnCause.FREED_INTERACT_SLOT || cause == DespawnCause.OBJECT_ID_MISMATCH);
        applyDespawnMarker();

        // loc_13D78 (sonic3k.asm:26708-26713) exits on object_control $81.
        // loc_13F40 (sonic3k.asm:26891-26905) instead tests the preserved
        // movement fields and compares the post-warp X words without sign.
        if (resumePanic && state == State.CATCH_UP_FLIGHT && leader != null
                && sidekick.getMoveLockTimer() == 0 && !panicSpinDashFlagSet(sidekickCpuRulesOrNull())
                && sidekick.getGSpeed() == 0) {
            sidekick.setDirection((sidekick.getCentreX() & 0xFFFF) >= (leader.getCentreX() & 0xFFFF)
                    ? Direction.LEFT : Direction.RIGHT);
        }
    }

    /**
     * ROM Kill_Character (sonic3k.asm:21172-21195) entry reached from
     * Tails_Check_Screen_Boundaries (sonic3k.asm:28482-28483
     * `loc_14F56: jmp (Kill_Character).l`) when the sidekick crosses the
     * bottom kill plane. ROM Kill_Character at sonic3k.asm:21184-21187
     * writes:
     *
     * <pre>
     *     bset    #Status_InAir,status(a0)
     *     move.w  #-$700,y_vel(a0)
     *     move.w  #0,x_vel(a0)
     *     move.w  #0,ground_vel(a0)
     * </pre>
     *
     * y_vel is set to {@code -$700}, NOT zero. Because Kill_Character was
     * reached via {@code jmp} (not {@code jsr}), the {@code rts} at
     * sonic3k.asm:21195 unwinds to Kill_Character's caller's caller — for
     * Tails the relevant chain is Tails_Stand_Path
     * (sonic3k.asm:27560-27566), so control falls through to
     * {@code jsr (MoveSprite_TestGravity2).l} on line 27526.
     * MoveSprite_TestGravity2 with Reverse_gravity_flag clear is just
     * MoveSprite2 (sonic3k.asm:36128-36141) which applies the freshly
     * written {@code y_vel = -$700} to {@code y_pos}, shifting Tails up by
     * 7 pixels in the same frame, with {@code y_vel = -$700} retained.
     * Engine therefore preserves the
     * negative y-velocity so the airborne movement manager's
     * SpeedToPos-equivalent ({@code modeNormal} → {@code sprite.move})
     * applies the same 7-pixel shift inside the kill frame.
     *
     * Position is intentionally NOT warped this frame; ROM keeps Tails at
     * post-MoveSprite2 position for one frame, then sub_13ECA writes the
     * marker on Frame N+1 (see updateDeadFalling).
     */
    private void beginLevelBoundaryKill() {
        int romCpuRoutine = romCpuRoutineForState(state);
        deadFallingRomCpuRoutine = romCpuRoutine >= 0 ? romCpuRoutine : 0x06;
        state = State.DEAD_FALLING;
        normalFrameCount = 0;
        applyKillCharacterTouchFloorReset();
        sidekick.setXSpeed((short) 0);
        // ROM Kill_Character (sonic3k.asm:21185) writes y_vel=-$700.
        sidekick.setYSpeed((short) -0x700);
        sidekick.setGSpeed((short) 0);
        sidekick.setHurt(false);
        sidekick.setRollingJump(false);
        sidekick.setPushing(false);
        sidekick.setLatchedSolidObjectId(0);
        sidekick.setSpindash(false);
        sidekick.setSpindashCounter((short) 0);
        sidekick.setAir(true);
        sidekick.setMoveLockTimer(0);
        // Kill_Character changes anim but leaves object_control intact for
        // this player slot. loc_138C8 skips animation on bit 1 until the
        // next dispatch installs the marker (sonic3k.asm:26291-26301,26840-26849).
        if (sidekick.isObjectMappingFrameControl() && usesS3kCatchUpMarker()) {
            sidekick.clearDrowningDeathState();
        } else {
            clearRespawnAnimationState();
        }
        int deathAnimationId = resolveDeathAnimationId();
        // Kill_Character publishes Death once. The dead routine does not
        // reclaim anim from a later solid push-release word (loc_1E0A2).
        sidekick.setAnimationId(deathAnimationId);
        sidekick.setForcedAnimationId(-1);
        setRecoveryControlLock(true);
        // NOT object_controlled - DEAD_FALLING is its own dispatch state
        // so updateDeadFalling fires on the next tick regardless.
        // S2 Kill_Character / Obj02_Dead and TailsCPU_Despawn do not write
        // Tails_interact_ID (docs/s2disasm/s2.asm:41136-41148,39391-39400).
        // S3K Kill_Character likewise leaves Tails_CPU_interact alone. Preserve
        // the ROM-visible latch until active play samples another stood-on
        // object or active play RAM is explicitly reset.
    }

    private boolean usesFlightPoseForRespawn() {
        return usesAerialRecovery()
                || (respawnStrategy instanceof TailsRespawnStrategy && !followingDeadLeader());
    }

    private int resolveDeathAnimationId() {
        int deathAnimId = sidekick.resolveAnimationId(CanonicalAnimation.DEATH);
        if (deathAnimId >= 0) return deathAnimId;
        return usesFlightPoseForRespawn() ? flyAnimId : sidekick.getAnimationId();
    }

    private void applyKillCharacterTouchFloorReset() {
        // KillCharacter (s2.asm:85671-85677) calls the native floor-reset tail.
        PlayableNativeFloorReset.resetChain(sidekick);
        int centreX = sidekick.getCentreX();
        int centreY = sidekick.getCentreY();
        if (sidekick.getRolling()) {
            // ROM Kill_Character calls Player_TouchFloor before setting death
            // velocities (sonic3k.asm:21178-21187). For Tails this restores
            // default radii, clears Status_Roll, and adds the current y_radius
            // delta to y_pos (sonic3k.asm:29173-29196).
            //
            // ROM Tails_TouchFloor (sonic3k.asm:29173-29196):
            //   move.b y_radius(a0),d0          ; d0 = OLD y_radius
            //   move.b default_y_radius(a0),y_radius(a0)
            //   ...
            //   sub.b default_y_radius(a0),d0   ; d0 = old_y_radius - default_y_radius
            //   ext.w d0
            //   ...
            //   add.w d0,y_pos(a0)              ; y_pos += d0 (sign-flipped by angle)
            //
            // The delta is the radius difference, not half the height difference.
            int delta = sidekick.getYRadius() - sidekick.getStandYRadius();
            if ((((sidekick.getAngle() & 0xFF) + 0x40) & 0x80) != 0) {
                delta = -delta;
            }
            sidekick.setRolling(false);
            sidekick.setCentreXPreserveSubpixel((short) centreX);
            sidekick.setCentreYPreserveSubpixel((short) (centreY + delta));
        } else if (sidekick.getYRadius() != sidekick.getStandYRadius()
                || sidekick.getXRadius() != sidekick.getStandXRadius()) {
            sidekick.restoreDefaultRadii();
        }
        sidekick.setAir(false);
        sidekick.setPushing(false);
        sidekick.setRollingJump(false);
        sidekick.setJumping(false);
        sidekick.setDoubleJumpFlag(0);
    }

    /**
     * Death-routine equivalent of ROM loc_1578E -> loc_157C8 -> sub_123C2.
     * Runs after beginLevelBoundaryKill.  sub_123C2 first checks whether Tails
     * has fallen below the marker threshold; while he is still above it, the
     * routine returns to loc_157C8 and only MoveSprite_TestGravity runs
     * (sonic3k.asm:24578-24618,29324-29325).  Once the threshold is crossed,
     * sub_123C2 writes Tails_CPU_routine=2 and branches to sub_13ECA
     * (sonic3k.asm:26840-26849), which warps x_pos=0x7F00, y_pos=0 and sets
     * object_control=$81/Status_InAir.  Control then unwinds via the bsr at
     * sonic3k.asm:29324 back to loc_157C8, where MoveSprite applies the still-
     * preserved y_vel before the +$38 gravity write
     * (sonic3k.asm:36072-36082).
     *
     * <p>{@link #applyDespawnMarker()} flips
     * {@link AbstractPlayableSprite#setObjectControlled(boolean)} to true,
     * which enables {@code objectControlSuppressesMovement} and short-circuits
     * the regular {@link com.openggf.sprites.managers.PlayableSpriteMovement}
     * path entirely.  The post-warp MoveSprite step is therefore inlined here
     * to mirror the ROM call chain.  We capture {@code y_vel} before the warp
     * because {@link #applyDespawnMarker()} preserves velocity (sub_13ECA does
     * not touch x_vel/y_vel/ground_vel) but we still want to be explicit about
     * the order of operations matching {@code MoveSprite}.
     */
    private void updateDeadFalling() {
        if (resolveSidekickDeathUsesDeferredDespawn()) {
            updateDeadFallingDeferredS2();
            return;
        }
        // ROM MoveSprite (sonic3k.asm:36077-36081) uses the OLD y_vel for
        // position before adding gravity; sub_13ECA does not touch y_vel so
        // the value entering MoveSprite is the Kill_Character write of -$700.
        short oldYSpeed = sidekick.getYSpeed();
        applyDespawnMarker();
        // sub_13ECA wrote y_pos=0; now apply MoveSprite's position step
        // using the pre-gravity y_vel.
        int newCentreY = (sidekick.getCentreY() & 0xFFFF) + (oldYSpeed >> 8);
        sidekick.setCentreYPreserveSubpixel((short) newCentreY);
        // MoveSprite then adds +$38 (sonic3k.asm:36078) to y_vel.
        sidekick.setYSpeed((short) (oldYSpeed + 0x38));
    }

    /**
     * Per-frame death-routine equivalent for games whose dead sidekick waits
     * before the off-screen marker. S2 uses Tails_Max_Y_pos+$100
     * (docs/s2disasm/s2.asm:40736-40759); S3K uses Camera_Y_pos+$100 in
     * sub_123C2 (sonic3k.asm:24578-24618) before branching to sub_13ECA.
     * Each frame ROM runs:
     *
     * <pre>
     *   Obj02_Dead:
     *     bsr.w   Obj02_CheckGameOver
     *     jsr     (ObjectMoveAndFall).l
     *     ...
     *
     *   Obj02_CheckGameOver:
     *     move.w  (Tails_Max_Y_pos).w,d0
     *     addi.w  #$100,d0
     *     cmp.w   y_pos(a0),d0
     *     bge.w   return_1CD8E           ; not yet past kill plane
     *     move.b  #2,routine(a0)
     *     bra.w   TailsCPU_Despawn       ; warp to $4000, $0000
     * </pre>
     *
     * The {@code bge.w return_1CD8E} branch returns BEFORE
     * {@code ObjectMoveAndFall} when Tails is above the threshold and the
     * threshold has already been crossed (i.e. {@code routine=2} for the
     * despawn re-spawn flow). Until that branch fires, every Frame N+k
     * applies {@code ObjectMoveAndFall} (s2.asm:30164-30178): position
     * gets the OLD {@code y_vel}, then {@code y_vel += $38} gravity, without
     * writing the off-screen marker.
     *
     * <p>The threshold check on the FIRST deferred frame uses the
     * post-{@code MoveSprite2} {@code y_pos} from
     * {@link #beginLevelBoundaryKill()} (ROM Kill_Character's caller
     * already ran MoveSprite2 on the kill frame), which mirrors ROM
     * {@code Obj02_CheckGameOver} reading the same {@code y_pos} value
     * via the {@code Obj02_Dead} entry on the next tick.
     */
    private void updateDeadFallingDeferredS2() {
        // ROM Obj02_CheckGameOver reads y_pos BEFORE ObjectMoveAndFall on
        // each frame (s2.asm:40747-40759). Use the current centre-Y, which
        // matches y_pos for a CPU sidekick.
        deferredDespawnDeadFallContinuingThisFrame = true;
        int currentY = sidekick.getCentreY();
        int markerThreshold = resolveDeadFallMarkerThresholdY();
        if (markerThreshold != Integer.MIN_VALUE && currentY > markerThreshold) {
            // Crossed below Tails_Max_Y_pos + $100: ROM sets routine=2 and
            // branches to TailsCPU_Despawn (s2.asm:40756-40759, 39390-39399)
            // which writes x_pos=$4000, y_pos=0 via `move.w` (word-sized)
            // stores that preserve the low 16-bit y_sub/x_sub fields. ROM
            // control then unwinds via `rts` back to Obj02_Dead, which
            // continues with `jsr (ObjectMoveAndFall).l` (s2.asm:40738).
            // ObjectMoveAndFall (s2.asm:30164-30178) does the 16:16
            // fixed-point update:
            //     move.l y_pos(a0),d3        ; load full y_pos:y_sub long
            //     move.w y_vel(a0),d0
            //     ext.l  d0 / asl.l #8,d0    ; d0 = y_vel sign-extended << 8
            //     addi.w #$38,y_vel(a0)      ; gravity (memory only; d0 keeps pre-grav)
            //     add.l  d0,d3               ; y_pos:y_sub += y_vel<<8, with carry
            //     move.l d3,y_pos(a0)        ; store full long
            // The y_sub overflow CARRIES into y_pos. Using integer math
            // `y_pos += (y_vel >> 8)` drops that carry, which under-counts
            // y_pos by 1 when (y_sub_preserved + (y_vel & 0xFF00)) overflows.
            // AbstractSprite.move performs the
            // same 32-bit add as ROM, so call it instead of doing manual
            // pixel arithmetic.
            short oldXSpeed = sidekick.getXSpeed();
            short oldYSpeed = sidekick.getYSpeed();
            applyDespawnMarker();
            // applyDespawnMarker has called setCentreXPreserveSubpixel and
            // setCentreYPreserveSubpixel((short) 0), matching ROM's two
            // word writes; x_sub and y_sub are intact. It also sets
            // objectControlled=true so PlayableSpriteMovement short-circuits
            // the rest of this frame — we must therefore inline the
            // post-warp ObjectMoveAndFall here.
            sidekick.move(oldXSpeed, oldYSpeed);
            sidekick.setYSpeed((short) (oldYSpeed + 0x38));
            return;
        }
        // Threshold not yet crossed: ROM Obj02_Dead's per-frame
        // ObjectMoveAndFall is reproduced by PlayableSpriteMovement.modeAirborne's
        // isCpuLevelBoundaryKillActive branch (it calls doObjectMoveAndFall
        // exactly once per dead-falling frame, matching ROM s2.asm:40738).
        // Do NOT apply gravity here — that would compound with the airborne
        // path's gravity step and double-count y_vel and y_pos per frame.
    }

    private int resolveDeadFallMarkerThresholdY() {
        boolean s3kCatchUpMarker = usesS3kCatchUpMarker();
        if (s3kCatchUpMarker) {
            Camera camera = sidekick.currentCamera();
            if (camera != null) {
                // S3K sub_123C2 reads Camera_Y_pos, then adds $100 before
                // comparing against y_pos(a0) (sonic3k.asm:24589-24605).
                return (camera.getY() & 0xFFFF) + 0x100;
            }
        }
        int killPlane = getMaxYBound(Integer.MIN_VALUE);
        if (killPlane == Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        return killPlane + 0x100;
    }

    /**
     * ROM sub_13ECA (sonic3k.asm:26840-26849) marker warp body. Writes
     * despawn marker x/y, sets Tails_CPU_routine=2, and leaves the next
     * S3K CPU tick in Tails_Catch_Up_Flying. S2 keeps the older SPAWNING
     * flow because its TailsCPU_Respawn path owns the approach sequence.
     */
    private void applyDespawnMarker() {
        boolean s3kCatchUpMarker = usesS3kCatchUpMarker();
        state = s3kCatchUpMarker
                ? State.CATCH_UP_FLIGHT
                : State.SPAWNING;
        deadFallingRomCpuRoutine = -1;
        despawnCounter = 0;
        controlCounter = 0;
        approachFrameCount = 0;
        if (s3kCatchUpMarker) {
            flightTimer = 0;
            sidekick.setDoubleJumpFlag(0);
            // sub_13ECA (sonic3k.asm:26840-26849) overwrites object_control
            // with $81, clearing the previous controller's bit-6 wall gate.
            sidekick.setSuppressGroundWallCollision(false);
        }
        normalFrameCount = 0;
        sidekick.setHurt(false);
        // ROM sub_13ECA writes status=Status_InAir directly
        // (sonic3k.asm:26844-26848). It clears Status_Roll and
        // Status_Underwater, but does not restore x_radius/y_radius or water
        // speed constants, so preserve those separate ROM fields.
        sidekick.clearRollingFlagPreserveRadii();
        sidekick.clearUnderwaterStatusPreserveWaterPhysics();
        sidekick.setRollingJump(false);
        sidekick.setOnObject(false);
        sidekick.setPushing(false);
        sidekick.setLatchedSolidObjectId(0);
        sidekick.setDirection(Direction.RIGHT);
        sidekick.setAir(true);
        sidekick.setCentreXPreserveSubpixel(resolveDespawnX());
        sidekick.setCentreYPreserveSubpixel((short) 0);
        sidekick.setDead(false);
        sidekick.setDeathCountdown(0);
        clearRespawnAnimationState();
        if (!s3kCatchUpMarker) {
            sidekick.setForcedAnimationId(usesFlightPoseForRespawn() ? flyAnimId : -1);
        }
        setRecoveryControlLock(true);
        ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
        // ROM sub_13ECA (sonic3k.asm:26840-26849) only writes x_pos,
        // y_pos, Tails_CPU_routine, object_control, status, and
        // double_jump_flag - it does NOT touch anim, mapping_frame,
        // x_vel/y_vel/ground_vel. Preserve the displayed animation until
        // loc_13B50 begins catch-up flight (sonic3k.asm:26518-26551).
        // Don't zero velocities here. The LEVEL_BOUNDARY kill chain
        // (beginLevelBoundaryKill) does its own zeroing earlier in the
        // Kill_Character (sonic3k.asm:21184-21187) phase, which runs
        // before this marker warp on Frame N+1.
        // S2 TailsCPU_Despawn (docs/s2disasm/s2.asm:39391-39400) and S3K
        // sub_13ECA (docs/skdisasm/sonic3k.asm:26840-26849) do not write the
        // pinball/spindash flag, spindash_counter, or ROM-visible interact
        // latch. Preserve them until the next active-play update samples
        // another stood-on object or RAM is explicitly reset.
    }

    /**
     * Level-event owned marker release used when ROM writes
     * {@code Tails_CPU_routine=2} while leaving the marker position and
     * object-control byte intact until routine 2 performs its own catch-up warp.
     */
    public boolean releaseDormantMarkerForLevelEvent() {
        if (state != State.DORMANT_MARKER) {
            return false;
        }
        if (!usesS3kCatchUpMarker()) {
            boolean released = releaseDormantMarkerThroughRespawnStrategy();
            if (released) {
                restoreInitialLevelEventPresentation();
            }
            return released;
        }
        state = State.CATCH_UP_FLIGHT;
        despawnCounter = 0;
        controlCounter = 0;
        approachFrameCount = 0;
        normalFrameCount = 0;
        jumpingFlag = false;
        sidekick.setAir(true);
        sidekick.setControlLocked(true);
        ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
        // The level-event write changes only Tails_CPU_routine. Preserve the
        // dormant marker's object_control=$83 animation suppression until
        // Tails_Catch_Up_Flying reaches loc_13B50 and writes $81.
        restoreInitialLevelEventPresentation();
        return true;
    }

    /**
     * ROM {@code Obj_57DCC} (sonic3k.asm:116959-116963): the Sky Sanctuary arrival helper clears
     * {@code object_control} and {@code anim} on Player 2, zeroes
     * {@code Tails_CPU_flight_timer} and writes {@code Tails_CPU_routine = 6} — the ground-follow
     * routine — rather than the routine 2 that {@link #releaseDormantMarkerForLevelEvent()}
     * models. The helper has already placed the sidekick at the arrival point, so no catch-up
     * warp is wanted. Package private: {@link SidekickCpuController} is a Mod API type and
     * {@link SidekickLevelEventRelease} is the engine-internal entry point.
     */
    void releaseDormantMarkerToNormalFollow() {
        state = State.NORMAL;
        despawnCounter = 0;
        controlCounter = 0;
        approachFrameCount = 0;
        normalFrameCount = 0;
        flightTimer = 0;
        jumpingFlag = false;
        sidekick.setControlLocked(false);
        sidekick.setForcedAnimationId(-1);
        ObjectControlState.none().applyTo(sidekick);
        restoreInitialLevelEventPresentation();
    }

    void restoreInitialLevelEventPresentation() {
        if (!initialPresentationSuppressed) {
            return;
        }
        sidekick.setHidden(initialPresentationWasHidden);
        initialPresentationSuppressed = false;
        initialPresentationWasHidden = false;
    }

    private boolean releaseDormantMarkerThroughRespawnStrategy() {
        AbstractPlayableSprite target = getEffectiveLeader();
        if (target == null) {
            return false;
        }
        boolean started = respawnStrategy.beginApproach(sidekick, target);
        state = started ? State.APPROACHING : State.SPAWNING;
        if (started) {
            clearRespawnEntryAnimationState();
        }
        despawnCounter = 0;
        controlCounter = 0;
        approachFrameCount = 0;
        normalFrameCount = 0;
        jumpingFlag = false;
        if (started) {
            syncApproachTargetDiagnostics();
        }
        return true;
    }

    private boolean drownInstallsDedicatedRoutine() {
        var rules = sidekick.getGameRules();
        return rules != null
                && rules.drowningBubble() != null
                && rules.drowningBubble().drownInstallsDedicatedPlayerRoutine();
    }

    private void clearInputs() {
        inputUp = false;
        inputDown = false;
        inputLeft = false;
        inputRight = false;
        inputJump = false;
        inputJumpPress = false;
        diagnosticGeneratedPressedInput = 0;
    }

    public void setRespawnStrategy(SidekickRespawnStrategy strategy) {
        // A scripted fly-in is independent of the body's own flight ability.
        // The session may not yet know whether this is a race or recording.
        this.respawnStrategy = strategy;
    }

    public SidekickRespawnStrategy getRespawnStrategy() {
        return respawnStrategy;
    }

    public void setLeader(AbstractPlayableSprite leader) {
        this.leader = leader;
    }

    public AbstractPlayableSprite getLeader() {
        return leader;
    }

    public void setSidekickCount(int sidekickCount) {
        this.sidekickCount = sidekickCount;
    }

    /**
     * Returns true when this sidekick has been in NORMAL state for at least
     * {@link #SETTLED_FRAME_THRESHOLD} consecutive frames, meaning it has
     * "caught up" to its position in the chain.
     */
    public boolean isSettled() {
        return state == State.NORMAL && normalFrameCount >= SETTLED_FRAME_THRESHOLD;
    }

    /**
     * Walks up the leader chain to find the nearest usable leader (or the main
     * player). A CPU leader already in NORMAL is usable immediately; the
     * settled-frame threshold only decides whether to heal past a broken or
     * not-yet-normal chain link.
     */
    public AbstractPlayableSprite getEffectiveLeader() {
        AbstractPlayableSprite current = leader;
        int maxSteps = sidekickCount;
        while (current != null && current.isCpuControlled() && maxSteps-- > 0) {
            SidekickCpuController ctrl = current.getCpuController();
            if (ctrl == null) {
                return current;
            }
            if (ctrl.state == State.NORMAL || ctrl.isSettled()) {
                return current;
            }
            current = ctrl.getLeader();
        }
        return current;
    }

    /**
     * Sets the initial state for production use (e.g. pre-setting SPAWNING
     * after a level transition).
     *
     * <p>Entering SPAWNING here also establishes the ROM spawn-wait
     * object-control invariant: every ROM path into the spawn-wait routine
     * leaves {@code obj_control=$81} — S2 {@code TailsCPU_Despawn}
     * (docs/s2disasm/s2.asm:39396-39406), the {@code TailsCPU_Flying}
     * off-screen timeout (s2.asm:39142-39157), and S3K {@code sub_13ECA}
     * (docs/skdisasm/sonic3k.asm:26840-26849). {@code TailsCPU_Respawn}
     * itself does not write {@code obj_control} (s2.asm:39122-39140), so the
     * subsequent fly-in only runs object physics when a live object actually
     * cleared the byte while Tails was parked (e.g. the CNZ tube release,
     * {@code loc_25036} {@code move.b #0,obj_control(a1)}, s2.asm:51166-51172).
     * Engine-owned SPAWNING entries (level-transition bootstrap, focused
     * tests) must start from the same $81 state or the fly-in would run
     * physics the ROM cycle suppresses.
     */
    public void setInitialState(State state) {
        this.state = state;
        if (state == State.SPAWNING) {
            sidekick.setControlLocked(true);
            ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
        }
        deadFallingRomCpuRoutine = -1;
        normalFrameCount = state == State.NORMAL ? ROM_FOLLOW_DELAY_FRAMES : 0;
        if (state != State.CARRYING && state != State.CARRY_INIT) {
            mgzCarryIntroAscend = false;
            mgzReleasedChaseLatched = false;
        }
    }

    /**
     * Seeds ROM Tails CPU globals for focused routine tests. Production replay
     * must reach these values by executing the native startup/object paths, not
     * by copying comparison snapshots into engine state.
     */
    void hydrateFromRomCpuState(int cpuRoutine, int controlCounter,
                                int respawnCounter, int interactId,
                                boolean jumping, int targetX, int targetY) {
        state = mapRomCpuRoutine(cpuRoutine);
        deadFallingRomCpuRoutine = -1;
        this.controlCounter = Math.max(0, controlCounter);
        this.manualInputAppliedThisTick = false;
        this.despawnCounter = Math.max(0, respawnCounter);
        this.lastInteractObjectId = interactId & 0xFF;
        this.diagnosticS3kInteractWord = usesS3kPointerInteract() ? interactId & 0xFFFF : 0;
        sidekick.setLatchedSolidObjectId(interactId);
        this.jumpingFlag = jumping;
        this.normalFrameCount = state == State.NORMAL ? ROM_FOLLOW_DELAY_FRAMES : 0;
        // ROM Tails_CPU_target_X / Tails_CPU_target_Y (sonic3k.asm $F70A/$F70C).
        // The engine stores them in the existing catch-up steering fields,
        // which mirror that ROM word pair.
        this.catchUpTargetX = targetX & 0xFFFF;
        this.catchUpTargetY = targetY & 0xFFFF;
        clearInputs();
    }

    /** The body this controller steers. */
    AbstractPlayableSprite ownerBody() {
        return sidekick;
    }

    /**
     * Heroes mode: installs this controller on a body that just gave up the controlled-leader
     * role. Engine feature, not ROM behaviour: no ROM routine hands Player 1 to the follower AI.
     * Starts directly in NORMAL follow (Tails_CPU_routine 6 clean-start fields,
     * s2.asm:39260-39271 / sonic3k.asm:26656-26666) so INIT never teleports or prefills history.
     * Unlike {@link #reset()} it never releases the main player through the carry owner.
     */
    void adoptFollowerRole(AbstractPlayableSprite newLeader, int chainLength) {
        this.leader = newLeader;
        this.sidekickCount = Math.max(1, chainLength);
        int forcedAnimation = sidekick.getForcedAnimationId();
        boolean controlLocked = sidekick.isControlLocked();
        boolean objectControlled = sidekick.isObjectControlled();
        carryController().clearState();
        resetCpuState();
        // resetCpuState models Tails_Init; a live body keeps its own object/lock state.
        sidekick.setForcedAnimationId(forcedAnimation);
        if (controlLocked) sidekick.setControlLocked(true);
        if (objectControlled) ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
        levelStartLeaderHistoryPrefillPending = false;
        state = State.NORMAL;
        normalFrameCount = ROM_FOLLOW_DELAY_FRAMES;
    }

    /**
     * Package-private test helper: sets both state and normalFrameCount directly.
     */
    void forceStateForTest(State state, int normalFrames) {
        this.state = state;
        deadFallingRomCpuRoutine = -1;
        this.normalFrameCount = normalFrames;
    }

    /**
     * ROM {@code Tails_CPU_Control_Index} (sonic3k.asm:26408-26426) is an 18-entry
     * word table indexed by {@code Tails_CPU_routine}, which the dispatcher reads at
     * sonic3k.asm:26402-26404. Each entry value is the CPU routine byte (0x00, 0x02,
     * 0x04, ...) — the table stride is 2 bytes, so the value equals the offset.
     *
     * <pre>
     *   0x00  loc_13A10               engine State.INIT  (zone-specific init, carry gate)
     *   0x02  Tails_Catch_Up_Flying   engine State.CATCH_UP_FLIGHT  (teleport-to-Sonic gate, sonic3k.asm:26514)
     *   0x04  Tails_FlySwim_Unknown   engine State.FLIGHT_AUTO_RECOVERY (fly-toward-Sonic + 5s timer, sonic3k.asm:26574)
     *   0x06  loc_13D4A               engine State.NORMAL (ground follow AI, sonic3k.asm:26696)
     *   0x08  loc_13F40               engine State.PANIC  (idle/standing ground, sonic3k.asm:26891)
     *   0x0A  locret_13FC0            engine State.DORMANT_MARKER (empty; used by AIZ1 intro marker)
     *   0x0C  loc_13FC2               engine State.CARRY_INIT (carry body init)
     *   0x0E  loc_13FFA               engine State.CARRYING  (carry body per-frame)
     *   0x10  loc_1408A               engine State.CARRY_FLYOFF (solo-leader carrier fly-off + self-delete)
     *   0x12  Obj_MGZ2_BossTransition engine State.MGZ_RESCUE_WAIT
     *   0x14-0x22  super/Knuckles/2P variants — not modelled
     * </pre>
     *
     * <p>Note: earlier versions of this file mapped 0x02 and 0x04 to SPAWNING and
     * APPROACHING respectively. Those engine states are behavioural inventions
     * (despawn-respawn flow, approach strategy) that the ROM doesn't have a
     * matching routine for; hydrating them from a recorded CPU routine byte was
     * never semantically correct. Prefer to leave hydration undefined for
     * engine-only states until there's a concrete trace that exercises them.
     */
    private static State mapRomCpuRoutine(int cpuRoutine) {
        return switch (cpuRoutine) {
            case 0x00 -> State.INIT;
            case 0x02 -> State.CATCH_UP_FLIGHT;
            case 0x04 -> State.FLIGHT_AUTO_RECOVERY;
            case 0x06 -> State.NORMAL;
            case 0x08 -> State.PANIC;
            case 0x0A -> State.DORMANT_MARKER;
            case 0x12 -> State.MGZ_RESCUE_WAIT;
            case 0x0C -> State.CARRY_INIT;
            case 0x0E, 0x20 -> State.CARRYING;
            case 0x10 -> State.CARRY_FLYOFF;
            default -> throw new IllegalArgumentException(
                    "Unsupported ROM Tails CPU routine: 0x"
                            + Integer.toHexString(cpuRoutine));
        };
    }

    private int romCpuRoutineForState(State state) {
        SidekickCpuRules rules = sidekickCpuRulesOrNull();
        boolean usesS3kCatchUpRoutines = rules != null && rules.sidekickRespawnEntersCatchUpFlight();
        return switch (state) {
            case INIT -> 0x00;
            case SPAWNING -> usesS3kCatchUpRoutines ? -1 : 0x02;
            case APPROACHING -> usesS3kCatchUpRoutines ? -1 : 0x04;
            case CATCH_UP_FLIGHT -> 0x02;
            case FLIGHT_AUTO_RECOVERY -> 0x04;
            case DEAD_FALLING -> 0x06;
            case NORMAL -> 0x06;
            case PANIC -> 0x08;
            case DORMANT_MARKER -> 0x0A;
            case CARRY_INIT -> carryTrigger != null && carryTrigger.usesMgzBossTransitionControl()
                    ? 0x14 : 0x0C;
            case CARRYING -> carryTrigger != null && carryTrigger.usesMgzBossTransitionControl()
                    ? (mgzCarryIntroAscend ? 0x16 : 0x18)
                    : 0x0E;
            case CARRY_FLYOFF -> 0x10;
            case MGZ_RESCUE_WAIT -> 0x12;
            default -> -1;
        };
    }

    public boolean getInputUp() { return inputUp; }
    public boolean getInputDown() { return inputDown; }
    public boolean getInputLeft() { return inputLeft; }
    public boolean getInputRight() { return inputRight; }
    public boolean getInputJumpPress() { return inputJumpPress; }

    /** Package-private: allows respawn strategies to steer and jump toward the leader. */
    void setApproachInput(int dx, boolean jump, boolean jumpPress) {
        inputLeft = dx < 0;
        inputRight = dx > 0;
        inputJump = jump;
        inputJumpPress = jumpPress;
    }
    public boolean getInputJump() { return inputJump; }
    public State getState() { return state; }
    public boolean isApproaching() { return state == State.APPROACHING; }

    public int getMinXBound(int fallback) {
        return minXBound == Integer.MIN_VALUE ? fallback : minXBound;
    }

    public int getMaxXBound(int fallback) {
        return maxXBound == Integer.MIN_VALUE ? fallback : maxXBound;
    }

    public int getMinYBound(int fallback) {
        return minYBound == Integer.MIN_VALUE ? fallback : minYBound;
    }

    public int getMaxYBound(int fallback) {
        return maxYBound == Integer.MIN_VALUE ? fallback : maxYBound;
    }

    /**
     * Captures the leader's current centre coordinates as the level-start spawn
     * anchor. Invoked from {@code LevelManager.spawnSidekicks} (the engine
     * analogue of ROM {@code SpawnLevelMainSprites_SpawnPlayers},
     * sonic3k.asm:8391-8401), while the leader is still at its spawn position
     * before any LevelLoop physics tick. {@link #applyLevelStartSidekickPlacement}
     * then anchors the deferred sidekick placement and Pos_table prefill to
     * these coordinates instead of the live (possibly already-moved) leader
     * centre. See {@link #levelStartLeaderCentreX}.
     */
    public void captureLevelStartLeaderAnchor(int leaderCentreX, int leaderCentreY) {
        this.levelStartLeaderCentreX = leaderCentreX;
        this.levelStartLeaderCentreY = leaderCentreY;
    }

    /**
     * Adopts the ROM-owned Pos_table/Stat_table prefill already written for this
     * controller's direct leader during level assembly. Consumed by the next INIT
     * placement; it does not authorize trace data or bootstrap placement.
     */
    public void adoptLevelStartLeaderHistoryPrefill() {
        levelStartLeaderHistoryPrefillPending = true;
    }

    /**
     * Re-captures the spawn anchor from the leader's own current position.
     *
     * <p>ROM {@code InitPlayers} copies the sidekick's spawn coordinates from
     * {@code MainCharacter+x_pos/y_pos} and then applies {@code -$20 / +4}
     * (docs/s2disasm/s2.asm:5191-5195). It reads the leader's <em>actual</em>
     * position, never the zone's start-location table: {@code LevelSizeLoad}
     * establishes that position either from {@code StartLocations} or, when
     * {@code Last_star_pole_hit} is non-zero, from {@code Obj79_LoadData}'s
     * {@code Saved_x_pos/Saved_y_pos} checkpoint restore
     * (docs/s2disasm/s2.asm:14773-14790, :44774-44778), and InitPlayers runs
     * afterwards (docs/s2disasm/s2.asm:4945) without distinguishing the two.
     * Anchoring to the leader therefore covers both entry kinds with one rule.
     */
    /** The leader's current centre X, for spawn-anchor branch selection. */
    public int leaderCentreX() {
        return leader.getCentreX();
    }

    public void captureLevelStartLeaderAnchorFromLeaderPosition() {
        captureLevelStartLeaderAnchor(leader.getCentreX(), leader.getCentreY());
    }

    public void setLevelBounds(Integer minX, Integer maxX, Integer maxY) {
        setLevelBounds(minX, maxX, null, maxY);
    }

    public void setLevelBounds(Integer minX, Integer maxX, Integer minY, Integer maxY) {
        if (minX != null) {
            minXBound = minX;
        }
        if (maxX != null) {
            maxXBound = maxX;
        }
        if (minY != null) {
            minYBound = minY;
        }
        if (maxY != null) {
            maxYBound = maxY;
        }
    }

    /**
     * Installs the game-specific carry trigger. Null (default) disables the
     * carry state machine; S1/S2 game modules pass null and the driver behaves
     * as before.
     */
    public void setCarryTrigger(SidekickCarryTrigger trigger) {
        this.carryTrigger = trigger;
        mgzReleasedChaseLatched = false;
    }

    /**
     * Marks this controller as driving a throwaway intro carrier (ROM
     * SpawnLevelMainSprites loc_68D8 Player_2 spawn for a solo leader). When set,
     * the carry release routes to {@link State#CARRY_FLYOFF} and the sprite is
     * removed once it flies off-screen, rather than entering the normal follow AI.
     */
    public void setTransientCarrySidekick(boolean value) {
        this.transientCarrySidekick = value;
    }

    public boolean isTransientCarrySidekick() {
        return transientCarrySidekick;
    }

    /** True once a CARRY_FLYOFF carrier has left the screen and been removed. */
    public boolean isTransientFlyoffDespawned() {
        return transientFlyoffDespawned;
    }

    /**
     * True while Tails is actively carrying Sonic in flight (ROM
     * Flying_carrying_Sonic_flag). Used by PlayableSpriteMovement.applyGravity
     * to substitute Tails's flight gravity (+0x08/frame, Tails_Move_FlySwim
     * loc_1488C in sonic3k.asm:27673) for the standard +0x38 air gravity.
     */
    public boolean isFlyingCarrying() {
        return carryController().isCarryingMainCharacter();
    }

    public boolean usesFlyingCarryMovement() {
        if (sidekick.isHurt() || sidekick.getDead() || PlayableSpriteInternalAccess.hasPrimaryDrowningRoutine(sidekick)) {
            return false;
        }
        return carryController().isCarryingMainCharacter()
                // ROM routine $10 (loc_1408A) keeps the throwaway carrier in
                // Tails_FlyingSwimming: the A/B/C flaps injected by
                // updateCarryFlyoff drive the same Tails_Move_FlySwim ascent
                // (applyFlyingCarryVerticalVelocity) as the carry, so it flies up
                // instead of sinking under plain +0x08 flight gravity.
                || state == State.CARRY_FLYOFF
                || (state == State.CARRYING
                && carryTrigger != null
                && carryTrigger.usesMgzBossTransitionControl());
    }

    public SidekickCpuRewindExtra captureRewindState() {
        TailsCarryController.Snapshot carrySnapshot = carryController().capture();
        return new SidekickCpuRewindExtra(
                state,
                deadFallingRomCpuRoutine,
                despawnCounter,
                frameCounter,
                controlCounter,
                controller2Held,
                controller2Logical,
                inputUp,
                inputDown,
                inputLeft,
                inputRight,
                inputJump,
                inputJumpPress,
                jumpingFlag,
                minXBound,
                maxXBound,
                minYBound,
                maxYBound,
                lastInteractObjectId,
                diagnosticS3kInteractWord,
                normalFrameCount,
                approachFrameCount,
                sidekickCount,
                deferredDespawnDeadFallContinuingThisFrame,
                levelStartLeaderHistoryPrefillPending,
                bootstrapPreludePlacementApplied,
                controller2SignedLocked,
                nativeEndingPosePending,
                latestNormalStepDiagnostics,
                carrySnapshot.latchX(),
                carrySnapshot.latchY(),
                carrySnapshot.carrying(),
                carrySnapshot.parentagePending(),
                carrySnapshot.cooldown(),
                mgzCarryIntroAscend,
                mgzCarryFlapTimer,
                mgzReleasedChaseLatched,
                mgzReleasedChaseXAccel,
                mgzReleasedChaseYAccel,
                flightTimer,
                catchUpTargetX,
                catchUpTargetY,
                initialPresentationSuppressed,
                initialPresentationWasHidden);
    }

    public void restoreRewindState(SidekickCpuRewindExtra snapshot) {
        restoreRewindScalars(snapshot);
        restoreLegacyCarryRewindState(snapshot);
    }

    void restoreLogicalLatches(int held, int pressed) {
        diagnosticCtrl2HeldLatch = held;
        diagnosticCtrl2PressedLatch = pressed;
        diagnosticPreObjectCtrl2Frame = -1;
    }

    void restoreRewindScalars(SidekickCpuRewindExtra snapshot) {
        manualInputAppliedThisTick = false;
        // Not captured: SpriteManager sweeps a carrier in the update that sets this
        // loc_140AC deletion marker, so a captured carrier is still live. Re-admitting
        // the departed sprite must not inherit the marker and be swept again.
        transientFlyoffDespawned = false;
        state = snapshot.state();
        deadFallingRomCpuRoutine = snapshot.deadFallingRomCpuRoutine();
        despawnCounter = snapshot.despawnCounter();
        frameCounter = snapshot.frameCounter();
        controlCounter = snapshot.controlCounter();
        controller2Held = snapshot.controller2Held();
        controller2Logical = snapshot.controller2Logical();
        inputUp = snapshot.inputUp();
        inputDown = snapshot.inputDown();
        inputLeft = snapshot.inputLeft();
        inputRight = snapshot.inputRight();
        inputJump = snapshot.inputJump();
        inputJumpPress = snapshot.inputJumpPress();
        jumpingFlag = snapshot.jumpingFlag();
        minXBound = snapshot.minXBound();
        maxXBound = snapshot.maxXBound();
        minYBound = snapshot.minYBound();
        maxYBound = snapshot.maxYBound();
        lastInteractObjectId = snapshot.lastInteractObjectId();
        diagnosticS3kInteractWord = snapshot.diagnosticS3kInteractWord();
        normalFrameCount = snapshot.normalFrameCount();
        approachFrameCount = snapshot.approachFrameCount();
        sidekickCount = snapshot.sidekickCount();
        deferredDespawnDeadFallContinuingThisFrame = snapshot.deferredDespawnDeadFallContinuingThisFrame();
        levelStartLeaderHistoryPrefillPending = snapshot.levelStartLeaderHistoryPrefillPending();
        bootstrapPreludePlacementApplied = snapshot.bootstrapPreludePlacementApplied();
        controller2SignedLocked = snapshot.controller2SignedLocked();
        nativeEndingPosePending = snapshot.nativeEndingPosePending();
        latestNormalStepDiagnostics = snapshot.latestNormalStepDiagnostics();
        mgzCarryIntroAscend = snapshot.mgzCarryIntroAscend();
        mgzCarryFlapTimer = snapshot.mgzCarryFlapTimer();
        mgzReleasedChaseLatched = snapshot.mgzReleasedChaseLatched();
        mgzReleasedChaseXAccel = snapshot.mgzReleasedChaseXAccel();
        mgzReleasedChaseYAccel = snapshot.mgzReleasedChaseYAccel();
        flightTimer = snapshot.flightTimer();
        catchUpTargetX = snapshot.catchUpTargetX();
        catchUpTargetY = snapshot.catchUpTargetY();
        initialPresentationSuppressed = snapshot.initialPresentationSuppressed();
        initialPresentationWasHidden = snapshot.initialPresentationWasHidden();
    }

    private void restoreLegacyCarryRewindState(SidekickCpuRewindExtra snapshot) {
        TailsCarryController.CarryContext restoredCarryContext = snapshot.flyingCarryingFlag()
                ? (carryTrigger != null && carryTrigger.usesMgzBossTransitionControl()
                    ? TailsCarryController.CarryContext.MGZ_BOSS
                    : TailsCarryController.CarryContext.CNZ)
                : TailsCarryController.CarryContext.NONE;
        carryController().restore(new TailsCarryController.Snapshot(
                snapshot.carryLatchX(), snapshot.carryLatchY(), snapshot.flyingCarryingFlag(),
                snapshot.carryParentagePending(), snapshot.releaseCooldown(), restoredCarryContext));
    }

    public void applyFlyingCarryVerticalVelocity() {
        if (!usesFlyingCarryMovement()) {
            return;
        }
        sidekick.getTailsFlightController().updateVertical(
                inputJumpPress, sidekick.getTailsCarryController().isCarryingMainCharacter(),
                romVisibleLevelFrameCounter());
    }

    /** Test/debug accessor for the release-cooldown byte (ROM Flying_carrying_Sonic_flag+1). */
    int getReleaseCooldownForTest() { return carryController().cooldown(); }

    private TailsCarryController carryController() {
        return sidekick.getTailsCarryController();
    }

    int resolveAnimationId(CanonicalAnimation animation) {
        return sidekick.resolveAnimationId(animation);
    }

    public void reset() {
        carryController().clearAndReleaseMain();
        carryController().clearState();
        resetCpuState();
    }

    /**
     * Resets the freshly initialized Player_2 CPU globals without releasing or
     * rewriting Player_1. Native {@code Tails_Init} runs in the later SST slot
     * and cannot retroactively clear Player_1 control state established in the
     * preceding slot (sonic3k.asm:26141-26196).
     */
    public void resetForInitialProcessSpritesSlot() {
        int assemblyAnimation = sidekick.getForcedAnimationId();
        boolean preserveInitialPresentationLatch =
                initialPresentationSuppressed && sidekick.isHidden();
        boolean previousInitialPresentationWasHidden = initialPresentationWasHidden;
        carryController().clearState();
        resetCpuState();
        if (preserveInitialPresentationLatch) {
            initialPresentationSuppressed = true;
            initialPresentationWasHidden = previousInitialPresentationWasHidden;
        }
        // Tails_Init clears the CPU globals but does not write anim(a0).
        // Preserve an animation selected earlier by SpawnLevelMainSprites
        // (for example the simple falling intro's $1B).
        sidekick.setForcedAnimationId(assemblyAnimation);
    }

    private void resetCpuState() {
        diagnosticPreObjectCtrl2Frame = -1;
        state = State.INIT;
        deadFallingRomCpuRoutine = -1;
        despawnCounter = 0;
        frameCounter = 0;
        controlCounter = 0;
        manualInputAppliedThisTick = false;
        approachFrameCount = 0;
        controller2Held = 0;
        controller2Logical = 0;
        normalFrameCount = 0;
        jumpingFlag = false;
        controller2SignedLocked = false;
        nativeEndingPosePending = false;
        // Note: leader is NOT cleared — it's a structural chain relationship set at
        // construction time, not per-level state. Clearing it would break the sidekick
        // permanently since findLeader() scanning was removed in favor of explicit assignment.
        lastInteractObjectId = -1; // ROM Tails_interact_ID unset until next UpdateObjInteract
        diagnosticS3kInteractWord = 0;
        minXBound = Integer.MIN_VALUE;
        maxXBound = Integer.MIN_VALUE;
        minYBound = Integer.MIN_VALUE;
        maxYBound = Integer.MIN_VALUE;
        // A fresh load clears both logical pads (sonic3k.asm:7801-7807).
        // INIT can run under a control lock before NORMAL publishes new input.
        clearController2LogicalLatch();
        sidekick.setForcedAnimationId(-1);
        sidekick.setControlLocked(false);
        ObjectControlState.none().applyTo(sidekick);
        // carryTrigger is intentionally NOT cleared — it is level-load-scoped.
        flightTimer = 0;
        catchUpTargetX = 0;
        catchUpTargetY = 0;
        initialPresentationSuppressed = false;
        initialPresentationWasHidden = false;
    }

    /**
     * Accessor for the hydrated ROM {@code Tails_CPU_target_X} word
     * (sonic3k.asm $F70A). Surfaces the value written by {@link #hydrateFromRomCpuState}
     * and persisted in the catch-up steering field. Always masked to 16 bits.
     */
    public int targetX() {
        int value = catchUpTargetX & 0xFFFF;
        if (state == State.APPROACHING) {
            return respawnStrategy.diagnosticTargetX(value) & 0xFFFF;
        }
        return value;
    }

    /**
     * Accessor for the hydrated ROM {@code Tails_CPU_target_Y} word
     * (sonic3k.asm $F70C). Surfaces the value written by {@link #hydrateFromRomCpuState}
     * and persisted in the catch-up steering field. Always masked to 16 bits.
     */
    public int targetY() {
        int value = catchUpTargetY & 0xFFFF;
        if (state == State.APPROACHING) {
            return respawnStrategy.diagnosticTargetY(value) & 0xFFFF;
        }
        return value;
    }
}
