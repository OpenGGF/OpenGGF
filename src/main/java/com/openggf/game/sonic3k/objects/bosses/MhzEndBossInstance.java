package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.sprites.playable.CutsceneControl;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.PlayerControlOwners;
import com.openggf.game.LevelState;
import com.openggf.game.PlayableEntity;
import com.openggf.game.CharacterKey;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.S3kIncLevelEndXGradualInstance;
import com.openggf.game.sonic3k.objects.S3kNativeP2LockInstance;
import com.openggf.game.sonic3k.objects.SongFadeTransitionInstance;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kZoneRuntimeState;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreateObjectLinks;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.ZeroArgRewindRecreatable;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.Direction;
import com.openggf.physics.SwingMotion;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import java.io.IOException;
import java.util.List;

import static com.openggf.game.mutators.LevelMutatorPolicyAccess.hardBosses;

/**
 * S3K SKL object $93 - MHZ Act 2 end boss.
 *
 * <p>ROM reference: {@code Obj_MHZEndBoss}. The active core initializes with
 * collision size $0F and initial health nine at {@code loc_76004}; this class ports the
 * arena setup, weather-machine gate, alternating dash loop, final defeat,
 * capsule handoff, and Robotnik ship escape onto the shared boss path.
 */
public final class MhzEndBossInstance extends AbstractBossInstance implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // This encounter owns the ship/pilot horizontal direction in its native render-status bit 0.
        return (state.renderFlags & 1) != 0 ? ObjectVisualFacing.Basis.RIGHT : ObjectVisualFacing.Basis.LEFT;
    }

    // Player-only native control tail; directing must not advance this controller's
    // routine, timers, world flags, camera or level transition.
    private final PlayerControlOwners visualControlOwners = new PlayerControlOwners();

    @Override
    public void releasePlayersForVisualDirection() {
        for (var player : visualControlOwners.players()) {
            ObjectControlState.none().applyTo(player);
            player.setControlLocked(false);
            player.clearForcedInputMask();
            player.clearLogicalInputState();
            if (player.getCpuController() != null) {
                player.getCpuController().setController2SignedLocked(false);
                player.getCpuController().clearController2LogicalLatch();
            }
        }
        visualControlOwners.clear();
    }

    private static final int HIT_COUNT = 9;
    private static final int COLLISION_SIZE = 0x0F;
    private static final int INITIAL_X_OFFSET = 0xC0;
    private static final int SHIP_MAPPING_FRAME = 0x0A; // ObjDat_MHZEndBoss
    private static final int PRIORITY_BUCKET = 5; // ObjDat_MHZEndBoss priority $280
    private static final int SHIP_RENDER_HALF_WIDTH = 0x20;
    private static final int SHIP_RENDER_HALF_HEIGHT = 0x20;
    private static final int CAMERA_RANGE_MIN_Y = 0x0000; // word_769F4
    private static final int CAMERA_RANGE_MAX_Y = 0x0300;
    private static final int CAMERA_RANGE_MIN_X = 0x3AA0;
    private static final int CAMERA_RANGE_MAX_X = 0x3D90;
    private static final int ROUTINE_WAIT_FOR_CHILD_SIGNAL = 0x00;
    private static final int ROUTINE_RISE_PREP_WAIT = 0x04;
    private static final int ROUTINE_UPWARD_LAUNCH_WAIT = 0x06;
    private static final int ROUTINE_SWING_WAIT = 0x08;
    private static final int ROUTINE_DASH_WAIT = 0x0A;
    private static final int ROUTINE_CAMERA_APPROACH_SWING = 0x0C;
    private static final int ROUTINE_ALTERNATING_DASH_WAIT = 0x0E;
    private static final int FLAG_CHILD_SIGNAL = 0x04; // $38 bit 2
    private static final int FLAG_SWING_DIRECTION_DOWN = 0x01; // $38 bit 0
    private static final int FLAG_ARENA_ANCHORED = 0x08; // $38 bit 3
    private static final int FLAG_DASH_PHASE = 0x40; // $38 bit 6
    private static final int FLAG_ARENA_PASS = 0x80; // $38 bit 7
    private static final int TIMER_OFFSET = 0x2E;
    private static final int STATE_FLAGS_OFFSET = 0x38;
    private static final int SWING_MAX_VELOCITY_OFFSET = 0x3E;
    private static final int SWING_ACCELERATION_OFFSET = 0x40;
    private static final int INITIAL_CHILDREN_SPAWNED_OFFSET = 0x100;
    private static final int SPIKE_ART_CAMERA_THRESHOLD_X = 0x4010;
    private static final int FINAL_DEFEAT_THRESHOLD_X = 0x44D0;
    private static final int FADE_TO_LEVEL_MUSIC_FRAMES = 2 * 60;
    private static final int FINAL_PHASE_DASH_TO_THRESHOLD = 0;
    private static final int FINAL_PHASE_WAIT_FADE_TO_LEVEL_MUSIC = 1;
    private static final int FINAL_PHASE_CLIMB_AWAY = 2;
    private static final int FINAL_PHASE_POST_BOSS_CAMERA_SCROLL = 3;
    private static final int FINAL_PHASE_WAIT_CAPSULE_RESULTS_FLAG = 4;
    private static final int FINAL_PHASE_WAIT_ROBOTNIK_SHIP_TIMER = 5;
    private static final int FINAL_PHASE_ROBOTNIK_SHIP_ESCAPE = 6;
    private static final int FINAL_PHASE_ROBOTNIK_SHIP_CAMERA_FLAG_SET = 7;
    private static final int FINAL_PHASE_PLAYER_STOPPED_FOR_WALKOFF = 8;
    private static final int FINAL_PHASE_PLAYER_WALKOFF_LAUNCH = 9;
    private static final int FINAL_PHASE_PLAYER_GRAB_WAIT = 10;
    private static final int POST_BOSS_CAMERA_TRIGGER_Y_OFFSET = 0x120;
    private static final int POST_BOSS_CAMERA_SCROLL_TARGET_X = 0x45A0;
    private static final int POST_BOSS_CAMERA_SCROLL_STEP = 4;
    private static final int POST_BOSS_CAPSULE_X = 0x4640;
    private static final int POST_BOSS_CAPSULE_Y = 0x0320;
    private static final int POST_CAPSULE_ESCAPE_CAMERA_TARGET_X = 0x5000;
    private static final int ROBOTNIK_SHIP_WAIT_FRAMES = 0x1BF;
    private static final int FINAL_TRANSITION_ZONE = Sonic3kZoneIds.ZONE_FBZ;
    private static final int FINAL_TRANSITION_ACT = 0;
    private static final int[] HIT_FLASH_COLOR_INDICES = {4, 10, 11, 13, 14};
    private static final int[][] HIT_FLASH_WORDS = {
            {0x0E42, 0x0228, 0x0000, 0x0C40, 0x0820},
            {0x0888, 0x0AAA, 0x0EEE, 0x0888, 0x0AAA}
    };

    private int priorityBucket;
    private boolean highPriority;
    private int finalDefeatPhase;
    private boolean hard;
    private boolean forwardDash;
    private int turnPause;
    private enum FinalDash { READY, FEINT, DASH, OPEN, SPENT }
    private FinalDash finalDash = FinalDash.READY;
    private boolean cameraRangePassed;
    private boolean paletteLoaded;
    private boolean arenaSetupApplied;
    private boolean touchChildrenRetired;
    // Native collision_flags is independent of the $20 flash countdown.
    private boolean collisionEnabled = true;
    private MhzEndBossHitProxyChild hitProxy;
    private PlayableEntity lastHitPlayer;

    public MhzEndBossInstance(ObjectSpawn spawn) {
        super(spawn, "MHZEndBoss");
    }

    @Override
    protected void initializeBossState() {
        state.x = (spawn.x() + INITIAL_X_OFFSET) & 0xFFFF;
        state.y = spawn.y();
        state.xFixed = state.x << 16;
        state.yFixed = state.y << 16;
        state.hitCount = HIT_COUNT;
        state.routine = 0;
        priorityBucket = PRIORITY_BUCKET;
        highPriority = false;
        finalDefeatPhase = FINAL_PHASE_DASH_TO_THRESHOLD;
        cameraRangePassed = false;
        paletteLoaded = false;
        arenaSetupApplied = false;
        touchChildrenRetired = false;
    }

    @Override
    protected void updateBossLogic(int vIntRunCount, PlayableEntity player) {
        boolean enteringNativeArena = !cameraRangePassed
                && !state.defeated && state.routine == ROUTINE_WAIT_FOR_CHILD_SIGNAL
                && getCustomFlag(INITIAL_CHILDREN_SPAWNED_OFFSET) == 0;
        if (enteringNativeArena && !isCameraInRange()) {
            return;
        }
        cameraRangePassed = true;
        applyInitialArenaSetup();
        if (enteringNativeArena) {
            hard = hardBosses(services());
            queueBodyArt();
        }
        loadBossPalette();
        if (state.defeated) {
            updateFinalDefeatDash(player);
            return;
        }
        spawnInitialChildrenOnce();

        if (state.routine == ROUTINE_WAIT_FOR_CHILD_SIGNAL) {
            updateWaitForChildSignal();
        } else if (state.routine == ROUTINE_RISE_PREP_WAIT) {
            waitThen(this::startUpwardLaunch);
        } else if (state.routine == ROUTINE_UPWARD_LAUNCH_WAIT) {
            moveSprite2();
            waitThen(this::startSwingWait);
        } else if (state.routine == ROUTINE_SWING_WAIT) {
            swingUpAndDown();
            moveSprite2();
            waitThen(this::startDashWait);
        } else if (state.routine == ROUTINE_DASH_WAIT) {
            swingUpAndDown();
            moveSprite2();
            waitThen(this::startCameraApproachSwing);
        } else if (state.routine == ROUTINE_CAMERA_APPROACH_SWING) {
            updateCameraApproachSwing();
        } else if (state.routine == ROUTINE_ALTERNATING_DASH_WAIT) {
            updateAlternatingDashWait();
        }
        applyLevelRepeatOffset(mhzLevelRepeatOffset());
        // loc_75FD4 runs sub_76782 after the current movement. A terminal
        // flash installs loc_76164 here; its escape movement starts next update.
        updateMhzHitFlash();
    }

    @Override
    public int getX() {
        // Obj_MHZEndBoss gates before adding $C0. The shared boss context
        // precomputes its active coordinates on construction; expose the ROM
        // placement position until admission, including for coarse range checks.
        // Rendering and touch are likewise inactive until that gate passes.
        return cameraRangePassed ? state.x : spawn.x();
    }

    @Override
    public int getCollisionFlags() {
        return cameraRangePassed && collisionEnabled && !state.defeated ? 0xC0 | COLLISION_SIZE : 0;
    }

    void bindHitProxy(MhzEndBossHitProxyChild child) {
        // loc_764A0 publishes the child's exact slot into parent $44.
        hitProxy = child;
    }

    void retireHitProxy(MhzEndBossHitProxyChild child) {
        if (hitProxy == child) {
            hitProxy = null;
        }
    }

    @Override
    public boolean isPersistent() {
        // After admission loc_75FD4 ends in Draw_And_Touch_Sprite, with no
        // camera-range deletion. Its forward offset and attack dashes must not
        // run through the manager's ordinary placement-unload rule. Before
        // admission Check_CameraInRange still uses the ordinary coarse range.
        return cameraRangePassed;
    }

    /** All ROM camera-relative gameplay reads share the native 320px origin. */
    private static int nativeCameraX(com.openggf.camera.Camera camera) {
        return com.openggf.camera.NativeViewportFraming.nativeLeft(camera.getX(), camera.getWidth()) & 0xFFFF;
    }

    private boolean isCameraInRange() {
        var services = tryServices();
        if (services == null || services.camera() == null) {
            return true;
        }
        int cameraX = nativeCameraX(services.camera());
        int cameraY = Short.toUnsignedInt(services.camera().getY());
        return cameraY >= CAMERA_RANGE_MIN_Y && cameraY <= CAMERA_RANGE_MAX_Y
                && cameraX >= CAMERA_RANGE_MIN_X && cameraX <= CAMERA_RANGE_MAX_X;
    }

    private void applyInitialArenaSetup() {
        if (arenaSetupApplied) {
            return;
        }
        arenaSetupApplied = true;
        ensureBossExplosionArtLoaded();
        var services = tryServices();
        if (services == null) {
            return;
        }
        if (services.camera() != null) {
            // Obj_MHZEndBoss's Check_CameraInRange and initial minimum use
            // the ROM origin, not the leftmost extra pixels of a wide display.
            if (services.zoneRuntimeState() instanceof MhzZoneRuntimeState state) {
                state.activateEndBossNativeCamera();
            }
            services.camera().setMinX((short) nativeCameraX(services.camera()));
        }
        if (services.levelEventProvider() instanceof Sonic3kLevelEventManager manager) {
            // Obj_MHZEndBoss (sonic3k.asm:156969-156974).
            if (services.gameState() != null) services.gameState().setHostedBossArena(true);
            manager.setBossFlag(true);
        }
    }

    private void queueBodyArt() {
        // Obj_MHZEndBoss (sonic3k.asm:156969-156985) submits the body archive
        // at ArtTile_MHZEndBoss ($03EC) immediately after camera admission.
        try {
            if (!S3kRuntimeArtCoordinator.queueGlobalPatternModule(services(),
                    Sonic3kConstants.ART_KOSM_MHZ_END_BOSS_ADDR,
                    Sonic3kConstants.ART_TILE_MHZ_END_BOSS * 32)) {
                throw new IllegalStateException("MHZ end-boss body art was rejected");
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to submit MHZ end-boss body art", ex);
        }
    }

    private void updateWaitForChildSignal() {
        // Shipped loc_76004 (sonic3k.asm:157019-157024) repeats these writes
        // on EVERY routine-0 pass. It does not reset the proxy or flash timer.
        collisionEnabled = true;
        // The terminal flash is at raw HP 1, so ten hits need eleven.
        // In Hard, discard pre-weather proxy contacts along with the body
        // reset. A stale cleared proxy would otherwise spend multiple hits
        // for one touch on the first live flash (stock loc_767A0).
        state.hitCount = hard ? 11 : HIT_COUNT;
        if (hard && hitProxy != null) {
            hitProxy.restoreCollision();
        }
        if ((getCustomFlag(STATE_FLAGS_OFFSET) & FLAG_CHILD_SIGNAL) == 0) {
            return;
        }

        state.routine = ROUTINE_RISE_PREP_WAIT;
        setCustomFlag(TIMER_OFFSET, 0x3F);
    }

    private void spawnInitialChildrenOnce() {
        if (getCustomFlag(INITIAL_CHILDREN_SPAWNED_OFFSET) != 0) {
            return;
        }
        var services = tryServices();
        if (services == null || services.objectManager() == null) {
            return;
        }
        setCustomFlag(INITIAL_CHILDREN_SPAWNED_OFFSET, 1);
        spawnChild(() -> new MhzEndBossRobotnikHeadChild(this));
        spawnChild(() -> new MhzEndBossSpikeChild(this, 0, -0x14, 0x18));
        spawnChild(() -> new MhzEndBossSpikeChild(this, 1, -0x2C, 0x18));
        spawnChild(() -> new MhzEndBossWeatherMachineChild(this));
        spawnChild(() -> new MhzEndBossHitProxyChild(this));
        spawnChild(() -> new MhzEndBossVisualChild(this, 1, 5, true));
        spawnChild(() -> new MhzEndBossVisualChild(this, 2, 6, false));
        spawnChild(() -> new MhzEndBossVisualChild(this, 3, 4, false));
    }

    private void waitThen(Runnable callback) {
        int timer = getCustomFlag(TIMER_OFFSET) - 1;
        setCustomFlag(TIMER_OFFSET, timer);
        if (timer < 0) {
            callback.run();
        }
    }

    private void startUpwardLaunch() {
        state.routine = ROUTINE_UPWARD_LAUNCH_WAIT;
        state.yVel = -0x200;
        setCustomFlag(TIMER_OFFSET, 0x23);
        services().playSfx(Sonic3kSfx.RISING.id);
    }

    private void startSwingWait() {
        state.routine = ROUTINE_SWING_WAIT;
        setCustomFlag(TIMER_OFFSET, 0x3F);
        swingSetup1();
    }

    private void swingSetup1() {
        state.yVel = 0xC0;
        setCustomFlag(SWING_MAX_VELOCITY_OFFSET, 0xC0);
        setCustomFlag(SWING_ACCELERATION_OFFSET, 0x10);
        setCustomFlag(STATE_FLAGS_OFFSET, getCustomFlag(STATE_FLAGS_OFFSET) & ~FLAG_SWING_DIRECTION_DOWN);
    }

    private void swingUpAndDown() {
        int flags = getCustomFlag(STATE_FLAGS_OFFSET);
        SwingMotion.Result result = SwingMotion.update(
                getCustomFlag(SWING_ACCELERATION_OFFSET),
                state.yVel,
                getCustomFlag(SWING_MAX_VELOCITY_OFFSET),
                (flags & FLAG_SWING_DIRECTION_DOWN) != 0);
        state.yVel = result.velocity();
        if (result.directionDown()) {
            flags |= FLAG_SWING_DIRECTION_DOWN;
        } else {
            flags &= ~FLAG_SWING_DIRECTION_DOWN;
        }
        setCustomFlag(STATE_FLAGS_OFFSET, flags);
    }

    private void startDashWait() {
        state.routine = ROUTINE_DASH_WAIT;
        setCustomFlag(STATE_FLAGS_OFFSET, getCustomFlag(STATE_FLAGS_OFFSET) | FLAG_DASH_PHASE);
        state.xVel = 0x400;
        setCustomFlag(TIMER_OFFSET, 0x3F);
        services().playSfx(Sonic3kSfx.DASH.id);
    }

    private void startCameraApproachSwing() {
        state.routine = ROUTINE_CAMERA_APPROACH_SWING;
        setCustomFlag(STATE_FLAGS_OFFSET,
                getCustomFlag(STATE_FLAGS_OFFSET) | FLAG_ARENA_PASS | FLAG_ARENA_ANCHORED);
        state.x = 0x4180;
        state.y = 0x02E0;
        // loc_760C4 (sonic3k.asm:157081-157087) writes the position words
        // while preserving the fractions integrated by the preceding move.
        state.xFixed = (state.x << 16) | (state.xFixed & 0xFFFF);
        state.yFixed = (state.y << 16) | (state.yFixed & 0xFFFF);
        state.xVel = 0;
        // loc_760C4 (sonic3k.asm:157081-157095) takes the first free
        // slot for the art request before looking after the boss for the
        // camera worker. Their dispatches are independent.
        spawnFreeChild(SpikeArtRequest::new);
        var services = tryServices();
        if (services != null && services.camera() != null) {
            services.camera().setMaxXTarget((short) 0x45A0);
            spawnChild(() -> new S3kIncLevelEndXGradualInstance(state.x, state.y));
        }
    }

    private static final class SpikeArtRequest extends AbstractObjectInstance
            implements ZeroArgRewindRecreatable, ObjectVisualFacing.NonDirectional {
        private SpikeArtRequest() {
            super(new ObjectSpawn(0, 0, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0), "MHZSpikeArt");
            setRomWorldPositioned(false);
        }

        @Override public boolean isPersistent() { return true; }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            // loc_76896 (sonic3k.asm:157738-157744) reads the live camera
            // and retires as soon as the production module is submitted.
            var services = services();
            if (nativeCameraX(services.camera()) < SPIKE_ART_CAMERA_THRESHOLD_X) {
                return;
            }
            try {
                if (!S3kRuntimeArtCoordinator.queueGlobalPatternModule(services,
                        Sonic3kConstants.ART_KOSM_MHZ_END_BOSS_SPIKES_ADDR,
                        Sonic3kConstants.ART_TILE_MHZ_END_BOSS_SPIKES * 32)) {
                    throw new IllegalStateException("MHZ end-boss spikes art was rejected");
                }
            } catch (IOException ex) {
                throw new IllegalStateException("Unable to submit MHZ end-boss spikes art", ex);
            }
            ensureStandaloneArtLoaded(services, Sonic3kObjectArtKeys.MHZ_END_BOSS_SPIKES);
            ObjectLifetimeOps.expireDynamic(this);
        }
    }

    private void ensureStandaloneArtLoaded(String artKey) {
        ensureStandaloneArtLoaded(tryServices(), artKey);
    }

    private static void ensureStandaloneArtLoaded(ObjectServices services, String artKey) {
        if (services == null || services.renderManager() == null) {
            return;
        }
        if (Sonic3kObjectArtProvider.of(services.renderManager().getArtProvider()) instanceof Sonic3kObjectArtProvider artProvider) {
            artProvider.ensureStandaloneArtLoaded(artKey);
        }
    }

    private void ensureBossExplosionArtLoaded() {
        var services = tryServices();
        if (services == null || services.renderManager() == null) {
            return;
        }
        if (Sonic3kObjectArtProvider.of(services.renderManager().getArtProvider()) instanceof Sonic3kObjectArtProvider artProvider) {
            artProvider.ensureBossExplosionArtLoaded();
        }
    }

    private void updateCameraApproachSwing() {
        var services = tryServices();
        if (services != null && services.camera() != null
                && nativeCameraX(services.camera()) + 0xE0 >= state.x) {
            state.routine = ROUTINE_ALTERNATING_DASH_WAIT;
            setCustomFlag(TIMER_OFFSET, 0);
            updateAlternatingDashWait();
            return;
        }

        swingUpAndDown();
        moveSprite2();
    }

    private void updateAlternatingDashWait() {
        swingUpAndDown();
        if (hard && updateTurn()) {
            return;
        }
        moveSprite2();
        waitThen(this::setupAlternatingDash);
    }

    private boolean updateTurn() {
        if (turnPause == 0) {
            return false;
        }
        state.xVel = chaseSpeed();
        if (finalDash == FinalDash.FEINT && turnPause > 7) {
            // Two short, equal strokes before the real thrust. Leave the
            // underside spikes withdrawn until the forward dash begins.
            state.xVel += turnPause > 15 ? 0x180 : -0x180;
        }
        moveSprite2();
        if (finalDash == FinalDash.OPEN) {
            int dy = turnPause > 36 ? 1 : turnPause <= 12 ? -1 : 0;
            state.yFixed += dy << 16;
            state.updatePositionFromFixed();
        }
        if (--turnPause == 0) {
            // The level repeat scrolls 4px per tick (5px for Knuckles).
            // 91 * 269/256 is just under 96px each way, so the +5% dash
            // returns to the same native lane without accumulating drift.
            state.xVel += forwardDash ? 0x10D : -0x10D;
            if (finalDash == FinalDash.OPEN) finalDash = FinalDash.SPENT;
            if (forwardDash) {
                if (finalDash == FinalDash.FEINT) finalDash = FinalDash.DASH;
                setCustomFlag(STATE_FLAGS_OFFSET, getCustomFlag(STATE_FLAGS_OFFSET) | FLAG_DASH_PHASE);
                services().playSfx(Sonic3kSfx.DASH.id);
            }
        }
        return true;
    }

    private int chaseSpeed() {
        return currentPlayerCharacter() == PlayerCharacter.KNUCKLES ? 0x500 : 0x400;
    }

    private void setupAlternatingDash() {
        int flags = getCustomFlag(STATE_FLAGS_OFFSET);
        if (hard) {
            forwardDash = (flags & FLAG_DASH_PHASE) == 0;
            setCustomFlag(STATE_FLAGS_OFFSET, flags & ~FLAG_DASH_PHASE);
            setCustomFlag(TIMER_OFFSET, 90);
            state.xVel = chaseSpeed();
            turnPause = forwardDash ? 7 : 3;
            if (forwardDash && state.hitCount == 2 && finalDash == FinalDash.READY) {
                finalDash = FinalDash.FEINT;
                turnPause += 16;
                services().playSfx(Sonic3kSfx.DASH.id);
            } else if (!forwardDash && finalDash == FinalDash.DASH) {
                finalDash = FinalDash.OPEN;
                turnPause = 48;
            }
            return;
        }
        setCustomFlag(TIMER_OFFSET, 0x5F);
        int velocity = chaseSpeed();
        if ((flags & FLAG_DASH_PHASE) != 0) {
            flags &= ~FLAG_DASH_PHASE;
            velocity -= 0x100;
        } else {
            flags |= FLAG_DASH_PHASE;
            velocity += 0x100;
        }
        setCustomFlag(STATE_FLAGS_OFFSET, flags);
        state.xVel = velocity;
    }

    private PlayerCharacter currentPlayerCharacter() {
        var services = tryServices();
        if (services != null && services.zoneRuntimeState() instanceof S3kZoneRuntimeState s3kState) {
            return s3kState.playerCharacter();
        }
        return PlayerCharacter.SONIC_AND_TAILS;
    }

    private void moveSprite2() {
        state.applyVelocity();
    }

    @Override
    protected int getInitialHitCount() {
        return HIT_COUNT;
    }

    @Override
    protected void onHitTaken(int remainingHits) {
    }

    @Override
    protected void onDefeatStarted() {
        state.invulnerable = false;
        state.invulnerabilityTimer = 0;
        setCustomFlag(STATE_FLAGS_OFFSET, getCustomFlag(STATE_FLAGS_OFFSET) & ~FLAG_DASH_PHASE);
        state.xVel = chaseSpeed();
        finalDefeatPhase = FINAL_PHASE_DASH_TO_THRESHOLD;
        setFinalHitHandoff(true);
        spawnFreeChild(() -> new MhzEndBossWalkoffPrepChild(this));
        spawnChild(() -> MhzEndBossExplosionController.following(this));
    }

    private void updateFinalDefeatDash(PlayableEntity player) {
        if (finalDefeatPhase == FINAL_PHASE_DASH_TO_THRESHOLD) {
            updateFinalDefeatDashToThreshold();
        } else if (finalDefeatPhase == FINAL_PHASE_WAIT_FADE_TO_LEVEL_MUSIC) {
            updateFinalDefeatFadeWait();
        } else if (finalDefeatPhase == FINAL_PHASE_CLIMB_AWAY) {
            updateFinalDefeatClimbAway();
        } else if (finalDefeatPhase == FINAL_PHASE_POST_BOSS_CAMERA_SCROLL) {
            updatePostBossCameraScroll(player);
        } else if (finalDefeatPhase == FINAL_PHASE_WAIT_CAPSULE_RESULTS_FLAG) {
            updateWaitForCapsuleResultsFlag();
        } else if (finalDefeatPhase == FINAL_PHASE_WAIT_ROBOTNIK_SHIP_TIMER) {
            updateRobotnikShipTimer();
        } else if (finalDefeatPhase == FINAL_PHASE_ROBOTNIK_SHIP_ESCAPE) {
            updateRobotnikShipEscape();
        } else if (finalDefeatPhase == FINAL_PHASE_ROBOTNIK_SHIP_CAMERA_FLAG_SET) {
            updateRobotnikShipCameraFlagSet(player);
        } else if (finalDefeatPhase == FINAL_PHASE_PLAYER_STOPPED_FOR_WALKOFF) {
            updatePlayerStoppedForWalkoff(player);
        } else if (finalDefeatPhase == FINAL_PHASE_PLAYER_WALKOFF_LAUNCH) {
            updatePlayerWalkoffLaunch(player);
        } else if (finalDefeatPhase == FINAL_PHASE_PLAYER_GRAB_WAIT) {
            updatePlayerGrabWait();
        }
    }

    private void updateFinalDefeatDashToThreshold() {
        swingUpAndDown();
        moveSprite2();
        if (state.x >= FINAL_DEFEAT_THRESHOLD_X) {
            startFinalDefeatFadeWait();
        }
        // loc_761A4 runs after the unrebased $44D0 threshold comparison.
        applyLevelRepeatOffset(mhzLevelRepeatOffset());
    }

    private void startFinalDefeatFadeWait() {
        finalDefeatPhase = FINAL_PHASE_WAIT_FADE_TO_LEVEL_MUSIC;
        // loc_76164 sets status bit7 at $44D0. Child_AddToTouchList consumes
        // that retirement signal while the parent continues its native escape.
        touchChildrenRetired = true;
        spawnChild(() -> MhzEndBossExplosionController.stationary(state.x, state.y));
        var services = tryServices();
        var gameState = services == null ? null : services.gameState();
        // loc_76164 (sonic3k.asm:157133-157144): write the ROM timed word.
        if (services != null && services.zoneRuntimeState() instanceof MhzZoneRuntimeState mhz) {
            mhz.requestScreenShake(0x14);
        }
        // loc_76164 calls BossDefeated_StopTimer only after x_pos >= $44D0.
        // Its fall-through first stops the HUD clock, then writes $2E=$3F,
        // then awards the score through BossDefeated.
        LevelState levelState = services == null ? null : services.levelGamestate();
        if (levelState != null) {
            levelState.pauseTimer();
        }
        setCustomFlag(TIMER_OFFSET, 0x3F);
        if (gameState != null) {
            gameState.addScore(1000);
        }
    }

    boolean hasRetiredTouchChildren() {
        return touchChildrenRetired;
    }

    private void updateFinalDefeatFadeWait() {
        int timer = getCustomFlag(TIMER_OFFSET) - 1;
        setCustomFlag(TIMER_OFFSET, timer);
        if (timer >= 0) {
            return;
        }
        setCustomFlag(TIMER_OFFSET, FADE_TO_LEVEL_MUSIC_FRAMES - 1);
        spawnFreeChild(() -> SongFadeTransitionInstance.toLevelMusic(resolveLevelMusicId()));
        startFinalDefeatClimbAway();
    }

    private void startFinalDefeatClimbAway() {
        finalDefeatPhase = FINAL_PHASE_CLIMB_AWAY;
        priorityBucket = 2;
        highPriority = true;
        state.xVel = 0;
        state.yVel = -0x200;
        setCustomFlag(STATE_FLAGS_OFFSET, getCustomFlag(STATE_FLAGS_OFFSET) | 0x10);
        ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.EGG_CAPSULE);
        ensureBossExplosionArtLoaded();
        spawnDefeatFragments();
    }

    private void spawnDefeatFragments() {
        var services = tryServices();
        if (services == null || services.objectManager() == null) {
            return;
        }
        for (int subtype = 0; subtype < 6; subtype++) {
            int childSubtype = subtype;
            spawnChild(() -> new MhzEndBossDefeatFragmentChild(this, childSubtype));
        }
    }

    private void updateFinalDefeatClimbAway() {
        // loc_761E8 calls MoveSprite, including its $38 gravity word.
        moveSpriteCustomGravity(0x38);
        var services = tryServices();
        if (services == null || services.camera() == null) {
            return;
        }
        int triggerY = (Short.toUnsignedInt(services.camera().getY()) + POST_BOSS_CAMERA_TRIGGER_Y_OFFSET) & 0xFFFF;
        if (Integer.compareUnsigned(triggerY, state.y & 0xFFFF) >= 0) {
            return;
        }
        startPostBossCameraScrollAndCapsule();
    }

    private void startPostBossCameraScrollAndCapsule() {
        finalDefeatPhase = FINAL_PHASE_POST_BOSS_CAMERA_SCROLL;
        setCustomFlag(STATE_FLAGS_OFFSET, getCustomFlag(STATE_FLAGS_OFFSET) | 0x20);
        var services = tryServices();
        if (services != null) {
            if (services.gameState() != null) {
                services.gameState().setCurrentBossId(0);
            }
            if (services.levelEventProvider() instanceof Sonic3kLevelEventManager manager) {
                manager.setBossFlag(false);
            }
        }
        if (services != null && services.gameState() != null) {
            // loc_761E8 sets _unkFAA8 to wait for this capsule's results. The
            // engine exposes the inverse completion semantic; discard the
            // previous act's completed-results flag before creating this owner.
            services.gameState().setEndOfLevelFlag(false);
        }
        spawnFreeChild(() -> new MhzEndBossEggCapsuleInstance(POST_BOSS_CAPSULE_X, POST_BOSS_CAPSULE_Y));
    }

    private void updatePostBossCameraScroll(PlayableEntity player) {
        var services = tryServices();
        if (services == null || services.camera() == null) {
            return;
        }
        int nextCameraX = nativeCameraX(services.camera()) + POST_BOSS_CAMERA_SCROLL_STEP;
        if (nextCameraX >= POST_BOSS_CAMERA_SCROLL_TARGET_X) {
            nextCameraX = POST_BOSS_CAMERA_SCROLL_TARGET_X;
            services.camera().setMinX((short) POST_BOSS_CAMERA_SCROLL_TARGET_X);
            services.camera().setMaxX((short) POST_BOSS_CAMERA_SCROLL_TARGET_X);
            services.camera().setFrozen(false);
            clearPostBossCameraEndpointControls(player);
            finalDefeatPhase = FINAL_PHASE_WAIT_CAPSULE_RESULTS_FLAG;
        }
        services.camera().setX((short) com.openggf.camera.NativeViewportFraming.visibleLeft(
                nextCameraX, services.camera().getWidth()));
    }

    private void clearPostBossCameraEndpointControls(PlayableEntity player) {
        if (player instanceof AbstractPlayableSprite sprite) {
            sprite.setControlLocked(false);
            sprite.setForcedInputMask(0);
        }
        var services = tryServices();
        if (services == null) {
            return;
        }
        try {
            if (services.playerQuery().nativeP2OrNull() instanceof AbstractPlayableSprite sidekick) {
                sidekick.setControlLocked(false);
            }
        } catch (RuntimeException ignored) {
            // Partial object-unit harnesses may not provide player-query services.
        }
    }

    private void updateWaitForCapsuleResultsFlag() {
        var services = tryServices();
        if (services == null || services.gameState() == null || !services.gameState().isEndOfLevelFlag()) {
            return;
        }
        startPostCapsuleEscapeSetup();
    }

    private void startPostCapsuleEscapeSetup() {
        finalDefeatPhase = FINAL_PHASE_WAIT_ROBOTNIK_SHIP_TIMER;
        setFinalHitHandoff(false);
        var services = tryServices();
        if (services != null && services.camera() != null) {
            int cameraX = nativeCameraX(services.camera());
            int cameraY = Short.toUnsignedInt(services.camera().getY());
            state.x = (cameraX - 0x40) & 0xFFFF;
            state.y = (cameraY + 0x40) & 0xFFFF;
            state.xFixed = state.x << 16;
            state.yFixed = state.y << 16;
            services.camera().setMaxXTarget((short) POST_CAPSULE_ESCAPE_CAMERA_TARGET_X);
        }
        int levelMusic = resolveLevelMusicId();
        if (levelMusic >= 0 && services != null) {
            services.playMusic(com.openggf.game.sonic3k.audio.S3kLevelMusicRestore.resolve(services, levelMusic));
        }
        lockPostCapsuleNativePlayersUp();
        setCustomFlag(TIMER_OFFSET, ROBOTNIK_SHIP_WAIT_FRAMES);
        signalShipTransitionEvent();
        setCustomFlag(STATE_FLAGS_OFFSET, getCustomFlag(STATE_FLAGS_OFFSET) & ~0x20);
        // loc_76270 (sonic3k.asm:157231-157238) gives the head the first
        // available slot. The camera worker follows the ship art request.
        spawnChild(() -> new MhzEndBossRobotnikHeadChild(this));
        ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
        if (services != null && services.camera() != null) {
            spawnChild(() -> new S3kIncLevelEndXGradualInstance(state.x, state.y));
        }
    }

    private void signalShipTransitionEvent() {
        var services = tryServices();
        if (services != null && services.zoneRuntimeState() instanceof MhzZoneRuntimeState state) {
            state.signalShipTransition();
        }
    }

    private void lockPostCapsuleNativePlayersUp() {
        var services = tryServices();
        if (services == null) {
            return;
        }
        var players = services.playerQuery();
        lockPostCapsulePlayerUp(players.mainPlayerOrNull(), false);
        lockPostCapsulePlayerUp(players.nativeP2OrNull(), true);
    }

    private void lockPostCapsulePlayerUp(PlayableEntity player, boolean nativeSidekick) {
        if (player instanceof AbstractPlayableSprite sprite) {
            // loc_76270 calls Restore_PlayerControl/2 before its separate
            // controller lock: results' object_control=$81 must not survive.
            ObjectControlState.none().applyTo(visualControlOwners.relinquish(sprite));
            // Restore_PlayerControl clears object_control ($2E), not interact
            // ($42). Keep the last capsule contact, including its rewind binding.
            // Clearing the slot here was an engine-only write that broke restore.
            sprite.clearAirForNativeControlRestore();
            sprite.setAnimationId(Sonic3kAnimationIds.WAIT);
            sprite.getAnimationManager().publishPreviousAnimationId(Sonic3kAnimationIds.WAIT.id());
            sprite.setAnimationFrameIndex(0);
            sprite.setAnimationTick(0);
            sprite.setHighPriority(true);
            CutsceneControl.lockInput(visualControlOwners.acquire(sprite));
            // loc_76270 (sonic3k.asm:157224-157228) writes $0101 to both
            // logical pad words after the player slots have already run.
            int up = AbstractPlayableSprite.INPUT_UP;
            if (nativeSidekick) {
                PlayableSpriteInternalAccess.lockController2WithScriptedLogicalInput(sprite, up, up);
            } else {
                PlayableSpriteInternalAccess.writeScriptedLogicalInput(sprite, up, false);
            }
            facePlayerTowardShip(sprite, nativeSidekick);
        }
    }

    private void facePlayerTowardShip(PlayableEntity player, boolean nativeSidekick) {
        // sub_8638A / sub_8639C (sonic3k.asm:181418-181437) always
        // face P1 toward the ship, and face P2 only with render bit 7 set.
        if (player instanceof AbstractPlayableSprite sprite
                && (!nativeSidekick || sprite.isRenderFlagOnScreen())) {
            boolean left = state.x < (sprite.getCentreX() & 0xFFFF);
            sprite.setDirection(left ? Direction.LEFT : Direction.RIGHT);
            sprite.setRenderFlips(left, sprite.getRenderVFlip());
        }
    }

    private void updateRobotnikShipTimer() {
        int timer = getCustomFlag(TIMER_OFFSET) - 1;
        setCustomFlag(TIMER_OFFSET, timer);
        if (timer < 0) {
            startRobotnikShipEscape();
        }
    }

    boolean showsDefeatedHead() {
        // The last hit starts the dash. Only at $44D0 does loc_76164 set
        // status bit 7, retiring the touch children. loc_76318 clears the
        // bit for escape (sonic3k.asm:157133-157144,157247-157257).
        return touchChildrenRetired && finalDefeatPhase < FINAL_PHASE_ROBOTNIK_SHIP_ESCAPE;
    }

    void startRobotnikShipEscape() {
        finalDefeatPhase = FINAL_PHASE_ROBOTNIK_SHIP_ESCAPE;
        setCustomFlag(STATE_FLAGS_OFFSET, getCustomFlag(STATE_FLAGS_OFFSET) & ~0x10);
        state.renderFlags |= 1;
        state.xVel = 0x400;
        state.yVel = 0;
        spawnChild(() -> new MhzEndBossRobotnikShipFlameInstance(this));
        // loc_76318 jumps to loc_67B1C even though the head already loaded
        // this art on creation (sonic3k.asm:157247-157260,136127-136131).
        var players = services().playerQuery();
        if (players != null && players.mainPlayerOrNull() instanceof AbstractPlayableSprite main
                && CharacterKey.KNUCKLES.equals(main.characterKey())) {
            EggRoboHeadArt.submit(services());
        }
    }

    private void updateRobotnikShipEscape() {
        services().playSfx(Sonic3kSfx.ROBOTNIK_SIREN.id);
        // loc_76356 (sonic3k.asm:157261-157273) faces the players before moving.
        var players = services().playerQuery();
        facePlayerTowardShip(players.mainPlayerOrNull(), false);
        facePlayerTowardShip(players.nativeP2OrNull(), true);
        moveSpriteCustomGravity(resolveRobotnikShipEscapeGravity());
        int levelRepeatOffset = mhzLevelRepeatOffset();
        var services = tryServices();
        if (services == null || services.camera() == null) {
            applyLevelRepeatOffset(levelRepeatOffset);
            return;
        }
        int cameraThresholdY = (Short.toUnsignedInt(services.camera().getY()) - 0x40) & 0xFFFF;
        if (Integer.compareUnsigned(cameraThresholdY, state.y & 0xFFFF) < 0) {
            applyLevelRepeatOffset(levelRepeatOffset);
            return;
        }
        finalDefeatPhase = FINAL_PHASE_ROBOTNIK_SHIP_CAMERA_FLAG_SET;
        setCustomFlag(STATE_FLAGS_OFFSET, getCustomFlag(STATE_FLAGS_OFFSET) | 0x20);
        // loc_76356 (sonic3k.asm:157261-157275) admits the shared native P2 lock.
        spawnFreeChild(S3kNativeP2LockInstance::forNativeSidekick);
        applyLevelRepeatOffset(levelRepeatOffset);
    }

    private void updateRobotnikShipCameraFlagSet(PlayableEntity player) {
        if (player == null) {
            return;
        }
        if (Integer.compareUnsigned(Short.toUnsignedInt(player.getCentreX()), 0x4778) < 0) {
            publishPostShipWalkoffInput(player);
            return;
        }
        finalDefeatPhase = FINAL_PHASE_PLAYER_STOPPED_FOR_WALKOFF;
        stopPlayerForWalkoff(player);
    }

    private void publishPostShipWalkoffInput(PlayableEntity player) {
        if (player instanceof AbstractPlayableSprite sprite) {
            // loc_86334 (sonic3k.asm:181382-181397) tests the whole timer word.
            // Negative values from the ship timer still hold A. Only pushing supplies its press bit.
            int timer = getCustomFlag(TIMER_OFFSET) & 0xFFFF;
            boolean jumpPress = sprite.getPushing();
            int heldMask = AbstractPlayableSprite.INPUT_RIGHT;
            if (timer != 0 || jumpPress) {
                heldMask |= AbstractPlayableSprite.INPUT_JUMP;
            }
            if (jumpPress) {
                setCustomFlag(TIMER_OFFSET, 0x1F);
            } else if (timer != 0) {
                setCustomFlag(TIMER_OFFSET, timer - 1);
            }
            PlayableSpriteInternalAccess.writeRetainedLogicalInput(
                    visualControlOwners.acquire(sprite), heldMask, jumpPress);
        }
    }

    private void stopPlayerForWalkoff(PlayableEntity player) {
        if (player instanceof AbstractPlayableSprite sprite) {
            sprite.setForcedInputMask(0);
            // loc_763C4 (sonic3k.asm:157297-157301) clears the retained word before Stop_Object.
            sprite.clearLogicalInputState();
        }
        player.setXSpeed((short) 0);
        player.setYSpeed((short) 0);
        player.setGSpeed((short) 0);
    }

    private void updatePlayerStoppedForWalkoff(PlayableEntity player) {
        if (isShipControllerSignalFlagSet()) {
            startPlayerWalkoffLaunch(player);
            return;
        }
        if (player instanceof AbstractPlayableSprite sprite) {
            visualControlOwners.acquire(sprite).setForcedInputMask(AbstractPlayableSprite.INPUT_UP);
        }
    }

    private void setFinalHitHandoff(boolean active) {
        // loc_7683E writes the same _unkFAA9 byte that loc_55686 consumes on
        // the next arena wrap. A boss-local copy never sees that acknowledgement
        // and leaves loc_768B6 waiting forever after a real killing hit.
        var services = tryServices();
        if (services != null && services.zoneRuntimeState() instanceof MhzZoneRuntimeState state) {
            state.setShipControllerSignalFlag(active);
        }
    }

    private boolean isShipControllerSignalFlagSet() {
        var services = tryServices();
        return services != null
                && services.zoneRuntimeState() instanceof MhzZoneRuntimeState state
                && state.isShipControllerSignalFlagSet();
    }

    private void startPlayerWalkoffLaunch(PlayableEntity player) {
        finalDefeatPhase = FINAL_PHASE_PLAYER_WALKOFF_LAUNCH;
        if (player == null) {
            return;
        }
        player.setXSpeed((short) 0x200);
        if (player instanceof AbstractPlayableSprite sprite) {
            // loc_763D8 (sonic3k.asm:157304-157314) writes $2020: C held and pressed.
            PlayableSpriteInternalAccess.setForcedInputMasks(visualControlOwners.acquire(sprite),
                    AbstractPlayableSprite.INPUT_JUMP, AbstractPlayableSprite.INPUT_JUMP);
        }
    }

    private void updatePlayerWalkoffLaunch(PlayableEntity player) {
        if (!(player instanceof AbstractPlayableSprite sprite)) {
            return;
        }
        // loc_76404 (sonic3k.asm:157316-157317) writes $2000 every frame: C held,
        // empty pressed byte, so Sonic_ShieldMoves sees no fresh press.
        PlayableSpriteInternalAccess.setForcedInputMasks(visualControlOwners.acquire(sprite), AbstractPlayableSprite.INPUT_JUMP, 0);
        if (player.getYSpeed() < 0) {
            return;
        }
        startPlayerGrabWait(sprite);
    }

    private void startPlayerGrabWait(AbstractPlayableSprite player) {
        finalDefeatPhase = FINAL_PHASE_PLAYER_GRAB_WAIT;
        player.setXSpeed((short) 0);
        player.setYSpeed((short) 0);
        player.setGSpeed((short) 0);
        ObjectControlState.nativeBit7FullControl().applyTo(visualControlOwners.acquire(player));
        player.setAnimationId(Sonic3kAnimationIds.HANG);
        player.setDirection(Direction.LEFT);
        setCustomFlag(TIMER_OFFSET, 0x5F);
        services().playSfx(Sonic3kSfx.GRAB.id);
        spawnFreeChild(MhzEndBossPlayerTwoCarryChild::new);
        updatePlayerGrabWait();
    }

    private void updatePlayerGrabWait() {
        int timer = getCustomFlag(TIMER_OFFSET) - 1;
        setCustomFlag(TIMER_OFFSET, timer);
        if (timer < 0) {
            setDestroyed(true);
            services().requestZoneAndAct(FINAL_TRANSITION_ZONE, FINAL_TRANSITION_ACT, true);
        }
    }

    private int resolveRobotnikShipEscapeGravity() {
        var services = tryServices();
        if (services == null || services.camera() == null) {
            return 0;
        }
        int cameraThresholdX = (nativeCameraX(services.camera()) + 0x80) & 0xFFFF;
        if (Integer.compareUnsigned(cameraThresholdX, state.x & 0xFFFF) >= 0) {
            return 0;
        }
        return -0x10;
    }

    private int mhzLevelRepeatOffset() {
        var services = tryServices();
        if (services == null || !(services.zoneRuntimeState() instanceof MhzZoneRuntimeState state)) {
            return 0;
        }
        return state.levelRepeatOffset();
    }

    private void applyLevelRepeatOffset(int levelRepeatOffset) {
        if (levelRepeatOffset == 0) {
            return;
        }
        state.x = (state.x - levelRepeatOffset) & 0xFFFF;
        // sub.w changes x_pos only; its fractional word survives the wrap.
        state.xFixed = (state.x << 16) | (state.xFixed & 0xFFFF);
    }

    private void moveSpriteCustomGravity(int gravity) {
        state.xFixed += state.xVel << 8;
        state.x = state.xFixed >> 16;
        int previousYVelocity = state.yVel;
        state.yVel += gravity;
        state.yFixed += previousYVelocity << 8;
        state.y = state.yFixed >> 16;
    }

    private int resolveLevelMusicId() {
        try {
            return services().getCurrentLevelMusicId();
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private void signalEndBossWalkoffPrepEvent() {
        var services = tryServices();
        if (services != null && services.zoneRuntimeState() instanceof MhzZoneRuntimeState state) {
            state.signalEndBossWalkoffPrep();
        }
    }

    /**
     * ROM: {@code lea Pal_MHZEndBoss(pc),a1 / jsr PalLoad_Line1} during
     * {@code Obj_MHZEndBoss} setup (sonic3k.asm:156981-156982). S&K-side ROM
     * offset 0x0769D4 verified by RomOffsetFinder search-rom.
     */
    private void loadBossPalette() {
        if (paletteLoaded) {
            return;
        }
        try {
            byte[] line = services().rom().readBytes(Sonic3kConstants.PAL_MHZ_END_BOSS_ADDR, 32);
            S3kPaletteWriteSupport.applyLine(
                    services().paletteOwnershipRegistryOrNull(),
                    services().currentLevel(),
                    services().graphicsManager(),
                    S3kPaletteOwners.MHZ_END_BOSS,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    1,
                    line);
            paletteLoaded = true;
        } catch (Exception ignored) {
            // Palette loading is best-effort for partial object-unit harnesses.
        }
    }

    @Override
    public void onPlayerAttack(PlayableEntity player, com.openggf.level.objects.TouchResponseResult result) {
        if (!collisionEnabled || state.defeated) {
            return;
        }
        // Touch_Enemy.checkhurtenemy (sonic3k.asm:20945-20958) changes only
        // the struck slot. The routine dispatch can overwrite this body hit
        // before sub_76782 decides whether to start a flash or clear the proxy.
        state.hitCount = (state.hitCount - 1) & 0xFF;
        collisionEnabled = false;
        lastHitPlayer = player;
    }

    private void startMhzHitFlash() {
        state.invulnerabilityTimer = 0x20;
        state.invulnerable = true;
        collisionEnabled = false;
        if (hitProxy != null) {
            hitProxy.disableCollision();
        }
        services().playSfx(getBossHitSfxId());
        // loc_767E4 belongs to the post-dispatch damage tail, not contact.
        if (lastHitPlayer != null) {
            lastHitPlayer.setXSpeed((short) 0);
        }
    }

    @Override
    protected int getCollisionSizeIndex() {
        return COLLISION_SIZE;
    }

    @Override
    protected boolean usesDefeatSequencer() {
        return false;
    }

    @Override
    protected boolean usesBaseHitHandler() {
        return false;
    }

    private void updateMhzHitFlash() {
        // sub_76782 (sonic3k.asm:157639-157650) consumes a cleared proxy
        // even while $20 is nonzero, provided the parent's byte is active.
        // Routine 0 can restore that byte without restoring the proxy's byte.
        if (collisionEnabled) {
            if (hitProxy == null || hitProxy.getCollisionFlags() != 0) {
                return;
            }
            state.hitCount = (state.hitCount - 1) & 0xFF;
            lastHitPlayer = hitProxy.getLastHitPlayer();
        }
        // loc_767A0 observes the post-dispatch arena bit, not its value at touch.
        if ((getCustomFlag(STATE_FLAGS_OFFSET) & FLAG_ARENA_PASS) == 0 && (byte) state.hitCount <= 1) {
            state.hitCount = 2;
        }
        // loc_767B0 clears collision only when beginning a new flash. An
        // already-flashing, reinitialized parent keeps its active byte.
        if (state.invulnerabilityTimer == 0) {
            startMhzHitFlash();
        }
        // ROM loc_767E8: btst #0,$20(a0) reads the countdown BEFORE it is decremented below.
        // Bit0 clear (even) selects the white/flash row; bit0 set (odd) selects the real-color
        // row, so the final write (at $20==1, odd) restores real colors as $20 underflows to 0.
        int flashSet = (state.invulnerabilityTimer & 1) == 0 ? 1 : 0;
        S3kPaletteWriteSupport.applyColors(
                services().paletteOwnershipRegistryOrNull(),
                services().currentLevel(),
                services().graphicsManager(),
                S3kPaletteOwners.MHZ_END_BOSS,
                S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                1,
                HIT_FLASH_COLOR_INDICES,
                HIT_FLASH_WORDS[flashSet]);
        state.invulnerabilityTimer--;
        if (state.invulnerabilityTimer <= 0) {
            state.invulnerable = false;
            if (state.hitCount == 1) {
                // loc_767F6 selects loc_76822 at HP1 after all $20 flash ticks;
                // the native counter stays1, rather than consuming a ninth hit.
                state.defeated = true;
                beginDefeat();
            } else {
                collisionEnabled = true;
                if (hitProxy != null) {
                    hitProxy.restoreCollision();
                }
            }
        }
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
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!cameraRangePassed) return;
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
        if (renderer == null) {
            return;
        }
        renderer.drawFrameIndex(SHIP_MAPPING_FRAME, state.x, state.y,
                (state.renderFlags & 1) != 0, false);
    }

    @Override
    public int getPriorityBucket() {
        return priorityBucket;
    }

    @Override
    public int getOnScreenHalfWidth() {
        return SHIP_RENDER_HALF_WIDTH;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return SHIP_RENDER_HALF_HEIGHT;
    }

    @Override
    public boolean isHighPriority() {
        return highPriority;
    }

    private static final class MhzEndBossWalkoffPrepChild extends AbstractObjectInstance
            implements RewindRecreatable {
        // Player-only native control tail; directing must not advance this controller's
        // routine, timers, world flags, camera or level transition.
        private final PlayerControlOwners visualControlOwners = new PlayerControlOwners();

        @Override
        public void releasePlayersForVisualDirection() {
            for (var player : visualControlOwners.players()) {
                player.setControlLocked(false);
                player.clearForcedInputMask();
                player.clearLogicalInputState();
            }
            visualControlOwners.clear();
        }

        private static final int WALKOFF_PREP_X = 0x4600;

        private MhzEndBossInstance parent;
        private boolean forcingWalkoff;
        private boolean handoffAcknowledged;

        private MhzEndBossWalkoffPrepChild(MhzEndBossInstance parent) {
            super(new ObjectSpawn(0, 0, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0),
                    "MHZEndBossWalkoffPrep");
            this.parent = parent;
        }

        @Override
        public MhzEndBossWalkoffPrepChild recreateForRewind(RewindRecreateContext ctx) {
            return new MhzEndBossWalkoffPrepChild(
                    RewindRecreateObjectLinks.nearestLiveObject(ctx, MhzEndBossInstance.class));
        }

        @Override
        public int getX() {
            return 0;
        }

        @Override
        public int getY() {
            return 0;
        }

        @Override
        public boolean isPersistent() {
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (parent.isShipControllerSignalFlagSet() || !(player instanceof AbstractPlayableSprite sprite)) {
                return;
            }
            if (!handoffAcknowledged) {
                handoffAcknowledged = true;
                parent.spawnFreeChild(S3kNativeP2LockInstance::forNativeSidekick); // loc_768B6 -> loc_863C0
            }
            if (!forcingWalkoff) {
                sprite.setDirection(Direction.RIGHT);
                // loc_768D2 clears only the status bit. The native radii,
                // animation and centre survive the airborne approach
                // (sonic3k.asm:157755-157764).
                sprite.clearRollingFlagPreserveRadii();
                if (sprite.getAir()) return;
                // loc_768D2 (sonic3k.asm:157755-157764) retains Ctrl_1_logical on acquisition.
                CutsceneControl.takingInput(sprite);
                PlayableSpriteInternalAccess.lockControllerCopy(visualControlOwners.acquire(sprite));
                parent.signalEndBossWalkoffPrepEvent();
                forcingWalkoff = true;
                return; // loc_768D2 installs loc_768FE; forced RIGHT begins next dispatch.
            }
            if (Integer.compareUnsigned(Short.toUnsignedInt(sprite.getCentreX()), WALKOFF_PREP_X) < 0) {
                visualControlOwners.acquire(sprite).setForcedInputMask(AbstractPlayableSprite.INPUT_RIGHT);
                return;
            }
            NativePositionOps.writeXPosPreserveSubpixel(sprite, WALKOFF_PREP_X);
            sprite.setXSpeed((short) 0);
            sprite.setYSpeed((short) 0);
            sprite.setGSpeed((short) 0);
            sprite.setForcedInputMask(0);
            // loc_76912 (sonic3k.asm:157780-157784) clears Ctrl_1_logical after stopping.
            sprite.clearLogicalInputState();
            setDestroyed(true);
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            // Invisible controller for ROM loc_768B6/loc_768FE.
        }
    }

    private static final class MhzEndBossPlayerTwoCarryChild extends AbstractObjectInstance
            implements ZeroArgRewindRecreatable {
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

        private boolean initialized;

        private MhzEndBossPlayerTwoCarryChild() {
            super(new ObjectSpawn(0, 0, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0),
                    "MHZEndBossP2Carry");
        }

        @Override
        public int getX() {
            return 0;
        }

        @Override
        public int getY() {
            return 0;
        }

        @Override
        public boolean isPersistent() {
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!(services().playerQuery().nativeP2OrNull() instanceof AbstractPlayableSprite sidekick)) {
                return;
            }
            if (!initialized) {
                initialized = true;
                ObjectControlState.nativeBit7FullControl().applyTo(visualControlOwners.acquire(sidekick));
                sidekick.setAnimationId(Sonic3kAnimationIds.FLY);
                sidekick.setDirection(Direction.RIGHT);
                return;
            }
            NativePositionOps.addXPosPreserveSubpixel(sidekick, 1);
            NativePositionOps.addYPosPreserveSubpixel(sidekick, -1);
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            // Invisible controller for ROM loc_7646E/loc_76492.
        }
    }

    @Override
    public boolean playingDefeat() {
        return state.defeated && finalDefeatPhase < FINAL_PHASE_WAIT_CAPSULE_RESULTS_FLAG;
    }
}
