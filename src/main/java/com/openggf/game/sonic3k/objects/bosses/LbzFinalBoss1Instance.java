package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.sprites.playable.CutsceneControl;
import com.openggf.game.sonic3k.audio.S3kLevelMusicRestore;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.PlayerControlOwners;
import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kLevel;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.events.S3kTransitionWriteSupport;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.S3kBossExplosionChild;
import com.openggf.game.sonic3k.objects.S3kBossExplosionController;
import com.openggf.game.sonic3k.objects.S3kExplosionOffsets;
import com.openggf.game.sonic3k.objects.S3kNativeP2LockInstance;
import com.openggf.game.sonic3k.objects.S3kResultsScreenObjectInstance;
import com.openggf.game.sonic3k.objects.SongFadeTransitionInstance;
import com.openggf.game.sonic3k.resources.S3kKosModuleQueue;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.sonic3k.runtime.LbzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kZoneRuntimeState;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractResultsScreen;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.TouchActorContextPolicy;
import com.openggf.level.objects.TouchAttackBouncePolicy;
import com.openggf.level.objects.TouchCategoryDecodeMode;
import com.openggf.level.objects.TouchOverlapStopPolicy;
import com.openggf.level.objects.TouchResponseAttackable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.TouchShieldDeflectCapability;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.resources.CompressionType;
import com.openggf.level.resources.LoadOp;
import com.openggf.level.resources.ResourceLoader;
import com.openggf.physics.Direction;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import java.io.IOException;
import java.util.List;
import java.util.logging.Logger;

import static com.openggf.game.mutators.LevelMutatorPolicyAccess.hardBosses;

/**
 * LBZ2 Robotnik ship + hanging laser turret boss.
 *
 * <p>ROM: {@code Obj_LBZFinalBoss1} at {@code sonic3k.asm:152006}. The ship
 * docks above a three-segment turret column whose laser heads sweep an arc
 * and fire horizontal bolts; an orbiting spiked pod circles the assembly.
 * The Sonic/Tails defeat branch runs the full Death Egg launch finale through
 * the results tally, auto-walk, look-up, and the MHZ transition.
 */
public final class LbzFinalBoss1Instance extends AbstractObjectInstance
        implements TouchResponseProvider, TouchResponseAttackable, SpawnRewindRecreatable, ObjectVisualFacing.Source, com.openggf.level.objects.boss.InstagibBossTarget,
        com.openggf.game.internal.HostedEncounterEntry.DefeatPresentation {
    // loc_72B18 (sonic3k.asm:152147-152161) sinks the ship. Knuckles gets Big Arm at loc_73054
    // (sonic3k.asm:152608-152627).
    @Override
    public boolean playingDefeat() {
        return finalePhase == FinalePhase.SINK || finalePhase == FinalePhase.KNUCKLES_HANDOFF;
    }

    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // The native side selector mirrors the left-facing encounter basis toward the player on the other side.
        return renderXFlip ? ObjectVisualFacing.Basis.RIGHT : ObjectVisualFacing.Basis.LEFT;
    }

    // Player-only native control tail; directing must not advance this controller's
    // routine, timers, world flags, camera or level transition.
    private final PlayerControlOwners visualControlOwners = new PlayerControlOwners();

    @Override
    public void releasePlayersForVisualDirection() {
        releaseVisualControl(visualControlOwners);
    }

    private static void releaseVisualControl(PlayerControlOwners owners) {
        for (var player : owners.players()) {
            ObjectControlState.none().applyTo(player);
            player.setControlLocked(false);
            player.clearForcedInputMask();
            player.clearLogicalInputState();
            player.setObjectMappingFrameControl(false);
            if (player.getCpuController() != null) player.getCpuController().setController2SignedLocked(false);
        }
        owners.clear();
    }

    private static final Logger LOG = Logger.getLogger(LbzFinalBoss1Instance.class.getName());

    private static final String PALETTE_OWNER = "s3k.lbz.finalBoss1";
    private static final int OBJECT_ID = 0xCA;
    private static final int ROUTINE_WAIT = 0x02;
    private static final int ROUTINE_SHUTTLE = 0x04;
    private static final int ROUTINE_HOLD = 0x06;
    private static final int ROUTINE_RECOIL_WAIT = 0x08;
    private static final int ROUTINE_RECOIL_DROP = 0x0A;
    private static final int ROUTINE_FINAL_SWEEP = 0x0C;
    private static final int ROUTINE_FINAL_AIM = 0x0E;
    private static final int ROUTINE_FINAL_LOWER = 0x10;
    private static final int ROUTINE_FINAL_OPEN = 0x12;
    private static final int FINAL_AIM_TIME = 84;
    private static final int INITIAL_HP = 9;
    private static final int COLLISION_FLAGS = 0x0F;
    private static final int BODY_FRAME = 0x0C;
    private static final int DEFEAT_FRAME = 5;
    /** ROM word_736F0/word_73704: make_art_tile(ArtTile_LBZFinalBoss1,0,1). */
    private static final int LASER_AND_THRUSTER_PALETTE_LINE = 0;
    private static final int ACTIVATION_TIMER = 0x7F;
    private static final int HIT_INVULNERABILITY = 0x20;
    private static final int HIT_RECOIL_WAIT = 0x0F;
    /** ROM loc_72B04: $40 = 4 -> five y += 8 drops before routine 6. */
    private static final int HIT_RECOIL_DROP_FRAMES = 4;
    private static final int SINK_TIMER = 0x3F;
    private static final int POST_RESULTS_DELAY = 0x1F;
    /** ROM BossDefeated: moveq #100 -> HUD_AddToScore works in tens. */
    private static final int DEFEAT_SCORE = 1000;
    /** ROM $38 detach bits: 0 = top segment (HP 5), 1 = mid (HP 1), 2 = bottom (defeat). */
    private static final int FLAG_DETACH_TOP = 1;
    private static final int FLAG_DETACH_MID = 1 << 1;
    private static final int FLAG_DETACH_BOTTOM = 1 << 2;
    private static final int FLAG_LASER_FIRING_NOTCH = 1 << 3;
    private static final int FLAG_RELEASE_DEFEAT_SHOWER = 1 << 5;
    private static final int STATUS_HIT_SHIFT = 1 << 5;
    private static final int STATUS_HIT_FLASH = 1 << 6;
    private static final int STATUS_DEFEATED = 1 << 7;
    /** ROM sub_73604: Normal_palette_line_2 byte offsets 8/$1C = colour indices 4/14. */
    private static final int[] FLASH_COLOR_INDICES = {4, 14};
    private static final int[] FLASH_NORMAL_WORDS = {0x0026, 0x0020};
    private static final int[] FLASH_WHITE_WORDS = {0x0EEE, 0x0EEE};
    /*
     * ROM byte_7386A/byte_73874. Byte 0 is the shared delay ($05);
     * Animate_ExternalPlayerSprite advances anim_frame by two before looking up
     * the first mapping, so the table's pre-script $C4 mapping is never emitted
     * here. Each following mapping/flip pair lasts six dispatches. The terminal
     * zero mapping transfers control without changing the displayed frame.
     */
    private static final ExternalPlayerFrame[] SONIC_LAUNCH_LOOK_FRAMES = {
            new ExternalPlayerFrame(5, 0x55, Direction.RIGHT),
            new ExternalPlayerFrame(5, 0x59, Direction.LEFT),
            new ExternalPlayerFrame(5, 0x5A, Direction.LEFT)
    };
    private static final ExternalPlayerFrame[] SIDEKICK_LAUNCH_LOOK_FRAMES = {
            new ExternalPlayerFrame(5, 0x55, Direction.RIGHT),
            new ExternalPlayerFrame(5, 0x59, Direction.LEFT),
            new ExternalPlayerFrame(5, 0x5A, Direction.LEFT),
            new ExternalPlayerFrame(5, 0x5A, Direction.LEFT),
            new ExternalPlayerFrame(5, 0x5A, Direction.LEFT),
            new ExternalPlayerFrame(5, 0x5A, Direction.LEFT),
            new ExternalPlayerFrame(5, 0x5A, Direction.LEFT)
    };

    private int x;
    private int y;
    private int xSub;
    private int ySub;
    private int xVel;
    private int yVel;
    private int routine = ROUTINE_WAIT;
    private int hp = INITIAL_HP;
    private boolean hard;
    private boolean hardKnuckles;
    private int finalWait;
    private int collisionFlags = COLLISION_FLAGS;
    private int collisionBackup = COLLISION_FLAGS;
    private boolean pendingHitResolution;
    private int mappingFrame = BODY_FRAME;
    private int activationTimer;
    private int flags;
    private int statusBits;
    private int savedRoutine;
    private int invulnerabilityTimer;
    private int recoilTimer;
    private int recoilDropTimer;
    /** ROM $3C: next detach bit index (0 = top, 1 = mid, 2 = bottom). */
    private int detachCount;
    private boolean renderXFlip;
    private boolean initialized;
    /** Native $CD changes code in the same SST: 1=admission, 2=loc_85CA4, 0=CA. */
    private int knucklesEntryPhase;
    private final S3kSharedBossCameraGate knucklesEntryGate = new S3kSharedBossCameraGate();
    private boolean bossMusicStarted;
    private boolean deferChildrenSameFrame;
    /** The allocation pass has built the graph; the next dispatch is still ROM init. */
    private boolean nativeInitPassPending;
    private boolean finalBossPaletteLoaded;
    private boolean resultsComplete;
    private boolean launchMilestoneA;
    private boolean launchMilestoneB;
    private boolean playersReadyForResults;
    private boolean engineFlamesSpawned;
    private boolean bossExplosionPlcQueued;
    private boolean deathEggSmallArtQueued;
    @RewindTransient(reason = "queue facade is rebound from the captured KosM ordinal")
    private S3kKosModuleQueue deathEggSmallArtQueue;
    @RewindTransient(reason = "hardware handle is rebound from the captured KosM ordinal")
    private HardwareWorkHandle deathEggSmallArtHandle;
    private long deathEggSmallArtOrdinal = -1;
    private boolean deathEggSmallArtLoaded;
    private boolean cutsceneAnchorRegistered;
    private int mainExternalFrameTimer = -1;
    private int mainExternalFrameIndex;
    private int sidekickExternalFrameTimer = -1;
    private int sidekickExternalFrameIndex;
    private FinalePhase finalePhase = FinalePhase.NONE;
    private int finaleTimer = -1;

    public enum FinalePhase {
        NONE,
        SINK,
        WAIT_PLAYER_READY,
        WAIT_RESULTS_COMPLETE,
        POST_RESULTS_DELAY,
        AUTOWALK,
        WAIT_LAUNCH_MILESTONE_A,
        LOOK_UP,
        WAIT_LAUNCH_MILESTONE_B,
        FINAL_FALL,
        KNUCKLES_HANDOFF
    }

    public LbzFinalBoss1Instance(ObjectSpawn spawn) {
        super(spawn, "LBZFinalBoss1");
        this.x = spawn.x() & 0xFFFF;
        this.y = spawn.y() & 0xFFFF;
        if (spawn.objectId() == Sonic3kObjectIds.LBZ_FINAL_BOSS_KNUX) {
            knucklesEntryPhase = 1;
            hp = 0;
            collisionFlags = 0;
            collisionBackup = 0;
        }
    }

    @Override
    public int getX() {
        return x & 0xFFFF;
    }

    @Override
    public int getY() {
        return y & 0xFFFF;
    }

    public int getCentreX() {
        return getX();
    }

    public int getCentreY() {
        return getY();
    }

    public void setCentreX(int x) {
        this.x = x & 0xFFFF;
        this.xSub = 0;
        updateDynamicSpawn(getX(), getY());
    }

    public void setCentreY(int y) {
        this.y = y & 0xFFFF;
        this.ySub = 0;
        updateDynamicSpawn(getX(), getY());
    }

    @Override
    public boolean isPersistent() {
        return knucklesEntryPhase != 1;
    }

    @Override
    public int getCollisionFlags() {
        return collisionFlags;
    }

    @Override
    public int getCollisionProperty() {
        return hp;
    }

    @Override
    public boolean usesCurrentTouchResponseState() {
        // ROM sub_734FA moves the ship before Add_SpriteToCollisionResponseList.
        // The following player slot therefore sees the published post-move position,
        // rather than the routine-entry coordinates retained in preUpdateX/Y.
        return true;
    }

    @Override
    public void onPlayerAttack(PlayableEntity player, TouchResponseResult result) {
        if (hp <= 0 || invulnerabilityTimer > 0 || collisionFlags == 0) {
            return;
        }
        hp = Math.max(0, hp - 1);
        collisionFlags = 0;
        pendingHitResolution = true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (knucklesEntryPhase != 0) {
            updateKnucklesPlacedEntry();
            return;
        }
        serviceDeathEggSmallArtQueue();
        boolean wasInitialized = initialized;
        ensureInitialized();
        if (!wasInitialized) {
            updateDynamicSpawn(getX(), getY());
            return;
        }
        if (nativeInitPassPending) {
            // initializeOnAllocationBeforeParentRelease performs the native init side effects
            // early so the allocator sees the same child graph. The boss slot is below the
            // allocating ship, so its first actual dispatch is still the following pass's
            // init entry. Only the next routine decrements the wait counter
            // (sonic3k.asm:152023-152052,178040-178048).
            nativeInitPassPending = false;
            updateDynamicSpawn(getX(), getY());
            return;
        }
        if (finalePhase != FinalePhase.NONE) {
            updateFinale(player);
            updateDynamicSpawn(getX(), getY());
            return;
        }
        switch (routine) {
            case ROUTINE_WAIT -> updateActivationWait();
            case ROUTINE_SHUTTLE -> updateVerticalShuttle();
            case ROUTINE_HOLD -> {
                // Static hit-stun hold.
            }
            case ROUTINE_RECOIL_WAIT -> updateRecoilWait();
            case ROUTINE_RECOIL_DROP -> updateRecoilDrop();
            case ROUTINE_FINAL_SWEEP, ROUTINE_FINAL_AIM, ROUTINE_FINAL_LOWER, ROUTINE_FINAL_OPEN ->
                    updateFinalPass();
            default -> {
                // Keep unknown test-forced routines inert instead of inventing behavior.
            }
        }
        resolvePendingHit();
        updateHitFlash();
        updateDynamicSpawn(getX(), getY());
    }

    /** Obj_LBZFinalBossKnux / loc_73046 / loc_7304C, shipped FixBugs=0. */
    private void updateKnucklesPlacedEntry() {
        var camera = services().camera();
        if (camera == null) return;
        if (knucklesEntryPhase == 1) {
            // The ordinary wide camera tracks screen centre; compare the
            // centred native320 view before the owner opts into arena projection.
            int cameraX = com.openggf.camera.NativeViewportFraming.nativeLeft(
                    camera.getX(), camera.getWidth()) & 0xFFFF;
            int cameraY = cameraY();
            if (cameraY < knucklesEntryBoundsWord(0) || cameraY > knucklesEntryBoundsWord(2)
                    || cameraX < knucklesEntryBoundsWord(4) || cameraX > knucklesEntryBoundsWord(6)) {
                // Check_CameraInRange -> Delete_Sprite_If_Not_In_Range retains
                // the placed owner while its coarse load window still admits it.
                coarseXCullViewport(getX());
                return;
            }
            if (services().gameState() != null) {
                services().gameState().setCurrentBossId(Sonic3kObjectIds.LBZ_FINAL_BOSS_KNUX);
            }
            if (services().zoneRuntimeState() instanceof LbzZoneRuntimeState state) {
                // Preserve native movement-wall words while projecting the arena
                // left by half the extra viewport width, as existing native gates do.
                state.setCenterNativeArenaCamera(true);
            }
            services().fadeOutMusic();
            knucklesEntryGate.begin(camera, new S3kSharedBossCameraGate.LockBounds(
                    knucklesEntryBoundsWord(8), knucklesEntryBoundsWord(10),
                    knucklesEntryBoundsWord(12), knucklesEntryBoundsWord(14)), 2 * 60, cameraX);
            knucklesEntryPhase = 2;
            // Obj_LBZFinalBossKnux clears _unkFAA2 before its PLC submission.
            if (services().waterSystem() != null) {
                services().waterSystem().setDynamicWaterLocked(Sonic3kZoneIds.ZONE_LBZ, 1, false);
            }
            // This existing event bridge appends the same native PLC $71.
            S3kTransitionWriteSupport.loadLbzBigArmPostGatePlc(services());
            return; // initialization never falls through into loc_85CA4
        }
        if (knucklesEntryGate.update(camera, () -> S3kLevelMusicRestore.playCurrent(services(), Sonic3kMusic.BOSS.id), cameraX())) {
            // loc_7304C only changes the next code pointer; CA initializes on
            // its following dispatch and inherits the negative $2E music timer.
            activationTimer = knucklesEntryGate.captureRewindStateValue().musicWaitTimer();
            knucklesEntryPhase = 0;
        }
    }

    private int knucklesEntryBoundsWord(int byteOffset) {
        try {
            return services().romReader().readU16BE(
                    Sonic3kConstants.LBZ_FINAL_BOSS_KNUX_BOUNDS_ADDR + byteOffset);
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read native LBZ Knuckles arena bounds", ex);
        }
    }

    /**
     * ROM Obj_LBZFinalBoss1 dispatches its current routine before sub_734FA
     * observes the collision_flags clear written by the earlier player slot.
     */
    private void resolvePendingHit() {
        if (!pendingHitResolution) {
            return;
        }
        pendingHitResolution = false;
        if (hp == 0) {
            startDefeat();
            return;
        }
        startHitReaction();
    }

    private void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;
        collisionFlags = COLLISION_FLAGS;
        collisionBackup = COLLISION_FLAGS;
        hard = hardBosses(services());
        hardKnuckles = hard && currentPlayerCharacter() == PlayerCharacter.KNUCKLES;
        hp = hardKnuckles ? 10 : hard ? 11 : INITIAL_HP;
        mappingFrame = BODY_FRAME;
        // ROM loc_729DE: Boss_flag = 1 for every character.
        if (services().gameState() != null) {
            services().gameState().setCurrentBossId(OBJECT_ID);
            services().gameState().setHostedBossArena(true);
        }
        ensureBossArtLoaded();
        if (currentPlayerCharacter() != PlayerCharacter.KNUCKLES) {
            activationTimer = ACTIVATION_TIMER;
            // ROM: st (Update_HUD_timer).w — the timer stopped at the EndBoss defeat.
            if (services().levelGamestate() != null) {
                services().levelGamestate().resumeTimer();
            }
            if (!bossMusicStarted) {
                // ROM loc_729DE calls AllocateObject before CreateChild1_Normal.  This is
                // FindFreeObj semantics, so the fade must take the lowest available SST
                // slot rather than being appended after the boss.
                spawnFreeChild(
                        () -> new SongFadeTransitionInstance(
                                90, Sonic3kMusic.BOSS.id, false, deferChildrenSameFrame));
                bossMusicStarted = true;
            }
        }
        spawnInitialChildren();
        deferChildrenSameFrame = false;
    }

    /**
     * Runs the ROM init boundary immediately after AllocateObject returns and
     * before the allocating ship releases its SST slot. The object itself will
     * still be dispatched on the following pass because its slot is behind the
     * current ship slot; its newly-created children are likewise held until that
     * pass by {@link BossChild#skipsSameFrameUpdateAfterSpawn()}.
     */
    public void initializeOnAllocationBeforeParentRelease() {
        if (initialized) {
            return;
        }
        nativeInitPassPending = true;
        deferChildrenSameFrame = true;
        ensureInitialized();
    }

    /** ROM: Load_PLC $71 (LBZFinalBoss1 + BossExplosion; ship art from PLC $77). */
    private void ensureBossArtLoaded() {
        if (services().renderManager() != null
                && Sonic3kObjectArtProvider.of(services().renderManager().getArtProvider()) instanceof Sonic3kObjectArtProvider provider) {
            provider.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.LBZ_FINAL_BOSS_1);
            provider.ensureBossExplosionArtLoaded();
        }
    }

    private void spawnInitialChildren() {
        spawnChild(() -> new RobotnikHeadChild(this));
        spawnChild(() -> new TopAttachmentChild(this));
        TurretSegmentChild top = spawnChild(() -> new TurretSegmentChild(this, 0, 0, 8));
        TurretSegmentChild middle = spawnChild(() -> new TurretSegmentChild(this, 1, 0, 0x30));
        TurretSegmentChild bottom = spawnChild(() -> new TurretSegmentChild(this, 2, 0, 0x5C));
        spawnChild(() -> new OrbitingPodChild(this, 0));
        // Unmanaged owners have no object sweep to deliver the first segment pass.
        // Bootstrap these nested tables after all direct children exist, in segment
        // order. Managed owners retain the ROM's deferred segment dispatch.
        if (services().objectManager() == null) {
            top.ensureNestedChildrenInitialized();
            middle.ensureNestedChildrenInitialized();
            bottom.ensureNestedChildrenInitialized();
        }
    }

    private void updateActivationWait() {
        activationTimer--;
        if (activationTimer < 0) {
            activate();
        }
    }

    private void activate() {
        routine = ROUTINE_SHUTTLE;
        yVel = -0x100;
        loadFinalBossPalette();
    }

    /** ROM loc_72A70. */
    private void updateVerticalShuttle() {
        int cameraY = cameraY();
        boolean atLimit;
        if (yVel >= 0) {
            atLimit = unsignedCompare(getCentreY(), (cameraY + 0x118) & 0xFFFF) >= 0;
        } else {
            atLimit = unsignedCompare(getCentreY(), (cameraY - 0xB0) & 0xFFFF) <= 0;
        }
        if (!atLimit) {
            moveSprite2();
            return;
        }
        if (hp > 2 && !isLaserFiringNotchSet()) {
            return;
        }
        repositionForNextPass();
    }

    private void repositionForNextPass() {
        int random = services().rng().nextRaw();
        // loc_72AAA swaps Random_Number's d0 before testing bit 0, so the
        // side selector is bit 0 of the raw result's high word.
        boolean leftSide = ((random >>> 16) & 1) != 0;
        renderXFlip = leftSide;
        int cameraX = cameraX();
        setCentreX(cameraX + (leftSide ? 0x30 : 0x110));
        yVel = yVel < 0 ? 0x100 : -0x100;
    }

    /** ROM sub_734FA hit branch. */
    private void startHitReaction() {
        savedRoutine = routine;
        routine = ROUTINE_HOLD;
        invulnerabilityTimer = HIT_INVULNERABILITY;
        statusBits |= STATUS_HIT_FLASH;
        services().playSfx(Sonic3kSfx.BOSS_HIT.id);
        // ROM: y_vel is doubled only when the doubled value stays in ±$800;
        // out-of-range doubles leave y_vel unchanged (no clamping).
        int doubled = yVel * 2;
        if (doubled >= -0x800 && doubled <= 0x800) {
            yVel = doubled;
        }
        if (hp == 5 || hp == 1) {
            if (hp == 1) {
                flags |= FLAG_LASER_FIRING_NOTCH;
            }
            // ROM loc_7355C: bset $3C, addq $3C — top at HP 5, mid at HP 1.
            flags |= 1 << detachCount;
            detachCount++;
            routine = ROUTINE_RECOIL_WAIT;
            recoilTimer = HIT_RECOIL_WAIT;
            statusBits |= STATUS_HIT_SHIFT;
            spawnHitSparkPair();
        }
    }

    private void updateHitFlash() {
        if (invulnerabilityTimer <= 0) {
            return;
        }
        boolean white = (invulnerabilityTimer & 1) == 0;
        S3kPaletteWriteSupport.applyColors(
                services().paletteOwnershipRegistryOrNull(),
                services().currentLevel(),
                services().graphicsManager(),
                PALETTE_OWNER,
                S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                2,
                FLASH_COLOR_INDICES,
                white ? FLASH_WHITE_WORDS : FLASH_NORMAL_WORDS);
        invulnerabilityTimer--;
        if (invulnerabilityTimer == 0) {
            // ROM: move.w #$EEE,(Normal_palette_line_2+$2).w on expiry.
            S3kPaletteWriteSupport.applyColors(
                    services().paletteOwnershipRegistryOrNull(),
                    services().currentLevel(),
                    services().graphicsManager(),
                    PALETTE_OWNER,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    2,
                    new int[] {1},
                    new int[] {0x0EEE});
            collisionFlags = collisionBackup;
            statusBits &= ~STATUS_HIT_FLASH;
            routine = savedRoutine;
            if (hard && hp == 1) {
                // Both head-bearing sections are gone. Keep the bottom
                // pod, its normal closing shift and the live last hit.
                routine = ROUTINE_FINAL_SWEEP;
                yVel = 0;
                services().playSfx(Sonic3kSfx.BOSS_ROTATE.id);
            }
        }
    }

    private void updateFinalPass() {
        // Both decks lie $B8 below their native camera. Sweep up first,
        // then give a level approach to the cockpit from the deck.
        switch (routine) {
            case ROUTINE_FINAL_SWEEP -> {
                if (moveToHeight(hardKnuckles ? 0x10 : 0x28, 2)) {
                    routine = ROUTINE_FINAL_AIM;
                    finalWait = hardKnuckles ? FINAL_AIM_TIME : 16;
                }
            }
            case ROUTINE_FINAL_AIM -> {
                if (--finalWait == 0) routine = ROUTINE_FINAL_LOWER;
            }
            case ROUTINE_FINAL_LOWER -> {
                if (moveToHeight(hardKnuckles ? 0x80 : 0x78, 3)) {
                    routine = ROUTINE_FINAL_OPEN;
                    finalWait = hardKnuckles ? 60 : 48;
                }
            }
            case ROUTINE_FINAL_OPEN -> {
                if (--finalWait == 0) {
                    routine = ROUTINE_SHUTTLE;
                    yVel = -0x100;
                }
            }
        }
    }

    private boolean moveToHeight(int offset, int speed) {
        int target = cameraY() + offset;
        int delta = (short) (target - getCentreY());
        int step = Math.clamp(delta, -speed, speed);
        yVel = step == delta ? 0 : step << 8;
        setCentreY(getCentreY() + step);
        return step == delta;
    }

    private void updateRecoilWait() {
        recoilTimer--;
        if (recoilTimer < 0) {
            routine = ROUTINE_RECOIL_DROP;
            recoilDropTimer = HIT_RECOIL_DROP_FRAMES;
        }
    }

    /** ROM loc_72B04: y += 8 each frame, including the frame $40 goes negative. */
    private void updateRecoilDrop() {
        setCentreY(getCentreY() + 8);
        recoilDropTimer--;
        if (recoilDropTimer < 0) {
            routine = ROUTINE_HOLD;
        }
    }

    private void spawnHitSparkPair() {
        spawnChild(() -> new HitSparkChild(this, -0x10, 0, false));
        spawnChild(() -> new HitSparkChild(this, 0x10, 0, true));
    }

    /** ROM loc_735B6. */
    private void startDefeat() {
        // BossDefeated: +100 (tens) score.
        if (services().gameState() != null) {
            // loc_735B6 (sonic3k.asm:153107-153115) resolves this ship before the next phase.
            services().gameState().setBossDefeatConfirmedThisStep(true);
            services().gameState().setHostedBossArena(false);
            // The cartridge keeps Boss_flag set here: the launch, or Big Arm for Knuckles, comes next.
            com.openggf.game.NativeGameStateOps.continueBossFight(services().gameState());
            services().gameState().addScore(DEFEAT_SCORE);
        }
        mappingFrame = DEFEAT_FRAME;
        statusBits |= STATUS_HIT_FLASH | STATUS_DEFEATED;
        collisionFlags = 0;
        invulnerabilityTimer = 0;
        // The remaining (bottom) segment detaches.
        flags |= 1 << detachCount;
        spawnChild(() -> new ExplosionShowerChild(this));
        if (currentPlayerCharacter() == PlayerCharacter.KNUCKLES) {
            finalePhase = FinalePhase.KNUCKLES_HANDOFF;
        } else {
            finalePhase = FinalePhase.SINK;
        }
    }

    private void updateFinale(PlayableEntity player) {
        switch (finalePhase) {
            case SINK -> updateSonicSink();
            case WAIT_PLAYER_READY -> updateWaitPlayerReady(player);
            case WAIT_RESULTS_COMPLETE -> updateWaitResultsComplete();
            case POST_RESULTS_DELAY -> updatePostResultsDelay(player);
            case AUTOWALK -> updateAutoWalk(player);
            case WAIT_LAUNCH_MILESTONE_A -> updateWaitLaunchMilestoneA(player);
            case LOOK_UP -> {
                updateExternalPlayerSprites(player);
                // loc_84504 invokes loc_72CBE only at Sonic's terminal zero.
                if (mainExternalFrameIndex > SONIC_LAUNCH_LOOK_FRAMES.length) {
                    finalePhase = FinalePhase.WAIT_LAUNCH_MILESTONE_B;
                }
            }
            case WAIT_LAUNCH_MILESTONE_B -> updateWaitLaunchMilestoneB(player);
            case FINAL_FALL -> updateFinalFall(player);
            case KNUCKLES_HANDOFF -> updateKnucklesFinalBoss2Handoff();
            case NONE -> {
                // Idle.
            }
        }
    }

    /** ROM loc_73054: rise above Camera_Y_pos-$50, allocate Obj_LBZFinalBoss2, then delete. */
    private void updateKnucklesFinalBoss2Handoff() {
        int targetY = (cameraY() - 0x50) & 0xFFFF;
        int nextY = (getCentreY() - 1) & 0xFFFF;
        if (unsignedCompare(nextY, targetY) >= 0) {
            setCentreY(nextY);
            return;
        }
        setCentreY(targetY);
        flags |= FLAG_RELEASE_DEFEAT_SHOWER;
        spawnFreeChild(() -> new LbzFinalBoss2Instance(
                new ObjectSpawn(0, 0, Sonic3kObjectIds.LBZ_FINAL_BOSS_2, 0, 0, false, 0)));
        ObjectLifetimeOps.deleteNoRespawn(this);
    }

    /** ROM loc_72B18: sink off the bottom of the screen, then lock P2 controls. */
    private void updateSonicSink() {
        int next = (getCentreY() + 1) & 0xFFFF;
        int limit = (cameraY() + 0x140) & 0xFFFF;
        if (unsignedCompare(next, limit) < 0) {
            setCentreY(next);
            return;
        }
        // ROM loc_72B34: $3F wait + st Ctrl_2_locked.
        finaleTimer = SINK_TIMER;
        lockSidekickControls();
        finalePhase = FinalePhase.WAIT_PLAYER_READY;
    }

    private void lockSidekickControls() {
        for (PlayableEntity candidate : services().playerQuery()
                .playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (candidate == mainPlayer()) {
                continue;
            }
            if (candidate instanceof AbstractPlayableSprite sprite) {
                CutsceneControl.lockInput(visualControlOwners.acquire(sprite));
                if (sprite.getCpuController() != null) {
                    sprite.getCpuController().setController2SignedLocked(true);
                }
            }
        }
    }

    private PlayableEntity mainPlayer() {
        return services().camera() == null ? null : services().camera().getFocusedSprite();
    }

    /** ROM loc_72B46. */
    private void updateWaitPlayerReady(PlayableEntity player) {
        finaleTimer--;
        if (finaleTimer >= 0 || !isPlayerReadyForResults(player)) {
            return;
        }
        applyEndingPose(player);
        if (services().gameState() != null) {
            services().gameState().setEndOfLevelFlag(false);
        }
        spawnResultsScreen();
        spawnFreeChild(() -> new P2EndingPoseWatcherChild(this));
        finalePhase = FinalePhase.WAIT_RESULTS_COMPLETE;
    }

    private boolean isPlayerReadyForResults(PlayableEntity player) {
        if (playersReadyForResults) {
            return true;
        }
        return player == null || (!player.getDead() && !player.getAir());
    }

    private void applyEndingPose(PlayableEntity player) {
        if (player instanceof AbstractPlayableSprite sprite) {
            CutsceneControl.lockInput(visualControlOwners.acquire(sprite));
            ObjectControlState.nativeBit7FullControl().applyTo(visualControlOwners.acquire(sprite));
            sprite.setXSpeed((short) 0);
            sprite.setYSpeed((short) 0);
            sprite.setGSpeed((short) 0);
            sprite.setForcedInputMask(0);
            sprite.setSpindash(false);
            sprite.setPushing(false);
            sprite.setAnimationId(Sonic3kAnimationIds.VICTORY);
            sprite.setForcedAnimationId(Sonic3kAnimationIds.VICTORY);
            sprite.forceAnimationRestart();
        } else if (player != null) {
            player.setXSpeed((short) 0);
            player.setYSpeed((short) 0);
            player.setGSpeed((short) 0);
        }
    }

    private void spawnResultsScreen() {
        PlayerCharacter character = currentPlayerCharacter();
        spawnFreeChild(() -> new LbzFinalBossResultsScreenObjectInstance(character));
    }

    /** ROM loc_72B96: waits End_of_level_flag (set when the tally finishes). */
    private void updateWaitResultsComplete() {
        boolean endOfLevel = services().gameState() != null && services().gameState().isEndOfLevelFlag();
        if (!resultsComplete && !endOfLevel) {
            return;
        }
        int levelMusicId = services().getCurrentLevelMusicId();
        if (levelMusicId >= 0) {
            services().playMusic(S3kLevelMusicRestore.resolve(services(), levelMusicId));
        }
        // ROM: Load_PLC_Raw PLC_BossExplosion happens with the music restore.
        loadBossExplosionPlcRaw();
        finalePhase = FinalePhase.POST_RESULTS_DELAY;
        finaleTimer = POST_RESULTS_DELAY;
    }

    /** ROM loc_72BBC. */
    private void updatePostResultsDelay(PlayableEntity player) {
        finaleTimer--;
        if (finaleTimer >= 0) {
            return;
        }
        // loc_72BBC (sonic3k.asm:152201-152214) releases Obj_WaitForParent
        // through bit 5 of $38 and restores both players before AllocateObject.
        flags |= FLAG_RELEASE_DEFEAT_SHOWER;
        statusBits |= STATUS_HIT_SHIFT;
        restorePlayerForLaunch(player);
        var sidekicks = services().playerQuery().sidekicks();
        for (PlayableEntity sidekick : sidekicks) {
            if (sidekick instanceof AbstractPlayableSprite sprite) {
                restorePlayableForLaunch(sprite);
            }
        }
        S3kNativeP2LockInstance lock = spawnFreeChild(S3kNativeP2LockInstance::new);
        if (lock.getSlotIndex() >= 0 && !lock.isDestroyed()) {
            for (PlayableEntity sidekick : sidekicks) {
                if (sidekick instanceof AbstractPlayableSprite sprite) {
                    visualControlOwners.remove(sprite);
                }
            }
        }
        queueDeathEggSmallArt();
        registerCutsceneAnchor();
        finalePhase = FinalePhase.AUTOWALK;
    }

    /** ROM loc_72C0A: drive P1 with held left/right toward camera.x + $A0. */
    private void updateAutoWalk(PlayableEntity player) {
        if (!(player instanceof AbstractPlayableSprite sprite)) {
            spawnEngineFlamesOnce();
            finalePhase = FinalePhase.WAIT_LAUNCH_MILESTONE_A;
            return;
        }
        if (sprite.getAir()) {
            return;
        }
        ObjectControlState.none().applyTo(visualControlOwners.relinquish(sprite));
        CutsceneControl.lockInput(visualControlOwners.acquire(sprite));
        int targetX = cameraX() + 0xA0;
        int dx = targetX - (sprite.getCentreX() & 0xFFFF);
        if (Math.abs(dx) >= 4) {
            visualControlOwners.acquire(sprite).setForcedInputMask(dx > 0
                    ? AbstractPlayableSprite.INPUT_RIGHT
                    : AbstractPlayableSprite.INPUT_LEFT);
            return;
        }
        // ROM loc_72C3C: Stop_Object, face right, hold Up, spawn engine flames.
        sprite.setForcedAnimationId(-1);
        sprite.setXSpeed((short) 0);
        sprite.setYSpeed((short) 0);
        sprite.setGSpeed((short) 0);
        sprite.setDirection(Direction.RIGHT);
        visualControlOwners.acquire(sprite).setForcedInputMask(AbstractPlayableSprite.INPUT_UP);
        spawnEngineFlamesOnce();
        finalePhase = FinalePhase.WAIT_LAUNCH_MILESTONE_A;
    }

    private void updateWaitLaunchMilestoneA(PlayableEntity player) {
        if (launchMilestoneA) {
            AbstractPlayableSprite sprite = player instanceof AbstractPlayableSprite playable
                    ? playable
                    : services().camera() == null ? null : services().camera().getFocusedSprite();
            applyLookUpPose(sprite);
            applySidekickLookUpPose(sprite);
            finalePhase = FinalePhase.LOOK_UP;
        }
    }

    private void updateWaitLaunchMilestoneB(PlayableEntity player) {
        if (!launchMilestoneB) {
            return;
        }
        if (services().zoneRuntimeState() instanceof LbzZoneRuntimeState lbz) {
            lbz.requestFinalFall();
        }
        finalePhase = FinalePhase.FINAL_FALL;
    }

    /** ROM loc_72CDA: StartNewLevel $0700 when P1 falls past camera.y + $120. */
    private void updateFinalFall(PlayableEntity player) {
        int playerY = player == null ? Integer.MIN_VALUE : player.getCentreY() & 0xFFFF;
        if (playerY >= ((cameraY() + 0x120) & 0xFFFF)) {
            services().requestZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0, true);
            ObjectLifetimeOps.deleteNoRespawn(this);
        }
    }

    private void restorePlayerForLaunch(PlayableEntity player) {
        if (player instanceof AbstractPlayableSprite sprite) {
            restorePlayableForLaunch(sprite);
            CutsceneControl.lockInput(visualControlOwners.acquire(sprite));
            sprite.setForcedInputMask(0);
        }
    }

    private static void restorePlayableForLaunch(AbstractPlayableSprite sprite) {
        ObjectControlState.none().applyTo(sprite);
        sprite.setAir(false);
        sprite.setForcedAnimationId(-1);
        sprite.setAnimationId(Sonic3kAnimationIds.WAIT);
        sprite.getAnimationManager().publishPreviousAnimationId(Sonic3kAnimationIds.WAIT.id());
        sprite.setAnimationFrameIndex(0);
        sprite.setAnimationTick(0);
        sprite.setObjectMappingFrameControl(false);
    }

    private void loadBossExplosionPlcRaw() {
        bossExplosionPlcQueued = true;
        if (services().renderManager() != null
                && Sonic3kObjectArtProvider.of(services().renderManager().getArtProvider()) instanceof Sonic3kObjectArtProvider provider) {
            provider.ensureBossExplosionArtLoaded();
        }
        if (!(services().currentLevel() instanceof Sonic3kLevel level)) {
            return;
        }
        try {
            byte[] raw = new ResourceLoader(services().rom()).loadSingle(LoadOp.overlay(
                    Sonic3kConstants.ART_NEM_BOSS_EXPLOSION_ADDR,
                    CompressionType.NEMESIS,
                    0));
            level.applyPatternOverlay(raw, Sonic3kConstants.ART_TILE_BOSS_EXPLOSION * 32, false);
        } catch (IOException ex) {
            LOG.fine("Unable to apply raw PLC_BossExplosion in current context: " + ex.getMessage());
        }
    }

    private void queueDeathEggSmallArt() {
        deathEggSmallArtQueued = true;
        if (services().renderManager() != null
                && Sonic3kObjectArtProvider.of(services().renderManager().getArtProvider()) instanceof Sonic3kObjectArtProvider provider) {
            provider.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.LBZ2_DEATH_EGG_SMALL);
        }
        if (deathEggSmallArtLoaded || deathEggSmallArtOrdinal >= 0
                || deathEggSmallArtHandle != null) {
            return;
        }
        try {
            deathEggSmallArtQueue = S3kRuntimeArtCoordinator.from(services()).moduleQueue();
            deathEggSmallArtHandle = deathEggSmallArtQueue.queue(
                    services().rom(),
                    Sonic3kConstants.ART_KOSM_LBZ2_DEATH_EGG_SMALL_ADDR,
                    Sonic3kConstants.ART_TILE_LBZ2_DEATH_EGG_SMALL);
            deathEggSmallArtOrdinal = deathEggSmallArtHandle.ordinal();
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Unable to queue LBZ2 Death Egg miniature KosM art", ex);
        }
    }

    private void serviceDeathEggSmallArtQueue() {
        if (!deathEggSmallArtQueued || deathEggSmallArtLoaded) {
            return;
        }
        if (deathEggSmallArtQueue == null && deathEggSmallArtOrdinal >= 0) {
            deathEggSmallArtQueue = S3kRuntimeArtCoordinator.from(services()).moduleQueue();
            deathEggSmallArtHandle = services().hardwareTiming().pendingHandle(
                            HardwareWorkKind.KOS_MODULE_QUEUE, deathEggSmallArtOrdinal)
                    .orElseThrow(() -> new IllegalStateException(
                            "restored LBZ final-boss owner cannot find Death Egg miniature KosM ordinal "
                                    + deathEggSmallArtOrdinal));
        }
        if (deathEggSmallArtHandle != null
                && deathEggSmallArtQueue.isReady(deathEggSmallArtHandle)) {
            deathEggSmallArtQueue.claim(deathEggSmallArtHandle);
            deathEggSmallArtLoaded = true;
            deathEggSmallArtHandle = null;
            deathEggSmallArtQueue = null;
            deathEggSmallArtOrdinal = -1;
        }
    }

    private void registerCutsceneAnchor() {
        cutsceneAnchorRegistered = true;
        if (services().zoneRuntimeState() instanceof LbzZoneRuntimeState lbz) {
            lbz.registerFinaleCutsceneAnchor(System.identityHashCode(this));
        }
    }

    private void applyLookUpPose(AbstractPlayableSprite sprite) {
        if (sprite == null) {
            return;
        }
        CutsceneControl.lockInput(visualControlOwners.acquire(sprite));
        ObjectControlState.nativeBits0To6CpuAllowedMovementSuppressed().applyTo(visualControlOwners.acquire(sprite));
        // loc_72C68/sub_72C8E only write control and animation counters.
        // FixBugs=0 clears the boss anim byte, not P2's; P2 is cleared by
        // loc_72C9E on the next dispatch. The fixed branch clears P2 here.
        sprite.setForcedAnimationId(-1);
        sprite.setAnimationFrameIndex(0);
        sprite.setAnimationTick(0);
        // object_control=$83 suppresses the normal player animation pass on
        // this dispatch, preserving the current mapping until the external
        // script emits its first frame on the following boss dispatch.
        sprite.setObjectMappingFrameControl(true);
        startExternalPlayerAnimation(sprite == mainPlayer());
    }

    /** ROM loc_72C68: P2 also freezes ($83) and plays the longer look-up script. */
    private void applySidekickLookUpPose(AbstractPlayableSprite mainSprite) {
        for (PlayableEntity candidate : services().playerQuery()
                .playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (candidate == mainSprite) {
                continue;
            }
            if (candidate instanceof AbstractPlayableSprite sidekick) {
                applyLookUpPose(sidekick);
            }
        }
    }

    private void startExternalPlayerAnimation(boolean main) {
        if (main) {
            mainExternalFrameTimer = -1;
            mainExternalFrameIndex = 0;
        } else {
            sidekickExternalFrameTimer = -1;
            sidekickExternalFrameIndex = 0;
        }
    }

    private void updateExternalPlayerSprites(PlayableEntity player) {
        if (player instanceof AbstractPlayableSprite sprite) {
            ExternalAnimationState next = animateExternalPlayerSprite(
                    sprite,
                    SONIC_LAUNCH_LOOK_FRAMES,
                    mainExternalFrameTimer,
                    mainExternalFrameIndex);
            mainExternalFrameTimer = next.timer();
            mainExternalFrameIndex = next.index();
        }
        for (PlayableEntity candidate : services().playerQuery()
                .playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (candidate == player) {
                continue;
            }
            if (candidate instanceof AbstractPlayableSprite sidekick) {
                // loc_72C9E clears Player_2's anim byte before every external
                // animation call, leaving mapping_frame under script control.
                sidekick.setAnimationId(0);
                ExternalAnimationState next = animateExternalPlayerSprite(
                        sidekick,
                        SIDEKICK_LAUNCH_LOOK_FRAMES,
                        sidekickExternalFrameTimer,
                        sidekickExternalFrameIndex);
                sidekickExternalFrameTimer = next.timer();
                sidekickExternalFrameIndex = next.index();
            }
        }
    }

    private static ExternalAnimationState animateExternalPlayerSprite(
            AbstractPlayableSprite sprite,
            ExternalPlayerFrame[] script,
            int timer,
            int index) {
        sprite.setObjectMappingFrameControl(true);
        if (timer > 0) {
            sprite.setAnimationTick(timer - 1);
            return new ExternalAnimationState(timer - 1, index);
        }
        sprite.setAnimationTick(5);
        sprite.setAnimationFrameIndex((index + 1) * 2);
        // Terminal zero runs the boss callback without replacing mapping_frame.
        if (index >= script.length) {
            return new ExternalAnimationState(5, index + 1);
        }
        int scriptIndex = index;
        ExternalPlayerFrame frame = script[scriptIndex];
        sprite.setMappingFrame(frame.mappingFrame());
        // Animate_ExternalPlayerSprite changes render_flags bit 0 only; the
        // playable status-facing bit remains untouched.
        sprite.setRenderFlips(frame.direction() == Direction.LEFT, sprite.getRenderVFlip());
        return new ExternalAnimationState(frame.delay(), scriptIndex + 1);
    }

    private void spawnEngineFlamesOnce() {
        if (engineFlamesSpawned) {
            return;
        }
        engineFlamesSpawned = true;
        // ROM loc_72C3C uses CreateChild6_Simple, so both flame objects are
        // allocated with FindNextFreeObj semantics after this boss slot.
        spawnChild(() -> new EngineFlameChild(this, 0));
        spawnChild(() -> new EngineFlameChild(this, 2));
    }

    private void signalPadCollapseStart() {
        if (services().zoneRuntimeState() instanceof LbzZoneRuntimeState lbz) {
            lbz.requestPadCollapseStart();
        }
    }

    private void signalLaunchMilestoneA() {
        launchMilestoneA = true;
    }

    private void signalLaunchMilestoneB() {
        launchMilestoneB = true;
    }

    private void spawnDeathEggMiniatures(ExplosionSequencerChild sequencer) {
        int baseX = sequencer.getX();
        int baseY = sequencer.getY();
        for (int i = 0; i < 7; i++) {
            int index = i;
            sequencer.spawnCurrentChild(() -> new DeathEggMiniatureChild(this, baseX, baseY, index));
        }
    }

    private void loadEndingPalette() {
        byte[] line = null;
        try {
            if (services().romReader() != null
                    && services().romReader().size() >= Sonic3kConstants.PAL_LBZ_ENDING_ADDR + 32) {
                line = services().romReader().slice(Sonic3kConstants.PAL_LBZ_ENDING_ADDR, 32);
            } else if (services().rom() != null) {
                line = services().rom().readBytes(Sonic3kConstants.PAL_LBZ_ENDING_ADDR, 32);
            }
        } catch (Exception ex) {
            LOG.fine("Unable to load Pal_LBZEnding from ROM in current context: " + ex.getMessage());
        }
        S3kPaletteWriteSupport.applyLine(
                services().paletteOwnershipRegistryOrNull(),
                services().currentLevel(),
                services().graphicsManager(),
                PALETTE_OWNER,
                S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                1,
                line);
    }

    private void loadFinalBossPalette() {
        finalBossPaletteLoaded = true;
        byte[] line = null;
        try {
            if (services().romReader() != null
                    && services().romReader().size() >= Sonic3kConstants.PAL_LBZ_FINAL_BOSS_1_ADDR + 32) {
                line = services().romReader().slice(Sonic3kConstants.PAL_LBZ_FINAL_BOSS_1_ADDR, 32);
            } else if (services().rom() != null) {
                line = services().rom().readBytes(Sonic3kConstants.PAL_LBZ_FINAL_BOSS_1_ADDR, 32);
            }
        } catch (Exception ex) {
            LOG.fine("Unable to load Pal_LBZFinalBoss1 from ROM in current context: " + ex.getMessage());
        }
        S3kPaletteWriteSupport.applyLine(
                services().paletteOwnershipRegistryOrNull(),
                services().currentLevel(),
                services().graphicsManager(),
                PALETTE_OWNER,
                S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                1,
                line);
    }

    private PlayerCharacter currentPlayerCharacter() {
        if (services().zoneRuntimeState() instanceof S3kZoneRuntimeState s3kState) {
            return s3kState.playerCharacter();
        }
        return PlayerCharacter.SONIC_AND_TAILS;
    }

    private int cameraX() {
        return nativeCameraX(services());
    }

    private int cameraY() {
        return nativeCameraY(services());
    }

    /** Camera_X_pos for the native arena within a wider viewport. */
    private static int nativeCameraX(ObjectServices services) {
        var camera = services.camera();
        if (camera == null) return 0;
        if (services.zoneRuntimeState() instanceof LbzZoneRuntimeState state
                && state.centerNativeArenaCamera()) {
            return com.openggf.camera.NativeViewportFraming.nativeLeft(camera.getX(), camera.getWidth()) & 0xFFFF;
        }
        return camera.getX() & 0xFFFF;
    }

    private static int nativeCameraY(ObjectServices services) {
        return services.camera() == null ? 0 : Short.toUnsignedInt(services.camera().getY());
    }

    private void moveSprite2() {
        int nextX = ((getCentreX() << 8) | xSub) + xVel;
        int nextY = ((getCentreY() << 8) | ySub) + yVel;
        x = (nextX >> 8) & 0xFFFF;
        y = (nextY >> 8) & 0xFFFF;
        xSub = nextX & 0xFF;
        ySub = nextY & 0xFF;
    }

    private static int unsignedCompare(int a, int b) {
        return Integer.compare(a & 0xFFFF, b & 0xFFFF);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // $CD/loc_73046 never queues a sprite; CA owns the first draw after init.
        if (!initialized || isDestroyed()) {
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
        if (renderer != null && renderer.isReady()) {
            renderer.drawFrameIndex(mappingFrame, getX(), getY(), renderXFlip, false);
        }
    }

    @Override
    public boolean isHighPriority() {
        // ObjDat_LBZFinalBoss1 sets bit 15, so the rising ship clears the ramp
        // (sonic3k.asm:153219-153223).
        return true;
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.fromS3kWord(0x280);
    }

    @Override
    public int getOnScreenHalfWidth() {
        return 0x20;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return 0x20;
    }

    public String getBodyArtKey() {
        return Sonic3kObjectArtKeys.ROBOTNIK_SHIP;
    }

    public String getTurretArtKey() {
        return Sonic3kObjectArtKeys.LBZ_FINAL_BOSS_1;
    }

    public int getMappingFrame() {
        return mappingFrame;
    }

    public int getActivationTimer() {
        return activationTimer;
    }

    public int getRoutine() {
        return routine;
    }

    public int getYVelocity() {
        return yVel;
    }

    public int getRecoilTimer() {
        return recoilTimer;
    }

    public boolean isFinalBossPaletteLoaded() {
        return finalBossPaletteLoaded;
    }

    public boolean isLaserFiringNotchSet() {
        return (flags & FLAG_LASER_FIRING_NOTCH) != 0;
    }

    public boolean isDetachFlagSetForTest(int detachIndex) {
        return (flags & (1 << detachIndex)) != 0;
    }

    public FinalePhase getFinalePhase() {
        return finalePhase;
    }

    public boolean isFinalBoss2HandoffFlagSetForTest() {
        return (flags & FLAG_RELEASE_DEFEAT_SHOWER) != 0;
    }

    public boolean isBossExplosionPlcQueuedForTest() {
        return bossExplosionPlcQueued;
    }

    public boolean isDeathEggSmallArtQueuedForTest() {
        return deathEggSmallArtQueued;
    }

    public boolean isCutsceneAnchorRegisteredForTest() {
        return cutsceneAnchorRegistered;
    }

    public void activateForTest() {
        ensureInitialized();
        activate();
    }

    public void setRenderXFlipForTest(boolean renderXFlip) {
        this.renderXFlip = renderXFlip;
    }

    public void forceHitCountForTest(int hp) {
        this.hp = hp;
        this.collisionFlags = hp > 0 ? COLLISION_FLAGS : 0;
        this.pendingHitResolution = false;
    }

    public void finishHitFlashForTest() {
        this.invulnerabilityTimer = 0;
        this.collisionFlags = collisionBackup;
        this.statusBits &= ~STATUS_HIT_FLASH;
        this.routine = savedRoutine;
    }

    public void forceYVelocityForTest(int yVel) {
        this.yVel = yVel;
    }

    public void setCentreYForTest(int y) {
        setCentreY(y);
    }

    public void forceFinaleTimerForTest(int timer) {
        this.finaleTimer = timer;
    }

    public void setPlayersReadyForResultsForTest(boolean ready) {
        this.playersReadyForResults = ready;
    }

    public void signalResultsCompleteForTest() {
        this.resultsComplete = true;
    }

    public void signalLaunchMilestoneAForTest() {
        this.launchMilestoneA = true;
    }

    public void signalLaunchMilestoneBForTest() {
        this.launchMilestoneB = true;
    }

    public void forceSonicFinalePhaseForTest(FinalePhase phase) {
        this.finalePhase = phase;
    }

    private record ExternalPlayerFrame(int delay, int mappingFrame, Direction direction) {
    }

    private record ExternalAnimationState(int timer, int index) {
    }

    /**
     * Common boss child: tracks the boss at (dx, dy), renders one
     * Map_LBZFinalBoss1 frame, and deletes itself when the boss is defeated.
     */
    public abstract static class BossChild extends AbstractObjectInstance implements SpawnRewindRecreatable {
        /** Exact parent identity is hydrated only after every rewind shell exists. */
        protected LbzFinalBoss1Instance boss;
        protected int x;
        protected int y;
        protected int dx;
        protected int dy;
        protected int mappingFrame;
        protected int collisionFlags;
        protected boolean hFlip;
        protected boolean vFlip;
        protected boolean visible = true;

        protected BossChild(LbzFinalBoss1Instance boss, String name, int dx, int dy) {
            super(new ObjectSpawn((boss.getCentreX() + dx) & 0xFFFF, (boss.getCentreY() + dy) & 0xFFFF,
                    OBJECT_ID, 0, 0, false, 0), name);
            this.boss = boss;
            this.dx = dx;
            this.dy = dy;
            refreshFromBoss();
        }

        @Override
        public com.openggf.game.mutators.ObjectHeadRole headPresentationRole() {
            return com.openggf.game.mutators.ObjectHeadRole.BOSS;
        }

        @Override
        protected boolean skipsSameFrameUpdateAfterSpawn() {
            return boss.deferChildrenSameFrame;
        }

        @Override
        public boolean usesCurrentTouchResponseState() {
            // Each collidable child refreshes its coordinates before its draw/touch
            // helper publishes the slot to Collision_response_list.
            return true;
        }

        /** Phase-one shell: no gameplay initialization, allocation or parent lookup. */
        protected BossChild(ObjectSpawn spawn, String name) {
            super(spawn, name);
            x = spawn.x() & 0xFFFF;
            y = spawn.y() & 0xFFFF;
        }

        protected void refreshFromBoss() {
            x = (boss.getCentreX() + dx) & 0xFFFF;
            y = (boss.getCentreY() + dy) & 0xFFFF;
            updateDynamicSpawn(getX(), getY());
        }

        /**
         * Uses the native current-object allocation owner when managed by the
         * SST. Direct unit fixtures construct children without an ObjectManager,
         * so they fall back to the boss only to provide the injected services
         * needed to construct the same child graph.
         */
        protected <T extends AbstractObjectInstance> T spawnCurrentChild(
                java.util.function.Supplier<T> factory) {
            return tryServices() == null ? boss.spawnChild(factory) : spawnChild(factory);
        }

        @Override
        public int getX() {
            return x & 0xFFFF;
        }

        @Override
        public int getY() {
            return y & 0xFFFF;
        }

        public int getMappingFrame() {
            return mappingFrame;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (boss.isDestroyed() || (boss.statusBits & STATUS_DEFEATED) != 0) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            refreshFromBoss();
        }

        protected String renderArtKey() {
            return Sonic3kObjectArtKeys.LBZ_FINAL_BOSS_1;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (isDestroyed() || !visible) {
                return;
            }
            PatternSpriteRenderer renderer = getRenderer(renderArtKey());
            if (renderer != null && renderer.isReady()) {
                renderer.drawFrameIndex(mappingFrame, getX(), getY(), hFlip, vFlip, paletteOverride());
            }
        }

        protected int paletteOverride() {
            return -1;
        }

        public int paletteOverrideForTest() {
            return paletteOverride();
        }

        @Override
        public boolean isHighPriority() {
            // Ship parts set bit 15 or inherit the parent's art word
            // (sonic3k.asm:153224-153265, sonic3k.asm:177024). The pilot
            // explicitly copies that bit in sonic3k.asm:136261-136267.
            return true;
        }

        @Override
        public int getPriorityBucket() {
            return RenderPriority.fromS3kWord(0x200);
        }
    }

    /** Obj_RobotnikHead3 stays on the defeated ship as it falls. */
    public static final class RobotnikHeadChild extends BossChild {

        @Override
        public int getPriorityBucket() {
            // ObjDat_RobotnikHead (sonic3k.asm:136710-136714)
            return RenderPriority.fromS3kWord(0x280);
        }

        private final S3kBossPilot pilot = new S3kBossPilot();

        private RobotnikHeadChild(ObjectSpawn spawn) { super(spawn, "LBZFinalBoss1RobotnikHead"); }

        private RobotnikHeadChild(LbzFinalBoss1Instance boss) {
            super(boss, "LBZFinalBoss1RobotnikHead", 0, -0x1C);
        }

        @Override
        protected String renderArtKey() {
            return pilot.artKey();
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (boss.isDestroyed()) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            refreshFromBoss();
            hFlip = boss.renderXFlip;
            pilot.updateHead3(boss.services(), (boss.statusBits & STATUS_HIT_FLASH) != 0,
                    (boss.statusBits & STATUS_DEFEATED) != 0);
            mappingFrame = pilot.frame();
        }
    }

    /** ROM loc_73164 (ChildObjDat_737F0): frame 2, deletes on parent defeat. */
    public static final class TopAttachmentChild extends BossChild {

        private TopAttachmentChild(ObjectSpawn spawn) { super(spawn, "LBZFinalBoss1TopAttachment"); }
        private TopAttachmentChild(LbzFinalBoss1Instance boss) {
            super(boss, "LBZFinalBoss1TopAttachment", 0, -0x14);
            this.mappingFrame = 2;
        }
    }

    /**
     * Turret column segment (ChildObjDat_73766). Watches its detach bit on the
     * boss ({@code $38} bit == tag), explodes into debris + an explosion shower
     * when set, and shifts up $28 px when a detach hit-flash ends
     * (ROM loc_730C0).
     */
    public static final class TurretSegmentChild extends BossChild implements TouchResponseProvider {

        private TurretSegmentChild(ObjectSpawn spawn) { super(spawn, "LBZFinalBoss1TurretSegment"); }
        /** ROM ChildObjDat_7377A spray offsets (tags 0/1). */
        private static final int[][] SPRAY_OFFSETS_4 = {
                {-0x10, -4}, {0x10, -4}, {-0x10, 0x10}, {0x10, 0x10}
        };
        /** ROM ChildObjDat_73794 spray offsets (tag 2). */
        private static final int[][] SPRAY_OFFSETS_6 = {
                {-0x10, -8}, {0x10, -8}, {-0x10, 0x10}, {0x10, 0x10}, {-0x14, -0x20}, {0x14, -0x20}
        };
        /** ROM word_736AA debris velocities per spray subtype. */
        private static final int[][] SPRAY_VELOCITIES = {
                {-0x100, -0x200}, {0x100, -0x200}, {-0x200, -0x100},
                {0x200, -0x100}, {-0x300, -0x300}, {0x300, -0x300}
        };

        private int tag;
        private boolean nestedChildrenInitialized;
        private boolean detached;
        private boolean wasFlashing;

        private TurretSegmentChild(LbzFinalBoss1Instance boss, int tag, int dx, int dy) {
            super(boss, "LBZFinalBoss1TurretSegment", dx, dy);
            this.tag = tag;
            this.mappingFrame = tag == 2 ? 1 : 0;
            this.collisionFlags = 0xAD;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (detached) {
                ObjectLifetimeOps.expireDynamic(this); // loc_730F2
                return;
            }
            if (isDestroyed()) {
                return;
            }
            if (boss.isDestroyed()) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            ensureNestedChildrenInitialized();
            int detachBit = 1 << tag;
            if ((boss.flags & detachBit) != 0) {
                // loc_730B0 refreshes the position before sub_7361E sets
                // status bit 7. The later head slots still read this position
                // before loc_730F2 deletes the segment on its next entry
                // (sonic3k.asm:152640-152663).
                refreshFromBoss();
                detached = true;
                visible = false;
                spawnDebris();
                return;
            }
            // ROM loc_730C0: when the hit flash ends with bit 5 set, the
            // remaining segments close up by $28; the bottom segment clears bit 5.
            boolean flashing = (boss.statusBits & STATUS_HIT_FLASH) != 0;
            if (wasFlashing && !flashing && (boss.statusBits & STATUS_HIT_SHIFT) != 0) {
                dy -= 0x28;
                if (tag == 2) {
                    boss.statusBits &= ~STATUS_HIT_SHIFT;
                }
            }
            wasFlashing = flashing;
            refreshFromBoss();
        }

        /**
         * ROM loc_7308E/loc_73100 creates the segment's nested children from the
         * segment routine, after the segment itself has been allocated by the
         * boss's ChildObjDat_73766 pass. Keeping this out of the Java constructor
         * preserves that SST ordering and the corresponding parent links.
         */
        private void ensureNestedChildrenInitialized() {
            if (nestedChildrenInitialized) {
                return;
            }
            nestedChildrenInitialized = true;
            if (tag <= 1) {
                spawnCurrentChild(() -> new LaserHeadChild(boss, this, 0));
                spawnCurrentChild(() -> new LaserHeadChild(boss, this, 2));
            } else if (tag == 2) {
                spawnCurrentChild(() -> new GunPodChild(boss, this, -0x14, 0x30));
                spawnCurrentChild(() -> new GunPodChild(boss, this, 0x14, 0x30));
            }
        }

        /** ROM sub_7361E detach branch + sub_73682 debris setup. */
        private void spawnDebris() {
            int[][] offsets = tag == 2 ? SPRAY_OFFSETS_6 : SPRAY_OFFSETS_4;
            int[] frames = tag == 2
                    ? new int[] {0x27, 0x29, 0x28, 0x2A, 0x2B, 0x2C}
                    : new int[] {0x23, 0x25, 0x24, 0x26};
            for (int i = 0; i < offsets.length; i++) {
                int frame = frames[i];
                int debrisX = (x + offsets[i][0]) & 0xFFFF;
                int debrisY = (y + offsets[i][1]) & 0xFFFF;
                int debrisXVel = SPRAY_VELOCITIES[i][0];
                int debrisYVel = SPRAY_VELOCITIES[i][1];
                spawnCurrentChild(
                        () -> new DebrisChild(boss, debrisX, debrisY, debrisXVel, debrisYVel, frame));
            }
            spawnCurrentChild(() -> new ExplosionShowerChild(x, y, 0));
        }

        public int getDyForTest() {
            return dy;
        }

        @Override
        public int getCollisionFlags() {
            return detached || isDestroyed() ? 0 : collisionFlags;
        }

        @Override
        public int getCollisionProperty() {
            return 0;
        }
    }

    /**
     * Laser head pair (loc_731CE/sub_733FC): sweeps a 12-step arc along the top
     * segment, toggling the boss firing-notch flag and spawning a muzzle when
     * the new frame is 4 and the head's flip matches the boss's flip.
     */
    public static final class LaserHeadChild extends BossChild {

        @Override
        public int getPriorityBucket() {
            // word_736FE (sonic3k.asm:153241-153243)
            return RenderPriority.fromS3kWord(0x180);
        }

        private LaserHeadChild(ObjectSpawn spawn) { super(spawn, "LBZFinalBoss1LaserHead"); }
        private static final int[] FRAMES = {3, 4, 5, 6, 7, 8, 7, 6, 5, 4, 3, 0x2D};
        /** byte_734AA bit 7 per entry: x-flip set on the first six steps. */
        private static final boolean[] FRAME_XFLIP = {true, true, true, true, true, true,
                false, false, false, false, false, false};
        private static final int[] WAITS = {7, 0x5F, 7, 7, 7, 7, 7, 7, 7, 0x5F, 7, 0x27};
        /** byte_734CE has 11 pairs; the parked step (frame $2D) reuses the last. */
        private static final int[] X_OFFSETS = {0x27, 0x24, 0x24, 0x14, 0x0C, 0, -0x0C, -0x14, -0x24, -0x24, -0x27, -0x27};

        private TurretSegmentChild segment;
        private int nativeSubtype;
        private boolean detached;
        private boolean deletePending;
        private int debrisXVelocity;
        private int debrisYVelocity;
        private int debrisXSub;
        private int debrisYSub;
        private int step;
        private int stepTimer;
        private int flickerPhase;

        public LaserHeadChild(LbzFinalBoss1Instance boss, TurretSegmentChild segment, int subtype) {
            super(boss, "LBZFinalBoss1LaserHead", 0, 0);
            this.segment = segment;
            nativeSubtype = subtype;
            this.step = subtype == 0 ? 0 : 8;
            applyStep();
            // loc_731CE falls directly through loc_731F4 with $2E still zero,
            // so sub_733FC advances from the seeded table index immediately.
            this.stepTimer = 0;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (deletePending) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            if (detached) {
                moveDebris();
                return;
            }
            if (boss.isDestroyed() || (boss.statusBits & STATUS_DEFEATED) != 0
                    || segment == null) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            boolean detachedSegment = segment.detached || segment.isDestroyed();
            // The ROM segment publishes its position before Obj_LBZFinalBoss1LaserHead
            // reads the parent-relative coordinates. Keep that relationship explicit when
            // the managed SST order places a recreated head before its segment.
            if (!detachedSegment) {
                segment.refreshFromBoss();
            }
            if (--stepTimer < 0) {
                advanceStep();
            }
            x = (segment.getX() + X_OFFSETS[step]) & 0xFFFF;
            y = (segment.getY() - 8) & 0xFFFF;
            // ROM Child_Draw_Sprite_FlickerMove: drawn every other frame.
            flickerPhase ^= 1;
            visible = flickerPhase == 0 && FRAMES[step] != 0x2D;
            updateDynamicSpawn(getX(), getY());
            if (detachedSegment) {
                // loc_731F4 (sonic3k.asm:152751-152754) supplies d0=4 to
                // Child_Draw_Sprite_FlickerMove (sonic3k.asm:178205-178219). The head
                // moves with Set_IndexedVelocity (sonic3k.asm:179254-179268) while the
                // muzzle follows that same parent at loc_73270 (sonic3k.asm:152796-152801).
                int entry = Sonic3kConstants.OBJECT_VELOCITY_INDEX_ADDR + 4 + 2 * nativeSubtype;
                try {
                    var reader = boss.services().romReader();
                    int vx = reader.readS16BE(entry);
                    debrisXVelocity = hFlip ? -vx : vx;
                    debrisYVelocity = reader.readS16BE(entry + 2);
                } catch (IOException ex) {
                    throw new IllegalStateException("Unable to load LBZ head velocity", ex);
                }
                segment = null;
                detached = true;
                visible = true;
            }
        }

        /** Obj_FlickerMove (sonic3k.asm:179086-179100) delegates to MoveSprite (sonic3k.asm:36072-36082). */
        private void moveDebris() {
            int nextX = (x << 8) + debrisXSub + debrisXVelocity;
            int nextY = (y << 8) + debrisYSub + debrisYVelocity;
            x = (nextX >>> 8) & 0xFFFF;
            y = (nextY >>> 8) & 0xFFFF;
            debrisXSub = nextX & 0xFF;
            debrisYSub = nextY & 0xFF;
            debrisYVelocity = (short) (debrisYVelocity + 0x38);
            updateDynamicSpawn(x, y);
            deletePending = S3kBossFlickerMove.isOutsideNativeBounds(x, y, boss.cameraX(), boss.cameraY());
            visible = !deletePending && !visible;
        }

        private void advanceStep() {
            if (boss.renderXFlip) {
                step = step == 0 ? 11 : step - 1;
            } else {
                step = (step + 1) % 12;
            }
            applyStep();
            boss.flags &= ~FLAG_LASER_FIRING_NOTCH;
            if (mappingFrame == 4) {
                boss.flags |= FLAG_LASER_FIRING_NOTCH;
                // ROM loc_73450: d2 != 0 when the head's table flip matches the
                // boss's render flip.
                if (hFlip == boss.renderXFlip) {
                    boolean muzzleFlip = hFlip;
                    int muzzleDx = muzzleFlip ? 8 : -8;
                    spawnCurrentChild(
                            () -> new MuzzleLaserChild(boss, this, muzzleDx, 0, muzzleFlip));
                }
            }
        }

        private void applyStep() {
            mappingFrame = FRAMES[step];
            hFlip = FRAME_XFLIP[step];
            stepTimer = WAITS[step];
            if (boss.hard) {
                // Leave the muzzle's full countdown, blink and charge
                // intact. Even the shorter notch outlasts all three.
                if (mappingFrame == 4) stepTimer -= boss.hardKnuckles ? 4 : 8;
                else if (mappingFrame == 0x2D) stepTimer -= boss.hardKnuckles ? 4 : 6;
                else if (!boss.hardKnuckles || (step & 1) == 0) stepTimer--;
            }
        }

        public void forceArcStepForTest(int step) {
            this.step = Math.floorMod(step, 12);
            applyStep();
        }

        public void forceStepTimerExpiredForTest() {
            this.stepTimer = 0;
        }
    }

    /**
     * Muzzle charge + laser bolt (loc_7321A): nine shortening countdowns while
     * tracking the head, a $18-frame blink (drawn every other frame), a charge
     * animation, then the bolt fires at ±$800 spawning a beam trail each frame.
     */
    public static final class MuzzleLaserChild extends BossChild implements TouchResponseProvider {

        @Override
        public int getPriorityBucket() {
            // word_73704 (sonic3k.asm:153244-153247)
            return RenderPriority.fromS3kWord(0x100);
        }

        private MuzzleLaserChild(ObjectSpawn spawn) { super(spawn, "LBZFinalBoss1MuzzleLaser"); }
        /** byte_73849: charge anim frames at delay 0. */
        private static final int[] CHARGE_FRAMES = {0x17, 0x17, 0x18, 0x19, 0x1A, 0x1B};

        /**
         * parent3 until loc_732BA: the fired bolt never reads it again. Dropped earlier
         * when the head retires, so no stage keeps a reference to a retired object.
         */
        private LaserHeadChild head;
        /** The parent3 position Refresh_ChildPositionAdjusted last read from the head. */
        private int headX;
        private int headY;
        private boolean fireFlip;
        private int countdownTimer;
        private int countdownStep = 8;
        private int blinkTimer = 0x18;
        private int chargeIndex = -1;
        private int xVelocity;
        private int xSubFixed;
        private boolean blinking;
        private boolean fired;
        private boolean pendingDelete;

        private MuzzleLaserChild(LbzFinalBoss1Instance boss, BossChild source, int dx, int dy, boolean fireFlip) {
            super(boss, "LBZFinalBoss1MuzzleLaser", dx, dy);
            // A live laser tracks its head. The final stationary gun pod
            // supplies a fixed muzzle for the same telegraphed shot.
            this.head = source instanceof LaserHeadChild laser ? laser : null;
            this.headX = source.getX();
            this.headY = source.getY();
            this.fireFlip = fireFlip;
            this.hFlip = fireFlip;
            this.mappingFrame = 0x0F;
        }

        @Override
        public boolean usesCustomOutOfRangeCheck() {
            // Sprite_CheckDeleteTouch installs Delete_Current_Sprite. The
            // next pass releases this slot (sonic3k.asm:179103-179110,179039-179048).
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!fired) {
                if (boss.isDestroyed() || (boss.statusBits & STATUS_DEFEATED) != 0) {
                    ObjectLifetimeOps.expireDynamic(this);
                    return;
                }
                updateCharging();
                updateDynamicSpawn(getX(), getY());
                return;
            }
            if (pendingDelete || boss.isDestroyed()) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            int next = ((getX() << 8) | (xSubFixed & 0xFF)) + xVelocity;
            x = (next >> 8) & 0xFFFF;
            xSubFixed = next & 0xFF;
            spawnTrail(vIntRunCount);
            updateDynamicSpawn(getX(), getY());
            if (!isInRangeAt(x)) {
                pendingDelete = true;
                collisionFlags = 0;
                visible = false;
            }
        }

        private void updateCharging() {
            // Only loc_73232 tests the head's status bit 7. The blink and
            // charge routines keep refreshing through the firing callback
            // (sonic3k.asm:152772-152820).
            if (head != null && (head.detached || head.isDestroyed()) && chargeIndex < 0 && !blinking) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            if (head != null && head.isDestroyed()) {
                head = null;
            }
            if (head != null) {
                headX = head.getX();
                headY = head.getY();
            }
            if (chargeIndex >= 0) {
                // loc_732A8 refreshes the parent-relative position before
                // every Animate_Raw dispatch, including the callback that fires.
                x = (headX + dx) & 0xFFFF;
                y = (headY + dy) & 0xFFFF;
                // Charge anim, delay 0: one frame per entry, then fire.
                chargeIndex++;
                if (chargeIndex >= CHARGE_FRAMES.length) {
                    fire();
                    return;
                }
                mappingFrame = CHARGE_FRAMES[chargeIndex];
                return;
            }
            x = (headX + dx) & 0xFFFF;
            y = (headY + dy) & 0xFFFF;
            if (!blinking) {
                if (--countdownTimer < 0) {
                    countdownTimer = countdownStep--;
                    if (countdownStep < -1) {
                        blinking = true;
                    }
                }
                visible = true;
                return;
            }
            // ROM loc_73270: $18 frames drawing every other frame.
            blinkTimer--;
            visible = (blinkTimer & 1) == 0;
            if (blinkTimer < 0) {
                chargeIndex = 0;
                mappingFrame = CHARGE_FRAMES[0];
                visible = true;
            }
        }

        /** ROM loc_732BA. */
        private void fire() {
            fired = true;
            // loc_732F6 (MoveSprite2, Sprite_CheckDeleteTouch) never reads parent3 again.
            head = null;
            collisionFlags = 0x9C;
            mappingFrame = 0x11;
            visible = true;
            x = (x + (fireFlip ? 0x2C : -0x2C)) & 0xFFFF;
            xVelocity = fireFlip ? 0x800 : -0x800;
            boss.services().playSfx(Sonic3kSfx.LASER.id);
        }

        /** ROM loc_732F6: one trail child per frame, anim variant by frame parity. */
        private void spawnTrail(int vIntRunCount) {
            boolean variantB = (vIntRunCount & 1) != 0;
            LaserTrailChild trail = spawnCurrentChild(
                    () -> new LaserTrailChild(boss, x, y, variantB));
            if (trail.isDestroyed()) {
                return;
            }
            // Both branches of loc_732F6 reach sub_734E4 unconditionally
            // (sonic3k.asm:152841-152858,153037-153043). A successful child
            // never skips its random offset when the top segment separates.
            int random = boss.services().rng().nextRaw();
            // sub_734E4 swaps Random_Number's result before masking the byte.
            int trailDx = 0x18 + ((random >>> 16) & 7);
            // loc_7333A calls Refresh_ChildPositionAdjusted after the
            // projectile moves. Positive child_dx trails a left-moving bolt.
            // Only a flipped parent negates it (sonic3k.asm:152862-152870,177391-177405).
            trail.setLaunchPosition((x + (fireFlip ? -trailDx : trailDx)) & 0xFFFF, y, fireFlip);
        }

        public boolean isFiredForTest() {
            return fired;
        }

        public int getXVelocityForTest() {
            return xVelocity;
        }

        @Override
        public int getCollisionFlags() {
            return isDestroyed() ? 0 : collisionFlags;
        }

        @Override
        public int getCollisionProperty() {
            return 0;
        }

        @Override
        protected int paletteOverride() {
            return LASER_AND_THRUSTER_PALETTE_LINE;
        }
    }

    /** Beam trail at loc_7333A. The callback keeps the final drawing for its own pass. */
    public static final class LaserTrailChild extends BossChild {
        @Override
        public int getPriorityBucket() {
            // word_7370C (sonic3k.asm:153248-153250)
            return RenderPriority.fromS3kWord(0x100);
        }

        private LaserTrailChild(ObjectSpawn spawn) {
            super(spawn, "LBZFinalBoss1LaserTrail");
            frames = FRAMES_A.clone();
        }
        private static final int[] FRAMES_A = {0x1C, 0x1C, 0x1D, 0x1E};
        private static final int[] FRAMES_B = {0x1F, 0x1F, 0x20, 0x21};

        private final int[] frames;
        private int animIndex;

        private LaserTrailChild(LbzFinalBoss1Instance boss, int x, int y, boolean variantB) {
            super(boss, "LBZFinalBoss1LaserTrail", 0, 0);
            this.x = x & 0xFFFF;
            this.y = y & 0xFFFF;
            this.frames = variantB ? FRAMES_B.clone() : FRAMES_A.clone();
            this.mappingFrame = frames[0];
        }

        private void setLaunchPosition(int x, int y, boolean flipped) {
            this.hFlip = flipped;
            this.x = x & 0xFFFF;
            this.y = y & 0xFFFF;
            updateDynamicSpawn(getX(), getY());
        }

        @Override
        public boolean usesCustomOutOfRangeCheck() {
            // loc_73358 draws until the animation callback deletes the trail.
            // It has no range tail (sonic3k.asm:152862-152870,153382-153385).
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            // Animate_Raw increments before indexing. $F4 hands off to
            // Go_Delete_Sprite and still reaches Draw_Sprite on this pass
            // (sonic3k.asm:177432-177449,177476-177480,179227-179230).
            if (animIndex >= frames.length) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            if (++animIndex < frames.length) {
                mappingFrame = frames[animIndex];
            }
        }

        @Override
        protected int paletteOverride() {
            return LASER_AND_THRUSTER_PALETTE_LINE;
        }
    }

    /**
     * Orbiting spiked pod (loc_73396): circles the ship at radius 32
     * (MoveSprite_CircularSimpleOffset, d2 = 3), child_dy = -$14, with the
     * raw render-flag rotation each anim cycle.
     */
    public static final class OrbitingPodChild extends BossChild implements TouchResponseProvider {

        @Override
        public int getPriorityBucket() {
            // ObjDat3_73712 (sonic3k.asm:153251-153255)
            return RenderPriority.fromS3kWord(0x300);
        }

        private OrbitingPodChild(ObjectSpawn spawn) { super(spawn, "LBZFinalBoss1OrbitingPod"); }
        /** byte_7385D: frames C,D,E,D,C at delay 1, then the $F4 flag-rotate callback. */
        private static final int[] ANIM_FRAMES = {0x0C, 0x0D, 0x0E, 0x0D, 0x0C};

        private int phase;
        private int animIndex;
        private int animTimer = 1;
        private int rotateState;

        private OrbitingPodChild(LbzFinalBoss1Instance boss, int subtype) {
            super(boss, "LBZFinalBoss1OrbitingPod", 0, 0);
            this.phase = subtype == 0 ? 0 : 0x80;
            this.mappingFrame = ANIM_FRAMES[0];
            this.collisionFlags = 0x97;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (boss.isDestroyed() || (boss.statusBits & STATUS_DEFEATED) != 0) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            animate();
            phase = (phase + 1) & 0xFF;
            // d2 = 3: 16.16 offset = (sin << 16) >> 3.
            int offsetX = (TrigLookupTable.sinHex(phase) << 13) >> 16;
            int offsetY = (TrigLookupTable.cosHex(phase) << 13) >> 16;
            x = (boss.getCentreX() + offsetX) & 0xFFFF;
            y = (boss.getCentreY() - 0x14 + offsetY) & 0xFFFF;
            updateDynamicSpawn(getX(), getY());
        }

        private void animate() {
            if (--animTimer >= 0) {
                return;
            }
            animTimer = 1;
            animIndex++;
            if (animIndex >= ANIM_FRAMES.length) {
                animIndex = 0;
                // loc_733E2: rotate the two low render-flag bits each cycle.
                rotateState = (rotateState + 1) & 3;
                hFlip = (rotateState & 1) != 0;
                vFlip = (rotateState & 2) != 0;
            }
            mappingFrame = ANIM_FRAMES[animIndex];
        }

        @Override
        public int getCollisionFlags() {
            return isDestroyed() ? 0 : collisionFlags;
        }

        @Override
        public int getCollisionProperty() {
            return 0;
        }
    }

    /** Gun pods (loc_73364, children of the bottom segment): anim 9/A/B, fire-shield immune. */
    public static final class GunPodChild extends BossChild implements TouchResponseProvider {

        @Override
        public int getPriorityBucket() {
            // word_736F0 (sonic3k.asm:153234-153237)
            return RenderPriority.fromS3kWord(0x280);
        }

        private GunPodChild(ObjectSpawn spawn) { super(spawn, "LBZFinalBoss1GunPod"); }
        private static final int SHIELD_REACTION_FIRE = 1 << 4;
        private static final int[] ANIM_FRAMES = {9, 0x0A, 0x0B};
        private static final TouchResponseProfile TOUCH_RESPONSE_PROFILE = new TouchResponseProfile(
                TouchCategoryDecodeMode.NORMAL,
                false,
                true,
                false,
                TouchShieldDeflectCapability.NONE,
                SHIELD_REACTION_FIRE,
                TouchAttackBouncePolicy.STANDARD_ENEMY_KILL,
                TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
                TouchOverlapStopPolicy.STOP_AFTER_FIRST_OVERLAP_FOR_ALL_ACTORS);

        private TurretSegmentChild segment;
        private int animIndex;
        private int animTimer = 2;

        private GunPodChild(LbzFinalBoss1Instance boss, TurretSegmentChild segment, int dx, int dy) {
            super(boss, "LBZFinalBoss1GunPod", dx, dy);
            this.segment = segment;
            this.mappingFrame = ANIM_FRAMES[0];
            this.collisionFlags = 0x89;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (boss.isDestroyed() || segment == null || segment.isDestroyed()) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            if (--animTimer < 0) {
                animTimer = 2;
                animIndex = (animIndex + 1) % ANIM_FRAMES.length;
                mappingFrame = ANIM_FRAMES[animIndex];
            }
            x = (segment.getX() + dx) & 0xFFFF;
            y = (segment.getY() + dy) & 0xFFFF;
            updateDynamicSpawn(getX(), getY());
            if (boss.hardKnuckles && boss.routine == ROUTINE_FINAL_AIM && boss.finalWait == FINAL_AIM_TIME
                    && (dx > 0) == boss.renderXFlip) {
                spawnCurrentChild(() -> new MuzzleLaserChild(boss, this, dx > 0 ? 8 : -8, 0, dx > 0));
            }
        }

        @Override
        public int getCollisionFlags() {
            return isDestroyed() ? 0 : collisionFlags;
        }

        @Override
        public int getCollisionProperty() {
            return 0;
        }

        @Override
        public int getShieldReactionFlags() {
            return SHIELD_REACTION_FIRE;
        }

        @Override
        protected int paletteOverride() {
            return LASER_AND_THRUSTER_PALETTE_LINE;
        }

        @Override
        public TouchResponseProfile getTouchResponseProfile() {
            return TOUCH_RESPONSE_PROFILE;
        }

        @Override
        public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
            return TOUCH_RESPONSE_PROFILE;
        }
    }

    /** Hit sparks (loc_73192): frames $10/$22 at ±$10, alive while the flash lasts. */
    public static final class HitSparkChild extends BossChild {

        @Override
        public int getPriorityBucket() {
            // ObjDat3_7372A (sonic3k.asm:153261-153265)
            return RenderPriority.fromS3kWord(0x280);
        }

        private HitSparkChild(ObjectSpawn spawn) { super(spawn, "LBZFinalBoss1HitSpark"); }
        private HitSparkChild(LbzFinalBoss1Instance boss, int dx, int dy, boolean alternate) {
            super(boss, "LBZFinalBoss1HitSpark", dx, dy);
            this.mappingFrame = alternate ? 0x22 : 0x10;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if ((boss.statusBits & STATUS_HIT_FLASH) == 0) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            refreshFromBoss();
        }
    }

    /** Segment debris at loc_73138. TimedSprite_ScreenLock owns retirement. */
    public static final class DebrisChild extends BossChild {

        private DebrisChild(ObjectSpawn spawn) { super(spawn, "LBZFinalBoss1Debris"); }
        private int life = 0x60;
        private int xFixed;
        private int yFixed;
        private int xVelocity;
        private int yVelocity;

        private DebrisChild(LbzFinalBoss1Instance boss, int x, int y, int xVel, int yVel, int frame) {
            super(boss, "LBZFinalBoss1Debris", 0, 0);
            this.x = x & 0xFFFF;
            this.y = y & 0xFFFF;
            this.xFixed = this.x << 16;
            this.yFixed = this.y << 16;
            this.xVelocity = xVel;
            this.yVelocity = yVel;
            this.mappingFrame = frame;
        }

        @Override
        public boolean usesCustomOutOfRangeCheck() {
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            // Go_Delete_Sprite_2 installs Delete_Current_Sprite for the next
            // dispatch (sonic3k.asm:152686-152696,178910-178918,179237-179240).
            if (life < 0) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            // ROM MoveSprite: move by old velocity, then gravity $38.
            xFixed += xVelocity << 8;
            yFixed += yVelocity << 8;
            yVelocity += 0x38;
            x = (xFixed >> 16) & 0xFFFF;
            y = (yFixed >> 16) & 0xFFFF;
            updateDynamicSpawn(getX(), getY());
            life--;
        }

        public int getYVelForTest() {
            return yVelocity;
        }
    }

    /** Child6_CreateBossExplosion wrapper (subtype 0/4/$C parameter sets). */
    public static final class ExplosionShowerChild extends AbstractObjectInstance implements SpawnRewindRecreatable {

        private ExplosionShowerChild(ObjectSpawn spawn) { super(spawn, "LBZFinalBoss1ExplosionShower"); }

        @Override
        public com.openggf.game.mutators.ObjectHeadRole headPresentationRole() {
            return com.openggf.game.mutators.ObjectHeadRole.BOSS;
        }
        private transient S3kBossExplosionController controller;
        private boolean dispatchInitialExplosion;
        private ObjectRefId followingBossId;
        private int followingDelay;
        private boolean followingPendingDelete;
        private final com.openggf.game.rewind.RewindStateful<?> controllerRewind =
                com.openggf.game.sonic3k.objects.S3kBossExplosionInternalAccess.rewindState(
                        () -> controller, value -> controller = value, () -> services().rng());

        private ExplosionShowerChild(int x, int y, int subtype) {
            // The timed turret and launch showers own their copied coordinates.
            super(new ObjectSpawn(x & 0xFFFF, y & 0xFFFF, OBJECT_ID, subtype, 0, false, 0),
                    "LBZFinalBoss1ExplosionShower");
            this.controller = new S3kBossExplosionController(x & 0xFFFF, y & 0xFFFF, subtype, services().rng());
            // Obj_CreateBossExplosion (sonic3k.asm:176750-176775) tail-calls
            // the zeroed Obj_Wait from a fresh slot.
            this.dispatchInitialExplosion = true;
        }

        private ExplosionShowerChild(LbzFinalBoss1Instance boss) {
            super(new ObjectSpawn(boss.getCentreX() & 0xFFFF, boss.getCentreY() & 0xFFFF, OBJECT_ID, 4, 0, false, 0),
                    "LBZFinalBoss1ExplosionShower");
            var manager = services().objectManager();
            followingBossId = manager == null ? null : manager.objectQuery().identityOf(boss).orElse(null);
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) { }

        @Override
        public boolean isHighPriority() { return false; }

        @Override
        public int getPriorityBucket() { return 4; }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (spawn.subtype() == 4) {
                updateFollowingShower();
                return;
            }
            if (controller.isFinished()) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            if (dispatchInitialExplosion) {
                dispatchInitialExplosion = false;
                controller.dispatchCreation();
            } else {
                controller.tick();
            }
            for (S3kBossExplosionController.PendingExplosion pending : controller.drainPendingExplosions()) {
                if (pending.playSfx()) {
                    services().playSfx(Sonic3kSfx.EXPLODE.id);
                }
                spawnChild(() -> new S3kBossExplosionChild(pending.x(), pending.y()));
            }
        }

        private void updateFollowingShower() {
            if (followingPendingDelete) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            // Obj_WaitForParent (sonic3k.asm:176818-176826) follows the live
            // boss until bit 5 or deletion. Resolve by occurrence so the final
            // delete dispatch can survive rewind without a retired reference.
            var manager = services().objectManager();
            var parent = followingBossId == null ? null : manager.objectQuery().resolve(followingBossId).orElse(null);
            if (!(parent instanceof LbzFinalBoss1Instance boss)
                    || boss.isDestroyed() || (boss.flags & FLAG_RELEASE_DEFEAT_SHOWER) != 0) {
                followingPendingDelete = true;
                return;
            }
            updateDynamicSpawn(boss.getCentreX() & 0xFFFF, boss.getCentreY() & 0xFFFF);
            if (--followingDelay >= 0) {
                return;
            }
            // Obj_BossExpControl1 (sonic3k.asm:176830-176845) keeps the
            // negative $80 count indefinitely and allocates before RNG.
            followingDelay = 2;
            var explosion = spawnChild(() -> S3kBossExplosionChild.createWithNativeInitSfx(getX(), getY()));
            if (!explosion.isDestroyed()) {
                int random = services().rng().nextRaw();
                explosion.setSpawnPosition(getX() + S3kExplosionOffsets.xOffset(random, 0x20),
                        getY() + S3kExplosionOffsets.yOffset(random, 0x20));
            }
        }
    }

    private static final class P2EndingPoseWatcherChild extends BossChild {

        private P2EndingPoseWatcherChild(ObjectSpawn spawn) { super(spawn, "LBZFinalBoss1P2EndingPoseWatcher"); }
        private P2EndingPoseWatcherChild(LbzFinalBoss1Instance boss) {
            super(boss, "LBZFinalBoss1P2EndingPoseWatcher", 0, 0);
            this.visible = false;
        }

        /** ROM loc_72CFA: pose P2 once grounded and alive, then delete. */
        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            PlayableEntity main = boss.mainPlayer();
            boolean allPosed = true;
            for (PlayableEntity candidate : boss.services().playerQuery()
                    .playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
                if (candidate == main) {
                    continue;
                }
                if (candidate.getDead()) {
                    continue;
                }
                if (candidate.getAir()) {
                    allPosed = false;
                    continue;
                }
                boss.applyEndingPose(candidate);
            }
            if (allPosed) {
                ObjectLifetimeOps.expireDynamic(this);
            }
        }
    }

    private static final class LbzFinalBossResultsScreenObjectInstance
            extends S3kResultsScreenObjectInstance {
        private LbzFinalBossResultsScreenObjectInstance(PlayerCharacter character) {
            super(character, 1);
        }

        private LbzFinalBossResultsScreenObjectInstance() {
            super(true);
        }

        @Override
        public AbstractResultsScreen recreateForRewind(RewindRecreateContext ctx) {
            return ObjectConstructionContext.construct(ctx.objectServices(),
                    LbzFinalBossResultsScreenObjectInstance::new);
        }

    }

    /**
     * Launch foreground family, loc_72D24-loc_72FD8 (sonic3k.asm:152338-152565).
     * The sequencer outlives the engine flame. The miniatures keep flying
     * after the sequencer disappears and even after loc_72CDA deletes the
     * boss during the fade (sonic3k.asm:152310-152317).
     *
     * The cartridge signals the launch through bits 0 and 1 of _unkFA88 at
     * loc_72E36 (sonic3k.asm:152429-152435) and loc_72F2C (sonic3k.asm:152513-152518).
     * Here the launching boss holds those flags. Record its identity so a
     * restored child can signal that same boss while it lives and still
     * finish normally when its slot is empty or reused.
     */
    private abstract static class LaunchForegroundChild extends AbstractObjectInstance
            implements SpawnRewindRecreatable {
        /** The launch can still be captured after loc_72CDA removes the boss. */
        private ObjectRefId bossId;
        @RewindTransient(reason = "Unmanaged-fixture link only; managed members resolve bossId by occurrence.")
        private final LbzFinalBoss1Instance unmanagedBoss;
        protected int x;
        protected int y;
        protected int xSub;
        protected int ySub;
        protected int xVel;
        protected int yVel;
        protected int mappingFrame;
        protected boolean hFlip;
        protected boolean vFlip;
        protected boolean visible = true;

        protected LaunchForegroundChild(LbzFinalBoss1Instance boss, String name, int x, int y, int subtype) {
            this(name, x, y, subtype, occurrenceOf(boss), boss);
        }

        /** Same launching boss as the allocating member, which may outlive that boss. */
        protected LaunchForegroundChild(LaunchForegroundChild allocator, String name, int x, int y, int subtype) {
            this(name, x, y, subtype, allocator.bossId, allocator.unmanagedBoss);
        }

        private LaunchForegroundChild(String name, int x, int y, int subtype,
                ObjectRefId bossId, LbzFinalBoss1Instance boss) {
            super(new ObjectSpawn(x, y, OBJECT_ID, subtype, 0, false, y), name);
            this.bossId = bossId;
            this.unmanagedBoss = bossId == null ? boss : null;
            this.x = x & 0xFFFF;
            this.y = y & 0xFFFF;
        }

        /** Phase-one shell: no allocation, RNG, palette load or parent lookup. */
        protected LaunchForegroundChild(ObjectSpawn spawn, String name) {
            super(spawn, name);
            this.unmanagedBoss = null;
            this.x = spawn.x() & 0xFFFF;
            this.y = spawn.y() & 0xFFFF;
        }

        private static ObjectRefId occurrenceOf(LbzFinalBoss1Instance boss) {
            ObjectServices services = boss.tryServices();
            var manager = services == null ? null : services.objectManager();
            return manager == null ? null : manager.objectQuery().identityOf(boss).orElse(null);
        }

        /** The launching boss, or null once loc_72CDA has deleted it; never another final boss. */
        protected LbzFinalBoss1Instance boss() {
            if (bossId == null) {
                return unmanagedBoss;
            }
            return familyServices().objectManager().objectQuery().resolve(bossId).orElse(null)
                    instanceof LbzFinalBoss1Instance owner ? owner : null;
        }

        /** Members that run only before milestone B, while the boss is necessarily live. */
        protected LbzFinalBoss1Instance requireBoss() {
            LbzFinalBoss1Instance owner = boss();
            if (owner == null) {
                throw new IllegalStateException(getClass().getSimpleName() + " outlived its launching boss");
            }
            return owner;
        }

        protected ObjectServices familyServices() {
            ObjectServices own = tryServices();
            return own != null ? own : unmanagedBoss.services();
        }

        @Override
        public int getX() {
            return x & 0xFFFF;
        }

        @Override
        public int getY() {
            return y & 0xFFFF;
        }

        protected void moveSprite2() {
            int nextX = ((getX() << 8) | xSub) + xVel;
            int nextY = ((getY() << 8) | ySub) + yVel;
            x = (nextX >> 8) & 0xFFFF;
            y = (nextY >> 8) & 0xFFFF;
            xSub = nextX & 0xFF;
            ySub = nextY & 0xFF;
            updateDynamicSpawn(getX(), getY());
        }

        /** See {@link BossChild#spawnCurrentChild(java.util.function.Supplier)}. */
        protected <T extends AbstractObjectInstance> T spawnCurrentChild(
                java.util.function.Supplier<T> factory) {
            return tryServices() == null ? unmanagedBoss.spawnChild(factory) : spawnChild(factory);
        }

        protected boolean spriteCheckDeleteXYKeepsAlive() {
            int xAligned = getX() & 0xFF80;
            int coarseBack = (nativeCameraX(familyServices()) - 0x80) & 0xFF80;
            int xDistance = (xAligned - coarseBack) & 0xFFFF;
            if (xDistance > 0x280) {
                return false;
            }
            int yDistance = (getY() - nativeCameraY(familyServices()) + 0x80) & 0xFFFF;
            return yDistance < 0x200;
        }

        protected String renderArtKey() {
            return Sonic3kObjectArtKeys.LBZ2_DEATH_EGG_SMALL;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (isDestroyed() || !visible) {
                return;
            }
            PatternSpriteRenderer renderer = getRenderer(renderArtKey());
            if (renderer != null && renderer.isReady()) {
                renderer.drawFrameIndex(mappingFrame, getX(), getY(), hFlip, vFlip,
                        this instanceof DeathEggExplosionDebrisChild ? 2 : 1);
            }
        }

        @Override
        public boolean isHighPriority() {
            return false;
        }

        @Override
        public int getPriorityBucket() {
            // ObjDat3_73736/73742/7374E/7375A: $300/$380/$300/$300.
            return this instanceof DeathEggMiniatureChild ? 7 : 6;
        }
    }

    /**
     * Launch-pad engine flame stream (loc_72D24): an invisible emitter that
     * spawns a single boss explosion in a ±$10 box every 4 frames
     * (sub_83E84) while moving apart and rising.
     */
    private static final class EngineFlameChild extends LaunchForegroundChild {
        private static final int FLAME_X = 0x4430;
        private static final int FLAME_Y = 0x0728;
        private static final int EXPLOSION_X = 0x4430;
        private static final int EXPLOSION_Y = 0x0678;
        private int phase;
        private int timer = 0x41;
        private int emitTimer;
        @RewindTransient(reason = "Flame role; carried by the captured spawn subtype.")
        private final int subtype;

        private EngineFlameChild(ObjectSpawn spawn) {
            super(spawn, "LBZFinalBoss1EngineFlame");
            this.subtype = spawn.subtype();
        }

        private EngineFlameChild(LbzFinalBoss1Instance boss, int subtype) {
            super(boss, "LBZFinalBoss1EngineFlame", FLAME_X, FLAME_Y, subtype);
            this.subtype = subtype;
            this.xVel = subtype == 0 ? 0x0200 : -0x0200;
            this.visible = false;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            // ROM loc_72D5A: every 4 frames spawn one explosion at ±$10.
            if (--emitTimer < 0) {
                emitTimer = 3;
                // sub_83E84 allocates before consuming Random_Number.
                S3kBossExplosionChild explosion = spawnCurrentChild(
                        () -> new S3kBossExplosionChild(x, y));
                if (!explosion.isDestroyed()) {
                    int random = familyServices().rng().nextRaw();
                    int ox = (random & 0x1F) - 0x10;
                    int oy = ((random >>> 16) & 0x1F) - 0x10;
                    explosion.setSpawnPosition(x + ox, y + oy);
                    familyServices().playSfx(Sonic3kSfx.EXPLODE.id);
                }
            }
            moveSprite2();
            if (--timer >= 0) {
                return;
            }
            if (phase == 0) {
                // ROM loc_72D78.
                phase = 1;
                timer = 0x57;
                xVel = 0;
                yVel = -0x0200;
                return;
            }
            // ROM loc_72D92: shared boss-explosion subtype $C + the sequencer.
            // ROM loc_72D92 creates this controller with CreateChild1_Normal
            // from the flame that just finished its stream.
            spawnCurrentChild(
                    () -> new ExplosionShowerChild(EXPLOSION_X, EXPLOSION_Y, 0x0C));
            if (subtype == 0) {
                LbzFinalBoss1Instance owner = requireBoss();
                owner.spawnFreeChild(() -> new ExplosionSequencerChild(owner));
            }
            ObjectLifetimeOps.expireDynamic(this);
        }
    }

    /** Explosion sequencer (loc_72DEA): drives the launch milestones. */
    private static final class ExplosionSequencerChild extends LaunchForegroundChild {
        private int interval = 5;
        private int timer;
        private int count;
        private int milestoneWait = -1;

        private ExplosionSequencerChild(ObjectSpawn spawn) {
            super(spawn, "LBZFinalBoss1ExplosionSequencer");
        }

        private ExplosionSequencerChild(LbzFinalBoss1Instance boss) {
            super(boss, "LBZFinalBoss1ExplosionSequencer",
                    boss.cameraX() + 0xD0, boss.cameraY() - 0x20, 0);
            this.visible = false;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (milestoneWait >= 0) {
                if (milestoneWait-- <= 0) {
                    LbzFinalBoss1Instance owner = requireBoss();
                    owner.signalLaunchMilestoneA();
                    owner.spawnDeathEggMiniatures(this);
                    ObjectLifetimeOps.expireDynamic(this);
                }
                return;
            }
            if (timer-- > 0) {
                return;
            }
            count++;
            if (count == 8) {
                requireBoss().signalPadCollapseStart();
            }
            if (count >= 0x18) {
                // loc_72E22 falls through loc_72E2E on this dispatch.
                // Count $18 spawns no debris and consumes no random number.
                milestoneWait = 0x17E;
                return;
            }
            timer = interval++;
            spawnRandomExplosionDebris();
        }

        /** ROM loc_72E54: a Map_LBZDeathEggSmall debris sprite, not a boss explosion. */
        private void spawnRandomExplosionDebris() {
            LbzFinalBoss1Instance owner = requireBoss();
            owner.spawnFreeChild(() -> new DeathEggExplosionDebrisChild(owner));
        }
    }

    /** loc_72E54 debris: static spawn that falls with MoveChkDel gravity. */
    private static final class DeathEggExplosionDebrisChild extends LaunchForegroundChild {
        private boolean initialized;
        private boolean randomizeOnInit;

        private DeathEggExplosionDebrisChild(ObjectSpawn spawn) {
            super(spawn, "LBZFinalBoss1DeathEggExplosion");
        }

        private DeathEggExplosionDebrisChild(LbzFinalBoss1Instance boss) {
            this(boss, 0, 0, 7);
            randomizeOnInit = true;
        }

        private DeathEggExplosionDebrisChild(LbzFinalBoss1Instance boss, int x, int y, int frame) {
            super(boss, "LBZFinalBoss1DeathEggExplosion", x, y, 0);
            this.mappingFrame = frame;
            this.visible = false;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            // loc_72E54 returns after setup; MoveChkDel starts next dispatch.
            if (!initialized) {
                initialized = true;
                if (randomizeOnInit) {
                    // Random_Number belongs to this object's init, after allocation.
                    int random = familyServices().rng().nextRaw();
                    mappingFrame = new int[] {7, 8, 9, 0xA, 0xB, 7, 8, 9}[random & 7];
                    x = (nativeCameraX(familyServices()) + 0x20 + ((random >>> 16) & 0xFF)) & 0xFFFF;
                    y = (nativeCameraY(familyServices()) - 0x20) & 0xFFFF;
                }
                return;
            }
            visible = true;
            // MoveChkDel = MoveSprite (gravity $38) + delete out of range.
            moveSprite2();
            yVel += 0x38;
            if (!spriteCheckDeleteXYKeepsAlive()) {
                ObjectLifetimeOps.expireDynamic(this);
            }
        }
    }

    /** Death Egg miniature cluster (loc_72E9E). */
    private static final class DeathEggMiniatureChild extends LaunchForegroundChild {
        private static final int[][] OFFSETS = {
                {0, 0}, {-0x10, 0x28}, {-0x70, 0}, {-0x48, 0x28},
                {0x18, 0x10}, {-0x24, -8}, {-0x50, 0x1C}
        };
        /** byte_72EDA: (frame, extra render-flag bits). */
        private static final int[][] FRAME_FLAGS = {
                {0, 0}, {1, 0}, {1, 0}, {2, 0}, {2, 1}, {2, 2}, {2, 3}
        };
        private static final int[] Y_VELS = {0x40, 0x38, 0x3C, 0x40, 0x44, 0x48, 0x4C};
        @RewindTransient(reason = "Miniature role; carried by the captured spawn subtype.")
        private final int index;
        private boolean initialized;

        private DeathEggMiniatureChild(ObjectSpawn spawn) {
            super(spawn, "LBZFinalBoss1DeathEggMiniature");
            this.index = spawn.subtype();
        }

        private DeathEggMiniatureChild(LbzFinalBoss1Instance boss, int baseX, int baseY, int index) {
            super(boss, "LBZFinalBoss1DeathEggMiniature",
                    baseX + OFFSETS[index][0],
                    baseY + OFFSETS[index][1],
                    index);
            this.index = index;
            this.visible = false;
            this.mappingFrame = FRAME_FLAGS[index][0];
            this.hFlip = (FRAME_FLAGS[index][1] & 1) != 0;
            this.vFlip = (FRAME_FLAGS[index][1] & 2) != 0;
            this.yVel = Y_VELS[index];
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!initialized) {
                initialized = true;
                // loc_72E9E tails into PalLoad_Line1, without moving/drawing.
                requireBoss().loadEndingPalette();
                return;
            }
            visible = true;
            if (index == 0) {
                // ROM loc_72EF8: every $10 frames spawn a smoke cluster.
                if ((vIntRunCount & 0x0F) == 0) {
                    spawnSmoke();
                }
                // ROM loc_72F2C: milestone B once the cluster passes below
                // camera.y + $80.
                // After loc_72CDA deletes the boss the global bit still sets,
                // but nothing reads it before StartNewLevel; no boss receives it.
                if (unsignedCompare16(nativeCameraY(familyServices()) + 0x80, getY()) < 0) {
                    LbzFinalBoss1Instance owner = boss();
                    if (owner != null) {
                        owner.signalLaunchMilestoneB();
                    }
                }
            }
            moveSprite2();
        }

        private void spawnSmoke() {
            int random = familyServices().rng().nextRaw();
            int smokeDx = (random & 0x1F) - 0x10;
            int smokeDy = ((random >>> 16) & 0x1F) - 0x10;
            int smokeX = (getX() + smokeDx) & 0xFFFF;
            int smokeY = (getY() + smokeDy) & 0xFFFF;
            spawnCurrentChild(() -> new DeathEggSmokeChild(this, smokeX, smokeY));
        }

        private static int unsignedCompare16(int a, int b) {
            return Integer.compare(a & 0xFFFF, b & 0xFFFF);
        }
    }

    /** Smoke cluster (loc_72F4C): frame 3, rises, rotates flips, spawns one sub-puff. */
    private static final class DeathEggSmokeChild extends LaunchForegroundChild {
        private int life = 0x7F;
        private int rotateState;
        private boolean puffSpawned;

        private DeathEggSmokeChild(ObjectSpawn spawn) {
            super(spawn, "LBZFinalBoss1DeathEggSmoke");
        }

        private DeathEggSmokeChild(LaunchForegroundChild allocator, int x, int y) {
            super(allocator, "LBZFinalBoss1DeathEggSmoke", x, y, 0);
            this.mappingFrame = 3;
            this.yVel = -0x40;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!puffSpawned) {
                puffSpawned = true;
                int puffX = getX();
                int puffY = getY();
                spawnCurrentChild(() -> new DeathEggSmokePuffChild(this, puffX, puffY));
            }
            // ROM loc_72F7A: rotate the two low render-flag bits every 4 frames.
            if ((vIntRunCount & 3) == 0) {
                rotateState = (rotateState + 1) & 3;
                hFlip = (rotateState & 1) != 0;
                vFlip = (rotateState & 2) != 0;
            }
            moveSprite2();
            if (--life < 0) {
                ObjectLifetimeOps.expireDynamic(this);
            }
        }
    }

    /** Smoke sub-puff (loc_72FB2): frames 4,4,5,6 at delay 2, sinks at +$40. */
    private static final class DeathEggSmokePuffChild extends LaunchForegroundChild {
        private static final int[] ANIM_FRAMES = {4, 4, 5, 6};
        private int animIndex;
        private int animTimer;

        private DeathEggSmokePuffChild(ObjectSpawn spawn) {
            super(spawn, "LBZFinalBoss1DeathEggSmokePuff");
        }

        private DeathEggSmokePuffChild(LaunchForegroundChild allocator, int x, int y) {
            super(allocator, "LBZFinalBoss1DeathEggSmokePuff", x, y, 0);
            this.mappingFrame = ANIM_FRAMES[0];
            this.yVel = 0x40;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            moveSprite2();
            if (--animTimer < 0) {
                animTimer = 2;
                animIndex++;
                if (animIndex >= ANIM_FRAMES.length) {
                    ObjectLifetimeOps.expireDynamic(this);
                    return;
                }
                mappingFrame = ANIM_FRAMES[animIndex];
            }
        }
    }
    /** Instagib: the next native hit becomes the defeating one; phases and defeat stay native. */
    @Override public void collapseToFinalHit() { if (hp > 1) hp = 1; }
}
