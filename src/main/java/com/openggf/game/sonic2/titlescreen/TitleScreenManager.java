package com.openggf.game.sonic2.titlescreen;

import com.openggf.game.presentation.TitleCharacterPresentation;
import com.openggf.game.CharacterPresentation.Host;
import com.openggf.game.CharacterPresentation.TitlePart;

import com.openggf.control.InputHandler;
import com.openggf.control.TouchControlContext;
import com.openggf.control.PlayerInputState;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.options.Sonic2NativeModeProvider;
import com.openggf.game.sonic2.scroll.Sonic2Ripple;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.audio.Sonic2SmpsConstants;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.titlescreen.SegaPaletteFade;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PresentationGraphicsAccess;
import com.openggf.level.Palette;
import com.openggf.level.PatternDesc;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteFramePiece;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpritePieceRenderer;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import static com.openggf.platform.gl.GL.glClearColor;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.resources.Sonic2PlcService;

import static com.openggf.control.InputHandlerInternalAccess.nativeMenuKeyPressed;

/**
 * Manages the Sonic 2 Title Screen with full intro animation.
 *
 * <p>Implements the Obj0E animation state machine from the disassembly, including:
 * <ul>
 *   <li>Sonic and Tails emerging from behind the emblem</li>
 *   <li>Flashing star sparkle effects at various positions</li>
 *   <li>Falling star after intro completes</li>
 *   <li>Water ripple scroll effect on bottom rows</li>
 *   <li>Star palette cycling</li>
 *   <li>Skip-intro on Start press</li>
 * </ul>
 *
 * <p>From the disassembly (SwScrl_Title):
 * <ul>
 *   <li>Lines 0-159 (rows 0-19): No horizontal scroll</li>
 *   <li>Lines 160-191 (rows 20-23): Scroll at -(Camera_X_pos) >> 2</li>
 *   <li>Lines 192-207 (rows 24-25): Scroll + ripple effect</li>
 * </ul>
 */
public class TitleScreenManager implements TitleScreenProvider, com.openggf.control.NativeTouchMenu,
        com.openggf.game.internal.TitleAttractDemo.TitleClock {
    @Override public boolean showsChoices() { return state == State.ACTIVE && introComplete; }

    @Override public TouchControlContext touchContext() {
        return showsChoices() ? TouchControlContext.TITLE_CHOICES : TouchControlContext.TITLE;
    }

    private TitleCharacterPresentation titleLead;
    private TitleCharacterPresentation titleSidekick;
    private boolean titleCharactersResolved;
    private void resolveTitleCharacters() {
        if (titleCharactersResolved) return;
        titleCharactersResolved = true;
        titleLead = TitleCharacterPresentation.configured(Host.S2, false);
        titleSidekick = TitleCharacterPresentation.configured(Host.S2, true);
        // Exchange presentation owners, never object state or native drawing passes.
        if (titleLead != null && titleSidekick != null && titleLead.swapsS2Slots()) {
            var originalLead = titleLead;
            titleLead = titleSidekick;
            titleSidekick = originalLead;
        }
    }

    private static final Logger LOGGER = Logger.getLogger(TitleScreenManager.class.getName());

    private static TitleScreenManager instance;

    private final SonicConfigurationService configService;
    private final TitleScreenDataLoader dataLoader = new TitleScreenDataLoader();
    private final PatternDesc reusableDesc = new PatternDesc();

    private State state = State.INACTIVE;

    // Scrolling - camera starts at -0x280 per disassembly line 4447
    private int cameraX = -0x280;
    private int frameCounter = 0;
    private int attractTitleTicks;

    // Fade timing
    private int fadeTimer = 0;
    private int competitionExitFadePass;
    private static final int FADE_DURATION = 22;
    private static final Palette CLEARED_PALETTE = new Palette();

    // Intro text timing (from disassembly: Pal_FadeFromBlack ~22 frames, hold, Pal_FadeToBlack ~22 frames)
    private int introTextTimer = 0;
    private static final int INTRO_TEXT_FADE_DURATION = 22;
    private static final int INTRO_TEXT_HOLD_DURATION = 96;
    private boolean creditTextCached = false;
    private int segaLogoTimer = 0;
    private boolean segaPcmStarted = false;
    private SegaLogoPhase segaLogoPhase = SegaLogoPhase.VISUAL;
    private int segaEndWaitTimer = 0;
    // SegaScreen loads PalID_SEGA directly with PalLoad_Now before ObjB0
    // (s2.asm:4158-4170). Its earlier fade belongs to the previous screen.
    private SegaLogoFadePhase segaLogoFadePhase = SegaLogoFadePhase.ACTIVE;
    private int segaLogoFadeTimer = 0;
    private static final int SEGA_LOGO_FADE_FRAMES = 22;
    // Existing visual approximation; native ObjB0/load costs remain separate.
    private static final int SEGA_LOGO_VISUAL_FRAMES = 106;
    private static final int SEGA_LOGO_PCM_WINDOW_FRAMES = 180;
    private static final int SEGA_SONIC_RUN_LEFT_FRAMES = 12;
    private static final int SEGA_SONIC_MID_WIPE_FRAMES = 42;
    private static final int SEGA_SONIC_RUN_RIGHT_START = SEGA_SONIC_RUN_LEFT_FRAMES + SEGA_SONIC_MID_WIPE_FRAMES;
    private static final int SEGA_SONIC_RUN_RIGHT_FRAMES = 12;

    private enum SegaLogoFadePhase {
        ACTIVE,
        FADING_OUT
    }

    private enum SegaLogoPhase {
        VISUAL,
        EXTRA_VINT,
        END_WAIT
    }

    record SegaGiantSonicPose(int localFrame, int centerX, boolean hFlip) {
    }

    // Screen dimensions
    private static final int SCREEN_WIDTH = 320;
    private static final int SCREEN_HEIGHT = 224;

    // Scroll boundary (lines 0-159 are static, 160+ scroll)
    private static final int SCROLL_START_ROW = 20;  // line 160 / 8
    // Front logo occlusion starts around row 13 in the center and curves lower
    // toward the edges. Values are in screen pixels for a smoother curve.
    private static final int LOGO_OCCLUSION_BASE_Y = 13 * 8;
    private static final int LOGO_OCCLUSION_CURVE_PIXELS = 16;
    private static final int LOGO_OCCLUSION_COLUMN_WIDTH = 2;

    // Palette fade timing (from ObjC9 palette changer subtype 0 in disassembly)
    // Emblem palette (line 3) fades from black starting at frame 56: 21 steps × 2 frames = 42 frames
    private static final int EMBLEM_FADE_START = 56;
    private static final int EMBLEM_FADE_FRAMES = 42;

    private PresentationGraphicsAccess.Batch regions;

    // Sprite rendering
    private PatternSpriteRenderer spriteRenderer;
    private List<SpriteMappingFrame> titleMappingFrames;
    private boolean spritesInitialized = false;
    private boolean titlePlcPending;
    private boolean competitionMenuReady;
    private static final int CHOICES_X = 168;
    private static final int CHOICES_Y = 204;
    private final RowTap rowTap = new RowTap();
    private boolean japaneseGraphics;
    private int titleSelection;

    @Override
    public Tap tapChoice(int x, int y) {
        if (!showsChoices()) return Tap.IGNORED;
        for (SpriteMappingPiece piece : nativeMenuPieces()) {
            int left = xOffset() + CHOICES_X + piece.xOffset();
            int top = CHOICES_Y + piece.yOffset();
            if (x < left || x >= left + piece.widthTiles() * 8
                    || y < top || y >= top + piece.heightTiles() * 8) continue;
            int row;
            if (competitionMenuReady && titleSelection == 2) row = 2;
            else if (piece.yOffset() < 0) row = 0;
            else row = competitionMenuReady ? 1 : 2;
            if (rowTap.confirms(row, titleSelection)) return Tap.CONFIRM_WITH_START;
            titleSelection = row;
            return Tap.SELECTED;
        }
        return Tap.IGNORED;
    }

    private TitleScreenAction exitAction = TitleScreenAction.OTHER;

    /** Parent activates the retail three-selection menu only after competition is playable. */
    public void setNativeMenuAvailability(boolean competitionReady) {
        competitionMenuReady = competitionReady;
        if (!competitionReady && titleSelection == 1) {
            titleSelection = 0;
        }
    }

    /** Retail Title_screen_option: 0=one player, 1=competition, 2=options. */
    public int getNativeMenuSelection() { return titleSelection; }

    // --- Intro animation state ---
    private boolean introComplete = false;
    private boolean musicPlaying = false;
    private boolean sonicPaletteLoaded = false;

    // Sparkle sound: per-index guard ensures each position plays at most once.
    // Index 0 = init, indices 1-9 = the 9 flashing star positions.
    private final boolean[] sparklePlayedAt = new boolean[10];

    // Animated sprite state
    private final AnimatedSprite sonicSprite = new AnimatedSprite();
    private final AnimatedSprite tailsSprite = new AnimatedSprite();
    private final AnimatedSprite sonicHandSprite = new AnimatedSprite();
    private final AnimatedSprite tailsHandSprite = new AnimatedSprite();
    private final AnimatedSprite flashingStarSprite = new AnimatedSprite();
    private final AnimatedSprite fallingStarSprite = new AnimatedSprite();
    private final AnimatedSprite logoTopSprite = new AnimatedSprite();

    public TitleScreenManager() {
        this(null, new Sonic2Ripple());
    }

    TitleScreenManager(SonicConfigurationService configService) {
        this(configService, new Sonic2Ripple());
    }

    public TitleScreenManager(SonicConfigurationService configService, Sonic2Ripple ripple) {
        this.configService = configService;
        this.ripple = ripple;
    }

    private SonicConfigurationService configuration() {
        return configService != null ? configService : GameServices.configuration();
    }

    // -----------------------------------------------------------------------
    // Widescreen helpers
    // -----------------------------------------------------------------------

    /**
     * Current projection viewport width in game pixels (320 native, wider in
     * widescreen). Falls back to {@link #SCREEN_WIDTH} when headless.
     */
    private int viewportWidth() {
        try {
            int w = GameServices.graphics().getProjectionWidth();
            return w > 0 ? w : SCREEN_WIDTH;
        } catch (Exception ignored) {
            return SCREEN_WIDTH;
        }
    }

    /**
     * Horizontal offset that centres the 320-wide foreground (logo, sprites,
     * text) in the viewport. Zero at native 320 — byte-identical. The background
     * plane (Plane B) is instead extended to fill the full width, so it does not
     * use this offset.
     */
    private int xOffset() {
        return (viewportWidth() - SCREEN_WIDTH) / 2;
    }

    /**
     * Maps a projection-space X span {@code [mdX, mdX+mdW)} to a window-space
     * scissor span {@code [x, x+width)} using the active viewport. Returns null
     * when the span is fully clipped. Pure function — unit-tested.
     *
     * @param projWidth the live projection width the viewport represents
     */
    public static int[] scissorXSpan(int mdX, int mdW, int projWidth, int vpX, int vpW) {
        int clippedX = Math.max(0, mdX);
        int clippedX2 = Math.min(projWidth, mdX + mdW);
        if (clippedX2 <= clippedX) {
            return null;
        }
        float scaleX = (float) vpW / projWidth;
        int x = vpX + (int) Math.floor(clippedX * scaleX);
        int width = Math.max(1, (int) Math.ceil((clippedX2 - clippedX) * scaleX));
        return new int[] {x, width};
    }

    // Animation frame sequences (from Ani_obj0E in disassembly)
    // Ani_obj0E_Sonic: duration=1, frames: 5, 6, 7, 8, end ($FA)
    // fixBugs=0 retains the prototype pose. The optional fix omits it.
    private static final int[] ANIM_SONIC = {5, 6, 7, 8};
    // Ani_obj0E_Tails: duration=1, frames: 0, 1, 2, 3, 4, end ($FA)
    private static final int[] ANIM_TAILS = {0, 1, 2, 3, 4};
    // Ani_obj0E_FlashingStar: duration=1, frames: 0xC, 0xD, 0xE, 0xD, 0xC, end ($FA)
    private static final int[] ANIM_FLASHING_STAR = {0x0C, 0x0D, 0x0E, 0x0D, 0x0C};
    // Ani_obj0E_FallingStar: duration=3, frames: 0xC, 0xF, loop ($FF)
    private static final int[] ANIM_FALLING_STAR = {0x0C, 0x0F};

    // Position arrays from disassembly (VDP coords, subtract 128 for screen coords)
    // Sonic moves every 4 frames through these positions
    private static final int[][] SONIC_POSITIONS = {
            {128 + 136, 128 + 80},
            {128 + 128, 128 + 64},
            {128 + 120, 128 + 48},
            {128 + 118, 128 + 38},
            {128 + 122, 128 + 30},
            {128 + 128, 128 + 26},
            {128 + 132, 128 + 25},
            {128 + 136, 128 + 24},
    };

    // Tails moves every 4 frames through these positions
    private static final int[][] TAILS_POSITIONS = {
            {128 + 87, 128 + 72},
            {128 + 83, 128 + 56},
            {128 + 78, 128 + 44},
            {128 + 76, 128 + 38},
            {128 + 74, 128 + 34},
            {128 + 73, 128 + 33},
            {128 + 72, 128 + 32},
    };

    // Flashing star positions (9 positions)
    private static final int[][] FLASHING_STAR_POSITIONS = {
            {128 + 90,  128 + 114},
            {128 + 240, 128 + 120},
            {128 + 178, 128 + 177},
            {128 + 286, 128 + 34},
            {128 + 64,  128 + 99},
            {128 + 256, 128 + 96},
            {128 + 141, 128 + 187},
            {128 + 64,  128 + 43},
            {128 + 229, 128 + 135},
    };

    // Sonic hand positions (3 positions, cycles every 4 frames)
    private static final int[][] SONIC_HAND_POSITIONS = {
            {128 + 195, 128 + 65},
            {128 + 192, 128 + 66},
            {128 + 193, 128 + 65},
    };

    // Tails hand positions (2 positions, cycles every 4 frames)
    private static final int[][] TAILS_HAND_POSITIONS = {
            {128 + 140, 128 + 80},
            {128 + 141, 128 + 81},
    };

    private final Sonic2Ripple ripple;

    // CyclingPal_TitleStar palette data (6 colors from "Title Star Cycle.bin")
    // Sega format: 0x0BBB where B = blue, G = green, R = red (each 0-E in steps of 2)
    private static final int[] CYCLING_PAL_TITLE_STAR = {
            0x0E64, 0x0E86, 0x0E64, 0x0EA8, 0x0E64, 0x0ECA,
    };
    private int starCycleIndex = 0;

    // Sonic sub-state tracking
    private int sonicSubState = 0;
    private int sonicAnimFrame = 0;
    private int sonicAnimDuration = 0;

    // Tails sub-state tracking
    private int tailsSubState = 0;
    private int tailsAnimFrame = 0;
    private int tailsAnimDuration = 0;

    // Flashing star sub-state
    private int flashingStarSubState = 0;
    private int flashingStarAnimFrame = 0;
    private int flashingStarAnimDuration = 0;
    private int flashingStarPosIndex = 0;
    private int flashingStarWaitCounter = 0;
    private boolean flashingStarVisible = false;

    // Falling star
    private int fallingStarAnimFrame = 0;
    private int fallingStarAnimDuration = 0;
    private int fallingStarLifetime = 0;

    // Sonic hand sub-state
    private int sonicHandPosIndex = 0;
    private int sonicHandPosCounter = 0;

    // Tails hand sub-state
    private int tailsHandPosIndex = 0;
    private int tailsHandPosCounter = 0;

    public static synchronized TitleScreenManager getInstance() {
        if (instance == null) {
            instance = new TitleScreenManager();
        }
        return instance;
    }

    @Override
    public void initialize() {
        rowTap.clear();
        japaneseGraphics = configuration().getBoolean(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS);
        titleCharactersResolved = false; titleLead = null; titleSidekick = null;
        clearCompetitionExitPalette();
        LOGGER.info("Initializing title screen");

        // SegaScreen (s2.asm:4095-4099) submits MusID_Stop through PlayMusic.
        GameServices.audio().playMusicMailboxNativeRequest(Sonic2SmpsConstants.CMD_STOP_ALL);

        // Load data if not already loaded
        if (!dataLoader.isDataLoaded()) {
            dataLoader.loadData();
        }

        titlePlcPending = !queueTitlePlc();

        // Force palette re-upload on next draw
        dataLoader.resetCache();

        state = State.SEGA_LOGO;
        fadeTimer = 0;
        introTextTimer = 0;
        segaLogoTimer = 0;
        segaPcmStarted = false;
        segaLogoPhase = SegaLogoPhase.VISUAL;
        segaEndWaitTimer = 0;
        segaLogoFadePhase = SegaLogoFadePhase.ACTIVE;
        segaLogoFadeTimer = 0;
        creditTextCached = false;
        cameraX = -0x280;  // From disassembly: move.w #-$280,(Camera_X_pos).w
        frameCounter = 0;
        attractTitleTicks = 0;
        introComplete = false;
        musicPlaying = false;
        sonicPaletteLoaded = false;
        starCycleIndex = 0;
        spritesInitialized = false;
        // Obj0F_Init (s2.asm:27194-27202) discards a retained OPTIONS selection.
        titleSelection &= 1;
        if (!competitionMenuReady) {
            titleSelection = 0;
        }
        exitAction = TitleScreenAction.OTHER;

        // Reset all animated sprites
        sonicSprite.reset();
        tailsSprite.reset();
        sonicHandSprite.reset();
        tailsHandSprite.reset();
        flashingStarSprite.reset();
        fallingStarSprite.reset();
        logoTopSprite.reset();

        // Reset sub-states
        sonicSubState = 0;
        sonicAnimFrame = 0;
        sonicAnimDuration = 0;
        tailsSubState = 0;
        tailsAnimFrame = 0;
        tailsAnimDuration = 0;
        flashingStarSubState = 0;
        flashingStarAnimFrame = 0;
        flashingStarAnimDuration = 0;
        flashingStarPosIndex = 0;
        flashingStarWaitCounter = 0;
        flashingStarVisible = false;
        fallingStarAnimFrame = 0;
        fallingStarAnimDuration = 0;
        fallingStarLifetime = 0;
        sonicHandPosIndex = 0;
        sonicHandPosCounter = 0;
        tailsHandPosIndex = 0;
        tailsHandPosCounter = 0;
        java.util.Arrays.fill(sparklePlayedAt, false);

        // Initialize Sonic at starting position (below emblem, hidden)
        sonicSprite.active = true;
        sonicSprite.mappingFrame = 5;
        sonicSprite.x = 128 + 144;
        sonicSprite.y = 128 + 96;

        // Initialize flashing star at first position
        // From disasm Obj0E_FlashingStar_Init: position (128+128, 128+40), counter=4
        flashingStarSprite.active = true;
        flashingStarSprite.mappingFrame = 0x0C;
        flashingStarSprite.x = 128 + 128;
        flashingStarSprite.y = 128 + 40;
        flashingStarSubState = 0; // animate first
        flashingStarWaitCounter = 4; // from disasm: Init sets counter=4 (first wait is shorter)

        // Obj0E_LogoTop_Init (s2.asm:26658-26665) adds the TM piece overseas.
        logoTopSprite.active = true;
        logoTopSprite.mappingFrame = japaneseGraphics ? 0x0A : 0x0B;
        logoTopSprite.x = 128 + 160;  // 128 + 320/2
        logoTopSprite.y = 128 + 104;

        LOGGER.info("Title screen initialized, entering SEGA_LOGO state");
    }

    private boolean queueTitlePlc() {
        try {
            Sonic2PlcService plcService = GameServices.module().getGameService(Sonic2PlcService.class);
            if (plcService != null) {
                plcService.transact(Sonic2PlcService.replaceOperation(0));
            }
            return true;
        } catch (Exception ignored) {
            // The presentation renderer also runs without a gameplay module in focused tests.
            return false;
        }
    }

    @Override
    public void update(InputHandler input) {
        if (titlePlcPending) {
            titlePlcPending = !queueTitlePlc();
            if (titlePlcPending) return;
        }
        switch (state) {
            case SEGA_LOGO -> updateSegaLogo(input);
            case INTRO_TEXT_FADE_IN -> updateIntroTextFadeIn(input);
            case INTRO_TEXT_HOLD -> updateIntroTextHold(input);
            case INTRO_TEXT_FADE_OUT -> updateIntroTextFadeOut(input);
            case FADE_IN -> updateFadeIn(input);
            case ACTIVE -> updateActive(input);
            case EXITING -> {
                if (competitionExitPalette() && competitionExitFadePass < FADE_DURATION) competitionExitFadePass++;
            }
            case INACTIVE -> { }
        }
    }

    private void updateSegaLogo(InputHandler input) {
        if (updateSegaLogoFadeOut()) {
            return;
        }

        if (segaLogoPhase == SegaLogoPhase.EXTRA_VINT) {
            // SegaScreen waits through one more Vint_SEGA after ObjB0 submits
            // the chant, then seeds the end timer (s2.asm:4189-4191). This is
            // the next admitted title iteration, not a PCM completion query:
            // muted or unavailable audio cannot hold the native screen loop.
            segaLogoPhase = SegaLogoPhase.END_WAIT;
            segaEndWaitTimer = SEGA_LOGO_PCM_WINDOW_FRAMES;
            return;
        }
        if (segaLogoPhase == SegaLogoPhase.END_WAIT) {
            // The following iteration belongs to Vint_PCM, whose first pass
            // decrements the freshly seeded timer before Sega_WaitEnd tests it.
            if (segaEndWaitTimer > 0) {
                segaEndWaitTimer--;
            }
            // Sega_WaitEnd tests Start from either controller, never face
            // buttons (s2.asm:4198-4201). Menu confirmation is independent.
            boolean startPressed = input.logical().player1().startPressed()
                    || input.logical().player2().startPressed();
            if (segaEndWaitTimer == 0 || startPressed) {
                beginSegaLogoFadeOut();
            }
            return;
        }

        segaLogoTimer++;
        int visualFrames = SEGA_LOGO_VISUAL_FRAMES + segaRun1EntryExtraFrames(viewportWidth());
        if (!segaPcmStarted && segaLogoTimer >= visualFrames) {
            segaPcmStarted = true;
            GameServices.audio().playMusic(Sonic2SmpsConstants.CMD_SEGA);
            segaLogoPhase = SegaLogoPhase.EXTRA_VINT;
        }
    }

    private boolean updateSegaLogoFadeOut() {
        if (segaLogoFadePhase != SegaLogoFadePhase.FADING_OUT) {
            return false;
        }
        segaLogoFadeTimer++;
        if (segaLogoFadeTimer < SEGA_LOGO_FADE_FRAMES) {
            return true;
        }
        beginIntroTextScreen();
        segaLogoFadePhase = SegaLogoFadePhase.ACTIVE;
        segaLogoFadeTimer = 0;
        return true;
    }

    private void beginSegaLogoFadeOut() {
        if (segaLogoFadePhase == SegaLogoFadePhase.FADING_OUT) {
            return;
        }
        // TitleScreen (s2.asm:4238-4247) submits MusID_Stop before fading.
        // zPlaySegaSound (s2.sounddriver.asm:1603-1638) exits when QueueToPlay changes.
        GameServices.audio().playMusicMailboxNativeRequest(Sonic2SmpsConstants.CMD_STOP_ALL);
        segaLogoFadePhase = SegaLogoFadePhase.FADING_OUT;
        segaLogoFadeTimer = 0;
    }

    @Override public int attractTitleTicks() { return attractTitleTicks; }

    @Override
    public void initializeDirectTitle() {
        rowTap.clear();
        initialize();
        beginIntroTextScreen();
    }

    private void beginIntroTextScreen() {
        segaLogoTimer = 0;
        segaPcmStarted = false;
        segaLogoPhase = SegaLogoPhase.VISUAL;
        segaEndWaitTimer = 0;
        introTextTimer = 0;
        state = State.INTRO_TEXT_FADE_IN;
        LOGGER.info("SEGA screen complete, entering INTRO_TEXT_FADE_IN state");
    }

    /**
     * Preserve the host's introductory text/SEGA shortcut. Obj0F uses nativeStartPressed instead.
     */
    private static boolean confirmPressed(InputHandler input, int jumpKey) {
        return nativeMenuKeyPressed(input, jumpKey) || input.logical().menuAccept()
                || input.logical().player2().startPressed();
    }

    private static boolean nativeStartPressed(InputHandler input) {
        return input.logical().player1().startPressed() || input.logical().player2().startPressed();
    }

    private void skipIntroText() {
        introTextTimer = 0;
        creditTextCached = false;
        // Force palette re-upload for main title screen
        dataLoader.resetCache();
        beginTitleFadeIn();
        LOGGER.info("Intro text skipped, entering FADE_IN state");
    }

    private void updateIntroTextFadeIn(InputHandler input) {
        // TitleScreen fades the text, loads assets with interrupts disabled,
        // then fades out; none of those owners tests controller input
        // (s2.asm:4289-4330). The existing hold approximation is separate.
        introTextTimer++;
        if (introTextTimer >= INTRO_TEXT_FADE_DURATION) {
            introTextTimer = 0;
            state = State.INTRO_TEXT_HOLD;
            LOGGER.fine("Intro text entered HOLD state");
        }
    }

    private void updateIntroTextHold(InputHandler input) {
        introTextTimer++;
        if (introTextTimer >= INTRO_TEXT_HOLD_DURATION) {
            introTextTimer = 0;
            state = State.INTRO_TEXT_FADE_OUT;
            LOGGER.fine("Intro text entered FADE_OUT state");
        }
    }

    private void updateIntroTextFadeOut(InputHandler input) {
        introTextTimer++;
        if (introTextTimer >= INTRO_TEXT_FADE_DURATION) {
            introTextTimer = 0;
            creditTextCached = false;
            // Force palette re-upload for main title screen
            dataLoader.resetCache();
            // The last Vint_Fade sample survives the following map load.
            // TitleScreen (s2.asm:4402-4417) clears Ctrl_1 only before its
            // initial RunObjects, so only the retained P2 edge reaches Obj0E.
            beginTitleFadeIn(input.logical().player2().startPressed());
            LOGGER.info("Intro text complete, entering FADE_IN state");
        }
    }

    /**
     * Enters the title-screen fade-in. In the ROM the intro text has already
     * faded to black by this point and {@code TitleScreen} spawns the intro
     * object and runs it for one frame before {@code Pal_FadeFromBlack};
     * On the ordinary path {@code Obj0E_Sonic_Init} plays {@code SndID_Sparkle}
     * on that frame, so the twinkle is heard on the black screen as the title
     * starts to fade in, not when the credit text appears. A retained P2 Start
     * takes the final-state branch before that initialization.
     */
    private void beginTitleFadeIn() {
        beginTitleFadeIn(false);
    }

    private void beginTitleFadeIn(boolean retainedP2Start) {
        state = State.FADE_IN;
        fadeTimer = 0;
        // Obj0E_Sonic (s2.asm:26325-26338) runs once before the global fade.
        // Its skip branch precedes Sonic_Init, including that routine's sound.
        frameCounter = 1;
        updateIntroAnimation(retainedP2Start);
        if (!retainedP2Start) {
            playSparkleAtIndex(0);
        }
        // Pal_FadeFromBlack (s2.asm:3262-3285) clears Normal_palette after
        // SetFinalState's writes. Only target line 1 was loaded by TitleScreen;
        // the early skip's Sonic/background/emblem colours are therefore lost.
        sonicPaletteLoaded = false;
    }

    private void updateFadeIn(InputHandler input) {
        fadeTimer++;
        // Pal_FadeFromBlack services palettes/PLCs, not RunObjects or scrolling.

        if (fadeTimer >= FADE_DURATION) {
            state = State.ACTIVE;
            LOGGER.fine("Title screen entered ACTIVE state");
        }
    }

    private void updateActive(InputHandler input) {
        // Vint_Title (s2.asm:679-685) debits Demo_Time_left before TitleScreen_Loop.
        attractTitleTicks++;
        // Auto-scroll background
        cameraX++;
        frameCounter++;

        boolean skippedIntro = !introComplete && nativeStartPressed(input);
        updateIntroAnimation(nativeStartPressed(input));
        // TitleScreen_Loop (s2.asm:4462-4468) scrolls after RunObjects,
        // including both the intro skip and the Start that exits the menu.
        ripple.deform(frameCounter);

        // Obj0F is spawned only once the intro completes. The Start edge that skips the
        // intro cannot also launch a game in this host iteration.
        if (introComplete) {
            updateMenuSelection(input.logical());
            if (!skippedIntro && nativeStartPressed(input)) {
                // TitleScreen_Loop (s2.asm:4513-4525) clears Continue_count before branching.
                var gameState = GameServices.gameStateOrNull();
                if (gameState != null) {
                    NativeGameStateOps.restoreContinues(gameState, 0);
                }
                exitAction = switch (titleSelection) {
                    case 0 -> requestsNativeLevelSelect(input.logical().player1())
                            ? TitleScreenAction.LEVEL_SELECT : TitleScreenAction.ONE_PLAYER;
                    case 1 -> TitleScreenAction.TWO_PLAYER;
                    default -> TitleScreenAction.OPTIONS;
                };
                competitionExitFadePass = 0;
                state = State.EXITING;
                LOGGER.info("Title screen exiting");
            }
        }
    }

    /** TitleScreen_Loop (s2.asm:4533-4550) checks the options unlock and P1's held A. */
    private static boolean requestsNativeLevelSelect(PlayerInputState player) {
        if ((player.actionHeldMask() & com.openggf.control.InputActionMasks.ACTION_A) == 0) {
            return false;
        }
        var nativeModes = GameServices.module().getGameService(Sonic2NativeModeProvider.class);
        return nativeModes != null && nativeModes.optionsState().isLevelSelectUnlocked();
    }

    /** Obj0F_Main (s2.asm:27205-27235), both pad press bytes ORed before ordered tests. */
    private void updateMenuSelection(LogicalInputSnapshot input) {
        int previousSelection = titleSelection;
        int pressed = input.player1().pressedMask() | input.player2().pressedMask();
        if ((pressed & AbstractPlayableSprite.INPUT_UP) != 0) {
            titleSelection = Math.floorMod(titleSelection - 1, 3);
            if (!competitionMenuReady && titleSelection == 1) {
                titleSelection = 0;
            }
        }
        if ((pressed & AbstractPlayableSprite.INPUT_DOWN) != 0) {
            titleSelection = (titleSelection + 1) % 3;
            if (!competitionMenuReady && titleSelection == 1) {
                titleSelection = 2;
            }
        }
        if ((pressed & (AbstractPlayableSprite.INPUT_UP | AbstractPlayableSprite.INPUT_DOWN)) != 0) {
            GameServices.audio().playSfx(Sonic2Sfx.BLIP.id);
        }
        if (titleSelection != previousSelection) rowTap.clear();
    }

    /**
     * Main intro animation update, matching the Obj0E state machine from the disassembly.
     */
    private void updateIntroAnimation(boolean startPressed) {
        // Check for skip (Start pressed before frame 288)
        if (!introComplete) {
            if (startPressed) {
                skipToFinalState();
                return;
            }
        }

        // Update Sonic state machine
        updateSonic();

        // Update Tails (only active after frame 192)
        if (tailsSprite.active) {
            updateTails();
        }

        // Update flashing star
        if (flashingStarSprite.active) {
            updateFlashingStar();
        }

        // Update Sonic hand
        if (sonicHandSprite.active) {
            updateSonicHand();
        }

        // Update Tails hand
        if (tailsHandSprite.active) {
            updateTailsHand();
        }

        // Update falling star
        if (fallingStarSprite.active) {
            updateFallingStar();
        }

        // Star sparkle palette cycling (after intro complete, every 8 frames)
        if (introComplete && (frameCounter & 7) == 0) {
            starCycleIndex += 2;
            if (starCycleIndex >= CYCLING_PAL_TITLE_STAR.length * 2) {
                starCycleIndex = 0;
            }
        }
    }

    private void playTitleMusic() {
        resolveTitleCharacters();
        // The two resting poses also cover the skip-intro path.
        TitleCharacterPresentation.playMusic(Sonic2Music.TITLE.id, false,
                titleLead != null && titleLead.owns(TitlePart.BODY, 0x12) ? titleLead : null,
                titleSidekick != null && titleSidekick.owns(TitlePart.BODY, 4) ? titleSidekick : null);
    }

    private void updateSonic() {
        switch (sonicSubState) {
            case 0 -> { // Obj0E_Sonic_FadeInAndPlayMusic - wait until frame 56
                if (frameCounter >= 56) {
                    sonicSubState = 1;
                    // Play title music
                    if (!musicPlaying) {
                        musicPlaying = true;
                        playTitleMusic();
                    }
                }
            }
            case 1 -> { // Obj0E_Sonic_LoadPalette - wait until frame 128
                if (frameCounter >= 128) {
                    sonicSubState = 2;
                    sonicPaletteLoaded = true;
                    sonicSprite.posArrayIndex = 0;
                    sonicSprite.posCounter = 0;
                    // Apply first position from array
                    sonicSprite.x = SONIC_POSITIONS[0][0];
                    sonicSprite.y = SONIC_POSITIONS[0][1];
                }
            }
            case 2 -> { // Obj0E_Sonic_Move - advance position every 4 frames
                sonicSprite.posCounter++;
                if ((sonicSprite.posCounter & 3) == 0) {
                    sonicSprite.posArrayIndex++;
                    if (sonicSprite.posArrayIndex >= SONIC_POSITIONS.length) {
                        // Done moving, start animation
                        sonicSubState = 3;
                        sonicAnimFrame = 0;
                        sonicAnimDuration = 0;
                        sonicSprite.mappingFrame = ANIM_SONIC[0];
                    } else {
                        sonicSprite.x = SONIC_POSITIONS[sonicSprite.posArrayIndex][0];
                        sonicSprite.y = SONIC_POSITIONS[sonicSprite.posArrayIndex][1];
                    }
                }
            }
            case 3 -> { // Obj0E_Animate (Sonic) - play animation script
                sonicAnimDuration++;
                if (sonicAnimDuration > 1) { // duration = 1 (2 frames per step)
                    sonicAnimDuration = 0;
                    sonicAnimFrame++;
                    if (sonicAnimFrame >= ANIM_SONIC.length) {
                        // Animation finished
                        sonicSubState = 4;
                        sonicSprite.mappingFrame = 0x12; // Final static frame
                        // Spawn Sonic's hand
                        sonicHandSprite.active = true;
                        sonicHandSprite.mappingFrame = 9;
                        sonicHandSprite.x = 128 + 197;
                        sonicHandSprite.y = 128 + 63;
                        sonicHandPosIndex = 0;
                        sonicHandPosCounter = 0;
                    } else {
                        sonicSprite.mappingFrame = ANIM_SONIC[sonicAnimFrame];
                    }
                }
            }
            case 4 -> { // Obj0E_Sonic_SpawnTails - wait for frame 192
                if (frameCounter >= 192) {
                    sonicSubState = 5;
                    // Spawn Tails
                    tailsSprite.active = true;
                    tailsSprite.mappingFrame = 1; // anim=1 starts at frame 0 of Tails anim
                    tailsSprite.x = 128 + 88;
                    tailsSprite.y = 128 + 88;
                    tailsSprite.posArrayIndex = 0;
                    tailsSprite.posCounter = 0;
                    tailsSubState = 0; // move state
                    tailsAnimFrame = 0;
                    tailsAnimDuration = 0;
                    // Apply first position
                    tailsSprite.x = TAILS_POSITIONS[0][0];
                    tailsSprite.y = TAILS_POSITIONS[0][1];
                }
            }
            case 5 -> { // Obj0E_Sonic_FlashBackground - wait for frame 288
                if (frameCounter >= 288) {
                    sonicSubState = 6;
                    introComplete = true;
                    // Flash palette line 3 white is handled in rendering
                }
            }
            case 6 -> { // Obj0E_Sonic_SpawnFallingStar - wait for frame 464 (NTSC)
                if (frameCounter >= 464) {
                    sonicSubState = 7;
                    // Spawn falling star
                    fallingStarSprite.active = true;
                    fallingStarSprite.mappingFrame = 0x0C;
                    fallingStarSprite.x = 128 + 240;
                    fallingStarSprite.y = 128 + 0;
                    fallingStarLifetime = 140;
                    fallingStarAnimFrame = 0;
                    fallingStarAnimDuration = 0;
                }
            }
            case 7 -> { // Obj0E_Sonic_MakeStarSparkle - star palette cycling (handled globally)
                // Just display
            }
        }
    }

    private void updateTails() {
        switch (tailsSubState) {
            case 0 -> { // Obj0E_Tails_Move
                tailsSprite.posCounter++;
                if ((tailsSprite.posCounter & 3) == 0) {
                    tailsSprite.posArrayIndex++;
                    if (tailsSprite.posArrayIndex >= TAILS_POSITIONS.length) {
                        // Done moving, start animation
                        tailsSubState = 1;
                        tailsAnimFrame = 0;
                        tailsAnimDuration = 0;
                        // Tails animation: frames 0,1,2,3,4
                        tailsSprite.mappingFrame = ANIM_TAILS[0];
                    } else {
                        tailsSprite.x = TAILS_POSITIONS[tailsSprite.posArrayIndex][0];
                        tailsSprite.y = TAILS_POSITIONS[tailsSprite.posArrayIndex][1];
                    }
                }
            }
            case 1 -> { // Obj0E_Animate (Tails)
                tailsAnimDuration++;
                if (tailsAnimDuration > 1) { // duration = 1
                    tailsAnimDuration = 0;
                    tailsAnimFrame++;
                    if (tailsAnimFrame >= ANIM_TAILS.length) {
                        // Animation finished - spawn hand, stay at last frame
                        tailsSubState = 2;
                        tailsSprite.mappingFrame = ANIM_TAILS[ANIM_TAILS.length - 1];
                        // Spawn Tails' hand
                        tailsHandSprite.active = true;
                        tailsHandSprite.mappingFrame = 0x13;
                        tailsHandSprite.x = 128 + 143;
                        tailsHandSprite.y = 128 + 85;
                        LOGGER.info("Tails hand spawned at frame " + frameCounter +
                                " pos=(" + tailsHandSprite.x + "," + tailsHandSprite.y + ")");
                        tailsHandPosIndex = 0;
                        tailsHandPosCounter = 0;
                    } else {
                        tailsSprite.mappingFrame = ANIM_TAILS[tailsAnimFrame];
                    }
                }
            }
            case 2 -> {
                // Static display
            }
        }
    }

    private void updateFlashingStar() {
        // Obj0E only submits DisplaySprite from Animate, never from Wait or Move.
        // Capture the dispatched routine: $FA still displays on its transition update.
        flashingStarVisible = false;
        switch (flashingStarSubState) {
            case 0 -> { // Animate (sparkle cycle)
                flashingStarVisible = true;
                // AnimateSprite decrements before testing, selecting frame zero immediately.
                if (--flashingStarAnimDuration < 0) {
                    flashingStarAnimDuration = 1;
                    if (flashingStarAnimFrame >= ANIM_FLASHING_STAR.length) {
                        // Animation complete ($FA terminator) - advance to Wait sub-state.
                        // Wait counter was already set by Init (4) or Move (6).
                        flashingStarSubState = 1;
                    } else {
                        flashingStarSprite.mappingFrame = ANIM_FLASHING_STAR[flashingStarAnimFrame++];
                    }
                }
            }
            case 1 -> { // Wait
                flashingStarWaitCounter--;
                if (flashingStarWaitCounter < 0) {
                    flashingStarSubState = 2; // move to next position
                }
            }
            case 2 -> { // Move to next position
                // Obj0E_FlashingStar_Move advances the byte offset then reads Positions-4.
                // All nine table entries are visited before the next Move deletes the object.
                if (flashingStarPosIndex >= FLASHING_STAR_POSITIONS.length) {
                    // Obj0E_FlashingStar_Move (s2.asm:26748-26750) branches to a
                    // plain DeleteObject after all positions. The ROM does not stop
                    // sound here; the last SndID_Sparkle reaches its own smpsStop,
                    // which clears the $70 SFX priority latch. Cutting it early left
                    // the latch set and silenced the $6F title-menu SndID_Blip.
                    flashingStarSprite.active = false;
                } else {
                    flashingStarSprite.x = FLASHING_STAR_POSITIONS[flashingStarPosIndex][0];
                    flashingStarSprite.y = FLASHING_STAR_POSITIONS[flashingStarPosIndex][1];
                    flashingStarPosIndex++;
                    flashingStarSprite.mappingFrame = ANIM_FLASHING_STAR[0];
                    flashingStarAnimFrame = 0;
                    flashingStarAnimDuration = 0;
                    flashingStarWaitCounter = 6; // from disasm: Move sets counter=6
                    flashingStarSubState = 0; // back to animate

                    // Play sparkle sound (posIndex already incremented, so it's 1-9)
                    playSparkleAtIndex(flashingStarPosIndex);
                }
            }
        }
    }

    private void updateSonicHand() {
        sonicHandPosCounter++;
        if ((sonicHandPosCounter & 3) == 0) {
            sonicHandPosIndex++;
            if (sonicHandPosIndex >= SONIC_HAND_POSITIONS.length) {
                // Done moving, stay at last position
                sonicHandPosIndex = SONIC_HAND_POSITIONS.length - 1;
            }
            sonicHandSprite.x = SONIC_HAND_POSITIONS[sonicHandPosIndex][0];
            sonicHandSprite.y = SONIC_HAND_POSITIONS[sonicHandPosIndex][1];
        }
    }

    private void updateTailsHand() {
        tailsHandPosCounter++;
        if ((tailsHandPosCounter & 3) == 0) {
            tailsHandPosIndex++;
            if (tailsHandPosIndex >= TAILS_HAND_POSITIONS.length) {
                // Done moving, stay at last position
                tailsHandPosIndex = TAILS_HAND_POSITIONS.length - 1;
            }
            tailsHandSprite.x = TAILS_HAND_POSITIONS[tailsHandPosIndex][0];
            tailsHandSprite.y = TAILS_HAND_POSITIONS[tailsHandPosIndex][1];
        }
    }

    private void updateFallingStar() {
        fallingStarLifetime--;
        if (fallingStarLifetime <= 0) {
            fallingStarSprite.active = false;
            return;
        }
        // Move: X -= 2, Y += 1
        fallingStarSprite.x -= 2;
        fallingStarSprite.y += 1;

        // Animate (duration=3: change every 4 frames)
        fallingStarAnimDuration++;
        if (fallingStarAnimDuration > 3) {
            fallingStarAnimDuration = 0;
            fallingStarAnimFrame++;
            if (fallingStarAnimFrame >= ANIM_FALLING_STAR.length) {
                fallingStarAnimFrame = 0; // loop
            }
            fallingStarSprite.mappingFrame = ANIM_FALLING_STAR[fallingStarAnimFrame];
        }
    }

    /**
     * Skip intro animation - set all sprites to their final positions.
     * Matches TitleScreen_SetFinalState from the disassembly.
     */
    private void skipToFinalState() {
        introComplete = true;

        // Sonic final position
        sonicSprite.mappingFrame = 0x12;
        sonicSprite.x = 128 + 136;
        sonicSprite.y = 128 + 24;
        sonicSubState = 7; // skip to star sparkle state

        // Sonic's hand
        sonicHandSprite.active = true;
        sonicHandSprite.mappingFrame = 9;
        sonicHandSprite.x = 128 + 193;
        sonicHandSprite.y = 128 + 65;
        sonicHandPosIndex = SONIC_HAND_POSITIONS.length - 1;

        // Tails final position
        tailsSprite.active = true;
        tailsSprite.mappingFrame = 4;
        tailsSprite.x = 128 + 72;
        tailsSprite.y = 128 + 32;
        tailsSubState = 2;

        // Tails' hand
        tailsHandSprite.active = true;
        tailsHandSprite.mappingFrame = 0x13;
        tailsHandSprite.x = 128 + 141;
        tailsHandSprite.y = 128 + 81;
        tailsHandPosIndex = TAILS_HAND_POSITIONS.length - 1;

        // Flashing star is deleted. TitleScreen_SetFinalState stops no sound
        // (s2.asm:27068-27162), so a playing sparkle finishes and clears its
        // own SFX priority latch exactly as on the intro's normal path.
        flashingStarSprite.active = false;

        // Load Sonic palette
        sonicPaletteLoaded = true;

        // Play title music if not already playing
        if (!musicPlaying) {
            musicPlaying = true;
            playTitleMusic();
        }

        // Force palette re-upload to apply Sonic palette
        dataLoader.resetCache();
    }

    @Override
    public void draw() {
        // Ensure data is loaded and cached
        if (!dataLoader.isDataLoaded()) {
            dataLoader.loadData();
        }

        GraphicsManager gm = GameServices.graphics();
        if (gm == null || gm.isHeadlessMode()) {
            return;
        }

        if (competitionExitPalette()) {
            // MenuScreen (s2.asm:11717-11724) calls
            // Pal_FadeToBlack (s2.asm:3370-3383):
            // each colour removes its own first nonzero channel, not a global RGB overlay.
            gm.setPaletteFadePresentation(com.openggf.graphics.PaletteFadePresentation.Mode.TO_BLACK,
                    competitionExitFadePass, com.openggf.graphics.PaletteFadePresentation.ALL_LINES);
        }
        if (state == State.SEGA_LOGO) {
            drawSegaLogo(gm);
            return;
        }

        // Intro text states render their own screen
        if (state == State.INTRO_TEXT_FADE_IN || state == State.INTRO_TEXT_HOLD || state == State.INTRO_TEXT_FADE_OUT) {
            drawIntroText(gm);
            return;
        }

        dataLoader.cacheToGpu();
        if (finalPalettesWereCleared()) {
            // The retained-P2 path created the final objects before the global
            // fade. Preserve target line 1 (Tails), while the normal-only writes
            // to lines 0/2/3 were cleared. This is palette ownership, not art loss.
            gm.cachePaletteTexture(CLEARED_PALETTE, 0);
            gm.cachePaletteTexture(CLEARED_PALETTE, 2);
            gm.cachePaletteTexture(CLEARED_PALETTE, 3);
        }

        // Initialize sprite renderer if needed
        if (!spritesInitialized && dataLoader.getSpritePatterns() != null) {
            initSpriteRenderer(gm);
        }

        // Determine plane visibility based on palette fade timing from the disassembly.
        // Palette line 2 (Plane B background) stays black until frame 288.
        // Palette line 3 (Plane A emblem) starts fading from black at frame 56.
        boolean showBackground = introComplete;
        boolean showEmblem = frameCounter >= EMBLEM_FADE_START || introComplete;

        // Calculate emblem darkening (simulates ObjC9 palette fade from black)
        float emblemDarkness = 0.0f;
        if (showEmblem && !introComplete) {
            int emblemAge = frameCounter - EMBLEM_FADE_START;
            if (emblemAge < EMBLEM_FADE_FRAMES) {
                emblemDarkness = 1.0f - (float) emblemAge / EMBLEM_FADE_FRAMES;
            }
        }

        // --- Render Plane B (background, palette line 2) ---
        if (showBackground) {
            gm.beginPatternBatch();
            renderPlaneBNonRipple(gm);
            gm.flushPatternBatch();
            // The fallback ripple uses immediate GL scissor state, so the non-ripple commands
            // must be flushed before any per-line scissor rendering starts.
            gm.flushScreenSpace();
            renderPlaneBRipple(gm);
        }

        // --- Render behind-logo sprites ---
        // Sonic/Tails emerge behind the SONIC logo, so these must draw before Plane A.
        if (spriteRenderer != null && spriteRenderer.isReady()) {
            gm.beginPatternBatch();
            if (fallingStarSprite.active) {
                drawSprite(fallingStarSprite);
            }
            if (sonicSprite.active && sonicPaletteLoaded && shouldRenderSonicBehindLogo()) {
                drawSprite(sonicSprite);
            }
            if (tailsSprite.active && shouldRenderTailsBehindLogo()) {
                drawSprite(tailsSprite);
            }
            gm.flushPatternBatch();
        }

        // --- Render Plane A (emblem/logo, palette line 3) ---
        if (showEmblem) {
            gm.beginPatternBatch();
            renderPlaneA(gm);
            // Draw logo-top sprite in the back layer so Sonic/Tails remain in front of it.
            if (logoTopSprite.active) {
                drawSpriteHighPriorityPieces(logoTopSprite);
            }
            gm.flushPatternBatch();
        }

        // Emblem fade overlay: darken planes to simulate palette fading from black.
        // Placed AFTER planes but BEFORE sprites so characters are always visible.
        if (emblemDarkness > 0.0f) {
            gm.registerCommand(new GLCommand(
                    GLCommand.CommandType.RECTI,
                    -1,
                    GLCommand.BlendType.ONE_MINUS_SRC_ALPHA,
                    0.0f, 0.0f, 0.0f, emblemDarkness,
                    0, 0, viewportWidth(), SCREEN_HEIGHT
            ));
        }

        // White flash at frame 288 (disassembly fills palette line 3 with $EEE)
        if (sonicSubState == 6 && frameCounter >= 288 && frameCounter < 296) {
            float flashAlpha = 1.0f - (float) (frameCounter - 288) / 8.0f;
            if (flashAlpha > 0.0f) {
                gm.registerCommand(new GLCommand(
                        GLCommand.CommandType.RECTI,
                        -1,
                        GLCommand.BlendType.ONE_MINUS_SRC_ALPHA,
                        1.0f, 1.0f, 1.0f, flashAlpha,
                        0, 0, viewportWidth(), SCREEN_HEIGHT
                ));
            }
        }

        // --- Render middle sprites (between upper logo and lower-logo occlusion) ---
        gm.beginPatternBatch();

        if (spriteRenderer != null && spriteRenderer.isReady()) {
            if (sonicSprite.active && sonicPaletteLoaded && !shouldRenderSonicBehindLogo()) {
                drawSprite(sonicSprite);
            }

            if (tailsSprite.active && !shouldRenderTailsBehindLogo()) {
                drawSprite(tailsSprite);
            }
        }

        gm.flushPatternBatch();

        // Re-render the curved lower portion of the logo in front so Sonic/Tails
        // pass behind the lower banner while staying in front of the top.
        if (showEmblem) {
            // The fallback uses per-column scissors and immediate flushes.
            // Flush queued passes first so only the occlusion draw executes under scissor.
            gm.flushScreenSpace();
            renderPlaneAFrontCurvedOcclusion(gm);
        }

        // --- Render top-most sprites ---
        gm.beginPatternBatch();

        if (spriteRenderer != null && spriteRenderer.isReady()) {
            if (sonicHandSprite.active) {
                drawSprite(sonicHandSprite);
            }

            if (tailsHandSprite.active) {
                drawSprite(tailsHandSprite);
            }

            if (isFlashingStarVisible()) {
                drawSprite(flashingStarSprite);
            }
        }

        gm.flushPatternBatch();

        // Global fade overlay (for FADE_IN state at startup)
        if (introComplete) {
            drawNativeMenu(gm);
        }
        if (state == State.FADE_IN) {
            float fadeAmount = 1.0f - (float) fadeTimer / FADE_DURATION;
            if (fadeAmount > 0.0f) {
                gm.registerCommand(new GLCommand(
                        GLCommand.CommandType.RECTI,
                        -1,
                        GLCommand.BlendType.ONE_MINUS_SRC_ALPHA,
                        0.0f, 0.0f, 0.0f, fadeAmount,
                        0, 0, viewportWidth(), SCREEN_HEIGHT
                ));
            }
        }
    }

    /** Full native frames when enabled; otherwise show only the two supported destinations. */
    List<SpriteMappingPiece> nativeMenuPieces() {
        List<SpriteMappingFrame> frames = dataLoader.getMenuMappingFrames();
        if (frames == null || frames.size() != 3) {
            return List.of();
        }
        if (competitionMenuReady) {
            return frames.get(titleSelection).pieces();
        }
        List<SpriteMappingPiece> pieces = new ArrayList<>();
        // Retain native ONE PLAYER art and move the ROM OPTIONS/arrow to the second row.
        // No TWO PLAYER text is advertised until the parent enables its actual product.
        for (SpriteMappingPiece piece : frames.get(0).pieces()) {
            if (piece.yOffset() == -12 && piece.tileIndex() != 0x3FA) {
                pieces.add(menuPiece(piece, piece.yOffset(), titleSelection == 0 ? 3 : 0));
            }
        }
        for (SpriteMappingPiece piece : frames.get(2).pieces()) {
            if (piece.tileIndex() != 0x3FA) {
                pieces.add(menuPiece(piece, 4, titleSelection == 2 ? 3 : 0));
            }
        }
        SpriteMappingPiece arrow = frames.get(2).pieces().getLast();
        pieces.add(menuPiece(arrow, titleSelection == 0 ? -12 : 4, 3));
        return pieces;
    }

    private static SpriteMappingPiece menuPiece(SpriteMappingPiece source, int y, int palette) {
        return new SpriteMappingPiece(source.xOffset(), y, source.widthTiles(), source.heightTiles(),
                source.tileIndex(), source.hFlip(), source.vFlip(), palette, source.priority());
    }

    void drawNativeMenu(GraphicsManager gm) {
        List<SpriteMappingPiece> pieces = nativeMenuPieces();
        gm.beginPatternBatch();
        // Native SAT ownership is first-piece-first; reverse for painter submission.
        for (int i = pieces.size() - 1; i >= 0; i--) {
            SpriteMappingPiece piece = pieces.get(i);
            SpritePieceRenderer.renderPiece(piece, xOffset() + CHOICES_X, CHOICES_Y, 0, -1, false, false,
                    (tile, hFlip, vFlip, palette, x, y) -> {
                        reusableDesc.set(tile | (palette << 13) | (hFlip ? 0x800 : 0)
                                | (vFlip ? 0x1000 : 0) | (piece.priority() ? 0x8000 : 0));
                        gm.renderPatternWithId(TitleScreenDataLoader.PATTERN_BASE + tile, reusableDesc, x, y);
                    });
        }
        gm.flushPatternBatch();
    }

    private void drawSegaLogo(GraphicsManager gm) {
        dataLoader.cacheSegaLogoToGpu();
        dataLoader.applySegaLogoPaletteForFrame(segaLogoPaletteFrame(), segaLogoFadeMode(), segaLogoFadeTimer);
        int[] map = dataLoader.getSegaLogoMap();
        if (map == null || map.length == 0) {
            return;
        }
        gm.beginPatternBatch();
        int ox = xOffset();
        int width = dataLoader.getSegaLogoWidth();
        int height = dataLoader.getSegaLogoHeight();
        int extraLeftCols = Math.max(0, (ox + 7) / 8);
        int extraRightCols = Math.max(0, (viewportWidth() - (ox + width * 8) + 7) / 8);
        for (int ty = 0; ty < height; ty++) {
            int rowBase = ty * width;
            // Repeat the outer map columns into wide margins so the horizontal wipe
            // stripes span the full screen width (zero extra columns at native 320 px).
            int leftWord = map[rowBase];
            if (leftWord != 0 && extraLeftCols > 0) {
                reusableDesc.set(leftWord);
                int leftPattern = TitleScreenDataLoader.SEGA_LOGO_PATTERN_BASE + reusableDesc.getPatternIndex();
                for (int col = 1; col <= extraLeftCols; col++) {
                    gm.renderPatternWithId(leftPattern, reusableDesc, ox - col * 8, ty * 8);
                }
            }
            for (int tx = 0; tx < width; tx++) {
                int word = map[rowBase + tx];
                if (word == 0) {
                    continue;
                }
                reusableDesc.set(word);
                gm.renderPatternWithId(
                        TitleScreenDataLoader.SEGA_LOGO_PATTERN_BASE + reusableDesc.getPatternIndex(),
                        reusableDesc,
                        ox + tx * 8,
                        ty * 8);
            }
            int rightWord = map[rowBase + width - 1];
            if (rightWord != 0 && extraRightCols > 0) {
                reusableDesc.set(rightWord);
                int rightPattern = TitleScreenDataLoader.SEGA_LOGO_PATTERN_BASE + reusableDesc.getPatternIndex();
                for (int col = 0; col < extraRightCols; col++) {
                    gm.renderPatternWithId(rightPattern, reusableDesc, ox + (width + col) * 8, ty * 8);
                }
            }
        }
        // SegaScreen (s2.asm:4149-4155), ObjB1_Init (s2.asm:78638-78643) and
        // ObjB1_SubObjData (s2.asm:78751-78752) cover the SEGA trademark in Japan.
        if (japaneseGraphics) {
            SpriteMappingFrame cover = dataLoader.getSegaGiantSonicMappingFrame(4);
            if (cover != null) {
                SpritePieceRenderer.renderPieces(cover.pieces(), xOffset() + SCREEN_WIDTH / 2 + 84,
                        SCREEN_HEIGHT / 2 - 24, TitleScreenDataLoader.ART_TILE_SEGA_LOGO + 2,
                        0, false, false, (tile, hFlip, vFlip, palette, x, y) -> {
                            reusableDesc.set(tile);
                            gm.renderPatternWithId(TitleScreenDataLoader.SEGA_LOGO_PATTERN_BASE + tile,
                                    reusableDesc, x, y);
                        });
            }
        }
        gm.flushPatternBatch();
        drawSegaGiantSonic(gm);
    }

    private int segaLogoPaletteFrame() {
        return Math.max(0, segaLogoTimer - segaRun1EntryExtraFrames(viewportWidth()));
    }

    private SegaPaletteFade.Mode segaLogoFadeMode() {
        if (segaLogoFadePhase == SegaLogoFadePhase.FADING_OUT) {
            return SegaPaletteFade.Mode.TO_BLACK;
        }
        return SegaPaletteFade.Mode.NONE;
    }

    private void drawSegaGiantSonic(GraphicsManager gm) {
        SegaGiantSonicPose pose = resolveSegaGiantSonicPose();
        if (pose == null) {
            return;
        }
        dataLoader.cacheSegaGiantSonicToGpu();
        SpriteMappingFrame mapping = dataLoader.getSegaGiantSonicMappingFrame(pose.localFrame());
        if (mapping == null) {
            return;
        }
        int originX = xOffset() + pose.centerX();
        int originY = SCREEN_HEIGHT / 2;
        gm.beginPatternBatch();
        SpritePieceRenderer.renderPieces(
                mapping.pieces(),
                originX,
                originY,
                TitleScreenDataLoader.SEGA_GIANT_SONIC_PATTERN_BASE,
                2,
                pose.hFlip(),
                false,
                (patternIndex, hFlip, vFlip, paletteIndex, drawX, drawY) ->
                        drawSegaSonicTile(gm, patternIndex, hFlip, vFlip, paletteIndex, drawX, drawY));
        gm.flushPatternBatch();
    }

    SegaGiantSonicPose resolveSegaGiantSonicPose() {
        if (segaLogoFadePhase != SegaLogoFadePhase.ACTIVE || segaLogoTimer <= 0) {
            return null;
        }
        return resolveSegaGiantSonicPose(segaLogoTimer, viewportWidth());
    }

    /**
     * Extra lead-in frames before core frame 1 so Giant Sonic (half-width 32 px,
     * step 32 px/frame per Map_objB1 and ObjB0_RunLeft at s2.asm:78519-78527)
     * enters cleanly from off the real right edge of wider viewports. Always 0
     * at native 320 px so timing, poses, wipe and sound stay frame-for-frame identical.
     */
    static int segaRun1EntryExtraFrames(int viewportWidth) {
        int vw = Math.max(SCREEN_WIDTH, viewportWidth);
        int ox = (vw - SCREEN_WIDTH) / 2;
        int rightMargin = vw - SCREEN_WIDTH - ox;
        return Math.max(0, (rightMargin + 23) / 32);
    }

    /**
     * Resolves Giant Sonic's pose relative to the centred 320 px logo coordinate
     * space for the given SEGA screen timer and live viewport width. At 320 px
     * this reproduces the native 1..12 (run left) and 54..65 (run right) schedule
     * verbatim; at wider viewports both dashes extend smoothly off both real edges
     * while crossing the centred logo on the exact same core frames as 320 px.
     */
    static SegaGiantSonicPose resolveSegaGiantSonicPose(int timer, int viewportWidth) {
        if (timer <= 0) {
            return null;
        }
        int vw = Math.max(SCREEN_WIDTH, viewportWidth);
        int ox = (vw - SCREEN_WIDTH) / 2;
        int rightMargin = vw - SCREEN_WIDTH - ox;
        int leadIn = segaRun1EntryExtraFrames(vw);
        int coreFrame = timer - leadIn;

        int run1FirstCore = 1 - leadIn;
        int run1LastCore = (ox + 391) / 32;
        if (coreFrame >= run1FirstCore && coreFrame <= run1LastCore) {
            int localFrame = Math.floorMod(coreFrame - 1, 4);
            return new SegaGiantSonicPose(localFrame, 360 - 32 * coreFrame, true);
        }

        int run2FirstCore = ox == 0
                ? SEGA_SONIC_RUN_RIGHT_START
                : SEGA_SONIC_RUN_RIGHT_START - (ox - 1) / 32;
        int run2LastCore = SEGA_SONIC_RUN_RIGHT_START + (383 + rightMargin) / 32;
        if (coreFrame >= run2FirstCore && coreFrame <= run2LastCore) {
            int step = coreFrame - SEGA_SONIC_RUN_RIGHT_START;
            int localFrame = Math.floorMod(step, 4);
            return new SegaGiantSonicPose(localFrame, -64 + 32 * (step + 1), false);
        }
        return null;
    }

    private void drawSegaSonicTile(GraphicsManager gm, int patternIndex, boolean hFlip, boolean vFlip,
                                   int paletteIndex, int drawX, int drawY) {
        int tileOffset = patternIndex - TitleScreenDataLoader.SEGA_GIANT_SONIC_PATTERN_BASE;
        if (tileOffset < 0 || tileOffset >= dataLoader.getSegaGiantSonicPatternCount()) {
            return;
        }
        reusableDesc.set(patternIndex & 0x7FF);
        reusableDesc.setHFlip(hFlip);
        reusableDesc.setVFlip(vFlip);
        reusableDesc.setPaletteIndex(paletteIndex);
        reusableDesc.setPriority(true);
        gm.renderPatternWithId(patternIndex, reusableDesc, drawX, drawY);
    }

    /**
     * Draws the "SONIC AND MILES 'TAILS' PROWER IN" intro text screen.
     *
     * <p>From the disassembly (s2.asm lines 4271-4323):
     * The credit text font is Nemesis compressed at ArtNem_CreditText.
     * Each uppercase letter = 2 tiles wide (left half + right half).
     * Text is drawn to Plane A using charset encoding.
     *
     * <p>Character encoding (creditText macro from s2.asm:14602-14610):
     * The charset remapping defines tile indices for each character:
     * <ul>
     *   <li>Uppercase letter: 2 tiles (left half, right half) = 16 pixels</li>
     *   <li>'I': special case, only 1 tile (0x11) = 8 pixels</li>
     *   <li>Space: 1 tile (0x00, blank) = 8 pixels</li>
     *   <li>Apostrophe: 1 tile (0x38) = 8 pixels</li>
     * </ul>
     *
     * <p>Text layout (from off_B2B0):
     * <pre>
     * "SONIC"                 col 15, row 9
     * "AND"                   col 17, row 12
     * "MILES 'TAILS' PROWER"  col 3,  row 15
     * "IN"                    col 18, row 18
     * </pre>
     */
    private void drawIntroText(GraphicsManager gm) {
        // Cache credit text patterns on first draw
        if (!creditTextCached) {
            dataLoader.cacheCreditTextToGpu();
            creditTextCached = true;
        }

        // Render text lines
        gm.beginPatternBatch();
        drawCreditTextLine(gm, "SONIC", 15, 9);
        drawCreditTextLine(gm, "AND", 17, 12);
        drawCreditTextLine(gm, "MILES 'TAILS' PROWER", 3, 15);
        drawCreditTextLine(gm, "IN", 18, 18);
        gm.flushPatternBatch();

        // Apply fade overlay
        float fadeAmount = 0.0f;
        if (state == State.INTRO_TEXT_FADE_IN) {
            fadeAmount = 1.0f - (float) introTextTimer / INTRO_TEXT_FADE_DURATION;
        } else if (state == State.INTRO_TEXT_FADE_OUT) {
            fadeAmount = (float) introTextTimer / INTRO_TEXT_FADE_DURATION;
        }
        if (fadeAmount > 0.0f) {
            gm.registerCommand(new GLCommand(
                    GLCommand.CommandType.RECTI,
                    -1,
                    GLCommand.BlendType.ONE_MINUS_SRC_ALPHA,
                    0.0f, 0.0f, 0.0f, fadeAmount,
                    0, 0, viewportWidth(), SCREEN_HEIGHT
            ));
        }
    }

    /**
     * Intro text charset tile mapping (from s2.asm lines 14603-14610).
     *
     * <p>Each entry is {upperTile, lowerTile} for the left and right halves of the character.
     * 'I' is special: only 1 tile (0x11), indicated by lowerTile == -1.
     * After 'I', tile indices shift down by 1 since 'I' only uses one slot.
     *
     * <pre>
     * charset '@',"\x3A\1\3\5\7\9\xB\xD\xF\x11\x12\x14\x16\x18\x1A\x1C\x1E\x20\x22\x24\x26\x28\x2A\x2C\x2E\x30\x32"
     * charset 'a',"\2\4\6\8\xA\xC\xE\x10\x11\x13\x15\x17\x19\x1B\x1D\x1F\x21\x23\x25\x27\x29\x2B\x2D\x2F\x31\x33"
     * charset '\H' (apostrophe) → 0x38
     * charset ' ' → 0x00
     * </pre>
     */
    private static final int[][] INTRO_CHARSET = {
            // A-H: sequential pairs starting at tile 1
            {0x01, 0x02}, // A
            {0x03, 0x04}, // B
            {0x05, 0x06}, // C
            {0x07, 0x08}, // D
            {0x09, 0x0A}, // E
            {0x0B, 0x0C}, // F
            {0x0D, 0x0E}, // G
            {0x0F, 0x10}, // H
            // I: single tile (narrow letter, both halves share tile 0x11)
            {0x11, -1},   // I (1 tile only)
            // J-Z: shifted down by 1 because I used only 1 tile
            {0x12, 0x13}, // J
            {0x14, 0x15}, // K
            {0x16, 0x17}, // L
            {0x18, 0x19}, // M
            {0x1A, 0x1B}, // N
            {0x1C, 0x1D}, // O
            {0x1E, 0x1F}, // P
            {0x20, 0x21}, // Q
            {0x22, 0x23}, // R
            {0x24, 0x25}, // S
            {0x26, 0x27}, // T
            {0x28, 0x29}, // U
            {0x2A, 0x2B}, // V
            {0x2C, 0x2D}, // W
            {0x2E, 0x2F}, // X
            {0x30, 0x31}, // Y
            {0x32, 0x33}, // Z
    };

    /**
     * Draws a single line of credit text at the given tile column and row.
     * Each byte from the creditText macro becomes one 8×8 tile in the nametable.
     *
     * <p>Character widths:
     * <ul>
     *   <li>Most letters: 2 tiles (16 px) — uppercase + lowercase halves</li>
     *   <li>'I': 1 tile (8 px) — narrow, only one tile</li>
     *   <li>Space: 1 tile (8 px) — blank tile 0x00</li>
     *   <li>Apostrophe: 1 tile (8 px) — tile 0x38</li>
     * </ul>
     */
    private void drawCreditTextLine(GraphicsManager gm, String text, int startCol, int row) {
        int x = startCol * 8 + xOffset(); // centre the credit text (0 at native)
        int y = row * 8;

        reusableDesc.set(0); // Clear: no flip, palette 0, no priority

        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == ' ') {
                // Space = 1 tile (8 pixels), tile 0x00 is blank
                x += 8;
                continue;
            }

            if (ch == '\'') {
                // Apostrophe = 1 tile at 0x38 (8 pixels)
                int patternId = TitleScreenDataLoader.CREDIT_TEXT_PATTERN_BASE + 0x38;
                gm.renderPatternWithId(patternId, reusableDesc, x, y);
                x += 8;
                continue;
            }

            if (ch >= 'A' && ch <= 'Z') {
                int letterIndex = ch - 'A';
                int[] tiles = INTRO_CHARSET[letterIndex];
                // Render left (uppercase) tile
                int leftPatternId = TitleScreenDataLoader.CREDIT_TEXT_PATTERN_BASE + tiles[0];
                gm.renderPatternWithId(leftPatternId, reusableDesc, x, y);
                x += 8;

                if (tiles[1] >= 0) {
                    // Render right (lowercase) tile
                    int rightPatternId = TitleScreenDataLoader.CREDIT_TEXT_PATTERN_BASE + tiles[1];
                    gm.renderPatternWithId(rightPatternId, reusableDesc, x, y);
                    x += 8;
                }
                continue;
            }

            // Unknown character - skip 8 pixels
            x += 8;
        }
    }

    private void initSpriteRenderer(GraphicsManager gm) {
        titleMappingFrames = TitleScreenMappings.createFrames();
        ObjectSpriteSheet spriteSheet = new ObjectSpriteSheet(
                dataLoader.getSpritePatterns(),
                titleMappingFrames,
                -1,  // paletteIndex = -1 for absolute mode (each piece has its own palette)
                1    // frameDelay
        );
        spriteRenderer = new PatternSpriteRenderer(spriteSheet);
        spriteRenderer.ensurePatternsCached(gm, TitleScreenDataLoader.SPRITE_PATTERN_BASE);
        spritesInitialized = true;
        LOGGER.info("Title screen sprite renderer initialized with " + titleMappingFrames.size() + " frames");

        // Diagnostic: verify Tails hand sprite (frame 0x13) has enough patterns
        // Frame 19 uses tile 0x2A4 (6 tiles for 2x3), needs at least 0x2AA (682) patterns
        int spriteCount = dataLoader.getSpritePatterns() != null ? dataLoader.getSpritePatterns().length : 0;
        int tailsHandTileStart = 0x2A4;
        int tailsHandTileEnd = tailsHandTileStart + 6; // 2 wide × 3 tall
        if (spriteCount < tailsHandTileEnd) {
            LOGGER.warning("Tails hand sprite needs patterns up to " + tailsHandTileEnd +
                    " but only " + spriteCount + " loaded - Tails hand will NOT render!");
        } else {
            LOGGER.info("Tails hand sprite patterns OK: need " + tailsHandTileEnd + ", have " + spriteCount);
        }
    }

    /**
     * Draws a sprite at its VDP position (subtracting 128 for screen coords).
     */
    private void drawSprite(AnimatedSprite sprite) {
        int screenX = sprite.x - 128 + xOffset(); // centre with the logo (0 at native)
        int screenY = sprite.y - 128;
        resolveTitleCharacters();
        var owner = sprite == sonicSprite || sprite == sonicHandSprite ? titleLead
                : sprite == tailsSprite || sprite == tailsHandSprite ? titleSidekick : null;
        var part = sprite == sonicHandSprite || sprite == tailsHandSprite ? TitlePart.HAND : TitlePart.BODY;
        if (sprite == sonicSprite || sprite == tailsSprite) {
            // Obj0E_MaskingSprite_Init (s2.asm:26688-26702), TitleScreen_Loop
            // (s2.asm:4462-4490): the emblem's mask suppresses body rows 112..175.
            // Translate that output into clipping, including transparent emblem gaps;
            // repainting Plane A alone cannot mask a creator's different silhouette.
            var gm = GameServices.graphics();
            gm.flushPatternBatch();
            gm.flushScreenSpace();
            for (int[] band : new int[][] {{0, 112}, {176, SCREEN_HEIGHT - 176}}) {
                if (!enableMdScissorRect(gm, 0, band[0], viewportWidth(), band[1])) continue;
                gm.beginPatternBatch();
                if (owner == null || !owner.draw(part, sprite.mappingFrame, screenX, screenY))
                    spriteRenderer.drawFrameIndex(sprite.mappingFrame, screenX, screenY);
                gm.flushPatternBatch();
                gm.flushScreenSpace();
                gm.disableScissor();
            }
            gm.beginPatternBatch();
        } else if (owner == null || !owner.draw(part, sprite.mappingFrame, screenX, screenY)) {
            spriteRenderer.drawFrameIndex(sprite.mappingFrame, screenX, screenY);
        }
    }

    /**
     * Sonic only uses the behind-logo path during pre-visible setup frames.
     */
    private boolean shouldRenderSonicBehindLogo() {
        return !sonicPaletteLoaded;
    }

    /**
     * Tails should render in the front pass during entry and final poses.
     */
    private boolean shouldRenderTailsBehindLogo() {
        return false;
    }

    /**
     * Draw only high-priority pieces from a sprite mapping frame.
     */
    private void drawSpriteHighPriorityPieces(AnimatedSprite sprite) {
        if (spriteRenderer == null || titleMappingFrames == null) {
            return;
        }
        if (sprite.mappingFrame < 0 || sprite.mappingFrame >= titleMappingFrames.size()) {
            return;
        }

        SpriteMappingFrame frame = titleMappingFrames.get(sprite.mappingFrame);
        if (frame == null || frame.pieces() == null || frame.pieces().isEmpty()) {
            return;
        }

        int screenX = sprite.x - 128 + xOffset(); // centre with the logo (0 at native)
        int screenY = sprite.y - 128;
        List<? extends SpriteFramePiece> pieces = frame.pieces();

        for (int i = 0; i < pieces.size(); i++) {
            if (pieces.get(i).priority()) {
                spriteRenderer.drawFramePieceByIndex(sprite.mappingFrame, i, screenX, screenY, false, false);
            }
        }
    }

    /**
     * Renders Plane B non-ripple rows (0-23).
     * Rows 0-19 are static, rows 20-23 scroll with camera.
     */
    private void renderPlaneBNonRipple(GraphicsManager gm) {
        int[] map = dataLoader.getPlaneBMap();
        if (map == null || map.length == 0) {
            return;
        }

        int planeWidth = dataLoader.getPlaneBWidth();    // 64

        // Calculate scroll offset for scrolling rows
        int pixelScroll = -(cameraX) >> 2;
        int tileScrollOffset = pixelScroll >> 3;
        int subTileOffset = pixelScroll & 7;

        // Number of screen tile columns needed to fill the viewport. At native
        // 320 this is 40 — byte-identical; wider viewports reveal more of the
        // 64-tile-wide plane (Plane B is the background and fills the screen
        // rather than being centred).
        int screenCols = (viewportWidth() + 7) / 8;

        for (int ty = 0; ty < 24 && ty * 8 < SCREEN_HEIGHT; ty++) {
            if (ty < SCROLL_START_ROW) {
                // Static rows: render columns left to right, wrapping into the
                // 64-wide plane so the extra widescreen columns are filled.
                int baseIndex = ty * planeWidth;
                for (int tx = 0; tx < screenCols; tx++) {
                    int planeTile = ((tx % planeWidth) + planeWidth) % planeWidth;
                    int idx = baseIndex + planeTile;
                    if (idx < 0 || idx >= map.length) {
                        continue;
                    }
                    int word = map[idx];
                    if (word == 0) {
                        continue;
                    }
                    reusableDesc.set(word);
                    int patternId = TitleScreenDataLoader.PATTERN_BASE + reusableDesc.getPatternIndex();
                    gm.renderPatternWithId(patternId, reusableDesc, tx * 8, ty * 8);
                }
            } else {
                // Scrolling rows (20-23): scroll with camera, no ripple
                int baseIndex = ty * planeWidth;
                for (int screenTile = -1; screenTile < screenCols + 1; screenTile++) {
                    int planeTile = screenTile - tileScrollOffset;
                    planeTile = ((planeTile % planeWidth) + planeWidth) % planeWidth;

                    int idx = baseIndex + planeTile;
                    if (idx < 0 || idx >= map.length) {
                        continue;
                    }
                    int word = map[idx];
                    if (word == 0) {
                        continue;
                    }
                    reusableDesc.set(word);
                    int patternId = TitleScreenDataLoader.PATTERN_BASE + reusableDesc.getPatternIndex();
                    int drawX = screenTile * 8 + subTileOffset;
                    gm.renderPatternWithId(patternId, reusableDesc, drawX, ty * 8);
                }
            }
        }
    }

    /** Fractional surface scales retain the original, independently rounded scissor edges. */
    private boolean beginTileRegions(GraphicsManager gm) {
        if (gm.getViewportHeight() <= 0 || gm.getViewportHeight() % SCREEN_HEIGHT != 0
                || gm.getViewportWidth() <= 0 || gm.getViewportWidth() % viewportWidth() != 0) return false;
        if (regions == null || !regions.boundTo(gm)) regions = PresentationGraphicsAccess.batch(gm);
        return regions.beginTileRegions();
    }

    private void drawRegion(int id, int x, int y, int left, int right, int top, int bottom) {
        regions.renderTileRegion(id, reusableDesc.getPaletteIndex(), reusableDesc.getHFlip(),
                reusableDesc.getVFlip(), reusableDesc.getPriority(), x, y, left, right, top, bottom);
    }

    /**
     * Renders Plane B ripple rows (24-25, lines 192-207) with per-scanline horizontal scroll.
     *
     * <p>From SwScrl_Title in the disassembly: each of the 16 scanlines in the water area
     * gets its own horizontal scroll value = base_scroll + ripple_data[index]. This creates
     * the wavy water distortion effect.
     *
     * <p>Clip tiles to one scanline in a batch or with the original scissor,
     * allowing each line to have a different horizontal offset.
     */
    private void renderPlaneBRipple(GraphicsManager gm) {
        int[] map = dataLoader.getPlaneBMap();
        if (map == null || map.length == 0) {
            return;
        }

        int planeWidth = dataLoader.getPlaneBWidth();   // 64
        int planeHeight = dataLoader.getPlaneBHeight(); // 28

        // Base scroll for scrolling rows
        int pixelScroll = -(cameraX) >> 2;

        // Number of screen tile columns to fill the viewport (40 at native 320).
        int screenCols = (viewportWidth() + 7) / 8;

        // Ripple index, wrapped
        int currentRippleIndex = ripple.phase() & 0x1F;

        // Viewport info for scissor coordinate mapping
        int vpX = gm.getViewportX();
        int vpY = gm.getViewportY();
        int vpW = gm.getViewportWidth();
        int vpH = gm.getViewportHeight();
        float scaleY = (float) vpH / SCREEN_HEIGHT;

        boolean batched = beginTileRegions(gm);
        // Render each of the 16 scanlines (lines 192-207) individually
        for (int line = 0; line < 16; line++) {
            int mdY = 192 + line;           // Mega Drive scanline Y (top-down)
            int ty = mdY >> 3;              // Tile row (24 or 25)
            if (ty >= planeHeight) {
                continue;
            }

            // Per-line ripple offset from SwScrl_RippleData
            int firstRow = line & 7;
            int rippleOffset = dataLoader.rippleOffset(currentRippleIndex + line);
            // Identical offsets within a tile row can share both geometry and source rows.
            while (batched && (line & 7) < 7 && dataLoader.rippleOffset(currentRippleIndex + line + 1) == rippleOffset) {
                line++;
            }
            int linePixelScroll = pixelScroll + rippleOffset;
            int lineTileScroll = linePixelScroll >> 3;
            int lineSubTile = linePixelScroll & 7;

            if (!batched) {
                // Game Y is top-down, scissor Y is bottom-up.
                int scissorY = vpY + (int) ((SCREEN_HEIGHT - mdY - 1) * scaleY);
                int scissorH = Math.max(1, (int) Math.ceil(scaleY));
                gm.enableScissor(vpX, scissorY, vpW, scissorH);
                gm.beginPatternBatch();
            }

            int baseIndex = ty * planeWidth;
            for (int screenTile = -1; screenTile < screenCols + 1; screenTile++) {
                int planeTile = screenTile - lineTileScroll;
                planeTile = ((planeTile % planeWidth) + planeWidth) % planeWidth;

                int idx = baseIndex + planeTile;
                if (idx < 0 || idx >= map.length) {
                    continue;
                }
                int word = map[idx];
                if (word == 0) {
                    continue;
                }
                reusableDesc.set(word);
                int patternId = TitleScreenDataLoader.PATTERN_BASE + reusableDesc.getPatternIndex();
                int drawX = screenTile * 8 + lineSubTile;
                if (batched) drawRegion(patternId, drawX, ty * 8, 0, 8, firstRow, (line & 7) + 1);
                else gm.renderPatternWithId(patternId, reusableDesc, drawX, ty * 8);
            }

            if (!batched) {
                gm.flushPatternBatch();
                gm.flushScreenSpace();
                gm.disableScissor();
            }
        }
        if (batched) {
            gm.flushPatternBatch();
            gm.flushScreenSpace();
        }
    }

    /**
     * Renders Plane A (logo/emblem). No scrolling, skip transparent tiles (word == 0).
     */
    private void renderPlaneA(GraphicsManager gm) {
        int[] map = dataLoader.getPlaneAMap();
        if (map == null || map.length == 0) {
            return;
        }

        int width = dataLoader.getPlaneAWidth();   // 40
        int height = dataLoader.getPlaneAHeight();  // 28
        int ox = xOffset(); // centre the 320-wide logo (0 at native)

        for (int ty = 0; ty < height && ty * 8 < SCREEN_HEIGHT; ty++) {
            int baseIndex = ty * width;
            for (int tx = 0; tx < width; tx++) {
                int idx = baseIndex + tx;
                if (idx < 0 || idx >= map.length) {
                    continue;
                }
                int word = map[idx];
                if (!planeATileVisible(word)) {
                    continue;
                }
                reusableDesc.set(word);
                int patternId = TitleScreenDataLoader.PATTERN_BASE + reusableDesc.getPatternIndex();
                gm.renderPatternWithId(patternId, reusableDesc, tx * 8 + ox, ty * 8);
            }
        }
    }

    /**
     * Whether a Plane A map word draws this frame.
     *
     * <p>Word 0 is the blank tile. Palette line 0 words are the "@ 1992 SEGA"
     * copyright line ({@link TitleScreenCopyrightText}); in the ROM that line
     * is cleared by {@code clearRAM Normal_palette} during setup and stays black
     * until {@code Obj0E_Sonic_LoadPalette} copies {@code Pal_133EC} into it at
     * frame 128, so the text pops in together with Sonic's palette. The other
     * palette lines fade through {@code ObjC9}, which the emblem gating models.
     */
    private boolean planeATileVisible(int word) {
        if (word == 0) {
            return false;
        }
        int paletteLine = (word >> 13) & 0x03;
        return paletteLine != 0 || sonicPaletteLoaded;
    }

    /**
     * Renders only the lower curved occlusion portion of Plane A.
     *
     * <p>Clip each tile to the curve in screen pixels. Retain per-column scissors
     * when the projection or renderer cannot represent the clip exactly.
     */
    private void renderPlaneAFrontCurvedOcclusion(GraphicsManager gm) {
        int[] map = dataLoader.getPlaneAMap();
        if (map == null || map.length == 0) {
            return;
        }

        int width = dataLoader.getPlaneAWidth();   // 40
        int height = dataLoader.getPlaneAHeight();  // 28
        int ox = xOffset(); // logo is centred, so shift the occlusion with it

        int projection = viewportWidth();
        int vpX = gm.getViewportX();
        int vpWidth = gm.getViewportWidth();
        float scaleY = (float) gm.getViewportHeight() / SCREEN_HEIGHT;
        int step = LOGO_OCCLUSION_COLUMN_WIDTH;
        int limit = Math.min(SCREEN_WIDTH, width * 8);
        if (beginTileRegions(gm)) {
            drawLogoRegions(map, width, height, ox, limit);
            gm.flushPatternBatch();
            gm.flushScreenSpace();
            return;
        }
        for (int mdX = 0; mdX < limit; mdX += step) {
            int tx = mdX >> 3;
            int startY = getLogoOcclusionStartPixel(mdX + step / 2);
            int[] clip = scissorXSpan(mdX + ox, step, projection, vpX, vpWidth);
            if (clip == null || startY >= SCREEN_HEIGHT) continue;

            // Only strips of the same tile column redraw identical commands.
            // Sharing a scissor across columns can expose pixels on a scaled
            // Android surface. Join the projected clips so the rounded right
            // edge stays where it was at fractional viewport scales.
            int right = clip[0] + clip[1];
            int tileEnd = (tx + 1) * 8;
            while (mdX + step < tileEnd) {
                int nextX = mdX + step;
                if (getLogoOcclusionStartPixel(nextX + step / 2) != startY) break;
                int[] next = scissorXSpan(nextX + ox, step, projection, vpX, vpWidth);
                if (next == null || next[0] > right) break;
                right = Math.max(right, next[0] + next[1]);
                mdX = nextX;
            }
            int clipHeight = Math.max(1, (int) Math.ceil((SCREEN_HEIGHT - startY) * scaleY));
            gm.enableScissor(clip[0], gm.getViewportY(), right - clip[0], clipHeight);
            gm.beginPatternBatch();
            int startTileRow = Math.max(0, startY >> 3);
            renderPlaneAColumn(gm, map, width, height, tx, startTileRow);
            gm.flushPatternBatch();
            gm.flushScreenSpace();
            gm.disableScissor();
        }
    }

    private void drawLogoRegions(int[] map, int width, int height, int ox, int limit) {
        int step = LOGO_OCCLUSION_COLUMN_WIDTH;
        // Each column is disjoint. Only tiles crossing the curve need narrow strips.
        for (int tx = 0; tx * 8 < limit; tx++) {
            for (int ty = LOGO_OCCLUSION_BASE_Y / 8; ty < height && ty * 8 < SCREEN_HEIGHT; ty++) {
                int idx = ty * width + tx;
                if (idx >= map.length || !planeATileVisible(map[idx])) continue;
                reusableDesc.set(map[idx]);
                int id = TitleScreenDataLoader.PATTERN_BASE + reusableDesc.getPatternIndex();
                int x = tx * 8, y = ty * 8;
                if (y >= LOGO_OCCLUSION_BASE_Y + LOGO_OCCLUSION_CURVE_PIXELS) {
                    drawRegion(id, x + ox, y, 0, 8, 0, 8);
                    continue;
                }
                for (int left = 0; left < 8;) {
                    int top = Math.max(0, getLogoOcclusionStartPixel(x + left + step / 2) - y);
                    int right = left + step;
                    while (right < 8 && Math.max(0, getLogoOcclusionStartPixel(x + right + step / 2) - y) == top) {
                        right += step;
                    }
                    if (top < 8) drawRegion(id, x + ox, y, left, right, top, 8);
                    left = right;
                }
            }
        }
    }

    private void renderPlaneAColumn(GraphicsManager gm, int[] map, int width, int height, int tx, int startTileRow) {
        int ox = xOffset(); // centre the 320-wide logo (0 at native)
        for (int ty = startTileRow; ty < height && ty * 8 < SCREEN_HEIGHT; ty++) {
            int idx = ty * width + tx;
            if (idx < 0 || idx >= map.length) {
                continue;
            }
            int word = map[idx];
            if (!planeATileVisible(word)) {
                continue;
            }
            reusableDesc.set(word);
            int patternId = TitleScreenDataLoader.PATTERN_BASE + reusableDesc.getPatternIndex();
            gm.renderPatternWithId(patternId, reusableDesc, tx * 8 + ox, ty * 8);
        }
    }

    /**
     * Enables a GL scissor for a projection-space rectangle. {@code mdX} is in
     * projection space (0..viewportWidth), so the X axis is mapped against the
     * live projection width — not a hardcoded 320 — so the curved occlusion
     * clips correctly at widescreen. The Y axis is unchanged (height is fixed).
     */
    private boolean enableMdScissorRect(GraphicsManager gm, int mdX, int mdY, int mdW, int mdH) {
        if (mdW <= 0 || mdH <= 0) {
            return false;
        }

        int clippedY = Math.max(0, mdY);
        int clippedY2 = Math.min(SCREEN_HEIGHT, mdY + mdH);
        if (clippedY2 <= clippedY) {
            return false;
        }

        int vpX = gm.getViewportX();
        int vpY = gm.getViewportY();
        int vpW = gm.getViewportWidth();
        int vpH = gm.getViewportHeight();

        int[] xSpan = scissorXSpan(mdX, mdW, viewportWidth(), vpX, vpW);
        if (xSpan == null) {
            return false;
        }

        float scaleY = (float) vpH / SCREEN_HEIGHT;
        int scissorY = vpY + (int) Math.floor((SCREEN_HEIGHT - clippedY2) * scaleY);
        int scissorH = Math.max(1, (int) Math.ceil((clippedY2 - clippedY) * scaleY));

        gm.enableScissor(xSpan[0], scissorY, xSpan[1], scissorH);
        return true;
    }

    private int getLogoOcclusionStartPixel(int screenX) {
        // Curve around the emblem center. Center stays near row 13; edges dip lower.
        double center = (SCREEN_WIDTH - 1) * 0.5;
        double halfWidth = 104.0;
        double norm = Math.abs((screenX - center) / halfWidth);
        norm = Math.min(1.0, norm);
        int curveOffset = (int) Math.round(norm * norm * LOGO_OCCLUSION_CURVE_PIXELS);
        return LOGO_OCCLUSION_BASE_Y + curveOffset;
    }

    @Override
    public void setClearColor() {
        if (state == State.SEGA_LOGO) {
            // SegaScreen (s2.asm:4109): VDP register $8700 selects palette 0, color 0
            // (Pal_SEGA white, fading to black in lockstep during FADING_OUT).
            if (!dataLoader.isDataLoaded()) {
                dataLoader.loadData();
            }
            Palette segaPal = dataLoader.resolveSegaPaletteLine(
                    0, segaLogoPaletteFrame(), segaLogoFadeMode(), segaLogoFadeTimer);
            if (segaPal != null) {
                com.openggf.level.PaletteDisplayColor.glClear(
                        segaPal.getColor(0), com.openggf.game.GameServices.graphics());
            } else {
                glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
            }
            return;
        }
        // During the intro (before frame 288), all palette lines start black.
        // Palette line 2 (Plane B backdrop) stays black until introComplete.
        if (!introComplete || finalPalettesWereCleared()) {
            glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
            return;
        }
        // After intro, use VDP register $8720 = palette 2, color 0
        if (!dataLoader.isDataLoaded()) {
            dataLoader.loadData();
        }
        Palette bgPal = dataLoader.getBackgroundPalette();
        if (bgPal != null) {
            Palette.Color backdrop = bgPal.getColor(0);
            var graphics = com.openggf.game.GameServices.graphics();
            // MenuScreen (s2.asm:11717-11724) fades the outgoing 2P title's
            // backdrop along with its CRAM. Keep the campaign title path intact.
            if (state == State.EXITING && titleSelection == 1) {
                int rgb = com.openggf.graphics.PaletteFadePresentation.fadeRgb(
                        backdrop.r & 255, backdrop.g & 255, backdrop.b & 255,
                        com.openggf.graphics.PaletteFadePresentation.Mode.TO_BLACK, competitionExitFadePass);
                int displayed = com.openggf.graphics.color.DisplayColorConverter.toPackedRgb(
                        (rgb >>> 16) & 255, (rgb >>> 8) & 255, rgb & 255,
                        graphics.getDisplayColorProfile(), graphics.getDisplayColorExpansion());
                glClearColor(com.openggf.level.PaletteDisplayColor.red(displayed),
                        com.openggf.level.PaletteDisplayColor.green(displayed),
                        com.openggf.level.PaletteDisplayColor.blue(displayed), 1);
            } else com.openggf.level.PaletteDisplayColor.glClear(backdrop, graphics);
        } else {
            glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
        }
    }

    private boolean competitionExitPalette() {
        return state == State.EXITING && titleSelection == 1;
    }

    private void clearCompetitionExitPalette() {
        if (competitionExitPalette()) GameServices.graphics().clearPaletteFadePresentation();
        competitionExitFadePass = 0;
    }

    private boolean finalPalettesWereCleared() {
        return introComplete && !sonicPaletteLoaded;
    }

    boolean isFlashingStarVisible() {
        return flashingStarSprite.active && flashingStarVisible;
    }

    /**
     * Plays the sparkle sound for a specific index (0=init, 1-9=star positions).
     * Each index can only play once per title screen session, preventing any
     * possibility of repeated playback regardless of state machine behavior.
     */
    private void playSparkleAtIndex(int index) {
        if (index < 0 || index >= sparklePlayedAt.length) {
            LOGGER.warning("Sparkle index out of range: " + index + " at frame " + frameCounter);
            return;
        }
        if (sparklePlayedAt[index]) {
            LOGGER.fine("Sparkle #" + index + " already played, blocked at frame " + frameCounter);
            return;
        }
        sparklePlayedAt[index] = true;
        LOGGER.fine("Playing sparkle #" + index + " at frame " + frameCounter);
        GameServices.audio().playSfx(Sonic2Sfx.SPARKLE.id);
    }

    @Override
    public void reset() {
        titleCharactersResolved = false; titleLead = null; titleSidekick = null;
        clearCompetitionExitPalette();
        GameServices.audio().stopSegaPcm();
        state = State.INACTIVE;
        flashingStarVisible = false;
        cameraX = -0x280;
        frameCounter = 0;
        attractTitleTicks = 0;
        fadeTimer = 0;
        introTextTimer = 0;
        segaLogoTimer = 0;
        segaPcmStarted = false;
        segaLogoPhase = SegaLogoPhase.VISUAL;
        segaEndWaitTimer = 0;
        segaLogoFadePhase = SegaLogoFadePhase.ACTIVE;
        segaLogoFadeTimer = 0;
        creditTextCached = false;
        introComplete = false;
        musicPlaying = false;
        sonicPaletteLoaded = false;
        spritesInitialized = false;
        exitAction = TitleScreenAction.OTHER;
        LOGGER.info("Title screen reset to inactive");
    }

    @Override
    public State getState() {
        return state;
    }

    @Override
    public boolean isExiting() {
        return state == State.EXITING && (titleSelection != 1 || competitionExitFadePass >= FADE_DURATION);
    }

    @Override
    public boolean isActive() {
        return state != State.INACTIVE;
    }

    @Override
    public TitleScreenAction consumeExitAction() {
        TitleScreenAction action = exitAction;
        exitAction = TitleScreenAction.OTHER;
        return action;
    }

    /**
     * Lightweight animated sprite state for the title screen intro.
     */
    private static class AnimatedSprite {
        int x;
        int y;
        int mappingFrame;
        boolean active;
        int posArrayIndex;
        int posCounter;

        void reset() {
            x = 0;
            y = 0;
            mappingFrame = 0;
            active = false;
            posArrayIndex = 0;
            posCounter = 0;
        }
    }
}
