package com.openggf.game.session;

import com.openggf.data.RomManager;
import com.openggf.game.GameModule;
import com.openggf.game.GameDataSource;
import com.openggf.game.PlayableCharacterRegistry;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.level.Level;
import com.openggf.game.GameServices;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.timing.LoadTimeSimulationMode;

import java.util.Objects;

@com.openggf.game.ModApi
public final class WorldSession {
    private final GameModule rootGameModule;
    private final GameModule gameModule;
    final com.openggf.game.resources.PlcLifecycleService worldPlcLifecycle;
    // Durable physical DATA survives context/editor rebuilds. Runtime composition
    // separately publishes its reserved rewind projection.
    final com.openggf.game.internal.NativePhysicalWorldData worldPhysicalData;
    private final SaveSessionContext saveSessionContext;
    private final GameDataSource dataSource;
    private final PlayableCharacterRegistry playableCharacterRegistry;
    private LoadTimeSimulationMode loadTimeSimulationMode;
    // Scene ownership survives encounter advances, which only retarget the run's zone and act.
    boolean ordinarySceneRun;
    boolean exclusiveLiveInput;
    // Set only by the original recording's launch owner. Constant across
    // level loads, death, rewind and gameplay context rebuilds in this world.
    boolean originalRecordingReplay;
    // OpenGGF movie capture and playback both restart into their own world.
    boolean userRecording;

    // Loaded-level metadata. Owned by WorldSession because the loaded zone/act
    // identity must survive editor mode swaps (per
    // docs/architecture/designs/2026-04-07-runtime-ownership-migration-design.md).
    // LevelManager mirrors these via write-through during level load; the
    // mirror exists for fast internal reads without touching session API.
    private int currentZone = 0;
    private int currentAct = 0;
    private int apparentAct = 0;
    // False while a title, menu or ending is shown over the zone that is still loaded; see PlayedZone.
    volatile boolean zonePlayed;
    /** The zone before {@link #currentZone}. */
    int zoneBefore;
    // The currently-loaded Level (full record: tilemap, blocks, palettes,
    // mutable layout). Lives on WorldSession because the loaded world data
    // must survive editor mode swaps. LevelManager mirrors this via
    // write-through during level load; new LevelManagers inherit it on
    // construction.
    private Level currentLevel;
    PatternWindowState patternWindowState = PatternWindowState.EMPTY;
    final com.openggf.game.mutators.HomingAttackRuntime homing =
            new com.openggf.game.mutators.HomingAttackRuntime(() -> {
                var policy = WorldSessionPolicyAccess.getService(this,
                        com.openggf.game.mutators.HomingAttackRuntime.Policy.class);
                return policy == null ? com.openggf.game.mutators.HomingAttackRuntime.Policy.STOCK : policy;
            });
    final com.openggf.game.mutators.BetaFlightRuntime betaFlight =
            new com.openggf.game.mutators.BetaFlightRuntime(() -> {
                var policy = WorldSessionPolicyAccess.getService(this,
                        com.openggf.game.mutators.BetaFlightRuntime.Policy.class);
                return policy == null ? com.openggf.game.mutators.BetaFlightRuntime.Policy.STOCK : policy;
            });
    final WorldSessionPolicyState policies;
    final WorldPolicyHistory policyHistory = new WorldPolicyHistory();

    public WorldSession(GameModule gameModule) {
        this(gameModule, null);
    }

    public WorldSession(GameModule gameModule, SaveSessionContext saveSessionContext) {
        this(gameModule, gameModule, saveSessionContext);
    }

    public WorldSession(GameModule rootGameModule, GameModule resolvedGameModule,
            SaveSessionContext saveSessionContext) {
        this(rootGameModule, resolvedGameModule,
                new MissingDataSource("legacy:" + rootGameModule.getIdentifier()),
                saveSessionContext);
    }

    public WorldSession(GameModule rootGameModule, GameModule resolvedGameModule,
            GameDataSource dataSource, SaveSessionContext saveSessionContext) {
        this.rootGameModule = Objects.requireNonNull(rootGameModule, "rootGameModule");
        this.gameModule = Objects.requireNonNull(resolvedGameModule, "resolvedGameModule");
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
        PlayableCharacterRegistry registry = resolvedGameModule.getPlayableCharacterRegistry();
        this.playableCharacterRegistry = registry == null
                ? PlayableCharacterRegistry.empty()
                : registry;
        this.saveSessionContext = saveSessionContext;
        var policyProvider = resolvedGameModule.getGameService(WorldSessionPolicyProvider.class);
        policies = policyProvider == null ? null : policyProvider.open(this);
        var nativeRoot = com.openggf.game.internal.NativeGameModuleLineage.root(rootGameModule);
        var plcFactory = nativeRoot == null ? null : nativeRoot.getGameService(WorldPlcLifecycleFactory.class);
        worldPlcLifecycle = plcFactory == null ? null
                : Objects.requireNonNull(plcFactory.open(this), "world PLC lifecycle");
        var dataFactory = nativeRoot == null ? null
                : nativeRoot.getGameService(com.openggf.game.internal.WorldRewindAdapterFactory.class);
        worldPhysicalData = dataFactory == null ? null
                : Objects.requireNonNull(dataFactory.open(java.lang.invoke.MethodHandles.lookup(), this),
                        "world native DATA owner");
    }

    /** A detached build inherits the run's resolved simulation policy, without consulting live configuration. */
    WorldSession(GameModule root, GameModule module, GameDataSource source, SaveSessionContext save,
                 LoadTimeSimulationMode timing) {
        this(root, module, source, save);
        loadTimeSimulationMode = Objects.requireNonNull(timing);
    }

    public GameModule rootGameModule() {
        return rootGameModule;
    }

    public GameModule resolvedGameModule() {
        return gameModule;
    }

    /**
     * Returns the active gameplay module owned by this world session.
     */
    public GameModule getGameModule() {
        return gameModule;
    }

    public GameDataSource getDataSource() { return dataSource; }

    /** Returns the one immutable registry view pinned when this session opened. */
    public PlayableCharacterRegistry getPlayableCharacterRegistry() {
        return playableCharacterRegistry;
    }

    /**
     * Returns the save session context associated with this world session,
     * or null if no save context was provided (e.g., non-save gameplay).
     */
    public SaveSessionContext getSaveSessionContext() {
        return saveSessionContext;
    }

    /**
     * Resolves normal-play load timing once for this world session. Editor
     * swaps and gameplay-context reconstruction therefore cannot silently
     * change timing because configuration was reloaded mid-session.
     */
    public synchronized LoadTimeSimulationMode loadTimeSimulationMode() {
        if (loadTimeSimulationMode == null) {
            loadTimeSimulationMode = LoadTimeSimulationMode.parse(
                    GameServices.configuration().getString(
                            SonicConfiguration.LOAD_TIME_SIMULATION));
        }
        return loadTimeSimulationMode;
    }

    public int getCurrentZone() {
        return currentZone;
    }

    public int getCurrentAct() {
        return currentAct;
    }

    public int getApparentAct() {
        return apparentAct;
    }

    public void setCurrentZone(int currentZone) {
        requireLifecycleCaller();
        zoneBefore = this.currentZone;
        this.currentZone = currentZone;
        zonePlayed = true;
    }

    public void setCurrentAct(int currentAct) {
        requireLifecycleCaller();
        this.currentAct = currentAct;
    }

    public void setApparentAct(int apparentAct) {
        requireLifecycleCaller();
        this.apparentAct = apparentAct;
    }

    /**
     * Returns the currently-loaded {@link Level}, or {@code null} if no level
     * has been loaded into this session yet.
     */
    public Level getCurrentLevel() {
        return currentLevel;
    }

    public void setCurrentLevel(Level currentLevel) {
        requireLifecycleCaller();
        this.currentLevel = currentLevel;
    }

    private static void requireLifecycleCaller() {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(WorldSession.class);
        if (caller.getClassLoader() != WorldSession.class.getClassLoader()) {
            throw new SecurityException("World metadata belongs to the engine level lifecycle");
        }
    }

    /**
     * Internal placeholder for legacy callers that have not reached the B1 boot seam yet.
     *
     * <p>Unlike the pinned {@link com.openggf.game.RomDataSource}, this placeholder does
     * <em>not</em> freeze ROM identity: it live-resolves the active {@link RomManager}
     * each time {@link #rom()} is queried. A world session is frequently opened before the
     * ROM is registered (tests wire {@code openGameplaySession} then {@code setRom}; the
     * boot path opens the session ahead of the ROM), so a frozen-empty snapshot here would
     * leave every ROM-backed load permanently blind to a ROM that arrives afterwards.
     */
    private record MissingDataSource(String identity) implements GameDataSource {
        private MissingDataSource {
            Objects.requireNonNull(identity, "identity");
            if (identity.isBlank()) throw new IllegalArgumentException("identity must not be blank");
        }

        @Override public java.util.Optional<com.openggf.data.Rom> rom() {
            RomManager roms = EngineServices.current().roms();
            if (roms == null) {
                return java.util.Optional.empty();
            }
            try {
                // getRom() lazily opens the configured stock ROM when one has not
                // been injected yet, matching the pre-abstraction call sites that
                // resolved via GameServices.rom().getRom() on every load.
                return java.util.Optional.ofNullable(roms.getRom());
            } catch (java.io.IOException missingRom) {
                // A configured-but-absent ROM surfaces as IOException; treat it as
                // "no ROM yet" rather than propagating, matching the pre-abstraction
                // RomManager.isConfiguredRomMissing swallow.
                return java.util.Optional.empty();
            }
        }

        @Override public java.io.InputStream openAsset(String normalizedPath) throws java.io.IOException {
            Objects.requireNonNull(normalizedPath, "normalizedPath");
            throw new java.io.IOException("Missing legacy data source does not expose named assets");
        }
    }

}
