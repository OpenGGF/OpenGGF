package com.openggf.tools;

import com.openggf.GameLoop;
import com.openggf.game.GameMode;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.CheckpointState;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.LevelBackdropResultsScreen;
import com.openggf.game.ResultsScreen;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.control.RecordedInputOwnership;
import com.openggf.graphics.pipeline.UiRenderPipeline;
import com.openggf.graphics.shaderlib.RewindVhsEffectPass;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelMotionAccess;
import com.openggf.level.PictureSelection;
import com.openggf.route.PadRow;
import com.openggf.route.PhysicalButton;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Arrays;
import java.util.Objects;

import static com.openggf.platform.gl.GL.GL_COLOR_BUFFER_BIT;
import static com.openggf.platform.gl.GL.GL_DEPTH_BUFFER_BIT;
import static com.openggf.platform.gl.GL.GL_LINES;
import static com.openggf.platform.gl.GL.glClear;
import static com.openggf.platform.gl.GL.glClearColor;
import static com.openggf.platform.gl.GL.glFinish;
import static com.openggf.platform.gl.GL.glViewport;

/**
 * A booted, steppable, renderable gameplay session for arbitrary captures.
 *
 * <p>This is the production boot path ({@link HeadlessGameBoot} + {@link GameLoop#step()})
 * rather than the test fixtures: the fixture forces headless graphics, and the
 * {@code LevelFrameTestStep} render recipe used by the visual tests draws tiles and
 * objects but never the playable sprite. Input arrives per frame as a
 * {@link Bk2FrameInput} through the {@code InputHandler} logical override, so an
 * authored input log and a recorded BK2 drive the session identically.
 *
 * <p>Cross-game donation: headless boot initializes the configured donor after
 * subsystem reset and before the original team and native entry owners bind.
 * This session retains a late fallback for a host that returns without an active
 * requested provider, and verifies activation. Originating fallback: FBZ2
 * {@code $1DC0} squeeze capture, 2026-09-13; original-roster correction: CNZ1
 * donor carry screenshots, 2026-10-14.
 */
public final class GameplayCaptureSession implements AutoCloseable {

    /** Height of the logical framebuffer; every supported width pairs with it. */
    public static final int HEIGHT = 224;

    private final HeadlessGameBoot boot;
    private final int width;
    private final int outputWidth;
    private final int outputHeight;
    private GameLoop loop;
    private final RewindVhsEffectPass rewindEffect = new RewindVhsEffectPass();
    private AbstractPlayableSprite player;
    private Bk2FrameInput previousInput;
    private boolean closed;
    private long lastLevelSubmissionNanos;

    public GameplayCaptureSession(Settings settings) {
        this(settings, settings.width());
    }

    /** Exercise an actual GL output viewport independently of the native tile grid. */
    public GameplayCaptureSession(Settings settings, int outputWidth) {
        this(settings, outputWidth, HEIGHT);
    }

    /** Draw gameplay at the host viewport size while retaining the logical level dimensions. */
    public GameplayCaptureSession(Settings settings, int outputWidth, int outputHeight) {
        Objects.requireNonNull(settings, "settings");
        if (outputWidth < 1 || outputHeight < 1) throw new IllegalArgumentException("Invalid output viewport");
        this.outputWidth = outputWidth;
        this.outputHeight = outputHeight;
        this.width = settings.width();
        WidescreenAspect aspect = Arrays.stream(WidescreenAspect.values())
                .filter(candidate -> candidate.matchesFixedWidth(settings.width()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported capture width "
                        + settings.width() + "; supported: " + Arrays.toString(WidescreenAspect.values())));
        this.boot = new HeadlessGameBoot(outputWidth, Math.max(outputHeight, HEIGHT * 2), settings.width(), HEIGHT);
        SonicConfigurationService config = GameServices.configuration();
        config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE,
                settings.drawMode() == null ? "EDGE" : settings.drawMode());
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DORMANT_STYLE,
                settings.dormantStyle() == null ? "NORMAL" : settings.dormantStyle());
        config.setSessionOverride(SonicConfiguration.DISPLAY_WINDOW_AUTOSIZE, false);
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH, settings.width());
        config.setSessionOverride(SonicConfiguration.SCREEN_HEIGHT, HEIGHT);
        config.setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, true);
        config.setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.EDITOR_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, settings.mainCharacter());
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, settings.sidekickCharacter());
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, settings.donorActive());
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, settings.donor());
        if (settings.donorRom() != null) {
            SonicConfiguration donorKey = switch (settings.donor()) {
                case "s1" -> SonicConfiguration.SONIC_1_ROM;
                case "s2" -> SonicConfiguration.SONIC_2_ROM;
                case "s3k" -> SonicConfiguration.SONIC_3K_ROM;
                case "scd" -> SonicConfiguration.SONIC_CD_DISC;
                default -> throw new IllegalArgumentException("Unknown donor game: " + settings.donor());
            };
            config.setSessionOverride(donorKey, settings.donorRom().toAbsolutePath().toString());
        }
        config.resolveDisplayAspect();
    }

    private boolean startAtTitle;
    private boolean liveRewindKeyHeld;
    private boolean liveRewindHalfHeld;
    private boolean liveRewindDoubleHeld;
    private com.openggf.graphics.PixelFontTextRenderer liveRewindHudText;
    private com.openggf.mods.code.DevelopmentPatchLoader.PreparedDecorator developmentMod;
    private final DevelopmentResolverScope developmentResolver = new DevelopmentResolverScope();
    /**
     * Records live rewind history for this capture (off by default), so {@link #holdLiveRewind}
     * can run the production held-key rewind with its VHS picture and transport plate.
     */
    /**
     * Declared capture setup: the level timer a positioned start carried in, in frames (the HUD
     * clock's minutes, seconds and frames). Without it a shot filmed deep in an act from a
     * positioned boot shows TIME 0:00. Written after boot, through the same setter checkpoint
     * restores use.
     */
    public void declareTimer(long frames) {
        requireBooted();
        GameServices.level().getLevelGamestate().setTimerFrames(frames);
    }

    public void enableLiveRewind() {
        GameServices.configuration().setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, true);
    }

    /**
     * Records live rewind history and pins the plan's budget settings for this capture's session
     * (unset values keep the configuration's), as the player's settings would.
     */
    public void enableLiveRewind(GameplayCaptureRewindPlan plan) {
        enableLiveRewind();
        SonicConfigurationService config = GameServices.configuration();
        if (plan.scope() != null) config.setSessionOverride(SonicConfiguration.REWIND_BUDGET_SCOPE, plan.scope());
        if (plan.seconds() != null) config.setSessionOverride(SonicConfiguration.REWIND_BUDGET_SECONDS, plan.seconds());
        if (plan.refillOnLifeLoss() != null)
            config.setSessionOverride(SonicConfiguration.REWIND_REFILL_ON_LIFE_LOSS, plan.refillOnLifeLoss());
        if (plan.bonusStages() != null) config.setSessionOverride(SonicConfiguration.REWIND_BONUS_STAGES, plan.bonusStages());
        if (plan.specialStages() != null)
            config.setSessionOverride(SonicConfiguration.REWIND_SPECIAL_STAGES, plan.specialStages());
    }

    /**
     * Holds or releases the configured live rewind key before the next step, as a player
     * would; LiveRewindManager reads the physical key, which the recorded controller
     * override leaves untouched.
     */
    public void holdLiveRewind(boolean held) {
        holdLiveRewind(held ? GameplayCaptureRewindPlan.Speed.NORMAL : null);
    }

    /**
     * Holds the live rewind key with the configured half- or double-speed modifier key for
     * {@code speed}, or releases all of them when it is null. Key events go through the same
     * physical input path a player's keyboard uses.
     */
    public void holdLiveRewind(GameplayCaptureRewindPlan.Speed speed) {
        requireBooted();
        SonicConfigurationService config = GameServices.configuration();
        // Modifiers first, so the rewind key's first held frame already reads its speed.
        setKey(config.getInt(SonicConfiguration.LIVE_REWIND_HALF_SPEED_KEY),
                speed == GameplayCaptureRewindPlan.Speed.HALF, liveRewindHalfHeld);
        liveRewindHalfHeld = speed == GameplayCaptureRewindPlan.Speed.HALF;
        setKey(config.getInt(SonicConfiguration.LIVE_REWIND_DOUBLE_SPEED_KEY),
                speed == GameplayCaptureRewindPlan.Speed.DOUBLE, liveRewindDoubleHeld);
        liveRewindDoubleHeld = speed == GameplayCaptureRewindPlan.Speed.DOUBLE;
        setKey(config.getInt(SonicConfiguration.LIVE_REWIND_KEY), speed != null, liveRewindKeyHeld);
        liveRewindKeyHeld = speed != null;
    }

    private void setKey(int key, boolean held, boolean wasHeld) {
        if (held == wasHeld) return;
        loop.getInputHandler().handleKeyEvent(key,
                held ? org.lwjgl.glfw.GLFW.GLFW_PRESS : org.lwjgl.glfw.GLFW.GLFW_RELEASE);
    }

    /** Capture production title initialization and its ordinary GameLoop launch transition. */
    public void startAtTitle() { startAtTitle = true; boot.setBootToTitle(true); }
    /** Enable the existing ROM-backed SMPS presentation producer before boot. */
    /** Turns synthesis on at full music and sound-effect volume, whatever the player's saved volumes are. */
    public void enableAudio() {
        SonicConfigurationService config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.AUDIO_MUSIC_VOLUME, 100);
        config.setSessionOverride(SonicConfiguration.AUDIO_SFX_VOLUME, 100);
    }

    /** Keeps sound effects and silences music in the captured audio. */
    public void silenceMusic() {
        GameServices.configuration().setSessionOverride(SonicConfiguration.AUDIO_MUSIC_VOLUME, 0);
    }

    private boolean showTitleCard;
    private boolean completeSpecialStage;
    /** How many video frames long the film is so far. */
    private long filmFrames;
    private boolean interpolation;
    private final LevelMotionAccess.Paced pacedMotion = new LevelMotionAccess.Paced();

    /**
     * Retains the production display-interpolation history ({@code display.interpolation}) after
     * each direct gameplay step or interactive Game Speed tick, so {@link #render(PictureSelection)}
     * can draw pictures between the two newest logic frames. Off by default: captures stay exact.
     */
    public void enableInterpolation() {
        interpolation = true;
    }

    /** Boots with a packaged patch mod applied, as if it were enabled in the launcher. */
    public void applyMod(Path modJar) throws IOException {
        if (loop != null) throw new IllegalStateException("capture session is already booted");
        var next = com.openggf.mods.code.DevelopmentPatchLoader.openJar(modJar);
        if (developmentMod != null) developmentMod.close();
        developmentMod = next;
        boot.setLaunchModuleDecorator((module, request) ->
                withMutatorRequests(developmentResolver.decorate(developmentMod, module, request)));
    }

    private com.openggf.mods.mutators.MutatorLaunchRequests mutatorRequests;

    /**
     * Declared capture setup: enables mutators of the applied mod package for this capture's
     * world, each {@code id[:option=value,...]}. They are laid over the saved preferences as
     * requested settings, admitted at the world's LAUNCH boundary like a Start from the
     * mutator title, and never saved. Call after {@link #applyMod} and before boot.
     */
    public void requestMutators(java.util.List<String> specs) {
        if (loop != null) throw new IllegalStateException("capture session is already booted");
        if (developmentMod == null) throw new IllegalStateException("--mutator needs --mod");
        mutatorRequests = specs.isEmpty() ? null : com.openggf.mods.mutators.MutatorLaunchRequests.parse(specs);
    }

    private com.openggf.game.GameModule withMutatorRequests(com.openggf.game.GameModule decorated) {
        var requests = mutatorRequests;
        if (requests == null || decorated == null) return decorated;
        return new com.openggf.game.patch.DelegatingGameModule(decorated, decorated.getIdentifier()) {
            @Override public <T> T getGameService(Class<T> type) {
                if (type == com.openggf.mods.mutators.MutatorLaunchRequests.class) return type.cast(requests);
                return super.getGameService(type);
            }
        };
    }

    /**
     * After boot, every requested mutator must be admitted and enabled. A package that does
     * not support this game/team, or a launch that refused the settings, fails the capture
     * instead of filming stock play.
     */
    public void verifyRequestedMutators() {
        requireBooted();
        if (mutatorRequests == null) return;
        var world = com.openggf.game.session.SessionManager.getCurrentWorldSession();
        var state = world == null ? null : com.openggf.mods.mutators.MutatorWorldAccess.state(world);
        if (state == null) throw new IllegalStateException("--mutator: the --mod package installed no mutators for this "
                + "game and team");
        String admission = com.openggf.mods.mutators.MutatorWorldAccess.admissionError(world);
        for (var request : mutatorRequests.requests()) {
            var owned = state.definitions().stream().filter(o -> o.key().equals(request.id().replace('/', ':'))
                    || o.definition().localId().equals(request.id())).findFirst().orElseThrow();
            var admitted = state.admitted().get(owned.key());
            if (admitted == null || !admitted.enabled())
                throw new IllegalStateException("--mutator " + request.id() + " was not admitted"
                        + (admission.isBlank() ? "" : ": " + admission));
        }
    }

    void useOriginalRecordingForNextBoot() {
        boot.useOriginalRecordingForNextBoot();
    }

    void declareNativeLevelStart() {
        boot.setEntryProvenance(com.openggf.game.session.LevelEntryProvenance.NATIVE_LEVEL_START);
    }

    /** Boots the level, consumes the title card, and optionally teleports the leader. */
    public void boot(Path romPath, int zone, int act, Settings settings) throws IOException {
        boot(romPath, zone, act, settings, null);
    }

    /** Keep the seed at the normal pre-level boot boundary for repeatable opening benchmarks. */
    void boot(Path romPath, int zone, int act, Settings settings, Long seed) throws IOException {
        boot(() -> boot.boot(romPath, zone, act, seed), settings);
    }

    /**
     * Boots a stock game hosted from media other than a cartridge ROM (Sonic CD's disc); the
     * caller owns {@code source}. Everything after the load is the ROM boot's.
     */
    public void boot(com.openggf.game.GameDataSource source, com.openggf.game.GameModule module, int zone, int act,
                     Settings settings) throws IOException {
        boot(() -> boot.boot(source, module, zone, act), settings);
    }

    private interface LoopBoot {
        com.openggf.GameLoop boot() throws IOException;
    }

    private void boot(LoopBoot loopBoot, Settings settings) throws IOException {
        if (loop != null) {
            throw new IllegalStateException("session is already booted");
        }
        if (startAtTitle && settings.endOfLevel()) {
            throw new IllegalArgumentException("--end-of-level requires direct-level capture, not --title-screen");
        }
        boolean positionedWithoutTitle = !settings.showTitleCard() && !startAtTitle
                && (settings.startX() != null || settings.startY() != null);
        if (positionedWithoutTitle) {
            // The S3K load profile uses this provenance to install the
            // loc_62B6 title owner before the first Load_Sprites.
            declareNativeLevelStart();
        }
        loop = loopBoot.boot();
        glViewport(0, 0, outputWidth, outputHeight);
        GameServices.graphics().setViewport(0, 0, outputWidth, outputHeight);
        if (GameServices.configuration().getBoolean(SonicConfiguration.LIVE_REWIND_VHS_EFFECT)) {
            rewindEffect.prewarm(width, HEIGHT, width, HEIGHT);
        }
        LevelManager level = GameServices.level();
        showTitleCard = settings.showTitleCard();
        completeSpecialStage = settings.completeSpecialStage();
        // Omit only presentation. The native title owner must still retire its
        // children/admission lease and publish any title-owned level objects.
        if (!showTitleCard) {
            level.skipPendingInitialTitleCardPresentation();
        }
        if (loop.getCurrentGameMode() != GameMode.LEVEL
                && !(showTitleCard && loop.getCurrentGameMode() == GameMode.TITLE_CARD)
                && !(startAtTitle && loop.getCurrentGameMode() == GameMode.TITLE_SCREEN)) {
            throw new IllegalStateException("capture did not boot into LEVEL mode: " + loop.getCurrentGameMode());
        }
        if (settings.donorActive()) {
            CrossGameFeatureProvider provider = GameServices.crossGameFeatures();
            if (!CrossGameFeatureProvider.isActive()) {
                provider.initialize(settings.donor());
                GameplayTeamBootstrap.BootstrappedTeam team = GameplayTeamBootstrap.registerActiveTeam(
                        GameServices.module(), GameServices.sprites(), GameServices.configuration());
                GameServices.camera().setFocusedSprite(team.mainSprite());
                level.refreshPlayableSpriteArt();
            }
            if (!CrossGameFeatureProvider.isActive()) {
                throw new IllegalStateException("donor '" + settings.donor()
                        + "' did not activate; check the donor ROM configuration");
            }
        }
        if (settings.emeraldStates() != null) {
            // Declared capture setup: one Collected_emeralds_array value (0-3) per emerald,
            // seven in S3K and six in Sonic 1 and Sonic 2 (where 1 marks a collected emerald).
            java.util.List<Integer> states = settings.emeraldStates().chars()
                    .map(c -> c - '0').boxed().toList();
            if (states.size() < 6 || states.size() > 7 || states.stream().anyMatch(v -> v < 0 || v > 3)) {
                throw new IllegalArgumentException("--emeralds needs six or seven digits 0-3");
            }
            GameServices.gameState().restoreS3kEmeraldProgress(states,
                    states.stream().anyMatch(v -> v >= 2));
        }
        if (settings.vIntRunCount() != null) {
            // Declared capture setup: an inherited V_int_run_count (for example a movie's
            // level entry after a long run), read by objects that gate on its low bits.
            level.getObjectManager().initVblaCounter(settings.vIntRunCount());
        }
        if (settings.reverseGravity()) {
            // Declared capture setup: inherited Reverse_gravity_flag ($FFFFF7C6).
            // Production gravity writers remain authoritative after this initial seed.
            GameServices.gameState().setReverseGravityActive(true);
        }
        if (settings.cameraXSub() != null) {
            // Declared capture setup: the inherited Camera_X_pos low word, which only the
            // 16.16 camera producers (for example Doomsday's sub_82920) observe.
            com.openggf.camera.CameraSubpixelAccess.setXFraction(GameServices.camera(), settings.cameraXSub());
        }
        if (settings.starPost()) {
            // Declared capture setup: a star post already hit, with Saved_X/Y at the requested
            // start. Several acts run a scripted intro on the no-star-post path that overrides
            // --x/--y outright — Sky Sanctuary act 1's SSZ1_ScreenInit forces the arrival camera
            // and Obj_57C1E then writes Player 1 to Camera_Y + $65 — so positioned captures of
            // anything past the intro need the star-post branch the ROM itself provides.
            if (GameServices.level().getCheckpointState() instanceof CheckpointState checkpoint) {
                checkpoint.saveCheckpoint(1,
                        settings.startX() != null ? settings.startX() : 0,
                        settings.startY() != null ? settings.startY() : 0,
                        false);
            }
            level.initLevelEventsForLevel();
        }
        player = GameServices.camera().getFocusedSprite();
        if (player == null) {
            throw new IllegalStateException("no focused playable sprite after boot");
        }
        if (settings.startX() != null || settings.startY() != null) {
            if (settings.startX() != null) {
                NativePositionOps.writeXPosPreserveSubpixel(player, settings.startX());
            }
            if (settings.startY() != null) {
                NativePositionOps.writeYPosPreserveSubpixel(player, settings.startY());
            }
            // A positioned entry moves the whole team, not just the leader: a sidekick left at
            // the act start is thousands of pixels away and never catches up inside a capture,
            // which silently turns any "team" clip into a solo one. The ROM's own level start
            // places the sidekick just behind the leader, so the seed does the same. Declared
            // capture setup, like --x/--y itself.
            // The sidekick is not registered yet at boot, so the seed is deferred to the
            // first steps. See seedSidekickPosition.
            sidekickSeedX = player.getCentreX();
            sidekickSeedY = player.getCentreY();
            sidekickSeedFramesLeft = SIDEKICK_SEED_FRAMES;
            if (GameServices.module().getGameService(com.openggf.game.internal.SpawnerBeforeObjectPass.class) == null) {
                GameServices.camera().updatePosition(true);
            }
            com.openggf.level.LevelCameraInitialization.recenterPositionedEntry(level);
            level.initLevelEventsForLevel();
            // Level/loc_6468 (sonic3k.asm:7880-7899) owns the initial
            // sprite walk. A second ordinary object tick here would advance
            // the positioned world before any LevelLoop input is admitted.
            if (showTitleCard || startAtTitle || !level.hasPendingInitialProcessSpritesPass()) {
                level.updateObjectPositions();
            }
        }
        if (settings.rings() != null) {
            // Declared capture setup: the ring count the route carried in. A boss filmed from a
            // positioned start otherwise begins on zero rings, where the first touch is fatal and
            // the fight cannot be filmed at all. Applied last: --star-post saves a checkpoint with
            // restoreRings false and the reposition re-runs the level events, either of which can
            // zero a count written earlier. Ported from the Lava Reef campaign's b35f59d33.
            player.setRingCount(settings.rings());
        }
        if (settings.endOfLevel()) {
            // Declared inherited End_of_level_flag, once after checkpoint/position/ring setup.
            // Production writers remain authoritative on subsequent steps.
            GameServices.gameState().setEndOfLevelFlag(true);
        }

        // loc_6468 (sonic3k.asm:7880-7899) completes the positioned entry's
        // initial object pass before LevelLoop (7916-7927) admits input and
        // increments Level_frame_counter. Positioned logs begin after seed
        // and setup. Legacy unpositioned logs include a pre-arm setup row
        // that also establishes their previous held buttons.
        if (positionedWithoutTitle && level.consumePendingInitialProcessSpritesPass()) {
            com.openggf.level.LevelSpritePresentation.prepare(level, GameServices.sprites());
            // loc_64DC (sonic3k.asm:7906-7914) seeds $7F00 on both pads.
            // Poll_Controller (sonic3k.asm:1310-1329) replaces the held byte
            // and uses its prior value to mask press edges on the first poll.
            int nonStartButtons = 0xFF ^ PhysicalButton.START.bit();
            previousInput = new PadRow(nonStartButtons, nonStartButtons).toEngine(-1);
        }
    }

    /** How far behind the leader a teleported sidekick is placed, as the ROM's level start does. */
    private static final int SIDEKICK_TRAIL_X = 0x20;
    /**
     * How many steps the sidekick seed keeps re-applying. A positioned entry moves the leader in
     * {@link #boot}, but the CPU sidekick is not registered with the sprite manager until the
     * level has stepped, so a seed applied at boot moves nobody — which is how the first
     * version of this failed, silently turning a team clip into a solo one.
     *
     * <p>Re-applying matters as much as waiting. Measured on 2026-09-19 at a Death Egg act 2
     * positioned entry: the seed lands on the first step and the sidekick's own registration
     * puts him back at the level's start position ({@code $0120,$03B0}) on the very next one,
     * from where he walks across the whole act at about a pixel a frame. The seed therefore
     * keeps writing for the whole window instead of stopping at its first success.
     */
    private static final int SIDEKICK_SEED_FRAMES = 4;

    private int sidekickSeedX;
    private int sidekickSeedY;
    private int sidekickSeedFramesLeft;

    /**
     * Places every registered sidekick just behind the teleported leader, the way the ROM's
     * own level start does. {@code getRegisteredSidekicks()} rather than
     * {@code getSidekicks()}: the latter returns an empty list while a zone suppresses its
     * sidekick, which Death Egg does during its entry run.
     */
    private void seedSidekickPosition() {
        if (sidekickSeedFramesLeft <= 0) {
            return;
        }
        sidekickSeedFramesLeft--;
        List<AbstractPlayableSprite> sidekicks = GameServices.sprites().getRegisteredSidekicks();
        if (sidekicks.isEmpty()) {
            return;
        }
        for (AbstractPlayableSprite sidekick : sidekicks) {
            if (sidekick == player) {
                continue;
            }
            NativePositionOps.writeXPosPreserveSubpixel(sidekick,
                    (sidekickSeedX - SIDEKICK_TRAIL_X) & 0xFFFF);
            NativePositionOps.writeYPosPreserveSubpixel(sidekick, sidekickSeedY);
        }
    }

    /** Restore the external driver's edge history after restoring engine-owned gameplay state. */
    void restoreInputHistory(Bk2FrameInput input) {
        requireBooted();
        previousInput = input;
    }

    /**
     * Every future-affecting write this host owns outside the rewind registry: the driver's
     * previous row and the positioned-entry sidekick seed window. A route checkpoint carries it
     * with the engine snapshot so a restored branch ticks the same host writes. Originating
     * task: shared route planner, 2026-11-02.
     */
    public HostState captureHostState() {
        requireBooted();
        return new HostState(this, previousInput, sidekickSeedX, sidekickSeedY, sidekickSeedFramesLeft);
    }

    /** Restores {@link #captureHostState()} after the engine snapshot it was taken with. */
    public void restoreHostState(HostState state) {
        requireBooted();
        if (state.owner != this) throw new IllegalArgumentException("host state belongs to another capture session");
        previousInput = state.previousInput;
        sidekickSeedX = state.sidekickSeedX;
        sidekickSeedY = state.sidekickSeedY;
        sidekickSeedFramesLeft = state.sidekickSeedFramesLeft;
        var sprites = GameServices.spritesOrNull();
        var main = sprites == null ? null : sprites.getMainPlayable();
        if (main != null) player = main;
    }

    /** Applies {@code decorator} to the launched game module; used to admit or reject creator controllers. */
    public void decorateModule(java.util.function.UnaryOperator<com.openggf.game.GameModule> decorator) {
        if (loop != null) throw new IllegalStateException("capture session is already booted");
        boot.setModuleDecorator(decorator);
    }

    /** Opaque host-owned replay state; see {@link #captureHostState()}. */
    public static final class HostState {
        private final GameplayCaptureSession owner;
        private final Bk2FrameInput previousInput;
        private final int sidekickSeedX;
        private final int sidekickSeedY;
        private final int sidekickSeedFramesLeft;

        private HostState(GameplayCaptureSession owner, Bk2FrameInput previousInput, int sidekickSeedX,
                          int sidekickSeedY, int sidekickSeedFramesLeft) {
            this.owner = owner;
            this.previousInput = previousInput;
            this.sidekickSeedX = sidekickSeedX;
            this.sidekickSeedY = sidekickSeedY;
            this.sidekickSeedFramesLeft = sidekickSeedFramesLeft;
        }
    }

    /** Steps one gameplay frame with the given held input ({@code null} = neutral). */
    public void step(Bk2FrameInput input) {
        requireBooted();
        try (var recordedInput = RecordedInputOwnership.acquire(loop.getInputHandler())) {
            stepRecordedInput(input);
        }
    }

    private void stepRecordedInput(Bk2FrameInput input) {
        filmFrames++;
        Bk2FrameInput current = input != null ? input : neutral(previousInput);
        loop.getInputHandler().setLogicalOverride(RecordedInputSnapshots.fromBk2(current, previousInput));
        previousInput = current;
        // A later level load has the same native omitted-title boundary as
        // boot; consuming only its request would discard the owner's teardown.
        if (!showTitleCard) {
            GameServices.level().skipPendingInitialTitleCardPresentation();
        }
        UiRenderPipeline ui = GameServices.graphics().getUiRenderPipeline();
        // Match Engine's fade ownership: a runtime-ready loop services its
        // own fade exactly once. The UI supplies only the pre-runtime fallback.
        if (ui != null && !loop.ownsGameplayFadeLifecycle()) {
            ui.updateFade();
        }
        // Declared setup: the special-stage debug completion, requested on alternate frames
        // until the stage hands over to its results screen.
        boolean pressComplete = completeSpecialStage
                && loop.getCurrentGameMode() == GameMode.SPECIAL_STAGE
                && (previousInput == null || (previousInput.frameIndex() & 1) == 0);
        if (pressComplete) {
            loop.debugCompleteSpecialStageWithEmerald();
        }
        // Engine's live tick installs capture intent before the service and observes it after.
        if (interpolation) LevelMotionAccess.prepareService(GameServices.level(), true);
        loop.step();
        if (interpolation) LevelMotionAccess.observeService(GameServices.level(), GameServices.spritesOrNull(), true);
        // Native menu launches replace the entire runtime. Capture state must
        // follow the same current participant the renderer and GameLoop use.
        var currentSprites = GameServices.spritesOrNull();
        if (currentSprites != null) {
            var currentPlayer = currentSprites.getMainPlayable();
            if (currentPlayer != null) player = currentPlayer;
        }
        // After the frame, not before it: the sidekick's own registration re-places him at the
        // level's start position on the step after the first seed lands, so a seed applied at
        // the top of step() is visible in that frame's state line and gone from the next one.
        if (startAtTitle) {
            var focused = GameServices.camera().getFocusedSprite();
            if (focused != null) player = focused;
        }
        seedSidekickPosition();
    }

    /** Optional interactive owner; one input-log row is one presentation, including menu and hold rows. */
    void stepPresentation(Bk2FrameInput input, MutatorGameplayCaptureTool.PresentationInput driver) {
        requireBooted();
        filmFrames++;
        pacedMotion.beginService(interpolation);
        try (var recordedInput = RecordedInputOwnership.acquire(loop.getInputHandler())) {
            driver.step(loop, input, showTitleCard, () -> loop.stepPresentationFrameWithMotion(pacedMotion));
        } finally {
            pacedMotion.endService();
        }
        previousInput = input;
        if (startAtTitle) {
            var focused = GameServices.camera().getFocusedSprite();
            if (focused != null) player = focused;
        }
        seedSidekickPosition();
    }

    PictureSelection presentationPicture() {
        var picture = pacedMotion.picture(0);
        return picture == null ? PictureSelection.LATEST : picture;
    }

    /** Renders the current frame through the gameplay renderer and reads it back. */
    public RgbaImage render() {
        return render(true);
    }

    /**
     * Renders one picture of the newest logic frame at {@code selection} through the live window's
     * interpolation owner ({@link LevelMotionAccess#present}, as {@code Engine} draws a window
     * picture). The phase is the caller's: nothing here reads a clock. Needs
     * {@link #enableInterpolation()}; scenes the production path does not blend draw exact.
     */
    public RgbaImage render(PictureSelection selection) {
        requireBooted();
        if (!interpolation) throw new IllegalStateException("enableInterpolation() before the first step");
        LevelMotionAccess.present(GameServices.level(), selection, () -> drawFrame(true));
        return ScreenshotCapture.captureFramebuffer(outputWidth, presentationHeight());
    }

    /** What the production path did with the last phased picture (BLENDED, SNAPPED, PRIMING, ...); diagnostics only. */
    public String lastMotionOutcome() {
        return LevelMotionAccess.panelOutcome(GameServices.level()).substring("lvl ".length());
    }

    /** Renders with or without the sprite pass; the tiles-only image is a baseline for pixel checks. */
    public RgbaImage render(boolean includeSprites) {
        drawFrame(includeSprites);
        return ScreenshotCapture.captureFramebuffer(outputWidth, presentationHeight());
    }

    /**
     * Draws and completes the same sprite, overlay and effect passes as {@link #render()},
     * without reading back pixels. Use for route/state checks that discard the image;
     * pixel comparisons and capture output must still call {@code render}.
     */
    public void renderFrame() {
        drawFrame(true);
    }

    /** For paced capture diagnostics. Level commands have been issued at
     * this point. The return from renderFrame also includes the GL wait. */
    public long lastLevelSubmissionNanos() { return lastLevelSubmissionNanos; }

    /**
     * The gameplay pass ({@code drawWithSpritePriority}'s options), without the game HUD when the capture leaves it
     * out ({@code debug.traceRender.showGameHud} false, as {@code --no-hud} sets).
     */
    private static LevelManager.LevelRenderOptions renderOptions(boolean includeSprites) {
        if (!includeSprites) return LevelManager.LevelRenderOptions.tilesOnly();
        return GameServices.configuration().getBoolean(SonicConfiguration.TRACE_SHOW_GAME_HUD)
                ? LevelManager.LevelRenderOptions.gameplay()
                : new LevelManager.LevelRenderOptions(true, true, true, false, true, true, true);
    }

    private int presentationHeight() {
        var screen = com.openggf.NativeMenuPresentationAccess.screen(loop);
        return com.openggf.game.nativemenu.NativeMenuController.handles(loop.getCurrentGameMode()) && screen != null
                ? screen.presentationHeight() : outputHeight;
    }

    /** Same final gameplay layers as Engine.renderAdvancedFrame, including menu and stage captures. */
    private void finishPresentation(GraphicsManager graphics, boolean showRewind) {
        loop.renderHostedRunOverlay();
        UiRenderPipeline ui = graphics.getUiRenderPipeline();
        if (ui != null) ui.renderFadePass();
        if (showRewind) drawLiveRewindPresentation(graphics);
        loop.renderWorldPolicyOverlay();
    }

    private void drawFrame(boolean includeSprites) {
        requireBooted();
        GraphicsManager graphics = GameServices.graphics();
        LevelManager level = GameServices.level();
        glViewport(0, 0, outputWidth, presentationHeight());
        graphics.setViewport(0, 0, outputWidth, presentationHeight());
        graphics.runPendingRenderThreadTasks();
        if (loop.getCurrentGameMode() == GameMode.SPECIAL_STAGE_RESULTS) {
            renderSpecialStageResults(graphics, level);
            return;
        }
        if (loop.getCurrentGameMode() == GameMode.SPECIAL_STAGE && !specialStageEntryShowsLevel()) {
            renderSpecialStage(graphics);
            return;
        }
        if (loop.getCurrentGameMode() == GameMode.TITLE_SCREEN && !loop.isTitleEntryShowingLevel()) {
            var title = loop.getTitleScreenProvider();
            title.setClearColor(); glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            title.draw(graphics);
            title.drawOverlay(new com.openggf.mods.ui.LevelOverlayCanvas(graphics,
                    graphics.getProjectionWidth(), graphics.getConfiguredScreenHeightPx()));
            graphics.flushScreenSpace();
            finishPresentation(graphics, false);
            glFinish(); return;
        }
        if (loop.getCurrentGameMode() == GameMode.DATA_SELECT) {
            var dataSelect = loop.getDataSelectProvider();
            dataSelect.setViewportWidth(width);
            dataSelect.setClearColor(); glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            graphics.resetForFixedFunction();
            dataSelect.draw(); graphics.flushScreenSpace();
            finishPresentation(graphics, false);
            glFinish(); return;
        }
        if (com.openggf.game.nativemenu.NativeMenuController.handles(loop.getCurrentGameMode())) {
            var nativeScreen = com.openggf.NativeMenuPresentationAccess.screen(loop);
            if (nativeScreen == null) throw new IllegalStateException("Native mode has no screen");
            nativeScreen.setClearColor();
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            graphics.resetForFixedFunction();
            nativeScreen.draw();
            graphics.flushScreenSpace();
            finishPresentation(graphics, false);
            glFinish(); return;
        }
        level.setClearColor();
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        var controller = includeSprites ? com.openggf.game.mode.ControlledFrameRuntime.controller(
                com.openggf.game.session.SessionManager.getCurrentGameplayMode()) : null;
        boolean nativeTitle = com.openggf.game.mode.ControlledFrameRuntime.isNativeTitlePresentationActive(
                com.openggf.game.session.SessionManager.getCurrentGameplayMode());
        var shown = showTitleCard ? loop.getTitleCardProvider() : null;
        var titleCard = shown != null && (loop.getCurrentGameMode() == GameMode.TITLE_CARD
                || nativeTitle || shown.isOverlayActive()) ? shown : null;
        boolean titleCardDrawn = false;
        if (nativeTitle || controller == null || !controller.drawScene(graphics, GameServices.camera(), level)) {
            Runnable levelDraw = () -> level.drawWithRenderOptions(GameServices.sprites(), renderOptions(includeSprites));
            if (com.openggf.game.internal.TitleCardBeneathLevelHud.appliesTo(titleCard)) {
                // Engine.drawLevelWithTitleCard: the card sits beneath the level HUD.
                titleCardDrawn = com.openggf.level.LevelHudUnderlay.draw(level, levelDraw, () -> {
                    graphics.flush();
                    graphics.resetForFixedFunction();
                    titleCard.draw();
                    graphics.flushScreenSpace();
                });
            } else {
                levelDraw.run();
            }
        }
        com.openggf.Engine.flushSceneCommands(graphics, loop.getCurrentGameMode());
        if (controller != null && !nativeTitle) {
            graphics.resetForFixedFunction();
            controller.drawOverlay(graphics, GameServices.camera(), level);
            graphics.flushScreenSpace();
        }
        if (titleCard != null && !titleCardDrawn) {
            // Engine.drawTitleCardMode / drawActiveLevelTitleCardOverlay.
            graphics.resetForFixedFunction();
            titleCard.draw();
            graphics.flushScreenSpace();
        }
        var overlay = loop.getCurrentGameMode()==GameMode.LEVEL
                ? GameServices.module().getGameService(com.openggf.game.LevelInputOverlay.class) : null;
        if (overlay != null) { graphics.resetForFixedFunction(); overlay.drawOverlay(); graphics.flushScreenSpace(); }
        finishPresentation(graphics, true);
        lastLevelSubmissionNanos = System.nanoTime();
        glFinish();
    }

    /**
     * Engine's post-scene order for every gameplay mode: after the fade pass, the VHS picture
     * search while live rewind runs, then the live rewind transport plate. Special stages draw
     * through their own provider but rewind (and show both) like levels and bonus stages.
     */
    private void drawLiveRewindPresentation(GraphicsManager graphics) {
        if (GameServices.configuration().getBoolean(SonicConfiguration.LIVE_REWIND_VHS_EFFECT)) {
            rewindEffect.apply(loop.liveRewindEffectIntensity(), loop.liveRewindEffectSpeed(),
                    RewindVhsEffectPass.REWIND_SCROLL_DIRECTION,
                    GameServices.configuration().getBoolean(SonicConfiguration.LIVE_REWIND_VHS_TEAR_BANDS),
                    width, HEIGHT, graphics.getViewportX(), graphics.getViewportY(),
                    graphics.getViewportWidth(), graphics.getViewportHeight());
        }
        if (liveRewindHudText == null) liveRewindHudText = com.openggf.graphics.PixelFontTextRenderer.compactMenu();
        liveRewindHudText.setProjectionMatrix(com.openggf.mods.scene.host.SceneSurface.projection(width, HEIGHT));
        if (loop.getCurrentGameMode() == GameMode.LEVEL)
            com.openggf.game.presentation.CreationDialogue.render(GameServices.level(), liveRewindHudText, graphics,
                    width, com.openggf.mods.scene.host.SceneSurface.projection(width, HEIGHT));
        loop.renderLiveRewindHud(liveRewindHudText);
    }

    /** Engine.drawSpecialStageResults: optional level backdrop, then the results sprites. */
    /**
     * Engine.specialStageEntryShowsLevel: during the stage's entry fade-to-white the level's last
     * frame stays on screen, so the ordinary level path below draws it, as Engine's dispatcher does.
     */
    private boolean specialStageEntryShowsLevel() {
        var provider = loop.getActiveSpecialStageProvider();
        return provider != null && provider.isEntryFadeToWhiteActive();
    }

    /**
     * Engine.applySpecialStageClearColor then drawSpecialStage, followed by Engine's frame flush and
     * UI fade pass: the provider's clear colour (black without one), a screen-space camera, the
     * provider's viewport for this capture's width, then the provider's own draw.
     */
    private void renderSpecialStage(GraphicsManager graphics) {
        com.openggf.game.SpecialStageProvider provider = loop.getActiveSpecialStageProvider();
        if (provider != null) {
            provider.setClearColor();
        } else {
            glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
        }
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        Camera camera = GameServices.camera();
        camera.setX((short) 0);
        camera.setY((short) 0);
        if (provider != null) {
            provider.setSpecialStageViewport(com.openggf.game.SpecialStageViewport.fromLogicalWidth(width));
            if (provider instanceof com.openggf.game.internal.SpecialStageDisplays displays) {
                displays.displayClock(() -> filmFrames * 1_000_000_000L / GameServices.audio().presentationFrameRate());
            }
            if (com.openggf.game.SpecialStageDebugCapabilities.orNone(provider.debugCapabilities()).spriteViewer()
                    && provider.isSpriteDebugMode() && provider.getDebugProvider() != null) {
                provider.getDebugProvider().draw();
            } else {
                provider.draw();
            }
        }
        graphics.flush();
        finishPresentation(graphics, true);
        glFinish();
    }

    private void renderSpecialStageResults(GraphicsManager graphics, LevelManager level) {
        ResultsScreen results = loop.getResultsScreen();
        // Engine.applySpecialStageResultsClearColor: the screen's CRAM backdrop, else white.
        com.openggf.level.PaletteDisplayColor.glClear(com.openggf.game.LevelBackdropResultsScreen
                .resultsBackdropOr(results, new com.openggf.level.Palette.Color((byte) 255, (byte) 255, (byte) 255)),
                graphics);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        if (results != null) {
            if (results instanceof LevelBackdropResultsScreen backdrop && backdrop.drawsLevelBackdrop()) {
                backdrop.prepareLevelBackdropDraw();
                level.drawWithRenderOptions(GameServices.sprites(),
                        LevelManager.LevelRenderOptions.previewCapture());
                graphics.flush();
            } else {
                // Engine.drawSpecialStageResults draws a backdrop-less screen in screen space.
                GameServices.camera().setX((short) 0);
                GameServices.camera().setY((short) 0);
            }
            results.setViewportWidth(width);
            graphics.beginPatternBatch();
            java.util.List<com.openggf.graphics.GLCommand> commands = new java.util.ArrayList<>();
            results.appendRenderCommands(commands);
            graphics.flushPatternBatch();
            // Engine registers the screen's appended commands after the pattern batch.
            if (!commands.isEmpty()) {
                graphics.registerCommand(new com.openggf.graphics.GLCommandGroup(
                        GL_LINES, commands));
            }
            graphics.flushScreenSpace();
        }
        finishPresentation(graphics, false);
        glFinish();
    }

    public AbstractPlayableSprite player() {
        requireBooted();
        return player;
    }

    public GameLoop loop() {
        requireBooted();
        return loop;
    }

    public int width() {
        return width;
    }

    /** One CSV-friendly line of leader/camera state for the frame just stepped. */
    /**
     * {@code sk_present,sk_x,sk_y}. {@code getRegisteredSidekicks()} rather than
     * {@code getSidekicks()}, so a sidekick a zone is suppressing still reports its position
     * instead of vanishing from the log: telling "there is no Player 2" apart from "Player 2 is
     * parked somewhere" is the whole reason these columns exist.
     */
    private static String sidekickState(AbstractPlayableSprite player) {
        List<AbstractPlayableSprite> sidekicks = GameServices.sprites().getRegisteredSidekicks();
        for (AbstractPlayableSprite sidekick : sidekicks) {
            if (sidekick == player) {
                continue;
            }
            return "1," + (sidekick.getCentreX() & 0xFFFF) + "," + (sidekick.getCentreY() & 0xFFFF);
        }
        return "0,,";
    }

    public String stateLine(int frame, Bk2FrameInput input) {
        requireBooted();
        return stateLine(frame, player, String.valueOf(loop.getCurrentGameMode()), input);
    }

    /**
     * One {@link #stateHeader()} row for {@code player} and the current camera; the trace capture
     * writes the same columns for its frames.
     */
    static String stateLine(long frame, AbstractPlayableSprite player, String mode, Bk2FrameInput input) {
        Camera camera = GameServices.camera();
        return frame
                + "," + (player.getCentreX() & 0xFFFF)
                + "," + (player.getCentreY() & 0xFFFF)
                + "," + player.getXSpeed()
                + "," + player.getYSpeed()
                + "," + player.getGSpeed()
                + "," + (player.getAir() ? 1 : 0)
                + "," + (player.getRolling() ? 1 : 0)
                + "," + (player.getSpindash() ? 1 : 0)
                + "," + (player.isHurt() ? 1 : 0)
                + "," + (player.getDead() ? 1 : 0)
                + "," + player.getRingCount()
                + "," + player.getMappingFrame()
                + "," + (camera.getX() & 0xFFFF)
                + "," + (camera.getY() & 0xFFFF)
                + "," + sidekickState(player)
                + "," + (player.isHighPriority() ? 1 : 0)
                + "," + mode
                + "," + (input == null ? "" : input.rawLine());
    }

    /** Explicit title-first host observation; legacy route rows keep their input-last schema. */
    public String stateLineWithHostState(int frame, Bk2FrameInput input) {
        return stateLine(frame, input) + "," + (loop.isPaused() ? 1 : 0) + "," + mutatorRevision()
                + "," + stageplayDialogueColumns(com.openggf.ModSceneCaptureAccess.stageplayDialogue(loop));
    }

    /** A mod scene's cutscene: asset path, active dialogue line (-1 none), fully revealed, last frame of the line. */
    static String stageplayDialogueColumns(com.openggf.stageplay.StageplayCutsceneRun.DialogueState state) {
        if (state == null) return ",-1,0,0";
        return csvField(state.asset()) + "," + state.line() + "," + (state.ready() ? 1 : 0) + "," + (state.end() ? 1 : 0);
    }

    private static String csvField(String value) {
        return value.indexOf(',') < 0 && value.indexOf('"') < 0 && value.indexOf('\n') < 0 ? value
                : '"' + value.replace("\"", "\"\"") + '"';
    }

    private long mutatorRevision() {
        var state = com.openggf.mods.mutators.MutatorWorldAccess.state(com.openggf.game.session.SessionManager.getCurrentWorldSession());
        return state == null || state.isClosed() ? 0 : state.effective().revision();
    }
    public static String stateHeader() {
        return "frame,x,y,xvel,yvel,gspeed,air,rolling,spindash,hurt,dead,rings,mapping_frame,cam_x,cam_y,"
                + "sk_present,sk_x,sk_y,high_priority,mode,input";
    }

    public static String stateHeaderWithHostState() {
        return stateHeader() + ",host_paused,mutator_revision,stageplay,dialogue_line,dialogue_ready,dialogue_end";
    }

    private static Bk2FrameInput neutral(Bk2FrameInput previous) {
        int index = previous == null ? 0 : previous.frameIndex() + 1;
        return new Bk2FrameInput(index, 0, 0, false, 0, 0, false, "|..|........|........|");
    }

    private void requireBooted() {
        if (loop == null || closed) {
            throw new IllegalStateException("capture session is not active");
        }
    }

    /** True while the boot's no-device audio backend is installed; captures assert it before drawing. */
    public boolean usesNullAudioBackend() {
        return boot.hasInstalledNullAudioBackend();
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            rewindEffect.dispose();
            // The graphics singleton caches shader, atlas and palette GL objects that
            // belong to this window's context. Release them while the context is still
            // current, or a second session in the same process renders black frames.
            com.openggf.game.session.WorldSessionPolicyAccess.closeScreens(com.openggf.game.session.SessionManager.getCurrentWorldSession());
            GraphicsManager.destroyForReinit();
        } finally {
            try {
                // Retire creator callbacks before releasing the jar loader that defines them.
                boot.close();
            } finally {
                try {
                    developmentResolver.close();
                    if (developmentMod != null) developmentMod.close();
                } catch (IOException failure) {
                    throw new java.io.UncheckedIOException("Failed to close capture mod loader", failure);
                } finally {
                    developmentMod = null;
                    GameServices.configuration().clearSessionOverrides();
                }
            }
        }
    }

    /** Capture-local publication after deterministic disable and successful registration, before managers. */
    static final class DevelopmentResolverScope implements AutoCloseable {
        private com.openggf.ModSubsystem subsystem;
        private com.openggf.level.objects.RewindClassResolver previous;
        private com.openggf.level.objects.RewindClassResolver installed;

        com.openggf.game.GameModule decorate(
                com.openggf.mods.code.DevelopmentPatchLoader.PreparedDecorator prepared,
                com.openggf.game.GameModule base, com.openggf.game.patch.GameplayLaunchRequest request) {
            var effective = prepared.apply(base, request);
            var current = com.openggf.ModSubsystem.current();
            if (subsystem != current) {
                close();
                subsystem = current;
                previous = current.rewindClassResolver();
            }
            installed = prepared.rewindClassResolver();
            current.installRewindClassResolver(installed);
            return effective;
        }

        @Override public void close() {
            if (subsystem != null && subsystem.rewindClassResolver() == installed) {
                subsystem.installRewindClassResolver(previous);
            }
            subsystem = null;
            previous = null;
            installed = null;
        }
    }

    /**
     * Capture configuration. {@code donor} is {@code off} for native play or a donor
     * game code ({@code s1}, {@code s2}); {@code donorRom} overrides the configured donor
     * ROM path when non-null; {@code sidekickCharacter} is blank for solo.
     */
    public record Settings(int width, String mainCharacter, String sidekickCharacter, String donor,
                           Path donorRom, Integer startX, Integer startY, String emeraldStates,
                           boolean showTitleCard, boolean completeSpecialStage, Integer vIntRunCount,
                           Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                           boolean endOfLevel, String drawMode, String dormantStyle) {
        /** Pinned EDGE widescreen draw mode: a user's own preference never changes a capture. */
        public Settings(int width, String mainCharacter, String sidekickCharacter, String donor,
                        Path donorRom, Integer startX, Integer startY, String emeraldStates,
                        boolean showTitleCard, boolean completeSpecialStage, Integer vIntRunCount,
                        Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                        boolean endOfLevel) {
            this(width, mainCharacter, sidekickCharacter, donor, donorRom, startX, startY, emeraldStates,
                    showTitleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings, reverseGravity,
                    endOfLevel, "EDGE", "NORMAL");
        }

        public Settings(int width, String mainCharacter, String sidekickCharacter, String donor,
                        Path donorRom, Integer startX, Integer startY, String emeraldStates,
                        boolean showTitleCard, boolean completeSpecialStage, Integer vIntRunCount,
                        Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity) {
            this(width, mainCharacter, sidekickCharacter, donor, donorRom, startX, startY, emeraldStates,
                    showTitleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings, reverseGravity, false);
        }

        public Settings(int width, String mainCharacter, String sidekickCharacter, String donor,
                        Path donorRom, Integer startX, Integer startY) {
            this(width, mainCharacter, sidekickCharacter, donor, donorRom, startX, startY, null, false,
                    false);
        }

        public Settings(int width, String mainCharacter, String sidekickCharacter, String donor,
                        Path donorRom, Integer startX, Integer startY, String emeraldStates,
                        boolean showTitleCard, boolean completeSpecialStage) {
            this(width, mainCharacter, sidekickCharacter, donor, donorRom, startX, startY, emeraldStates,
                    showTitleCard, completeSpecialStage, null, null, false, null);
        }

        public Settings(int width, String mainCharacter, String sidekickCharacter, String donor,
                        Path donorRom, Integer startX, Integer startY, String emeraldStates,
                        boolean showTitleCard, boolean completeSpecialStage, Integer vIntRunCount,
                        Integer cameraXSub) {
            this(width, mainCharacter, sidekickCharacter, donor, donorRom, startX, startY, emeraldStates,
                    showTitleCard, completeSpecialStage, vIntRunCount, cameraXSub, false, null);
        }

        public Settings(int width, String mainCharacter, String sidekickCharacter, String donor,
                        Path donorRom, Integer startX, Integer startY, String emeraldStates,
                        boolean showTitleCard, boolean completeSpecialStage, Integer vIntRunCount,
                        Integer cameraXSub, Integer rings) {
            this(width, mainCharacter, sidekickCharacter, donor, donorRom, startX, startY, emeraldStates,
                    showTitleCard, completeSpecialStage, vIntRunCount, cameraXSub, false, rings);
        }

        public Settings(int width, String mainCharacter, String sidekickCharacter, String donor,
                        Path donorRom, Integer startX, Integer startY, String emeraldStates,
                        boolean showTitleCard, boolean completeSpecialStage, Integer vIntRunCount,
                        Integer cameraXSub, boolean starPost) {
            this(width, mainCharacter, sidekickCharacter, donor, donorRom, startX, startY, emeraldStates,
                    showTitleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, null);
        }

        public Settings(int width, String mainCharacter, String sidekickCharacter, String donor,
                        Path donorRom, Integer startX, Integer startY, String emeraldStates,
                        boolean showTitleCard, boolean completeSpecialStage, Integer vIntRunCount,
                        Integer cameraXSub, boolean starPost, Integer rings) {
            this(width, mainCharacter, sidekickCharacter, donor, donorRom, startX, startY, emeraldStates,
                    showTitleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings, false);
        }

        public Settings {
            Objects.requireNonNull(mainCharacter, "mainCharacter");
            sidekickCharacter = sidekickCharacter == null ? "" : sidekickCharacter;
            donor = donor == null || donor.isBlank() ? "off" : donor.trim();
        }

        public boolean donorActive() {
            return !"off".equals(donor);
        }
    }
}
