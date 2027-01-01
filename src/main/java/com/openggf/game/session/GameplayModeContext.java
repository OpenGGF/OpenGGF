package com.openggf.game.session;

import com.openggf.camera.Camera;
import com.openggf.audio.AudioManager;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.AbstractBonusStageCoordinator;
import com.openggf.game.BonusStageProvider;
import com.openggf.game.GameServices;
import com.openggf.game.GameMode;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.GameplayInputFilter;
import com.openggf.game.HardwareBoundaryDispatch;
import com.openggf.game.NoOpBonusStageProvider;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.RuntimeArtCoordinator;
import com.openggf.game.animation.AnimatedTileChannelGraph;
import com.openggf.game.ghost.GhostRenderRegistry;
import com.openggf.game.mutation.ZoneLayoutMutationPipeline;
import com.openggf.game.palette.PaletteColorStateAdapter;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.render.AdvancedRenderModeController;
import com.openggf.game.render.SpecialRenderEffectRegistry;
import com.openggf.game.resources.DynamicArtDiagnosticsProvider;
import com.openggf.game.resources.DynamicArtLifecycleService;
import com.openggf.game.resources.PlcFrameLifecycleCoordinator;
import com.openggf.game.resources.PlcLifecycleService;
import com.openggf.game.resources.QueueDiagnosticSnapshot;
import com.openggf.game.rewind.EngineStepper;
import com.openggf.game.rewind.InMemoryKeyframeStore;
import com.openggf.game.rewind.InputSource;
import com.openggf.game.rewind.LiveRewindInputSource;
import com.openggf.game.rewind.PlaybackController;
import com.openggf.game.rewind.RewindBoundary;
import com.openggf.game.rewind.RewindBoundaryReporter;
import com.openggf.game.rewind.RewindController;
import com.openggf.game.rewind.BonusStageCoordinatorRewindAdapter;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.AbstractLevelEventManager;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.LevelEventRewindResolver;
import com.openggf.game.rewind.snapshot.OscillationStaticAdapter;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.solid.SolidExecutionRegistry;
import com.openggf.game.timing.HardwareTimingBoundaryObserver;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareReadinessAdmissionPolicy;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.game.timing.HardwareTimingService;
import com.openggf.game.timing.LoadTimeProfile;
import com.openggf.level.SeamlessTransitionResourceHandoffRegistry;
import com.openggf.game.timing.RecordedCompletionAuthority;
import com.openggf.game.zone.ZoneRuntimeRegistry;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.RenderContext;
import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelLostRingSpawnRewindAccess;
import com.openggf.level.Palette;
import com.openggf.level.ParallaxManager;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.resources.KosinskiModuleQueue;
import com.openggf.level.rings.RingManager;
import com.openggf.physics.CollisionSystem;
import com.openggf.physics.BackgroundPlaneCollisionProvider;
import com.openggf.physics.DefaultBackgroundPlaneCollisionProvider;
import com.openggf.physics.GroundSensor;
import com.openggf.physics.TerrainCollisionManager;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.timer.TimerManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import com.openggf.trace.replay.runs.RunLevelLoadTracker;
import com.openggf.trace.replay.runs.TraceRunFrameDriver;

public final class GameplayModeContext implements ModeContext {
    private final Object courseCheckpointIdentity = new Object();
    private final com.openggf.game.mode.DirectedPlayerLease directedPlayerLease =
            new com.openggf.game.mode.DirectedPlayerLease(this);

    /** Engine-owned direction cleanup, separate from creator callbacks and their availability. */
    public com.openggf.game.mode.DirectedPlayerLease directedPlayerLease() { return directedPlayerLease; }
    private final com.openggf.game.mode.ControlledFrameRuntime.PresentationOwner controlledPresentation =
            new com.openggf.game.mode.ControlledFrameRuntime.PresentationOwner();

    /** Engine-owned native destination title/assembly, separate from controller decisions. */
    public com.openggf.game.mode.ControlledFrameRuntime.PresentationOwner controlledPresentation() {
        return controlledPresentation;
    }
    private final List<com.openggf.audio.AudioReplay> audioReplays = new ArrayList<>();

    /** Engine lifetime owner for controlled-mode PCM recordings; use CourseControl in creator code. */
    public com.openggf.audio.AudioReplay recordAudioReplay(int maxSeconds) {
        if (managersTornDown) throw new IllegalStateException("Gameplay session has closed");
        audioReplays.removeIf(com.openggf.audio.AudioReplay::isClosed);
        if (audioManager == null) throw new IllegalStateException("Gameplay audio has not been attached");
        var replay = audioManager.recordPresentationAudio(maxSeconds);
        audioReplays.add(replay);
        return replay;
    }

    /** Identity-only course tag; snapshots cannot retain the mutable session graph. */
    public Object courseCheckpointIdentity() { return courseCheckpointIdentity; }

    private static final Logger LOG =
            Logger.getLogger(GameplayModeContext.class.getName());
    private static final String PATTERN_ANIMATOR_REWIND_KEY = "pattern-animator";
    private static final String[] PLC_ART_REWIND_KEYS = {
            "s2-plc-art",
            "s3k-plc-art"
    };

    private final WorldSession worldSession;
    private RewindSnapshottable<?> worldRewindAdapter;
    private final int spawnX;
    private final int spawnY;
    private final EditorPlaytestStash resumeStash;
    private final HardwareTimingService hardwareTiming;
    private final RuntimeArtCoordinator runtimeArtCoordinator;
    private final SeamlessTransitionResourceHandoffRegistry
            seamlessTransitionResourceHandoffs;
    private RecordedCompletionAuthority recordedCompletionAuthority;
    private final PlcFrameLifecycleCoordinator plcFrameLifecycle;
    private final DynamicArtLifecycleService dynamicArtLifecycle;
    private final RunLevelLoadTracker runLevelLoads = new RunLevelLoadTracker();
    private TraceRunFrameDriver traceRunFrameDriver;
    /**
     * Latched once the source level's main loop has stopped owning the current
     * run-chain transition gap's rows. Session-scoped so no earlier gap, test
     * class, or replay run can decide it for a later one.
     */
    private boolean runGapSourceLevelMainLoopEnded;

    private Camera camera;
    private TimerManager timerManager;
    private GameStateManager gameStateManager;
    private FadeManager fadeManager;
    private AudioManager audioManager;
    private GameRng rng;
    private SolidExecutionRegistry solidExecutionRegistry;

    private WaterSystem waterSystem;
    private ParallaxManager parallaxManager;
    private TerrainCollisionManager terrainCollisionManager;
    private CollisionSystem collisionSystem;
    private SpriteManager spriteManager;
    private LevelManager levelManager;
    private BackgroundPlaneCollisionProvider backgroundPlaneCollisionProvider;

    private ZoneRuntimeRegistry zoneRuntimeRegistry;
    private PaletteOwnershipRegistry paletteOwnershipRegistry;
    private AnimatedTileChannelGraph animatedTileChannelGraph;
    private SpecialRenderEffectRegistry specialRenderEffectRegistry;
    private AdvancedRenderModeController advancedRenderModeController;
    private ZoneLayoutMutationPipeline zoneLayoutMutationPipeline;
    private final GhostRenderRegistry ghostRenderRegistry = new GhostRenderRegistry();
    private GameplayRunPolicy runPolicy = GameplayRunPolicy.stock();
    private int runZone = -1;
    private int runAct = -1;
    private final KosinskiModuleQueue kosinskiModuleQueue = new KosinskiModuleQueue();

    private BonusStageProvider activeBonusStageProvider = NoOpBonusStageProvider.INSTANCE;
    private HeroesModeRuntime heroesMode;
    private GameplayInputFilter gameplayInputFilter = GameplayInputFilter.IDENTITY;
    private boolean managersTornDown;
    private boolean managersTearingDown;

    private PerformanceProfiler profiler;
    private RewindRegistry rewindRegistry;
    private com.openggf.game.mode.GameplayFrameController selectedController;
    private RewindController rewindController;
    private PlaybackController playbackController;
    private SpecialStageProvider registeredSpecialStageProvider;
    private RewindBoundaryReporter rewindBoundaryReporter = RewindBoundaryReporter.NO_OP;
    private Runnable scheduledPlaybackInputPublisher;
    private final Set<String> levelEventExtraRewindKeys = new LinkedHashSet<>();
    private final Set<String> contributedZoneRewindKeys = new LinkedHashSet<>();
    private HardwareTimingBoundaryObserver hardwareTimingBoundaryObserver =
            HardwareTimingBoundaryObserver.NO_OP;
    private Runnable hardwareTimingReplayCloseHook;

    public GameplayModeContext(WorldSession worldSession) {
        this(worldSession, 0, 0, null, HardwareReadinessAdmissionPolicy.LIVE);
    }

    public GameplayModeContext(
            WorldSession worldSession,
            HardwareReadinessAdmissionPolicy admissionPolicy) {
        this(worldSession, 0, 0, null, admissionPolicy);
    }

    public GameplayModeContext(WorldSession worldSession, int spawnX, int spawnY) {
        this(worldSession, spawnX, spawnY, null,
                HardwareReadinessAdmissionPolicy.LIVE);
    }

    public GameplayModeContext(WorldSession worldSession,
                               int spawnX,
                               int spawnY,
                               EditorPlaytestStash resumeStash) {
        this(worldSession, spawnX, spawnY, resumeStash,
                HardwareReadinessAdmissionPolicy.LIVE);
    }

    public GameplayModeContext(
            WorldSession worldSession,
            int spawnX,
            int spawnY,
            EditorPlaytestStash resumeStash,
            HardwareReadinessAdmissionPolicy admissionPolicy) {
        this(worldSession, spawnX, spawnY, resumeStash, admissionPolicy, null);
    }

    /** Test/tool seam for an explicit per-kind recorded policy map. */
    public GameplayModeContext(
            WorldSession worldSession,
            HardwareReadinessAdmissionPolicy admissionPolicy,
            Map<HardwareWorkKind, HardwareReadinessAdmissionPolicy> recordedPolicies) {
        this(worldSession, 0, 0, null, admissionPolicy, recordedPolicies);
    }

    private GameplayModeContext(
            WorldSession worldSession,
            int spawnX,
            int spawnY,
            EditorPlaytestStash resumeStash,
            HardwareReadinessAdmissionPolicy admissionPolicy,
            Map<HardwareWorkKind, HardwareReadinessAdmissionPolicy> recordedPolicies) {
        this.worldSession = Objects.requireNonNull(worldSession, "worldSession");
        this.spawnX = spawnX;
        this.spawnY = spawnY;
        this.resumeStash = resumeStash;
        HardwareReadinessAdmissionPolicy checkedPolicy =
                Objects.requireNonNull(admissionPolicy, "admissionPolicy");
        LoadTimeProfile profile = checkedPolicy
                == HardwareReadinessAdmissionPolicy.RECORDED
                ? LoadTimeProfile.IMMEDIATE
                : Objects.requireNonNullElse(
                        worldSession.getGameModule().createLoadTimeProfile(
                                worldSession.loadTimeSimulationMode(),
                                LOG::warning),
                        LoadTimeProfile.IMMEDIATE);
        this.hardwareTiming = new HardwareTimingService(
                com.openggf.game.timing.RomWorkBudgetScheduler.oneWorkUnitAt(
                        HardwareServiceBoundary.POST_OBJECTS),
                profile);
        RuntimeArtCoordinator acquiredArt = null;
        SeamlessTransitionResourceHandoffRegistry acquiredHandoffs = null;
        DynamicArtLifecycleService acquiredDynamicArt = null;
        PlcFrameLifecycleCoordinator acquiredPlcFrames = null;
        try {
            this.runtimeArtCoordinator = Objects.requireNonNullElse(
                    worldSession.getGameModule().createRuntimeArtCoordinator(hardwareTiming),
                    RuntimeArtCoordinator.NONE);
            acquiredArt = runtimeArtCoordinator;
            if (runtimeArtCoordinator instanceof com.openggf.game.internal.PatternModuleQueueOwner owner)
                owner.bindPatternModuleQueue(kosinskiModuleQueue);
            this.seamlessTransitionResourceHandoffs =
                    new SeamlessTransitionResourceHandoffRegistry();
            acquiredHandoffs = seamlessTransitionResourceHandoffs;
            this.dynamicArtLifecycle = new DynamicArtLifecycleService(
                    worldSession.getGameModule().getGameService(
                            com.openggf.game.resources.PlayerArtTransferPlan.class));
            acquiredDynamicArt = dynamicArtLifecycle;
            var worldPlc = WorldPlcLifecycleAccess.owned(worldSession);
            if (worldPlc != null) {
                var modulePolicies = worldSession.getGameModule().getPolicies();
                var rules = modulePolicies != null ? modulePolicies.rules() : null;
                this.plcFrameLifecycle = new PlcFrameLifecycleCoordinator(worldPlc, dynamicArtLifecycle,
                        rules != null ? rules.dynamicArtDmaService()
                                : com.openggf.game.rules.DynamicArtDmaServiceModel.EVERY_CLAIM);
            } else {
                this.plcFrameLifecycle = new PlcFrameLifecycleCoordinator(worldSession.getGameModule(), dynamicArtLifecycle);
            }
            acquiredPlcFrames = plcFrameLifecycle;
            this.recordedCompletionAuthority =
                    checkedPolicy == HardwareReadinessAdmissionPolicy.RECORDED
                            ? (recordedPolicies == null
                                    ? hardwareTiming.beginRecordedAdmission()
                                    : hardwareTiming.beginRecordedAdmission(recordedPolicies))
                            : null;
        } catch (RuntimeException | Error failure) {
            // A failed constructor has no returned context for its caller to destroy.
            managersTornDown = true;
            var cleanup = new GameplayCleanup(failure);
            cleanup.run(hardwareTiming::resetForMissingSnapshot);
            cleanup.whenPresent(acquiredDynamicArt, service -> {
                if (service.isRunActive()) service.finishRun();
            });
            cleanup.whenPresent(acquiredDynamicArt, DynamicArtLifecycleService::resetForMissingSnapshot);
            cleanup.whenPresent(acquiredArt, RuntimeArtCoordinator::resetForMissingSnapshot);
            cleanup.whenPresent(acquiredPlcFrames, PlcFrameLifecycleCoordinator::reset);
            cleanup.whenPresent(acquiredHandoffs, SeamlessTransitionResourceHandoffRegistry::resetForMissingSnapshot);
            cleanup.run(kosinskiModuleQueue::clear);
            recordedCompletionAuthority = null;
            throw failure;
        }
    }

    /** The controller can change as a patch enters or leaves a stock act. */
    public com.openggf.game.mode.GameplayFrameController resolveFrameController() {
        selectedController = worldSession.getGameModule().gameplayFrameController();
        return selectedController;
    }

    public String controllerOwner() {
        return com.openggf.game.internal.NativeProviderDispatch.controllerOwner(selectedController);
    }

    public boolean isGameplayRuntimeReady() {
        return !managersTornDown
                && camera != null
                && timerManager != null
                && gameStateManager != null
                && fadeManager != null
                && rng != null
                && solidExecutionRegistry != null
                && waterSystem != null
                && parallaxManager != null
                && terrainCollisionManager != null
                && collisionSystem != null
                && spriteManager != null
                && levelManager != null
                && backgroundPlaneCollisionProvider != null
                && zoneRuntimeRegistry != null
                && paletteOwnershipRegistry != null
                && animatedTileChannelGraph != null
                && specialRenderEffectRegistry != null
                && advancedRenderModeController != null
                && zoneLayoutMutationPipeline != null;
    }

    public WorldSession getWorldSession() {
        return worldSession;
    }

    public int getSpawnX() {
        return spawnX;
    }

    public int getSpawnY() {
        return spawnY;
    }

    public boolean hasResumeStash() {
        return resumeStash != null;
    }

    public Optional<EditorPlaytestStash> getResumeStash() {
        return Optional.ofNullable(resumeStash);
    }

    /**
     * Attaches the core disposable gameplay-scoped managers — those without
     * inter-manager construction-order dependencies. Called by
     * the session gameplay factory or test paths that recycle a mode context
     * after destroying its managers. Re-attachment replaces existing
     * references.
     */
    public void attachGameplayManagers(Camera camera,
                                       TimerManager timerManager,
                                       GameStateManager gameStateManager,
                                       FadeManager fadeManager,
                                       GameRng rng,
                                       SolidExecutionRegistry solidExecutionRegistry) {
        attachGameplayManagers(camera, timerManager, gameStateManager, fadeManager,
                rng, solidExecutionRegistry, null);
    }

    public void attachGameplayManagers(Camera camera,
                                       TimerManager timerManager,
                                       GameStateManager gameStateManager,
                                       FadeManager fadeManager,
                                       GameRng rng,
                                       SolidExecutionRegistry solidExecutionRegistry,
                                       PerformanceProfiler profiler) {
        attachGameplayManagers(camera, timerManager, gameStateManager, fadeManager,
                rng, solidExecutionRegistry, profiler, null);
    }

    public void attachGameplayManagers(Camera camera,
                                       TimerManager timerManager,
                                       GameStateManager gameStateManager,
                                       FadeManager fadeManager,
                                       GameRng rng,
                                       SolidExecutionRegistry solidExecutionRegistry,
                                       PerformanceProfiler profiler,
                                       AudioManager audioManager) {
        this.camera = Objects.requireNonNull(camera, "camera");
        this.timerManager = Objects.requireNonNull(timerManager, "timerManager");
        this.gameStateManager = Objects.requireNonNull(gameStateManager, "gameStateManager");
        this.fadeManager = Objects.requireNonNull(fadeManager, "fadeManager");
        this.audioManager = audioManager;
        this.rng = Objects.requireNonNull(rng, "rng");
        this.solidExecutionRegistry = Objects.requireNonNull(solidExecutionRegistry, "solidExecutionRegistry");
        this.profiler = profiler;
        this.managersTornDown = false;
        if (!dynamicArtLifecycle.isRunActive()) {
            dynamicArtLifecycle.beginRun();
        }

        this.rewindRegistry = new RewindRegistry(profiler, resolveFrameController());
        this.worldRewindAdapter = null;
        this.levelEventExtraRewindKeys.clear();
        this.contributedZoneRewindKeys.clear();
        this.rewindRegistry.register(hardwareTiming);
        this.rewindRegistry.register(dynamicArtLifecycle);
        WorldPlcLifecycleAccess.register(worldSession, this.rewindRegistry);
        runtimeArtCoordinator.registerRewindAdapters(this.rewindRegistry);
        this.rewindRegistry.register(seamlessTransitionResourceHandoffs);
        this.rewindRegistry.register(camera);
        this.rewindRegistry.register(com.openggf.camera.CameraSubpixelAccess.rewindAdapter(camera));
        this.rewindRegistry.register(controlledPresentation);
        this.rewindRegistry.register(directedPlayerLease);
        this.rewindRegistry.registerPostRestoreCallback(directedPlayerLease.key(), directedPlayerLease::afterRestore);
        this.rewindRegistry.register(gameStateManager);
        com.openggf.game.NativeGameStateOps.registerScoreLifeRewind(this.rewindRegistry, gameStateManager);
        com.openggf.game.NativeGameStateOps.registerActCompletionSignalRewind(this.rewindRegistry, gameStateManager);
        this.rewindRegistry.register(com.openggf.game.LevelDebugPlacement.of(gameStateManager));
        com.openggf.game.internal.NativePauseRewindAccess.register(this.rewindRegistry, gameStateManager);
        this.rewindRegistry.register(rng);
        // Power-on V_int_run_count carrier: the ObjectManager snapshot restores the
        // live object clock; this entry restores the carried value it hands back.
        this.rewindRegistry.register(EngineServices.current().vIntRunCounter());
        this.rewindRegistry.register(timerManager);
        this.rewindRegistry.register(fadeManager);
        this.rewindRegistry.register(new OscillationStaticAdapter());
        this.rewindRegistry.register(kosinskiModuleQueue);
        // Policies restore before roster/object recreation; saved preferences remain outside history.
        WorldSessionPolicyAccess.registerRewind(worldSession, this.rewindRegistry);
        registerGameModuleRewindAdapters();
        // Register solid-execution adapter (no-op if not DefaultSolidExecutionRegistry)
        if (solidExecutionRegistry instanceof DefaultSolidExecutionRegistry dser) {
            this.rewindRegistry.register(dser);
        }
    }

    /**
     * Attaches the level-coupled disposable managers — water, parallax, the
     * terrain/collision pair, sprite manager, and the LevelManager itself.
     * These have construction-order dependencies on each other and on the core
     * managers, so the caller is responsible for constructing them in the
     * correct order before this attach call.
     */
    public void attachLevelManagers(WaterSystem waterSystem,
                                    ParallaxManager parallaxManager,
                                    TerrainCollisionManager terrainCollisionManager,
                                    CollisionSystem collisionSystem,
                                    SpriteManager spriteManager,
                                    LevelManager levelManager) {
        this.waterSystem = Objects.requireNonNull(waterSystem, "waterSystem");
        this.parallaxManager = Objects.requireNonNull(parallaxManager, "parallaxManager");
        this.terrainCollisionManager = Objects.requireNonNull(terrainCollisionManager, "terrainCollisionManager");
        this.collisionSystem = Objects.requireNonNull(collisionSystem, "collisionSystem");
        this.spriteManager = Objects.requireNonNull(spriteManager, "spriteManager");
        WorldSessionPolicyAccess.bindRoster(worldSession, spriteManager);
        this.levelManager = Objects.requireNonNull(levelManager, "levelManager");
        com.openggf.level.LevelRewindBoundaryAccess.bind(levelManager, boundary -> {
            if (this.levelManager == levelManager) markRewindBoundary(boundary);
        });
        maybeCreateBackgroundPlaneCollisionProvider();
        if (!SessionManager.preparing(this)) bindObjectClock();

        if (rewindRegistry != null) {
            rewindRegistry.deregister("parallax");
            rewindRegistry.deregister("water");
            rewindRegistry.deregister("collision-system");
            if (worldRewindAdapter != null) {
                rewindRegistry.deregister(worldRewindAdapter.key());
                worldRewindAdapter = null;
            }
            rewindRegistry.deregister("sprites");
            rewindRegistry.deregister("native-player-art-bindings");
            rewindRegistry.deregisterPostRestoreCallback("native-player-art-bindings");
            rewindRegistry.deregister("palette-colors");
            rewindRegistry.deregisterPostRestoreCallback("parallax-derived-state");
            rewindRegistry.deregisterPostRestoreCallback("sprite-powerup-derived-state");
            rewindRegistry.deregisterPostRestoreCallback("sprite-latched-solid-derived-state");
            rewindRegistry.deregisterPostRestoreCallback("sprite-carry-solid-derived-state");
            rewindRegistry.register(parallaxManager);
            rewindRegistry.register(waterSystem);
            rewindRegistry.register(collisionSystem);
            rewindRegistry.register(spriteManager.rewindSnapshottable());
            registerWorldRewindAdapter();
            rewindRegistry.register(com.openggf.sprites.managers.SpriteManagerInternalAccess.nativePlayerArtAdapter(spriteManager));
            rewindRegistry.registerPostRestoreCallback("native-player-art-bindings",
                    () -> com.openggf.sprites.managers.SpriteManagerInternalAccess.restoreNativePlayerArtAfterRoster(spriteManager));
            com.openggf.sprites.managers.SpriteManagerInternalAccess.registerDustEffectsRewind(spriteManager, rewindRegistry);
            rewindRegistry.register(new PaletteColorStateAdapter(
                    () -> levelPalettesOrNull(levelManager),
                    () -> underwaterPalettesOrNull(waterSystem, levelManager),
                    GameServices::graphics,
                    GameplayModeContext::rewindPaletteContexts));
            rewindRegistry.registerPostRestoreCallback(
                    "parallax-derived-state",
                    levelManager::recomputeParallaxAfterRewindRestore);
            rewindRegistry.registerPostRestoreCallback(
                    "sprite-powerup-derived-state",
                    spriteManager::refreshPowerUpObjectsAfterRewindRestore);
            rewindRegistry.registerPostRestoreCallback(
                    "sprite-latched-solid-derived-state",
                    () -> spriteManager.refreshLatchedSolidObjectsAfterRewindRestore(
                            levelManager.getObjectManager()));
            rewindRegistry.registerPostRestoreCallback(
                    "sprite-carry-solid-derived-state",
                    () -> spriteManager.refreshCarrySolidContactOwnersAfterRewindRestore(
                            levelManager.getObjectManager()));
        }
    }

    void bindObjectClock() {
        // ROM V_int_run_count keeps counting through this session: the level's
        // object clock owns the per-V-blank tick while a level is attached.
        EngineServices.current().vIntRunCounter().bindObjectClock(() -> {
            var objects = levelManager.getObjectManager();
            return objects != null
                    ? objects.getVblaCounter() & 0xFFFFFFFFL
                    : com.openggf.game.timing.VIntRunCounter.NO_OBJECT_CLOCK;
        });
    }

    private static Collection<RenderContext> rewindPaletteContexts() {
        var donors = RenderContext.getDonorContexts();
        // Native Heroes partners also own private rows changed by team transformations.
        var partners = RenderContext.getSidekickContexts();
        if (partners.isEmpty()) return donors;
        var team = new ArrayList<>(donors);
        team.addAll(partners);
        return team;
    }

    private static Palette[] levelPalettesOrNull(LevelManager levelManager) {
        Level level = levelManager.getCurrentLevel();
        if (level == null) {
            return null;
        }
        Palette[] palettes = new Palette[level.getPaletteCount()];
        for (int i = 0; i < palettes.length; i++) {
            palettes[i] = level.getPalette(i);
        }
        return palettes;
    }

    private static Palette[] underwaterPalettesOrNull(WaterSystem waterSystem, LevelManager levelManager) {
        if (levelManager.getCurrentLevel() == null) {
            return null;
        }
        return waterSystem.getUnderwaterPalette(levelManager.getFeatureZoneId(), levelManager.getFeatureActId());
    }

    /**
     * Attaches the runtime-shared registries used by zone-specific behavior:
     * zone-typed runtime state, palette ownership arbitration, animated tile
     * channels, special render effects, advanced render mode overrides, and
     * the zone layout mutation pipeline. Each currently mixes durable world
     * data with per-frame mutation state; the world/gameplay split inside
     * these registries is deferred to a later migration phase.
     */
    public void attachSharedRegistries(ZoneRuntimeRegistry zoneRuntimeRegistry,
                                       PaletteOwnershipRegistry paletteOwnershipRegistry,
                                       AnimatedTileChannelGraph animatedTileChannelGraph,
                                       SpecialRenderEffectRegistry specialRenderEffectRegistry,
                                       AdvancedRenderModeController advancedRenderModeController,
                                       ZoneLayoutMutationPipeline zoneLayoutMutationPipeline) {
        this.zoneRuntimeRegistry = Objects.requireNonNull(zoneRuntimeRegistry, "zoneRuntimeRegistry");
        this.paletteOwnershipRegistry = Objects.requireNonNull(paletteOwnershipRegistry, "paletteOwnershipRegistry");
        this.animatedTileChannelGraph = Objects.requireNonNull(animatedTileChannelGraph, "animatedTileChannelGraph");
        this.specialRenderEffectRegistry = Objects.requireNonNull(specialRenderEffectRegistry, "specialRenderEffectRegistry");
        this.advancedRenderModeController = Objects.requireNonNull(advancedRenderModeController, "advancedRenderModeController");
        this.zoneLayoutMutationPipeline = Objects.requireNonNull(zoneLayoutMutationPipeline, "zoneLayoutMutationPipeline");

        maybeCreateBackgroundPlaneCollisionProvider();

        if (rewindRegistry != null) {
            rewindRegistry.deregister("zone-runtime");
            rewindRegistry.deregister("palette-ownership");
            rewindRegistry.deregister("animated-tile-channels");
            rewindRegistry.deregister("special-render");
            rewindRegistry.deregister("advanced-render-mode");
            rewindRegistry.deregister("mutation-pipeline");
            rewindRegistry.register(zoneRuntimeRegistry);
            rewindRegistry.register(paletteOwnershipRegistry);
            rewindRegistry.register(animatedTileChannelGraph);
            rewindRegistry.register(specialRenderEffectRegistry);
            rewindRegistry.register(advancedRenderModeController);
            rewindRegistry.register(zoneLayoutMutationPipeline);
        }
    }

    public void attachBackgroundPlaneCollisionProvider(
            BackgroundPlaneCollisionProvider backgroundPlaneCollisionProvider) {
        this.backgroundPlaneCollisionProvider = Objects.requireNonNull(
                backgroundPlaneCollisionProvider, "backgroundPlaneCollisionProvider");
    }

    public BackgroundPlaneCollisionProvider createDefaultBackgroundPlaneCollisionProvider() {
        return new DefaultBackgroundPlaneCollisionProvider(
                Objects.requireNonNull(gameStateManager, "gameStateManager"),
                Objects.requireNonNull(camera, "camera"),
                Objects.requireNonNull(parallaxManager, "parallaxManager"),
                Objects.requireNonNull(zoneRuntimeRegistry, "zoneRuntimeRegistry"),
                () -> levelManager);
    }

    private void maybeCreateBackgroundPlaneCollisionProvider() {
        if (backgroundPlaneCollisionProvider == null
                && gameStateManager != null && camera != null
                && parallaxManager != null && levelManager != null
                && zoneRuntimeRegistry != null) {
            backgroundPlaneCollisionProvider = createDefaultBackgroundPlaneCollisionProvider();
        }
    }

    public Camera getCamera() {
        return camera;
    }

    public TimerManager getTimerManager() {
        return timerManager;
    }

    public GameStateManager getGameStateManager() {
        return gameStateManager;
    }

    public FadeManager getFadeManager() {
        return fadeManager;
    }

    /**
     * Advances the session-owned fade one step. Callers outside the session that
     * only need the per-frame fade tick use this rather than holding the
     * FadeManager itself, so their package does not gain a graphics edge
     * (TestArchUnitRules#core_runtime_cycle_cluster_does_not_gain_top_level_edges).
     */
    /** Internal semantic cue port for an owner-scoped gameplay observer. */
    public void playObservedSfx(com.openggf.audio.GameSound sound) { if(audioManager!=null)audioManager.playSfx(sound); }

    public void updateFade() {
        if (fadeManager != null) {
            fadeManager.update();
        }
    }

    public PlcFrameLifecycleCoordinator plcFrameLifecycle() {
        return plcFrameLifecycle;
    }

    public GameRng getRng() {
        return rng;
    }

    public SolidExecutionRegistry getSolidExecutionRegistry() {
        return solidExecutionRegistry;
    }

    public WaterSystem getWaterSystem() {
        return waterSystem;
    }

    public ParallaxManager getParallaxManager() {
        return parallaxManager;
    }

    public TerrainCollisionManager getTerrainCollisionManager() {
        return terrainCollisionManager;
    }

    public CollisionSystem getCollisionSystem() {
        return collisionSystem;
    }

    public SpriteManager getSpriteManager() {
        return spriteManager;
    }

    public LevelManager getLevelManager() {
        return levelManager;
    }

    GameplayInputFilter currentGameplayInputFilter() {
        return gameplayInputFilter;
    }

    void installGameplayInputFilter(GameplayInputFilter filter) {
        gameplayInputFilter = Objects.requireNonNull(filter, "filter");
    }

    public BackgroundPlaneCollisionProvider getBackgroundPlaneCollisionProvider() {
        return backgroundPlaneCollisionProvider;
    }

    public ObjectManager getObjectManager() {
        return levelManager != null ? levelManager.getObjectManager() : null;
    }

    public ZoneRuntimeRegistry getZoneRuntimeRegistry() {
        return zoneRuntimeRegistry;
    }

    public PaletteOwnershipRegistry getPaletteOwnershipRegistry() {
        return paletteOwnershipRegistry;
    }

    public AnimatedTileChannelGraph getAnimatedTileChannelGraph() {
        return animatedTileChannelGraph;
    }

    public SpecialRenderEffectRegistry getSpecialRenderEffectRegistry() {
        return specialRenderEffectRegistry;
    }

    public GhostRenderRegistry getGhostRenderRegistry() {
        return ghostRenderRegistry;
    }

    /** The policy of the run this session is playing; {@link GameplayRunPolicy#stock()} for the campaign. */
    public GameplayRunPolicy getRunPolicy() {
        return runPolicy;
    }

    /** Zone of the current run encounter, or -1 for an ordinary campaign session. */
    public int getRunZone() {
        return runZone;
    }

    /** Act of the current run encounter, or -1 for an ordinary campaign session. */
    public int getRunAct() {
        return runAct;
    }

    /**
     * Fixes the policy for a run starting at {@code zone}/{@code act}. It lasts for the session,
     * so a retry's level reload keeps it; {@link #endGameplayRun()} restores the campaign policy.
     */
    public void beginGameplayRun(GameplayRunPolicy policy, int zone, int act) {
        this.runPolicy = java.util.Objects.requireNonNull(policy, "policy");
        this.runZone = zone;
        this.runAct = act;
    }

    /** Scene hosts can share the exact same restart policy as a timed attempt. */
    public void beginSceneRun(GameplayRunPolicy policy, int zone, int act, boolean racing) {
        beginGameplayRun(policy, zone, act);
        worldSession.ordinarySceneRun = !racing;
    }

    /** The challenge driver owns a stock session until it releases its input lease. */
    public void setExclusiveLiveInput(boolean active) {
        worldSession.exclusiveLiveInput = active;
    }

    /** Restores the stock campaign policy. */
    public void endGameplayRun() {
        worldSession.ordinarySceneRun = false;
        this.runPolicy = GameplayRunPolicy.stock();
        this.runZone = -1;
        this.runAct = -1;
    }

    public AdvancedRenderModeController getAdvancedRenderModeController() {
        return advancedRenderModeController;
    }

    public ZoneLayoutMutationPipeline getZoneLayoutMutationPipeline() {
        return zoneLayoutMutationPipeline;
    }

    /** Runtime owner for the ROM-visible Kosinski Moduled scheduling queue. */
    public KosinskiModuleQueue getKosinskiModuleQueue() {
        return kosinskiModuleQueue;
    }

    public HardwareTimingService hardwareTiming() {
        return hardwareTiming;
    }

    /** Production-owned player DPLC lifecycle for this gameplay session. */
    public DynamicArtLifecycleService dynamicArtLifecycle() {
        return dynamicArtLifecycle;
    }

    /** Read-only player-DPLC diagnostics for observers outside the owner. */
    public DynamicArtDiagnosticsProvider dynamicArtDiagnostics() {
        return dynamicArtLifecycle;
    }

    public RunLevelLoadTracker runLevelLoads() {
        return runLevelLoads;
    }

    public Optional<TraceRunFrameDriver> traceRunFrameDriver() {
        return Optional.ofNullable(traceRunFrameDriver);
    }

    /**
     * Restarts the dynamic-art run so its ledger holds only the transfers
     * this session's own level load produced.
     *
     * <p>A session that boots on top of an already-loaded host (the master
     * title screen live, a throwaway engine-init level load headless)
     * inherits that load's player-DPLC priming, and every transfer id it
     * mints afterwards is displaced by the inherited count. The session owns
     * the dynamic-art lifecycle, so this reset is published from here rather
     * than by handing the mutation-capable
     * {@link DynamicArtLifecycleService} to the caller that needs it: callers
     * barred from dynamic-art mutation authority (trace and ghost code, see
     * {@code TestS1S2PlcComparisonOnlyGuard}) can ask for a fresh ledger
     * without being able to write one. No-op when no run is active.
     */
    public void restartDynamicArtRunForFreshSession() {
        if (dynamicArtLifecycle.isRunActive()) {
            dynamicArtLifecycle.restartRunForFreshSession();
        }
    }

    /**
     * Re-arms the one-row latch that decides which rows of a run-chain
     * transition gap are still owned by the source level's own main loop (see
     * {@code TraceSessionLauncher.runGapRowContinuesSourceLevelMainLoop}).
     */
    public void beginRunTransitionGap() {
        runGapSourceLevelMainLoopEnded = false;
    }

    /**
     * Consumes that latch: true exactly once per armed gap, on the first row
     * that asks.
     */
    public boolean consumeRunGapFirstRow() {
        boolean first = !runGapSourceLevelMainLoopEnded;
        runGapSourceLevelMainLoopEnded = true;
        return first;
    }

    public void installTraceRunFrameDriver(TraceRunFrameDriver driver) {
        traceRunFrameDriver = Objects.requireNonNull(driver, "driver");
    }

    public void clearTraceRunFrameDriver(TraceRunFrameDriver driver) {
        if (traceRunFrameDriver == driver) {
            traceRunFrameDriver = null;
        }
    }

    public void serviceTerminalDynamicArtVBlank() {
        if (dynamicArtLifecycle.isRunActive()
                && dynamicArtLifecycle.isComparisonSegmentOpen()) {
            dynamicArtLifecycle.serviceTerminalProductionVBlank();
        }
    }

    /**
     * Closes an open dynamic-art comparison window at a structural replay
     * boundary. Expected trace values never cross this production-owned seam.
     */
    /**
     * Ends the level's comparison window on the ROM iteration whose object pass
     * wrote the next game mode.
     *
     * @see com.openggf.game.resources.DynamicArtLifecycleService#endComparisonSegmentAtRomModeChange()
     */
    public void endDynamicArtComparisonSegmentAtRomModeChange() {
        dynamicArtLifecycle.endComparisonSegmentAtRomModeChange();
    }

    public void endDynamicArtComparisonSegment() {
        if (dynamicArtLifecycle.isComparisonSegmentOpen()) {
            dynamicArtLifecycle.closeComparisonSegment();
        }
    }

    /** Game-owned runtime-art coordinator for this gameplay session. */
    public RuntimeArtCoordinator runtimeArtCoordinator() {
        return runtimeArtCoordinator;
    }

    /** Captures comparison-only physical queue state at the logical frame boundary. */
    public List<QueueDiagnosticSnapshot> captureQueueDiagnostics() {
        List<QueueDiagnosticSnapshot> snapshots = new ArrayList<>();
        PlcLifecycleService plc = WorldPlcLifecycleAccess.service(worldSession);
        if (plc != null) {
            snapshots.addAll(plc.captureQueueDiagnostics());
        }
        snapshots.addAll(runtimeArtCoordinator.captureQueueDiagnostics());
        snapshots.sort(Comparator.comparing(QueueDiagnosticSnapshot::kind));
        HashSet<QueueDiagnosticSnapshot.Kind> kinds = new HashSet<>();
        for (QueueDiagnosticSnapshot snapshot : snapshots) {
            if (!kinds.add(snapshot.kind())) {
                throw new IllegalStateException(
                        "duplicate queue diagnostic kind: " + snapshot.kind().wireName());
            }
        }
        return List.copyOf(snapshots);
    }

    public SeamlessTransitionResourceHandoffRegistry
            seamlessTransitionResourceHandoffs() {
        return seamlessTransitionResourceHandoffs;
    }

    /** Completes direct physical retirement after timing admission at the boundary. */
    public void afterHardwareTimingService(HardwareServiceBoundary boundary) {
        runtimeArtCoordinator.afterTimingService(boundary);
    }

    /** Traverses a hardware boundary in the same order as the production frame. */
    public void serviceHardwareTimingBoundary(HardwareServiceBoundary boundary) {
        HardwareBoundaryDispatch.serviceBoundary(
                boundary, runtimeArtCoordinator, hardwareTiming,
                hardwareTimingBoundaryObserver);
    }

    public RecordedCompletionAuthority recordedCompletionAuthority() {
        if (recordedCompletionAuthority == null) {
            throw new IllegalStateException(
                    "gameplay context was not constructed for recorded hardware admission");
        }
        return recordedCompletionAuthority;
    }

    public RecordedCompletionAuthority activateRecordedHardwareAdmission() {
        if (recordedCompletionAuthority != null) {
            throw new IllegalStateException(
                    "gameplay context already owns recorded hardware admission");
        }
        requireQueuesIdleForRecordedAdmission(captureQueueDiagnostics());
        RecordedCompletionAuthority activated =
                hardwareTiming.beginRecordedAdmissionAfterLiveEpoch();
        recordedCompletionAuthority = activated;
        return activated;
    }

    static void requireQueuesIdleForRecordedAdmission(
            List<QueueDiagnosticSnapshot> snapshots) {
        Objects.requireNonNull(snapshots, "queue diagnostics");
        for (QueueDiagnosticSnapshot snapshot : snapshots) {
            Objects.requireNonNull(snapshot, "queue diagnostic");
            if (snapshot.busy()) {
                throw new IllegalStateException(
                        "runtime-art queue is not idle: " + snapshot.kind().wireName());
            }
        }
    }

    public HardwareTimingBoundaryObserver hardwareTimingBoundaryObserver() {
        return hardwareTimingBoundaryObserver;
    }

    public void setHardwareTimingBoundaryObserver(
            HardwareTimingBoundaryObserver observer) {
        hardwareTimingBoundaryObserver = observer != null
                ? observer
                : HardwareTimingBoundaryObserver.NO_OP;
    }

    public void setHardwareTimingReplayCloseHook(Runnable closeHook) {
        if (hardwareTimingReplayCloseHook != null) {
            throw new IllegalStateException(
                    "hardware timing replay close hook is already installed");
        }
        hardwareTimingReplayCloseHook =
                Objects.requireNonNull(closeHook, "closeHook");
    }

    public void clearHardwareTimingReplayCloseHook() {
        hardwareTimingReplayCloseHook = null;
    }

    // ── Rewind framework ─────────────────────────────────────────────────

    /**
     * Returns the {@link RewindRegistry} for this gameplay session. The six
     * always-available atomic adapters (camera, game-state, rng, timers,
     * fade, oscillation) are registered automatically by
     * {@link #attachGameplayManagers}. Level and object-manager adapters are
     * added post-load via {@link #registerLevelAdapters}.
     */
    public RewindRegistry getRewindRegistry() {
        return rewindRegistry;
    }

    /**
     * Registers (or re-registers) the level and object-manager adapters with
     * the rewind registry. Safe to call multiple times — existing entries are
     * deregistered first to avoid duplicate-key errors.
     * <p>
     * Must be called by {@link LevelManager} after both the level data and
     * the {@link com.openggf.level.objects.ObjectManager} are ready (i.e.
     * after {@code initObjectSystem()} completes). If
     * {@code levelManager.getObjectManager()} is null the object-manager
     * adapter is skipped.
     */
    public void registerLevelAdapters(LevelManager levelManager) {
        if (rewindRegistry == null) {
            return;
        }
        // Game modules create ROM-bound services during LevelManager.initGameModule().
        // Register again at the post-createGame level boundary so the façade
        // instance captured by rewind is the live service, not the empty
        // pre-ROM module graph seen when the gameplay session was attached.
        registerGameModuleRewindAdapters();
        if (spriteManager != null) registerWorldRewindAdapter();
        // A production level load calls this after its tilemap owner exists.
        // Retaining the game-service registration here also makes the lifecycle
        // safe for an early caller: it must not install a level-tilemap adapter
        // around a not-yet-created manager.
        if (levelManager.getTilemapManager() == null) {
            return;
        }
        rewindRegistry.deregister("level");
        LevelLostRingSpawnRewindAccess.unregister(rewindRegistry);
        rewindRegistry.deregister("level-transition");
        rewindRegistry.deregister("level-tilemap");
        rewindRegistry.deregister("object-manager");
        com.openggf.level.objects.NativeSpriteSubmissionAccess.unregisterRewind(rewindRegistry);
        com.openggf.level.objects.NativeSstSlotAccess.unregisterWord2CRewind(rewindRegistry);
        rewindRegistry.deregister("level-event");
        rewindRegistry.deregister("solid-execution");
        rewindRegistry.deregisterPostRestoreCallback("level-tilemap-event-reconcile");
        for (String key : levelEventExtraRewindKeys) {
            rewindRegistry.deregister(key);
        }
        levelEventExtraRewindKeys.clear();
        rewindRegistry.register(levelManager.levelRewindSnapshottable());
        com.openggf.level.LevelFrameRuntimeAccess.registerWaterSurfaceRewind(levelManager, rewindRegistry);
        com.openggf.level.LevelFrameRuntimeAccess.registerRunwayRewind(levelManager, rewindRegistry);
        com.openggf.level.LevelSpritePresentation.register(levelManager, rewindRegistry);
        LevelLostRingSpawnRewindAccess.register(levelManager, rewindRegistry);
        RewindSnapshottable<?> transitionAdapter =
                levelManager.levelTransitionRewindSnapshottable();
        if (transitionAdapter != null) {
            rewindRegistry.register(transitionAdapter);
        }
        rewindRegistry.register(levelManager.levelTilemapRewindSnapshottable());
        if (levelManager.getObjectManager() != null) {
            rewindRegistry.register(levelManager.getObjectManager().rewindSnapshottable());
            com.openggf.level.objects.NativeSpriteSubmissionAccess.registerRewind(
                    levelManager.getObjectManager(), rewindRegistry);
            com.openggf.level.objects.NativeSstSlotAccess.registerWord2CRewind(levelManager.getObjectManager(), rewindRegistry);
        }
        // Re-registration must preserve the allocator dependency even when rings
        // survived a seamless act transition: objects rebuild their owned SSTs,
        // then rings reserve their separately captured attracted-ring SSTs.
        registerRingAdapter(levelManager.getRingManager());
        if (solidExecutionRegistry instanceof DefaultSolidExecutionRegistry dser) {
            rewindRegistry.register(dser);
        }
        // Register level-event manager adapter (available after gameModule is set).
        LevelEventProvider levelEvents = null;
        List<RewindSnapshottable<?>> eventAdapters = List.of();
        int eventZone = levelManager.getCurrentZone();
        if (levelManager.getGameModule() != null) {
            levelEvents = levelManager.getGameModule().getLevelEventProvider();
            eventAdapters = LevelEventRewindResolver.adapters(levelEvents, eventZone);
            if (!eventAdapters.isEmpty()) registerLevelEventAdapter(eventAdapters.getFirst());
            rewindRegistry.deregister(
                    com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager.REWIND_KEY);
            rewindRegistry.deregister(
                    com.openggf.game.sonic2.titlecard.TitleCardManager.REWIND_KEY);
            if (levelManager.getGameModule().getTitleCardProvider()
                    instanceof com.openggf.game.rewind.RewindSnapshottable<?> titleCard) {
                rewindRegistry.deregister(titleCard.key());
                rewindRegistry.register(titleCard);
            }
        }
        // Preserve stock restore ordering: primary events, title cards, then event extras.
        for (int i = 1; i < eventAdapters.size(); i++) registerLevelEventAdapter(eventAdapters.get(i));
        // Post-restore reconciliation (runs after all entry restores, i.e. after
        // object-manager recreate): let level-event handlers reconcile one-shot
        // sequence state against the restored object set (e.g. S3K AIZ2
        // ship-loop/boss softlock guards), and invalidate the BG incremental-shift
        // window so it re-derives from the restored camera position. The FG
        // tilemap needs no invalidation here (the AIZ2 FG ring self-heals via the
        // bidirectional window reconcile; flat FG tilemaps are layout-pure).
        // Held rewind fires this on every backward step, so it must stay cheap.
        // No-ops outside the zones that need them.
        final LevelEventProvider reconcileTarget = levelEvents;
        rewindRegistry.registerPostRestoreCallback("level-tilemap-event-reconcile", () -> {
            if (reconcileTarget != null) {
                LevelEventRewindResolver.reconcile(reconcileTarget, eventZone);
            }
            var tilemapManager = levelManager.getTilemapManager();
            if (tilemapManager != null) {
                tilemapManager.resetTilemapsForRewindRestore();
            }
        });
    }

    void installContributedZoneAdapters(List<RewindSnapshottable<?>> adapters) {
        if (rewindRegistry == null) return;
        for (String key : contributedZoneRewindKeys) rewindRegistry.deregister(key);
        contributedZoneRewindKeys.clear();
        for (RewindSnapshottable<?> adapter : adapters) {
            if (!com.openggf.game.rewind.RewindAdapterOwnership.isBound(adapter))
                throw new IllegalArgumentException("Contributed zone adapters require engine-owned provenance");
            rewindRegistry.registerOrRefresh(adapter);
            contributedZoneRewindKeys.add(adapter.key());
        }
    }

    private void registerLevelEventAdapter(RewindSnapshottable<?> adapter) {
        rewindRegistry.registerOrRefresh(adapter);
        levelEventExtraRewindKeys.add(adapter.key());
    }

    private void registerWorldRewindAdapter() {
        worldRewindAdapter = WorldRewindAdapterAccess.register(
                java.lang.invoke.MethodHandles.lookup(), worldSession, rewindRegistry);
    }

    /**
     * Registers the current session module's rewindable services idempotently.
     * This is deliberately separate from the core-manager attachment because
     * ROM-bound game services are created later by the level lifecycle.
     */
    public void registerGameModuleRewindAdapters() {
        if (rewindRegistry == null) {
            return;
        }
        var root = com.openggf.game.rewind.NativeRewindAdapterPublication.publicationOwner(
                worldSession.rootGameModule(), worldSession.getGameModule());
        Set<RewindSnapshottable<?>> nativePublications = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        if (root != null) nativePublications.addAll(root.rewindAdapters());
        for (RewindSnapshottable<?> adapter : worldSession.getGameModule().rewindAdapters()) {
            if (nativePublications.contains(adapter))
                com.openggf.game.rewind.NativeRewindAdapterPublication.register(rewindRegistry, root, adapter);
            else rewindRegistry.registerOrRefresh(adapter);
        }
    }

    /**
     * Registers the {@link RingManager} rewind adapter after ring data is
     * available (Phase H of level load, after {@link #registerLevelAdapters}).
     * Safe to call with a null argument -- it is silently ignored.
     */
    public void registerRingAdapter(RingManager ringManager) {
        if (rewindRegistry == null || ringManager == null) {
            return;
        }
        rewindRegistry.deregister("rings");
        rewindRegistry.register(ringManager);
    }

    public void rebindActTransitionManagerAdapters(
            ObjectManager objectManager, RingManager ringManager) {
        if (rewindRegistry == null) {
            return;
        }
        rewindRegistry.deregister("object-manager");
        com.openggf.level.objects.NativeSpriteSubmissionAccess.unregisterRewind(rewindRegistry);
        com.openggf.level.objects.NativeSstSlotAccess.unregisterWord2CRewind(rewindRegistry);
        rewindRegistry.deregister("rings");
        if (objectManager != null) {
            rewindRegistry.register(objectManager.rewindSnapshottable());
            com.openggf.level.objects.NativeSpriteSubmissionAccess.registerRewind(objectManager, rewindRegistry);
            com.openggf.level.objects.NativeSstSlotAccess.registerWord2CRewind(objectManager, rewindRegistry);
        }
        if (ringManager != null) {
            rewindRegistry.register(ringManager);
        }
    }

    /**
     * Registers an {@link com.openggf.game.ObjectArtProvider} that also implements
     * {@link com.openggf.game.rewind.RewindSnapshottable} with the rewind registry.
     * Called from {@link com.openggf.level.LevelManager} after object art is loaded.
     * Safe to call with a null argument; stale optional PLC-art adapters are
     * removed for zones that do not expose a snapshottable provider.
     */
    public void registerPlcArtAdapter(com.openggf.game.ObjectArtProvider provider) {
        if (rewindRegistry == null) {
            return;
        }
        deregisterPlcArtAdapters();
        if (provider == null) {
            return;
        }
        if (ObjectArtOverlayProvider.owner(provider)
                instanceof com.openggf.game.rewind.RewindSnapshottable<?> snap) {
            rewindRegistry.deregister(snap.key());
            rewindRegistry.register(snap);
        }
    }

    /**
     * Registers a {@link com.openggf.level.animation.AnimatedPatternManager} that also
     * implements {@link com.openggf.game.rewind.RewindSnapshottable} with the rewind
     * registry. Called from {@link com.openggf.level.LevelManager#initAnimatedContent()}.
     * Safe to call with a null argument; stale optional pattern animator
     * adapters are removed for zones without an animated pattern manager.
     */
    public void registerPatternAnimatorAdapter(
            com.openggf.level.animation.AnimatedPatternManager mgr) {
        if (rewindRegistry == null) {
            return;
        }
        rewindRegistry.deregister(PATTERN_ANIMATOR_REWIND_KEY);
        if (mgr == null) {
            return;
        }
        if (mgr instanceof com.openggf.game.rewind.RewindSnapshottable<?> snap) {
            rewindRegistry.deregister(snap.key());
            rewindRegistry.register(snap);
        }
    }

    /**
     * Registers a rewind adapter capturing the active bonus-stage coordinator's
     * reward accumulators and native lifecycle/runtime state for a supported
     * interior. No-op when rewind is unavailable. Idempotent -- deregisters any prior adapter first.
     */
    public void registerBonusStageAdapter(BonusStageProvider provider) {
        if (rewindRegistry == null) {
            return;
        }
        rewindRegistry.deregister(BonusStageCoordinatorRewindAdapter.KEY);
        com.openggf.game.internal.BonusStageRuntimeRewindAccess.register(rewindRegistry, provider);
        if (provider instanceof AbstractBonusStageCoordinator coordinator
                && provider.supportsRewind()) {
            rewindRegistry.register(new BonusStageCoordinatorRewindAdapter(coordinator));
        }
    }

    /** Removes the bonus-stage coordinator rewind adapter on stage exit. */
    public void deregisterBonusStageAdapter() {
        if (rewindRegistry != null) {
            rewindRegistry.deregister(BonusStageCoordinatorRewindAdapter.KEY);
            com.openggf.game.internal.BonusStageRuntimeRewindAccess.unregister(rewindRegistry);
        }
    }

    public void registerSpecialStageAdapter(SpecialStageProvider provider) {
        if (rewindRegistry == null) {
            return;
        }
        registeredSpecialStageProvider = provider;
        rewindRegistry.deregister(SpecialStageProvider.SPECIAL_STAGE_REWIND_KEY);
        if (provider != null && provider.supportsRewind()) {
            provider.rewindAdapter().ifPresent(rewindRegistry::register);
        }
    }

    /** Exact provider whose state belongs to this registry's special-stage segment. */
    public SpecialStageProvider getRegisteredSpecialStageProvider() {
        return registeredSpecialStageProvider;
    }

    public void deregisterSpecialStageAdapter() {
        registeredSpecialStageProvider = null;
        if (rewindRegistry != null) {
            rewindRegistry.deregister(SpecialStageProvider.SPECIAL_STAGE_REWIND_KEY);
        }
    }

    private void deregisterPlcArtAdapters() {
        for (String key : PLC_ART_REWIND_KEYS) {
            rewindRegistry.deregister(key);
        }
    }

    /**
     * Live history for a self-contained playable with its own input clock
     * and optional private sound stream. One owner per run. Its frame zero
     * and restores cannot touch a suspended world's registry, mixer or
     * controller, and no caller receives the mutable registry.
     */
    public static final class IsolatedHistory {
        private final LiveRewindInputSource inputs = new LiveRewindInputSource();
        private final RewindController controller;
        private final int interval;
        private final int retention;

        public IsolatedHistory(RewindSnapshottable<?> gameplay, RewindSnapshottable<?> sound,
                               EngineStepper replay, int interval, int retainFrames) {
            if (retainFrames < 1) throw new IllegalArgumentException("An enabled history must retain frames");
            this.interval = interval;
            this.retention = retainFrames;
            var registry = new RewindRegistry();
            registry.register(gameplay);
            if (sound != null) registry.register(sound);
            controller = new RewindController(registry, new InMemoryKeyframeStore(), inputs, replay, interval);
        }

        /** Publish the input only after the live update completed successfully. */
        public void record(Bk2FrameInput input) {
            if (controller.currentFrame() < inputs.frameCount() - 1) {
                inputs.discardAfter(controller.currentFrame());
                controller.invalidateCourseFuture();
            }
            inputs.appendFrame(input);
            controller.recordExternalStep();
            if (controller.currentFrame() % interval == 0) {
                inputs.discardBefore(controller.pruneHistoryToRetainFrames(retention));
            }
        }

        public void reset() {
            inputs.resetToFrameZero();
            controller.resetToFrameZero();
        }

        public boolean rewind() {
            return controller.stepBackward();
        }
    }

    /**
     * Constructs and installs a {@link RewindController} and
     * {@link PlaybackController} backed by this context's registry. Replaces
     * any previously installed controllers.
     *
     * @throws IllegalStateException if {@link #attachGameplayManagers} has
     *         not been called yet (registry is null)
     */
    public PlaybackController installPlaybackController(
            InputSource inputs,
            EngineStepper stepper,
            int keyframeInterval) {
        if (rewindRegistry == null) {
            throw new IllegalStateException(
                    "rewindRegistry not initialised — call attachGameplayManagers first");
        }
        this.rewindController = new RewindController(
                rewindRegistry,
                new InMemoryKeyframeStore(),
                inputs,
                stepper,
                keyframeInterval,
                audioManager,
                profiler);
        this.playbackController = new PlaybackController(rewindController);
        return playbackController;
    }

    /** Retires only the caller's installation; another playback owner may already have replaced it. */
    public void uninstallPlaybackController(RewindController expected) {
        if (rewindController == expected) {
            rewindController = null;
            playbackController = null;
        }
    }

    /** Returns the installed {@link RewindController}, or {@code null} if not yet installed. */
    public RewindController getRewindController() {
        return rewindController;
    }

    /** Returns the installed {@link PlaybackController}, or {@code null} if not yet installed. */
    public PlaybackController getPlaybackController() {
        return playbackController;
    }

    public void setRewindBoundaryReporter(RewindBoundaryReporter reporter) {
        this.rewindBoundaryReporter = reporter != null ? reporter : RewindBoundaryReporter.NO_OP;
    }

    public void markRewindBoundary(RewindBoundary boundary) {
        if (boundary != null) {
            rewindBoundaryReporter.markBoundary(boundary);
        }
    }

    /** Attaches the live loop's input publisher without capturing its current handler. */
    void setScheduledPlaybackInputPublisher(Runnable publisher) {
        if (!managersTornDown) {
            scheduledPlaybackInputPublisher = publisher;
        }
    }

    /** A stale loop must not detach a newer loop's publisher. */
    void clearScheduledPlaybackInputPublisher(Runnable publisher) {
        if (scheduledPlaybackInputPublisher == publisher) {
            scheduledPlaybackInputPublisher = null;
        }
    }

    /** Publishes a newly activated movie row before the destination's first body. */
    void publishScheduledPlaybackInput() {
        Runnable publisher = scheduledPlaybackInputPublisher;
        if (!managersTornDown && publisher != null) {
            publisher.run();
        }
    }

    // ── Bonus stage provider ─────────────────────────────────────────────

    /** Heroes mode's switch owner for this session, or {@code null} for a native competition roster. */
    public HeroesModeRuntime getHeroesMode() {
        return heroesMode;
    }

    void attachHeroesMode(HeroesModeRuntime runtime) {
        this.heroesMode = runtime;
    }

    /**
     * Returns the active bonus stage provider, or
     * {@link NoOpBonusStageProvider#INSTANCE} when no bonus stage is active.
     * Owned here (gameplay-scoped) so callers can resolve it via
     * {@link com.openggf.game.session.SessionManager#getCurrentGameplayMode()}
     * without consulting a process-wide gameplay locator.
     */
    public BonusStageProvider getActiveBonusStageProvider() {
        return activeBonusStageProvider;
    }

    public void setActiveBonusStageProvider(BonusStageProvider provider) {
        this.activeBonusStageProvider = provider != null ? provider : NoOpBonusStageProvider.INSTANCE;
    }

    @Override
    public GameMode getGameMode() {
        return GameMode.LEVEL;
    }

    @Override
    public void destroy() {
        tearDownManagers();
    }

    /**
     * Tears down each independent owner in the existing lifecycle order. A
     * failed step does not strand later owners; references are always cleared.
     * Reentrant or repeated teardown is a no-op, including after failure.
     */
    public void tearDownManagers() {
        if (managersTornDown || managersTearingDown) return;
        managersTearingDown = true;
        var cleanup = new GameplayCleanup();
        // Native state is still available here even if the creator controller is quarantined.
        cleanup.run(controlledPresentation::resetForMissingSnapshot);
        cleanup.run(directedPlayerLease::abort);
        managersTornDown = true;
        scheduledPlaybackInputPublisher = null;
        try {
            // Hand the session's final V-int count back to the power-on carrier.
            cleanup.run(() -> EngineServices.current().vIntRunCounter().unbindObjectClock());
            cleanup.run(() -> installGameplayInputFilter(GameplayInputFilter.IDENTITY));
            cleanup.run(() -> WorldSessionPolicyAccess.closeScreens(worldSession));
            cleanup.run(this::closeInputOverlay);
            cleanup.run(this::closeFrameController);
            // Creator failure or quarantine must not strand host-owned PCM leases.
            for (var replay : audioReplays) cleanup.run(replay::close);
            audioReplays.clear();
            Runnable replayClose = hardwareTimingReplayCloseHook;
            hardwareTimingReplayCloseHook = null;
            if (replayClose != null) cleanup.run(replayClose);
            if (rewindRegistry != null) {
                cleanup.run(() -> rewindRegistry.deregister(HardwareTimingService.REWIND_KEY));
                cleanup.run(() -> rewindRegistry.deregister(DynamicArtLifecycleService.REWIND_KEY));
                cleanup.run(() -> runtimeArtCoordinator.deregisterRewindAdapters(rewindRegistry));
                cleanup.run(() -> rewindRegistry.deregister(seamlessTransitionResourceHandoffs.key()));
            }
            cleanup.run(hardwareTiming::resetForMissingSnapshot);
            cleanup.run(() -> {
                if (dynamicArtLifecycle.isRunActive()) dynamicArtLifecycle.finishRun();
            });
            cleanup.run(dynamicArtLifecycle::resetForMissingSnapshot);
            cleanup.run(runtimeArtCoordinator::resetForMissingSnapshot);
            cleanup.run(plcFrameLifecycle::reset);
            cleanup.run(seamlessTransitionResourceHandoffs::resetForMissingSnapshot);
            hardwareTimingBoundaryObserver = HardwareTimingBoundaryObserver.NO_OP;
            cleanup.whenPresent(heroesMode, HeroesModeRuntime::release);
            cleanup.whenPresent(zoneLayoutMutationPipeline, ZoneLayoutMutationPipeline::clear);
            cleanup.run(kosinskiModuleQueue::clear);
            cleanup.whenPresent(solidExecutionRegistry, SolidExecutionRegistry::clearTransientState);
            cleanup.whenPresent(animatedTileChannelGraph, AnimatedTileChannelGraph::clear);
            cleanup.whenPresent(specialRenderEffectRegistry, SpecialRenderEffectRegistry::clear);
            cleanup.whenPresent(advancedRenderModeController, AdvancedRenderModeController::clear);
            cleanup.whenPresent(paletteOwnershipRegistry, PaletteOwnershipRegistry::clear);
            cleanup.whenPresent(zoneRuntimeRegistry, ZoneRuntimeRegistry::clear);
            cleanup.whenPresent(levelManager, LevelManager::resetGameplayState);
            cleanup.whenPresent(spriteManager, SpriteManager::resetState);
            cleanup.whenPresent(collisionSystem, CollisionSystem::resetState);
            cleanup.whenPresent(terrainCollisionManager, TerrainCollisionManager::resetState);
            cleanup.whenPresent(parallaxManager, ParallaxManager::resetState);
            cleanup.whenPresent(waterSystem, WaterSystem::reset);
            cleanup.whenPresent(fadeManager, FadeManager::cancel);
            cleanup.whenPresent(gameStateManager, GameStateManager::resetState);
            cleanup.whenPresent(timerManager, TimerManager::resetState);
            cleanup.whenPresent(camera, Camera::resetState);
        } finally {
            cleanup.run(() -> GroundSensor.setLevelManager(null));
            clearManagerReferences();
            managersTearingDown = false;
        }
        cleanup.throwIfFailed();
    }

    private void closeInputOverlay() {
        try {
            var overlay = worldSession.getGameModule().getGameService(com.openggf.game.LevelInputOverlay.class);
            if (overlay != null) overlay.close();
        } catch (com.openggf.level.objects.ObjectCallbackAbortException quarantined) {
            LOG.warning("Overlay owner unavailable during cleanup; host resources released");
        }
    }

    private void closeFrameController() {
        try {
            var frameController = worldSession.getGameModule().gameplayFrameController();
            if (frameController != null) frameController.close();
        } catch (com.openggf.level.objects.ObjectCallbackAbortException quarantined) {
            LOG.warning("Frame controller owner unavailable during cleanup");
        }
    }

    private void clearManagerReferences() {
        com.openggf.level.objects.NativeSpriteSubmissionAccess.unregisterRewind(rewindRegistry);
        com.openggf.level.objects.NativeSstSlotAccess.unregisterWord2CRewind(rewindRegistry);
        zoneLayoutMutationPipeline = null;
        advancedRenderModeController = null;
        specialRenderEffectRegistry = null;
        animatedTileChannelGraph = null;
        paletteOwnershipRegistry = null;
        zoneRuntimeRegistry = null;
        backgroundPlaneCollisionProvider = null;
        levelManager = null;
        spriteManager = null;
        collisionSystem = null;
        terrainCollisionManager = null;
        parallaxManager = null;
        waterSystem = null;
        solidExecutionRegistry = null;
        rng = null;
        audioManager = null;
        fadeManager = null;
        gameStateManager = null;
        timerManager = null;
        camera = null;
        activeBonusStageProvider = NoOpBonusStageProvider.INSTANCE;
        rewindController = null;
        playbackController = null;
        registeredSpecialStageProvider = null;
        rewindBoundaryReporter = RewindBoundaryReporter.NO_OP;
        levelEventExtraRewindKeys.clear();
        contributedZoneRewindKeys.clear();
        worldRewindAdapter = null;
        rewindRegistry = null;
    }

    /**
     * Resets session-progress counters to "fresh gameplay" defaults — score,
     * rings, lives, emeralds, timer, and (via LevelManager) checkpoint state.
     * Per the session ownership migration design
     * (docs/architecture/designs/2026-04-07-runtime-ownership-migration-design.md),
     * editor exit must reinitialize gameplay session state as fresh gameplay,
     * not resumed state. Call this from the exit-editor flow after a new
     * gameplay mode context is wired up.
     */
    public void initializeFreshGameplayState() {
        kosinskiModuleQueue.clear();
        if (gameStateManager != null) {
            gameStateManager.resetState();
        }
        if (timerManager != null) {
            timerManager.resetState();
        }
        if (levelManager != null) {
            com.openggf.game.RespawnState checkpoint = levelManager.getCheckpointState();
            if (checkpoint != null) {
                checkpoint.clear();
            }
        }
    }
}
