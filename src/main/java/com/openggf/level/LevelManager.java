package com.openggf.level;

import com.openggf.game.EngineOnly;
import com.openggf.game.GameOverExit;


import com.openggf.game.session.EngineContext;
import com.openggf.game.*;
import com.openggf.Engine;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.editor.persistence.EditorSaveManager;
import com.openggf.game.Game;
import com.openggf.data.Rom;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.resources.DynamicArtDecisionOwner;
import com.openggf.game.GameStateManager;
import com.openggf.game.ZoneFeatureProvider;
import com.openggf.debug.DebugObjectArtViewer;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.game.mutation.LayoutMutationContext;
import com.openggf.game.mutation.LevelMutationSurface;
import com.openggf.game.mutation.MutationEffects;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.palette.CustomZonePaletteBridge;
import com.openggf.game.palette.PaletteWriteSupport;
import com.openggf.game.modzone.ModZoneRuntimeContribution;
import com.openggf.game.modzone.ModZoneRuntimeProfile;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.rewind.snapshot.LevelSnapshot;
import com.openggf.game.rewind.snapshot.LevelTilemapSnapshot;
import com.openggf.game.render.AdvancedRenderModeController;
import com.openggf.game.render.SpecialRenderEffectRegistry;
import com.openggf.game.render.SpecialRenderEffectStage;
import com.openggf.game.rewind.RewindBoundary;
import com.openggf.game.rules.CameraRules;
import com.openggf.game.rules.CollisionRules;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.ObjectInteractionRules;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.session.GameplayInputFilterAccess;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSession;
import com.openggf.game.session.PatternWindowSessionState;
import com.openggf.level.rewind.LevelRewindSnapshotAdapter;
import com.openggf.level.rewind.LevelTilemapRewindAdapter;
import com.openggf.level.objects.HudPaletteBridgeAccess;
import com.openggf.level.objects.HudProfile;
import com.openggf.level.objects.HudProfileAccess;
import com.openggf.level.objects.HudRenderManager;
import com.openggf.level.objects.HudStaticArt;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.PatternAtlas;
import com.openggf.graphics.PatternAtlasInternalAccess;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.audio.AudioManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.RenderContext;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.render.BackgroundRenderer;
import com.openggf.level.objects.DefaultObjectServices;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindClassResolver;
import com.openggf.level.objects.PersistentRespawnState;
import com.openggf.level.objects.TouchResponseTable;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.level.rings.RingManager;
import com.openggf.level.rings.RingSpriteSheet;
import com.openggf.level.resources.DeferredLevelResourceTracker;
import com.openggf.level.resources.PreparableLevelLoader;
import com.openggf.level.resources.PreparedLevelBuild;
import com.openggf.level.scroll.BgTilemapUpdateMode;
import com.openggf.level.animation.AnimatedPaletteManager;
import com.openggf.level.animation.AnimatedPaletteProvider;
import com.openggf.level.animation.AnimatedPatternManager;
import com.openggf.level.animation.AnimatedPatternProvider;
import com.openggf.physics.CollisionSystem;
import com.openggf.physics.Direction;
import com.openggf.sprites.Sprite;
import com.openggf.game.PowerUpObject;
import com.openggf.level.objects.DefaultPowerUpSpawner;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SidekickCpuController;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.logging.Logger;

import static java.util.logging.Level.SEVERE;
import static com.openggf.platform.gl.GL.glClearColor;

/**
 * Manages the loading and rendering of game levels.
 */
@com.openggf.game.ModApi
public class LevelManager extends InitialProcessSpritesLevelManagerBase {
    private SeamlessLevelTransitionRequest executingSeamlessTransitionRequest;

    void beginSeamlessTransitionLoad(SeamlessLevelTransitionRequest request) {
        executingSeamlessTransitionRequest = request;
    }

    void endSeamlessTransitionLoad() {
        executingSeamlessTransitionRequest = null;
    }

    @EngineOnly
    public SeamlessLevelTransitionRequest getExecutingSeamlessTransitionRequest() {
        return executingSeamlessTransitionRequest;
    }

    static final Logger LOGGER = Logger.getLogger(LevelManager.class.getName());
    static final int OBJECT_PATTERN_BASE = PatternAtlasRange.OBJECTS.base();
    private static final int HUD_PATTERN_BASE = PatternAtlasRange.HUD.base();
    /** Base for extra sidekick-style DPLC banks — above water (0x30000) and below title cards (0x40000). */
    @EngineOnly
    public static final int SIDEKICK_PATTERN_BASE = PatternAtlasRange.SIDEKICK_BANKS.base();
    private static final Palette.Color BLACK_BACKDROP = new Palette.Color((byte) 0, (byte) 0, (byte) 0);
    /** Scratch for {@link #resolveLevelBackdropColor()} while a palette fade covers the backdrop line. */
    private final Palette.Color fadedBackdrop = new Palette.Color();
    // Local mirror of the loaded Level owned by WorldSession. Reads use this
    // field directly for speed; writes go through writeCurrentLevel() to keep
    // the world session in sync.
    Level level;
    int blockPixelSize = 128;  // cached from level
    // Block-grid index math (pow2 fast path); recomputed in cacheLevelDimensions().
    BlockGridIndexer blockGrid = new BlockGridIndexer(128);
    /** Owns block/chunk/pattern resolution from world coordinates. */
    private final LevelLayoutLookup layoutLookup = new LevelLayoutLookup(this);
    int chunksPerBlockSide = 8;
    // Cached level pixel dimensions (immutable once level loads).
    // Avoids repeated getLayerWidthBlocks()*blockPixelSize in hot-path collision lookups.
    int cachedFgWidthPx;
    int cachedFgHeightPx;
    int cachedBgWidthPx;           // Full map width for BG layer (used for block lookups)
    int cachedBgContiguousWidthPx; // Contiguous BG data width from column 0 (for bgTilemapBaseX wrapping)
    int cachedBgHeightPx;
    Game game;
    GameModule gameModule;
    boolean levelEntryBegun;
    private com.openggf.game.presentation.LoadedLevelScene sceneResources;
    private Level sceneResourceLevel;
    private long sceneResourceGeneration = -1;

    @EngineOnly
    public Game getGame() {
        return game;
    }

    @EngineOnly
    public GameModule getGameModule() {
        return gameModule;
    }

    /** Project the current visible course without ticking camera, objects, animation or loading windows. */
    public com.openggf.game.presentation.ScenePresentationFrame captureScene(
            long revision, com.openggf.game.presentation.PlayerPresentationPose pose) {
        return captureScene(revision, pose, 0, 0);
    }

    /**
     * Projects a bounded decoded-terrain envelope around the current native view.
     * Surveying preserves the current animation/deformation phase and native
     * visible object pass; it never moves the camera or loads another object window.
     */
    public com.openggf.game.presentation.ScenePresentationFrame captureScene(
            long revision, com.openggf.game.presentation.PlayerPresentationPose pose, int marginX, int marginY) {
        int width = camera.getWidth(), height = camera.getHeight();
        if (marginX < 0 || marginX > width || marginY < 0 || marginY > height
                || (long) (width + 2 * marginX) * (height + 2 * marginY) > 1_612_800) {
            throw new IllegalArgumentException("Terrain survey envelope exceeds limits");
        }
        var resources = sceneResources();
        var sprites = levelRenderer.captureSceneSpriteTable(spriteManager);
        int[] horizontal = parallaxManager == null ? new int[cachedScreenHeight] : parallaxManager.getHScrollForShader().clone();
        var renderMode = levelRenderer.getCurrentAdvancedRenderFrameState();
        if (!renderMode.enableForegroundHeatHaze() && !renderMode.enablePerLineForegroundScroll()) {
            // The production FG tile pass uses uniform camera X unless its render mode
            // selects per-line scrolling. EHZ's unwritten final HScroll words affect BG only.
            int foreground = (-camera.getXWithShake() & 0xFFFF) << 16;
            for (int line = 0; line < horizontal.length; line++) horizontal[line] = foreground | (horizontal[line] & 0xFFFF);
        }
        int foregroundY = parallaxManager == null ? camera.getY() : parallaxManager.getVscrollFactorFG();
        int backgroundY = parallaxManager == null ? 0 : parallaxManager.getVscrollFactorBG();
        return resources.capture(revision, java.util.Objects.requireNonNull(pose), sprites, camera.getFocusedSprite(),
                camera.getXWithShake(), camera.getYWithShake(), width, height,
                horizontal, foregroundY, backgroundY, marginX, marginY);
    }

    /** Create a presentation-only consumer using art decoded from this session's own ROM load. */
    public com.openggf.game.presentation.SceneViewPresenter createScenePresenter() {
        return sceneResources().presenter(camera.getWidth(), camera.getHeight());
    }

    private com.openggf.game.presentation.LoadedLevelScene sceneResources() {
        if (level == null) throw new IllegalStateException("No loaded course resources");
        if (sceneResources == null || sceneResourceLevel != level || sceneResourceGeneration != completedProductionLoadGeneration) {
            try {
                sceneResources = new com.openggf.game.presentation.LoadedLevelScene(this, graphicsManager);
                sceneResourceLevel = level;
                sceneResourceGeneration = completedProductionLoadGeneration;
            } catch (IOException e) {
                throw new java.io.UncheckedIOException("ROM scene resources could not be decoded", e);
            }
        }
        return sceneResources;
    }

    GameModule activeGameModule() {
        if (gameModule != null) {
            return gameModule;
        }
        WorldSession world = SessionManager.getCurrentWorldSession();
        if (world != null && world.getGameModule() != null) {
            return world.getGameModule();
        }
        return GameServices.currentOrBootstrapGameModule();
    }

    PlayableCharacterRegistry playableCharacterRegistry() {
        return worldSession.getPlayableCharacterRegistry();
    }

    GameDataSource worldDataSource() {
        return worldSession.getDataSource();
    }

    /** Collision model metadata only; frame scheduling may still use inline checkpoints. */
    private boolean isUnifiedCollisionModel() {
        var modulePolicies = activeGameModule().getPolicies();
        GameRules rules = modulePolicies != null ? modulePolicies.rules() : null;
        return rules != null
                && rules.collision() != null
                && rules.collision().collisionModel() == com.openggf.game.CollisionModel.UNIFIED;
    }

    /** Returns the tilemap lifecycle delegate. */
    @EngineOnly
    public LevelTilemapManager getTilemapManager() {
        return tilemapManager;
    }

    GraphicsManager graphicsManager;
    AudioManager audioManager;
    SpriteManager spriteManager;
    private CollisionSystem collisionSystem;
    WaterSystem waterSystem;
    private GameStateManager gameState;

    /** The retained level/editor renderer reads its injected owner, even while gameplay is parked. */
    GameStateManager boundaryGameState() { return gameState; }
    SonicConfigurationService configService;
    DebugOverlayManager overlayManager;
    LevelDebugRenderer debugRenderer;
    PerformanceProfiler profiler;
    private CrossGameFeatureProvider crossGameFeatures;
    final List<List<LevelDescriptor>> levels = new ArrayList<>();
    private final LevelLostRingSpawnCoordinator lostRingSpawnCoordinator =
            new LevelLostRingSpawnCoordinator(this);
    private final WorldSession worldSession;
    private ZoneProgressionPlan zoneProgressionPlan = ZoneProgressionPlan.LINEAR;
    private ZoneProgressionPlan.ZoneTopology zoneProgressionTopology;
    // Local mirror of zone/act state owned by WorldSession. Reads use these
    // fields directly for speed; writes go through writeCurrentZone /
    // writeCurrentAct / writeApparentAct so both copies stay in sync.
    int currentAct = 0;
    private int apparentAct = 0;
    int currentZone = 0;
    private boolean resetCounterPlacementAfterCameraSnap;
    private final ModuleLevelLoadController moduleLevelLoads = new ModuleLevelLoadController();
    long completedProductionLoadGeneration;

    final FreshLevelTransitionBoundaryController freshLevelTransitionBoundary = new FreshLevelTransitionBoundaryController();
    NativeLevelLoadController nativeLoads = new NativeLevelLoadController();

    void writeCurrentZone(int zone) {
        this.currentZone = zone;
        worldSession.setCurrentZone(zone);
    }

    void writeCurrentAct(int act) {
        this.currentAct = act;
        worldSession.setCurrentAct(act);
    }

    void writeApparentAct(int act) {
        this.apparentAct = act;
        worldSession.setApparentAct(act);
    }

    void writeCurrentLevel(Level level) {
        LevelCreations.releaseIfReplaced(this.level, level);
        this.level = level;
        worldSession.setCurrentLevel(level);
        // BEGIN HCZ1_DIRECT_FF_TARGET_INSTALL: report the original write, never infer load success.
        notifyNativePlcTargetInstalled();
        // END HCZ1_DIRECT_FF_TARGET_INSTALL
    }

    // BEGIN HCZ1_DIRECT_FF_LOAD_ADMISSION: actual owner outcomes, never captured or producer-minted.
    record NativePlcLoadAdmission(
            com.openggf.game.internal.WorldPlcPatternPublication owner, Object attempt) { }
    NativePlcLoadAdmission nativePlcLoadAdmission;

    private com.openggf.game.internal.WorldPlcPatternPublication nativePlcTargetPublication() {
        return worldSession != null && com.openggf.game.session.WorldPlcLifecycleAccess.owned(worldSession)
                instanceof com.openggf.game.internal.WorldPlcPatternPublication publication ? publication : null;
    }

    NativePlcLoadAdmission beginNativePlcLoadAdmission() {
        var publication = nativePlcTargetPublication();
        if (publication == null) return null;
        try {
            Object attempt = publication.beginLevelTargetLoad(this);
            return attempt != null ? new NativePlcLoadAdmission(publication, attempt) : null;
        } catch (RuntimeException | Error refused) {
            // The native carrier revokes before allocating an attempt. Its
            // bookkeeping must neither replace an original load error nor
            // turn a notification failure into completed admission.
            return null;
        }
    }

    private void notifyNativePlcTargetInstalled() {
        var publication = nativePlcTargetPublication();
        if (publication == null) return;
        try {
            publication.levelTargetInstalled(this,
                    nativePlcLoadAdmission != null && nativePlcLoadAdmission.owner() == publication
                            ? nativePlcLoadAdmission.attempt() : null, level);
        } catch (RuntimeException | Error refused) {
            // Installation does not complete admission. Preserve the original
            // write's error contract; the pending/unknown target stays closed.
        }
    }

    void finishNativePlcLoadAdmission(NativePlcLoadAdmission admission, boolean completed) {
        if (admission == null) return;
        try {
            admission.owner().finishLevelTargetLoad(this, admission.attempt(), level, completed);
        } catch (RuntimeException | Error refused) {
            // Completion is the carrier's last operation; failure leaves it
            // closed and never masks the original assembly/policy exception.
        }
    }
    void revokeNativePlcTargetAdmission() {
        var publication = nativePlcTargetPublication();
        if (publication == null) return;
        try {
            publication.finishLevelTargetLoad(this, null, level, false);
        } catch (RuntimeException | Error refused) {
            // Never replace an enclosing original load/cleanup failure.
        }
    }
    // END HCZ1_DIRECT_FF_LOAD_ADMISSION
    int frameCounter = 0;
    java.util.OptionalInt sceneSpawnX = java.util.OptionalInt.empty();
    java.util.OptionalInt sceneSpawnY = java.util.OptionalInt.empty();
    ObjectManager objectManager;
    private RewindClassResolver rewindClassResolver = RewindClassResolver.ENGINE_ONLY;

    public void setRewindClassResolver(RewindClassResolver resolver) {
        rewindClassResolver = java.util.Objects.requireNonNull(resolver, "resolver");
        if (objectManager != null) objectManager.setRewindClassResolver(resolver);
    }
    private int ringFloorCheckCounterPhase;
    RingManager ringManager;
    private boolean pendingTransitionRingInitialization;
    ZoneFeatureProvider zoneFeatureProvider;
    TouchResponseTable touchResponseTable;
    ObjectRenderManager objectRenderManager;
    boolean authoringView;
    HudRenderManager hudRenderManager;
    private HudProfile activeHudProfile = HudProfile.stock();
    AnimatedPatternManager animatedPatternManager;
    LevelAnimationInternalAccess.Binding nativePatternBinding;
    LevelAnimationInternalAccess.Binding nativePaletteBinding;
    AnimatedPaletteManager animatedPaletteManager;
    ModZoneRuntimeProfile activeModZoneRuntimeProfile;
    final LevelContributedZoneRuntime contributedZoneRuntime;
    private ModZoneRuntimeContribution activeModZoneRuntimeContribution;
    private CustomZonePaletteBridge activeCustomZonePaletteBridge;
    LevelState levelGamestate;

    // GPU tilemap lifecycle delegate (build/cache/upload/invalidate)
    LevelTilemapManager tilemapManager;

    // All transition request/consume state lives in the coordinator
    private final LevelTransitionCoordinator transitions;

    // ROM: LZ3/SBZ2 vertical wrapping — FG layer wraps Y instead of clamping
    boolean verticalWrapEnabled = false;

    // ROM collision-layout row-index mask (see layoutLookupY). 0 = not modelled.
    int collisionLayoutYMask;

    // Background rendering support
    ParallaxManager parallaxManager;
    boolean useShaderBackground = true; // Feature flag for shader background


    // Cached screen dimensions (avoids repeated config service lookups)
    int cachedScreenWidth;
    int cachedScreenHeight;

    // Camera reference for frustum culling
    Camera camera;

    // Rendering pipeline (extracted from LevelManager — see LevelRenderer).
    private final LevelRenderer levelRenderer = new LevelRenderer(this);
    final LevelFrameRuntimeUpdater frameRuntimeUpdater = new LevelFrameRuntimeUpdater(this);
    final LevelRunway runway = new LevelRunway(this);
    private final LevelPlayableArtInitializer playableArtInitializer;
    private final LevelDirtyRegionDispatcher dirtyRegionDispatcher;
    final LevelWaterCoordinator waterCoordinator;
    final LevelCheckpointCoordinator checkpointCoordinator;
    private final LevelActTransitionExecutor actTransitionExecutor;
    private final LevelSeamlessTransitionExecutor seamlessTransitionExecutor;
    final LevelZoneLoadExecutor zoneLoadExecutor;
    private EngineContext engineServices; private EditorSaveManager editorSaveManager;

    @EngineOnly
    @Deprecated(forRemoval = true)
    protected LevelManager() {
        throw new IllegalStateException("LevelManager requires explicit gameplay-mode dependencies");
    }

    /**
     * Constructs a LevelManager with explicit manager dependencies.
     * Used by session-owned gameplay-mode construction to inject peers instead of
     * reading from singletons.
     */
    @EngineOnly
    public LevelManager(Camera camera, SpriteManager spriteManager,
                        ParallaxManager parallaxManager, CollisionSystem collisionSystem,
                        WaterSystem waterSystem, GameStateManager gameState,
                        EngineContext engineServices, WorldSession worldSession) {
        this.camera = camera;
        this.spriteManager = spriteManager;
        this.parallaxManager = parallaxManager;
        this.collisionSystem = collisionSystem;
        this.waterSystem = waterSystem;
        this.gameState = gameState;
        this.worldSession = worldSession;
        this.transitions = new LevelTransitionCoordinator(worldSession);
        this.contributedZoneRuntime = new LevelContributedZoneRuntime(this, worldSession);
        this.graphicsManager = engineServices.graphics();
        this.audioManager = engineServices.audio();
        this.configService = engineServices.configuration();
        this.overlayManager = engineServices.debugOverlay();
        this.profiler = engineServices.profiler();
        this.crossGameFeatures = engineServices.crossGameFeatures();
        this.engineServices = engineServices;
        this.playableArtInitializer = new LevelPlayableArtInitializer(
                this, spriteManager, graphicsManager, configService, crossGameFeatures);
        this.dirtyRegionDispatcher = new LevelDirtyRegionDispatcher(this);
        this.waterCoordinator = new LevelWaterCoordinator(this);
        this.checkpointCoordinator = new LevelCheckpointCoordinator(this);
        this.actTransitionExecutor = new LevelActTransitionExecutor(this);
        this.seamlessTransitionExecutor = new LevelSeamlessTransitionExecutor(this, transitions);
        this.zoneLoadExecutor = new LevelZoneLoadExecutor(this, transitions);
        this.cachedScreenWidth = configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        this.cachedScreenHeight = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
        // Inherit any zone/act metadata and loaded Level already on the
        // world session (e.g. after editor exit when WorldSession survives
        // but LevelManager is freshly constructed).
        this.currentZone = worldSession.getCurrentZone();
        this.currentAct = worldSession.getCurrentAct();
        this.apparentAct = worldSession.getApparentAct();
        this.level = worldSession.getCurrentLevel();
    }

    /**
     * Installs detached static terrain without starting a level, object execution,
     * artwork, zone events, audio, camera scrolling, or global service registration.
     * The supplied Level must be owned by the caller and remain unchanged while used.
     */
    @EngineOnly
    public void initializeCollisionOnly(Level terrain, int zone, int act) {
        if (level != null || objectManager != null) {
            throw new IllegalStateException("Collision-only terrain requires a fresh level manager");
        }
        gameModule = worldSession.getGameModule();
        writeCurrentLevel(java.util.Objects.requireNonNull(terrain, "terrain"));
        writeCurrentZone(zone);
        writeCurrentAct(act);
        writeApparentAct(act);
        blockPixelSize = terrain.getBlockPixelSize();
        chunksPerBlockSide = terrain.getChunksPerBlockSide();
        cacheLevelDimensions();
    }

    @EngineOnly
    public void setEditorSaveManager(EditorSaveManager editorSaveManager) { this.editorSaveManager = editorSaveManager; }

    /**
     * Refreshes the zone list from the current GameModule's ZoneRegistry.
     * Called during level loading to ensure zones match the current game.
     */
    void refreshZoneList() {
        levels.clear();
        com.openggf.game.ZoneRegistry registry = gameModule.getZoneRegistry();
        levels.addAll(registry.getAllZones());
        setZoneProgressionPlan(registry.progressionPlan(), registry.progressionTopology());
    }

    /**
     * Installs one immutable progression plan and the registry snapshot it was
     * built against. Mod catalog integration owns construction of both values;
     * the level manager only executes the frozen result.
     */
    @EngineOnly
    public void setZoneProgressionPlan(ZoneProgressionPlan plan,
                                       ZoneProgressionPlan.ZoneTopology topology) {
        java.util.Objects.requireNonNull(plan, "plan");
        java.util.Objects.requireNonNull(topology, "topology");
        validateProgressionTopology(topology);
        plan.requireCompatible(topology);
        this.zoneProgressionPlan = plan;
        this.zoneProgressionTopology = topology;
    }

    private ZoneProgressionPlan.ZoneTopology activeProgressionTopology() {
        if (zoneProgressionTopology != null) {
            validateProgressionTopology(zoneProgressionTopology);
            return zoneProgressionTopology;
        }
        int[] actCounts = new int[levels.size()];
        for (int zone = 0; zone < levels.size(); zone++) {
            actCounts[zone] = levels.get(zone).size();
        }
        return ZoneProgressionPlan.ZoneTopology.linear(actCounts);
    }

    private void validateProgressionTopology(ZoneProgressionPlan.ZoneTopology topology) {
        if (levels.isEmpty()) {
            return;
        }
        if (topology.zoneCount() != levels.size()) {
            throw new IllegalArgumentException("Progression topology does not match the zone registry size");
        }
        for (int zone = 0; zone < levels.size(); zone++) {
            if (topology.actCount(zone) != levels.get(zone).size()) {
                throw new IllegalArgumentException("Progression topology act count does not match zone " + zone);
            }
        }
    }

    /**
     * Loads the specified level into memory.
     *
     * @param levelIndex the index of the level to load
     * @throws IOException if an I/O error occurs while loading the level
     */
    public void loadLevel(int levelIndex) throws IOException {
        loadLevel(levelIndex, LevelLoadMode.FULL);
    }

    /**
     * Loads the specified level into memory with explicit load mode.
     *
     * @param levelIndex the index of the level to load
     * @param loadMode   profile execution mode
     * @throws IOException if an I/O error occurs while loading the level
     */
    public void loadLevel(int levelIndex, LevelLoadMode loadMode) throws IOException {
        LevelLoadContext ctx = new LevelLoadContext();
        ctx.setLevelIndex(levelIndex);
        ctx.setLoadMode(loadMode);
        loadLevel(levelIndex, loadMode, ctx);
    }

    /**
     * Loads the specified level into memory with explicit load mode and context.
     * <p>
     * When the context has {@code includePostLoadAssembly} set, the profile will
     * include post-load steps (checkpoint restore, player spawn, camera, etc.).
     *
     * @param levelIndex the index of the level to load
     * @param loadMode   profile execution mode
     * @param ctx        pre-built context with checkpoint snapshot and spawn data
     * @throws IOException if an I/O error occurs while loading the level
     */
    public void loadLevel(int levelIndex, LevelLoadMode loadMode, LevelLoadContext ctx) throws IOException {
        moduleLevelLoads.resetFreshEntryCamera();
        nativeLoads.execute(this, levelIndex, loadMode, ctx);
    }

    void resetNativePrefixSpriteTable() { levelRenderer.spriteTables.reset(); }

    void resetNativeRuntimeFrameBridge() { seamlessTransitionExecutor.resetFrameCounterBridge(); }
    void markNativeRespawnBoundary() { rewindBoundaryReporter.markBoundary(RewindBoundary.LIFE_LOSS_RESPAWN); }
    void clearNativeRuntimeAssembly() {
        resetCounterPlacementAfterCameraSnap = false;
        checkpointCoordinator.clearPendingPersistentRespawn();
    }

    private void resetRewindBufferAfterLevelBoundary() {
        if (executingSeamlessTransitionRequest != null
                && executingSeamlessTransitionRequest.suppressLevelLoadRewindBoundary()) {
            return;
        }
        markRewindLevelLoadBoundary();
    }


    private com.openggf.game.rewind.RewindBoundaryReporter rewindBoundaryReporter =
            com.openggf.game.rewind.RewindBoundaryReporter.NO_OP;

    void setRewindBoundaryReporter(com.openggf.game.rewind.RewindBoundaryReporter reporter) {
        rewindBoundaryReporter = java.util.Objects.requireNonNull(reporter, "reporter");
    }

    void markRewindLevelLoadBoundary() {
        rewindBoundaryReporter.markBoundary(RewindBoundary.LEVEL_LOAD);
    }

    @EngineOnly
    @Override
    protected void executeInitialProcessSprites() {
        new InitialProcessSpritesExecutor().execute(
                gameModule, spriteManager, objectManager, camera, zoneFeatureProvider,
                animatedPatternManager, frameCounter, () -> setInitialControllerPollPrimed(true));
    }

    InitialProcessSpritesExecutor.PresentationTail consumeNativeInitialObjectPass() {
        var tail = new InitialProcessSpritesExecutor.PresentationTail[1];
        boolean consumed = consumePendingInitialProcessSpritesPass(() ->
                tail[0] = new InitialProcessSpritesExecutor().executeObjectsOnly(
                        gameModule, spriteManager, objectManager, camera, zoneFeatureProvider,
                        animatedPatternManager, frameCounter, () -> setInitialControllerPollPrimed(true)));
        if (!consumed) throw new IllegalStateException("Native initial objects have no lifecycle authority");
        return tail[0];
    }

    /**
     * Phase A: Initialize ROM access, parallax, game module, and zone registry.
     */
    @EngineOnly
    public void initGameModule(int levelIndex) throws IOException {
        GameDataSource source = worldSession.getDataSource();
        Rom rom = source.rom().orElse(null);
        parallaxManager.load(rom);
        gameModule = GameServices.module();
        refreshZoneList();
        game = preparedLoads.assemblingHostedEntry()
                ? preparedLoads.hostedGame(gameModule, source) : gameModule.createGame(source);
        // This fresh assembly replaces level art and retires the source rewind
        // history on completion. In-place act reloads bypass this phase and
        // retain the live objects, SAT and native art they carry forward.
        PatternAtlasInternalAccess.reclaimLevelPatterns(graphicsManager.getPatternAtlas());
        // The previous load's sidekick palette contexts go too (InitArt builds this team's), before
        // this load's palettes size the palette texture: a stale context made it taller than the
        // same load in a fresh process, with uninitialised rows.
        RenderContext.clearSidekickContexts();
    }

    /**
     * Phase C/F: Configure audio manager and play level music.
     */
    @EngineOnly
    public void initAudio(int levelIndex) throws IOException {
        // S1 EndingDemoLoad enters Level: with the credits track already playing;
        // that path contains no PlaySound command (sonic.asm:3823-3935). Rebuilding
        // the ROM/profile source would invalidate the active track even though the
        // following playlist request is suppressed.
        if (transitions.isSuppressNextMusicChange()) {
            return;
        }
        configureAudio();
        playLevelMusic(levelIndex);
    }

    /** Establishes the current game's production audio/request service. */
    @EngineOnly
    public void configureAudio() throws IOException {
        if (preparedLoads.assemblingHostedEntry()) return;
        var rom = worldSession.getDataSource().rom().orElse(null);
        com.openggf.audio.AudioManagerInternalAccess.installMatchedSource(
                audioManager, rom, gameModule.getAudioProfile(), gameModule.getPolicies().audio());
        audioManager.setSoundMap(game.getSoundMap());
        audioManager.resetRingSound();
    }

    /**
     * Starts one ROM level-entry boundary. Results returns reach it before
     * their counted fade; the ordered load profile reaches it as fallback.
     */
    @EngineOnly
    public void beginLevelEntry() {
        if (preparedLoads.assemblingHostedEntry()) return;
        levelEntryBegun = LevelMusicCoordinator.beginEntry(levelEntryBegun,
                activeGameModule().getLevelInitProfile());
    }

    /** Submits the level's playlist request after game-owned entry commands. */
    @EngineOnly
    public void playLevelMusic(int levelIndex) throws IOException {
        LevelMusicCoordinator.prepare(game, activeGameModule().getZoneRegistry(), transitions, levelIndex)
                .ifPresent(this::publishPreparedLevelMusic);
    }

    /** Resolves the selected zone/act's playlist entry without publishing it. */
    @EngineOnly
    public java.util.OptionalInt prepareCurrentLevelMusic() throws IOException {
        return LevelMusicCoordinator.prepareCurrent(game, activeGameModule().getZoneRegistry(), transitions, resolveLevelData());
    }

    /** Re-publishes the current level request through the canonical owner. */
    @EngineOnly
    public void playCurrentLevelMusic() {
        publishPreparedLevelMusic(getCurrentLevelMusicId());
    }

    /** Publishes a request the active game profile has released. */
    @EngineOnly
    public void publishPreparedLevelMusic(int musicId) {
        if (!com.openggf.audio.LevelMusicAccess.allowsAutomatic(audioManager)) return;
        var module = activeGameModule();
        var profile = module.getLevelInitProfile();
        if (profile.isLevelMusicPublicationPending()) return;
        var reference = module.getLevelMusicReference(currentZone, currentAct);
        if (reference instanceof com.openggf.game.MusicReference.Namespaced namespaced) {
            audioManager.playNamespacedMusic(new com.openggf.audio.StreamedMusicPort.TrackRef(
                    namespaced.owner(), namespaced.localName()));
        } else {
            LevelMusicCoordinator.publish(audioManager, musicId, profile);
        }
    }

    /**
     * Phase A-C: Initialize game module, configure audio manager, and play level music.
     */
    @EngineOnly
    public void initGameModuleAndAudio(int levelIndex) throws IOException {
        initGameModule(levelIndex);
        initAudio(levelIndex);
    }

    /**
     * Phase E-F: Delegate to Game.loadLevel(), cache level dimensions, and reset dirty flags.
     *
     * @return the loaded Level instance (also assigned to {@code this.level})
     */
    @EngineOnly
    public Level loadLevelData(int levelIndex) throws IOException {
        installGameplayInputFilter();
        contributedZoneRuntime.clear();
        activeModZoneRuntimeContribution = gameModule == null ? null
                : gameModule.getZoneRegistry().modZoneRuntimeContribution(levelIndex);
        activeModZoneRuntimeProfile = activeModZoneRuntimeContribution != null
                ? activeModZoneRuntimeContribution.runtimeProfile() : null;
        activeCustomZonePaletteBridge = null;
        Level loaded = gameModule != null ? gameModule.loadLevelOverride(levelIndex) : null;
        boolean stockDecoded = loaded == null;
        PreparedLevelBuild prepared = loaded == null ? preparedLoads.takeReload(this, levelIndex) : null;
        preparedLoads.preparer.finishFullLoad();
        if (loaded == null) {
            loaded = prepared != null
                    ? ((PreparableLevelLoader) game).installPreparedLevel(prepared)
                    : game.loadLevel(levelIndex);
        }
        loaded = gameModule == null ? loaded : java.util.Objects.requireNonNull(gameModule.transformDecodedLevel(loaded), "Decoded level transform");
        moduleLevelLoads.installPlacements(gameModule, levelIndex, loaded, stockDecoded);
        if (activeModZoneRuntimeContribution != null) {
            LevelGraphicsPublisher.publish(loaded, graphicsManager);
        }
        writeCurrentLevel(loaded);
        installHudProfile();
        rebuildLevelDerivedState();
        return loaded;
    }

    final LevelPreparedLoads preparedLoads = new LevelPreparedLoads();

    /**
     * Starts building the level for {@code zone}/{@code act} on the shared
     * preparer thread so a later seamless transition into it installs the
     * result instead of constructing it on the transition frame.
     *
     * <p>Call this from the transition owner at the point where the ROM itself
     * starts its own target-level resource work (for example when it queues the
     * target's Kos jobs), so the host-side build shares that existing wait. The
     * loader controls whether to wait for a running build or load synchronously.
     * Either path installs on the frame the transition owner selected.
     *
     * @param mutationKey the seamless mutation the transition will apply after
     *                    the install, so the build can pre-apply its layout part
     *                    and the prebuilt tilemaps already match it
     * @return true when a build was started
     */
    @EngineOnly
    public boolean prepareActTransitionLevelLoad(int zone, int act, String mutationKey) {
        return preparedLoads.prepareActTransition(this, zone, act, mutationKey);
    }

    /** Starts a ROM-only build for a transition that retains unwritten predecessor definitions. */
    boolean prepareResidentActTransitionLevelLoad(int zone, int act, String mutationKey,
                                                         boolean omitSecondaryLevelPlc) {
        return preparedLoads.prepareResidentActTransition(this, zone, act, mutationKey, omitSecondaryLevelPlc);
    }

    /** See {@link LevelPreparedLoads#prepareReload}: a death respawn's fade has started. */
    boolean prepareCurrentLevelReload() {
        return preparedLoads.prepareReload(this);
    }

    /** Starts the destination build while a committed zone entry fades out. */
    void prepareZoneEntry(int zone, int act) {
        preparedLoads.prepareZoneEntry(this, zone, act);
    }

    /** Drops any level build prepared for a transition that will no longer happen. */
    @EngineOnly
    public void discardPreparedLevelLoad() {
        preparedLoads.discard();
    }

    /** Number of level installs served from a prepared build; test observability. */
    @EngineOnly
    public int preparedLevelInstallCount() {
        return preparedLoads.installedCount();
    }

    @EngineOnly
    public Level loadLevelData(
            int levelIndex,
            com.openggf.level.resources.DeferredLevelResourceTracker deferredResources)
            throws IOException {
        discardPreparedLevelLoad();
        return loadActTransitionLevelData(levelIndex, deferredResources, null);
    }

    Level loadActTransitionLevelData(
            int levelIndex,
            DeferredLevelResourceTracker deferredResources,
            String mutationKey) throws IOException {
        return loadActTransitionLevelData(levelIndex, deferredResources, mutationKey, null);
    }

    Level loadActTransitionLevelData(int levelIndex, DeferredLevelResourceTracker deferredResources,
                                     String mutationKey, LevelPreparedLoads.EncounterBuild encounter) throws IOException {
        installGameplayInputFilter();
        contributedZoneRuntime.clear();
        activeModZoneRuntimeContribution = gameModule == null ? null
                : gameModule.getZoneRegistry().modZoneRuntimeContribution(levelIndex);
        activeModZoneRuntimeProfile = activeModZoneRuntimeContribution != null
                ? activeModZoneRuntimeContribution.runtimeProfile() : null;
        activeCustomZonePaletteBridge = null;
        DeferredLevelResourceTracker activeDeferredResources = deferredResources != null
                ? deferredResources : DeferredLevelResourceTracker.none();
        var data = preparedLoads.loadActData(this, levelIndex, mutationKey, activeDeferredResources, encounter);
        Level loaded = data.level();
        loaded = gameModule == null ? loaded : java.util.Objects.requireNonNull(gameModule.transformDecodedLevel(loaded), "Decoded level transform");
        moduleLevelLoads.installPlacements(gameModule, levelIndex, loaded, data.stockDecoded());
        writeCurrentLevel(loaded);
        installHudProfile();
        rebuildLevelDerivedState();
        preparedLoads.adoptTilemaps(this, gameState, data.prepared());
        return loaded;
    }

    void installHudProfile() {
        HudProfile resolved = HudProfile.stock();
        if (gameModule != null) {
            ZoneKey destination = gameModule.getZoneRegistry().zoneKey(currentZone);
            if (destination instanceof ZoneKey.Mod) {
                resolved = gameModule.getGameplayPolicyProvider().hudProfile(destination)
                        .orElse(HudProfile.stock());
            }
        }
        activeHudProfile = HudProfileAccess.forRunPolicy(resolved, runPolicy());
        if (hudRenderManager != null) {
            HudProfileAccess.install(hudRenderManager, activeHudProfile);
        }
    }

    private void installGameplayInputFilter() {
        GameplayModeContext gameplayMode = SessionManager.getCurrentGameplayMode();
        if (gameplayMode == null || gameModule == null) {
            return;
        }
        ZoneKey destination = gameModule.getZoneRegistry().zoneKey(currentZone);
        GameplayInputFilter filter = gameModule.getGameplayPolicyProvider()
                .inputFilter(destination)
                .orElse(GameplayInputFilter.IDENTITY);
        GameplayInputFilterAccess.install(gameplayMode, filter);
    }

    /**
     * Re-runs the post-load setup steps over the currently-loaded {@link Level}
     * (block dimensions, debug renderer, dimension cache, tilemap manager).
     * Used both by {@link #loadLevelData(int)} after a fresh ROM read and by
     * the editor mode exit path when LevelManager is freshly constructed but
     * inherits its Level from {@code WorldSession}. Safe to call multiple
     * times; each call rebuilds dependent state from {@code level}.
     */
    @EngineOnly
    public void rebuildLevelDerivedState() {
        if (level == null) {
            return;
        }
        // A creator title can select its session aspect after this manager was
        // constructed. Trace gameplay can retain a native-width camera, so render
        // geometry must use the resolved presentation dimensions independently.
        cachedScreenWidth = configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        cachedScreenHeight = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
        resizeBackgroundColumns();
        blockPixelSize = level.getBlockPixelSize();
        chunksPerBlockSide = level.getChunksPerBlockSide();
        debugRenderer = new LevelDebugRenderer(new LevelDebugContext(
                level, blockPixelSize, overlayManager, graphicsManager,
                cachedScreenWidth, cachedScreenHeight));
        cacheLevelDimensions();
        LevelTilemapManager previous = tilemapManager;
        tilemapManager = new LevelTilemapManager(buildGeometry(), graphicsManager, gameState);
        // A reload of the same geometry (death respawn, restart) keeps the drawn foreground
        // and redraws only the cells the new layout changes.
        tilemapManager.adoptForegroundImage(previous);
    }

    /** Re-reads the picture size after the aspect changes mid-level; see {@link LevelDisplayWidth}. */
    void refreshDisplayDimensions() {
        cachedScreenWidth = configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        cachedScreenHeight = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
        if (parallaxManager != null) parallaxManager.resizeForDisplayWidth(cachedScreenWidth);
        if (level != null) debugRenderer = new LevelDebugRenderer(new LevelDebugContext(
                level, blockPixelSize, overlayManager, graphicsManager, cachedScreenWidth, cachedScreenHeight));
        resizeBackgroundColumns();
    }

    /** The shared background renderer outlives sessions; match its column buffer to this width. */
    void resizeBackgroundColumns() {
        var background = graphicsManager == null ? null : graphicsManager.getBackgroundRenderer();
        if (background != null) com.openggf.level.render.BackgroundRendererWidth.apply(background, cachedScreenWidth);
    }

    /**
     * Restores the read/render level view needed while editor mode is active
     * after gameplay mode teardown has reset gameplay-owned managers. This
     * intentionally rebuilds only level-derived rendering state; gameplay
     * object, ring, collision, and event systems are recreated on playtest
     * resume.
     */
    @EngineOnly
    public void restoreEditorLevelView(Level editorLevel) {
        Level restoredLevel = LevelEditorViewPreparation.prepare(this, editorLevel, worldSession);
        if (restoredLevel == null) {
            return;
        }
        writeCurrentLevel(restoredLevel);
        LevelEditorViewPreparation.restoreSourceContext(this, worldSession);
        rebuildLevelDerivedState();
    }

    /**
     * Restores a loaded level inherited from {@code WorldSession} into a
     * freshly-constructed LevelManager — the path used after editor mode exit
     * when the gameplay mode is rebuilt around the surviving world
     * data. Re-runs the standard {@link #loadZoneAndAct(int, int)} flow to
     * orchestrate every gameplay subsystem (game module, audio, animated
     * content, objects, rings, zone features, art, water, etc.), then if the
     * inherited Level was a {@link MutableLevel}, swaps it back in via
     * {@link #setLevel(Level)} so any mutations made before editor entry
     * survive the round trip.
     * <p>
     * Used by the editor exit flow after the old gameplay mode has been
     * torn down and a fresh gameplay mode has been built over the surviving
     * {@code WorldSession}.
     */
    @EngineOnly
    public void restoreInheritedLevel() throws IOException {
        Level inherited = level;
        if (inherited == null) {
            return;
        }
        int zone = currentZone;
        int act = currentAct;
        loadZoneAndAct(zone, act);
        if (inherited instanceof MutableLevel) {
            setLevel(inherited);
        }
    }

    /**
     * Phase E: Initialize animated pattern and palette managers for the loaded level.
     */
    @EngineOnly
    public void initAnimatedContent() {
        initAnimatedPatterns();
        initAnimatedPalettes();
    }

    /**
     * Swaps the current level for a new one (e.g. a MutableLevel snapshot).
     * Re-initialises animated content managers so they read from the new
     * level's Pattern/Palette arrays, and invalidates the foreground tilemap
     * to trigger a full rebuild.
     *
     * @param newLevel the level to swap in
     */
    @EngineOnly
    public void setLevel(Level newLevel) {
        writeCurrentLevel(newLevel);
        blockPixelSize = newLevel.getBlockPixelSize();
        chunksPerBlockSide = newLevel.getChunksPerBlockSide();
        cacheLevelDimensions();
        initAnimatedContent();
        if (tilemapManager != null) {
            tilemapManager.updateGeometry(buildGeometry());
            tilemapManager.invalidateAllTilemaps();
        } else {
            invalidateForegroundTilemap();
        }
    }

    /**
     * Processes dirty regions from a MutableLevel, dispatching incremental
     * updates to the relevant subsystems. This is a no-op when the current
     * level is not a MutableLevel, so there is zero performance impact on
     * normal gameplay.
     * <p>
     * Called from {@code LevelFrameStep} at the start of each frame.
     */
    @EngineOnly
    public void processDirtyRegions() {
        dirtyRegionDispatcher.processDirtyRegions();
    }

    /**
     * Phase G: Create ObjectManager, TouchResponseTable, and wire CollisionSystem.
     */
    @EngineOnly
    public void initObjectManager() throws IOException {
        runway.resetPhase();
        int inheritedClock = !nativeLoads.prefix ? 0 : objectManager != null ? objectManager.getVblaCounter()
                : com.openggf.game.session.EngineTiming.vIntRunCounter(engineServices).objectClockSeed();
        int inheritedPhase = objectManager != null ? objectManager.getVIntRunCounterPhaseOffset() : 0;
        com.openggf.level.objects.ObjectManagerInternalAccess.retireInitialDispatch(objectManager);
        lostRingSpawnCoordinator.reset();
        touchResponseTable = gameModule.createTouchResponseTable(worldSession.getDataSource());
        objectManager = new ObjectManager(nativeLoads.prefix ? java.util.List.of() : level.getObjects(),
                gameModule.createObjectRegistry(),
                gameModule.getPlaneSwitcherObjectId(),
                gameModule.getPlaneSwitcherConfig(),
                touchResponseTable,
                graphicsManager,
                camera,
                buildObjectServices());
        objectManager.setRewindClassResolver(rewindClassResolver);
        com.openggf.level.objects.ObjectManagerInternalAccess.configureStoredLayoutOrder(
                objectManager, gameModule, level, currentZone);
        objectManager.initRingFloorCheckCounterPhase(ringFloorCheckCounterPhase);
        if (nativeLoads.prefix) {
            objectManager.initVblaCounter(inheritedClock);
            objectManager.initVIntRunCounterPhaseOffset(inheritedPhase);
        }

        // S1 parity: counter-based respawn tracking DISABLED pending fix for
        // load/unload/reload incompatibility. The counter system prevents respawns
        // because forward and backward counters assign different respawn indices
        // to the same object. The ROM doesn't have this issue because ObjPosLoad
        // never unloads objects — they persist until their own code deletes them.
        // S1 counter-based respawn tracking.
        var modulePolicies = gameModule.getPolicies();
        GameRules gameRules = modulePolicies != null ? modulePolicies.rules() : null;
        if (gameRules != null
                && gameRules.collision() != null
                && gameRules.collision().collisionModel() == com.openggf.game.CollisionModel.UNIFIED) {
            objectManager.enableCounterBasedRespawn();
            com.openggf.level.objects.ObjectManagerInternalAccess.configureCounterSpawner(objectManager, gameModule);
        } else {
            objectManager.enableExecThenLoadPlacement();
            objectManager.enforceSlotLimit();
        }

        // S3K parity: ROM's Object_respawn_table bit 7 stays set permanently
        // after a player kill (sonic3k.asm loc_1BA40 / Touch_EnemyNormal). Match
        // by latching destroyedInWindow for the rest of the level.
        if (gameRules != null
                && gameRules.objectInteraction() != null
                && gameRules.objectInteraction().permanentRespawnTableLatch()) {
            objectManager.enablePermanentDestroyLatch();
        }

        // Wire up CollisionSystem with ObjectManager for unified collision pipeline
        collisionSystem.setObjectManager(objectManager);

        // Inject PowerUpSpawner into all playable sprites
        refreshPlayablePowerUpSpawners();
    }

    /**
     * Injects a {@link DefaultPowerUpSpawner} backed by the current
     * {@link ObjectManager} into the main player and all sidekicks.
     */
    String resolveMainCharacterCode() {
        return LevelPlayableArtInitializer.resolveMainCharacterCode(this, configService);
    }

    /**
     * Rebinds the active playable roster to the current object manager's
     * power-up spawner.
     *
     * <p>The normal level-load path calls this when it creates the object
     * manager. Headless shared-level fixtures replace the sprite roster while
     * retaining that manager, so they call it again after registering the new
     * team. This keeps fixed shield objects and their ROM-allocated children on
     * the same lifecycle path as production gameplay.</p>
     */
    @EngineOnly
    public void refreshPlayablePowerUpSpawners() {
        LevelManagerInitializationSupport.rebindPowerUpSpawners(
                objectManager, spriteManager, resolveMainCharacterCode());
    }

    /** Phase G: Reset camera bounds and initialize object placement window. */
    @EngineOnly
    public void initCameraBounds() {
        LevelManagerInitializationSupport.resetCameraBounds(
                camera, level, objectManager, checkpointCoordinator.consumePersistentRespawn());
    }

    /**
     * Arms a one-shot respawn-table restore for the next full object-system
     * initialization. The state is consumed inside {@link #initCameraBounds()},
     * after placement bookkeeping is reset and before any initial-window object
     * can be materialized. The post-load camera snap receives the same state
     * once more when the level's placement window is rebuilt there.
     */
    @EngineOnly
    public void restorePersistentRespawnOnNextObjectReset(PersistentRespawnState state) {
        checkpointCoordinator.queuePersistentRespawn(state);
    }

    /**
     * Phase G: Create ObjectManager, wire CollisionSystem, and reset camera bounds.
     * Also registers level and object-manager rewind adapters with the active
     * {@link com.openggf.game.session.GameplayModeContext} (if one exists).
     */
    @EngineOnly
    public void initObjectSystem() throws IOException {
        initObjectManager();
        if (preparedLoads.assemblingHostedEntry()) {
            // Materialise the private world's first window only once the
            // positioned entry has supplied the actual camera.
            LevelManagerInitializationSupport.setHorizontalBounds(camera, level);
        } else {
            initCameraBounds();
        }
        com.openggf.game.session.GameplayModeContext gameplayMode =
                com.openggf.game.session.SessionManager.getCurrentGameplayMode();
        if (gameplayMode != null) {
            gameplayMode.registerLevelAdapters(this);
        }
    }

    /**
     * Phase H: Reset game-specific object state for the new level.
     */
    @EngineOnly
    public void initGameplayState() {
        // Clear end-of-level flags left over from the previous act's results screen.
        // Without this, stale endOfLevelFlag=true persists across full zone transitions
        // (e.g. AIZ2 results → HCZ1 load), causing the next zone's act transition to
        // fire immediately when the BG event handler first checks the flag.
        var gameState = GameServices.gameState();
        gameState.resetForLevel();
        com.openggf.game.LevelDebugPlacement.activateOnLevelLoad(this, gameState, spriteManager);
        if (!preparedLoads.assemblingHostedEntry()) gameModule.onLevelLoad();
    }

    /**
     * Phase H: Create RingManager and cache ring patterns.
     */
    @EngineOnly
    public void initRings() {
        ringManager = LevelManagerInitializationSupport.initializeRings(this, touchResponseTable,
                audioManager, camera, graphicsManager, checkpointCoordinator.ringStatusTableForLoad(transitions.bigRingReturnRingStatusTable()));
        com.openggf.level.rings.RingDrawInternalAccess.bindNativeSlots(ringManager);
    }

    /**
     * Phase H: Initialize zone-specific features (CNZ bumpers, CPZ pylon, water surface, etc.).
     */
    public void initZoneFeatures() throws IOException {
        resetZoneScopedRegistriesForLevelLoad();
        if (activeModZoneRuntimeProfile != null) {
            contributedZoneRuntime.initialize(activeModZoneRuntimeContribution);
        } else {
            zoneFeatureProvider = gameModule.getZoneFeatureProvider();
        }
        applyLevelLoadPaletteOverrides();
        initializeZoneFeatureProvider(zoneFeatureProvider);
    }

    boolean hasContributedZoneRuntime() { return activeModZoneRuntimeProfile != null; }
    void updateContributedAnimatedTiles() {
        contributedZoneRuntime.updateAnimatedTiles();
    }

    void reinitializeZoneFeaturesForActTransition() throws IOException {
        if (activeModZoneRuntimeProfile != null) {
            initZoneFeatures();
            return;
        }
        if (zoneFeatureProvider == null && activeModZoneRuntimeProfile == null) {
            zoneFeatureProvider = gameModule.getZoneFeatureProvider();
        }
        // In-place Load_Level calls inside S3K LevelLoop retain both the SAT
        // in VRAM and Render_Sprites' pending CPU output (MHZ1_BackgroundEvent,
        // for example). Fresh Level initialization below still clears them.
        // Our full-layout renderer must discard source-act scroll addresses,
        // but clearing SAT here erased sprites until two later publications.
        levelRenderer.spriteTables.invalidateScrollForActReload();
        levelRenderer.invalidateMotion();
        resetZoneScopedRenderRegistries();
        applyLevelLoadPaletteOverrides();
        initializeZoneFeatureProvider(zoneFeatureProvider);
    }

    LevelRenderer spritePresentationRenderer() { return levelRenderer; }

    void resetZoneScopedRegistriesForLevelLoad() {
        levelRenderer.spriteTables.reset();
        levelRenderer.invalidateMotion();
        resetZoneScopedRenderRegistries();
    }

    private void resetZoneScopedRenderRegistries() {
        levelRenderer.boundsMask.reset();
        levelRenderer.runOff.reset();
        if (camera != null) com.openggf.camera.CameraBoundaryPresentation.reset(camera);
        LevelZoneScopedRegistryResetter.reset(this, worldSession);
    }

    private void applyLevelLoadPaletteOverrides() {
        if (game instanceof LevelLoadPaletteOverrideProvider provider && level != null) {
            provider.applyLevelLoadPaletteOverrides(level, currentZone, currentAct);
        }
    }

    void initializeZoneFeatureProvider(ZoneFeatureProvider zoneFeatureProvider) throws IOException {
        SpecialRenderEffectRegistry specialRenderEffectRegistry = GameServices.specialRenderEffectRegistryOrNull();
        AdvancedRenderModeController advancedRenderModeController = GameServices.advancedRenderModeControllerOrNull();
        if (zoneFeatureProvider != null) {
            Rom rom = worldSession.getDataSource().rom().orElse(null);
            zoneFeatureProvider.reset();
            zoneFeatureProvider.initZoneFeatures(rom, getFeatureZoneId(), getFeatureActId(), camera.getX());
            // Cache zone feature patterns (water surface, etc.)
            int waterPatternBase = 0x30000; // High offset to avoid collision
            zoneFeatureProvider.ensurePatternsCached(graphicsManager, waterPatternBase);
            if (specialRenderEffectRegistry != null) {
                zoneFeatureProvider.registerSpecialRenderEffects(
                        specialRenderEffectRegistry, getFeatureZoneId(), getFeatureActId());
            }
            if (advancedRenderModeController != null) {
                zoneFeatureProvider.registerAdvancedRenderModes(
                        advancedRenderModeController, getFeatureZoneId(), getFeatureActId());
            }
        }
        // Zone registries are cleared on every load; restore the world-owned local fluid
        // presentation here, after native zone effects, rather than only at manager creation.
        LevelManagerInitializationSupport.registerWorldRenderEffects(worldSession, specialRenderEffectRegistry);
    }

    /**
     * Phase H: Reset game-specific state, create RingManager, and initialize zone features.
     */
    @EngineOnly
    public void initGameState() throws IOException {
        initGameplayState();
        initRings();
        initZoneFeatures();
    }

    /**
     * Phase C: Load object art and player sprite art into the pattern atlas.
     */
    @EngineOnly
    public void initArt() {
        PatternAtlasBatchScope.run(graphicsManager, () -> { initObjectArt(); initPlayableArt(); });
    }

    void initPlayableArt() { playableArtInitializer.initializeForLoad(); }

    /**
     * Phase C: Reset player state, initialize checkpoint, and create level gamestate.
     */
    @EngineOnly
    public void initPlayerAndCheckpoint() {
        resetPlayerState();
        checkpointCoordinator.prepareForLevelStart();
        var roster = com.openggf.game.competition.NativeCompetitionRoster.from(worldSession);
        resetLevelGamestate(roster == null ? gameModule.createLevelState() : roster.levelState(0));
    }

    /**
     * Phase C: Load object art, player sprite art, reset player state,
     * and initialize checkpoint and level gamestate.
     */
    @EngineOnly
    public void initArtAndPlayer() {
        initArt();
        initPlayerAndCheckpoint();
    }

    /**
     * Phase B: Initialize the water system for the current level.
     */
    @EngineOnly
    public void initWater() throws IOException {
        // CheckLevelForWater reads the retained apparent identity on returns too.
        initWater(currentAct != apparentAct);
    }

    /**
     * Initialize the water system, with optional seamless-transition awareness.
     * ROM: CheckLevelForWater (sonic3k.asm:9790-9795) compares Apparent_zone_and_act
     * to Current_zone_and_act. During seamless transitions Apparent != Current,
     * which enables water in cases that a direct load would disable (AIZ2 Knuckles).
     *
     * @param seamlessTransition true when called during a seamless act transition
     */
    void initWater(boolean seamlessTransition) throws IOException {
        waterCoordinator.initialize(seamlessTransition);
        playableArtInitializer.bindTeamWater();
    }

    /**
     * Warm the background FBO for the visible viewport and a VDP-width plane.
     */
    @EngineOnly
    public void initBackgroundRenderer() {
        BackgroundRenderer bgRenderer = graphicsManager.getBackgroundRenderer();
        if (bgRenderer != null && bgRenderer.isInitialized()) {
            // The tile pass can project a wide source plane into the viewport.
            // Size any larger allocation from the actual pass, since the world
            // layout width can exceed the device's framebuffer limits.
            int fboWidth = Math.max(cachedScreenWidth, LevelTilemapManager.VDP_BG_PLANE_WIDTH_PX);
            int fboHeight = 256 + LevelConstants.CHUNK_HEIGHT;
            graphicsManager.registerCommand(new GLCommand(GLCommand.CommandType.CUSTOM,
                    (cx, cy, cw, ch) -> bgRenderer.ensureCapacity(fboWidth, fboHeight)));
        }
    }

    /**
     * Updates object positions before player physics.
     * This must be called BEFORE spriteManager.update() so that SolidContacts
     * sees the current frame's platform positions, fixing 1-frame lag on
     * fast-moving platforms (SwingingPlatform, CNZ Elevators).
     *
     * <p>Update order is critical:
     * <ol>
     *   <li>OscillationManager - oscillation values first</li>
     *   <li>objectManager - platforms read oscillation, move to new positions</li>
     *   <li>spriteManager - SolidContacts now sees updated positions</li>
     * </ol>
     */
    @EngineOnly
    public void updateObjectPositions() {
        if (objectManager != null) {
            Sprite player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, resolveMainCharacterCode());
            AbstractPlayableSprite playable = player instanceof AbstractPlayableSprite ? (AbstractPlayableSprite) player : null;
            List<AbstractPlayableSprite> sidekicks = spriteManager.getSidekicks();
            objectManager.update(camera.getX(), playable, sidekicks, frameCounter);
        }

        // ROM parity: OscillateNumDo runs AFTER ExecuteObjects in both S1
        // (sonic.asm:3205→3223) and S2 (s2.asm:5091→5104). Objects must read
        // the previous frame's oscillation values, then OscillateNumDo advances
        // them for the next frame.
        frameRuntimeUpdater.advanceGlobalOscillation();
    }

    /**
     * Returns true when the active module advances the dynamic water level (move
     * toward target) BEFORE the player's underwater check, matching S1/S2 ROM
     * order ({@code LZWaterFeatures}/{@code WaterEffects} run before
     * {@code ExecuteObjects}/{@code RunObjects}). S3K returns false because
     * {@code Process_Sprites} runs before {@code Handle_Onscreen_Water_Height},
     * so the player reads the previous frame's water level there. Driven by the
     * {@link CollisionRules#advanceWaterLevelBeforePlayerPhysics()} flag.
     */
    @EngineOnly
    public boolean advanceWaterLevelBeforePlayerPhysics() {
        GameModule activeModule = activeGameModule();
        if (activeModule == null
                || activeModule.getPolicies() == null
                || activeModule.getPolicies().rules().collision() == null) {
            return false;
        }
        return activeModule.getPolicies().rules().collision().advanceWaterLevelBeforePlayerPhysics();
    }

    /**
     * Advances the dynamic water level (move toward target) for the current
     * level. Extracted from {@link #update()} so the inline-order path can run it
     * BEFORE the player physics step when
     * {@link #advanceWaterLevelBeforePlayerPhysics()} is set, matching ROM order
     * where {@code v_waterpos2}/{@code Water_Level} is moved before the player's
     * {@code Sonic_Water} underwater check. This relocates only the level MOVE;
     * the per-act target ({@code DynWaterHeight}) is still set by the zone
     * feature provider in {@link #update()}.
     */
    @EngineOnly
    public void advanceDynamicWaterLevel() {
        waterCoordinator.advanceDynamicWaterLevel();
    }

    /**
     * Run touch responses for a single player. Called from tickPlayablePhysics
     * after handleMovement but before post-movement solid contacts, matching
     * the ROM's ReactToItem timing within ExecuteObjects.
     */
    @EngineOnly
    public void applyTouchResponses(PlayableEntity player) {
        frameRuntimeUpdater.applyTouchResponses(player);
    }

    /**
     * Refreshes object touch snapshots before inline-order player physics runs.
     * This keeps ReactToItem aligned to the current frame's pre-object-update state.
     */
    @EngineOnly
    public void prepareTouchResponseSnapshots() {
        runway.releaseBounds();
        if (objectManager != null) objectManager.snapshotTouchResponseState(touchResponseUsesPreviousCollisionResponseList());
        if (ringManager != null) ringManager.prepareAttractedRingTouchSnapshot();
    }

    private boolean touchResponseUsesPreviousCollisionResponseList() {
        GameModule activeModule = activeGameModule();
        return activeModule != null
                && activeModule.getPolicies() != null
                && activeModule.getPolicies().rules().objectInteraction() != null
                && activeModule.getPolicies().rules().objectInteraction().touchResponseUsesPreviousCollisionResponseList();
    }

    /**
     * Advances object streaming/execution without any touch responses.
     * Used by non-interactive ending demo preroll phases so objects can become
     * visible and animate without hurting/collecting from the frozen player.
     */
    @EngineOnly
    public void updateObjectPositionsWithoutTouches() {
        updateObjectPositionsWithoutTouches(true);
    }

    /**
     * Advances object execution, optionally leaving the global oscillator for
     * the canonical loop tail. The latter is needed when ScreenEvents can
     * request a restart after Process_Sprites: the ROM skips OscillateNumDo on
     * that row along with the rest of the loop tail.
     */
    @EngineOnly
    public void updateObjectPositionsWithoutTouches(boolean advanceOscillation) {
        updateObjectPositionsWithoutTouches(advanceOscillation, true);
    }

    void updateObjectPositionsWithoutTouches(boolean advanceOscillation, boolean advanceVblankClock) {
        if (objectManager != null) {
            Sprite player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, resolveMainCharacterCode());
            AbstractPlayableSprite playable = player instanceof AbstractPlayableSprite ? (AbstractPlayableSprite) player : null;

            List<AbstractPlayableSprite> sidekicks = spriteManager.getSidekicks();
            if (advanceVblankClock) {
                objectManager.update(camera.getX(), playable, sidekicks, frameCounter, false);
            } else {
                com.openggf.level.objects.ObjectManagerInternalAccess.runObjectPassAfterVBlank(
                        objectManager, camera.getX(), playable, sidekicks, frameCounter, false);
            }
        }

        // ROM parity: OscillateNumDo runs AFTER ExecuteObjects in both S1
        // (sonic.asm:3205→3223) and S2 (s2.asm:5091→5104). Objects must read
        // the previous frame's oscillation values, then OscillateNumDo advances
        // them for the next frame. Placing this call before objectManager.update()
        // caused a 1-frame phase shift in oscillating platform positions.
        if (advanceOscillation) {
            advanceGlobalOscillation();
        }
    }

    /**
     * Runs object execution after player physics with inline solid resolution.
     * Used by inline-order modules, where the ROM executes the player slot first,
     * then processes solid objects in slot order against the player's already-moved state.
     */
    @EngineOnly
    public void updateObjectPositionsPostPhysicsWithoutTouches() {
        updateObjectPositionsPostPhysicsWithoutTouches(null);
    }

    @EngineOnly
    public void updateObjectPositionsPostPhysicsWithoutTouches(Runnable afterExecBeforePlacement) {
        updateObjectPositionsPostPhysicsWithoutTouches(afterExecBeforePlacement, true);
    }

    /**
     * Executes the post-physics object pass, optionally deferring the global
     * oscillator until the canonical level-loop tail.
     */
    @EngineOnly
    public void updateObjectPositionsPostPhysicsWithoutTouches(
            Runnable afterExecBeforePlacement, boolean advanceOscillation) {
        LevelFrameRuntimeAccess.runPostPhysicsObjects(this, afterExecBeforePlacement, null);

        // ROM parity: objects read the previous frame's oscillation values, then
        // OscillateNumDo advances them for the next frame after ExecuteObjects.
        if (advanceOscillation) {
            advanceGlobalOscillation();
        }
    }

    /**
     * Advances the native VBlank clock during a title-only wait.
     * The engine renders those SSTs outside {@link ObjectManager}, so this must
     * not execute already-loaded level objects or advance level-frame state.
     */
    @EngineOnly
    public void advanceTitleCardVblankOnly() {
        if (objectManager != null) {
            objectManager.advanceVblaCounter();
        }
    }

    /** Advances the global oscillator at the canonical level-loop tail. */
    @EngineOnly
    public void advanceGlobalOscillationAtLevelLoopTail() {
        // LevelFrameStep calls this before update() increments frameCounter.
        // OscillateNumDo runs after the current Level_frame_counter tick, so
        // publish the phase for the frame that the following object pass will
        // consume rather than reusing the completed frame's counter. This is
        // the ROM order in LevelLoop (sonic3k.asm:7921, 7960-7963): the next
        // Process_Sprites pass reads the table after this tail update.
        //
        // OscillateNumDo is reached ONLY from the main level loop in all three
        // games -- S1 Level_MainLoop (sonic.asm:3033), S2 Level_MainLoop
        // (s2.asm:5108) and S3K Level_MainLoop (sonic3k.asm:7941) -- while
        // OscillateNumInit runs once during level init (S1 sonic.asm:2916,
        // S2 s2.asm:4999). The title-card / level-load sequence never reaches
        // that loop tail, so its passes must not tick the oscillators. The
        // title-card lifecycle already raises the one-shot suppression flag for
        // each of those passes; this tail is the second implementation of the
        // same OscillateNumDo contract and has to honour it exactly as
        // advanceGlobalOscillation() does. Without it every title-card frame
        // advanced the global table, so the level began that many frames out of
        // phase (S2 EHZ1 star-post re-entry: 128 title-card passes, leaving the
        // Obj18 subtype-2 vertical platform at x=$07C0 at the opposite end of
        // its travel and catching a player the ROM lets fall past).
        frameRuntimeUpdater.advanceGlobalOscillation();
    }

    void advanceGlobalOscillation() {
        frameRuntimeUpdater.advanceGlobalOscillation();
    }

    /**
     * Post-camera object placement catch-up: runs the placement window update
     * using the current (post-camera-update) camera position.
     * <p>
     * ROM parity: {@code ObjPosLoad} runs <b>after</b> {@code DeformLayers}
     * (camera update), using the post-camera position. The main placement pass
     * inside {@code ObjectManager.update()} uses the pre-camera position;
     * this call closes the gap when the camera advance crosses a chunk boundary.
     * <p>
     * The Placement class short-circuits when the camera chunk hasn't changed,
     * so this is a no-op on most frames. When the camera has crossed a chunk
     * boundary, the placement's active set is updated to include newly-windowed
     * spawns. On the next frame, {@code syncActiveSpawns()} creates instances.
     */
    @EngineOnly
    public void postCameraObjectPlacementSync() {
        runway.beforePlacement();
        if (objectManager != null) {
            objectManager.postCameraPlacementUpdate(camera.getX());
        }
    }

    @EngineOnly
    public void refreshObjectPostCameraRenderState() {
        if (objectManager != null) {
            objectManager.refreshPostCameraRenderState();
        }
    }

    /**
     * Advances zone scroll handlers that own foreground camera movement.
     *
     * @return true when the normal player-follow camera step should be skipped
     */
    @EngineOnly
    public boolean advanceCameraDrivenScrollForFrame() {
        runway.releaseBounds();
        return parallaxManager != null
                && parallaxManager.advanceCameraDrivenScroll(currentZone, currentAct, camera, frameCounter);
    }

    /**
     * Runs pre-physics zone feature updates (e.g., LZ water slides and wind tunnels).
     *
     * <p>ROM order: {@code LZWaterFeatures} runs before {@code ExecuteObjects},
     * so water slides set {@code f_slidemode} and {@code obInertia} before
     * {@code Sonic_Move} executes. This method must be called before
     * {@code spriteManager.update()} to match that ordering.
     */
    @EngineOnly
    public void updateZoneFeaturesPrePhysics() {
        if (zoneFeatureProvider != null && level != null) {
            Sprite player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, resolveMainCharacterCode());
            AbstractPlayableSprite playable = player instanceof AbstractPlayableSprite ? (AbstractPlayableSprite) player : null;
            zoneFeatureProvider.updatePrePhysics(playable, camera.getX(), getFeatureZoneId());
        }
    }

    @EngineOnly
    public void updateZoneFeaturesAfterPlayablePhysics(AbstractPlayableSprite playable) {
        if (zoneFeatureProvider != null && level != null && playable != null) {
            zoneFeatureProvider.updateAfterPlayablePhysics(playable, camera.getX(), getFeatureZoneId());
        }
    }

    /**
     * Runs zone-event routines whose ROM owner is after the complete object pass.
     * The native player slots are visited before the sidekick slot, matching the
     * S3K {@code sub_714E} / {@code sub_71E4} dispatch order.
     */
    @EngineOnly
    public void updateZoneFeaturesAfterObjectExecution() {
        if (zoneFeatureProvider == null || level == null || spriteManager == null) {
            return;
        }
        int cameraX = camera.getX();
        int zoneIndex = getFeatureZoneId();
        AbstractPlayableSprite main = spriteManager.getMainPlayable();
        if (main != null) {
            zoneFeatureProvider.updateAfterObjectExecution(main, cameraX, zoneIndex);
        }
        for (AbstractPlayableSprite sidekick : spriteManager.getRegisteredSidekicks()) {
            if (sidekick != null && sidekick != main) {
                zoneFeatureProvider.updateAfterObjectExecution(sidekick, cameraX, zoneIndex);
            }
        }
    }

    /**
     * Advances {@code Level_frame_counter} at the ROM's own point in the loop:
     * immediately after the V-blank wait and before the object pass, so every
     * routine that runs this frame reads the already-incremented value.
     *
     * <p>All three games place the increment there --
     * {@code addq.w #1,(v_framecount).w} after {@code WaitForVBlank}
     * ({@code docs/s1disasm/sonic.asm:3001-3006}),
     * {@code addq.w #1,(Level_frame_counter).w} after {@code WaitForVint}
     * ({@code docs/s2disasm/s2.asm:5090-5094}) and after {@code Wait_VSync}
     * ({@code docs/skdisasm/sonic3k.asm:7951-7957}) -- in each case before
     * {@code ExecuteObjects} / {@code RunObjects} / {@code Process_Sprites}.
     */
    @EngineOnly
    public void advanceLevelFrameCounter() {
        LevelFrameRuntimeAccess.advanceLevelFrameCounter(this);
    }

    @EngineOnly
    public void update() {
        updateAfterObjects(true);
    }

    void updateAfterObjects(boolean runsHudTimer) {
        // NOTE: OscillationManager and objectManager are now updated via updateObjectPositions()
        // which is called earlier in GameLoop to fix platform riding sync (1-frame lag fix).

        lostRingSpawnCoordinator.processPending();

        Sprite player = null;
        AbstractPlayableSprite playable = null;
        boolean needsPlayer = ringManager != null || zoneFeatureProvider != null || levelGamestate != null;
        if (needsPlayer) {
            player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, resolveMainCharacterCode());
            playable = player instanceof AbstractPlayableSprite ? (AbstractPlayableSprite) player : null;
        }
        if (ringManager != null) {
            if (pendingTransitionRingInitialization) {
                // S3K Load_Rings follows ScreenEvents later in the same frame.
                // The synchronous reload binds the Act 2 source first; only this
                // canonical ring phase clears status and windows it from the
                // post-transition camera position.
                com.openggf.level.rings.RingManagerInternalAccess.initializeActPlacement(ringManager, camera.getX());
                pendingTransitionRingInitialization = false;
            }
            ringManager.update(camera.getX(), playable, frameCounter + 1, false);
            // Per-ring spilled-ring physics now runs in the object exec loop
            // (LostRingObjectInstance); this only advances the shared decelerating
            // spin once per frame (ROM ChangeRingFrame / Ring_spill_anim_*).
            frameRuntimeUpdater.updateSharedSpillAnimation();
        }
        // Water movement — ROM order: MoveWater (move toward target) runs BEFORE
        // DynWaterHeight (zone features set new target for next frame).
        // Use effective feature zone/act so S1 SBZ3 (loaded from LZ act 4 slot)
        // resolves to SBZ3 water behavior while retaining LZ tile/object resources.
        waterCoordinator.advanceDynamicWaterLevelAfterPlayerPhysicsIfNeeded();

        // Update zone-specific features (CNZ bumpers, S1 DynWaterHeight, etc.)
        if (zoneFeatureProvider != null && level != null) {
            zoneFeatureProvider.update(playable, camera.getX(), getFeatureZoneId());
        }
        if (runsHudTimer) {
            frameRuntimeUpdater.updateLevelState(playable, worldSession);
        }

        frameRuntimeUpdater.updateParallaxAndAnimatedContent();
    }

    /**
     * Advances non-player scene systems for ending-demo preroll phases.
     * Keeps water and zone features in sync while player physics/input are frozen.
     */
    @EngineOnly
    public void updateEndingDemoScene() {
        Sprite player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, resolveMainCharacterCode());
        AbstractPlayableSprite playable = player instanceof AbstractPlayableSprite ? (AbstractPlayableSprite) player : null;

        if (ringManager != null) {
            ringManager.update(camera.getX(), null, frameCounter + 1);
        }

        // Water movement before zone features (ROM order: MoveWater before DynWaterHeight)
        waterCoordinator.advanceDynamicWaterLevel();

        if (zoneFeatureProvider != null && level != null) {
            zoneFeatureProvider.update(playable, camera.getX(), getFeatureZoneId());
        }

        updatePlayableWaterStatesForCurrentLevel();
    }

    @EngineOnly
    public void updatePlayableWaterStatesForCurrentLevel() {
        waterCoordinator.updatePlayableWaterStatesForCurrentLevel();
    }

    @EngineOnly
    public void updatePlayableWaterStateForCurrentLevel(AbstractPlayableSprite playable) {
        waterCoordinator.updatePlayableWaterStateForCurrentLevel(playable);
    }

    boolean shouldSuppressUnderwaterPalette(int zoneId, int actId) {
        return waterCoordinator.shouldSuppressUnderwaterPalette(zoneId, actId);
    }

    @EngineOnly
    public void applyPlaneSwitchers(AbstractPlayableSprite player) {
        if (player == null || com.openggf.game.LevelDebugPlacement.isActiveFor(player)) {
            return;
        }
        if (objectManager != null) {
            objectManager.applyPlaneSwitchers(player);
        }
        // Sonic 1 loop-based plane switching (and any other game-specific plane logic)
        GameModule module = activeGameModule();
        if (module != null) {
            module.applyPlaneSwitching(player);
        }
    }

    @EngineOnly
    public LevelState getLevelGamestate() {
        return levelGamestate;
    }

    /**
     * Replaces the current level gamestate with a fresh instance.
     * Used by non-seamless S3K act transitions where acts share level data
     * and no level reload occurs. The results screen calls this to reset
     * timer and rings for the new act. Every new state starts here, so that
     * none can miss the level's own rules.
     */
    @EngineOnly
    public void resetLevelGamestate(LevelState newState) {
        this.levelGamestate = newState;
        AuthoredRules.start(level, newState);
    }

    /**
     * Rebuilds playable sprite renderers after scripts add a sidekick during
     * gameplay, such as MGZ2's boss-transition Tails rescue object.
     */
    @EngineOnly
    public void refreshPlayableSpriteArt() {
        PatternAtlasBatchScope.run(graphicsManager, playableArtInitializer::refresh);
    }

    /**
     * Computes the running VRAM bank offset for each sidekick within SIDEKICK_PATTERN_BASE.
     * Every sidekick unconditionally gets its own isolated bank — no name-based slot
     * optimization (which missed ART_TILE collisions like Knuckles/Sonic sharing 0x0680).
     *
     * @param bankSizes the bank size of each sidekick's art set, in order
     * @return list of offsets (one per sidekick) within SIDEKICK_PATTERN_BASE
     */
    @EngineOnly
    public static List<Integer> computeSidekickBankOffsets(List<Integer> bankSizes) {
        return LevelPlayableArtInitializer.computeSidekickBankOffsets(bankSizes);
    }

    /**
     * Reserves an isolated virtual pattern bank from the sidekick DPLC range
     * without registering a gameplay sidekick. Render-only systems such as
     * trace ghosts use this to avoid corrupting real player/sidekick DPLC state.
     */
    @EngineOnly
    public int reserveSidekickPatternBank(int bankSize) {
        return playableArtInitializer.reserveSidekickPatternBank(bankSize);
    }

    @EngineOnly
    public DynamicArtDecisionOwner playerArtDplcOwner(String character) {
        return playableArtInitializer.playerArtDplcOwner(character);
    }

    void registerPlayerArtDplcOwner(String character, DynamicArtDecisionOwner owner) {
        playableArtInitializer.registerPlayerArtDplcOwner(character, owner);
    }

    void clearPlayerArtDplcOwners() {
        playableArtInitializer.clearPlayerArtDplcOwners();
    }

    void resetPlayerState() {
        Sprite player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, resolveMainCharacterCode());
        if (player instanceof AbstractPlayableSprite playable) {
            playable.resetState();
        }
        for (AbstractPlayableSprite sidekick : spriteManager.getSidekicks()) {
            sidekick.resetState();
            if (sidekick.getCpuController() != null) {
                sidekick.getCpuController().reset();
            }
        }
    }

    void initObjectArt() { PatternAtlasBatchScope.run(graphicsManager, this::installObjectArt); }

    int objectArtZoneIndex() {
        return level == null || (activeModZoneRuntimeProfile != null && !activeModZoneRuntimeProfile.plcLoads()
                && AuthoredRules.settings(level).source() == null) ? -1 : AuthoredRules.homeZone(level);
    }

    private void installObjectArt() {
        activeCustomZonePaletteBridge = null;
        PatternAtlas patternAtlas = graphicsManager.getPatternAtlas();
        if (patternAtlas != null) {
            patternAtlas.clearRanges();
            PatternWindowSessionState.of(worldSession).registerRanges(patternAtlas::registerRange);
        }
        ObjectArtProvider provider = gameModule != null ? gameModule.getObjectArtProvider() : null;
        if (provider == null) {
            objectRenderManager = null;
            registerPlcArtAdapter(null);
            return;
        }

        try {
            int artZoneIndex = objectArtZoneIndex();
            provider.loadArtForZone(artZoneIndex);

            objectRenderManager = new ObjectRenderManager(provider);
            // Register level-tile-based object art (must be after level load)
            provider.registerLevelTileArt(level, artZoneIndex);
            LevelObjectArt.publish(level, provider);
            var styled = LevelLooks.objects(level, provider, graphicsManager, hasContributedZoneRuntime() ? gameModule.createObjectRegistry() : null);
            if (styled != provider) objectRenderManager = new ObjectRenderManager(styled);
            if (patternAtlas != null) {
                patternAtlas.registerRange(PatternAtlasRange.OBJECTS);
            }
            LOGGER.info("Initializing Object Art. Base Index: " + OBJECT_PATTERN_BASE);
            refreshObjectArtPatterns();

            if (gameModule.getGameService(com.openggf.game.internal.ObjectDrawnHud.class) != null) {
                // The game's HUD is drawn by its own level objects; install no overlay HUD.
                hudRenderManager = null;
                if (graphicsManager.getUiRenderPipeline() != null) {
                    graphicsManager.getUiRenderPipeline().setHudRenderManager(null);
                }
            } else {
            hudRenderManager = new HudRenderManager(graphicsManager, camera, gameState);
            HudPaletteBridgeAccess.setCharacterLifeIcon(hudRenderManager,
                    com.openggf.game.presentation.CharacterIconPalette.hasHudIcon());
            HudProfileAccess.install(hudRenderManager, activeHudProfile);
            HudProfileAccess.applyDisplaySettings(hudRenderManager, configService);
            hudRenderManager.setHudPalettes(provider.getHudTextPaletteLine(), provider.getHudFlashPaletteLine());
            var warningCycle = gameModule.getGameService(com.openggf.game.internal.HudWarningPolicyProvider.class);
            if (warningCycle != null) {
                HudProfileAccess.installWarningPolicy(hudRenderManager, warningCycle, this::getFrameCounter);
            }
            HudPaletteBridgeAccess.installLivesNumbers(hudRenderManager,
                    gameModule.getGameService(com.openggf.game.internal.HudLivesNumberProvider.class));
            if (activeModZoneRuntimeContribution != null) {
                activeCustomZonePaletteBridge = gameModule.createCustomZonePaletteBridge(
                        activeModZoneRuntimeContribution, level, provider);
            }
            if (activeCustomZonePaletteBridge != null) {
                primeCustomZonePaletteBridge();
                HudPaletteBridgeAccess.routeLivesPaletteOverrideThroughOwnership(
                        hudRenderManager, true);
            }
            // Wire up HUD to unified UI render pipeline
            if (graphicsManager.getUiRenderPipeline() != null) {
                graphicsManager.getUiRenderPipeline().setHudRenderManager(hudRenderManager);
            }

            LevelHudArtPatterns.cache(provider, graphicsManager, hudRenderManager, HUD_PATTERN_BASE, level);
            }

        } catch (IOException e) {
            LOGGER.log(SEVERE, "Failed to load object art.", e);
            objectRenderManager = null;
        }
        registerPlcArtAdapter(activeModZoneRuntimeProfile != null
                && !activeModZoneRuntimeProfile.plcLoads() ? null : provider);
    }

    /**
     * Publishes the initial custom-zone palette before pre-level presentation
     * (notably the S3K title card) can render against a palette texture left by
     * the preceding screen. Later gameplay frames resubmit the same immutable
     * bridge claims through {@link com.openggf.LevelFrameStep}.
     */
    private void primeCustomZonePaletteBridge() {
        PaletteOwnershipRegistry registry = GameServices.paletteOwnershipRegistryOrNull();
        if (registry == null) {
            return;
        }
        registry.beginFrame();
        activeCustomZonePaletteBridge.submitFrameClaims(registry);
        PaletteWriteSupport.resolvePendingFrameWrites(registry, level, null, graphicsManager);
    }

    void submitCustomZonePaletteClaimsForEngine(PaletteOwnershipRegistry registry) {
        if (activeCustomZonePaletteBridge != null && registry != null) {
            activeCustomZonePaletteBridge.submitFrameClaims(registry);
        }
    }

    private void registerPlcArtAdapter(ObjectArtProvider provider) {
        com.openggf.game.session.GameplayModeContext gameplayMode =
                com.openggf.game.session.SessionManager.getCurrentGameplayMode();
        if (gameplayMode != null) {
            gameplayMode.registerPlcArtAdapter(provider);
        }
    }

    /**
     * Validates and caches the regular object-art allocation within its fixed
     * virtual-pattern governance range.
     *
     * @return the first virtual pattern index after the cached regular object art
     */
    @EngineOnly
    public int refreshObjectArtPatterns() {
        if (objectRenderManager == null) {
            throw new IllegalStateException("Object render manager is not initialized");
        }
        int count = objectRenderManager.getRegularPatternCount();
        if (count < 0) {
            throw new IllegalStateException("Invalid regular object pattern count: " + count);
        }
        if (count > PatternAtlasRange.OBJECTS.size()) {
            throw new IllegalStateException("Object patterns exceed reserved atlas range: " + count);
        }
        int prospectiveEnd = Math.addExact(OBJECT_PATTERN_BASE, count);
        int actualEnd = objectRenderManager.ensurePatternsCached(graphicsManager, OBJECT_PATTERN_BASE);
        if (actualEnd != prospectiveEnd) {
            throw new IllegalStateException("Object pattern preflight/cache mismatch: "
                    + prospectiveEnd + " != " + actualEnd);
        }
        return actualEnd;
    }

    /** Whether the foreground tile pass wraps vertically (layout wrap or a retained VDP-plane ring). */
    boolean foregroundPlaneWrapsVertically() {
        return verticalWrapEnabled
                || (zoneFeatureProvider instanceof com.openggf.game.internal.ForegroundDescriptorOverride owner
                    && owner.foregroundDescriptorRevision() != 0 && owner.foregroundDescriptorRingRows() > 0);
    }

    boolean isHudSuppressed() {
        return transitions.isForceHudSuppressed()
                || (zoneFeatureProvider != null
                    && zoneFeatureProvider.shouldSuppressHud(currentZone, currentAct));
    }

    private void initAnimatedPatterns() {
        LevelAnimationInternalAccess.clearNativePatternOwner(this);
        animatedPatternManager = null;
        if (activeModZoneRuntimeProfile != null
                && !activeModZoneRuntimeProfile.animatedTiles()) {
            registerPatternAnimatorAdapter(null);
            return;
        }
        if (!(game instanceof AnimatedPatternProvider provider)) {
            registerPatternAnimatorAdapter(null);
            return;
        }
        try {
            animatedPatternManager = provider.loadAnimatedPatternManager(level, AuthoredRules.homeZone(level));
        } catch (IOException e) {
            LOGGER.log(SEVERE, "Failed to load animated patterns.", e);
            animatedPatternManager = null;
        }
        registerPatternAnimatorAdapter(animatedPatternManager);
    }

    private void registerPatternAnimatorAdapter(AnimatedPatternManager manager) {
        com.openggf.game.session.GameplayModeContext gameplayMode =
                com.openggf.game.session.SessionManager.getCurrentGameplayMode();
        if (gameplayMode != null) {
            gameplayMode.registerPatternAnimatorAdapter(manager);
        }
    }

    private void initAnimatedPalettes() {
        LevelAnimationInternalAccess.clearAnimatedPaletteOwner(this);
        if (activeModZoneRuntimeProfile != null
                && !activeModZoneRuntimeProfile.animatedTiles()) {
            return;
        }
        if (!(game instanceof AnimatedPaletteProvider provider)) {
            return;
        }
        try {
            animatedPaletteManager = provider.loadAnimatedPaletteManager(level, AuthoredRules.homeZone(level));
        } catch (IOException e) {
            LOGGER.log(SEVERE, "Failed to load animated palettes.", e);
            animatedPaletteManager = null;
        }
    }

    /**
     * Debug Functionality to print each pattern to the screen.
     */
    @EngineOnly
    public void drawAllPatterns() {
        if (debugRenderer != null) {
            debugRenderer.drawAllPatterns();
        }
    }

    /**
     * Renders the current level by processing and displaying collision data.
     * This is currently for debugging purposes to visualize collision areas.
     */
    @EngineOnly
    public void draw() {
        drawWithSpritePriority(null, true);
    }

    @com.openggf.game.ModApi
    public record LevelRenderOptions(boolean includePlayerSprites,
                                     boolean includeObjectSprites,
                                     boolean includeRings,
                                     boolean includeHud,
                                     boolean includeDebugOverlays,
                                     boolean includeObjectArtViewer,
                                     boolean includeWaterSurface) {
        public static LevelRenderOptions gameplay() {
            return new LevelRenderOptions(true, true, true, true, true, true, true);
        }

        public static LevelRenderOptions tilesOnly() {
            return new LevelRenderOptions(false, false, false, false, false, false, false);
        }

        public static LevelRenderOptions previewCapture() {
            return new LevelRenderOptions(false, true, false, false, false, false, false);
        }

        public boolean hasGameplayPass() {
            return includePlayerSprites || includeObjectSprites || includeRings;
        }
    }

    @EngineOnly
    public void drawWithSpritePriority(SpriteManager spriteManager) {
        drawWithSpritePriority(spriteManager, true);
    }

    @EngineOnly
    public void drawWithSpritePriority(SpriteManager spriteManager, boolean includeSpritePass) {
        drawWithRenderOptions(spriteManager,
                includeSpritePass ? LevelRenderOptions.gameplay() : LevelRenderOptions.tilesOnly());
    }

    /** Offline director rendering reuses the native priority pass without publishing a gameplay SAT. */
    public void drawCinematicWorld(SpriteManager sprites) { levelRenderer.drawCinematicWorld(sprites); }

    @EngineOnly
    public void drawWithRenderOptions(SpriteManager spriteManager, LevelRenderOptions renderOptions) {
        if (nativeLoads.pending != null) {
            // Clear_DisplayData owns empty planes while the title's own sprites
            // remain visible. Never read absent terrain or retained source FBOs.
            graphicsManager.registerCommand(new GLCommand(GLCommand.CommandType.RECTI, -1,
                    0.0f, 0.0f, 0.0f, 0, 0,
                    configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS),
                    configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS)));
            return;
        }
        LevelCreations.prepareForDraw(level, graphicsManager);
        levelRenderer.drawWithRenderOptions(spriteManager, renderOptions);
    }

    /**
     * Renders the shared sprite/object gameplay pass used after tile rendering.
     * Delegates to {@link LevelRenderer}.
     */
    @EngineOnly
    public void renderSpriteObjectPass(SpriteManager spriteManager, boolean includeWaterSurface) {
        levelRenderer.renderSpriteObjectPass(spriteManager, includeWaterSurface);
    }

    /**
     * Renders the DEZ background during the ending cutscene.
     * Delegates to {@link LevelRenderer}.
     */
    @EngineOnly
    public void renderEndingBackground(int bgVscroll) {
        levelRenderer.renderEndingBackground(bgVscroll);
    }

    /**
     * Renders the DEZ star field background for the ending cutscene, with an
     * optional backdrop color override. Delegates to {@link LevelRenderer}.
     */
    @EngineOnly
    public void renderEndingBackground(int bgVscroll, float[] backdropOverride) {
        levelRenderer.renderEndingBackground(bgVscroll, backdropOverride);
    }

    @EngineOnly
    public void recomputeParallaxAfterRewindRestore() {
        frameRuntimeUpdater.recomputeParallaxAfterRewindRestore();
    }

    /** Prepares the demo scene before Level_Delay / PalFadeIn_Alt. */
    @EngineOnly
    public void prepareEndingDemoScene() {
        // S1 Level_SkipTtlCard calls DeformLayers before LoadTilesFromStart.
        // DeformLayers writes v_scrposy_vdp as well as the background scroll
        // table. The foreground renderer reads that separate VSRAM value,
        // so snapping Camera alone leaves the fade showing the old terrain.
        frameRuntimeUpdater.refreshParallaxState();
        camera.captureRenderCopy();
        // The demo position overrides the ordinary act start after load, so
        // reseed placement from that same final viewport before the hidden delay.
        if (objectManager != null) {
            objectManager.reset(camera.getX());
        }
        if (ringManager != null) {
            ringManager.reset(camera.getX());
        }
        // Level_LoadObj executes the fresh Sonic slot once before BuildSprites.
        // Sonic_Move selects Wait and refreshes the movement-animation latches;
        // merely clearing obAnim leaves the preceding demo's speed latch alive.
        spriteManager.warmUpFreshMainPlayableOnly(
                activeGameModule().getLevelInitProfile().freshMainPlayablePreludeFrames(),
                this, mainPlayableSprite());
    }

    /**
     * Recomputes only the current frame's deform/parallax output. This is used
     * by synchronous native event tails that reload level data and must publish
     * the replacement act's scroll tables before returning, without advancing
     * animated-pattern or palette state a second time.
     */
    @EngineOnly
    public void recomputeParallaxOnlyForCurrentFrame() {
        frameRuntimeUpdater.recomputeParallaxOnlyForCurrentFrame();
    }

    /** Engine owner for ROM {@code Reset_TileOffsetPositionActual}. */
    @EngineOnly
    public void resetTileOffsetPositionActualForFullRefresh() {
        if (tilemapManager == null) return;
        tilemapManager.setBgTilemapBaseX(0);
        tilemapManager.invalidateAllTilemaps();
    }

    /** Engine owner for ROM {@code Reset_TileOffsetPositionEff}. */
    @EngineOnly
    public void resetTileOffsetPositionEffectiveForFullRefresh() {
        if (tilemapManager == null) return;
        tilemapManager.setBgTilemapBaseX(0);
        tilemapManager.setBackgroundTilemapDirty(true);
    }

    /** Rebuilds and publishes both decoded tilemap planes for ROM {@code Refresh_PlaneFull}. */
    @EngineOnly
    public void refreshFullTilemapPlanesFromCurrentLayout(int backgroundSourceX) {
        if (tilemapManager == null) return;
        ensureForegroundTilemapData();
        tilemapManager.uploadForegroundTilemap();
        seedBackgroundVdpPlaneFromWorld(backgroundSourceX);
    }

    /**
     * Test-only entry point that delegates to {@link LevelRenderer}'s special
     * render effect dispatch. Retained on {@code LevelManager} because existing
     * reflection-based unit tests expect the method to live here.
     */
    @SuppressWarnings("unused")
    private void dispatchSpecialRenderEffects(SpecialRenderEffectStage stage, int frameCounter) {
        levelRenderer.dispatchSpecialRenderEffects(stage, frameCounter);
    }

    void ensureBackgroundTilemapData() {
        ensureBackgroundTilemapData(parallaxManager != null ? parallaxManager.getBgCameraX() : Integer.MIN_VALUE);
    }

    /**
     * {@code windowBgCameraX} selects the wrapped static window. The renderer passes its
     * displayed scroll generation's value, which in NATIVE widescreen starts at the picture's
     * left margin rather than the native window; reselecting from the native value here would
     * wrap that margin onto background a period further along. The persistent 64x32 ring
     * still follows the native background camera.
     */
    void ensureBackgroundTilemapData(int windowBgCameraX) {
        if (tilemapManager != null) {
            int bgCameraX = parallaxManager != null ? parallaxManager.getBgCameraX() : Integer.MIN_VALUE;
            int bgCameraY = parallaxManager != null ? parallaxManager.getVscrollFactorBG() : 0;
            BgTilemapUpdateMode updateMode = parallaxManager != null
                    ? parallaxManager.getBgTilemapUpdateMode()
                    : BgTilemapUpdateMode.STATIC_WINDOW;
            applyBackgroundTilemapWindowSelection(windowBgCameraX);
            if (updateMode == BgTilemapUpdateMode.PERSISTENT_NAMETABLE_64X32) {
                tilemapManager.ensureBackgroundTilemapData(this::getBlockAtPosition,
                        zoneFeatureProvider, currentZone, parallaxManager,
                        updateMode, bgCameraX, bgCameraY, verticalWrapEnabled);
            } else {
                // Preserve the existing stateless virtual-dispatch seam used by
                // ad-hoc tilemap writers and focused LevelManager tests.
                tilemapManager.ensureBackgroundTilemapData(this::getBlockAtPosition,
                        zoneFeatureProvider, currentZone, parallaxManager, verticalWrapEnabled);
            }
        }
    }

    /**
     * Selects the BG tilemap cache window used by wrapped-background zones.
     * This must run before both render-driven and ad-hoc tilemap builds so they
     * see the same MGZ state-8 cache configuration.
     *
     * @return true when MGZ state 8 should use the full-width per-line BG tilemap path
     */
    boolean applyBackgroundTilemapWindowSelection(int bgCameraX) {
        if (tilemapManager == null) return false;
        return applyBackgroundTilemapWindowSelection(tilemapManager, bgCameraX,
                parallaxManager != null ? parallaxManager.getBgTilemapUpdateMode() : BgTilemapUpdateMode.STATIC_WINDOW,
                zoneFeatureProvider != null && zoneFeatureProvider.useFullWidthBackgroundTilemapWindow(
                        currentZone, currentAct, bgCameraX, cachedBgContiguousWidthPx),
                usesPersistentBackgroundVdpPlane(), zoneFeatureProvider != null && zoneFeatureProvider.bgWrapsHorizontally(),
                parallaxManager != null ? parallaxManager.getBgPeriodWidth() : LevelTilemapManager.VDP_BG_PLANE_WIDTH_PX,
                cachedBgContiguousWidthPx,
                zoneFeatureProvider != null ? zoneFeatureProvider.backgroundLoopBandBaseY(currentZone, currentAct) : -1);
    }

    /** One window policy for both live native providers and their immutable directed captures. */
    static boolean applyBackgroundTilemapWindowSelection(LevelTilemapManager tiles, int bgCameraX,
            BgTilemapUpdateMode updateMode, boolean fullWidth, boolean persistentPlane, boolean wraps,
            int periodWidth, int contiguousWidth, int loopBandBaseY) {
        if (fullWidth) {
            if (tiles.getBgTilemapBaseX() != 0) {
                tiles.setBgTilemapBaseX(0);
                tiles.setBackgroundTilemapDirty(true);
            }
            periodWidth = contiguousWidth;
        } else if (updateMode == BgTilemapUpdateMode.STATIC_WINDOW && !persistentPlane
                && bgCameraX != Integer.MIN_VALUE && wraps) {
            int newBase = Math.floorDiv(bgCameraX, 16) * 16;
            if (newBase != tiles.getBgTilemapBaseX()) tiles.requestBgWindowBaseX(newBase);
        } else if (updateMode == BgTilemapUpdateMode.STATIC_WINDOW && tiles.getBgTilemapBaseX() != 0) {
            tiles.setBgTilemapBaseX(0);
            tiles.setBackgroundTilemapDirty(true);
        }
        if (periodWidth != tiles.getCurrentBgPeriodWidth()) {
            tiles.setCurrentBgPeriodWidth(periodWidth);
            tiles.setBackgroundTilemapDirty(true);
        }
        // CNZ1BGE_Boss loops its retained band without exposing the room floor.
        if (loopBandBaseY != tiles.getBgLoopBandBaseY()) {
            tiles.setBgLoopBandBaseY(loopBandBaseY);
            tiles.setBackgroundTilemapDirty(true);
        }
        return fullWidth;
    }

    private static boolean usesPersistentBackgroundVdpPlane() {
        var registry = GameServices.zoneRuntimeRegistryOrNull();
        return registry != null && registry.current() != null
                && registry.current().usesPersistentBackgroundVdpPlane();
    }

    void ensureForegroundTilemapData() {
        if (tilemapManager != null) {
            boolean linked = runway.showingLinkedStop();
            if (camera != null) tilemapManager.setForegroundStreamFocus(linked ? 0 : camera.getX(), cachedScreenWidth);
            tilemapManager.setForegroundStrip(runway.foregroundStrip());
            tilemapManager.ensureForegroundTilemapData(this::getBlockAtPosition,
                    linked ? null : zoneFeatureProvider, currentZone, parallaxManager, verticalWrapEnabled);
            // The render-side ensure draws one slice of a streamed foreground; gameplay
            // readers of single tiles go to the tilemap manager and never advance it.
            tilemapManager.advanceForegroundStream();
        }
    }

    /** A from-scratch foreground image of the current layout; the retained one is untouched (package tests). */
    byte[] buildForegroundImageForComparison() {
        return tilemapManager.buildForegroundImageForComparison(this::getBlockAtPosition,
                zoneFeatureProvider, currentZone);
    }

    /**
     * Ensures the live foreground tilemap cache represents the current layout
     * before a ROM-style script mutates layout RAM without requesting a redraw.
     */
    @EngineOnly
    public void snapshotForegroundTilemapBeforeRuntimeLayoutMutation() {
        ensureForegroundTilemapData();
    }

    /**
     * Retrieves the block at a given position.
     *
     * @param layer the layer to retrieve the block from
     * @return the Block at the specified position, or null if not found
     */
    int getLayerLevelWidthPx(byte layer) {
        if (level == null) {
            return blockPixelSize;
        }
        int widthBlocks = Math.max(1, level.getLayerWidthBlocks(layer));
        return widthBlocks * blockPixelSize;
    }

    int getLayerLevelHeightPx(byte layer) {
        if (level == null) {
            return blockPixelSize;
        }
        int heightBlocks = Math.max(1, level.getLayerHeightBlocks(layer));
        return heightBlocks * blockPixelSize;
    }

    /**
     * Populates cached FG/BG pixel dimensions from the current level.
     * Must be called after a level is loaded (dimensions are immutable during gameplay).
     */
    void cacheLevelDimensions() {
        LevelManagerInitializationSupport.cacheLevelDimensions(this, LOGGER);
        collisionLayoutYMask = resolveCollisionLayoutYMask();
    }

    private int resolveCollisionLayoutYMask() {
        if (level instanceof com.openggf.game.internal.CollisionLayoutRowWindow window) {
            return window.collisionLayoutYMask();
        }
        GameRules rules = gameRulesFor(gameModule);
        if (rules == null || rules.collision() == null) {
            return 0;
        }
        if (!rules.collision().layoutYMaskAppliesToAllLookups()) {
            // The mask is real but is not a constant for this game (S3K writes
            // Layout_row_index_mask per level: $7C normally, $3C for looping levels,
            // sonic3k.asm:102253/110071/110322/114224/114253), and it masks an
            // already-shifted row index rather than a Y position. Treating it as a
            // constant made ICZ1's snowboard intro end its slope ride 193px short, so
            // this game keeps its previous lookup behaviour until the runtime variable
            // is modelled.
            return 0;
        }
        return rules.collision().defaultCollisionLayoutYMask();
    }

    /**
     * Maps a world Y onto a collision-layout row the way the ROM's tile lookup does.
     *
     * <p>Every game's block lookup <em>masks</em> the layout row index rather than
     * bounds-checking it, because the layout is a fixed-size RAM buffer:
     * <ul>
     *   <li>S1 {@code FindNearestTile}: {@code lsr.w #1,d0 / andi.w #$380,d0} over the
     *       8-row, {@code layout_row}=$80 buffer — an 0x800px window
     *       (docs/s1disasm/_incObj/"sub FindNearestTile &amp; FindFloor &amp; FindWall.asm":15-17,
     *       docs/s1disasm/_Variables.asm:21).</li>
     *   <li>S2 {@code Find_Tile}: {@code add.w d0,d0 / andi.w #$F00,d0} over 16 rows of
     *       128px — also an 0x800px window (docs/s2disasm/s2.asm:43366-43368).</li>
     *   <li>S3K {@code Find_Tile_FG}: {@code lsr.w #5,d0 / and.w (Layout_row_index_mask).w,d0}
     *       (docs/skdisasm/sonic3k.asm:19179-19181).</li>
     * </ul>
     * The per-game window is already carried by
     * {@code CollisionRules.defaultCollisionLayoutYMask()}, which
     * {@code GroundSensor.verticalTileLookupY} applies to the negative-Y ceiling probe.
     * Applying it here makes it what it actually is in the ROM: a property of how the
     * layout array is indexed, on every lookup, for every object — not a player-only or
     * upward-only special case.
     *
     * <p>Consequence: an object that leaves the level vertically keeps sensing terrain
     * from a wrapped row instead of falling forever. Rows past the end of the loaded
     * layout are zero-filled RAM, i.e. the blank-chunk path (with {@code FixBugs = 0} that
     * is {@code .blanktile -> movea.l d1,a1} pointing at {@code v_chunk0collision}, which
     * is permanently 0; the {@code FixBugs} branch would instead point at a ROM zero word,
     * same observable result) — modelled here by returning -1 so callers see no terrain.
     *
     * @return the wrapped Y, or -1 when the wrapped row is outside the loaded layout
     */


    /**
     * Builds a LevelGeometry snapshot from the current cached dimensions.
     */
    LevelGeometry buildGeometry() {
        return new LevelGeometry(level, cachedFgWidthPx, cachedFgHeightPx,
                cachedBgWidthPx, cachedBgContiguousWidthPx, cachedBgHeightPx,
                blockPixelSize, chunksPerBlockSide);
    }

    /** Fast cached getter for layer pixel width (avoids per-call getLayerWidthBlocks). */
    int getCachedLayerWidthPx(byte layer) {
        int cached = layer == 0 ? cachedFgWidthPx : cachedBgWidthPx;
        return cached > 0 ? cached : getLayerLevelWidthPx(layer);
    }

    /** Fast cached getter for layer pixel height (avoids per-call getLayerHeightBlocks). */
    int getCachedLayerHeightPx(byte layer) {
        int cached = layer == 0 ? cachedFgHeightPx : cachedBgHeightPx;
        return cached > 0 ? cached : getLayerLevelHeightPx(layer);
    }

    /** Delegates to {@link LevelLayoutLookup#getBlockAtPosition}. */
    Block getBlockAtPosition(byte layer, int x, int y) {
        return layoutLookup.getBlockAtPosition(layer, x, y);
    }

    /**
     * Returns the raw block index (0-255) at the given pixel position in the foreground layer.
     * Equivalent to the ROM's Level_Layout lookup used by OilSlides.
     *
     * @param x pixel X coordinate
     * @param y pixel Y coordinate
     * @return block index (0-255), or -1 if out of bounds
     */
    /**
     * Returns the raw block index (0-255) at the given pixel position in the
     * foreground layer, or -1 outside the map or on a stitched strip with no ROM block ID.
     */
    @EngineOnly
    public int getBlockIdAt(int x, int y) {
        return layoutLookup.getBlockIdAt(x, y);
    }

    /** Returns the ChunkDesc at the given pixel position, or null. */
    public ChunkDesc getChunkDescAt(byte layer, int x, int y) {
        return layoutLookup.getChunkDescAt(layer, x, y);
    }

    /**
     * Returns the ChunkDesc at the given pixel position, optionally resolving
     * Sonic 1 loop collision (low plane uses alternate block index).
     *
     * @param layer        0 = foreground, 1 = background
     * @param x            pixel X
     * @param y            pixel Y
     * @param loopLowPlane if true and layer == 0, resolve collision block index via Level
     * @return the ChunkDesc, or null if out of bounds
     */
    /**
     * Returns the ChunkDesc at the given pixel position, optionally resolving
     * Sonic 1 loop collision (low plane uses an alternate block index).
     */
    public ChunkDesc getChunkDescAt(
            byte layer, int x, int y, boolean loopLowPlane) {
        return layoutLookup.getChunkDescAt(layer, x, y, loopLowPlane);
    }

    public SolidTile getSolidTileForChunkDesc(ChunkDesc chunkDesc, int solidityBitIndex) {
        return getSolidTileForChunkDesc(chunkDesc, solidityBitIndex, solidityBitIndex >= 0x0E);
    }

    public SolidTile getSolidTileForChunkDesc(
            ChunkDesc chunkDesc, int solidityBitIndex, boolean useSecondaryCollisionPath) {
        try {
            if (chunkDesc == null) {
                return null;
            }
            if (!chunkDesc.isSolidityBitSet(solidityBitIndex)) {
                return null;
            }

            Chunk chunk = level.getChunk(chunkDesc.getChunkIndex());
            if (chunk == null) {
                return null;
            }
            // Get collision index - ROM treats index 0 as "no collision"
            // (s2.asm FindFloor line 42963: beq.s loc_1E7E2)
            int collisionIndex = useSecondaryCollisionPath
                    ? chunk.getSolidTileAltIndex()
                    : chunk.getSolidTileIndex();
            if (collisionIndex == 0) {
                return null; // No collision shape assigned
            }
            return level.getSolidTile(collisionIndex);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // Deprecated or convenience method for backward compatibility if needed,
    // but better to remove or update callers.
    // For now, let's overload it to default to Layer 0 (Primary) if not specified,
    // or we can force update. GroundSensor is the main one.
    // I'll leave a deprecated one just in case, or remove it.
    // GroundSensor calls it. I should update GroundSensor.
    // But I can't leave this here without updating GroundSensor first or it won't
    // compile?
    // Wait, I can overload.
    public SolidTile getSolidTileForChunkDesc(ChunkDesc chunkDesc, byte layer) {
        int solidityBitIndex = (layer == 0) ? 0x0C : 0x0E;
        return getSolidTileForChunkDesc(chunkDesc, solidityBitIndex);
    }

    public SolidTile getSolidTileForChunkDesc(ChunkDesc chunkDesc) {
        return getSolidTileForChunkDesc(chunkDesc, (byte) 0);
    }

    /**
     * Returns the current level.
     *
     * @return the current Level object
     */
    public Level getCurrentLevel() {
        return level;
    }

    @EngineOnly
    public long getCompletedProductionLoadGeneration() {
        return completedProductionLoadGeneration;
    }

    public int getCurrentZone() {
        return currentZone;
    }

    public int getRomActId() {
        if (level == null || gameModule == null) {
            return currentAct;
        }
        int romAct = gameModule.getRomAct(currentZone, currentAct, level.getZoneIndex());
        return romAct >= 0 ? romAct : currentAct;
    }

    /**
     * Returns the ROM zone ID for the currently loaded level.
     * Unlike {@link #getCurrentZone()} which returns the zone registry progression
     * index, this returns the game-specific zone identifier from the ROM data
     * (e.g. Sonic1Constants.ZONE_MZ = 2 for Marble Zone regardless of gameplay order).
     * Use this when comparing against game-specific zone constants.
     */
    public int getRomZoneId() {
        return level != null ? level.getZoneIndex() : -1;
    }

    /**
     * Returns the effective zone ID for zone features/water logic.
     *
     * <p>Sonic 1 SBZ3 uses the LZ zone slot ({@code id_LZ act 3}) for map/art data,
     * but gameplay systems treat it as SBZ act 3. For feature systems that are keyed
     * by zone/act (water palettes/heights), map that specific case back to SBZ.
     */
    @EngineOnly
    public int getFeatureZoneId() {
        if (level == null || gameModule == null) {
            return level != null ? level.getZoneIndex() : -1;
        }
        int remapped = gameModule.getRemappedFeatureZone(currentZone, currentAct, level.getZoneIndex());
        return remapped >= 0 ? remapped : level.getZoneIndex();
    }

    /**
     * Returns the effective act index for zone features/water logic.
     */
    @EngineOnly
    public int getFeatureActId() {
        if (level == null || gameModule == null) {
            return currentAct;
        }
        int remapped = gameModule.getRemappedFeatureAct(currentZone, currentAct, level.getZoneIndex());
        return remapped >= 0 ? remapped : currentAct;
    }

    public int getCurrentAct() {
        return currentAct;
    }

    /**
     * Returns the apparent act for title card display.
     * ROM: {@code Apparent_act} — stays at 0 during AIZ's seamless fire
     * transition even though {@code Current_act} changes to 1.
     */
    public int getApparentAct() {
        return apparentAct;
    }

    /**
     * Sets the apparent act for title card display.
     * ROM: {@code move.b #1,(Apparent_act).w} — called by the results
     * screen when act 1 ends, so subsequent death/restart title cards
     * show the correct act number.
     */
    @EngineOnly
    public void setApparentAct(int act) {
        this.apparentAct = act;
        worldSession.setApparentAct(act);
    }

    /**
     * Updates a specific palette line with new color data.
     * This is used to load boss palettes during boss fights.
     *
     * @param paletteIndex The palette line to update (0-3)
     * @param paletteData  The raw Sega-format palette data (32 bytes for 16 colors)
     */
    @EngineOnly
    public void updatePalette(int paletteIndex, byte[] paletteData) {
        if (level == null || paletteIndex < 0 || paletteIndex >= 4) {
            return;
        }

        // Create a new palette from the data
        Palette newPalette = new Palette();
        newPalette.fromSegaFormat(paletteData);

        // Update the level's palette object so palette cycling uses the new palette
        // This is critical - without this, palette cycling would re-cache the original
        // level palette, overwriting the boss palette we just loaded
        level.setPalette(paletteIndex, newPalette);

        // Update the graphics manager's cached palette texture
        GraphicsManager graphicsMan = graphicsManager;
        if (graphicsMan.isGlInitialized()) {
            graphicsMan.cachePaletteTexture(newPalette, paletteIndex);
        }

        LOGGER.fine("Updated palette line " + paletteIndex + " with " + paletteData.length + " bytes");
    }

    /**
     * Marks the foreground tilemap as dirty, forcing a rebuild on next render.
     * Call this after modifying the level layout (e.g., placing boss arena walls).
     * This is equivalent to setting Screen_redraw_flag in the original ROM.
     */
    @EngineOnly
    public void invalidateForegroundTilemap() {
        if (tilemapManager != null) {
            tilemapManager.invalidateForegroundTilemap();
        }
    }

    /**
     * Marks only the pattern atlas lookup as dirty. Use this after runtime
     * writes that replace 8x8 pattern data in place (art overlays, PLC uploads)
     * without changing the pattern indices the tilemap cells reference.
     */
    @EngineOnly
    public void invalidatePatternLookup() {
        if (tilemapManager != null) {
            tilemapManager.invalidatePatternLookup();
        }
    }

    @EngineOnly
    public void reuploadDirtyPatterns(java.util.BitSet dirtyPatterns) {
        dirtyRegionDispatcher.reuploadDirtyPatterns(dirtyPatterns);
    }

    @EngineOnly
    public void resyncObjectSpawnListFromLevel() {
        if (objectManager == null || level == null) {
            return;
        }
        objectManager.resyncSpawnList(level.getObjects());
        com.openggf.level.objects.ObjectManagerInternalAccess.configureStoredLayoutOrder(
                objectManager, gameModule, level, currentZone);
        com.openggf.level.rings.RingDrawInternalAccess.bindNativeSlots(ringManager);
    }

    @EngineOnly
    public void resyncRingSpawnListFromLevel() {
        if (ringManager == null || level == null) {
            return;
        }
        ringManager.resyncSpawnList(level.getRings());
    }

    @EngineOnly
    public void flushQueuedLayoutMutations() {
        Level currentLevel = getCurrentLevel();
        if (currentLevel == null || !GameServices.hasRuntime()) {
            return;
        }

        LevelMutationSurface surface = LevelMutationSurface.forLevel(currentLevel);
        LayoutMutationContext context = new LayoutMutationContext(surface, this::applyMutationEffects);
        GameServices.zoneLayoutMutationPipeline().flush(context);
    }

    @EngineOnly
    public void applyMutationEffects(MutationEffects effects) {
        dirtyRegionDispatcher.applyMutationEffects(effects);
    }

    /**
     * Reads the foreground tile descriptor currently represented by level data at world coordinates.
     * This resolves block/chunk indirection plus chunk descriptor flips, matching tilemap build logic.
     */
    @EngineOnly
    public int getForegroundTileDescriptorAtWorld(int worldX, int worldY) {
        return getTileDescriptorAtWorld((byte) 0, worldX, worldY);
    }

    /**
     * Reads the background tile descriptor currently represented by level data at world coordinates.
     * This resolves block/chunk indirection plus chunk descriptor flips, matching tilemap build logic.
     */
    @EngineOnly
    public int getBackgroundTileDescriptorAtWorld(int worldX, int worldY) {
        return getTileDescriptorAtWorld((byte) 1, worldX, worldY);
    }

    /**
     * Copies one 16x16 BG source row into the live Plane B tilemap buffer.
     *
     * <p>S3K's Slot Machine bonus stage does this from {@code sub_4ECAA}: {@code d0/d1}
     * select the source BG map row, {@code d5} is the destination VDP plane address,
     * and {@code d6} is the number of longwords to draw. Each longword represents
     * two horizontal 8x8 cells, and the routine writes both 8x8 rows of the
     * 16x16 source block row.
     */
    @EngineOnly
    public boolean copyBackgroundTileRowFromWorldToVdpPlane(int sourceWorldX, int sourceWorldY,
                                                             int destVramAddress, int longWordCount) {
        return copyTileRowFromLayerToRetainedPlane(1, sourceWorldX, sourceWorldY,
                destVramAddress, longWordCount);
    }

    /**
     * Generic retained-plane row copy for native events which temporarily draw
     * either level layer into physical Plane B (FBZ2's boss approach draws FG).
     */
    @EngineOnly
    public boolean copyTileRowFromLayerToRetainedPlane(int sourceLayer,
                                                       int sourceWorldX, int sourceWorldY,
                                                       int destVramAddress, int longWordCount) {
        if (sourceLayer < 0 || sourceLayer > 1) throw new IllegalArgumentException("sourceLayer");
        if (tilemapManager == null || longWordCount <= 0) {
            return false;
        }
        ensureBackgroundTilemapData();
        int bgWidthTiles = tilemapManager.getBackgroundTilemapWidthTiles();
        int bgHeightTiles = tilemapManager.getBackgroundTilemapHeightTiles();
        if (bgWidthTiles <= 0 || bgHeightTiles <= 0) {
            return false;
        }

        int destPlaneOffsetBytes = Math.floorMod(destVramAddress - 0xE000, 0x1000);
        int destCell = destPlaneOffsetBytes / 2;
        int cellCount = longWordCount * 2;
        int sourceStartX = (sourceWorldX >> 4) << 4;
        boolean changed = false;
        for (int row = 0; row < 2; row++) {
            int sourceRowY = sourceWorldY + row * Pattern.PATTERN_HEIGHT;
            int destRowCell = destCell + row * 64; // Plane B is 64 cells wide, so +0x80 bytes per 8x8 row.
            for (int i = 0; i < cellCount; i++) {
                int planeCell = (destRowCell + i) & 0x7FF; // Plane B is 64x32 cells.
                int destTileX = planeCell & 0x3F;
                int destTileY = (planeCell >>> 6) & 0x1F;
                if (destTileX >= bgWidthTiles || destTileY >= bgHeightTiles) {
                    continue;
                }
                int sourceX = sourceStartX + i * Pattern.PATTERN_WIDTH;
                int descriptor = sourceLayer == 0
                        ? getForegroundTileDescriptorAtWorld(sourceX, sourceRowY)
                        : getBackgroundTileDescriptorAtWorld(sourceX, sourceRowY);
                changed |= tilemapManager.setRetainedBackgroundTileDescriptorAtTilemapCell(destTileX, destTileY, descriptor);
            }
        }
        return changed;
    }

    /** Copies retained Plane-B columns; each column is 16px wide and blockRows is 16px units. */
    @EngineOnly
    public boolean copyBackgroundTileColumnsFromWorldToVdpPlane(int sourceWorldX, int sourceWorldY,
                                                                 int destPlaneX, int columnCount,
                                                                 int blockRows) {
        if (tilemapManager == null || columnCount <= 0 || blockRows <= 0) return false;
        ensureBackgroundTilemapData();
        boolean changed = false;
        int destTileX = Math.floorMod(destPlaneX / 8, 64);
        int destTileY = Math.floorMod(sourceWorldY / 8, 32);
        for (int column = 0; column < columnCount; column++) {
            for (int tx = 0; tx < 2; tx++) {
                for (int ty = 0; ty < blockRows * 2; ty++) {
                    int descriptor = getBackgroundTileDescriptorAtWorld(
                            sourceWorldX + column * 16 + tx * 8, sourceWorldY + ty * 8);
                    changed |= tilemapManager.setRetainedBackgroundTileDescriptorAtTilemapCell(
                            (destTileX + column * 2 + tx) & 63, (destTileY + ty) & 31, descriptor);
                }
            }
        }
        return changed;
    }

    /** Seeds all 64x32 retained Plane-B cells from one world source X, batching one upload. */
    @EngineOnly
    public void seedBackgroundVdpPlaneFromWorld(int sourceWorldX) {
        ensureBackgroundTilemapData();
        if (tilemapManager == null) return;
        for (int ty = 0; ty < 32; ty++) {
            for (int tx = 0; tx < 64; tx++) {
                int descriptor = getBackgroundTileDescriptorAtWorld(sourceWorldX + tx * 8, ty * 8);
                tilemapManager.setRetainedBackgroundTileDescriptorAtTilemapCell(tx, ty, descriptor);
            }
        }
        tilemapManager.uploadBackgroundTilemap();
    }

    /** Captures the exact retained Plane-B descriptor buffer for deterministic rewind reconciliation. */
    @EngineOnly
    public byte[] captureBackgroundVdpPlane() {
        ensureBackgroundTilemapData();
        if (tilemapManager == null || tilemapManager.getBackgroundTilemapData() == null) return new byte[0];
        return tilemapManager.captureRetainedBackgroundVdpRing();
    }

    /** Restores a retained Plane-B descriptor buffer and uploads it as one batch. */
    @EngineOnly
    public void restoreBackgroundVdpPlane(byte[] snapshot) {
        ensureBackgroundTilemapData();
        if (tilemapManager == null) throw new IllegalStateException("background tilemap manager unavailable");
        tilemapManager.restoreRetainedBackgroundTilemapData(snapshot);
        tilemapManager.uploadBackgroundTilemap();
    }

    private int getTileDescriptorAtWorld(byte layer, int worldX, int worldY) {
        return layoutLookup.getTileDescriptorAtWorld(layer, worldX, worldY);
    }

    /**
     * Overwrites one foreground tile descriptor at world coordinates in the live FG tilemap buffer.
     * Call {@link #uploadForegroundTilemap()} once after batching writes.
     *
     * @return true if tilemap bytes changed
     */
    @EngineOnly
    public boolean setForegroundTileDescriptorAtWorld(int worldX, int worldY, int descriptor) {
        if (tilemapManager == null) {
            return false;
        }
        return tilemapManager.setForegroundTileDescriptorAtWorld(worldX, worldY, descriptor,
                this::getBlockAtPosition, zoneFeatureProvider, currentZone,
                parallaxManager, verticalWrapEnabled);
    }

    /**
     * Reads a foreground tile descriptor from the live foreground tilemap buffer at world coordinates.
     * Unlike {@link #getForegroundTileDescriptorAtWorld(int, int)}, this returns the currently visible
     * descriptor after runtime tilemap writes.
     */
    @EngineOnly
    public int getForegroundTileDescriptorFromTilemapAtWorld(int worldX, int worldY) {
        if (tilemapManager == null) {
            return 0;
        }
        return tilemapManager.getForegroundTileDescriptorFromTilemapAtWorld(worldX, worldY,
                this::getBlockAtPosition, zoneFeatureProvider, currentZone,
                parallaxManager, verticalWrapEnabled);
    }

    /**
     * Uploads the current foreground tilemap bytes to the GPU renderer (if active).
     * No-op in headless mode.
     */
    @EngineOnly
    public void uploadForegroundTilemap() {
        if (tilemapManager != null) {
            tilemapManager.uploadForegroundTilemap();
        }
    }

    /**
     * Uploads the current background tilemap bytes to the GPU renderer (if active).
     * No-op in headless mode.
     */
    @EngineOnly
    public void uploadBackgroundTilemap() {
        if (tilemapManager != null) {
            tilemapManager.uploadBackgroundTilemap();
        }
    }

    /**
     * Marks background/foreground tilemaps and pattern lookup as dirty.
     * Use this after runtime terrain art/chunk overlays so the GPU tilemap
     * data is rebuilt on the next render.
     */
    public void invalidateAllTilemaps() {
        if (tilemapManager != null) {
            tilemapManager.invalidateAllTilemaps();
        }
    }

    /**
     * Pre-builds FG and BG tilemap data from the current level state.
     * The pre-built data can later be swapped in via {@link #swapToPrebuiltTilemaps()}
     * to avoid the expensive full-level tilemap rebuild on the transition frame.
     */
    @EngineOnly
    public void prebuildTransitionTilemaps() {
        if (tilemapManager != null) {
            tilemapManager.prebuildTransitionTilemaps(this::getBlockAtPosition,
                    zoneFeatureProvider, currentZone, parallaxManager, verticalWrapEnabled);
        }
    }

    /**
     * Swaps pre-built tilemap data into the live arrays, uploads to GPU,
     * and clears FG/BG dirty flags. Still marks pattern lookup dirty
     * (cheap rebuild, needed if pattern count changed from the overlay).
     *
     * @return true if pre-built data was available and swapped in
     */
    @EngineOnly
    public boolean swapToPrebuiltTilemaps() {
        if (tilemapManager == null) {
            return false;
        }
        return tilemapManager.swapToPrebuiltTilemaps();
    }

    /**
     * Returns whether pre-built transition tilemap data is available.
     */
    @EngineOnly
    public boolean hasPrebuiltTilemaps() {
        return tilemapManager != null && tilemapManager.hasPrebuiltTilemaps();
    }

    /**
     * Gets the music ID for the current level.
     * In Angel Island act 2 this is the selected tune, which can be the boss music.
     * Returns -1 if no level is loaded or music ID cannot be determined.
     */
    public int getCurrentLevelMusicId() {
        var module = activeGameModule();
        if (game != null && module.getLevelEventProvider() instanceof com.openggf.game.internal.PowerUpMusic music) {
            int selected = music.selectedLevelMusic(currentZone, currentAct);
            if (selected >= 0) return selected;
        }
        return LevelMusicCoordinator.currentMusicId(
                game, module.getZoneRegistry(), levels, currentZone, currentAct, LOGGER);
    }

    /**
     * Gets the music selected by the ROM's {@code Apparent_zone_and_act}.
     * Restore routines use this playlist entry even when the current song
     * was selected by an encounter or a checkpoint restart.
     */
    @EngineOnly
    public int getApparentLevelMusicId() {
        if (gameModule == null) {
            return -1;
        }
        return gameModule.getZoneRegistry().getMusicId(currentZone, apparentAct);
    }

    @EngineOnly
    public Collection<ObjectSpawn> getActiveObjectSpawns() {
        if (objectManager == null) {
            return List.of();
        }
        return objectManager.getActiveSpawns();
    }

    public ObjectRenderManager getObjectRenderManager() {
        return objectRenderManager;
    }

    @EngineOnly
    public RingManager getRingManager() {
        return ringManager;
    }

    @EngineOnly
    public int getFrameCounter() {
        return frameCounter;
    }

    /**
     * Aligns this manager's level frame counter during one-time replay/bootstrap
     * setup. Seed it with the PREVIOUS completed level frame:
     * {@link #advanceLevelFrameCounter()} runs at the top of the next
     * {@code LevelFrameStep} frame, where the ROM's own loop increments
     * {@code Level_frame_counter}, so that frame's body reads the ROM's value.
     */
    @EngineOnly
    public void setFrameCounter(int frameCounter) {
        this.frameCounter = frameCounter;
    }

    public ZoneFeatureProvider getZoneFeatureProvider() {
        return zoneFeatureProvider;
    }

    @EngineOnly
    public AnimatedPatternManager getAnimatedPatternManager() {
        return animatedPatternManager;
    }

    public AnimatedPaletteManager getAnimatedPaletteManager() {
        return animatedPaletteManager;
    }

    @EngineOnly
    public boolean areAllRingsCollected() {
        return ringManager != null && ringManager.areAllCollected();
    }

    @EngineOnly
    public WorldSession getWorldSession() { return worldSession; }
    int observedViewportWidth() { return camera==null?320:camera.getWidth(); }
    int observedViewportHeight() { return camera==null?224:camera.getHeight(); }

    final ObjectManager attachedObjectManager() { return objectManager; }

    public ObjectManager getObjectManager() {
        return objectManager;
    }

    /** Preserves the recorded Obj37 V-int low-bit phase across seamless act rebuilds. */
    @EngineOnly
    public void initRingFloorCheckCounterPhase(int phase) {
        ringFloorCheckCounterPhase = phase;
        if (objectManager != null) {
            objectManager.initRingFloorCheckCounterPhase(phase);
        }
    }

    public void spawnLostRings(AbstractPlayableSprite player, int frameCounter) {
        lostRingSpawnCoordinator.spawnImmediately(player, frameCounter);
    }

    void spawnLostRings(AbstractPlayableSprite player, int frameCounter, int ownerDeltaX16_16) {
        lostRingSpawnCoordinator.spawnImmediately(player, frameCounter, ownerDeltaX16_16);
    }

    @EngineOnly
    public void spawnLostRingsAfterCurrentFrame(AbstractPlayableSprite player, int frameCounter) {
        lostRingSpawnCoordinator.queue(player, frameCounter, false);
    }

    void spawnLostRingsFromNativePlayerTouch(AbstractPlayableSprite player, int frameCounter) {
        lostRingSpawnCoordinator.spawnFromNativePlayerTouch(player, frameCounter);
    }

    @EngineOnly
    public void spawnLostRingsWithDeferredOwner(AbstractPlayableSprite player, int frameCounter) {
        lostRingSpawnCoordinator.queue(player, frameCounter, true);
    }

    // ── Post-load assembly methods ──────────────────────────────────────
    // Extracted from loadCurrentLevel() so profile steps can delegate to them.
    // Each method corresponds to one post-load InitStep (steps 14-20).

    /**
     * Step 14: Restore checkpoint state after loadLevel() clears it.
     * ROM: S1 Lamp_LoadInfo, S2 Obj79_LoadData, S3K Saved_zone_and_act restore.
     */
    @EngineOnly
    public void restoreCheckpointState(LevelLoadContext ctx) {
        checkpointCoordinator.restoreCheckpointState(ctx);
    }

    void restoreCheckpointRuntimeState(LevelLoadContext ctx) {
        checkpointCoordinator.restoreRuntimeState(ctx);
    }

    /**
     * Step 15: Set player position from checkpoint or level start.
     * ROM: S1/S2 StartLocations / Obj79_LoadData, S3K Get_PlayerStart.
     */
    @EngineOnly
    public void spawnPlayerAtStartPosition(LevelLoadContext ctx) {
        moduleLevelLoads.resetFreshEntryCamera();
        String mainCode = resolveMainCharacterCode();
        Sprite player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, mainCode);
        if (player == null) {
            LOGGER.warning("SpawnPlayer: no sprite registered for code '" + mainCode
                    + "' — skipping. Register the player sprite before loadZoneAndAct().");
            return;
        }
        LevelDescriptor levelData = ctx.getLevelData();
        if (levelData == null) {
            levelData = resolveLevelData();
            if (levelData == null) {
                throw new IllegalStateException(
                    "LevelLoadContext.levelData is null and could not be auto-resolved " +
                    "from the levels map (zone=" + currentZone + ", act=" + currentAct + "). " +
                    "Ensure InitGameModule has run before SpawnPlayer.");
            }
            ctx.setLevelData(levelData);
            LOGGER.info("Auto-resolved levelData from levels map: " + levelData);
        }

        int spawnY = -1;
        // ROM: Level_FromSavedGame sets Saved2_* position before level init.
        if (transitions.hasBigRingReturn()
                && transitions.isLastStarPostHitSet()
                && (transitions.sanctuaryReentryStage().isEmpty()
                    || transitions.isSanctuaryOriginRestorePending(currentZone, currentAct))) {
            BigRingReturnState br = transitions.getBigRingReturn();
            player.setCentreX((short) br.playerX());
            player.setCentreY((short) br.playerY());
            spawnY = br.playerY();
            LOGGER.info("Set player position from big ring return: X=" + br.playerX() +
                    ", Y=" + br.playerY() + " (center coordinates)");
        } else if (ctx.hasCheckpoint()) {
            player.setCentreX((short) ctx.getCheckpointX());
            player.setCentreY((short) ctx.getCheckpointY());
            spawnY = ctx.getCheckpointY();
            LOGGER.info("Set player position from checkpoint: X=" + ctx.getCheckpointX() +
                    ", Y=" + ctx.getCheckpointY() + " (center coordinates)");
        } else {
            spawnY = moduleLevelLoads.placeLevelStart(activeGameModule(), game, ctx, transitions,
                    currentZone, currentAct, player, levelData, LOGGER);
        }
        // Scene act overrides win after native dynamic start/checkpoint selection,
        // before player reset, sidekick placement, camera snap and object admission.
        if (sceneSpawnX.isPresent())
            com.openggf.sprites.NativePositionOps.writeXPosResetSubpixel((AbstractPlayableSprite) player, sceneSpawnX.getAsInt());
        com.openggf.game.LevelLoadRuntimeAccess.setSceneSpawnYOverride(ctx, sceneSpawnY.isPresent());
        if (sceneSpawnY.isPresent()) {
            spawnY = sceneSpawnY.getAsInt();
            com.openggf.sprites.NativePositionOps.writeYPosResetSubpixel((AbstractPlayableSprite) player, spawnY);
        }
        sceneSpawnX = java.util.OptionalInt.empty(); sceneSpawnY = java.util.OptionalInt.empty();
        ctx.setSpawnY(spawnY);
    }

    /**
     * Step 16: Reset player state for level start.
     * ROM: S2 InitPlayers state clear, S3K object constructor defaults.
     */
    @EngineOnly
    public void resetPlayerForLevelStart(LevelLoadContext ctx) {
        Sprite player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, resolveMainCharacterCode());
        if (!(player instanceof AbstractPlayableSprite playable)) {
            return;
        }
        playable.resetState();
        playable.setXSpeed((short) 0);
        playable.setYSpeed((short) 0);
        playable.setGSpeed((short) 0);
        // ROM: SBZ3 (spawnY=0) spawns airborne — set air=true so gravity applies.
        playable.setAir(ctx.getSpawnY() == 0);
        LOGGER.info("Player state after loadCurrentLevel: air=" + playable.getAir() +
                ", ySpeed=" + playable.getYSpeed() + ", layer=" + player.getLayer());
        playable.setRolling(false);
        playable.setDead(false);
        playable.setHurt(false);
        playable.setDeathCountdown(0);
        playable.setInvulnerableFrames(0);
        playable.setInvincibleFrames(0);
        playable.setDirection(Direction.RIGHT);
        playable.setAngle((byte) 0);
        player.setLayer((byte) 0);
        playable.setHighPriority(false);
        playable.setPriorityBucket(RenderPriority.PLAYER_DEFAULT);
        // Obj79_LoadData banks rings/1-up thresholds at checkpoint activation.
        // The semantic rule keeps the KiS2 saved bank through a death reload;
        // stock games retain their zero-ring start.
        boolean restoreCheckpointRings = ctx.hasCheckpoint()
                && activeGameModule().getPolicies().rules().ring().checkpointRestoresSavedRings();
        playable.setRingCount(restoreCheckpointRings ? ctx.getCheckpointRings()
                : AuthoredRules.settings(level).value(com.openggf.game.modzone.ModLevelSettings.Rule.START_RINGS));
        if (levelGamestate != null) {
            levelGamestate.setRingExtraLifeFlags(
                    restoreCheckpointRings ? ctx.getCheckpointRingExtraLifeFlags() : 0);
        }
        if (ctx.hasCheckpoint() && ctx.hasCheckpointSolidBits()) {
            playable.setTopSolidBit(ctx.getCheckpointTopSolidBit());
            playable.setLrbSolidBit(ctx.getCheckpointLrbSolidBit());
        }
        // A private entry cannot reset the outgoing driver's tempo. The new
        // driver receives this command when the entry is published.
        if (!preparedLoads.assemblingHostedEntry()) audioManager.setSpeedShoes(false);
        LevelContinuationCarry.restoreShield(transitions, playable);
        var coop = com.openggf.game.coop.CoopRoster.from(worldSession);
        if (coop != null) coop.placePartners(playable, worldSession);
    }

    /**
     * Step 17: Initialize camera for level start.
     * ROM: S1/S2 SetScreen/InitCameraValues, S3K Get_LevelSizeStart.
     */
    @EngineOnly
    public void initCameraForLevel() {
        initCameraForLevel(true);
    }

    // Package-private entry used by LevelCameraInitialization for explicit
    // positioned captures/tests. Such a resnap is not Get_LevelSizeStart.
    void initCameraForLevel(boolean initializeLoadRegisters) {
        initCameraForLevel(initializeLoadRegisters, null, null);
    }

    void initCameraForLevel(boolean initializeLoadRegisters,
                            com.openggf.game.session.LevelEntryProvenance entryProvenance,
                            Integer restoredCameraMaxY) {
        boolean retainedFreshEntry = moduleLevelLoads.consumeFreshEntryCamera();
        Sprite player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, resolveMainCharacterCode());
        if (!(player instanceof AbstractPlayableSprite playable)) {
            checkpointCoordinator.consumePersistentRespawnForCameraSnap();
            return;
        }
        BigRingReturnState bigRingReturn = transitions.hasBigRingReturn()
                && transitions.isLastStarPostHitSet()
                ? transitions.getBigRingReturn()
                : null;
        // ROM: Load_Starpost_Settings restores Saved2_camera_max_Y_pos before
        // Get_LevelSizeStart computes the first return camera position
        // (skdisasm/sonic3k.asm:61874-61877, 38212-38218). Publish that bound
        // before either camera update below; applying it only in the later
        // title-card handoff leaves the return one camera step behind.
        var checkpoint = checkpointCoordinator.state();
        Integer savedCameraMaxY = restoredCameraMaxY;
        if (savedCameraMaxY == null && bigRingReturn != null) {
            savedCameraMaxY = bigRingReturn.cameraMaxY();
        } else if (savedCameraMaxY == null && checkpoint instanceof CheckpointState state
                && state.isActive() && state.hasS3kRuntimeState()) {
            savedCameraMaxY = state.getSavedCameraMaxY();
        }
        if (savedCameraMaxY != null) {
            camera.setMaxY(savedCameraMaxY.shortValue());
            camera.setMaxYTarget(savedCameraMaxY.shortValue());
        }
        PersistentRespawnState persistentRespawnState =
                checkpointCoordinator.consumePersistentRespawnForCameraSnap();
        int preSnapCameraX = camera.getX();
        camera.setFrozen(false);
        // Sonic CD LevelSizeLoad: move.w #320/2,camXCenter.w (scddisasm
        // src/Level/Palmtree Panic/Scroll (Act 1 Present).asm:34).
        camera.resetHorizontalFocusOffset();
        camera.setFocusedSprite(playable);
        camera.updatePosition(true);

        Level currentLevel = getCurrentLevel();
        if (currentLevel != null) {
            camera.setMinX((short) currentLevel.getMinX());
            camera.setMaxX((short) currentLevel.getMaxX());
            camera.setMinY((short) currentLevel.getMinY());
            camera.setMaxY((short) (savedCameraMaxY != null
                    ? savedCameraMaxY
                    : currentLevel.getMaxY()));
            applyLevelVerticalWrap(currentLevel, camera);
            camera.updatePosition(true);
            if (initializeLoadRegisters && getZoneFeatureProvider() instanceof
                    com.openggf.game.internal.LevelStartCameraPosition initialCamera) {
                boolean retainedStart = retainedFreshEntry || bigRingReturn != null
                        || (checkpoint instanceof CheckpointState state && state.isActive());
                if (entryProvenance != null) {
                    initialCamera.initializePositionedLevelStartCamera(camera, playable,
                            getFeatureZoneId(), getFeatureActId(), entryProvenance);
                } else {
                    initialCamera.initializeLevelStartCamera(camera, playable,
                            getFeatureZoneId(), getFeatureActId(), retainedStart);
                }
            }
            preparedLoads.positionApproachCamera(this);
            // loc_62B6 (sonic3k.asm:7762-7767) and loc_2D7AC (sonic3k.asm:62231-62245)
            // install the title graph before loc_6468 loads the positioned
            // layout. Reseeking its window must preserve those live SSTs.
            boolean positionedNativeStart = !initializeLoadRegisters && objectManager != null
                    && objectManager.usesTwoAxisCursorPlacement()
                    && hasPendingInitialProcessSpritesPass() && getTransitions().isDeclaredNativeStart();
            if (!initializeLoadRegisters && !nativeLoads.prefix && objectManager != null
                    && !positionedNativeStart && camera.getX() != preSnapCameraX && activeGameModule()
                            .getGameService(com.openggf.game.internal.SpawnerBeforeObjectPass.class) != null) {
                com.openggf.level.objects.ObjectManagerInternalAccess
                        .refreshPlacementAfterRelocation(objectManager);
            } else if (!nativeLoads.prefix && objectManager != null
                    && (preparedLoads.assemblingHostedEntry() || objectManager.usesTwoAxisCursorPlacement()
                            || (camera.getX() != preSnapCameraX
                                    && (!objectManager.usesCounterBasedRespawn()
                                            || resetCounterPlacementAfterCameraSnap
                                            || com.openggf.game.internal.StageLoadClearsStageRam
                                                    .appliesTo(activeGameModule()))))) {
                // The object manager is constructed before the level-start
                // camera snap. Rebuild its initial window once Camera_X_pos
                // matches the new start, otherwise full reloads can seed
                // objects from the previous level's camera band (e.g. SCZ ->
                // WFZ missing ObjB2 at x=$0060). This also matters for S1 death
                // reloads: seeding from the death camera temporarily occupies
                // low SST slots, then frees them before start-area ring groups
                // execute, reversing parent/child FindFreeObj allocation.
                // S3K also needs this for its separate Y-camera placement pass.
                LevelEventProvider levelEvents = activeGameModule().getLevelEventProvider();
                // On a positioned return the checkpoint camera can put a
                // destroyed placement inside the very first window. Establish
                // carried lifetimes before the initial two-axis loader allocates
                // slots (loc_6468, sonic3k.asm:7880-7887).
                boolean pendingReturn = entryProvenance != null && entryProvenance.isReturn()
                        && persistentRespawnState == null && objectManager.usesTwoAxisCursorPlacement()
                        && hasPendingInitialProcessSpritesPass();
                boolean deferPlacement = pendingReturn || (levelEvents != null
                        && levelEvents.defersInitialObjectPlacementUntilAfterLevelEvents(currentZone, currentAct));
                LevelCameraInitialization.resetRelocatedPlacement(objectManager, camera.getX(),
                        persistentRespawnState, positionedNativeStart, deferPlacement,
                        playable, spriteManager.getSidekicks());
            }
            // Get_LevelSizeStart precedes Load_Rings in a native fresh load.
            // Bind an existing ring owner here; initRings binds the later owner.
            if (ringManager != null) com.openggf.level.rings.RingDrawInternalAccess.bindNativeSlots(ringManager);
            // ROM parity: only when Get_LevelSizeStart had to clamp the camera
            // Y down to Camera_max_Y_pos does the immediately-following
            // DeformBgLayer call advance Camera_Y_pos past maxY. Levels whose
            // player spawn sits within maxY have no maxY clamp on the snap, so
            // the engine's normal first scroll converges without the ROM quirk.
            // (For S3K AIZ1: player spawn is below maxY, snap clamps to $0390,
            // setup-DeformBgLayer scrolls to $0396; for S1 GHZ1 player spawn is
            // within maxY, no clamp/scroll quirk -- the engine matches ROM
            // exactly without arming the flag.)
        }

        // Apply per-game fast vertical scroll cap from typed camera rules.
        // S1/S2: 16px/frame (s2.asm:18190), S3K: 24px/frame (sonic3k.asm:loc_1C1B0).
        CameraRules cameraRules = cameraRulesFor(activeGameModule());
        if (cameraRules != null) {
            camera.setFastScrollCap(cameraRules.fastScrollCap());
            // ROM S1 leaves the leftward horizontal camera move uncapped (FixBugs=0);
            // S2/S3K cap both directions.
            camera.setUncappedLeftwardScroll(cameraRules.uncappedLeftwardHorizontalScroll());
        }
    }

    private CameraRules cameraRulesFor(GameModule module) {
        GameRules rules = gameRulesFor(module);
        return rules != null ? rules.camera() : null;
    }

    private GameRules gameRulesFor(GameModule module) {
        if (module == null) {
            return null;
        }
        try {
            var modulePolicies = module.getPolicies();
            GameRules rules = modulePolicies != null ? modulePolicies.rules() : null;
            if (rules != null) {
                return rules;
            }
        } catch (IllegalArgumentException | IllegalStateException ignored) {
        }
        return null;
    }

    /**
     * Step 18: Initialize level events for dynamic boundary updates.
     * All games: LevelEventProvider.initLevel(zone, act).
     */
    @EngineOnly
    public void initLevelEventsForLevel() {
        LevelEventProvider levelEvents = activeGameModule().getLevelEventProvider();
        if (levelEvents != null) {
            levelEvents.initLevel(currentZone, currentAct);
        }
    }

    /**
     * Step 19: Spawn sidekicks (Tails etc.) near the main player.
     * S2: InitPlayers multi-char. S3K: SpawnLevelMainSprites_SpawnPlayers (-$20 X, +4 Y).
     *
     * @param xOffset sidekick X offset from player (negative = behind). S2 uses -40, S3K uses -32.
     * @param yOffset sidekick Y offset from player. S2 uses 0, S3K uses +4.
     */
    @EngineOnly
    public void spawnSidekicks(int xOffset, int yOffset) {
        placeSidekicks(xOffset, yOffset, true);
    }

    /** Entry provenance determines whether native spawn side effects are already complete. */
    void repositionSidekicks(int xOffset, int yOffset,
                                   com.openggf.game.session.LevelEntryProvenance provenance) {
        java.util.Objects.requireNonNull(provenance, "provenance");
        if (!provenance.isPositioned()) return;
        placeSidekicks(xOffset, yOffset,
                provenance == com.openggf.game.session.LevelEntryProvenance.UNCLASSIFIED_ENTRY);
    }

    private void placeSidekicks(int xOffset, int yOffset, boolean initializeLeaderHistory) {
        spriteManager.removeTemporarySidekicks();
        Sprite player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, resolveMainCharacterCode());
        if (player == null) {
            return;
        }
        if (initializeLeaderHistory && player instanceof AbstractPlayableSprite leaderInit) {
            // ROM Obj01_Init_Continued (s2.asm:36201-36217) and Sonic_Init_Continued
            // (sonic3k.asm:21967-21977) call Reset_Player_Position_Array
            // (sonic3k.asm:22202-22214):
            // the leader's own init offsets its position by (-$20, +4), zeroes
            // Sonic_Pos_Record_Index, then runs Sonic_RecordPos 64 times while
            // re-zeroing each Stat_table entry it writes. Neither buffer sits in a
            // GM_Level clearRAM range, so without this the previous level's recorded
            // leader positions/inputs survive a star-post restart or a special-stage
            // return and drive the delayed sidekick follow from stale data.
            leaderInit.resetPositionAndStatTableHistoryAtCentre(
                    (short) (leaderInit.getCentreX() - 0x20),
                    (short) (leaderInit.getCentreY() + 4));
        }
        var coop = com.openggf.game.coop.CoopRoster.from(worldSession);
        for (AbstractPlayableSprite sidekick : spriteManager.getSidekicks()) {
            if (coop != null && coop.slotOf(sidekick) >= 0) continue;
            // Intentional positioned entries re-anchor the whole team. Native
            // entries bypass this operation through their explicit provenance.
            // ROM writes only the x_pos/y_pos words here (S2 InitPlayers
            // s2.asm:5191-5195; S3K SpawnLevelMainSprites_SpawnPlayers
            // sonic3k.asm:8396-8399), which on a 68000 leaves the adjacent
            // sub-pixel words untouched -- but the level routine zeroed the
            // whole object RAM block before reaching this point
            // (clearRAM Object_RAM,LevelOnly_Object_RAM_End, s2.asm:4808;
            // clearRAM Object_RAM,(Kos_decomp_buffer-Object_RAM),
            // sonic3k.asm:7651, ahead of the SpawnLevelMainSprites call at
            // :7881), so the sidekick's sub-pixel is ZERO here on every level
            // entry -- including a re-entry such as the special-stage return,
            // which runs the whole Level: routine again.
            sidekick.setCentreX((short) (player.getCentreX() + xOffset));
            sidekick.setCentreY((short) (player.getCentreY() + yOffset));
            sidekick.setXSpeed((short) 0);
            sidekick.setYSpeed((short) 0);
            sidekick.setGSpeed((short) 0);
            sidekick.setAir(false);
            sidekick.setDead(false);
            sidekick.setDeathCountdown(0);
            sidekick.setHighPriority(false);
            sidekick.setDirection(Direction.RIGHT);
            // The sidekick inherits the leader's collision-path pair, and the
            // ROM does it unconditionally in both games that have one. S2
            // Obj02_Init branches on `cmpi.w #2,(Player_mode).w` -- mode 2 is
            // TAILS ALONE, so the `Obj02_Init_2Pmode` label is a misnomer: it
            // is the normal Sonic-and-Tails path, and it runs
            // `move.w (MainCharacter+top_solid_bit).w,top_solid_bit(a0)`
            // (docs/s2disasm/s2.asm:38907-38928). The `$C`/`$D` write below it
            // is the Tails-alone branch. S3K Tails_Init is the same shape:
            // `cmpi.w #2,(Player_mode).w / bne.s loc_1375E`, and loc_1375E runs
            // `move.w (Player_1+top_solid_bit).w,top_solid_bit(a0)`
            // (docs/skdisasm/sonic3k.asm:26145-26173). Sonic 1 has no sidekick.
            //
            // It is a WORD move in both, so it carries lrb_solid_bit with it.
            // The leader's own init runs first -- Obj01/Sonic occupies the slot
            // before Obj02/Tails in the same object pass -- so by here the
            // leader already holds whatever the star post or special-stage
            // return restored (S2 Obj79_LoadData, s2.asm:44787). Without this
            // the sidekick keeps the engine's `$C`/`$D` default and probes the
            // primary collision array while the leader is on the secondary one,
            // which reads a different floor angle and a different surface Y on
            // the same slope.
            if (player instanceof AbstractPlayableSprite leaderPaths) {
                sidekick.setTopSolidBit(leaderPaths.getTopSolidBit());
                sidekick.setLrbSolidBit(leaderPaths.getLrbSolidBit());
            }
            if (sidekick.getCpuController() != null) {
                sidekick.getCpuController().setCarryTrigger(activeGameModule().getSidekickCarryTrigger());
                applySidekickLevelBounds(sidekick);
                // Capture the spawn centre for the deferred CPU placement. ROM
                // SpawnLevelMainSprites_SpawnPlayers places the sidekick and fills
                // Sonic_Pos_Record_Buf before the first LevelLoop physics tick
                // (sonic3k.asm:8391-8401), while the leader is still at this centre.
                if (player instanceof AbstractPlayableSprite leaderSprite) {
                    SidekickCpuController controller = sidekick.getCpuController();
                    controller.captureLevelStartLeaderAnchor(
                            leaderSprite.getCentreX(),
                            leaderSprite.getCentreY());
                    if (controller.getLeader() == leaderSprite) {
                        controller.adoptLevelStartLeaderHistoryPrefill();
                    }
                }
            }
        }
    }

    /**
     * Re-establishes the CPU sidekick's own level boundary words from the
     * level's boundary values.
     *
     * <p>ROM {@code LevelSizeLoad} writes {@code Tails_Min_X_pos} /
     * {@code Tails_Max_X_pos} and {@code Tails_Min_Y_pos} /
     * {@code Tails_Max_Y_pos} from the same {@code LevelSize} table longs that
     * seed {@code Camera_Min_X_pos} / {@code Camera_Max_Y_pos}
     * (docs/s2disasm/s2.asm:14695-14706), on <em>every</em> entry to the
     * {@code Level:} routine — including the special-stage return, which
     * re-runs the whole level routine. Those words are what
     * {@code Obj02_CheckGameOver} (s2.asm:41142-41154) reads before calling
     * {@code TailsCPU_Despawn}, and what
     * {@code Tails_LevelBound} clamps against, so leaving them unset disables
     * the sidekick kill plane entirely.
     *
     * <p>Shared by the level-load path ({@link #spawnSidekicks}) and the
     * special-stage-return re-init replica in {@code GameLoop}, which resets
     * the CPU controller and must restore the same boundary words rather than
     * leaving them cleared.
     */
    @EngineOnly
    public void applySidekickLevelBounds(AbstractPlayableSprite sidekick) {
        if (sidekick == null || sidekick.getCpuController() == null) {
            return;
        }
        sidekick.getCpuController().setLevelBounds(
                (int) camera.getMinX(),
                (int) camera.getMaxX(),
                (int) Math.max(camera.getMaxY(), camera.getMaxYTarget()));
    }

    /**
     * Step 20: Request title card display.
     * Skipped in headless mode and when zone feature provider suppresses it.
     */
    @EngineOnly
    public void requestTitleCardIfNeeded(LevelLoadContext ctx) {
        requestTitleCardIfNeeded(ctx, LevelTitleRequestPolicy.select(this, ctx, zoneFeatureProvider));
    }

    Runnable selectNativeTitleRequest(LevelLoadContext ctx) {
        LevelTitleRequestPolicy selected = LevelTitleRequestPolicy.select(this, ctx, activeGameModule().getZoneFeatureProvider());
        return () -> requestTitleCardIfNeeded(ctx, selected);
    }

    boolean retainsNativeTitlePresentation(LevelLoadContext ctx) {
        return LevelTitleRequestPolicy.select(this, ctx, activeGameModule().getZoneFeatureProvider()).keepPresentation();
    }

    boolean skipsNativeInitialTitle(LevelLoadContext ctx) {
        var selection = LevelTitleRequestPolicy.select(this, ctx, activeGameModule().getZoneFeatureProvider());
        return selection.bypass() || selection.suppressed();
    }

    private void requestTitleCardIfNeeded(LevelLoadContext ctx, LevelTitleRequestPolicy selected) {
        transitions.beginInitialPresentation();
        if (selected.bypass()) {
            // A continuation never creates a title owner or runs its locked PLC
            // loop. Do not use the omitted-presentation path, which does both.
            transitions.markInitialPresentationPlcsCompleted();
            return;
        }
        if (!selected.show()) {
            completeSkippedInitialTitleCardPresentation(selected.omittedFreshArt());
            return;
        }
        if (selected.suppressed()) {
            // No title-card object exists on this path, so there is no residual
            // Obj_TitleCardWait2 owner to retire before gameplay begins.
            completeInitialTitleCardPresentation();
            return;
        }
        // Runtime-art ownership is a property of the fresh load, not of
        // whether this process renders the title card. Headless gameplay still
        // retains the native title owner through its omitted-presentation exit
        // tail, so arm that owner's handoff before choosing the render path.
        // Level:/loc_6310 -> LoadLevelLoadBlock queues bonus terrain too (S3K :7793).
        // Arm only that handoff; a bonus title retains its own two-child graph.
        // Level's Saved_zone_and_act return still reaches loc_6310 -> LoadLevelLoadBlock
        // (S3K :7575..7577,7793,9737); Knuckles AIZ1 selects the saved-level table26.
        if (selected.freshArt()) {
            var titleCardProvider = activeGameModule().getTitleCardProvider();
            if (titleCardProvider != null) {
                titleCardProvider.requestFreshLevelRuntimeArtHandoff(
                        ctx.getLevelIndex());
            }
        }
        // GameLoop owns the mandatory bonus/results-return card after the
        // reload. Keep its lease unbound until that explicit initialization,
        // even headless.
        // A re-entry into the game's own Level: routine from a running level
        // reaches the locked title-card loop by construction — S1's end-of-act
        // card writes only f_restart and the main loop falls straight back into
        // GM_Level (docs/s1disasm/_incObj/3A Got Through Card.asm:200-211,
        // sonic.asm:3041-3055, 2814-2842). Its card is part of the restart, not
        // of a host entry a headless boundary may omit.
        if (selected.keepPresentation()) {
            // ROM: title card reads Apparent_act, not Current_act.
            // After AIZ's seamless fire transition, Current_act is 1 but
            // Apparent_act stays 0 until the results screen exits.
            requestTitleCard(selected.zone(), selected.apparentAct());
            return;
        }

        completeSkippedInitialTitleCardPresentation(selected.omittedFreshArt());
    }

    /**
     * Consumes one pending initial title-card request and reaches the same
     * production PLC boundary as an intentionally omitted presentation.
     *
     * <p>This is the live-tool/headless transition boundary. Callers cannot
     * select game-specific phase counts or mutate a PLC service directly.
     */
    public boolean skipPendingInitialTitleCardPresentation() {
        if (!transitions.consumeTitleCardRequest()) {
            return false;
        }
        // A fresh title loop holds the destination's already-decoded players
        // and initial Process_Sprites pass in a deferred boundary. Omitting
        // that presentation must publish its assembly before the skipped
        // presentation's animation/PLC tail runs, just as the visible owner
        // reaches loc_6468 before LevelLoop. Otherwise ordinary frames run
        // against the temporary zeroed player slots indefinitely.
        freshLevelTransitionBoundary.completeSkipped(this, SessionManager.getCurrentGameplayMode());
        // A consumed request already ran the owner's init through the
        // presentation path, so this boundary queues no entry art.
        completeSkippedInitialTitleCardPresentation(false);
        return true;
    }

    private void completeSkippedInitialTitleCardPresentation(boolean ownsFreshArt) {
        transitions.markInitialPresentationOmitted();
        completeInitialTitleCardPresentation();
        // The presentation can be omitted while the native title-card owner
        // continues its teardown toward LoadEnemyArt. The provider owns that
        // residual lifetime and consumes its exact admission lease later.
        var objectArtProvider = activeGameModule().getObjectArtProvider();
        if (objectArtProvider != null) {
            objectArtProvider.onTitleCardPresentationSkipped();
        }
        // Omitting the presentation does not end the title card's object
        // lifetime. Sonic 2's pieces survive the locked loop and run
        // Obj34_WaitAndGoAway on ordinary gameplay frames, loading the
        // standard-water and per-zone animal art on the frame the zone-name
        // piece leaves the screen.
        // docs/s2disasm/s2.asm:4914-4925, 5066-5080, 27605-27637
        // Obj_TitleCardInit's four Queue_Kos_Module calls happen on the owner's
        // first dispatch, before anything is drawn, so they belong to a load
        // that reached the game's own Level: routine rather than to the
        // presentation a headless boundary omits.
        // docs/skdisasm/sonic3k.asm:62148-62204
        var titleCardProvider = activeGameModule().getTitleCardProvider();
        if (titleCardProvider != null) {
            titleCardProvider.beginOmittedPresentation(currentZone, apparentAct, ownsFreshArt);
        }
    }

    /**
     * Reaches the ROM's game-owned PLC boundary between the locked initial
     * title-card loop and the first ordinary level iteration.
     */
    @EngineOnly
    public void completeInitialTitleCardPresentation() {
        if (transitions.initialPresentationPlcsCompleted()) {
            return;
        }
        var profile = activeGameModule().getLevelInitProfile();
        profile.completeInitialPresentationPlcs();
        // Only an OMITTED presentation needs its player object passes replayed.
        // A presented card really dispatches them: the provider runs the ROM's
        // own pre-Level_MainLoop passes (S2: the s2.asm:5089 RunObjects plus
        // the 25 iterations of the s2.asm:5060-5066 leave loop) with player
        // physics live, so replaying them here would advance the animation and
        // the persistent last-loaded-DPLC byte a second time.
        if (transitions.isInitialPresentationOmitted()) {
            playableArtInitializer.replaySkippedPresentationPlayerAnimation(
                    profile.skippedPresentationPlayableFrames(),
                    profile.skippedPresentationPlayableFramesBeforeFirstVBlank());
        }
        transitions.markInitialPresentationPlcsCompleted();
    }

    /**
     * Resolves the {@link LevelData} for the current zone and act from the
     * {@code levels} map.
     * <p>
     * Used as a fallback when {@code LevelLoadContext.levelData} has not been
     * pre-seeded by the caller. Returns {@code null} if the levels map is
     * empty or the current zone/act is out of bounds.
     */
    private LevelDescriptor resolveLevelData() {
        if (levels.isEmpty() || currentZone < 0 || currentZone >= levels.size()) {
            return null;
        }
        List<LevelDescriptor> acts = levels.get(currentZone);
        if (acts == null || currentAct < 0 || currentAct >= acts.size()) {
            return null;
        }
        return acts.get(currentAct);
    }

    /**
     * Loads the current level with title card.
     * Use this for fresh level starts (zone/act changes).
     */
    @EngineOnly
    public void loadCurrentLevel() {
        loadCurrentLevel(true);
    }

    @EngineOnly
    public void restartCurrentLevelAfterDeath() {
        transitions.setLevelRoutineReentry(true);
        try {
            loadCurrentLevel(true, LevelLoadMode.FULL, true, false, false,
                    com.openggf.game.LevelLoadCause.FULL_DEATH_RELOAD, null);
        } finally {
            transitions.setLevelRoutineReentry(false);
        }
    }

    /**
     * Rebuilds placement at an already reconstructed race target. The same camera/placement
     * owners used by checkpoint load keep their current native boundaries and persistent banks.
     * Power-ups and their timers remain with the local player.
     */
    @EngineOnly
    public void reinitializeAfterRaceSwap() {
        RaceSwapPlacement.reinitialize(camera, objectManager, ringManager, spriteManager,
                this::reregisterPlayerDynamicObjects);
    }

    /** Full native checkpoint restore, omitting only the initial title-card presentation.
     * The caller owns life loss and the GAME OVER/TIME OVER decision before requesting reload.
     * Available to live execution and input-only replay; checkpoint time is restored by the load.
     */
    @EngineOnly
    public void restartCurrentLevelFromCheckpointAfterDeath() {
        restartCurrentLevelAfterDeath();
        skipPendingInitialTitleCardPresentation();
    }

    /**
     * A fast death restart ({@link com.openggf.game.session.GameplayRunPolicy.DeathRestart#FAST_FROM_START}):
     * the same full death reload as {@link #restartCurrentLevelAfterDeath()}, but from the act's
     * start with star-post progress cleared (as a hosted run's retry clears it), and its title
     * card's presentation omitted at the same boundary a headless load omits it. The reload
     * still decides whether a card exists, so a zone whose card belongs to a later cutscene
     * (S3K AIZ1's plane intro) keeps that card and its art admission for the cutscene.
     */
    @EngineOnly
    public void restartCurrentLevelFromStartAfterDeath() {
        checkpointCoordinator.restartFromStartAfterDeath(SessionManager.getCurrentGameplayMode());
    }

    /**
     * Loads the current level for death respawn (no title card).
     */
    @EngineOnly
    public void respawnPlayer() {
        loadCurrentLevel(false, LevelLoadMode.FULL, true, false, false,
                com.openggf.game.LevelLoadCause.FULL_DEATH_RELOAD, null);
    }

    /** Explicit full restart from configuration: clears checkpoint banking before assembly. */
    @EngineOnly
    public void restartCurrentLevelFromConfiguration() {
        checkpointCoordinator.clear();
        loadCurrentLevel(true, LevelLoadMode.FULL, true, false, false,
                com.openggf.game.LevelLoadCause.FULL_RESTART, null);
    }

    @EngineOnly
    public void loadCurrentLevel(LevelLoadMode loadMode, boolean showTitleCard) {
        // Backdrops and native stage returns also rebuild without a saved origin.
        // Carry the cause in the load context so a suspended assembly retains it.
        loadCurrentLevel(showTitleCard, loadMode, true, false, false,
                com.openggf.game.LevelLoadCause.STAGE_RETURN_FULL_ASSEMBLY, null);
    }

    /**
     * Loads the current level with optional title card.
     *
     * @param showTitleCard true to show title card on fresh starts, false for death
     *                      respawns
     */
    private void loadCurrentLevel(boolean showTitleCard) {
        loadCurrentLevel(showTitleCard, LevelLoadMode.FULL, true);
    }

    private void loadCurrentLevel(
            boolean showTitleCard, LevelLoadMode loadMode, boolean runtimeReload) {
        loadCurrentLevel(showTitleCard, loadMode, runtimeReload, false, false);
    }

    private void loadCurrentLevel(
            boolean showTitleCard, LevelLoadMode loadMode, boolean runtimeReload,
            boolean titleCardRequiredInHeadlessMode) {
        loadCurrentLevel(showTitleCard, loadMode, runtimeReload,
                titleCardRequiredInHeadlessMode, false);
    }

    void loadCurrentLevel(
            boolean showTitleCard, LevelLoadMode loadMode, boolean runtimeReload,
            boolean titleCardRequiredInHeadlessMode,
            boolean queueFreshLevelRuntimeArt) {
        loadCurrentLevel(showTitleCard, loadMode, runtimeReload, titleCardRequiredInHeadlessMode,
                queueFreshLevelRuntimeArt, transitions.isBonusStageReturn() || transitions.hasBigRingReturn()
                        ? com.openggf.game.LevelLoadCause.STAGE_RETURN_FULL_ASSEMBLY
                        : com.openggf.game.LevelLoadCause.FULL_LEVEL_ASSEMBLY, null);
    }

    void loadCurrentLevel(
            boolean showTitleCard, LevelLoadMode loadMode, boolean runtimeReload,
            boolean titleCardRequiredInHeadlessMode, boolean queueFreshLevelRuntimeArt,
            com.openggf.game.LevelLoadCause loadCause, Integer checkpointPost) {
        // A full load prepared during the fade stays for LoadLevelData, which
        // installs it only if the synchronous load would use the same inputs.
        preparedLoads.preparer.discardUnless(LevelLoadPreparer.Purpose.RELOAD);
        // BEGIN HCZ1_DIRECT_FF_OUTER_LOAD_BEGIN: profile success does not certify this later tail.
        boolean plcOuterLoadCompleted = false;
        // END HCZ1_DIRECT_FF_OUTER_LOAD_BEGIN
        try {
            // V_int_run_count is global work RAM, outside Dynamic_object_RAM.
            // A full death/results reload rebuilds ObjectManager just like the
            // seamless act-transition path, but must carry this clock across
            // the rebuild so slot-phased object gates (e.g. Batbrain) retain
            // their native timing.
            // A session's first object clock continues the power-on V_int_run_count
            // (VInt_Done, sonic3k.asm:558-559), which the Level load leaves intact.
            // A game whose stage load clears its V-int count starts each stage's clock from zero.
            // An unpublished world starts its own object clock. It cannot read
            // the outgoing camera's moving object manager on the worker.
            int inheritedVblaCounter = preparedLoads.assemblingHostedEntry()
                    || com.openggf.game.internal.StageLoadClearsStageRam.appliesTo(activeGameModule())
                    ? 0 : objectManager != null ? objectManager.getVblaCounter()
                    : com.openggf.game.session.EngineTiming.vIntRunCounter(engineServices).objectClockSeed();
            int inheritedVIntRunCounterPhaseOffset = objectManager != null
                    ? objectManager.getVIntRunCounterPhaseOffset()
                    : 0;
            transitions.setSpecialStageReturnLevelReloadRequested(false);
            transitions.setLevelInactiveForTransition(false);

            // ROM: SSEntryFlash_GoSS sets Respawn_table_keep before entering
            // the special stage, and the return path skips clearing
            // Object_respawn_table (skdisasm/sonic3k.asm:128500-128505,
            // 37457-37465). Reapply the captured table before InitObjectSystem
            // materializes the new level window. Last_star_post_hit is the
            // same gate used by Get_LevelSizeStart for Saved2_* restoration.
            if (transitions.hasBigRingReturn()
                    && transitions.isLastStarPostHitSet()
                    && transitions.getBigRingReturnRespawnState() != null) {
                checkpointCoordinator.queuePersistentRespawn(
                        transitions.getBigRingReturnRespawnState());
            }

            if (levels.isEmpty()) {
                // ROM is already loaded by Engine.initializeGame(), so
                // GameModuleRegistry has the correct module. Just bootstrap
                // the zone list for level data lookup.
                gameModule = GameServices.module();
                refreshZoneList();
            }
            LevelDescriptor levelData = levels.get(currentZone).get(currentAct);

            LevelLoadContext ctx = new LevelLoadContext();
            ctx.setLoadCause(loadMode == LevelLoadMode.PREVIEW_CAPTURE
                    ? com.openggf.game.LevelLoadCause.PREVIEW : loadCause);
            ctx.setShowTitleCard(showTitleCard);
            ctx.setTitleCardRequiredInHeadlessMode(titleCardRequiredInHeadlessMode);
            // A results return re-enters Level: too: loc_6310 queues terrain
            // only after the native title/Nemesis wait has finished.
            ctx.setQueueFreshLevelRuntimeArt(queueFreshLevelRuntimeArt
                    || transitions.isResultsReturnCardOwnedByCaller());
            ctx.setLevelData(levelData);
            ctx.setIncludePostLoadAssembly(true);
            ctx.setAssemblyKind(LevelAssemblyKind.FRESH_LEVEL_ASSEMBLY);
            checkpointCoordinator.snapshotForLoad(ctx, checkpointPost);

            resetCounterPlacementAfterCameraSnap = runtimeReload;
            long nativeLoadOrdinalBefore = nativeLoads.ordinal;
            loadLevel(levelData.levelIndex(), loadMode, ctx);
            if (nativeLoads.deferRuntimeCompletion(this, ctx, loadMode, loadCause)) return;
            if (loadMode != LevelLoadMode.PREVIEW_CAPTURE && !preparedLoads.assemblingHostedEntry()) {
                applyPersistedEditorEdits();
            }
            restoreCheckpointRuntimeState(ctx);

            if (objectManager != null && nativeLoads.ordinal == nativeLoadOrdinalBefore) {
                // A host whose load clears and sets its V-INT clock keeps the value its load left.
                if (!com.openggf.game.internal.LevelLoadSetsVIntCounter.forHost(gameModule)) {
                    objectManager.initVblaCounter(inheritedVblaCounter);
                }
                objectManager.initVIntRunCounterPhaseOffset(inheritedVIntRunCounterPhaseOffset);
            }

            LevelFrameRuntimeAccess.resetLevelFrameCounter(this, com.openggf.game.internal.LoadedLevelFrameCounter.forHost(gameModule));
            seamlessTransitionExecutor.resetFrameCounterBridge();
            if (!preparedLoads.assemblingHostedEntry()) activateScheduledPlaybackForLoadedLevel();
            // BEGIN HCZ1_DIRECT_FF_OUTER_LOAD_SUCCESS
            plcOuterLoadCompleted = true;
            // END HCZ1_DIRECT_FF_OUTER_LOAD_SUCCESS

        } catch (IOException e) {
            throw new RuntimeException(e);
        } finally {
            // BEGIN HCZ1_DIRECT_FF_OUTER_LOAD_FINISH: include persisted edits/checkpoint/playback and cleanup.
            boolean plcOuterCleanupCompleted = false;
            try {
                if (nativeLoads.pending == null) {
                    resetCounterPlacementAfterCameraSnap = false;
                    checkpointCoordinator.clearPendingPersistentRespawn();
                }
                plcOuterCleanupCompleted = true;
            } finally {
                if (nativeLoads.pending == null && (!plcOuterLoadCompleted || !plcOuterCleanupCompleted))
                    revokeNativePlcTargetAdmission();
            }
            // END HCZ1_DIRECT_FF_OUTER_LOAD_FINISH
        }
        // A budget refill belongs to the completed respawn, never the
        // rewindable death animation or an attempted/failed reload/cleanup.
        if (loadCause == com.openggf.game.LevelLoadCause.FULL_DEATH_RELOAD) {
            rewindBoundaryReporter.markBoundary(RewindBoundary.LIFE_LOSS_RESPAWN);
        }
    }

    /**
     * Completes a whole-run playback rebind at the common level-load seam.
     * Results objects can load the next level synchronously from inside their
     * own object tick, so this cannot live only in {@code GameLoop}'s fade
     * callbacks. Apply frame-0 input to the rebuilt player immediately: the
     * caller may continue into that player's first tick before the loop-top
     * playback bridge runs again.
     */
    void activateScheduledPlaybackForLoadedLevel() {
        PlaybackDebugManager playback = GameServices.playbackDebug();
        if (!com.openggf.TraceSessionLauncher.activateScheduledPlaybackForLoadedLevel(playback)) {
            return;
        }
        spriteManager.setPlaybackInputSuppressed(true);
    }

    void applyPersistedEditorEdits() {
        if (level == null || gameModule == null) {
            return;
        }
        if (editorSaveManager == null) {
            return;
        }
        MutableLevel mutableLevel = level instanceof MutableLevel existing
                ? existing
                : MutableLevel.snapshot(level);
        EditorSaveManager.ApplyResult result = editorSaveManager.tryApplyEdits(
                gameModule.getGameId(), gameModule.getObjectPlacementEncoding(),
                currentZone, currentAct, mutableLevel);
        if (result == EditorSaveManager.ApplyResult.APPLIED && mutableLevel != level) {
            setLevel(mutableLevel);
        }
    }

    public void nextAct() throws IOException {
        writeCurrentAct(currentAct + 1);
        if (currentAct >= levels.get(currentZone).size()) {
            writeCurrentAct(0);
        }
        writeApparentAct(currentAct);
        // Clear checkpoint when manually changing level
        checkpointCoordinator.clear();
        loadCurrentLevel();
    }

    /** The session's run policy; package-visible so unit tests can supply one without a session. */
    java.util.function.Supplier<com.openggf.game.session.GameplayRunPolicy> runPolicySource = GameplayRunRouting::currentPolicy;

    /** The policy of the run this level belongs to; {@code stock()} for the campaign. */
    public com.openggf.game.session.GameplayRunPolicy runPolicy() {
        return runPolicySource.get();
    }

    /** Where the current act's results lead: the one source for the advance and for the save before it. */
    ZoneProgressionPlan.ProgressionResult nextLevel() {
        return zoneProgressionPlan.next(activeProgressionTopology(), currentZone, currentAct);
    }

    /**
     * Advance to the next level in progression order.
     * Unlike nextAct() which wraps, this advances to next zone when acts are
     * exhausted.
     * Called by results screen after tally completes.
     * <p>
     * S1/S2 results-screen objects call this directly (bypassing the
     * request/consume transition queue GameLoop otherwise drives), so a run
     * whose {@link com.openggf.game.session.GameplayRunPolicy} returns to its
     * host is diverted here rather than at a GameLoop consume site: this queues
     * {@link LevelTransitionCoordinator#requestHostReturn()} and returns without
     * touching the zone/act counters or loading anything.
     */
    public void advanceToNextLevel() throws IOException {
        if (transitions.requestHostReturnIf(runPolicySource.get())) return;
        ZoneProgressionPlan.ProgressionResult next = nextLevel();
        if (next == ZoneProgressionPlan.Credits.INSTANCE) {
            // Preserve an out-of-range sentinel rather than wrapping to zone
            // zero, including when a terminal stock zone precedes appended mods.
            writeCurrentZone(activeProgressionTopology().zoneCount());
            writeCurrentAct(0);
            requestCreditsTransition();
            return;
        }
        ZoneProgressionPlan.Successor successor = (ZoneProgressionPlan.Successor) next;
        writeCurrentZone(successor.zone());
        writeCurrentAct(successor.act());
        writeApparentAct(currentAct);
        // Clear checkpoint when advancing
        checkpointCoordinator.clear();
        // Results sets Level_Inactive_flag after selecting Current_ZoneAndAct
        // (KiS2 s2.asm:loc_1429C), so Level_MainLoop re-enters Level: and its
        // locked title-card loop. Retain that owner in headless play too; the
        // generic host load omits it and starts the gameplay exit tail early.
        com.openggf.TraceSessionLauncher.runLevelAdvanceLoad(
                () -> loadCurrentLevel(true, LevelLoadMode.FULL, true, true));
    }

    /**
     * Advances zone/act counters without loading the level.
     * Used when entering special stage from big ring - the ROM advances
     * the level counters before entering the special stage (Got_NextLevel).
     */
    @EngineOnly
    public void advanceZoneActOnly() {
        ZoneProgressionPlan.ProgressionResult next = nextLevel();
        if (next == ZoneProgressionPlan.Credits.INSTANCE) {
            writeCurrentAct(0);
            writeCurrentZone(0);
        } else {
            ZoneProgressionPlan.Successor successor = (ZoneProgressionPlan.Successor) next;
            writeCurrentZone(successor.zone());
            writeCurrentAct(successor.act());
        }
        writeApparentAct(currentAct);
        checkpointCoordinator.clear();
        transitions.setSpecialStageReturnLevelReloadRequested(true);
    }

    public void loadZoneAndAct(int zone, int act) throws IOException {
        loadZoneAndAct(zone, act, LevelLoadMode.FULL);
    }

    public void loadZoneAndAct(int zone, int act, LevelLoadMode loadMode) throws IOException {
        loadZoneAndAct(zone, act, loadMode, false, false);
    }

    /** Loads a production fresh level while leaving presentation ownership to GameLoop. */
    @EngineOnly
    public void loadZoneAndActForFreshRuntime(int zone, int act) throws IOException {
        loadZoneAndAct(zone, act, LevelLoadMode.FULL, false, true);
    }

    /**
     * Loads a destination reached through a normal zone/act transition while
     * retaining the production title-card owner in headless mode.
     *
     * <p>Ordinary standalone headless level loads intentionally omit the
     * initial presentation. A whole-run handoff is different: the ROM has
     * loaded the destination and entered its blocking title-card loop, whose
     * hardware-timed art work is part of the destination lifecycle.
     */
    @EngineOnly
    public void loadZoneAndActWithTitleCard(int zone, int act) throws IOException {
        loadZoneAndAct(zone, act, LevelLoadMode.FULL, true, true);
    }

    /** Loads a fresh destination at its native pre-title-card player boundary. */
    @EngineOnly
    public void loadZoneAndActAtFreshTitleCardBoundary(int zone, int act)
            throws IOException {
        freshLevelTransitionBoundary.load(this, zone, act);
    }

    /** Engine-internal: see {@link FreshLevelBoundaryAccess#completeAtRelease}. */
    boolean completeFreshLevelTransitionBoundaryReportingInitialPass() {
        return freshLevelTransitionBoundary.completeReportingInitialPass(this);
    }

    /** Engine-internal: see {@link FreshLevelBoundaryAccess#beginAfterSetup}. */
    void beginFreshLevelTransitionBoundaryAfterSetup(
            short previousCameraX, short previousCameraY, int previousRings) {
        freshLevelTransitionBoundary.beginAfterSetup(
                this, previousCameraX, previousCameraY, previousRings);
    }

    /** Completes the destination-player assembly after its title-card loop. */
    @EngineOnly
    public void completeFreshLevelTransitionBoundary() {
        freshLevelTransitionBoundary.complete(this);
    }

    /** Publishes the destination player while retaining the setup boundary. */
    @EngineOnly
    public void publishFreshLevelTransitionInitialBoundary() {
        freshLevelTransitionBoundary.publishInitial(this);
    }

    /** Publishes the native camera handoff while playable slots remain held. */
    @EngineOnly
    public void completeFreshLevelTransitionCameraBoundary() {
        freshLevelTransitionBoundary.publishCamera(this);
    }

    @EngineOnly
    public boolean hasPendingFreshLevelTransitionBoundary() {
        return freshLevelTransitionBoundary.isPending();
    }

    private AbstractPlayableSprite mainPlayableSprite() {
        Sprite player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, resolveMainCharacterCode());
        return player instanceof AbstractPlayableSprite playable ? playable : null;
    }

    String transitionMainCharacterCode() { return resolveMainCharacterCode(); }

    private void loadZoneAndAct(
            int zone, int act, LevelLoadMode loadMode,
            boolean titleCardRequiredInHeadlessMode,
            boolean queueFreshLevelRuntimeArt) throws IOException {
        zoneLoadExecutor.execute(zone, act, loadMode,
                titleCardRequiredInHeadlessMode, queueFreshLevelRuntimeArt);
    }

    /**
     * Performs a ROM-aligned act transition: reloads layout + collision,
     * resets managers, applies offsets, and restores camera bounds.
     * <p>
     * This bypasses the profile system entirely because act transitions
     * are NOT level loads in the ROM — they are in-place data swaps
     * performed by level event background routines.
     * <p>
     * ROM reference: S3K zone BG event handlers (e.g. AIZ Act 2 transition
     * at sonic3k.asm). Pattern: set zone/act → Load_Level + LoadSolids →
     * Offset_ObjectsDuringTransition → clear managers → restore camera bounds.
     *
     * @param request the transition request with target zone/act, offsets, etc.
     * @throws IOException if level data loading fails
     */
    @EngineOnly
    public void executeActTransition(SeamlessLevelTransitionRequest request) throws IOException {
        seamlessTransitionExecutor.publishLevelFrameCompletion(actTransitionExecutor.execute(request));
    }

    /** Executes a driver-owned transition-only row without publishing level-frame effects. */
    void reloadActAtFrameBoundary(SeamlessLevelTransitionRequest request) throws IOException {
        actTransitionExecutor.execute(request);
    }

    /**
     * Consumes the marker set when an in-place act transition ran inside the
     * current level loop. The transition-owned oscillator dispatch replaces
     * this frame's ordinary loop-tail advance.
     */
    @EngineOnly
    public boolean consumeActTransitionExecutedDuringFrame() {
        return seamlessTransitionExecutor.consumeExecutedDuringFrame();
    }

    /**
     * Consumes the one-shot rewind boundary published by a completed in-place
     * act reload. Frame-top seamless transitions publish no level-frame marker;
     * their driver owns the transition-only boundary. Reloads executed inside the
     * level-event pass leave it for {@code GameLoop} to apply after recording
     * the rest of the logical frame.
     */
    @EngineOnly
    public boolean consumeActTransitionRewindBoundaryDuringFrame() {
        return seamlessTransitionExecutor.consumeRewindBoundaryDuringFrame();
    }

    @EngineOnly
    public boolean consumeActTransitionOscillationAdvancedDuringFrame() {
        return seamlessTransitionExecutor.consumeOscillationAdvancedDuringFrame();
    }

    /** @see LevelTransitionCoordinator#hasPendingLevelExit() */
    @EngineOnly
    public boolean hasPendingLevelExit() {
        return transitions.hasPendingLevelExit();
    }

    void restoreCameraBoundsForCurrentLevel(Camera cam) {
        Level currentLevel = getCurrentLevel();
        if (currentLevel == null) {
            return;
        }
        cam.setMinX((short) currentLevel.getMinX());
        cam.setMaxX((short) currentLevel.getMaxX());
        cam.setMinY((short) currentLevel.getMinY());
        cam.setMaxY((short) currentLevel.getMaxY());
        applyLevelVerticalWrap(currentLevel, cam);
    }

    void applyLevelVerticalWrap(Level currentLevel, Camera cam) {
        // Negative minY enables wrap. Unified collision uses the S1 $800 range.
        // Dual-path collision wraps at the foreground layout height, matching
        // the mask set by ScreenInit (e.g. loc_53648, sonic3k.asm:110114-110119).
        if (currentLevel.getMinY() < 0) {
            int wrapRange = isUnifiedCollisionModel()
                    ? Camera.VERTICAL_WRAP_RANGE
                    : cachedFgHeightPx;
            cam.setVerticalWrapEnabled(true, wrapRange);
        } else {
            cam.setVerticalWrapEnabled(false);
        }
        verticalWrapEnabled = com.openggf.game.internal.VerticalScrollWrapAtTop.apply(currentLevel, cam);
    }

    void applyPostTransitionCameraOverrides(SeamlessLevelTransitionRequest request, Camera cam) {
        if (request == null) {
            return;
        }
        Integer minX = request.postTransitionMinX();
        if (minX != null) {
            cam.setMinXCurrent((short) (int) minX);
        }
        Integer maxX = request.postTransitionMaxX();
        if (maxX != null) {
            cam.setMaxXCurrent((short) (int) maxX);
        }
        Integer minY = request.postTransitionMinY();
        if (minY != null) {
            cam.setMinYCurrent((short) (int) minY);
        }
        Integer maxY = request.postTransitionMaxY();
        if (maxY != null) {
            cam.setMaxYCurrent((short) (int) maxY);
        }
        Integer maxYTarget = request.postTransitionMaxYTarget();
        Integer minXTarget = request.postTransitionMinXTarget();
        if (minXTarget != null) {
            cam.setMinXTarget((short) (int) minXTarget);
        }
        Integer maxXTarget = request.postTransitionMaxXTarget();
        if (maxXTarget != null) {
            cam.setMaxXTarget((short) (int) maxXTarget);
        }
        Integer minYTarget = request.postTransitionMinYTarget();
        if (minYTarget != null) {
            cam.setMinYTarget((short) (int) minYTarget);
        }
        if (maxYTarget != null) {
            cam.setMaxYTarget((short) (int) maxYTarget);
        }
    }

    /**
     * Shifts persistent dynamic objects carried across a seamless reload by the
     * transition world delta, mirroring ROM {@code Offset_ObjectsDuringTransition}.
     * The delta matches the player offset (player/camera/object offsets are the
     * same world shift for every S3K seamless act transition).
     */
    void applySeamlessOffsets(SeamlessLevelTransitionRequest request, Camera cam) {
        if (request == null) {
            return;
        }
        if (cam.getFocusedSprite() instanceof AbstractPlayableSprite playable) {
            int newX = playable.getCentreX() + request.playerOffsetX();
            int newY = playable.getCentreY() + request.playerOffsetY();
            // ROM transition offset code adjusts the position words only
            // (for AIZ1->AIZ2: sub.w d0/d1 from x_pos/y_pos). The subpixel
            // words must survive the reload or fixed-point motion resumes from
            // the wrong fraction.
            playable.setCentreXPreserveSubpixel((short) newX);
            playable.setCentreYPreserveSubpixel((short) newY);
            // The level reload replaced the pattern buffer; force DPLC re-upload
            // so the player sprite is visible on the next draw.
            if (playable.getSpriteRenderer() != null) {
                playable.getSpriteRenderer().invalidateDplcCache();
            }
            // ROM Load_Level retains the fixed shield SST outside Dynamic_object_RAM.
            // Both exact-SST policies have already restored and reconciled that owner
            // in rebuildManagersForActTransition. Marking it unregistered here makes
            // the next player update insert the same identity twice (MHZ/HCZ handoff).
            // The non-exact policies still need lazy registration in the new manager;
            // exact carry has also invalidated the shield DPLC during reconciliation.
            if (playable.getInstaShieldObject() != null && !request.usesExactObjectSlots()) {
                playable.markInstaShieldForReregistration();
                playable.getInstaShieldObject().invalidateDplcCache();
            }
        }
        for (AbstractPlayableSprite sidekick : spriteManager.getSidekicks()) {
            int newX = sidekick.getCentreX() + request.playerOffsetX();
            int newY = sidekick.getCentreY() + request.playerOffsetY();
            sidekick.setCentreXPreserveSubpixel((short) newX);
            sidekick.setCentreYPreserveSubpixel((short) newY);
            if (sidekick.getSpriteRenderer() != null) {
                sidekick.getSpriteRenderer().invalidateDplcCache();
            }
        }
        // The transition owns both the live and copied camera words. Use the
        // explicit post-render path so ordinary setters keep publishing their
        // copies without applying this transition delta twice.
        cam.setXAfterRenderCopy((short) (cam.getX() + request.cameraOffsetX()));
        cam.setYAfterRenderCopy((short) (cam.getY() + request.cameraOffsetY()));
        cam.setXCopy((short) (cam.getXCopy() + request.cameraOffsetX()));
        cam.setYCopy((short) (cam.getYCopy() + request.cameraOffsetY()));
    }

    /**
     * Rebuilds object and ring managers with the new act's spawn data.
     * <p>
     * ROM behavior: {@code Load_Level} swaps the object/ring position index
     * pointers, then clears {@code Dynamic_object_RAM} and
     * {@code Ring_status_table}. Because our managers hold immutable spawn
     * lists from construction, a simple {@code reset()} only clears runtime
     * state without swapping in the new act's spawn sources. We must
     * reconstruct both managers so they reference {@code level.getObjects()}
     * and {@code level.getRings()} from the newly loaded act.
     */
    void rebuildManagersForActTransition(Camera cam, List<TransitionSstOccupant> persistentDynamicObjects) {
        rebuildManagersForActTransition(cam, persistentDynamicObjects, null, cam.getX());
    }

    void rebuildManagersForActTransition(Camera cam, List<TransitionSstOccupant> persistentDynamicObjects,
                                         SeamlessLevelTransitionRequest request, int cameraX) {
        com.openggf.level.objects.ObjectManagerInternalAccess.retireInitialDispatch(objectManager);
        lostRingSpawnCoordinator.reset();
        ObjectManager previousObjectManager = objectManager;
        // V_int_run_count is global work RAM, outside Dynamic_object_RAM, and
        // Load_Level does not clear it. The ObjectManager owns our live copy of
        // that clock, so carry it across the manager rebuild even though the
        // per-act object execution counter intentionally restarts.
        int inheritedVblaCounter = objectManager != null
                ? objectManager.getVblaCounter()
                : com.openggf.game.session.EngineTiming.vIntRunCounter(engineServices).objectClockSeed();
        int inheritedVIntRunCounterPhaseOffset = objectManager != null
                ? objectManager.getVIntRunCounterPhaseOffset()
                : 0;

        // Rebuild ObjectManager with the new act's object spawns
        objectManager = new ObjectManager(level.getObjects(),
                gameModule.createObjectRegistry(),
                gameModule.getPlaneSwitcherObjectId(),
                gameModule.getPlaneSwitcherConfig(),
                touchResponseTable,
                graphicsManager,
                camera,
                buildObjectServices(), previousObjectManager);
        objectManager.setRewindClassResolver(rewindClassResolver);
        com.openggf.level.objects.ObjectManagerInternalAccess.configureStoredLayoutOrder(
                objectManager, gameModule, level, currentZone);
        objectManager.inheritRingFloorCheckCounterPhase(ringFloorCheckCounterPhase);
        var modulePolicies = gameModule.getPolicies();
        GameRules gameRules = modulePolicies != null ? modulePolicies.rules() : null;
        if (gameRules != null
                && gameRules.collision() != null
                && gameRules.collision().collisionModel() == com.openggf.game.CollisionModel.UNIFIED) {
            objectManager.enableCounterBasedRespawn();
            com.openggf.level.objects.ObjectManagerInternalAccess.configureCounterSpawner(objectManager, gameModule);
        } else {
            objectManager.enableExecThenLoadPlacement();
            objectManager.enforceSlotLimit();
        }
        if (gameRules != null
                && gameRules.objectInteraction() != null
                && gameRules.objectInteraction().permanentRespawnTableLatch()) {
            objectManager.enablePermanentDestroyLatch();
        }
        collisionSystem.setObjectManager(objectManager);
        boolean exactSstCarry = request != null && request.usesExactObjectSlots();
        if (exactSstCarry) {
            objectManager.resetForSynchronousActTransition(cameraX);
        } else {
            objectManager.reset(cameraX);
        }
        objectManager.initVblaCounter(inheritedVblaCounter);
        objectManager.initVIntRunCounterPhaseOffset(inheritedVIntRunCounterPhaseOffset);
        if (previousObjectManager != null && persistentDynamicObjects != null) {
            List<ObjectInstance> carriedIdentities = new ArrayList<>(persistentDynamicObjects.size());
            for (TransitionSstOccupant occupant : persistentDynamicObjects) {
                carriedIdentities.add(occupant.identity());
            }
            com.openggf.level.objects.ObjectCallbackDispatch.inheritOwners(
                    objectManager, previousObjectManager, carriedIdentities);
            if (exactSstCarry) {
                // Reset installs the target act's fixed SST defaults. A retained
                // native occupant replaces that default, not a second live object
                // beside it (e.g. the persistent pollen / water-splash owners).
                // Remove defaults before importing the original rewind identities.
                for (ObjectInstance initialized : new ArrayList<>(objectManager.getActiveObjects())) {
                    if (initialized instanceof com.openggf.level.objects.AbstractObjectInstance fresh
                            && persistentDynamicObjects.stream().anyMatch(occupant ->
                                    occupant.identity() != initialized
                                            && occupant.originalSlot() >= 0
                                            && occupant.originalSlot() == fresh.getSlotIndex())) {
                        objectManager.removeDynamicObject(initialized);
                    }
                }
                objectManager.inheritTransitionObjectIdentities(previousObjectManager, carriedIdentities);
            }
        }

        // Rebuild RingManager with the new act's ring spawns
        RingManager previousRings = ringManager;
        RingSpriteSheet ringSpriteSheet = level.getRingSpriteSheet();
        ringManager = new RingManager(level.getRings(), ringSpriteSheet, this, touchResponseTable, audioManager);
        pendingTransitionRingInitialization = request != null
                && request.deferRingInitializationToLevelUpdate();
        if (!pendingTransitionRingInitialization) {
            ringManager.reset(cameraX);
        }
        com.openggf.level.rings.RingManagerInternalAccess.inheritAttractedRings(
                ringManager, previousRings, request);
        ringManager.ensurePatternsCached(graphicsManager, level.getPatternCount());
        com.openggf.level.rings.RingDrawInternalAccess.bindNativeSlots(ringManager);
        var gameplayMode = SessionManager.getCurrentGameplayMode();
        if (gameplayMode != null) {
            gameplayMode.registerRingAdapter(ringManager);
        }

        // Rebind every player to the replacement manager and keep its power-up
        // owners: Shield and Invincibility_stars are fixed Level_object_RAM slots
        // (sonic3k.constants.asm:325-328) that a Load_Level reload never clears
        // (e.g. MHZ1_BackgroundEvent, sonic3k.asm:112320-112338). Exact-SST
        // policies restore carried identities at their native slots below and
        // must not register those twice first; an owner the persistent-only
        // carry did not retain is registered here like the legacy policy does.
        java.util.Set<ObjectInstance> carriedOwners = exactSstCarry && persistentDynamicObjects != null
                ? persistentDynamicObjects.stream().map(TransitionSstOccupant::identity)
                        .collect(java.util.stream.Collectors.toCollection(
                                () -> java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>())))
                : java.util.Set.of();
        rebindPlayerDynamicObjects(cam.getFocusedSprite(), carriedOwners);
        for (AbstractPlayableSprite sidekick : spriteManager.getSidekicks()) {
            rebindPlayerDynamicObjects(sidekick, carriedOwners);
        }
        if (persistentDynamicObjects != null) {
            for (TransitionSstOccupant occupant : persistentDynamicObjects) {
                ObjectInstance object = occupant.identity();
                if (object != null && !com.openggf.level.objects.ObjectCallbackDispatch.call(
                        objectManager, object, object::isDestroyed)) {
                    if (exactSstCarry
                            && object instanceof com.openggf.level.objects.AbstractObjectInstance aoi) {
                        objectManager.addDynamicObjectAtSlot(object, occupant.originalSlot());
                    } else {
                        objectManager.addDynamicObject(object);
                    }
                }
            }
        }
        // Exact-SST policies must restore captured identities before the
        // persistent insta-shield reconciles with the replacement manager.
        if (exactSstCarry) {
            if (cam.getFocusedSprite() instanceof AbstractPlayableSprite playable) {
                playable.refreshPersistentInstaShieldRegistration();
            }
            spriteManager.getSidekicks().forEach(
                    AbstractPlayableSprite::refreshPersistentInstaShieldRegistration);
        }
    }

    private ObjectServices buildObjectServices() {
        var gameplayMode = SessionManager.getCurrentGameplayMode();
        if (gameplayMode != null && gameplayMode.getLevelManager() == this && engineServices != null) {
            return new DefaultObjectServices(gameplayMode, engineServices);
        }
        throw new IllegalStateException("LevelManager.buildObjectServices() requires the active GameplayModeContext");
    }

    private void reregisterPlayerDynamicObjects(Sprite sprite) {
        rebindPlayerDynamicObjects(sprite, java.util.Set.of());
    }

    private void rebindPlayerDynamicObjects(Sprite sprite, java.util.Set<ObjectInstance> carriedOwners) {
        if (!(sprite instanceof AbstractPlayableSprite playable)) {
            return;
        }
        // Re-inject spawner since ObjectManager was rebuilt
        playable.setPowerUpSpawner(new DefaultPowerUpSpawner(objectManager));
        PowerUpObject shield = playable.getShieldObject();
        if (shield != null && !shield.isDestroyed() && !carriedOwners.contains(shield)) {
            playable.getPowerUpSpawner().registerObject(shield);
        }
        PowerUpObject invincibility = playable.getInvincibilityObject();
        if (invincibility != null && !invincibility.isDestroyed() && !carriedOwners.contains(invincibility)) {
            playable.getPowerUpSpawner().registerObject(invincibility);
        }
    }

    void initLevelEventsForCurrentZoneAct() {
        LevelEventProvider levelEvents = activeGameModule().getLevelEventProvider();
        if (levelEvents != null) {
            levelEvents.initLevel(currentZone, currentAct);
        }
    }

    public void nextZone() throws IOException {
        writeCurrentZone(currentZone + 1);
        if (currentZone >= levels.size()) {
            writeCurrentZone(0);
        }
        writeCurrentAct(0);
        writeApparentAct(0);
        // Clear checkpoint when manually changing level
        checkpointCoordinator.clear();
        loadCurrentLevel();
    }

    @EngineOnly
    public void loadZone(int zone) throws IOException {
        writeCurrentZone(zone);
        writeCurrentAct(0);
        writeApparentAct(0);
        // Clear checkpoint when manually changing level
        checkpointCoordinator.clear();
        loadCurrentLevel();
    }

    public RespawnState getCheckpointState() {
        return checkpointCoordinator.state();
    }

    /** ROM results-title handoff clears Last_star_post_hit and bonus return state. */
    @EngineOnly
    public void clearCheckpointAndBonusReturnForActTitle() {
        checkpointCoordinator.clear();
        transitions.clearBonusStageReturn();
    }

    @EngineOnly
    public CheckpointState.RewindState captureCheckpointStateForRewind() {
        return checkpointCoordinator.captureRewindState();
    }

    @EngineOnly
    public void restoreCheckpointStateForRewind(CheckpointState.RewindState checkpointRewindState) {
        if (checkpointRewindState == null) {
            return;
        }
        checkpointCoordinator.restoreRewindState(checkpointRewindState);
    }

    @EngineOnly
    public boolean isTransitionRingInitializationPendingForRewind() {
        return pendingTransitionRingInitialization;
    }

    @EngineOnly
    public void restoreTransitionRingInitializationPendingForRewind(boolean pending) {
        pendingTransitionRingInitialization = pending;
    }

    // ==================== Transition Coordinator Delegation ====================
    // Thin wrappers that delegate to LevelTransitionCoordinator.
    /** Returns the transition coordinator. */
    @EngineOnly
    public LevelTransitionCoordinator getTransitions() { return transitions; }

    /** @see LevelTransitionCoordinator#requestSpecialStageFromCheckpoint() */
    @EngineOnly
    public void requestSpecialStageFromCheckpoint() {
        transitions.requestSpecialStageFromCheckpoint();
        GameServices.playbackDebug().onSpecialStageRequestRaised();
    }

    /** @see LevelTransitionCoordinator#requestSpecialStageEntry() */
    public void requestSpecialStageEntry() {
        transitions.requestSpecialStageEntry();
        GameServices.playbackDebug().onSpecialStageRequestRaised();
        endLevelDynamicArtComparisonSegmentAtRomModeChange();
    }

    /**
     * Ends the level's dynamic-art comparison window on the ROM iteration that
     * writes the special-stage game mode. {@code Obj79_Star} (s2.asm:44872-44880) writes
     * {@code GameModeID_SpecialStage} from inside {@code RunObjects}, and S3K's
     * {@code SSEntryFlash_GoSS} does the same from its object tick, so the rest
     * of that iteration -- {@code BuildSprites} and its DPLC queueing at
     * docs/s2disasm/s2.asm:5108-5110 -- already runs with the level's game mode
     * gone. The iteration itself still completes (the mode test that leaves
     * {@code Level_MainLoop} is at :5122-5125), which is why the engine keeps
     * running it; it simply is not a row of the level segment any more, exactly
     * as the run recorder finalizes the level segment on the first frame that
     * reads {@code $10} and writes no row for it. Production only: no expected
     * trace value crosses this seam.
     */
    private void endLevelDynamicArtComparisonSegmentAtRomModeChange() {
        GameplayModeContext gameplayMode = SessionManager.getCurrentGameplayMode();
        if (gameplayMode != null) {
            gameplayMode.endDynamicArtComparisonSegmentAtRomModeChange();
        }
    }

    @EngineOnly
    public void advanceToSpecialStageEntryRoutine() {
        transitions.advanceToSpecialStageEntryRoutine();
        GameServices.playbackDebug().onSpecialStageRequestRaised();
    }

    public void requestSpecialStageEntry(com.openggf.game.SpecialStageEntryRequest request) {
        transitions.requestSpecialStageEntry(request);
        GameServices.playbackDebug().onSpecialStageRequestRaised();
    }

    /** @see LevelTransitionCoordinator#consumeSpecialStageRequest() */
    @EngineOnly
    public boolean consumeSpecialStageRequest() {
        return consumeSpecialStageEntryRequest() != null;
    }

    @EngineOnly
    public com.openggf.game.SpecialStageEntryRequest consumeSpecialStageEntryRequest() {
        com.openggf.game.SpecialStageEntryRequest request =
                transitions.consumeSpecialStageEntryRequest();
        if (request != null && transitions.consumeSpecialStageEntryLevelAdvance()) {
            // Got_NextLevel writes v_zone_act on the same frame that the armed
            // special-stage routine is consumed by GameLoop.
            advanceZoneActOnly();
        }
        return request;
    }

    /** @see LevelTransitionCoordinator#consumeSpecialStageReturnLevelReloadRequest() */
    @EngineOnly
    public boolean consumeSpecialStageReturnLevelReloadRequest() { return transitions.consumeSpecialStageReturnLevelReloadRequest(); }

    /** @see LevelTransitionCoordinator#setResultsReturnCardOwnedByCaller(boolean) */
    @EngineOnly
    public void setResultsReturnCardOwnedByCaller(boolean owned) {
        transitions.setResultsReturnCardOwnedByCaller(owned);
    }

    /** @see LevelTransitionCoordinator#requestBonusStageEntry(BonusStageType) */
    public void requestBonusStageEntry(BonusStageType type) { transitions.requestBonusStageEntry(type); }

    /** @see LevelTransitionCoordinator#consumeBonusStageRequest() */
    @EngineOnly
    public BonusStageType consumeBonusStageRequest() { return transitions.consumeBonusStageRequest(); }

    /** @see LevelTransitionCoordinator#saveBigRingReturn(BigRingReturnState) */
    @EngineOnly
    public void saveBigRingReturn(BigRingReturnState state) {
        if (state == null) {
            transitions.saveBigRingReturn(null, null);
            return;
        }

        AbstractPlayableSprite playable = mainPlayableSprite();
        ShieldType savedShield = captureSpecialStageReturnShield(playable);
        if (state.savedShieldType() == null) {
            state = state.withSavedShieldType(savedShield);
        }
        PersistentRespawnState respawnState = objectManager != null
                ? objectManager.capturePersistentRespawn()
                : null;
        transitions.saveBigRingReturn(state, respawnState, ringManager);
    }

    /**
     * S3K's SpawnLevelMainSprites_SpawnPowerup consumes only the elemental
     * shield bits from Saved2_status_secondary. The ordinary BASIC shield bit
     * is intentionally excluded by the ROM mask.
     */
    private static ShieldType captureSpecialStageReturnShield(AbstractPlayableSprite playable) {
        if (playable == null || !playable.hasShield() || playable.getShieldType() == null) {
            return null;
        }
        ShieldType shieldType = playable.getShieldType();
        return switch (shieldType) {
            case FIRE, LIGHTNING, BUBBLE -> shieldType;
            case BASIC -> null;
        };
    }

    /** @see LevelTransitionCoordinator#clearLastStarPostHit() */
    @EngineOnly
    public void clearLastStarPostHit() { transitions.clearLastStarPostHit(); }

    /** @see LevelTransitionCoordinator#setLastStarPostHit() */
    @EngineOnly
    public void setLastStarPostHit() { transitions.setLastStarPostHit(); }

    /** @see LevelTransitionCoordinator#hasBigRingReturn() */
    @EngineOnly
    public boolean hasBigRingReturn() { return transitions.hasBigRingReturn(); }

    /** @see LevelTransitionCoordinator#getBigRingReturn() */
    @EngineOnly
    public BigRingReturnState getBigRingReturn() { return transitions.getBigRingReturn(); }

    /** @see LevelTransitionCoordinator#clearBigRingReturn() */
    @EngineOnly
    public void clearBigRingReturn() { transitions.clearBigRingReturn(); }

    @EngineOnly
    public java.util.OptionalInt sanctuaryReentryStage() {
        return transitions.sanctuaryReentryStage();
    }

    @EngineOnly
    public java.util.Optional<SanctuaryReturnContext> sanctuaryReturnContext() {
        return transitions.sanctuaryReturnContext();
    }

    @EngineOnly
    public void markSanctuaryReentry(int stageIndex) {
        transitions.markSanctuaryReentry(stageIndex);
    }

    @EngineOnly
    public void markSanctuaryReentry(int stageIndex, boolean succeeded) {
        transitions.markSanctuaryReentry(stageIndex, succeeded);
    }

    @EngineOnly
    public boolean requestSanctuaryExit() {
        return transitions.requestSanctuaryExit();
    }

    @EngineOnly
    public boolean isSanctuaryOriginRestorePending(int zone, int act) {
        return transitions.isSanctuaryOriginRestorePending(zone, act);
    }

    @EngineOnly
    public void completeSanctuaryOriginRestore() {
        transitions.completeSanctuaryOriginRestore();
    }

    /** @see LevelTransitionCoordinator#setBonusStageReturnCheckpointIndex(int) */
    @EngineOnly
    public void setBonusStageReturnCheckpointIndex(int idx) { transitions.setBonusStageReturnCheckpointIndex(idx); }

    /** @see LevelTransitionCoordinator#isBonusStageReturn() */
    @EngineOnly
    public boolean isBonusStageReturn() { return transitions.isBonusStageReturn(); }

    /** @see LevelTransitionCoordinator#getBonusStageReturnCheckpointIndex() */
    @EngineOnly
    public int getBonusStageReturnCheckpointIndex() { return transitions.getBonusStageReturnCheckpointIndex(); }

    /** @see LevelTransitionCoordinator#clearBonusStageReturn() */
    @EngineOnly
    public void clearBonusStageReturn() { transitions.clearBonusStageReturn(); }

    /** @see LevelTransitionCoordinator#requestTitleCard(int, int) */
    @EngineOnly
    public void requestTitleCard(int zone, int act) { transitions.requestTitleCard(zone, act); }

    /** @see LevelTransitionCoordinator#requestInLevelTitleCard(int, int) */
    @EngineOnly
    public void requestInLevelTitleCard(int zone, int act) { transitions.requestInLevelTitleCard(zone, act); }

    @EngineOnly
    public void requestInLevelTitleCard(int zone, int act, boolean resetLevelGamestateAtDisplay) {
        transitions.requestInLevelTitleCard(zone, act, resetLevelGamestateAtDisplay);
    }

    @EngineOnly
    public void requestInLevelTitleCard(int zone, int act, boolean resetLevelGamestateAtDisplay,
                                        int resetAdditionalDispatches) {
        transitions.requestInLevelTitleCard(
                zone, act, resetLevelGamestateAtDisplay, resetAdditionalDispatches);
    }

    @EngineOnly
    public void requestInLevelTitleCard(int zone, int act, boolean resetLevelGamestateAtDisplay,
                                        int resetAdditionalDispatches, boolean lockPlayerControl) {
        transitions.requestInLevelTitleCard(zone, act, resetLevelGamestateAtDisplay,
                resetAdditionalDispatches, lockPlayerControl);
    }

    @EngineOnly
    public void requestInLevelTitleCard(int zone, int act, boolean resetLevelGamestateAtDisplay,
                                        int resetAdditionalDispatches, boolean lockPlayerControl,
                                        int exitAdditionalDispatches) {
        transitions.requestInLevelTitleCard(zone, act, resetLevelGamestateAtDisplay,
                resetAdditionalDispatches, lockPlayerControl, exitAdditionalDispatches);
    }

    @EngineOnly
    public void requestInLevelTitleCard(int zone, int act, boolean resetLevelGamestateAtDisplay,
                                        int resetAdditionalDispatches,
                                        int resetPhaseOneDispatchOverlap,
                                        boolean lockPlayerControl,
                                        int exitAdditionalDispatches) {
        transitions.requestInLevelTitleCard(zone, act, resetLevelGamestateAtDisplay,
                resetAdditionalDispatches, resetPhaseOneDispatchOverlap,
                lockPlayerControl, exitAdditionalDispatches);
    }

    @EngineOnly
    public void requestInLevelTitleCard(int zone, int act, boolean resetLevelGamestateAtDisplay,
                                        int resetAdditionalDispatches,
                                        int resetPhaseOneDispatchOverlap,
                                        boolean lockPlayerControl,
                                        int exitAdditionalDispatches,
                                        int exitPhaseOneDispatchOverlap) {
        transitions.requestInLevelTitleCard(zone, act, resetLevelGamestateAtDisplay,
                resetAdditionalDispatches, resetPhaseOneDispatchOverlap,
                lockPlayerControl, exitAdditionalDispatches,
                exitPhaseOneDispatchOverlap);
    }

    /** @see LevelTransitionCoordinator#isTitleCardRequested() */
    public boolean isTitleCardRequested() { return transitions.isTitleCardRequested(); }

    /**
     * @return true if vertical wrapping is active (ROM: LZ3/SBZ2 loop sections)
     */
    @EngineOnly
    public boolean isVerticalWrapEnabled() {
        return verticalWrapEnabled;
    }

    /** @see LevelTransitionCoordinator#consumeTitleCardRequest() */
    @EngineOnly
    public boolean consumeTitleCardRequest() { return transitions.consumeTitleCardRequest(); }

    /** @see LevelTransitionCoordinator#consumeInLevelTitleCardRequest() */
    @EngineOnly
    public boolean consumeInLevelTitleCardRequest() { return transitions.consumeInLevelTitleCardRequest(); }

    @EngineOnly
    public boolean consumeInLevelTitleCardLevelGamestateResetRequest() {
        return transitions.consumeInLevelTitleCardLevelGamestateResetRequest();
    }

    @EngineOnly
    public boolean hasPendingInLevelTitleCardHeldCounterDispatch() {
        return transitions.hasPendingInLevelTitleCardHeldCounterDispatch();
    }

    @EngineOnly
    public int consumeInLevelTitleCardResetAdditionalDispatches() {
        return transitions.consumeInLevelTitleCardResetAdditionalDispatches();
    }

    @EngineOnly
    public int consumeInLevelTitleCardResetPhaseOneDispatchOverlap() {
        return transitions.consumeInLevelTitleCardResetPhaseOneDispatchOverlap();
    }

    @EngineOnly
    public boolean consumeInLevelTitleCardPlayerControlLockRequest() {
        return transitions.consumeInLevelTitleCardPlayerControlLockRequest();
    }

    @EngineOnly
    public int consumeInLevelTitleCardExitAdditionalDispatches() {
        return transitions.consumeInLevelTitleCardExitAdditionalDispatches();
    }

    @EngineOnly
    public int consumeInLevelTitleCardExitPhaseOneDispatchOverlap() {
        return transitions.consumeInLevelTitleCardExitPhaseOneDispatchOverlap();
    }

    /** @see LevelTransitionCoordinator#getTitleCardZone() */
    @EngineOnly
    public int getTitleCardZone() { return transitions.getTitleCardZone(); }

    /** @see LevelTransitionCoordinator#getTitleCardAct() */
    @EngineOnly
    public int getTitleCardAct() { return transitions.getTitleCardAct(); }

    /** @see LevelTransitionCoordinator#getInLevelTitleCardZone() */
    @EngineOnly
    public int getInLevelTitleCardZone() { return transitions.getInLevelTitleCardZone(); }

    /** @see LevelTransitionCoordinator#getInLevelTitleCardAct() */
    @EngineOnly
    public int getInLevelTitleCardAct() { return transitions.getInLevelTitleCardAct(); }

    /**
     * Resets gameplay-owned mutable state without clearing the durable
     * {@link com.openggf.game.session.WorldSession} level and zone metadata.
     */
    @EngineOnly
    public void resetGameplayState() {
        runway.resetForMissingSnapshot();
        com.openggf.level.objects.ObjectManagerInternalAccess.retireInitialDispatch(objectManager);
        discardPreparedLevelLoad();
        discardInitialProcessSpritesLifecycle();
        lostRingSpawnCoordinator.reset();
        LevelFrameRuntimeAccess.unregisterLevelRewind();
        level = null;
        game = null;
        gameModule = null;
        objectManager = null;
        checkpointCoordinator.clearPendingPersistentRespawn();
        ringManager = null;
        pendingTransitionRingInitialization = false;
        zoneFeatureProvider = null;
        levelRenderer.resetState();
        objectRenderManager = null;
        if (hudRenderManager != null) {
            HudProfileAccess.install(hudRenderManager, HudProfile.stock());
        }
        hudRenderManager = null;
        activeHudProfile = HudProfile.stock();
        activeModZoneRuntimeContribution = null;
        activeModZoneRuntimeProfile = null;
        contributedZoneRuntime.clear();
        activeCustomZonePaletteBridge = null;
        LevelAnimationInternalAccess.clearAnimatedOwners(this);
        checkpointCoordinator.resetState();
        levelGamestate = null;
        if (tilemapManager != null) {
            tilemapManager.resetState();
        }
        tilemapManager = null;
        currentZone = 0;
        currentAct = 0;
        apparentAct = 0;
        LevelFrameRuntimeAccess.resetLevelFrameCounter(this, 0);
        seamlessTransitionExecutor.resetFrameCounterBridge();
        seamlessTransitionExecutor.resetFrameMarkers();
        transitions.resetState();
        verticalWrapEnabled = false;
        touchResponseTable = null;
        useShaderBackground = true;
        cacheLevelDimensions();
        levels.clear();
        activeModZoneRuntimeProfile = null;
        contributedZoneRuntime.clear();
    }

    /**
     * Resets mutable state without destroying the singleton instance.
     * Replaces the reflection-based tearDown hacks in test classes.
     */
    @EngineOnly
    public void resetState() {
        resetGameplayState();
        writeCurrentLevel(null);
        writeCurrentZone(0);
        writeCurrentAct(0);
        writeApparentAct(0);
    }

    /**
     * Reset the frame counter to 0.
     * Used for deterministic visual regression testing to ensure animations
     * are in a consistent state between reference generation and test runs.
     */
    @EngineOnly
    public void resetFrameCounter() {
        LevelFrameRuntimeAccess.resetLevelFrameCounter(this, 0);
        seamlessTransitionExecutor.resetFrameCounterBridge();
        seamlessTransitionExecutor.resetFrameMarkers();
    }

    @EngineOnly
    public void setClearColor() {
        if (level == null) {
            glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
            return;
        }
        Palette.Color backdrop = resolveLevelBackdropColor();
        com.openggf.level.PaletteDisplayColor.glClear(backdrop, graphicsManager);
    }

    /**
     * The backdrop colour as CRAM presents it: line 2 colour 0 ({@code $8720}),
     * which a palette fade covering that line (S1 PalFadeIn_Alt on lines 1-3)
     * fades with the planes. Both the clear colour and the parallax shader's
     * transparent-pixel fill read this, so the fade is applied here once.
     */
    Palette.Color resolveLevelBackdropColor() {
        if (level == null) {
            return BLACK_BACKDROP;
        }
        if (isForceBlackBackdrop()) {
            return BLACK_BACKDROP;
        }
        Palette.Color backdrop = level.getBackdropColor();
        if (graphicsManager == null) {
            return backdrop;
        }
        // The backdrop is CRAM colour 0 of its line: use the fade CRAM displays, which trails
        // the requested fade by one V-int publication while palette uploads are latched.
        PaletteFadePresentation fade = com.openggf.graphics.PaletteUploadPresentation.displayedFade(graphicsManager);
        if (!fade.affects(level.getBackdropPaletteLine())) {
            return backdrop;
        }
        int rgb = fade.fadeRgb(
                Byte.toUnsignedInt(backdrop.r),
                Byte.toUnsignedInt(backdrop.g),
                Byte.toUnsignedInt(backdrop.b));
        fadedBackdrop.r = (byte) (rgb >>> 16);
        fadedBackdrop.g = (byte) (rgb >>> 8);
        fadedBackdrop.b = (byte) rgb;
        return fadedBackdrop;
    }

    private boolean isForceBlackBackdrop() {
        ZoneFeatureProvider zfp = zoneFeatureProvider;
        return zfp != null && zfp.isForceBlackBackdrop();
    }

    /**
     * Reloads the current level's palettes into the graphics manager.
     * Call this after returning from special stage to restore level colors.
     */
    @EngineOnly
    public void reloadLevelPalettes() {
        if (level == null) {
            LOGGER.warning("Cannot reload palettes: no level loaded");
            return;
        }

        int paletteCount = level.getPaletteCount();
        for (int i = 0; i < paletteCount; i++) {
            Palette palette = level.getPalette(i);
            if (palette != null) {
                graphicsManager.cachePaletteTexture(palette, i);
            }
        }
        LOGGER.fine("Reloaded " + paletteCount + " level palettes");
    }

    // ==================== Transition Request Delegation ====================
    // These delegate to LevelTransitionCoordinator so external callers keep working.

    /** @see LevelTransitionCoordinator#requestRespawn() */
    public void requestRespawn() { transitions.requestRespawn(); }

    /** @see LevelTransitionCoordinator#consumeRespawnRequest() */
    @EngineOnly
    public boolean consumeRespawnRequest() { return transitions.consumeRespawnRequest(); }

    @EngineOnly
    public boolean isRespawnRequestedForRewind() { return transitions.isRespawnRequested(); }

    @EngineOnly
    public void restoreRespawnRequestedForRewind(boolean respawnRequested) {
        transitions.restoreRespawnRequested(respawnRequested);
    }

    /** @see LevelTransitionCoordinator#requestNextAct() */
    @EngineOnly
    public void requestNextAct() { transitions.requestNextAct(); }

    /** @see LevelTransitionCoordinator#consumeNextActRequest() */
    @EngineOnly
    public boolean consumeNextActRequest() { return transitions.consumeNextActRequest(); }

    /** @see LevelTransitionCoordinator#requestNextZone() */
    @EngineOnly
    public void requestNextZone() { transitions.requestNextZone(); }

    /** @see LevelTransitionCoordinator#consumeNextZoneRequest() */
    @EngineOnly
    public boolean consumeNextZoneRequest() { return transitions.consumeNextZoneRequest(); }

    /** @see LevelTransitionCoordinator#requestZoneAndAct(int, int) */
    public void requestZoneAndAct(int zone, int act) { transitions.requestZoneAndAct(zone, act); }

    /** @see LevelTransitionCoordinator#requestZoneAndAct(int, int, boolean) */
    public void requestZoneAndAct(int zone, int act, boolean deactivateLevelNow) { transitions.requestZoneAndAct(zone, act, deactivateLevelNow); }

    /** @see LevelTransitionCoordinator#requestZoneAndAct(int, int, boolean, int) */
    public void requestZoneAndAct(int zone, int act, boolean deactivateLevelNow, int musicId) {
        transitions.requestZoneAndAct(zone, act, deactivateLevelNow, musicId);
    }

    /** @see LevelTransitionCoordinator#getRequestedMusicId() */
    @EngineOnly
    public int getRequestedMusicId() { return transitions.getRequestedMusicId(); }

    /** @see LevelTransitionCoordinator#requestSeamlessTransition(SeamlessLevelTransitionRequest) */
    @EngineOnly
    public void requestSeamlessTransition(SeamlessLevelTransitionRequest request) { transitions.requestSeamlessTransition(request); }

    /** @see LevelTransitionCoordinator#consumeSeamlessTransitionRequest() */
    @EngineOnly
    public SeamlessLevelTransitionRequest consumeSeamlessTransitionRequest() {
        var nativeRequest = transitions.consumeSeamlessTransitionRequest();
        return nativeRequest != null ? nativeRequest : runway.takeAdvance();
    }

    /**
     * Applies a seamless transition immediately.
     * <p>
     * Runs RELOAD types as driver-owned frame-boundary operations, bypassing
     * the profile system without publishing effects into the next level frame.
     */
    @EngineOnly
    public void applySeamlessTransition(SeamlessLevelTransitionRequest request) {
        seamlessTransitionExecutor.execute(request);
    }

    /** Executes a ScreenEvents-owned reload before that same frame's tail work. */
    @EngineOnly
    public void applySynchronousScreenEventTransition(SeamlessLevelTransitionRequest request) {
        seamlessTransitionExecutor.executeSynchronousScreenEvent(request);
    }

    /**
     * Returns whether the current call stack owns the exact synchronous
     * ScreenEvents reload. This is execution context, not persistent level
     * state, and is consumed only while replacement event handlers initialize.
     */
    @EngineOnly
    public boolean isApplyingSynchronousScreenEventTransition(
            int sourceZone, int sourceAct, int targetZone, int targetAct) {
        return transitions.isApplyingSynchronousScreenEventTransition(
                sourceZone, sourceAct, targetZone, targetAct);
    }

    @EngineOnly
    public void markSynchronousSeamlessTransitionBoundary() {
        rewindBoundaryReporter.markBoundary(RewindBoundary.SEAMLESS_LEVEL_TRANSITION);
    }

    @EngineOnly
    public boolean isSidekickRomVisibleReloadFrameCounterBridgeActive() {
        return seamlessTransitionExecutor.isFrameCounterBridgeActive();
    }

    void markSidekickRomVisibleReloadFrameCounterBridge() {
        seamlessTransitionExecutor.markFrameCounterBridge();
    }

    @EngineOnly
    public boolean isSidekickRomVisibleReloadResumeFrameCounterBridgeActive() {
        return currentAct != apparentAct || seamlessTransitionExecutor.isPostReloadFrameCounterBridgeStillVisible();
    }

    @EngineOnly
    public void clearSidekickRomVisibleReloadFrameCounterBridge() {
        seamlessTransitionExecutor.clearFrameCounterBridge();
    }

    void applySeamlessMutation(String mutationKey) {
        gameModule.applySeamlessMutation(this, mutationKey);
    }

    /** @see LevelTransitionCoordinator#consumeZoneActRequest() */
    @EngineOnly
    public boolean consumeZoneActRequest() { return transitions.consumeZoneActRequest(); }

    /** @see LevelTransitionCoordinator#getRequestedZone() */
    @EngineOnly
    public int getRequestedZone() { return transitions.getRequestedZone(); }

    /** @see LevelTransitionCoordinator#getRequestedAct() */
    @EngineOnly
    public int getRequestedAct() { return transitions.getRequestedAct(); }

    /** @see LevelTransitionCoordinator#isLevelInactiveForTransition() */
    public boolean isLevelInactiveForTransition() { return transitions.isLevelInactiveForTransition(); }

    /** @see LevelTransitionHostAccess#freezesHostIteration(LevelManager) */
    boolean isLevelInactiveBeforeObjectPass() { return transitions.isLevelInactiveBeforeObjectPass(); }

    /** @see LevelTransitionCoordinator#setLevelInactiveForTransition(boolean) */
    @EngineOnly
    public void setLevelInactiveForTransition(boolean inactive) {
        transitions.setLevelInactiveForTransition(inactive);
    }

    /** @see LevelTransitionCoordinator#requestCreditsTransition() */
    @EngineOnly
    public void requestCreditsTransition() { transitions.requestCreditsTransition(); }

    /** @see LevelTransitionCoordinator#consumeCreditsRequest() */
    @EngineOnly
    public boolean consumeCreditsRequest() { return transitions.consumeCreditsRequest(); }

    /** @see LevelTransitionCoordinator#requestHostReturn() */
    @EngineOnly
    public void requestHostReturn() { transitions.requestHostReturn(); }

    /** @see LevelTransitionCoordinator#consumeHostReturnRequest() */
    @EngineOnly
    public boolean consumeHostReturnRequest() { return transitions.consumeHostReturnRequest(); }
    /** Requests a return to the suspended scene, inert outside a scene-launched act. */
    public void requestActExit(com.openggf.game.ActExit reason, java.util.Map<String, String> state) {
        if (transitions.sceneActActive && transitions.sceneActExit == null)
            transitions.sceneActExit = new LevelSceneActAccess.Exit(reason, state);
    }

    public void requestGameOverExit(GameOverExit exit) { transitions.requestGameOverExit(exit); }

    @EngineOnly
    public GameOverExit consumeGameOverExitRequest() { return transitions.consumeGameOverExitRequest(); }

    @EngineOnly
    public GameOverExit getGameOverExitRequested() { return transitions.getGameOverExitRequested(); }

    /** @see LevelTransitionCoordinator#setForceHudSuppressed(boolean) */
    public void setForceHudSuppressed(boolean suppressed) { transitions.setForceHudSuppressed(suppressed); }

    @EngineOnly
    public void setBonusStageHudLayout(boolean enabled) {
        if (hudRenderManager != null) {
            hudRenderManager.setBonusStageHudLayout(enabled);
        }
    }

    /** @see LevelTransitionCoordinator#setSuppressNextMusicChange(boolean) */
    @EngineOnly
    public void setSuppressNextMusicChange(boolean suppress) { transitions.setSuppressNextMusicChange(suppress); }

    /** @see LevelTransitionCoordinator#isSuppressNextMusicChange() */
    @EngineOnly
    public boolean isSuppressNextMusicChange() { return transitions.isSuppressNextMusicChange(); }

    /**
     * Finds the offset from a reference position to the first pattern within a tile index range.
     * Scans the level chunks around the reference position looking for patterns that use
     * VRAM tile indices within the specified range.
     * <p>
     * This is used by CNZ slot machines to find where the slot display tiles are positioned
     * relative to the cage object, as this varies between CNZ1 (below) and CNZ2 (above).
     *
     * @param refX       Reference X position (world coordinates, typically cage center)
     * @param refY       Reference Y position (world coordinates, typically cage center)
     * @param minTileIdx Minimum VRAM tile index to search for (inclusive)
     * @param maxTileIdx Maximum VRAM tile index to search for (inclusive)
     * @param searchRadius Radius in pixels to search around the reference position
     * @return int[2] with {offsetX, offsetY} from ref to first matching pattern center,
     *         or null if no matching pattern found
     */
    @EngineOnly
    public int[] findPatternOffset(int refX, int refY, int minTileIdx, int maxTileIdx, int searchRadius) {
        return LevelPatternLocator.findPatternOffset(
                level, blockPixelSize, refX, refY, minTileIdx, maxTileIdx, searchRadius);
    }

    /**
     * Returns a {@link com.openggf.game.rewind.RewindSnapshottable} adapter for level state.
     * Captures block/chunk array references and map data; restores via copy-on-write.
     */
    @EngineOnly
    public RewindSnapshottable<LevelSnapshot> levelRewindSnapshottable() {
        return LevelRewindSnapshotAdapter.create(this);
    }

    LevelLostRingSpawnCoordinator createLostRingSpawnRewindAdapterInternal() {
        return lostRingSpawnCoordinator;
    }

    @EngineOnly
    public RewindSnapshottable<?> levelTransitionRewindSnapshottable() {
        return new LevelTransitionRewindAdapter(transitions, freshLevelTransitionBoundary, this);
    }

    /** Returns the rewind adapter for the history-dependent persistent Plane B nametable. */
    @EngineOnly
    public RewindSnapshottable<LevelTilemapSnapshot> levelTilemapRewindSnapshottable() {
        return new LevelTilemapRewindAdapter(tilemapManager);
    }
}
