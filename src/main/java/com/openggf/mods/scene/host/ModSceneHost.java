package com.openggf.mods.scene.host;

import com.openggf.control.InputActionMasks;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.MenuRepeat;
import com.openggf.control.MouseWheel;
import com.openggf.control.PlayerInputState;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.OwnedSceneFactory;
import com.openggf.mods.scene.DebuggableScene;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneArt;
import com.openggf.mods.scene.SceneAudio;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneImage;
import com.openggf.control.PhysicalInput;
import com.openggf.mods.scene.SceneMusic;
import com.openggf.mods.scene.SceneNetwork;
import com.openggf.mods.scene.SceneMouse;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneStorage;
import com.openggf.mods.scene.SceneVoice;
import com.openggf.mods.scene.host.music.ManagedSceneMusic;
import com.openggf.mods.scene.host.music.SceneMusicFactory;
import com.openggf.mods.scene.host.network.ManagedSceneNetwork;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.lwjgl.glfw.GLFW;

/**
 * Runs the active mod scene for {@code GameMode.MOD_SCENE}: builds its context, forwards
 * ticks and draws, renders the recorded canvas, and tears everything down when the scene
 * closes. One host lives in the game loop; it holds at most one open scene. Engine-internal.
 */
public final class ModSceneHost {
    private static final Logger LOG = Logger.getLogger(ModSceneHost.class.getName());

    private final java.util.function.Supplier<SonicConfigurationService> configuration;

    public ModSceneHost() {
        // Lazy: opening a headless scene need not initialise global preferences.
        configuration = GameServices::configuration;
    }

    /** Isolated hosts can use the same preference bridge without mutating the global singleton. */
    ModSceneHost(SonicConfigurationService configuration) {
        var preferences = java.util.Objects.requireNonNull(configuration, "configuration");
        this.configuration = () -> preferences;
    }

    private final SceneRenderer renderer = new SceneRenderer();
    private SceneFontAtlas font;
    private ModScene scene;
    private Context context;
    private SceneClipboardPlatform clipboardPlatform = SceneClipboardPlatform.unavailable();
    private SceneKeyboardLayout keyboardLayout = new SceneKeyboardLayout(SceneKeyNames.unavailable());
    private int width = 320;
    private int height = 224;
    private boolean exiting;
    private enum Suspension { ACT, RUN_RETURN }
    private Suspension suspension;
    private long renderedSubmissions;
    private com.openggf.mods.scene.ActLaunch pendingAct;
    // A requested or playing cutscene; the scene is neither updated nor drawn while it is set.
    private com.openggf.stageplay.StageplayCutsceneRun stageplay;
    private boolean stageplayEntered;
    // A run launched behind this scene keeps ticking it; it cannot also play a cutscene.
    private boolean runBehind;
    private List<SceneDrawOp> runOverlay = List.of();
    private StageplayRuns stageplayRuns = (cutscene, skippable, services) ->
            com.openggf.stageplay.StageplayCutsceneRun.live(cutscene, skippable,
                    services == null ? null : services.romLibrary(), services == null ? null : services.audio());

    /** Creates the run for a scene's {@code playStageplay} request; tests replace the live stage. */
    @FunctionalInterface
    interface StageplayRuns {
        com.openggf.stageplay.StageplayCutsceneRun create(com.openggf.stageplay.StageplayCutscene cutscene,
                boolean skippable, SceneServices services);
    }

    void useStageplayRuns(StageplayRuns runs) {
        stageplayRuns = java.util.Objects.requireNonNull(runs, "runs");
    }

    /** Dialogue state of the cutscene playing over the scene, for capture tooling; null when none plays. */
    public com.openggf.stageplay.StageplayCutsceneRun.DialogueState stageplayDialogue() {
        return stageplay == null || !stageplayEntered ? null : stageplay.dialogueState();
    }

    /** Install the platform owner before opening a scene. Headless hosts retain the unavailable owner. */
    public void installClipboardPlatform(SceneClipboardPlatform platform) {
        if (scene != null) throw new IllegalStateException("Close the scene before replacing its platform");
        clipboardPlatform = java.util.Objects.requireNonNull(platform);
    }

    /**
     * Install the keyboard-layout port on its owning (GLFW main) thread before opening a scene.
     * Headless hosts and hosts without layout-aware key names keep {@link SceneKeyNames#unavailable()}.
     */
    public void installKeyNames(SceneKeyNames keyNames) {
        if (scene != null) throw new IllegalStateException("Close the scene before replacing its key names");
        keyboardLayout = new SceneKeyboardLayout(keyNames);
    }

    /** Install the window's clipboard and key names on its owning thread. */
    public void installWindow(com.openggf.platform.HostWindow window) {
        installClipboardPlatform(SceneClipboardPlatform.forWindow(window));
        installKeyNames(SceneKeyNames.forWindow(window));
    }

    /** Drain writes on the GLFW event thread after event polling, including while updates pause. */
    public void flushClipboardWrites() {
        if (context != null) context.clipboard.flush();
    }

    public void windowFocusChanged(boolean focused) {
        // The layout may have been switched while another window had focus.
        if (focused) keyboardLayout.invalidate();
        boolean lost = clipboardPlatform.focusChanged(focused);
        invalidateClipboardActivation();
        if (lost) notifyFocusLost();
    }

    public void windowIconifyChanged(boolean iconified) {
        boolean lost = clipboardPlatform.iconifyChanged(iconified);
        invalidateClipboardActivation();
        if (lost) notifyFocusLost();
    }

    private void invalidateClipboardActivation() {
        if (context != null) {
            context.clipboard.invalidate();
            context.mouseGestureArmed = false;
        }
    }

    private void notifyFocusLost() {
        if (scene == null || context == null || exiting) return;
        context.focusLossGeneration++;
        context.resetInput();
        // The scene's own drawing may contain a reveal. Only an uncovered, completed
        // act can replay its gameplay HUD while waiting for the scene to resume.
        lastFrame = List.of();
        if (suspension == Suspension.RUN_RETURN) {
            context.pendingFocusLoss = true;
            return;
        }
        runOverlay = List.of();
        try {
            scene.focusLost(context);
        } catch (ModFaultBoundary.CallbackAborted failure) {
            Runnable back = context != null && context.services != null
                    ? context.services.toMasterTitle() : null;
            close();
            if (back != null) back.run();
        }
    }

    /** Suspends ticking/drawing without closing the scene, context or ROM library. */
    public void suspend() {
        if (scene == null || exiting || isSuspended()) throw new IllegalStateException("Scene cannot suspend");
        suspension = Suspension.ACT;
        context.resetInput();
        invalidateClipboardActivation();
        if (context.music != null) context.music.suspendPlayback();
        if (context.donorMusic != null) context.donorMusic.suspend();
        context.releaseCues();
        releaseGpuResources();
    }

    /** Retained draw recordings can render during the fade; release again at black before loading. */
    public void releaseGpuResources() {
        if (renderer.initialized()) renderer.releaseTextures();
    }

    public boolean isSuspended() { return suspension != null; }

    /** Freeze the final drawing. The fade can abandon this visit without closing a later one. */
    public Runnable beginRunReturn() {
        if (scene == null || context == null || exiting) return () -> { };
        Context visit = context;
        suspension = Suspension.RUN_RETURN;
        visit.resetInput();
        invalidateClipboardActivation();
        visit.releaseCues();
        return () -> {
            if (context == visit && suspension == Suspension.RUN_RETURN) close();
        };
    }

    /** Frame-boundary admission; repeated launch requests cannot replace the first one. */
    public com.openggf.mods.scene.ActLaunch consumeActLaunch() {
        var launch = pendingAct;
        pendingAct = null;
        return launch;
    }

    /** Audio preparation belongs to the engine caller. Duplicate resume is rejected. */
    public void resume(com.openggf.mods.scene.ActResult result) {
        if (suspension != Suspension.ACT || scene == null) throw new IllegalStateException("No suspended scene");
        suspension = null;
        context.resetInput();
        try { scene.resume(context, java.util.Objects.requireNonNull(result)); }
        catch (RuntimeException | Error failure) { close(); throw failure; }
    }
    private List<SceneDrawOp> lastFrame = List.of();

    /** Taken from the engine's factory for this visit, including a run it hosts. */
    public String ownerModId() {
        return scene == null ? null : context.owner;
    }

    /** True while a scene is open. */
    public boolean isOpen() {
        return scene != null;
    }

    /**
     * Opens a scene from {@code factory} (a registered startup scene, which runs every call
     * inside its owner's fault boundary); any previous scene is closed first.
     */
    public void open(OwnedSceneFactory factory, SceneServices services, int logicalWidth, int logicalHeight) {
        close();
        width = logicalWidth;
        height = logicalHeight;
        if (font == null) {
            font = SceneFontAtlas.load();
        }
        keyboardLayout.invalidate();
        context = new Context(factory, services);
        exiting = false;
        try {
            scene = factory.create();
            scene.enter(context);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    /** One 60 Hz tick. The input handler's frame edges are advanced by the caller. */
    public void update(InputHandler input) {
        if (scene == null || exiting || isSuspended() || pendingAct != null) {
            return;
        }
        if (stageplay != null) {
            advanceStageplay(input);
            return;
        }
        try {
            prepareTextInput(input);
            if (context == null) return; // A failing input declaration closes its scene.
            context.beginTick(input);
            context.updating = true;
            try { scene.update(context); }
            finally { if (context != null) context.updating = false; }
            if (context != null) context.ticks++;
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    /** Runs one cutscene tick in place of the scene; delivers its result to the same scene once. */
    private void advanceStageplay(InputHandler input) {
        if (!stageplayEntered) {
            stageplayEntered = true;
            context.resetInput();
            invalidateClipboardActivation();
            // Finite and donor music stop; the cutscene captures and later restores driver music.
            if (context.music != null) context.music.suspendPlayback();
            if (context.donorMusic != null) context.donorMusic.suspend();
            lastFrame = List.of();
        }
        boolean skip = input != null && input.logical().player1().startPressed();
        var result = stageplay.tick(skip);
        if (result == null) return;
        stageplay = null;
        stageplayEntered = false;
        context.resetInput();
        try {
            scene.stageplayEnded(context, result);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    /**
     * Claims a scene's declared text field before host shortcuts and logical-key mapping run.
     * Use the same owner as the scene context so preparing its tick cannot discard its text.
     * The scene still reads raw editing keys; inactive/suspended scenes claim nothing.
     */
    public boolean prepareTextInput(InputHandler input) {
        if (scene == null || context == null || exiting || isSuspended() || pendingAct != null
                || stageplay != null || !capturesTextInput()) return false;
        if (input != null) {
            com.openggf.control.InputHandlerInternalAccess.prepareKeyboardTextConsumer(input, context);
            context.textInputLease = com.openggf.control.InputHandlerInternalAccess.captureKeyboardText(input, context);
        }
        return true;
    }

    /**
     * Draws the scene. {@code projection} is the engine's screen-space projection;
     * {@code viewport} the framebuffer rectangle {x, y, w, h}; pass null projection to
     * record without rendering (headless).
     */
    public void draw(float[] projection, int[] viewport) {
        if (scene == null || context == null || suspension == Suspension.RUN_RETURN) return;
        runOverlay = List.of();
        if (stageplay != null && stageplayEntered) {
            drawStageplay(projection, viewport);
            return;
        }
        if (!isSuspended()) {
            RecordingCanvas canvas = new RecordingCanvas(width, height, font);
            try {
                scene.draw(context, canvas);
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
            lastFrame = canvas.ops();
        }
        if (projection == null || viewport == null) {
            return;
        }
        try {
            if (!renderer.initialized()) {
                renderer.init();
            }
            renderer.render(lastFrame, projection, width, height, viewport);
            if (!lastFrame.isEmpty()) renderedSubmissions++;
        } catch (IOException e) {
            LOG.log(Level.SEVERE, "Scene renderer unavailable", e);
        }
    }

    /** Fits the cutscene's frame inside the scene viewport, centred with its own aspect. */
    private void drawStageplay(float[] projection, int[] viewport) {
        if (projection == null || viewport == null) return;
        int sceneWidth = stageplay.width(), sceneHeight = stageplay.height();
        double scale = Math.min(viewport[2] / (double) sceneWidth, viewport[3] / (double) sceneHeight);
        int fittedWidth = (int) Math.round(sceneWidth * scale), fittedHeight = (int) Math.round(sceneHeight * scale);
        stageplay.draw(com.openggf.mods.scene.host.SceneSurface.projection(sceneWidth, sceneHeight), new int[] {
                viewport[0] + (viewport[2] - fittedWidth) / 2, viewport[1] + (viewport[3] - fittedHeight) / 2,
                fittedWidth, fittedHeight});
    }

    /**
     * Draws the scene over a run it plays behind: a canvas of the run's screen size, rendered at
     * once above whatever the frame has drawn. Null {@code projection} records without rendering.
     */
    public void drawOver(int canvasWidth, int canvasHeight, float[] projection, int[] viewport,
                         com.openggf.graphics.PaletteFadePresentation fade) {
        if (scene == null || context == null || exiting || suspension == Suspension.ACT) return;
        // Reuse only the last gameplay recording during a results fade. Calling the
        // scene here again would expose a retired handle to creator code.
        if (suspension == Suspension.RUN_RETURN) {
            if (projection != null && viewport != null && !runOverlay.isEmpty()) {
                renderer.replay(runOverlay, projection, canvasWidth, canvasHeight, viewport, fade);
                renderedSubmissions++;
            }
            return;
        }
        RecordingCanvas canvas = new RecordingCanvas(canvasWidth, canvasHeight, font);
        try {
            scene.draw(context, canvas);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
        if (projection == null || viewport == null) return;
        try {
            if (!renderer.initialized()) {
                renderer.init();
            }
            renderer.render(canvas.ops(), projection, canvasWidth, canvasHeight, viewport, fade);
            runOverlay = List.copyOf(canvas.ops());
            if (!runOverlay.isEmpty()) renderedSubmissions++;
        } catch (IOException e) {
            LOG.log(Level.SEVERE, "Scene renderer unavailable", e);
        }
    }

    /**
     * True while the open scene claims keyboard text input. Polled from the presentation frame,
     * so a failing scene is closed and sent back to the master title instead of rethrowing.
     */
    public boolean capturesTextInput() {
        if (scene == null || exiting || isSuspended() || stageplay != null) {
            return false;
        }
        try {
            return scene.capturesTextInput();
        } catch (RuntimeException failure) {
            Runnable back = context != null ? context.services.toMasterTitle() : null;
            LOG.log(Level.WARNING, "Mod scene failed while reporting text input; closing it", failure);
            close();
            if (back != null) {
                back.run();
            }
            return false;
        }
    }

    /** Resume at black before allowing the next scene update or draw. */
    public void resume(com.openggf.mods.run.RunEndReason reason) {
        if (suspension == Suspension.RUN_RETURN) suspension = null;
        runBehind = false;
        runOverlay = List.of();
        if (scene == null || exiting) {
            return;
        }
        try {
            context.releaseCues();
            Context visit = context;
            scene.resumed(visit, reason);
            // A window change during the fade must still dismiss any private fields
            // before this visit is displayed, without calling back into an ended run.
            if (context == visit && visit.pendingFocusLoss) {
                visit.pendingFocusLoss = false;
                // The frame boundary handles faults here. At black, a second exit fade cannot start.
                scene.focusLost(visit);
            }
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    /**
     * Sends a debug command to the open scene if it implements {@link DebuggableScene} (tools
     * and tests); false when no scene is open, it has no debug entry point, or it did not
     * understand the command.
     */
    public boolean debugJump(String command) {
        try {
            return scene != null && !isSuspended() && stageplay == null && OwnedSceneFactory.debugJump(scene, command);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    /** The open scene as the host holds it (inside its fault-boundary wrapper), or null; for tests. */
    ModScene openScene() {
        return scene;
    }

    /** Draw calls recorded by the last {@link #draw} (for tests and diagnostics). */
    List<SceneDrawOp> lastFrame() {
        return lastFrame;
    }

    /** Immutable recording for engine diagnostics and the separately distributed creator testkit. */
    public List<SceneDrawOp> recordedFrame() {
        return List.copyOf(lastFrame);
    }

    /** Engine-thread presentation evidence. Recording without a GL submission does not count. */
    public long renderedSubmissions() {
        return renderedSubmissions;
    }

    /** Closes the open scene: calls {@link ModScene#exit} and releases its textures. */
    public void close() {
        var playing = stageplay;
        stageplay = null;
        stageplayEntered = false;
        runBehind = false;
        runOverlay = List.of();
        try {
            if (playing != null) playing.close();
        } finally {
            closeScene();
        }
    }

    private void closeScene() {
        ModScene closing = scene;
        Context ctx = context;
        scene = null;
        context = null;
        suspension = null;
        pendingAct = null;
        lastFrame = List.of();
        // Retire networking before creator exit code runs; even an exit callback
        // that faults or retains its context cannot reopen the departing visit.
        if (ctx != null) ctx.retireCapabilities();
        try {
            if (closing != null) {
                closing.exit(ctx);
            }
        } catch (ModFaultBoundary.CallbackAborted aborted) {
            LOG.log(Level.WARNING, "Mod scene failed while closing", aborted);
        } finally {
            if (ctx != null) ctx.closeResources();
        }
        if (renderer.initialized()) {
            renderer.releaseTextures();
        }
    }

    /**
     * Engine shutdown: closes the open scene (so its {@link ModScene#exit} runs and can save)
     * and releases GL resources. Call while the GL context is still alive.
     */
    public void cleanup() {
        close();
        renderer.cleanup();
    }

    private void requestExit(Runnable action) {
        if (exiting) {
            return;
        }
        exiting = true;
        if (context != null) context.retireCapabilities();
        if (action != null) action.run();
    }

    /** The context handed to the scene for one visit. */
    private final class Context implements SceneContext {
        private final String owner;
        private final com.openggf.mods.ModMessageCatalog messages;
        private final SceneServices services;
        private final SceneArt art;
        // Master-title entries have no running module. Keep each requested
        // cartridge independent of the gameplay sessions launched by this visit.
        private final Map<String, SceneRomLibrary> titleArt = new HashMap<>();
        private final SceneAudio audio;
        private final SceneStorage storage;
        private final com.openggf.mods.scene.SceneGameplay gameplay;
        private final Thread sceneThread = Thread.currentThread();
        private com.openggf.control.TextInputSession.Lease textInputLease;
        private boolean capabilitiesRetired;
        private boolean updating;
        private boolean mouseGestureArmed = true;
        private long focusLossGeneration;
        private boolean pendingFocusLoss;
        private final ManagedSceneClipboard clipboard;
        private long ticks;
        private InputHandler input;
        private LogicalInputSnapshot logical = LogicalInputSnapshot.neutral();
        private SceneMouse mouse = SceneMouse.none();
        private PhysicalInput physical = PhysicalInput.neutral();
        private String typed = "";
        private ManagedSceneMusic music;
        private SceneDonorMusic donorMusic;
        private com.openggf.audio.AudioManager.SceneAudioSamples cues;
        private final ManagedSceneNetwork network = new ManagedSceneNetwork();
        private MenuRepeat repeat = new MenuRepeat();
        private int heldButtons;
        private int pressedButtons;
        // Set once the scene reads player 1's Start key itself (keyDown/keyPressed).
        private boolean startKeyOwned;
        private int repeatedButtons;
        private boolean musicTempoOwned;
        private boolean musicVolumeOwned;
        private boolean previousLeft;
        private long lastLeftPressFrame = -1;
        private boolean previousRight;
        private int lastX = -1;
        private int lastY = -1;
        private boolean mouseLast;

        Context(OwnedSceneFactory factory, SceneServices services) {
            this.owner = factory.ownerModId();
            this.messages = factory.messages();
            String owner = this.owner;
            this.clipboard = new ManagedSceneClipboard(clipboardPlatform,
                    () -> updating && context == this && !capabilitiesRetired && !exiting && !isSuspended()
                            && pendingAct == null && Thread.currentThread() == sceneThread
                            && factory.isCallbackActive());
            this.services = services;
            this.gameplay = services == null || services.gameplay() == null ? null
                    : new com.openggf.mods.scene.SceneGameplay() {
                private void requireLiveVisit() {
                    if (capabilitiesRetired || exiting) {
                        throw new IllegalStateException("The scene visit has ended");
                    }
                    requireCurrentVisit();
                }
                @Override public List<String> availableGames() {
                    requireLiveVisit();
                    return services.gameplay().availableGames();
                }
                @Override public java.util.Optional<String> determinismFingerprint(String gameId) {
                    requireLiveVisit();
                    return services.gameplay().determinismFingerprint(gameId);
                }
                @Override public com.openggf.mods.run.RunHandle launch(
                        com.openggf.mods.run.RunSpec spec, com.openggf.mods.run.RunHost host) {
                    requireLiveVisit();
                    releaseCues();
                    return services.gameplay().launch(spec, host);
                }
                @Override public com.openggf.mods.run.RunHandle launchBehind(
                        com.openggf.mods.run.RunSpec spec, com.openggf.mods.run.RunHost host) {
                    requireLiveVisit();
                    if (stageplay != null) throw new IllegalStateException("A cutscene is pending or playing");
                    releaseCues();
                    var handle = services.gameplay().launchBehind(spec, host);
                    runOverlay = List.of();
                    runBehind = true;
                    return handle;
                }
            };
            this.art = new SceneArt() {
                @Override
                public SceneImage png(byte[] pngBytes) {
                    return ScenePng.decode(pngBytes);
                }

                @Override
                public SceneRomArt rom() {
                    return services == null ? null : services.romArt();
                }

                @Override
                public List<String> availableGames() {
                    if (services != null && services.romLibrary() != null) return services.romLibrary().availableGames();
                    if (gameplay == null || rom() != null) return SceneArt.super.availableGames();
                    return gameplay.availableGames().stream().filter(StockGameCatalog::isStockCode).toList();
                }

                @Override
                public SceneRomArt program(String gameId, String assetPath) {
                    return services != null && services.romLibrary() != null
                            ? services.romLibrary().program(gameId, assetPath) : SceneArt.super.program(gameId, assetPath);
                }

                @Override
                public SceneRomArt rom(String gameId) {
                    if (services != null && services.romLibrary() != null) return services.romLibrary().rom(gameId);
                    if (gameplay == null || rom() != null || !availableGames().contains(gameId)) {
                        return SceneArt.super.rom(gameId);
                    }
                    var library = titleLibrary(gameId);
                    return library == null ? null : library.rom(gameId);
                }
            };
            this.audio = new SceneAudio() {
                @Override
                public void playMusic(int musicId) {
                    if (currentVisit() && services != null && services.audio() != null) {
                        if (donorMusic != null) donorMusic.driverMusicRequested(musicId);
                        services.audio().playMusic(musicId);
                    }
                }

                @Override
                public boolean playMusic(String gameId, int musicId) {
                    SceneDonorMusic.validate(gameId, musicId);
                    return currentVisit() && services != null && services.audio() != null
                            && donorMusic().play(gameId, musicId);
                }

                @Override
                public boolean playMusic(Map<String, byte[]> smpsPackage) {
                    java.util.Objects.requireNonNull(smpsPackage, "smpsPackage");
                    if (!currentVisit() || services == null || services.audio() == null) return false;
                    try {
                        return donorMusic().play(com.openggf.mods.SceneSmpsSong.read(smpsPackage));
                    } catch (IOException invalid) {
                        throw new IllegalArgumentException(invalid.getMessage(), invalid);
                    }
                }

                @Override
                public void setMusicVolumePercent(int percent) {
                    SceneAudio.super.setMusicVolumePercent(percent);
                    if (currentVisit() && services != null && services.audio() != null) {
                        services.audio().setSceneMusicVolumePercent(percent);
                        musicVolumeOwned = true;
                    }
                }

                @Override
                public void setMusicTempoPercent(int percent) {
                    com.openggf.audio.MusicTempoPercent.requireValid(percent);
                    if (currentVisit() && services != null && services.audio() != null) {
                        services.audio().setMusicTempoPercent(percent);
                        musicTempoOwned = true;
                    }
                }

                @Override
                public void playSfx(int sfxId) {
                    if (currentVisit() && services != null && services.audio() != null) {
                        services.audio().playSfx(sfxId);
                    }
                }

                @Override
                public boolean playSfx(String gameId, int sfxId) {
                    SceneDonorMusic.validate(gameId, 0);
                    if (sfxId < 0) throw new IllegalArgumentException("sound effect id must be non-negative");
                    return currentVisit() && services != null && services.audio() != null
                            && donorMusic().effect(gameId, sfxId);
                }

                @Override
                public boolean playSfx(String localName) {
                    com.openggf.game.ModKeySyntax.requireOwnedKey(owner, localName);
                    var ref = new StreamedMusicPort.SfxRef(owner, localName);
                    if (!currentVisit() || services == null || services.audio() == null) return false;
                    // A live scene player replaces the driver's output, so its clips are mixed into it.
                    var route = music == null ? ManagedSceneMusic.ClipRoute.NO_PLAYER : music.playClipOverMusic(ref);
                    if (route != ManagedSceneMusic.ClipRoute.NO_PLAYER) return route == ManagedSceneMusic.ClipRoute.PLAYED;
                    return services.audio().playNamespacedSfx(ref);
                }

                @Override
                public boolean playGeneratedSfx(int rate, short[] mono) {
                    SceneAudio.super.playGeneratedSfx(rate, mono);
                    if (!currentActiveVisit() || services == null || services.audio() == null) return false;
                    requireCurrentVisit();
                    try {
                        if (cues == null) cues = services.audio().prepareSceneSamples(Map.of());
                        cues.playGeneratedSfx(rate, mono);
                        return true;
                    } catch (IllegalStateException unavailable) {
                        // The producer can change across a level load. An optional cue may also
                        // run out of overlay or voice slots. Keep the existing voices in that case.
                        if (cues != null && cues.expired()) releaseCues();
                        return false;
                    }
                }

                @Override
                public java.util.Optional<SceneVoice> playSample(int rate, short[] mono, float volume, float pan) {
                    SceneAudio.super.playSample(rate, mono, volume, pan);
                    if (!currentActiveVisit() || services == null || services.audio() == null) return java.util.Optional.empty();
                    requireCurrentVisit();
                    try {
                        if (cues == null) cues = services.audio().prepareSceneSamples(Map.of());
                        var voice = cues.playPanned(rate, mono, volume, pan);
                        return voice == null ? java.util.Optional.empty() : java.util.Optional.of(new Sample(cues, voice));
                    } catch (IllegalStateException unavailable) {
                        // As for a generated cue: no producer, overlay slot or voice was free.
                        if (cues != null && cues.expired()) releaseCues();
                        return java.util.Optional.empty();
                    }
                }

                @Override
                public void fadeOutMusic() {
                    if (currentVisit() && services != null && services.audio() != null) {
                        services.audio().fadeOutMusic();
                    }
                }

                @Override
                public void stopMusic() {
                    if (currentVisit() && services != null && services.audio() != null) {
                        if (donorMusic != null) donorMusic.driverMusicStopped();
                        services.audio().stopMusic();
                    }
                }
            };
            Path root = services == null || services.storageRoot() == null
                    ? com.openggf.platform.PlatformRuntime.storage().saves() : services.storageRoot();
            this.storage = ModStorageFactory.forOwner(root, owner);
        }

        /** ROM songs and effects: from the running game's library, or for a title entry from each game as needed. */
        private SceneDonorMusic donorMusic() {
            if (donorMusic == null) {
                donorMusic = services.romLibrary() != null
                        ? new SceneDonorMusic(services.audio(), services.romLibrary())
                        : new SceneDonorMusic(services.audio(), game -> gameplay != null && art.rom() == null
                                && art.availableGames().contains(game) ? titleLibrary(game) : null, null);
            }
            return donorMusic;
        }

        /** One available game's media for a scene without a running game, opened once; null when it cannot be read. */
        private SceneRomLibrary titleLibrary(String gameId) {
            var library = titleArt.get(gameId);
            if (library == null) {
                try {
                    var media = SceneRomLibrary.configuredMediaPath(gameId);
                    if (media.isPresent()) {
                        library = SceneRomLibrary.open(Map.of(gameId, media.get()));
                    } else {
                        var identity = GameId.fromCode(gameId).romGame().identity();
                        var reader = GameServices.rom().openLogicalRom(identity);
                        library = SceneRomLibrary.openReaders(Map.of(gameId, reader));
                    }
                    titleArt.put(gameId, library);
                } catch (IOException | IllegalStateException unavailable) {
                    LOG.log(Level.WARNING, "Title scene art unavailable for " + gameId, unavailable);
                }
            }
            return library;
        }

        private void requireCurrentVisit() {
            if (context != this) {
                throw new IllegalStateException("The scene visit has ended");
            }
            if (Thread.currentThread() != sceneThread) {
                throw new IllegalStateException("Scene commands require the engine thread");
            }
        }

        private boolean currentVisit() {
            return context == this && !capabilitiesRetired && !exiting;
        }

        private boolean currentActiveVisit() {
            return currentVisit() && !isSuspended();
        }

        private boolean navigationAvailable() {
            requireCurrentVisit();
            // Repeated requests during the current visit's exit still decline normally.
            return !capabilitiesRetired && !exiting && !isSuspended()
                    && services != null && services.navigator() != null;
        }

        void resetInput() {
            if (textInputLease != null) { textInputLease.close(); textInputLease = null; }
            input = null; logical = LogicalInputSnapshot.neutral(); physical = PhysicalInput.neutral();
            typed = "";
            heldButtons = pressedButtons = repeatedButtons = 0;
            startKeyOwned = false;
            repeat = new MenuRepeat(); mouse = SceneMouse.none();
        }

        @Override public void startAct(com.openggf.mods.scene.ActLaunch launch) {
            java.util.Objects.requireNonNull(launch, "launch");
            if (context != this || exiting || isSuspended() || stageplay != null) throw new IllegalStateException("Scene visit inactive");
            if (!owner.equals(launch.destination().ownerModId()))
                throw new IllegalArgumentException("Scene can launch only its owner's mod zones");
            if (services != null && services.validateAct() != null) services.validateAct().accept(launch);
            if (pendingAct == null) pendingAct = launch;
        }

        @Override public void playStageplay(com.openggf.stageplay.StageplayCutscene cutscene, boolean skippable) {
            java.util.Objects.requireNonNull(cutscene, "cutscene");
            requireCurrentVisit();
            if (capabilitiesRetired || exiting || isSuspended()) throw new IllegalStateException("Scene visit inactive");
            // The handle's owner comes from the loading ModContext, never from the creator.
            if (!owner.equals(cutscene.ownerModId()))
                throw new IllegalArgumentException("Scene can play only its owner's cutscenes");
            if (pendingAct != null || stageplay != null)
                throw new IllegalStateException("An act or cutscene is already pending");
            if (runBehind) throw new IllegalStateException("A run is playing behind this scene");
            stageplay = java.util.Objects.requireNonNull(stageplayRuns.create(cutscene, skippable, services), "run");
            stageplayEntered = false;
        }

        void beginTick(InputHandler handler) {
            com.openggf.control.InputHandlerInternalAccess.prepareKeyboardTextConsumer(handler, this);
            input = handler;
            physical = handler == null ? PhysicalInput.neutral() : handler.capturePhysicalInput();
            typed = handler == null ? "" : handler.consumeTypedText();
            LogicalInputSnapshot raw = handler == null ? LogicalInputSnapshot.neutral() : handler.logical();
            heldButtons = buttons(raw.player1(), true);
            pressedButtons = buttons(raw.player1(), false);
            if (startKeyOwned && handler != null) {
                // The scene reads the keyboard Start key itself, so that key is only a key: Start
                // comes from pads (or recorded input) alone, and one press never means two things.
                PlayerInputState pads = com.openggf.control.InputHandlerInternalAccess.player1WithoutKeyboard(handler);
                heldButtons = (heldButtons & ~SceneButtons.START) | (pads.startHeld() ? SceneButtons.START : 0);
                pressedButtons = (pressedButtons & ~SceneButtons.START) | (pads.startPressed() ? SceneButtons.START : 0);
            }
            repeatedButtons = 0;
            for (int bit = 1; bit <= SceneButtons.START; bit <<= 1) {
                if (repeat.pulse(bit, ticks, (heldButtons & bit) != 0, (pressedButtons & bit) != 0)) {
                    repeatedButtons |= bit;
                }
            }
            // Scenes follow the Genesis convention: A, C or Start confirms and B goes back.
            logical = raw.withMenuPolicy((pressedButtons & (SceneButtons.A | SceneButtons.C | SceneButtons.START)) != 0,
                    (pressedButtons & SceneButtons.B) != 0);
            mouse = readMouse(handler);
            physical.events().stream().filter(event -> event.pressed())
                    .mapToLong(event -> event.timestampNanos()).max().ifPresent(clipboard::userGesture);
            if (handler != null) {
                boolean mouseDown = handler.isMouseButtonDown(GLFW.GLFW_MOUSE_BUTTON_LEFT)
                        || handler.isMouseButtonDown(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                if (!mouseDown) mouseGestureArmed = true;
                if (mouseGestureArmed && (handler.isMouseButtonPressed(GLFW.GLFW_MOUSE_BUTTON_LEFT)
                        || handler.isMouseButtonPressed(GLFW.GLFW_MOUSE_BUTTON_RIGHT))) {
                    clipboard.userGesture(physical.timestampNanos());
                }
            }
        }

        /** A creator's hold on one sample; dead once the scene's cues have been released. */
        private record Sample(com.openggf.audio.AudioManager.SceneAudioSamples scope,
                              com.openggf.audio.presentation.PannedSampleVoice voice) implements SceneVoice {
            @Override public boolean playing() { return !scope.expired() && !voice.finished(); }
            @Override public void set(float volume, float pan) {
                if (!(volume >= 0 && volume <= 1 && pan >= -1 && pan <= 1)) {
                    throw new IllegalArgumentException("Volume must be 0 to 1 and pan -1 to 1");
                }
                voice.set(volume, pan);
            }
            @Override public void stop() { voice.stop(); }
        }

        private void releaseCues() {
            if (cues != null) cues.close();
            cues = null;
        }

        void retireCapabilities() {
            releaseCues();
            if (textInputLease != null) { textInputLease.close(); textInputLease = null; }
            capabilitiesRetired = true;
            clipboard.retire();
            network.close();
        }

        void closeResources() {
            retireCapabilities();
            if (musicTempoOwned && services != null && services.audio() != null) {
                services.audio().setMusicTempoPercent(100);
                musicTempoOwned = false;
            }
            if (musicVolumeOwned && services != null && services.audio() != null) {
                services.audio().setSceneMusicVolumePercent(100);
                musicVolumeOwned = false;
            }
            try {
                if (music != null) music.close();
            } finally {
                try {
                    // Borrowed donor routes read the library's ROM views, so they go first.
                    if (donorMusic != null) donorMusic.close();
                } finally {
                    if (services != null && services.romLibrary() != null) services.romLibrary().close();
                    titleArt.values().forEach(SceneRomLibrary::close);
                    titleArt.clear();
                }
            }
        }

        @Override public com.openggf.mods.scene.SceneClipboard clipboard() { return clipboard; }

        @Override public long focusLossGeneration() { return focusLossGeneration; }

        @Override public PhysicalInput physicalInput() { return physical; }

        /** Player 1's live binding labels; this tick's handler, empty before the first tick. */
        @Override public java.util.Optional<String> buttonLabel(com.openggf.control.ButtonPrompts.Button button,
                                                                boolean controller) {
            java.util.Objects.requireNonNull(button, "button");
            return com.openggf.control.InputHandlerInternalAccess.buttonLabel(input, 0, button, controller);
        }

        @Override public void captureKeyboardText() {
            if (input != null && !capabilitiesRetired)
                textInputLease = com.openggf.control.InputHandlerInternalAccess.captureKeyboardText(input, this);
        }

        @Override public boolean censorMultiplayerProfanity() {
            return configuration.get().getBoolean(SonicConfiguration.MULTIPLAYER_CENSOR_PROFANITY);
        }

        @Override public boolean multiplayerChatDisabled() {
            return configuration.get().getBoolean(SonicConfiguration.MULTIPLAYER_CHAT_DISABLED);
        }

        @Override public boolean hudEdgeAnchored() {
            return "LEFT_EDGE".equals(configuration.get().getString(SonicConfiguration.DISPLAY_HUD_ANCHOR));
        }

        @Override public SceneNetwork network() { return network; }

        @Override public SceneMusic music() {
            if (music == null) {
                if (services == null || services.audio() == null || services.romLibrary() == null)
                    throw new UnsupportedOperationException("Finite scene music unavailable");
                music = SceneMusicFactory.create(services.audio(), services.romLibrary()::sourceRom,
                        this::currentActiveVisit);
            }
            return music;
        }

        /** Player 1's held or pressed state as {@link SceneButtons} bits (the pad's SACBRLDU byte). */
        private static int buttons(PlayerInputState pad, boolean held) {
            int directions = (held ? pad.heldMask() : pad.pressedMask()) & SceneButtons.DIRECTIONS;
            int actions = held ? pad.actionHeldMask() : pad.actionPressedMask();
            boolean start = held ? pad.startHeld() : pad.startPressed();
            return directions
                    | ((actions & InputActionMasks.ACTION_A) != 0 ? SceneButtons.A : 0)
                    | ((actions & InputActionMasks.ACTION_B) != 0 ? SceneButtons.B : 0)
                    | ((actions & InputActionMasks.ACTION_C) != 0 ? SceneButtons.C : 0)
                    | (start ? SceneButtons.START : 0);
        }

        private SceneMouse readMouse(InputHandler handler) {
            if (handler == null || services == null || services.mouse() == null) {
                return SceneMouse.none();
            }
            int wheel = MouseWheel.of(handler).notches();
            // A touch can begin and end between ticks. Keep its latched click for one sample.
            boolean press = handler.isMouseButtonPressed(GLFW.GLFW_MOUSE_BUTTON_LEFT);
            boolean left = handler.isMouseButtonDown(GLFW.GLFW_MOUSE_BUTTON_LEFT) || press;
            boolean right = handler.isMouseButtonDown(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            int[] p = handler.hasMouseInputSeen()
                    ? services.mouse().map(handler.getMouseX(), handler.getMouseY())
                    : new int[] {-1, -1, 0};
            boolean moved = handler.hasMouseInputSeen() && (p[0] != lastX || p[1] != lastY);
            // A setup-only level frame may tick the scene again before
            // InputHandler.update() retires the latched pointer press.
            long frame = com.openggf.control.InputHandlerInternalAccess.acknowledgedFrames(handler);
            boolean leftPressed = left && !previousLeft || press && lastLeftPressFrame != frame;
            if (leftPressed) lastLeftPressFrame = frame;
            boolean rightPressed = right && !previousRight;
            // The latest input decides: mouse activity sets it, a key or pad press clears it.
            if (moved || leftPressed || rightPressed || wheel != 0) {
                mouseLast = true;
            }
            if (handler.isAnyKeyJustPressed() || padPressed(logical)) {
                mouseLast = false;
            }
            SceneMouse m = SceneMouses.create(p[0], p[1], p[2] != 0, moved, left, leftPressed, !left && previousLeft,
                    right, rightPressed, !right && previousRight, wheel, mouseLast);
            lastX = p[0];
            lastY = p[1];
            previousLeft = left;
            previousRight = right;
            return m;
        }

        private static boolean padPressed(LogicalInputSnapshot in) {
            return in.player1().pressedMask() != 0 || in.player1().actionPressedMask() != 0
                    || in.player1().startPressed();
        }

        @Override
        public String ownerModId() {
            return owner;
        }

        @Override
        public int width() {
            return width;
        }

        @Override
        public int height() {
            return height;
        }

        @Override
        public long ticks() {
            return ticks;
        }

        @Override
        public boolean buttonDown(int buttons) {
            return (heldButtons & buttons) != 0;
        }

        @Override
        public boolean buttonPressed(int buttons) {
            return (pressedButtons & buttons) != 0;
        }

        @Override
        public boolean buttonRepeated(int buttons) {
            return (repeatedButtons & buttons) != 0;
        }

        @Override
        public LogicalInputSnapshot input() {
            return logical;
        }

        @Override
        public boolean keyDown(int key) {
            if (input == null) return false;
            noteKeyRead(key);
            // The scene owns any claim it made, so its own reads see claimed keys.
            return input.isKeyboardTextCaptured() ? input.isCapturedKeyDown(key) : input.isKeyDown(key);
        }

        @Override
        public boolean keyPressed(int key) {
            if (input == null) return false;
            noteKeyRead(key);
            return input.isKeyboardTextCaptured() ? input.isCapturedKeyPressed(key) : input.isKeyPressed(key);
        }

        private void noteKeyRead(int key) {
            if (!startKeyOwned && key >= 0 && key == com.openggf.control.InputHandlerInternalAccess.player1StartKey(input)) {
                startKeyOwned = true;
            }
        }

        @Override
        public String typedText() {
            return typed;
        }

        @Override
        public boolean keyboardLayoutAvailable() {
            return keyboardLayout.available(ticks);
        }

        @Override
        public int keyCharacter(int key) {
            return keyboardLayout.character(key, ticks);
        }

        @Override
        public SceneMouse mouse() {
            return mouse;
        }

        @Override
        public SceneArt art() {
            return art;
        }

        @Override
        public SceneAudio audio() {
            return audio;
        }

        @Override
        public com.openggf.mods.scene.SceneGameplay gameplay() {
            if (gameplay == null) {
                throw new UnsupportedOperationException("This scene cannot launch gameplay runs");
            }
            return gameplay;
        }

        @Override
        public SceneStorage storage() {
            return storage;
        }

        @Override
        public com.openggf.mods.ModMessages messages() {
            return messages;
        }

        @Override
        public void exitToGameTitle() {
            if (!currentActiveVisit()) return;
            requestExit(services == null ? null : services.toGameTitle());
        }

        @Override
        public void exitToMasterTitle() {
            if (!currentActiveVisit()) return;
            requestExit(services == null ? null : services.toMasterTitle());
        }

        @Override
        public boolean startStockAct(int zone, int act) {
            if (!navigationAvailable()) return false;
            Runnable transition = services.navigator().prepareStockAct(zone, act);
            if (transition == null) return false;
            requestExit(transition);
            return true;
        }

        @Override
        public com.openggf.mods.scene.SceneLaunch currentLaunch() {
            return navigationAvailable() ? services.navigator().currentLaunch() : null;
        }

        @Override
        public boolean relaunch(com.openggf.mods.scene.SceneLaunch launch) {
            java.util.Objects.requireNonNull(launch, "launch");
            if (!navigationAvailable()) return false;
            Runnable transition = services.navigator().prepareRelaunch(launch);
            if (transition == null) return false;
            requestExit(transition);
            return true;
        }
    }
}
