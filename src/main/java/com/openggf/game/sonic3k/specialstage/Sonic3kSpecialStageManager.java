package com.openggf.game.sonic3k.specialstage;

import com.openggf.audio.GameMusic;
import com.openggf.audio.GameSound;
import com.openggf.data.Rom;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.difficulty.BlueSphereLayoutPolicy;
import com.openggf.game.sonic3k.difficulty.S3kDifficultyRules;
import com.openggf.game.GameStateManager;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.PreparedPhase;
import com.openggf.game.internal.NativeSpecialStageStartup;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kCartridgePolicy;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.resources.S3kKosModuleQueue;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Pattern;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;

import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.*;

/**
 * Core coordinator for the Sonic 3&K Blue Ball special stage.
 * <p>
 * Manages the complete lifecycle: grid loading, player movement, collision
 * detection, sphere-to-ring conversion, perspective rendering, HUD, banner,
 * and stage completion.
 * <p>
 * Reference: docs/skdisasm/sonic3k.asm SpecialStage (line 10585)
 */
public class Sonic3kSpecialStageManager implements com.openggf.game.internal.NativeSpecialStagePacing {
    private static final Logger LOGGER = Logger.getLogger(Sonic3kSpecialStageManager.class.getName());

    // ==================== Core State ====================

    private int currentStage;
    private NativeLevelLoadPhaseAdmission startupAdmission = NativeLevelLoadPhaseAdmission.IMMEDIATE;
    private PreparedPhase startupPending;
    private long startupOrdinal;
    private boolean initialized;
    private final com.openggf.game.internal.NativeSpecialStagePacingOwner pacingOwner =
            new com.openggf.game.internal.NativeSpecialStagePacingOwner();
    @Override public com.openggf.game.internal.NativeSpecialStagePacingOwner pacingOwner() { return pacingOwner; }
    @Override public com.openggf.game.internal.NativeSpecialStagePacing.State pacingState() {
        return pacingOwner.state(initialized && preBootFadeHoldFrames <= 0 && postBootFadeHoldFrames <= 0
                && !firstUpdateCall && !finished && !exitSpinStarted && clearRoutine == 0
                && player != null && player.isStarted(), heldButtons, p2HeldButtons, tailsEnabled);
    }
    private boolean finished;
    private boolean emeraldCollected;
    private boolean superEmeraldMode;
    /**
     * Non-null while this stage runs as a Blue Spheres stage
     * ({@code Blue_spheres_stage_flag} set). The generated layout is fixed for
     * the stage's lifetime, so rewind keeps the reference.
     */
    private com.openggf.game.sonic3k.bluespheres.S3kBlueSpheresStage blueSpheresStage;
    private int ringsCollected;
    private int ringAwardFlags;
    private int spheresLeft;
    private int frameCounter;

    // ==================== Subsystems ====================

    private final Sonic3kSpecialStageGrid grid = new Sonic3kSpecialStageGrid();
    private final Sonic3kSpecialStagePlayer player = new Sonic3kSpecialStagePlayer();
    private final Sonic3kSpecialStageCollision collision = new Sonic3kSpecialStageCollision();
    private final Sonic3kSpecialStageRingConverter ringConverter = new Sonic3kSpecialStageRingConverter();
    private final Sonic3kSpecialStageCollisionQueue collisionQueue = new Sonic3kSpecialStageCollisionQueue();
    private final Sonic3kSpecialStagePerspective perspective = new Sonic3kSpecialStagePerspective();
    private final Sonic3kSpecialStageBackground background = new Sonic3kSpecialStageBackground();
    private final Sonic3kSpecialStageHud hud = new Sonic3kSpecialStageHud();
    private final Sonic3kSpecialStageBanner banner = new Sonic3kSpecialStageBanner();

    private final S3kLookHost looks = new S3kLookHost(this);
    S3kLookHost looks() { return looks; }
    Sonic3kSpecialStagePalette lookPalette() { return palette; }

    private Sonic3kSpecialStageRenderer renderer;
    private Sonic3kSpecialStagePalette palette;
    private Sonic3kSpecialStageDataLoader dataLoader;

    // ==================== Input State ====================

    private int heldButtons;
    private int pressedButtons;
    private EntryInput entryInputLatch;

    /** Ctrl_1/2 retained while SpecialStage masks interrupts after Pal_FadeToWhite. */
    record EntryInput(int heldButtons, int pressedButtons, int p2HeldButtons) { }

    // ==================== Banner State ====================

    /** Banner phase: 0=sliding in, 1=displaying, 2=sliding out, 3=done, 4=re-entering */
    private int bannerPhase;
    private int bannerTimer;
    private int bannerOffset;

    // ==================== Clear Sequence State ====================

    /**
     * Clear routine state machine.
     * 0 = normal play, 1 = fly-away timer, 2 = emerald loading,
     * 3 = emerald approach, 4 = complete
     */
    private int clearRoutine;
    private int clearTimer;
    private int emeraldTimer;
    private int emeraldInteractIndex;
    /**
     * The {@code Queue_Kos_Module} workload submitted for the Chaos/Super
     * Emerald art (ROM {@code loc_9C52}, sonic3k.asm:12644-12646).
     *
     * <p>The wait it drives is not a frame count. {@code loc_9C5C}
     * (sonic3k.asm:12649-12656) tests {@code Kos_modules_left}, a byte owned
     * entirely by the module state machine
     * ({@code Process_Kos_Module_Queue_Init} / {@code Process_Kos_Module_Queue},
     * sonic3k.asm:2694-2790): Init sets it to the archive's module count, and
     * each module costs one {@code Process_Kos_Module_Queue} call to hand to
     * the decompression FIFO (2735-2742) plus one to observe
     * {@code Kos_decomp_queue_count == 0}, clear bit 7 and DMA (2745-2758).
     * The engine therefore submits the same archive to {@link S3kKosModuleQueue}
     * and reads the same predicate; how long the FIFO child takes to
     * decompress is 68000 main-loop budget ({@code Process_Kos_Queue},
     * sonic3k.asm:2872, bookmarked and resumed across V-ints at 2818-2830),
     * which is exactly the hardware timing the recorded timing port supplies.
     *
     * <p>The ordinal is the rewind-stable identity of that submission; the
     * handle is rebound from the timing ledger after a restore, the pattern
     * {@code Sonic3kHCZEvents.rebindHardwareWorkAfterRewind} already uses.
     */
    private HardwareWorkHandle emeraldArtWork;
    private long emeraldArtWorkOrdinal = -1;

    // ==================== Remaining rings from sphere conversion ====================
    private int ringsLeft;
    /** Whether the exit spin animation has been started. */
    private boolean exitSpinStarted;
    /** loc_852E arms Demo_timer for sixty VInt_1C exit-loop waits. */
    private int exitWaitFramesRemaining;
    /** Palette fade delay counter (ROM: Pal_fade_delay, counts down from 2). */
    private int palFadeDelay;
    /** Whether music has been sped up (first speed increase). */
    private boolean musicSpedUp;

    // ==================== Ring Animation ====================
    /** Ring animation timer (counts down from 7, resets). */
    private int ringAnimTimer;
    /** Ring animation frame: 0, 1, or 2 (cycles every 8 game frames). */
    private int ringAnimFrame;

    // ==================== Tails (P2) ====================
    private final Sonic3kSpecialStageTailsAI tailsAI = new Sonic3kSpecialStageTailsAI();
    /** Tails animation frame timer (same format as Sonic's). */
    private int tailsAnimTimer;
    /** Tails current mapping frame. */
    private int tailsMappingFrame;
    /** Tails tails animation timer (overflows to advance frame). */
    private int tailsTailsAnimTimer;
    /** Tails tails current mapping frame (cycles 1-14). */
    private int tailsTailsMappingFrame = 1;
    /** Tails jump state: 0=ground, 0x80=normal, 0x81=spring. */
    private int tailsJumping;
    /** Tails jump height (same format as Sonic's). */
    private long tailsJumpHeight;
    /** Tails jump velocity. */
    private long tailsJumpVelocity;
    /** P2 held buttons from input. */
    private int p2HeldButtons;
    /** Whether Tails P2 is active (Sonic & Tails mode). */
    private boolean tailsEnabled = true;
    /** Current player character selection (resolved from config on init). */
    private PlayerCharacter playerCharacter = PlayerCharacter.SONIC_AND_TAILS;

    // ==================== Entry Fade Hold ====================

    /**
     * True until this manager's first post-{@link #initialize(int)} call to
     * {@link #update()} has run. ROM: the special-stage object's first
     * per-frame routine execution (loc_903E, sonic3k.asm:11481) happens
     * synchronously inside the boot sequence's own {@code Process_Sprites}
     * call (sonic3k.asm:10753) -- BEFORE the first {@code Wait_VSync}
     * (sonic3k.asm:10761) that starts real input polling. That pre-boot call
     * is modeled as this manager's first stepped {@code update()} running
     * normally; {@link #postBootFadeHoldFrames} then models the frames that
     * follow it during which the ROM does NOT call {@code Process_Sprites}
     * at all.
     */
    private boolean firstUpdateCall;
    /** Draw_SSShadows is absent from boot; loc_84C2 first appends it after the fade waits. */
    private boolean mainLoopSpritesPublished;

    boolean titleDemoMainLoopReady() {
        // loc_84C2 starts after the entry fades and before the start banner
        // releases movement (sonic3k.asm:10760-10780).
        return initialized && !firstUpdateCall && preBootFadeHoldFrames == 0 && postBootFadeHoldFrames == 0;
    }

    boolean hasPublishedMainLoopSprites() {
        return initialized && mainLoopSpritesPublished;
    }

    /**
     * Remaining real, input-polled frames during which the ROM does not
     * execute the special-stage object's per-frame routine at all, so
     * {@code Special_stage_rate_timer} (and everything else the object
     * touches) does not advance. Two ROM waits stack back to back after the
     * boot's pre-call:
     * <ul>
     *   <li>{@code loc_8454} (sonic3k.asm:10750-10771) calls
     *       {@code Pal_FadeFromWhite} (sonic3k.asm:5171-5182). Its
     *       {@code move.w #$15,d4 / dbf d4,loc_3C8E} runs 22 waits with
     *       palette and Nemesis queue work but no {@code Process_Sprites}.</li>
     *   <li>{@code loc_84C2}'s own leading {@code Wait_VSync}
     *       (sonic3k.asm:10777) before ITS first {@code Process_Sprites}
     *       call (sonic3k.asm:10780) -- one more real frame with no object
     *       update.</li>
     * </ul>
     * Total 23 frames; this field only counts the 22 held AFTER
     * {@link #firstUpdateCall} consumes the first (pre-boot-equivalent)
     * call, so it initializes to 22 and the 23rd hold frame is the 1 leading
     * {@code loc_84C2} {@code Wait_VSync} counted alongside it.
     * <p>
     * Pinned by BizHawk RAM trace {@code s3-knux-multibonus-ss.bk2}
     * (segment 12): {@code Special_stage_rate_timer} reads a flat 0x707
     * across CSV rows 135-157 (23 rows, the first interactive row plus this
     * 22-frame hold) and only starts decrementing at row 158.
     */
    /**
     * {@code Pal_FadeToWhite}'s own iteration count: {@code move.w #$15,d4}
     * with a trailing {@code dbf d4} runs $16 = 22 {@code Wait_VSync}
     * iterations (sonic3k.asm:5264-5274). Identical to the count
     * {@link #postBootFadeHoldFrames} takes from {@code Pal_FadeFromWhite}
     * (sonic3k.asm:5171-5182), which is written the same way.
     */
    private static final int PAL_FADE_TO_WHITE_FRAMES = 22;

    /**
     * Remaining real, input-polled frames the ROM spends in the special
     * stage's ENTRY fade, before any special-stage state exists at all.
     * {@code SpecialStage} (sonic3k.asm:10621-10627) opens with a call to
     * {@code Pal_FadeToWhite} (sonic3k.asm:5264-5274). Its
     * {@code move.w #$15,d4 / ... bsr.w Wait_VSync
     * ... dbf d4,loc_3D3A}, so it blocks for 22 real frames calling only the
     * palette helpers -- no {@code Process_Sprites}, and
     * {@code Special_stage_rate} / {@code Special_stage_rate_timer} are not
     * written until sonic3k.asm:10737-10743, after the stage load. The engine
     * performs entry and {@code initializeStage} in one frame, so without this
     * hold the manager's first 22 stepped frames land on the ROM's fade-to-
     * white frames and {@code Special_stage_rate_timer} runs 22 frames ahead
     * of the ROM for the whole stage.
     * <p>
     * Same shape and the same derivation as {@link #postBootFadeHoldFrames}
     * (which models the mirror-image {@code Pal_FadeFromWhite}, also 22
     * {@code Wait_VSync} iterations), and the same
     * {@code SpecialStageStartupPolicy} split S1 already uses for
     * {@code Sonic1SpecialStageManager.SS_STARTUP_HOLD_TICKS}: FAST callers
     * fast-forward it inside {@code initializeStage}, TRACE_ACCURATE callers
     * frame-step it.
     */
    private int preBootFadeHoldFrames;

    private int postBootFadeHoldFrames;

    /** Whether the boot's palette upload has happened (see initialize). */
    private boolean stagePalettesUploaded;

    // Debug state
    private boolean spriteDebugMode;
    private SpecialStageViewport specialStageViewport = SpecialStageViewport.nativeViewport();

    public Sonic3kSpecialStageManager() {}

    /**
     * Initialize the special stage with the given stage index.
     * ROM: SpecialStage (sonic3k.asm:10621) + sub_85B0 (line 10809)
     *
     * @param stageIndex stage number (0-7)
     * @throws IOException if ROM data loading fails
     */
    public void initialize(int stageIndex) throws IOException {
        initialize(stageIndex, EmeraldRewardKind.CHAOS_EMERALD);
    }

    public void initialize(int stageIndex, EmeraldRewardKind rewardKind) throws IOException {
        initialize(stageIndex, rewardKind, null);
    }

    void initialize(int stageIndex, EmeraldRewardKind rewardKind, PlayerCharacter character) throws IOException {
        blueSpheresStage = null;
        initializeStage(stageIndex, rewardKind, character);
    }

    /**
     * Starts a Blue Spheres stage: the Blue Spheres title sets
     * {@code Blue_spheres_stage_flag}, copies {@code Player_option} to
     * {@code Player_mode} and clears {@code Current_special_stage}
     * (loc_4D008, sonic3k.asm:100741-100751). sub_85B0 then takes
     * the generated layout at loc_86C8.
     */
    public void initializeBlueSpheres(com.openggf.game.sonic3k.bluespheres.S3kBlueSpheresStage stage,
                                      PlayerCharacter character) throws IOException {
        blueSpheresStage = Objects.requireNonNull(stage, "stage");
        initializeStage(0, EmeraldRewardKind.CHAOS_EMERALD, Objects.requireNonNull(character, "character"));
    }

    public boolean isBlueSpheresStage() {
        return blueSpheresStage != null;
    }

    private void initializeStage(int stageIndex, EmeraldRewardKind rewardKind,
                                 PlayerCharacter character) throws IOException {
        pacingOwner.beginEntry();
        java.util.Objects.requireNonNull(rewardKind, "rewardKind");
        LOGGER.info("Initializing S3K special stage " + stageIndex);
        this.currentStage = stageIndex;
        this.initialized = true;
        this.finished = false;
        this.emeraldCollected = false;
        this.superEmeraldMode = false;
        this.ringsCollected = 0;
        this.ringAwardFlags = 0;
        this.frameCounter = 0;
        this.clearRoutine = 0;
        this.clearTimer = 0;
        this.emeraldTimer = 0;
        this.emeraldInteractIndex = -1;
        this.emeraldArtWork = null;
        this.emeraldArtWorkOrdinal = -1;
        this.ringsLeft = 0;
        this.exitSpinStarted = false;
        this.exitWaitFramesRemaining = 0;
        this.firstUpdateCall = true;
        this.entryInputLatch = null;
        // Native setup can finish after the last input poll. Reset before the
        // fade so the physical predecessor survives that masked load.
        tailsAI.initialize();
        this.mainLoopSpritesPublished = false;
        this.preBootFadeHoldFrames = PAL_FADE_TO_WHITE_FRAMES;
        this.postBootFadeHoldFrames = 22;
        this.palFadeDelay = 0;
        this.musicSpedUp = false;

        this.playerCharacter = character != null ? character : resolvePlayerCharacter();
        this.tailsEnabled = (playerCharacter == PlayerCharacter.SONIC_AND_TAILS);
        this.superEmeraldMode = isSuperEmeraldReward(rewardKind);

        this.bannerPhase = 0;
        this.bannerTimer = 0;
        this.bannerOffset = 0;

        collisionQueue.clear();

        if (startupAdmission != NativeLevelLoadPhaseAdmission.IMMEDIATE) {
            if (blueSpheresStage != null || !Sonic3kSpecialStageRomOffsets.areOffsetsVerified()) {
                throw new IllegalStateException("SpecialStage startup requires cartridge-backed stage data");
            }
            Rom cartridge = GameServices.rom().getRom();
            var rom = com.openggf.data.RomByteReader.fromRom(cartridge);
            // SpecialStage (sonic3k.asm:10628-10761), from the mask through the first wait request.
            var inputs = NativeLevelLoadInputs.fromRom(rom,
                    List.of(new NativeLevelLoadInputs.RegionSelection(0x81E8, 0x8490 - 0x81E8)),
                    List.of(currentStage & 7, usesSkLayoutBank(cartridge) ? 1 : 0,
                            playerCharacter.ordinal()));
            startupPending = new PreparedPhase(++startupOrdinal, 1,
                    NativeLevelLoadPhaseAdmission.Phase.SPECIAL_STAGE_SETUP, inputs);
        } else {
            finishStageSetup();
        }
    }

    private void finishStageSetup() throws IOException {
        // Initialize renderer
        if (renderer == null) {
            renderer = new Sonic3kSpecialStageRenderer(GameServices.graphics());
        }
        renderer.setSpecialStageViewport(specialStageViewport);
        looks.close(GameServices.graphics());
        renderer.resetStageGeometryCache();
        palette = new Sonic3kSpecialStagePalette();

        // Load ROM data and cache art patterns
        if (Sonic3kSpecialStageRomOffsets.areOffsetsVerified()) {
            // One atlas flush for the stage's art instead of one upload per tile.
            GraphicsManager art = GameServices.graphics();
            art.beginPatternAtlasBatch();
            try {
                loadRomData();
            } finally {
                art.endPatternAtlasBatch();
            }
        } else {
            LOGGER.warning("S3K SS ROM offsets not verified — using placeholder rendering");
            player.initialize(ANGLE_NORTH, 0x1000, 0x1000, false);
        }

        spheresLeft = grid.countBlueSpheres();

        // Initialize subsystems
        background.initialize(player.getXPos(), player.getYPos());
        hud.initialize();
        banner.initialize();
        tailsAnimTimer = 0;
        tailsMappingFrame = 0;
        tailsJumping = 0;
        tailsJumpHeight = 0;
        tailsJumpVelocity = 0;
        tailsTailsAnimTimer = 0;
        tailsTailsMappingFrame = 1;
    }

    void installSpecialStageStartupAdmission(NativeLevelLoadPhaseAdmission admission) {
        startupAdmission = Objects.requireNonNull(admission, "startup admission");
        startupPending = null;
        startupOrdinal = 0;
    }

    boolean hasRepresentedStartup() {
        return startupAdmission != NativeLevelLoadPhaseAdmission.IMMEDIATE;
    }

    NativeSpecialStageStartup.Phase startupPhase() {
        if (startupPending == null || preBootFadeHoldFrames > 0) {
            return NativeSpecialStageStartup.Phase.NONE;
        }
        return switch (startupPending.phase()) {
            case SPECIAL_STAGE_SETUP -> NativeSpecialStageStartup.Phase.MASKED_SETUP;
            case SPECIAL_STAGE_ENTRY_TAIL -> NativeSpecialStageStartup.Phase.FIRST_WAIT;
            default -> throw new IllegalStateException("unexpected SpecialStage startup phase");
        };
    }

    void continueMaskedSetup() {
        if (startupPhase() != NativeSpecialStageStartup.Phase.MASKED_SETUP) {
            throw new IllegalStateException("SpecialStage masked setup is not ready");
        }
        switch (startupAdmission.next(startupPending)) {
            case HOLD -> { }
            case VINT_0 -> throw new IllegalStateException("interrupt admitted in masked SpecialStage setup");
            case RESUME -> {
                try {
                    finishStageSetup();
                } catch (IOException failure) {
                    throw new UncheckedIOException("SpecialStage startup failed", failure);
                }
                // loc_8454 runs the first sprites pass before its first Wait_VSync.
                update();
                startupPending = new PreparedPhase(startupPending.loadOrdinal(), 2,
                        NativeLevelLoadPhaseAdmission.Phase.SPECIAL_STAGE_ENTRY_TAIL, startupPending.inputs());
            }
        }
    }

    boolean completeFirstWait() {
        if (startupPhase() != NativeSpecialStageStartup.Phase.FIRST_WAIT) {
            throw new IllegalStateException("SpecialStage has no prepared first wait");
        }
        var decision = startupAdmission.next(startupPending);
        boolean routineZero = decision == NativeLevelLoadPhaseAdmission.Decision.VINT_0;
        if (routineZero) {
            decision = startupAdmission.next(startupPending);
        }
        if (decision != NativeLevelLoadPhaseAdmission.Decision.RESUME) {
            throw new IllegalStateException("SpecialStage first wait did not close");
        }
        startupPending = null;
        return routineZero;
    }

    static boolean isSuperEmeraldReward(EmeraldRewardKind rewardKind) {
        return rewardKind == EmeraldRewardKind.SUPER_EMERALD;
    }

    /** Pattern ID base for special stage art (avoids conflicts with level patterns). */
    private static final int SS_PATTERN_BASE = PatternAtlasRange.SPECIAL_STAGE_PLAYFIELD.base();

    private boolean usesSkLayoutBank(Rom cartridge) {
        // sub_85B0 (sonic3k.asm:10845-10865), loc_8630 (sonic3k.asm:10893-10906):
        // SK_alone_flag selects the local layouts even for an ordinary Chaos reward.
        // HPZ sets SK_special_stage_flag. Legacy indices 8-15 also request that bank.
        return superEmeraldMode || currentStage >= 8 || Sonic3kCartridgePolicy.isStandaloneSk(cartridge);
    }

    private void loadPalette(Sonic3kSpecialStagePalette target, boolean skBank) throws IOException {
        // loc_86A2 (sonic3k.asm:10938-10942) applies the same bank decision to the palette.
        boolean skPalettes = skBank;
        int paletteIndex = currentStage & 7;
        if (blueSpheresStage != null) {
            // loc_8798: Blue_spheres_current_stage+2 bits 0-2 pick the palette
            // and bit 3 the +$130 S&K copy.
            skPalettes = blueSpheresStage.skPalette();
            paletteIndex = blueSpheresStage.paletteIndex();
        }
        target.initialize(dataLoader, paletteIndex,
                playerCharacter == PlayerCharacter.KNUCKLES, skPalettes);
    }

    /** The exit loop whitens the live palette in place. Modern needs the colours before that fade,
     * even if the display was first opened or a rewind restored in the middle of it. */
    Sonic3kSpecialStagePalette exitColours() {
        var source = new Sonic3kSpecialStagePalette();
        try {
            loadPalette(source, usesSkLayoutBank(GameServices.rom().getRom()));
            if (emeraldCollected) source.applyEmeraldPalette(dataLoader.getEmeraldPalette(), emeraldColour());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return source;
    }

    /**
     * Load all ROM data: layouts, art, palettes, perspective maps.
     * Caches decompressed patterns into the graphics atlas.
     */
    private void loadRomData() throws IOException {
        dataLoader = Sonic3kSpecialStageDataLoader.create();
        renderer.setPlayerProjectionScalars(dataLoader.getScalarTable());
        GraphicsManager gm = GameServices.graphics();

        Rom rom = GameServices.rom().getRom();
        boolean skBank = blueSpheresStage == null && usesSkLayoutBank(rom);
        renderer.setSphereMappingData(rom.readBytes(Sonic3kSpecialStageRomOffsets.MAP_SPHERE,
                Sonic3kSpecialStageRomOffsets.MAP_SPHERE_SIZE));
        byte[] stageData;
        if (blueSpheresStage != null) {
            // sub_85B0: tst.b Blue_spheres_stage_flag / bne loc_86C8.
            stageData = blueSpheresStage.layout();
        } else if (!skBank) {
            // S3 layouts
            long layoutAddr = Sonic3kSpecialStageRomOffsets.LAYOUT_S3_STAGE_1
                    + (long) currentStage * Sonic3kSpecialStageRomOffsets.LAYOUT_STAGE_SIZE;
            stageData = rom.readBytes(layoutAddr,
                    Sonic3kSpecialStageRomOffsets.LAYOUT_STAGE_SIZE);
        } else {
            // SSLayoutOffs_RAM (sonic3k.asm:10832-10840) indexes decompressed Set 1.
            byte[] layouts = dataLoader.getCompressedLayoutSet(0);
            int skStage = currentStage & 7;
            int offset = skStage * Sonic3kSpecialStageRomOffsets.LAYOUT_STAGE_SIZE;
            stageData = new byte[Sonic3kSpecialStageRomOffsets.LAYOUT_STAGE_SIZE];
            if (offset + stageData.length > layouts.length) {
                throw new IOException("S&K special stage layout missing for index " + skStage);
            }
            System.arraycopy(layouts, offset, stageData, 0, stageData.length);
        }
        // Creator layout services belong to the admitted world, not bootstrap state.
        var world = SessionManager.getCurrentWorldSession();
        var module = world == null ? null : world.getGameModule();
        BlueSphereLayoutPolicy layoutPolicy = module == null ? null
                : module.getGameService(BlueSphereLayoutPolicy.class);
        if (layoutPolicy != null && blueSpheresStage == null) {
            stageData = S3kDifficultyRules.blueSphereLayout(stageData,
                    layoutPolicy.transformLayout(currentStage, stageData.clone()));
        }
        int[] params = grid.loadFromLayoutData(stageData);
        // loc_842C: Blue_spheres_stage_flag selects the 45-second rate timer.
        player.initialize(params[0], params[1], params[2], blueSpheresStage != null);
        spheresLeft = grid.countBlueSpheres();
        ringsLeft = params[3]; // ROM: Special_stage_rings_left from layout trailer
        LOGGER.info("Loaded S3K SS layout for stage " + currentStage +
                ": angle=0x" + Integer.toHexString(params[0]) +
                " pos=(" + Integer.toHexString(params[1]) + "," +
                Integer.toHexString(params[2]) + ")" +
                " spheres=" + spheresLeft);

        // Cache art patterns into the graphics atlas
        int nextBase = SS_PATTERN_BASE;

        // Floor layout art (checkerboard tiles)
        Pattern[] floorPatterns = dataLoader.getLayoutArt();
        renderer.setFloorPatternBase(nextBase);
        for (int i = 0; i < floorPatterns.length; i++) {
            gm.cachePatternTexture(floorPatterns[i], nextBase + i);
        }
        nextBase += floorPatterns.length;
        LOGGER.fine("Cached " + floorPatterns.length + " floor patterns");

        // Sphere art
        Pattern[] spherePatterns = dataLoader.getSphereArt();
        renderer.setSpherePatternBase(nextBase);
        for (int i = 0; i < spherePatterns.length; i++) {
            gm.cachePatternTexture(spherePatterns[i], nextBase + i);
        }
        nextBase += spherePatterns.length;

        // Ring art
        Pattern[] ringPatterns = dataLoader.getRingArt();
        renderer.setRingPatternBase(nextBase);
        for (int i = 0; i < ringPatterns.length; i++) {
            gm.cachePatternTexture(ringPatterns[i], nextBase + i);
        }
        nextBase += ringPatterns.length;

        // Background art
        Pattern[] bgPatterns = dataLoader.getBgArt();
        renderer.setBgPatternBase(nextBase);
        for (int i = 0; i < bgPatterns.length; i++) {
            gm.cachePatternTexture(bgPatterns[i], nextBase + i);
        }
        nextBase += bgPatterns.length;

        // Shadow art
        Pattern[] shadowPatterns = dataLoader.getShadowArt();
        renderer.setShadowPatternBase(nextBase);
        for (int i = 0; i < shadowPatterns.length; i++) {
            gm.cachePatternTexture(shadowPatterns[i], nextBase + i);
        }
        nextBase += shadowPatterns.length;

        // "Get Blue Spheres" text art + arrow art
        // ROM loads GBS art at ART_TILE_GET_BLUE_SPHERES (0x055F) and
        // arrow art at offset 0x199 from that base.
        Pattern[] gbsPatterns = dataLoader.getGetBlueSphereArt();
        Pattern[] gbsArrowPatterns = dataLoader.getGbsArrowArt();
        renderer.setGetBlueSpherePatternBase(nextBase);
        for (int i = 0; i < gbsPatterns.length; i++) {
            gm.cachePatternTexture(gbsPatterns[i], nextBase + i);
        }
        // Load arrow art at offset 0x199 from the GBS base
        for (int i = 0; i < gbsArrowPatterns.length; i++) {
            gm.cachePatternTexture(gbsArrowPatterns[i], nextBase + 0x199 + i);
        }
        nextBase += 0x199 + gbsArrowPatterns.length;

        // Digits art (HUD numbers)
        Pattern[] digitsPatterns = dataLoader.getDigitsArt();
        renderer.setDigitsPatternBase(nextBase);
        for (int i = 0; i < digitsPatterns.length; i++) {
            gm.cachePatternTexture(digitsPatterns[i], nextBase + i);
        }
        nextBase += digitsPatterns.length;

        // Icons art (HUD icons)
        Pattern[] iconsPatterns = dataLoader.getIconsArt();
        renderer.setIconsPatternBase(nextBase);
        for (int i = 0; i < iconsPatterns.length; i++) {
            gm.cachePatternTexture(iconsPatterns[i], nextBase + i);
        }
        nextBase += iconsPatterns.length;

        // Player art (Sonic by default)
        renderer.loadCharacterStageArt();
        palette.bindCharacterContext(renderer.characterPaletteContext());
        palette.bindTailsContext(renderer.tailsPaletteContext());
        Pattern[] playerPatterns = loadPlayerArt();
        renderer.setPlayerPatternBase(nextBase);
        for (int i = 0; i < playerPatterns.length; i++) {
            gm.cachePatternTexture(playerPatterns[i], nextBase + i);
        }
        nextBase += playerPatterns.length;

        // Load perspective maps and pass to renderer
        byte[] perspData = dataLoader.getPerspectiveMaps();
        perspective.loadMaps(perspData);
        renderer.setPerspectiveMaps(perspData);

        // Load floor map (Enigma-decompressed layout map - 9 frames of 40x28 tiles)
        byte[] floorMap = dataLoader.getLayoutEnigmaMap();
        renderer.setFloorMapData(floorMap);

        // Load BG map (Enigma-decompressed starfield - 64x32 tiles)
        byte[] bgMap = dataLoader.getBgEnigmaMap();
        renderer.setBgMapData(bgMap);

        // Load player mapping + DPLC data for sprite rendering.
        // Mapping/DPLC data immediately follows the uncompressed art in ROM.
        long playerMapAddr;
        switch (playerCharacter) {
            case KNUCKLES:
                playerMapAddr = Sonic3kSpecialStageRomOffsets.ART_UNC_KNUCKLES
                        + Sonic3kSpecialStageRomOffsets.ART_UNC_KNUCKLES_SIZE;
                break;
            case TAILS_ALONE:
                playerMapAddr = Sonic3kSpecialStageRomOffsets.ART_UNC_TAILS
                        + Sonic3kSpecialStageRomOffsets.ART_UNC_TAILS_SIZE;
                break;
            default:
                playerMapAddr = Sonic3kSpecialStageRomOffsets.ART_UNC_SONIC
                        + Sonic3kSpecialStageRomOffsets.ART_UNC_SONIC_SIZE;
                break;
        }
        byte[] playerMapData = rom.readBytes(playerMapAddr, 400);
        renderer.setSonicMappingData(playerMapData, playerMapData);

        // Load banner mapping data (Map_GetBlueSpheres at ROM 0x8F5E, ~76 bytes)
        byte[] bannerMapData = rom.readBytes(0x8F5E, 76);
        renderer.setBannerMappingData(bannerMapData);

        // Load HUD number map and template
        byte[] hudNumMap = dataLoader.getHudNumberMap();
        renderer.setHudNumberMap(hudNumMap);
        byte[] hudTemplate = dataLoader.getHudDisplayMap();
        renderer.setHudTemplate(hudTemplate);

        // Load emerald art (KosinskiM compressed)
        Pattern[] emeraldPatterns = superEmeraldMode
                ? dataLoader.getSuperEmeraldArt()
                : dataLoader.getChaosEmeraldArt();
        renderer.setEmeraldPatternBase(nextBase);
        for (int i = 0; i < emeraldPatterns.length; i++) {
            gm.cachePatternTexture(emeraldPatterns[i], nextBase + i);
        }
        nextBase += emeraldPatterns.length;

        // Emerald sprite mappings (MapPtr_A10A entries $0B / $0D). The Super Emerald
        // frames are mirrored multi-piece sprites, so the pieces have to come from the
        // ROM mapping rather than a single rectangular block.
        renderer.setEmeraldMappingData(superEmeraldMode
                ? dataLoader.getSuperEmeraldMap()
                : dataLoader.getChaosEmeraldMap());

        // Load Tails sidekick body art (only for Sonic & Tails mode)
        if (tailsEnabled) {
            byte[] tailsArtData = dataLoader.getTailsArt();
            int tailsPatternCount = tailsArtData.length / Pattern.PATTERN_SIZE_IN_ROM;
            Pattern[] tailsPatterns = new Pattern[tailsPatternCount];
            for (int i = 0; i < tailsPatternCount; i++) {
                tailsPatterns[i] = new Pattern();
                byte[] sub = new byte[Pattern.PATTERN_SIZE_IN_ROM];
                System.arraycopy(tailsArtData, i * Pattern.PATTERN_SIZE_IN_ROM,
                        sub, 0, Pattern.PATTERN_SIZE_IN_ROM);
                tailsPatterns[i].fromSegaFormat(sub);
            }
            renderer.setTailsPatternBase(nextBase);
            for (int i = 0; i < tailsPatterns.length; i++) {
                gm.cachePatternTexture(tailsPatterns[i], nextBase + i);
            }
            nextBase += tailsPatterns.length;

            // Load Tails sidekick mapping data (follows art in Lockon ROM)
            long tailsMapAddr = Sonic3kSpecialStageRomOffsets.ART_UNC_TAILS
                    + Sonic3kSpecialStageRomOffsets.ART_UNC_TAILS_SIZE;
            byte[] tailsMapData = rom.readBytes(tailsMapAddr, 400);
            renderer.setTailsMappingData(tailsMapData, tailsMapData);
        }

        // Load tails appendage art (needed for sidekick Tails or Tails as main player)
        if (tailsEnabled || playerCharacter == PlayerCharacter.TAILS_ALONE) {
            byte[] tailsTailsArtData = dataLoader.getTailsTailsArt();
            int ttPatternCount = tailsTailsArtData.length / Pattern.PATTERN_SIZE_IN_ROM;
            Pattern[] ttPatterns = new Pattern[ttPatternCount];
            for (int i = 0; i < ttPatternCount; i++) {
                ttPatterns[i] = new Pattern();
                byte[] sub = new byte[Pattern.PATTERN_SIZE_IN_ROM];
                System.arraycopy(tailsTailsArtData, i * Pattern.PATTERN_SIZE_IN_ROM,
                        sub, 0, Pattern.PATTERN_SIZE_IN_ROM);
                ttPatterns[i].fromSegaFormat(sub);
            }
            renderer.setTailsTailsPatternBase(nextBase);
            for (int i = 0; i < ttPatterns.length; i++) {
                gm.cachePatternTexture(ttPatterns[i], nextBase + i);
            }
            nextBase += ttPatterns.length;

            // Load tails appendage mapping (follows tails tails art in Lockon ROM)
            long ttMapAddr = Sonic3kSpecialStageRomOffsets.ART_UNC_TAILS_TAILS
                    + Sonic3kSpecialStageRomOffsets.ART_UNC_TAILS_TAILS_SIZE;
            byte[] ttMapData = rom.readBytes(ttMapAddr, 300);
            renderer.setTailsTailsMappingData(ttMapData);
        }
        if (nextBase > S3kSpecialStageSpriteLayer.MASK_PATTERN_BASE) {
            throw new IllegalStateException("Blue Sphere ROM art overlaps its private masked-pattern range");
        }
        // Load scalar table
        byte[] scalars = dataLoader.getScalarTable();
        // Scalars are used by the 3D projection system

        // Load and apply palettes to the graphics manager
        loadPalette(palette, skBank);
        // The palette reaches the shared lines only once the entry
        // Pal_FadeToWhite has elapsed: the ROM loads it inside the masked-
        // interrupt boot (sub_9D5E, sonic3k.asm:12730), after the fade over
        // the level's last frame.
        stagePalettesUploaded = false;

        // Mark art as loaded
        renderer.setArtLoaded(true);

        LOGGER.info("S3K SS art loaded: " + (nextBase - SS_PATTERN_BASE) + " total patterns");
    }

    /**
     * Load player art based on current character.
     */
    private Pattern[] loadPlayerArt() throws IOException {
        byte[] artData;
        switch (playerCharacter) {
            case KNUCKLES:
                artData = dataLoader.getKnucklesArt();
                break;
            case TAILS_ALONE:
                artData = dataLoader.getTailsArt();
                break;
            default:
                artData = dataLoader.getSonicArt();
                break;
        }
        // Convert raw uncompressed art to Pattern array
        int patternCount = artData.length / Pattern.PATTERN_SIZE_IN_ROM;
        Pattern[] patterns = new Pattern[patternCount];
        for (int i = 0; i < patternCount; i++) {
            patterns[i] = new Pattern();
            byte[] subArray = new byte[Pattern.PATTERN_SIZE_IN_ROM];
            System.arraycopy(artData, i * Pattern.PATTERN_SIZE_IN_ROM,
                    subArray, 0, Pattern.PATTERN_SIZE_IN_ROM);
            patterns[i].fromSegaFormat(subArray);
        }
        return patterns;
    }

    /**
     * Consume the entry fade-to-white hold without stepping engine frames.
     * The {@code SpecialStageStartupPolicy.FAST} half of the same split
     * {@code Sonic1SpecialStageProvider} applies to
     * {@code Sonic1SpecialStageManager.advanceToEntryPresentation()}: ordinary
     * interactive entry has no external frame source pacing the ROM's blocking
     * {@code Pal_FadeToWhite} loop, so the hold is retired inside
     * {@code initializeStage}; a BK2-driven (TRACE_ACCURATE) caller drives the
     * 22 real frames itself and must not have them skipped.
     */
    void completeEntryWhiteOut() {
        advanceThroughEntryFade();
        entryInputLatch = new EntryInput(heldButtons, pressedButtons, p2HeldButtons);
    }

    public void advanceThroughEntryFade() {
        preBootFadeHoldFrames = 0;
    }

    /**
     * Returns whether {@code SpecialStage} has reached its reveal boundary: the
     * entry {@code Pal_FadeToWhite} has elapsed, so {@code mus_SpecialStage}
     * (sonic3k.asm:10767) and {@code Pal_FadeFromWhite} may start while the
     * post-boot hold still keeps the stage frozen.
     */
    public boolean isEntryPresentationReady() {
        return initialized && preBootFadeHoldFrames <= 0 && startupPending == null;
    }

    /** Returns whether the entry {@code Pal_FadeToWhite} is still running. */
    public boolean isEntryFadeToWhiteActive() {
        return initialized && preBootFadeHoldFrames > 0;
    }

    /**
     * Update the special stage by one frame.
     * ROM: loc_84C2 (sonic3k.asm:10773) - main loop
     */
    public void update() {
        if (!initialized || finished) {
            return;
        }

        // Entry fade-to-white hold (see preBootFadeHoldFrames javadoc): the
        // ROM has not reached SSInit yet, so no special-stage state exists on
        // these frames -- not even the stepped-frame counter.
        if (preBootFadeHoldFrames > 0) {
            preBootFadeHoldFrames--;
            if (preBootFadeHoldFrames == 0) {
                // SpecialStage masks interrupts after the final fade poll
                // (sonic3k.asm:10621-10628). loc_8454 (sonic3k.asm:10750-10761)
                // runs Process_Sprites before the next Wait_VSync.
                entryInputLatch = new EntryInput(heldButtons, pressedButtons, p2HeldButtons);
            } else {
                // Keep the poll before the latched one for Ctrl_2_pressed at boot.
                tailsAI.pollDuringFade(p2HeldButtons);
            }
            return;
        }
        if (!stagePalettesUploaded) {
            uploadStagePalettes();
        }

        frameCounter++;

        // Entry fade hold (see postBootFadeHoldFrames javadoc): the ROM does
        // not run the special-stage object's per-frame routine at all for a
        // stretch of real, input-polled frames right after entry
        // (Pal_FadeFromWhite, sonic3k.asm:10771, plus loc_84C2's own leading
        // Wait_VSync, sonic3k.asm:10777, before its first Process_Sprites
        // call at sonic3k.asm:10780). frameCounter above still advances --
        // it is comparator-facing stepped-frame bookkeeping, not a ROM RAM
        // field -- but apart from latching the physical pad for the next edge, no
        // sprite, collision, banner, HUD or background may advance here.
        EntryInput bootInput = firstUpdateCall ? entryInputLatch : null;
        if (firstUpdateCall) {
            firstUpdateCall = false;
            entryInputLatch = null;
        } else if (postBootFadeHoldFrames > 0) {
            postBootFadeHoldFrames--;
            tailsAI.pollDuringFade(p2HeldButtons);
            return;
        } else {
            mainLoopSpritesPublished = true;
        }

        pacingOwner.acceptedSample();
        boolean exitLoopIteration = exitSpinStarted;
        // Consume the load latch once, without overwriting the next sampled
        // input. FAST entry has no sampled fade and uses its normal first input.
        int frameHeldButtons = bootInput != null ? bootInput.heldButtons() : heldButtons;
        int framePressedButtons = bootInput != null ? bootInput.pressedButtons() : pressedButtons;
        int frameP2HeldButtons = bootInput != null ? bootInput.p2HeldButtons() : p2HeldButtons;

        // Player movement (includes speed timer, input, velocity, position)
        player.update(frameHeldButtons, framePressedButtons);

        // Grid collision is the TAIL of the movement routine, not a separate
        // later pass. At loc_907E (sonic3k.asm:11502-11503) the player calls
        // sub_9580 (sonic3k.asm:11950), which moves the player and falls
        // into its own jump gate. At loc_9704 (sonic3k.asm:12101-12116) a
        // negative Special_stage_jumping skips the call to sub_972E.
        // Only AFTERWARDS,
        // at loc_911E (sonic3k.asm:11556-11563), does the jump physics land
        // the player and write 0 to Special_stage_jumping.
        //
        // The ordering is load-bearing on the landing frame. When the jump
        // height goes non-negative, sub_9580 has already run for that frame
        // and still observed jumping = $80, so the ROM SKIPS the cell check
        // and consumes the landed-on sphere one frame later. Running the
        // check after updateJump() instead consumes it on the landing frame
        // itself -- one frame early -- and symmetrically misses the check on
        // the jump-launch frame, where the ROM still runs it because
        // Special_stage_jumping is not set until loc_90EE/loc_911E.
        processCollisionIfEligible();

        player.updateJump(framePressedButtons);

        // Update Tails (P2)
        if (tailsEnabled) {
            // loc_92C4 checks the delayed cell independently of manual control.
            tailsAI.sampleCell(grid.getCellAtPosition(player.getXPos(), player.getYPos()));
            boolean spring = tailsAI.shouldAutoSpringJump() && clearRoutine == 0
                    && (tailsJumping & 0x80) == 0 && (player.getAngle() & 0x3F) == 0;
            int tailsInput = tailsAI.update(frameHeldButtons, player.getJumping(), frameP2HeldButtons);
            if (spring) {
                tailsJumpVelocity = Sonic3kSpecialStageConstants.SPRING_JUMP_VELOCITY;
                tailsJumping = 0x81;
                GameServices.audio().playSfx(com.openggf.game.sonic3k.audio.Sonic3kSfx.SPRING.id);
            } else if ((tailsInput & 0x70) != 0 && tailsJumping == 0) {
                tailsJumpVelocity = Sonic3kSpecialStageConstants.JUMP_VELOCITY;
                tailsJumping = 0x80;
                GameServices.audio().playSfx(com.openggf.game.sonic3k.audio.Sonic3kSfx.JUMP.id);
            }
            // Tails jump physics
            if ((tailsJumping & 0x80) != 0) {
                tailsJumpHeight += tailsJumpVelocity;
                if (tailsJumpHeight >= 0) {
                    tailsJumpHeight = 0;
                    tailsJumpVelocity = 0;
                    tailsJumping = 0;
                } else {
                    tailsJumpVelocity += (long) player.getRate() << 4;
                }
            }

            // Tails body animation (same cycle as Sonic)
            tailsAnimTimer = (tailsAnimTimer + (player.getVelocity() >> 5)) & 0xFFFF;
            int frameIdx = (tailsAnimTimer >> 8) & 0xFF;
            if ((frameIdx & 0x80) != 0) frameIdx = (frameIdx + 12) & 0xFF;
            if (frameIdx >= 12) frameIdx = (frameIdx - 12) & 0xFF;
            tailsAnimTimer = (frameIdx << 8) | (tailsAnimTimer & 0xFF);

            int[] animTable = ((tailsJumping & 0x80) != 0)
                    ? Sonic3kSpecialStageConstants.ANIM_JUMP_P2
                    : Sonic3kSpecialStageConstants.ANIM_WALKING;
            if (frameIdx >= animTable.length) frameIdx = animTable.length - 1;
            tailsMappingFrame = animTable[frameIdx];

        }

        // Tails appendage animation — runs for sidekick or Tails as main player
        if (tailsEnabled || playerCharacter == PlayerCharacter.TAILS_ALONE) {
            // ROM: adds 0x2AAA + velocity to 16-bit timer, advances frame on overflow
            tailsTailsAnimTimer = (tailsTailsAnimTimer + 0x2AAA + Math.max(0, player.getVelocity())) & 0xFFFF;
            if (tailsTailsAnimTimer < 0x2AAA + Math.max(0, player.getVelocity())) {
                // Overflow occurred — advance frame
                tailsTailsMappingFrame++;
                if (tailsTailsMappingFrame >= 15) tailsTailsMappingFrame = 1;
            }
        }

        // Update music speed when rate increases.
        // ROM: Change_Music_Tempo writes to zTempoSpeedup in the Z80 driver,
        // which is exactly our SmpsSequencer.speedMultiplier.
        // The ROM value = (0x20 - (rate>>8)) * 2 + 8.
        // Rate 0x1000→40, 0x1400→32, 0x1800→24, 0x2000→8.
        if (player.didRateJustIncrease()) {
            int tempo = player.calculateMusicTempo();
            GameServices.audio().setSpeedMultiplier(tempo);
            musicSpedUp = true;
        }

        // loc_8454 (sonic3k.asm:10745-10753) puts Player_1 before the
        // dynamic banner in Process_Sprites: its start flag affects the next movement.
        // Banner state machine
        boolean bannerTriggeredAdvance = banner.update();
        if (bannerTriggeredAdvance) {
            if (player.getVelocity() == 0) {
                player.setAdvancing(true);
                player.setStarted(true);
            }
        }

        // Collision response queue (ring/sphere animations)
        collisionQueue.update(grid, this::onBlueSphereAnimComplete,
                player.getXPos(), player.getYPos());

        // Ring rotation animation (ROM: Animate_SSRings, sonic3k.asm:12759)
        // Cycles through 3 frames (0, 1, 2) every 8 game frames
        ringAnimTimer--;
        if (ringAnimTimer < 0) {
            ringAnimTimer = 7;
            ringAnimFrame++;
            if (ringAnimFrame >= 3) {
                ringAnimFrame = 0;
            }
        }

        // Clear sequence
        if (clearRoutine > 0) {
            updateClearSequence();
        }

        // During exit spin, fade palette to white.
        // ROM: Pal_fade_delay counts down from 2, calls Pal_ToWhite when < 0,
        // then resets to 2. This calls every 3 frames. Each call increments
        // each color channel by one Mega Drive step (3-bit: 7 steps to max).
        // In 0-255 range: step = ceil(255/7) = 37. Full white in ~21 frames.
        if (exitLoopIteration && player.getFadeTimer() > 0) {
            palFadeDelay--;
            if (palFadeDelay < 0 && palette != null) {
                palFadeDelay = 2;
                // ROM Pal_AddColor2: increments only ONE channel per color per call.
                // Checks R first, then G, then B. Only the first non-maxed channel
                // is incremented. One MD step = 255/7 ≈ 37 in 0-255 range.
                palette.fadeTowardWhiteOneStep(Sonic3kSpecialStagePalette.WHITE_STEP);
                Sonic3kSpecialStagePaletteUploader.cacheAll(GameServices.graphics(), palette.getPalettes());
            }
        }

        // loc_8588 tests Demo_timer, not Special_stage_fade_timer. VInt_1C
        // decrements it before each loc_853E object pass; the spin may still
        // be active when the sixtieth pass returns to SpecialStage_Results.
        if (exitLoopIteration && --exitWaitFramesRemaining == 0) {
            finished = true;
            // Reset music speed on exit
            if (musicSpedUp) {
                GameServices.audio().setSpeedMultiplier(1);
            }
        }

        // Update perspective animation frame
        perspective.updateAnimFrame(player);

        // Palette rotation — cycles palette line 3 colors to animate the floor
        // Skip during exit spin so the fade-to-white isn't overwritten
        if (palette != null && !exitSpinStarted) {
            palette.updateRotation(
                    perspective.getAnimFrame(),
                    perspective.getPaletteFrame(),
                    player.getTurning() < 0);
            // Push updated palette line 3 to graphics manager each frame
            Sonic3kSpecialStagePaletteUploader.cacheLine(GameServices.graphics(), palette.getPalette(3), 3);
        }

        // Background scroll
        background.update(player);

        // HUD update
        hud.update(spheresLeft, ringsShown());
        looks.afterUpdate();
    }

    /**
     * Render the special stage.
     */
    public void draw() {
        if (!initialized) {
            return;
        }

        if (renderer != null) {
            renderer.render(this);
        }
    }

    /** Supplies presentation geometry; gameplay remains in native coordinates. */
    public void setSpecialStageViewport(SpecialStageViewport viewport) {
        this.specialStageViewport = Objects.requireNonNull(viewport, "viewport");
        if (renderer != null) {
            renderer.setSpecialStageViewport(viewport);
        }
    }

    public SpecialStageViewport getSpecialStageViewport() {
        return specialStageViewport;
    }

    /**
     * Handle player 1 input.
     */
    public void handleInput(int heldButtons, int pressedButtons) {
        if (!initialized || finished) {
            return;
        }
        this.heldButtons = heldButtons;
        this.pressedButtons = pressedButtons;
    }

    /**
     * Handle player 2 input (Tails).
     */
    public void handlePlayer2Input(int heldButtons, int logicalButtons) {
        this.p2HeldButtons = heldButtons;
    }

    // ==================== Collision Processing ====================

    /**
     * The tail of the ROM's movement routine sub_9580: skip the cell check
     * while airborne or during the clear sequence, otherwise run it.
     * ROM: sonic3k.asm:12110-12114 --
     * {@code tst.b (Special_stage_jumping).w / bmi.s locret_972C /
     * tst.b (Special_stage_clear_routine).w / bne.s locret_972C /
     * bsr.s sub_972E}. {@code bmi} tests bit 7, so both the normal ($80) and
     * spring ($81) jump states suppress it.
     *
     * <p>Must be called from the sub_9580 position in the frame -- before the
     * jump physics at loc_911E clears {@code Special_stage_jumping} -- see the
     * call site in {@link #update()}.
     *
     * <p>The cell check is also the LAST thing sub_9580 does, so every earlier
     * exit from that routine suppresses it for the frame -- the fade-out
     * rotation's {@code rts} (sonic3k.asm:11958), the mid-turn
     * branch at {@code loc_95BE} (sonic3k.asm:11974-11985), and the bumper's
     * different-cell unlock {@code rts} (loc_96CE, sonic3k.asm:12075).
     * {@link Sonic3kSpecialStagePlayer#reachedCellCheck()} reports whether the
     * routine got that far.
     */
    private void processCollisionIfEligible() {
        if (!player.reachedCellCheck()) {
            return;
        }
        if ((player.getJumping() & 0x80) == 0 && clearRoutine == 0 && !exitSpinStarted) {
            processCollision();
        }
    }

    /**
     * Process collision at the player's current position.
     * ROM: sub_972E (sonic3k.asm:12124)
     */
    private void processCollision() {
        var result = collision.checkCollision(grid, player);

        switch (result.result) {
            case NONE:
                break;

            case BLUE_SPHERE:
                collisionQueue.addBlueSphere(result.gridIndex);
                // loc_97BE requests the sound even when Find_SStageCollisionResponseSlot
                // failed; animation admission does not gate audio (sonic3k.asm:12167-12178).
                GameServices.audio().playSfx(Sonic3kSfx.BLUE_SPHERE.id);
                break;

            case RED_SPHERE:
                if (!exitSpinStarted) {
                    player.setFailed(true);
                    player.setFadeTimer(1);
                    exitSpinStarted = true;
                    exitWaitFramesRemaining = 60;
                    emeraldCollected = false;
                    GameServices.audio().playSfx(Sonic3kSfx.GOAL.id);
                }
                break;

            case BUMPER:
                player.activateBumperLock(result.gridIndex);
                GameServices.audio().playSfx(Sonic3kSfx.BUMPER.id);
                break;

            case RING:
                if (collisionQueue.addRing(result.gridIndex)) {
                    collectRing(result.gridIndex);
                }
                break;

            case SPRING:
                player.springJump();
                GameServices.audio().playSfx(Sonic3kSfx.SPRING.id);
                break;

            case EMERALD:
                collectEmerald();
                break;
        }
    }

    /**
     * Collect a ring at the given grid index.
     * ROM: loc_9822 (sonic3k.asm:12209)
     */
    private void collectRing(int gridIndex) {
        // Ring queue entry already added by caller

        // Track remaining rings from sphere conversion
        if (ringsLeft > 0) {
            ringsLeft--;
            if (ringsLeft == 0) {
                // All rings collected — play PERFECT SFX and show PERFECT banner
                GameServices.audio().playMusicMailboxNativeRequest(Sonic3kSfx.PERFECT.id);
                banner.triggerReEntry(); // Shows "PERFECT" text
            }
        }

        ringsCollected = (ringsCollected + 1) & 0xFFFF;

        if (blueSpheresStage != null) {
            // loc_984C: Blue_spheres_stage_flag branches straight to the
            // sfx_RingRight call, skipping the continue and extra-life awards.
            GameServices.audio().playSfx(Sonic3kSfx.RING_RIGHT.id);
            return;
        }

        // loc_984C / loc_987E / loc_98A0 (sonic3k.asm:12225-12256).
        if (claimRingAward(EXTRA_LIFE_THRESHOLD_CONTINUE, 0x01)) {
            GameServices.gameState().addContinue();
            GameServices.audio().playMusicMailboxNativeRequest(Sonic3kSfx.CONTINUE.id);
        } else if (claimRingAward(EXTRA_LIFE_THRESHOLD_1, 0x02)
                || claimRingAward(EXTRA_LIFE_THRESHOLD_2, 0x04)) {
            NativeGameStateOps.awardByteLife(GameServices.gameState());
            GameServices.audio().playSfx(Sonic3kSfx.RING_LOSS.id);
        } else {
            // ROM: loc_984C seeds sfx_RingRight before the Blue_spheres_stage_flag
            // threshold branch and always calls Play_SFX with that ID
            // (skdisasm/sonic3k.asm:12225-12258), exactly as GiveRing does in a
            // level (sonic3k.asm:35496). The left/right alternation is the Z80
            // driver's, keyed on that raw id (Z80 Sound Driver.asm:1919-1925),
            // so the audio manager alternates this request the same way.
            GameServices.audio().playSfx(Sonic3kSfx.RING_RIGHT.id);
        }
    }

    private boolean claimRingAward(int threshold, int flag) {
        if (ringsCollected < threshold || (ringAwardFlags & flag) != 0) return false;
        ringAwardFlags |= flag;
        return true;
    }

    /**
     * Collect the emerald (player walked into emerald cell).
     * ROM: loc_9CE6 (sonic3k.asm:12700)
     */
    private void collectEmerald() {
        if (blueSpheresStage != null) {
            // loc_9CE6: Blue_spheres_stage_flag skips the emerald count and
            // collected-array writes; the stage still counts as cleared.
            emeraldCollected = true;
        } else {
            publishEmeraldReward();
        }

        clearRoutine = 4; // Skip to completion
        player.setFadeTimer(1);
        exitSpinStarted = true;
        exitWaitFramesRemaining = 60;
        GameServices.audio().playSfx(Sonic3kSfx.GOAL.id);
    }

    /**
     * Called when a blue sphere's collection animation completes.
     * Triggers the sphere-to-ring conversion algorithm.
     */
    private void onBlueSphereAnimComplete(int gridIndex) {
        // Decrement sphere count
        spheresLeft--;

        // Check for stage clear
        if (spheresLeft <= 0) {
            spheresLeft = 0;
            clearRoutine = 1;
            player.setClearRoutineActive(true);
        }

        // Attempt sphere-to-ring conversion
        var convResult = ringConverter.convert(grid, gridIndex);
        if (convResult.converted) {
            spheresLeft -= convResult.blueSpheresConverted;
            if (spheresLeft < 0) spheresLeft = 0;

            // Check for stage clear again after conversion
            if (spheresLeft == 0 && clearRoutine == 0) {
                clearRoutine = 1;
                player.setClearRoutineActive(true);
            }

            GameServices.audio().playSfx(Sonic3kSfx.RING_LOSS.id);
        }
    }

    // Banner is now handled by Sonic3kSpecialStageBanner class

    // ==================== Clear Sequence ====================

    /**
     * Update the stage clear sequence.
     * ROM: sub_9B62 (sonic3k.asm:12566)
     */
    private void updateClearSequence() {
        switch (clearRoutine) {
            case 1: // Fly-away timer
                updateClearFlyaway();
                break;
            case 2: // Wait for emerald art loading
                updateClearEmeraldLoad();
                break;
            case 3: // Player approaches emerald
                updateClearEmeraldApproach();
                break;
        }
    }

    /**
     * Clear routine state 1: fly-away animation.
     * ROM: loc_9B7C (sonic3k.asm:12566)
     */
    private void updateClearFlyaway() {
        if (clearTimer >= CLEAR_TIMER_COMPLETE) {
            // Advance to next state
            clearRoutine = 2;
            // Clear the grid and place emerald
            placeEmerald();
            return;
        }

        clearTimer += 2;
        if (clearTimer == 2) {
            // ROM: sfx_AllSpheres (0x66) plays as SFX over the music.
            // Music continues until the chaos emerald jingle replaces it later.
            GameServices.audio().playSfx(Sonic3kSfx.ALL_SPHERES.id);
        }

        // Accelerate timer after thresholds
        if (clearTimer >= CLEAR_TIMER_ACCEL_1) {
            clearTimer++;
        }
        if (clearTimer >= CLEAR_TIMER_ACCEL_2) {
            clearTimer++;
        }
    }

    /**
     * Place the chaos emerald on the grid ahead of the player.
     * ROM: loc_9BA6 (sonic3k.asm:12589)
     */
    private void placeEmerald() {
        grid.clearAll();

        // Calculate emerald position: ahead of player
        int sin = Sonic3kSpecialStagePlayer.getSine(player.getAngle());
        int cos = Sonic3kSpecialStagePlayer.getCosine(player.getAngle());
        int emeraldX = player.getXPos() - (sin * 8);
        int emeraldY = player.getYPos() - (cos * 8);

        int emeraldIndex = Sonic3kSpecialStageGrid.positionToIndex(emeraldX, emeraldY);
        grid.setCellByIndex(emeraldIndex, superEmeraldMode ? CELL_SUPER_EMERALD : CELL_CHAOS_EMERALD);
        emeraldInteractIndex = emeraldIndex;

        player.setVelocity(CLEAR_VELOCITY);
        emeraldTimer = EMERALD_TIMER_INIT;

        applyEmeraldPalette();
        queueEmeraldArtModule();
    }

    /**
     * ROM {@code loc_9C28}-{@code loc_9C52} (sonic3k.asm:12631-12646) picks the
     * Chaos or Super Emerald KosM archive on {@code SK_special_stage_flag},
     * loads {@code tiles_to_bytes(ArtTile_SStage_Emerald)} into d2 and tail-jumps
     * into {@code Queue_Kos_Module} (2668). With the module FIFO empty that call
     * runs {@code Process_Kos_Module_Queue_Init} straight away (2671, 2694),
     * publishing {@code Kos_modules_left} for {@code loc_9C5C} to poll.
     */
    /**
     * loc_9C08 (sonic3k.asm:12621-12637) copies eight bytes of
     * {@code Pal_SStage_Emeralds} into {@code Normal_palette_line_4+4}, indexed by
     * {@code Current_special_stage}, or by {@code Blue_spheres_current_stage+2}
     * when {@code Blue_spheres_stage_flag} is set.
     */
    private int emeraldColour() {
        return blueSpheresStage != null ? blueSpheresStage.emeraldPaletteIndex() : currentStage;
    }

    private void applyEmeraldPalette() {
        if (palette == null || dataLoader == null) {
            return;
        }
        try {
            palette.applyEmeraldPalette(dataLoader.getEmeraldPalette(), emeraldColour());
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read the special-stage emerald palette", e);
        }
        uploadStagePalettes();
    }

    private void queueEmeraldArtModule() {
        S3kKosModuleQueue queue = emeraldArtQueue();
        if (queue == null) {
            // No S3K runtime art coordinator is installed (non-S3K harnesses and
            // unit fixtures for the SS grid/renderer). Nothing was submitted, so
            // Kos_modules_left reads zero and loc_9C5C releases immediately.
            emeraldArtWork = null;
            emeraldArtWorkOrdinal = -1;
            return;
        }
        try {
            emeraldArtWork = queue.queue(
                    GameServices.rom().getRom(),
                    (int) (superEmeraldMode
                            ? Sonic3kSpecialStageRomOffsets.ART_KOSM_SUPER_EMERALD
                            : Sonic3kSpecialStageRomOffsets.ART_KOSM_CHAOS_EMERALD),
                    ART_TILE_EMERALD);
            emeraldArtWorkOrdinal = emeraldArtWork.ordinal();
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Unable to queue the special-stage emerald art module", e);
        }
    }

    /**
     * Retires the emerald archive once {@code Kos_modules_left} has reached
     * zero. ROM does the equivalent inside {@code Process_Kos_Module_Queue}
     * itself: the last module's DMA (sonic3k.asm:2790-2800) shifts the archive
     * out of {@code Kos_module_queue} (2778-2788). The engine already installed
     * the decompressed emerald patterns when the stage was built (see
     * {@code initialize}'s {@code getChaosEmeraldArt}/{@code getSuperEmeraldArt}
     * upload), so claiming here releases the ledger slot rather than delivering
     * new art.
     */
    private void claimEmeraldArtModule(S3kKosModuleQueue queue) {
        if (queue == null || emeraldArtWorkOrdinal < 0) {
            return;
        }
        if (emeraldArtWork == null) {
            emeraldArtWork = GameServices.hardwareTiming()
                    .pendingHandle(HardwareWorkKind.KOS_MODULE_QUEUE,
                            emeraldArtWorkOrdinal)
                    .orElse(null);
        }
        if (emeraldArtWork != null && queue.isReady(emeraldArtWork)) {
            queue.claim(emeraldArtWork);
        }
        emeraldArtWork = null;
        emeraldArtWorkOrdinal = -1;
    }

    private S3kKosModuleQueue emeraldArtQueue() {
        if (!(GameServices.runtimeArtCoordinatorOrNull()
                instanceof S3kRuntimeArtCoordinator coordinator)) {
            return null;
        }
        return coordinator.moduleQueue();
    }

    /**
     * Clear routine state 2: wait for emerald art to load.
     * ROM: loc_9C5C (sonic3k.asm:12649-12656) -- {@code tst.b
     * Kos_modules_left; bne locret_9C7E} polls every frame and does nothing
     * else (clear_timer and emerald_timer both untouched) until the queued
     * Kosinski module finishes.
     */
    private void updateClearEmeraldLoad() {
        S3kKosModuleQueue queue = emeraldArtQueue();
        if (queue != null && queue.modulesLeft()) {
            return;
        }
        claimEmeraldArtModule(queue);
        clearTimer = 0;
        emeraldTimer--;
        if (emeraldTimer <= 0) {
            clearRoutine = 3;
            GameServices.audio().playMusic(GameMusic.EMERALD);
        }
    }

    /**
     * Clear routine state 3: player approaches and collects emerald.
     * Handled by normal collision detection (EMERALD case).
     * ROM: loc_9C80 (sonic3k.asm:12665)
     */
    private void updateClearEmeraldApproach() {
        // Collision detection handles emerald collection
        // Check if player has reached the emerald
        int playerIndex = Sonic3kSpecialStageGrid.positionToIndex(
                player.getXPos(), player.getYPos());
        if (playerIndex == emeraldInteractIndex) {
            int combined = player.getXPos() | player.getYPos();
            if ((combined & CELL_ALIGN_MASK) == 0) {
                collectEmerald();
            }
        }
    }

    // ==================== Lifecycle ====================

    Sonic3kSpecialStageSnapshot captureRewindSnapshot() {
        if (startupPending != null) {
            throw new IllegalStateException("Cannot capture an in-flight SpecialStage startup");
        }
        if (!initialized) {
            throw new IllegalStateException("Cannot capture S3K special-stage rewind state before initialization");
        }
        GameStateManager gameState = GameServices.gameStateOrNull();
        return new Sonic3kSpecialStageSnapshot(
                currentStage,
                initialized,
                finished,
                emeraldCollected,
                superEmeraldMode,
                ringsCollected,
                ringAwardFlags,
                spheresLeft,
                ringsLeft,
                frameCounter,
                heldButtons,
                pressedButtons,
                p2HeldButtons,
                entryInputLatch,
                clearRoutine,
                clearTimer,
                emeraldTimer,
                emeraldInteractIndex,
                emeraldArtWorkOrdinal,
                exitSpinStarted,
                exitWaitFramesRemaining,
                palFadeDelay,
                musicSpedUp,
                ringAnimTimer,
                ringAnimFrame,
                bannerPhase,
                bannerTimer,
                bannerOffset,
                tailsAnimTimer,
                tailsMappingFrame,
                tailsTailsAnimTimer,
                tailsTailsMappingFrame,
                tailsJumping,
                tailsJumpHeight,
                tailsJumpVelocity,
                tailsEnabled,
                playerCharacter,
                spriteDebugMode,
                useSkLayouts,
                firstUpdateCall,
                mainLoopSpritesPublished,
                preBootFadeHoldFrames,
                postBootFadeHoldFrames,
                gameState != null ? gameState.capture() : null,
                grid.captureRewindSnapshot(),
                player.captureRewindSnapshot(),
                tailsAI.captureRewindSnapshot(),
                collisionQueue.captureRewindSnapshot(),
                ringConverter.captureRewindSnapshot(),
                perspective.captureRewindSnapshot(),
                background.captureRewindSnapshot(),
                hud.captureRewindSnapshot(),
                banner.captureRewindSnapshot(),
                palette != null ? palette.captureRewindSnapshot() : null);
    }

    void restoreRewindSnapshot(Sonic3kSpecialStageSnapshot snapshot) {
        if (startupPending != null) {
            throw new IllegalStateException("Cannot restore an in-flight SpecialStage startup");
        }
        if (!initialized || snapshot == null || !snapshot.initialized()) {
            throw new IllegalStateException("Cannot restore S3K special-stage rewind state before initialization");
        }
        currentStage = snapshot.currentStage();
        initialized = snapshot.initialized();
        finished = snapshot.finished();
        emeraldCollected = snapshot.emeraldCollected();
        superEmeraldMode = snapshot.superEmeraldMode();
        ringsCollected = snapshot.ringsCollected();
        ringAwardFlags = snapshot.ringAwardFlags();
        spheresLeft = snapshot.spheresLeft();
        ringsLeft = snapshot.ringsLeft();
        frameCounter = snapshot.frameCounter();
        heldButtons = snapshot.heldButtons();
        pressedButtons = snapshot.pressedButtons();
        p2HeldButtons = snapshot.p2HeldButtons();
        entryInputLatch = snapshot.entryInputLatch();
        clearRoutine = snapshot.clearRoutine();
        clearTimer = snapshot.clearTimer();
        emeraldTimer = snapshot.emeraldTimer();
        emeraldInteractIndex = snapshot.emeraldInteractIndex();
        emeraldArtWorkOrdinal = snapshot.emeraldArtWorkOrdinal();
        emeraldArtWork = null;
        exitSpinStarted = snapshot.exitSpinStarted();
        exitWaitFramesRemaining = snapshot.exitWaitFramesRemaining();
        palFadeDelay = snapshot.palFadeDelay();
        musicSpedUp = snapshot.musicSpedUp();
        ringAnimTimer = snapshot.ringAnimTimer();
        ringAnimFrame = snapshot.ringAnimFrame();
        bannerPhase = snapshot.bannerPhase();
        bannerTimer = snapshot.bannerTimer();
        bannerOffset = snapshot.bannerOffset();
        tailsAnimTimer = snapshot.tailsAnimTimer();
        tailsMappingFrame = snapshot.tailsMappingFrame();
        tailsTailsAnimTimer = snapshot.tailsTailsAnimTimer();
        tailsTailsMappingFrame = snapshot.tailsTailsMappingFrame();
        tailsJumping = snapshot.tailsJumping();
        tailsJumpHeight = snapshot.tailsJumpHeight();
        tailsJumpVelocity = snapshot.tailsJumpVelocity();
        tailsEnabled = snapshot.tailsEnabled();
        playerCharacter = snapshot.playerCharacter();
        spriteDebugMode = snapshot.spriteDebugMode();
        useSkLayouts = snapshot.useSkLayouts();
        firstUpdateCall = snapshot.firstUpdateCall();
        mainLoopSpritesPublished = snapshot.mainLoopSpritesPublished();
        preBootFadeHoldFrames = snapshot.preBootFadeHoldFrames();
        postBootFadeHoldFrames = snapshot.postBootFadeHoldFrames();

        GameStateManager gameState = GameServices.gameStateOrNull();
        if (gameState != null && snapshot.gameState() != null) {
            gameState.restore(snapshot.gameState());
        }
        grid.restoreRewindSnapshot(snapshot.grid());
        player.restoreRewindSnapshot(snapshot.player());
        tailsAI.restoreRewindSnapshot(snapshot.tailsAi());
        collisionQueue.restoreRewindSnapshot(snapshot.collisionQueue());
        ringConverter.restoreRewindSnapshot(snapshot.ringConverter());
        perspective.restoreRewindSnapshot(snapshot.perspective());
        background.restoreRewindSnapshot(snapshot.background());
        hud.restoreRewindSnapshot(snapshot.hud());
        banner.restoreRewindSnapshot(snapshot.banner());
        if (palette != null && snapshot.palette() != null) {
            palette.restoreRewindSnapshot(snapshot.palette());
            recacheRestoredPaletteForRewind();
        }
        looks.rewind();
        restoreAudioSpeedForRewind();
    }

    private void recacheRestoredPaletteForRewind() {
        // A restore into the entry fade lands before the boot's palette load.
        stagePalettesUploaded = false;
        if (palette == null || preBootFadeHoldFrames > 0) {
            return;
        }
        uploadStagePalettes();
    }

    /** {@code sub_9D5E}'s palette load: the stage palette replaces the level's. */
    private void uploadStagePalettes() {
        stagePalettesUploaded = true;
        if (palette == null) {
            return;
        }
        try {
            Sonic3kSpecialStagePaletteUploader.cacheAll(GameServices.graphics(), palette.getPalettes());
        } catch (IllegalStateException ignored) {
            // Headless unit tests can exercise startup without graphics services.
        }
    }

    private void restoreAudioSpeedForRewind() {
        try {
            GameServices.audio().setSpeedMultiplier(musicSpedUp ? player.calculateMusicTempo() : 1);
        } catch (IllegalStateException ignored) {
            // Headless unit tests can exercise snapshot restore without audio services.
        }
    }

    public boolean isFinished() {
        return finished;
    }

    /**
     * Captures a read-only per-frame comparison snapshot of this manager and its player
     * for trace replay comparison (multi-stage trace run spec addition #3). Pure read,
     * no mutators, no caching. See {@link Sonic3kSpecialStageComparisonState}.
     */
    public Sonic3kSpecialStageComparisonState captureComparisonState() {
        return new Sonic3kSpecialStageComparisonState(
                player.getXPos(),
                player.getYPos(),
                player.getAngle(),
                player.getVelocity(),
                player.getTurning(),
                player.getJumping(),
                player.getFadeTimer(),
                player.isStarted(),
                spheresLeft,
                ringsCollected,
                ringsLeft,
                frameCounter,
                clearRoutine,
                clearTimer,
                player.getRate(),
                player.getRateTimer(),
                perspective.getAnimFrame(),
                finished,
                emeraldCollected);
    }

    /**
     * ROM {@code SK_special_stage_flag}: set by the Big Ring / HPZ pedestal that launched
     * the stage and left standing afterwards, so the Special Stage results screen can tell
     * a Super Emerald run from a Chaos Emerald one. {@link #reset()} deliberately leaves it
     * alone for the same reason — every entry re-sets it from the reward kind.
     */
    public boolean isSuperEmeraldMode() {
        return superEmeraldMode;
    }

    public void reset() {
        pacingOwner.beginEntry();
        startupPending = null;
        if (renderer != null) {
            looks.close(GameServices.graphics());
            renderer.resetStageGeometryCache();
        }
        initialized = false;
        exitSpinStarted = false;
        exitWaitFramesRemaining = 0;
        finished = false;
        emeraldCollected = false;
        ringsCollected = 0;
        ringAwardFlags = 0;
        spheresLeft = 0;
        currentStage = 0;
        frameCounter = 0;
        mainLoopSpritesPublished = false;
        clearRoutine = 0;
        clearTimer = 0;
        emeraldTimer = 0;
        ringsLeft = 0;
        bannerPhase = 0;
        bannerTimer = 0;
        bannerOffset = 0;
        heldButtons = 0;
        pressedButtons = 0;
        entryInputLatch = null;
        collisionQueue.clear();
    }

    public boolean isInitialized() {
        return initialized;
    }

    public int getCurrentStage() {
        return currentStage;
    }

    public boolean hasEmeraldCollected() {
        return emeraldCollected;
    }

    public void setEmeraldCollected(boolean collected) {
        if (collected && blueSpheresStage != null) {
            this.emeraldCollected = true;
        } else if (collected) {
            publishEmeraldReward();
        } else {
            this.emeraldCollected = false;
        }
    }

    private void publishEmeraldReward() {
        emeraldCollected = publishEmeraldReward(
                GameServices.gameState(), currentStage, superEmeraldMode, emeraldCollected);
    }

    static boolean publishEmeraldReward(GameStateManager gameState, int stageIndex,
                                        boolean superEmeraldMode, boolean alreadyPublished) {
        if (alreadyPublished || stageIndex < 0 || stageIndex >= EMERALD_COUNT) {
            return alreadyPublished;
        }
        if (superEmeraldMode) {
            com.openggf.game.sonic3k.S3kEmeraldProgression progression =
                    com.openggf.game.sonic3k.S3kEmeraldProgression.from(gameState);
            if (progression.state(stageIndex)
                    != com.openggf.game.sonic3k.S3kEmeraldProgression.EmeraldState.GRAY_SUPER) {
                return false;
            }
            gameState.markSuperEmeraldCollected(stageIndex);
        } else {
            gameState.markEmeraldCollected(stageIndex);
        }
        return true;
    }

    public int getRingsCollected() {
        return ringsCollected;
    }

    public int getSpheresLeft() {
        return spheresLeft;
    }

    /** What the ring counter says. Blue Spheres counts down the rings that are left (loc_8890, sonic3k.asm:11089-11100). */
    int ringsShown() {
        return blueSpheresStage != null ? ringsLeft : ringsCollected;
    }

    public int getRingsLeft() {
        return ringsLeft;
    }

    // ==================== Accessors for Renderer ====================

    public Sonic3kSpecialStageGrid getGrid() {
        return grid;
    }

    public Sonic3kSpecialStageBackground getBackground() {
        return background;
    }

    public Sonic3kSpecialStageBanner getBanner() {
        return banner;
    }

    public Sonic3kSpecialStagePlayer getPlayer() {
        return player;
    }

    public int getBannerOffset() {
        return bannerOffset;
    }

    public int getBannerPhase() {
        return bannerPhase;
    }

    public int getClearTimer() {
        return clearTimer;
    }

    public int getClearRoutine() {
        return clearRoutine;
    }

    public int getFrameCounter() {
        return frameCounter;
    }

    /** loc_852E (sonic3k.asm:10804-10829) calls Pal_ToWhite on passes 1, 4, 7 and so on. */
    int whiteSteps() {
        return exitSpinStarted ? (60 - exitWaitFramesRemaining + 2) / 3 : 0;
    }

    /** Animate_SSRings (sonic3k.asm:12759-12767) holds each of three poses for eight updates.
     * Put the exact pose in the middle of that exposure. */
    double ringTurn(double fraction) {
        return (ringAnimFrame + (3.5 - ringAnimTimer + fraction) / 8) * Math.PI / 3;
    }

    int touchAge(int cell) {
        return collisionQueue.age(cell);
    }

    public int getRingAnimFrame() {
        return ringAnimFrame;
    }

    public int getTailsMappingFrame() {
        return tailsMappingFrame;
    }

    public boolean isTailsEnabled() {
        return tailsEnabled;
    }

    public PlayerCharacter getPlayerCharacter() {
        return playerCharacter;
    }

    private PlayerCharacter resolvePlayerCharacter() {
        try {
            return S3kRuntimeStates.resolvePlayerCharacter(
                    GameServices.zoneRuntimeRegistry(),
                    GameServices.configuration());
        } catch (Exception e) {
            LOGGER.fine("Falling back to Sonic & Tails player character: " + e.getMessage());
            return PlayerCharacter.SONIC_AND_TAILS;
        }
    }

    public long getTailsJumpHeight() {
        return tailsJumpHeight;
    }

    public int getTailsTailsMappingFrame() {
        return tailsTailsMappingFrame;
    }

    // ==================== Debug Methods ====================

    /** Whether we're using the SK layout set (stages 8-15) vs S3 (0-7). */
    private boolean useSkLayouts = false;

    /**
     * Debug: advance to the next stage within the current layout set.
     * X key in special stage mode.
     */
    public void debugNextStage() {
        int nextStage;
        if (useSkLayouts) {
            nextStage = ((currentStage - 8 + 1) % 8) + 8;
        } else {
            nextStage = (currentStage + 1) % 8;
        }
        LOGGER.info("Debug: switching to stage " + nextStage
                + (useSkLayouts ? " (SK)" : " (S3)"));
        try {
            reset();
            initialize(nextStage);
        } catch (java.io.IOException e) {
            LOGGER.severe("Failed to load stage " + nextStage + ": " + e.getMessage());
        }
    }

    /**
     * Debug: toggle between S3 and SK layout sets.
     * Z key in special stage mode.
     */
    public void debugToggleLayoutSet() {
        useSkLayouts = !useSkLayouts;
        int newStage = useSkLayouts ? 8 : 0;
        LOGGER.info("Debug: switching to " + (useSkLayouts ? "SK" : "S3")
                + " layout set, stage " + newStage);
        try {
            reset();
            initialize(newStage);
        } catch (java.io.IOException e) {
            LOGGER.severe("Failed to load stage " + newStage + ": " + e.getMessage());
        }
    }

    public boolean isSpriteDebugMode() {
        return spriteDebugMode;
    }

    public void toggleSpriteDebugMode() {
        spriteDebugMode = !spriteDebugMode;
    }

    public void cyclePlaneDebugMode() {
        // TODO Phase 4
    }

    public com.openggf.game.SpecialStageDebugProvider getDebugProvider() {
        return null;
    }

    public boolean isAlignmentTestMode() {
        return false;
    }

    public void toggleAlignmentTestMode() {}

    public void adjustAlignmentOffset(int delta) {}

    public void adjustAlignmentSpeed(double delta) {}

    public void toggleAlignmentStepMode() {}

    public void renderAlignmentOverlay(int viewportWidth, int viewportHeight) {}

    public void renderLagCompensationOverlay(int viewportWidth, int viewportHeight) {}

    public void setLagCompensation(double factor) {}
}
