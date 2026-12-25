package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.PlayerControlOwners;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.sonic3k.objects.IczFreezerObjectInstance;
import com.openggf.game.sonic3k.objects.IczSnowPileObjectInstance;
import com.openggf.game.sonic3k.objects.S3kBossExplosionChild;
import com.openggf.game.sonic3k.objects.SongFadeTransitionInstance;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.Level;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.GravityDebrisChild;
import com.openggf.level.objects.MultiBucketRenderable;
import com.openggf.level.objects.MultiPieceSolidProvider;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.NativeChildSlotReservations;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SpawnCoordinateZeroScalarArgsRewindRecreatable;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseProvider.TouchRegion;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.SwingMotion;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.PlayableArchetype;
import com.openggf.physics.Direction;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ice Cap Zone Act 2 end boss (object 0xBD).
 *
 * <p>ROM anchor: {@code Obj_ICZEndBoss} in {@code sonic3k.asm}. This ports the
 * parent state machine around {@code loc_71C16..loc_722C6}: shared boss-camera
 * entry gate, descent, swing/frost-puff attack loop, hit flash, and the fixed
 * egg-capsule handoff after defeat.
 */
public final class IczEndBossInstance extends AbstractBossInstance
        implements MultiPieceSolidProvider, SpawnRewindRecreatable,
        MultiBucketRenderable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // The native pilot/escape-ship owner includes robotnikShipFlyingRight as well as the parent render bit.
        return robotnikShipFlipX() ? ObjectVisualFacing.Basis.RIGHT : ObjectVisualFacing.Basis.LEFT;
    }

    // Player-only native control tail; directing must not advance this controller's
    // routine, timers, world flags, camera or level transition.
    private final PlayerControlOwners visualControlOwners = new PlayerControlOwners();

    @Override
    public void releasePlayersForVisualDirection() {
        for (var player : visualControlOwners.players()) {
            ObjectControlState.none().applyTo(player);
        }
        visualControlOwners.clear();
    }

    private static final int ROUTINE_INIT = 0x00;
    private static final int ROUTINE_DESCEND = 0x02;
    private static final int ROUTINE_SWING = 0x04;
    private static final int ROUTINE_DEFEAT_RISE = 0x06;

    private static final int HIT_COUNT = 8;
    private static final int COLLISION_SIZE = 0x0F;
    private static final int INVULNERABILITY_TIME = 0x20;
    private static final int BOSS_PALETTE_LINE = 1;
    private static final int BODY_PALETTE_BASE = 1;
    private static final int ROBOTNIK_SHIP_PALETTE_LINE = 0;

    private static final int CAMERA_RANGE_MIN_Y = 0x02F8;
    private static final int CAMERA_RANGE_MAX_Y = 0x06F8;
    private static final int CAMERA_RANGE_MIN_X = 0x4340;
    private static final int CAMERA_RANGE_MAX_X = 0x4490;
    private static final int ARENA_LOCK_Y = 0x05F8;
    private static final int ARENA_LOCK_X = 0x4390;
    private static final int CAPSULE_CAMERA_MAX_X = ARENA_LOCK_X + 0x130;
    private static final int FINAL_CAMERA_MAX_X = 0x47C0;
    private static final int BOSS_GATE_FADE_TIME = 2 * 60;

    private static final int DESCEND_TIME = 0xCF;
    private static final int SWING_WAIT_TIME = 0x3F;
    private static final int HORIZONTAL_TRAVEL_TIME = 0x17F;
    private static final int DEFEAT_RISE_TIME = 0x7F;
    private static final int DEFEAT_SHELL_RELEASE_WAIT = 0x3F;
    private static final int DEFEAT_CAPSULE_HANDOFF_WAIT = (2 * 60) - 1;
    private static final int DAMAGED_PHASE_HIT_COUNT = 2;
    private static final int DAMAGED_RISE_TIME = 0x7F;
    private static final int DAMAGED_TOP_FRAME = 4;
    private static final int DAMAGED_TOP_STEAM_DISABLED = -2;
    private static final int DAMAGED_TOP_STEAM_INITIAL_TIME = 0x0E;
    private static final int DAMAGED_TOP_STEAM_REPEAT_TIME = 0x17;
    private static final int SWING_MAX_VELOCITY = 0xC0;

    private static final int PARENT_FLAG_SWING_DOWN = 1;
    private static final int PARENT_FLAG_FROST_PUFF = 1 << 1;
    private static final int PARENT_FLAG_SIDE_TOGGLE = 1 << 2;
    private static final int PARENT_FLAG_DEFEATED = 1 << 4;
    private static final int ROBOTNIK_SHIP_FRAME = 0x09;
    private static final int ROBOTNIK_SHIP_ESCAPE_FRAME = 0x0A;
    private static final int ROBOTNIK_SHIP_FLAME_FRAME = 0x06;
    private static final int ROBOTNIK_SHIP_FLAME_DX = 0x1E;
    private static final int ROBOTNIK_HEAD_Y_OFFSET = -0x1C;
    private static final int ROBOTNIK_SHIP_ESCAPE_VELOCITY = 0x0300;
    private static final int ROBOTNIK_SHIP_ESCAPE_TIME = 0x0100;
    private static final int FOLDED_SHIP_CHILD_INDEX = 0;
    private static final int BOTTOM_CHILD_DY = 0x2D;
    private static final int BOTTOM_HURT_CHILD_DY = 0x08;
    private static final int BOTTOM_HURT_FLAGS = 0x9B;
    private static final SolidObjectParams BOTTOM_SOLID_PARAMS = new SolidObjectParams(0x23, 4, 0x0A);
    // Check_PlayerInRange tables encode (start offset, extent), so
    // {-0x18, 0x30} and {-0x10, 0x20} end at +0x18 and +0x10.
    private static final int FROST_CAPTURE_NORMAL_MIN_X = -0x18;
    private static final int FROST_CAPTURE_NORMAL_MAX_X = 0x18;
    private static final int FROST_CAPTURE_NORMAL_MIN_Y = -0x18;
    private static final int FROST_CAPTURE_NORMAL_MAX_Y = 0x18;
    private static final int FROST_CAPTURE_TOP_MIN_X = -0x10;
    private static final int FROST_CAPTURE_TOP_MAX_X = 0x10;
    private static final int FROST_CAPTURE_TOP_MIN_Y = -0x10;
    private static final int FROST_CAPTURE_TOP_MAX_Y = 0x10;
    private static final int MIDDLE_CHILD_INDEX = 1;
    private static final int BOTTOM_CHILD_INDEX = 2;
    private static final int MIDDLE_CHILD_SHIFT_TIME = 0x24;
    private static final int BOTTOM_CHILD_SHIFT_TIME = 0x42;
    private static final int[] HIT_FLASH_COLOR_INDICES = {0x0A, 0x0E};
    private static final int[] HIT_FLASH_NORMAL_COLORS = {0x020, 0x644};
    private static final int[] HIT_FLASH_BRIGHT_COLORS = {0xEEE, 0xAAA};

    private static final int[] FROST_PATTERN = {
            0, 2, 4, 2, 0, 2, 4, 2, 0, 2, 0, 2, 4, 2, 2, 4
    };
    private static final int[][] STRUCTURAL_CHILD_SPECS = {
            {0x18, 0x07, 3, 0},
            {0, 0x0B, 1, MIDDLE_CHILD_SHIFT_TIME},
            {0, 0x2D, 2, BOTTOM_CHILD_SHIFT_TIME}
    };
    private static final int FOLDED_NATIVE_CHILD_SST_COUNT = 6;
    /** The six folded structural SSTs at the front of the placed parent's reserved-child ledger. */
    private static final int STRUCTURAL_PREFIX = FOLDED_NATIVE_CHILD_SST_COUNT;
    // ChildObjDat_7233E creates the middle, bottom-solid, and bottom-hurt
    // children in slots 2, 3, and 5 of the folded six-slot group. They delete
    // themselves when the parent enters its damaged rise; the ship, top body,
    // and head slots remain live for the rest of the arena.
    private static final int FOLDED_TOP_CHILD_INDEX = 1;
    private static final int FOLDED_MIDDLE_CHILD_INDEX = 2;
    private static final int FOLDED_HEAD_CHILD_INDEX = 4;
    private static final int BOTTOM_STRUCTURAL_CHILD_RESERVED_INDEX = 3;
    private static final int FOLDED_BOTTOM_HURT_CHILD_INDEX = 5;
    private static final int EXTENDED_CAPTURE_PENDING = 1;
    private static final int EXTENDED_CAPTURE_READY = 2;
    private static final int EXTENDED_CAPTURE_PENDING_BEFORE_SOLID = 3;
    private static final int EXTENDED_CAPTURE_READY_BEFORE_SOLID = 4;
    private static final int EXTENDED_CAPTURE_PHASE = 0;
    private static final int EXTENDED_CAPTURE_SOURCE_X = 1;
    private static final int EXTENDED_CAPTURE_SOURCE_SLOT = 2;
    private static final int[][] FROST_OFFSETS_FRAME_0 = {
            {-0x50, 0x14}, {-0x40, 0x14}, {-0x48, 0x04}, {-0x40, 0x04},
            {-0x34, 0x0C}, {-0x24, 0x08}, {-0x1C, 0x04}
    };
    private static final int[][] FROST_OFFSETS_FRAME_2 = {
            {0x08, 0x40}, {0, 0x3C}, {-0x10, 0x40}, {-0x08, 0x3C},
            {-0x04, 0x34}, {-0x04, 0x28}
    };
    private static final int[][] FROST_OFFSETS_FRAME_4 = {
            {0x50, 0x14}, {0x40, 0x14}, {0x48, 0x04}, {0x40, 0x04},
            {0x34, 0x0C}, {0x24, 0x08}, {0x1C, 0x04}
    };
    private static final int[][] FROST_OFFSETS_FRAME_6 = {
            {0x18, -0x04}, {0x14, 0}, {0x10, -0x08}, {0x08, -0x04}
    };
    private static final int[] FROST_INITIAL_TIMERS_FRAME_0 = {0x11, 0x0E, 0x0B, 0x08, 0x05, 0x02, -1};
    private static final int[] FROST_INITIAL_TIMERS_FRAME_2 = {0x0E, 0x0B, 0x08, 0x05, 0x02, -1};
    private static final int[] FROST_INITIAL_TIMERS_FRAME_4 = FROST_INITIAL_TIMERS_FRAME_0;
    private static final int[] FROST_INITIAL_TIMERS_FRAME_6 = {0x08, 0x05, 0x02, -1};
    private static final int[][] FROST_SCRIPT_SMALL = {
            {0x05, 1}, {0x05, 1}, {0x06, 1}, {0x07, 2}, {0x08, 3}, {0x09, 4}, {0x0A, 5}
    };
    private static final int[][] FROST_SCRIPT_LARGE = {
            {0x0B, 2}, {0x0B, 2}, {0x0C, 3}, {0x0D, 4}, {0x0E, 5}, {0x0F, 6}
    };
    private static final int[][] FROST_SCRIPT_TOP = {
            {0x10, 1}, {0x10, 1}, {0x11, 1}, {0x12, 2}, {0x13, 2}, {0x14, 2}, {0x15, 2}
    };
    private static final int[][] DEFEAT_DEBRIS_OFFSETS = {
            {-0x14, 0x04}, {0x0C, 0x04}, {0, 0x1C}
    };
    private static final int[][] DEFEAT_DEBRIS_VELOCITIES = {
            {-0x100, -0x100}, {0x100, -0x100}, {-0x200, -0x100}
    };

    private int routineTimer;
    private int swingTimer;
    private int platformToggleTimer;
    private int frostPatternIndex;
    private int parentFlags;
    private int mappingFrame;
    private int frostSelector;
    private int swingAmplitude;
    private int hitFlashTimer;
    private boolean hitFlashBright;
    private boolean arenaGateInitialized;
    private boolean arenaGateComplete;
    /**
     * sub_85D6A/loc_85CA4 progress, captured in place so a recreated owner
     * resumes a partially closed arena instead of completing a reset gate.
     */
    private final S3kSharedBossCameraGate arenaCameraGate = new S3kSharedBossCameraGate();
    private WaitCallback waitCallback;
    private StructuralChildElement[] structuralChildren;
    private int structuralBottomChildSlot;
    private List<EffectChild> effectChildren;
    // Scratch is derived from the restored authoritative list on every pass.
    private transient List<EffectChild> effectUpdateOrder = new ArrayList<>();
    private transient List<EffectChild> effectDrawOrder = new ArrayList<>();
    private transient java.util.Set<EffectChild> effectUpdateMembers =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private int defeatTimer;
    private int damagedRiseTimer;
    private int damagedTopSteamTimer;
    private int damagedTopSteamEmissionCount;
    private boolean damagedTopSteamTimerJustArmed;
    private boolean damagedFinalPhase;
    private boolean damagedFinalPhasePending;
    private boolean defeatStarted;
    private boolean defeatShellReleased;
    private boolean defeatHandoffComplete;
    private boolean lastSideToggle;
    private int[] structuralChildSlots;
    private int pendingFrostCaptureMask;
    private int readyFrostCaptureMask;
    private int pendingBeforeSolidFrostCaptureMask;
    private int readyBeforeSolidFrostCaptureMask;
    private AbstractPlayableSprite nativeP1FrostCaptureOwner;
    private AbstractPlayableSprite nativeP2FrostCaptureOwner;
    private int pendingFrostCaptureP1SourceX;
    private int pendingFrostCaptureP2SourceX;
    private int readyFrostCaptureP1SourceX;
    private int readyFrostCaptureP2SourceX;
    private int pendingFrostCaptureP1SourceSlot;
    private int pendingFrostCaptureP2SourceSlot;
    private int readyFrostCaptureP1SourceSlot;
    private int readyFrostCaptureP2SourceSlot;
    private int pendingBeforeSolidFrostCaptureP1SourceX;
    private int pendingBeforeSolidFrostCaptureP2SourceX;
    private int readyBeforeSolidFrostCaptureP1SourceX;
    private int readyBeforeSolidFrostCaptureP2SourceX;
    private int pendingBeforeSolidFrostCaptureP1SourceSlot;
    private int pendingBeforeSolidFrostCaptureP2SourceSlot;
    private int readyBeforeSolidFrostCaptureP1SourceSlot;
    private int readyBeforeSolidFrostCaptureP2SourceSlot;
    private Map<AbstractPlayableSprite, int[]> extendedFrostCaptures;
    private int robotnikShipX;
    private int robotnikShipXFixed;
    private int robotnikShipY;
    private int robotnikShipFrame;
    private int robotnikHeadFrame;
    private int robotnikHeadAnimTimer;
    private boolean robotnikShipVisible;
    private boolean robotnikShipEscaping;
    private boolean robotnikShipFlyingRight;
    private boolean robotnikShipDeleted;
    private boolean robotnikShipFlameVisible;
    private int robotnikShipEscapeTimer;
    private int shipExplosionSlot = -1;
    private int shipFlameSlot = -1;
    private int shipExplosionWait;

    private enum WaitCallback {
        NONE,
        ENTER_SWING,
        SET_SIDE_TOGGLE,
        START_HORIZONTAL_TRAVEL,
        EMIT_FROST_PUFF,
        CLEAR_FROST_PUFF
    }

    private enum EffectAnchor {
        PARENT,
        TOP_CHILD,
        BOTTOM_CHILD
    }

    private record AnchorPoint(int x, int y, boolean flipX, boolean flipY) {
    }

    public IczEndBossInstance(ObjectSpawn spawn) {
        super(spawn, "ICZEndBoss");
    }

    @Override
    protected void initializeBossState() {
        state.x = spawn.x();
        state.y = spawn.y();
        state.xFixed = state.x << 16;
        state.yFixed = state.y << 16;
        state.xVel = 0;
        state.yVel = 0x80;
        state.routine = ROUTINE_INIT;
        state.hitCount = HIT_COUNT;
        routineTimer = DESCEND_TIME;
        swingTimer = 0;
        platformToggleTimer = 0;
        frostPatternIndex = 0;
        parentFlags = 0;
        mappingFrame = 0;
        frostSelector = 0;
        swingAmplitude = 0;
        hitFlashTimer = 0;
        hitFlashBright = false;
        arenaGateInitialized = false;
        arenaGateComplete = false;
        // The base constructor runs this before the gate field is initialized.
        // The first arena update starts the lock.
        waitCallback = WaitCallback.NONE;
        structuralChildren = createStructuralChildren();
        structuralBottomChildSlot = -1;
        structuralChildSlots = null;
        effectChildren = new ArrayList<>();
        defeatTimer = 0;
        damagedRiseTimer = 0;
        damagedTopSteamTimer = DAMAGED_TOP_STEAM_DISABLED;
        damagedTopSteamEmissionCount = 0;
        damagedTopSteamTimerJustArmed = false;
        damagedFinalPhase = false;
        damagedFinalPhasePending = false;
        defeatStarted = false;
        defeatShellReleased = false;
        defeatHandoffComplete = false;
        lastSideToggle = false;
        pendingFrostCaptureMask = 0;
        readyFrostCaptureMask = 0;
        pendingBeforeSolidFrostCaptureMask = 0;
        readyBeforeSolidFrostCaptureMask = 0;
        nativeP1FrostCaptureOwner = null;
        nativeP2FrostCaptureOwner = null;
        pendingFrostCaptureP1SourceX = 0;
        pendingFrostCaptureP2SourceX = 0;
        readyFrostCaptureP1SourceX = 0;
        readyFrostCaptureP2SourceX = 0;
        pendingFrostCaptureP1SourceSlot = -1;
        pendingFrostCaptureP2SourceSlot = -1;
        readyFrostCaptureP1SourceSlot = -1;
        readyFrostCaptureP2SourceSlot = -1;
        pendingBeforeSolidFrostCaptureP1SourceX = 0;
        pendingBeforeSolidFrostCaptureP2SourceX = 0;
        readyBeforeSolidFrostCaptureP1SourceX = 0;
        readyBeforeSolidFrostCaptureP2SourceX = 0;
        pendingBeforeSolidFrostCaptureP1SourceSlot = -1;
        pendingBeforeSolidFrostCaptureP2SourceSlot = -1;
        readyBeforeSolidFrostCaptureP1SourceSlot = -1;
        readyBeforeSolidFrostCaptureP2SourceSlot = -1;
        if (extendedFrostCaptures == null) {
            extendedFrostCaptures = new IdentityHashMap<>();
        } else {
            extendedFrostCaptures.clear();
        }
        robotnikShipX = state.x;
        robotnikShipXFixed = state.x << 8;
        robotnikShipY = state.y;
        robotnikShipFrame = ROBOTNIK_SHIP_FRAME;
        robotnikHeadFrame = 0;
        robotnikHeadAnimTimer = 0;
        robotnikShipVisible = false;
        robotnikShipEscaping = false;
        robotnikShipFlyingRight = false;
        robotnikShipDeleted = false;
        robotnikShipFlameVisible = false;
        robotnikShipEscapeTimer = 0;
        shipExplosionSlot = shipFlameSlot = -1;
        shipExplosionWait = 0;
    }

    @Override
    protected void updateBossLogic(int vIntRunCount, PlayableEntity player) {
        // Native smoke children execute after the bottom solid child. Promote
        // last pass's folded overlap so this pass's solid checkpoint can carry
        // the rider before the later-slot capture publishes object_control.
        int promotedCaptureMask = pendingFrostCaptureMask;
        readyFrostCaptureMask |= promotedCaptureMask;
        if ((promotedCaptureMask & 1) != 0) {
            readyFrostCaptureP1SourceX = pendingFrostCaptureP1SourceX;
            readyFrostCaptureP1SourceSlot = pendingFrostCaptureP1SourceSlot;
        }
        if ((promotedCaptureMask & 2) != 0) {
            readyFrostCaptureP2SourceX = pendingFrostCaptureP2SourceX;
            readyFrostCaptureP2SourceSlot = pendingFrostCaptureP2SourceSlot;
        }
        pendingFrostCaptureMask = 0;
        promoteExtendedFrostCaptures();
        applyPendingBeforeSolidFrostCaptures(player);
        updateHitFlash();
        if (!arenaGateComplete) {
            updateArenaGate();
            updateRobotnikShip();
            return;
        }

        if (defeatStarted) {
            updateDefeat();
            return;
        }

        switch (state.routine) {
            case ROUTINE_INIT -> {
                // Obj_ICZEndBoss creates ChildObjDat_72336/7233E only after
                // the shared camera/fade gate hands control to loc_71C36.
                // Reserving earlier misses the arena's already-live snow slots
                // and gives the folded children the wrong SST execution phase.
                ensureStructuralChildSlots();
                enterDescend();
            }
            case ROUTINE_DESCEND -> {
                moveWithVelocity();
                tickWait();
            }
            case ROUTINE_SWING -> updateSwingLoop(player);
            case ROUTINE_DEFEAT_RISE -> updateDamagedRise();
            default -> {
            }
        }
        if (state.hitCount == 0) {
            // loc_71C16 (sonic3k.asm:150671-150676) finishes movement before
            // sub_7225C (sonic3k.asm:151275-151279) installs the fade at
            // loc_722C6 (sonic3k.asm:151311-151322). Its timer starts next pass.
            startDefeat();
        } else if (damagedFinalPhasePending) {
            // loc_71C16 runs the routine dispatch first and only then sub_7225C,
            // which writes routine 6, $3C=$7F and $3B for the hit taken in this
            // frame's earlier Touch_Response; the hit frame's swing therefore
            // still moves the craft (sonic3k.asm:150672-150676,151275-151285).
            damagedFinalPhasePending = false;
            startDamagedFinalPhase();
        }
        int bottomX = structuralChildren == null ? state.x : structuralChildren[BOTTOM_CHILD_INDEX].x;
        updateStructuralChildren();
        updateEffectChildren(player);
        updateRobotnikShip();
        // loc_71F30 saves the bottom's X, refreshes, and runs SolidObjectFull
        // even on the pass which will detach it (sonic3k.asm:150943-150963).
        if (structuralChildren != null && !defeatStarted && !structuralChildren[BOTTOM_CHILD_INDEX].detached) {
            checkpointAll(bottomX);
            if (damagedFinalPhase) {
                detachDamagedPlatforms();
            }
        }
        // The manual solid call does not invoke SolidObjectListener. Later
        // loc_7205E / loc_72092 puffs still run after the bottom slot, even
        // if the platform has broken away (sonic3k.asm:151054-151086).
        if (readyFrostCaptureMask != 0 || !extendedFrostCaptures.isEmpty()) {
            var participants = frostCaptureParticipants(player);
            discardReadyNativeCapturesWithChangedOwners(participants);
            for (var participant : participants) {
                applyReadyFrostCapture(participant, participants);
            }
        }
    }

    private void updateArenaGate() {
        if (!arenaGateInitialized) {
            if (!isCameraInRange()) {
                return;
            }
            initializeArenaGate();
            // Obj_ICZEndBoss (sonic3k.asm:150646-150661) stores loc_71C08
            // and returns. loc_85CA4 first runs on the following dispatch.
            return;
        }

        arenaGateComplete = arenaCameraGate.updateArena(
                services().camera(),
                () -> services().playMusic(Sonic3kMusic.BOSS.id));
    }

    private boolean isCameraInRange() {
        if (services().camera() == null) {
            return true;
        }
        int cameraX = NativeViewportFraming.nativeX(services().camera()) & 0xFFFF;
        int cameraY = services().camera().getY() & 0xFFFF;
        return cameraX >= CAMERA_RANGE_MIN_X && cameraX <= CAMERA_RANGE_MAX_X
                && cameraY >= CAMERA_RANGE_MIN_Y && cameraY <= CAMERA_RANGE_MAX_Y;
    }

    private void initializeArenaGate() {
        arenaGateInitialized = true;
        if (services().gameState() != null) {
            services().gameState().setCurrentBossId(Sonic3kObjectIds.ICZ_END_BOSS);
        }
        services().fadeOutMusic();
        installBossPalette();
        arenaCameraGate.beginArena(
                services().camera(),
                new S3kSharedBossCameraGate.LockBounds(
                        ARENA_LOCK_Y,
                        ARENA_LOCK_Y,
                        ARENA_LOCK_X,
                        ARENA_LOCK_X),
                BOSS_GATE_FADE_TIME);
    }

    private void stopBossSnowdustEmitter() {
        if (services().objectManager() == null) {
            return;
        }
        for (var object : services().objectManager().getActiveObjects()) {
            if (object instanceof IczSnowPileObjectInstance emitter && emitter.isSnowdustEmitter()) {
                emitter.stopSnowdustEmitter();
            }
        }
    }

    private void installBossPalette() {
        try {
            Level level = services().currentLevel();
            if (level == null) {
                return;
            }
            byte[] line = services().rom().readBytes(Sonic3kConstants.PAL_ICZ_END_BOSS_ADDR, 32);
            S3kPaletteWriteSupport.applyLine(
                    services().paletteOwnershipRegistryOrNull(),
                    level,
                    services().graphicsManager(),
                    S3kPaletteOwners.ICZ_END_BOSS,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    BOSS_PALETTE_LINE,
                    line);
        } catch (Exception ignored) {
            // Headless unit contexts often do not install a ROM-backed level.
        }
    }

    private void enterDescend() {
        state.routine = ROUTINE_DESCEND;
        routineTimer = DESCEND_TIME;
        waitCallback = WaitCallback.ENTER_SWING;
    }

    private void enterSwing() {
        state.routine = ROUTINE_SWING;
        state.yVel = 0xC0;
        swingAmplitude = 0x10;
        parentFlags &= ~PARENT_FLAG_SWING_DOWN;
        routineTimer = SWING_WAIT_TIME;
        waitCallback = WaitCallback.SET_SIDE_TOGGLE;
        swingTimer = 0x7FFF;
        platformToggleTimer = 0xBF;
    }

    private void updateSwingLoop(PlayableEntity player) {
        applySwingMotion();
        if (--swingTimer < 0) {
            state.xVel = -state.xVel;
            state.renderFlags ^= 1;
            swingTimer = HORIZONTAL_TRAVEL_TIME;
        }
        moveWithVelocity();
        // loc_71C84 seeds $46. In loc_71CC6 only a Knuckles lead cycles the
        // platform height, after motion but before Obj_Wait. The child slots
        // see this edge in the same walk (sonic3k.asm:150707-150740).
        if (PlayableArchetype.isKnuckles(player) && --platformToggleTimer < 0) {
            platformToggleTimer = 0x7F;
            parentFlags ^= PARENT_FLAG_SIDE_TOGGLE;
        }
        tickWait();
    }

    private void applySwingMotion() {
        SwingMotion.Result result = SwingMotion.update(
                swingAmplitude,
                state.yVel,
                SWING_MAX_VELOCITY,
                (parentFlags & PARENT_FLAG_SWING_DOWN) != 0);
        state.yVel = result.velocity();
        if (result.directionDown()) {
            parentFlags |= PARENT_FLAG_SWING_DOWN;
        } else {
            parentFlags &= ~PARENT_FLAG_SWING_DOWN;
        }
    }

    private void tickWait() {
        if (--routineTimer >= 0) {
            return;
        }
        runWaitCallback();
    }

    private void runWaitCallback() {
        WaitCallback callback = waitCallback;
        waitCallback = WaitCallback.NONE;
        switch (callback) {
            case ENTER_SWING -> enterSwing();
            case SET_SIDE_TOGGLE -> {
                parentFlags |= PARENT_FLAG_SIDE_TOGGLE;
                routineTimer = SWING_WAIT_TIME;
                waitCallback = WaitCallback.START_HORIZONTAL_TRAVEL;
            }
            case START_HORIZONTAL_TRAVEL -> {
                routineTimer = SWING_WAIT_TIME;
                state.xVel = -0x80;
                swingTimer = HORIZONTAL_TRAVEL_TIME;
                waitCallback = WaitCallback.EMIT_FROST_PUFF;
            }
            case EMIT_FROST_PUFF -> emitFrostPuff();
            case CLEAR_FROST_PUFF -> {
                parentFlags &= ~PARENT_FLAG_FROST_PUFF;
                routineTimer = SWING_WAIT_TIME;
                waitCallback = WaitCallback.EMIT_FROST_PUFF;
            }
            case NONE -> {
            }
        }
    }

    private void emitFrostPuff() {
        parentFlags |= PARENT_FLAG_FROST_PUFF;
        services().playSfx(Sonic3kSfx.FROST_PUFF.id);
        if (!defeatStarted && !damagedFinalPhase) {
            frostSelector = FROST_PATTERN[frostPatternIndex & 0x0F];
            frostPatternIndex = (frostPatternIndex + 1) & 0x0F;
        } else {
            frostSelector = 2;
        }
        createFrostPuffsForSelector(frostSelector, anchorForFrostSelector(frostSelector));
        waitCallback = WaitCallback.CLEAR_FROST_PUFF;
    }

    private StructuralChildElement[] createStructuralChildren() {
        StructuralChildElement[] children = new StructuralChildElement[STRUCTURAL_CHILD_SPECS.length];
        for (int i = 0; i < STRUCTURAL_CHILD_SPECS.length; i++) {
            int[] spec = STRUCTURAL_CHILD_SPECS[i];
            children[i] = new StructuralChildElement(spec[0], spec[1], spec[2], spec[3]);
        }
        return children;
    }

    private void ensureStructuralChildSlots() {
        if (structuralChildSlots != null || tryServices() == null
                || tryServices().objectManager() == null || getSlotIndex() < 0) {
            return;
        }
        // ROM loc_71C36 first creates Obj_RobotnikShip4, then three body children.
        // The ship creates its Robotnik child when slot 25 dispatches, and the
        // bottom body creates loc_720C6 when slot 28 dispatches. These six SSTs
        // remain live together (sonic3k.asm:150680-150702,150943-150976).
        // This implementation folds their rendering/behavior into the boss, but
        // must retain their allocator pressure and Process_Sprites phase.
        int[] childSlots = tryServices().objectManager().allocateChildSlotsAfter(
                spawn, FOLDED_NATIVE_CHILD_SST_COUNT, getSlotIndex());
        structuralChildSlots = childSlots;
        // The ship creates Obj_RobotnikHead after the three body slots.
        // Its first dispatch falls through to sub_67B14 for a Knuckles lead,
        // submitting one global job with no readiness wait (sonic3k.asm:
        // 150684-150700,136114-136132).
        if (childSlots.length > FOLDED_HEAD_CHILD_INDEX && childSlots[FOLDED_HEAD_CHILD_INDEX] >= 0
                && PlayableArchetype.isKnuckles(services().playerQuery().mainPlayerOrNull())) {
            try {
                if (!S3kRuntimeArtCoordinator.queueGlobalPatternModule(services(),
                        Sonic3kConstants.ART_KOSM_EGG_ROBO_HEAD_ADDR,
                        Sonic3kConstants.ART_TILE_ROBOTNIK_SHIP * 32)) {
                    throw new IllegalStateException("ICZ EggRobo head module FIFO is full");
                }
            } catch (java.io.IOException failure) {
                throw new java.io.UncheckedIOException("Unable to submit ICZ EggRobo head art", failure);
            }
        }
        structuralBottomChildSlot = childSlots.length > BOTTOM_STRUCTURAL_CHILD_RESERVED_INDEX
                ? childSlots[BOTTOM_STRUCTURAL_CHILD_RESERVED_INDEX]
                : -1;
    }

    private EffectAnchor anchorForFrostSelector(int selector) {
        return switch (selector) {
            case 0, 4 -> EffectAnchor.BOTTOM_CHILD;
            case 6 -> EffectAnchor.TOP_CHILD;
            default -> EffectAnchor.PARENT;
        };
    }

    private void createFrostPuffsForSelector(int selector, EffectAnchor anchor) {
        int[][] offsets = frostOffsetsForSelector(selector);
        if (offsets.length == 0) {
            return;
        }
        // CreateChild6_Simple searches after the emitter (sonic3k.asm:177210-177225).
        // loc_71D1E runs on the boss, but the bottom jets run on the bottom
        // body (sonic3k.asm:150754-150762,150980-150984,151008-151012,151025-151031).
        int predecessorSlot = switch (anchor) {
            case BOTTOM_CHILD -> structuralBottomChildSlot;
            case TOP_CHILD -> structuralChildSlots != null && structuralChildSlots.length > FOLDED_TOP_CHILD_INDEX
                    ? structuralChildSlots[FOLDED_TOP_CHILD_INDEX] : -1;
            case PARENT -> getSlotIndex();
        };
        if (predecessorSlot < 0) {
            predecessorSlot = getSlotIndex();
        }
        for (int i = 0; i < offsets.length; i++) {
            int[][] script = frostScriptForSubtype(selector, i);
            boolean[] ledger = new boolean[1];
            int nativeSlot = reserveEffectSlot(predecessorSlot, ledger);
            if (nativeSlot >= 0) {
                predecessorSlot = nativeSlot;
            }
            EffectChild puff = new EffectChild(offsets[i][0], offsets[i][1], script, anchor,
                    frostInitialTimerForSubtype(selector, i), nativeSlot);
            puff.ledgerReserved = ledger[0] && nativeSlot >= 0;
            effectChildren.add(puff);
            if (effectUpdateMembers != null) effectUpdateMembers.add(puff);
        }
    }

    private int[][] frostOffsetsForSelector(int selector) {
        return switch (selector) {
            case 0 -> FROST_OFFSETS_FRAME_0;
            case 2 -> FROST_OFFSETS_FRAME_2;
            case 4 -> FROST_OFFSETS_FRAME_4;
            case 6 -> FROST_OFFSETS_FRAME_6;
            default -> new int[0][0];
        };
    }

    private int frostInitialTimerForSubtype(int selector, int subtype) {
        int[] timers = switch (selector) {
            case 0 -> FROST_INITIAL_TIMERS_FRAME_0;
            case 2 -> FROST_INITIAL_TIMERS_FRAME_2;
            case 4 -> FROST_INITIAL_TIMERS_FRAME_4;
            case 6 -> FROST_INITIAL_TIMERS_FRAME_6;
            default -> new int[0];
        };
        return subtype >= 0 && subtype < timers.length ? timers[subtype] : 0;
    }

    private int[][] frostScriptForSubtype(int selector, int subtype) {
        if (selector == 6) {
            return FROST_SCRIPT_TOP;
        }
        return subtype < 4 ? FROST_SCRIPT_LARGE : FROST_SCRIPT_SMALL;
    }

    private void moveWithVelocity() {
        state.xFixed += state.xVel << 8;
        state.yFixed += state.yVel << 8;
        state.updatePositionFromFixed();
    }

    private void updateStructuralChildren() {
        if (structuralChildren == null) {
            return;
        }
        boolean flipped = (state.renderFlags & 1) != 0;
        boolean sideToggle = (parentFlags & PARENT_FLAG_SIDE_TOGGLE) != 0;
        for (StructuralChildElement child : structuralChildren) {
            if (child.detached) {
                child.updateDetached();
                continue;
            }
            child.updateShift();
            int dx = flipped ? -child.baseDx : child.baseDx;
            child.x = state.x + dx;
            child.y = state.y + child.baseDy + child.localYOffset;
            child.flipX = flipped;
        }
        // loc_71F92/loc_71EF6 arm the child shift on the flag-transition
        // dispatch, but only routine 4 (loc_71FDA/loc_71F10) changes $43 on
        // the following SST pass. Arm after this frame's shift/refresh work.
        if (sideToggle != lastSideToggle) {
            int velocity = sideToggle ? 1 : -1;
            structuralChildren[MIDDLE_CHILD_INDEX].startShift(velocity);
            structuralChildren[BOTTOM_CHILD_INDEX].startShift(velocity);
            lastSideToggle = sideToggle;
        }
        updateDamagedTopSteam();
        if (defeatStarted && !structuralChildren[0].detached) {
            // loc_71E28 refreshes the top first. Child_Draw_Sprite_FlickerMove
            // uses index $0C and mirrors the horizontal component (sonic3k.asm:
            // 150833-150841,178205-178218,179254-179275).
            var top = structuralChildren[0];
            top.detach(top.flipX ? -0x200 : 0x200, -0x200);
        }
        releaseDetachedStructuralChildSlots();
    }

    private void updateDamagedTopSteam() {
        if (!damagedFinalPhase || defeatStarted || damagedTopSteamTimer < -1) {
            return;
        }
        if (damagedTopSteamTimerJustArmed) {
            damagedTopSteamTimerJustArmed = false;
            return;
        }
        if (--damagedTopSteamTimer >= 0) {
            return;
        }
        damagedTopSteamEmissionCount++;
        createFrostPuffsForSelector(6, EffectAnchor.TOP_CHILD);
        damagedTopSteamTimer = DAMAGED_TOP_STEAM_REPEAT_TIME;
    }

    private void updateEffectChildren(PlayableEntity player) {
        if (effectChildren.isEmpty()) {
            return;
        }
        // Process_Sprites visits the real SSTs in ascending slot order. The
        // folded list is append-ordered, but AllocateObjectAfterCurrent can
        // reuse an earlier free slot on a later emission, so list order is not
        // necessarily native execution order. Preserve the public list order
        // for rewind/test inspection while using a native-order snapshot here.
        List<EffectChild> updateOrder = effectUpdateOrder;
        updateOrder.clear();
        updateOrder.addAll(effectChildren);
        effectUpdateMembers.clear();
        effectUpdateMembers.addAll(effectChildren);
        updateOrder.sort((left, right) -> Integer.compare(
                nativeEffectExecutionSlot(left), nativeEffectExecutionSlot(right)));
        try {
            for (EffectChild child : updateOrder) {
                if (!effectUpdateMembers.contains(child)) {
                    continue;
                }
                if (child.isFinished()) {
                    // loc_84600 (sonic3k.asm:177705-177710) calls the puff's
                    // Go_Delete_Sprite callback. That installs Delete_Current_Sprite
                    // for the next slot dispatch (sonic3k.asm:179227-179231).
                    releaseEffectSlot(child);
                    effectUpdateMembers.remove(child);
                    continue;
                }
                AnchorPoint anchor = resolveEffectAnchor(child.anchor);
                boolean inWaitRoutine = child.waitingToStart;
                child.update(anchor);
                capturePlayersInFrostPuff(child, player);
                // loc_7205E/loc_72092 check contact before Child_Draw_Sprite
                // reads the emitter's defeated bit. Obj_Wait can install the
                // animation routine, but reaches the draw only on its next
                // dispatch (sonic3k.asm:151037-151086,178137-178142).
                if (!inWaitRoutine && frostEmitterDefeated(child.anchor)) {
                    child.visible = false;
                    child.finished = true;
                }
            }
        } finally {
            // Stable compaction avoids repeated shifts when a puff group expires,
            // and commits earlier retirements even if a later callback fails.
            effectChildren.removeIf(child -> !effectUpdateMembers.contains(child));
            updateOrder.clear();
            effectUpdateMembers.clear();
        }
    }

    private boolean frostEmitterDefeated(EffectAnchor anchor) {
        return switch (anchor) {
            case PARENT -> defeatStarted;
            case TOP_CHILD -> structuralChildren != null && structuralChildren[0].detached;
            case BOTTOM_CHILD -> structuralChildren != null && structuralChildren[BOTTOM_CHILD_INDEX].detached;
        };
    }

    private int nativeEffectExecutionSlot(EffectChild child) {
        return child.nativeSlot >= 0 ? child.nativeSlot : Integer.MAX_VALUE;
    }

    private AnchorPoint resolveEffectAnchor(EffectAnchor anchor) {
        return switch (anchor) {
            case TOP_CHILD -> structuralChildAnchor(0);
            case BOTTOM_CHILD -> structuralChildAnchor(BOTTOM_CHILD_INDEX);
            case PARENT -> new AnchorPoint(state.x, state.y, (state.renderFlags & 1) != 0,
                    (state.renderFlags & 2) != 0);
        };
    }

    private AnchorPoint structuralChildAnchor(int index) {
        if (structuralChildren == null || index < 0 || index >= structuralChildren.length) {
            return new AnchorPoint(state.x, state.y, (state.renderFlags & 1) != 0,
                    (state.renderFlags & 2) != 0);
        }
        StructuralChildElement child = structuralChildren[index];
        return new AnchorPoint(child.x, child.y, child.flipX, false);
    }

    private void capturePlayersInFrostPuff(EffectChild child, PlayableEntity fallbackPlayer) {
        if (!child.isCaptureActive()) {
            return;
        }
        int bottomSlot = bottomStructuralChildSlot();
        boolean beforeBottomSolid = child.nativeSlot >= 0 && child.nativeSlot < bottomSlot;
        // loc_7205E / loc_72092 (sonic3k.asm:151054-151086) animate first
        // and immediately run the capture check for the new raw offset.
        boolean currentSolidCheckpoint = !beforeBottomSolid
                && (bottomSlot < 0 || child.nativeSlot > bottomSlot || child.captureWasActiveBeforeUpdate);
        List<PlayableEntity> participants = frostCaptureParticipants(fallbackPlayer);
        boolean foundCapture = false;
        for (int index = 0; index < participants.size(); index++) {
            PlayableEntity candidate = participants.get(index);
            if (candidate instanceof AbstractPlayableSprite sprite && canFrostCapture(sprite, child)) {
                foundCapture = true;
                if (index < 2) {
                    queueFrostCapture(index, sprite, child.x, child.nativeSlot,
                            beforeBottomSolid, currentSolidCheckpoint);
                } else {
                    queueExtendedFrostCapture(sprite, child.x, child.nativeSlot,
                            beforeBottomSolid, currentSolidCheckpoint);
                }
            }
        }
        if (beforeBottomSolid && foundCapture) {
            // sub_8A9E0 (sonic3k.asm:188636-188656) writes object_control and
            // allocates the block in the puff's slot pass. The later bottom
            // loc_71F30 (sonic3k.asm:150943-150954) then sees the frozen rider.
            applyPendingBeforeSolidFrostCaptures(fallbackPlayer);
        }
    }

    private void promoteExtendedFrostCaptures() {
        for (int[] capture : extendedFrostCaptures.values()) {
            if (capture[EXTENDED_CAPTURE_PHASE] == EXTENDED_CAPTURE_PENDING) {
                capture[EXTENDED_CAPTURE_PHASE] = EXTENDED_CAPTURE_READY;
            }
        }
    }

    private void queueExtendedFrostCapture(AbstractPlayableSprite player, int sourceX, int sourceSlot,
            boolean beforeBottomSolid, boolean currentSolidCheckpoint) {
        if (extendedFrostCaptures.containsKey(player)) {
            return;
        }
        int phase = beforeBottomSolid
                ? EXTENDED_CAPTURE_PENDING_BEFORE_SOLID
                : currentSolidCheckpoint ? EXTENDED_CAPTURE_READY : EXTENDED_CAPTURE_PENDING;
        extendedFrostCaptures.put(player, new int[]{phase, sourceX, sourceSlot});
    }

    private int bottomStructuralChildSlot() {
        return structuralBottomChildSlot;
    }

    private void queueFrostCapture(int participantIndex, AbstractPlayableSprite player,
            int sourceX, int sourceSlot,
            boolean beforeBottomSolid, boolean currentSolidCheckpoint) {
        int bit = 1 << participantIndex;
        int allCaptureMasks = pendingFrostCaptureMask | readyFrostCaptureMask
                | pendingBeforeSolidFrostCaptureMask | readyBeforeSolidFrostCaptureMask;
        if ((allCaptureMasks & bit) != 0) {
            return;
        }
        setNativeFrostCaptureOwner(participantIndex, player);
        if (beforeBottomSolid) {
            pendingBeforeSolidFrostCaptureMask |= bit;
            if (participantIndex == 0) {
                pendingBeforeSolidFrostCaptureP1SourceX = sourceX;
                pendingBeforeSolidFrostCaptureP1SourceSlot = sourceSlot;
            } else {
                pendingBeforeSolidFrostCaptureP2SourceX = sourceX;
                pendingBeforeSolidFrostCaptureP2SourceSlot = sourceSlot;
            }
            return;
        }
        if (currentSolidCheckpoint) {
            readyFrostCaptureMask |= bit;
            if (participantIndex == 0) {
                readyFrostCaptureP1SourceX = sourceX;
                readyFrostCaptureP1SourceSlot = sourceSlot;
            } else {
                readyFrostCaptureP2SourceX = sourceX;
                readyFrostCaptureP2SourceSlot = sourceSlot;
            }
            return;
        }
        pendingFrostCaptureMask |= bit;
        if (participantIndex == 0) {
            pendingFrostCaptureP1SourceX = sourceX;
            pendingFrostCaptureP1SourceSlot = sourceSlot;
        } else {
            pendingFrostCaptureP2SourceX = sourceX;
            pendingFrostCaptureP2SourceSlot = sourceSlot;
        }
    }

    private void applyPendingBeforeSolidFrostCaptures(PlayableEntity fallbackPlayer) {
        int promotedBeforeSolidMask = pendingBeforeSolidFrostCaptureMask;
        readyBeforeSolidFrostCaptureMask |= promotedBeforeSolidMask;
        if ((promotedBeforeSolidMask & 1) != 0) {
            readyBeforeSolidFrostCaptureP1SourceX = pendingBeforeSolidFrostCaptureP1SourceX;
            readyBeforeSolidFrostCaptureP1SourceSlot = pendingBeforeSolidFrostCaptureP1SourceSlot;
        }
        if ((promotedBeforeSolidMask & 2) != 0) {
            readyBeforeSolidFrostCaptureP2SourceX = pendingBeforeSolidFrostCaptureP2SourceX;
            readyBeforeSolidFrostCaptureP2SourceSlot = pendingBeforeSolidFrostCaptureP2SourceSlot;
        }
        pendingBeforeSolidFrostCaptureMask = 0;
        for (int[] capture : extendedFrostCaptures.values()) {
            if (capture[EXTENDED_CAPTURE_PHASE] == EXTENDED_CAPTURE_PENDING_BEFORE_SOLID) {
                capture[EXTENDED_CAPTURE_PHASE] = EXTENDED_CAPTURE_READY_BEFORE_SOLID;
            }
        }
        applyReadyBeforeSolidFrostCaptures(fallbackPlayer);
    }

    private void applyReadyBeforeSolidFrostCaptures(PlayableEntity fallbackPlayer) {
        List<PlayableEntity> participants = frostCaptureParticipants(fallbackPlayer);
        Map<AbstractPlayableSprite, Boolean> nativeCaptures = new IdentityHashMap<>();
        for (int index = 0; index < 2; index++) {
            PlayableEntity candidate = index < participants.size() ? participants.get(index) : null;
            int bit = 1 << index;
            if ((readyBeforeSolidFrostCaptureMask & bit) == 0) {
                continue;
            }
            if (!(candidate instanceof AbstractPlayableSprite sprite)
                    || sprite != nativeFrostCaptureOwner(index)) {
                readyBeforeSolidFrostCaptureMask &= ~bit;
                clearNativeFrostCaptureOwner(index);
                continue;
            }
            int[] extendedCapture = extendedFrostCaptures.get(sprite);
            if (extendedCapture != null
                    && extendedCapture[EXTENDED_CAPTURE_PHASE] == EXTENDED_CAPTURE_READY_BEFORE_SOLID) {
                // The native bit belonged to the player that occupied this
                // ROM slot when it was queued. Do not reassign it if an
                // identity-tracked extension player has since moved here.
                readyBeforeSolidFrostCaptureMask &= ~bit;
                continue;
            }
            readyBeforeSolidFrostCaptureMask &= ~bit;
            int sourceX = index == 0
                    ? readyBeforeSolidFrostCaptureP1SourceX
                    : readyBeforeSolidFrostCaptureP2SourceX;
            int sourceSlot = index == 0
                    ? readyBeforeSolidFrostCaptureP1SourceSlot
                    : readyBeforeSolidFrostCaptureP2SourceSlot;
            frostCapture(sprite, sprite.getCentreX(), sprite.getCentreY(), sourceX, sourceSlot, false);
            nativeCaptures.put(sprite, Boolean.TRUE);
            clearNativeFrostCaptureOwner(index);
        }
        applyReadyBeforeSolidExtendedFrostCaptures(participants, nativeCaptures);
    }

    private void applyReadyBeforeSolidExtendedFrostCaptures(List<PlayableEntity> participants,
            Map<AbstractPlayableSprite, Boolean> nativeCaptures) {
        for (PlayableEntity candidate : participants) {
            if (!(candidate instanceof AbstractPlayableSprite sprite)) {
                continue;
            }
            int[] capture = extendedFrostCaptures.get(sprite);
            if (capture == null
                    || capture[EXTENDED_CAPTURE_PHASE] != EXTENDED_CAPTURE_READY_BEFORE_SOLID) {
                continue;
            }
            extendedFrostCaptures.remove(sprite);
            if (!nativeCaptures.containsKey(sprite)) {
                frostCapture(sprite, sprite.getCentreX(), sprite.getCentreY(),
                        capture[EXTENDED_CAPTURE_SOURCE_X], capture[EXTENDED_CAPTURE_SOURCE_SLOT], true);
            }
        }
    }

    private void applyReadyFrostCapture(PlayableEntity player, List<PlayableEntity> participants) {
        if (!(player instanceof AbstractPlayableSprite sprite)) {
            return;
        }
        int[] extendedCapture = extendedFrostCaptures.get(sprite);
        if (extendedCapture != null && extendedCapture[EXTENDED_CAPTURE_PHASE] == EXTENDED_CAPTURE_READY) {
            for (int index = 0; index < participants.size() && index < 2; index++) {
                if (participants.get(index) == player) {
                    // A vacated native slot must not replace this player's
                    // identity-keyed source or allocation-safe extension path.
                    readyFrostCaptureMask &= ~(1 << index);
                    break;
                }
            }
            extendedFrostCaptures.remove(sprite);
            frostCapture(sprite, sprite.getCentreX(), sprite.getCentreY(),
                    extendedCapture[EXTENDED_CAPTURE_SOURCE_X], extendedCapture[EXTENDED_CAPTURE_SOURCE_SLOT], true);
            return;
        }
        for (int index = 0; index < participants.size() && index < 2; index++) {
            if (participants.get(index) == player) {
                int bit = 1 << index;
                if ((readyFrostCaptureMask & bit) != 0) {
                    readyFrostCaptureMask &= ~bit;
                    int sourceX = index == 0
                            ? readyFrostCaptureP1SourceX
                            : readyFrostCaptureP2SourceX;
                    int sourceSlot = index == 0
                            ? readyFrostCaptureP1SourceSlot
                            : readyFrostCaptureP2SourceSlot;
                    frostCapture(sprite, sprite.getCentreX(), sprite.getCentreY(), sourceX, sourceSlot, false);
                    clearNativeFrostCaptureOwner(index);
                }
                return;
            }
        }
    }

    private void discardReadyNativeCapturesWithChangedOwners(List<PlayableEntity> participants) {
        for (int index = 0; index < 2; index++) {
            int bit = 1 << index;
            if ((readyFrostCaptureMask & bit) == 0) {
                continue;
            }
            PlayableEntity current = index < participants.size() ? participants.get(index) : null;
            if (current != nativeFrostCaptureOwner(index)) {
                readyFrostCaptureMask &= ~bit;
                clearNativeFrostCaptureOwner(index);
            }
        }
    }

    private AbstractPlayableSprite nativeFrostCaptureOwner(int participantIndex) {
        return participantIndex == 0 ? nativeP1FrostCaptureOwner : nativeP2FrostCaptureOwner;
    }

    private void setNativeFrostCaptureOwner(int participantIndex, AbstractPlayableSprite player) {
        if (participantIndex == 0) {
            nativeP1FrostCaptureOwner = player;
        } else {
            nativeP2FrostCaptureOwner = player;
        }
    }

    private void clearNativeFrostCaptureOwner(int participantIndex) {
        setNativeFrostCaptureOwner(participantIndex, null);
    }

    private List<PlayableEntity> frostCaptureParticipants(PlayableEntity fallbackPlayer) {
        try {
            return services().playerQuery().playersFor(
                    ObjectPlayerParticipationPolicy.MAIN_PLUS_ENGINE_SIDEKICKS_AS_NATIVE_P2_EXTENDED);
        } catch (RuntimeException ignored) {
            return fallbackPlayer == null ? List.of() : List.of(fallbackPlayer);
        }
    }

    private boolean canFrostCapture(AbstractPlayableSprite player, EffectChild child) {
        if (player.isObjectControlled() || player.getDead() || player.isDebugMode()) {
            return false;
        }
        if (player.getInvulnerable() || player.getInvulnerableFrames() > 0 || player.getInvincibleFrames() > 0) {
            return false;
        }

        int dx = player.getCentreX() - child.x;
        int dy = player.getCentreY() - child.y;
        return dx >= child.captureMinX && dx < child.captureMaxX
                && dy >= child.captureMinY && dy < child.captureMaxY;
    }

    private void frostCapture(AbstractPlayableSprite player, int capturedX, int capturedY,
            int sourceX, int sourceSlot, boolean engineSidekickExtension) {
        boolean flipped = player.getDirection() == Direction.LEFT;
        IczFreezerObjectInstance.FrozenPlayerBlock block =
                new IczFreezerObjectInstance.FrozenPlayerBlock(player, capturedX, capturedY,
                        sourceX, flipped, true, engineSidekickExtension);
        if (engineSidekickExtension) {
            // Extra engine participants have no native player/SST pair. Keep
            // their gameplay block rewindable without changing the ROM's slot
            // pressure or depending on a free slot after the frost-puff child.
            services().objectManager().addRewindableAuxiliaryDynamicObject(block);
        }

        ObjectControlState.nativeBit7FullControl().applyTo(visualControlOwners.acquire(player));
        player.setAir(true);
        player.setXSpeed((short) 0);
        player.setYSpeed((short) 0);
        player.setGSpeed((short) 0);
        player.setAnimationId(0x1A);
        if (!engineSidekickExtension) {
            spawnFrostBlock(block, sourceSlot);
        }
    }

    private void spawnFrostBlock(IczFreezerObjectInstance.FrozenPlayerBlock block, int sourceSlot) {
        if (services().objectManager() != null && sourceSlot >= 0) {
            services().objectManager().addDynamicObjectAfterSlot(block, sourceSlot);
        } else {
            spawnDynamicObject(block);
        }
    }

    /**
     * Reserves one folded effect's native SST after its predecessor (the same raw FindNextFreeObj
     * chain as before). For the genuine placed boss the slot is recorded in the parent's
     * reserved-child ledger beyond the six folded structural SSTs, so a restore keeps it held;
     * a placed record whose owner is stale/unmanaged/ambiguous fails closed (-1, no allocator
     * mutation); only a non-placed (layoutIndex < 0) fixture keeps the legacy raw reservation.
     */
    private int reserveEffectSlot(int predecessorSlot, boolean[] ledger) {
        var manager = services().objectManager();
        if (manager == null) {
            return -1;
        }
        if (spawn.layoutIndex() >= 0) {
            // A placed record: the genuine-owner ledger is the only reservation path. A stale,
            // removed, unmanaged or ambiguous owner is rejected before any mutation and is a
            // native allocation failure (-1); it must never fall back to a raw reservation.
            try {
                int slot = NativeChildSlotReservations.reserveAfter(
                        manager, this, predecessorSlot, STRUCTURAL_PREFIX);
                ledger[0] = true;
                return slot;
            } catch (IllegalArgumentException notTheCurrentPlacedOwner) {
                return -1;
            }
        }
        // Non-placed (layoutIndex < 0) dynamic/component fixtures keep the legacy raw chain.
        return ObjectLifetimeOps.reserveFindNextFreeChildSlot(manager, predecessorSlot);
    }

    private void releaseEffectSlot(EffectChild child) {
        var manager = services().objectManager();
        if (child.nativeSlot >= 0 && manager != null) {
            if (child.ledgerReserved) {
                // Ledger slots release exactly once through the current genuine owner; a false
                // result (stale parent / already released) never falls back to a raw release.
                NativeChildSlotReservations.release(
                        manager, this, child.nativeSlot, STRUCTURAL_PREFIX);
            } else {
                manager.releaseDynamicSlot(child.nativeSlot);
            }
            child.nativeSlot = -1;
            child.ledgerReserved = false;
        }
    }

    private void updateRobotnikShip() {
        if (robotnikShipDeleted) {
            return;
        }
        robotnikShipVisible = arenaGateInitialized && !robotnikShipDeleted;
        if (robotnikShipEscaping) {
            updateRobotnikEscape();
            tickRobotnikExplosions();
            robotnikHeadFrame = 3;
            return;
        }
        robotnikShipX = state.x;
        robotnikShipXFixed = robotnikShipX << 8;
        robotnikShipY = state.y;
        robotnikShipFrame = ROBOTNIK_SHIP_FRAME;
        if (state.defeated) {
            robotnikHeadFrame = 3;
            tickRobotnikExplosions();
            return;
        }
        if (state.invulnerable) {
            robotnikHeadFrame = 2;
            return;
        }
        robotnikHeadAnimTimer++;
        robotnikHeadFrame = (robotnikHeadAnimTimer / 6) & 1;
    }

    private void updateHitFlash() {
        if (hitFlashTimer <= 0) {
            return;
        }
        hitFlashBright = !hitFlashBright;
        applyHitFlashPalette(hitFlashBright);
        hitFlashTimer--;
        if (hitFlashTimer == 0) {
            hitFlashBright = false;
            state.invulnerable = false;
            applyHitFlashPalette(false);
        }
    }

    private void applyHitFlashPalette(boolean bright) {
        try {
            Level level = services().currentLevel();
            if (level == null) {
                return;
            }
            S3kPaletteWriteSupport.applyColors(
                    services().paletteOwnershipRegistryOrNull(),
                    level,
                    services().graphicsManager(),
                    S3kPaletteOwners.ICZ_END_BOSS,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    BOSS_PALETTE_LINE,
                    HIT_FLASH_COLOR_INDICES,
                    bright ? HIT_FLASH_BRIGHT_COLORS : HIT_FLASH_NORMAL_COLORS);
        } catch (Exception ignored) {
            // Headless unit contexts often do not install a ROM-backed level.
        }
    }

    @Override
    public void onPlayerAttack(PlayableEntity player, TouchResponseResult result) {
        takeHit(false);
    }

    public void forceHitForTesting() {
        takeHit(true);
    }

    private void takeHit(boolean ignoreInvulnerability) {
        if (!arenaGateComplete || defeatStarted || state.defeated || state.hitCount == 0) {
            return;
        }
        if (state.invulnerable && !ignoreInvulnerability) {
            return;
        }
        if (--state.hitCount == 0) return;
        state.invulnerable = true;
        state.invulnerabilityTimer = INVULNERABILITY_TIME;
        hitFlashTimer = INVULNERABILITY_TIME;
        services().playSfx(getBossHitSfxId());
        onHitTaken(state.hitCount);
        if (state.hitCount == DAMAGED_PHASE_HIT_COUNT && !damagedFinalPhase) {
            damagedFinalPhasePending = true;
        }
    }

    private void startDamagedFinalPhase() {
        damagedFinalPhase = true;
        state.routine = ROUTINE_DEFEAT_RISE;
        damagedRiseTimer = DAMAGED_RISE_TIME;
        if (structuralChildren == null) {
            return;
        }
        structuralChildren[0].frame = DAMAGED_TOP_FRAME;
        damagedTopSteamTimer = DAMAGED_TOP_STEAM_INITIAL_TIME;
        damagedTopSteamTimerJustArmed = true;
    }

    private void detachDamagedPlatforms() {
        // loc_71EBE enters loc_849D8 with d0=0. loc_71F68 instead leaves
        // the two native standing bits from Displace_PlayerOffObject in d0
        // (sonic3k.asm:150880-150896,150960-150963,180142-180159). They
        // select additional rows of Obj_VelocityIndex for the bottom piece.
        var manager = services().objectManager();
        var query = services().playerQuery();
        int index = 2;
        for (var rider : query.playersFor(ObjectPlayerParticipationPolicy.MAIN_PLUS_ENGINE_SIDEKICKS_AS_NATIVE_P2_EXTENDED)) {
            if (!manager.hasObjectStandingBit(rider, this)) continue;
            if (rider == query.mainPlayerOrNull()) index += 2;
            if (rider == query.nativeP2OrNull()) index += 4;
            manager.releaseRidingObject(rider, this);
            rider.setOnObject(false);
            rider.setAir(true);
        }
        var middle = structuralChildren[MIDDLE_CHILD_INDEX];
        var bottom = structuralChildren[BOTTOM_CHILD_INDEX];
        middle.detach(0x100, -0x100);
        // Set_IndexedVelocity (sonic3k.asm:179254-179281). Refresh_ChildPosition
        // leaves both of these children's independent render directions clear.
        switch (index) {
            case 4 -> bottom.detach(-0x300, -0x200);
            case 8 -> bottom.detach(-0x400, -0x300);
            default -> bottom.detach(-0x200, -0x200);
        }
    }

    private void releaseDetachedStructuralChildSlots() {
        if (structuralChildSlots == null || services().objectManager() == null) {
            return;
        }
        // loc_720D4 deletes the bottom hurt child as soon as the parent enters
        // the damaged phase. The middle and bottom-solid children instead run
        // Obj_FlickerMove and free their SSTs only when its native cull test
        // fires; releasing them at phase entry changes the allocation order of
        // the frost children created in the meantime.
        if (damagedFinalPhase) {
            freeStructuralReservation(FOLDED_BOTTOM_HURT_CHILD_INDEX);
        }
        if (structuralChildren == null || services().camera() == null) {
            return;
        }
        int cameraX = Short.toUnsignedInt(NativeViewportFraming.nativeX(services().camera()));
        int cameraY = Short.toUnsignedInt(services().camera().getY());
        releaseStructuralChildIfGone(
                FOLDED_TOP_CHILD_INDEX, structuralChildren[0], cameraX, cameraY);
        releaseStructuralChildIfGone(
                FOLDED_MIDDLE_CHILD_INDEX, structuralChildren[MIDDLE_CHILD_INDEX], cameraX, cameraY);
        releaseStructuralChildIfGone(
                BOTTOM_STRUCTURAL_CHILD_RESERVED_INDEX, structuralChildren[BOTTOM_CHILD_INDEX], cameraX, cameraY);
    }

    private void releaseStructuralChildIfGone(
            int reservedIndex, StructuralChildElement child, int cameraX, int cameraY) {
        if (child.detached && child.isOutsideNativeFlickerBounds(cameraX, cameraY)) {
            freeStructuralReservation(reservedIndex);
        }
    }

    private void freeStructuralReservation(int reservedIndex) {
        if (structuralChildSlots[reservedIndex] >= 0) {
            services().objectManager().freeReservedChildSlot(spawn, reservedIndex);
            structuralChildSlots[reservedIndex] = -1;
            if (reservedIndex == BOTTOM_STRUCTURAL_CHILD_RESERVED_INDEX) {
                structuralBottomChildSlot = -1;
            }
        }
    }

    private void startDefeat() {
        state.hitCount = 0;
        state.defeated = true;
        defeatStarted = true;
        state.routine = ROUTINE_DEFEAT_RISE;
        state.xVel = 0;
        state.yVel = 0;
        parentFlags |= PARENT_FLAG_DEFEATED;
        // loc_722C6 installs Wait_FadeToLevelMusic while retaining the boss's
        // live $2E=$3F wait. When that expires, loc_71D80 creates the shell
        // fragments and continues through Obj_Wait with the freshly seeded
        // (2*60)-1 timer before loc_71D9E performs the capsule handoff.
        defeatTimer = DEFEAT_SHELL_RELEASE_WAIT;
        stopBossSnowdustEmitter();
        startRobotnikDefeatExplosions();
        if (services().gameState() != null) {
            // loc_722E6 (sonic3k.asm:151321-151322) stops the clock on the final hit.
            services().gameState().setBossDefeatConfirmedThisStep(true);
            services().gameState().addScore(1000);
        }
        stopLevelTimerOnBossDefeat();
    }

    private void startRobotnikDefeatExplosions() {
        // Obj_RobotnikShipMain creates the subtype-4 controller after the
        // ship, not after the arena boss (sonic3k.asm:136484-136501).
        shipExplosionSlot = reserveShipEffect();
    }

    private int reserveShipEffect() {
        if (structuralChildSlots == null || structuralChildSlots[FOLDED_SHIP_CHILD_INDEX] < 0) {
            return -1;
        }
        return reserveEffectSlot(structuralChildSlots[FOLDED_SHIP_CHILD_INDEX], new boolean[1]);
    }

    private void releaseShipEffect(int slot) {
        if (slot < 0) {
            return;
        }
        var manager = services().objectManager();
        if (spawn.layoutIndex() >= 0) {
            NativeChildSlotReservations.release(manager, this, slot, STRUCTURAL_PREFIX);
        } else {
            manager.releaseDynamicSlot(slot);
        }
    }

    private void startRobotnikEscape() {
        if (robotnikShipEscaping || robotnikShipDeleted) {
            return;
        }
        robotnikShipEscaping = true;
        robotnikShipFlyingRight = false;
        robotnikShipFlameVisible = false;
        robotnikShipFrame = ROBOTNIK_SHIP_ESCAPE_FRAME;
        robotnikShipXFixed = robotnikShipX << 8;
        robotnikShipEscapeTimer = ROBOTNIK_SHIP_ESCAPE_TIME;
    }

    private void updateRobotnikEscape() {
        robotnikShipFrame = ROBOTNIK_SHIP_ESCAPE_FRAME;
        if (!robotnikShipFlyingRight) {
            int targetY = services().camera() != null
                    ? (services().camera().getY() & 0xFFFF) + 0x40
                    : robotnikShipY;
            if (targetY >= robotnikShipY) {
                robotnikShipFlyingRight = true;
                // loc_67F1E installs speed and attempts the flame. Movement
                // starts on the next dispatch (sonic3k.asm:136514-136542).
                shipFlameSlot = reserveShipEffect();
                robotnikShipFlameVisible = shipFlameSlot >= 0;
                return;
            } else {
                robotnikShipY--;
                robotnikShipFlameVisible = false;
                return;
            }
        }
        robotnikShipXFixed += ROBOTNIK_SHIP_ESCAPE_VELOCITY;
        robotnikShipX = robotnikShipXFixed >> 8;
        if (--robotnikShipEscapeTimer < 0) {
            releaseShipEffect(shipExplosionSlot);
            releaseShipEffect(shipFlameSlot);
            shipExplosionSlot = shipFlameSlot = -1;
            if (structuralChildSlots != null) {
                freeStructuralReservation(FOLDED_SHIP_CHILD_INDEX);
                freeStructuralReservation(FOLDED_HEAD_CHILD_INDEX);
            }
            robotnikShipEscaping = false;
            robotnikShipDeleted = true;
            robotnikShipVisible = false;
            robotnikShipFlameVisible = false;
        }
    }

    private void tickRobotnikExplosions() {
        // Obj_WaitForParent follows the ship until it retires. The creation
        // tail call already sees an expired wait. Each subsequent $2 wait
        // expires after three entries (sonic3k.asm:176750-176766,176817-176853).
        if (shipExplosionSlot < 0 || --shipExplosionWait >= 0) {
            return;
        }
        shipExplosionWait = 2;
        var manager = services().objectManager();
        int slot = ObjectLifetimeOps.reserveFindNextFreeChildSlot(manager, shipExplosionSlot);
        if (slot < 0) {
            return;
        }
        int random = services().rng().nextRaw();
        int x = robotnikShipX + (random & 0x3F) - 0x20;
        int y = robotnikShipY + ((random >>> 16) & 0x3F) - 0x20;
        S3kBossExplosionChild child;
        try {
            child = ObjectConstructionContext.with(services(), slot,
                    () -> S3kBossExplosionChild.createWithNativeInitSfx(x, y));
        } catch (RuntimeException | Error failure) {
            manager.releaseDynamicSlot(slot);
            throw failure;
        }
        ObjectLifetimeOps.addDynamicAtReservedSlot(manager, child, slot);
    }

    private void updateDamagedRise() {
        // loc_71D64: subq.w #1,$3C / bmi.s, so $7F yields 127 descent steps
        // and the 128th dispatch returns to routine 4 (sonic3k.asm:150776-150786).
        if (--damagedRiseTimer >= 0) {
            state.yFixed += 0x8000;
            state.updatePositionFromFixed();
            tickWait();
            return;
        }
        state.routine = ROUTINE_SWING;
    }

    private void updateDefeat() {
        if (defeatHandoffComplete) {
            updateRobotnikShip();
            awaitCapsuleResults();
            return;
        }
        // Both Wait_FadeToLevelMusic and Obj_Wait branch after the signed
        // decrement. loc_71D80 installs Obj_Wait without running it here.
        if (--defeatTimer >= 0) {
            updateStructuralChildren();
            updateEffectChildren(null);
            updateRobotnikShip();
            return;
        }
        if (!defeatShellReleased) {
            defeatShellReleased = true;
            // Wait_FadeToLevelMusic (sonic3k.asm:179747-179762) allocates
            // a global worker before loc_71D80 (sonic3k.asm:150787-150796) releases the ship.
            spawnFreeChild(() -> SongFadeTransitionInstance.toLevelMusic(Sonic3kMusic.ICZ2.id));
            spawnDefeatDebrisChildren();
            startRobotnikEscape();
            tickRobotnikExplosions();
            defeatTimer = DEFEAT_CAPSULE_HANDOFF_WAIT;
            return;
        }
        completeDefeatHandoff();
        updateRobotnikShip();
    }

    private void completeDefeatHandoff() {
        defeatHandoffComplete = true;
        if (services().gameState() != null) {
            // loc_71D9E arms _unkFAA8 before allocating the capsule. The
            // retained boss still owns loc_71DE2 (sonic3k.asm:150796-150829).
            services().gameState().setEndOfLevelActive(true);
            services().gameState().setCurrentBossId(0);
        }
        if (services().camera() != null) {
            services().camera().setMinX(NativeViewportFraming.ratchetX(services().camera()));
            services().camera().setMaxYTarget(services().camera().getMaxY());
        }
        spawnFreeChild(() -> new IczEndBossEggCapsuleInstance(0x4560, 0x06A3));
        // loc_71D9E writes Camera_stored_max_X_pos, then makes a fallible
        // AllocateObject attempt for Obj_IncLevEndXGradual. Live max X stays
        // locked if the SST pool is full; otherwise the helper advances it
        // with the shared $4000 accumulator.
        spawnFreeChild(() -> new HczEndBossGradualMaxXExtender(
                state.x, state.y, CAPSULE_CAMERA_MAX_X));
        // The folded ship, pilot and effects retain their original slots.
        // They continue to run while the capsule owns the results sequence.
    }

    @Override
    public boolean isPersistent() {
        return defeatHandoffComplete;
    }

    private void awaitCapsuleResults() {
        var camera = services().camera();
        if (camera != null) camera.setMinX(NativeViewportFraming.ratchetX(camera));
        // Obj_LevelResultsWait2 clears _unkFAA8 on its own turn. If the boss
        // already ran, it will see the change on the next Process_Sprites walk.
        if (services().gameState() == null || services().gameState().isEndOfLevelActive()) return;

        // Restore_PlayerControl2 (sonic3k.asm:180455-180461) preserves the
        // current mapping and standing ownership for both native players.
        for (var player : services().playerQuery().playersFor(ObjectPlayerParticipationPolicy.NATIVE_P1_P2)) {
            if (player instanceof AbstractPlayableSprite sprite) {
                ObjectControlState.none().applyTo(sprite);
                sprite.setControlLocked(false);
                sprite.setForcedAnimationId(-1);
                sprite.clearAirForNativeControlRestore();
                sprite.setAnimationId(Sonic3kAnimationIds.WAIT);
                sprite.getAnimationManager().publishPreviousAnimationId(Sonic3kAnimationIds.WAIT.id());
                sprite.setAnimationFrameIndex(0);
                sprite.setAnimationTick(0);
            }
        }
        int music = services().levelManager() != null
                ? services().levelManager().getApparentLevelMusicId()
                : services().getCurrentLevelMusicId();
        if (services().playerQuery().mainPlayerOrNull() instanceof AbstractPlayableSprite main
                && (main.getInvincibleFrames() > 0 || main.isSuperSonic())) {
            music = Sonic3kMusic.INVINCIBILITY.id;
        }
        if (music >= 0) services().playMusic(music);
        if (camera != null) {
            var level = services().currentLevel();
            if (level != null) camera.setMaxYTarget((short) level.getMaxY());
            spawnChild(() -> new HczEndBossGradualMaxXExtender(
                    NativeViewportFraming.nativeX(camera) & 0xFFFF, camera.getY() & 0xFFFF, FINAL_CAMERA_MAX_X));
        }
        ObjectLifetimeOps.deleteNoRespawn(this);
    }

    private void spawnDefeatDebrisChildren() {
        for (EffectChild child : effectChildren) {
            releaseEffectSlot(child);
        }
        effectChildren.clear();
        if (effectUpdateMembers != null) effectUpdateMembers.clear();
        boolean flipped = (state.renderFlags & 1) != 0;
        for (int i = 0; i < DEFEAT_DEBRIS_OFFSETS.length; i++) {
            int[] offset = DEFEAT_DEBRIS_OFFSETS[i];
            int[] velocity = DEFEAT_DEBRIS_VELOCITIES[i];
            int childX = state.x + (flipped ? -offset[0] : offset[0]);
            int childY = state.y + offset[1];
            int xVel = flipped ? -velocity[0] : velocity[0];
            int yVel = velocity[1];
            int frame = 0x16 + i;
            boolean childFlipped = flipped;
            spawnChild(() -> new IczEndBossDefeatDebrisChild(childX, childY, xVel, yVel, frame, childFlipped));
        }
    }

    @Override
    public int getCollisionFlags() {
        if (!arenaGateComplete || state.invulnerable || state.defeated || defeatStarted) {
            return 0;
        }
        return 0xC0 | (getCollisionSizeIndex() & 0x3F);
    }

    @Override
    public TouchRegion[] getMultiTouchRegions() {
        if (!arenaGateComplete || state.defeated || defeatStarted) {
            return null;
        }
        List<TouchRegion> regions = new ArrayList<>(2);
        int bodyFlags = getCollisionFlags();
        if (bodyFlags != 0) {
            regions.add(new TouchRegion(state.x, state.y, bodyFlags));
        }
        if (!damagedFinalPhase) {
            regions.add(new TouchRegion(getBottomHurtXForTesting(), getBottomHurtYForTesting(), BOTTOM_HURT_FLAGS));
        }
        return regions.toArray(TouchRegion[]::new);
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile() {
        return TouchResponseProfile.fromProvider(this);
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return TouchResponseProfile.fromProvider(this, multiRegionSource);
    }

    @Override
    public SolidObjectParams getSolidParams() {
        return BOTTOM_SOLID_PARAMS;
    }

    @Override
    public int getTopLandingHalfWidth(PlayableEntity player, int collisionHalfWidth) {
        // ROM Solid_Landed / loc_1E154 (sonic3k.asm:41651-41661) re-reads
        // width_pixels(a0) for the landing X gate. The solid bottom child is
        // initialized from word_7231E with width_pixels = $18
        // (sonic3k.asm:151026-151030,151405-151407); ObjDat3_72324 belongs
        // to its later effect children, not this SolidObjectFull caller.
        // loc_71F30 passes d1 = $23 (sonic3k.asm:150996-151007), so the
        // default d1 - $B = $18 heuristic happens to match the native child.
        return 0x18;
    }

    @Override
    public SolidExecutionMode solidExecutionMode() {
        return SolidExecutionMode.MANUAL_CHECKPOINT;
    }

    @Override
    public boolean isSolidFor(PlayableEntity player) {
        return arenaGateComplete && !state.defeated && !defeatStarted
                && structuralChildren != null && !structuralChildren[BOTTOM_CHILD_INDEX].detached;
    }

    @Override
    public int getPieceCount() {
        return 1;
    }

    // loc_71F30 (sonic3k.asm:150943-150954) refreshes the child's X and Y
    // before SolidObjectFull. The saved X supplies the d4 carry operand.
    @Override
    public int getPieceX(int pieceIndex) {
        return getSolidPlatformXForTesting();
    }

    @Override
    public int getPieceY(int pieceIndex) {
        return getSolidPlatformYForTesting();
    }

    @Override
    public boolean skipsCpuSidekickWhenRenderFlagOffScreen() {
        return true;
    }

    @Override
    public int getCollisionProperty() {
        return state.hitCount;
    }

    @Override
    protected boolean usesBaseHitHandler() {
        return false;
    }

    @Override
    protected boolean usesDefeatSequencer() {
        return false;
    }

    @Override
    protected int getInitialHitCount() {
        return HIT_COUNT;
    }

    @Override
    protected void onHitTaken(int remainingHits) {
        mappingFrame = 0;
    }

    @Override
    protected int getCollisionSizeIndex() {
        return COLLISION_SIZE;
    }

    @Override
    protected int getInvulnerabilityDuration() {
        return INVULNERABILITY_TIME;
    }

    @Override
    protected int getBossHitSfxId() {
        return Sonic3kSfx.BOSS_HIT.id;
    }

    @Override
    protected int getBossExplosionSfxId() {
        return Sonic3kSfx.EXPLODE.id;
    }

    // loc_71C36 ObjDat3_72306 priority $280 (sonic3k.asm:150687-150688, 151344).
    private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x280);
    // The ROM child SSTs are drawn inline from this owner, each in its own
    // priority list (MultiBucketRenderable). ChildObjDat_7233E body children
    // (151299-151306) come from CreateChild1_Normal (150631-150632), which
    // copies the parent art word (176933): bit 15 set.
    //  - top    loc_71E4A: word_72312 priority $200 (150782-150783, 151279)
    //  - middle loc_71ECA: word_72318 priority $280 (150835-150836, 151282)
    //  - bottom loc_71F7A: word_7231E priority $280 (150905-150906, 151285)
    //  None rewrites priority; loc_849D8 (178121-178126) only hands them to
    //  Obj_FlickerMove (178995-179010) once the parent is defeated.
    // Frost puffs loc_72020 / ObjDat3_72324 (150967-150968): art
    // make_art_tile(ArtTile_ICZEndBoss,1,1) (151289) bit 15 set, priority $80
    // (151290); loc_7205E/loc_72092 (150985-151018) draw without rewriting it.
    // Robotnik ship ChildObjDat_72336 (151295-151297, created 150625-150626):
    // Obj_RobotnikShipInit ObjDat_RobotnikShip priority $280 (136411-136412,
    // 136658), then Child_SyncDraw (136413) copies the parent's art bit 15
    // (138846-138849): set. Obj_RobotnikHeadInit ObjDat_RobotnikHead $280
    // (136048-136050, 136648) syncs bit 15 from the ship: set. The escape flame
    // Obj_RobotnikShipFlame ObjDat3_RoboShipFlame $280 (136588-136589, 136661)
    // inherits the ship art word through CreateChild1_Normal (176933): set.
    private static final int TOP_CHILD_BUCKET = RenderPriority.fromS3kWord(0x200);
    private static final int MIDDLE_CHILD_BUCKET = RenderPriority.fromS3kWord(0x280);
    private static final int BOTTOM_CHILD_BUCKET = RenderPriority.fromS3kWord(0x280);
    private static final int FROST_PUFF_BUCKET = RenderPriority.fromS3kWord(0x80);
    private static final int ROBOTNIK_SHIP_BUCKET = RenderPriority.fromS3kWord(0x280);
    private static final boolean PARTS_HIGH_PRIORITY = true;
    private static final int[] NO_EXTRA_BUCKETS = new int[0];
    private static final int[][] EXTRA_BUCKETS_BY_MASK =
            new int[1 << (RenderPriority.MAX - RenderPriority.MIN + 1)][];

    @Override
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }

    @Override
    public boolean isHighPriority() {
        // ObjDat3_72306 art make_art_tile(ArtTile_ICZEndBoss,1,1) sets bit 15 (sonic3k.asm:151343).
        return true;
    }

    @Override
    public boolean isHighPriority(int bucket) {
        // Every inline part carries art bit 15 (see the citations above), so all
        // of this owner's lists agree with the body's word.
        return PARTS_HIGH_PRIORITY;
    }

    @Override
    public int[] extraRenderBuckets() {
        if (!arenaGateInitialized) {
            return NO_EXTRA_BUCKETS;
        }
        int mask = 0;
        if (robotnikShipVisible) {
            mask |= bucketBit(ROBOTNIK_SHIP_BUCKET);
        }
        if (!defeatHandoffComplete) {
            if (structuralChildren != null) {
                mask |= bucketBit(TOP_CHILD_BUCKET) | bucketBit(MIDDLE_CHILD_BUCKET)
                        | bucketBit(BOTTOM_CHILD_BUCKET);
            }
            if (effectChildren != null) {
                for (EffectChild child : effectChildren) {
                    if (child.isVisible()) {
                        mask |= bucketBit(FROST_PUFF_BUCKET);
                        break;
                    }
                }
            }
        }
        mask &= ~bucketBit(PRIORITY_BUCKET);
        return extraBucketsForMask(mask);
    }

    private static int bucketBit(int bucket) {
        return 1 << (bucket - RenderPriority.MIN);
    }

    private static int[] extraBucketsForMask(int mask) {
        if (mask == 0) {
            return NO_EXTRA_BUCKETS;
        }
        int[] buckets = EXTRA_BUCKETS_BY_MASK[mask];
        if (buckets == null) {
            buckets = new int[Integer.bitCount(mask)];
            int count = 0;
            for (int bucket = RenderPriority.MIN; bucket <= RenderPriority.MAX; bucket++) {
                if ((mask & bucketBit(bucket)) != 0) {
                    buckets[count++] = bucket;
                }
            }
            EXTRA_BUCKETS_BY_MASK[mask] = buckets;
        }
        return buckets;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        appendRenderCommands(commands, getPriorityBucket());
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands, int bucket) {
        if (!arenaGateInitialized) {
            return;
        }
        if (defeatHandoffComplete) {
            if (bucket == ROBOTNIK_SHIP_BUCKET) {
                renderRobotnikShip();
            }
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.ICZ_END_BOSS);
        if (renderer == null || !renderer.isReady()) {
            return;
        }

        if (bucket == FROST_PUFF_BUCKET) {
            drawFrostPuffs(renderer);
        }
        // Draw_Sprite appends in Process_Sprites slot order and lower sprite-table
        // entries win. loc_71C36 allocates the ship before the three body children
        // (150625-150632), so within a shared list the parent is on top, then the
        // ship group, then top, middle and bottom. Painter's order therefore runs
        // bottom, middle, ship, body; the top child sits in its own $200 list.
        if (structuralChildren != null) {
            if (bucket == BOTTOM_CHILD_BUCKET) {
                drawStructuralChild(renderer, BOTTOM_CHILD_INDEX);
            }
            if (bucket == MIDDLE_CHILD_BUCKET) {
                drawStructuralChild(renderer, MIDDLE_CHILD_INDEX);
            }
        }
        if (bucket == ROBOTNIK_SHIP_BUCKET) {
            renderRobotnikShip();
        }
        if (bucket == PRIORITY_BUCKET) {
            boolean flipped = (state.renderFlags & 1) != 0;
            renderer.drawFrameIndexWithPaletteBase(mappingFrame, state.x, state.y, flipped, false,
                    BODY_PALETTE_BASE);
        }
        if (structuralChildren != null && bucket == TOP_CHILD_BUCKET) {
            drawStructuralChild(renderer, 0);
        }
    }

    private void drawFrostPuffs(PatternSpriteRenderer renderer) {
        if (effectChildren.isEmpty()) {
            return;
        }
        // Frost puffs share one list; the lowest native slot is drawn on top, so
        // paint in descending slot order (folded children without a slot first).
        List<EffectChild> drawOrder = effectDrawOrder;
        drawOrder.clear();
        drawOrder.addAll(effectChildren);
        drawOrder.sort((left, right) -> Integer.compare(
                nativeEffectExecutionSlot(right), nativeEffectExecutionSlot(left)));
        try {
            for (EffectChild child : drawOrder) {
                if (!child.isVisible()) {
                    continue;
                }
                renderer.drawFrameIndexWithPaletteBase(child.frame, child.x, child.y, child.flipX, child.flipY,
                        BODY_PALETTE_BASE);
            }
        } finally {
            drawOrder.clear();
        }
    }

    private void drawStructuralChild(PatternSpriteRenderer renderer, int index) {
        if (index < 0 || structuralChildren == null || index >= structuralChildren.length) {
            return;
        }
        StructuralChildElement child = structuralChildren[index];
        renderer.drawFrameIndexWithPaletteBase(child.frame, child.x, child.y, child.flipX, false,
                BODY_PALETTE_BASE);
    }

    private void renderRobotnikShip() {
        if (!robotnikShipVisible) {
            return;
        }
        PatternSpriteRenderer shipRenderer = getRenderer(Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
        if (shipRenderer == null || !shipRenderer.isReady()) {
            return;
        }
        boolean flipped = robotnikShipFlipX();
        // ChildObjDat_72336 allocates Obj_RobotnikShip4 (151295-151298); its
        // Obj_RobotnikShipInit creates the head with Child1_MakeRoboHead
        // (136415-136416) and Obj_RobotnikShipReady later creates the flame with
        // Child1_MakeRoboShipFlame (136465-136466), each through
        // CreateChild1_Normal / AllocateObjectAfterCurrent (176924-176929). All
        // three carry priority $280 (136645-136662), so within the list the
        // lower slot wins: ship in front of head in front of flame. Painter's
        // order therefore runs flame, head, ship.
        if (robotnikShipFlameVisible) {
            int flameDx = flipped ? -ROBOTNIK_SHIP_FLAME_DX : ROBOTNIK_SHIP_FLAME_DX;
            shipRenderer.drawFrameIndex(ROBOTNIK_SHIP_FLAME_FRAME, robotnikShipX + flameDx, robotnikShipY,
                    flipped, false, ROBOTNIK_SHIP_PALETTE_LINE);
        }
        shipRenderer.drawFrameIndex(robotnikHeadFrame, robotnikShipX, robotnikShipY + ROBOTNIK_HEAD_Y_OFFSET,
                flipped, false, ROBOTNIK_SHIP_PALETTE_LINE);
        shipRenderer.drawFrameIndex(robotnikShipFrame, robotnikShipX, robotnikShipY, flipped, false,
                ROBOTNIK_SHIP_PALETTE_LINE);
    }

    private boolean robotnikShipFlipX() {
        return robotnikShipFlyingRight || (state.renderFlags & 1) != 0;
    }

    public int getCurrentRoutine() {
        return state.routine;
    }

    public int getRoutineTimerForTesting() {
        return routineTimer;
    }

    public int getYVelocityForTesting() {
        return state.yVel;
    }

    public int getXVelocityForTesting() {
        return state.xVel;
    }

    public int getSwingAmplitudeForTesting() {
        return swingAmplitude;
    }

    public boolean isFrostPuffArmedForTesting() {
        return (parentFlags & PARENT_FLAG_FROST_PUFF) != 0;
    }

    public boolean isArenaGateCompleteForTesting() {
        return arenaGateComplete;
    }

    public boolean isDefeatStartedForTesting() {
        return defeatStarted;
    }

    public int getDamagedTopSteamEmissionCountForTesting() {
        return damagedTopSteamEmissionCount;
    }

    public int getBossPaletteLineForTesting() {
        return BOSS_PALETTE_LINE;
    }

    public int getBodyPaletteBaseForTesting() {
        return BODY_PALETTE_BASE;
    }

    public int getRobotnikShipPaletteLineForTesting() {
        return ROBOTNIK_SHIP_PALETTE_LINE;
    }

    public boolean isRobotnikShipVisibleForTesting() {
        return robotnikShipVisible;
    }

    public int getRobotnikShipXForTesting() {
        return robotnikShipX;
    }

    public int getRobotnikShipYForTesting() {
        return robotnikShipY;
    }

    public int getRobotnikShipFrameForTesting() {
        return robotnikShipFrame;
    }

    public int getRobotnikHeadXForTesting() {
        return robotnikShipX;
    }

    public int getRobotnikHeadYForTesting() {
        return robotnikShipY + ROBOTNIK_HEAD_Y_OFFSET;
    }

    public int getRobotnikHeadFrameForTesting() {
        return robotnikHeadFrame;
    }

    public int getBottomHurtXForTesting() {
        return getBottomChildXForTesting();
    }

    public int getBottomHurtYForTesting() {
        return getBottomChildYForTesting() + BOTTOM_HURT_CHILD_DY;
    }

    public int getBodyMappingFrameForTesting() {
        return mappingFrame;
    }

    public int getStructuralChildCountForTesting() {
        return structuralChildren == null ? 0 : structuralChildren.length;
    }

    public int getStructuralChildFrameForTesting(int index) {
        if (structuralChildren == null || index < 0 || index >= structuralChildren.length) {
            return -1;
        }
        return structuralChildren[index].frame;
    }

    public int getStructuralChildXForTesting(int index) {
        if (structuralChildren == null || index < 0 || index >= structuralChildren.length) {
            return state.x;
        }
        return structuralChildren[index].x;
    }

    public int getStructuralChildYForTesting(int index) {
        if (structuralChildren == null || index < 0 || index >= structuralChildren.length) {
            return state.y;
        }
        return structuralChildren[index].y;
    }

    public int getFrostPuffCountForTesting() {
        return effectChildren.size();
    }

    public int getFrostPuffFrameForTesting(int index) {
        if (index < 0 || index >= effectChildren.size()) {
            return -1;
        }
        return effectChildren.get(index).frame;
    }

    public int getFrostPuffXForTesting(int index) {
        if (index < 0 || index >= effectChildren.size()) {
            return state.x;
        }
        return effectChildren.get(index).x;
    }

    public int getFrostPuffYForTesting(int index) {
        if (index < 0 || index >= effectChildren.size()) {
            return state.y;
        }
        return effectChildren.get(index).y;
    }

    public boolean isFrostPuffCaptureActiveForTesting(int index) {
        return index >= 0 && index < effectChildren.size()
                && effectChildren.get(index).isCaptureActive();
    }

    public boolean isFrostPuffVisibleForTesting(int index) {
        return index >= 0 && index < effectChildren.size()
                && effectChildren.get(index).isVisible();
    }

    public int getBottomChildLocalYOffsetForTesting() {
        if (structuralChildren == null || structuralChildren.length <= BOTTOM_CHILD_INDEX) {
            return 0;
        }
        return structuralChildren[BOTTOM_CHILD_INDEX].localYOffset;
    }

    public int getBottomChildShiftTimerForTesting() {
        if (structuralChildren == null || structuralChildren.length <= BOTTOM_CHILD_INDEX) {
            return 0;
        }
        return structuralChildren[BOTTOM_CHILD_INDEX].shiftTimer;
    }

    public int getBottomChildXForTesting() {
        if (structuralChildren == null || structuralChildren.length <= BOTTOM_CHILD_INDEX) {
            return state.x;
        }
        StructuralChildElement child = structuralChildren[BOTTOM_CHILD_INDEX];
        return child.x == 0 ? state.x + child.baseDx : child.x;
    }

    public int getBottomChildYForTesting() {
        if (structuralChildren == null || structuralChildren.length <= BOTTOM_CHILD_INDEX) {
            return state.y + BOTTOM_CHILD_DY;
        }
        StructuralChildElement child = structuralChildren[BOTTOM_CHILD_INDEX];
        return child.y == 0 ? state.y + child.baseDy + child.localYOffset : child.y;
    }

    public int getSolidPlatformXForTesting() {
        return getBottomChildXForTesting();
    }

    public int getSolidPlatformYForTesting() {
        return getBottomChildYForTesting();
    }

    private static final class IczEndBossDefeatDebrisChild extends GravityDebrisChild
            implements SpawnCoordinateZeroScalarArgsRewindRecreatable {
        private static final int GRAVITY = 0x38;

        private int frame;
        private boolean flipX;
        private boolean visible = true;

        private IczEndBossDefeatDebrisChild(ObjectSpawn spawn) {
            this(spawn.x(), spawn.y(), 0, 0, 0, false);
        }

        private IczEndBossDefeatDebrisChild(int x, int y, int xVel, int yVel, int frame, boolean flipX) {
            super(new ObjectSpawn(x, y, Sonic3kObjectIds.ICZ_END_BOSS, 0, 0, false, 0),
                    "ICZEndBossDefeatDebris", xVel, yVel, GRAVITY);
            this.frame = frame;
            this.flipX = flipX;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            visible = !visible;
            super.update(vIntRunCount, player);
        }

        // loc_720F2 word_72330 priority $180 (sonic3k.asm:151361); CreateChild1_Normal copied the
        // boss's art_tile, so the inherited high-priority flag stands.
        private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x180);

        @Override
        public int getPriorityBucket() {
            return PRIORITY_BUCKET;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (!visible) {
                return;
            }
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.ICZ_END_BOSS);
            if (renderer == null || !renderer.isReady()) {
                return;
            }
            renderer.drawFrameIndexWithPaletteBase(frame, getX(), getY(), flipX, false, BODY_PALETTE_BASE);
        }
    }

    private static final class StructuralChildElement {
        private static final int DETACHED_GRAVITY = 0x38;

        private final int baseDx;
        private final int baseDy;
        private int frame;
        private final int shiftDuration;
        private int x;
        private int y;
        private boolean flipX;
        private boolean detached;
        private int xFixed;
        private int yFixed;
        private int xVel;
        private int yVel;
        private int localYOffset;
        private int shiftTimer;
        private int shiftVelocity;

        /** Restore-only holder for the generic array codec; every field is overwritten on restore. */
        private StructuralChildElement() {
            this.baseDx = 0;
            this.baseDy = 0;
            this.shiftDuration = 0;
        }

        private StructuralChildElement(int baseDx, int baseDy, int frame, int shiftDuration) {
            this.baseDx = baseDx;
            this.baseDy = baseDy;
            this.frame = frame;
            this.shiftDuration = shiftDuration;
        }

        private void detach(int nativeXVelocity, int nativeYVelocity) {
            if (detached) {
                return;
            }
            detached = true;
            // loc_849D8 only changes the routine pointer during the damaged
            // phase's current child pass. Obj_FlickerMove first integrates on
            // the following pass.
            xFixed = x << 16;
            yFixed = y << 16;
            xVel = nativeXVelocity;
            yVel = nativeYVelocity;
        }

        private void updateDetached() {
            xFixed += xVel << 8;
            yFixed += yVel << 8;
            x = xFixed >> 16;
            y = yFixed >> 16;
            yVel += DETACHED_GRAVITY;
        }

        private boolean isOutsideNativeFlickerBounds(int cameraX, int cameraY) {
            return S3kBossFlickerMove.isOutsideNativeBounds(x, y, cameraX, cameraY);
        }

        private void startShift(int velocity) {
            if (shiftDuration <= 0 || detached) {
                return;
            }
            shiftVelocity = velocity;
            shiftTimer = shiftDuration;
        }

        private void updateShift() {
            if (shiftVelocity == 0 || shiftTimer < 0) {
                return;
            }
            localYOffset += shiftVelocity;
            shiftTimer--;
        }
    }

    /**
     * One live frost puff. Non-final constructor-fixed fields and a declared no-arg
     * constructor let the generic list codec rebuild a committed puff graph on restore:
     * the record carries every field, with the shared script table as an id so
     * {@code script == FROST_SCRIPT_TOP} (capture box) re-derives exactly. The reserved
     * native SST is carried as {@code nativeSlot}; restore never allocates.
     */
    private static final class EffectChild
            implements com.openggf.game.rewind.RewindStateful<EffectChild.RewindState> {
        private static final EffectAnchor[] ANCHORS = EffectAnchor.values();

        private record RewindState(int baseDx, int baseDy, int scriptId, int anchorOrdinal,
                boolean romRawMultiDelay, int x, int y, int frame, int scriptIndex,
                int rawAnimationOffset, int frameTimer, boolean waitingToStart,
                boolean waitJustCreated, boolean visible, boolean flipX, boolean flipY,
                boolean finished, boolean captureWasActiveBeforeUpdate, int nativeSlot,
                boolean ledgerReserved) { }

        private int baseDx;
        private int baseDy;
        private int[][] script;
        private EffectAnchor anchor;
        private int captureMinX;
        private int captureMaxX;
        private int captureMinY;
        private int captureMaxY;
        private boolean adjustedPosition;
        private boolean romRawMultiDelay;
        private int x;
        private int y;
        private int frame;
        private int scriptIndex;
        private int rawAnimationOffset;
        private int frameTimer;
        private boolean waitingToStart;
        private boolean waitJustCreated;
        private boolean visible;
        private boolean flipX;
        private boolean flipY;
        private boolean finished;
        private boolean captureWasActiveBeforeUpdate;
        private int nativeSlot;
        /** True when {@link #nativeSlot} lives in the placed parent's reserved-child ledger. */
        private boolean ledgerReserved;

        /** Restore-only holder; every field is overwritten by {@link #restoreRewindStateValue}. */
        private EffectChild() {
            this.script = FROST_SCRIPT_SMALL;
            this.anchor = EffectAnchor.PARENT;
            this.nativeSlot = -1;
        }

        private static int scriptIdOf(int[][] script) {
            if (script == FROST_SCRIPT_SMALL) {
                return 0;
            }
            if (script == FROST_SCRIPT_LARGE) {
                return 1;
            }
            if (script == FROST_SCRIPT_TOP) {
                return 2;
            }
            throw new IllegalStateException("Unknown frost script table");
        }

        private static int[][] scriptForId(int id) {
            return switch (id) {
                case 0 -> FROST_SCRIPT_SMALL;
                case 1 -> FROST_SCRIPT_LARGE;
                case 2 -> FROST_SCRIPT_TOP;
                default -> throw new IllegalStateException("Unknown frost script id " + id);
            };
        }

        @Override
        public RewindState captureRewindStateValue() {
            return new RewindState(baseDx, baseDy, scriptIdOf(script), anchor.ordinal(),
                    romRawMultiDelay, x, y, frame, scriptIndex, rawAnimationOffset, frameTimer,
                    waitingToStart, waitJustCreated, visible, flipX, flipY, finished,
                    captureWasActiveBeforeUpdate, nativeSlot, ledgerReserved);
        }

        @Override
        public void restoreRewindStateValue(RewindState state) {
            this.baseDx = state.baseDx();
            this.baseDy = state.baseDy();
            this.script = scriptForId(state.scriptId());
            this.anchor = ANCHORS[state.anchorOrdinal()];
            boolean topCapture = script == FROST_SCRIPT_TOP;
            this.captureMinX = topCapture ? FROST_CAPTURE_TOP_MIN_X : FROST_CAPTURE_NORMAL_MIN_X;
            this.captureMaxX = topCapture ? FROST_CAPTURE_TOP_MAX_X : FROST_CAPTURE_NORMAL_MAX_X;
            this.captureMinY = topCapture ? FROST_CAPTURE_TOP_MIN_Y : FROST_CAPTURE_NORMAL_MIN_Y;
            this.captureMaxY = topCapture ? FROST_CAPTURE_TOP_MAX_Y : FROST_CAPTURE_NORMAL_MAX_Y;
            this.adjustedPosition = topCapture;
            this.romRawMultiDelay = state.romRawMultiDelay();
            this.x = state.x();
            this.y = state.y();
            this.frame = state.frame();
            this.scriptIndex = state.scriptIndex();
            this.rawAnimationOffset = state.rawAnimationOffset();
            this.frameTimer = state.frameTimer();
            this.waitingToStart = state.waitingToStart();
            this.waitJustCreated = state.waitJustCreated();
            this.visible = state.visible();
            this.flipX = state.flipX();
            this.flipY = state.flipY();
            this.finished = state.finished();
            this.captureWasActiveBeforeUpdate = state.captureWasActiveBeforeUpdate();
            this.nativeSlot = state.nativeSlot();
            this.ledgerReserved = state.ledgerReserved();
        }

        private EffectChild(int baseDx, int baseDy, int[][] script, EffectAnchor anchor) {
            this.baseDx = baseDx;
            this.baseDy = baseDy;
            this.script = script;
            this.anchor = anchor;
            this.frame = script.length == 0 ? 0 : script[0][0];
            this.scriptIndex = 0;
            this.rawAnimationOffset = 0;
            this.frameTimer = script.length == 0 ? 0 : script[0][1];
            boolean topCapture = script == FROST_SCRIPT_TOP;
            this.captureMinX = topCapture ? FROST_CAPTURE_TOP_MIN_X : FROST_CAPTURE_NORMAL_MIN_X;
            this.captureMaxX = topCapture ? FROST_CAPTURE_TOP_MAX_X : FROST_CAPTURE_NORMAL_MAX_X;
            this.captureMinY = topCapture ? FROST_CAPTURE_TOP_MIN_Y : FROST_CAPTURE_NORMAL_MIN_Y;
            this.captureMaxY = topCapture ? FROST_CAPTURE_TOP_MAX_Y : FROST_CAPTURE_NORMAL_MAX_Y;
            this.adjustedPosition = topCapture;
            this.romRawMultiDelay = false;
            this.waitingToStart = false;
            this.waitJustCreated = false;
            this.visible = true;
            this.nativeSlot = -1;
        }

        private EffectChild(int baseDx, int baseDy, int[][] script, EffectAnchor anchor,
                int initialFrameTimer, int nativeSlot) {
            this.baseDx = baseDx;
            this.baseDy = baseDy;
            this.script = script;
            this.anchor = anchor;
            this.frame = 0x05;
            this.scriptIndex = -1;
            this.rawAnimationOffset = 0;
            this.frameTimer = initialFrameTimer;
            boolean topCapture = script == FROST_SCRIPT_TOP;
            this.captureMinX = topCapture ? FROST_CAPTURE_TOP_MIN_X : FROST_CAPTURE_NORMAL_MIN_X;
            this.captureMaxX = topCapture ? FROST_CAPTURE_TOP_MAX_X : FROST_CAPTURE_NORMAL_MAX_X;
            this.captureMinY = topCapture ? FROST_CAPTURE_TOP_MIN_Y : FROST_CAPTURE_NORMAL_MIN_Y;
            this.captureMaxY = topCapture ? FROST_CAPTURE_TOP_MAX_Y : FROST_CAPTURE_NORMAL_MAX_Y;
            this.adjustedPosition = topCapture;
            this.romRawMultiDelay = true;
            this.waitingToStart = true;
            this.waitJustCreated = true;
            this.visible = false;
            this.nativeSlot = nativeSlot;
        }

        private void update(AnchorPoint anchor) {
            captureWasActiveBeforeUpdate = isCaptureActive();
            int dx = adjustedPosition && anchor.flipX() ? -baseDx : baseDx;
            int dy = adjustedPosition && anchor.flipY() ? -baseDy : baseDy;
            x = anchor.x() + dx;
            y = anchor.y() + dy;
            flipX = adjustedPosition && anchor.flipX();
            flipY = adjustedPosition && anchor.flipY();
            if (finished || script.length == 0) {
                return;
            }
            if (waitingToStart) {
                if (waitJustCreated) {
                    waitJustCreated = false;
                    return;
                }
                if (--frameTimer >= 0) {
                    return;
                }
                waitingToStart = false;
                frameTimer = -1;
                return;
            }
            if (romRawMultiDelay) {
                if (--frameTimer >= 0) {
                    return;
                }
                advanceRawMultiDelay();
                return;
            }
            if (frameTimer-- >= 0) {
                return;
            }
            advanceRawMultiDelay();
        }

        private void advanceRawMultiDelay() {
            if (scriptIndex < 0) {
                rawAnimationOffset = 2;
            } else {
                rawAnimationOffset += 2;
            }
            scriptIndex = rawAnimationOffset / 2;
            if (scriptIndex >= script.length) {
                finished = true;
                return;
            }
            frame = script[scriptIndex][0];
            frameTimer = script[scriptIndex][1];
            visible = true;
        }

        private boolean isFinished() {
            return finished;
        }

        private boolean isVisible() {
            return visible;
        }

        private boolean isCaptureActive() {
            return visible && !finished && rawAnimationOffset >= 4 && rawAnimationOffset <= 8;
        }
    }

    @Override
    public boolean playingDefeat() {
        // The retained ship now owns the escaping cockpit through the
        // capsule handoff. Boss Rush waits for the last escape dispatch.
        return (defeatStarted && !defeatHandoffComplete) || robotnikShipEscaping;
    }
}
