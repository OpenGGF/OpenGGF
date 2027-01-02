package com.openggf;

import com.openggf.platform.FrameDiagnostics;
import com.openggf.platform.PerformanceReport;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.game.rewind.RewindPresentationProbeAccess;
import com.openggf.game.nativemenu.NativeExtra;
import com.openggf.architecture.CompositionRoot;
import com.openggf.game.internal.StageReader;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.mods.code.ModClassResolver;
import com.openggf.mods.code.ModRuntime;
import com.openggf.mods.code.ModCardCatalog;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.ModLevelExportStagingValidator;
import com.openggf.mods.code.EffectiveCatalogPatchEnablement;
import com.openggf.game.*;
import com.openggf.graphics.*;
import com.openggf.graphics.pipeline.RenderOrderRecorder;
import com.openggf.version.AppVersion;

import com.openggf.control.InputHandler;
import com.openggf.editor.EditorInputHandler;
import com.openggf.editor.EditorHierarchyDepth;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.persistence.EditorSaveManager;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.render.EditorOverlayRenderer;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.editor.project.EditorProjectRuntimeModule;
import com.openggf.editor.project.EditorProjectMenuRenderer;
import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.DebugFailAfterFramesAudioHandle;
import com.openggf.isolation.WorkerHost;
import com.openggf.capture.*;
import com.openggf.camera.Camera;
import com.openggf.configuration.FrameRateResolver;
import com.openggf.configuration.KeyChord;
import com.openggf.configuration.SettingTiming;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameId;
import com.openggf.game.coop.LocalParty;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.configuration.WidescreenDrawMode;
import com.openggf.debug.DebugOption;
import com.openggf.debug.DebugColor;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.debug.DebugOverlayToggle;
import com.openggf.debug.DebugRenderer;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.DebugState;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelMotionAccess;
import com.openggf.level.PictureSelection;
import com.openggf.level.Level;
import com.openggf.level.MutableLevel;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.session.EditorModeContext;
import com.openggf.game.session.EditorPlaytestStash;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.data.RomManager;
import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SaveSlotSummary;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.GameplayTeamAvailability;
import com.openggf.game.patch.ModuleResolutionService;
import com.openggf.game.startup.DonatedDataSelectWarmupTask;
import com.openggf.data.Rom;
import com.openggf.physics.Direction;
import com.openggf.graphics.color.DisplayColorProfileController;
import com.openggf.graphics.shaderlib.DisplayShaderController;
import com.openggf.graphics.shaderlib.DisplayShaderLibrary;
import com.openggf.graphics.shaderlib.DisplayShaderPickerController;
import com.openggf.graphics.shaderlib.DisplayShaderPipeline;
import com.openggf.graphics.shaderlib.DisplayShaderPresetLoader;
import com.openggf.graphics.shaderlib.DisplayShaderPresetRef;
import com.openggf.graphics.shaderlib.DisplayShaderSelectionModel;
import com.openggf.graphics.shaderlib.RewindVhsEffectPass;
import com.openggf.graphics.shaderlib.ShaderPhase;
import com.openggf.render.EngineRenderDispatcher;
import com.openggf.util.RetroArchGlslShaderPackDownloader;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.nio.file.Path;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.Set;
import java.util.logging.Logger;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;

import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.TouchControlContext;
import com.openggf.control.NativeTouchMenu;
import com.openggf.control.TouchControls;
import com.openggf.control.TouchLayout;
import com.openggf.game.TouchSettingsPanel;
import com.openggf.platform.TouchPreferences;
import com.openggf.game.EngineSettingsScreen;
import com.openggf.game.TouchPauseMenu;
import com.openggf.control.TouchMenuPointer;
import com.openggf.game.TouchControlsRenderer;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;

import static org.lwjgl.glfw.GLFW.*;
import static com.openggf.platform.gl.GL.*;

/**
 * Controls the game.
 *
 * @author james
 */
@CompositionRoot
public class Engine implements com.openggf.graphics.RenderProjection {
	private static final Logger LOGGER = Logger.getLogger(Engine.class.getName());
	public static final String RESOURCES_SHADERS_PIXEL_SHADER_GLSL = "shaders/shader_the_hedgehog.glsl";
	private final SonicConfigurationService configService;
	private SpriteManager spriteManager;
	private final GraphicsManager graphicsManager;
	private final AudioManager audioManager;
	private boolean audioBackendInitialized;
	private boolean configuredHeadlessSession;
	private com.openggf.audio.AudioBackend configuredHeadlessBackend;
	private final RomManager romManager;
	/** The media of a game hosted from other than a cartridge ROM (Sonic CD's disc), held while it runs. */
	private final com.openggf.game.launch.HostedMediaLaunch hostedMediaLaunch = new com.openggf.game.launch.HostedMediaLaunch();
	private final RomDetectionService romDetectionService;
	private final CrossGameFeatureProvider crossGameFeatureProvider;
	private final DebugOverlayManager debugOverlayManager;
	private final PlaybackDebugManager playbackDebugManager;
	private final ModuleResolutionService moduleResolutionService;

	private Camera camera;
	private DebugRenderer debugRenderer;
	private final PerformanceProfiler profiler;

	private final GameLoop gameLoop;
	private final com.openggf.game.achievements.LocalAchievements achievements;
	private final EngineRenderDispatcher renderDispatcher = new EngineRenderDispatcher();
	private final EngineRenderDispatcher.ClearActions clearActions = new EngineClearActions();
	private final EngineRenderDispatcher.DrawActions drawActions = new EngineDrawActions();
	private final LevelEditorController levelEditorController = new LevelEditorController();
	private EditorSaveManager editorSaveManager;
	private final EditorInputHandler editorInputHandler;
	private final EditorOverlayRenderer editorOverlayRenderer;
	private final com.openggf.editor.render.EditorCanvasRenderPass editorCanvasRenderPass = new com.openggf.editor.render.EditorCanvasRenderPass();
	private final com.openggf.editor.EditorCanvasCamera editorCanvasCamera = new com.openggf.editor.EditorCanvasCamera();
	/**
	 * Window-resolution editor UI: a separate editor build if present, else the built-in
	 * controller-first HUD; null for the in-game chrome.
	 */
	private com.openggf.editor.EditorWindowChrome editorChrome = PlatformRuntime.capabilities().editors()
			? com.openggf.editor.EditorWindowChromes.select(com.openggf.editor.hud.EditorHudRuntime::new) : null;
	private boolean editorChromeActive;
	private boolean editorPageViewport;
	private final EditorProjectWorkspace editorProjects;
	private final com.openggf.editor.stageplay.StageplayWorkspace stageplay;
	private final com.openggf.editor.route.RouteTapeWorkspace routeTapes;
	private final com.openggf.editor.sprite.SpriteStudioWorkspace spriteStudio;
	private final com.openggf.stageplay.editor.StageplayEditorSession stageplaySession;
	private Path stageplayInitialAssetRoot;
	private final EditorProjectMenuRenderer editorProjectMenuRenderer = new EditorProjectMenuRenderer();
	private final EditorProjectMusicPlayer editorProjectMusic = new EditorProjectMusicPlayer();
	/** Levels from others in the player's own build, or null where this process may open them itself. */
	private final com.openggf.isolation.SharedLevels sharedLevels;
	/** Set in a process that was started for a shared level, which ends with the level. */
	private boolean ownLevelsOnly;
	private final ContentImportScreen contentImportScreen;
	private final ContentImportScreenRenderer contentImportRenderer = new ContentImportScreenRenderer();
	private final MediaCheckRenderer mediaCheckRenderer = new MediaCheckRenderer();
	/** Saves mod-fault reports while this window owns the process; null for tests and tools. */
	private AutoCloseable modFaultReports;
	private final EngineCrashBoundary crashBoundary = new EngineCrashBoundary(this::crashSessionFacts,
			this::copyToClipboard, com.openggf.util.ExternalBrowser.SYSTEM,
			PlatformRuntime.storage().crashReports());
	private final ContentImportWindowBridge contentImportWindow;
	private boolean contentImportShutdown;
	private boolean quitAfterContentInstall;
	private EditorProjectDocument shownEditorProject;
	private GameModule editorProjectBaseModule;
	private GameModule editorProjectRootModule;
	private GameDataSource editorProjectDataSource;
	private boolean editorProjectPlaytestActive;
	private boolean editorPlaytestMusicActive;
	private boolean pendingExternalContentReload;
	private NativeEditorSession nativeEditorSession;
	private EditorQuitView editorQuitView;
	private record EditorQuitView(GameMode mode, Camera camera, short x, short y, short renderX, short renderY) { }
	// Authored native 6x8 glyphs keep transport and trace details readable at 320x224.
	private final PixelFontTextRenderer traceHudTextRenderer = PixelFontTextRenderer.compactMenu();
	private final DisplayHotkeyToasts displayProfileToasts = new DisplayHotkeyToasts();
	private final DisplayHotkeyToasts displayShaderToasts = new DisplayHotkeyToasts();
	private final PixelFontTextRenderer menuOverlayTextRenderer = PixelFontTextRenderer.menu();
	private final TouchLayout.Cache touchGeometry = new TouchLayout.Cache();
	private final TouchControlsRenderer touchControlsRenderer = new TouchControlsRenderer();
	private static final int ESCAPE_TOAST_REST_Y = 6;
	// Engine-session plates (pause, window video capture) share the transport plates' face and backing.
	static final com.openggf.game.presentation.TransportHud.Message USER_PAUSE_PLATE =
		new com.openggf.game.presentation.TransportHud.Message(
				com.openggf.game.presentation.TransportHud.Status.PAUSE, "PAUSE", "", "", -1);
	private static final long USER_PAUSE_SCREENSHOT_HIDE_NANOS = 1_000_000_000L;
	private DisplayColorProfileController displayColorProfileController;
	private com.openggf.graphics.DisplayInterpolationController displayInterpolationController;
	private com.openggf.graphics.SpecialStageDisplayController specialStageDisplayController;
	private final SpecialStageMeter specialStageMeter;
	private DisplayShaderController displayShaderController;
	private DisplayShaderPickerController displayShaderPickerController;
	private final DisplayShaderPickerRenderer displayShaderPickerRenderer = new DisplayShaderPickerRenderer();
	private RewindVhsEffectPass rewindVhsEffectPass;
	private int displayShaderFrameCounter;
	private volatile boolean displayShaderPackDownloadInProgress;
	private volatile boolean displayShaderPackRescanRequested;
	private volatile String displayShaderPackStatus;

	private static volatile DebugState debugState = DebugState.NONE;
	private static volatile DebugOption debugOption = DebugOption.A;

	public static DebugState getDebugState() { return debugState; }
	public static DebugOption getDebugOption() { return debugOption; }
	public static void setDebugOption(DebugOption option) { debugOption = option; }

	private double realWidth;
	private double realHeight;

	// Current projection width - can be changed for H32/H40 mode switching
	// H40 mode (normal levels): 320 pixels wide
	// H32 mode (special stages): 256 pixels wide
	private double projectionWidth;

	private boolean debugViewEnabled;

	private LevelManager levelManager;

	// The active session-owned gameplay mode set during initializeGame().
	private GameplayModeContext gameplayMode;

	// Pre-allocated list for results screen rendering
	private final java.util.List<GLCommand> resultsCommands = new java.util.ArrayList<>(64);

	private HostWindow window;
	private boolean surfaceAvailable = true;
	private boolean applicationPaused;
	private boolean contextLost;
	private double requestedFrameRate;
	private TouchControls touchControls;
	private TouchControlContext touchContext;
	private TouchPauseMenu touchPause;
	private EngineSettingsScreen touchPauseSettings;
	private Integer touchSecondaryContact;
	private final TouchMenuPointer touchPointer = new TouchMenuPointer();
	private final com.openggf.game.TouchMenuFooter touchFooter = new com.openggf.game.TouchMenuFooter();


	// Window dimensions
	private int windowWidth;
	private int windowHeight;

	record ResolvedDisplayDimensions(int pixelWidth, int pixelHeight, int windowWidth, int windowHeight) {
	}

	record FramebufferDimensions(int width, int height) {
	}

	enum ConfiguredStartupBranch {
		LEGAL_DISCLAIMER,
		MASTER_TITLE,
		GAME
	}

	enum LiveCapturePresentationState {
		NORMAL,
		MODAL_SHADER_PICKER,
		PAUSED,
		FRAME_STEP,
		REWIND
	}

	static final class LiveCaptureFailureTransitionReporter {
		private static final Throwable UNKNOWN_FAILURE =
				new IllegalStateException("Live capture entered FAILED without a cause");
		private final Consumer<Throwable> warningSink;
		private final Set<Throwable> reported =
				Collections.newSetFromMap(new IdentityHashMap<>());

		LiveCaptureFailureTransitionReporter(Consumer<Throwable> warningSink) {
			this.warningSink = Objects.requireNonNull(warningSink, "warningSink");
		}

		void beginAttempt() {
			reported.clear();
		}

		void observe(LiveCaptureController controller) {
			Objects.requireNonNull(controller, "controller");
			if (controller.state() != LiveCaptureController.State.FAILED) {
				reported.clear();
				return;
			}
			Throwable failure = controller.lastFailure();
			if (failure == null) {
				failure = UNKNOWN_FAILURE;
			}
			if (reported.add(failure)) {
				warningSink.accept(failure);
			}
		}
	}


	// Input handler for keyboard input
	private InputHandler inputHandler;

	// Master title screen (game selection before ROM loading)
	private MasterTitleScreen masterTitleScreen;
	private final com.openggf.game.playback.PlaybackBrowser.SelectionMemory playbackSelection =
			new com.openggf.game.playback.PlaybackBrowser.SelectionMemory();
	private final GameLoopSuspension suspension;
	private final GameLoopSuspension.Effects suspensionEffects;

	// Legal disclaimer screen (pre-ROM disclaimer)
	private LegalDisclaimerScreen legalDisclaimerScreen;

	private com.openggf.control.WindowTextInput textInputWindow;
	private final com.openggf.game.TextInputOverlay textInputOverlay = new com.openggf.game.TextInputOverlay();
	// Viewport parameters for aspect-ratio-correct rendering
	private int viewportX = 0;
	private int viewportY = 0;
	private boolean safeMenuViewport;
	private boolean gameplayLaunchInProgress;
	private int viewportWidth = 0;
	private int viewportHeight = 0;


	private StageplayWindowController stageplayWindowController;
	private String displayScaling;

	// Projection matrix (column-major) - accessible for shader uniforms
	private final float[] matrixBuffer = new float[16];

	// Static instance for singleton access
	private static Engine instance;
	private ModRuntime modRuntime = ModRuntime.empty();
	private ModCardCatalog modCards;
	private String playingCard;

	private void selectModCard(String owner) {
		playingCard = owner;
		if (modCards != null) modRuntime.selectLaunchOwners(modCards.owners(owner));
	}
	private java.util.function.BiConsumer<com.openggf.game.patch.ResolutionResult.LaunchAborted, Boolean>
			patchLaunchAbortHandler = this::handlePatchLaunchAbort;

	// Frame timing
	private LiveFrameRuntime liveFrames;
	private FrameAdvance liveFrame;
	private com.openggf.game.rewind.RewindRegistry schedulingRegistry;
	private long restoreEpoch;
	private long windowActivationEpoch;
	private int liveCaptureFrameRate;
	private long liveSceneSubmissionsBefore;
	private boolean screenshotRequested;
	private boolean liveStepPicturePending;
	private final LevelMotionAccess.Paced livePacedMotion = new LevelMotionAccess.Paced();
	private long pendingRegionWorkNanos;
	private long pendingRegionAudioNanos;
	private boolean measuringRegionWork;
	private final LiveCaptureChord liveCaptureChord = new LiveCaptureChord();
	private final LiveCaptureController liveCaptureController;
	private final AsyncScreenshotWriter screenshotWriter = new AsyncScreenshotWriter();
	private final LiveCapturePresentationCoordinator liveCapturePresentation;
	/** How long a recording-interrupted notice stays on screen. */
	private static final long LIVE_CAPTURE_NOTICE_NANOS = 3_000_000_000L;
	private LiveCaptureController.Interruption liveCaptureInterruption;
	private long liveCaptureInterruptionExpiryNanos;
	private final LiveCaptureFailureTransitionReporter liveCaptureFailureReporter =
			new LiveCaptureFailureTransitionReporter(failure ->
					LOGGER.log(java.util.logging.Level.WARNING,
							"Live viewport recording failed", failure));
	private long lastFrameTime;
	private boolean paused = false;
	private final SceneFocusPresentation sceneFocusPresentation = new SceneFocusPresentation();
	private long userPauseIndicatorHiddenUntilNanos;

	private DebugRenderer getDebugRenderer() {
		if (debugRenderer == null) {
			debugRenderer = new DebugRenderer();
		}
		return debugRenderer;
	}

	public Engine() {
		this(EngineServices.current());
	}

	public Engine(EngineContext engineServices) {
		engineServices = Objects.requireNonNull(engineServices, "engineServices");
		EngineServices.configure(engineServices);
		this.configService = engineServices.configuration();
		this.graphicsManager = engineServices.graphics();
		this.audioManager = engineServices.audio();
		this.romManager = engineServices.roms();
		this.romDetectionService = engineServices.romDetection();
		this.crossGameFeatureProvider = engineServices.crossGameFeatures();
		this.debugOverlayManager = engineServices.debugOverlay();
		this.playbackDebugManager = engineServices.playbackDebug();
		this.moduleResolutionService = engineServices.moduleResolutionService();
		this.profiler = engineServices.profiler();
		this.editorSaveManager = new EditorSaveManager(PlatformRuntime.storage().saves(), this::effectiveObjectKeyExists,
				finding -> LOGGER.warning(finding.code() + ": " + finding.message()));
		this.graphicsManager.setPerformanceProfiler(profiler);
		this.specialStageMeter = new SpecialStageMeter(profiler, System::nanoTime);
		this.editorOverlayRenderer = new EditorOverlayRenderer(levelEditorController, graphicsManager);
		this.levelEditorController.setPaletteRefresh(line -> {
			if (graphicsManager.isGlInitialized() && levelEditorController.currentLevel() != null)
				graphicsManager.cachePaletteTexture(levelEditorController.currentLevel().getPalette(line), line);
		});
		this.gameLoop = new GameLoop(engineServices, true);
		achievements = PlatformRuntime.host() == null || PlatformRuntime.host() instanceof WorkerHost
				|| configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED) ? null
				: new com.openggf.game.achievements.LocalAchievements(PlatformRuntime.storage().saves());
		if (achievements != null) {
			gameLoop.liveCampaignFrame = session -> achievements.playedFrame(session, editorProjectPlaytestActive
					|| (session != null && nativeEditorSession != null && nativeEditorSession.level() == session.getWorldSession().getCurrentLevel())
					|| configService.getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED));
		}
		this.gameLoop.setCharacterAvailabilitySupplier(() -> modRuntime.characterAvailability());
		this.gameLoop.setEditorStateSyncHandler(this::syncEditorState);
		this.gameLoop.setMasterTitleScreenSupplier(() -> masterTitleScreen);
		this.suspension = gameLoop.suspension;
		this.suspensionEffects = new GameLoopSuspension.Effects(
				new SuspensionCaptureEffects(), new SuspensionHubEffects(), new SuspensionRetirementEffects());
		this.suspension.setEffects(suspensionEffects);
		this.gameLoop.setMasterTitleExitHandler(this::exitMasterTitleScreen);
		this.gameLoop.setNativeExtraLaunchHandler(this::exitMasterTitleForNativeExtra);
		this.gameLoop.setStandaloneMasterTitleExitHandler(this::exitStandaloneMasterTitle);
		this.gameLoop.setLegalDisclaimerScreenSupplier(() -> legalDisclaimerScreen);
		this.gameLoop.setLegalDisclaimerExitHandler(this::exitLegalDisclaimer);
		this.gameLoop.setDataSelectActionHandler(this::launchGameplayFromDataSelect);
		this.gameLoop.setReturnToMasterTitleHandler(this::returnToMasterTitleScreen);
		this.gameLoop.setMasterTitleLaunchFailureHandler(this::rollbackLaunchSessionCachedConfig);
		this.gameLoop.setApplicationExitHandler(this::requestApplicationExit);
		this.realWidth = configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
		this.realHeight = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
		this.projectionWidth = realWidth;
		this.debugViewEnabled = configService.getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED);
		this.windowWidth = configService.getInt(SonicConfiguration.SCREEN_WIDTH);
		this.windowHeight = configService.getInt(SonicConfiguration.SCREEN_HEIGHT);
		this.liveCaptureController = createLiveCaptureController();
		this.liveCapturePresentation = new LiveCapturePresentationCoordinator(liveCaptureController);
		this.editorInputHandler = new EditorInputHandler(
				levelEditorController, () -> camera, () -> graphicsManager, this::saveCurrentEditorLevel,
				this::exportCurrentEditorLevel);
		editorInputHandler.setFrontEnd(new EditorInputHandler.FrontEnd() {
			public boolean update(InputHandler input) { return updateEditorFrontEnd(input); }
			public void finishPendingEdits() { if (editorChrome != null) editorChrome.finishPendingEdits(); }
			public boolean showStamps() { return editorChromeActive && editorChrome.showStamps(); }
			public boolean showOverview() { return editorChromeActive && editorChrome.showOverview(); }
			public boolean ownsWelcomeTick() { return editorChromeActive && editorChrome.ownsWelcomeTick(); }
			public boolean isStroking() { return editorChromeActive && editorChrome.isStroking(); }
		});
		this.editorProjects = new EditorProjectWorkspace(new EditorProjectWorkspace.Host() {
			public GameModule selectGame(GameId game) throws IOException { return selectEditorProjectGame(game); }
			public GameModule currentModule() { return editorProjectBaseModule != null ? editorProjectBaseModule : GameServices.module(); }
			public Level loadLibrary(int zone, int act) throws IOException { return loadEditorAssetLibrary(zone, act); }
			@Override public StageReader stages() { return new StageReader(game -> romManager.getSecondaryRom(game.code())); }
			public String sourceFingerprint() {
				var world = SessionManager.getCurrentWorldSession();
				return world == null ? "unknown" : world.getDataSource().identity();
			}
			public EditorCursorState cursor() { return levelEditorController.worldCursor(); }
			public void finishPendingEdits() { editorInputHandler.finishPendingEdits(); }
			public void showDocument(EditorProjectDocument document) throws IOException { showEditorProject(document); }
			public void playtest(EditorProjectDocument document, boolean fromCursor) throws IOException { startEditorProjectPlaytest(document, fromCursor); }
			public void closeDocument() { editorProjectMusic.clearCache(); returnToMasterTitleScreen(); shownEditorProject = null; }
			public void menuClosed(EditorProjectDocument document) {
				if (editorQuitView != null) { restoreEditorQuitView(); return; }
				if (editorProjectPlaytestActive) return;
				var world = SessionManager.getCurrentWorldSession();
				boolean restoreDocument = document != null && (getCurrentGameMode() != GameMode.EDITOR
						|| world == null || world.getCurrentLevel() != document.level());
				boolean restoreTitle = document == null && getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN
						&& masterTitleScreen == null;
				if (!restoreDocument && !restoreTitle) return;
				try { if (restoreDocument) showEditorProject(document); else returnToMasterTitleScreen(); }
				catch (IOException | RuntimeException failure) { reportEditorProjectFailure(failure); }
			}
			public void execute(com.openggf.editor.EditorCommand command) { levelEditorController.executeCommand(command); }
			public void status(String message) { levelEditorController.setStatus(message); }
			public boolean nativeLayoutAvailable() {
				return getCurrentGameMode() == GameMode.EDITOR && editorProjects.document() == null
						&& levelEditorController.currentLevel() != null;
			}
			public boolean nativeLayoutModified() {
				return hasUnsavedNativeEditorEdits();
			}
			public void saveNativeLayout() throws IOException { saveNativeEditorLevel(); }
			public void cloneNativeLayout() throws IOException {
				var world = SessionManager.getCurrentWorldSession();
				editorProjects.adoptLoadedLevel(world.getGameModule(), levelEditorController.currentLevel(),
						world.getCurrentZone(), world.getCurrentAct());
			}
			public void metadataChanged(EditorProjectDocument document) { configureEditorProjectSpawnEditing(document); }
			public void focusWorld(int x, int y) {
				levelEditorController.setWorldCursor(new EditorCursorState(x, y));
				levelEditorController.flashWorldSpot(x, y);
			}
            public boolean isPaletteCellEditable(int line, int color) { return levelEditorController.isPaletteCellEditable(line, color); }
            public void refreshPalette(int line) {
                var level = levelEditorController.currentLevel();
                if (level != null) graphicsManager.cachePaletteTexture(level.getPalette(line), line);
            }
            public void artImported(EditorProjectDocument document, java.util.List<Integer> patterns) {
                if (document != editorProjects.document()) throw new IllegalStateException("The imported project changed");
                graphicsManager.beginPatternAtlasBatch();
                try { for (int index : patterns) graphicsManager.cachePatternTexture(document.level().getPattern(index), index); }
                finally { graphicsManager.endPatternAtlasBatch(); }
                if (!patterns.isEmpty()) levelEditorController.selectPattern(patterns.getFirst());
            }
			@Override public void modInstalled(Path installedJar) {
				if (getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN) reloadExternalContentAtTitle();
				else pendingExternalContentReload = true;
			}
			@Override public boolean canPlayAsFriend() {
				return editorProjects.document() != null
						&& editorProjectRootModule != null
						&& editorProjectDataSource != null
						&& ModSubsystem.current().policy().mayImportMods();
			}
			@Override public void playAsFriend(Path installedJar, String modId, String localKey) throws IOException {
				playSharedLevelFromEditor(modId, localKey);
			}
			@Override public boolean sharesIsolated() { return sharedLevels != null; }
			@Override public boolean canPlayIsolated() { return sharedLevels.available(); }
			@Override public void openIsolated(Path sharedJar, boolean play) { contentImportScreen.openShared(sharedJar, play); }
			@Override public void previewStockMusic(int engineId) {
				editorProjectMusic.stopPreview(audioManager);
				EditorProjectMusicPlayer.previewStock(audioManager, engineId);
			}
			@Override public void previewCustomMusic(Path audioFile, boolean loop) throws IOException {
				var mod = editorProjectBaseModule != null ? editorProjectBaseModule : GameServices.module();
				editorProjectMusic.requestPreview(audioManager, audioFile, loop, 0L, java.util.OptionalLong.empty(),
						false, mod == null ? "s2" : mod.getGameId().code(), levelEditorController::setStatus, null);
			}
			@Override public boolean previewCustomMusic(Path audioFile, boolean loop, long loopStartFrame,
					java.util.OptionalLong loopEndFrame, boolean joinPreview,
					java.util.function.Consumer<String> onError, Runnable onReady) {
				var mod = editorProjectBaseModule != null ? editorProjectBaseModule : GameServices.module();
				return editorProjectMusic.requestPreview(audioManager, audioFile, loop, loopStartFrame,
						loopEndFrame, joinPreview, mod == null ? "s2" : mod.getGameId().code(), onError, onReady);
			}
			@Override public java.util.Optional<com.openggf.editor.share.ShareMenuFlow.AudioTiming> probeAudioTiming(Path audioFile) {
				return editorProjectMusic.cachedTiming(audioFile, audioManager.outputSampleRate())
						.map(t -> new com.openggf.editor.share.ShareMenuFlow.AudioTiming(t.sourceRate(), t.sourceFrames()));
			}
			@Override public void previewSoundEffect(Path audioFile, java.util.function.Consumer<String> onError) {
				var mod = editorProjectBaseModule != null ? editorProjectBaseModule : GameServices.module();
				editorProjectMusic.requestSoundPreview(audioManager, audioFile, mod == null ? null : mod.getGameId().code(), onError);
			}
			@Override public void stopMusicPreview() { editorProjectMusic.stopPreview(audioManager); }
		});
		levelEditorController.setProjects(editorProjects);
		levelEditorController.setModifiedStateSupplier(() -> editorProjects.document() != null
				? editorProjects.document().isModified()
				: levelEditorController.currentLevel() != null && levelEditorController.currentLevel().isModifiedSinceLastSave());
		// The cursor may go anywhere on the level's map, not only where the camera does; also while the editor opens.
		levelEditorController.setCanvasNavigationSupplier(() -> true);
		this.stageplaySession = new com.openggf.stageplay.editor.StageplayEditorSession(
				() -> editorProjectBaseModule != null ? editorProjectBaseModule : GameServices.module(), romManager, audioManager);
		this.stageplay = new com.openggf.editor.stageplay.StageplayWorkspace(new com.openggf.editor.stageplay.StageplayWorkspace.Host() {
			public com.openggf.stageplay.StageplayDocument initialDocument() { return initialStageplayDocument(); }
			public Path initialAssetRoot() {
				if (stageplayInitialAssetRoot != null) return stageplayInitialAssetRoot;
				var project = editorProjects.document();
				return project != null && project.path() != null ? project.path().toAbsolutePath().getParent() : PlatformRuntime.storage().projects().toAbsolutePath();
			}
			public Path recoveryFolder() { return editorProjects.hubIndex().hubRoot().resolve("scenes"); }
			public void finishPendingEdits() { editorInputHandler.finishPendingEdits(); }
			public void validate(com.openggf.stageplay.StageplayDocument document, Path root) throws IOException { stageplaySession.validate(document, root); }
			public com.openggf.stageplay.StageplayTimeline.Frame resolvePreview(com.openggf.stageplay.StageplayDocument document, Path root, int frame) throws IOException { return stageplaySession.resolvePreview(document, root, frame); }
			public com.openggf.stageplay.StageplayTimeline.Frame resolvePreview(com.openggf.stageplay.StageplayDocument document, Path root, com.openggf.stageplay.StageplayTimeline.Frame frame) throws IOException { return stageplaySession.resolvePreview(document, root, frame); }
			public com.openggf.stageplay.StageplayGround.Report ground(com.openggf.stageplay.StageplayDocument document, Path root, int frame, com.openggf.stageplay.StageplayGround.Batch batch) throws IOException { return stageplaySession.ground(document,root,frame,batch); }
			public java.util.List<com.openggf.stageplay.runtime.StageplayObjectInspection> objectInspection() { return stageplaySession.objectInspection(); }
			public void refreshResources() { stageplaySession.release(); }
			public void useStaging(com.openggf.stageplay.StageplayStaging staging) { stageplaySession.useStaging(staging); }
			public void play(com.openggf.stageplay.StageplayDocument document, Path root, int frame) throws IOException { stageplaySession.play(document, root, frame); }
			public void present(com.openggf.stageplay.StageplayDocument document, int frame) { stageplaySession.present(document, frame); }
			public void stop() { stageplaySession.stop(); }
			public void export(com.openggf.stageplay.StageplayDocument document, Path source, Path output) throws IOException {
				if (!PlatformRuntime.capabilities().externalProcesses()) throw new IOException("Stageplay export is unavailable on this host");
				stageplaySession.export(document, source, output);
			}
			public java.util.Set<com.openggf.game.CharacterDefinition.MovementAbility> movementAbilities(
					com.openggf.stageplay.StageplayDocument.Actor actor, Path root) throws IOException {
				return stageplaySession.movementAbilities(actor,root);
			}
			public void startRoute(com.openggf.stageplay.StageplayDocument document, Path root, com.openggf.stageplay.route.StageplayRouteRequest request) throws IOException {
				if (!PlatformRuntime.capabilities().externalProcesses()) throw new IOException("Stageplay route jobs are unavailable on this host");
				stageplaySession.startRoute(document, root, request);
			}
			public com.openggf.stageplay.editor.StageplayRouteJob.Update pollRoute() { return stageplaySession.pollRoute(); }
			public void requestRouteApply(com.openggf.stageplay.StageplayDocument document, Path root) throws IOException { stageplaySession.requestRouteApply(document,root); }
			public void cancelRoute() { stageplaySession.cancelRoute(); }
			public void editInputRows(com.openggf.editor.route.RouteTapeWorkspace.SceneRows rows) {
				routeTapes.openSceneRows(rows);
				stageplay.deactivate();
			}
		});
		this.routeTapes = new com.openggf.editor.route.RouteTapeWorkspace(new com.openggf.editor.route.RouteTapeWorkspace.Host() {
			private final com.openggf.editor.route.RouteTapeJob job = new com.openggf.editor.route.RouteTapeJob(Engine.this::routeTapeRoms);
			public void startJob(com.openggf.editor.route.RouteTapeJob.Request request) throws IOException {
				if (!PlatformRuntime.capabilities().externalProcesses()) throw new IOException("Route jobs are unavailable on this host");
				job.start(request);
			}
			public com.openggf.editor.route.RouteTapeJob.Update pollJob() { return job.poll(); }
			public void cancelJob() { job.cancel(); }
			public java.util.Optional<com.openggf.route.LevelId> currentLevel() {
				return levelEditorController.currentLevel() == null ? java.util.Optional.empty() : java.util.Optional.of(new com.openggf.route.LevelId(
						GameServices.module().getGameId().code(), levelManager.getCurrentZone(), levelManager.getCurrentAct()));
			}
			public void focusWorld(int x, int y) { levelEditorController.setWorldCursor(new com.openggf.game.session.EditorCursorState(x, y)); }
			public java.util.List<com.openggf.editor.route.RouteTapeWorkspace.PlacedObject> placements() {
				var level = levelEditorController.currentLevel();
				return level == null ? java.util.List.of() : level.getObjects().stream().filter(spawn -> spawn.layoutIndex() >= 0)
						.map(spawn -> new com.openggf.editor.route.RouteTapeWorkspace.PlacedObject(spawn.layoutIndex(),
								spawn.objectId(), spawn.subtype(), spawn.x(), spawn.y())).toList();
			}
			public void finishPendingEdits() { editorInputHandler.finishPendingEdits(); }
		});
		this.spriteStudio = new com.openggf.editor.sprite.SpriteStudioWorkspace(new com.openggf.editor.sprite.SpriteStudioWorkspace.Host() {
			public EditorProjectDocument document() { return editorProjects.document(); }
			public void finishPendingEdits() { editorInputHandler.finishPendingEdits(); }
			public void selectBrush(String creationId) { levelEditorController.selectCreationBrush(creationId); }
			public void execute(com.openggf.editor.EditorCommand command) { levelEditorController.executeCommand(command); }
			public void saveProject() { saveCurrentEditorLevel(); }
			public com.openggf.level.objects.ObjectSpawn chosen() { return levelEditorController.selectedObjectSpawn(); }
			public com.openggf.editor.EditorStockObjectPalette stockObjects() { return levelEditorController.objectPaletteOrNull(); }
			public com.openggf.editor.ground.GroundSession.Editor ground() { return levelEditorController.ground(); }
			public void makeProject(java.util.function.Consumer<EditorProjectWorkspace.Adoption> made) {
				levelEditorController.attempt(() -> editorProjects.adoptLevelOnScreen(adoption -> {
					if (adoption == EditorProjectWorkspace.Adoption.NONE) editorProjects.openMenu();
					made.accept(adoption);
				}));
			}
			public com.openggf.level.Palette levelPalette(int line) {
				var level = levelEditorController.currentLevel();
				return level == null || line >= level.getPaletteCount() ? null : level.getPalette(line);
			}
			public void status(String message) { levelEditorController.setStatus(message); }
			public void spriteEdited() { editorProjects.tour().recordSpriteStudioEdited(); }
			public com.openggf.game.GamePoses gamePoses() {
				return com.openggf.game.GamePoses.open(editorProjectBaseModule, editorProjectDataSource);
			}
			public void hear(com.openggf.level.objects.creation.CreationBehaviour sprite, com.openggf.level.objects.creation.CreationBehaviour.Option moment) {
				com.openggf.level.objects.creation.CreationSounds.hear(GameServices.module(), audioManager, sprite, moment);
			}
		});
		this.sharedLevels = com.openggf.isolation.SharedLevels.forPlayer(PlatformRuntime.host(), romManager);
		levelEditorController.pictures().joinSpriteStudio(spriteStudio::activateOn, spriteStudio::activateNew);
		levelEditorController.pictures().joinLooks(spriteStudio::activateLooks);
		levelEditorController.pictures().joinGround(new com.openggf.editor.EditorPictures.GroundPainter() {
			public void at(int x, int y, int layer) { spriteStudio.paintGround(x, y, layer); }
			public void block(int block, int x, int y, int layer) { spriteStudio.paintBlock(block, x, y, layer); }
		});
		this.contentImportScreen = new ContentImportScreen(new ContentImportService(PlatformRuntime.storage().mods(), () ->
				ModSubsystem.current().installedModIds()),
				new ContentImportScreen.Host() {
					public void openProject(EditorProjectDocument candidate) { editorProjects.openProject(candidate); }
					@Override public void openNativeProject(com.openggf.editor.project.NativeEditorProjectPackage candidate) {
						editorProjects.openNativeProject(candidate);
					}
					public void importLevel(com.openggf.mods.code.ModLevelDefinition level, GameId game) {
						editorProjects.importLevel(level, game);
					}
					@Override public void importSprites(com.openggf.editor.share.SpriteFile spriteFile, Path source) {
						SharedLevelLauncher.openSpriteImportInStudio(editorProjects.document(), spriteStudio, source);
					}
					@Override public void importPicture(com.openggf.editor.share.SpritePictures.ImportPreview preview, Path source) {
						SharedLevelLauncher.openSpriteImportInStudio(editorProjects.document(), spriteStudio, source);
					}
					@Override public void importAudio(Path source) {
						editorProjects.openDroppedMusic(source);
					}
					public boolean allowedToInstallMods() {
						// The player's library is read when it is opened, so it takes a level at any time.
						return sharedLevels != null || getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN
								&& ModSubsystem.current().policy().mayImportMods();
					}
					@Override public void openMod(Path source) {
						if (getCurrentGameMode() != GameMode.MASTER_TITLE_SCREEN) throw new IllegalStateException(
								com.openggf.i18n.UiMessages.text("import.ui.install_mods_and_mutators_from_the_title_screen_this_editor_session_stays_open"));
						TitleContentImportAccess.openModFile(masterTitleScreen, source);
					}
					@Override public void playIsolated(Path file, com.openggf.isolation.SharedLevelCard card) {
						contentImportScreen.show(sharedLevels.play(contentImportRenderer.font(), audioManager, file, card));
					}
					@Override public boolean isGameMediaAvailable(GameId game) {
						return SharedLevelLauncher.isGameMediaConfigured(game, configService);
					}
					@Override public void sharedLevelAdded(Path installed) {
						if (sharedLevels == null) reloadExternalContentAtTitle();
						else if (getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN)
							TitleContentImportAccess.showInMods(masterTitleScreen, installed.getFileName().toString());
						else editorProjects.shareFlow().sharedLevelAdded();
					}
					@Override public void playSharedLevel(Path installed, String modId, String localKey, GameId game) {
						SharedLevelLauncher.launchFromTitle(sharedTitleLaunchHost(), modId, game);
					}
					public void modInstalled(Path installed) {
						reloadExternalContentAtTitle();
						TitleContentImportAccess.openMods(masterTitleScreen);
					}
					public void closed() { if (!contentImportShutdown && editorQuitView == null) editorProjects.restoreView(); }
				});
		this.contentImportWindow = new ContentImportWindowBridge(files -> { if (!spriteStudio.drop(files)) contentImportScreen.drop(files); },
				this::contentImportBlockedReason, this::titleAhead, message -> {
					LOGGER.info(message);
					levelEditorController.setStatus(message);
				});

        com.openggf.editor.EditorCommandPalette.forController(levelEditorController)
                .setHostActions(this::toggleEditorPlaytestMode, this::startGameplayFromBeginning);
		// The host's playtest actions above already reach a project's playtests; the menu lists files only.
		var editorPalette = com.openggf.editor.EditorCommandPalette.forController(levelEditorController);
		editorPalette.setWorkspaceCommands(() -> java.util.List.of(
				new com.openggf.editor.EditorCommandPalette.HostCommand(com.openggf.i18n.UiMessages.text("editor.host.stageplay_workspace"), "F4", stageplay::activate),
				new com.openggf.editor.EditorCommandPalette.HostCommand(com.openggf.i18n.UiMessages.text("editor.host.route_tapes_workspace"), routeTapes::activate),
				new com.openggf.editor.EditorCommandPalette.HostCommand(com.openggf.i18n.UiMessages.text("editor.host.sprite_studio_workspace"), spriteStudio::activate),
				new com.openggf.editor.EditorCommandPalette.HostCommand(com.openggf.i18n.UiMessages.text("editor.sprite_studio.command.looks"), spriteStudio::activateLooks),
				new com.openggf.editor.EditorCommandPalette.HostCommand(com.openggf.i18n.UiMessages.text("editor.sprite_studio.ground.title"), "D", levelEditorController.pictures()::paintGround)));
		editorPalette.setHostCommands(() -> {
			var editorCommands = new ArrayList<>(editorProjects.fileCommands());
			editorCommands.add(new com.openggf.editor.EditorCommandPalette.HostCommand(com.openggf.i18n.UiMessages.text("editor.host.import_content"), this::openContentImport));
			return editorCommands;
		});
		editorPalette.setExitAction(this::requestEditorExit);

		// Set up game mode change listener to update projection width
		gameLoop.setGameModeChangeListener((oldMode, newMode) -> {
			if (oldMode == GameMode.EDITOR && newMode != GameMode.EDITOR) stageplay.stop();
			if (newMode == GameMode.LEVEL && GameServices.hasRuntime())
                applyRequiredDisplayAspect(GameServices.module());
            // Resolve module-selected dimensions before the title hands off.
			projectionWidth = realWidth;
		});
        gameLoop.setNativeGameplayModePublisher(this::bindNativeGameplayMode);
		gameLoop.setEditorInputHandler(editorInputHandler);
		var editorSounds = new com.openggf.editor.EditorSounds(audioManager::playSfx);
		editorInputHandler.setSounds(editorSounds);
		gameLoop.setEditorProjectInputHandler(input -> editorMenusMaySound()
				? editorSounds.during(this::updateEditorProjectMenus, input) : updateEditorProjectMenus(input));
		gameLoop.setEditorProjectPlaytestSupplier(() -> editorProjectPlaytestActive);
		gameLoop.setEditorPlaytestToggleHandler(this::toggleEditorPlaytestMode);
		gameLoop.setEditorFreshStartHandler(this::startGameplayFromBeginning);

		instance = this;
	}

	private boolean updateEditorFrontEnd(InputHandler input) {
		boolean owned = editorChromeActive && editorChrome.update(input);
		return stageplay.tick(input) || routeTapes.tick(input) || owned;
	}

	/** Whole configured ROM images the isolated route worker may verify against a route's launch hash. */
	private Map<String, Path> routeTapeRoms() {
		var roms = new java.util.HashMap<String, Path>();
		for (String game : StockGameCatalog.cartridgeCodes()) {
			romManager.resolveLogicalRom(GameId.fromCode(game).romGame().identity())
					.flatMap(com.openggf.data.RomImageCatalogue.Resolution::wholeImagePath)
					.ifPresent(path -> roms.put(game, path));
		}
		com.openggf.tools.EngineRouteHosts.addConfiguredMedia(roms);
		return roms;
	}

	/** While one of the computer's own file windows is open, the editor waits for it. */
	private boolean updateFileDialog(InputHandler input) {
		var windows = editorChrome == null ? null : editorChrome.fileDialogs();
		return windows != null && windows.tick(input);
	}

	/** False while a game is simply being played. */
	private boolean editorMenusMaySound() {
		return getCurrentGameMode() != GameMode.LEVEL || editorProjects.menu().isOpen() || stageplay.menu().isOpen()
				|| routeTapes.menu().isOpen() || contentImportScreen.takesInput();
	}

	private boolean updateEditorProjectMenus(InputHandler input) {
		if (crashBoundary.update(input)) return true;
		if (contentImportScreen.takesInput() && contentImportScreen.update(input)) return true;
		if (stageplay.menu().isOpen()) {
			if (!updateFileDialog(input)) {
				if (editorChromeActive && chromeOwnsStageplayMenu()) editorChrome.update(input);
				else stageplay.tick(input);
			}
			if (!stageplay.menu().isOpen() && !editorProjects.menu().isOpen() && editorQuitView != null) restoreEditorQuitView();
			return true;
		}
		if (routeTapes.menu().isOpen()) {
			if (!updateFileDialog(input)) {
				if (editorChromeActive && chromeOwnsRouteTapeMenu()) editorChrome.update(input);
				else routeTapes.tick(input);
			}
			return true;
		}
		return editorProjects.watching(() -> updateFileDialog(input)) || editorProjects.update(input);
	}

	/** Keeps what the creator has not saved before a fault takes the editor down. Returns false when some of it could not be kept. */
	private boolean rescueEditorWork() {
		boolean project = editorProjects.rescue();
		return stageplay.rescue() && project;
	}

	private com.openggf.stageplay.StageplayDocument initialStageplayDocument() {
		var project = editorProjects.document();
		stageplayInitialAssetRoot = PlatformRuntime.storage().projects().toAbsolutePath().normalize();
		String game = project != null ? project.metadata().gameId().code() : GameServices.module().getGameId().code();
		int zone = project != null ? project.metadata().sourceZone() : levelManager.getCurrentZone();
		int act = project != null ? project.metadata().sourceAct() : levelManager.getCurrentAct();
		var document = com.openggf.stageplay.StageplayDocument.empty(game, zone, act,
				camera == null ? 0 : camera.getX(), camera == null ? 0 : camera.getY(), (int) realWidth, (int) realHeight);
		if (project != null) {
			Path setPath = project.path();
			if (setPath == null || project.isModified()) {
				// Snapshot unsaved terrain without changing the level editor's path or savepoint.
				stageplayInitialAssetRoot = stageplayInitialAssetRoot.resolve("stageplay-" + java.util.UUID.randomUUID());
				setPath = stageplayInitialAssetRoot.resolve("set.ogfproject");
				try {
					java.nio.file.Files.createDirectories(stageplayInitialAssetRoot);
					new com.openggf.editor.project.EditorProjectStore().save(setPath,
							EditorProjectDocument.create(project.metadata(), project.snapshot()));
				} catch (IOException failure) { throw new java.io.UncheckedIOException("Cannot snapshot the loaded Stageplay set", failure); }
			} else stageplayInitialAssetRoot = setPath.toAbsolutePath().getParent();
			var source = document.set();
			document = document.withSet(new com.openggf.stageplay.StageplayDocument.SetSource(game, zone, act,
					source.romSha1(), setPath.getFileName().toString()));
		}
		return document;
	}

	static int resolveTargetFps(SonicConfigurationService config) {
		return FrameRateResolver.presentation(config);
	}

	private LiveCaptureController createLiveCaptureController() {
		String ffmpeg = FfmpegEncoder.findFfmpeg().map(Path::toString).orElse("ffmpeg");
		LiveCaptureRecorderFactory recorderFactory =
				new LiveCaptureRecorderFactory(configService, Clock.systemUTC(), ffmpeg);
		ExecutorService finalizer = Executors.newSingleThreadExecutor(runnable -> {
			Thread thread = new Thread(runnable, "live-capture-finalizer");
			thread.setDaemon(true);
			return thread;
		});
		return new LiveCaptureController(new LiveCaptureController.Dependencies(
				frameRate -> DebugFailAfterFramesAudioHandle.maybeWrap(
						audioManager.beginLiveCaptureAudio(frameRate),
						resolveLiveCaptureAudioFailAfterFrames()),
				audioManager::outputSampleRate,
				GlPboFrameGrabber::create,
				recorderFactory::create,
				finalizer,
				Duration.ofSeconds(10)));
	}

	static int resolveLiveCaptureAudioFailAfterFrames() {
		String raw = System.getProperty(
				"openggf.debug.liveCaptureAudioFailAfterFrames", "-1");
		try {
			int value = Integer.parseInt(raw);
			if (value >= -1) return value;
		} catch (NumberFormatException ignored) {
			// Warn below using the same safe-disabled behavior.
		}
		LOGGER.warning("Invalid openggf.debug.liveCaptureAudioFailAfterFrames='"
				+ raw + "'; failure injection is disabled");
		return -1;
	}

	public static String buildWindowTitle() {
		return "OpenGGF " + AppVersion.get();
	}

	public void setInputHandler(InputHandler inputHandler) {
		this.inputHandler = inputHandler;
		gameLoop.setInputHandler(inputHandler);
	}

	/** Desktop convenience entry for callers that already constructed an engine. */
	public void run() {
		PlatformRuntime.install(PlatformRuntime.desktopHost());
		try {
			runLive();
		} finally {
			PlatformRuntime.clear();
		}
	}

	/** Runs with a host on the calling thread, which owns the graphics context. */
	public static void run(PlatformHost host) {
		run(host, EngineContext::fromLegacySingletonsForBootstrap);
	}

	static void run(PlatformHost host, java.util.function.Supplier<EngineContext> bootstrap) {
		PlatformRuntime.install(host);
		try {
			EngineContext services = bootstrap.get();
			var configuration = services.configuration();
			if (host.capabilities().touch()
					&& !com.openggf.configuration.ConfigurationPersistence.loadedExistingFile(configuration)) {
				configuration.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
				configuration.setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
				configuration.setConfigValue(SonicConfiguration.DISPLAY_SCALING, "FIT");
			}
			if (host instanceof WorkerHost worker) worker.configure(configuration);
			else configuration.ensureConfigFileExists();

			new Engine(services).runLive();
		} finally {
			PlatformRuntime.clear();
		}
	}

	private void runLive() {
		try {
			init();
			if (PlatformRuntime.host() instanceof WorkerHost worker)
				worker.observeControls(() -> getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN, gameLoop::touchRewindAllowed);
			loop();
		} finally {
			com.openggf.configuration.PendingRestart.clearAtShutdown();
			cleanup();
		}
	}

	private static boolean isNativeImage() {
		return System.getProperty("org.graalvm.nativeimage.imagecode") != null;
	}

	static boolean shouldEnablePerformanceProfiler(boolean performanceOverlayEnabled, boolean nativeImage) {
		return performanceOverlayEnabled;
	}

	static boolean shouldRenderPerformanceOverlay(GameMode currentMode,
												 boolean performanceOverlayEnabled,
												 boolean userRecordingSceneSuppressed) {
		return performanceOverlayEnabled && !userRecordingSceneSuppressed;
	}

	private void openPresentation() {
		var diagnostics = FrameDiagnostics.current();
		if (diagnostics != null) diagnostics.startup("engine");
		// Before boot content loads, so a mod that fails registration is reported too.
		modFaultReports = com.openggf.game.crash.ModFaultReports.install(
				PlatformRuntime.storage().crashReports(), crashBoundary::facts);
		initializeExternalContentAtBoot();
		if (diagnostics != null) diagnostics.startup("externalContent");
		window = PlatformRuntime.host().openWindow(buildWindowTitle(), windowWidth, windowHeight, windowEvents());
		PlatformRuntime.attachWindow(window);
		stageplayWindowController = new StageplayWindowController(window);
		window.applyDisplayMode(com.openggf.configuration.DisplaySettingsTrial.forConfig(configService).windowMode());
		window.show();
		if (diagnostics != null) diagnostics.startup("window");
		DisplayDriverDiagnostics.reportCurrent(LOGGER, displayProfileToasts);

		try {
			initializePresentationGraphics();
			if (diagnostics != null) diagnostics.startup("graphics");
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	private void init() {
		com.openggf.configuration.PendingRestart.captureAtStart(configService);
		openPresentation();
		initializeEditorChrome();

		initializeWindowInput();
		installEditorTextInputCallback();

		gameLoop.modSceneHost.installWindow(window);

		var framebuffer = window.framebufferSize();
		windowWidth = framebuffer.width();
		windowHeight = framebuffer.height();
		reshape(windowWidth, windowHeight);

		initializeConfiguredStartup();

		// Eagerly initialize debug renderer resources before the main loop starts.
		if (debugViewEnabled) {
			getDebugRenderer().updateViewport(viewportWidth, viewportHeight);
			getDebugRenderer().eagerInit();
			// Force GL sync and unbind all state
			glFinish();
			glBindTexture(GL_TEXTURE_2D, 0);
			glBindVertexArray(0);
			glBindBuffer(GL_ARRAY_BUFFER, 0);
			glUseProgram(0);
		}

		lastFrameTime = System.nanoTime();
	}

	private void initializeWindowInput() {
		if (PlatformRuntime.capabilities().touch()) {
			touchControls = new TouchControls(InputHandlerInternalAccess.hostGamepads());
			inputHandler = new InputHandler(InputBindingFactory.supplier(configService), touchControls);
			if (window.edgeToEdge()) InputHandlerInternalAccess.noteTouch(inputHandler);
		} else {
			inputHandler = InputHandler.live(InputBindingFactory.supplier(configService));
		}
		setInputHandler(inputHandler);
	}

	private HostWindow.Events windowEvents() {
		return new HostWindow.Events() {
			public void filesDropped(List<String> paths) { contentImportWindow.receive(paths); }
			public void pointerMoved(double x, double y) {
				if (inputHandler != null && (editorChrome == null || editorChrome.mouseMove(x, y))) {
					inputHandler.handleMouseMove(x, y);
				}
			}
			public void pointerButton(int button, int action) {
				if (inputHandler != null && (editorChrome == null || editorChrome.mouseButton(button, action))) {
					inputHandler.handleMouseButton(button, action);
				}
			}
			public void scroll(double x, double y) {
				if (inputHandler != null && (editorChrome == null || editorChrome.scroll(x, y))) {
					com.openggf.control.MouseWheel.of(inputHandler).scroll(y);
				}
			}
			public void resized(int width, int height) {
				liveCaptureController.requestStop(LiveCaptureController.StopReason.VIEWPORT_CHANGED);
				windowWidth = width;
				windowHeight = height;
				cancelTouch();
				if (surfaceAvailable && !contextLost && width > 0 && height > 0 && graphicsManager.isGlInitialized()) {
					reshape(width, height);
				}
			}
			public void exitRequested() { requestApplicationExit(); }
			public void focused(boolean focused) {
				observeWindowActivation();
				if (!focused) cancelTouch();
				if (!focused) suspendIsolatedGame();
				if (textInputWindow != null) textInputWindow.focus(focused);
				if (editorChrome != null) editorChrome.focus(focused);
				if (applicationPaused || !surfaceAvailable || contextLost) return;
				if (com.openggf.control.CoopLocalInput.windowActive(inputHandler, focused && !window.iconified())) return;
				paused = applyWindowActivation(focused || gameLoop.hostedRuns.continuesWithoutFocus(), inputHandler,
						gameLoop::pause, gameLoop::resume, () -> gameLoop.modSceneHost.windowFocusChanged(focused),
						() -> sceneFocusPresentation.withdraw(window::swapBuffers));
			}
			public void iconified(boolean iconified) {
				observeWindowActivation();
				if (iconified) suspendIsolatedGame();
				if (textInputWindow != null) textInputWindow.focus(!iconified && window.focused());
				if (applicationPaused || !surfaceAvailable || contextLost) return;
				if (com.openggf.control.CoopLocalInput.windowActive(inputHandler, !iconified && window.focused())) return;
				paused = applyWindowActivation(!iconified || gameLoop.hostedRuns.continuesWithoutFocus(), inputHandler,
						gameLoop::pause, gameLoop::resume, () -> gameLoop.modSceneHost.windowIconifyChanged(iconified),
						() -> sceneFocusPresentation.withdraw(window::swapBuffers));
			}
			public void key(int key, int action, int modifiers) {
				if (textInputWindow != null) textInputWindow.key(key, action, modifiers);
			}
			public void character(int codepoint) {
				if (textInputWindow != null) textInputWindow.character(codepoint);
			}
			public void composition(com.openggf.platform.text.Composition composition) {
				if (textInputWindow != null) textInputWindow.preedit(composition);
			}
			public void malformedComposition() {
				if (textInputWindow != null) textInputWindow.malformedPreedit();
			}
			public boolean touch(int pointerId, HostWindow.TouchAction action, double x, double y) {
				return handleTouch(pointerId, action, x, y);
			}
			public void backRequested() {
				if (hostSuspended() || inputHandler == null) return;
				if (touchControls != null) handleTouchBack();
				else if (GameLoopPauseInput.userPauseAllowed(getCurrentGameMode())) gameLoop.toggleUserPause();
				else InputHandlerInternalAccess.backPointerPress(inputHandler);
			}
			public void lifecycle(HostWindow.Lifecycle event) { handleHostLifecycle(event); }
		};
	}

	private void suspendIsolatedGame() {
		if (masterTitleScreen != null) masterTitleScreen.suspendModSession();
		if (contentImportScreen.session() != null) contentImportScreen.session().suspend();
	}

	private TouchControlContext syncTouchContext() {
		return syncTouchContext(false);
	}

	private TouchControlContext syncTouchContext(boolean modeChanged) {
		boolean modal = touchPause != null || globalShortcutInputClaimed()
				|| GameLoopPauseInput.configurationPaused(getCurrentGameMode())
				|| displayShaderPickerController != null && displayShaderPickerController.isOpen();
		TouchControlContext next = com.openggf.game.TouchControlContexts.withSixButtons(
				gameLoop.touchMenus.touchControlContext(modal), modRuntime != null
						&& !modRuntime.runtimeDisabledOwners().containsAll(modRuntime.owners()));
		if (masterTitleScreen != null && masterTitleScreen.playingIsolatedSession()) next = masterTitleScreen.sessionControls();
		if (modeChanged || touchContext != next) {
			resetTouchMenuContacts();
			touchContext = next;
			touchControls.context(next, modeChanged);
		}
		touchControls.mapControls(gameLoop.touchMenus.touchDirections());
		return next;
	}

	private boolean touchRewindAvailable() {
		return masterTitleScreen != null && masterTitleScreen.playingIsolatedSession()
				? masterTitleScreen.sessionRewindAvailable() : gameLoop.touchRewindAllowed();
	}

	private TouchControls.Layout touchLayout(TouchControlContext context) {
		if (touchGeometry.changeSurface(windowWidth, windowHeight, viewportX, viewportWidth, viewportHeight,
				window.safeArea(), window.pixelsPerMillimetre(), touchPreferences())) cancelTouch();
		return touchGeometry.fit(context, touchRewindAvailable());
	}

	private TouchSettingsPanel touchEditor() {
		if (touchPauseSettings != null) return touchPauseSettings.touchEditor();
		return masterTitleScreen == null ? null : masterTitleScreen.touchEditor();
	}

	private TouchPreferences touchPreferences() {
		var host = PlatformRuntime.host();
		return host == null ? TouchPreferences.DEFAULT : host.touchPreferences();
	}

	private void touchPulse() {
		var host = PlatformRuntime.host();
		if (host != null && host.touchPreferences().vibration()) host.touchPulse();
	}

	private boolean handleTouch(int pointer, HostWindow.TouchAction action, double x, double y) {
		if (touchControls == null || hostSuspended()) return false;
		if (action == HostWindow.TouchAction.CANCEL) {
			cancelTouch();
			return false;
		}
		var context = syncTouchContext();
		if (context == TouchControlContext.DEBUG_ENTRY && action == HostWindow.TouchAction.DOWN) return false;
		var layout = touchLayout(context);
		var size = window.size();
		if (layout == null || size.width() <= 0 || size.height() <= 0) return false;
		double lx = x * windowWidth / (size.width() * layout.scale());
		double ly = y * windowHeight / (size.height() * layout.scale());
		var editor = touchEditor();
		if (editor != null) {
			InputHandlerInternalAccess.noteTouch(inputHandler);
			editor.surface(touchGeometry.screen());
			editor.touch(pointer, action, lx, ly);
			return true;
		}
		if (action == HostWindow.TouchAction.DOWN) {
			InputHandlerInternalAccess.noteTouch(inputHandler);
			touchControls.noteTouch();
			if (layout.secondaryAt(lx, ly) && touchSecondaryContact == null) {
				touchSecondaryContact = pointer;
			}
		}
		if (java.util.Objects.equals(touchSecondaryContact, pointer)) {
			boolean inside = layout.secondaryAt(lx, ly);
			touchControls.secondaryPressed(inside && action != HostWindow.TouchAction.UP);
			if (action == HostWindow.TouchAction.UP) {
				touchSecondaryContact = null;
				if (inside) dispatchTouchCommand(context);
			}
			return true;
		}
		if (action == HostWindow.TouchAction.DOWN ? layout.contains(lx, ly, context.floating())
				: touchControls.ownsContact(pointer)) {
			if (touchControls.touch(pointer, action, layout, lx, ly, context.floating())) touchPulse();
			return true;
		}
		if (context == TouchControlContext.SCENE) {
			touchPointer.touchScene(inputHandler, pointer, action, x, y);
		} else if (context == TouchControlContext.SESSION_MENU) {
			touchPointer.touch(inputHandler, pointer, action, x, y, size.height() * layout.scale() / windowHeight);
		} else if (context == TouchControlContext.ENGINE || context == TouchControlContext.TITLE
				|| context.titleControls() || context.levelSelectControls()
				|| context == TouchControlContext.MENU || context == TouchControlContext.SOUND_TEST) {
			touchPointer.touch(inputHandler, pointer, action, x, y,
					size.height() * layout.scale() / windowHeight,
					() -> tapTouchPicture(context, x, y));
		}
		return false;
	}

	private boolean tapTouchPicture(TouchControlContext context, double x, double y) {
		if (context == TouchControlContext.TITLE || context == TouchControlContext.TITLE_PAD) {
			touchControls.tapStart();
			touchPulse();
			return true;
		}
		int width = (int) projectionWidth;
		int[] point = com.openggf.graphics.LogicalMouse.map(window, graphicsManager, x, y, width, (int) realHeight);
		if (point == null || point[2] == 0) return false;
		if (context != TouchControlContext.ENGINE) {
			var result = gameLoop.touchMenus.tapNativeChoice(point[0], point[1]);
			// A direct row tap still selects first. Elsewhere the picture acts as Start.
			if (context.titleControls() && result == NativeTouchMenu.Tap.IGNORED) {
				result = NativeTouchMenu.Tap.CONFIRM_WITH_START;
			}
			if (result == NativeTouchMenu.Tap.CONFIRM_WITH_START) touchControls.tapStart();
			if (result == NativeTouchMenu.Tap.CONFIRMED || result == NativeTouchMenu.Tap.CONFIRM_WITH_START) {
				touchPulse();
			}
			return result != NativeTouchMenu.Tap.IGNORED;
		}
		return touchFooter.tap(inputHandler, width, point[0], point[1]);
	}

	private void handleTouchBack() {
		var context = syncTouchContext();
		if (context.secondary != TouchControlContext.Action.NONE) {
			dispatchTouchCommand(context);
		} else if (context == TouchControlContext.ENGINE) {
			InputHandlerInternalAccess.backPointerPress(inputHandler);
		} else if ((context == TouchControlContext.TRANSITION || context == TouchControlContext.DEBUG_ENTRY)
				&& GameLoopPauseInput.userPauseAllowed(getCurrentGameMode())) {
			openTouchPause();
		} else {
			gameLoop.touchMenus.backFromTouchScreen();
		}
	}

	private void dispatchTouchCommand(TouchControlContext context) {
		switch (context.secondary) {
			case PAUSE -> {
				if (masterTitleScreen != null && masterTitleScreen.playingIsolatedSession())
					InputHandlerInternalAccess.backPointerPress(inputHandler);
				else openTouchPause();
			}
			case BACK -> gameLoop.touchMenus.backFromTouchScreen();
			case SKIP -> {
				touchControls.noteTouch();
				gameLoop.touchMenus.skipTouchSequence(touchControls::tapStart);
			}
			default -> { }
		}
	}

	private void openTouchPause() {
		if (gameLoop.resolveFadeManager().isActive()) return;
		if (!gameLoop.isUserPaused()) gameLoop.toggleUserPause();
		touchPause = new TouchPauseMenu(() -> {
			var setting = specialStageDisplay();
			return setting == null ? null : DisplayHotkeyToasts.format(
					new com.openggf.graphics.DisplayHotkeyNotice.SpecialStage(configService.getString(setting)));
		});
		syncTouchContext();
	}

	private void updateTouchPause() {
		if (touchPauseSettings != null) {
			touchPauseSettings.update(inputHandler);
			if (touchPauseSettings.consumeApplied()) cancelTouch();
			if (touchPauseSettings.consumeCloseRequested()) {
				touchPauseSettings = null;
				syncSafeMenuViewport();
			}
			return;
		}
		boolean preserveVisit = gameLoop.touchMenus.canPreservePausedVisit();
		var action = touchPause.update(inputHandler, (int) projectionWidth, preserveVisit);
		switch (action) {
			case NONE -> { }
			case DISPLAY -> {
				touchPulse();
				specialStageDisplayController.next(specialStageDisplay());
			}
			case SHARE -> {
				var host = PerformanceReport.host();
				if (host != null) host.shareReport();
			}
			case SETTINGS -> {
				touchPulse();
				touchPauseSettings = new EngineSettingsScreen(configService, menuOverlayTextRenderer.font(),
						EngineSettingsScreen.Scope.MAIN, modSettingsHost());
				// Touch resume continues the existing frame loop without reapplying the hub launch profile.
				touchPauseSettings.setPausedGame(key -> SettingTiming.of(key) == SettingTiming.NOW
						|| key == SonicConfiguration.LIVE_REWIND_ENABLED);
				syncSafeMenuViewport();
			}
			case LEAVE, RESUME -> {
				touchPulse();
				touchPause = null;
				if (gameLoop.isUserPaused()) gameLoop.toggleUserPause();
				syncTouchContext();
				if (action == TouchPauseMenu.Action.LEAVE) gameLoop.touchMenus.leavePause(preserveVisit);
			}
		}
	}

	private void resetTouchMenuContacts() {
		touchSecondaryContact = null;
		touchPointer.cancel();
		touchFooter.clear();
	}

	private void cancelTouch() {
		resetTouchMenuContacts();
		if (touchControls != null) touchControls.cancel();
		var editor = touchEditor();
		if (editor != null) editor.cancelContacts();
	}

	private boolean hostSuspended() { return applicationPaused || !surfaceAvailable || contextLost; }

	private void handleHostLifecycle(HostWindow.Lifecycle event) {
		boolean wasSuspended = hostSuspended();
		switch (event) {
			case PAUSE -> applicationPaused = true;
			case RESUME -> applicationPaused = false;
			case SURFACE_LOST -> surfaceAvailable = false;
			case SURFACE_REGAINED -> {
				surfaceAvailable = true;
				requestedFrameRate = 0;
				if (!contextLost) {
					var size = window.framebufferSize();
					windowWidth = size.width();
					windowHeight = size.height();
					if (windowWidth > 0 && windowHeight > 0 && graphicsManager.isGlInitialized()) {
						reshape(windowWidth, windowHeight);
					}
				}
			}
			case CONTEXT_LOST -> {
				PerformanceReport.contextLost();
				contextLost = true;
				LOGGER.warning("Graphics context lost. The engine must restart to rebuild its graphics resources.");
			}
		}
		boolean suspending = event == HostWindow.Lifecycle.PAUSE || !wasSuspended && hostSuspended();
		if (suspending) {
			cancelTouch();
			suspendIsolatedGame();
			if (liveFrames != null) liveFrames.suspendOutput();
			if (inputHandler != null) inputHandler.clearKeyState();
			if (textInputWindow != null) textInputWindow.focus(false);
			gameLoop.modSceneHost.windowFocusChanged(false);
			boolean party = com.openggf.control.CoopLocalInput.windowActive(inputHandler, false);
			if (!party) gameLoop.pause();
			audioManager.pause();
			if (!party && GameLoopPauseInput.userPauseAllowed(getCurrentGameMode())) {
				if (event == HostWindow.Lifecycle.PAUSE && touchControls != null && touchPause == null
						&& !gameLoop.resolveFadeManager().isActive()) {
					openTouchPause();
				} else if (!gameLoop.isUserPaused()) {
					gameLoop.toggleUserPause();
				}
			}
		}
		if (suspending || event == HostWindow.Lifecycle.CONTEXT_LOST) {
			com.openggf.game.save.SessionSaveRequests.flushPendingSaves();
		}
		if (wasSuspended && !hostSuspended()) {
			if (inputHandler != null) inputHandler.clearKeyState();
			if (textInputWindow != null) textInputWindow.focus(window.focused());
			gameLoop.modSceneHost.windowFocusChanged(window.focused());
			if (com.openggf.control.CoopLocalInput.windowActive(inputHandler, window.focused() && !window.iconified())) return;
			paused = !window.focused() || window.iconified();
			if (!paused) {
				gameLoop.resume();
				if (!gameLoop.isPaused()) audioManager.resume();
			}
		}
	}

	private void installEditorTextInputCallback() {
        textInputWindow = new com.openggf.control.WindowTextInput(inputHandler,
                new com.openggf.control.WindowTextInput.Filters() {
                    public boolean key(int key, int action, int mods) {
                        return editorChrome == null || editorChrome.key(key, action, mods);
                    }
                    public boolean character(int codepoint) {
                        return editorChrome == null || editorChrome.character(codepoint);
                    }
                    public boolean preedit(com.openggf.platform.text.Composition composition) {
                        return editorChrome == null || editorChrome.preedit(composition);
                    }
                });
        textInputWindow.attach(window.textInput(() -> new HostWindow.TextViewport(
                viewportX, viewportY, viewportWidth, viewportHeight, (int) projectionWidth, (int) realHeight)));
    }

	/**
	 * Initializes the ordinary configured startup graph without creating a
	 * window, GL context, or audio device. The caller owns both supplied
	 * instances; this seam only installs them and executes the same startup
	 * branch used by {@link #init()}. The configured session remains owned by
	 * the caller if startup throws, so {@link #closeConfiguredHeadlessSession()}
	 * must run from the caller's cleanup scope.
	 */
	public void initializeConfiguredHeadlessSession(
			InputHandler input, com.openggf.audio.AudioBackend backend) {
		Objects.requireNonNull(input, "input");
		Objects.requireNonNull(backend, "backend");
		if (configuredHeadlessSession) {
			throw new IllegalStateException(
					"a configured headless session is already active");
		}
		setInputHandler(input);
		audioManager.setBackend(backend);
		if (!audioManager.hasInstalledBackend(backend)) {
			setInputHandler(null);
			throw new IllegalStateException(
					"the supplied headless audio backend was not installed");
		}
		audioBackendInitialized = true;
		configuredHeadlessBackend = backend;
		configuredHeadlessSession = true;
		initializeConfiguredStartup();
	}

	/** Idempotent no-platform teardown for {@link #initializeConfiguredHeadlessSession}. */
	public void closeConfiguredHeadlessSession() {
		if (!configuredHeadlessSession) {
			return;
		}
		Throwable failure = cleanupConfiguredHeadlessResources();
		failure = releaseConfiguredHeadlessInput(failure);
		if (failure != null) {
			rethrowConfiguredHeadlessCleanupFailure(failure);
		}
		audioBackendInitialized = false;
		configuredHeadlessSession = false;
		configuredHeadlessBackend = null;
	}

	private Throwable cleanupConfiguredHeadlessResources() {
		Throwable failure = null;
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, screenshotWriter::close);
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, liveCaptureController::close);
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, gameLoop::closeUserRecordingPlayback);
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, com.openggf.game.save.SessionSaveRequests::flushPendingSaves);
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, () -> AudioManagerInternalAccess.takePresentationBack(audioManager));
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, SessionManager::clear);
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, hostedMediaLaunch::close);
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, audioManager::clearDonorAudio);
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, crossGameFeatureProvider::resetState);
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, gameLoop::closePresence);
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, audioManager::resetState);
		failure = appendConfiguredHeadlessCleanupFailure(
				failure, audioManager::destroy);
		return failure;
	}

	private Throwable releaseConfiguredHeadlessInput(Throwable failure) {
		InputHandler installedInput = inputHandler;
		if (installedInput != null) {
			failure = appendConfiguredHeadlessCleanupFailure(
					failure, installedInput::clearLogicalOverride);
		}
		return appendConfiguredHeadlessCleanupFailure(
				failure, () -> setInputHandler(null));
	}

	private static Throwable appendConfiguredHeadlessCleanupFailure(
			Throwable aggregate, Runnable cleanup) {
		try {
			cleanup.run();
		} catch (RuntimeException | Error failure) {
			if (aggregate == null) {
				return failure;
			}
			aggregate.addSuppressed(failure);
		}
		return aggregate;
	}

	private static void rethrowConfiguredHeadlessCleanupFailure(
			Throwable failure) {
		if (failure instanceof RuntimeException runtimeFailure) {
			throw runtimeFailure;
		}
		throw (Error) failure;
	}

	static ConfiguredStartupBranch resolveConfiguredStartupBranch(
			SonicConfigurationService configuration) {
		Objects.requireNonNull(configuration, "configuration");
		if (configuration.getBoolean(
				SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP)) {
			return ConfiguredStartupBranch.LEGAL_DISCLAIMER;
		}
		if (configuration.getBoolean(
				SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP)) {
			return ConfiguredStartupBranch.MASTER_TITLE;
		}
		return ConfiguredStartupBranch.GAME;
	}

	private void initializeConfiguredStartup() {
		com.openggf.game.UiLanguageSettings.activateSaved(configService);
		switch (resolveConfiguredStartupBranch(configService)) {
			case LEGAL_DISCLAIMER -> {
				legalDisclaimerScreen = new LegalDisclaimerScreen(
						graphicsManager.getFadeManager(), configService);
				legalDisclaimerScreen.initialize();
				gameLoop.setGameMode(GameMode.LEGAL_DISCLAIMER);
			}
			case MASTER_TITLE, GAME -> proceedToMasterTitleOrGame(false);
		}
	}

	private void refreshDisplayPalettes() {
		LevelManager activeLevelManager = GameServices.levelOrNull();
		if (activeLevelManager != null) {
			activeLevelManager.reloadLevelPalettes();
		}
	}

	private void initializePresentationGraphics() throws IOException {
		graphicsManager.init(RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
		com.openggf.graphics.SpriteSatInternalAccess.allowDefaultStencilReuse(graphicsManager);
		com.openggf.graphics.GraphicsProjectionAccess.install(graphicsManager, this);
		displayInterpolationController = new com.openggf.graphics.DisplayInterpolationController(configService);
		specialStageDisplayController = new com.openggf.graphics.SpecialStageDisplayController(configService);
		displayColorProfileController = DisplayColorProfileController.fromConfig(
				configService,
				graphicsManager,
				this::refreshDisplayPalettes);
		initializeDisplayShaders();
	}

	private void initializeDisplayShaders() {
		DisplayShaderLibrary library = scanDisplayShaderLibrary();
		DisplayShaderSelectionModel selectionModel = new DisplayShaderSelectionModel(library);
		DisplayShaderPresetLoader loader = new DisplayShaderPresetLoader();
		ShaderPhase defaultPhase = parseDisplayShaderDefaultPhase();
		displayShaderPickerController = new DisplayShaderPickerController(
				selectionModel,
				configService.getInt(SonicConfiguration.DISPLAY_SHADER_PICKER_KEY));
		displayShaderController = new DisplayShaderController(
				library,
				configService.getString(SonicConfiguration.DISPLAY_SHADER_SELECTION),
				configService.getInt(SonicConfiguration.DISPLAY_SHADER_NEXT_KEY),
				configService.getInt(SonicConfiguration.DISPLAY_SHADER_PREVIOUS_KEY),
				this::persistDisplayShaderSelection,
				ref -> activateDisplayShader(ref, loader, defaultPhase));
		displayShaderController.applySavedSelectionSilently();

		// A launch profile may enable live rewind after graphics have initialized.
		// Prewarm from the presentation preference alone so that session override
		// still has an effect when the global live-rewind default is disabled.
		if (configService.getBoolean(SonicConfiguration.LIVE_REWIND_VHS_EFFECT)) {
			rewindVhsEffectPass = new RewindVhsEffectPass();
			rewindVhsEffectPass.prewarm(
					configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS),
					configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS),
					Math.max(1, viewportWidth),
					Math.max(1, viewportHeight));
		}
	}

	private void reloadDisplayShaderLibrary() {
		DisplayShaderLibrary library = scanDisplayShaderLibrary();
		DisplayShaderSelectionModel selectionModel = new DisplayShaderSelectionModel(library);
		String savedSelection = configService.getString(SonicConfiguration.DISPLAY_SHADER_SELECTION);
		if (displayShaderController != null) {
			displayShaderController.replaceLibrary(library, savedSelection);
		}
		if (displayShaderPickerController != null) {
			DisplayShaderPresetRef currentRef = displayShaderController != null
					? displayShaderController.currentRef()
					: DisplayShaderPresetRef.OFF;
			displayShaderPickerController.replaceSelectionModel(selectionModel, currentRef);
		}
	}

	private DisplayShaderLibrary scanDisplayShaderLibrary() {
		String root = configService.getString(SonicConfiguration.DISPLAY_SHADER_LIBRARY_ROOT);
		try {
			return DisplayShaderLibrary.scan(PlatformRuntime.storage().runtimePath(root));
		} catch (RuntimeException e) {
			LOGGER.warning("Display shader library root is invalid: " + root);
			return DisplayShaderLibrary.scan(null);
		}
	}

	private ShaderPhase parseDisplayShaderDefaultPhase() {
		String raw = configService.getString(SonicConfiguration.DISPLAY_SHADER_DEFAULT_PHASE);
		try {
			return ShaderPhase.valueOf(raw.trim().toUpperCase(Locale.ROOT));
		} catch (RuntimeException e) {
			LOGGER.warning("Invalid display shader default phase '" + raw + "', using PRESENTATION");
			return ShaderPhase.PRESENTATION;
		}
	}

	private boolean activateDisplayShader(
			DisplayShaderPresetRef ref,
			DisplayShaderPresetLoader loader,
			ShaderPhase defaultPhase) {
		DisplayShaderPipeline pipeline = graphicsManager.getDisplayShaderPipeline();
		if (pipeline == null) {
			return ref != null && ref.kind() == DisplayShaderPresetRef.Kind.OFF;
		}
		if (ref == null || ref.kind() == DisplayShaderPresetRef.Kind.OFF) {
			return pipeline.activate(null);
		}
		try {
			return pipeline.activate(loader.load(ref, defaultPhase));
		} catch (Exception e) {
			LOGGER.log(java.util.logging.Level.WARNING, "Display shader failed to load: " + ref.label(), e);
			return false;
		}
	}

	private void persistDisplayShaderSelection(String selection) {
		configService.setConfigValue(SonicConfiguration.DISPLAY_SHADER_SELECTION, selection);
		configService.saveConfig();
	}

	private void startDisplayShaderPackDownload() {
		if (!PlatformRuntime.capabilities().shaderDownloads()) return;
		if (displayShaderPackDownloadInProgress) {
			displayShaderPackStatus = com.openggf.i18n.UiMessages.text("menu.shader_pack.already_downloading");
			return;
		}

		final Path shaderRoot;
		try {
			shaderRoot = PlatformRuntime.storage().runtimePath(configService.getString(SonicConfiguration.DISPLAY_SHADER_LIBRARY_ROOT));
		} catch (RuntimeException e) {
			displayShaderPackStatus = com.openggf.i18n.UiMessages.text("menu.shader_pack.invalid_root");
			return;
		}

		displayShaderPackDownloadInProgress = true;
		displayShaderPackStatus = com.openggf.i18n.UiMessages.text("menu.shader_pack.checking");
		Thread downloaderThread = new Thread(() -> {
			try {
				RetroArchGlslShaderPackDownloader.InstallResult result =
						new RetroArchGlslShaderPackDownloader().downloadIfNewer(
								shaderRoot,
								this::updateDisplayShaderPackProgress);
				displayShaderPackStatus = result.downloaded()
						? com.openggf.i18n.UiMessages.text("menu.shader_pack.installed")
						: com.openggf.i18n.UiMessages.text("menu.shader_pack.up_to_date");
				displayShaderPackRescanRequested = true;
			} catch (RetroArchGlslShaderPackDownloader.ShaderPackDownloadException e) {
				displayShaderPackStatus = com.openggf.i18n.UiMessages.text("menu.shader_pack.failed", Map.of("reason", String.valueOf(e.reason())));
				LOGGER.log(java.util.logging.Level.WARNING, "Libretro GLSL shader pack download failed", e);
			} catch (LinkageError e) {
				displayShaderPackStatus = "Libretro GLSL: downloader unavailable";
				LOGGER.log(java.util.logging.Level.WARNING, "Libretro GLSL shader pack downloader unavailable", e);
			} finally {
				displayShaderPackDownloadInProgress = false;
			}
		}, "OpenGGF-libretro-glsl-download");
		downloaderThread.setDaemon(true);
		downloaderThread.start();
	}

	private void updateDisplayShaderPackProgress(
			RetroArchGlslShaderPackDownloader.Stage stage,
			long completed,
			long total,
			String detail) {
		displayShaderPackStatus = switch (stage) {
			case CHECKING -> com.openggf.i18n.UiMessages.text("menu.shader_pack.checking");
			case DOWNLOADING -> total > 0
					? com.openggf.i18n.UiMessages.text("menu.shader_pack.downloading_percent", Map.of("percent", Math.min(100, (completed * 100 / total))))
					: com.openggf.i18n.UiMessages.text("menu.shader_pack.downloading");
			case EXTRACTING -> com.openggf.i18n.UiMessages.text("menu.shader_pack.extracting", Map.of("count", completed));
			// The downloader's completion detail is an exact path or state token.
			case COMPLETE -> detail == null || detail.isBlank()
					? com.openggf.i18n.UiMessages.text("menu.shader_pack.complete")
					: com.openggf.i18n.UiMessages.text("menu.shader_pack.complete_detail", Map.of("detail", detail));
		};
	}

	private void processDisplayShaderPackRescan() {
		if (!displayShaderPackRescanRequested || displayShaderPackDownloadInProgress) {
			return;
		}
		displayShaderPackRescanRequested = false;
		reloadDisplayShaderLibrary();
	}

	void refreshLaunchSessionCachedConfig() {
		debugViewEnabled = configService.getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED);
	}

	ResolvedDisplayDimensions readResolvedDisplayDimensionsForLaunch() {
		return new ResolvedDisplayDimensions(
				configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS),
				configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS),
				configService.getInt(SonicConfiguration.SCREEN_WIDTH),
				configService.getInt(SonicConfiguration.SCREEN_HEIGHT));
	}

	/**
	 * Pins the aspect a resolved module requires as a session override. Returning to
	 * the master title clears session overrides, restoring the player's aspect and draw mode.
	 * {@code resolveDisplayAspect} still forces native 4:3 in trace test mode.
	 */
	void applyRequiredDisplayAspect(GameModule module) {
		// A module that drives its acts from their first controllable row skips scripted intros.
		if (module.requiresSkippedActIntros()
				&& !configService.getBoolean(SonicConfiguration.S3K_SKIP_INTROS)) {
			configService.setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, true);
		}
		String required = module.requiredDisplayAspect();
		if (required == null) {
			return;
		}
		WidescreenAspect aspect = WidescreenAspect.parse(required);
		// Native drawing adds scenery at the sides but keeps a 320-pixel camera.
		// A module that requests a wider playfield also needs that space for its UI.
		boolean widenCamera = aspect != WidescreenAspect.NATIVE_4_3
				&& WidescreenDrawMode.parse(configService.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE))
						== WidescreenDrawMode.NATIVE;
		if (!widenCamera && aspect.name().equals(configService.getString(SonicConfiguration.DISPLAY_ASPECT))) {
			return;
		}
		configService.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
		if (widenCamera) {
			configService.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, WidescreenDrawMode.EDGE.name());
		}
		configService.resolveDisplayAspect();
		applyResolvedDisplayDimensions();
	}

	private boolean fillsScreen() {
		return WidescreenAspect.FILL_SCREEN.name().equalsIgnoreCase(configService.getString(SonicConfiguration.DISPLAY_ASPECT));
	}

	void applyResolvedDisplayDimensions() {
		ResolvedDisplayDimensions resolved = readResolvedDisplayDimensionsForLaunch();
		realWidth = resolved.pixelWidth();
		realHeight = resolved.pixelHeight();
		projectionWidth = realWidth;
		graphicsManager.setProjectionWidth((int) projectionWidth);
		graphicsManager.applyResolvedDisplayWidth((int) projectionWidth);
        var camera = GameServices.cameraOrNull();
        if (camera != null) camera.refreshViewportDimensions(configService);
        var level = GameServices.levelOrNull();
        if (level != null) com.openggf.level.LevelDisplayWidth.refresh(level);

		if (window != null && surfaceAvailable && !contextLost) {
			DisplayWindowFit.apply(window, window.windowed()
					&& configService.getBoolean(SonicConfiguration.DISPLAY_WINDOW_AUTOSIZE)
					&& !fillsScreen(),
					(int) realWidth, (int) realHeight);
			FramebufferDimensions framebuffer = readCurrentFramebufferDimensions();
			windowWidth = framebuffer.width();
			windowHeight = framebuffer.height();
			reshape(framebuffer.width(), framebuffer.height());
		}
	}

	private FramebufferDimensions readCurrentFramebufferDimensions() {
		var framebuffer = window.framebufferSize();
		return resolveFramebufferDimensionsAfterWindowResize(
				windowWidth, windowHeight, framebuffer.width(), framebuffer.height());
	}

	static FramebufferDimensions resolveFramebufferDimensionsAfterWindowResize(
			int requestedWindowWidth, int requestedWindowHeight, int framebufferWidth, int framebufferHeight) {
		if (framebufferWidth > 0 && framebufferHeight > 0) {
			return new FramebufferDimensions(framebufferWidth, framebufferHeight);
		}
		return new FramebufferDimensions(requestedWindowWidth, requestedWindowHeight);
	}

	void rollbackLaunchSessionCachedConfig() {
		refreshLaunchSessionCachedConfig();
		applyResolvedDisplayDimensions();
	}

	/**
	 * The screen shown while a player's launch checks hosted media. It presents between frames, so it
	 * draws only while the window has a surface and a live context; the host keeps a withdrawn
	 * surface valid until the next poll releases it.
	 */
	private MediaCheckPresentation mediaCheckPresentation() {
		return new MediaCheckPresentation(System::nanoTime, (name, fraction) -> {
			if (window == null || !surfaceAvailable || contextLost || !graphicsManager.isGlInitialized()) return;
			mediaCheckRenderer.paint(new MediaCheckRenderer.Frame(0, windowWidth, windowHeight, viewportX, viewportY,
					viewportWidth, viewportHeight, (int) projectionWidth, (int) realHeight), name, fraction);
			window.swapBuffers();
		});
	}

	/**
	 * Phase 2 initialization: loads ROM, creates sprites, initializes audio, loads level.
	 * Called either directly from init() (no master title screen) or from
	 * exitMasterTitleScreen() after game selection.
	 */
	public void initializeGame() {
		initializeGame(null);
	}

	/**
	 * The one way to start a game: with the levels of the mod {@code levelMod}, or in the configured
	 * startup mode when that is {@code null}.
	 */
	void initializeGame(String levelMod) {
		initializeGame(levelMod, null);
	}

	void initializeGame(String levelMod, com.openggf.game.coop.CoopSession local) {
		initializeGame(levelMod, local, null, LocalParty.EMPTY);
	}

	private void initializeGame(String levelMod, com.openggf.game.coop.CoopSession local,
			com.openggf.game.workshop.WorkshopSolo solo, LocalParty party) {
		boolean previousLaunch = gameplayLaunchInProgress;
		gameplayLaunchInProgress = true;
		var previousWorld = SessionManager.getCurrentWorldSession();
		try {
			restoreGameplayProjectionWidth();
			initializeGameBody(levelMod, local, solo, party);
		} catch (RuntimeException | Error failure) {
			var opened = SessionManager.getCurrentWorldSession();
			if (opened != previousWorld && com.openggf.game.coop.CoopRoster.from(opened) != null) {
				appendConfiguredHeadlessCleanupFailure(failure, SessionManager::clear);
			}
			throw failure;
		} finally {
			gameplayLaunchInProgress = previousLaunch;
		}
	}

	private void initializeGameBody(String levelMod, com.openggf.game.coop.CoopSession local,
			com.openggf.game.workshop.WorkshopSolo solo, LocalParty party) {
		GameModule rootModule;
		GameDataSource dataSource;
		String gameCode = configService.getString(SonicConfiguration.DEFAULT_ROM);
		var hostedGame = com.openggf.game.launch.HostedMediaLaunch.hostedGame(gameCode);
		boolean readTeam = local == null && solo == null && levelMod == null && playingCard == null
				&& !(PlatformRuntime.host() instanceof WorkerHost) && ModSubsystem.current().developmentBaseGame().isEmpty();
		var coop = local;
		if (hostedGame.isPresent()) {
			// Opening the durable host can initialize a slot before campaign policy is installed.
			if (readTeam) coop = com.openggf.game.coop.CoopSession.requested(hostedGame.get(), configService);
			try (var check = mediaCheckPresentation()) {
				var opened = coop == null
						? hostedMediaLaunch.open(hostedGame.get(), configService, com.openggf.game.save.SavePaths.root(), check)
						: hostedMediaLaunch.openSession(hostedGame.get(), configService, check);
				rootModule = opened.module();
				dataSource = opened.source();
			} catch (IOException e) {
				showStartupRomError(e.getMessage(), e.getMessage());
				return;
			}
		} else try {
			Rom rom = romManager.getRom();
			var detectedModule = romDetectionService.detectAndCreateModule(rom);
			if (detectedModule.isEmpty()) {
				showStartupRomError("ROM not recognized or corrupt. OpenGGF requires a supported Sonic 1, Sonic 2, or Sonic 3&K ROM.");
				return;
			}
			rootModule = detectedModule.orElseThrow();
			if (readTeam) coop = com.openggf.game.coop.CoopSession.requested(rootModule.getGameId(), configService);
			dataSource = StockGameDataSources.pinned(rom, rootModule);
		} catch (IOException e) {
			showStartupRomError("Failed to load ROM during game initialization: " + e.getMessage());
			return;
		}
		if (local != null && local.game() != rootModule.getGameId()) {
			throw new IllegalStateException("Co-op campaign does not match selected game");
		}
		if (coop != null && local == null) coop.apply(configService);
		GameModule module = resolveInitialModuleForLaunch(rootModule);
		if (module == null) {
			return;
		}
		EditorProjectRuntimeModule project = null;
		if (coop != null && coop.start().contentDigest() != null) {
			project = preparePartyLevel(party, coop, module, dataSource);
			if (project == null) return;
			module = project;
		}
		if (coop != null) module = com.openggf.game.workshop.WorkshopLaunch.present(coop, coop.decorate(module), party.names());
		else if (solo != null) module = solo.decorate(module);
		if (levelMod != null && SharedLevelLauncher.firstZone(module, levelMod).isEmpty()) {
			showSharedLevelLaunchError(gameCode, levelMod);
			return;
		}
		applyRequiredDisplayAspect(module);
		if (!preparePresentationForLaunch(module)) {
			return;
		}
		GameplayModeContext gameplayMode = SessionManager.openGameplaySession(
				rootModule, module, dataSource, null);
		try {
			initializeGameplayRuntime(gameplayMode, true);
		} catch (TeamUnavailable unavailable) {
			showTeamUnavailable(unavailable);
			return;
		}
		boolean generationRan = coop == null && solo == null && maybeGenerateDonatedDataSelectImagesBeforeStartupMode(module);
		if (generationRan) {
			// Preview capture loaded full levels into the LevelManager and
			// GraphicsManager, corrupting the pattern atlas, palette textures,
			// DPLC banks, sprite art, and other GPU/manager state.
			// Reset GPU state (pattern atlas + palette textures) and rebuild
			// the gameplay mode so everything starts from a clean slate.
			graphicsManager.resetPatternAndPaletteState();
			gameplayMode = SessionManager.openGameplaySession(
					rootModule, module, dataSource, null);
			initializeGameplayRuntime(gameplayMode, false);
		} else {
			graphicsManager.runPendingRenderThreadTasks();
		}
		try {
			if (project != null) CoopProjectRun.start(gameLoop, gameplayMode, project, coop);
			else if (coop != null) gameLoop.startLevelDirectly(coop.start().zone(), coop.start().act());
			else if (solo != null) gameLoop.startLevelDirectly(0, 0);
			else if (levelMod != null) startOwnLevels(levelMod, gameCode, dataSource);
			else enterConfiguredStartupMode(dataSource);
		} catch (com.openggf.level.TeamArtCapacityRejection rejected) {
			showTeamArtCapacityError(rejected);
		}
	}

	private EditorProjectRuntimeModule preparePartyLevel(LocalParty party, com.openggf.game.coop.CoopSession coop,
			GameModule module, GameDataSource source) {
		try {
			// Native project validation needs the verified media before the first level load.
			if (com.openggf.game.internal.HostedGameMedia.of(module) != null) module.createGame(source);
			return com.openggf.editor.project.CoopProjects.prepare(party, coop, module);
		} catch (IOException | IllegalArgumentException | com.openggf.game.modzone.ModZoneRegistrationException invalid) {
			LOGGER.log(java.util.logging.Level.WARNING, "Cannot open the selected project", invalid);
			gameLoop.returnToMasterTitle();
			masterTitleScreen.returnToCoop(coop.game(), com.openggf.i18n.UiMessages.text("coop.project.load"));
			return null;
		}
	}

	/** Detection-free boot for one effective standalone descriptor. */
	void initializeStandaloneGame(com.openggf.mods.ModDescriptor descriptor) {
		launchStandaloneGame(descriptor, com.openggf.game.MasterTitleEntry.Action.NEW_GAME);
	}

	private void launchStandaloneGame(com.openggf.mods.ModDescriptor descriptor,
			com.openggf.game.MasterTitleEntry.Action action) {
		boolean previousLaunch = gameplayLaunchInProgress;
		gameplayLaunchInProgress = true;
		try {
			restoreGameplayProjectionWidth();
			initializeStandaloneGame(descriptor, action);
		} finally {
			gameplayLaunchInProgress = previousLaunch;
		}
	}

	void initializeStandaloneGame(com.openggf.mods.ModDescriptor descriptor,
			com.openggf.game.MasterTitleEntry.Action action) {
		Objects.requireNonNull(descriptor, "descriptor");
		Objects.requireNonNull(action, "action");
		try {
			StandaloneSessionLaunch launch = openStandaloneSession(descriptor, action);
			GameplayModeContext gameplay = launch.gameplay();
			GameModule module = gameplay.getWorldSession().getGameModule();
			pinStandaloneTeam(launch.team());
			if (!preparePresentationForLaunch(module, descriptor.manifest().id())) return;
			initializeGameplayRuntime(gameplay, true);
			loadLevelFromDataSelect(launch.zone(), launch.act());
			restoreGameplayModeFromDataSelectPayload(gameplay, launch.payload());
			gameLoop.setGameMode(GameMode.LEVEL);
			if (action == com.openggf.game.MasterTitleEntry.Action.NEW_GAME) {
				gameLoop.requestSaveForCurrentSession(com.openggf.game.save.SaveReason.NEW_SLOT_START);
			}
		} catch (com.openggf.level.TeamArtCapacityRejection rejected) {
			showTeamArtCapacityError(rejected);
		} catch (com.openggf.mods.code.ModFaultBoundary.CallbackAborted aborted) {
			LOGGER.log(java.util.logging.Level.SEVERE,
					"Standalone mod callback aborted launch", aborted);
			showStandaloneLaunchError(descriptor.manifest().id());
		} catch (IOException | RuntimeException failure) {
			LOGGER.log(java.util.logging.Level.SEVERE, "Standalone mod launch failed", failure);
			showStandaloneLaunchError(descriptor.manifest().id());
		}
	}

	/** Package-visible no-render standalone session seam for headless integration tests. */
	GameplayModeContext openStandaloneSession(com.openggf.mods.ModDescriptor descriptor)
			throws IOException {
		StandalonePrepared prepared = prepareStandalone(descriptor);
		return com.openggf.tools.HeadlessGameBoot.openStandaloneSessionForBoot(
				EngineServices.current(), prepared.module(), prepared.source());
	}

	private StandaloneSessionLaunch openStandaloneSession(
			com.openggf.mods.ModDescriptor descriptor,
			com.openggf.game.MasterTitleEntry.Action action) throws IOException {
		StandalonePrepared prepared = prepareStandalone(descriptor);
		GameModule module = prepared.module();
		SelectedTeam fallback = new SelectedTeam(
				standaloneDefaultCharacter(module.getPlayableCharacterRegistry()).persisted(), List.of());
		Map<String, Object> payload = action == com.openggf.game.MasterTitleEntry.Action.CONTINUE
				? requireStandaloneSlotPayload(module) : null;
		StandaloneSavePayload parsed = payload == null ? null : parseStandalonePayload(payload);
		SelectedTeam team = parsed == null ? fallback : parsed.team();
		validateStandaloneTeam(module, team);
		int zone = parsed == null ? 0 : parsed.zone();
		int act = parsed == null ? 0 : parsed.act();
		validateStandaloneLocation(module, zone, act);
		var saveContext = com.openggf.game.save.SaveSessionContext.forSlot(
				module.getGameCode(), 1, team, zone, act);
		GameplayModeContext gameplay = com.openggf.tools.HeadlessGameBoot.openStandaloneSessionForBoot(
				EngineServices.current(), module, prepared.source(), saveContext);
		return new StandaloneSessionLaunch(gameplay, team, zone, act, payload);
	}

	private StandalonePrepared prepareStandalone(com.openggf.mods.ModDescriptor descriptor)
			throws IOException {
		Objects.requireNonNull(descriptor, "descriptor");
		if (descriptor.manifest().type() != com.openggf.mods.ModType.STANDALONE) {
			throw new IllegalArgumentException("Descriptor is not standalone");
		}
		String owner = descriptor.manifest().id();
		com.openggf.mods.ModDescriptor retained = modRuntime.standaloneDescriptor(owner);
		if (!retained.sha256().equals(descriptor.sha256())
				|| !retained.manifest().equals(descriptor.manifest())) {
			throw new IllegalArgumentException("Standalone descriptor does not match runtime snapshot");
		}
		GameModule module = modRuntime.prepareStandaloneModule(owner).orElseThrow(() ->
				new com.openggf.mods.code.ModRegistrationException(owner,
						"Standalone registration did not publish a module"));
		ModSubsystem.current().recordRegistrationFailures(modRuntime.registrationFailures());
		GameDataSource source = new ModAssetDataSource(
				owner, modRuntime.standaloneAssetSnapshot(owner));
		return new StandalonePrepared(module, source);
	}

	private void pinStandaloneTeam(SelectedTeam team) {
		configService.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, team.mainCharacter());
		configService.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE,
				String.join(",", team.sidekicks()));
	}

	private Map<String, Object> requireStandaloneSlotPayload(GameModule module) throws IOException {
		com.openggf.game.save.SessionSaveRequests.flushPendingSaves();
		SaveSlotSummary summary = new SaveManager(com.openggf.game.save.SavePaths.root())
				.readSlotSummary(module.getGameCode(), 1);
		if (!summary.isLoadable()) throw new IOException("Standalone Continue slot is unavailable");
		Map<String, Object> payload = summary.payload();
		parseStandalonePayload(payload);
		return payload;
	}

	private static void validateStandaloneTeam(GameModule module, SelectedTeam team) throws IOException {
		var definitions = module.getPlayableCharacterRegistry().definitions();
		boolean mainKnown = definitions.keySet().stream()
				.anyMatch(key -> key.persisted().equals(team.mainCharacter()));
		boolean sidekicksKnown = team.sidekicks().stream().allMatch(value -> definitions.keySet().stream()
				.anyMatch(key -> key.persisted().equals(value)));
		if (!mainKnown || !sidekicksKnown) throw new IOException("Standalone Continue slot names unknown characters");
	}

	private static void validateStandaloneLocation(GameModule module, int zone, int act) throws IOException {
		if (zone < 0 || zone >= module.getZoneRegistry().getZoneCount()
				|| act < 0 || act >= module.getZoneRegistry().getActCount(zone)) {
			throw new IOException("Standalone Continue slot names an unknown zone/act");
		}
	}

	private record StandalonePrepared(GameModule module, GameDataSource source) { }
	private record StandaloneSessionLaunch(GameplayModeContext gameplay, SelectedTeam team,
			int zone, int act, Map<String, Object> payload) { }
	private record StandaloneSavePayload(SelectedTeam team, int zone, int act) { }

	private static StandaloneSavePayload parseStandalonePayload(Map<String, Object> payload)
			throws IOException {
		if (!(payload.get("mainCharacter") instanceof String main) || main.isBlank()
				|| !(payload.get("sidekicks") instanceof List<?> rawSidekicks)
				|| rawSidekicks.stream().anyMatch(value -> !(value instanceof String))) {
			throw new IOException("Standalone Continue slot has invalid launch data");
		}
		int zone = exactStandaloneSaveIndex(payload.get("zone"), "zone");
		int act = exactStandaloneSaveIndex(payload.get("act"), "act");
		if (zone < 0 || act < 0) throw new IOException("Standalone Continue location is negative");
		List<String> sidekicks = rawSidekicks.stream().map(String.class::cast).toList();
		return new StandaloneSavePayload(new SelectedTeam(main, sidekicks), zone, act);
	}

	private static int exactStandaloneSaveIndex(Object value, String field) throws IOException {
		if (value instanceof Integer integer) return integer;
		if (value instanceof Long longValue
				&& longValue >= Integer.MIN_VALUE && longValue <= Integer.MAX_VALUE) {
			return longValue.intValue();
		}
		throw new IOException("Standalone Continue " + field + " must be an exact 32-bit integer");
	}

	static CharacterKey standaloneDefaultCharacter(PlayableCharacterRegistry registry) {
		return Objects.requireNonNull(registry, "registry").definitions().keySet().stream()
				.findFirst().orElseThrow(() ->
						new IllegalStateException("Standalone module has no playable character"));
	}

	GameModule resolveInitialModuleForLaunch(GameModule rootModule) {
		ModuleResolutionService.LaunchPolicy launchPolicy =
				configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)
						? ModuleResolutionService.LaunchPolicy.DETERMINISTIC
						: ModuleResolutionService.LaunchPolicy.STANDARD;
		ModuleResolutionService.PreparedLaunch launch = moduleResolutionService.prepareLaunch(launchPolicy);
		if (playingCard != null && !modRuntime.registrationPlans().containsKey(playingCard)) {
			showModLaunchError(playingCard);
			return null;
		}
		return consumePatchResolution(moduleResolutionService.resolveForLaunchResult(launch, rootModule,
				GameplayLaunchRequest.fromConfig(configService, rootModule.getGameId().code())), false);
	}

	void setPatchLaunchAbortHandlerForTests(
			java.util.function.Consumer<com.openggf.game.patch.ResolutionResult.LaunchAborted> handler) {
		Objects.requireNonNull(handler, "handler");
		patchLaunchAbortHandler = (aborted, activeSession) -> handler.accept(aborted);
	}

	private GameModule consumePatchResolution(com.openggf.game.patch.ResolutionResult result,
			boolean activeSession) {
		if (result instanceof com.openggf.game.patch.ResolutionResult.Resolved resolved) {
			recordResolvedOwnerFailures(resolved.ownerFailures());
			return resolved.module();
		}
		var aborted = (com.openggf.game.patch.ResolutionResult.LaunchAborted) result;
		if (!(aborted.failedOwner() instanceof com.openggf.game.patch.PatchOwner.Mod)) {
			throw new IllegalStateException("Built-in patch launch failed at " + aborted.patchId(),
					aborted.cause());
		}
		patchLaunchAbortHandler.accept(aborted, activeSession);
		return null;
	}

	private void recordResolvedOwnerFailures(
			java.util.Map<com.openggf.game.patch.PatchOwner, Throwable> failures) {
		java.util.IdentityHashMap<Throwable, java.util.Set<String>> grouped =
				new java.util.IdentityHashMap<>();
		for (var entry : failures.entrySet()) {
			if (entry.getKey() instanceof com.openggf.game.patch.PatchOwner.Mod mod) {
				grouped.computeIfAbsent(entry.getValue(), ignored -> new java.util.LinkedHashSet<>())
						.add(mod.modId());
			}
		}
		grouped.forEach((failure, owners) -> {
			modRuntime.disableOwnersForProcess(owners);
			ModSubsystem.current().recordOwnerFailures(
					owners, failure, "MOD_PATCH_METADATA_FAILED");
		});
	}

	private void handlePatchLaunchAbort(
			com.openggf.game.patch.ResolutionResult.LaunchAborted aborted,
			boolean activeSession) {
		if (aborted.cause() instanceof com.openggf.game.patch.ControllerConflict conflict) {
			String game = configService.getString(SonicConfiguration.DEFAULT_ROM);
			if (activeSession) returnToMasterTitleScreen();
			else openLaunchErrorScreen();
			masterTitleScreen.showControllerConflict(game,
					controllerName(conflict.existing()), controllerName(conflict.incoming()));
			return;
		}
		LOGGER.log(java.util.logging.Level.SEVERE,
				"Mod patch launch aborted at " + aborted.patchId(), aborted.cause());
		java.util.Set<String> failedMods = aborted.failedOwners().stream()
				.filter(com.openggf.game.patch.PatchOwner.Mod.class::isInstance)
				.map(com.openggf.game.patch.PatchOwner.Mod.class::cast)
				.map(com.openggf.game.patch.PatchOwner.Mod::modId)
				.collect(java.util.stream.Collectors.toUnmodifiableSet());
		modRuntime.disableOwnersForProcess(failedMods);
		ModSubsystem.current().recordOwnerFailures(failedMods, aborted.cause(),
				"MOD_PATCH_APPLY_FAILED");
		if (activeSession) {
			returnToMasterTitleScreen();
		} else {
			showModLaunchError();
		}
	}

	private static String controllerName(String owner) {
		if (owner == null) return "OpenGGF";
		for (var mod : ModSubsystem.current().processCatalog().effective().orderedEnabled()) {
			if (mod.manifest().id().equals(owner)) return mod.displayName();
		}
		return owner;
	}

	private void showModLaunchError() {
		showModLaunchError(configService.getString(SonicConfiguration.DEFAULT_ROM));
	}

	private void showModLaunchError(String selectedGameId) {
		showModLaunchError(selectedGameId, null, null);
	}

	private void showSharedLevelLaunchError(String selectedGameId, String modId) {
		showSharedLevelLaunchError(selectedGameId, modId, null);
	}

	private void showSharedLevelLaunchError(String selectedGameId, String modId, Throwable cause) {
		MasterTitleScreen.ErrorAction switchOff = modId == null || modId.isBlank() ? null
				: new MasterTitleScreen.ErrorAction(
						com.openggf.i18n.UiMessages.text("share.launch.switch_off"),
						com.openggf.i18n.UiMessages.text("share.launch.switch_off_caps"),
						() -> {
							SharedLevelLauncher.disableModInState(PlatformRuntime.storage().mods(), modId);
							reloadExternalContentAtTitle();
						});
		showModLaunchError(selectedGameId, com.openggf.editor.share.ShareUserMessages.poseMessage(
				cause, com.openggf.i18n.UiMessages.text("share.launch.failed_detail")), switchOff);
	}

	private void showModLaunchError(String selectedGameId, String detail, MasterTitleScreen.ErrorAction recoveryAction) {
		openLaunchErrorScreen();
		// A failure with its own way out keeps it. The fault notice then waits for the next title.
		if (recoveryAction != null || !showPendingModFault(selectedGameId))
			masterTitleScreen.showModLaunchError(selectedGameId, detail, recoveryAction);
	}

	private void openLaunchErrorScreen() {
		gameplayMode = null;
		gameLoop.setGameplayMode(null);
		if (masterTitleScreen != null) {
			masterTitleScreen.cleanup();
		}
		masterTitleScreen = createMasterTitleScreen();
		if (graphicsManager.isGlInitialized()) {
			masterTitleScreen.initialize();
		}
		gameLoop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
		SharedLevelLauncher.ensureTitleVisibleAfterError(graphicsManager);
	}

	/**
	 * Shows the oldest mod-fault notice the player has not seen on the games menu; false when none
	 * is waiting. A {@code null} game keeps the menu's current card.
	 */
	private boolean showPendingModFault(String gameId) {
		if (masterTitleScreen == null) return false;
		var notice = com.openggf.game.crash.ModFaultReports.takeNotice();
		notice.ifPresent(shown -> masterTitleScreen.showModFault(gameId, shown.modName(),
				shown.reportLocation().orElse(null)));
		return notice.isPresent();
	}

	void showStandaloneLaunchError() {
		showStandaloneLaunchError(configService.getString(SonicConfiguration.DEFAULT_ROM));
	}

	void showStandaloneLaunchError(String owner) {
		SessionManager.closeGameplaySession();
		showModLaunchError(owner);
	}

	private void showTeamArtCapacityError(com.openggf.level.TeamArtCapacityRejection rejected) {
		String gameId = configService.getString(SonicConfiguration.DEFAULT_ROM);
		// Resolve the team's source while the refused session still names it.
		var offer = com.openggf.game.launch.TeamCapacityReduction.resolve(configService,
				SessionManager.getCurrentWorldSession(), gameId, rejected.fittingSidekicks(),
				new com.openggf.game.save.SaveManager(com.openggf.game.save.SavePaths.root()));
		gameLoop.returnToMasterTitle();
		masterTitleScreen.showTeamArtCapacityError(gameId, offer);
	}

	private void showStartupRomError(String message) {
		showStartupRomError(message, null);
	}

	/** {@code detail}, when given, replaces the configured ROM path on the error page. */
	private void showStartupRomError(String message, String detail) {
		LOGGER.warning(message);
		gameplayMode = null;
		gameLoop.setGameplayMode(null);
		if (masterTitleScreen != null) {
			masterTitleScreen.cleanup();
		}
		masterTitleScreen = createMasterTitleScreen();
		if (graphicsManager.isGlInitialized()) {
			masterTitleScreen.initialize();
		}
		masterTitleScreen.showRomLoadError(configService.getString(SonicConfiguration.DEFAULT_ROM), detail);
		gameLoop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
		SharedLevelLauncher.ensureTitleVisibleAfterError(graphicsManager);
	}

	/**
	 * Gets the master title screen instance (for GameLoop to call update/draw).
	 */
	public MasterTitleScreen getMasterTitleScreen() {
		return masterTitleScreen;
	}

	public LegalDisclaimerScreen getLegalDisclaimerScreen() {
		return legalDisclaimerScreen;
	}

	/**
	 * Called by GameLoop when the user selects a game from the master title screen.
	 * Performs the Phase 2 init for the selected game.
	 */
	public void exitMasterTitleScreen(String gameId) {
		var launch = masterTitleScreen == null ? null : masterTitleScreen.getSelectedLaunch();
		if (launch != null && launch.entry() instanceof com.openggf.game.MasterTitleEntry.ModGame card) {
			selectModCard(card.owner());
		}
		refreshLaunchSessionCachedConfig();
		applyResolvedDisplayDimensions();

		var local = masterTitleScreen == null ? null : masterTitleScreen.selectedCoop();
		if (local == null) configService.setConfigValue(SonicConfiguration.DEFAULT_ROM, gameId);
		var solo = masterTitleScreen == null ? null : masterTitleScreen.selectedWorkshopSolo();
		var controls = local == null ? null : masterTitleScreen.localControls();
		var party = local == null ? LocalParty.EMPTY : masterTitleScreen.localParty();
		retireMasterTitleForLaunch();
		// The launch coordinator clears session overrides on failure and return to the hub.
		if (local != null) configService.setSessionOverride(SonicConfiguration.DEFAULT_ROM, gameId);
		initializeGame(null, local, solo, party);
		if (controls != null && gameLoop != null) controls.accept(gameLoop.getInputHandler());
	}

	private void exitMasterTitleForNativeExtra(NativeExtra extra) {
		boolean previousLaunch = gameplayLaunchInProgress;
		gameplayLaunchInProgress = true;
		try {
			configService.clearSessionOverrides();
			configService.resolveDisplayAspect();
			refreshLaunchSessionCachedConfig();
			applyResolvedDisplayDimensions();
			retireMasterTitleForLaunch();
			restoreGameplayProjectionWidth();

			try {
				var cartridge = extra.hostCartridge();
				Rom rom = Rom.fromReader(romManager.openLogicalRom(cartridge), cartridge.toString());
				romManager.setRom(rom);
				GameModule module = romDetectionService.detectAndCreateModule(rom)
						.orElseThrow(() -> new IOException("Unrecognized cartridge for " + extra.label()));
				applyRequiredDisplayAspect(module);
				if (preparePresentationForLaunch(module)) {
					var gameplay = SessionManager.openGameplaySession(
							module, module, StockGameDataSources.pinned(rom, module), null);
					initializeGameplayRuntime(gameplay, false);
					AudioManagerInternalAccess.installMatchedSource(
							audioManager, rom, module.getAudioProfile(), module.getPolicies().audio());
					gameLoop.openNativeExtra(extra);
					return;
				}
			} catch (IOException failure) {
				resetForGameplayFromMasterTitle();
				showStartupRomError("Failed to open " + extra.label() + ": " + failure.getMessage(),
						failure.getMessage());
			}
			graphicsManager.getFadeManager().startFadeFromBlack(null);
		} finally {
			gameplayLaunchInProgress = previousLaunch;
		}
	}

	private void retireMasterTitleForLaunch() {
		// Clean up master title screen GL resources
		if (masterTitleScreen != null) {
			masterTitleScreen.cleanup();
			masterTitleScreen = null;
		}

		// Bootstrap title-screen mode runs before gameplay mode/module/ROM state is
		// fully established. Tear down that bootstrap-era state so the selected game
		// starts from a clean gameplay/render/ROM baseline instead of inheriting caches.
		resetForGameplayFromMasterTitle();
	}

	private void exitStandaloneMasterTitle(com.openggf.game.MasterTitleEntry.Launch launch) {
		if (!(launch.entry() instanceof com.openggf.game.MasterTitleEntry.Standalone standalone)) {
			throw new IllegalArgumentException("Standalone launch requires a standalone entry");
		}
		selectModCard(standalone.owner());
		com.openggf.mods.ModDescriptor descriptor = ModSubsystem.current().processCatalog().effective()
				.orderedEnabled().stream()
				.filter(value -> value.manifest().type() == com.openggf.mods.ModType.STANDALONE
						&& value.manifest().id().equals(standalone.owner()))
				.findFirst().orElseThrow(() -> new IllegalArgumentException(
						"Standalone entry is no longer effective: " + standalone.owner()));
		refreshLaunchSessionCachedConfig();
		applyResolvedDisplayDimensions();
		if (masterTitleScreen != null) {
			masterTitleScreen.cleanup();
			masterTitleScreen = null;
		}
		resetForGameplayFromMasterTitle();
		launchStandaloneGame(descriptor, launch.action());
	}

	private void requestApplicationExit() {
		if (editorQuitView != null) return;
		if (contentImportScreen.installing()) { quitAfterContentInstall = true; return; }
		quitAfterContentInstall = false;
		contentImportScreen.close();
		stageplay.stop();
		editorInputHandler.finishPendingEdits();
		var document = editorProjects.document();
		if (!hasUnsavedNativeEditorEdits() && (document == null || !document.isModified())
				&& !stageplay.controller().dirty() && !routeTapes.dirty()) { closeApplicationWindow(); return; }
		editorQuitView = new EditorQuitView(getCurrentGameMode(), camera,
				camera == null ? 0 : camera.getX(), camera == null ? 0 : camera.getY(),
				camera == null ? 0 : camera.getXCopy(), camera == null ? 0 : camera.getYCopy());
		gameLoop.setEditorProjectModalMode(GameMode.MASTER_TITLE_SCREEN, true);
		routeTapes.requestQuit(() -> stageplay.requestQuit(() -> editorProjects.requestQuit(this::closeApplicationWindow)));
	}

	/** Leaves the editor for the master title once Stageplay and the level have settled unsaved work. */
	private void requestEditorExit() {
		editorInputHandler.finishPendingEdits();
		routeTapes.requestQuit(() -> stageplay.requestQuit(editorProjects::requestExit));
	}

	private void restoreEditorQuitView() {
		var previous = editorQuitView;
		editorQuitView = null;
		camera = previous.camera();
		if (camera != null) {
			camera.setX(previous.x()); camera.setY(previous.y());
			camera.setXCopy(previous.renderX()); camera.setYCopy(previous.renderY());
		}
		gameLoop.setEditorProjectModalMode(previous.mode(), false);
		var fade = gameLoop.resolveFadeManager();
		if (fade.getState() == com.openggf.graphics.FadeManager.FadeState.HOLD_BLACK
				&& !fade.hasPendingCompletion()) fade.startFadeFromBlack(null);
	}

	private void closeApplicationWindow() {
		if (window != null) {
			window.requestExit();
		}
	}

	/**
	 * Called by GameLoop when the disclaimer's fade-to-black completes.
	 * Cleans up the disclaimer GL resources, then either builds the
	 * MasterTitleScreen (if MASTER_TITLE_SCREEN_ON_STARTUP is true) or
	 * runs Phase 2 init directly. In both branches the host owns the
	 * post-disclaimer reveal fade-from-black: none of
	 * enterConfiguredStartupMode's three sub-paths (title screen,
	 * level select, default level load) starts its own intro fade.
	 */
	public void exitLegalDisclaimer() {
		if (legalDisclaimerScreen != null) {
			legalDisclaimerScreen.cleanup();
			legalDisclaimerScreen = null;
		}

		proceedToMasterTitleOrGame(true);
	}

	private void proceedToMasterTitleOrGame(boolean fadeFromBlack) {
		boolean masterTitleOnStartup = configService.getBoolean(
				SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP);
		// `ggfmod run` of a patch mod opens its base game at once (holding Escape still reaches
		// the master title); deterministic test mode keeps the configured startup.
		java.util.Optional<String> developmentGame = configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)
				? java.util.Optional.empty() : ModSubsystem.current().developmentBaseGame();
		if (masterTitleOnStartup) {
			masterTitleScreen = createMasterTitleScreen();
			masterTitleScreen.initialize();
			gameLoop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
			ModSubsystem.current().takeUnreadChoices().ifPresent(masterTitleScreen::showModChoicesUnread);
			if (window != null) com.openggf.game.crash.FatalExitReport.takeUnseen(PlatformRuntime.storage().crashReports())
					.ifPresent(report -> masterTitleScreen.showPreviousExit(
							com.openggf.game.crash.FatalExitReport.displayPath(report)));
			if (developmentGame.isPresent() && launchDevelopmentGame(developmentGame.get())) {
				return;
			}
		} else {
			developmentGame.ifPresent(game -> configService.setSessionOverride(SonicConfiguration.DEFAULT_ROM, game));
			// Direct launches skip the hub's prepareExit. The window (including
			// fullscreen mode) now exists and can differ from its saved size.
			if (window != null && fillsScreen()) {
				configService.resolveDisplayAspect();
				applyResolvedDisplayDimensions();
			}
			initializeGame();
		}

		if (fadeFromBlack) {
			graphicsManager.getFadeManager().startFadeFromBlack(null);
		}
	}

	/** Selects the development mod's base game on the master title; false (staying there) if it cannot start. */
	private boolean launchDevelopmentGame(String gameId) {
		try {
			gameLoop.launchGameByEntry(MasterTitleScreen.GameEntry.fromGameId(gameId), null);
			return true;
		} catch (RuntimeException unavailable) {
			LOGGER.warning("Development mod's base game " + gameId + " cannot start: " + unavailable.getMessage());
			return false;
		}
	}

	private void resetForGameplayFromMasterTitle() {
		if (stageplay != null) stageplay.deactivate();
		if (routeTapes != null) routeTapes.deactivate();
		if (spriteStudio != null) spriteStudio.deactivate();
		if (stageplaySession != null) stageplaySession.release();
		gameLoop.retireModScene();
		resetGameplayRuntime();
	}

	/** Clears a game's runtime while retaining the scene that owns a hosted run. */
	private void resetGameplayRuntime() {
		// A draw fault can return to the hub before openFrame takes back the
		// last packet. Finish its disc reads before tearing down the world.
		AudioManagerInternalAccess.takePresentationBack(audioManager);
		nativeEditorSession = null;
		suspension.retireGameplay();
		if (editorProjectPlaytestActive) {
			gameLoop.stopEditorHostedRun();
			editorProjectPlaytestActive = false;
		}
		var worldSession = SessionManager.getCurrentWorldSession();
		if (worldSession != null) {
			worldSession.getGameModule().resetModuleScopedState();
		}
		SessionManager.clear();
		romManager.close();
		hostedMediaLaunch.close();
		GameModuleRegistry.reset();
		ModSubsystem.current().returnToTitle();
		audioManager.resetState();
		crossGameFeatureProvider.resetState();
		debugOverlayManager.resetState();
		RenderContext.reset();
		graphicsManager.clearPaletteTextures();
		gameLoop.resetModuleScopedProviders();
	}

	/** Narrow, live effects; the visit owner retains every suspension decision and ordering step. */
	private final class SuspensionCaptureEffects implements GameLoopSuspension.CaptureEffects {
		@Override public com.openggf.game.MasterTitleEntry.ModGame playingModCard() {
			return playingCard == null || modCards == null ? null : modCards.game(playingCard);
		}
		@Override public com.openggf.game.session.WorldSession publishedWorld() { return SessionManager.getCurrentWorldSession(); }
		@Override public boolean editorPlaytestActive() { return editorProjectPlaytestActive; }
		@Override public com.openggf.audio.rewind.AudioLogicalSnapshot captureAudioIfEnabled() {
			return configService.getBoolean(SonicConfiguration.AUDIO_ENABLED) ? audioManager.captureLogicalSnapshot() : null;
		}
		@Override public void fadeMusic() { audioManager.fadeOutMusic(); }
		@Override public com.openggf.graphics.RgbaImage captureViewportThumbnail() {
			return captureGameViewport();
		}
		@Override public int thumbnailWidth() { return (int) projectionWidth; }
		@Override public int thumbnailHeight() { return (int) realHeight; }
		@Override public com.openggf.game.launch.SuspendedSettings suspendSettings() {
			return com.openggf.game.launch.SuspendedSettings.suspend(configService);
		}
		@Override public SuspendedGame.CameraPosition captureCameraPosition() { return SuspendedGame.CameraPosition.of(camera); }
		@Override public void resumeSettings(com.openggf.game.launch.SuspendedSettings settings,
				com.openggf.game.MasterTitleEntry.Suspended card) {
			if (card.mod() != null) selectModCard(card.mod().owner());
			settings.resume(configService, card.game(), card.inLevel());
		}
		@Override public void restoreCamera(SuspendedGame.CameraPosition position) { position.restore(camera); }
		@Override public void restoreAudio(com.openggf.audio.rewind.AudioLogicalSnapshot snapshot) {
			com.openggf.audio.rewind.AudioTimelineInternalAccess.resumeSuspendedGame(audioManager, snapshot);
		}
	}

	private final class SuspensionHubEffects implements GameLoopSuspension.HubEffects {
		@Override public MasterTitleScreen currentScreen() { return masterTitleScreen; }
		@Override public void publishScreen(MasterTitleScreen screen) { masterTitleScreen = screen; }
		@Override public MasterTitleScreen createScreen() { return createMasterTitleScreen(); }
		@Override public void refreshCachedConfig() { refreshLaunchSessionCachedConfig(); }
		@Override public void applyDisplayDimensions() { applyResolvedDisplayDimensions(); }
		@Override public void cancelBootstrapFade() { graphicsManager.getFadeManager().cancel(); }
	}

	private final class SuspensionRetirementEffects implements GameLoopSuspension.RetirementEffects {
		@Override public void resetForGameplayFromMasterTitle() { Engine.this.resetForGameplayFromMasterTitle(); }
		@Override public void clearGameplayReference() { gameplayMode = null; }
		@Override public void ensureTitleAudioBackend() { ensureMasterTitleAudioBackend(); }
	}

	/**
	 * Teardown path used by {@link TraceSessionLauncher} after a trace
	 * playback session completes. Resets gameplay mode state (same
	 * cleanup as when gameplay first exits the master title) and
	 * rebuilds the master title screen so the picker can re-enter on
	 * the next frame.
	 */
	void returnToMasterTitleScreen() {
		var fromProject = CoopProjectRun.returnGame(gameplayMode);
		if (ownLevelsOnly) ((WorkerHost) PlatformRuntime.host()).levelsOver();
		clearEditorPlaytestMusic();
		editorProjectMusic.clearCache();
		touchPause = null;
		touchPauseSettings = null;
		resetForGameplayFromMasterTitle();
		// resetForGameplayFromMasterTitle destroyed the gameplay mode, but GameLoop
		// still caches the old mode + its FadeManager. Drop the reference
		// so the next launch's fade-to-black runs on the bootstrap manager
		// (which the UI pipeline actually ticks) rather than the dead one.
		gameLoop.setGameplayMode(null);
		this.gameplayMode = null;
		if (masterTitleScreen != null) {
			masterTitleScreen.cleanup();
		}
		if (pendingExternalContentReload) {
			pendingExternalContentReload = false;
			reloadExternalContentRuntimeOnly();
		}
		refreshLaunchSessionCachedConfig();
		applyResolvedDisplayDimensions();
		masterTitleScreen = createMasterTitleScreen();
		if (graphicsManager.isGlInitialized()) {
			masterTitleScreen.initialize();
		}
		showPendingModFault(null);
		if (fromProject != null) masterTitleScreen.returnToCoop(fromProject, null);
		gameLoop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
		// Counter the teardown's fade-to-black. Without this the screen
		// stays fully black and the new master title never becomes
		// visible. Use the graphics-owned fade manager - the gameplay mode
		// (and its fade manager) was just destroyed above.
		FadeManager fadeManager = graphicsManager.getFadeManager();
		if (fadeManager != null) {
			fadeManager.startFadeFromBlack(null);
		}
	}

	public void enterEditorFromCurrentPlayer(EditorPlaytestStash stash, int playerX, int playerY) {
		if (!isEditorEnabled() && !editorProjectPlaytestActive) {
			throw new IllegalStateException("Level editor is disabled by configuration.");
		}
		ensureRuntimeBound();
		try {
			if (editorProjects.document() != null) {
				showEditorProject(editorProjects.document());
			} else {
				var world = SessionManager.getCurrentWorldSession();
				if (nativeEditorSession == null || !editorProjectPlaytestActive) {
					editorProjectBaseModule = world.getGameModule();
					editorProjectRootModule = world.rootGameModule();
					editorProjectDataSource = world.getDataSource();
					nativeEditorSession = new NativeEditorSession(world, levelManager.getCurrentLevel(),
							new EditorCursorState(playerX, playerY));
				}
				showNativeEditor();
			}
			return;
		} catch (IOException | RuntimeException failure) {
			reportEditorProjectFailure(failure);
			return;
		}
	}

	public void resumePlaytestFromEditor() {
		if (editorProjects.document() != null) {
			try { editorProjects.playtest(true); }
			catch (RuntimeException failure) { reportEditorProjectFailure(failure); }
			return;
		}
		startNativeEditorPlaytest(true);
	}

	private void showNativeEditor() {
		editorInputHandler.finishPendingEdits();
		boolean playtest = editorProjectPlaytestActive;
		if (editorProjectPlaytestActive) {
			gameLoop.stopEditorHostedRun();
			editorProjectPlaytestActive = false;
		}
		var session = nativeEditorSession;
		session.openEditorWorld();
		gameplayMode = null;
		gameLoop.setGameplayMode(null);
		var level = session.level();
		bindEditorLevelView(level, (short) 0,
				(short) Math.max(0, level.getMap().getWidth() * level.getBlockPixelSize() - camera.getWidth()),
				(short) 0, (short) Math.max(0, level.getMap().getHeight() * level.getBlockPixelSize() - camera.getHeight()));
		cacheEditorLevelArt(level);
		boolean newLevel = levelEditorController.currentLevel() != level;
		prepareMutableEditorLevel();
		levelEditorController.setWorldCursor(session.cursor());
		if (newLevel) primeEditorSelection(session.cursor().x(), session.cursor().y());
		gameLoop.setGameMode(GameMode.EDITOR);
		syncEditorState();
		if (playtest) levelEditorController.setStatus(playtestFinished(com.openggf.mods.run.RunEndReason.LEFT));
	}

	private void startNativeEditorPlaytest(boolean fromCursor) {
		editorInputHandler.finishPendingEdits();
		try {
			var session = java.util.Objects.requireNonNull(nativeEditorSession, "No native editor level is open");
			session.setCursor(levelEditorController.worldCursor());
			// Validate before retiring the editor; rejection preserves its runtime and undo history.
			var spawn = session.start(fromCursor);
			var module = session.preparePlaytest();
			var gameplay = session.openWorld(module);
			initializeGameplayRuntime(gameplay, false);
			levelManager.setEditorSaveManager(null);
			com.openggf.level.LevelSceneActAccess.prepareSpawn(levelManager,
					java.util.OptionalInt.of(spawn.x()), java.util.OptionalInt.of(spawn.y()));
			loadEditorHostedPlaytest(gameplay, session.zone(), session.act(), false, reason -> {
				try { showNativeEditor(); levelEditorController.setStatus(playtestFinished(reason)); }
				catch (RuntimeException failure) { reportEditorProjectFailure(failure); }
			});
		} catch (IOException | RuntimeException failure) {
			gameLoop.stopEditorHostedRun();
			editorProjectPlaytestActive = false;
			if (nativeEditorSession != null && SessionManager.getCurrentEditorMode() == null) {
				try { showNativeEditor(); }
				catch (RuntimeException restoreFailure) { failure.addSuppressed(restoreFailure); }
			}
			reportEditorProjectFailure(failure);
		}
	}

	private boolean saveCurrentEditorLevel() {
		if (editorProjects.document() != null) {
			try { editorProjects.save(); return true; }
			catch (RuntimeException failure) { reportEditorProjectFailure(failure); return false; }
		}
		try { saveNativeEditorLevel(); return true; }
		catch (IOException failure) { reportEditorProjectFailure(failure); return false; }
	}

	private void saveNativeEditorLevel() throws IOException {
		MutableLevel mutableLevel = levelEditorController.currentLevel();
		com.openggf.game.session.WorldSession worldSession = SessionManager.getCurrentWorldSession();
		if (mutableLevel == null || worldSession == null) return;
		GameModule module = worldSession.getGameModule();
		try {
			EditorSaveManager.SaveResult save = editorSaveManager.save(
					module.getGameId(), module.getObjectPlacementEncoding(),
					worldSession.getCurrentZone(), worldSession.getCurrentAct(), mutableLevel);
			levelEditorController.setPersistenceStatus(save.persistenceStatus());
		} catch (com.openggf.editor.project.ProjectChangedException changed) {
			throw changed;
		} catch (IOException e) {
			LOGGER.warning("Failed to save editor edits: " + e.getMessage());
			throw new IOException("Native edits could not be saved. Check the editor save directory.", e);
		}
	}

	private boolean hasUnsavedNativeEditorEdits() {
		GameMode mode = editorQuitView == null ? getCurrentGameMode() : editorQuitView.mode();
		var world = SessionManager.getCurrentWorldSession();
		var level = levelEditorController.currentLevel();
		if (editorProjects.document() != null || level == null) return false;
		boolean ownedNativeLevel = nativeEditorSession != null && nativeEditorSession.level() == level;
		boolean editorOwnsWorld = mode == GameMode.EDITOR && world != null && world.getCurrentLevel() == level;
		return (editorOwnsWorld || ownedNativeLevel && editorProjectPlaytestActive) && level.isModifiedSinceLastSave();
	}

	/**
	 * Production editor-export policy: a stable, non-overwriting directory per active game/act,
	 * reserved mod ids derived from the runtime indices, stock registry start/music metadata,
	 * and the effective (already patched) game module.
	 */
	private void exportCurrentEditorLevel() {
		if (editorProjects.document() != null) {
			try { editorProjects.export(); }
			catch (RuntimeException failure) { reportEditorProjectFailure(failure); }
			return;
		}
		MutableLevel level = levelEditorController.currentLevel();
		com.openggf.game.session.WorldSession session = SessionManager.getCurrentWorldSession();
		if (level == null || session == null) return;
		GameModule module = session.getGameModule();
		int zone = session.getCurrentZone(), act = session.getCurrentAct();
		ZoneRegistry zones = module.getZoneRegistry();
		int[] start = zones.getStartPosition(zone, act);
		MusicReference reference = zones.getMusicReference(zone, act);
		FullLevelExporter.ExportMusic music = reference instanceof MusicReference.Namespaced keyed
				? new FullLevelExporter.ExportMusic.Track(keyed.owner(), keyed.localName())
				: new FullLevelExporter.ExportMusic.Stock(Math.max(0, ((MusicReference.Stock) reference).musicId()));
		Path output = PlatformRuntime.storage().files().resolve("exports").resolve("editor").resolve(module.getGameId().code()).resolve(
				"zone_" + zone + "_act_" + act);
		FullLevelExporter.ExportRequest request = new FullLevelExporter.ExportRequest(output,
				zones.getZoneName(zone) + " EDITOR EXPORT", Math.addExact(0x40, zone),
				Math.addExact(0x400, Math.addExact(Math.multiplyExact(zone, 16), act)),
				start[0], start[1], music);
		try {
			levelEditorController.exportLevel(new FullLevelExporter(new ModLevelExportStagingValidator()), request);
			LOGGER.info("Exported editor level to " + output.toAbsolutePath().normalize());
		} catch (IOException | RuntimeException failure) {
			LOGGER.warning("Failed to export editor level: " + failure.getMessage());
		}
	}

	private boolean effectiveObjectKeyExists(String objectKey) {
		com.openggf.game.session.WorldSession session = SessionManager.getCurrentWorldSession();
		return session != null && session.getGameModule().createObjectRegistry().hasObjectKey(objectKey);
	}

	public void startGameplayFromBeginning() {
		editorInputHandler.finishPendingEdits();
		if (editorProjects.document() != null) {
			try { editorProjects.playtest(false); }
			catch (RuntimeException failure) { reportEditorProjectFailure(failure); }
			return;
		}
		startNativeEditorPlaytest(false);
	}

	private GameModule selectEditorProjectGame(GameId game) throws IOException {
		if (TraceSessionLauncher.active() != null) throw new IOException("Editor projects are unavailable during a trace session");
		var currentWorld = SessionManager.getCurrentWorldSession();
		if (currentWorld != null && currentWorld.getGameModule().getGameId() == game) {
			GameModule active = currentWorld.getGameModule();
			editorProjectBaseModule = active instanceof EditorProjectRuntimeModule project ? project.base() : active;
			editorProjectRootModule = currentWorld.rootGameModule();
			editorProjectDataSource = currentWorld.getDataSource();
		} else {
			// Read and identify the selected ROM before retiring an open project's runtime.
            var hosted = com.openggf.game.launch.HostedMediaLaunch.hostedGame(game.code());
            if (hosted.isPresent()) {
                try (var verification = new com.openggf.game.launch.HostedMediaLaunch()) {
                    verification.open(game, configService, com.openggf.game.save.SavePaths.root());
                }
            } else {
                Rom candidateRom = romManager.getSecondaryRom(game.code());
                var detected = romDetectionService.detectAndCreateModule(candidateRom);
                if (detected.isEmpty() || detected.orElseThrow().getGameId() != game)
                    throw new IOException("Configure a supported " + game.code() + " ROM before creating this project");
            }
			if (masterTitleScreen != null) { masterTitleScreen.cleanup(); masterTitleScreen = null; }
			refreshLaunchSessionCachedConfig();
			configService.setConfigValue(SonicConfiguration.DEFAULT_ROM, game.code());
			resetForGameplayFromMasterTitle();
			initializeGame();
			var world = SessionManager.getCurrentWorldSession();
			if (world == null || world.getGameModule().getGameId() != game)
				throw new IOException("Configure a supported " + game.code() + " ROM before creating this project");
			editorProjectBaseModule = world.getGameModule();
			editorProjectRootModule = world.rootGameModule();
			editorProjectDataSource = world.getDataSource();
			gameLoop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
		}
		return editorProjectBaseModule;
	}

	private Level loadEditorAssetLibrary(int zone, int act) throws IOException {
		var gameplay = SessionManager.openGameplaySession(editorProjectRootModule, editorProjectBaseModule,
				editorProjectDataSource, null);
		initializeGameplayRuntime(gameplay, false);
		levelManager.setEditorSaveManager(null);
		levelManager.loadZoneAndAct(zone, act, LevelLoadMode.PREVIEW_CAPTURE);
		gameLoop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
		return levelManager.getCurrentLevel();
	}

	private void showEditorProject(EditorProjectDocument document) throws IOException {
		editorInputHandler.finishPendingEdits();
		boolean playtest = editorProjectPlaytestActive;
		if (editorProjectPlaytestActive) {
			gameLoop.stopEditorHostedRun();
			editorProjectPlaytestActive = false;
			clearEditorPlaytestMusic();
		}
		selectEditorProjectGame(document.metadata().gameId());
		document.bindGamePoses(editorProjectBaseModule, editorProjectDataSource);
		if (masterTitleScreen != null) { masterTitleScreen.cleanup(); masterTitleScreen = null; }
		EditorCursorState cursor = shownEditorProject == document ? levelEditorController.worldCursor()
				: new EditorCursorState(document.metadata().startX(), document.metadata().startY());
		var gameplay = SessionManager.openGameplaySession(editorProjectRootModule, editorProjectBaseModule,
				editorProjectDataSource, null);
		initializeGameplayRuntime(gameplay, false);
		var world = gameplay.getWorldSession();
		int zone = Math.clamp(document.metadata().sourceZone(), 0, editorProjectBaseModule.getZoneRegistry().getZoneCount() - 1);
		int act = Math.clamp(document.metadata().sourceAct(), 0, editorProjectBaseModule.getZoneRegistry().getActCount(zone) - 1);
		world.setCurrentZone(zone); world.setCurrentAct(act); world.setApparentAct(act);
		world.setCurrentLevel(document.level());
		SessionManager.enterEditorMode(cursor);
		gameplayMode = null; gameLoop.setGameplayMode(null);
		Level level = document.level();
		// Editor navigation covers authored cells independently of native gameplay camera limits.
		bindEditorLevelView(level, (short) 0,
				(short) Math.max(0, level.getMap().getWidth() * level.getBlockPixelSize() - camera.getWidth()),
				(short) 0, (short) Math.max(0, level.getMap().getHeight() * level.getBlockPixelSize() - camera.getHeight()));
		levelManager.setEditorSaveManager(null);
		cacheEditorLevelArt(level);
		boolean newLevel = levelEditorController.currentLevel() != document.level();
		levelEditorController.attachLevel(document.level());
		configureEditorProjectSpawnEditing(document);
		levelEditorController.setPersistenceStatus(EditorSaveManager.ApplyResult.APPLIED);
		if (newLevel) {
			levelEditorController.setWorldCursor(cursor);
			primeEditorSelection(cursor.x(), cursor.y());
		} else {
			var restoredView = editorProjects.playtestTrail().consumeSavedEditorView();
			if (restoredView != null) editorCanvasCamera.restore(levelEditorController, camera, restoredView.cameraX(), restoredView.cameraY());
		}
		boolean switchedProject = shownEditorProject != document;
		shownEditorProject = document;
		if (switchedProject) {
			editorProjectMusic.clearCache();
		}
		editorProjectMusic.prewarmProject(document, audioManager.outputSampleRate());
		gameLoop.setGameMode(GameMode.EDITOR);
		syncEditorState();
		nativeEditorSession = null;
		if (playtest) levelEditorController.setStatus(playtestFinished(com.openggf.mods.run.RunEndReason.LEFT));
	}

	private void cacheEditorLevelArt(Level level) {
		if (!graphicsManager.isGlInitialized()) return;
		for (int p = 0; p < level.getPaletteCount(); p++) graphicsManager.cachePaletteTexture(level.getPalette(p), p);
		graphicsManager.beginPatternAtlasBatch();
		try { for (int p = 0; p < level.getPatternCount(); p++) graphicsManager.cachePatternTexture(level.getPattern(p), p); }
		finally { graphicsManager.endPatternAtlasBatch(); }
	}

	private void configureEditorProjectSpawnEditing(EditorProjectDocument document) {
		var registry = editorProjectBaseModule.createObjectRegistry();
		var table = document.metadata().objectZoneSet();
		java.util.function.IntFunction<String> names = registry::getPrimaryName;
		if (table != null
				&& editorProjectRootModule.createObjectRegistry() instanceof com.openggf.level.metadata.ObjectTableNameProvider tables) {
			names = id -> tables.objectTableName(id, table);
		}
		levelEditorController.configureSpawnEditing(registry, editorProjectBaseModule.getObjectPlacementEncoding(),
				names);
	}

	/** Play in the mod manager: starts the levels of the installed mod {@code modId}. */
	private void playInstalledLevels(String modId) {
		ModSubsystem.current().processCatalog().scanned().stream()
				.filter(com.openggf.mods.ModDescriptor.class::isInstance)
				.map(entry -> ((com.openggf.mods.ModDescriptor) entry).manifest()).filter(mod -> mod.id().equals(modId)).findFirst()
				.ifPresent(mod -> SharedLevelLauncher.launchFromTitle(sharedTitleLaunchHost(), modId, GameId.fromCode(mod.baseGame())));
	}

	/**
	 * Starts the first level of {@code modId} as No Save starts the stock game: with the configured team,
	 * unless the level asks for one, and without touching a save slot.
	 */
	private void startOwnLevels(String modId, String gameCode, GameDataSource media) {
		var setup = GameplayLaunchRequest.fromConfig(configService, gameCode);
		try {
			var module = GameServices.module();
			int zone = SharedLevelLauncher.firstZone(module, modId).orElseThrow();
			SharedLevelLauncher.checkGamePoses(module, media, modId);
			launchGameplayFromDataSelect(new com.openggf.game.dataselect.DataSelectAction(
					com.openggf.game.dataselect.DataSelectActionType.NO_SAVE_START, -1, zone, 0,
					new com.openggf.game.save.SelectedTeam(setup.mainCharacter(), setup.sidekicks())));
		} catch (com.openggf.level.TeamArtCapacityRejection rejected) {
			if (ownLevelsOnly) throw rejected;
			showTeamArtCapacityError(rejected);
			return;
		} catch (com.openggf.mods.code.ModRegistrationException | com.openggf.game.modzone.ModZoneRegistrationException
				| java.io.UncheckedIOException | IllegalStateException | IllegalArgumentException failure) {
			if (ownLevelsOnly) throw failure; // The player's own process says that the level failed.
			LOGGER.log(java.util.logging.Level.WARNING, "The levels of " + modId + " could not be opened", failure);
			gameLoop.returnToMasterTitle();
			showSharedLevelLaunchError(gameCode, modId, failure);
			return;
		}
		if (gameLoop.getCurrentGameMode() == GameMode.LEVEL) GameLoopPlcLifecycle.revealDataSelectLaunch(
				graphicsManager.getFadeManager(), GameServices.levelOrNull(), 0);
	}

	private SharedLevelLauncher.TitleHost sharedTitleLaunchHost() {
		return new SharedLevelLauncher.TitleHost() {
			@Override public SonicConfigurationService config() { return configService; }
			@Override public void applyLaunchProfile(String gameCode) { gameLoop.applyLaunchProfile(gameCode); }
			@Override public void reloadExternalContent() { reloadExternalContentRuntimeOnly(); }
			@Override public void refreshLaunchConfig() { refreshLaunchSessionCachedConfig(); }
			@Override public void applyDisplayDimensions() { applyResolvedDisplayDimensions(); }
			@Override public void retireMasterTitle() { retireMasterTitleForLaunch(); }
			@Override public void initializeGame(String levelMod) { Engine.this.initializeGame(levelMod); }
			@Override public void showSharedLevelLaunchError(String gameCode, String modId) {
				Engine.this.showSharedLevelLaunchError(gameCode, modId);
			}
		};
	}

	private void playSharedLevelFromEditor(String modId, String localKey) throws IOException {
		pendingExternalContentReload = true;
		SharedLevelLauncher.playFromEditor(new SharedLevelLauncher.EditorHost() {
			@Override public void finishPendingEdits() { editorInputHandler.finishPendingEdits(); }
			@Override public void rememberEditorView() {
				EditorCursorState currentCursor = levelEditorController.worldCursor();
				if (camera != null) {
					editorProjects.playtestTrail().rememberEditorView(
							Short.toUnsignedInt(camera.getX()), camera.getY(), currentCursor.x(), currentCursor.y());
				}
			}
			@Override public void reloadExternalContent() { reloadExternalContentRuntimeOnly(); }
			@Override public GameModule resolveLaunchModule(GameModule rootModule) { return resolveInitialModuleForLaunch(rootModule); }
			@Override public int audioOutputSampleRate() { return audioManager.outputSampleRate(); }
			@Override public void initializeGameplayRuntime(GameplayModeContext gameplay) { Engine.this.initializeGameplayRuntime(gameplay, false); }
			@Override public void clearEditorSaveManager() { levelManager.setEditorSaveManager(null); }
			@Override public void loadEditorHostedPlaytest(GameplayModeContext gameplay, int zone, int act,
					java.util.function.Consumer<com.openggf.mods.run.RunEndReason> onFinished) throws IOException {
				Engine.this.loadEditorHostedPlaytest(gameplay, zone, act, true, reason -> {
					editorProjects.tour().recordPlaytestReturned();
					onFinished.accept(reason);
				});
			}
			@Override public void stopEditorHostedRun() { gameLoop.stopEditorHostedRun(); editorProjectPlaytestActive = false; }
			@Override public void showEditorProject(EditorProjectDocument doc) throws IOException { Engine.this.showEditorProject(doc); }
			@Override public void reportEditorStatus(com.openggf.mods.run.RunEndReason reason) { levelEditorController.setStatus(playtestFinished(reason)); }
			@Override public void reportEditorFailure(Exception failure) { reportEditorProjectFailure(failure); }
		}, editorProjects.document(), editorProjectRootModule, editorProjectDataSource, modId, localKey);
	}

	private void startEditorProjectPlaytest(EditorProjectDocument document, boolean fromCursor) throws IOException {
		editorInputHandler.finishPendingEdits();
		EditorCursorState currentCursor = levelEditorController.worldCursor();
		if (camera != null) editorProjects.playtestTrail().rememberEditorView(
				Short.toUnsignedInt(camera.getX()), camera.getY(), currentCursor.x(), currentCursor.y());
		EditorCursorState cursor = fromCursor ? com.openggf.editor.project.EditorProjectSpawnValidator.clearOfGround(document.level(), currentCursor)
				: new EditorCursorState(document.metadata().startX(), document.metadata().startY());
		var musicStart = editorProjectMusic.beginPlaytest(audioManager, document,
				editorProjectBaseModule.getGameId().code());
		editorPlaytestMusicActive = musicStart.hasCustomMusic();
		boolean fallbackStockMusic = musicStart.hasCustomMusic() && !musicStart.customReadyNow();
		try {
		var module = EditorProjectRuntimeModule.prepare(editorProjectBaseModule, document,
				cursor.x(), cursor.y(), fallbackStockMusic);
		var gameplay = SessionManager.openGameplaySession(editorProjectRootModule, module, editorProjectDataSource, module.launchContext());
		initializeGameplayRuntime(gameplay, false);
		levelManager.setEditorSaveManager(null);
		loadEditorHostedPlaytest(gameplay, module.launchZone(), module.launchAct(), true, reason -> {
				editorProjects.tour().recordPlaytestReturned();
				clearEditorPlaytestMusic();
				if (reason == com.openggf.mods.run.RunEndReason.ACT_COMPLETED) editorProjects.handlePlaytestCompleted(document);
				try { showEditorProject(document); levelEditorController.setStatus(playtestFinished(reason)); }
				catch (IOException | RuntimeException failure) { reportEditorProjectFailure(failure); }
			});
		} catch (IOException | RuntimeException failure) {
			gameLoop.stopEditorHostedRun();
			editorProjectPlaytestActive = false;
			clearEditorPlaytestMusic();
			try { showEditorProject(document); }
			catch (IOException | RuntimeException restoreFailure) { failure.addSuppressed(restoreFailure); }
			throw failure;
		}
	}

	private void clearEditorPlaytestMusic() {
		if (!editorPlaytestMusicActive) return;
		editorPlaytestMusicActive = false;
		editorProjectMusic.stopPlaytest(audioManager);
	}

	private void loadEditorHostedPlaytest(GameplayModeContext gameplay, int zone, int act, boolean queueFreshRuntimeArt,
			java.util.function.Consumer<com.openggf.mods.run.RunEndReason> returnToEditor) throws IOException {
		var module = gameplay.getWorldSession().getGameModule();
		var policy = new com.openggf.game.session.GameplayRunPolicy(false, false,
				com.openggf.game.session.GameplayRunPolicy.ActCompletion.RETURN_TO_HOST, true, true,
				com.openggf.game.session.GameplayRunPolicy.DeathRestart.STOCK, true, true);
		gameplay.beginGameplayRun(policy, zone, act);
		gameLoop.beginHostedRun(new com.openggf.mods.run.RunSpec(module.getGameId().code(), zone, act,
				configService.getString(SonicConfiguration.MAIN_CHARACTER_CODE), policy), new com.openggf.mods.run.RunHost() {
			@Override public void afterStep(com.openggf.mods.run.RunStep step) {
				var pose = step.player();
				var sprite = gameplay.getSpriteManager().getSprite(configService.getString(SonicConfiguration.MAIN_CHARACTER_CODE));
				boolean air = sprite instanceof com.openggf.sprites.playable.AbstractPlayableSprite p && p.getAir();
				int ySpd = sprite instanceof com.openggf.sprites.playable.AbstractPlayableSprite p ? p.getYSpeed() : 0;
				editorProjects.playtestTrail().record(pose.centreX(), pose.centreY(), air, ySpd, pose.hurt(), step.playerDead(), step.actComplete());
			}
		}, reason -> { editorProjectPlaytestActive = false; returnToEditor.accept(reason); });
		// A native authoring snapshot already owns its complete terrain library;
		// it has no stock ROM load-selection token for a second terrain-art queue.
		if (queueFreshRuntimeArt) levelManager.loadZoneAndActForFreshRuntime(zone, act);
		else levelManager.loadZoneAndAct(zone, act);
		gameplay.initializeFreshGameplayState();
		editorProjectPlaytestActive = true;
		gameLoop.announceHostedRunLevelReady(false);
		gameLoop.setGameMode(GameMode.LEVEL);
	}

	/** Editor status after a hosted playtest returns, keyed on the run's end reason, never its label. */
	private static String playtestFinished(com.openggf.mods.run.RunEndReason reason) {
		return com.openggf.i18n.UiMessages.text("editor.host.playtest_finished", Map.of("reason", switch (reason) {
			case ACT_COMPLETED -> "act_completed"; case LEFT -> "left"; case ABORTED -> "aborted"; case LOAD_FAILED -> "load_failed";
		}));
	}

	private void reportEditorProjectFailure(Throwable failure) {
		LOGGER.warning("Editor project: " + failure.getMessage());
		levelEditorController.setStatus(com.openggf.i18n.UiMessages.text("editor.host.project_error", Map.of("error", String.valueOf(failure.getMessage()))));
		if (getCurrentGameMode() == GameMode.EDITOR || getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN
				|| getCurrentGameMode() == GameMode.LEVEL) {
			editorProjects.openMenu(); editorProjects.menu().report(failure);
		}
	}

	public EditorProjectWorkspace getEditorProjectWorkspace() { return editorProjects; }

	private void initializeGameplayRuntime(GameplayModeContext gameplayMode, boolean initializeGlobalGameplayServices) {
		GameModule module = gameplayMode.getWorldSession().getGameModule();
		com.openggf.game.session.PatternWindowSessionState.install(
				gameplayMode.getWorldSession(),
				ModSubsystem.current().patternWindowStateForSession());
		GameplaySessionFactory.attachManagers(gameplayMode, EngineServices.current());
		bindGameplayMode(gameplayMode);
		gameplayMode.getGameStateManager().configureSpecialStageProgress(
				module.getSpecialStageCycleCount(),
				module.getChaosEmeraldCount());

		if (initializeGlobalGameplayServices) {
			initializeGlobalGameplayServices();
		}

		GameplayTeamBootstrap.BootstrappedTeam team = GameplayTeamBootstrap.registerActiveTeam(
				module, gameplayMode.getWorldSession().getPlayableCharacterRegistry(),
				modRuntime.characterAvailability(), spriteManager, configService,
				GameplayTeamBootstrap.DEFAULT_MAIN_X, GameplayTeamBootstrap.DEFAULT_MAIN_Y,
				ModCharacterFallbackFindings.sink(ModSubsystem.current().runtimeFindings()));
		camera.setFocusedSprite(team.mainSprite());
		camera.updatePosition(true);
	}

	static final class TeamUnavailable extends RuntimeException {
		TeamUnavailable(IOException cause) { super(cause); }
	}

	private void showTeamUnavailable(TeamUnavailable failure) {
		LOGGER.log(java.util.logging.Level.WARNING, "Could not load the selected team", failure.getCause());
		String gameId = configService.getString(SonicConfiguration.DEFAULT_ROM);
		gameLoop.returnToMasterTitle();
		masterTitleScreen.showTeamUnavailable(gameId);
	}

	private void initializeGlobalGameplayServices() {
		if (configService.getBoolean(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED)) {
			try {
				String donorGame = configService.getString(SonicConfiguration.CROSS_GAME_SOURCE);
				crossGameFeatureProvider.initialize(donorGame);
			} catch (IOException e) {
				if (com.openggf.game.launch.DonationPlan.CUSTOM.equals(configService.getString(SonicConfiguration.CROSS_GAME_SOURCE))) {
					throw new TeamUnavailable(e);
				}
				LOGGER.severe("Cross-game features enabled but initialization failed. "
						+ "Check that the " + configService.getString(SonicConfiguration.CROSS_GAME_SOURCE)
						+ " media is configured and accessible. Error: " + e.getMessage());
			}
		}
	}

	private java.util.function.Supplier<ModSubsystem> modCatalogLoader() {
		return ModSubsystem.liveLoader(PlatformRuntime.host(), audioManager, romManager::loadedRom);
	}

	private void initializeExternalContentAtBoot() {
		ExternalContentPolicy policy = ModSubsystem.livePolicy(PlatformRuntime.host(),
				externalContentBootMode(configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)));
		ModSubsystem.installAtBoot(policy, modCatalogLoader());
		try {
			ModSubsystem subsystem = ModSubsystem.current();
			installModRuntime(subsystem, subsystem.createRuntime());
		} catch (IOException error) {
			if (PlatformRuntime.host() instanceof WorkerHost) throw new java.io.UncheckedIOException(error);
			LOGGER.log(java.util.logging.Level.WARNING, "Compiled-mod runtime initialization failed", error);
		}
	}

	/** Rebuilds the catalog and code owners while the title owns no gameplay session. */
	private void reloadExternalContentAtTitle() {
		reloadExternalContentRuntimeOnly();
		MasterTitleScreen previous = masterTitleScreen;
		MasterTitleScreen refreshed = createMasterTitleScreen();
		refreshed.initialize();
		masterTitleScreen = refreshed;
		if (previous != null) previous.cleanup();
	}

	private void reloadExternalContentRuntimeOnly() {
		suspension.discardSuspendedGame(suspensionEffects);
		ModSubsystem candidate = modCatalogLoader().get();
		ModRuntime replacement;
		try {
			replacement = candidate.createRuntime();
		} catch (IOException | RuntimeException failure) {
			candidate.close();
			throw new IllegalStateException("Unable to prepare mods", failure);
		}
		ModSubsystem.installProcess(candidate);
		installModRuntime(candidate, replacement);
	}

	private void installModRuntime(ModSubsystem subsystem, ModRuntime replacement) {
		modCards = null;
		modRuntime = replaceModRuntime(modRuntime, replacement);
		subsystem.bindLaunchOwners(replacement::launchOwners);
		replacement.installFaultBoundary(subsystem.createFaultBoundary(replacement));
		replacement.installSaveFindingSink((owner, finding) ->
				subsystem.runtimeFindings().upsertOwnerFinding(owner,
						new com.openggf.mods.ModFinding(com.openggf.mods.ModFindingSeverity.WARNING,
								finding.code(), finding.detail(), null)));
		subsystem.installRewindClassResolver(
				new ModClassResolver(replacement, Engine.class.getClassLoader()));
		var effectiveMods = subsystem.processCatalog().effective();
		moduleResolutionService.installModPlanSource(
				new EffectiveCatalogPatchEnablement(effectiveMods), enablement -> {
					var plan = replacement.newRegistrationPlan();
					subsystem.recordRegistrationFailures(replacement.registrationFailures());
					if (modCards == null) {
						modCards = new ModCardCatalog(effectiveMods, replacement);
						if (!com.openggf.mods.DevelopmentModSource.isConfigured()) {
							selectModCard(null);
							return modCards.stockPlan(plan);
						}
					}
					return plan;
				});
	}

	static ExternalContentMode externalContentBootMode(boolean testMode){
		return testMode&&!com.openggf.mods.DevelopmentModSource.isConfigured()
				?ExternalContentMode.STARTUP_DETERMINISTIC:ExternalContentMode.NORMAL;
	}

	private com.openggf.game.ModSettingsHost modSettingsHost() {
		if (modRuntime == null || !ModSubsystem.current().policy().mayUseInSession()) {
			return com.openggf.game.ModSettingsHost.EMPTY;
		}
		return com.openggf.mods.settings.ModSettingsCatalog.fromRegistered(modRuntime.settingsPages());
	}

	/** The bundled mod whose Extras entry the setup guide's Race online opens (Time Attack rooms). */
	private static final String MULTIPLAYER_MOD_ID = "time-attack";
	private final com.openggf.game.coop.CoopStartPicker.Memory coopStarts = new com.openggf.game.coop.CoopStartPicker.Memory();
	/** One per run, so the setup guide opens on its own at most once however often the hub is rebuilt. */
	private com.openggf.game.SetupGuideSession setupGuideSession;

	private MasterTitleScreen createMasterTitleScreen() {
		// The player owns first-run setup. A disposable game cannot save installation preferences.
		if (setupGuideSession == null && !(PlatformRuntime.host() instanceof WorkerHost))
			setupGuideSession = com.openggf.game.SetupGuideSession.forConfiguration(configService);
		ensureMasterTitleAudioBackend();
		modRuntime.selectLaunchOwners(null);
		modCards = null;
		playingCard = null;
		ModuleResolutionService.LaunchPolicy policy =
				configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)
						? ModuleResolutionService.LaunchPolicy.DETERMINISTIC
						: ModuleResolutionService.LaunchPolicy.STANDARD;
		ModuleResolutionService.PreparedLaunch preparedLaunch =
				moduleResolutionService.prepareLaunch(policy);
		MasterTitleScreen screen = new MasterTitleScreen(configService,
				new com.openggf.game.launch.LaunchProfileStore(
						configService, moduleResolutionService, preparedLaunch),
				masterTitleEntries(),
				cue -> {
					audioManager.playSfx(cue.sfxName());
					if (cue == MasterTitleScreen.AudioCue.CONFIRM && touchControls != null && inputHandler != null
							&& InputHandlerInternalAccess.touchPresentation(inputHandler)) touchPulse();
				});
		screen.setModCoverProvider(com.openggf.mods.ui.ShelfCover::card);
		screen.setPlaybackSelectionMemory(playbackSelection);
		if (achievements != null) screen.setAchievements(achievements, new com.openggf.mods.ui.AchievementScenes());
		screen.setCoopStarts(coopStarts);
		if (PlatformRuntime.capabilities().editors()) {
			screen.setEditorProjectsOpenHandler(editorProjects::openHub);
			screen.setCoopProjects(new com.openggf.editor.project.CoopProjects());
		}
		suspension.installCard(screen, suspensionEffects);
		if (takesFilesAtTitle()) TitleContentImportAccess.bind(screen, this::openContentImport);
		screen.setEnabledModsByGame(enabledTitleModsByGame());
		screen.setModsToGetBack(ModSubsystem.current().modsToGetBack());
		screen.setModSettingsHostSupplier(this::modSettingsHost);
		com.openggf.game.MasterTitleCatalog.bind(screen, this::masterTitleEntries);
		boolean modsAtBoot = ModSubsystem.current().policy().mayScanAtBoot();
		if (ModSubsystem.isPlayer(PlatformRuntime.host()) && !configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)) {
			screen.setModManagerScreenFactory(font -> new com.openggf.isolation.SessionScreen(font, romManager, audioManager,
					sharedLevels == null ? null : file -> contentImportScreen.drop(List.of(file))));
		} else if (modsAtBoot && !(PlatformRuntime.host() instanceof WorkerHost)) {
			screen.setModManagerScreenFactory(font -> ModSubsystem.current().createManager(font));
			screen.setModManagerApplyHandler(() -> {
				String selectedId = TitleContentImportAccess.reloadSelection(screen);
				reloadExternalContentAtTitle();
				if (selectedId != null) TitleContentImportAccess.reopenMods(masterTitleScreen, selectedId);
			});
			screen.setModLevelsPlayHandler(this::playInstalledLevels);
		}
		// Built-in extras come first; each launches its host game, not a game of its own.
		List<com.openggf.game.nativemenu.NativeExtra> extras =
				com.openggf.game.BuiltInNativeExtras.available(romManager);
		List<com.openggf.mods.code.OwnedTitleEntry> titleEntries =
				modsAtBoot ? List.copyOf(modRuntime.titleEntries()) : List.of();
		screen.setModTitleOpener(owner -> {
			var entry = titleEntries.stream().filter(e -> e.ownerModId().equals(owner)).findFirst();
			if (entry.isEmpty()) screen.showModLaunchError(owner);
			else gameLoop.requestTitleEntryOpen(() -> openTitleEntryScene(entry.get(), screen.availableStockGames()));
		});
		List<String> extraLabels = new ArrayList<>();
		for (var extra : extras) extraLabels.add(extra.label());
		for (var entry : titleEntries) extraLabels.add(entry.displayLabel());
		if (!extraLabels.isEmpty()) {
			screen.setTitleEntries(extraLabels, !extras.isEmpty(), (games, index) -> {
				if (index < extras.size()) gameLoop.requestNativeExtraOpen(extras.get(index));
				else gameLoop.requestTitleEntryOpen(
						() -> openTitleEntryScene(titleEntries.get(index - extras.size()), games));
			});
		}
		int multiplayerEntry = -1;
		// Time Attack opens solo-only where the host has no multiplayer; only its online setup is gated.
		for (int i = 0; i < titleEntries.size() && PlatformRuntime.capabilities().multiplayer(); i++)
			if (MULTIPLAYER_MOD_ID.equals(titleEntries.get(i).ownerModId())) multiplayerEntry = extras.size() + i;
		if (PlatformRuntime.host() instanceof WorkerHost) screen.useFixedLibrary();
		else {
			screen.setSetupGuideSession(setupGuideSession, multiplayerEntry);
			if (PlatformRuntime.host() != null) screen.setAppUpdates(PlatformRuntime.host().updates());
		}
		return screen;
	}

	private Map<MasterTitleScreen.GameEntry, List<String>> enabledTitleModsByGame() {
		Map<MasterTitleScreen.GameEntry, List<String>> names =
				new java.util.EnumMap<>(MasterTitleScreen.GameEntry.class);
		var subsystem = ModSubsystem.current();
		var trusted = subsystem.trustedCodeOwners();
		var rejected = modRuntime == null ? java.util.Set.<String>of()
				: modRuntime.rejectedOwners().keySet();
		var failed = modRuntime == null ? java.util.Set.<String>of()
				: modRuntime.registrationFailures().keySet();
		var disabled = modRuntime == null ? java.util.Set.<String>of()
				: modRuntime.runtimeDisabledOwners();
		for (MasterTitleScreen.GameEntry game : MasterTitleScreen.GameEntry.values()) {
			List<String> gameNames = new ArrayList<>();
			for (var descriptor : subsystem.processCatalog().effective().orderedEnabled()) {
				var manifest = descriptor.manifest();
				if (manifest.type() != com.openggf.mods.ModType.PATCH
						|| modCards != null && !modCards.stockOwner(manifest.id())
						|| !(game.gameId.equals(manifest.baseGame()) || "any".equals(manifest.baseGame()))
						|| descriptor.containsCode() && !trusted.contains(manifest.id())
						|| rejected.contains(manifest.id()) || failed.contains(manifest.id())
						|| disabled.contains(manifest.id())) continue;
				gameNames.add(descriptor.displayName());
			}
			names.put(game, List.copyOf(gameNames));
		}
		return names;
	}

	private void ensureMasterTitleAudioBackend() {
		if (!configService.getBoolean(SonicConfiguration.AUDIO_ENABLED)) {
			return;
		}
		if (!audioBackendInitialized) {
			audioManager.setBackend(new com.openggf.audio.HostAudioBackend(configService, profiler, audioManager, audioManager, PlatformRuntime.host()));
			audioBackendInitialized = true;
		} else {
			audioManager.ensurePresentationSink();
		}
	}

	private List<com.openggf.game.MasterTitleEntry> masterTitleEntries() {
		// This menu's reader is distinct from the in-game async writer.
		com.openggf.game.save.SessionSaveRequests.flushPendingSaves();
		List<com.openggf.game.MasterTitleEntry> entries = new ArrayList<>();
		for (MasterTitleScreen.GameEntry game : MasterTitleScreen.GameEntry.values()) {
			if (!game.cartridge()) continue;
			entries.add(new com.openggf.game.MasterTitleEntry.Stock(game));
		}
		for (GameId hosted : GameModuleRegistry.hostedMediaGames()) {
			entries.add(com.openggf.game.MasterTitleEntry.Hosted.of(hosted));
		}
		SaveManager saves = new SaveManager(com.openggf.game.save.SavePaths.root());
		for (com.openggf.mods.ModDescriptor descriptor
				: ModSubsystem.current().processCatalog().effective().orderedEnabled()) {
			String owner = descriptor.manifest().id();
			if (modRuntime.runtimeDisabledOwners().contains(owner)) continue;
			if (modCards != null && modCards.game(owner) != null) entries.add(modCards.game(owner));
			if (com.openggf.catalog.StockGameCatalog.isStockCode(owner) || !modRuntime.standaloneModules().containsKey(owner)) continue;
			boolean canContinue = false;
			try {
				SaveSlotSummary summary = saves.readSlotSummary(owner, 1);
				canContinue = summary.isLoadable()
						&& validStandaloneTitlePayload(owner, summary.payload());
			} catch (IOException failure) {
				LOGGER.log(java.util.logging.Level.WARNING,
						"Failed to inspect standalone Continue slot for " + owner, failure);
			}
			entries.add(new com.openggf.game.MasterTitleEntry.Standalone(
					owner, descriptor.displayName(), canContinue));
		}
		return List.copyOf(entries);
	}

	private boolean validStandaloneTitlePayload(String owner, Map<String, Object> payload) {
		try {
			StandaloneSavePayload parsed = parseStandalonePayload(payload);
			GameModule module = modRuntime.prepareStandaloneModule(owner).orElseThrow(() ->
					new IOException("Standalone module is unavailable"));
			validateStandaloneTeam(module, parsed.team());
			validateStandaloneLocation(module, parsed.zone(), parsed.act());
			return true;
		} catch (IOException | RuntimeException invalid) {
			return false;
		}
	}

	private boolean preparePresentationForLaunch(GameModule module) {
		return preparePresentationForLaunch(module, null);
	}

	private boolean preparePresentationForLaunch(GameModule module, String standaloneOwner) {
		try {
			if (configuredHeadlessSession) {
				if (!audioManager.hasInstalledBackend(configuredHeadlessBackend)) {
					throw new IllegalStateException("Configured headless audio backend was replaced");
				}
				// A runtime reset closes the sink, not the caller-owned offline backend.
				audioManager.ensurePresentationSink();
			} else if (configService.getBoolean(SonicConfiguration.AUDIO_ENABLED)) {
				audioManager.setBackendForLaunch(new com.openggf.audio.HostAudioBackend(configService, profiler, audioManager, audioManager, PlatformRuntime.host()));
			}
			ModSubsystem subsystem = ModSubsystem.current();
			// Muting speaker output does not remove creator asset identity. Level
			// initialization and object callbacks still route exact namespaced
			// tracks/SFX through the launch-owned port, so prepare that port for
			// every content-enabled session even when no device backend is opened.
			if (subsystem.policy().mayUseInSession()) {
				subsystem.beginNormalSession(audioManager.outputSampleRate(), module.getGameCode());
			}
			return true;
		} catch (RuntimeException error) {
			LOGGER.severe("Failed to prepare external presentation content: " + error.getMessage());
			ModSubsystem.current().returnToTitle();
			audioManager.resetState();
			if (standaloneOwner != null) showStandaloneLaunchError(standaloneOwner);
			else showStartupRomError("Failed to initialize audio or mod presentation content.");
			return false;
		}
	}

	private boolean maybeGenerateDonatedDataSelectImagesBeforeStartupMode(GameModule module) {
		boolean crossGameEnabled = configService.getBoolean(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED);
		String donorCode = configService.getString(SonicConfiguration.CROSS_GAME_SOURCE);
		boolean s3kConfiguredDonor = "s3k".equalsIgnoreCase(donorCode) || "custom".equalsIgnoreCase(donorCode);
		if (module == null || !crossGameEnabled || !s3kConfiguredDonor || !CrossGameFeatureProvider.isS3kDonorActive()) {
			return false;
		}
		Optional<DonatedDataSelectWarmupTask> warmup = module.getDonatedDataSelectWarmupTask();
		if (warmup.isEmpty()) {
			return false;
		}
		DonatedDataSelectWarmupTask task = warmup.orElseThrow();
		task.start();
		pumpRenderThreadTasksUntilSettled(task::isRunning);
		return true;
	}

	private void pumpRenderThreadTasksUntilSettled(java.util.function.BooleanSupplier generationRunning) {
		if (generationRunning == null) {
			return;
		}
		while (generationRunning.getAsBoolean()) {
			graphicsManager.runPendingRenderThreadTasks();
			Thread.onSpinWait();
		}
		graphicsManager.runPendingRenderThreadTasks();
	}

	private void enterConfiguredStartupMode(GameDataSource media) {
		if (ModSceneLauncher.openStartupScene(gameLoop, configService, window, graphicsManager,
				(int) realWidth, (int) realHeight)) {
			return;
		}
		if (!configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)
				&& ModSubsystem.current().developmentBaseGame().isPresent()) {
			var start = com.openggf.mods.DevelopmentAct.configured(GameServices.module());
			if (start.isPresent()) {
				var act = start.orElseThrow();
				gameLoop.startLevelDirectly(act.zoneIndex(), act.actIndex());
				return;
			}
		}
		if (PlatformRuntime.host() instanceof WorkerHost || ModSubsystem.current().developmentBaseGame().isPresent()) {
			// This process was started to play one selection. Levels in it have no other Play of their own.
			String game = GameServices.module().getGameId().code();
			var levels = ModSubsystem.current().ownLevelsFor(game);
			if (levels.isPresent()) {
				ownLevelsOnly = PlatformRuntime.host() instanceof WorkerHost;
				startOwnLevels(levels.orElseThrow(), game, media);
				return;
			}
		}
		boolean titleScreenOnStartup = configService.getBoolean(SonicConfiguration.TITLE_SCREEN_ON_STARTUP);
		boolean levelSelectOnStartup = configService.getBoolean(SonicConfiguration.LEVEL_SELECT_ON_STARTUP);
		if (titleScreenOnStartup) {
			gameLoop.initializeTitleScreenMode();
		} else if (levelSelectOnStartup
				&& (GameServices.module() == null || !GameServices.module().suppressesLevelSelect())) {
			gameLoop.initializeLevelSelectMode();
		} else if (com.openggf.game.internal.HostedGameMedia.of(GameServices.module()) != null) {
			// The session already opened its media. There may be no cartridge at all.
			gameLoop.startLevelDirectly(0, 0);
		} else {
			loadDefaultStartingLevel(true);
		}
	}

	void loadDefaultStartingLevel(boolean requireRom) {
		if (requireRom && !romManager.isRomAvailable()) {
			return;
		}
		try {
			levelManager.loadZoneAndActForFreshRuntime(0, 0);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	private void launchGameplayFromDataSelect(com.openggf.game.dataselect.DataSelectAction action) {
		try {
			com.openggf.game.dataselect.NativeDataSelectLaunchFlow.launch(
					action, EngineServices.current(), gameLoop, dataSelectLaunchHost());
		} catch (TeamUnavailable unavailable) {
			showTeamUnavailable(unavailable);
		}
	}

	private com.openggf.game.dataselect.NativeDataSelectLaunchFlow.Host dataSelectLaunchHost() {
		return new com.openggf.game.dataselect.NativeDataSelectLaunchFlow.Host() {
			@Override public ModuleResolutionService.PreparedLaunch prepareLaunch() {
				return moduleResolutionService.prepareLaunch(ModuleResolutionService.LaunchPolicy.STANDARD);
			}
			@Override public GameModule resolve(ModuleResolutionService.PreparedLaunch launch,
					GameModule root, GameplayLaunchRequest request) {
				return consumePatchResolution(moduleResolutionService.resolveForLaunchResult(launch, root, request), true);
			}
			@Override public RuntimeException unavailableCharacter(String owner, String message, RuntimeException cause) {
				return new com.openggf.mods.code.ModRegistrationException(owner,
						"MOD_LAUNCH_CHARACTER_UNAVAILABLE", message, null, cause);
			}
			@Override public void initialize(GameplayModeContext gameplay) {
				initializeGameplayRuntime(gameplay, true);
			}
		};
	}

	/** Package-visible no-render seam for data-select patch relaunch integration tests. */
	GameplayModeContext openDataSelectPatchSession(
			com.openggf.game.save.SaveSessionContext saveContext,
			List<String> availableCharacters,
			ModuleResolutionService.PreparedLaunch preparedLaunch) {
		return com.openggf.game.dataselect.NativeDataSelectLaunchFlow.openSession(
				saveContext, availableCharacters, preparedLaunch, dataSelectLaunchHost());
	}

	/** Starts a run a mod scene launched; a load failure returns to the scene. */
	void startSceneHostedRun(com.openggf.mods.run.RunSpec spec) {
		boolean loaded;
		try {
			loaded = launchHostedRunSession(spec, message -> LOGGER.warning("Scene run failed to load: " + message));
		} catch (ModFaultBoundary.CallbackAborted aborted) {
			throw aborted;
		} catch (RuntimeException failure) {
			LOGGER.log(java.util.logging.Level.WARNING, "Scene run failed to load", failure);
			loaded = false;
		}
		if (!loaded) {
			gameLoop.endHostedRunAfterFailedLaunch(true);
		}
	}

	/**
	 * Opens a stock, non-saving gameplay session for the hosted run of {@code spec} and loads
	 * its starting act. The session admits no mod gameplay content, so its simulation is the
	 * shipped game's; the run's host participates only through its {@code RunHost} callbacks.
	 * Starting from the master title or a mod scene with no ROM loaded, this performs the
	 * ROM-load / module-detection bootstrap that {@link #initializeGame()} performs.
	 */
	private boolean launchHostedRunSession(com.openggf.mods.run.RunSpec spec,
			java.util.function.Consumer<String> romError) {
		refreshLaunchSessionCachedConfig();
		applyResolvedDisplayDimensions();
		configService.setConfigValue(SonicConfiguration.DEFAULT_ROM, spec.gameId());

		if (masterTitleScreen != null) {
			masterTitleScreen.cleanup();
			masterTitleScreen = null;
		}
		resetGameplayRuntime();

		GameModule rootModule;
		GameDataSource dataSource;
        var hosted = com.openggf.game.launch.HostedMediaLaunch.hostedGame(spec.gameId());
        if (hosted.isPresent()) {
            try {
                var opened = hostedMediaLaunch.openSession(hosted.get(), configService);
                rootModule = opened.module();
                dataSource = opened.source();
            } catch (IOException e) {
                romError.accept("Failed to load media for run launch: " + e.getMessage());
                return false;
            }
        } else try {
            Rom rom = romManager.getRom();
			var detectedModule = romDetectionService.detectAndCreateModule(rom);
			if (detectedModule.isEmpty()) {
				romError.accept("ROM not recognized or corrupt for run: " + spec.gameId());
				return false;
			}
			rootModule = detectedModule.orElseThrow();
			dataSource = StockGameDataSources.pinned(rom, rootModule);
		} catch (IOException e) {
			romError.accept("Failed to load ROM for run launch: " + e.getMessage());
			return false;
		}

		SelectedTeam team = new SelectedTeam(spec.character(), List.of());
		com.openggf.game.save.SaveSessionContext saveContext = com.openggf.game.save.SaveSessionContext.noSave(
				spec.gameId(), team, spec.zone(), spec.act());

		GameModule module = resolveHostedRunModule(rootModule, spec);
		ModSubsystem.disableCurrentSessionForDeterminism();
		if (!preparePresentationForLaunch(module)) {
			return false;
		}
		if (spec.kind() == com.openggf.mods.run.TrackKind.ARENA)
			return HostedArenaLaunch.open(gameLoop, spec, new com.openggf.game.nativemenu.NativeMenuHostContext(
					EngineServices.current(), module, gameLoop.getInputHandler(), this::publishHostedArenaMode));
		GameplayModeContext gameplay = SessionManager.openGameplaySession(
				rootModule, module, dataSource, saveContext);
		initializeGameplayRuntime(gameplay, false);
		// The run policy is fixed before the level loads so every object sees it.
		gameplay.beginSceneRun(spec.policy(), spec.zone(), spec.act(), MULTIPLAYER_MOD_ID.equals(gameLoop.modSceneHost.ownerModId()));
		gameLoop.hostedRuns.armAreaSpawn(levelManager);
		if (hosted.isPresent() && !spec.policy().returnsToHostOnActCompletion()) {
			gameLoop.startLevelDirectly(spec.zone(), spec.act());
		} else {
			loadLevelFromDataSelect(spec.zone(), spec.act());
			gameLoop.setGameMode(GameMode.LEVEL);
		}

		// loadLevelFromDataSelect -> levelManager.loadZoneAndAct(...) bypasses
		// GameLoop.doZoneAct (the mid-game zone-transition path that announces the
		// level for a retry), so announce it explicitly for this fresh launch.
		gameLoop.announceHostedRunLevelReady(false);
		return true;
	}

	private void publishHostedArenaMode(GameplayModeContext gameplay) {
		initializeGameplayRuntime(gameplay, false);
		var spec = gameLoop.hostedRuns.spec();
		gameplay.beginSceneRun(spec.policy(), spec.zone(), spec.act(), MULTIPLAYER_MOD_ID.equals(gameLoop.modSceneHost.ownerModId()));
	}

	/** The determinism fingerprint a hosted run of {@code gameId} reports; empty without its ROM. */
	private Optional<String> fingerprintForGame(String gameId) {
		try {
			Rom rom = romManager.getSecondaryRom(gameId);
			return rom == null ? Optional.empty() : Optional.of(
					com.openggf.mods.run.DeterminismFingerprint.ofThisBuild(rom.calculateChecksum()).asString());
		} catch (IOException | RuntimeException e) {
			LOGGER.log(java.util.logging.Level.FINE, "No determinism fingerprint for " + gameId, e);
			return Optional.empty();
		}
	}

	/** A hosted run's module: the stock game with built-in patches only (no mod content). */
	GameModule resolveHostedRunModule(GameModule rootModule, com.openggf.mods.run.RunSpec spec) {
		return moduleResolutionService.resolveForLaunch(rootModule,
				new GameplayLaunchRequest(spec.gameId(), spec.character(), List.of()),
				ModuleResolutionService.LaunchPolicy.DETERMINISTIC);
	}

	/**
	 * Shows the mod scene that launched the run which just ended. The gameplay session is torn
	 * down as for a return to the master title, but the suspended scene is resumed instead.
	 */
	void returnToHostScene(com.openggf.mods.run.RunEndReason reason) {
		gameLoop.tearDownGameplayForReturn();
		resetGameplayRuntime();
		gameLoop.setGameplayMode(null);
		this.gameplayMode = null;
		refreshLaunchSessionCachedConfig();
		applyResolvedDisplayDimensions();
		if (!gameLoop.modSceneHost.isOpen()) {
			returnToMasterTitleScreen();
			return;
		}
		gameLoop.setGameMode(GameMode.MOD_SCENE);
		try {
			gameLoop.modSceneHost.resume(reason);
		} catch (ModFaultBoundary.CallbackAborted aborted) {
			throw aborted;
		} catch (RuntimeException failure) {
			LOGGER.log(java.util.logging.Level.WARNING, "Mod scene failed to resume; returning to the master title", failure);
			gameLoop.returnToMasterTitle();
			return;
		}
		FadeManager fadeManager = graphicsManager.getFadeManager();
		// A scene that launched its next run while resuming keeps the screen black for it.
		if (fadeManager != null && !gameLoop.hostedRunLaunchPending()) {
			fadeManager.startFadeFromBlack(null);
		}
	}

	/** The scene and its pointer mapping keep the game picture width across runs, even when the title is wider. */
	void openTitleEntryScene(com.openggf.mods.code.OwnedTitleEntry entry, List<String> availableGames) {
		selectModCard(entry.ownerModId());
		if (masterTitleScreen != null) {
			masterTitleScreen.cleanup();
			masterTitleScreen = null;
		}
		ModSceneLauncher.openTitleEntryScene(gameLoop, window, graphicsManager,
				(int) realWidth, (int) realHeight, entry,
				new SceneRunLauncher(gameLoop, entry.scene()::guard, availableGames,
						this::startSceneHostedRun, this::returnToHostScene, this::fingerprintForGame));
	}

	private static List<String> stockCharacters(String gameId) {
		return com.openggf.game.dataselect.NativeDataSelectLaunchFlow.stockCharacters(gameId);
	}

	static Optional<com.openggf.game.save.SaveReason> dataSelectLaunchSaveReason(
			com.openggf.game.dataselect.DataSelectActionType actionType) {
		return com.openggf.game.dataselect.NativeDataSelectLaunchFlow.saveReason(actionType);
	}

	private void loadLevelFromDataSelect(int zone, int act) {
		try {
			levelManager.loadZoneAndActForFreshRuntime(zone, act);
		} catch (IOException e) {
			throw new java.io.UncheckedIOException("Failed to load zone " + zone + " act " + act + " from data select", e);
		}
	}

	static com.openggf.game.save.SaveSessionContext createDataSelectSaveContext(
			GameModule module, com.openggf.game.dataselect.DataSelectAction action, SaveManager saveManager) {
		return createDataSelectSaveContext(module, action, loadDataSelectPayload(module, action, saveManager));
	}

	static com.openggf.game.save.SaveSessionContext createDataSelectSaveContext(
			GameModule module, com.openggf.game.dataselect.DataSelectAction action, Map<String, Object> payload) {
		return com.openggf.game.dataselect.NativeDataSelectLaunchFlow.saveContext(module, action, payload);
	}

	static Map<String, Object> loadDataSelectPayload(
			GameModule module, com.openggf.game.dataselect.DataSelectAction action, SaveManager saveManager) {
		return com.openggf.game.dataselect.NativeDataSelectLaunchFlow.loadPayload(module, action, saveManager);
	}

	static void restoreGameplayModeFromDataSelectPayload(GameplayModeContext gameplayMode, Map<String, Object> payload) {
		com.openggf.game.dataselect.NativeDataSelectLaunchFlow.restoreProgress(gameplayMode, payload);
	}

	public void toggleEditorPlaytestMode() {
		if (!PlatformRuntime.capabilities().editors()) return;
		if (getCurrentGameMode() == GameMode.EDITOR) {
			stageplay.deactivate();
			routeTapes.deactivate();
			spriteStudio.deactivate();
			resumePlaytestFromEditor();
			return;
		}
		if (getCurrentGameMode() != GameMode.LEVEL) {
			return;
		}
		boolean traceActive = TraceSessionLauncher.active() != null;
		if (!editorEntryAllowed(isEditorEnabled() || editorProjectPlaytestActive, traceActive)) {
			if (traceActive) {
				LOGGER.warning("Editor entry is unavailable during an active trace session.");
			}
			return;
		}
		AbstractPlayableSprite player = resolveMainPlayableSprite();
		if (player == null) {
			return;
		}
		EditorPlaytestStash stash = capturePlaytestStash(player);
		enterEditorFromCurrentPlayer(stash, player.getCentreX(), player.getCentreY());
	}

	public static boolean editorEntryAllowed(boolean editorEnabled, boolean traceActive) {
		return editorEnabled && !traceActive;
	}

	private boolean isEditorEnabled() {
		return PlatformRuntime.capabilities().editors() && configService.getBoolean(SonicConfiguration.EDITOR_ENABLED);
	}

	private void bindNativeGameplayMode(GameplayModeContext context) {
		bindGameplayMode(context);
		// A recording restart can resolve a new aspect after a resize on the hub.
		if (realWidth != configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS)) {
			applyResolvedDisplayDimensions();
		}
	}

	private void bindGameplayMode(GameplayModeContext gameplayMode) {
		this.gameplayMode = gameplayMode;
		this.camera = gameplayMode.getCamera();
		this.spriteManager = gameplayMode.getSpriteManager();
		this.levelManager = gameplayMode.getLevelManager();
		this.levelManager.setEditorSaveManager(editorSaveManager);
		gameLoop.setGameplayMode(gameplayMode);
	}

	private void bindEditorLevelView(Level editorLevel,
	                                 short minX,
	                                 short maxX,
	                                 short minY,
	                                 short maxY) {
		EditorModeContext editorMode = SessionManager.getCurrentEditorMode();
		if (editorMode == null || !editorMode.isEditorRuntimeReady()) {
			throw new IllegalStateException("Editor mode is not ready for level rendering.");
		}
		Camera editorCamera = editorMode.getCamera();
		SpriteManager editorSprites = editorMode.getSpriteManager();
		LevelManager editorLevelManager = editorMode.getLevelManager();
		editorLevelManager.setEditorSaveManager(editorSaveManager);
		editorLevelManager.restoreEditorLevelView(editorLevel);
		editorCamera.setMinX(minX);
		editorCamera.setMaxX(maxX);
		editorCamera.setMinY(minY);
		editorCamera.setMaxY(maxY);
		this.camera = editorCamera;
		this.spriteManager = editorSprites;
		this.levelManager = editorLevelManager;
	}

	private void ensureRuntimeBound() {
		if (gameplayMode != null) {
			return;
		}
		GameplayModeContext currentGameplayMode = SessionManager.getCurrentGameplayMode();
		if (currentGameplayMode == null) {
			throw new IllegalStateException("No active gameplay mode");
		}
		bindGameplayMode(currentGameplayMode);
	}

	private AbstractPlayableSprite resolveMainPlayableSprite() {
		ensureRuntimeBound();
		String mainCode = ActiveGameplayTeamResolver.resolveMainCharacterCode(configService);
		var sprite = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, mainCode);
		if (sprite instanceof AbstractPlayableSprite playable) {
			return playable;
		}
		return null;
	}

	private EditorPlaytestStash capturePlaytestStash(AbstractPlayableSprite player) {
		boolean facingRight = player.getDirection() != Direction.LEFT;
		int shieldState = player.getShieldType() == null ? 0 : player.getShieldType().ordinal() + 1;
		return new EditorPlaytestStash(
				player.getCentreX(),
				player.getCentreY(),
				player.getXSpeed(),
				player.getYSpeed(),
				facingRight,
				player.getRingCount(),
				shieldState);
	}

	private void prepareMutableEditorLevel() {
		Level currentLevel = levelManager.getCurrentLevel();
		if (currentLevel == null) {
			return;
		}

		MutableLevel mutableLevel = currentLevel instanceof MutableLevel existing
				? existing
				: MutableLevel.snapshot(currentLevel);
		if (mutableLevel != currentLevel) {
			levelManager.setLevel(mutableLevel);
		}
		levelEditorController.attachLevel(mutableLevel);
		levelEditorController.setPersistenceStatus(editorSaveManager.lastApplyResult());
		GameModule editorModule = GameServices.module();
		levelEditorController.configureNativeSpawnEditing(
				editorModule.createObjectRegistry(), editorModule.getObjectPlacementEncoding());
	}

	private void primeEditorSelection(int playerX, int playerY) {
		Level currentLevel = levelManager.getCurrentLevel();
		if (currentLevel == null) {
			return;
		}

		int blockIndex = levelManager.getBlockIdAt(playerX, playerY);
		if (blockIndex < 0 || blockIndex >= currentLevel.getBlockCount()) {
			return;
		}

		levelEditorController.selectBlock(blockIndex);
		levelEditorController.selectChunk(0);
	}

	public LevelEditorController getLevelEditorController() {
		return levelEditorController;
	}

	public void syncEditorState() {
		EditorModeContext editorMode = SessionManager.getCurrentEditorMode();
		if (editorMode == null) {
			return;
		}

		EditorCursorState cursor = levelEditorController.worldCursor();
		editorMode.setCursor(cursor);

		editorCanvasCamera.setNativeSize((int) projectionWidth, (int) realHeight);
		editorCanvasCamera.follow(levelEditorController, camera, editorProjects.document() != null, shownEditorProject != null);
	}

	private void reshape(int width, int height) {
		int nativeH = (int) realHeight;  // 224

		displayScaling = configService.getString(SonicConfiguration.DISPLAY_SCALING);
		boolean edgeToEdge = window != null && window.edgeToEdge();
		safeMenuViewport = edgeToEdge && usesSafeMenuViewport();
		var safe = window == null || (edgeToEdge && !safeMenuViewport)
				? HostWindow.Insets.NONE : window.safeArea();
		int logicalWidth = safeMenuViewport
				? DisplayViewport.menuLogicalWidth(width, height, safe, (int) realWidth, nativeH)
				: (int) realWidth;
		projectionWidth = logicalWidth;
		graphicsManager.setProjectionWidth(logicalWidth);
		if (masterTitleScreen != null) {
			masterTitleScreen.setViewportWidth(logicalWidth);
		}
		boolean integer = !safeMenuViewport && !"FIT".equals(displayScaling);
		var bounds = DisplayViewport.fitInSafeArea(width, height, safe, logicalWidth, nativeH, integer, edgeToEdge);
		viewportX = bounds.x();
		viewportY = bounds.y();
		viewportWidth = bounds.width();
		viewportHeight = bounds.height();
		glViewport(viewportX, viewportY, viewportWidth, viewportHeight);

		// Cache viewport dimensions in GraphicsManager
		graphicsManager.setViewport(viewportX, viewportY, viewportWidth, viewportHeight);

		// Setup orthographic projection - stored for shader access
		OrthoMatrix.ortho2D(matrixBuffer, 0, (float) projectionWidth, 0, (float) realHeight);
	}

	private boolean usesSafeMenuViewport() {
		// Preview the level's scale, even when Settings itself uses a shorter inset viewport.
		if (touchEditor() != null) return false;
		return touchPauseSettings != null
				|| (!gameplayLaunchInProgress
						&& (getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN
								|| getCurrentGameMode() == GameMode.LEGAL_DISCLAIMER));
	}

	private void restoreGameplayProjectionWidth() {
		projectionWidth = realWidth;
		graphicsManager.setProjectionWidth((int) projectionWidth);
		if (safeMenuViewport) {
			if (window != null && surfaceAvailable && !contextLost) {
				reshape(windowWidth, windowHeight);
			} else {
				safeMenuViewport = false;
			}
		}
	}

	private void syncSafeMenuViewport() {
		if (window != null && window.edgeToEdge() && safeMenuViewport != usesSafeMenuViewport()) {
			cancelTouch();
			if (surfaceAvailable && !contextLost) {
				reshape(windowWidth, windowHeight);
			} else {
				safeMenuViewport = usesSafeMenuViewport();
				int logicalWidth = safeMenuViewport
						? DisplayViewport.menuLogicalWidth(windowWidth, windowHeight, window.safeArea(),
								(int) realWidth, (int) realHeight)
						: (int) realWidth;
				projectionWidth = logicalWidth;
				graphicsManager.setProjectionWidth(logicalWidth);
			}
		}
	}

	static Integer computeIntegerScaleUpperBound(int nativeW, int nativeH, HostWindow.Size vidmode) {
		if (vidmode == null) {
			return null;
		}
		return computeIntegerScaleUpperBound(nativeW, nativeH, vidmode.width(), vidmode.height());
	}

	static Integer computeIntegerScaleUpperBound(int nativeW, int nativeH, int modeW, int modeH) {
		if (nativeW <= 0 || nativeH <= 0 || modeW <= 0 || modeH <= 0) {
			return null;
		}
		return Math.max(1, Math.min(modeW / nativeW, modeH / nativeH));
	}

	/** Set by hosts whose sound device may be driven from a second thread. */
	public static final String AUDIO_THREAD_PROPERTY = "openggf.audio.presentationThread";

	private void loop() {
		com.openggf.audio.AudioManagerInternalAccess.setPresentationThread(audioManager, Boolean.getBoolean(AUDIO_THREAD_PROPERTY));
		try {
			runLiveFrames();
		} finally {
			PerformanceReport.cancel();
			com.openggf.audio.AudioManagerInternalAccess.setPresentationThread(audioManager, false);
		}
	}

	private void runLiveFrames() {
		var diagnostics = FrameDiagnostics.current();
		if (diagnostics != null) diagnostics.restart(System.nanoTime());
		liveFrames = createLiveFrameRuntime(new LiveEndpoints(this::renderScheduledFrame, window::swapBuffers,
				window::swapInterval, () -> {
					var output = window.output();
					return new DisplayOutput(output.epoch(), (int) Math.round(output.refreshHz()),
							(int) Math.round(output.presentationCeilingHz()), (int) Math.round(output.placementRefreshHz()));
				},
				() -> com.openggf.audio.AudioManagerInternalAccess.speakerRateRegulated(audioManager), System::nanoTime));
		while (!window.shouldClose()) {
			pollWindowEvents();
			gameLoop.modSceneHost.flushClipboardWrites();
			if (window.shouldClose()) break;
			if (hostSuspended()) {
				var report = PerformanceReport.active();
				if (report != null) report.play(false, 0);
				window.waitWhileSuspended();
				if (diagnostics != null) diagnostics.restart(System.nanoTime());
				continue;
			}
			inputHandler.pollPhysicalGamepads();
			double frameRate = FrameRateResolver.simulation(configService);
			if (frameRate != requestedFrameRate) {
				window.requestFrameRate(frameRate);
				requestedFrameRate = frameRate;
			}
			boolean modeChanged = window.applyDisplayMode(
					com.openggf.configuration.DisplaySettingsTrial.forConfig(configService).windowMode());
			if (modeChanged || !java.util.Objects.equals(displayScaling,
					configService.getString(SonicConfiguration.DISPLAY_SCALING))) {
				FramebufferDimensions framebuffer = readCurrentFramebufferDimensions();
				windowWidth = framebuffer.width(); windowHeight = framebuffer.height();
				reshape(windowWidth, windowHeight);
			}
			// Work, capture backpressure and swap time count against this absolute deadline.
			waitForFrameDeadline(liveFrames.iterate().wakeAtNanos());
			if (diagnostics != null) reportIteration(diagnostics, (int) Math.round(frameRate));
		}
		if (schedulingRegistry != null) schedulingRegistry.deregisterPostRestoreCallback("live-scheduling");
	}

	private void reportIteration(FrameDiagnostics diagnostics, int hz) {
		diagnostics.iteration(hz);
		if (diagnostics.due(System.nanoTime())) {
			var stats = liveFrames.statistics();
			diagnostics.report(System.nanoTime(), "region=" + stats.regionHz()
					+ " services=" + stats.services() + " pictures=" + stats.pictures()
					+ " discardedWallNanos=" + stats.discardedWallNanos()
					+ " width=" + (int) projectionWidth + " interpolation=" + stats.interpolation()
					+ " fm=" + configService.getString(SonicConfiguration.AUDIO_FM_CORE)
					+ " rewind=" + configService.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED)
					+ " budget=" + configService.getString(SonicConfiguration.REWIND_BUDGET_SCOPE)
					+ " scale=" + configService.getString(SonicConfiguration.DISPLAY_SCALING)
					+ " " + com.openggf.audio.AudioManagerInternalAccess.speakerDiagnostics(audioManager));
		}
	}

	/** Window, device and clock endpoints the live runtime drives; tests substitute fakes. */
	record LiveEndpoints(java.util.function.Consumer<LivePictureRequest> render, Runnable swap,
			java.util.function.IntConsumer swapInterval, java.util.function.Supplier<DisplayOutput> output,
			java.util.function.BooleanSupplier speakerRegulated, java.util.function.LongSupplier clock) { }

	private void updateReportScene(PerformanceReport report, LiveEndpoints endpoints) {
		boolean playing = getCurrentGameMode() == GameMode.LEVEL && !paused && !gameLoop.isPaused()
				&& touchPause == null && levelManager != null;
		if (playing && report.needsScene()) {
			var mods = ModSubsystem.current();
			var module = GameServices.module();
			int zone = levelManager.getCurrentZone();
			var registry = module.getZoneRegistry();
			String name = registry != null && zone >= 0 && zone < registry.getZoneCount()
					? registry.getZoneName(zone) : null;
			report.scene(ReportScene.describe(module.getGameId(), name,
					levelManager.getCurrentZone(), levelManager.getCurrentAct(),
					(int) projectionWidth, (int) realHeight, viewportWidth, viewportHeight,
					configService, mods == null ? "none" : mods.enabledModSummary()),
					FrameRateResolver.simulation(configService), FrameRateResolver.presentation(configService,
							endpoints.output().get().presentationCeilingHz()));
		}
		report.play(playing, liveFrames.statistics().skippedPictures());
	}

	/** Same live coordinator for the window host and isolated production-path tests. */
	LiveFrameRuntime createLiveFrameRuntime(LiveEndpoints endpoints) {
		var diagnostics = FrameDiagnostics.current();
		var render = endpoints.render();
		var swap = endpoints.swap();
		return new LiveFrameRuntime(new LiveFrameRuntime.Owner() {
			public LiveFrameRuntime.HostState hostState() {
				DisplayOutput output = endpoints.output().get();
				return new LiveFrameRuntime.HostState(FrameRateResolver.simulation(configService),
						FrameRateResolver.presentation(configService, output.presentationCeilingHz()), !paused, gameLoop.isPaused(), liveSchedulingBoundary(),
						liveCaptureController.state() == LiveCaptureController.State.ACTIVE,
						suspension.requiresScenePicture() || liveStepPicturePending,
						FrameRateResolver.pacing(configService), output,
						endpoints.speakerRegulated().getAsBoolean(),
						configService.getBoolean(SonicConfiguration.DISPLAY_INTERPOLATION) || smoothSpecialStage(), screenshotRequested,
						FrameRateResolver.automaticPresentation(configService));
			}
			public boolean tick(boolean interpolationActive) {
				// A smooth special stage keeps a history of its own; the level's follows the saved preference.
				boolean levelMotion = interpolationActive && configService.getBoolean(SonicConfiguration.DISPLAY_INTERPOLATION);
				var report = PerformanceReport.active();
				if (report != null) updateReportScene(report, endpoints);
				long cpu = report == null ? 0 : report.beginUpdate();
				long start = diagnostics == null ? 0 : System.nanoTime();
				boolean ok = runFrameWithFaultBoundary(() -> {
					suspension.betweenFrames(suspensionEffects);
					// Resource installation is a window-thread obligation even without a picture.
					graphicsManager.runPendingRenderThreadTasks();
					long started = System.nanoTime();
					measuringRegionWork = true;
					prepareLiveMotion(levelMotion);
					try { liveFrame = advanceWindowFrame(); }
					finally {
						measuringRegionWork = false;
						pendingRegionWorkNanos += System.nanoTime() - started;
					}
					graphicsManager.runPendingRenderThreadTasks();
					observeLiveMotion(levelMotion);
				}, Engine.this::discardAbortedLiveFrame, gameLoop::returnToMasterTitle, Engine.this::captureEngineFault);
				if (report != null) report.updated(cpu);
				if (diagnostics != null) diagnostics.sample(FrameDiagnostics.Phase.UPDATE, System.nanoTime() - start);
				return ok;
			}
			public int automaticBatchLimit() {
				if (!isEmbedded()) return LiveFrameRuntime.MAX_TICKS_PER_BATCH;
				if (gameLoop.protectedInputSession()) return 1;
				return LiveFrameRuntime.MOBILE_BATCH;
			}
			public boolean showsAnyMoment() { return smoothSpecialStage(); }
			public boolean requiresOwnPicture() {
				return gameLoop.presentationModeForOuterFrame(liveFrame.displayInputConsumed(), liveFrame.frameStepRequested())
						!= com.openggf.audio.presentation.PresentationMode.FORWARD;
			}
			public PictureSelection pacingPicture(double hostPhase) {
				return livePacedMotion.gameSpeedPicture(hostPhase);
			}
			public PictureSelection modulePicture() {
				return livePacedMotion.modulePicture();
			}
			public boolean draw(LivePictureRequest picture) {
				var report = PerformanceReport.active();
				long cpu = report == null ? 0 : report.beginDraw();
				long start = diagnostics == null ? 0 : System.nanoTime();
				liveSceneSubmissionsBefore = gameLoop.modSceneHost.renderedSubmissions();
				boolean ok = runFrameWithFaultBoundary(() -> {
					render.accept(picture);
					liveStepPicturePending = false;
				},
						Engine.this::discardAbortedLiveFrame, gameLoop::returnToMasterTitle, Engine.this::captureEngineFault);
				if (report != null) report.drawn(cpu);
				if (diagnostics != null) diagnostics.sample(FrameDiagnostics.Phase.DRAW, System.nanoTime() - start);
				return ok;
			}
			public void swap() {
				var report = PerformanceReport.active();
				if (report != null) report.beginSwap();
				long start = diagnostics == null ? 0 : System.nanoTime();
				sceneFocusPresentation.swapPrepared(swap, liveSceneSubmissionsBefore, gameLoop.modSceneHost.renderedSubmissions());
				if (report != null) report.swapped(liveFrames.statistics().skippedPictures());
				if (diagnostics != null) {
					long now = System.nanoTime();
					diagnostics.sample(FrameDiagnostics.Phase.SWAP, now - start);
					diagnostics.swapCompleted(now);
				}
			}
			public void swapInterval(int interval) { endpoints.swapInterval().accept(interval); }
			public void serviceDevice() { com.openggf.audio.AudioManagerInternalAccess.serviceDevice(audioManager); }
		}, endpoints.clock());
	}

	/** Host diagnostics; no gameplay or scheduler state is exposed through the Mod API. */
	/** Short performance-panel lines; empty when no live window scheduler runs (offline tools). */
	public static java.util.List<String> livePresentationPanelLines() {
		if (instance == null || instance.liveFrames == null) return java.util.List.of();
		var stats = instance.liveFrames.statistics();
		var lines = instance.specialStagePanelLines();
		lines.addAll(java.util.List.of(
				String.format(java.util.Locale.ROOT, "pic %.1f svc %.1f", stats.picturesPerSecond(), stats.servicesPerSecond()),
				blendPanelLine(stats.blendedPerSecond(), stats.lastAlpha()),
				"int " + stats.interpolation(),
				LevelMotionAccess.panelOutcome(instance.levelManager),
				stats.swapIntervalLine(), stats.vrrLine()));
		return lines;
	}

	private java.util.List<String> specialStagePanelLines() {
		return getCurrentGameMode() == GameMode.SPECIAL_STAGE ? specialStageMeter.lines(specialStageDisplays()) : new java.util.ArrayList<>();
	}

	/** No picture has been blended until interpolation runs, so there is no position to show. */
	static String blendPanelLine(double blendedPerSecond, double alpha) {
		return String.format(java.util.Locale.ROOT, Double.isNaN(alpha) ? "blend %.1f" : "blend %.1f a%.2f",
				blendedPerSecond, alpha);
	}

	public static String liveSchedulingDiagnostics() {
		if (instance == null || instance.liveFrames == null) return "Live scheduler: inactive\n";
		var stats = instance.liveFrames.statistics();
		var stage = instance.specialStagePanelLines();
		return "Region services: " + stats.regionHz() + " Hz; display limit: " + stats.pictureCap()
				+ " FPS\nCadence: " + stats.cadence() + " (interval " + stats.swapInterval() + ", reason "
				+ stats.reason() + "); measured presents: " + String.format(java.util.Locale.ROOT, "%.3f", stats.measuredPresentHz())
				+ " Hz\nCompleted services: " + stats.services() + "; pictures: " + stats.pictures()
				+ "; swaps: " + stats.swaps() + "\nPending services: " + stats.pendingTicks()
				+ "; discarded wall time: " + stats.discardedWallNanos() + " ns\nLate services: "
				+ stats.lateServices() + "; skipped optional pictures: " + stats.skippedPictures()
				+ "\nAuto recovered services: " + stats.recoveredServices() + "\n"
				+ String.format(java.util.Locale.ROOT, "Interpolation: %s; alpha %.2f\nRates: %.1f pictures/s, %.1f blended/s, %.1f services/s\n",
						stats.interpolation(), stats.lastAlpha(), stats.picturesPerSecond(), stats.blendedPerSecond(),
						stats.servicesPerSecond())
				+ stats.swapIntervalLine() + "\n" + stats.vrrLine() + " (swap-return inference)\n"
				+ (stage.isEmpty() ? "" : "Special stage: " + String.join(", ", stage) + "\n")
				+ LevelMotionAccess.diagnostics(instance.levelManager) + "\n";
	}

	/** Engine faults reach the crash page only in a window; tests and tools keep rethrowing. */
	private Runnable captureEngineFault(RuntimeException failure) {
		if (window == null) return null;
		rescueEditorWork();
		return crashBoundary.capture(failure);
	}

	private Map<String, java.util.function.Supplier<String>> crashSessionFacts() {
		var facts = new java.util.LinkedHashMap<String, java.util.function.Supplier<String>>();
		facts.put("Graphics", DisplayDriverDiagnostics::card);
		facts.put("Mode", () -> String.valueOf(getCurrentGameMode()));
		facts.put("Game", () -> GameServices.module().getGameId().code());
		facts.put("Zone index", () -> String.valueOf(levelManager.getCurrentZone()));
		facts.put("Act index", () -> String.valueOf(levelManager.getCurrentAct()));
		facts.put("Mods", () -> {
			ModSubsystem mods = ModSubsystem.current();
			return mods == null ? "none" : mods.enabledModSummary();
		});
		return facts;
	}

	private boolean copyToClipboard(String text) {
		return window != null && window.writeClipboard(text);
	}

	private void discardAbortedLiveFrame() {
		touchPause = null;
		touchPauseSettings = null;
		livePacedMotion.reset();
		graphicsManager.discardQueuedCommands();
		liveFrame = null;
		liveStepPicturePending = screenshotRequested = false;
		pendingRegionWorkNanos = pendingRegionAudioNanos = 0;
		// A draw abort can follow PCM publication. Stop before another picture
		// can drain that unmatched packet and shift the rest of the recording.
		liveCaptureController.requestStop(LiveCaptureController.StopReason.CAPTURE_ERROR);
	}

	private Object liveSchedulingBoundary() {
		var context = gameLoop.resolveGameplayModeContext();
		var registry = context == null ? null : context.getRewindRegistry();
		if (registry != schedulingRegistry) {
			if (schedulingRegistry != null) schedulingRegistry.deregisterPostRestoreCallback("live-scheduling");
			schedulingRegistry = registry;
			if (registry != null) registry.registerPostRestoreCallback("live-scheduling", () -> {
				// A presentation probe rolls back its own work; it is not a user rewind.
				if (RewindPresentationProbeAccess.isProbeRestore(registry)) return;
				// Reverse selection is itself the scheduled service. Its internal restores
				// must not restart the reverse-service clock on every selected picture.
				if (!audioManager.isReverseAudioOutputActive()) restoreEpoch++;
				com.openggf.control.InputHandlerInternalAccess.discardOrderedGameplayInput(inputHandler);
			});
		}
		int regionHz = FrameRateResolver.simulation(configService);
		if (liveCaptureController.state() == LiveCaptureController.State.ACTIVE && liveCaptureFrameRate != regionHz) {
			liveCaptureController.requestStop(LiveCaptureController.StopReason.USER);
		}
		return new LiveSchedulingBoundary(GameLoopPacingBoundary.capture(gameLoop, context,
				gameLoop.levelManager == null ? null : gameLoop.levelManager.getCurrentLevel()), gameLoop.isPaused(),
				gameLoop.presentationModeForOuterFrame(false, false), restoreEpoch, windowActivationEpoch,
				suspension.requiresScenePicture());
	}

	/** Both edges count, even when focus is lost and regained in one event poll. */
	void observeWindowActivation() { windowActivationEpoch++; }

	private record LiveSchedulingBoundary(GameLoopPacingBoundary world, boolean paused,
			com.openggf.audio.presentation.PresentationMode audio, long restoreEpoch, long activationEpoch,
			boolean needsPicture) { }

	/**
	 * GLFW gamepads have polling state rather than queued button callbacks. Observe them
	 * in bounded two-millisecond sleep slices, so a short tap between simulation updates
	 * can reach a scene. All GLFW calls stay on the window thread. This is an observation
	 * cadence, not a hardware timestamp guarantee: rendering and OS scheduling can delay
	 * a poll. Only the final quarter-millisecond retains the existing precision spin.
	 * An unfocused window waits here too, on the runtime's longer deadline.
	 */
	private void waitForFrameDeadline(long deadlineNanos) {
		var report = PerformanceReport.active();
		long start = report == null ? 0 : System.nanoTime();
		pollUntil(deadlineNanos);
		if (report != null) report.waited(System.nanoTime() - start);
	}

	private void pollUntil(long deadlineNanos) {
		while (!window.shouldClose()) {
			long remainingNanos = deadlineNanos - System.nanoTime();
			if (remainingNanos <= 0) return;
			if (remainingNanos <= 250_000) {
				Thread.onSpinWait();
				continue;
			}
			long sleepNanos = Math.min(2_000_000, remainingNanos - 250_000);
			try {
				Thread.sleep(sleepNanos / 1_000_000, (int) (sleepNanos % 1_000_000));
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}
			pollWindowEvents();
			gameLoop.modSceneHost.flushClipboardWrites();
			if (hostSuspended()) return;
			inputHandler.pollPhysicalGamepads();
			com.openggf.audio.AudioManagerInternalAccess.serviceDevice(audioManager);
		}
	}

	private void pollWindowEvents() {
		try {
			window.pollEvents();
		} finally {
			textInputWindow.endEvents();
		}
	}

	/**
	 * Called each frame to render the game.
	 */
	private boolean display() {
		return runFrameWithFaultBoundary(this::displayFrame,
				graphicsManager::discardQueuedCommands, gameLoop::returnToMasterTitle, this::captureEngineFault);
	}

	private void displayFrame() {
		suspension.betweenFrames(suspensionEffects);
		liveFrame = advanceFrame();
		renderScheduledFrame(new LivePictureRequest.CaptureLatest());
	}

	/** Install live capture intent before native service dispatch. */
	private void prepareLiveMotion(boolean interpolationActive) {
		// The saved preference only. A module remainder is a level picture inside the
		// frame, not this flag: it must not turn on Game Speed or above-rate blending.
		boolean recording = liveCaptureController.state() == LiveCaptureController.State.ACTIVE;
		livePacedMotion.beginService(configService.getBoolean(SonicConfiguration.DISPLAY_INTERPOLATION)
				&& !recording, !recording);
		LevelMotionAccess.prepareService(levelManager, interpolationActive);
	}

	/** Ordinary display interpolation observes the service unless Game Speed already observed its ticks. */
	private void observeLiveMotion(boolean interpolationActive) {
		if (!livePacedMotion.endService()) LevelMotionAccess.observeService(levelManager, spriteManager, interpolationActive);
	}

	private boolean beginPictureProfiling() {
		boolean performanceOverlayEnabled =
				debugOverlayManager.isEnabled(DebugOverlayToggle.PERFORMANCE);
		profiler.setEnabled(shouldEnablePerformanceProfiler(
				performanceOverlayEnabled,
				isNativeImage()));
		profiler.beginFrame();
		profiler.recordSectionTime("update", Math.max(0, pendingRegionWorkNanos - pendingRegionAudioNanos));
		profiler.recordSectionTime("audio", pendingRegionAudioNanos);
		pendingRegionWorkNanos = pendingRegionAudioNanos = 0;

		return performanceOverlayEnabled;
	}

	private void renderScheduledFrame(LivePictureRequest picture) {
		boolean performanceOverlayEnabled = beginPictureProfiling();

		prepareWindowPicture();

		// Set the viewport to the aspect-ratio-correct area for game rendering
		glViewport(viewportX, viewportY, viewportWidth, viewportHeight);

		// Update projection matrix for current mode - stored for shader access
		OrthoMatrix.ortho2D(matrixBuffer, 0, (float) projectionWidth, 0, (float) realHeight);

		renderDispatcher.applyClearColor(getCurrentGameMode(), entryPresentation(),
				clearActions);
		glScissor(viewportX, viewportY, viewportWidth, viewportHeight);
		glEnable(GL_SCISSOR_TEST);
		glClear(GL_COLOR_BUFFER_BIT);
		glDisable(GL_SCISSOR_TEST);

		glColorMask(true, true, true, true);

		FrameAdvance frame = liveFrame != null ? liveFrame
				: new FrameAdvance(graphicsManager.getUiRenderPipeline(), false, false);
		LevelMotionAccess.present(levelManager, picture.selection(),
				() -> renderWindowPicture(frame, performanceOverlayEnabled, picture.capture()));

		profiler.endFrame();
	}

	private void prepareWindowPicture() {
		syncSafeMenuViewport();
		syncEditorViewport();

		// Clear the matte before clipping the scene to its picture viewport.
		glViewport(0, 0, windowWidth, windowHeight);
		float[] matte = com.openggf.game.MenuChrome.INK;
		glClearColor(safeMenuViewport ? matte[0] : 0, safeMenuViewport ? matte[1] : 0, safeMenuViewport ? matte[2] : 0, 1);
		// The ES level pass orders 2D sprites with stencil and never reads window
		// depth. Keep the ordinary matte and viewport clears for partial draws.
		int depth = isEmbedded() && getCurrentGameMode() == GameMode.LEVEL ? 0 : GL_DEPTH_BUFFER_BIT;
		glClear(GL_COLOR_BUFFER_BIT | depth);
	}

	private void renderWindowPicture(FrameAdvance frame, boolean performanceOverlayEnabled, boolean capture) {
		if (touchControls == null) renderAdvancedFrame(frame, performanceOverlayEnabled, capture);
		else touchFooter.draw(inputHandler, () -> renderAdvancedFrame(frame, performanceOverlayEnabled, capture));
	}

	private FrameAdvance advanceWindowFrame() {
		if (touchControls == null) return advanceFrame();
		syncTouchContext();
		touchControls.rewindAllowed(touchRewindAvailable());
		GameMode mode = getCurrentGameMode();
		long acknowledged = InputHandlerInternalAccess.acknowledgedFrames(inputHandler);
		FrameAdvance frame;
		try {
			frame = advanceFrame();
		} finally {
			if (InputHandlerInternalAccess.acknowledgedFrames(inputHandler) != acknowledged) touchControls.acknowledge();
		}
		// A failed transition can leave the destination incomplete. Preserve the frame failure.
		if (mode != getCurrentGameMode()) syncTouchContext(true);
		return frame;
	}

	/**
	 * One region-clock opportunity: host controls, existing semantic admission and
	 * one region-duration audio packet. Native zero/multiple iterations remain owned
	 * by pacing/recording/trace. Pictures never enter this operation.
	 */
	FrameAdvance advanceFrame() {
		var uiPipeline = openFrame();
		profiler.beginSection("update");
		contentImportWindow.update();
		processDisplayShaderPackRescan();
		boolean frameStepPresentation;
		boolean displayShaderPickerHandledInput;
		try (var hostInput = com.openggf.control.InputHandlerInternalAccess.openHostInputPass(inputHandler)) {
			inputHandler.refreshLogicalSnapshot();
			observeScreenshotRequests();
			handleLiveCaptureShortcut();
			liveCaptureFailureReporter.observe(liveCaptureController);
			frameStepPresentation = gameLoop != null && gameLoop.isUserPaused()
					&& inputHandler.isKeyPressed(configService.getInt(SonicConfiguration.FRAME_STEP_KEY));
			displayShaderPickerHandledInput = routeHostMenuInput();
			if (displayShaderPickerHandledInput) inputHandler.update();
			else hostInput.handoff(this::update);
		}
		if (gameLoop != null) presentRegionAudio(displayShaderPickerHandledInput, frameStepPresentation);
		profiler.endSection("update");

		liveStepPicturePending |= frameStepPresentation;
		return new FrameAdvance(uiPipeline, displayShaderPickerHandledInput, frameStepPresentation);
	}

	/** Owns the audio again, then advances the fade, before anything else in the frame. */
	private com.openggf.graphics.pipeline.UiRenderPipeline openFrame() {
		com.openggf.audio.AudioManagerInternalAccess.takePresentationBack(audioManager);
		// Update fade via unified UI render pipeline — process fade state first so
		// that callbacks (e.g. credits transition flags) are available to step()
		// in the same frame, preventing 1-frame gaps where the overlay would drop.
		var uiPipeline = graphicsManager.getUiRenderPipeline();
		if (uiPipeline != null && editorQuitView == null
				&& (gameLoop == null || !gameLoop.ownsGameplayFadeLifecycle())) {
			uiPipeline.updateFade();
		}
		return uiPipeline;
	}

	private boolean routeHostMenuInput() {
		if (touchPause == null) return routeDisplayInput();
		updateTouchPause();
		return true;
	}

	private void observeScreenshotRequests() {
		screenshotRequested |= com.openggf.debug.ScreenshotKey
				.screenshotPressed(inputHandler, gameLoop != null && gameLoop.debugShortcutsEnabled())
				&& com.openggf.game.TitleInputOwnership.allowsScreenshot(getCurrentGameMode(), masterTitleScreen);
		if (isUserPauseScreenshotSuppressionKeyPressed(inputHandler)) {
			userPauseIndicatorHiddenUntilNanos = userPauseIndicatorHiddenUntilAfterScreenshotKey(System.nanoTime());
		}
	}

	private void presentRegionAudio(boolean displayInputConsumed, boolean frameStepRequested) {
		long started = System.nanoTime();
		presentOuterAudioFrame(gameLoop, displayInputConsumed, frameStepRequested);
		if (measuringRegionWork) pendingRegionAudioNanos += System.nanoTime() - started;
	}

	private boolean routeDisplayInput() {
		return com.openggf.game.TitleInputOwnership.routeDisplay(
				getCurrentGameMode(), masterTitleScreen, globalShortcutInputClaimed() || editorChromeActive,
				displayShaderPickerController != null && displayShaderPickerController.isOpen(),
				this::updateDisplayShaderInput,
				() -> {
					if (displayColorProfileController != null) displayColorProfileController.update(inputHandler);
					if (displayInterpolationController != null) displayInterpolationController.update(inputHandler);
					if (specialStageDisplayController != null) specialStageDisplayController.update(inputHandler, specialStageDisplay());
				},
				() -> { if (displayShaderController != null) displayShaderController.update(inputHandler); });
	}

	/** The special stage on the screen if the player can choose how it is drawn, or null. */
	private com.openggf.game.internal.SpecialStageDisplays specialStageDisplays() {
		return getCurrentGameMode() == GameMode.SPECIAL_STAGE && gameLoop.getActiveSpecialStageProvider()
				instanceof com.openggf.game.internal.SpecialStageDisplays displays ? displays : null;
	}

	/** The setting that chooses how the special stage on the screen is drawn, or null. */
	private SonicConfiguration specialStageDisplay() {
		var displays = specialStageDisplays();
		return displays == null ? null : displays.displaySetting();
	}

	/** Whether a special stage has something new to show between two updates. Phones keep to 60 pictures a second. */
	private boolean smoothSpecialStage() {
		var displays = isEmbedded() ? null : specialStageDisplays();
		return displays != null && displays.smooth();
	}

	/** Decisions sampled before input acknowledgment, retained through live capture. */
	record FrameAdvance(com.openggf.graphics.pipeline.UiRenderPipeline uiPipeline,
			boolean displayInputConsumed, boolean frameStepRequested) { }

	/** Finish the gameplay picture before applying display effects and drawing diagnostics. */
	static void renderOverlayAndFade(GameLoop loop, com.openggf.graphics.pipeline.UiRenderPipeline uiPipeline) {
		if (loop != null) loop.renderHostedRunOverlay();
		if (uiPipeline != null) uiPipeline.renderFadePass();
	}

	/** Draws current state; capture consumes an interval only when its service tick requests it. */
	private void renderAdvancedFrame(FrameAdvance frame, boolean performanceOverlayEnabled, boolean capture) {
		var uiPipeline = frame.uiPipeline();
		boolean userRecordingSceneSuppressed = gameLoop != null
				&& gameLoop.shouldSuppressUserRecordingSceneRendering();
		boolean performanceOverlayVisible = shouldRenderPerformanceOverlay(
				getCurrentGameMode(),
				performanceOverlayEnabled,
				userRecordingSceneSuppressed);

		profiler.beginSection("render");
		if (displayColorProfileController != null) displayColorProfileController.synchronizeSavedSettings();
		graphicsManager.runPendingRenderThreadTasks();
		if (!userRecordingSceneSuppressed) {
			draw();
		}
		finishScenePass(userRecordingSceneSuppressed);
		suspension.afterScene(suspensionEffects.capture());
		profiler.endSection("render");

		if (editorQuitView == null && !userRecordingSceneSuppressed) {
			renderOverlayAndFade(gameLoop, uiPipeline);
		}
		// VHS picture-search effect while live rewind is active. Runs BEFORE the
		// user's PRESENTATION-phase display shader so a CRT preset displays the
		// damaged "signal" (tape artifacts precede the TV in the real chain).
		if (!userRecordingSceneSuppressed && rewindVhsEffectPass != null && gameLoop != null) {
			float rewindEffectIntensity = gameLoop.liveRewindEffectIntensity();
			if (rewindEffectIntensity > 0.0f) {
				rewindVhsEffectPass.apply(
						rewindEffectIntensity,
						gameLoop.liveRewindEffectSpeed(),
						RewindVhsEffectPass.REWIND_SCROLL_DIRECTION,
						configService.getBoolean(SonicConfiguration.LIVE_REWIND_VHS_TEAR_BANDS),
						configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS),
						configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS),
						viewportX, viewportY, viewportWidth, viewportHeight);
			}
		}
		if (!userRecordingSceneSuppressed) {
			applyDisplayShaderPhase(ShaderPhase.PRESENTATION);
		}
		RenderOrderRecorder postFadeRecorder = uiPipeline != null ? uiPipeline.getRenderOrderRecorder() : null;

		// Post-fade diagnostic overlays: intentionally outside UiRenderPipeline so
		// trace/debug status remains visible during fade-to-black teardown. Keep
		// this block diagnostic-only unless an explicit render-order exception is
		// documented and guarded.
		if (!userRecordingSceneSuppressed && postFadeRecorder != null) {
			postFadeRecorder.recordPostFadeDiagnostic("DisplayColorProfileNotification");
		}
		if (!userRecordingSceneSuppressed) {
			renderDisplayColorProfileNotification();
		}
		if (!userRecordingSceneSuppressed && postFadeRecorder != null) {
			postFadeRecorder.recordPostFadeDiagnostic("DisplayShaderNotification");
		}
		if (!userRecordingSceneSuppressed) {
			renderDisplayShaderNotification();
		}

		if (getCurrentGameMode() == GameMode.LEVEL)
			com.openggf.game.presentation.CreationDialogue.render(levelManager, traceHudTextRenderer, graphicsManager, (int) projectionWidth, getProjectionMatrixBuffer());
		// Trace Test Mode HUD and live rewind HUD: drawn after the fade pass so
		// counters and TRACE COMPLETE remain readable during fade-to-black teardown.
		TraceSessionLauncher traceSession = TraceSessionLauncher.active();
		if (!userRecordingSceneSuppressed && traceSession != null) {
			traceHudTextRenderer.setProjectionMatrix(getProjectionMatrixBuffer());
			if (postFadeRecorder != null) {
				postFadeRecorder.recordPostFadeDiagnostic("TraceHud");
			}
			traceSession.render(traceHudTextRenderer);
		} else if (!userRecordingSceneSuppressed && gameLoop != null) {
			traceHudTextRenderer.setProjectionMatrix(getProjectionMatrixBuffer());
			if (postFadeRecorder != null) {
				postFadeRecorder.recordPostFadeDiagnostic("LiveRewindHud");
			}
			gameLoop.renderLiveRewindHud(traceHudTextRenderer, (int) projectionWidth);
		}
		if (gameLoop != null) {
			traceHudTextRenderer.setProjectionMatrix(getProjectionMatrixBuffer());
			if (postFadeRecorder != null) {
				postFadeRecorder.recordPostFadeDiagnostic("PlayerHud");
			}
			gameLoop.renderPlayerHud(traceHudTextRenderer);
			gameLoop.renderWorldPolicyOverlay();
		}
		if (!userRecordingSceneSuppressed) {
			renderEscapeToMasterTitlePrompt(postFadeRecorder);
		}
		if (!userRecordingSceneSuppressed && getCurrentGameMode() == GameMode.CREDITS_DEMO) {
			EndingProvider provider = gameLoop.getEndingProvider();
			if (provider != null && provider.shouldRenderDemoSpritesOverFade()) {
				// Credits demo exception: the original ending presentation keeps
				// demo sprites visible over fade while the diagnostic overlays remain
				// readable. Guard tests keep this the only gameplay sprite pass here.
				// Reset shader/texture state before the post-fade sprite pass: the fade
				// shader binds a program and modifies blend/depth state, and even though
				// FadeManager restores blend on its own, we must not rely on the next pass
				// inheriting whatever shader/texture bindings the fade pass left active.
				graphicsManager.resetForFixedFunction();
				if (postFadeRecorder != null) {
					postFadeRecorder.recordPostFadeDiagnostic("CreditsDemoSprites");
				}
				levelManager.renderSpriteObjectPass(spriteManager, true);
				graphicsManager.flush();
			}
		}

		boolean playbackHud = playbackDebugManager.isHudVisible();
		boolean userPaused = gameLoop != null && gameLoop.isUserPaused();
		long pauseIndicatorNowNanos = System.nanoTime();
		if (isUserPauseScreenshotSuppressionKeyPressed(inputHandler)) {
			userPauseIndicatorHiddenUntilNanos =
					userPauseIndicatorHiddenUntilAfterScreenshotKey(pauseIndicatorNowNanos);
		}
		boolean userPauseIndicatorVisible = shouldRenderUserPauseIndicator(
				userPaused && touchPause == null,
				pauseIndicatorNowNanos,
				userPauseIndicatorHiddenUntilNanos);
		boolean needsOverlay = performanceOverlayVisible || (!userRecordingSceneSuppressed && ((getCurrentGameMode() == GameMode.SPECIAL_STAGE) ||
				((debugViewEnabled || playbackHud || userPauseIndicatorVisible)
						&& getCurrentGameMode() != GameMode.SPECIAL_STAGE)));

		if (needsOverlay) {
			prepareOverlayState();
		}

		if (!userRecordingSceneSuppressed && userPauseIndicatorVisible) {
			renderUserPauseIndicator();
		}

		long overlayStart = PerformanceReport.beginOverlays();
		renderDiagnosticOverlays(userRecordingSceneSuppressed, playbackHud,
				performanceOverlayVisible, postFadeRecorder);
		renderDisplayShaderPickerOverlay();
		PerformanceReport.endOverlays(overlayStart);
		applyDisplayShaderPhase(ShaderPhase.FINAL);
		overlayStart = PerformanceReport.beginOverlays();
		renderWindowOverlays();
		PerformanceReport.endOverlays(overlayStart);
		// F12 screenshot capture (after all rendering is complete) is the middle
		// callback: capture pixels first, then screenshot, then window-only REC.
		LiveCapturePresentationState presentationState = resolveLiveCapturePresentationState(
				frame.displayInputConsumed(), userPaused, frame.frameStepRequested(),
				gameLoop != null && gameLoop.liveRewindEffectIntensity() > 0.0f);
		presentLiveCaptureFrame(getCurrentGameMode(), presentationState,
				() -> liveCapturePresentation.present(currentCaptureViewport(), capture,
						this::captureScreenshotIfRequested,
						this::renderLiveCaptureIndicatorIfActive));
		liveCaptureFailureReporter.observe(liveCaptureController);
	}

	private void finishScenePass(boolean sceneSuppressed) {
		if (sceneSuppressed) {
			graphicsManager.flush();
			return;
		}
		flushSceneCommands();
		textInputOverlay.render(inputHandler, getProjectionMatrixBuffer(), (int) projectionWidth, (int) realHeight);
		applyDisplayShaderPhase(ShaderPhase.SCENE);
	}

	private void flushSceneCommands() {
		flushSceneCommands(graphicsManager, getCurrentGameMode());
	}

	/** Live play and capture share the level queue. Its host still has to own the actual target. */
	public static void flushSceneCommands(GraphicsManager graphics, GameMode mode) {
		if (mode == GameMode.LEVEL || mode == GameMode.BONUS_STAGE) {
			GraphicsSceneInternalAccess.flushHostScene(graphics);
		} else {
			graphics.flush();
		}
	}

	static boolean runFrameWithModAbort(Runnable frame, Runnable returnToTitle) {
		return runFrameWithModAbort(frame, () -> {}, returnToTitle);
	}

	static boolean runFrameWithModAbort(Runnable frame, Runnable discardFailedFrame,
			Runnable returnToTitle) {
		Objects.requireNonNull(frame, "frame");
		Objects.requireNonNull(discardFailedFrame, "discardFailedFrame");
		Objects.requireNonNull(returnToTitle, "returnToTitle");
		try {
			frame.run();
			return true;
		} catch (RuntimeException frameFailure) {
			var aborted = ModFaultBoundary.callbackAbortFromLoadFailure(frameFailure);
			if (aborted == null) throw frameFailure;
			Throwable fatalCleanup = null;
			try {
				discardFailedFrame.run();
			} catch (Throwable failure) {
				if (failure instanceof VirtualMachineError || failure instanceof ThreadDeath) {
					fatalCleanup = failure;
				} else {
					aborted.addSuppressed(failure);
				}
			}
			try {
				returnToTitle.run();
			} catch (Throwable failure) {
				if (failure instanceof VirtualMachineError || failure instanceof ThreadDeath) {
					if (fatalCleanup == null) {
						fatalCleanup = failure;
					} else {
						fatalCleanup.addSuppressed(failure);
					}
				} else {
					aborted.addSuppressed(failure);
				}
			}
			if (fatalCleanup != null) {
				fatalCleanup.addSuppressed(aborted);
				if (fatalCleanup instanceof VirtualMachineError vmFailure) {
					throw vmFailure;
				}
				throw (ThreadDeath) fatalCleanup;
			}
			if (aborted.getSuppressed().length != 0) {
				throw aborted;
			}
			return false;
		}
	}

	/**
	 * Runs one frame inside the mod-abort boundary. An engine fault that escapes it and that
	 * {@code engineFault} accepts ends the session instead of the process: the report is captured
	 * while the session still exists, the frame is discarded, the session is torn down to the
	 * master title, and the returned action opens the crash page. A declined fault (null), a failed
	 * teardown, a mod abort whose cleanup failed, or any {@link Error} still propagates.
	 */
	static boolean runFrameWithFaultBoundary(Runnable frame, Runnable discardFailedFrame,
			Runnable returnToTitle, java.util.function.Function<RuntimeException, Runnable> engineFault) {
		Objects.requireNonNull(engineFault, "engineFault");
		try {
			return runFrameWithModAbort(frame, discardFailedFrame, returnToTitle);
		} catch (RuntimeException failure) {
			if (ModFaultBoundary.callbackAbortFromLoadFailure(failure) != null) throw failure;
			Runnable openCrashPage = reportEngineFault(failure, engineFault);
			if (openCrashPage == null) throw failure;
			tearDownAfterEngineFault(failure, discardFailedFrame, returnToTitle);
			openCrashPage.run();
			return false;
		}
	}

	private static Runnable reportEngineFault(RuntimeException failure,
			java.util.function.Function<RuntimeException, Runnable> engineFault) {
		try {
			return engineFault.apply(failure);
		} catch (RuntimeException reportFailure) {
			failure.addSuppressed(reportFailure);
			throw failure;
		}
	}

	private static void tearDownAfterEngineFault(RuntimeException failure, Runnable discardFailedFrame,
			Runnable returnToTitle) {
		try {
			discardFailedFrame.run();
			returnToTitle.run();
		} catch (RuntimeException teardownFailure) {
			failure.addSuppressed(teardownFailure);
			throw failure;
		}
	}

	static boolean displayAndSwap(java.util.function.BooleanSupplier display, Runnable swap) {
		Objects.requireNonNull(display, "display");
		Objects.requireNonNull(swap, "swap");
		if (!display.getAsBoolean()) {
			return false;
		}
		swap.run();
		return true;
	}

	/**
	 * Executable non-GL seam for the one Engine-owned outer audio callback.
	 * Tests drive the same placement after every simulation/modal branch that
	 * {@link #display()} uses in production.
	 */
	public static void presentOuterAudioFrame(
			GameLoop loop,
			boolean modalPicker,
			boolean frameStepRequested) {
		var report = PerformanceReport.active();
		long cpu = report == null ? 0 : report.cpu();
		long audioStartNanos = System.nanoTime();
		try {
			Objects.requireNonNull(loop, "loop").presentOuterFrame(
					modalPicker, frameStepRequested);
			GameServices.audio().update();
		} finally {
			if (report != null) report.sound(cpu);
			long elapsed = System.nanoTime() - audioStartNanos;
			GameServices.profiler().recordSectionTime("audio", elapsed);
			var diagnostics = FrameDiagnostics.current();
			if (diagnostics != null) diagnostics.sample(FrameDiagnostics.Phase.AUDIO, elapsed);
		}
	}

	static LiveCapturePresentationState resolveLiveCapturePresentationState(
			boolean modalShaderPicker, boolean paused, boolean frameStep, boolean rewind) {
		if (modalShaderPicker) {
			return LiveCapturePresentationState.MODAL_SHADER_PICKER;
		}
		if (rewind) {
			return LiveCapturePresentationState.REWIND;
		}
		if (frameStep) {
			return LiveCapturePresentationState.FRAME_STEP;
		}
		if (paused) {
			return LiveCapturePresentationState.PAUSED;
		}
		return LiveCapturePresentationState.NORMAL;
	}

	static void presentLiveCaptureFrame(GameMode mode,
									 LiveCapturePresentationState state,
									 Runnable presentationSeam) {
		Objects.requireNonNull(presentationSeam, "presentationSeam");
		boolean renderedMode = switch (Objects.requireNonNull(mode, "mode")) {
			case LEVEL, TITLE_CARD, SPECIAL_STAGE, SPECIAL_STAGE_RESULTS,
					TITLE_SCREEN, CONTINUE_SCREEN, DATA_SELECT, LEVEL_SELECT, EDITOR, CREDITS_TEXT,
					CREDITS_DEMO, MASTER_TITLE_SCREEN, LEGAL_DISCLAIMER, TRY_AGAIN_END,
                    ENDING_CUTSCENE, BONUS_STAGE, NATIVE_MOD_NOTICE, MOD_SCENE,
                    OPTIONS, COMPETITION_MENU, COMPETITION, COMPETITION_RESULTS, BLUE_SPHERES -> true;
		};
		boolean renderedState = switch (Objects.requireNonNull(state, "state")) {
			case NORMAL, MODAL_SHADER_PICKER, PAUSED, FRAME_STEP, REWIND -> true;
		};
		if (!renderedMode || !renderedState) {
			throw new IllegalStateException("Unsupported rendered presentation");
		}
		presentationSeam.run();
	}

	/**
	 * Gates the loop on the window becoming active or inactive, and drops held
	 * key state either way. Focus and iconify deliver the same event through two
	 * callbacks, so they share one body rather than drifting apart.
	 *
	 * <p>The clear runs on both edges. A key is otherwise forgotten only when its
	 * release arrives, and the release for a window-switch modifier goes to the
	 * window that took focus -- so a latched Super would disable every
	 * {@code isKeyPressedWithoutModifiers} shortcut for the rest of the process.
	 * Clearing on the way back in as well means whatever swallowed the release --
	 * a minimise that delivered no focus event, a window-manager grab on a Super
	 * combo -- is recovered from the next time the window is activated, instead
	 * of only when the loss edge happened to fire.
	 *
	 * @return the engine's new paused state
	 */
	static boolean applyWindowActivation(boolean active, InputHandler inputHandler,
			Runnable pause, Runnable resume, Runnable notifyScene, Runnable withdrawScene) {
		notifyScene.run();
		boolean paused = applyWindowActivation(active, inputHandler, pause, resume);
		if (paused) withdrawScene.run();
		return paused;
	}

	static boolean applyWindowActivation(boolean active, InputHandler inputHandler,
			Runnable pause, Runnable resume) {
		if (inputHandler != null) {
			inputHandler.clearKeyState();
		}
		if (active) {
			resume.run();
		} else {
			pause.run();
		}
		return !active;
	}

	static void startLiveCaptureAttempt(
			LiveCaptureController controller,
			LiveCaptureFailureTransitionReporter failureReporter,
			CaptureViewport viewport,
			int frameRate) {
		failureReporter.beginAttempt();
		controller.start(viewport, frameRate);
	}

	/**
	 * True on the frame the configured capture chord becomes satisfied.
	 *
	 * <p>An unbound chord cannot fire, and no longer needs a guard here to say
	 * so: its key code is negative, which
	 * {@link com.openggf.control.InputHandler#isKeyDown(int)} reports as not
	 * down, and {@link LiveCaptureChord#update} requires {@code isBound()} of
	 * its own accord. It used to need one, because {@code isKeyDown(-1)} fell
	 * through to the pad-rewind substitution and {@code rewindKey()} is -1 too
	 * when live rewind is unbound; that hole is closed in {@code InputHandler}
	 * for both {@code isKeyDown} and {@code isKeyPressed}, so every call site
	 * gets it rather than this one.
	 */
	static boolean shouldToggleLiveCapture(KeyChord chord, LiveCaptureChord detector,
			InputHandler input) {
		if (chord == null) {
			return false;
		}
        return detector.update(chord, input.isPhysicalKeyDown(chord.keyCode()),
                input.isPhysicalShiftDown(), input.isPhysicalControlDown(),
                input.isPhysicalAltDown(), input.isPhysicalSuperDown());
	}

	private void handleLiveCaptureShortcut() {
		if (!PlatformRuntime.capabilities().externalProcesses()) return;
		liveCaptureFrameRate = FrameRateResolver.simulation(configService);
		if (inputHandler == null) {
			return;
		}
		if (!com.openggf.game.TitleInputOwnership.routeCapture(getCurrentGameMode(), masterTitleScreen,
				globalShortcutInputClaimed(),
				() -> shouldToggleLiveCapture(
						configService.getKeyChord(SonicConfiguration.CAPTURE_TOGGLE_KEY),
						liveCaptureChord, inputHandler))) {
			return;
		}
		switch (liveCaptureController.state()) {
			case ACTIVE -> liveCaptureController.requestStop(LiveCaptureController.StopReason.USER);
			case INACTIVE, FAILED -> startLiveCaptureAttempt(
					liveCaptureController, liveCaptureFailureReporter,
					currentCaptureViewport(), FrameRateResolver.simulation(configService));
			case STARTING, STOPPING -> { }
		}
	}

	private CaptureViewport currentCaptureViewport() {
		return new CaptureViewport(viewportX, viewportY, viewportWidth, viewportHeight);
	}

	com.openggf.graphics.RgbaImage captureGameViewport() {
		return ScreenshotCapture.captureFramebufferRegion(viewportX, viewportY, viewportWidth, viewportHeight);
	}

	private void captureScreenshotIfRequested() {
		if (!screenshotRequested) {
			return;
		}
		screenshotRequested = false;
		// A minimised window can have no framebuffer area to read.
		if (viewportWidth <= 0 || viewportHeight <= 0) {
			return;
		}
		try {
			String timestamp = java.time.LocalDateTime.now()
					.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
			Path path = PlatformRuntime.storage().screenshots().resolve("screenshot_" + timestamp + ".png");
			if (!screenshotWriter.captureAndSubmit(path,
					this::captureGameViewport)) {
				LOGGER.warning("Screenshot skipped: writer is busy or closed");
			}
		} catch (java.nio.file.InvalidPathException | SecurityException
				| java.util.concurrent.RejectedExecutionException e) {
			LOGGER.warning("Screenshot failed: " + e.getMessage());
		}
	}

	private void renderLiveCaptureIndicatorIfActive() {
		liveCaptureController.consumeInterruption().ifPresent(interruption -> {
			liveCaptureInterruption = interruption;
			liveCaptureInterruptionExpiryNanos =
					System.nanoTime() + LIVE_CAPTURE_NOTICE_NANOS;
		});
		boolean recording = liveCaptureController.indicatorVisible();
		if (liveCaptureNoticeFinished(recording, System.nanoTime(),
				liveCaptureInterruptionExpiryNanos)) {
			liveCaptureInterruption = null;
		}
		if (!recording && liveCaptureInterruption == null) {
			// Only draw the result. A countdown adds text and GL work to every measured picture.
			if (PerformanceReport.notice() && getCurrentGameMode() == GameMode.LEVEL
					&& touchPause == null && !gameLoop.isPaused()) {
				prepareOverlayState();
				traceHudTextRenderer.setProjectionMatrix(getProjectionMatrixBuffer());
				com.openggf.game.presentation.TransportHud.render(traceHudTextRenderer, graphicsManager,
						(int) projectionWidth, com.openggf.game.presentation.TransportHud.Placement.NOTICE,
						ReportPage.plate(0, PerformanceReport.failed()));
			}
			return;
		}
		prepareOverlayState();
		renderLiveCapturePlate(recording ? null : liveCaptureInterruption);
	}

	/**
	 * Window-only video capture plate in the top-right lane: a red record glyph while recording,
	 * or a red error plate naming why a recording ended without the user asking. Drawn after
	 * the capture grab and the screenshot, so it reaches neither the recorded file nor a PNG.
	 */
	private void renderLiveCapturePlate(LiveCaptureController.Interruption interruption) {
		traceHudTextRenderer.setProjectionMatrix(getProjectionMatrixBuffer());
		com.openggf.game.presentation.TransportHud.render(traceHudTextRenderer, graphicsManager, (int) projectionWidth,
				com.openggf.game.presentation.TransportHud.Placement.TOP_RIGHT, liveCapturePlate(interruption));
	}

	/** Plate for an active window recording ({@code null}) or a recording that was interrupted. */
	static com.openggf.game.presentation.TransportHud.Message liveCapturePlate(
			LiveCaptureController.Interruption interruption) {
		return interruption == null
				? new com.openggf.game.presentation.TransportHud.Message(
						com.openggf.game.presentation.TransportHud.Status.RECORD, "VIDEO", "", "", -1)
				: new com.openggf.game.presentation.TransportHud.Message(
						com.openggf.game.presentation.TransportHud.Status.ERROR, "VIDEO",
						liveCaptureNoticeText(interruption), "", -1);
	}

	/**
	 * Executable non-GL seam: whether a latched recording-interrupted notice
	 * should stop being drawn. A new recording supersedes a stale notice, and
	 * an expired one is dropped so it cannot reappear on a later frame.
	 *
	 * <p>Compares elapsed nanos rather than the instants themselves so a
	 * {@code System.nanoTime()} wrap cannot strand a notice on screen.
	 */
	static boolean liveCaptureNoticeFinished(boolean recording, long nowNanos,
			long expiryNanos) {
		return recording || nowNanos - expiryNanos >= 0;
	}

	/** Display text for a recording that ended without the user asking. */
	static String liveCaptureNoticeText(
			LiveCaptureController.Interruption interruption) {
		return switch (interruption) {
			case WINDOW_RESIZED -> "STOPPED: RESIZED";
			case CAPTURE_ERROR -> "STOPPED: ERROR";
		};
	}

	private void applySpecialStageClearColor() {
		SpecialStageProvider ssProviderForClear = gameLoop.getActiveSpecialStageProvider();
		if (ssProviderForClear != null) {
			ssProviderForClear.setClearColor();
		} else {
			applyBlackClearColor();
		}
	}

	private void applySpecialStageResultsClearColor() {
		// A CRAM backdrop, so it takes the display profile/expansion: the screen's own
		// (S3K Pal_Results colour 0, $CCC) when it names one, else white.
		com.openggf.level.PaletteDisplayColor.glClear(com.openggf.game.LevelBackdropResultsScreen
				.resultsBackdropOr(gameLoop.getResultsScreen(), SPECIAL_STAGE_RESULTS_BACKDROP), graphicsManager);
	}

	private static final com.openggf.level.Palette.Color SPECIAL_STAGE_RESULTS_BACKDROP =
			new com.openggf.level.Palette.Color((byte) 255, (byte) 255, (byte) 255);

	private void applyTitleScreenClearColor() {
		TitleScreenProvider titleScreen = gameLoop.getTitleScreenProvider();
		if (titleScreen != null) {
			titleScreen.setClearColor();
		}
	}

	private void applyLevelSelectClearColor() {
		LevelSelectProvider levelSelect = gameLoop.getLevelSelectProvider();
		if (levelSelect != null) {
			levelSelect.setClearColor();
		}
	}

	private void applyDataSelectClearColor() {
		DataSelectProvider dataSelect = gameLoop.getDataSelectProvider();
		if (dataSelect != null) {
			dataSelect.setClearColor();
		} else {
			applyBlackClearColor();
		}
	}

	private void applyEndingClearColor() {
		EndingProvider ending = gameLoop.getEndingProvider();
		if (ending != null) {
			ending.setClearColor();
		} else {
			applyBlackClearColor();
		}
	}

	private void applyBlackClearColor() {
		glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
	}

	private com.openggf.game.presentation.TransportHud.Message userPausePlate() {
		var prompt = GameLoopPauseInput.mutatorPausePrompt(getCurrentGameMode(), inputHandler);
		return prompt == null ? USER_PAUSE_PLATE : prompt;
	}

	private void renderUserPauseIndicator() {
		traceHudTextRenderer.setProjectionMatrix(getProjectionMatrixBuffer());
		boolean videoPlate = liveCaptureController.indicatorVisible() || liveCaptureInterruption != null;
		com.openggf.game.presentation.TransportHud.render(traceHudTextRenderer, graphicsManager, (int) projectionWidth,
				userPausePlacement(videoPlate), userPausePlate());
	}

	/**
	 * The pause plate takes the top-right lane, clear of the native score/time/rings and lives
	 * and of the bottom-right playback plate it previously overlapped; a window video plate keeps
	 * the first slot, so pause moves to the slot beneath it.
	 */
	static com.openggf.game.presentation.TransportHud.Placement userPausePlacement(boolean videoPlate) {
		return videoPlate ? com.openggf.game.presentation.TransportHud.Placement.TOP_RIGHT_SECOND
				: com.openggf.game.presentation.TransportHud.Placement.TOP_RIGHT;
	}

	static long userPauseIndicatorHiddenUntilAfterScreenshotKey(long keyPressNanos) {
		return keyPressNanos + USER_PAUSE_SCREENSHOT_HIDE_NANOS;
	}

	static boolean shouldRenderUserPauseIndicator(boolean userPaused, long nowNanos, long hiddenUntilNanos) {
		return userPaused && nowNanos >= hiddenUntilNanos;
	}

	static boolean isUserPauseScreenshotSuppressionKeyPressed(InputHandler inputHandler) {
		return inputHandler != null
				&& (inputHandler.isKeyPressed(GLFW_KEY_F12)
				|| inputHandler.isKeyPressed(GLFW_KEY_PRINT_SCREEN));
	}

	private void applyLevelClearColor() {
		levelManager.setClearColor();
	}

	private final class EngineClearActions implements EngineRenderDispatcher.ClearActions {
		@Override public void specialStage() { applySpecialStageClearColor(); }
		@Override public void specialStageResults() { applySpecialStageResultsClearColor(); }
		@Override public void titleScreen() { applyTitleScreenClearColor(); }
        @Override public void nativeMenu() {
            var screen = gameLoop.getNativeMenuScreen();
            if (screen != null) screen.setClearColor();
            else applyBlackClearColor();
        }
		@Override public void levelSelect() { applyLevelSelectClearColor(); }
		@Override public void dataSelect() { applyDataSelectClearColor(); }
		@Override public void ending() { applyEndingClearColor(); }
		@Override public void black() { applyBlackClearColor(); }
		@Override public void level() { applyLevelClearColor(); }
	}

	private final class EngineDrawActions implements EngineRenderDispatcher.DrawActions {
		@Override public void legalDisclaimer() { drawLegalDisclaimer(); }
		@Override public void masterTitle() { drawMasterTitle(); }
		@Override public void editor() { drawEditor(); }
		@Override public void specialStage() { drawSpecialStage(); }
		@Override public void specialStageResults() { drawSpecialStageResults(); }
		@Override public void titleScreen() { drawTitleScreen(); }
        @Override public void nativeMenu() {
            // A native screen can own a live competition world. Its P1 camera
            // must survive the title card and every draw between simulation ticks.
            // flushScreenSpace already supplies the menu's (0, 0) origin.
            var screen = gameLoop.getNativeMenuScreen();
            if (screen != null) screen.draw();
            graphicsManager.flushScreenSpace();
        }
		@Override public void continueScreen() {
			resetCameraForScreenSpace();
			var provider = gameLoop.getContinueScreenProvider();
			if (provider != null) provider.draw();
			graphicsManager.flushScreenSpace();
		}
		@Override public void levelSelect() { drawLevelSelect(); }
		@Override public void dataSelect() { drawDataSelect(); }
		@Override public void modScene() {
			resetCameraForScreenSpaceIfPresent();
			ModSceneLauncher.draw(gameLoop, graphicsManager, getProjectionMatrixBuffer());
		}
		@Override public void endingCutscene() { drawEndingCutscene(); }
		@Override public void creditsText() { drawCreditsText(); }
		@Override public void creditsDemo() { drawCreditsDemo(); }
		@Override public void tryAgainEnd() { drawTryAgainEnd(); }
		@Override public void titleCard() { drawTitleCardMode(); }
		@Override public void debugPatterns() { drawDebugPatterns(); }
		@Override public void debugBlocks() { drawDebugBlocks(); }
		@Override public void level() {
			drawLevel();
			if (editorProjects.menu().isOpen()) {
				prepareOverlayState();
				editorProjectMenuRenderer.render(editorProjects.menu(), getProjectionMatrixBuffer(), (int) realWidth);
			}
		}
	}

	private void renderDisplayColorProfileNotification() {
		var notice = displayInterpolationController != null ? displayInterpolationController.notice() : null;
		if (notice == null && displayColorProfileController != null) {
			notice = displayColorProfileController.notice();
		}
		if (notice == null && specialStageDisplayController != null) notice = specialStageDisplayController.notice();
		String text = displayProfileToasts.text(notice);
		if (text == null) {
			return;
		}
		float scale = 1.0f;
		int y = 224 - traceHudTextRenderer.lineHeight(scale) - 4;
		traceHudTextRenderer.setProjectionMatrix(getProjectionMatrixBuffer());
		traceHudTextRenderer.drawShadowedText(
				text, centeredDiagnosticX((int) projectionWidth, 4), y, DebugColor.YELLOW, scale);
	}

	private void renderDisplayShaderNotification() {
		if (displayShaderController == null) {
			return;
		}
		String text = displayShaderToasts.text(displayShaderController.notice());
		if (text == null) {
			return;
		}
		float scale = 1.0f;
		int y = 224 - traceHudTextRenderer.lineHeight(scale) * 2 - 4;
		traceHudTextRenderer.setProjectionMatrix(getProjectionMatrixBuffer());
		traceHudTextRenderer.drawShadowedText(
				text, centeredDiagnosticX((int) projectionWidth, 4), y, DebugColor.YELLOW, scale);
	}

	private void renderDiagnosticOverlays(boolean userRecordingSceneSuppressed,
			boolean playbackHud,
			boolean performanceOverlayVisible,
			RenderOrderRecorder postFadeRecorder) {
		profiler.beginSection("debug");
		boolean renderedDebugRenderer = false;
		if (!userRecordingSceneSuppressed && getCurrentGameMode() == GameMode.SPECIAL_STAGE) {
			SpecialStageProvider ssProvider = gameLoop.getActiveSpecialStageProvider();
			SpecialStageViewport specialStageViewport = applySpecialStageViewport(ssProvider);
			if (ssProvider.isAlignmentTestMode()) {
				if (postFadeRecorder != null) {
					postFadeRecorder.recordPostFadeDiagnostic("SpecialStageDiagnosticOverlay");
				}
				ssProvider.renderAlignmentOverlay(
						specialStageViewport.logicalWidth(), specialStageViewport.logicalHeight());
			} else if (ssProvider.isLagCompensationDisplayEnabled()) {
				if (postFadeRecorder != null) {
					postFadeRecorder.recordPostFadeDiagnostic("SpecialStageDiagnosticOverlay");
				}
				ssProvider.renderLagCompensationOverlay(
						specialStageViewport.logicalWidth(), specialStageViewport.logicalHeight());
			}
		} else if (!userRecordingSceneSuppressed && (debugViewEnabled || playbackHud)) {
			getDebugRenderer().updateViewport(viewportWidth, viewportHeight);
			if (postFadeRecorder != null) {
				postFadeRecorder.recordPostFadeDiagnostic("DebugOverlay");
			}
			getDebugRenderer().renderDebugInfo();
			renderedDebugRenderer = true;
			resetDebugRenderState();
		}
		if (performanceOverlayVisible && !renderedDebugRenderer) {
			getDebugRenderer().updateViewport(viewportWidth, viewportHeight);
			if (postFadeRecorder != null) {
				postFadeRecorder.recordPostFadeDiagnostic("PerformanceOverlay");
			}
			getDebugRenderer().renderPerformanceOverlay();
			resetDebugRenderState();
		}
		profiler.endSection("debug");
	}

	private static void resetDebugRenderState() {
		// Clean up GL state after debug rendering to prevent macOS event loop issues.
		glBindVertexArray(0);
		glBindBuffer(GL_ARRAY_BUFFER, 0);
		glUseProgram(0);
	}

	private final EscapeToastMotion escapeToastMotion = new EscapeToastMotion();

	private void renderEscapeToMasterTitlePrompt(RenderOrderRecorder postFadeRecorder) {
		if (gameLoop == null) {
			return;
		}
		EscapeToMasterTitleController controller = gameLoop.getEscapeToMasterTitleController();
		if (controller == null || controller.presence() <= 0f) {
			escapeToastMotion.reset();
			if (achievements != null && getCurrentGameMode() == GameMode.LEVEL && levelManager != null
					&& !gameLoop.isPaused() && gameLoop.liveRewindEffectIntensity() == 0) {
				var unlock = achievements.noticeFor(levelManager.getCurrentLevel());
				if (unlock != null) {
					menuOverlayTextRenderer.setProjectionMatrix(getProjectionMatrixBuffer());
					AchievementPage.drawNotice(menuOverlayTextRenderer.font(), (int) projectionWidth, unlock);
				}
			}
			return;
		}
		if (postFadeRecorder != null) {
			postFadeRecorder.recordPostFadeDiagnostic("EscapeToMasterTitlePrompt");
		}
		menuOverlayTextRenderer.setProjectionMatrix(getProjectionMatrixBuffer());
		PixelFont font = menuOverlayTextRenderer.font();
		int width = (int) projectionWidth;
		int toastWidth = MenuChrome.holdToastWidth(controller.key(), controller.message());
		var plates = topRightSessionPlates(width);
		int left = MenuChrome.holdToastX(width, toastWidth);
		int restY = escapeToastMotion.restY(escapeToastRestY(width, toastWidth, plates), controller.shownFrames(),
				left, width, plates);
		int[] origin = escapeToastOrigin(width, toastWidth, restY, controller.presence());
		font.beginMegaBatch();
		MenuChrome.holdToast(font, width, origin[0] - MenuChrome.holdToastX(width, toastWidth), origin[1], controller.key(),
				controller.message(), (float) controller.progress(), controller.transitionStarted(),
				controller.shownFrames());
		font.endMegaBatch();
	}

	/**
	 * Top-right session plates visible this frame (window video, then pause), with the same
	 * visibility rules their own renderers use, including the screenshot-key pause hide.
	 */
	private java.util.List<com.openggf.game.presentation.TransportHud.Bounds> topRightSessionPlates(int width) {
		var plates = new java.util.ArrayList<com.openggf.game.presentation.TransportHud.Bounds>(2);
		boolean recording = liveCaptureController.indicatorVisible();
		boolean videoPlate = recording || liveCaptureInterruption != null;
		if (videoPlate) {
			plates.add(com.openggf.game.presentation.TransportHud.bounds(traceHudTextRenderer, width,
					com.openggf.game.presentation.TransportHud.Placement.TOP_RIGHT,
					liveCapturePlate(recording ? null : liveCaptureInterruption)));
		}
		long now = System.nanoTime();
		if (isUserPauseScreenshotSuppressionKeyPressed(inputHandler)) {
			userPauseIndicatorHiddenUntilNanos = userPauseIndicatorHiddenUntilAfterScreenshotKey(now);
		}
		if (touchPause == null && shouldRenderUserPauseIndicator(gameLoop.isUserPaused(), now, userPauseIndicatorHiddenUntilNanos)) {
			plates.add(com.openggf.game.presentation.TransportHud.bounds(traceHudTextRenderer, width,
					userPausePlacement(videoPlate), userPausePlate()));
		}
		return plates;
	}

	/** Slides the hold toast down from above the top edge to its resting row. */
	static int escapeToastY(float presence) {
		return escapeToastY(presence, ESCAPE_TOAST_REST_Y);
	}

	static int escapeToastY(float presence, int restY) {
		int hidden = -MenuChrome.HOLD_TOAST_H - 2;
		return Math.round(hidden + (restY - hidden) * Math.clamp(presence, 0f, 1f));
	}

	/**
	 * Where the toast's top-left corner is this frame. On the top row it slides down from above the
	 * screen. Displaced below a top-right plate, a vertical slide would pass through that plate, so it
	 * slides in from the right edge along its resting row instead, beneath every plate it cleared.
	 */
	static int[] escapeToastOrigin(int width, int toastWidth,
			java.util.List<com.openggf.game.presentation.TransportHud.Bounds> plates, float presence) {
		return escapeToastOrigin(width, toastWidth, escapeToastRestY(width, toastWidth, plates), presence);
	}

	/** As above for a resting row already chosen (an eased row while a plate comes or goes). */
	static int[] escapeToastOrigin(int width, int toastWidth, int restY, float presence) {
		int restX = MenuChrome.holdToastX(width, toastWidth);
		if (restY == ESCAPE_TOAST_REST_Y) {
			return new int[] {restX, escapeToastY(presence, restY)};
		}
		int hidden = width - restX + 2; // the toast and its one-pixel shadow fully off the right edge
		return new int[] {restX + Math.round(hidden * (1f - Math.clamp(presence, 0f, 1f))), restY};
	}

	/**
	 * The toast rests on the top row, right of the native HUD column. A pause or window video
	 * plate already in the top-right slots keeps its place; a toast that would touch one rests
	 * just below it instead (two pixels, clear of its one-pixel shadow).
	 */
	static int escapeToastRestY(int width, int toastWidth,
			java.util.List<com.openggf.game.presentation.TransportHud.Bounds> plates) {
		int left = MenuChrome.holdToastX(width, toastWidth);
		int y = clearRow(left, left + toastWidth + 1, plates);
		// Displaced, the toast slides in from the right edge along this row (escapeToastOrigin), so the
		// row must also clear any lower plate between the toast and that edge.
		return y == ESCAPE_TOAST_REST_Y ? y : clearRow(left, width, plates);
	}

	/** The first row from the top band down whose span [left, right) touches none of the plates. */
	private static int clearRow(int left, int right,
			java.util.List<com.openggf.game.presentation.TransportHud.Bounds> plates) {
		int y = ESCAPE_TOAST_REST_Y;
		var ordered = plates.stream()
				.sorted(java.util.Comparator.comparingInt(com.openggf.game.presentation.TransportHud.Bounds::y)).toList();
		for (var plate : ordered) {
			boolean across = left < plate.right() + 3 && plate.x() < right + 3;
			boolean down = y < plate.bottom() + 2 && plate.y() < y + MenuChrome.HOLD_TOAST_H + 1;
			if (across && down) y = plate.bottom() + 2;
		}
		return y;
	}

	static int centeredDiagnosticOrigin(int logicalWidth) {
		return Math.max(0, (logicalWidth - 320) / 2);
	}

	static int centeredDiagnosticX(int logicalWidth, int margin) {
		return centeredDiagnosticOrigin(logicalWidth) + margin;
	}

	private boolean updateDisplayShaderInput() {
		if (displayShaderPickerController == null) {
			return false;
		}
		boolean wasOpen = displayShaderPickerController.isOpen();
		DisplayShaderPresetRef currentRef = displayShaderController != null
				? displayShaderController.currentRef()
				: DisplayShaderPresetRef.OFF;
		DisplayShaderPickerController.Action action =
				displayShaderPickerRenderer.update(inputHandler, displayShaderPickerController, currentRef,
						configService.getString(SonicConfiguration.DISPLAY_SHADER_LIBRARY_ROOT),
						displayShaderPackStatus, (int) projectionWidth);
		if (action.type() == DisplayShaderPickerController.ActionType.ACTIVATE && displayShaderController != null) {
			displayShaderController.select(action.ref());
		} else if (action.type() == DisplayShaderPickerController.ActionType.DOWNLOAD_LIBRETRO_GLSL) {
			startDisplayShaderPackDownload();
		}
		return wasOpen || displayShaderPickerController.isOpen()
				|| action.type() != DisplayShaderPickerController.ActionType.NONE;
	}

	private void applyDisplayShaderPhase(ShaderPhase phase) {
		DisplayShaderPipeline pipeline = graphicsManager.getDisplayShaderPipeline();
		if (pipeline == null || !pipeline.isActive() || pipeline.phase() != phase) {
			return;
		}
		int sourceWidth = configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
		int sourceHeight = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
		var frame = levelEditorController.canvasView().frame();
		int x = viewportX, y = viewportY, width = viewportWidth, height = viewportHeight;
		if (frame != null) {
			sourceWidth = frame.logicalWidth();
			sourceHeight = frame.logicalHeight();
			int[] shown = frame.glViewport();
			x = shown[0]; y = shown[1]; width = shown[2]; height = shown[3];
		}
		pipeline.resize(sourceWidth, sourceHeight, width, height);
		pipeline.apply(x, y, width, height, displayShaderFrameCounter++);
	}

	private void renderWindowOverlays() {
		renderEditorChrome();
		drawTouchControls();
	}

	private void drawTouchControls() {
		if (touchControls == null) return;
		var editor = touchEditor();
		if (editor != null) {
			if (touchLayout(TouchControlContext.ENGINE) == null) return;
			editor.surface(touchGeometry.screen());
			prepareOverlayState();
			glViewport(0, 0, windowWidth, windowHeight);
			try {
				editor.render(menuOverlayTextRenderer);
			} finally {
				glViewport(viewportX, viewportY, viewportWidth, viewportHeight);
			}
			return;
		}
		if (touchPause != null) {
			prepareOverlayState();
			menuOverlayTextRenderer.setProjectionMatrix(getProjectionMatrixBuffer());
			int width = (int) projectionWidth;
			if (touchPauseSettings == null) touchPause.render(menuOverlayTextRenderer.font(), width);
			else touchPauseSettings.render(width);
			return;
		}
		var context = syncTouchContext();
		if (!context.visible() || !touchControls.visible()) return;
		var layout = touchLayout(context);
		if (layout == null) return;
		prepareOverlayState();
		glViewport(0, 0, windowWidth, windowHeight);
		try {
			touchControlsRenderer.draw(layout, touchControls.appearance(layout), menuOverlayTextRenderer,
					context, gameLoop.touchMenus.touchDirections(), touchControls.opacity(touchPreferences().opacity() / 100f));
		} finally {
			glViewport(viewportX, viewportY, viewportWidth, viewportHeight);
		}
	}

	private void renderDisplayShaderPickerOverlay() {
		displayShaderPickerRenderer.render(displayShaderPickerController,
				displayShaderController == null ? DisplayShaderPresetRef.OFF : displayShaderController.currentRef(),
				configService.getString(SonicConfiguration.DISPLAY_SHADER_LIBRARY_ROOT),
				displayShaderPackStatus, displayShaderPackDownloadInProgress,
				getProjectionMatrixBuffer(), (int) projectionWidth);
	}

	/**
	 * Updates the game state by one frame.
	 */
	public void update() {
		try {
			gameLoop.stepPresentationFrameWithMotion(livePacedMotion);
		} catch (com.openggf.level.TeamArtCapacityRejection rejected) {
			showTeamArtCapacityError(rejected);
		}
		String stageplayExportStatus = stageplaySession.pollExport();
		if (stageplayExportStatus != null) stageplay.setStatus(stageplayExportStatus);
		editorProjectMusic.poll(audioManager, levelEditorController::setStatus);
		if (quitAfterContentInstall && !contentImportScreen.installing()) requestApplicationExit();
	}

	ContentImportScreen contentImportScreen() { return contentImportScreen; }

	private boolean takesFilesAtTitle() {
		return sharedLevels != null || ModSubsystem.current().policy().mayImportMods();
	}

	private void openContentImport() {
		editorInputHandler.finishPendingEdits();
		contentImportScreen.open();
	}

	private String contentImportBlockedReason() {
		if (editorProjects.menu().isOpen() || editorQuitView != null)
			return com.openggf.i18n.UiMessages.text("import.blocked.project_dialog");
		if (displayShaderPickerController != null && displayShaderPickerController.isOpen())
			return com.openggf.i18n.UiMessages.text("import.blocked.shader_picker");
		if (contentImportScreen.session() != null) return com.openggf.i18n.UiMessages.text("import.blocked.other_screen");
		if (contentImportScreen.isOpen()) return null;
		if (graphicsManager.getFadeManager().isActive()) return com.openggf.i18n.UiMessages.text("import.blocked.transition");
		if (getCurrentGameMode() == GameMode.EDITOR) {
			editorInputHandler.finishPendingEdits();
			return null;
		}
		if (getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN && takesFilesAtTitle()
				&& TitleContentImportAccess.acceptsDrop(masterTitleScreen)) return null;
		return com.openggf.i18n.UiMessages.text("import.blocked.other_screen");
	}

	/** The legal notice and the setup guide of a first start: a level that a friend sent is dropped there as well. */
	private boolean titleAhead() {
		return takesFilesAtTitle() && (getCurrentGameMode() == GameMode.LEGAL_DISCLAIMER
				|| getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN
				&& (graphicsManager.getFadeManager().isActive() || TitleContentImportAccess.acceptsDropLater(masterTitleScreen)));
	}

	private boolean globalShortcutInputClaimed() {
		return contentImportScreen.isOpen() || editorProjects.menu().isOpen() || stageplay.menu().isOpen()
				|| routeTapes.menu().isOpen() || editorQuitView != null
				|| (gameLoop != null && gameLoop.modSceneHost.capturesTextInput());
	}

	/**
	 * Gets the current game mode from the game loop.
	 */
	public GameMode getCurrentGameMode() {
		return gameLoop.getCurrentGameMode();
	}

	/**
	 * Gets the game loop instance for testing purposes.
	 */
	public GameLoop getGameLoop() {
		return gameLoop;
	}

	/**
	 * Static accessor used by {@link com.openggf.TraceSessionLauncher} (and
	 * other {@code com.openggf.*} classes) to reach the singleton game
	 * loop without going through a tier-1 service.
	 */
	public static GameLoop currentGameLoop() {
		return instance != null ? instance.gameLoop : null;
	}

	/**
	 * Drops the process-global reference behind {@link #currentGameLoop()}.
	 *
	 * <p>The constructor publishes {@code this} into a static, and nothing used
	 * to take it back. That matters because {@code currentGameLoop()} is a
	 * static back door: {@link TraceSessionLauncher#retryPendingTeardown()} and
	 * {@link RewindReleaseRetryCoordinator} call it and then drive
	 * {@code GameLoop.returnToMasterTitle()}, which unconditionally runs
	 * {@code MasterTitleScreen.initialize()} -&gt; {@code glCreateShader}. With no
	 * GL context that is not a catchable exception — LWJGL raises it through
	 * {@code JNIEnv::FatalError}, which calls {@code abort()} and takes the
	 * whole JVM down (exit 134).
	 *
	 * <p>So a headless test that constructs an {@code Engine} would otherwise
	 * poison its surefire fork (forks are reused): any later test in that fork
	 * reaching one of those retry paths crashes the JVM, and which fork a class
	 * lands in is nondeterministic. Shutdown and every such test must therefore
	 * release the reference.
	 *
	 * <p>Unconditional: only one {@code Engine} is ever live in a real process,
	 * and a test that constructed one has no handle on any earlier one.
	 */
	public static void clearGlobalInstance() {
		if (instance != null && instance.schedulingRegistry != null) {
			instance.schedulingRegistry.deregisterPostRestoreCallback("live-scheduling");
			instance.schedulingRegistry = null;
		}
		instance = null;
	}

	public void draw() {
		renderDispatcher.draw(getCurrentGameMode(), entryPresentation(), debugViewEnabled, debugState, drawActions);
	}

	/** A stage launched from a native screen fades to white over that screen, not a level. */
	private EngineRenderDispatcher.EntryPicture entryPresentation() {
		boolean level = entryShowsLevel(); // Only a live stage entry may resolve the active provider.
		return EngineRenderDispatcher.EntryPicture.of(level, level && GameLoopNativeMenus.entryShowsNativeMenu(
				gameLoop.getNativeMenuScreen(), gameLoop.getActiveSpecialStageProvider()));
	}

	/**
	 * True while a special stage is still inside the ROM's entry fade-to-white:
	 * the level's last frame stays on screen under the fade until the stage's
	 * own reveal boundary ({@link SpecialStageProvider#isEntryFadeToWhiteActive}).
	 * The title's entry fade keeps the level picture the same way
	 * ({@link GameLoop#isTitleEntryShowingLevel}).
	 */
	private boolean entryShowsLevel() {
		if (getCurrentGameMode() == GameMode.TITLE_SCREEN) return gameLoop.isTitleEntryShowingLevel();
		if (getCurrentGameMode() != GameMode.SPECIAL_STAGE || levelManager == null) {
			// Outside SPECIAL_STAGE the accessor resolves the module's provider
			// through the session, which editor-only draws do not have.
			return false;
		}
		SpecialStageProvider ssProvider = gameLoop.getActiveSpecialStageProvider();
		return ssProvider != null && ssProvider.isEntryFadeToWhiteActive();
	}

	static void applyViewportWidth(LevelSelectProvider provider, int width) {
		if (provider != null) {
			provider.setViewportWidth(width);
		}
	}

	static void applyViewportWidth(DataSelectProvider provider, int width) {
		if (provider != null) {
			provider.setViewportWidth(width);
		}
	}

	static void applyViewportWidth(ResultsScreen provider, int width) {
		if (provider != null) {
			provider.setViewportWidth(width);
		}
	}

	static void applyViewportWidth(EndingProvider provider, int width) {
		if (provider != null) {
			provider.setViewportWidth(width);
		}
	}

	private void drawLegalDisclaimer() {
		resetCameraForScreenSpaceIfPresent();
		if (legalDisclaimerScreen != null) {
			legalDisclaimerScreen.setViewportWidth((int) projectionWidth);
			legalDisclaimerScreen.setProjectionMatrix(getProjectionMatrixBuffer());
			legalDisclaimerScreen.draw();
		}
	}

	private void drawMasterTitle() {
		resetCameraForScreenSpaceIfPresent();
		int width = (int) projectionWidth;
		if (crashBoundary.render(getProjectionMatrixBuffer(), width)) return;
		if (stageplay.menu().isOpen() || routeTapes.menu().isOpen()) {
			editorProjectMenuRenderer.render(stageplay.menu().isOpen() ? stageplay.menu() : routeTapes.menu(), getProjectionMatrixBuffer(), width);
			return;
		}
		if (contentImportScreen.isOpen()) {
			contentImportRenderer.render(contentImportScreen, getProjectionMatrixBuffer(), width);
			return;
		}
		if (editorProjects.menu().isOpen()) {
			renderEditorProjectMenu(width);
			return;
		}
		if (masterTitleScreen != null) {
			masterTitleScreen.setViewportWidth(width);
			masterTitleScreen.setProjectionMatrix(getProjectionMatrixBuffer());
			masterTitleScreen.draw();
		}
	}

	private void drawEditor() {
		if (stageplay.active()) {
			graphicsManager.flush();
			graphicsManager.resetForFixedFunction();
            stageplaySession.draw(stageplay.previewDocument(), stageplay.previewFrame(), stageplay.assetRoot(), failure -> {
				stageplay.controller().pause(); stageplay.report(failure);
			});
			graphicsManager.resetForFixedFunction();
			prepareOverlayState();
			if (contentImportScreen.isOpen()) contentImportRenderer.render(contentImportScreen, getProjectionMatrixBuffer(), (int) realWidth);
			else if (editorProjects.menu().isOpen()) renderEditorProjectMenu((int) realWidth);
			else if (stageplay.menu().isOpen() && !chromeOwnsStageplayMenu()) editorProjectMenuRenderer.render(stageplay.menu(), getProjectionMatrixBuffer(), (int) realWidth);
			graphicsManager.flushScreenSpace();
			return;
		}
		flushEditorDirtyRegionsForRendering();
		editorCanvasRenderPass.renderLevel(graphicsManager, levelManager, camera, levelEditorController.canvasView(),
				(int) projectionWidth, (int) realHeight, composed -> {
			if (composed) levelManager.drawCinematicWorld(spriteManager);
			else levelManager.drawWithSpritePriority(spriteManager);
			editorOverlayRenderer.renderWorldSpaceOverlay();
			graphicsManager.flush();
		});
		graphicsManager.resetForFixedFunction();
		prepareOverlayState();
		if (contentImportScreen.isOpen())
			contentImportRenderer.render(contentImportScreen, getProjectionMatrixBuffer(), (int) realWidth);
		else if (editorProjects.menu().isOpen())
			renderEditorProjectMenu((int) realWidth);
		else if (stageplay.menu().isOpen() && !chromeOwnsStageplayMenu())
			editorProjectMenuRenderer.render(stageplay.menu(), getProjectionMatrixBuffer(), (int) realWidth);
		else if (routeTapes.menu().isOpen() && !chromeOwnsRouteTapeMenu())
			editorProjectMenuRenderer.render(routeTapes.menu(), getProjectionMatrixBuffer(), (int) realWidth);
		graphicsManager.flushScreenSpace();
	}

	private void renderEditorProjectMenu(int width) {
		editorProjectMenuRenderer.renderResponsive(editorProjects.menu(), getProjectionMatrixBuffer(), width,
				viewportWidth, viewportHeight);
	}

	private void initializeEditorChrome() {
		if (editorChrome == null) return;
		try {
			var size = window.size();
			var framebuffer = window.framebufferSize();
			editorChrome.init(new com.openggf.editor.EditorWindowChrome.Host() {
				public LevelEditorController controller() { return levelEditorController; }
				public com.openggf.editor.stageplay.StageplayWorkspace stageplay() { return stageplay; }
				public com.openggf.editor.route.RouteTapeWorkspace routeTapes() { return routeTapes; }
				public com.openggf.editor.sprite.SpriteStudioWorkspace spriteStudio() { return spriteStudio; }
				public boolean rescue() { return rescueEditorWork(); }
				public void dispatch(EditorInputHandler.Action action) { editorInputHandler.handleAction(action); }
				public java.util.List<com.openggf.editor.EditorCommandPalette.HostCommand> commands() {
					return com.openggf.editor.EditorCommandPalette.forController(levelEditorController).extraCommands();
				}
			}, size.width() > 0 ? framebuffer.width() / (float) size.width() : 1f);
			for (var menu : java.util.List.of(editorProjects.menu(), stageplay.menu(), routeTapes.menu()))
				menu.useFileDialogs(() -> editorChrome == null ? null : editorChrome.fileDialogs());
		} catch (Exception failure) {
			throw new IllegalStateException("Editor window chrome failed to initialise", failure);
		}
	}

	private boolean chromeOwnsStageplayMenu() {
		return editorChrome != null && stageplay.active() && editorChrome.handlesMenu(stageplay.menu());
	}

	private boolean chromeOwnsRouteTapeMenu() {
		return editorChrome != null && routeTapes.active() && editorChrome.handlesMenu(routeTapes.menu());
	}

	/** A studio page fills the window; otherwise the game sits in its own picture or in the chrome's canvas. */
	private void syncEditorViewport() {
		var safe = window != null && window.edgeToEdge() ? window.safeArea() : HostWindow.Insets.NONE;
		var page = com.openggf.editor.project.EditorProjectMenuRenderer.pageArea(editorProjects.menu(),
				windowWidth - safe.left() - safe.right(), windowHeight - safe.top() - safe.bottom());
		if (page == null && editorPageViewport) reshape(windowWidth, windowHeight);
		editorPageViewport = page != null;
		syncEditorChromeViewport();
		if (page == null) return;
		viewportX = safe.left() + page.x();
		viewportY = safe.bottom() + page.y();
		viewportWidth = page.width();
		viewportHeight = page.height();
		graphicsManager.setViewport(viewportX, viewportY, viewportWidth, viewportHeight);
	}

	/** Places the game inside the chrome's canvas while the window chrome owns the editor frame. */
	private void syncEditorChromeViewport() {
		if (stageplayWindowController != null) stageplayWindowController.sync(
				getCurrentGameMode() == GameMode.EDITOR && stageplay.active(),
				window.windowed());
		boolean editorFrame = getCurrentGameMode() == GameMode.EDITOR && !contentImportScreen.isOpen()
				&& !editorProjects.menu().isOpen() && (!stageplay.menu().isOpen() || chromeOwnsStageplayMenu())
				&& levelEditorController.currentLevel() != null;
		editorChromeActive = editorChrome != null && editorChrome.setActive(editorFrame);
		com.openggf.control.InputHandlerInternalAccess.suppressGamepad(inputHandler,
				editorChromeActive && editorChrome.ownsGamepads());
		if (editorChrome == null || window == null) return;
		var size = window.size();
		int[] viewport = editorChrome.gameViewport(size.width(), size.height(), windowWidth, windowHeight,
				(int) projectionWidth, (int) realHeight);
		if (getCurrentGameMode() != GameMode.EDITOR || camera == null) editorCanvasCamera.leave(levelEditorController);
		else editorCanvasCamera.setFrame(levelEditorController, camera, editorChromeActive ? editorChrome.canvas() : null);
		if (viewport == null) return;
		if (viewport.length == 0) {
			reshape(windowWidth, windowHeight);
			return;
		}
		viewportX = viewport[0];
		viewportY = viewport[1];
		viewportWidth = viewport[2];
		viewportHeight = viewport[3];
		graphicsManager.setViewport(viewportX, viewportY, viewportWidth, viewportHeight);
	}

	private void renderEditorChrome() {
		if (!editorChromeActive || window == null) return;
		var size = window.size();
		editorChrome.render(size.width(), size.height(), windowWidth, windowHeight);
	}

	private void closeEditorChrome() {
		var chrome = editorChrome;
		editorChrome = null;
		editorChromeActive = false;
		if (chrome != null) chrome.close();
	}

	private void drawSpecialStage() {
		// Special stages draw in screen coordinates. The level camera survives
		// the entry fade-to-white (the level is still on screen then), so the
		// stage re-origins the camera itself once it owns the frame.
		resetCameraForScreenSpace();
		SpecialStageProvider ssProvider = gameLoop.getActiveSpecialStageProvider();
		applySpecialStageViewport(ssProvider);
		var displays = ssProvider instanceof com.openggf.game.internal.SpecialStageDisplays choice ? choice : null;
		if (displays != null) displays.displayPaused(paused || gameLoop.isPaused());
		specialStageMeter.draw(displays, debugOverlayManager.isEnabled(DebugOverlayToggle.PERFORMANCE),
				() -> drawSpecialStagePicture(ssProvider));
	}

	private void drawSpecialStagePicture(SpecialStageProvider ssProvider) {
		if (SpecialStageDebugCapabilities.orNone(ssProvider.debugCapabilities()).spriteViewer()
				&& ssProvider.isSpriteDebugMode()) {
			SpecialStageDebugProvider debugProvider = ssProvider.getDebugProvider();
			if (debugProvider != null) {
				debugProvider.draw();
			} else {
				ssProvider.draw();
			}
		} else {
			ssProvider.draw();
		}
		// The stage centres its own picture too (see drawTitleScreen). The inset is only
		// zero here when a level's bounds hold the camera; Blue Spheres has no level.
		graphicsManager.flushScreenSpace();
	}

	private void drawSpecialStageResults() {
		var resultsScreen = gameLoop.getResultsScreen();
		if (resultsScreen == null) {
			return;
		}
		if (resultsScreen instanceof LevelBackdropResultsScreen backdrop && backdrop.drawsLevelBackdrop()) {
			backdrop.prepareLevelBackdropDraw();
			levelManager.drawWithRenderOptions(spriteManager, LevelManager.LevelRenderOptions.previewCapture());
			graphicsManager.flush();
		} else {
			camera.setX((short) 0);
			camera.setY((short) 0);
		}
		applyViewportWidth(resultsScreen, (int) projectionWidth);

		graphicsManager.beginPatternBatch();

		resultsCommands.clear();
		resultsScreen.appendRenderCommands(resultsCommands);

		graphicsManager.flushPatternBatch();

		if (!resultsCommands.isEmpty()) {
			graphicsManager.registerCommand(new GLCommandGroup(GL_LINES, resultsCommands));
		}

		graphicsManager.flushScreenSpace();
	}

	private SpecialStageViewport applySpecialStageViewport(SpecialStageProvider provider) {
		SpecialStageViewport viewport = SpecialStageViewport.fromLogicalWidth((int) projectionWidth);
		provider.setSpecialStageViewport(viewport);
		return viewport;
	}

	// Front-end screens centre their own 320 composition in the projection width, so they flush
	// with the screen-space camera: the end-of-scene flush adds the NATIVE widescreen picture
	// inset (CameraPresentationAccess.leftWithShake), which would shift them right a second time.
	private void drawTitleScreen() {
		resetCameraForScreenSpace();
		TitleScreenProvider titleScreen = gameLoop.getTitleScreenProvider();
		if (titleScreen != null) {
			titleScreen.draw(graphicsManager);
			titleScreen.drawOverlay(new com.openggf.mods.ui.LevelOverlayCanvas(graphicsManager,
					graphicsManager.getProjectionWidth(), graphicsManager.getConfiguredScreenHeightPx()));
		}
		graphicsManager.flushScreenSpace();
	}

	private void drawLevelSelect() {
		resetCameraForScreenSpace();
		LevelSelectProvider levelSelect = gameLoop.getLevelSelectProvider();
		if (levelSelect != null) {
			applyViewportWidth(levelSelect, (int) projectionWidth);
			levelSelect.draw();
		}
		graphicsManager.flushScreenSpace();
	}

	private void drawDataSelect() {
		resetCameraForScreenSpace();
		DataSelectProvider dataSelect = gameLoop.getDataSelectProvider();
		if (dataSelect != null) {
			applyViewportWidth(dataSelect, (int) projectionWidth);
			dataSelect.draw();
		}
		graphicsManager.flushScreenSpace();
	}

	private void drawEndingCutscene() {
		resetCameraForScreenSpace();
		EndingProvider provider = gameLoop.getEndingProvider();
		if (provider == null) {
			return;
		}
		applyViewportWidth(provider, (int) projectionWidth);
		if (provider.needsLevelBackground()) {
			levelManager.renderEndingBackground(
					provider.getBackgroundVscroll(),
					provider.getBackdropColorOverride());
			graphicsManager.flush();
		}
		provider.draw();
	}

	private void drawCreditsText() {
		resetCameraForScreenSpace();
		EndingProvider provider = gameLoop.getEndingProvider();
		if (provider != null) {
			applyViewportWidth(provider, (int) projectionWidth);
			provider.draw();
		}
	}

	private void drawCreditsDemo() {
		EndingProvider provider = gameLoop.getEndingProvider();
		applyViewportWidth(provider, (int) projectionWidth);
		boolean includeSprites = provider == null || !provider.shouldRenderDemoSpritesOverFade();
		levelManager.drawWithSpritePriority(spriteManager, includeSprites);
	}

	private void drawTryAgainEnd() {
		resetCameraForScreenSpace();
		EndingProvider provider = gameLoop.getEndingProvider();
		if (provider != null) {
			applyViewportWidth(provider, (int) projectionWidth);
			provider.draw();
		}
	}

	private void drawTitleCardMode() {
		TitleCardProvider titleCardProvider = gameLoop.getTitleCardProvider();
		boolean titleCardDrawn = drawLevelWithTitleCard(titleCardProvider);

		flushSceneCommands();
		graphicsManager.resetForFixedFunction();

		if (titleCardProvider != null && !titleCardDrawn) {
			titleCardProvider.draw();
			graphicsManager.flushScreenSpace();
		}
	}

	/**
	 * Draws the gameplay level. A title card its game orders beneath the level HUD
	 * is painted inside the level's HUD pass.
	 * Both card orders can drain the level queue before the final scene pass,
	 * so both must check whether the host owns the current target.
	 *
	 * @return whether the title card was painted
	 */
	private boolean drawLevelWithTitleCard(TitleCardProvider titleCard) {
		if (!com.openggf.game.internal.TitleCardBeneathLevelHud.appliesTo(titleCard)) {
			levelManager.drawWithSpritePriority(spriteManager);
			return false;
		}
		return com.openggf.level.LevelHudUnderlay.draw(levelManager,
				() -> levelManager.drawWithSpritePriority(spriteManager), () -> {
					flushSceneCommands();
					graphicsManager.resetForFixedFunction();
					titleCard.draw();
					graphicsManager.flushScreenSpace();
				});
	}

	private void drawDebugPatterns() {
		levelManager.drawAllPatterns();
		drawActiveLevelTitleCardOverlay();
	}

	private void drawDebugBlocks() {
		levelManager.draw();
		drawActiveLevelTitleCardOverlay();
	}

	private void drawLevel() {
		gameLoop.hostedRuns.drawScene(this::drawLevelScene);
	}

	private void drawLevelScene() {
		if (com.openggf.game.mode.ControlledFrameRuntime.isNativeTitlePresentationActive(
				com.openggf.game.session.SessionManager.getCurrentGameplayMode())) {
			drawTitleCardMode();
		} else {
			var controller = com.openggf.game.mode.ControlledFrameRuntime.controller(
					com.openggf.game.session.SessionManager.getCurrentGameplayMode());
			TitleCardProvider titleCard = gameLoop.getTitleCardProvider();
			boolean customScene = controller != null && controller.drawScene(graphicsManager, camera, levelManager);
			boolean titleCardDrawn = !customScene
					&& drawLevelWithTitleCard(titleCard != null && titleCard.isOverlayActive() ? titleCard : null);
			if (controller != null) {
				// A controller can draw just an overlay. Keep the native scene's
				// target checks and terrain pass when we drew the level ourselves.
				if (customScene) graphicsManager.flush();
				else flushSceneCommands();
				controller.drawOverlay(graphicsManager, camera, levelManager);
				graphicsManager.flushScreenSpace();
			}
			if (!titleCardDrawn) drawActiveLevelTitleCardOverlay();
		}
		var overlay = GameLoopPauseInput.overlay(GameMode.LEVEL);
		if (overlay != null) {
			// This drains the level queue before finishScenePass. Use the same
			// target checks here, including the fallback for foreign framebuffers.
			flushSceneCommands();
			overlay.drawOverlay();
			graphicsManager.flushScreenSpace();
		}
	}

	private void drawActiveLevelTitleCardOverlay() {
		TitleCardProvider titleCardProvider = gameLoop.getTitleCardProvider();
		if (titleCardProvider != null && titleCardProvider.isOverlayActive()) {
			flushSceneCommands();
			graphicsManager.resetForFixedFunction();
			titleCardProvider.draw();
			graphicsManager.flushScreenSpace();
		}
	}

	private void resetCameraForScreenSpaceIfPresent() {
		if (camera != null) {
			camera.setX((short) 0);
			camera.setY((short) 0);
		}
	}

	private void resetCameraForScreenSpace() {
		camera.setX((short) 0);
		camera.setY((short) 0);
	}

	void flushEditorDirtyRegionsForRendering() {
		levelManager.processDirtyRegions();
	}

	private void prepareOverlayState() {
		glActiveTexture(GL_TEXTURE0);
		glUseProgram(0);
		glDisable(GL_DEPTH_TEST);
		glDisable(GL_SCISSOR_TEST);
		glDisable(GL_STENCIL_TEST);
		glColorMask(true, true, true, true);
		glBindTexture(GL_TEXTURE_2D, 0);
		glActiveTexture(GL_TEXTURE1);
		glBindTexture(GL_TEXTURE_2D, 0);
		glActiveTexture(GL_TEXTURE0);

		glViewport(viewportX, viewportY, viewportWidth, viewportHeight);

		// Update projection matrix for overlay - stored for shader access
		OrthoMatrix.ortho2D(matrixBuffer, 0, (float) projectionWidth, 0, (float) realHeight);

		glEnable(GL_BLEND);
		glBlendEquation(GL_FUNC_ADD);
		glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
	}

	private void cleanup() {
		if (contextLost) {
			com.openggf.graphics.LostGraphicsContext.releaseResources(this::cleanupEngineResources);
		} else {
			cleanupEngineResources();
		}
		cleanupStep("platform window", () -> {
			try {
				if (window != null) window.close();
			} finally {
				window = null;
				PlatformRuntime.attachWindow(null);
			}
		});
		cleanupStep("global engine instance", Engine::clearGlobalInstance);
	}

	private void cleanupEngineResources() {
		contentImportShutdown = true;
		if (schedulingRegistry != null) {
			schedulingRegistry.deregisterPostRestoreCallback("live-scheduling");
			schedulingRegistry = null;
		}
		// First, while GL, audio and the session are intact: an open mod scene saves in ModScene.exit.
		cleanupStep("mod scene", gameLoop.modSceneHost::cleanup);
		cleanupStep("Stageplay", stageplaySession::close);
		cleanupStep("route tape job", routeTapes::close);
		cleanupStep("screenshots", screenshotWriter::close);
		cleanupStep("live capture", liveCaptureController::close);
		cleanupStep("pending saves", com.openggf.game.save.SessionSaveRequests::flushPendingSaves);
		cleanupStep("session state", SessionManager::clear);
		cleanupStep("donor audio", audioManager::clearDonorAudio);
		cleanupStep("cross-game features", crossGameFeatureProvider::resetState);
		cleanupStep("render context", RenderContext::reset);
		cleanupStep("master title screen", () -> {
			if (masterTitleScreen != null) {
				masterTitleScreen.cleanup();
				masterTitleScreen = null;
			}
		});
		cleanupStep("editor canvas", editorCanvasRenderPass::close);
		cleanupStep("editor project menu", editorProjectMenuRenderer::close);
		cleanupStep("editor welcome safety", editorProjects::close);
		cleanupStep("editor music cache", editorProjectMusic::clearCache);
		cleanupStep("text input overlay", textInputOverlay::close);
		cleanupStep("text input window", () -> { if (textInputWindow != null) textInputWindow.close(); });
		cleanupStep("content import", contentImportScreen::close);
		cleanupStep("content import renderer", contentImportRenderer::close);
		cleanupStep("media check renderer", mediaCheckRenderer::close);
		cleanupStep("crash screen renderer", crashBoundary::close);
		cleanupStep("mod fault reports", () -> {
			try {
				if (modFaultReports != null) modFaultReports.close();
			} catch (Exception unreachable) {
				throw new IllegalStateException(unreachable);
			} finally {
				modFaultReports = null;
			}
		});
		cleanupStep("display shader picker", displayShaderPickerRenderer::close);
		cleanupStep("trace HUD renderer", traceHudTextRenderer::cleanup);
		cleanupStep("menu overlay renderer", menuOverlayTextRenderer::cleanup);
		cleanupStep("VHS rewind effect", () -> {
			if (rewindVhsEffectPass != null) {
				rewindVhsEffectPass.dispose();
				rewindVhsEffectPass = null;
			}
		});
		cleanupStep("editor window chrome", this::closeEditorChrome);
		cleanupStep("graphics manager", graphicsManager::cleanup);
		if (achievements != null) cleanupStep("local achievements", achievements::close);
		cleanupStep("presence", gameLoop::closePresence);
		cleanupStep("compiled mod resolver", () -> ModSubsystem.current().installRewindClassResolver(
				com.openggf.level.objects.RewindClassResolver.ENGINE_ONLY));
		cleanupStep("compiled mod runtime", () -> closeModRuntime(modRuntime));
		cleanupStep("mod subsystem", ModSubsystem::clearProcess);
		cleanupStep("audio manager", audioManager::destroy);
	}

	private void cleanupStep(String description, Runnable cleanup) {
		try {
			cleanup.run();
		} catch (Throwable t) {
			LOGGER.log(java.util.logging.Level.WARNING, "Cleanup failed for " + description, t);
		}
	}

	static ModRuntime replaceModRuntime(ModRuntime current, ModRuntime replacement) {
		Objects.requireNonNull(replacement, "replacement");
		closeModRuntime(Objects.requireNonNull(current, "current"));
		return replacement;
	}

	static void closeModRuntime(ModRuntime runtime) {
		try {
			runtime.close();
		} catch (IOException error) {
			throw new IllegalStateException("Failed to close compiled-mod runtime", error);
		}
	}

	public static void nextDebugState() {
		debugState = debugState.next();
		debugOption = DebugOption.A;
	}

	public static void nextDebugOption() {
		debugOption = debugOption.next();
	}

	public static void main(String[] args) {
		if (isNativeImage() && System.getProperty("org.lwjgl.librarypath") == null) {
			// In a native image, LWJGL can't extract native libs from JARs.
			// Find the bundled .dylib/.so/.dll files next to the executable.
			String libPath = findNativeLibsDir();
			if (libPath != null) {
				System.setProperty("org.lwjgl.librarypath", libPath);
			}
		}
		// Desktop only: a fault that ends the process saves a report the next launch shows.
		var desktop = PlatformRuntime.desktopHost();
		com.openggf.game.crash.FatalExitReport.install(desktop.storage().crashReports(), Thread.currentThread());
		desktop.runPlayer(() -> run(desktop));
	}

	private static String findNativeLibsDir() {
		return findNativeLibsDirForTesting(
				System.getenv("SONIC_NATIVE_LIBS_DIR"),
				PlatformRuntime.desktopHost().executableCommand());
	}

	static String findNativeLibsDirForTesting(String envDir, String command) {
		java.io.File executableDir = executableDir(command);
		if (executableDir == null) {
			return null;
		}

		// SONIC_NATIVE_LIBS_DIR is set by the macOS .app launcher because SIP strips
		// DYLD_LIBRARY_PATH for Finder-launched apps. Treat it as a hint only: it must
		// resolve to the same packaged directory as the native executable.
		if (envDir != null && !envDir.isBlank()) {
			java.io.File hintedDir = new java.io.File(envDir);
			if (isSameCanonicalFile(hintedDir, executableDir) && hasNativeLibs(hintedDir)) {
				return canonicalPath(hintedDir);
			}
		}

		if (hasNativeLibs(executableDir)) {
			return canonicalPath(executableDir);
		}

		return null;
	}

	private static java.io.File executableDir(String command) {
		try {
			if (command != null && !command.isBlank()) {
				return new java.io.File(command).getCanonicalFile().getParentFile();
			}
		} catch (Exception ignored) {
		}
		return null;
	}

	private static boolean isSameCanonicalFile(java.io.File first, java.io.File second) {
		try {
			return first.getCanonicalFile().equals(second.getCanonicalFile());
		} catch (Exception ignored) {
			return false;
		}
	}

	private static String canonicalPath(java.io.File dir) {
		try {
			return dir.getCanonicalPath();
		} catch (Exception ignored) {
			return dir.getAbsolutePath();
		}
	}

	private static boolean hasNativeLibs(java.io.File dir) {
		if (!dir.isDirectory()) return false;
		String[] files = dir.list();
		if (files == null) return false;
		for (String f : files) {
			if (f.startsWith("liblwjgl.")) return true;   // .dylib or .so
			if (f.equals("lwjgl.dll")) return true;
		}
		return false;
	}

	/**
	 * Gets the singleton instance of the Engine.
	 * @return the Engine instance, or null if not yet created
	 */
	public static synchronized Engine getInstance() {
		return instance;
	}

	/**
	 * Gets the projection matrix data as a float array for shader uniforms.
	 * @return the projection matrix as a 16-element float array
	 */
	public float[] getProjectionMatrixBuffer() {
		return fboProjectionActive ? fboMatrixBuffer : matrixBuffer;
	}

	// FBO projection support - used when rendering to off-screen framebuffers
	private boolean fboProjectionActive = false;
	private final float[] fboMatrixBuffer = new float[16];
	private int fboWidth = 256;
	private int fboHeight = 256;

	/**
	 * Sets up FBO projection mode for rendering to an off-screen framebuffer.
	 * While active, getProjectionMatrixBuffer() returns the FBO projection.
	 *
	 * @param width  The FBO width in pixels
	 * @param height The FBO height in pixels
	 */
	public void beginFBOProjection(int width, int height) {
		this.fboWidth = width;
		this.fboHeight = height;
		OrthoMatrix.ortho2D(fboMatrixBuffer, 0, width, 0, height);
		fboProjectionActive = true;
	}

	/**
	 * Restores normal screen projection after FBO rendering.
	 */
	public void endFBOProjection() {
		fboProjectionActive = false;
	}

	/**
	 * Returns the current display height for coordinate calculations.
	 * When FBO projection is active, returns the FBO height.
	 * Otherwise returns the normal screen height.
	 */
	public int getCurrentDisplayHeight() {
		return fboProjectionActive ? fboHeight : (int) realHeight;
	}

	/**
	 * Returns whether FBO projection mode is currently active.
	 */
	public boolean isFBOProjectionActive() {
		return fboProjectionActive;
	}

	/**
	 * Parses a comma-separated sidekick configuration string into a list of
	 * character names. Returns an empty list for null, empty, or blank input.
	 */
	public static List<String> parseSidekickConfig(String value) {
		return ActiveGameplayTeamResolver.parseConfiguredSidekicks(value);
	}
}
