package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.sonic3k.audio.S3kLevelMusicRestore;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;

import com.openggf.camera.Camera;
import com.openggf.game.PlayableEntity;
import com.openggf.game.palette.PaletteWriteSupport;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.objects.S3kBossExplosionChild;
import com.openggf.game.sonic3k.objects.S3kExplosionOffsets;
import com.openggf.game.sonic3k.resources.S3kKosModuleQueue;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.Level;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreateObjectLinks;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.boss.AbstractBossChild;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.game.mutators.LevelMutatorPolicyAccess.hardBosses;

/**
 * S3K S3KL object $CB - LBZ Act 2 spike-ball launcher boss.
 *
 * <p>ROM reference: {@code Obj_LBZEndBoss}, docs/skdisasm/sonic3k.asm
 * 153341-154205. This owns only the local object graph; registry/profile wiring
 * is intentionally left to the integration task.
 */
public final class LbzEndBossInstance extends AbstractBossInstance implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // The fixed frontal machine has no native horizontal direction; its subparts do not turn it.
        return ObjectVisualFacing.Basis.NON_DIRECTIONAL;
    }

    private static final int HIT_COUNT = 8;
    private static final int COLLISION_INIT = 0x18;
    private static final int COLLISION_RISEN = 0x0F;
    private static final int INVULNERABILITY_TIME = 0x20;
    private static final int ROUTINE_GATE = 0;
    private static final int ROUTINE_INTRO_WAIT = 4;
    private static final int ROUTINE_CAMERA_PAN = 6;
    private static final int ROUTINE_RISING = 8;
    private static final int ROUTINE_FIRE_WAIT = 0x0A;
    private static final int ROUTINE_WAIT_PLATFORM_GATE = 0x0C;
    private static final int ROUTINE_DEFEAT = 0x0E;
    private static final int STARTUP_PLC_ID = 0x77;
    private static final int TIMER_OFFSET = 0x2E;
    private static final int FLAGS_OFFSET = 0x38;
    private static final int FLAG_PLATFORM_BOB_GATE = 1 << 1;
    private static final int FLAG_TUBE_SEGMENTS_FREEZE = 1 << 2;
    private static final int FLAG_TOWER_SHORTEN = 1 << 3;
    private static final int FLAG_CHILD_CLEANUP = 1 << 4;
    private static final int FLAG_DEFEAT_DONE = 1 << 5;
    private static final int FLAG_RUNNER_FINISHED = 1 << 7;
    private static final int CAMERA_RANGE_MIN_Y = 0x0460;
    private static final int CAMERA_RANGE_MAX_Y = 0x06A0;
    private static final int CAMERA_RANGE_MIN_X = 0x3900;
    private static final int CAMERA_RANGE_MAX_X = 0x3B20;
    private static final int ARENA_Y = 0x05A0;
    private static final int ARENA_X = 0x3A20;
    private static final int PAN_TARGET_X = 0x39F0;
    private static final int POST_DEFEAT_CAMERA_MAX_X = 0x3AB8;
    private static final int DEFEAT_TIMER = 0x7F;
    // loc_7403A: moveq #100 -> HUD_AddToScore works in tens, so 1000 points.
    private static final int DEFEAT_SCORE = 1000;
    // sub_73FE2 writes Normal_palette_line_2+$16: palette line 1 (0-based), color 11.
    private static final int HIT_FLASH_PALETTE_LINE = 1;
    private static final int HIT_FLASH_COLOR_INDEX = 0x0B;
    private static final String PALETTE_OWNER = "s3k.lbz.endBoss";
    private static final int PALETTE_PRIORITY = 200;
    // byte_73F3A: raw ROM subtype written to each launched ball ($39 counter & 7).
    private static final int[] LAUNCH_SUBTYPE_TABLE = {0, 2, 1, 2, 0, 1, 2, 1};

    private final S3kSharedBossCameraGate cameraGate = new S3kSharedBossCameraGate();
    private boolean cameraGateStarted;
    private boolean cameraRangeLatched;
    private boolean introStarted;
    private boolean hitFlashActive;
    private boolean defeatStarted;
    /**
     * Consumes the dispatch that installed the defeat handler.
     *
     * <p>{@code Obj_LBZEndBoss} runs its routine arm and only then
     * {@code bsr.w sub_73FE2} (docs/skdisasm/sonic3k.asm:153419-153428), so the
     * {@code loc_73A52} pointer that {@code loc_7403A} writes into {@code (a0)}
     * along with {@code $2E = $7F} (:154123-154132) cannot be reached until the
     * following object pass. {@code TouchResponse} runs from the player's own
     * control routine (:21983, :26199, :30429) and therefore clears
     * {@code collision_property} before the boss's slot, exactly as the engine's
     * touch scan precedes this object's {@code update()} - so the install lands
     * mid-frame here too, and the installed handler must not run on the dispatch
     * that installed it. Without this the first {@code Obj_Wait} decrement lands
     * on the killing frame and the countdown ends it at $7E instead of $7F.
     */
    private boolean pendingDefeatDispatch;
    private int collisionFlags;
    private int collisionBackup;
    private int launchCount;
    private boolean hard;
    private boolean doubleLoadUsed;
    private int defeatTimer;
    private int requestedPlcId;
    private boolean lbzEndBossArtQueued;
    private boolean lbzEndBossPaletteLine1Requested;
    private boolean paletteRuntimeIntegrationPending;
    private boolean scrollLockActive;
    private int defeatStoredMaxX;
    private boolean localGradualMaxXExtenderActive;
    private int sharedExplosionEmissionCount;
    @RewindTransient(reason = "queue facade is rebound from the captured KosM ordinal")
    private S3kKosModuleQueue bossArtQueue;
    @RewindTransient(reason = "hardware handle is rebound from the captured KosM ordinal")
    private HardwareWorkHandle bossArtHandle;
    private long bossArtOrdinal;
    private boolean bossArtLoaded;
    // transient: these identity collections are structural rewind state, skipped from
    // capture and rebuilt by the child reconstruction path (see recreate* below), matching
    // the base childComponents list. Without transient they would classify UNSUPPORTED
    // (non-final identity collections) and knock the whole boss onto the generic scalar
    // fallback path. They stay non-final because initializeBossState (invoked from the base
    // constructor, before subclass field initializers) reassigns them.
    private transient List<AbstractBossChild> ownedChildren;
    private transient List<LbzEndBossPlatformChild> platformChildren;
    // The Java transient keyword (not merely the rewind-transient annotation) is required:
    // the compact default-object schema only honours the transient keyword / policy table
    // for object-ref fields, so an annotated-but-non-transient ref would still be captured
    // here and throw for a dangling target (the runner expires mid-intro). These links are
    // re-established by the recreate path.
    @RewindTransient(reason = "Structural child link; child graph is owned by the boss reconstruction path.")
    private transient LbzEndBossRunnerChild runnerChild;
    @RewindTransient(reason = "Structural child link; platform chain is rebuilt by the boss reconstruction path.")
    private transient LbzEndBossPlatformChild platformLeader;
    // Deterministic reconstruction order for the graph children whose constructor args
    // (chain subtype / sibling link, tube offsets) are structural and re-derived from the
    // spawn order rather than captured. Reset in initializeBossState before children recreate.
    private transient int platformRecreateIndex;
    private transient int tubeRecreateIndex;

    public LbzEndBossInstance(ObjectSpawn spawn) {
        super(spawn, "LBZEndBoss");
        // initializeBossState runs in super, before the gate exists.
        cameraGate.reset();
    }

    @Override
    public LbzEndBossInstance recreateForRewind(RewindRecreateContext ctx) {
        return ObjectConstructionContext.with(
                ctx.objectServices(), -1,
                () -> new LbzEndBossInstance(ctx.spawn()));
    }

    @Override
    protected void initializeBossState() {
        state.x = spawn.x();
        state.y = spawn.y();
        state.xFixed = state.x << 16;
        state.yFixed = state.y << 16;
        state.hitCount = HIT_COUNT;
        state.routine = ROUTINE_GATE;
        state.routineSecondary = 0;
        state.routineTertiary = 0;
        // ObjPosLoad only places the object; collision, children, PLC $77 and
        // Pal_LBZEndBoss belong to loc_73906 after Check_CameraInRange admits it.
        collisionFlags = 0;
        collisionBackup = 0;
        cameraGateStarted = false;
        cameraRangeLatched = false;
        introStarted = false;
        hitFlashActive = false;
        defeatStarted = false;
        pendingDefeatDispatch = false;
        launchCount = 0;
        defeatTimer = 0;
        requestedPlcId = -1;
        lbzEndBossArtQueued = false;
        lbzEndBossPaletteLine1Requested = false;
        paletteRuntimeIntegrationPending = false;
        scrollLockActive = false;
        defeatStoredMaxX = -1;
        localGradualMaxXExtenderActive = false;
        sharedExplosionEmissionCount = 0;
        bossArtQueue = null;
        bossArtHandle = null;
        bossArtOrdinal = -1;
        bossArtLoaded = false;
        ownedChildren = new ArrayList<>();
        platformChildren = new ArrayList<>();
        platformLeader = null;
        runnerChild = null;
        platformRecreateIndex = 0;
        tubeRecreateIndex = 0;
        if (isCameraInRange()) {
            queueBossArtDuringConstruction();
        }
    }

    @Override
    protected void recreateConstructionChildrenForRewind() {
        // loc_73906 creates ChildObjDat_7414C on the admitted dispatch. Offer the
        // cockpit/tower pair so an admitted capture adopts its exact identities;
        // a dormant capture has no such entries and drops both candidates.
        spawnInitialVisuals();
    }

    @Override
    protected void updateBossLogic(int vIntRunCount, PlayableEntity player) {
        // Obj_LBZEndBoss: Check_CameraInRange must admit loc_73906 before
        // Queue_Kos_Module may submit ArtKosM_LBZEndBoss. Once admitted, the
        // native object skips the camera check on all subsequent dispatches.
        // Construction may already own the submitted job before the first update
        // latches camera admission. Keep servicing that owner after camera exit.
        if (bossArtOrdinal >= 0 || cameraRangeLatched || isCameraInRange()) {
            serviceBossArtQueue();
        }
        // Check_CameraInRange (sonic3k.asm:180524-180554) runs once: a passing
        // check rewrites the object code pointer past the lea/jsr
        // (move.l (sp),(a0)). A failing check calls Delete_Sprite_If_Not_In_Range
        // (sonic3k.asm:37341-37356), whose only test is the coarse X window, then
        // addq.w #4,sp skips the routine, sub_73FE2 and Draw_And_Touch_Sprite.
        // The launcher therefore keeps its slot without touch, art or draw.
        if (!cameraRangeLatched) {
            if (!isCameraInRange()) {
                coarseXCullViewport(state.x);
                return;
            }
            cameraRangeLatched = true;
        }
        if (paletteRuntimeIntegrationPending) {
            requestStartupAssets();
        }
        updateHitFlash();
        if (defeatStarted) {
            if (pendingDefeatDispatch) {
                // loc_73A52 was installed after this frame's routine arm already ran.
                pendingDefeatDispatch = false;
                return;
            }
            updateDefeat();
            return;
        }
        switch (state.routine) {
            case ROUTINE_GATE -> updateCameraGate();
            case ROUTINE_INTRO_WAIT -> updateIntroWait();
            case ROUTINE_CAMERA_PAN -> updateCameraPan();
            case ROUTINE_RISING -> updateRising();
            case ROUTINE_FIRE_WAIT -> updateFireWait();
            case ROUTINE_WAIT_PLATFORM_GATE -> updateWaitPlatformGate();
            default -> {
            }
        }
    }

    @Override
    protected int getInitialHitCount() {
        return HIT_COUNT;
    }

    @Override
    protected void onHitTaken(int remainingHits) {
        // Hit handling is local to Obj_LBZEndBoss; TouchResponse clears the raw
        // collision byte, then sub_73FE2 restores the $25 backup after $20 frames.
    }

    @Override
    protected int getCollisionSizeIndex() {
        return COLLISION_INIT;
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
    protected int getBossHitSfxId() {
        return Sonic3kSfx.BOSS_HIT.id;
    }

    @Override
    protected int getBossExplosionSfxId() {
        return Sonic3kSfx.EXPLODE.id;
    }

    @Override
    public int getCollisionFlags() {
        return state.defeated ? 0 : collisionFlags;
    }

    @Override
    public int getCollisionProperty() {
        return state.hitCount;
    }

    @Override
    public void onPlayerAttack(PlayableEntity player, TouchResponseResult result) {
        if (state.defeated || collisionFlags == 0 || state.hitCount <= 0) {
            return;
        }
        state.hitCount--;
        // Touch_Enemy saves the live collision byte into $25 at the moment of the
        // hit, so a post-rise hit ($0F) restores $0F, not the ObjDat $18.
        collisionBackup = collisionFlags;
        collisionFlags = 0;
        if (state.hitCount == 0) {
            // Touch_Enemy sets status bit 7; sub_73FE2 takes the defeat branch
            // without starting a flash or playing the boss-hit sfx.
            startDefeat();
            return;
        }
        state.invulnerabilityTimer = INVULNERABILITY_TIME;
        state.invulnerable = true;
        hitFlashActive = true;
        playSfxIfReady(Sonic3kSfx.BOSS_HIT.id);
    }

    @Override
    public boolean isPersistent() {
        return defeatStarted || state.routine >= ROUTINE_INTRO_WAIT;
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.clamp(5); // ObjDat priority $280
    }

    @Override
    public boolean isHighPriority() {
        return defeatStarted;
    }

    @Override
    public int getOnScreenHalfWidth() {
        return 0x20;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return 0x10;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // Draw_And_Touch_Sprite is unreachable until Check_CameraInRange admits.
        if (isDestroyed() || !cameraRangeLatched) {
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.LBZ_END_BOSS);
        if (renderer != null && renderer.isReady()) {
            renderer.drawFrameIndex(0, state.x, state.y, false, false);
        }
    }

    public String getArtKeyForTests() {
        return Sonic3kObjectArtKeys.LBZ_END_BOSS;
    }

    public List<AbstractBossChild> getOwnedChildrenForTests() {
        return List.copyOf(ownedChildren);
    }

    public List<LbzEndBossPlatformChild> getPlatformChildrenForTests() {
        return List.copyOf(platformChildren);
    }

    public boolean hasRunnerForTests() {
        return runnerChild != null && !runnerChild.isDestroyed();
    }

    public boolean isFlagSetForTests(int bit) {
        return (flags() & (1 << bit)) != 0;
    }

    public boolean isHitFlashActiveForTests() {
        return hitFlashActive;
    }

    public boolean isDefeatActiveForTests() {
        return defeatStarted;
    }

    public boolean spawnsCapsuleForTests() {
        return false;
    }

    public int getRequestedPlcIdForTests() {
        return requestedPlcId;
    }

    public boolean isLbzEndBossArtQueuedForTests() {
        return lbzEndBossArtQueued;
    }

    public boolean isLbzEndBossPaletteLine1RequestedForTests() {
        return lbzEndBossPaletteLine1Requested;
    }

    public boolean isPaletteRuntimeIntegrationPendingForTests() {
        return paletteRuntimeIntegrationPending;
    }

    public boolean isScrollLockActiveForTests() {
        return scrollLockActive;
    }

    public int getDefeatStoredMaxXForTests() {
        return defeatStoredMaxX;
    }

    public boolean usesLocalGradualMaxXExtenderForTests() {
        return localGradualMaxXExtenderActive;
    }

    public int getSharedExplosionEmissionCountForTests() {
        return sharedExplosionEmissionCount;
    }

    private void requestStartupAssets() {
        requestedPlcId = STARTUP_PLC_ID;
        lbzEndBossArtQueued = true;
        lbzEndBossPaletteLine1Requested = true;
        var svc = tryServices();
        if (svc == null) {
            paletteRuntimeIntegrationPending = true;
            return;
        }
        Level level = svc.currentLevel();
        if (level == null) {
            paletteRuntimeIntegrationPending = true;
            return;
        }
        try {
            var rom = svc.rom();
            if (rom == null) {
                paletteRuntimeIntegrationPending = true;
                return;
            }
            byte[] line = rom.readBytes(Sonic3kConstants.PAL_LBZ_END_BOSS_ADDR, 32);
            S3kPaletteWriteSupport.applyLine(
                    svc.paletteOwnershipRegistryOrNull(),
                    level,
                    svc.graphicsManager(),
                    PALETTE_OWNER,
                    PALETTE_PRIORITY,
                    1,
                    line);
            paletteRuntimeIntegrationPending = false;
        } catch (IOException e) {
            paletteRuntimeIntegrationPending = true;
        }
    }

    /** ROM {@code Obj_LBZEndBoss} loads PLC $77 when the launcher object is created. */
    private void queueBossArtDuringConstruction() {
        // This override runs from the superclass constructor, before subclass
        // field initializers. Establish the absent-owner sentinel here so an
        // object-only construction cannot be mistaken for restored ordinal 0.
        bossArtOrdinal = -1;
        if (ObjectConstructionContext.isRewindActiveRestore()
                || ObjectConstructionContext.isProbeConstruction()) {
            return;
        }
        var services = tryServices();
        if (services == null) {
            return;
        }
        try {
            var rom = services.rom();
            if (rom == null) {
                return;
            }
            bossArtQueue = moduleQueueIfAvailable(services);
            if (bossArtQueue == null) {
                return;
            }
            bossArtHandle = bossArtQueue.queue(
                    rom,
                    Sonic3kConstants.ART_KOSM_LBZ_END_BOSS_ADDR,
                    Sonic3kConstants.ART_TILE_LBZ_END_BOSS);
            bossArtOrdinal = bossArtHandle.ordinal();
        } catch (IOException | RuntimeException failure) {
            throw new IllegalStateException(
                    "Unable to queue LBZ end-boss KosM art during construction", failure);
        }
    }

    private void serviceBossArtQueue() {
        if (bossArtLoaded) {
            return;
        }
        if (bossArtQueue == null && bossArtOrdinal >= 0) {
            bossArtQueue = S3kRuntimeArtCoordinator.from(services()).moduleQueue();
            bossArtHandle = services().hardwareTiming().pendingHandle(
                            HardwareWorkKind.KOS_MODULE_QUEUE, bossArtOrdinal)
                    .orElseThrow(() -> new IllegalStateException(
                            "restored LBZ end-boss owner cannot find KosM ordinal "
                                    + bossArtOrdinal));
        }
        if (bossArtHandle == null && bossArtQueue == null) {
            try {
                var rom = services().rom();
                if (rom == null) {
                    // Isolated object tests deliberately omit ROM and hardware services.
                    return;
                }
                bossArtQueue = moduleQueueIfAvailable(services());
                if (bossArtQueue == null) {
                    return;
                }
                bossArtHandle = bossArtQueue.queue(
                        rom,
                        Sonic3kConstants.ART_KOSM_LBZ_END_BOSS_ADDR,
                        Sonic3kConstants.ART_TILE_LBZ_END_BOSS);
                bossArtOrdinal = bossArtHandle.ordinal();
            } catch (IOException | RuntimeException failure) {
                throw new IllegalStateException(
                        "Unable to queue LBZ end-boss KosM art during update", failure);
            }
            return;
        }
        if (bossArtHandle != null && bossArtQueue == null) {
            throw new IllegalStateException(
                    "LBZ end-boss KosM owner has a live handle without its rebound queue");
        }
        if (bossArtHandle != null && bossArtQueue.isReady(bossArtHandle)) {
            bossArtQueue.claim(bossArtHandle);
            bossArtLoaded = true;
            bossArtQueue = null;
            bossArtHandle = null;
            bossArtOrdinal = -1;
        }
    }

    private static S3kKosModuleQueue moduleQueueIfAvailable(ObjectServices services) {
        try {
            return S3kRuntimeArtCoordinator.from(services).moduleQueue();
        } catch (IllegalStateException unavailable) {
            if ("runtime-art coordination is unavailable in these object services"
                    .equals(unavailable.getMessage())) {
                // Object-only fixtures intentionally use ObjectServices' explicit
                // no-runtime-art default. Any installed-but-invalid coordinator
                // still propagates and fails production closed.
                return null;
            }
            throw unavailable;
        }
    }

    private void spawnInitialVisuals() {
        recordChild(spawnChild(() -> new LbzEndBossCockpitChild(this)));
        recordChild(spawnChild(() -> new LbzEndBossTowerChild(this)));
    }

    private <T extends AbstractBossChild> T recordChild(T child) {
        ownedChildren.add(child);
        childComponents.add(child);
        return child;
    }

    // ---- Rewind graph-child reconstruction ------------------------------------------------
    // These mirror the ROM spawn sites but re-derive the structural (non-captured) constructor
    // arguments from reconstruction order, then re-register the child into the boss's owned/
    // platform lists exactly as the original spawn did. The ObjectManager restore loop calls
    // each child's recreateForRewind (below) once per captured child, in capture (= spawn)
    // order, after the boss itself has been reconstructed and initializeBossState reset the
    // ordering counters. Captured per-child scalar state (position, velocity, phase, angle,
    // ...) is applied afterwards in restore phase 2, so a placeholder-derived initial state is
    // immediately overwritten.

    LbzEndBossPlatformChild recreatePlatformChild() {
        // startIntro spawns the chain leader (subtype 0) then followers 2/4/6, each linked to
        // the previously spawned platform; reconstruction reproduces that order. The sibling
        // link is the last platform already rebuilt into platformChildren (null for the leader).
        int subtype = platformRecreateIndex * 2;
        LbzEndBossPlatformChild chainParent =
                platformChildren.isEmpty() ? null : platformChildren.get(platformChildren.size() - 1);
        LbzEndBossPlatformChild platform = new LbzEndBossPlatformChild(this, subtype, chainParent);
        platformRecreateIndex++;
        recordChild(platform);
        platformChildren.add(platform);
        if (subtype == 0) {
            platformLeader = platform;
        }
        return platform;
    }

    LbzEndBossRunnerChild recreateRunnerChild() {
        LbzEndBossRunnerChild runner = recordChild(new LbzEndBossRunnerChild(this));
        runnerChild = runner;
        return runner;
    }

    LbzEndBossTubeSegmentChild recreateTubeSegmentChild() {
        int index = Math.min(tubeRecreateIndex, TUBE_SEGMENT_SPAWN_DATA.length - 1);
        int[] data = TUBE_SEGMENT_SPAWN_DATA[index];
        tubeRecreateIndex++;
        return recordChild(new LbzEndBossTubeSegmentChild(this, data[0], data[1], data[2]));
    }

    LbzEndBossSpikeBallChild recreateSpikeBallChild() {
        // romSubtype only feeds the constructor's initial spawn position/velocity, which are
        // captured scalars restored in phase 2; it is never read afterwards, so a placeholder
        // yields an identical live projectile.
        return recordChild(new LbzEndBossSpikeBallChild(this, 0));
    }

    // Defeat-phase ephemerals. All of their live state (motion, cosmetics, timers) is captured
    // and restored in phase 2, so they are rebuilt with placeholder constructor args and just
    // re-registered here. The parent-following controller stores only its delay.

    LbzEndBossDebrisChild recreateDebrisChild() {
        return recordChild(new LbzEndBossDebrisChild(this));
    }

    LbzEndBossSmokePuffChild recreateSmokePuffChild() {
        return recordChild(new LbzEndBossSmokePuffChild(this, 0, 0, 0));
    }

    LbzEndBossGradualMaxXExtenderChild recreateGradualMaxXExtenderChild() {
        return recordChild(new LbzEndBossGradualMaxXExtenderChild(this));
    }

    private static final int[][] TUBE_SEGMENT_SPAWN_DATA = {
            {-0x18, 0x38, 0}, {0x18, 0x38, 2}, {0, 0x38, 4}
    };

    private static LbzEndBossInstance nearestBossForRewind(RewindRecreateContext ctx) {
        return RewindRecreateObjectLinks.nearestLiveObject(ctx, LbzEndBossInstance.class);
    }

    private boolean isCameraInRange() {
        var svc = tryServices();
        Camera camera = svc != null ? svc.camera() : null;
        if (camera == null) {
            return true;
        }
        int cameraX = NativeViewportFraming.nativeX(camera) & 0xFFFF;
        int cameraY = camera.getY() & 0xFFFF;
        return cameraY >= CAMERA_RANGE_MIN_Y && cameraY <= CAMERA_RANGE_MAX_Y
                && cameraX >= CAMERA_RANGE_MIN_X && cameraX <= CAMERA_RANGE_MAX_X;
    }

    private void updateCameraGate() {
        var svc = tryServices();
        Camera camera = svc != null ? svc.camera() : null;
        if (!cameraGateStarted) {
            cameraGateStarted = true;
            // loc_73906: SetUp_ObjAttributes installs ObjDat_LBZEndBoss's $18.
            collisionFlags = COLLISION_INIT;
            collisionBackup = COLLISION_INIT;
            if (svc != null) {
                hard = hardBosses(svc);
                if (hard) state.hitCount = 10;
                // sub_85D6A: Boss_flag is set immediately in routine 0, before the
                // 120-frame music fade completes.
                svc.fadeOutMusic();
                if (svc.gameState() != null) {
                    svc.gameState().setCurrentBossId(0xCB);
                }
            }
            cameraGate.beginArena(camera,
                    new S3kSharedBossCameraGate.LockBounds(ARENA_Y, ARENA_Y, ARENA_X, ARENA_X),
                    120);
            // CreateChild1_Normal(ChildObjDat_7414C), Load_PLC $77 and
            // PalLoad_Line1(Pal_LBZEndBoss) follow sub_85D6A. Queue_Kos_Module
            // was submitted by the admitted dispatch's art service above.
            spawnInitialVisuals();
            requestStartupAssets();
            // loc_73906 (sonic3k.asm:153440-153456) initializes the gate.
            // The next dispatch reaches loc_7395A (sonic3k.asm:153459-153460)
            // and performs its first boundary writes and music countdown.
            return;
        }
        boolean complete = cameraGate.updateArena(camera, () -> {
            var services = tryServices();
            if (services != null) {
                S3kLevelMusicRestore.playCurrent(services, Sonic3kMusic.BOSS.id);
            }
        });
        if (complete) {
            startIntro();
        }
    }

    private void startIntro() {
        if (introStarted) {
            return;
        }
        introStarted = true;
        state.routine = ROUTINE_INTRO_WAIT;
        // ChildObjDat_7418A via CreateChild4_LinkListRepeated: subtypes 0,2,4,6,
        // parent3 chained boss -> leader -> follower -> follower.
        LbzEndBossPlatformChild chainParent = null;
        for (int subtype = 0; subtype <= 6; subtype += 2) {
            int childSubtype = subtype;
            LbzEndBossPlatformChild previous = chainParent;
            LbzEndBossPlatformChild platform = recordChild(spawnChild(
                    () -> new LbzEndBossPlatformChild(this, childSubtype, previous)));
            platformChildren.add(platform);
            if (subtype == 0) {
                platformLeader = platform;
            }
            chainParent = platform;
        }
        runnerChild = recordChild(spawnChild(() -> new LbzEndBossRunnerChild(this)));
    }

    private void updateIntroWait() {
        if ((flags() & FLAG_RUNNER_FINISHED) == 0) {
            return;
        }
        // loc_73984 / loc_7399E (sonic3k.asm:153477-153501) install the
        // new walls first, then move the frozen camera two pixels per call.
        state.routine = ROUTINE_CAMERA_PAN;
        setScrollLock(true);
        Camera camera = cameraOrNull();
        if (camera != null) {
            camera.setMinX((short) PAN_TARGET_X);
            camera.setMaxX((short) PAN_TARGET_X);
            NativeViewportFraming.frameArena(camera);
        }
    }

    private void updateCameraPan() {
        Camera camera = cameraOrNull();
        if (camera != null) {
            int x = NativeViewportFraming.nativeX(camera) & 0xFFFF;
            if (x > PAN_TARGET_X) {
                int nextX = x - 2;
                NativeViewportFraming.panArena(camera, Math.max(PAN_TARGET_X, nextX));
                if (nextX > PAN_TARGET_X) {
                    return;
                }
            }
        }
        startRising();
    }

    private void startRising() {
        state.routine = ROUTINE_RISING;
        setScrollLock(false);
        clearFlag(FLAG_TUBE_SEGMENTS_FREEZE);
        state.yVel = -0x40;
        setCustomFlag(TIMER_OFFSET, 0xDF);
        playSfxIfReady(Sonic3kSfx.RISING.id);
        recordChild(spawnChild(() -> new LbzEndBossTubeSegmentChild(this, -0x18, 0x38, 0)));
        recordChild(spawnChild(() -> new LbzEndBossTubeSegmentChild(this, 0x18, 0x38, 2)));
        recordChild(spawnChild(() -> new LbzEndBossTubeSegmentChild(this, 0, 0x38, 4)));
    }

    private void updateRising() {
        state.applyVelocity();
        int timer = getCustomFlag(TIMER_OFFSET) - 1;
        setCustomFlag(TIMER_OFFSET, timer);
        if (timer >= 0) {
            return;
        }
        setFlag(FLAG_TUBE_SEGMENTS_FREEZE);
        collisionFlags = COLLISION_RISEN;
        setFlag(FLAG_TOWER_SHORTEN);
        enterFireWait();
    }

    private void enterFireWait() {
        state.routine = ROUTINE_FIRE_WAIT;
        state.routineSecondary = 0;
        // Start the next load sooner, keeping the full platform swing.
        setCustomFlag(TIMER_OFFSET, hard ? 1 : 7);
    }

    private void updateFireWait() {
        int timer = getCustomFlag(TIMER_OFFSET) - 1;
        setCustomFlag(TIMER_OFFSET, timer);
        if (state.routineSecondary == 0) {
            if (timer >= 0) {
                return;
            }
            setFlag(FLAG_PLATFORM_BOB_GATE);
            state.routineSecondary = 1;
            setCustomFlag(TIMER_OFFSET, 0x3F);
            return;
        }
        if (state.routineSecondary == 2 && timer == 15) playSfxIfReady(Sonic3kSfx.RISING.id);
        if (timer >= 0) {
            return;
        }
        if (hard && state.hitCount == 1 && !doubleLoadUsed) {
            // Two audible strokes of the tubes, one real shot. The
            // platform remains extended while the loader cycles.
            doubleLoadUsed = true;
            state.routineSecondary = 2;
            setCustomFlag(TIMER_OFFSET, 31);
            playSfxIfReady(Sonic3kSfx.RISING.id);
            return;
        }
        launchSpikeBall();
        state.routine = ROUTINE_WAIT_PLATFORM_GATE;
    }

    private void updateWaitPlatformGate() {
        if ((flags() & FLAG_PLATFORM_BOB_GATE) != 0) {
            return;
        }
        enterFireWait();
    }

    private void launchSpikeBall() {
        playSfxIfReady(Sonic3kSfx.TUBE_LAUNCHER.id);
        int romSubtype = LAUNCH_SUBTYPE_TABLE[launchCount++ & 7];
        recordChild(spawnChild(() -> new LbzEndBossSpikeBallChild(this, romSubtype)));
    }

    private void updateHitFlash() {
        if (!hitFlashActive) {
            return;
        }
        state.invulnerable = true;
        applyHitFlashPalette((state.invulnerabilityTimer & 1) == 0 ? 0x0EEE : 0x0222);
        state.invulnerabilityTimer--;
        if (state.invulnerabilityTimer > 0) {
            return;
        }
        applyHitFlashPalette(0x0222);
        hitFlashActive = false;
        state.invulnerable = false;
        if (!defeatStarted) {
            collisionFlags = collisionBackup;
        }
    }

    private void applyHitFlashPalette(int segaWord) {
        var svc = tryServices();
        if (svc == null) {
            return;
        }
        PaletteWriteSupport.applyColor(
                svc.paletteOwnershipRegistryOrNull(),
                svc.currentLevel(),
                svc.graphicsManager(),
                PALETTE_OWNER,
                200,
                HIT_FLASH_PALETTE_LINE,
                HIT_FLASH_COLOR_INDEX,
                segaWord);
    }

    private void startDefeat() {
        defeatStarted = true;
        pendingDefeatDispatch = true;
        state.defeated = true;
        state.routine = ROUTINE_DEFEAT;
        collisionFlags = 0;
        hitFlashActive = false;
        state.invulnerable = false;
        setFlag(FLAG_CHILD_CLEANUP);
        defeatTimer = DEFEAT_TIMER;
        state.yVel = -0x200;
        state.xVel = 0;
        state.xFixed = state.x << 16;
        state.yFixed = state.y << 16;
        var svc = tryServices();
        if (svc != null) {
            if (svc.levelGamestate() != null) {
                svc.levelGamestate().pauseTimer();
            }
            if (svc.gameState() != null) {
                // loc_7403A (sonic3k.asm:154122-154126) stops the timer before the ship ride.
                svc.gameState().setBossDefeatConfirmedThisStep(true);
                svc.gameState().setHostedBossArena(false);
                svc.gameState().addScore(DEFEAT_SCORE);
            }
            defeatStoredMaxX = POST_DEFEAT_CAMERA_MAX_X;
            // loc_7403A: Camera_stored_max_X_pos=$3AB8 + Child6_IncLevX child.
            recordChild(spawnChild(() -> new LbzEndBossGradualMaxXExtenderChild(this)));
            recordChild(spawnChild(() -> new LbzEndBossExplosionControllerChild(this)));
        }
    }

    private void updateDefeat() {
        // loc_73A52: gravity is added before MoveSprite2.
        state.yVel += 0x20;
        state.applyVelocity();
        if (--defeatTimer >= 0) {
            return;
        }
        // loc_73A6A
        setFlag(FLAG_DEFEAT_DONE);
        var svc = tryServices();
        if (svc != null) {
            if (svc.gameState() != null) {
                svc.gameState().setCurrentBossId(0);
            }
            svc.playMusic(S3kLevelMusicRestore.resolve(svc, Sonic3kMusic.LBZ2.id));
        }
        ObjectLifetimeOps.deleteNoRespawn(this);
    }

    private void noteSharedExplosionEmission() {
        sharedExplosionEmissionCount++;
    }

    private void setScrollLock(boolean active) {
        scrollLockActive = active;
        Camera camera = cameraOrNull();
        if (camera != null) {
            camera.setFrozen(active);
        }
    }

    private Camera cameraOrNull() {
        var svc = tryServices();
        return svc != null ? svc.camera() : null;
    }

    private void playSfxIfReady(int sfxId) {
        var svc = tryServices();
        if (svc != null) {
            svc.playSfx(sfxId);
        }
    }

    private int flags() {
        return getCustomFlag(FLAGS_OFFSET);
    }

    private void setFlag(int flag) {
        setCustomFlag(FLAGS_OFFSET, flags() | flag);
    }

    private void clearFlag(int flag) {
        setCustomFlag(FLAGS_OFFSET, flags() & ~flag);
    }

    private boolean flagSet(int flag) {
        return (flags() & flag) != 0;
    }

    private interface LbzEndBossGraphChild extends RewindRecreatable {
        @Override
        default AbstractBossChild recreateForRewind(RewindRecreateContext ctx) {
            return null;
        }
    }

    /** Robotnik in the launcher cockpit: loc_73E0E, ObjDat3_74104. */
    public static final class LbzEndBossCockpitChild extends AbstractBossChild implements LbzEndBossGraphChild {
        private int frame;
        private int animTimer;
        private int animIndex;
        private boolean animStarted;

        private LbzEndBossCockpitChild(LbzEndBossInstance parent) {
            super(parent, "LBZEndBossCockpit", 6, 0xCB);
            frame = 4;
            animTimer = 0;
            animIndex = 0;
            animStarted = false;
            syncPositionWithParent();
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!shouldUpdate(vIntRunCount)) {
                return;
            }
            LbzEndBossInstance boss = boss();
            syncPositionWithParent();
            currentY -= 8;
            if (!animStarted) {
                // loc_73E3A: routine 2 waits for $38 bit 7, then sets frame 0.
                if (boss.flagSet(FLAG_RUNNER_FINISHED)) {
                    animStarted = true;
                    frame = 0;
                    animIndex = 0;
                    animTimer = 0;
                }
            } else if (boss.defeatStarted) {
                // loc_73E80: beat-up Robotnik rides the falling launcher until the
                // boss object itself deletes ($38 bit 5 / parent destruction).
                frame = 3;
            } else if (boss.hitFlashActive) {
                frame = 2;
            } else if (--animTimer < 0) {
                // byte_741F0: frames 0/1 with delay 7.
                animTimer = 7;
                animIndex ^= 1;
                frame = animIndex;
            }
            updateDynamicSpawn();
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
            if (renderer != null && renderer.isReady()) {
                renderer.drawFrameIndex(frame, currentX, currentY, false, false);
            }
        }

        private LbzEndBossInstance boss() {
            return (LbzEndBossInstance) parent;
        }

        @Override
        protected void onDroppedAsUnmatchedRewindReconstructionChild() {
            super.onDroppedAsUnmatchedRewindReconstructionChild();
            boss().ownedChildren.remove(this);
        }
    }

    /**
     * Launcher tower solid: loc_73EA2/loc_73EB4. The ROM positions it once at
     * creation (boss spawn + (-$18,-$70)) and never refreshes it from the parent,
     * so it does NOT ride the boss upward during the rise.
     */
    public static final class LbzEndBossTowerChild extends AbstractBossChild
            implements SolidObjectProvider, LbzEndBossGraphChild {
        private static final SolidObjectParams FULL_PARAMS = new SolidObjectParams(0x13, 0x80, 0x120);
        private static final SolidObjectParams SHORT_PARAMS = new SolidObjectParams(0x13, 0x14, 0);
        @RewindTransient(reason = "Constructor-derived from parent position at child creation.")
        private final int baseX;
        @RewindTransient(reason = "Constructor-derived from parent position at child creation.")
        private final int baseY;
        private boolean shortened;

        private LbzEndBossTowerChild(LbzEndBossInstance parent) {
            super(parent, "LBZEndBossTower", 0, 0xCB);
            baseX = parent.getX() - 0x18;
            baseY = parent.getY() - 0x70;
            currentX = baseX;
            currentY = baseY;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!shouldUpdate(vIntRunCount)) {
                return;
            }
            LbzEndBossInstance boss = boss();
            if (boss.flagSet(FLAG_CHILD_CLEANUP)) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            if (!shortened && boss.flagSet(FLAG_TOWER_SHORTEN)) {
                // loc_73EE2: one-time y += $60 with shortened solid box.
                shortened = true;
                currentY = baseY + 0x60;
            }
            updateDynamicSpawn();
        }

        @Override
        public SolidObjectParams getSolidParams() {
            return shortened ? SHORT_PARAMS : FULL_PARAMS;
        }

        @Override
        public int getOnScreenHalfWidth() {
            return 8;
        }

        @Override
        public int getOnScreenHalfHeight() {
            return 0x80;
        }

        @Override
        public boolean zeroXSpeedStopsOnLeftSideContact() {
            // loc_1E042 treats x_vel=0 as entering from the player's left:
            // only a negative velocity skips loc_1E056's speed reset.
            return true;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.LBZ_END_BOSS);
            if (renderer != null && renderer.isReady()) {
                renderer.drawFrameIndex(0x0C, currentX, currentY, false, false);
            }
        }

        private LbzEndBossInstance boss() {
            return (LbzEndBossInstance) parent;
        }

        @Override
        protected void onDroppedAsUnmatchedRewindReconstructionChild() {
            super.onDroppedAsUnmatchedRewindReconstructionChild();
            boss().ownedChildren.remove(this);
        }
    }

    /** Tube segments: loc_73C0A, refreshed from the parent every frame. */
    private static final class LbzEndBossTubeSegmentChild extends AbstractBossChild implements LbzEndBossGraphChild {
        @RewindTransient(reason = "Constructor-derived tube offset; parent reconstruction recreates this child.")
        private final int dx;
        @RewindTransient(reason = "Constructor-derived tube offset; parent reconstruction recreates this child.")
        private final int dy;
        @RewindTransient(reason = "Constructor-derived tube subtype; parent reconstruction recreates this child.")
        private final int subtype;
        private int riseCounter;
        private boolean debrisSpawned;

        private LbzEndBossTubeSegmentChild(LbzEndBossInstance parent, int dx, int dy, int subtype) {
            super(parent, "LBZEndBossTubeSegment", 5, 0xCB);
            this.dx = dx;
            this.dy = dy;
            this.subtype = subtype;
            syncPositionWithParent();
        }

        @Override
        public AbstractBossChild recreateForRewind(RewindRecreateContext ctx) {
            LbzEndBossInstance boss = nearestBossForRewind(ctx);
            return boss == null ? null : boss.recreateTubeSegmentChild();
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!shouldUpdate(vIntRunCount)) {
                return;
            }
            LbzEndBossInstance boss = boss();
            if (boss.defeatStarted) {
                spawnDebrisOnce();
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            syncPositionWithParent();
            currentX += dx;
            currentY += dy;
            if (!boss.flagSet(FLAG_TUBE_SEGMENTS_FREEZE)) {
                currentY -= (riseCounter++ & 3);
            } else if (boss.state.routine == ROUTINE_FIRE_WAIT && boss.state.routineSecondary == 2) {
                int stroke = boss.getCustomFlag(TIMER_OFFSET) & 15;
                currentY -= Math.min(stroke, 16 - stroke);
            }
            updateDynamicSpawn();
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.LBZ_END_BOSS);
            if (renderer != null && renderer.isReady()) {
                renderer.drawFrameIndex(2 + subtype / 2, currentX, currentY, false, false);
            }
        }

        private void spawnDebrisOnce() {
            if (debrisSpawned) {
                return;
            }
            debrisSpawned = true;
            LbzEndBossInstance boss = boss();
            // ChildObjDat_74176 + word_73CAA: the trio gets debris subtypes 0,2,4
            // which index x velocities -$100/$200/-$200 individually.
            int[] xVel = {-0x100, 0x200, -0x200};
            int[] yOffsets = {-0x18, -8, 8};
            for (int i = 0; i < 3; i++) {
                int yOff = yOffsets[i];
                int vel = xVel[i];
                boss.recordChild(boss.spawnChild(() -> new LbzEndBossDebrisChild(
                        boss, currentX, currentY + yOff, vel, -0x200, 0x0D, false, false, true)));
            }
        }

        private LbzEndBossInstance boss() {
            return (LbzEndBossInstance) parent;
        }
    }

    /**
     * Bobbing platform chain: loc_73CB0/loc_73D56 (ChildObjDat_7418A,
     * CreateChild4_LinkListRepeated). The leader (subtype 0) is static at
     * boss + (-$14,+$40) and only drives the phase byte; followers position
     * themselves at chainParent + (sin,cos)($3C)>>4 via MoveSprite_CircularSimple.
     */
    public static final class LbzEndBossPlatformChild extends AbstractBossChild
            implements SolidObjectProvider, LbzEndBossGraphChild {
        private static final SolidObjectParams SOLID_PARAMS = new SolidObjectParams(0x12, 7, 7);
        private static final int MODE_WAIT = 0;
        private static final int MODE_SWING_OUT = 1;
        private static final int MODE_HOLD = 2;
        private static final int MODE_SWING_BACK = 3;
        @RewindTransient(reason = "Constructor-derived chain subtype; parent reconstruction recreates the chain.")
        private final int subtype;
        @RewindTransient(reason = "Structural sibling link; platform chain is rebuilt in order by the parent.")
        private final LbzEndBossPlatformChild chainParent;
        private int angle;
        private int mode;
        private int holdTimer;
        private int xFixed;
        private int yFixed;
        private int solidCarryOriginX;
        private boolean hasRunBobGate;
        private boolean converted;

        private LbzEndBossPlatformChild(LbzEndBossInstance parent, int subtype,
                LbzEndBossPlatformChild chainParent) {
            super(parent, "LBZEndBossPlatform", 5, 0xCB);
            this.subtype = subtype;
            this.chainParent = chainParent;
            angle = 0;
            mode = MODE_WAIT;
            // loc_73CD8: position set once at init from the (pre-rise) boss position.
            currentX = parent.getX() - 0x14;
            currentY = parent.getY() + 0x40;
            solidCarryOriginX = currentX;
            xFixed = currentX << 16;
            yFixed = currentY << 16;
        }

        // Probe constructor for the rewind recreate path (the real chain args are re-derived
        // by the parent in recreatePlatformChild); never added to the manager.
        private LbzEndBossPlatformChild(LbzEndBossInstance parent) {
            this(parent, 0, null);
        }

        @Override
        public AbstractBossChild recreateForRewind(RewindRecreateContext ctx) {
            LbzEndBossInstance boss = nearestBossForRewind(ctx);
            return boss == null ? null : boss.recreatePlatformChild();
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (converted) {
                return;
            }
            LbzEndBossInstance boss = boss();
            if (shouldUpdate(vIntRunCount)) {
                solidCarryOriginX = currentX;
                if (subtype == 0) {
                    updateLeaderPhase(boss);
                } else {
                    // loc_73D62: copy $3C from the chain parent, then circular offset.
                    angle = chainParent.angle;
                    xFixed = chainParent.xFixed + (TrigLookupTable.sinHex(angle) << 12);
                    yFixed = chainParent.yFixed + (TrigLookupTable.cosHex(angle) << 12);
                    currentX = xFixed >> 16;
                    currentY = yFixed >> 16;
                }
                updateDynamicSpawn();
            }
            // The boss advances the chain's motion before the child dispatches.
            // loc_74098 (sonic3k.asm:154146-154164) runs after the child's
            // final sub_73FCE solid call, in the child's own slot.
            if (boss.defeatStarted) {
                ObjectServices ownerServices = boss.services();
                ObjectManager manager = ownerServices.objectManager();
                if (manager == null || ownerServices.solidExecution().object() == this) {
                    becomeDebris(ownerServices, manager);
                }
            }
        }

        @Override
        public SolidExecutionMode solidExecutionMode() {
            return boss().defeatStarted ? SolidExecutionMode.MANUAL_CHECKPOINT
                    : SolidExecutionMode.AUTO_AFTER_UPDATE;
        }

        @Override
        public boolean isTopSolidOnly() {
            return true;
        }

        @Override
        public int tailCallD4(int routineEntryX) {
            // sub_73FCE (sonic3k.asm:154075-154083) saves X before the platform moves.
            // The parent has already moved this child by the time its solid slot runs.
            return solidCarryOriginX;
        }

        @Override
        public SolidObjectParams getSolidParams() {
            return SOLID_PARAMS;
        }

        @Override
        public int getBalanceWidthPixels() {
            // ObjDat3_74140 stores width_pixels=8 even though SolidObjectTop
            // receives d1=$12 for the platform's collision span.
            return 8;
        }

        @Override
        public boolean rejectsZeroDistanceTopSolidLanding() {
            // sub_73FCE calls SolidObjectTop with d3=7. At loc_1E45A the
            // exact-zero surface distance is outside the accepted -$10..-$1
            // window, preventing a later overlapping chain slot from stealing
            // a ride established by the preceding slot.
            return true;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.LBZ_END_BOSS);
            if (renderer != null && renderer.isReady()) {
                // ObjDat3_74140 (sonic3k.asm:154206-154210). Once detached, loc_740AA
                // switches the same frame to the debris palette (sheet default 1).
                renderer.drawFrameIndex(0x0E, currentX, currentY, false, false, 2);
            }
        }

        public boolean hasRunBobGateForTests() {
            return hasRunBobGate;
        }

        public int getAngleForTests() {
            return angle & 0xFF;
        }

        private void updateLeaderPhase(LbzEndBossInstance boss) {
            switch (mode) {
                case MODE_WAIT -> {
                    if (boss.flagSet(FLAG_PLATFORM_BOB_GATE)) {
                        mode = MODE_SWING_OUT;
                        hasRunBobGate = true;
                    }
                }
                case MODE_SWING_OUT -> {
                    // loc_73D0E: subq.b then unsigned compare against $C0.
                    angle = (angle - 1) & 0xFF;
                    if (angle <= 0xC0) {
                        mode = MODE_HOLD;
                        holdTimer = 0x80;
                    }
                }
                case MODE_HOLD -> {
                    if (boss.state.routine == ROUTINE_FIRE_WAIT && boss.state.routineSecondary == 2) return;
                    if (--holdTimer < 0) {
                        mode = MODE_SWING_BACK;
                    }
                }
                case MODE_SWING_BACK -> {
                    angle = (angle + 1) & 0xFF;
                    if (angle == 0) {
                        mode = MODE_WAIT;
                        boss.clearFlag(FLAG_PLATFORM_BOB_GATE);
                    }
                }
                default -> {
                }
            }
        }

        private void becomeDebris(ObjectServices ownerServices, ObjectManager manager) {
            if (manager != null) {
                var contacts = checkpointAll(solidCarryOriginX);
                // Displace_PlayerOffObject (sonic3k.asm:180142-180159)
                // consumes the standing bits after the final carry.
                for (PlayableEntity rider : contacts.perPlayer().keySet()) {
                    if (manager.hasObjectStandingBit(rider, this)) {
                        manager.releaseRidingObject(rider, this);
                        rider.setOnObject(false);
                        rider.setAir(true);
                    }
                }
            }
            if (ownerServices.playerQuery().nativeP2OrNull() instanceof AbstractPlayableSprite tails) {
                tails.setRollingJump(false);
            }
            converted = true;
            LbzEndBossInstance boss = boss();
            // loc_740AA / word_740E4 (sonic3k.asm:154153-154167) replace the
            // routine in the same SST. MoveChkDel moves it on its next pass.
            int[] xVel = {0x300, 0x200, -0x200, -0x300};
            LbzEndBossDebrisChild debris = ObjectConstructionContext.construct(ownerServices,
                    () -> new LbzEndBossDebrisChild(
                            boss, currentX, currentY, xVel[subtype / 2], -0x200, 0x0E, false, false, false));
            debris.xFixed = xFixed;
            debris.yFixed = yFixed;
            boss.recordChild(debris);
            if (manager != null) {
                int slot = ObjectLifetimeOps.detachSlotForTransfer(this);
                ObjectLifetimeOps.addReplacementAtTransferredSlot(manager, debris, slot);
            }
            ObjectLifetimeOps.expireDynamic(this);
        }

        private LbzEndBossInstance boss() {
            return (LbzEndBossInstance) parent;
        }
    }

    /** Robotnik dash cameo: loc_73D74, ObjDat3_740F8. */
    private static final class LbzEndBossRunnerChild extends AbstractBossChild implements LbzEndBossGraphChild {
        private static final int[] RUN_SCRIPT = {0, 1, 2, 1};
        private int phase;
        private int timer;
        private int xVel;
        private int yVel;
        private int xFixed;
        private int yFixed;
        private int animIndex;
        private int animTimer;
        private int frame;
        private int initialDispatchesRemaining;

        private LbzEndBossRunnerChild(LbzEndBossInstance parent) {
            super(parent, "LBZEndBossRunner", 5, 0xCB);
            phase = 0;
            timer = 0x1F;
            xVel = -0x180;
            yVel = 0;
            animIndex = 0;
            animTimer = 0;
            frame = 0;
            initialDispatchesRemaining = 1;
            syncPositionWithParent();
            currentX += 0x70;
            currentY -= 0x18;
            xFixed = currentX << 16;
            yFixed = currentY << 16;
        }

        @Override
        public AbstractBossChild recreateForRewind(RewindRecreateContext ctx) {
            LbzEndBossInstance boss = nearestBossForRewind(ctx);
            return boss == null ? null : boss.recreateRunnerChild();
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!beginUpdate(vIntRunCount)) {
                return;
            }
            // CreateChild1_Normal (sonic3k.asm:177015-177032) allocates after
            // the parent, so sub_1AAFC (sonic3k.asm:36024-36032) reaches the child
            // in this sweep. loc_73D8E sets up the runner on that dispatch.
            // loc_73DB6 moves it on the next pass (sonic3k.asm:153864-153877).
            if (initialDispatchesRemaining > 0) {
                initialDispatchesRemaining--;
                updateDynamicSpawn();
                return;
            }
            if (phase == 0) {
                // loc_73DB6: MoveSprite2 + Animate_Raw + Obj_Wait($1F).
                move();
                updateRunAnimation();
                if (--timer < 0) {
                    // loc_73DC8: x_vel is NOT cleared - Robotnik jumps up-left.
                    phase = 1;
                    timer = 0x29;
                    yVel = -0x200;
                    frame = 3;
                }
            } else {
                // loc_73DEA: MoveSprite_LightGravity moves with the old velocity,
                // then adds $20 gravity.
                move();
                yVel += 0x20;
                if (--timer < 0) {
                    boss().setFlag(FLAG_RUNNER_FINISHED);
                    ObjectLifetimeOps.expireDynamic(this);
                }
            }
            updateDynamicSpawn();
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.FBZ_ROBOTNIK_RUN);
            if (renderer != null && renderer.isReady()) {
                renderer.drawFrameIndex(frame, currentX, currentY, false, false);
            }
        }

        private void move() {
            xFixed += xVel << 8;
            yFixed += yVel << 8;
            currentX = xFixed >> 16;
            currentY = yFixed >> 16;
        }

        private void updateRunAnimation() {
            if (--animTimer >= 0) {
                return;
            }
            animTimer = 7;
            animIndex = (animIndex + 1) & 3;
            frame = RUN_SCRIPT[animIndex];
        }

        private LbzEndBossInstance boss() {
            return (LbzEndBossInstance) parent;
        }
    }

    /** Spike ball projectile: loc_73A92, word_7412A (collision $9A). */
    public static final class LbzEndBossSpikeBallChild extends AbstractBossChild
            implements TouchResponseProvider, LbzEndBossGraphChild {
        private static final int TERRAIN_RADIUS = 0x10;
        private static final int PHASE_INITIALIZE = -1;
        // word_73F64: per-subtype (dx, dy, x_vel, y_vel).
        private static final int[][] SPAWN_DATA = {
                {-0x10, 0x60, -0x600, -0x200},
                {-0x10, 0x60, -0x400, -0x100},
                {-0x10, 0x90, -0x400, 0}
        };
        // word_73FAE: defeat-spray debris velocities.
        private static final int[][] SPRAY_VELOCITIES = {
                {-0x300, -0x300}, {0x300, -0x300}, {-0x300, -0x200}, {0x300, -0x200},
                {-0x400, -0x400}, {0x400, -0x400}, {-0x400, -0x300}, {0x400, -0x300}
        };
        private static final int[][] SPRAY_OFFSETS = {
                {-8, -8}, {8, -8}, {-8, 8}, {8, 8},
                {-0x10, -0x10}, {0x10, -0x10}, {-0x10, 0x10}, {0x10, 0x10}
        };
        private static final int[][] SPRAY_SMOKE_OFFSETS = {
                {-8, 6}, {6, 8}, {-8, -6}, {6, -8}
        };
        @RewindTransient(reason = "Constructor-derived ROM subtype; launch table recreates this projectile.")
        private final int romSubtype;
        private int phase;
        private int timer;
        private int xVel;
        private int yVel;
        private int xFixed;
        private int yFixed;
        private boolean frameToggle;
        private boolean exploded;

        private LbzEndBossSpikeBallChild(LbzEndBossInstance parent, int romSubtype) {
            super(parent, "LBZEndBossSpikeBall", 5, 0xCB);
            this.romSubtype = romSubtype;
            int[] data = SPAWN_DATA[Math.min(2, romSubtype)];
            currentX = parent.getX() + data[0];
            currentY = parent.getY() + data[1];
            xFixed = currentX << 16;
            yFixed = currentY << 16;
            // Only horizontal launch speed changes. Preserve the three
            // heights, fall, wall check and rolling acceleration.
            xVel = parent.hard ? data[2] * 21 / 20 : data[2];
            yVel = data[3];
            phase = PHASE_INITIALIZE;
            timer = 0x0F;
        }

        // Probe constructor for the rewind recreate path; never added to the manager.
        private LbzEndBossSpikeBallChild(LbzEndBossInstance parent) {
            this(parent, 0);
        }

        @Override
        public AbstractBossChild recreateForRewind(RewindRecreateContext ctx) {
            LbzEndBossInstance boss = nearestBossForRewind(ctx);
            return boss == null ? null : boss.recreateSpikeBallChild();
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!beginUpdate(vIntRunCount)) {
                return;
            }
            if (exploded) {
                return;
            }
            LbzEndBossInstance boss = boss();
            if (boss.defeatStarted) {
                // loc_73A92: parent status bit 7 -> loc_73B82 spray.
                explode();
                return;
            }
            // byte_741F4 has delay 0: mapping frame alternates 5/6 every frame.
            frameToggle = !frameToggle;
            switch (phase) {
                // loc_73ACC (sonic3k.asm:153593-153605) initializes and draws.
                // The constructor seeds the launch state for that dispatch.
                case PHASE_INITIALIZE -> phase = 0;
                case 0 -> {
                    // loc_73AF6: MoveSprite2 + Obj_Wait($F).
                    move();
                    if (--timer < 0) {
                        phase = 1;
                    }
                }
                case 1 -> updateFalling();
                case 2 -> updateRolling(vIntRunCount);
                default -> {
                }
            }
            if (!exploded) {
                updateDynamicSpawn();
            }
        }

        @Override
        public int getCollisionFlags() {
            return isDestroyed() ? 0 : 0x9A;
        }

        @Override
        public int getCollisionProperty() {
            return 0;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.LBZ_END_BOSS);
            if (renderer != null && renderer.isReady()) {
                renderer.drawFrameIndex(frameToggle ? 6 : 5, currentX, currentY, false, false);
            }
        }

        public int getRomSubtypeForTests() {
            return romSubtype;
        }

        public int getPhaseForTests() {
            return phase;
        }

        public int getXVelForTests() {
            return xVel;
        }

        public int getYVelForTests() {
            return yVel;
        }

        public void forceRollingForTests(int xVelocity) {
            phase = 2;
            xVel = xVelocity;
            yVel = 0;
            xFixed = currentX << 16;
            yFixed = currentY << 16;
        }

        public void forceFallingForTests(int yVelocity) {
            phase = 1;
            yVel = yVelocity;
            xVel = 0;
            xFixed = currentX << 16;
            yFixed = currentY << 16;
        }

        private void move() {
            xFixed += xVel << 8;
            yFixed += yVel << 8;
            currentX = xFixed >> 16;
            currentY = yFixed >> 16;
        }

        private void adjustX(int delta) {
            currentX += delta;
            xFixed += delta << 16;
        }

        private void adjustY(int delta) {
            currentY += delta;
            yFixed += delta << 16;
        }

        private void updateFalling() {
            // loc_73B12: gravity, MoveSprite2, then ObjHitFloor_DoRoutine (which
            // only probes while y_vel >= 0 and lands on distance <= 0).
            yVel += 0x20;
            move();
            if (yVel < 0) {
                return;
            }
            TerrainCheckResult floor = ObjectTerrainUtils.checkFloorDist(currentX, currentY, TERRAIN_RADIUS);
            if (floor != null && floor.hasCollision()) {
                adjustY(floor.distance());
                phase = 2;
                yVel = 0;
            }
        }

        private void updateRolling(int vIntRunCount) {
            // loc_73B3C with $34 = loc_73B82: a wall contact or losing the floor
            // detonates the ball - the ROM never bounces or re-falls here.
            TerrainCheckResult wall = ObjectTerrainUtils.checkRightWallDist(currentX + TERRAIN_RADIUS, currentY);
            if (wall != null && wall.foundSurface() && wall.distance() < 0) {
                adjustX(wall.distance());
                explode();
                return;
            }
            int nextX = (xFixed + (xVel << 8)) >> 16;
            TerrainCheckResult floor = ObjectTerrainUtils.checkFloorDist(nextX, currentY, TERRAIN_RADIUS);
            boolean onFloor = floor != null && floor.foundSurface()
                    && floor.distance() >= -1 && floor.distance() < 0x0C;
            if (!onFloor) {
                explode();
                return;
            }
            adjustY(floor.distance());
            // tst.b d3 quirk: acceleration is skipped when the look-ahead integer
            // x position's low byte is zero. No upper speed cap exists.
            if ((nextX & 0xFF) != 0) {
                xVel += 0x10;
            }
            move();
            // Smoke gate is an unsigned compare: x_vel + $200 >= $400, i.e.
            // |speed| beyond $200 in either direction, every 4th global frame.
            if (((xVel + 0x200) & 0xFFFF) >= 0x400 && (vIntRunCount & 3) == 0) {
                LbzEndBossInstance boss = boss();
                // ChildObjDat_74198 via CreateChild1_Normal: AllocateObjectAfterCurrent
                // from the spike ball's own slot (sonic3k.asm:153645-153646,177020).
                boss.recordChild(boss.spawnChildAfterSlot(getSlotIndex(), () -> new LbzEndBossSmokePuffChild(
                        boss, currentX, currentY + TERRAIN_RADIUS, 0)));
            }
        }

        /** loc_73B82 + ChildObjDat_741A0: 8 flickering debris + 4 delayed smokes. */
        private void explode() {
            if (exploded) {
                return;
            }
            exploded = true;
            LbzEndBossInstance boss = boss();
            boss.playSfxIfReady(Sonic3kSfx.BOSS_HIT.id);
            for (int i = 0; i < SPRAY_OFFSETS.length; i++) {
                int ox = SPRAY_OFFSETS[i][0];
                int oy = SPRAY_OFFSETS[i][1];
                int xv = SPRAY_VELOCITIES[i][0];
                int yv = SPRAY_VELOCITIES[i][1];
                int frame = i < 4 ? 0x0A : 0x0B;
                int flipBits = i & 3;
                boolean hFlip = (flipBits & 1) != 0;
                boolean vFlip = (flipBits & 2) != 0;
                // ChildObjDat_741A0 via CreateChild1_Normal from the ball's slot (loc_73B82).
                boss.recordChild(boss.spawnChildAfterSlot(getSlotIndex(), () -> new LbzEndBossDebrisChild(
                        boss, currentX + ox, currentY + oy, xv, yv, frame, hFlip, vFlip, true)));
            }
            for (int i = 0; i < SPRAY_SMOKE_OFFSETS.length; i++) {
                int ox = SPRAY_SMOKE_OFFSETS[i][0];
                int oy = SPRAY_SMOKE_OFFSETS[i][1];
                int subtype = 0x10 + i * 2;
                boss.recordChild(boss.spawnChildAfterSlot(getSlotIndex(), () -> new LbzEndBossSmokePuffChild(
                        boss, currentX + ox, currentY + oy, subtype)));
            }
            ObjectLifetimeOps.expireDynamic(this);
        }

        private LbzEndBossInstance boss() {
            return (LbzEndBossInstance) parent;
        }
    }

    /**
     * Smoke puff: loc_73BA0 / loc_73BDC / byte_741F8 (sonic3k.asm:153658-153682,
     * 154206). Subtype 0 rises at -$200; subtypes $10/$12/$14/$16 count $2E up
     * from -2*(subtype-$10) before moving and animating.
     *
     * <p>The puff deletes after one pass of byte_741F8. loc_73BA0 stores
     * {@code Go_Delete_Sprite} ($000852A0) in $34, and the $F4 command's
     * {@code AnimateRaw_CustomCode} (ROM $8445A: clr.b $24(a0); movea.l $34(a0),a1;
     * jmp (a1)) calls it directly, so the $2E counter never gates the delete.
     */
    private static final class LbzEndBossSmokePuffChild extends AbstractBossChild implements LbzEndBossGraphChild {
        // byte_741F8: delay 5, frames 7,7,8,9, then $F4. Index 0 is the byte after the delay.
        private static final int[] ANIM_SCRIPT = {7, 7, 8, 9, -1};
        private static final int ANIM_DELAY = 5;
        private int subtype;
        private boolean initialized;
        // $2E(a0): signed word counter incremented by loc_73BDC every frame.
        private int waitCounter;
        private int frame;
        // anim_frame(a0) and anim_frame_timer(a0); SetUp_ObjAttributes2 leaves both zero.
        private int animIndex;
        private int animTimer;
        private int yVel;
        private int yFixed;
        // Draw_Sprite only runs when loc_73BDC gets past its bmi and after init.
        private boolean drawnThisFrame;
        // Go_Delete_Sprite installed Delete_Current_Sprite; the slot frees on the next pass.
        private boolean deletePending;

        private LbzEndBossSmokePuffChild(LbzEndBossInstance parent, int x, int y, int subtype) {
            super(parent, "LBZEndBossSmoke", 4, 0xCB);
            currentX = x;
            currentY = y;
            yFixed = y << 16;
            this.subtype = subtype & 0xFF;
            // word_74130 mapping_frame = 7.
            frame = 7;
        }

        // The (parent, x, y, subtype) constructor already matches the recreate probe's
        // (enclosing, int, int, int) signature; all state (position, counter, yVel, frame,
        // init/delete latches) is captured and restored in phase 2.
        @Override
        public AbstractBossChild recreateForRewind(RewindRecreateContext ctx) {
            LbzEndBossInstance boss = nearestBossForRewind(ctx);
            return boss == null ? null : boss.recreateSmokePuffChild();
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!beginUpdate(vIntRunCount)) {
                return;
            }
            drawnThisFrame = false;
            if (deletePending) {
                // Delete_Current_Sprite runs on the pass after Go_Delete_Sprite.
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            if (!initialized) {
                // loc_73BA0 runs on the allocation pass (AllocateObjectAfterCurrent
                // gives a higher slot). Subtype 0 sets y_vel and returns without
                // drawing; other subtypes load $2E and fall through to loc_73BDC.
                initialized = true;
                if (subtype == 0) {
                    yVel = -0x200;
                    updateDynamicSpawn();
                    return;
                }
                waitCounter = (short) -((subtype - 0x10) * 2);
            }
            // loc_73BDC: addq.w #1,$2E / bmi.w locret_7399C (no draw while negative).
            waitCounter = (short) (waitCounter + 1);
            if (waitCounter < 0) {
                return;
            }
            // MoveSprite2.
            yFixed += yVel << 8;
            currentY = yFixed >> 16;
            animateRaw();
            // Draw_Sprite also runs on the $F4 frame, still showing mapping frame 9.
            drawnThisFrame = true;
            updateDynamicSpawn();
        }

        /** Animate_RawNoSST (sonic3k.asm:177432-177463) over byte_741F8. */
        private void animateRaw() {
            animTimer = (byte) (animTimer - 1);
            if (animTimer >= 0) {
                return;
            }
            animIndex++;
            int value = ANIM_SCRIPT[animIndex];
            if (value < 0) {
                // AnimateRaw_CustomCode: clr.b anim_frame_timer, jmp ($34) =
                // Go_Delete_Sprite; loc_84428 then clears anim_frame.
                animTimer = 0;
                animIndex = 0;
                deletePending = true;
                return;
            }
            animTimer = ANIM_DELAY;
            frame = value;
        }

        boolean isDrawnThisFrameForTests() {
            return drawnThisFrame;
        }

        int getFrameForTests() {
            return frame;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (!drawnThisFrame || isDestroyed()) {
                return;
            }
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.LBZ_END_BOSS);
            if (renderer != null && renderer.isReady()) {
                // loc_73BA0 uses word_74130 (sonic3k.asm:154198-154201) for smoke.
                renderer.drawFrameIndex(frame, currentX, currentY, false, false, 0);
            }
        }
    }

    /**
     * Debris fragment shared by the tube segments, platforms, and spike-ball
     * spray. ROM movement is MoveSprite ($38 gravity applied after the move);
     * Obj_FlickerMove pieces draw every other frame, platform pieces
     * (MoveChkDel) draw every frame. Both delete via camera-relative bounds.
     */
    private static final class LbzEndBossDebrisChild extends AbstractBossChild implements LbzEndBossGraphChild {
        // Debris pieces come from three heterogeneous spawn sites (platforms, tube segments,
        // spike-ball spray) with per-piece render frame/flip/flicker, so these cannot be
        // re-derived from reconstruction order like the platform chain / tube offsets. They
        // are captured scalars instead: the rewind recreate path rebuilds a debris piece with
        // placeholder cosmetics that restore phase 2 overwrites with the exact captured values.
        private int frame;
        private boolean hFlip;
        private boolean vFlip;
        private boolean flicker;
        private int xVel;
        private int yVel;
        private int xFixed;
        private int yFixed;
        private boolean flickerSkip;

        private LbzEndBossDebrisChild(LbzEndBossInstance parent, int x, int y, int xVel, int yVel,
                int frame, boolean hFlip, boolean vFlip, boolean flicker) {
            super(parent, "LBZEndBossDebris", 5, 0xCB);
            currentX = x;
            currentY = y;
            xFixed = x << 16;
            yFixed = y << 16;
            this.xVel = xVel;
            this.yVel = yVel;
            this.frame = frame;
            this.hFlip = hFlip;
            this.vFlip = vFlip;
            this.flicker = flicker;
        }

        // Probe constructor for the rewind recreate path; the captured cosmetics/motion are
        // restored in phase 2, so placeholders are safe. Never added to the manager.
        private LbzEndBossDebrisChild(LbzEndBossInstance parent) {
            this(parent, 0, 0, 0, 0, 0, false, false, false);
        }

        @Override
        public AbstractBossChild recreateForRewind(RewindRecreateContext ctx) {
            LbzEndBossInstance boss = nearestBossForRewind(ctx);
            return boss == null ? null : boss.recreateDebrisChild();
        }

        @Override
        protected boolean destroyWhenParentDestroyed() {
            return false;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!beginUpdate(vIntRunCount)) {
                return;
            }
            // MoveSprite: position moves by the old velocity, then $38 gravity.
            xFixed += xVel << 8;
            yFixed += yVel << 8;
            currentX = xFixed >> 16;
            currentY = yFixed >> 16;
            yVel += 0x38;
            if (flicker) {
                flickerSkip = !flickerSkip;
            }
            if (isOutOfCameraBounds()) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            updateDynamicSpawn();
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (flicker && flickerSkip) {
                return;
            }
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.LBZ_END_BOSS);
            if (renderer != null && renderer.isReady()) {
                renderer.drawFrameIndex(frame, currentX, currentY, hFlip, vFlip);
            }
        }

        private boolean isOutOfCameraBounds() {
            Camera camera = ((LbzEndBossInstance) parent).cameraOrNull();
            if (camera == null) {
                return currentY > 0x800;
            }
            int cameraX = NativeViewportFraming.nativeX(camera) & 0xFFFF;
            int cameraY = camera.getY() & 0xFFFF;
            int dx = ((currentX & ~0x7F) - ((cameraX - 0x80) & ~0x7F)) & 0xFFFF;
            if (dx > 0x280) {
                return true;
            }
            int dy = (currentY - cameraY + 0x80) & 0xFFFF;
            return dy > 0x200;
        }
    }

    /** Child6_CreateBossExplosion subtype 4 follows the falling boss. */
    private static final class LbzEndBossExplosionControllerChild extends AbstractBossChild
            implements LbzEndBossGraphChild {
        private int delay;

        private LbzEndBossExplosionControllerChild(LbzEndBossInstance parent) {
            super(parent, "LBZEndBossExplosionController", 0, 0xCB);
        }

        @Override
        public AbstractBossChild recreateForRewind(RewindRecreateContext ctx) {
            var boss = nearestBossForRewind(ctx);
            return boss == null ? null : boss.recordChild(new LbzEndBossExplosionControllerChild(boss));
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!beginUpdate(vIntRunCount)) {
                return;
            }
            var boss = (LbzEndBossInstance) parent;
            // CreateBossExp04 selects Obj_WaitForParent. Its negative count
            // never expires. loc_73A6A sets parent bit 5 after the final fall
            // (sonic3k.asm:176798-176805,176815-176837,153552-153567).
            if (boss.flagSet(FLAG_DEFEAT_DONE)) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            updateDynamicSpawn(boss.getX(), boss.getY());
            if (--delay >= 0) {
                return;
            }
            delay = 2;
            // sub_83E84 draws a random offset only after successful allocation
            // (sonic3k.asm:176841-176865).
            var explosion = spawnChild(() ->
                    S3kBossExplosionChild.createWithNativeInitSfx(boss.getX(), boss.getY()));
            if (!explosion.isDestroyed()) {
                int random = services().rng().nextRaw();
                explosion.setSpawnPosition(boss.getX() + S3kExplosionOffsets.xOffset(random, 0x20),
                        boss.getY() + S3kExplosionOffsets.yOffset(random, 0x20));
                boss.noteSharedExplosionEmission();
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    /**
     * Obj_IncLevEndXGradual: a $4000/frame sub-pixel accumulator whose integer
     * part is added to Camera_max_X each frame (accelerating extension), then
     * snapped to Camera_stored_max_X_pos ($3AB8) and deleted.
     */
    private static final class LbzEndBossGradualMaxXExtenderChild extends AbstractBossChild
            implements LbzEndBossGraphChild {
        private int accumulator;

        private LbzEndBossGradualMaxXExtenderChild(LbzEndBossInstance parent) {
            super(parent, "LBZEndBossMaxXExtender", 0, 0xCB);
            parent.localGradualMaxXExtenderActive = true;
        }

        @Override
        public AbstractBossChild recreateForRewind(RewindRecreateContext ctx) {
            LbzEndBossInstance boss = nearestBossForRewind(ctx);
            return boss == null ? null : boss.recreateGradualMaxXExtenderChild();
        }

        @Override
        protected boolean destroyWhenParentDestroyed() {
            return false;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!beginUpdate(vIntRunCount)) {
                return;
            }
            Camera camera = ((LbzEndBossInstance) parent).cameraOrNull();
            if (camera == null) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            accumulator += 0x4000;
            int step = accumulator >>> 16;
            int newMax = (camera.getMaxX() & 0xFFFF) + step;
            if (newMax >= POST_DEFEAT_CAMERA_MAX_X) {
                camera.setMaxX((short) POST_DEFEAT_CAMERA_MAX_X);
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            camera.setMaxX((short) newMax);
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }
}
