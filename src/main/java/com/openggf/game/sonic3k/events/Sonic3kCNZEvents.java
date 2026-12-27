package com.openggf.game.sonic3k.events;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.sonic3k.audio.S3kLevelMusicRestore;

import com.openggf.camera.Camera;
import com.openggf.game.GameModule;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.mutation.LayoutMutationContext;
import com.openggf.game.mutation.LevelMutationSurface;
import com.openggf.game.mutation.MutationEffects;
import com.openggf.game.save.SaveReason;
import com.openggf.game.save.SessionSaveRequests;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.Sonic3kLevelTitlePlcService;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.CnzMinibossScrollControlInstance;
import com.openggf.game.sonic3k.objects.CnzTeleporterInstance;
import com.openggf.game.sonic3k.objects.CnzEggCapsuleInstance;
import com.openggf.game.sonic3k.objects.S3kIncLevelEndXGradualInstance;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.game.sonic3k.objects.S3kSignpostInstance;
import com.openggf.level.Block;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.level.SeamlessLevelTransitionRequest;
import com.openggf.game.RuntimeArtAdmissionPolicy;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.Sprite;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

import java.io.IOException;
import java.util.Arrays;
import java.util.logging.Logger;

/**
 * CNZ (Carnival Night Zone) dynamic level events.
 *
 * <p>This class models the ROM-shaped CNZ act-state split needed for the
 * current bring-up:
 * <ul>
 *   <li>Act 1 miniboss entry and post-boss handoff</li>
 *   <li>Act 1 seamless reload request</li>
 *   <li>Act 2 Knuckles teleporter route markers</li>
 * </ul>
 */
public class Sonic3kCNZEvents extends Sonic3kZoneEvents {
    private static final Logger LOG = Logger.getLogger(Sonic3kCNZEvents.class.getName());

    /** CNZ1_BackgroundEvent stage 0. */
    public static final int BG_NORMAL = 0x00;
    /** CNZ1_BackgroundEvent stage 4. */
    public static final int BG_BOSS_START = 0x04;
    /** CNZ1_BackgroundEvent stage 8. */
    public static final int BG_BOSS = 0x08;
    /** CNZ1_BackgroundEvent stage 12. */
    public static final int BG_AFTER_BOSS = 0x0C;
    /** CNZ1_BackgroundEvent stage 16. */
    public static final int BG_FG_REFRESH = 0x10;
    /** CNZ1_BackgroundEvent stage 20. */
    public static final int BG_FG_REFRESH_2 = 0x14;
    /** CNZ1_BackgroundEvent stage 24. */
    public static final int BG_DO_TRANSITION = 0x18;

    /**
     * BG-layout Y that {@code CNZ1BGE_Boss} fills Plane B from when looping the boss-room
     * background ({@code move.w #$200,d1} at docs/skdisasm/sonic3k.asm:107550). The looping
     * carnival tunnel band starts here; the room floor sits below it.
     */
    public static final int CNZ_BOSS_BG_LOOP_BAND_BASE_Y = 0x200;

    /** CNZ2_ScreenEvent stage 0. */
    public static final int FG_ACT2_ENTRY = 0x00;
    /** CNZ2_ScreenEvent stage 4. */
    public static final int FG_ACT2_KNUCKLES_ROUTE = 0x04;
    /** CNZ2_ScreenEvent stage 8. */
    public static final int FG_ACT2_NORMAL = 0x08;

    /**
     * Camera X threshold that arms the miniboss arena gate.
     *
     * <p>ROM: {@code Obj_CNZMiniboss} (sonic3k.asm:144894) reads
     * {@code move.w #$31E0,d0} then {@code cmp.w (Camera_X_pos).w,d0} and
     * branches to {@code loc_6D9A8} when the camera reaches the threshold.
     * The ROM value is exposed through {@link Sonic3kConstants#CNZ_MINIBOSS_ARENA_MIN_X}
     * and reused below for the {@code Camera_min_X_pos} clamp so the arena lock
     * lines up with the same coordinate the ROM uses.
     *
     * <p>The arming threshold is held a little earlier than the arena clamp so
     * the scroll handler can observe {@link BossBackgroundMode#ACT1_MINIBOSS_PATH}
     * during the approach window that drives the early refresh phase the
     * {@code SwScrlCnz} boss scroll path covers.
     */
    private static final int MINIBOSS_EARLY_TUNNEL_X_THRESHOLD = 0x3000;
    /*
     * ROM loc_6D9A8 writes #2*60 into the wait object (sonic3k.asm:144900-144910).
     * This event handler arms and ticks the engine-side mirror in the same update,
     * so the stored value is one larger to leave the first visible release frame
     * aligned with Obj_CNZMinibossGo installing Obj_CNZMinibossStart.
     */
    private static final int MINIBOSS_START_RELEASE_DELAY = (2 * 60) + 1;
    private static final int MINIBOSS_LOWER_ROUTE_Y_THRESHOLD = 0x054C;
    private static final int MINIBOSS_LOWER_ROUTE_Y_REMAP = 0x0700;
    private static final int MINIBOSS_BOSS_BG_SCROLL_THRESHOLD = 0x01E0;
    private static final int POST_BOSS_END_SIGN_X = 0x32C0;
    private static final int KNUCKLES_ROUTE_MIN_X = 0x4750;
    private static final int KNUCKLES_ROUTE_MAX_X = 0x48E0;
    private static final int ACT2_BOSS_ARENA_Y_START_EXIT_X = 0x0940;
    private static final int ACT2_Y_START_SKIP_X = 0x4600;
    private static final int ACT2_OLD_BOSS_ARENA_MIN_Y = 0x0580;
    private static final int ARENA_CHUNK_CELL_SIZE = 0x20;
    private static final int CHUNK_PIXEL_SIZE = 0x10;
    private static final int POST_BOSS_COPY_SOURCE_LAYER = 1;
    private static final int POST_BOSS_COPY_DEST_LAYER = 0;
    private static final int POST_BOSS_COPY_SOURCE_X = 0x0200 / 0x80;
    private static final int POST_BOSS_COPY_SOURCE_Y = 0x0180 / 0x80;
    private static final int POST_BOSS_COPY_DEST_X = 0x3180 / 0x80;
    private static final int POST_BOSS_COPY_DEST_Y = 0x0280 / 0x80;
    private static final int POST_BOSS_COPY_COLUMNS = 5;
    private static final int POST_BOSS_COPY_ROWS = 6;
    private static final int POST_BOSS_REFRESH_INITIAL_ROWCOUNT = 0x0F;
    private static final int POST_BOSS_REFRESH_FRAME_ENTRY_REMAINDER = POST_BOSS_REFRESH_INITIAL_ROWCOUNT;
    private static final int POST_BOSS_VERTICAL_REMAP = 0x01C0;

    /**
     * Saved {@code Camera_max_X_pos} captured when the arena lock fires.
     *
     * <p>ROM: {@code loc_6D9A8} (sonic3k.asm:144901) writes
     * {@code Camera_max_X_pos} into {@code Camera_stored_max_X_pos}; we mirror
     * that here so the falling-edge release can restore the natural camera
     * extent when {@link CnzMinibossInstance#onEndGo} clears
     * {@link #bossFlag}.
     */
    private short cameraStoredMaxXPos;
    private short cameraStoredMinXPos;
    private short cameraStoredMinYPos;
    private short cameraStoredMaxYPos;
    private boolean cameraClampsActive;
    private boolean bossFlagPrev;
    private boolean sidekickBoundsPublishAfterCameraEasing;

    /**
     * CNZ-local foreground routine mirror.
     *
     * <p>The ROM keeps separate FG/BG routines. CNZ stores the FG routine
     * locally so the event manager and runtime state can expose it without
     * relying on the base class counters.
     */
    private int fgRoutine;

    /**
     * CNZ-local background routine mirror.
     *
     * <p>This tracks the Act 1 boss chain and the later seamless reload gate.
     */
    private int bgRoutine;

    /** ROM: Events_fg_5. */
    private boolean eventsFg5;

    /**
     * Published deform phase source later consumed by AnimateTiles_CNZ.
     */
    private int deformPhaseBgX;

    /**
     * Published stabilized BG camera X copy.
     */
    private int publishedBgCameraX;

    /**
     * ROM-shaped boss scroll offset and velocity values.
     */
    private int bossScrollOffsetY;
    private int bossScrollVelocityY;
    private boolean minibossArenaLocked;
    private int minibossStartReleaseTimer;
    private boolean minibossStartReleased;
    private boolean minibossScrollControlSpawned;
    private boolean minibossLowerRouteRemapped;
    private boolean minibossDefeatSignalForScrollControl;

    /** Suppresses wall-grab interactions during the miniboss path. */
    private boolean wallGrabSuppressed;

    /** Latest requested water target. */
    private int waterTargetY;

    /** Bridge flag for the Act 1 water button helper. */
    private boolean waterButtonArmed;

    /**
     * Timed screen-shake countdown.
     *
     * <p>ROM: {@code Screen_shake_flag} written {@code #$14} by the CNZ cutscene
     * button ({@code loc_65C78}) and the vacuum-tube button ({@code loc_65CAC}).
     * Positive values drive the timed {@code ShakeScreen_Setup} countdown that
     * indexes {@link #SCREEN_SHAKE_ARRAY}. Mirrors the AIZ implementation so the
     * shake routes through the shared {@code ParallaxManager} -> {@code Camera}
     * shake plumbing and the CNZ scroll handler.
     */
    private int screenShakeTimer;
    private int screenShakeOffsetY;
    private int screenShakeAppliedOffsetY;

    /** Boss ownership mirror used by later slices. */
    private boolean bossFlag;

    /** True once the Knuckles-only Act 2 teleporter route is active. */
    private boolean knucklesTeleporterRouteActive;

    /** True once the teleporter beam child has spawned. */
    private boolean teleporterBeamSpawned;

    /** True once the seamless Act 1 -> Act 2 reload has been requested. */
    private boolean act2TransitionRequested;
    private int pendingZoneActWord;
    private int transitionWorldOffsetX;
    private int transitionWorldOffsetY;

    /** Teleporter route clamp values mirrored for tests. */
    private int cameraMinXClamp;
    private int cameraMaxXClamp;

    /**
     * Last pending arena chunk coordinates. Slice 0 intentionally exposes a
     * single pending request instead of a queue.
     */
    private int arenaChunkWorldX;
    private int arenaChunkWorldY;
    private boolean arenaChunkDestructionQueued;
    private int lastArenaChunkClearX;
    private int lastArenaChunkClearY;
    private static final int ARENA_CLEAR_HISTORY_SIZE = 8;
    private final int[] arenaClearHistoryX = new int[ARENA_CLEAR_HISTORY_SIZE];
    private final int[] arenaClearHistoryY = new int[ARENA_CLEAR_HISTORY_SIZE];
    private final int[] arenaClearHistoryFrame = new int[ARENA_CLEAR_HISTORY_SIZE];
    private int arenaClearHistoryCursor;
    private int arenaClearHistoryCount;
    private int postBossFgRefreshRowsRemaining;
    private int postBossFgRefresh2RowsRemaining;
    private boolean postBossForegroundVisualCopied;
    /** Events_bg+$04, the height of consecutive fully cleared rows in pixels. */
    private int destroyedArenaRows;

    /** Current boss background scroll mode. */
    private BossBackgroundMode bossBackgroundMode = BossBackgroundMode.NORMAL;

    /**
     * Background scroll modes used by CNZ.
     */
    public enum BossBackgroundMode {
        NORMAL,
        ACT1_MINIBOSS_PATH,
        ACT1_POST_BOSS,
        ACT2_KNUCKLES_TELEPORTER
    }

    @Override
    public void init(int act) {
        super.init(act);
        fgRoutine = 0;
        bgRoutine = 0;
        eventsFg5 = false;
        deformPhaseBgX = 0;
        publishedBgCameraX = 0;
        bossScrollOffsetY = 0;
        bossScrollVelocityY = 0;
        minibossArenaLocked = false;
        minibossStartReleaseTimer = 0;
        minibossStartReleased = false;
        minibossScrollControlSpawned = false;
        minibossLowerRouteRemapped = false;
        minibossDefeatSignalForScrollControl = false;
        wallGrabSuppressed = false;
        waterTargetY = 0;
        waterButtonArmed = false;
        screenShakeTimer = 0;
        screenShakeOffsetY = 0;
        screenShakeAppliedOffsetY = 0;
        bossFlag = false;
        bossFlagPrev = false;
        cameraStoredMaxXPos = 0;
        cameraStoredMinXPos = 0;
        cameraStoredMinYPos = 0;
        cameraStoredMaxYPos = 0;
        sidekickBoundsPublishAfterCameraEasing = false;
        cameraClampsActive = false;
        knucklesTeleporterRouteActive = false;
        teleporterBeamSpawned = false;
        act2TransitionRequested = false;
        pendingZoneActWord = 0;
        transitionWorldOffsetX = 0;
        transitionWorldOffsetY = 0;
        cameraMinXClamp = 0;
        cameraMaxXClamp = 0;
        arenaChunkWorldX = 0;
        arenaChunkWorldY = 0;
        arenaChunkDestructionQueued = false;
        lastArenaChunkClearX = 0;
        lastArenaChunkClearY = 0;
        Arrays.fill(arenaClearHistoryX, 0);
        Arrays.fill(arenaClearHistoryY, 0);
        Arrays.fill(arenaClearHistoryFrame, -1);
        arenaClearHistoryCursor = 0;
        arenaClearHistoryCount = 0;
        postBossFgRefreshRowsRemaining = -1;
        postBossFgRefresh2RowsRemaining = -1;
        postBossForegroundVisualCopied = false;
        destroyedArenaRows = 0;
        bossBackgroundMode = BossBackgroundMode.NORMAL;
        // NOTE: the solo-Sonic carry-in Tails is NOT spawned here. init() runs in
        // the engine's initLevelEvents load step, which is immediately followed by
        // the spawnSidekicks step whose first action is
        // SpriteManager.removeTemporarySidekicks() — that would delete the carrier
        // before the first gameplay frame. The carrier is instead spawned from
        // Sonic3kLevelEventManager.applyZonePlayerState() (the ROM
        // SpawnLevelMainSprites loc_68D8 location, which runs AFTER sidekick
        // placement). See spawnSoloLeaderCarryInTailsIfNeeded().
    }

    /** Native loc_68D8 participant installation, after configured sidekick placement. */
    public void spawnSoloLeaderCarryInTailsIfNeeded(int act) {
        com.openggf.game.sonic3k.sidekick.Sonic3kIntroCarryParticipants.installIfNeeded(
                module(), playerCharacter(), com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_CNZ, act);
    }

    /**
     * ROM: {@code ScreenShakeArray} — signed byte Y offsets indexed by the
     * {@code Screen_shake_flag} countdown. Amplitude tapers from ±5 down to ±1
     * as the timer runs out. Shared with the AIZ timed-shake pattern.
     */
    private static final int[] SCREEN_SHAKE_ARRAY = {
            1, -1, 1, -1, 2, -2, 2, -2, 3, -3, 3, -3, 4, -4, 4, -4, 5, -5, 5, -5
    };

    @Override
    public void update(int act, int frameCounter) {
        // LevelLoop runs ScreenEvents after Process_Sprites. CNZ2_ScreenEvent
        // consumes the offset produced by the preceding background event;
        // ShakeScreen_Setup then publishes the sample for the next frame.
        screenShakeAppliedOffsetY = screenShakeOffsetY;
        tickScreenShake();
        if (act == 0) {
            updateAct1Bg(frameCounter);
            updateMinibossStartRelease();
        } else {
            updateAct2Fg();
        }
        // Retain the boss flag history in the rewind sidecar. The arena bounds
        // and Disable_wall_grab remain in force through the end sign.
        bossFlagPrev = bossFlag;
    }

    private void updateAct1Bg(int frameCounter) {
        processQueuedArenaChunkDestruction(frameCounter);
        switch (bgRoutine) {
            case BG_BOSS_START -> handleBossScrollStartStage();
            case BG_BOSS -> handleAct1Entry();
            case BG_AFTER_BOSS -> handleAfterBossStage();
            case BG_FG_REFRESH -> advanceRefreshStageToSecondPass();
            case BG_FG_REFRESH_2 -> advanceRefreshStageToTransitionGate();
            case BG_DO_TRANSITION -> handleSeamlessReloadStage();
            default -> handleAct1Entry();
        }
    }

    private void handleBossScrollStartStage() {
        int bossBgY = (camera().getY() & 0xFFFF) - 0x0100 + bossScrollOffsetY;
        if (bossBgY >= MINIBOSS_BOSS_BG_SCROLL_THRESHOLD) {
            bgRoutine = BG_BOSS;
        }
        handleAct1Entry();
    }

    /**
     * Handles the normal Act 1 entry path and the miniboss threshold gate.
     *
     * <p>Parity note: in the ROM the arena setup runs from inside
     * {@code Obj_CNZMiniboss} (sonic3k.asm:144893), so it only fires if that
     * object is live in the active window. Tests and debug teleports that
     * drop the camera strictly past the arena's far wall
     * ({@link Sonic3kConstants#CNZ_MINIBOSS_ARENA_MAX_X}) would normally not
     * reach that object — mirror the ROM by short-circuiting straight to the
     * post-boss mode instead of tripping the one-shot arena clamp for a
     * player that was never gated through the entry window.
     */
    private void handleAct1Entry() {
        switch (bossBackgroundMode) {
            case NORMAL -> {
                int camX = NativeViewportFraming.nativeX(camera());
                if (camX > Sonic3kConstants.CNZ_MINIBOSS_ARENA_MAX_X) {
                    // Camera already past the arena's right wall — the
                    // miniboss object would not be live here. Skip the
                    // arena lock and hand off to post-boss mode.
                    bossBackgroundMode = BossBackgroundMode.ACT1_POST_BOSS;
                    bgRoutine = BG_AFTER_BOSS;
                } else if (camX >= MINIBOSS_EARLY_TUNNEL_X_THRESHOLD) {
                    enterMinibossTunnelApproach();
                }
            }
            case ACT1_MINIBOSS_PATH -> {
                if (eventsFg5) {
                    enterPostBossForegroundRefresh();
                    LOG.info("CNZ: post-boss handoff entered");
                }
            }
            case ACT1_POST_BOSS -> handleAfterBossStage();
            case ACT2_KNUCKLES_TELEPORTER -> updateAct2Fg();
        }
    }

    private void enterMinibossTunnelApproach() {
        remapLowerRouteIntoBossTunnel(camera());
        camera().setMinY((short) Sonic3kConstants.CNZ_MINIBOSS_ARENA_MIN_Y);
        // CNZ1BGE_Normal sets Disable_wall_grab at the tunnel before the
        // separate miniboss camera lock (sonic3k.asm:107503-107523).
        wallGrabSuppressed = true;
        installMinibossPalette();
        invalidateMinibossArenaTilemaps();
        bossBackgroundMode = BossBackgroundMode.ACT1_MINIBOSS_PATH;
        bgRoutine = BG_BOSS_START;
        LOG.info("CNZ: camera reached miniboss tunnel approach threshold");
    }

    /**
     * Executes {@code Obj_CNZMiniboss}'s camera-threshold branch from the
     * placed object's Process_Sprites slot.
     *
     * <p>ROM writes {@code Camera_min_X_pos} after both playable slots have
     * already run ({@code sonic3k.asm:144888-144905}), so Player 2 consumes
     * the new left boundary on the following frame.
     */
    public void enterMinibossArenaFromObjectSlot() {
        int cameraX = NativeViewportFraming.nativeX(camera()) & 0xFFFF;
        if (minibossArenaLocked
                || cameraX < Sonic3kConstants.CNZ_MINIBOSS_ARENA_MIN_X) {
            return;
        }
        enterMinibossArena();
    }

    /**
     * ROM: {@code loc_6D9A8} (sonic3k.asm:144900) — arena setup invoked
     * when {@code Obj_CNZMiniboss}'s outer gate succeeds.
     *
     * <p>Mirrors the ROM sequence: stash {@code Camera_max_X_pos}, clamp the
     * camera to the arena rectangle, fade the music, set
     * {@code Boss_flag}, suppress wall-grab, load PLC {@code 0x5D}, and
     * install {@code Pal_CNZMiniboss} into palette line 1.
     */
    private void enterMinibossArena() {
        if (minibossArenaLocked) {
            return;
        }
        Camera camera = camera();
        remapLowerRouteIntoBossTunnel(camera);
        cameraStoredMaxXPos = camera.getMaxX();
        cameraStoredMinXPos = camera.getMinX();
        cameraStoredMinYPos = camera.getMinY();
        cameraStoredMaxYPos = camera.getMaxY();
        cameraClampsActive = true;

        camera.setMinX((short) Sonic3kConstants.CNZ_MINIBOSS_ARENA_MIN_X);
        camera.setMaxX((short) Sonic3kConstants.CNZ_MINIBOSS_ARENA_MAX_X);
        NativeViewportFraming.frameArena(camera);
        camera.setMinY((short) Sonic3kConstants.CNZ_MINIBOSS_ARENA_MIN_Y);
        camera.setMaxY((short) Sonic3kConstants.CNZ_MINIBOSS_ARENA_MAX_Y);
        camera.setMaxYTarget((short) Sonic3kConstants.CNZ_MINIBOSS_ARENA_MAX_Y);

        bossBackgroundMode = BossBackgroundMode.ACT1_MINIBOSS_PATH;
        bgRoutine = BG_BOSS_START;
        wallGrabSuppressed = true;
        // Obj_CNZMiniboss (sonic3k.asm:144893-144917) fades the music and
        // locks the arena here. The two-second wait belongs to the fight.
        bossFlag = true;
        if (gameState() != null) gameState().setHostedBossArena(true);
        bossFlagPrev = true;
        minibossArenaLocked = true;
        minibossStartReleased = false;
        minibossStartReleaseTimer = MINIBOSS_START_RELEASE_DELAY;
        minibossScrollControlSpawned = false;

        // Mirror the music fade through the engine's helper. The miniboss
        // theme starts from updateMinibossStartRelease after the ROM wait.
        if (audio() != null) {
            audio().fadeOutMusic();
        }
        // Miniboss audio handoff is now handled by updateMinibossStartRelease.
        // (Sonic3kMusic.MINIBOSS) once the boss music handoff lands; the
        // fade-out above already mirrors sonic3k.asm:144906. Workstream D
        // shipped the boss without this fade-in by design (out of scope for
        // D — see the workstream-D entries in CHANGELOG.md and the
        // post-D baseline doc at docs/architecture/validation/s3k-zones/cnz-post-workstream-d.md).

        // ROM sonic3k.asm:144909 — `moveq #$5D,d0; jsr Load_PLC`.
        applyPlc(Sonic3kConstants.PLC_CNZ_MINIBOSS);
        invalidateMinibossArenaTilemaps();

        // ROM sonic3k.asm:144911-144912 — `lea Pal_CNZMiniboss(pc),a1; jmp
        // (PalLoad_Line1).l`. PalLoad_Line1 writes one VDP palette line
        // (32 bytes) into line 1.
        installMinibossPalette();

        LOG.info("CNZ: camera reached miniboss threshold; arena lock + Boss_flag set");
    }

    private void updateMinibossStartRelease() {
        if (!minibossArenaLocked || minibossStartReleased) {
            return;
        }
        if (minibossStartReleaseTimer > 0) {
            minibossStartReleaseTimer--;
        }
        if (minibossStartReleaseTimer > 0) {
            return;
        }

        minibossStartReleased = true;
    }

    /** Obj_CNZMinibossGo allocates the worker in the boss's own dispatch
     * (sonic3k.asm:144920-144930). A lower free slot waits until the next pass. */
    public void startMinibossScroll() {
        if (minibossScrollControlSpawned) {
            return;
        }
        minibossScrollControlSpawned = true;
        if (audio() != null) {
            audio().playMusic(Sonic3kMusic.MINIBOSS_S3.id);
        }
        ObjectSpawn spawn = new ObjectSpawn(
                Sonic3kConstants.CNZ_MINIBOSS_ARENA_MIN_X,
                Sonic3kConstants.CNZ_MINIBOSS_ARENA_MAX_Y,
                0, 0, 0, false, 0);
        spawnObject(() -> new CnzMinibossScrollControlInstance(spawn));
    }

    /**
     * ROM: {@code CNZ1BGE_Normal} subtracts {@code $700} from both players and
     * the foreground camera when the boss gate is reached from the lower route
     * ({@code Camera_Y_pos >= $54C}). This maps the lower-path coordinates into
     * the vertically scrolling boss tunnel before the arena Y clamps are set.
     */
    private void remapLowerRouteIntoBossTunnel(Camera camera) {
        if (minibossLowerRouteRemapped) {
            return;
        }
        if ((camera.getY() & 0xFFFF) < MINIBOSS_LOWER_ROUTE_Y_THRESHOLD) {
            return;
        }

        for (Sprite sprite : spriteManager().getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite playable) {
                playable.setCentreYPreserveSubpixel(
                        (short) (playable.getCentreY() - MINIBOSS_LOWER_ROUTE_Y_REMAP));
            }
        }
        camera.setY((short) (camera.getY() - MINIBOSS_LOWER_ROUTE_Y_REMAP));
        minibossLowerRouteRemapped = true;
    }

    private void installMinibossPalette() {
        try {
            byte[] line = rom().readBytes(Sonic3kConstants.PAL_CNZ_MINIBOSS_ADDR, 32);
            Level level = levelManager() != null ? levelManager().getCurrentLevel() : null;
            if (level == null) {
                return;
            }
            S3kPaletteWriteSupport.applyLine(
                    paletteRegistryOrNull(),
                    level,
                    graphics(),
                    S3kPaletteOwners.CNZ_MINIBOSS,
                    S3kPaletteOwners.PRIORITY_ZONE_EVENT,
                    1,
                    line);
        } catch (Exception e) {
            LOG.warning("CNZ: failed to install Pal_CNZMiniboss: " + e.getMessage());
        }
    }

    /**
     * Falling-edge release of the arena camera lock.
     *
     * <p>ROM: the post-boss path restores the natural camera extents after
     * {@code Obj_CNZMinibossEnd} completes. The engine snapshots the prior
     * clamp values in {@link #enterMinibossArena()} and restores them here
     * once the boss object clears {@link #bossFlag} via
     * {@code CnzMinibossInstance.onEndGo}.
     */
    private void releaseArenaCameraClamps() {
        if (!cameraClampsActive) {
            return;
        }
        Camera camera = camera();
        camera.setMinX(cameraStoredMinXPos);
        camera.setMaxX(cameraStoredMaxXPos);
        camera.setMinY(cameraStoredMinYPos);
        camera.setMaxY(cameraStoredMaxYPos);
        camera.setMaxYTarget(cameraStoredMaxYPos);
        cameraClampsActive = false;
    }

    /**
     * ROM: CNZ1BGE_AfterBoss.
     *
     * <p>The first Events_fg_5 enters the refresh chain and immediately falls
     * through into {@code CNZ1BGE_FGRefresh}; it does not request the act reload.
     */
    private void handleAfterBossStage() {
        if (!eventsFg5) {
            return;
        }
        enterPostBossForegroundRefresh();
    }

    /**
     * The CNZ post-boss background owner has completed both foreground refresh
     * passes and is polling the results object's second {@code Events_fg_5}.
     */
    public boolean isAwaitingSeamlessReloadSignal() {
        return bossBackgroundMode == BossBackgroundMode.ACT1_POST_BOSS
                && bgRoutine == BG_DO_TRANSITION;
    }

    private void enterPostBossForegroundRefresh() {
        eventsFg5 = false;
        bossBackgroundMode = BossBackgroundMode.ACT1_POST_BOSS;
        bgRoutine = BG_FG_REFRESH;
        // ROM loc_51D6E primes Draw_delayed_rowcount=$F and falls through to
        // CNZ1BGE_FGRefresh. The engine observes this handoff after object
        // updates, so keep the post-first-draw remainder before the completion
        // copy can take the bmi branch (sonic3k.asm:107556-107580).
        postBossFgRefreshRowsRemaining = POST_BOSS_REFRESH_FRAME_ENTRY_REMAINDER;
        advanceRefreshStageToSecondPass();
    }

    /**
     * ROM: CNZ1BGE_FGRefresh.
     *
     * <p>The real game copies arena data back into the foreground only after
     * {@code Draw_PlaneVertSingleBottomUp} has decremented
     * {@code Draw_delayed_rowcount} below zero. Until then it keeps the
     * background collision plane live (sonic3k.asm:103482-103498,
     * 107527-107539).
     *
     * <p>loc_51DAE (sonic3k.asm:107593-107625) rearms
     * {@code Draw_delayed_rowcount} and falls straight through into
     * {@code CNZ1BGE_FGRefresh2} (107627-107636) in the same frame, so the
     * second pass draws its first row on the completion frame of the first.
     */
    private void advanceRefreshStageToSecondPass() {
        if (!consumePostBossRefreshRow(BG_FG_REFRESH)) {
            return;
        }
        copyPostBossBackgroundLayoutToForeground();
        clearPostBossBackgroundCollisionFlag();
        remapPostBossTunnelToForeground();
        postBossFgRefresh2RowsRemaining = POST_BOSS_REFRESH_FRAME_ENTRY_REMAINDER;
        bgRoutine = BG_FG_REFRESH_2;
        advanceRefreshStageToTransitionGate();
    }

    /**
     * ROM: CNZ1BGE_FGRefresh2.
     *
     * <p>The real game finishes the foreground handoff here after the second
     * delayed draw finishes (sonic3k.asm:107622-107647).
     */
    private void advanceRefreshStageToTransitionGate() {
        // CNZ1BGE_FGRefresh2 (sonic3k.asm:107627-107637) calls
        // CNZ1_ScrollToYStart (sonic3k.asm:107907-107918) before each row.
        int ceiling = Math.min(camera().getY() & 0xFFFF, 0x380);
        if (ceiling > (camera().getMinY() & 0xFFFF)) {
            camera().setMinY((short) ceiling);
        }
        if (!consumePostBossRefreshRow(BG_FG_REFRESH_2)) {
            return;
        }
        // ROM CNZ1BGE_FGRefresh2 allocates Obj_EndSign and writes x_pos=$32C0
        // immediately before advancing to CNZ1BGE_DoTransition
        // (docs/skdisasm/sonic3k.asm:107636-107647).
        spawnObject(() -> new S3kSignpostInstance(POST_BOSS_END_SIGN_X, 0, true));
        bgRoutine = BG_DO_TRANSITION;
    }

    private boolean consumePostBossRefreshRow(int routine) {
        if (routine == BG_FG_REFRESH) {
            if (postBossFgRefreshRowsRemaining < 0) {
                postBossFgRefreshRowsRemaining = POST_BOSS_REFRESH_FRAME_ENTRY_REMAINDER;
            }
            postBossFgRefreshRowsRemaining--;
            return postBossFgRefreshRowsRemaining < 0;
        }
        if (postBossFgRefresh2RowsRemaining < 0) {
            postBossFgRefresh2RowsRemaining = POST_BOSS_REFRESH_INITIAL_ROWCOUNT;
        }
        postBossFgRefresh2RowsRemaining--;
        return postBossFgRefresh2RowsRemaining < 0;
    }

    private void remapPostBossTunnelToForeground() {
        // ROM loc_51DAE clears Events_bg+$08 and adds $1C0 to both players
        // and Camera_Y_pos/Camera_Y_pos_copy after the BG->FG copy
        // (sonic3k.asm:107608-107614).
        bossScrollOffsetY = 0;
        bossScrollVelocityY = 0;
        for (Sprite sprite : spriteManager().getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite playable) {
                playable.setCentreYPreserveSubpixel(
                        (short) (playable.getCentreY() + POST_BOSS_VERTICAL_REMAP));
            }
        }
        camera().setY((short) (camera().getY() + POST_BOSS_VERTICAL_REMAP));
    }

    /**
     * ROM: CNZ1BGE_DoTransition.
     *
     * <p>The second Events_fg_5 loads the transition PLCs, publishes the
     * seamless reload metadata, and moves the handler into the Act 2 route
     * state.
     */
    private void handleSeamlessReloadStage() {
        if (!eventsFg5) {
            return;
        }
        eventsFg5 = false;
        applyPlc(0x18);
        applyPlc(0x19);
        act2TransitionRequested = true;
        pendingZoneActWord = 0x0301;
        transitionWorldOffsetX = -0x3000;
        transitionWorldOffsetY = 0x0200;
        fgRoutine = FG_ACT2_ENTRY;
        bgRoutine = BG_NORMAL;
        bossBackgroundMode = BossBackgroundMode.ACT2_KNUCKLES_TELEPORTER;
        // CNZ1BGE_DoTransition clears Disable_wall_grab after the second
        // Events_fg_5 signal (sonic3k.asm:107654-107681).
        wallGrabSuppressed = false;

        // ROM CNZ1BGE_DoTransition sets Current_zone_and_act=$301, reloads
        // level/solids/water, then offsets both players/camera by d0=$3000
        // and d1=-$200 without recentering the camera
        // (docs/skdisasm/sonic3k.asm:107649-107699).
        //
        // The current Obj_LevelResults / Obj_EndSignControl objects survive
        // that ROM reload: loc_2DD06 later clears _unkFAA8, and
        // Obj_EndSignControlAwaitStart restores P1/P2 control
        // (docs/skdisasm/sonic3k.asm:62748-62760,180498-180503).
        // The engine rebuilds the object manager for the reload. The persistent
        // results SST is carried into the target manager, while this CNZ event
        // bridge retains the removed EndSignControl ownership until the
        // results object publishes the native _unkFAA8-clear boundary.
        S3kTransitionWriteSupport.requestCnzPostTransitionRelease(
                module().getLevelEventProvider());
        Camera camera = camera();
        int postTransitionMinX = offsetCameraBoundWord(camera.getMinX(), transitionWorldOffsetX);
        int postTransitionMaxX = offsetCameraBoundWord(camera.getMaxX(), transitionWorldOffsetX);
        int postTransitionMinY = offsetCameraBoundWord(camera.getMinY(), transitionWorldOffsetY);
        int postTransitionMaxY = offsetCameraBoundWord(camera.getMaxY(), transitionWorldOffsetY);
        SeamlessLevelTransitionRequest request = SeamlessLevelTransitionRequest.builder(
                        SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL)
                .targetZoneAct(Sonic3kZoneIds.ZONE_CNZ, 1)
                .runtimeArtAdmissionPolicy(RuntimeArtAdmissionPolicy.TITLE_OWNER)
                .deactivateLevelNow(false)
                .preserveMusic(true)
                .preserveLevelGamestate(true)
                .objectSurvivalPolicy(
                        SeamlessLevelTransitionRequest.ObjectSurvivalPolicy.PERSISTENT_EXACT_SST)
                .showInLevelTitleCard(false)
                .preserveOffsetCameraPosition(true)
                // CNZ's retained EndSignControl reaches Change_Act2Sizes
                // directly after the title owner retires; it has no extra
                // preloaded-camera Wait2 tail (sonic3k.asm:62284-62319,
                // 180407-180419).
                .inLevelTitleCardPreloadedActCameraReleaseDispatches(0)
                // loc_51EC0 offsets the live bounds and makes the bottom
                // its own target (sonic3k.asm:107677-107697). Keep the
                // engine's other easing targets at the shifted bounds
                // until Obj_EndSignControlDoStart calls Change_Act2Sizes
                // (sonic3k.asm:180511-180515).
                .postTransitionMinX(postTransitionMinX)
                .postTransitionMinXTarget(postTransitionMinX)
                .postTransitionMaxX(postTransitionMaxX)
                .postTransitionMaxXTarget(postTransitionMaxX)
                .postTransitionMinY(postTransitionMinY)
                .postTransitionMinYTarget(postTransitionMinY)
                .postTransitionMaxY(postTransitionMaxY)
                .postTransitionMaxYTarget(postTransitionMaxY)
                .playerOffset(transitionWorldOffsetX, transitionWorldOffsetY)
                .cameraOffset(transitionWorldOffsetX, transitionWorldOffsetY)
                .build();
        applyOrRequestCnzActTransition(request);
    }

    private static int offsetCameraBoundWord(short value, int offset) {
        return ((value & 0xFFFF) + offset) & 0xFFFF;
    }

    private void applyOrRequestCnzActTransition(SeamlessLevelTransitionRequest request) {
        SessionSaveRequests.requestCurrentSessionSave(SaveReason.PROGRESSION_SAVE);
        if (levelManager().getCurrentLevel() == null) {
            levelManager().requestSeamlessTransition(request);
            return;
        }
        try {
            // ROM CNZ1BGE_DoTransition performs Load_Level and the coordinate
            // offsets inside the BG event routine, not on the next frame
            // (docs/skdisasm/sonic3k.asm:107649-107699).
            levelManager().executeActTransition(request);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to apply CNZ act transition", e);
        }
    }

    /** CNZ2_ScreenEvent: admission and the capsule-results camera/control handoff. */
    private void updateAct2Fg() {
        updateAct2YStartLock();
        switch (fgRoutine) {
            case FG_ACT2_ENTRY -> {
                if (playerCharacter() != PlayerCharacter.KNUCKLES) {
                    fgRoutine = FG_ACT2_NORMAL;
                    break;
                }
                AbstractPlayableSprite player = spriteManager().getMainPlayable();
                if (player == null || (player.getCentreX() & 0xFFFF) < 0x4880
                        || (player.getCentreY() & 0xFFFF) < 0x0B00) {
                    break;
                }
                // loc_5216C: AllocateObject, then CreateNewSprite4 continues AFTER
                // that actual slot. Failure of either allocation still reaches loc_521BE.
                var objects = levelManager().getObjectManager();
                CnzTeleporterInstance teleporter = spawnObject(() -> new CnzTeleporterInstance(
                        new ObjectSpawn(0, 0, 0, 0, 0, false, 0)));
                if (teleporter != null) {
                    CnzEggCapsuleInstance capsule = ObjectConstructionContext.construct(
                            objects.getObjectServices(), () -> new CnzEggCapsuleInstance(
                                    new ObjectSpawn(0x4980, 0x0A20,
                                            Sonic3kObjectIds.EGG_CAPSULE, 0, 0, false, 0)));
                    objects.addDynamicObjectAfterSlot(capsule, teleporter.getSlotIndex());
                    if (capsule.getSlotIndex() >= 0 && !capsule.isDestroyed()) {
                        // loc_5216C: only successful CreateNewSprite4 reaches
                        // Load_PLC_Raw PLC_EggCapsule ($083D74). Append descriptors;
                        // ordinary Nemesis service/tile publication is still OPEN.
                        var plc = java.util.Objects.requireNonNull(objects.getObjectServices()
                                .gameService(Sonic3kLevelTitlePlcService.class),
                                "CNZ capsule requires its injected ROM-backed Nemesis queue");
                        try {
                            plc.appendRaw(0x083D74);
                        } catch (IOException error) {
                            throw new IllegalStateException("Failed to submit CNZ capsule raw PLC", error);
                        }
                    }
                }
                beginKnucklesTeleporterRoute();
                gameState().setEndOfLevelFlag(false);
                // loc_521BE advances to4 even on either pool failure; no retry.
            }
            case FG_ACT2_KNUCKLES_ROUTE -> updateKnucklesCapsuleCompletion();
            case FG_ACT2_NORMAL -> {
                // Normal Act 2 draw path.
            }
            default -> {
                if (knucklesTeleporterRouteActive) {
                    fgRoutine = FG_ACT2_KNUCKLES_ROUTE;
                }
            }
        }
    }

    /** Native loc_521D2..521FC, after Process_Sprites has published results completion. */
    private void updateKnucklesCapsuleCompletion() {
        if (!gameState().isEndOfLevelFlag()) {
            return;
        }
        AbstractPlayableSprite player = spriteManager().getMainPlayable();
        if (player == null) {
            return;
        }
        // AllocateObject failure returns before stored bounds, music, P1 control
        // or Events_routine_fg change. The same completed flag is retried later.
        S3kIncLevelEndXGradualInstance worker =
                spawnObject(() -> new S3kIncLevelEndXGradualInstance(0, 0));
        if (worker == null) {
            return;
        }
        cameraStoredMaxXPos = (short) 0x49A0;
        camera().setMaxXTarget(cameraStoredMaxXPos);
        // ScreenEvents runs after the object pass: the new worker first runs
        // next pass. Suppress the engine's generic 2px easing on this allocation
        // frame; Obj_IncLevEndXGradual owns every later $4000 accumulator step.
        camera().claimCustomMaxXBoundaryEasing();

        // Restore_LevelMusic ($85B60) derives Current_music from the apparent
        // zone/act and selects invincibility playback from P1's secondary status.
        int music = S3kLevelMusicRestore.resolve(levelManager().getApparentLevelMusicId(), player);
        if (music >= 0) {
            audio().playMusic(music);
        }

        // Restore_PlayerControl ($85B8A) addresses native P1, not camera focus
        // or P2. Preserve velocities, rolling status and standing-object lineage.
        ObjectControlState.none().applyTo(player);
        player.setControlLocked(false); // Release the capsule's engine input-lock projection.
        player.clearAirForNativeControlRestore();
        player.setAnimationId(Sonic3kAnimationIds.WAIT);
        player.getAnimationManager().publishPreviousAnimationId(Sonic3kAnimationIds.WAIT.id());
        player.setAnimationFrameIndex(0);
        player.setAnimationTick(0);
        fgRoutine = FG_ACT2_NORMAL;
        // Native code leaves End_of_level_flag set; FG8 prevents another allocation.
    }

    private void invalidateMinibossArenaTilemaps() {
        if (levelManager() != null) {
            levelManager().invalidateAllTilemaps();
        }
    }

    /** CNZ2_ScreenEvent (sonic3k.asm:107935-107943) stops writing the minimum
     * beyond the exit. A direct late entry inherits the intervening release. */
    public void prepareLateApproach(int x) {
        if (x >= ACT2_Y_START_SKIP_X) camera().setMinY((short) 0);
    }

    private void updateAct2YStartLock() {
        // CNZ2_ScreenEvent reads Player_1+x_pos, independently of camera focus
        // (native044 sonic3k.asm:107935..107943).
        AbstractPlayableSprite player = spriteManager().getMainPlayable();
        if (player == null) {
            return;
        }
        int playerX = player.getCentreX() & 0xFFFF;
        if (playerX >= ACT2_Y_START_SKIP_X) {
            return;
        }
        int minY = playerX < ACT2_BOSS_ARENA_Y_START_EXIT_X
                ? ACT2_OLD_BOSS_ARENA_MIN_Y
                : 0;
        if ((camera().getMinY() & 0xFFFF) != minY) {
            camera().setMinY((short) minY);
        }
    }

    /** Returns the current boss background scroll mode. */
    public BossBackgroundMode getBossBackgroundMode() {
        return bossBackgroundMode;
    }

    /** CNZ-local foreground routine mirror. */
    public int getForegroundRoutine() {
        return fgRoutine;
    }

    /** CNZ-local background routine mirror. */
    public int getBackgroundRoutine() {
        return bgRoutine;
    }

    /** Restores the CNZ-local background routine. */
    public void setBackgroundRoutine(int routine) {
        this.bgRoutine = routine;
    }

    /** Test hook for the foreground routine. */
    public void forceForegroundRoutine(int routine) {
        this.fgRoutine = routine;
    }

    /** Test hook for the background routine. */
    public void forceBackgroundRoutine(int routine) {
        this.bgRoutine = routine;
        if (routine == BG_FG_REFRESH) {
            this.postBossFgRefreshRowsRemaining = POST_BOSS_REFRESH_FRAME_ENTRY_REMAINDER;
            this.postBossForegroundVisualCopied = false;
        } else if (routine == BG_FG_REFRESH_2) {
            this.postBossFgRefresh2RowsRemaining = POST_BOSS_REFRESH_FRAME_ENTRY_REMAINDER;
        }
    }

    /** Test hook for the boss background mode. */
    public void forceBossBackgroundMode(BossBackgroundMode mode) {
        this.bossBackgroundMode = mode;
    }

    /** Test hook for the CNZ miniboss Obj_Wait -> Start release gate. */
    public void forceMinibossStartGateForTest(boolean arenaLocked, boolean startReleased) {
        this.minibossArenaLocked = arenaLocked;
        this.minibossStartReleased = startReleased;
    }

    /** Publishes the deform inputs consumed by later CNZ systems. */
    public void setPublishedDeformInputs(int phaseSourceX, int bgCameraX) {
        this.deformPhaseBgX = phaseSourceX;
        this.publishedBgCameraX = bgCameraX;
    }

    public int getDeformPhaseBgX() {
        return deformPhaseBgX;
    }

    public int getPublishedBgCameraX() {
        return publishedBgCameraX;
    }

    /** Publishes the boss-scroll Y state used by the miniboss path. */
    public void setBossScrollState(int offsetY, int velocityY) {
        this.bossScrollOffsetY = offsetY;
        this.bossScrollVelocityY = velocityY;
    }

    public void signalMinibossDefeatedForScrollControl() {
        this.minibossDefeatSignalForScrollControl = true;
    }

    public boolean consumeMinibossDefeatSignalForScrollControl() {
        boolean signal = minibossDefeatSignalForScrollControl;
        minibossDefeatSignalForScrollControl = false;
        return signal;
    }

    public boolean isMinibossDefeatSignalForScrollControlPending() {
        return minibossDefeatSignalForScrollControl;
    }

    public void advanceMinibossBackgroundRoutineAfterScrollSnap() {
        // ROM Obj_CNZMinibossScrollWait2 advances Events_routine_bg when it
        // snaps Events_bg+$08, restores Camera_target_max_Y_pos, and enables
        // Background_collision_flag (sonic3k.asm:107860-107874).
        bgRoutine += 4;
    }

    public int getBossScrollOffsetY() {
        return bossScrollOffsetY;
    }

    public int getBossScrollVelocityY() {
        return bossScrollVelocityY;
    }

    public boolean isMinibossStartReleased() {
        return minibossStartReleased;
    }

    public boolean isMinibossArenaLocked() {
        return minibossArenaLocked;
    }

    public int getMinibossStartReleaseTimer() {
        return minibossStartReleaseTimer;
    }

    public boolean isWallGrabSuppressed() {
        return wallGrabSuppressed;
    }

    public void setWallGrabSuppressed(boolean wallGrabSuppressed) {
        this.wallGrabSuppressed = wallGrabSuppressed;
    }

    public int getWaterTargetY() {
        return waterTargetY;
    }

    public void setWaterTargetY(int waterTargetY) {
        this.waterTargetY = waterTargetY;
        /**
         * ROM anchors:
         * {@code Obj_CNZWaterLevelCorkFloor} writes {@code Target_water_level}
         * directly to {@code $0958}, and {@code Obj_CNZWaterLevelButton} writes
         * {@code $0A58} once the arming flag has been set. The engine mirrors
         * those writes into both the CNZ event state and the shared water system
         * so tests and later runtime consumers observe the same explicit source
         * of truth.
         */
        waterSystem().setWaterLevelTarget(levelManager().getRomZoneId(),
                levelManager().getCurrentAct(),
                waterTargetY);
    }

    /**
     * Rewind-restore path: sets {@code waterTargetY} without touching the
     * shared water system.  Use this only from snapshot restore code that
     * runs outside an active gameplay session.
     */
    public void setWaterTargetYRaw(int waterTargetY) {
        this.waterTargetY = waterTargetY;
    }

    /**
     * Seeds {@code Mean_water_level} directly so the flood appears at its new
     * height immediately instead of easing up from the off-screen start.
     *
     * <p>ROM: {@code loc_65C78} writes {@code Mean_water_level = Camera_Y + $100}
     * before {@code Target_water_level = $350}, so the water is already risen by
     * the time the player walks into it.
     */
    public void setWaterMeanLevel(int meanY) {
        waterSystem().setWaterLevelDirect(levelManager().getRomZoneId(),
                levelManager().getCurrentAct(),
                meanY);
    }

    public boolean isWaterButtonArmed() {
        return waterButtonArmed;
    }

    /**
     * ROM: {@code move.w #$14,(Screen_shake_flag).w} in {@code loc_65C78}.
     * Starts the timed screen shake driven through {@link #tickScreenShake()}.
     */
    public void triggerScreenShake(int frames) {
        screenShakeTimer = frames;
    }

    /**
     * Current vertical shake offset. Read by {@link CnzZoneRuntimeState} so the
     * CNZ scroll handler and the shared {@code ParallaxManager} -> {@code Camera}
     * shake propagation move the foreground, sprites, and background in sync.
     */
    public int getScreenShakeOffsetY() {
        return screenShakeAppliedOffsetY;
    }

    private void tickScreenShake() {
        // ShakeScreen_Setup (sonic3k.asm:104234-104256): routine >= 6
        // suppresses output without consuming the timed flag (shipped FixBugs = 0).
        var player = spriteManager().getMainPlayable();
        if (player != null && com.openggf.sprites.playable.NativePlayableRoutine
                .isAtOrBeyondDeathForNativeRead(player)) {
            screenShakeOffsetY = 0;
            return;
        }
        if (screenShakeTimer <= 0) {
            screenShakeOffsetY = 0;
            return;
        }
        screenShakeTimer--;
        // ROM ShakeScreen_Setup (positive flag): index ScreenShakeArray by the
        // remaining countdown so the amplitude tapers off.
        screenShakeOffsetY = screenShakeTimer < SCREEN_SHAKE_ARRAY.length
                ? SCREEN_SHAKE_ARRAY[screenShakeTimer]
                : 0;
    }

    public void setWaterButtonArmed(boolean waterButtonArmed) {
        this.waterButtonArmed = waterButtonArmed;
    }

    public boolean isBossFlag() {
        return bossFlag;
    }

    public void setBossFlag(boolean bossFlag) {
        /**
         * Task 8 boundary note:
         * CNZ's end-boss implementation currently owns only the startup gate and
         * defeat handoff, so this flag is the explicit shared seam between the
         * bounded boss wrapper and the wider CNZ event script.
         */
        this.bossFlag = bossFlag;
    }

    /**
     * Enters the Knuckles-only Act 2 teleporter route.
     *
     * <p>The route starts with the admission clamp. Its later results handoff
     * releases maximum X through a separate gradual worker.
     */
    public void beginKnucklesTeleporterRoute() {
        knucklesTeleporterRouteActive = true;
        bossBackgroundMode = BossBackgroundMode.ACT2_KNUCKLES_TELEPORTER;
        fgRoutine = FG_ACT2_KNUCKLES_ROUTE;
        // loc_521BE writes these limits once. Neither the teleporter parent nor
        // later FG4 entries may overwrite Obj_IncLevEndXGradual's opening.
        publishKnucklesTeleporterClamp();
    }

    public void endKnucklesTeleporterRoute() {
        knucklesTeleporterRouteActive = false;
        teleporterBeamSpawned = false;
        fgRoutine = FG_ACT2_NORMAL;
        cameraMinXClamp = 0;
        cameraMaxXClamp = 0;
    }

    public boolean isKnucklesTeleporterRouteActive() {
        return knucklesTeleporterRouteActive;
    }

    /**
     * Returns whether Task 8's teleporter object should own the route palette
     * override.
     *
     * <p>The override window begins when the Knuckles-only route starts and
     * ends once the beam object has been spawned. Publishing that seam here
     * keeps the later palette handoff explicit in CNZ event state instead of
     * introducing another hidden object-local flag.
     */
    public boolean shouldApplyTeleporterPaletteOverride() {
        return knucklesTeleporterRouteActive && !teleporterBeamSpawned;
    }

    public void markTeleporterBeamSpawned() {
        /**
         * Once the shared beam exists, the teleporter-specific palette override
         * is no longer the active owner. Task 8 uses this explicit event seam
         * so tests can observe the parent -> beam handoff without depending on
         * hidden object state.
         */
        teleporterBeamSpawned = true;
    }

    public boolean isTeleporterBeamSpawned() {
        return teleporterBeamSpawned;
    }

    public boolean isAct2TransitionRequested() {
        return act2TransitionRequested;
    }

    public int getPendingZoneActWord() {
        return pendingZoneActWord;
    }

    public int getTransitionWorldOffsetX() {
        return transitionWorldOffsetX;
    }

    public int getTransitionWorldOffsetY() {
        return transitionWorldOffsetY;
    }

    public int getCameraMinXClamp() {
        return cameraMinXClamp;
    }

    public int getCameraMaxXClamp() {
        return cameraMaxXClamp;
    }

    public void setPendingArenaChunkDestruction(int chunkWorldX, int chunkWorldY) {
        arenaChunkWorldX = chunkWorldX;
        arenaChunkWorldY = chunkWorldY;
        arenaChunkDestructionQueued = true;
    }

    private void processQueuedArenaChunkDestruction(int frameCounter) {
        if (!arenaChunkDestructionQueued) {
            return;
        }
        // Obj_CNZMinibossTop only stores Events_bg+$00/$02 and spawns the
        // explosion child; CNZ1_ScreenEvent performs the chunk-descriptor clear
        // on the next screen-event pass (sonic3k.asm:145247-145249,
        // 145204-145216, 107394-107416). Keeping the terrain mutation here
        // prevents same-frame object updates from erasing landing collision
        // before player/sidekick terrain collision observes it.
        int chunkWorldX = arenaChunkWorldX;
        int chunkWorldY = arenaChunkWorldY;
        arenaChunkDestructionQueued = false;
        lastArenaChunkClearX = chunkWorldX;
        lastArenaChunkClearY = chunkWorldY;
        recordArenaClearHistory(frameCounter, chunkWorldX, chunkWorldY);
        mutateArenaBlockCollision(chunkWorldX, chunkWorldY);
    }

    private void recordArenaClearHistory(int frameCounter, int chunkWorldX, int chunkWorldY) {
        arenaClearHistoryFrame[arenaClearHistoryCursor] = frameCounter;
        arenaClearHistoryX[arenaClearHistoryCursor] = chunkWorldX;
        arenaClearHistoryY[arenaClearHistoryCursor] = chunkWorldY;
        arenaClearHistoryCursor = (arenaClearHistoryCursor + 1) % ARENA_CLEAR_HISTORY_SIZE;
        if (arenaClearHistoryCount < ARENA_CLEAR_HISTORY_SIZE) {
            arenaClearHistoryCount++;
        }
    }

    private void mutateArenaBlockCollision(int snappedWorldX, int snappedWorldY) {
        if (!isWithinMinibossArenaMutationBounds(snappedWorldX, snappedWorldY)) {
            return;
        }
        Level level = levelManager() != null ? levelManager().getCurrentLevel() : null;
        if (level == null || level.getMap() == null || zoneLayoutMutationPipelineOrNull() == null) {
            return;
        }

        LevelMutationSurface surface = LevelMutationSurface.forLevel(level);
        LayoutMutationContext context = new LayoutMutationContext(surface, effects -> {
            if (levelManager() != null) {
                levelManager().applyMutationEffects(effects);
            }
        });
        zoneLayoutMutationPipeline().applyImmediately(ctx ->
                clearArenaCollisionCell(ctx.surface(), level, snappedWorldX, snappedWorldY), context);
        destroyedArenaRows = clearedArenaHeight(level);
    }

    private static int clearedArenaHeight(Level level) {
        // CNZ1_ScreenEvent, loc_51C38 (sonic3k.asm:107439-107468).
        // For each $20-pixel band the cartridge tests the first descriptor
        // row in all three $80-wide blocks, stopping at the first nonzero word.
        int blockSize = level.getBlockPixelSize();
        int row = 0x300 / blockSize;
        int left = Sonic3kConstants.CNZ_MINIBOSS_TOP_ARENA_LEFT / blockSize;
        int right = Sonic3kConstants.CNZ_MINIBOSS_TOP_ARENA_RIGHT / blockSize;
        if (row >= level.getLayerHeightBlocks(0) || right > level.getLayerWidthBlocks(0)) return 0;
        for (int y = 0; y < blockSize; y += ARENA_CHUNK_CELL_SIZE) {
            for (int x = left; x < right; x++) {
                int index = level.getMap().getValue(0, x, row) & 0xFF;
                if (index >= level.getBlockCount()) return y;
                Block block = level.getBlock(index);
                for (int column = 0; column < block.getGridSide(); column++) {
                    if (block.getChunkDesc(column, y / CHUNK_PIXEL_SIZE).get() != 0) return y;
                }
            }
        }
        return blockSize;
    }

    private boolean isWithinMinibossArenaMutationBounds(int snappedWorldX, int snappedWorldY) {
        return snappedWorldX >= Sonic3kConstants.CNZ_MINIBOSS_TOP_ARENA_LEFT
                && snappedWorldX < Sonic3kConstants.CNZ_MINIBOSS_TOP_ARENA_RIGHT
                && snappedWorldY >= 0x0300
                && snappedWorldY < Sonic3kConstants.CNZ_MINIBOSS_TOP_ARENA_BOTTOM;
    }

    private MutationEffects clearArenaCollisionCell(LevelMutationSurface surface, Level level,
                                                   int snappedWorldX, int snappedWorldY) {
        int rawWorldX = snappedWorldX - (ARENA_CHUNK_CELL_SIZE / 2);
        int rawWorldY = snappedWorldY - (ARENA_CHUNK_CELL_SIZE / 2);
        int blockPixelSize = level.getBlockPixelSize();
        int blockX = Math.floorDiv(rawWorldX, blockPixelSize);
        int blockY = Math.floorDiv(rawWorldY, blockPixelSize);
        if (blockX < 0 || blockY < 0
                || blockX >= level.getLayerWidthBlocks(0)
                || blockY >= level.getLayerHeightBlocks(0)) {
            return MutationEffects.NONE;
        }

        int blockIndex = level.getMap().getValue(0, blockX, blockY) & 0xFF;
        if (blockIndex <= 0 || blockIndex >= level.getBlockCount()) {
            return MutationEffects.NONE;
        }

        Block block = level.getBlock(blockIndex);
        int[] state = block.saveState();

        int chunkMask = blockPixelSize - 1;
        int chunkX = ((rawWorldX & chunkMask) / CHUNK_PIXEL_SIZE) & ~1;
        int chunkY = ((rawWorldY & chunkMask) / CHUNK_PIXEL_SIZE) & ~1;
        int gridSide = block.getGridSide();
        for (int y = 0; y < 2; y++) {
            for (int x = 0; x < 2; x++) {
                int targetX = chunkX + x;
                int targetY = chunkY + y;
                if (targetX < gridSide && targetY < gridSide) {
                    state[targetY * gridSide + targetX] = ChunkDesc.EMPTY.get();
                }
            }
        }
        return surface.restoreBlockState(blockIndex, state);
    }

    private void copyPostBossBackgroundLayoutToForeground() {
        if (postBossForegroundVisualCopied) {
            return;
        }
        Level level = levelManager() != null ? levelManager().getCurrentLevel() : null;
        if (level == null || level.getMap() == null
                || level.getMap().getLayerCount() <= POST_BOSS_COPY_SOURCE_LAYER
                || zoneLayoutMutationPipelineOrNull() == null) {
            return;
        }

        LevelMutationSurface surface = LevelMutationSurface.forLevel(level);
        LayoutMutationContext context = new LayoutMutationContext(surface, effects -> {
            if (levelManager() != null) {
                levelManager().applyMutationEffects(effects);
            }
        });
        zoneLayoutMutationPipeline().applyImmediately(ctx -> {
            copyPostBossBackgroundLayoutToForeground(ctx.surface(), level);
            return MutationEffects.foregroundRedraw();
        }, context);
        postBossForegroundVisualCopied = true;
    }

    private void clearPostBossBackgroundCollisionFlag() {
        if (gameStateOrNull() != null) {
            // ROM clears Background_collision_flag after copying BG layout bytes
            // into FG collision (sonic3k.asm:107602-107609).
            gameState().setBackgroundCollisionFlag(false);
        }
    }

    private void copyPostBossBackgroundLayoutToForeground(LevelMutationSurface surface, Level level) {
        for (int row = 0; row < POST_BOSS_COPY_ROWS; row++) {
            int sourceY = POST_BOSS_COPY_SOURCE_Y + row;
            int destY = POST_BOSS_COPY_DEST_Y + row;
            if (sourceY >= level.getLayerHeightBlocks(POST_BOSS_COPY_SOURCE_LAYER)
                    || destY >= level.getLayerHeightBlocks(POST_BOSS_COPY_DEST_LAYER)) {
                continue;
            }
            for (int column = 0; column < POST_BOSS_COPY_COLUMNS; column++) {
                int sourceX = POST_BOSS_COPY_SOURCE_X + column;
                int destX = POST_BOSS_COPY_DEST_X + column;
                if (sourceX >= level.getLayerWidthBlocks(POST_BOSS_COPY_SOURCE_LAYER)
                        || destX >= level.getLayerWidthBlocks(POST_BOSS_COPY_DEST_LAYER)) {
                    continue;
                }
                int blockIndex = level.getMap()
                        .getValue(POST_BOSS_COPY_SOURCE_LAYER, sourceX, sourceY) & 0xFF;
                surface.setBlockInMapWithoutRedraw(POST_BOSS_COPY_DEST_LAYER, destX, destY, blockIndex);
            }
        }
    }

    public boolean isArenaChunkDestructionQueued() {
        return arenaChunkDestructionQueued;
    }

    public int getArenaChunkWorldX() {
        return arenaChunkWorldX;
    }

    public int getArenaChunkWorldY() {
        return arenaChunkWorldY;
    }

    /**
     * Alias used by the Task 7 headless tests.
     *
     * <p>The plan originally named these accessors after the queue contract
     * rather than the world-coordinate storage field. Keeping both names avoids
     * forcing later CNZ slices to rewrite their state vocabulary.
     */
    public int getPendingArenaChunkX() {
        return arenaChunkWorldX;
    }

    /**
     * Alias used by the Task 7 headless tests.
     */
    public int getPendingArenaChunkY() {
        return arenaChunkWorldY;
    }

    public int getLastArenaChunkClearX() {
        return lastArenaChunkClearX;
    }

    public int getLastArenaChunkClearY() {
        return lastArenaChunkClearY;
    }

    public int[] getArenaClearHistorySnapshot() {
        int[] snapshot = new int[arenaClearHistoryCount * 3];
        for (int i = 0; i < arenaClearHistoryCount; i++) {
            int source = Math.floorMod(arenaClearHistoryCursor - arenaClearHistoryCount + i,
                    ARENA_CLEAR_HISTORY_SIZE);
            snapshot[i * 3] = arenaClearHistoryFrame[source];
            snapshot[i * 3 + 1] = arenaClearHistoryX[source];
            snapshot[i * 3 + 2] = arenaClearHistoryY[source];
        }
        return snapshot;
    }

    /**
     * Returns the accumulated destroyed arena height in pixels.
     *
     * <p>Each queued top-piece impact contributes exactly one 0x20-pixel row,
     * matching the block-sized destruction seam exported from
     * {@code Obj_CNZMinibossTop}.
     */
    public int getDestroyedArenaRows() {
        return destroyedArenaRows;
    }

    public void setEventsFg5(boolean flag) {
        eventsFg5 = flag;
        if (flag) {
            LOG.info("CNZ: Events_fg_5 set externally");
        }
    }

    public boolean isEventsFg5() {
        return eventsFg5;
    }

    @Override
    public int getDynamicResizeRoutine() {
        return fgRoutine;
    }

    @Override
    public void setDynamicResizeRoutine(int routine) {
        fgRoutine = routine;
    }

    /**
     * Publishes the clamp values used by the teleporter route.
     */
    private void publishKnucklesTeleporterClamp() {
        cameraMinXClamp = KNUCKLES_ROUTE_MIN_X;
        cameraMaxXClamp = KNUCKLES_ROUTE_MAX_X;
        camera().setMinX((short) KNUCKLES_ROUTE_MIN_X);
        camera().setMaxX((short) KNUCKLES_ROUTE_MAX_X);
    }

    // =========================================================================
    // Rewind accessors (C.4)
    // =========================================================================

    public void    setForegroundRoutine(int v)          { fgRoutine = v; }
    public boolean isCameraClampsActive()               { return cameraClampsActive; }
    public void    setCameraClampsActive(boolean v)     { cameraClampsActive = v; }
    public boolean isBossFlagPrev()                     { return bossFlagPrev; }
    public void    setBossFlagPrev(boolean v)           { bossFlagPrev = v; }
    public short   getCameraStoredMaxXPos()             { return cameraStoredMaxXPos; }
    public void    setCameraStoredMaxXPos(short v)      { cameraStoredMaxXPos = v; }
    public short   getCameraStoredMinXPos()             { return cameraStoredMinXPos; }
    public void    setCameraStoredMinXPos(short v)      { cameraStoredMinXPos = v; }
    public short   getCameraStoredMinYPos()             { return cameraStoredMinYPos; }
    public void    setCameraStoredMinYPos(short v)      { cameraStoredMinYPos = v; }
    public short   getCameraStoredMaxYPos()             { return cameraStoredMaxYPos; }
    public void    setCameraStoredMaxYPos(short v)      { cameraStoredMaxYPos = v; }
    public void requestSidekickBoundsPublishAfterCameraEasing() {
        sidekickBoundsPublishAfterCameraEasing = true;
    }
    public boolean consumeSidekickBoundsPublishAfterCameraEasing() {
        boolean pending = sidekickBoundsPublishAfterCameraEasing;
        sidekickBoundsPublishAfterCameraEasing = false;
        return pending;
    }
    public void    setKnucklesTeleporterRouteActive(boolean v){ knucklesTeleporterRouteActive = v; }
    public void    setTeleporterBeamSpawned(boolean v)  { teleporterBeamSpawned = v; }
    public void    setAct2TransitionRequested(boolean v){ act2TransitionRequested = v; }
    public void    setPendingZoneActWordRaw(int v)      { pendingZoneActWord = v; }
    public void    setTransitionWorldOffsetX(int v)     { transitionWorldOffsetX = v; }
    public void    setTransitionWorldOffsetY(int v)     { transitionWorldOffsetY = v; }
    public void    setCameraMinXClamp(int v)            { cameraMinXClamp = v; }
    public void    setCameraMaxXClamp(int v)            { cameraMaxXClamp = v; }
    public void    setArenaChunkWorldX(int v)           { arenaChunkWorldX = v; }
    public void    setArenaChunkWorldY(int v)           { arenaChunkWorldY = v; }
    public void    setArenaChunkDestructionQueued(boolean v){ arenaChunkDestructionQueued = v; }
    public void    setDestroyedArenaRows(int v)         { destroyedArenaRows = v; }
    public void    setBossBackgroundMode(BossBackgroundMode v){ bossBackgroundMode = v; }
}
