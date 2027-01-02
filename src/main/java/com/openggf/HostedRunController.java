package com.openggf;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PhysicalInput;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.GameSound;
import com.openggf.audio.RemoteMovementAudio;
import com.openggf.game.CharacterPresentation.SignFrame;
import com.openggf.game.GameServices;
import com.openggf.game.RomDataSource;
import com.openggf.game.ShieldType;
import com.openggf.game.ghost.GhostRenderRegistry;
import com.openggf.game.recording.RecordingMainPlayerResolver;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.WorldSession;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.RunwayStop;
import com.openggf.mods.run.DeterminismFingerprint;
import com.openggf.mods.run.GhostPose;
import com.openggf.mods.run.PlayerPose;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.RunStep;
import com.openggf.ghost.GhostFrame;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.mods.ui.LevelOverlayCanvasAccess.HudFrame;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.HostedPlayerBoost;
import com.openggf.sprites.render.HostedPlayerBody;
import com.openggf.sprites.render.HostedSignpost;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Engine side of a launched gameplay run: holds the {@link RunHost}, calls it at fixed points
 * of the level frame, samples the immutable {@link RunStep} after each executed step, draws its
 * ghosts and overlay, and queues its {@link RunHandle} commands for the next safe boundary.
 * {@code GameLoop} owns the transitions; this class only decides and reports.
 */
final class HostedRunController {
    private static final Logger LOGGER = Logger.getLogger(HostedRunController.class.getName());
    private static final int MAX_GHOSTS = 8;
    private static final Consumer<WorldSession> HOSTED_INPUT = HostedRunController::prepareHostedInput;

    /** The scene a run plays behind ({@code SceneGameplay.launchBehind}): ticked and drawn over the run. */
    interface SceneOverlay {
        /** One scene tick with the frame's live input. */
        void update(InputHandler input);

        /** Draws the scene over the level at the run's screen size. */
        void draw(int width, int height);
    }

    private final SonicConfigurationService configuration;
    private final GhostRenderer ghostRenderer = new GhostRenderer();
    private final LocalPlayerLook localLook = new LocalPlayerLook();
    private final GhostRenderRegistry.GhostLayerRenderer layerRenderer = this::renderGhostsForLayer;
    private GhostRenderRegistry registeredRegistry;

    @com.openggf.game.rewind.RewindTransient(reason="Run input queue, consumed before the next executed step")
    private com.openggf.game.arena.RaceEvent pendingRaceEvent;
    private com.openggf.game.arena.RaceSwapApplier raceSwaps;
    private com.openggf.game.arena.HostedArenaSession arenaSession;
    void bindArena(com.openggf.game.arena.HostedArenaSession session) {
        arenaSession = session;
        raceSwaps = session.raceSwaps();
        if (raceSwaps != null) raceSwaps.reset();
        ghostRenderer.setArtSource(session.ghostArtSource());
    }

    private RunSpec spec;
    private RunHost host;
    private Handle handle;
    private long stepOrdinal;
    private int pendingHeldMask;
    private boolean pendingStartHeld;
    private boolean debugAssistThisStep;
    /** Player input is released for the admitted step because the host asked; this run set it. */
    private boolean inputHeld;
    private boolean retryRequested;
    private RunEndReason leaveReason;
    private boolean actCompleteSeen;
    private static final int NATIVE_SCREEN = 320;
    private static final int NATIVE_SCREEN_HEIGHT = 224;
    /** The launching scene asked for every entrance of this run to be closed behind the player. */
    private boolean closesEntrances;
    /** The entrance stays shut behind the player until this arrival's arena takes over. */
    private boolean entranceShut;
    /** The picture has started at the entrance, so a later write only moves the limit. */
    private boolean entranceFramed;
    private boolean spectating;
    private boolean spectateActive;
    private int spectateDx;
    private int spectateDy;
    private SceneOverlay overlay;
    private boolean controlsHeld;
    private boolean controlsHoldApplied;
    private boolean levelCovered;
    private com.openggf.level.objects.HudProfile hudProfile;
    private final com.openggf.level.LevelHudCoverAccess.JoinPainter joinPainter = this::drawJoin;
    private int hudLives = -1;
    private int hudTimeFrames = -1;
    private boolean hudTimeHundredths;
    private boolean sceneLaunch;
    // Only engine-owned drawings can outlive a run. The handle, input, audio and
    // all creator callbacks retire before the first frame of the return fade.
    private record ExitPicture(HostedPlayerBody body, HostedSignpost sign, HudFrame hud,
                               LevelManager encounter) { }
    private HudFrame lastHud;
    private ExitPicture exitPicture;
    private boolean inputSuspended;

    HostedRunController(SonicConfigurationService configuration) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
    }

    boolean isActive() {
        return host != null;
    }

    RunSpec spec() {
        return spec;
    }

    /** Starts hosting {@code spec}; the caller loads the level and then calls {@link #onLevelReady}. */
    RunHandle begin(RunSpec spec, RunHost host) {
        if (this.host != null) {
            throw new IllegalStateException("A run is already active");
        }
        releaseExitPicture();
        this.spec = Objects.requireNonNull(spec, "spec");
        this.host = Objects.requireNonNull(host, "host");
        this.handle = new Handle();
        pendingRaceEvent = null;
        raceSwaps = null;
        localLook.request(com.openggf.net.identity.PlayerAppearance.STOCK);
        retryRequested = false;
        leaveReason = null;
        overlay = null;
        lastHud = null;
        controlsHeld = false;
        inputSuspended = false;
        controlsHoldApplied = false;
        levelCovered = false;
        hudProfile = null;
        hudLives = -1;
        hudTimeFrames = -1;
        hudTimeHundredths = false;
        closesEntrances = false;
        entranceShut = false;
        return handle;
    }

    /**
     * Shuts the act behind each entrance of this run until its first arena starts. An engine-side
     * choice for one bundled mode: {@link com.openggf.mods.run.RunArea} promises every other host
     * that an unfenced area leaves the level its own bounds.
     */
    void closeEntrances() {
        closesEntrances = true;
    }

    /** The run plays behind {@code overlay}, which then owns Start and the pause key. */
    void setSceneOverlay(SceneOverlay overlay) {
        if (host == null) {
            throw new IllegalStateException("No run is active");
        }
        this.overlay = Objects.requireNonNull(overlay, "overlay");
    }

    /**
     * Start and the pause key belong to the host for scene-covered runs and checkpoint-preserving
     * Competition acts. Opening the race menu must not pause the simulation.
     */
    boolean continuesWithoutFocus() {
        return host != null && (spec.kind() == com.openggf.mods.run.TrackKind.ARENA
                || spec.policy().deathRestart() == com.openggf.game.session.GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT);
    }

    private boolean menuHoldsControls() {
        return host != null && overlay != null && controlsHeld;
    }

    boolean ownsStart(com.openggf.game.GameMode mode) {
        if (mode == com.openggf.game.GameMode.TITLE_CARD) return menuHoldsControls();
        return host != null && (mode == com.openggf.game.GameMode.LEVEL || mode == com.openggf.game.GameMode.COMPETITION)
                && (overlay != null || spec.kind() == com.openggf.mods.run.TrackKind.ARENA || spec.policy().deathRestart()
                == com.openggf.game.session.GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT);
    }

    /**
     * Arms the run area's spawn for the next load of {@code level}; a one-shot the load consumes
     * after its native or checkpoint start, so it is re-armed every frame to cover respawns.
     */
    void armAreaSpawn(com.openggf.level.LevelManager level) {
        com.openggf.mods.run.RunArea area = spec == null ? null : spec.area();
        if (area != null && level != null) {
            com.openggf.level.LevelSceneActAccess.prepareSpawn(level,
                    java.util.OptionalInt.of(area.spawnX()), java.util.OptionalInt.of(area.spawnY()));
            if (area.apparentAct() >= 0 && !spec.policy().zoneIntros()) {
                LevelFrameRuntimeAccess.armEncounterEntry(level);
            }
        }
    }

    /**
     * Keeps the act behind an entrance shut until the first arena takes over. The level's
     * own left limit does the stopping. Some acts write a lower one on every frame (loc_5770C,
     * sonic3k.asm:116339-116388) or open their bounds after the load, so a single write is not enough.
     * A runner who drops somewhere that only leads back from outside the entrance starts the
     * approach again, at no cost: the fight and its clock have not begun.
     */
    private void holdEntrance(LevelManager level) {
        var area = spec.area();
        var camera = GameServices.cameraOrNull();
        if (!entranceShut || area.cameraFenced() || level == null || camera == null
                || LevelFrameRuntimeAccess.onRunwayStrip(level)) {
            return;
        }
        var runner = camera.getFocusedSprite();
        if (runner != null && !runner.getDead()
                && LevelFrameRuntimeAccess.belowEntrance(level, runner.getCentreX(), runner.getCentreY())) {
            retryRequested = true;
            if (runner.getCentreY() > camera.getMaxY() + NATIVE_SCREEN_HEIGHT - 32) {
                // The act plays on while it fades. Let the runner leave the picture without dying.
                camera.setFrozen(true);
                camera.setMaxY(runner.getCentreY());
            }
            return;
        }
        // The ground before the bar belongs to the arrival until it has scrolled away.
        // Every other entrance starts with the runner mid-screen in the native picture.
        var approach = LevelFrameRuntimeAccess.approachLeft(level);
        int edge = approach.orElse(Math.max(0, area.spawnX() - NATIVE_SCREEN / 2));
        int limit = Math.min(edge, camera.getMaxX());
        int left = camera.getMinX();
        if (left < limit && approach.isEmpty() && area.spawnX() - left <= NATIVE_SCREEN) {
            // This limit belongs to the room: a scripted entrance, or an arena lock before the boss.
            NativeViewportFraming.openEntrance(camera);
            return;
        }
        // A wide picture may still scroll back until the act's right edge leaves it.
        int pictureLeft = approach.isPresent() ? limit
                : Math.max(0, Math.min(NativeViewportFraming.visibleLeft(limit, camera.getWidth()),
                        camera.getMaxX() + NATIVE_SCREEN - camera.getWidth()));
        // The act can open its right edge while the runner is still here (loc_5777E, sonic3k.asm:116388-116390).
        // Let the picture follow the runner to the new limit. Moving it there at once is a visible jump.
        if (entranceFramed && approach.isEmpty()) pictureLeft = Math.min(pictureLeft, Math.max(0, camera.getX()));
        if (!NativeViewportFraming.shutEntrance(camera, limit, pictureLeft)) return;
        if (!entranceFramed && camera.getX() < pictureLeft && runner != null) {
            // The load placed the camera under the act's opening bounds, which can end far behind the spawn.
            camera.updatePosition(true);
            camera.setXCopy(camera.getX());
            camera.setYCopy(camera.getY());
        }
        entranceFramed |= limit == edge;
    }

    /** Holds the camera inside the run area after anything (level events) rewrote its bounds. */
    private void holdArea() {
        com.openggf.mods.run.RunArea area = spec == null ? null : spec.area();
        var level = GameServices.levelOrNull();
        if (area != null) holdEntrance(level);
        if (area == null || LevelFrameRuntimeAccess.releasesLaunchArea(level)) {
            return;
        }
        armAreaSpawn(level);
        if (!area.cameraFenced()) {
            return;
        }
        var camera = GameServices.cameraOrNull();
        if (camera == null) {
            return;
        }
        if (camera.getMinX() != area.minX() || camera.getMinXTarget() != area.minX()) camera.setMinX((short) area.minX());
        if (camera.getMaxX() != area.maxX() || camera.getMaxXTarget() != area.maxX()) camera.setMaxX((short) area.maxX());
        if (camera.getMinY() != area.minY() || camera.getMinYTarget() != area.minY()) camera.setMinY((short) area.minY());
        if (camera.getMaxY() != area.maxY() || camera.getMaxYTarget() != area.maxY()) camera.setMaxY((short) area.maxY());
    }

    /** Hides the stock HUD while the host's scene covers the level (the flag is re-applied each frame). */
    private void applyLevelCover() {
        var level = GameServices.levelOrNull();
        if (level == null) return;
        com.openggf.level.LevelHudCoverAccess.setCovered(level, levelCovered);
        com.openggf.level.LevelHudCoverAccess.setRunProfile(level, hudProfile);
        com.openggf.level.LevelHudCoverAccess.setRunLives(level, hudLives);
        com.openggf.level.LevelHudCoverAccess.setJoinPainter(level,
                host != null && !levelCovered && handle != null && handle.active ? joinPainter : null);
        com.openggf.level.LevelHudCoverAccess.setRunTime(level, hudTimeFrames, hudTimeHundredths);
    }

    /** The level remains on screen until the return to the launching scene reaches black. */
    void returnThroughSceneFade() {
        sceneLaunch = true;
    }

    boolean hasResultOverlay() {
        return exitPicture != null && exitPicture.hud() != null;
    }

    void releaseExitPicture() {
        if (exitPicture == null) return;
        if (exitPicture.body() != null) exitPicture.body().clear();
        exitPicture.sign().clear();
        LevelFrameRuntimeAccess.clearRunway(exitPicture.encounter());
        exitPicture = null;
    }

    /** The run's own clock for the HUD's TIME, or -1 for the act timer (tests). */
    int hudTimeFrames() {
        return hudTimeFrames;
    }

    /** The lives the run shows in the HUD, or -1 for the act's own (tests). */
    int hudLives() {
        return hudLives;
    }

    /** True while the run asks for hundredths in the HUD's TIME (tests). */
    boolean hudTimeHundredths() {
        return hudTimeHundredths;
    }

    /** True while the host's scene covers the level (tests). */
    boolean levelCovered() {
        return levelCovered;
    }

    private static boolean encounterControlAllowed() {
        return TraceSessionLauncher.active() == null && !TraceSessionLauncher.isRunFrameDriverActive();
    }

    /** Install between iterations, before opening either world's next native frame. */
    boolean installPreparedGame(java.util.function.Consumer<GameplayModeContext> publish) {
        if (host == null || leaveReason != null || retryRequested || !encounterControlAllowed()) return false;
        var change = com.openggf.level.HostedGameHandoff.pending(GameServices.levelOrNull());
        if (change == null) return false;
        // A device rejection goes through the same host boundary as a failed
        // decode. Once audio commits, the world transfer owns its own errors.
        guarded(change::publishAudio);
        if (leaveReason != null || !change.install(publish)) return false;
        detachRenderer();
        ghostRenderer.clearSlots();
        var level = GameServices.level();
        // The runway can begin to the left of the level origin. A retry
        // always starts at the authored entrance, never on that extension.
        spec = new RunSpec(GameServices.module().getGameCode(), level.getCurrentZone(), level.getCurrentAct(),
                spec.character(), spec.policy(), com.openggf.mods.run.RunArea.entryAt(change.entranceX(), change.entranceY(),
                        level.getApparentAct()));
        entranceShut = closesEntrances;
        entranceFramed = true;
        var mode = com.openggf.game.session.SessionManager.getCurrentGameplayMode();
        raceSwaps = com.openggf.game.arena.RaceSwapRuntime.applier(mode.getWorldSession().getGameModule());
        if (raceSwaps != null) raceSwaps.reset();
        inputHeld = false;
        controlsHoldApplied = false;
        attachRenderer(GameServices.ghostRenderRegistryOrNull());
        refreshLocalLook();
        applyLevelCover();
        applyControlHold();
        com.openggf.level.LevelSpritePresentation.publishHostedEntry(level, GameServices.sprites());
        return true;
    }

    /** Gives the run's characters a released controller while the host holds them. */
    private void applyControlHold() {
        var sprites = GameServices.spritesOrNull();
        // A single menu action can overlap an ongoing player input hold.
        // Only release suppression once both owners have let go.
        boolean held = controlsHeld || inputHeld;
        if (sprites != null && (held || controlsHoldApplied)) {
            sprites.setInputSuppressed(held);
            controlsHoldApplied = held;
        }
    }

    /** The run's level is loaded (launch or retry). */
    void onLevelReady(boolean debugAssisted) {
        onLevelReady(debugAssisted, false);
    }

    /** The run's level is loaded; {@code deathRestart} marks a fast restart after a death. */
    void onLevelReady(boolean debugAssisted, boolean deathRestart) {
        if (host == null) {
            return;
        }
        var loaded = GameServices.levelOrNull();
        if (loaded != null && spec.area() != null && spec.area().apparentAct() >= 0
                && !LevelFrameRuntimeAccess.releasesLaunchArea(loaded)) {
            var area = spec.area();
            LevelFrameRuntimeAccess.prepareEncounterEntry(loaded, area.apparentAct(), area.spawnX(), area.spawnY());
        }
        LevelFrameRuntimeAccess.restoreEncounterRetryAct(loaded);
        if (spec.kind() == com.openggf.mods.run.TrackKind.ACT && !spec.policy().liveRewind()
                && !spec.policy().zoneIntros()) {
            if (!handle.levelReady) {
                // Prepare the declared route during the initial load, before
                // handing the first playable frame to either the host or the act.
                guarded(() -> {
                    var route = new java.util.EnumMap<com.openggf.game.GameId, com.openggf.level.HostedGameHandoff.Entrance>(
                            com.openggf.game.GameId.class);
                    for (var entry : host.routeEntries()) {
                        var game = Handle.cartridge(entry);
                        var target = entry.encounter();
                        if (game != null) route.putIfAbsent(game, new com.openggf.level.HostedGameHandoff.Entrance(
                                target.zone(), target.act(), target.centreX(), target.centreY(), target.musicId(),
                                entry.apparentAct(), entry.leadIn()));
                    }
                    if (host == null || leaveReason != null) return;
                    if (!route.isEmpty()) linkHostedInput();
                    int prepared = com.openggf.level.HostedGameHandoff.prepareRoute(route, spec.character());
                    if (prepared != route.size()) {
                        LOGGER.warning("Hosted route preflight completed " + prepared + " of " + route.size() + " entrances");
                    }
                });
                if (host == null || leaveReason != null) return;
            }
            LevelFrameRuntimeAccess.prepareRunway(loaded);
        }
        var raceMode = com.openggf.game.session.SessionManager.getCurrentGameplayMode();
        raceSwaps = raceMode == null ? null : com.openggf.game.arena.RaceSwapRuntime.applier(raceMode.getWorldSession().getGameModule());
        if (raceSwaps != null) raceSwaps.reset();
        String determinismFingerprint = DeterminismFingerprint.ofThisBuild(romChecksumOrZero()).asString();
        boolean checkpointRespawn = deathRestart && spec.policy().deathRestart()
                == com.openggf.game.session.GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT;
        if (!checkpointRespawn) { stepOrdinal = 0; pendingRaceEvent = null; }
        debugAssistThisStep = false;
        // The load that just finished satisfies any retry requested before it (for example a
        // second press during the reload fade); only a request made from here on reloads again.
        retryRequested = false;
        // The sidekick pattern-bank cursor resets on every level load
        // (LevelPlayableArtInitializer), so cached ghost slots hold stale bank
        // bases; clear them before the new level's first render.
        ghostRenderer.clearSlots();
        // The load built fresh player renderers; point them at the look before the first draw.
        handle.resetAct();
        refreshLocalLook();
        attachRenderer(GameServices.ghostRenderRegistryOrNull());
        stopSpectating();
        actCompleteSeen = false;
        entranceShut = closesEntrances;
        entranceFramed = false;
        if (spec.area() != null) {
            holdArea();
            var camera = GameServices.cameraOrNull();
            if (spec.area().cameraFenced() && !LevelFrameRuntimeAccess.releasesLaunchArea(GameServices.levelOrNull())
                    && camera != null && camera.getFocusedSprite() != null) {
                camera.updatePosition(true);
            }
        }
        int[] size = levelSize();
        RunLevelStart start = new RunLevelStart(spec, determinismFingerprint, debugAssisted, size[0], size[1],
                checkpointRespawn ? com.openggf.mods.run.LevelStartCause.CHECKPOINT_RESPAWN
                        : deathRestart ? com.openggf.mods.run.LevelStartCause.FAST_DEATH_RESTART
                        : com.openggf.mods.run.LevelStartCause.LAUNCH,
                com.openggf.game.arena.TrackGeometry.ACT, raceSwaps == null || raceMode.getLevelManager().getCurrentLevel() == null
                        ? 0 : raceSwaps.maxSwapSources(raceMode));
        handle.closeMovementAudio();
        handle.levelReady = true;
        guarded(() -> host.onLevelReady(start));
        if (host != null) applyLevelCover();
    }

    private static int[] levelSize() {
        var levelManager = GameServices.levelOrNull();
        var level = levelManager != null ? levelManager.getCurrentLevel() : null;
        if (level == null) {
            return new int[] {0, 0};
        }
        int block = level.getBlockPixelSize();
        return new int[] {Math.max(1, level.getLayerWidthBlocks(0)) * block,
                Math.max(1, level.getLayerHeightBlocks(0)) * block};
    }

    /** Applies the host's spectator request; honoured only once the act is complete. */
    private void applySpectate() {
        var camera = GameServices.cameraOrNull();
        if (camera == null) {
            return;
        }
        if (!spectateActive || !actCompleteSeen) {
            stopSpectating();
            return;
        }
        if (!spectating) {
            spectating = true;
            camera.setFrozen(true);
        }
        int x = Math.clamp(camera.getX() + (long) spectateDx, camera.getMinX(), camera.getMaxX());
        int y = Math.clamp(camera.getY() + (long) spectateDy, camera.getMinY(), camera.getMaxY());
        camera.setX((short) x);
        camera.setY((short) y);
    }

    private void stopSpectating() {
        spectateActive = false;
        spectateDx = 0;
        spectateDy = 0;
        if (spectating) {
            spectating = false;
            var camera = GameServices.cameraOrNull();
            if (camera != null) {
                camera.setFrozen(false);
            }
        }
    }

    private static int romChecksumOrZero() {
        // Cartridge launches pin their reader. Asking a bootstrap world's source
        // for a ROM can open the configured default just to describe the run.
        var world = com.openggf.game.session.SessionManager.getCurrentWorldSession();
        if (world == null || !(world.getDataSource() instanceof RomDataSource cartridge)) return 0;
        try {
            return cartridge.rom().orElseThrow().calculateChecksum();
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not read the cartridge for the run fingerprint", failure);
        }
    }

    /** Paused iterations do not call the host, so its next physical input needs a new baseline. */
    void prepareFocusPause(com.openggf.control.InputHandler input, GameLoopEditorController editor,
            com.openggf.game.GameMode mode) {
        discardFocusInput(input);
        suspendInput();
        editor.finishPendingEdits(mode);
    }
    void discardFocusInput(com.openggf.control.InputHandler input) {
        com.openggf.control.InputHandlerInternalAccess.discardOrderedGameplayInput(input);
    }
    void suspendInput() { inputSuspended = true; }

    /** Updates the menu without an act step and reports a leave waiting for a free fade. */
    boolean updateMenuDuringTitleCard(InputHandler input) {
        if (!menuHoldsControls()) return false;
        if (leaveReason == null) guarded(() -> overlay.update(input));
        return leaveReason != null;
    }

    /** Asks the host whether this frame's step may run; false holds the run. */
    boolean admitStep(InputHandler input) {
        if (host == null || leaveReason != null) {
            return true;
        }
        if (handle.levelReady && spec.kind() == com.openggf.mods.run.TrackKind.ACT) {
            guarded(() -> LevelFrameRuntimeAccess.sampleEncounterReadiness(
                    GameServices.levelOrNull(), encounterControlAllowed()));
            if (host == null || leaveReason != null) return true;
        }
        var admission = new StepAdmission(input);
        guarded(admission);
        return admission.admitted;
    }

    /** A failed creator callback leaves the default decision in place.
     * The common host boundary owns abort and cleanup for this input. */
    private final class StepAdmission implements Runnable {
        private final InputHandler input;
        private boolean admitted = true;

        StepAdmission(InputHandler input) {
            this.input = input;
        }

        @Override public void run() {
            if (overlay != null) {
                overlay.update(input);
                if (host == null || leaveReason != null) {
                    return;
                }
            }
            holdArea();
            applyControlHold();
            applyLevelCover();
            boolean resumed = inputSuspended;
            inputSuspended = false;
            var frame = new FrameInput(input, capturePhysicalInput(input), resumed);
            boolean act = handle.levelReady && spec.kind() == com.openggf.mods.run.TrackKind.ACT;
            var stop = act ? LevelFrameRuntimeAccess.runwayStop(GameServices.levelOrNull()) : null;
            if (stop != null) tickStop(stop, frame);
            handle.boost.discardRequest();
            handle.admitting = true;
            boolean advance;
            try {
                advance = host.admitStep(frame);
            } finally {
                handle.admitting = false;
            }
            if (!advance && act && stop == null) {
                // The host can create a linked room and hold this very step.
                // A single jump tap must also reach the newly placed runner.
                var opened = LevelFrameRuntimeAccess.runwayStop(GameServices.levelOrNull());
                if (opened != null) tickStop(opened, frame);
            }
            applySpectate();
            refreshLocalLook();
            holdPlayerInput(advance && host.holdsPlayerInput());
            if (!advance || controlsHeld || inputHeld || retryRequested || leaveReason != null) {
                handle.boost.discardRequest();
            }
            admitted = advance;
        }

        private void tickStop(RunwayStop stop, FrameInput frame) {
            stop.tick(frame.input().player1().heldMask(),
                    SpriteManagerInternalAccess.superShortcutPressed(GameServices.sprites(), input));
        }
    }

    private PhysicalInput capturePhysicalInput(InputHandler input) {
        PhysicalInput captured = input.capturePhysicalInput();
        if (configuration.getBoolean(SonicConfiguration.CONTROLLER_ENABLED)) {
            return captured;
        }
        // Drain even when pads are disabled so their pending events cannot leak on re-enable.
        // Keep overflow reporting conservative: discarded pad events may have crowded out keys.
        return new PhysicalInput(captured.timestampNanos(), captured.keysDown(), List.of(),
                captured.events().stream().filter(event -> event.kind() == PhysicalInputEvent.Kind.KEY).toList(),
                captured.droppedEvents());
    }

    /**
     * Releases player 1's controller for the admitted step at the host's request. Only a
     * suppression this run set is cleared, so the engine's own input locks are left alone.
     */
    private void holdPlayerInput(boolean hold) {
        if (hold == inputHeld) {
            return;
        }
        inputHeld = hold;
        applyControlHold();
    }

    boolean admitArenaStep(InputHandler input) { return admitStep(input); }

    com.openggf.control.PlayerInputState beforeArenaStep(InputHandler input) {
        beforeStep(input);
        pendingStartHeld = false;
        if (controlsHeld) pendingHeldMask = 0;
        var p1 = input.logical().player1();
        return inputHeld || controlsHeld ? com.openggf.control.PlayerInputState.neutral()
                : com.openggf.control.PlayerInputState.of(p1.heldMask(),p1.pressedMask(),
                        p1.actionHeldMask(),p1.actionPressedMask(),false,false);
    }

    void onArenaReady(com.openggf.game.arena.TrackGeometry geometry) {
        if (host == null) return;
        stepOrdinal = 0;
        debugAssistThisStep = false;
        retryRequested = false;
        actCompleteSeen = false;
        ghostRenderer.clearSlots();
        attachRenderer(GameServices.ghostRenderRegistryOrNull());
        int[] size = levelSize();
        var start = new RunLevelStart(spec,DeterminismFingerprint.ofThisBuild(romChecksumOrZero()).asString(),
                false,size[0],size[1],com.openggf.mods.run.LevelStartCause.LAUNCH,geometry);
        guarded(() -> host.onLevelReady(start));
    }

    void afterArenaStep(com.openggf.game.arena.ArenaStep arena,boolean complete) {
        if (host == null) return;
        if (arenaSession != null && arenaSession.respawned()) {
            int[] size = levelSize();
            var start = new RunLevelStart(spec,DeterminismFingerprint.ofThisBuild(romChecksumOrZero()).asString(),
                    false,size[0],size[1],com.openggf.mods.run.LevelStartCause.ARENA_DEATH_RESPAWN,arenaSession.geometry());
            guarded(() -> host.onLevelReady(start));
        }
        actCompleteSeen |= complete;
        var step = new RunStep(stepOrdinal++,pendingHeldMask,false,com.openggf.mods.run.NativePlayerPose.fromArena(arena.pose()),complete,-1,debugAssistThisStep,
                arena.race(),raceSwaps==null ? com.openggf.game.arena.RaceSignal.NONE : raceSwaps.consumeSignal(),
                raceSwaps==null ? com.openggf.game.arena.RaceEventResult.NONE : raceSwaps.consumeApplied());
        debugAssistThisStep = false;
        guarded(() -> host.afterStep(step));
    }

    @FunctionalInterface
    interface LevelStep extends AutoCloseable {
        @Override void close();
    }

    /** Only an ordinary hosted level step can carry an impulse into collision processing. */
    LevelStep beginLevelStep(InputHandler input) {
        if (!isActive()) return null;
        beforeStep(input);
        handle.boost.beginStep(pendingHeldMask);
        return handle.finishBoost;
    }

    /** Captures player 1's admitted input for the step about to execute. */
    void beforeStep(InputHandler input) {
        if (handle != null) handle.beginMovementStep();
        var gameState = GameServices.gameStateOrNull();
        if (gameState != null) {
            gameState.setBossDefeatConfirmedThisStep(false);
        }
        var p1 = input.logical().player1();
        pendingHeldMask = inputHeld ? 0 : p1.heldMask();
        pendingStartHeld = !inputHeld && p1.startHeld();
        if (pendingRaceEvent != null) {
            if (raceSwaps == null) throw new IllegalStateException("The run has no native race-swap service");
            raceSwaps.queueForStep(pendingRaceEvent);
            pendingRaceEvent = null;
        }
    }

    /** A debug shortcut was used this frame; reported with the next step. */
    void noteDebugAssist() {
        debugAssistThisStep = true;
    }

    /** Samples and delivers the step that just executed. */
    void afterStep() {
        if (host == null) {
            return;
        }
        var sprites = GameServices.spritesOrNull();
        var level = GameServices.levelOrNull();
        var gameState = GameServices.gameStateOrNull();
        boolean arenaActive = gameState != null && gameState.hostedBossArenaActive()
                && !LevelFrameRuntimeAccess.onRunwayStrip(level);
        if (arenaActive && entranceShut) {
            // The step that starts the fight can also write its walls. Labyrinth and Sandopolis 2
            // write none, so they need the act's own limit back.
            entranceShut = false;
            NativeViewportFraming.openEntrance(GameServices.camera());
        }
        holdArea();
        if (sprites == null || level == null || gameState == null) {
            return;
        }
        AbstractPlayableSprite player;
        try {
            player = RecordingMainPlayerResolver.resolve(configuration, sprites);
        } catch (IllegalStateException e) {
            return;
        }
        // S3K raises the ROM Level_end_flag (endOfLevelActive); S1/S2 raise the
        // game-agnostic act-completion signal (their ROMs never set Level_end_flag,
        // and shared physics reads it for the strict right-boundary clamp).
        boolean actComplete = gameState.isEndOfLevelActive() || gameState.isActCompletionSignalActive();
        var checkpointState = level.getCheckpointState();
        int checkpointIndex = checkpointState != null ? checkpointState.getLastCheckpointIndex() : -1;
        actCompleteSeen |= actComplete;
        RunStep step = new RunStep(stepOrdinal++, pendingHeldMask, pendingStartHeld, poseOf(player),
                actComplete, checkpointIndex, debugAssistThisStep, actRaceClock(level,gameState),
                raceSwaps==null ? com.openggf.game.arena.RaceSignal.NONE : raceSwaps.consumeSignal(),
                raceSwaps==null ? com.openggf.game.arena.RaceEventResult.NONE : raceSwaps.consumeApplied(),
                checkpointState == null ? 0 : checkpointState.getSavedX(),
                checkpointState == null ? 0 : checkpointState.getSavedY(),
                arenaActive,
                gameState.isBossDefeatConfirmedThisStep(), player.getDead());
        // The same trigger sample opens the next split in the host. The
        // first chargeable gameplay frame follows it, even after a retry.
        if (step.bossArenaActive()) LevelFrameRuntimeAccess.arenaTriggered(level);
        debugAssistThisStep = false;
        guarded(() -> {
            var boost = handle.boost;
            for (var hit = boost.pollImpact(); hit != null; hit = boost.pollImpact()) {
                host.onSpikeBreak(hit.x(), hit.y());
            }
            host.afterStep(step);
        });
    }

    private com.openggf.game.arena.RaceClock actRaceClock(com.openggf.level.LevelManager level,
            com.openggf.game.GameStateManager state) {
        if (LevelFrameRuntimeAccess.runwayHoldsClock(level)) return com.openggf.game.arena.RaceClock.SUSPENDED;
        if (spec.policy().deathRestart()!=com.openggf.game.session.GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT)
            return com.openggf.game.arena.RaceClock.ACT;
        var failure = state.getLives() == 0 ? com.openggf.game.arena.RaceClock.Failure.GAME_OVER
                : level.getLevelGamestate().isTimeOver() ? com.openggf.game.arena.RaceClock.Failure.TIME_OVER
                : com.openggf.game.arena.RaceClock.Failure.NONE;
        return new com.openggf.game.arena.RaceClock(true,0,0,failure);
    }

    static PlayerPose poseOf(AbstractPlayableSprite sprite) {
        return com.openggf.mods.run.NativePlayerPose.capture(sprite);
    }

    void requestRetry(LevelManager level, GameplayModeContext mode, boolean actCompleted) {
        int zone = mode != null && mode.getRunZone() >= 0 ? mode.getRunZone() : spec.zone();
        int act = mode != null && mode.getRunAct() >= 0 ? mode.getRunAct() : spec.act();
        level.getCheckpointState().clear();
        LevelFrameRuntimeAccess.armEncounterRetrySpawn(level);
        if (actCompleted) {
            level.getTransitions().requestZoneAndAct(zone, act, true);
        } else {
            level.getTransitions().requestZoneAndAct(zone, act);
        }
    }

    boolean hasPendingRequest() {
        return host != null && (retryRequested || leaveReason != null);
    }

    boolean consumeRetry() {
        boolean requested = retryRequested;
        retryRequested = false;
        return requested && host != null;
    }

    /**
     * Asks the host whether its completed act restarts as a retry instead of ending the run.
     * False with no run or a pending leave, including a leave the host raises while answering;
     * a failing host aborts the run and answers false.
     */
    boolean retryOnActCompletion() {
        if (host == null || leaveReason != null) {
            return false;
        }
        try {
            boolean retry = host.retryOnActCompletion();
            return retry && leaveReason == null;
        } catch (RuntimeException failure) {
            abort(failure);
            return false;
        }
    }

    /**
     * Resolves a host-returning run's completed act: null restarts the act as a retry (one
     * requested this frame, or one the host asks for), otherwise the reason the run ends. A
     * pending leave or host failure wins over a retry, as at the ordinary boundary; a host
     * failure (including one the retry query raises) ends the run as aborted, anything else
     * as completed.
     */
    RunEndReason resolveActCompletion() {
        RunEndReason pending = consumeLeave();
        if (pending == null && (consumeRetry() || retryOnActCompletion())) {
            return null;
        }
        if (pending == null) {
            pending = consumeLeave();
        }
        return pending == RunEndReason.ABORTED ? RunEndReason.ABORTED : RunEndReason.ACT_COMPLETED;
    }

    /** The reason the run must end at the next boundary (host leave or host failure), or null. */
    RunEndReason consumeLeave() {
        RunEndReason reason = leaveReason;
        leaveReason = null;
        return host != null ? reason : null;
    }

    /** A menu can leave during a title card. Retrying still requires the ordinary level boundary. */
    boolean handleRequest(GameLoop loop, boolean allowRetry) {
        RunEndReason reason = consumeLeave();
        if (reason != null) {
            loop.leaveHostedRun(reason);
            return true;
        }
        if (!allowRetry || !consumeRetry()) return false;
        loop.requestHostedRunRetry(false);
        return true;
    }

    /** Scoped game presentation, shared by live rendering and state-free redraw. */
    void drawScene(Runnable draw) {
        if (raceSwaps == null) { draw.run(); return; }
        ghostRenderer.setPaletteFlash(raceSwaps.whitensPalette());
        try {
            raceSwaps.draw(com.openggf.game.session.SessionManager.getCurrentGameplayMode(),GameServices.graphics(),draw);
        } finally { ghostRenderer.setPaletteFlash(false); }
    }

    private void drawJoin(com.openggf.graphics.GraphicsManager graphics, int width, int height,
                          com.openggf.graphics.ArenaMaskState drawnMask) {
        if (host == null || leaveReason != null || levelCovered) return;
        var join = handle.runwayJoin();
        if (join != null) guarded(() -> host.drawRunwayJoin(
                com.openggf.mods.ui.LevelOverlayCanvasAccess.forJoin(graphics, width, height, drawnMask), join));
    }

    /** Draws the host's screen-space overlay. */
    void drawOverlay(LevelOverlayCanvas canvas) {
        if (hasResultOverlay()) {
            exitPicture.hud().replay(canvas);
            return;
        }
        if (host != null && leaveReason == null) {
            // Also runs on paused and held frames, so a look set then shows from the next frame.
            refreshLocalLook();
            applyLevelCover();
            // Tags leave with the ghost sprites. Under a menu their clock still runs.
            if (canvas != null) {
                var nameplates = levelCovered ? new HiddenCanvas(canvas.width(), canvas.height()) : canvas;
                ghostRenderer.drawNameplates(nameplates, canvas.hudOriginX());
            }
            Runnable draw = () -> host.drawOverlay(canvas);
            if (sceneLaunch && !levelCovered && canvas != null) {
                if (lastHud == null) lastHud = new HudFrame();
                lastHud.record(canvas, () -> guarded(draw));
            } else {
                guarded(draw);
            }
            if (overlay != null && leaveReason == null) {
                // Scene drawing renders at once; finish the queued rectangles beneath it first.
                GameServices.graphics().flushScreenSpace();
                SceneOverlay scene = overlay;
                guarded(() -> scene.draw(canvas.width(), canvas.height()));
            }
        }
    }

    /** Ends the run, telling the host why. Safe to call when no run is active. */
    void end(RunEndReason reason) {
        releaseExitPicture(); // Also reached on a cancelled return or session teardown.
        if (host == null) {
            return;
        }
        RunHost ended = host;
        var retiringLevel = GameServices.levelOrNull();
        if (sceneLaunch && (reason == RunEndReason.LEFT || reason == RunEndReason.ACT_COMPLETED)) {
            // Keep the final in-game overlay with a completed act, never the menu used to leave.
            // The level still runs placement during the return fade. Keep the
            // positioned encounter until black or the act's capsule can appear.
            exitPicture = new ExitPicture(handle.body, handle.signpost,
                    reason == RunEndReason.ACT_COMPLETED ? lastHud : null,
                    LevelFrameRuntimeAccess.enteringEncounter(retiringLevel) ? retiringLevel : null);
            handle.body = null;
        }
        if (exitPicture == null || exitPicture.encounter() == null) {
            LevelFrameRuntimeAccess.clearRunway(retiringLevel);
        }
        holdPlayerInput(false);
        stopSpectating();
        overlay = null;
        lastHud = null;
        controlsHeld = false;
        applyControlHold();
        levelCovered = false;
        hudProfile = null;
        if (!sceneLaunch || reason != RunEndReason.LEFT || hudTimeFrames < 0) {
            hudLives = -1;
            hudTimeFrames = -1;
            hudTimeHundredths = false;
        }
        applyLevelCover();
        hudLives = -1;
        hudTimeFrames = -1;
        hudTimeHundredths = false;
        sceneLaunch = false;
        detachRenderer();
        ghostRenderer.clearSlots();
        localLook.request(com.openggf.net.identity.PlayerAppearance.STOCK);
        localLook.clear();
        if (exitPicture == null) handle.resetAct();
        else handle.boost.clear();
        handle.closeMovementAudio();
        handle.active = false;
        if (retiringLevel != null) com.openggf.level.LevelHudCoverAccess.setJoinPainter(retiringLevel, null);
        host = null;
        pendingRaceEvent = null;
        if (raceSwaps != null) raceSwaps.reset();
        raceSwaps = null;
        arenaSession = null;
        ghostRenderer.setArtSource(null);
        spec = null;
        handle = null;
        retryRequested = false;
        leaveReason = null;
        try {
            ended.onRunEnded(reason);
        } catch (com.openggf.mods.code.ModFaultBoundary.CallbackAborted aborted) {
            releaseExitPicture();
            // The owner is disabled: the outer engine boundary must close its scene,
            // not resume it through the ordinary run-completion path.
            throw aborted;
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Run host failed while ending the run", e);
        }
    }

    void attachRenderer(GhostRenderRegistry registry) {
        detachRenderer();
        if (registry != null) {
            registry.register(layerRenderer);
            registeredRegistry = registry;
        }
    }

    private void detachRenderer() {
        if (registeredRegistry != null) {
            registeredRegistry.unregister(layerRenderer);
            registeredRegistry = null;
        }
    }

    private void renderGhostsForLayer(int bucket, boolean highPriority) {
        if (host == null) {
            return;
        }
        var sprites = GameServices.spritesOrNull();
        if (sprites == null) {
            return;
        }
        AbstractPlayableSprite player;
        try {
            player = arenaSession == null ? RecordingMainPlayerResolver.resolve(configuration, sprites)
                    : arenaSession.localPlayer();
        } catch (IllegalStateException e) {
            return;
        }
        List<GhostPose> poses;
        try {
            poses = leaveReason == null ? host.ghosts() : null;
        } catch (RuntimeException failure) {
            abort(failure);
            return;
        }
        if (poses == null || poses.isEmpty()) {
            return;
        }
        List<ActiveGhost> active = new ArrayList<>(Math.min(MAX_GHOSTS, poses.size()));
        int live = 0;
        int retiring = 0;
        for (GhostPose pose : poses) {
            if (pose == null) {
                continue;
            }
            if (pose.retiring() ? retiring < MAX_GHOSTS : live < MAX_GHOSTS) {
                active.add(toActiveGhost(pose));
                if (pose.retiring()) {
                    retiring++;
                } else {
                    live++;
                }
            }
            if (live == MAX_GHOSTS && retiring == MAX_GHOSTS) {
                break;
            }
        }
        ghostRenderer.renderForLayer(active, bucket, highPriority, player.getCentreX(), player.getCentreY(),
                spec.character());
    }

    /** Points the run's own character at the requested look (or back at its stock rows). */
    private void refreshLocalLook() {
        if (host == null) {
            return;
        }
        var sprites = GameServices.spritesOrNull();
        if (sprites == null) {
            return;
        }
        AbstractPlayableSprite player;
        try {
            player = RecordingMainPlayerResolver.resolve(configuration, sprites);
        } catch (IllegalStateException e) {
            return;
        }
        localLook.refresh(player, spec.character());
    }

    /** The look requested for the run's own character; for tests. */
    com.openggf.net.identity.PlayerAppearance localLook() {
        return localLook.requested();
    }

    static ActiveGhost toActiveGhost(GhostPose pose) {
        PlayerPose p = pose.pose();
        GhostFrame frame = new GhostFrame(p.centreX(), p.centreY(), p.mappingFrame(), p.hFlip(), p.vFlip(),
                false, p.priorityBucket(), p.highPriority());
        return new ActiveGhost(pose.slotId(), pose.characterCode(), frame, pose.nameplate(), pose.opacity(),
                pose.appearance());
    }

    /** Runs a host callback; a failure aborts the run at the next boundary instead of the engine. */
    private void guarded(Runnable callback) {
        try {
            callback.run();
        } catch (RuntimeException failure) {
            abort(failure);
        }
    }

    private void abort(RuntimeException failure) {
        if (failure instanceof com.openggf.mods.code.ModFaultBoundary.CallbackAborted aborted) {
            // Retire host state and visual registrations immediately. The original abort
            // retains attribution even if the final owner cleanup callback also fails.
            try {
                end(RunEndReason.ABORTED);
            } catch (RuntimeException cleanup) {
                // This is another creator callback, not a failed engine teardown.
                // The outer recovery treats suppressed cleanup errors as unsafe;
                // the boundary has already attributed this one, and state is retired.
                LOGGER.log(Level.WARNING, "Run host also failed during fault cleanup", cleanup);
            }
            throw aborted;
        }
        LOGGER.log(Level.WARNING, "Run host failed; ending the run", failure);
        leaveReason = RunEndReason.ABORTED;
    }

    // The first input resolves its overlay and policy even with no visible menu.
    private static void linkHostedInput() {
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                RunHandle.RunwayJoin.class, GameLoopPlcLifecycle.class,
                com.openggf.mods.mutators.MutatorConfigurationScreen.class,
                com.openggf.mods.mutators.MutatorWorldAccess.class);
    }

    /** Only the worker can resolve actual state against the unpublished world. */
    private static void prepareHostedInput(WorldSession world) {
        linkHostedInput();
        com.openggf.mods.mutators.MutatorWorldAccess.state(world);
    }

    private final class Handle implements RunHandle {
        @Override
        public Viewport viewport() {
            var camera = GameServices.cameraOrNull();
            if (!isActive() || camera == null) {
                return null;
            }
            return new Viewport(CameraPresentationAccess.leftWithShake(camera),
                    camera.getYWithShake(), CameraPresentationAccess.width(camera),
                    camera.getHeight());
        }

        private boolean active = true;
        private boolean levelReady;
        private HostedPlayerBody body;
        private final HostedSignpost signpost = new HostedSignpost();
        private final HostedPlayerBoost boost = new HostedPlayerBoost();
        // Capture this handle's boost once. Even a failed step must close the same contact window.
        private final LevelStep finishBoost = boost::endStep;
        private boolean admitting;
        private RemoteMovementAudio.Request movementRequest;
        private RemoteMovementAudio movementAudio;

        @Override public void enableGhostMovementAudio() {
            if (active && levelReady && !spec.policy().liveRewind() && movementRequest == null) {
                try {
                    movementRequest = AudioManagerInternalAccess.prepareMovementAudio(
                            GameServices.audio(), this::movementPlayer);
                } catch (IllegalStateException | IllegalArgumentException failure) {
                    LOGGER.log(Level.WARNING, "Movement audio unavailable for this act", failure);
                }
            }
        }

        private AbstractPlayableSprite movementPlayer() {
            try {
                return loadoutPlayer();
            } catch (IllegalStateException unavailable) {
                // A main-role replacement can leave the slot empty during a handoff.
                return null;
            }
        }

        private void beginMovementStep() {
            if (movementRequest != null) movementAudio = movementRequest.beginStep();
        }

        @Override public GameSound localMovementSound() {
            return movementRequest == null ? null : movementRequest.localSound();
        }

        @Override public void playGhostMovementSound(String player, GameSound sound) {
            if (movementAudio != null) movementAudio.play(player, sound);
        }

        private void closeMovementAudio() {
            var request = movementRequest;
            movementRequest = null;
            movementAudio = null;
            if (request != null) request.close();
        }

        @Override public void queueRaceEvent(com.openggf.game.arena.RaceEvent event) {
            if (!active) return;
            Objects.requireNonNull(event,"event");
            if (!spec.policy().swapEnabled()) throw new IllegalStateException("Swaps are disabled for this attempt");
            if (raceSwaps == null) throw new IllegalStateException("The native run is not ready for race events");
            if (pendingRaceEvent != null || raceSwaps != null && raceSwaps.hasQueuedEvent())
                throw new IllegalStateException("A race event is already queued");
            pendingRaceEvent = event;
        }

        @Override
        public boolean bossDefeatPlaying() {
            if (!active || !levelReady || spec.kind() != com.openggf.mods.run.TrackKind.ACT) return false;
            var level = GameServices.levelOrNull();
            var objects = level == null ? null : level.getObjectManager();
            if (objects == null) return false;
            for (var object : objects.getActiveObjects()) {
                if (!object.isDestroyed()
                        && object instanceof com.openggf.game.internal.HostedEncounterEntry.DefeatPresentation owner
                        && owner.playingDefeat()) return true;
            }
            return false;
        }

        @Override
        public RunwayJoin runwayJoin() {
            if (!active || !levelReady) return null;
            var join = LevelFrameRuntimeAccess.runwayJoin(GameServices.levelOrNull());
            return join == null ? null : new RunwayJoin(join.x(), join.floorY());
        }

        @Override
        public void openRunwayStop() {
            openStop(-1, -1);
        }

        @Override
        public void openLinkedStop(int bankX, int bankRow) {
            if (bankX < 0 || bankRow < 0) throw new IllegalArgumentException("Invalid stop bank");
            openStop(bankX, bankRow);
        }

        private void openStop(int x, int row) {
            if (!encounterControlAllowed() || spec.policy().liveRewind()) {
                throw new IllegalStateException("Stops require a hosted act without live rewind");
            }
            LevelFrameRuntimeAccess.openRunwayStop(encounterLevel(), x, row);
        }

        @Override
        public void setRunwayMonitors(java.util.Map<Integer, com.openggf.game.mutators.MonitorContent> monitors) {
            var stop = LevelFrameRuntimeAccess.runwayStop(encounterLevel());
            if (stop == null) throw new IllegalStateException("No stop is open");
            stop.setMonitors(monitors);
        }

        @Override
        public StopView runwayStop() {
            if (!active || !levelReady) return null;
            var stop = LevelFrameRuntimeAccess.runwayStop(GameServices.levelOrNull());
            return stop == null ? null : new StopView(stop.left(), stop.floorY(), stop.runnerX(), stop.grounded(), stop.hit());
        }

        @Override
        public boolean runwayRewardPending() {
            var stop = LevelFrameRuntimeAccess.runwayStop(GameServices.levelOrNull());
            return active && levelReady && stop != null && stop.rewardPending();
        }

        @Override
        public void closeRunwayStop() {
            LevelFrameRuntimeAccess.closeRunwayStop(encounterLevel());
        }

        @Override
        public void startLinkedApproach() {
            if (!encounterControlAllowed()) throw new IllegalStateException("Linked approach needs a hosted act");
            LevelFrameRuntimeAccess.startLinkedApproach(encounterLevel());
        }

        @Override
        public void extendRunway(Runway runway, int firstColumnX) {
            if (!encounterControlAllowed() || spec.policy().liveRewind()) {
                throw new IllegalStateException("Runway extensions require a hosted act without live rewind");
            }
            LevelFrameRuntimeAccess.extendRunway(encounterLevel(), runway.sourceX(), runway.sourceWidth(),
                    firstColumnX, runway.right(), runway.floorY());
        }

        @Override
        public void startRunway(Runway runway) {
            Objects.requireNonNull(runway, "runway");
            LevelFrameRuntimeAccess.startRunway(encounterLevel(), runway.sourceX(), runway.sourceWidth(),
                    runway.left(), runway.right(), runway.wrapCameraX(), runway.floorY());
        }

        @Override
        public boolean prepareEncounter(int zone, int act) {
            return encounterControlAllowed()
                    && LevelFrameRuntimeAccess.prepareEncounter(encounterLevel(), zone, act);
        }

        @Override
        public boolean prepareEncounter(Encounter encounter) {
            Objects.requireNonNull(encounter, "encounter");
            return encounterControlAllowed() && LevelFrameRuntimeAccess.prepareEncounter(encounterLevel(),
                    encounter.zone(), encounter.act(), encounter.centreX(), encounter.centreY(), encounter.musicId());
        }

        private static com.openggf.game.GameId cartridge(Destination destination) {
            String code = destination.gameId().toLowerCase(java.util.Locale.ROOT);
            return com.openggf.catalog.StockGameCatalog.isCartridgeCode(code)
                    ? com.openggf.game.GameId.fromCode(code) : null;
        }

        @Override
        public boolean prepareEncounter(Destination destination) {
            var target = destination.encounter();
            var game = cartridge(destination);
            if (game == null || !active || !levelReady || !encounterControlAllowed() || spec.policy().liveRewind()
                    || spec.policy().zoneIntros() || target.musicId() < 0) return false;
            return LevelFrameRuntimeAccess.prepareGame(encounterLevel(), game, spec.character(), target.zone(),
                    target.act(), destination.apparentAct(), target.centreX(), target.centreY(), target.musicId(),
                    destination.leadIn(), HOSTED_INPUT);
        }

        @Override
        public boolean advanceEncounter(Destination destination) {
            var target = destination.encounter();
            var game = cartridge(destination);
            if (game == null || !encounterReady() || !LevelFrameRuntimeAccess.advanceGame(encounterLevel(), game, target.zone(),
                    target.act(), destination.apparentAct(), target.centreX(), target.centreY(), target.musicId(),
                    destination.leadIn())) {
                return false;
            }
            actCompleteSeen = false;
            stopSpectating();
            return true;
        }

        @Override
        public boolean encounterReady() {
            return active && levelReady && spec.kind() == com.openggf.mods.run.TrackKind.ACT
                    && encounterControlAllowed() && LevelFrameRuntimeAccess.encounterReady(GameServices.levelOrNull());
        }

        @Override
        public boolean advanceEncounter(Encounter encounter) {
            Objects.requireNonNull(encounter, "encounter");
            if (!encounterReady() || !LevelFrameRuntimeAccess.advanceEncounter(encounterLevel(),
                    encounter.zone(), encounter.act(), encounter.centreX(), encounter.centreY(), encounter.musicId())) {
                return false;
            }
            actCompleteSeen = false;
            stopSpectating();
            return true;
        }

        private LevelManager encounterLevel() {
            loadoutPlayer();
            return GameServices.level();
        }

        @Override
        public void retry() {
            if (active) {
                if (spec.kind() == com.openggf.mods.run.TrackKind.ARENA)
                    throw new UnsupportedOperationException("Arena runs cannot retry");
                retryRequested = true;
            }
        }

        @Override
        public void leave() {
            if (active && leaveReason == null) {
                // A tally can consume this request as ACT_COMPLETED before the next draw.
                lastHud = null;
                leaveReason = RunEndReason.LEFT;
            }
        }

        @Override
        public void spectate(boolean on, int dx, int dy) {
            if (active) {
                spectateActive = on;
                spectateDx = on ? dx : 0;
                spectateDy = on ? dy : 0;
            }
        }

        @Override
        public void setPlayerAppearance(com.openggf.net.identity.PlayerAppearance appearance) {
            Objects.requireNonNull(appearance, "appearance");
            if (active) {
                localLook.request(appearance);
            }
        }

        @Override
        public void holdControls(boolean held) {
            if (active) {
                controlsHeld = held;
            }
        }

        @Override
        public void setLevelCovered(boolean covered) {
            if (active) {
                levelCovered = covered;
                if (covered) lastHud = null;
            }
        }

        @Override
        public void setHudTime(int frames) {
            if (active) {
                hudTimeFrames = Math.max(-1, frames);
                applyLevelCover();
            }
        }

        @Override
        public void setHudTimeHundredths(boolean shown) {
            if (active) {
                hudTimeHundredths = shown;
                applyLevelCover();
            }
        }

        @Override
        public void setHudLives(int lives) {
            if (active) {
                hudLives = Math.max(-1, lives);
                applyLevelCover();
            }
        }

        @Override
        public void setHudProfile(com.openggf.level.objects.HudProfile profile) {
            if (active) {
                hudProfile = profile == null ? null
                        : com.openggf.level.objects.HudProfileAccess.forRunPolicy(profile, spec.policy());
            }
        }

        @Override
        public void setPlayerLoadout(int rings, ShieldType shield) {
            var player = loadoutPlayer();
            if (shield != null && shield != ShieldType.BASIC) {
                var rules = player.getGameRules();
                if (rules == null || rules.playerCapability() == null
                        || !rules.playerCapability().elementalShieldsEnabled()) {
                    throw new IllegalArgumentException("The current player cannot use " + shield + " shields");
                }
            }
            if (shield != player.getShieldType()) {
                // The fixed-slot basic shield grant does not retire a donor shield.
                player.removeShield();
                // A rings-only edit must keep the live shield and its animation cursor.
                if (shield != null) player.giveShield(shield);
            }
            player.setRingCount(rings);
        }

        @Override
        public int playerRings() {
            return loadoutPlayer().getRingCount();
        }

        @Override
        public ShieldType playerShield() {
            return loadoutPlayer().getShieldType();
        }

        @Override
        public PlayerMotion playerMotion() {
            var player = loadoutPlayer();
            var state = GameServices.gameStateOrNull();
            return new PlayerMotion(player.getAngle() & 255, player.getGSpeed(), player.getXSpeed(),
                    player.getYSpeed(), player.getYRadius(), player.getAir(),
                    player.getDirection() == com.openggf.physics.Direction.LEFT,
                    state != null && state.isReverseGravityActive(), player.getRolling(), player.isInWater(),
                    player.isObjectControlSuppressesMovement(), player.poweredTier() != null);
        }

        @Override
        public void setPlayerSprite(com.openggf.mods.scene.SceneSprite sprite) {
            var player = loadoutPlayer();
            if (sprite == null) {
                clearSprite();
                return;
            }
            // The picture and its palette belong to the scene, outside the rewind graph.
            if (spec.policy().liveRewind()) {
                throw new IllegalStateException("Custom player pictures require an act without live rewind");
            }
            int limit = HostedPlayerBody.LIMIT;
            if (sprite.width() > limit || sprite.height() > limit
                    || sprite.originX() < 0 || sprite.originX() >= sprite.width()
                    || sprite.originY() < 0 || sprite.originY() >= sprite.height()) {
                throw new IllegalArgumentException("Player picture must fit 96x96 and contain its origin");
            }
            if (body == null) body = new HostedPlayerBody();
            body.submit(player.getSpriteRenderer(), sprite.width(), sprite.height(),
                    sprite.originX(), sprite.originY(), sprite.image().pixels());
        }

        @Override
        public void setSignpostFace(SignFrame face) {
            var player = loadoutPlayer();
            if (face != null && spec.policy().liveRewind()) {
                throw new IllegalStateException("Custom signpost pictures require an act without live rewind");
            }
            signpost.set(player.getSpriteRenderer(), face);
        }

        @Override
        public boolean boostPlayer() {
            var player = loadoutPlayer();
            if (spec.policy().liveRewind() || !admitting) {
                throw new IllegalStateException("Boost only during step admission in an act without live rewind");
            }
            var level = GameServices.level();
            return !controlsHeld && !retryRequested && leaveReason == null && !actCompleteSeen
                    && !level.hasPendingInitialProcessSpritesPass()
                    && com.openggf.game.internal.StagePaletteWait.pending(level) == null && boost.request(player);
        }

        private void resetAct() {
            lastHud = null;
            boost.clear();
            clearSprite();
            signpost.clear();
        }

        private void clearSprite() {
            if (body != null) body.clear();
            body = null;
        }

        private AbstractPlayableSprite loadoutPlayer() {
            if (!active || !levelReady || spec.kind() != com.openggf.mods.run.TrackKind.ACT) {
                throw new IllegalStateException("The run has no loaded act");
            }
            var sprites = GameServices.spritesOrNull();
            if (sprites == null || GameServices.levelOrNull() == null) {
                throw new IllegalStateException("The run has no loaded act");
            }
            return RecordingMainPlayerResolver.resolve(configuration, sprites);
        }

        @Override
        public boolean isActive() {
            return active;
        }
    }

    /** A canvas of the run's screen size that draws nothing (nameplates under a covering menu). */
    private record HiddenCanvas(int width, int height) implements com.openggf.mods.ui.PixelCanvas {
        @Override
        public void fill(int x, int y, int w, int h, int argb) {
        }
    }

    private record FrameInput(InputHandler handler, PhysicalInput physicalInput,
                              boolean resumedAfterPause) implements RunInput {
        @Override
        public LogicalInputSnapshot input() {
            return handler.logical();
        }

        @Override
        public boolean keyDown(int key) {
            return handler.isPhysicalKeyDown(key);
        }

        @Override
        public boolean keyPressed(int key) {
            return handler.isPhysicalKeyPressed(key);
        }

        @Override
        public boolean levelFadingIn() {
            var level = GameServices.levelOrNull();
            return level != null && level.getAnimatedPatternManager()
                    instanceof com.openggf.game.internal.LevelPaletteFadeOwner owner
                    && owner.presentsLevelFadeFromBlack();
        }
    }
}
