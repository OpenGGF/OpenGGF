package com.openggf.game;

import com.openggf.audio.GameAudioProfile;
import com.openggf.game.Game;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.dataselect.DataSelectHostProfile;
import com.openggf.game.dataselect.DataSelectPresentationProvider;
import com.openggf.game.modzone.ModZoneAdapter;
import com.openggf.game.modzone.ModZoneLevelData;
import com.openggf.game.modzone.ModZoneRegistrationException;
import com.openggf.game.modzone.ModZoneRuntimeContribution;
import com.openggf.game.modzone.ModZoneRuntimeProfile;
import com.openggf.game.palette.CustomZonePaletteBridge;
import com.openggf.game.profiles.trace.TracePlaybackProfile;
import com.openggf.game.startup.DonatedDataSelectWarmupTask;
import com.openggf.level.LevelManager;
import com.openggf.level.InitialFixedSstDispatcher;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectPlacementEncoding;
import com.openggf.level.objects.PlaneSwitcherConfig;
import com.openggf.level.objects.TouchResponseTable;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SuperStateController;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.game.timing.HardwareTimingService;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.timing.LoadTimeProfile;
import com.openggf.game.timing.LoadTimeProfileFactory;
import com.openggf.game.timing.LoadTimeSimulationMode;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

@ModApi
public interface GameModule {
    /** Creates this game's session-owned runtime-art coordinator. */
    default RuntimeArtCoordinator createRuntimeArtCoordinator(
            com.openggf.game.timing.HardwareTimingService timing) {
        return RuntimeArtCoordinator.NONE;
    }

    ModZoneAdapter EMPTY_MOD_ZONE_ADAPTER = new ModZoneAdapter() {
        private ModZoneRegistrationException unsupported(String ownerModId) {
            return new ModZoneRegistrationException(ownerModId,
                    "Host game does not support additive mod zones");
        }

        @Override
        public void validate(String ownerModId, ModZoneLevelData level) {
            throw unsupported(ownerModId);
        }

        @Override
        public com.openggf.level.Level load(String ownerModId, ModZoneLevelData level) {
            throw unsupported(ownerModId);
        }

        @Override
        public ModZoneRuntimeProfile runtimeProfile(String ownerModId, ModZoneLevelData level) {
            throw unsupported(ownerModId);
        }

    };

    String getIdentifier();

    Game createGame(Rom rom);

    /** Creates the game from the active session capability; stock modules require a ROM. */
    default Game createGame(GameDataSource source) {
        return createGame(source.rom().orElseThrow(() ->
                new IllegalStateException("Game module requires a ROM data source")));
    }

    /**
     * Creates touch-response data from the session capability. The default is stock-only and
     * requires a ROM; standalone modules must override this method and decode bounded assets.
     */
    default TouchResponseTable createTouchResponseTable(GameDataSource source) throws java.io.IOException {
        return createTouchResponseTable(RomByteReader.fromRom(source.rom().orElseThrow(() ->
                new IllegalStateException("Game module requires a ROM data source"))));
    }

    /** One immutable character-registry view owned by this resolved module. */
    default PlayableCharacterRegistry getPlayableCharacterRegistry() {
        return StockPlayableCharacters.registry();
    }

    /** Whether this host can compose donor art, animation families and policies. */
    default boolean supportsCrossGameHost() { return true; }

    /** Native characters admitted by controlled stock gameplay runs; donors are validated separately. */
    default java.util.List<String> getStockRunCharacters() { return java.util.List.of(); }

    /** Returns the host-game capability for additive mod zones. */
    default ModZoneAdapter getModZoneAdapter() {
        return EMPTY_MOD_ZONE_ADAPTER;
    }

    /**
     * Host-owned stock deformation catalogue and authored water resources.
     * Returns a stable instance for the runtime scope. A different instance means the provider changed.
     */
    default com.openggf.game.modzone.ModLevelSettingsProvider getModLevelSettingsProvider() {
        return com.openggf.game.modzone.ModLevelSettingsProvider.UNSUPPORTED;
    }

    /** Returns destination-scoped policies contributed to this resolved module. */
    default GameplayPolicyProvider getGameplayPolicyProvider() {
        return GameplayPolicyProvider.EMPTY;
    }

    /** Creates any host-specific palette composition required by one additive zone. */
    default CustomZonePaletteBridge createCustomZonePaletteBridge(
            ModZoneRuntimeContribution contribution,
            com.openggf.level.Level level,
            ObjectArtProvider objectArtProvider) {
        return null;
    }

    /**
     * Number of complete simulation steps for one interactive presentation frame.
     * Normal play uses one. Faster custom games may alternate counts to express
     * fractional rates, owning that accumulator in a registered rewind adapter.
     * The host clamps the count to 1..32 and uses this only for unpaused forward
     * level play, never trace/movie-owned stepping, transitions or rewind.
     * Called once per eligible presentation frame; canonical step() stays one tick.
     */
    default int gameplayStepsPerFrame() { return 1; }

    /** Optional session-owned controller for turn-based modes with fully held course rows. */
    default com.openggf.game.mode.GameplayFrameController gameplayFrameController() { return null; }

    /**
     * Optional session-owned fresh-entry position, applied after the native dynamic start.
     * Checkpoints and special/bonus-stage return positions always retain their native authority.
     * An explicit full restart without a checkpoint qualifies. Death reloads, stage returns,
     * preview capture and snapshot restores do not call this hook.
     */
    default Optional<LevelStartPosition> freshLevelStartPosition(int zone, int act) {
        return Optional.empty();
    }

    /**
     * Requires an explicit no-save gameplay context. The session boundary supplies one for
     * a fresh launch with no context and rejects a slot-bound launch before replacing a world.
     * This policy does not modify the player's save files or default launch preferences.
     */
    default boolean requiresNoSaveSession() { return false; }

    /**
     * Continuous audio playback rate accompanying custom interactive pacing.
     * Unlike the alternating integer step budget, this stays steady at fractional
     * speeds. The host bounds it to 1..32, restores normal playback outside paced
     * level play, and leaves external trace/movie audio ownership intact.
     */
    default double gameplayAudioPlaybackRate() { return 1.0; }

    /**
     * Whether this presentation frame should blend the level picture across this
     * module's fractional {@link #gameplayStepsPerFrame()} budget. The host reads
     * it once, inside the frame, and only for unpaused forward level play that is
     * not rewinding. True asks for that render-only blend even when the saved
     * interpolation preference is off. It does not change the preference and does
     * not turn on above-rate smoothing or fractional Game Speed blending. False
     * leaves the preference in charge. Recordings and screenshots stay exact.
     * Default false.
     */
    default boolean requestsPresentationInterpolation() { return false; }

    /**
     * Hundredths ({@code 0..99}) of a native tick already budgeted past the whole
     * steps {@link #gameplayStepsPerFrame()} just returned. This value is the
     * blend phase. The host reads it once, immediately afterwards, and only while
     * {@link #requestsPresentationInterpolation()} is true. Any other value
     * declines the module phase. The player's saved interpolation preference
     * then decides the picture, including fractional Game Speed and above-rate
     * smoothing. Audio playback rate is not a phase.
     */
    default int presentationRemainderHundredths() { return 0; }

    /**
     * A rewind this game drives itself during live level play, or {@code null}. While
     * one is returned the host records rewind history even with live rewind switched
     * off, and runs the rewind whenever it asks. See
     * {@link com.openggf.game.rewind.ScriptedRewind}.
     */
    default com.openggf.game.rewind.ScriptedRewind scriptedRewind() { return null; }

    /**
     * Display aspect preset ({@code display.aspect} name such as {@code "WIDE_16_9"})
     * this module requires for its whole interactive session, or {@code null} to keep
     * the player's setting. The host applies it as a session override once the launch
     * resolves, before gameplay opens; returning to the master title restores the
     * player's aspect. Trace test mode still forces native 4:3, and deterministic
     * recording/trace launches ignore it. Unknown names fall back to native 4:3.
     */
    default String requiredDisplayAspect() { return null; }

    /**
     * Whether this module's acts must start without their scripted intros (Sonic 3 &amp; Knuckles'
     * act-start cutscenes; games without intros ignore it), for content that drives the act from
     * its first controllable row. The host pins the skip as a session override at launch, as
     * {@link #requiredDisplayAspect()}; returning to the master title restores the player's setting.
     */
    default boolean requiresSkippedActIntros() { return false; }

    /**
     * Whether this session hides the level select. When {@code true}, the host ignores
     * {@code LEVEL_SELECT_ON_STARTUP}, a title level-select exit starts a one-player game
     * instead, and the in-level level-select debug key does nothing.
     */
    default boolean suppressesLevelSelect() { return false; }

    /**
     * Returns session-owned game services whose mutable state participates in
     * a gameplay rewind. The composition root registers these adapters once
     * per {@link com.openggf.game.session.WorldSession}; games without such
     * services remain empty.
     */
    default List<RewindSnapshottable<?>> rewindAdapters() {
        return List.of();
    }

    /** Resolves a fresh session-owned normal-play load-time profile. */
    default LoadTimeProfile createLoadTimeProfile(
            LoadTimeSimulationMode mode,
            LoadTimeProfile profiled,
            Consumer<String> warningSink) {
        return LoadTimeProfileFactory.resolve(mode, profiled, warningSink);
    }

    default LoadTimeProfile createLoadTimeProfile(
            LoadTimeSimulationMode mode,
            Consumer<String> warningSink) {
        return createLoadTimeProfile(mode, LoadTimeProfile.IMMEDIATE, warningSink);
    }

    ObjectRegistry createObjectRegistry();

    /** Returns the lossless native object-placement encoder used by the editor. */
    ObjectPlacementEncoding getObjectPlacementEncoding();

    GameAudioProfile getAudioProfile();

    TouchResponseTable createTouchResponseTable(RomByteReader romReader);

    int getPlaneSwitcherObjectId();

    /**
     * Returns the object ID used for checkpoints/lampposts in this game.
     * Used by debug teleportation and respawn logic.
     *
     * @return the checkpoint object ID, or 0 if checkpoints are not implemented
     */
    default int getCheckpointObjectId() {
        return 0;
    }

    PlaneSwitcherConfig getPlaneSwitcherConfig();

    /**
     * Returns the level event provider for this game.
     * Level events handle dynamic camera boundary changes, boss arena setup,
     * and other zone-specific runtime behaviors.
     *
     * @return the level event provider, or null if the game has no dynamic level events
     */
    LevelEventProvider getLevelEventProvider();

    /**
     * Supplies the game-owned fixed-SST inventory for the initial native
     * Process_Sprites pass. Games without that setup lifecycle remain inert.
     */
    default InitialFixedSstDispatcher createInitialFixedSstDispatcher(
            SpriteManager sprites,
            ObjectManager objects,
            ZoneFeatureProvider zoneFeatures) {
        return epoch -> { };
    }

    /**
     * Creates a new respawn state instance for tracking checkpoint data.
     * Called when loading a new level to manage death/respawn behavior.
     *
     * @return a new RespawnState instance
     */
    RespawnState createRespawnState();

    /**
     * Creates a new level state instance for tracking transient level data.
     * Called when loading a new level to manage rings, time, etc.
     *
     * @return a new LevelState instance
     */
    LevelState createLevelState();

    /**
     * Applies game-owned campaign initialization after the shared title or
     * level-select new-game reset. Continue and ordinary level reloads do not
     * invoke this hook. The default preserves existing special-stage progress.
     */
    default void onNewGameFromTitle(GameStateManager gameState) {
    }

    /**
     * Returns the title card provider for this game.
     * Title cards display zone/act information when entering levels.
     *
     * @return the title card provider
     */
    default TitleCardProvider getTitleCardProvider() {
        return NoOpTitleCardProvider.INSTANCE;
    }

    /**
     * Whether the title card shows the act number for this zone/act. Games
     * that already omit it (single-act zones, Sonic 1's Final Zone) still do;
     * returning {@code false} also omits it for other acts. Honoured by the
     * Sonic 1 and Sonic 2 title cards.
     */
    default boolean showsTitleCardActNumber(int zoneIndex, int actIndex) {
        return true;
    }

    /**
     * Owner of the GAME OVER / TIME OVER card spawn for this game, or
     * {@code null} when the game has no such flow yet. See
     * {@link GameOverFlowProvider}.
     */
    default GameOverFlowProvider getGameOverFlowProvider() {
        return null;
    }

    /**
     * Returns the zone registry for this game.
     * The zone registry provides metadata about zones, acts, and levels.
     *
     * @return the zone registry
     */
    ZoneRegistry getZoneRegistry();

    /** Narrow level-music seam; stock modules retain their numeric registry mapping. */
    default MusicReference getLevelMusicReference(int zoneIndex, int actIndex) {
        return getZoneRegistry().getMusicReference(zoneIndex, actIndex);
    }

    /** Returns a prepared additive level override, or {@code null} for stock loading. */
    default com.openggf.level.Level loadLevelOverride(int levelIndex) throws java.io.IOException {
        return null;
    }

    /** Final decoded-level transformation, invoked once after native, prepared or override loading. */
    default com.openggf.level.Level transformDecodedLevel(com.openggf.level.Level source) {
        return source;
    }

    /** Supplies stock ring presentation for additive levels in this game. */
    default com.openggf.level.rings.RingSpriteSheet getAdditiveLevelRingSpriteSheet()
            throws java.io.IOException {
        return null;
    }

    /** Creates a native spring instance for the requested recipe on modules that support native springs. */
    default com.openggf.level.objects.ObjectInstance createNativeSpring(
            com.openggf.level.objects.ObjectSpawn spawn,
            String name,
            com.openggf.level.objects.mod.NativeSpringRecipe recipe) {
        throw new UnsupportedOperationException("Native springs are not supported by module " + getGameCode());
    }

    /** Returns an additive-zone background scroll override, or {@code null} for stock behavior. */
    default int[] getBackgroundScrollOverride(int levelIndex, int cameraX, int cameraY) {
        return null;
    }

    /**
     * Returns the special stage provider for this game.
     * Special stages award Chaos Emeralds when completed.
     *
     * @return the special stage provider
     */
    default SpecialStageProvider getSpecialStageProvider() {
        return NoOpSpecialStageProvider.INSTANCE;
    }

    /**
     * Returns the number of special stages used for stage index cycling.
     * Sonic 1 uses 6, Sonic 2 uses 7.
     *
     * @return special stage cycle count
     */
    default int getSpecialStageCycleCount() {
        return 7;
    }

    /**
     * Returns the RNG flavour used by this game's RandomNumber routine.
     * Sonic 1 and Sonic 2 share the S1/S2 variant; S3K overrides this.
     */
    default GameRng.Flavour rngFlavour() {
        return GameRng.Flavour.S1_S2;
    }

    /**
     * Returns the number of Chaos Emeralds required for "all emeralds".
     * Sonic 1 uses 6, Sonic 2/Sonic 3&K use 7.
     *
     * @return chaos emerald target count
     */
    default int getChaosEmeraldCount() {
        return 7;
    }

    /**
     * Returns the bonus stage provider for this game.
     * Bonus stages are accessed via checkpoints and award rings, shields, etc.
     *
     * @return the bonus stage provider
     */
    default BonusStageProvider getBonusStageProvider() {
        return NoOpBonusStageProvider.INSTANCE;
    }

    /**
     * Returns the scroll handler provider for this game.
     * Provides zone-specific parallax scroll handlers.
     * <p>
     * Returns a stable instance for the runtime scope. A different instance means the provider changed.
     *
     * @return the scroll handler provider, or null if using default scrolling
     */
    ScrollHandlerProvider getScrollHandlerProvider();

    /**
     * Returns the zone feature provider for this game.
     * Provides zone-specific mechanics like bumpers, water, etc.
     * <p>
     * Returns a stable instance for the runtime scope for live feature providers. A different
     * instance means the provider changed. A native loader may instead acquire new features
     * for separate load phases, as Sonic 3 &amp; Knuckles does for its title prefix and gameplay.
     *
     * @return the zone feature provider, or null if no zone features
     */
    ZoneFeatureProvider getZoneFeatureProvider();

    /**
     * Returns the water data provider for this game.
     * Provides zone-specific water heights, palettes, and dynamic handlers.
     * <p>
     * Returns a stable instance for the runtime scope. A different instance means the provider changed.
     *
     * @return the water data provider, or null if water not supported
     */
    default WaterDataProvider getWaterDataProvider() {
        return null;
    }

    /**
     * Returns the ROM offset provider for this game.
     * Provides type-safe access to game-specific ROM addresses.
     * <p>
     * Returns a stable instance for the runtime scope. A different instance means the provider changed.
     *
     * @return the ROM offset provider
     */
    default RomOffsetProvider getRomOffsetProvider() {
        return NoOpRomOffsetProvider.INSTANCE;
    }

    /**
     * Returns the debug mode provider for this game.
     * Provides game-specific debug modes and controls.
     *
     * @return the debug mode provider
     */
    default DebugModeProvider getDebugModeProvider() {
        return NoOpDebugModeProvider.INSTANCE;
    }

    /**
     * Returns the debug overlay provider for this game.
     * Provides game-specific debug overlay content.
     *
     * @return the debug overlay provider, or null if using default overlays
     */
    DebugOverlayProvider getDebugOverlayProvider();

    /**
     * Returns the zone art provider for this game.
     * Provides zone-specific art configurations for objects.
     * <p>
     * Returns a stable instance for the runtime scope. A different instance means the provider changed.
     *
     * @return the zone art provider
     */
    default ZoneArtProvider getZoneArtProvider() {
        return NoOpZoneArtProvider.INSTANCE;
    }

    /**
     * Returns the object art provider for this game.
     * Provides key-based access to object sprites, animations, and related data.
     * This abstracts away game-specific art loading to support multiple games.
     * <p>
     * Returns a stable instance for the runtime scope. A different instance means the provider changed.
     *
     * @return the object art provider, or null if this game has no object art
     */
    ObjectArtProvider getObjectArtProvider();

    /** Construct a fresh ROM-owned Continue screen for this session transition. */
    default ContinueScreenProvider createContinueScreenProvider() {
        return null;
    }

    /**
     * Returns the title screen provider for this game.
     * Provides the game-specific title screen with ROM-accurate
     * art, palettes, and scrolling.
     *
     * @return the title screen provider, or null if not implemented
     */
    default TitleScreenProvider getTitleScreenProvider() {
        return NoOpTitleScreenProvider.INSTANCE;
    }

    /**
     * Detached CPU-only preview art, separate from the live title screen.
     * Returns a stable instance for the runtime scope. A different instance means the provider changed.
     */
    default com.openggf.game.preview.TitlePreviewProvider getTitlePreviewProvider() {
        return com.openggf.game.preview.TitlePreviewProvider.NONE;
    }

    /**
     * Returns the data select provider for this game.
     * Provides the save file selection screen (S3K-style).
     *
     * @return the data select provider
     */
    default DataSelectProvider getDataSelectProvider() {
        return getDataSelectPresentationProvider();
    }

    /**
     * Returns the presentation provider used to render and update data select.
     * The default creates a fresh no-op presentation for callers to configure.
     */
    default DataSelectPresentationProvider getDataSelectPresentationProvider() {
        return new DataSelectPresentationProvider(ignored -> NoOpDataSelectProvider.INSTANCE, null);
    }

    /** Returns the host-owned data select profile for this game, if supported. */
    default DataSelectHostProfile getDataSelectHostProfile() {
        return null;
    }

    /**
     * Returns the save snapshot provider for this game.
     * Captures game-specific state into a map for save file serialization.
     * <p>
     * Returns a stable instance for the runtime scope. A different instance means the provider changed.
     *
     * @return the save snapshot provider
     */
    default com.openggf.game.save.SaveSnapshotProvider getSaveSnapshotProvider() {
        return DefaultModuleCallbacks.EMPTY_SAVE;
    }

    /**
     * Returns the level select provider for this game.
     * Provides the game-specific level select screen with ROM-accurate
     * menu layout, text, and navigation.
     *
     * @return the level select provider, or null if not implemented
     */
    default LevelSelectProvider getLevelSelectProvider() {
        return NoOpLevelSelectProvider.INSTANCE;
    }

    /**
     * Returns the physics provider for this game.
     * Provides per-character physics profiles and modifier rules (water/speed shoes).
     * <p>
     * Returns a stable instance for the runtime scope. A different instance means the provider changed.
     *
     * @return the physics provider
     */
    PhysicsProvider getPhysicsProvider();

    /**
     * Returns this game's immutable game-wide behavioural policies.
     *
     * <p>The module is the only owner: providers and runtime components never
     * supply policies. Implementations return a stable value with no session
     * state. Consumers read the narrow group they need, for example
     * {@code getPolicies().rules().ring()}. Patches built on
     * {@link com.openggf.game.patch.DelegatingGameModule} forward the base value
     * unless they ship a different rule.
     *
     * @return the module's policies, never {@code null}
     */
    com.openggf.game.rules.GamePolicies getPolicies();

    /**
     * Returns measured movie-replay timing facts for this game. Games opt in
     * only when their ROM lifecycle timing has been established from captures.
     */
    default TracePlaybackProfile getTracePlaybackProfile() {
        return TracePlaybackProfile.DISABLED;
    }

    /**
     * Creates a Super Sonic state controller for the given player sprite.
     * Returns null if this game does not support Super Sonic.
     *
     * @param player the player sprite
     * @return a new SuperStateController, or null
     */
    default SuperStateController createSuperStateController(
            AbstractPlayableSprite player) {
        return null;
    }

    /**
     * Called when a level is loaded to reset any game-specific object state.
     * Use this to clear static state in object classes that persists across
     * object load/unload cycles (e.g., sibling spawn tracking, timing sync).
     * <p>
     * Default implementation does nothing.
     */
    default void onLevelLoad() {
        // Default no-op
    }

    /**
     * Called before a gameplay session is fully torn down to clear
     * module-scoped static caches or other process-wide helper state.
     * Default implementation does nothing.
     */
    default void resetModuleScopedState() {
        // Default no-op
    }

    /**
     * Supplies the sidekick-carry trigger for this game module. Defaults to
     * {@code null} (no carry mechanic). Only Sonic 3 &amp; Knuckles overrides
     * this to port the Tails-carry-Sonic CNZ1 intro.
     *
     * @see com.openggf.sprites.playable.SidekickCarryTrigger
     */
    default com.openggf.sprites.playable.SidekickCarryTrigger getSidekickCarryTrigger() {
        return null;
    }

    /**
     * Applies game-specific plane switching logic for the given player sprite.
     * Called each frame from LevelManager.applyPlaneSwitchers(), after any
     * object-based plane switching (Sonic 2 style).
     *
     * <p>Sonic 1 uses this for loop-based plane switching (Sonic_Loops).
     * Default implementation does nothing (Sonic 2/3K use object-based switching).
     *
     * @param player the player sprite to apply plane switching to
     */
    default void applyPlaneSwitching(AbstractPlayableSprite player) {
        // Default no-op
    }

    /**
     * Returns whether the given zone/act/level combination represents a
     * "remapped zone" scenario where the physical level data comes from a
     * different zone than the logical zone.
     * <p>
     * Sonic 1 SBZ act 3 is loaded from LZ zone data, so feature systems
     * (water, palettes) need to be told the logical zone (SBZ) rather than
     * the physical level zone (LZ).
     *
     * @param logicalZone the zone the game considers the player to be in
     * @param act the act index
     * @param levelZoneIndex the zone index stored in the level data
     * @return effective zone index for feature lookups, or -1 if no remapping
     */
    default int getRemappedFeatureZone(int logicalZone, int act, int levelZoneIndex) {
        return -1;
    }

    /**
     * Returns the effective act for the remapped feature zone, or -1 if no remapping.
     *
     * @param logicalZone the zone the game considers the player to be in
     * @param act the act index
     * @param levelZoneIndex the zone index stored in the level data
     * @return effective act for feature lookups, or -1 if no remapping
     */
    default int getRemappedFeatureAct(int logicalZone, int act, int levelZoneIndex) {
        return -1;
    }

    /**
     * Returns the ROM's {@code v_act} for the current level, or -1 when the
     * logical act index already is it.
     * <p>
     * This is the ROM level identity, not the feature identity: it pairs with
     * {@link com.openggf.level.LevelManager#getRomZoneId()} to give the
     * ({@code v_zone}, {@code v_act}) word that ROM routines compare against.
     * Games whose logical zone/act numbering differs from the ROM's level table
     * override this; {@link #getRemappedFeatureAct} answers a different
     * question and must not be reused for it.
     *
     * @param logicalZone the zone the game considers the player to be in
     * @param act the logical act index
     * @param levelZoneIndex the zone index stored in the level data
     * @return the ROM act index, or -1 when it equals {@code act}
     */
    default int getRomAct(int logicalZone, int act, int levelZoneIndex) {
        return -1;
    }

    /**
     * Returns whether this game supports separate Tails tail art (Obj05 with
     * independent art/mapping/DPLC). S3K uses a completely separate set;
     * S2 reuses the main Tails art at a different VRAM base.
     *
     * @return true if Tails tail art is loaded from a separate source
     */
    default boolean hasSeparateTailsTailArt() {
        return false;
    }

    /**
     * Loads the separate Tails tail appendage art set (Obj05).
     * Only meaningful when {@link #hasSeparateTailsTailArt()} returns true.
     *
     * @return the tail art set, or {@link SpriteArtSet#EMPTY} if not available
     */
    default SpriteArtSet loadTailsTailArt() {
        return SpriteArtSet.EMPTY;
    }

    /**
     * Returns the VRAM base tile index for the Tails tail appendage (Obj05)
     * when the game reuses the main Tails body art at a different VRAM offset.
     * <p>
     * Only meaningful when {@link #hasSeparateTailsTailArt()} returns false
     * (i.e. S2-style shared art). S3K overrides to return -1 since it uses
     * completely separate art via {@link #loadTailsTailArt()}.
     *
     * @return the VRAM base tile index (e.g. 0x07B0 for S2), or -1 if not applicable
     */
    default int getTailsTailVramBase() {
        return -1;
    }

    /**
     * Creates the ending/credits provider for a new sequence. Each call may return fresh scene state.
     * Manages the full ending sequence: cutscene, credits text,
     * demo playback, and post-credits screens.
     *
     * @return the ending provider, or null if not implemented
     */
    default EndingProvider getEndingProvider() {
        return null;
    }

    /**
     * Returns whether invincibility stars use a trail-based animation pattern
     * (following behind the player) rather than orbital animation.
     *
     * @return true if invincibility stars use trail mode
     */
    default boolean hasTrailInvincibilityStars() {
        return false;
    }

    /**
     * Returns a factory that constructs the invincibility-stars power-up object
     * for the player. Games may override to return a game-specific subclass
     * (e.g. S3K returns {@code Sonic3kInvincibilityStarsObjectInstance}).
     *
     * <p>The default returns the game-agnostic
     * {@link com.openggf.level.objects.InvincibilityStarsObjectInstance} used
     * by S1/S2.
     *
     * @return a factory creating an {@link com.openggf.level.objects.AbstractObjectInstance}
     *         for the given player
     */
    default java.util.function.Function<PlayableEntity, com.openggf.level.objects.AbstractObjectInstance>
            getInvincibilityStarsFactory() {
        return DefaultModuleCallbacks.INVINCIBILITY_STARS;
    }

    /**
     * Returns a factory that constructs the shield power-up object for the
     * player and requested {@link ShieldType}. Games with elemental shields
     * (S3K) override this to map {@code FIRE}/{@code LIGHTNING}/{@code BUBBLE}
     * to their concrete object classes; the default builds the game-agnostic
     * {@link com.openggf.level.objects.ShieldObjectInstance} for every type.
     *
     * @return a factory creating the shield object for the given player and type
     */
    default java.util.function.BiFunction<AbstractPlayableSprite, ShieldType,
            com.openggf.level.objects.ShieldObjectInstance> getShieldFactory() {
        return DefaultModuleCallbacks.SHIELD;
    }

    /**
     * Returns a factory that constructs the persistent insta-shield object for
     * the player, or {@code null} when the game has no such object. The result
     * must implement {@link InstaShieldHandle}. Only games whose
     * {@code PlayerCapabilityRules.instaShieldEnabled()} is set are asked for
     * one, so the default returns {@code null}.
     *
     * @return a factory creating the insta-shield object, or {@code null}
     */
    default java.util.function.Function<AbstractPlayableSprite,
            com.openggf.level.objects.AbstractObjectInstance> getInstaShieldFactory() {
        return null;
    }

    /**
     * Returns a factory that constructs the water-entry splash as a level object
     * from {@code (playerX, waterY)}, or {@code null} when the game draws its
     * splash through the fixed dust object instead
     * ({@code PowerUpRules.waterSplashUsesFixedDustObject()}). Sonic 1 overrides
     * this with its LZ splash object (ROM object 0x08).
     *
     * @return a factory creating the splash object, or {@code null}
     */
    default java.util.function.BiFunction<Integer, Integer,
            com.openggf.level.objects.AbstractObjectInstance> getWaterSplashFactory() {
        return null;
    }

    /**
     * Returns whether this game natively supports a sidekick character (e.g., Tails).
     * Games without sidekick art/logic should return false.
     *
     * @return true if sidekick characters are supported
     */
    default boolean supportsSidekick() {
        return false;
    }

    /**
     * Returns whether sidekick characters should be suppressed in the given zone.
     * Some zones (e.g., S2 Sky Chase, Wing Fortress, Death Egg) have no sidekick
     * during gameplay.
     *
     * @param zoneId the current zone index
     * @return true if sidekicks should be hidden and inactive
     */
    default boolean isSidekickSuppressedForZone(int zoneId) {
        return false;
    }

    /** Returns the ROM-derived level initialization profile for this game. */
    default LevelInitProfile getLevelInitProfile() {
        return AbstractLevelInitProfile.EMPTY;
    }

    /**
     * Returns the donor capabilities for this game, describing which characters,
     * moves, and art assets it can supply when used as a sprite donor in
     * cross-game feature donation.
     *
     * <p>Returns {@code null} by default, meaning this game does not support
     * acting as a donor. Override in game modules that implement donation.</p>
     *
     * @return a {@link DonorCapabilities} instance, or {@code null} if not supported
     */
    default DonorCapabilities getDonorCapabilities() {
        return null;
    }

    /**
     * Returns the provider used when this module acts as a cross-game donor.
     *
     * <p>The provider owns construction of game-specific donor art loaders,
     * palettes, audio profiles, and super-state controllers so shared donation
     * orchestration does not name concrete Sonic implementation classes.</p>
     *
     * @return a donor provider, or {@code null} if this module cannot donate
     * cross-game features
     */
    default CrossGameDonorProvider getCrossGameDonorProvider() {
        return null;
    }

    /**
     * Applies a seamless mutation to the given level manager using the provided key.
     * Called when a seamless zone transition requires applying level data mutations.
     *
     * <p>Default implementation is a no-op for games without seamless mutations.
     *
     * @param levelManager the level manager to apply the mutation to
     * @param mutationKey  the key identifying which mutation to apply
     */
    default void applySeamlessMutation(LevelManager levelManager, String mutationKey) {
        // No-op for games without seamless mutations
    }

    /**
     * Returns a game-specific service by type, or null if not registered.
     * Used to expose game-specific singletons (e.g., Sonic1SwitchManager,
     * Sonic2SpecialStageManager) to object code via
     * {@link com.openggf.level.objects.ObjectServices#gameService(Class)}.
     *
     * <p>Store reusable callback services in fields. Patch ownership compares the
     * returned instance with the host's, and even a stateless method reference
     * can produce a new instance on each lookup (in particular on Android).
     *
     * @param type the service class
     * @param <T>  the service type
     * @return the service instance, or null
     */
    default <T> T getGameService(Class<T> type) { return null; }

    /**
     * Returns the donated S3K data-select preview image warmup, if this module
     * renders S3K-style data select using host-owned generated preview images.
     */
    default Optional<DonatedDataSelectWarmupTask> getDonatedDataSelectWarmupTask() {
        return Optional.empty();
    }

    /** Returns the GameId for this module. */
    GameId getGameId();

    /** Stable save/launch namespace; standalone modules override with their mod id. */
    default String getGameCode() { return getGameId().code(); }

    /**
     * Initial {@code anim_frame_duration} loaded by the badnik-death explosion
     * (Obj27 / ExplosionItem) on its first/setup frame, expressed in the ROM's
     * {@code subq.b #1 / bpl} predecrement convention (the explosion's frame 0
     * is shown for {@code value + 1} game frames before the first advance).
     *
     * <p>This is per-game object animation data, not a behaviour branch: S1
     * {@code ExItem_Main} loads {@code move.b #7,obTimeFrame}
     * (docs/s1disasm/_incObj/24, 27 &amp; 3F Explosions.asm), whereas S2
     * {@code Obj27_Init} loads {@code move.b #3,anim_frame_duration}
     * (docs/s2disasm/s2.asm:46672) and S3K {@code loc_1E626} loads
     * {@code move.b #3,anim_frame_timer} (docs/skdisasm/sonic3k.asm:42235).
     * All three subsequently reload {@code 7} and delete at mapping_frame 5.
     *
     * <p>Default is the S2/S3K value ({@code 3}); {@code Sonic1GameModule}
     * overrides it to {@code 7}.
     */
    default int explosionInitialAnimDuration() {
        return 3;
    }

    /**
     * Resolves a canonical animation to this game's native animation ID.
     * Used by game-agnostic code (sidekick controller) to avoid hardcoding
     * game-specific animation IDs.
     *
     * @param canonical the cross-game animation identifier
     * @return the native animation ID, or -1 if not supported
     */
    default int resolveAnimationId(CanonicalAnimation canonical) {
        DonorCapabilities donor = getDonorCapabilities();
        if (donor == null) return -1;
        int id = donor.resolveNativeId(canonical);
        if (id >= 0) return id;
        // Direct lookup failed — try the fallback chain (e.g. BUBBLE -> GET_AIR for S1)
        java.util.Map<CanonicalAnimation, CanonicalAnimation> fallbacks = donor.getAnimationFallbacks();
        CanonicalAnimation fallback = fallbacks.get(canonical);
        if (fallback != null && fallback != canonical) {
            return donor.resolveNativeId(fallback);
        }
        return -1;
    }

    /**
     * Checks whether the main player is in an established game-specific native flight
     * custody state (for example {@code "ESCORT"} on Sonic 2's Sky Chase Tornado prelude
     * or {@code "FINALE"} in Sonic 3 &amp; Knuckles' Doomsday Zone).
     */
    default boolean isNativeFlightReady(String mode, int zone, int act,
            AbstractPlayableSprite player, com.openggf.level.objects.ObjectManager objects) {
        return false;
    }

    /**
     * Resolves optional game-specific detached ROM sprite sheets (such as standalone boss
     * archives or foreground crops) into {@code sheets} without submitting native PLCs or
     * mutating live VRAM.
     */
    default void resolveDetachedSectionSheets(com.openggf.level.Level level,
            com.openggf.data.Rom rom, com.openggf.data.RomByteReader reader,
            int zone, int act, java.util.Set<String> wanted,
            java.util.Map<String, com.openggf.level.objects.ObjectSpriteSheet> sheets)
            throws java.io.IOException {
        // Default no-op
    }
}
