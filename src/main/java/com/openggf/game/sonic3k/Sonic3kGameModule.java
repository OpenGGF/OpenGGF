package com.openggf.game.sonic3k;

import com.openggf.serialization.EngineMappers;
import com.openggf.platform.LookupAccess;

import com.openggf.audio.GameAudioProfile;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.internal.TeamPreview;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.internal.LevelDebugPlacementProvider;
import com.openggf.game.sonic3k.debug.Sonic3kLevelDebugPlacement;
import com.openggf.game.Game;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameOverFlowProvider;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kAudioResourceProfile;
import com.openggf.game.AnimationFamilies;
import com.openggf.game.AnimationVocabulary;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.CrossGameDonorProvider;
import com.openggf.game.DonorCapabilities;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.DebugOverlayProvider;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.LevelInitProfile;
import com.openggf.game.PhysicsProvider;
import com.openggf.game.WaterDataProvider;
import com.openggf.game.LevelState;
import com.openggf.game.ObjectArtProvider;
import com.openggf.game.RespawnState;
import com.openggf.game.ScrollHandlerProvider;
import com.openggf.game.ZoneFeatureProvider;
import com.openggf.game.ZoneRegistry;
import com.openggf.game.CheckpointState;
import com.openggf.game.LevelGamestate;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.BonusStageProvider;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.sonic3k.events.S3kSeamlessMutationExecutor;
import com.openggf.game.sonic3k.objects.AizIntroArtLoader;
import com.openggf.game.sonic3k.objects.AizIntroTerrainSwap;
import com.openggf.game.sonic3k.objects.AizKnucklesIntroInstance;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.game.sonic3k.scroll.Sonic3kScrollHandlerProvider;
import com.openggf.game.sonic3k.sidekick.Sonic3kCnzCarryTrigger;
import com.openggf.game.internal.TitleAttractDemo;
import com.openggf.game.sonic3k.attract.Sonic3kAttractProgram;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager;
import com.openggf.game.sonic3k.dataselect.S3kDataSelectManager;
import com.openggf.game.sonic3k.dataselect.S3kSaveSnapshotProvider;
import com.openggf.game.sonic3k.titlescreen.Sonic3kTitleScreenManager;
import com.openggf.game.DataSelectProvider;
import com.openggf.game.LevelSelectProvider;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.sonic3k.levelselect.Sonic3kLevelSelectManager;
import com.openggf.game.GameId;
import com.openggf.game.GameRng;
import com.openggf.game.RuntimeArtCoordinator;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.timing.HardwareTimingService;
import com.openggf.game.timing.LoadTimeProfile;
import com.openggf.game.timing.LoadTimeProfileFactory;
import com.openggf.game.timing.LoadTimeSimulationMode;
import com.openggf.game.timing.ProfiledLoadTimeManifest;
import com.openggf.game.OscillationManager;
import com.openggf.game.dataselect.DataSelectHostProfile;
import com.openggf.game.dataselect.DataSelectPresentationProvider;
import com.openggf.game.dataselect.DataSelectSessionController;
import com.openggf.level.LevelManager;
import com.openggf.level.InitialFixedSstDispatcher;
import com.openggf.level.objects.ObjectManager;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.PlaneSwitcherConfig;
import com.openggf.level.objects.TouchResponseTable;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SidekickCarryTrigger;
import com.openggf.sprites.playable.SuperStateController;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * GameModule for Sonic 3 &amp; Knuckles.
 *
 * <p>Provides audio, zone registry, scroll handlers, object/art providers,
 * data select, special/bonus-stage providers, and level initialization hooks.
 */
public class Sonic3kGameModule implements GameModule, com.openggf.game.internal.SpriteTableBuildProfile,
        com.openggf.level.resources.HostedEntryLinkage.Contributor {
    @Override
    public void linkHostedEntryTypes() {
        Sonic3kHostedEntry.prepare();
    }

    @Override public java.util.List<String> getStockRunCharacters() { return java.util.List.of("sonic", "tails", "knuckles"); }

    @Override
    public PlacedRings placedRingEmission() {
        return PlacedRings.BEFORE_OBJECT_BUCKETS;
    }

    @Override public PlacedRingY placedRingY() { return PlacedRingY.BIAS_BEFORE_SCREEN_WRAP; }


    private static final com.openggf.game.common.CommonObjectPlacementEncoding OBJECT_PLACEMENT_ENCODING =
            new com.openggf.game.common.CommonObjectPlacementEncoding();
    private static final Logger LOGGER = Logger.getLogger(Sonic3kGameModule.class.getName());

    private final com.openggf.game.session.WorldPlcLifecycleFactory worldPlcFactory =
            new com.openggf.game.session.WorldPlcLifecycleFactory() {
                @Override public com.openggf.game.resources.PlcLifecycleService open(
                        com.openggf.game.session.WorldSession world) {
                    if (com.openggf.util.EngineCallerAccess.callerOutside(getClass())
                            != com.openggf.game.session.WorldSession.class)
                        throw new SecurityException("Native world PLC creation belongs to world construction");
                    var owner = new Sonic3kLevelTitlePlcService(world.getDataSource());
                    com.openggf.game.rewind.NativeRewindAdapterPublication.reserveWorldPlcCreation(world, this, owner);
                    return owner;
                }
            };

    private final com.openggf.game.internal.WorldRewindAdapterFactory worldDataFactory =
            new com.openggf.game.internal.WorldRewindAdapterFactory() {
                @Override public com.openggf.game.internal.NativePhysicalWorldData open(
                        java.lang.invoke.MethodHandles.Lookup lookup,
                        com.openggf.game.session.WorldSession world) {
                    Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(getClass());
                    if (lookup == null || !LookupAccess.hasFullPrivilege(lookup) || lookup.lookupClass() != caller
                            || caller != com.openggf.game.session.WorldSession.class
                            || com.openggf.game.rewind.NativeRewindAdapterPublication.nativeRoot(
                                    world.rootGameModule()) != Sonic3kGameModule.this)
                        throw new SecurityException("World DATA construction belongs to the actual world constructor");
                    var owner = com.openggf.game.sonic3k.render.S3kPhysicalDisplayWorld.create(
                            java.lang.invoke.MethodHandles.lookup(), this, world);
                    com.openggf.game.rewind.NativeRewindAdapterPublication.reserveWorldDataCreation(
                            java.lang.invoke.MethodHandles.lookup(), world, this, owner.dataRewindState());
                    return owner;
                }
            };
    private final com.openggf.game.internal.NativePhysicalLevelLoad.Writer worldDataWriter =
            new com.openggf.game.internal.NativePhysicalLevelLoad.Writer() {
                @Override public void clearFresh(com.openggf.game.internal.NativePhysicalLevelLoad.Clear invocation) {
                    var owner = invocation.target(java.lang.invoke.MethodHandles.lookup(), this);
                    owner.clearAtFreshLevel(invocation);
                    invocation.handlerReturned(java.lang.invoke.MethodHandles.lookup(), this);
                }
            };

    private final java.util.Map<Sonic3kAudioResourceProfile, GameAudioProfile> audioProfiles =
            new java.util.EnumMap<>(Sonic3kAudioResourceProfile.class);
    private final GameAudioProfile sonic3MusicProfile = Sonic3kAudioProfile.withSonic3Music();
    /**
     * ROM {@code AIZ_vine_angle}, advanced by {@code ChangeRingFrame}
     * (sonic3k.asm:9729) and never cleared by a level or special-stage init --
     * both clears stop one word short of it (sonic3k.asm:7654, 10642). The
     * module is the session-lived owner; the {@code Sonic3k} Game it is handed
     * to is rebuilt on every level load (LevelManager.java:459), so owning it
     * there reset the swing phase of every AIZ giant ride vine on re-entry.
     */
    private final Sonic3kGlobalAnimationState globalAnimationState =
            new Sonic3kGlobalAnimationState();
    private final Sonic3kLevelEventManager levelEventManager = new Sonic3kLevelEventManager();
    private final com.openggf.game.internal.WallGrabSuppression wallGrabSuppression =
            levelEventManager::isKnucklesWallGrabSuppressed;
    private final Sonic3kTitleCardManager titleCardManager = new Sonic3kTitleCardManager();
    private final Sonic3kZoneRegistry zoneRegistry = new Sonic3kZoneRegistry();
    private final Sonic3kTitleScreenManager titleScreenProvider = new Sonic3kTitleScreenManager();
    private final Sonic3kLevelSelectManager levelSelectProvider = new Sonic3kLevelSelectManager();
    private final Sonic3kCheatFlags cheatFlags = new Sonic3kCheatFlags();
    private final com.openggf.game.internal.CampaignPauseControls campaignPauseControls =
            new com.openggf.game.internal.CampaignPauseControls(cheatFlags::isSlowMotionEnabled, false);
    private final Sonic3kLevelDebugPlacement levelDebugPlacement = new Sonic3kLevelDebugPlacement(cheatFlags);
    private boolean lockedOnDebugCatalogue;
    private final com.openggf.game.nativemenu.NativeTitleModeProvider nativeTitleModes =
            new com.openggf.game.sonic3k.competition.S3kNativeTitleModeProvider(
                    titleScreenProvider::standaloneSinglePlayerExit);
    private final com.openggf.game.sonic3k.dataselect.S3kDataSelectProfile dataSelectHostProfile =
            new com.openggf.game.sonic3k.dataselect.S3kDataSelectProfile();
    private DataSelectPresentationProvider dataSelectPresentationProvider;
    private final com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageManager specialStageManager =
            new com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageManager();
    private final Sonic3kSpecialStageProvider specialStageProvider =
            new Sonic3kSpecialStageProvider(specialStageManager);
    private final Sonic3kLevelInitProfile levelInitProfile = new Sonic3kLevelInitProfile(levelEventManager);
    private final SidekickCarryTrigger sidekickCarryTrigger = new Sonic3kCnzCarryTrigger();
    private final CrossGameDonorProvider donorProvider = new Sonic3kCrossGameDonorProvider();
    private final Sonic3kModZoneAdapter modZoneAdapter = new Sonic3kModZoneAdapter(this);
    private Sonic3kScrollHandlerProvider scrollHandlerProvider;
    private PhysicsProvider physicsProvider;
    private final WaterDataProvider waterDataProvider = new Sonic3kWaterDataProvider();
    private final Sonic3kModLevelSettingsProvider modLevelSettingsProvider = new Sonic3kModLevelSettingsProvider();
    private final com.openggf.game.preview.TitlePreviewProvider titlePreviewProvider =
            new com.openggf.game.sonic3k.titlescreen.Sonic3kTitlePreviewProvider();
    private final S3kSaveSnapshotProvider saveSnapshotProvider = new S3kSaveSnapshotProvider();
    private Sonic3kObjectArtProvider objectArtProvider;
    private ObjectRegistry objectRegistry;
    private final Sonic3kBonusStageCoordinator bonusStageCoordinator = new Sonic3kBonusStageCoordinator();
    private Sonic3k activeGame;

    @Override
    public String getIdentifier() {
        return "Sonic3k";
    }

    @Override
    public GameId getGameId() {
        return GameId.S3K;
    }

    private RomByteReader boundAttractReader;
    private Sonic3kAttractProgram attractProgram;

    private Sonic3kAttractProgram attractProgram() {
        var world = com.openggf.game.session.SessionManager.getCurrentWorldSession();
        if (world == null) return null;
        var rom = world.getDataSource().rom().orElse(null);
        if (rom == null) return null;
        try {
            var reader = RomByteReader.fromRom(rom);
            if (reader != boundAttractReader) {
                attractProgram = Sonic3kAttractProgram.forCartridge(reader, specialStageProvider);
                boundAttractReader = reader;
            }
            return attractProgram;
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException("Cannot bind the Sonic 3 & Knuckles attract program", failure);
        }
    }

    @Override
    public Game createGame(Rom rom) {
        try {
            activeGame = new Sonic3k(rom, globalAnimationState);
            // The provider reads the locked-on DebugOffs and Sprite_Listing tables.
            lockedOnDebugCatalogue = rom.getSize() >= 0x400000;
            return activeGame;
        } catch (java.io.IOException e) {
            activeGame = null;
            lockedOnDebugCatalogue = false;
            LOGGER.severe("Failed to create S3K game: " + e.getMessage());
            return null;
        }
    }

    @Override
    public com.openggf.game.modzone.ModZoneAdapter getModZoneAdapter() {
        return modZoneAdapter;
    }

    @Override public com.openggf.game.modzone.ModLevelSettingsProvider getModLevelSettingsProvider() {
        return modLevelSettingsProvider;
    }

    @Override
    public com.openggf.game.palette.CustomZonePaletteBridge createCustomZonePaletteBridge(
            com.openggf.game.modzone.ModZoneRuntimeContribution contribution,
            com.openggf.level.Level level,
            ObjectArtProvider objectArtProvider) {
        if (!S3kCustomZonePaletteBridge.supports(level)) {
            return null;
        }
        var claims = ((Sonic3kLevel) com.openggf.level.LevelOrigin.original(level)).customZonePaletteClaims();
        var stage = com.openggf.level.AuthoredRules.settings(level).source();
        if (stage != null && stage.movingTiles()) {
            // The bridge claims its colours anew each frame, which would undo a cycle between two of its steps.
            int[] cycled = Sonic3kPaletteCycler.cycledColors(stage.zone(), stage.act());
            claims = claims.stream().filter(claim -> (cycled[claim.line()] >> claim.color() & 1) == 0
                    || stage.steadyColors().contains(claim.line() * 16 + claim.color())).toList();
        }
        return new S3kCustomZonePaletteBridge(
                contribution.ownerModId(), contribution.ownerModId() + ":" + contribution.localKey(),
                level.getPalette(0), claims,
                objectArtProvider.getHudFlashPaletteLine(), objectArtProvider.getHudStaticArt(),
                objectArtProvider.getHudLivesNumbers(), objectArtProvider::getHudLivesPaletteOverride);
    }

    Palette getAdditiveLevelCharacterPalette() {
        if (activeGame == null) throw new IllegalStateException("S3K game has not been created");
        return java.util.Objects.requireNonNull(activeGame.loadActiveMainCharacterPalette(),
                "active character palette");
    }

    @Override
    public synchronized com.openggf.level.rings.RingSpriteSheet getAdditiveLevelRingSpriteSheet()
            throws java.io.IOException {
        if (activeGame == null) throw new IllegalStateException("S3K game has not been created");
        return activeGame.loadRingSpriteSheet();
    }

    @Override
    public RuntimeArtCoordinator createRuntimeArtCoordinator(
            HardwareTimingService timing) {
        // Resolve the module-owned provider only when a controlled entry queries
        // readiness; stock coordinator construction keeps its initialization order.
        return new S3kRuntimeArtCoordinator(timing,
                () -> ((Sonic3kObjectArtProvider) getObjectArtProvider()).levelEntryArtReady());
    }

    /** Generator-owned measured manifest; never hand-edited. */
    static final String PROFILED_LOAD_TIME_MANIFEST = "/load-time-profiles/s3k-v1.json";
    /**
     * Hand-tuned normal-play manifest, seeded as a copy of
     * {@link #PROFILED_LOAD_TIME_MANIFEST} and extended with entries the
     * measurement stream does not cover (the title-screen Sonic frames).
     */
    static final String FAST_LOAD_TIME_MANIFEST = "/load-time-profiles/s3k-fast-v1.json";

    @Override
    public LoadTimeProfile createLoadTimeProfile(
            LoadTimeSimulationMode mode,
            Consumer<String> warningSink) {
        return switch (mode) {
            case NONE -> LoadTimeProfile.IMMEDIATE;
            case FAST -> LoadTimeProfileFactory.resolve(
                    mode, LoadTimeProfile.IMMEDIATE,
                    loadS3kProfile(FAST_LOAD_TIME_MANIFEST, warningSink), warningSink);
            case PROFILED, REALISTIC -> LoadTimeProfileFactory.resolve(
                    mode, loadS3kProfile(PROFILED_LOAD_TIME_MANIFEST, warningSink),
                    null, warningSink);
        };
    }

    private static LoadTimeProfile loadS3kProfile(
            String resourceName, Consumer<String> warningSink) {
        LoadTimeProfile manifest;
        try {
            var resource = Sonic3kGameModule.class.getResource(resourceName);
            if (resource == null) {
                throw new IllegalStateException("missing S3K load-time manifest " + resourceName);
            }
            manifest = ProfiledLoadTimeManifest.loadResource(resource, warningSink);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "failed to load S3K load-time manifest " + resourceName, exception);
        }
        return (submission, handle) -> {
            if (submission.kind()
                    == com.openggf.game.timing.HardwareWorkKind.KOS_MODULE_QUEUE
                    && "kosinski_moduled".equals(submission.compressionVariant())) {
                return new com.openggf.game.timing.LoadTimeDecision(
                        0,
                        Set.of(),
                        com.openggf.game.timing.LoadTimeDecisionSource.IMMEDIATE,
                        "s3k-kos-v1-composite-parent");
            }
            return manifest.assign(submission, handle);
        };
    }

    @Override
    public ObjectRegistry createObjectRegistry() {
        if (objectRegistry == null) {
            objectRegistry = new Sonic3kObjectRegistry(levelInitProfile.freshTitleCardSst());
        }
        return objectRegistry;
    }

    @Override
    public com.openggf.level.objects.ObjectPlacementEncoding getObjectPlacementEncoding() {
        return OBJECT_PLACEMENT_ENCODING;
    }

    @Override
    public GameAudioProfile getAudioProfile() {
        var resources = Sonic3kAudioResourceProfile.LOCKED_ON;
        var world = com.openggf.game.session.SessionManager.getCurrentWorldSession();
        boolean activeRoot = false;
        if (world != null) {
            if (com.openggf.game.internal.NativeGameModuleLineage.root(world.rootGameModule()) == this) {
                activeRoot = true;
                resources = world.getDataSource().rom()
                        .map(Sonic3kAudioResourceProfile::fromRom).orElse(resources);
            }
        } else if (com.openggf.game.internal.NativeGameModuleLineage.root(
                GameServices.bootstrapGameModule()) == this) {
            activeRoot = true;
            var roms = GameServices.rom();
            if (roms.isRomAvailable()) {
                try {
                    resources = Sonic3kAudioResourceProfile.fromRom(roms.getRom());
                } catch (java.io.IOException failure) {
                    throw new java.io.UncheckedIOException("Cannot resolve the active audio cartridge", failure);
                }
            }
        }
        // Detached S3K donors declare locked-on resources. Only this actual root
        // resolves its current source; another world's ambient ROM has no authority.
        // Cache immutable profiles, never a ROM reader or an old world's selection.
        if (activeRoot && resources == Sonic3kAudioResourceProfile.LOCKED_ON
                && GameServices.configuration().getBoolean(SonicConfiguration.S3K_USE_SONIC_3_MUSIC)) {
            return sonic3MusicProfile;
        }
        return audioProfiles.computeIfAbsent(resources, Sonic3kAudioProfile::new);
    }

    @Override
    public TouchResponseTable createTouchResponseTable(RomByteReader romReader) {
        return new TouchResponseTable(romReader,
                Sonic3kConstants.TOUCH_SIZES_ADDR,
                Sonic3kConstants.TOUCH_SIZES_COUNT);
    }

    @Override
    public int getPlaneSwitcherObjectId() {
        return Sonic3kObjectIds.PATH_SWAP;
    }

    @Override
    public PlaneSwitcherConfig getPlaneSwitcherConfig() {
        return new PlaneSwitcherConfig((byte) 0x0C, (byte) 0x0D, (byte) 0x0E, (byte) 0x0F);
    }

    @Override
    public int getCheckpointObjectId() {
        return Sonic3kObjectIds.STAR_POST;
    }

    @Override
    public LevelEventProvider getLevelEventProvider() {
        return levelEventManager;
    }

    @Override
    public InitialFixedSstDispatcher createInitialFixedSstDispatcher(
            SpriteManager sprites,
            ObjectManager objects,
            ZoneFeatureProvider zoneFeatures) {
        // Finish deferred ScreenInit before the coordinator captures its camera/load
        // window and walks the initial player slots. Ordinary pre-physics is too late:
        // Knuckles_Control would already run once before the SSZ arrival owns him.
        // SSZ ScreenInit belongs to a ROM zone's event script. An authored
        // level retains native fixed SST dispatch below, but cannot inherit a
        // previously selected stock zone's camera/arrival controller.
        if (Sonic3kLevel.currentLevelHasStockRomZoneIdentity()) {
            levelEventManager.prepareFreshScreenObjects();
        }
        InitialWaveSplashSstOwner waveOwner =
                zoneFeatures instanceof Sonic3kZoneFeatureProvider provider
                        ? provider.initialWaveSplashSstOwner()
                        : new InitialWaveSplashSstOwner() {
                            @Override public boolean isRegistered() { return false; }
                            @Override public void processInitialWaveSplash(
                                    com.openggf.sprites.managers.ProcessSpritesEpoch epoch) { }
                        };
        return new S3kInitialFixedSstDispatcher(
                levelEventManager, sprites, objects, waveOwner);
    }

    @Override
    public RespawnState createRespawnState() {
        return new CheckpointState();
    }

    @Override
    public LevelState createLevelState() {
        return new LevelGamestate();
    }

    @Override
    public ZoneRegistry getZoneRegistry() {
        return zoneRegistry;
    }

    @Override
    public GameRng.Flavour rngFlavour() {
        return GameRng.Flavour.S3K;
    }

    @Override
    public ScrollHandlerProvider getScrollHandlerProvider() {
        if (scrollHandlerProvider == null) {
            scrollHandlerProvider = new Sonic3kScrollHandlerProvider();
        }
        return scrollHandlerProvider;
    }

    private final GameOverFlowProvider gameOverFlowProvider = new Sonic3kGameOverFlowProvider();

    @Override
    public GameOverFlowProvider getGameOverFlowProvider() {
        return gameOverFlowProvider;
    }

    @Override
    public TitleCardProvider getTitleCardProvider() {
        return titleCardManager;
    }

    @Override
    public com.openggf.game.ContinueScreenProvider createContinueScreenProvider() {
        return new com.openggf.game.sonic3k.continuescreen.Sonic3kContinueScreenProvider(
                com.openggf.game.sonic3k.runtime.S3kRuntimeStates.resolvePlayerCharacter(
                        GameServices.zoneRuntimeRegistry(), GameServices.configuration()).ordinal(), false);
    }

    @Override
    public com.openggf.game.preview.TitlePreviewProvider getTitlePreviewProvider() {
        return titlePreviewProvider;
    }

    @Override
    public TitleScreenProvider getTitleScreenProvider() {
        return titleScreenProvider;
    }

    @Override
    public LevelSelectProvider getLevelSelectProvider() {
        return levelSelectProvider;
    }

    @Override
    public DataSelectProvider getDataSelectProvider() {
        if (Sonic3kCartridgePolicy.isStandaloneSk()) return null;
        return getDataSelectPresentationProvider();
    }

    @Override
    public DataSelectPresentationProvider getDataSelectPresentationProvider() {
        if (Sonic3kCartridgePolicy.isStandaloneSk()) return null;
        if (dataSelectPresentationProvider == null) {
            dataSelectPresentationProvider = new DataSelectPresentationProvider(S3kDataSelectManager::new,
                    new DataSelectSessionController(dataSelectHostProfile));
        }
        return dataSelectPresentationProvider;
    }

    @Override
    public DataSelectHostProfile getDataSelectHostProfile() {
        return dataSelectHostProfile;
    }

    @Override
    public com.openggf.game.save.SaveSnapshotProvider getSaveSnapshotProvider() {
        return saveSnapshotProvider;
    }

    @Override
    public ZoneFeatureProvider getZoneFeatureProvider() {
        // Fresh native loads acquire separate feature state for the title prefix and gameplay.
        return new Sonic3kZoneFeatureProvider();
    }

    @Override
    public DebugOverlayProvider getDebugOverlayProvider() {
        return null;
    }

    @Override
    public ObjectArtProvider getObjectArtProvider() {
        if (objectArtProvider == null) {
            objectArtProvider = new Sonic3kObjectArtProvider();
        }
        return objectArtProvider;
    }

    @Override
    public PhysicsProvider getPhysicsProvider() {
        if (physicsProvider == null) {
            physicsProvider = new Sonic3kPhysicsProvider();
        }
        return physicsProvider;
    }

    @com.openggf.game.EngineOnly
    public static TeamPreview teamPreview() {
        return TeamPreview.cartridge(GameId.S3K, POLICIES.rules(),
                true, new Sonic3kCrossGameDonorProvider());
    }

    private static final com.openggf.game.rules.GamePolicies POLICIES =
            new com.openggf.game.rules.GamePolicies(
                    com.openggf.game.rules.GameRules.SONIC_3K, com.openggf.game.sonic3k.audio.Sonic3kAudioRules.RULES);

    @Override
    public com.openggf.game.rules.GamePolicies getPolicies() {
        return POLICIES;
    }

    @Override
    public WaterDataProvider getWaterDataProvider() {
        return waterDataProvider;
    }

    @Override
    public LevelInitProfile getLevelInitProfile() {
        return levelInitProfile;
    }

    @Override
    public boolean hasSeparateTailsTailArt() {
        return true;
    }

    @Override
    public SpriteArtSet loadTailsTailArt() {
        try {
            Rom rom = GameServices.rom().getRom();
            Sonic3kPlayerArt s3kArt = new Sonic3kPlayerArt(RomByteReader.fromRom(rom));
            return s3kArt.loadTailsTail();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to load S3K tails tail art", e);
            return SpriteArtSet.EMPTY;
        }
    }

    @Override
    public SuperStateController createSuperStateController(
            AbstractPlayableSprite player) {
        var moves = CrossGameFeatureInternalAccess.movesFor(player);
        if (moves != null) return moves.createSuperStateController(player);
        return new Sonic3kSuperStateController(player);
    }

    @Override
    public SidekickCarryTrigger getSidekickCarryTrigger() {
        return sidekickCarryTrigger;
    }

    @Override
    public void applySeamlessMutation(LevelManager levelManager, String mutationKey) {
        S3kSeamlessMutationExecutor.apply(levelManager, mutationKey);
    }

    @Override
    public void resetModuleScopedState() {
        AizIntroArtLoader.reset();
        AizIntroTerrainSwap.reset();
    }

    private boolean handleNativeLevelInput(com.openggf.control.InputHandler input) {
        if (Sonic3kStandaloneStartup.handleIntroInput(input)) return true;
        if (GameServices.hasRuntime() && !GameServices.camera().isLevelStarted()) {
            var objects = GameServices.level().getObjectManager();
            if (objects != null) {
                for (var intro : objects.objectQuery().activeObjectsOfType(AizKnucklesIntroInstance.class)) {
                    if (intro.isDestroyed()) continue;
                    if (input.logical().player1().startPressed() || input.logical().player2().startPressed()) {
                        intro.requestSkip();
                    }
                    return true;
                }
            }
        }
        var ending = com.openggf.game.sonic3k.ending.S3kEndingCoordinator
                .current(GameServices.zoneRuntimeRegistry()).orElse(null);
        // $0D01 owns input from entry, before Obj_5D86A's first pass.
        // Ordinary SSZ permits pause until its native ending owner initializes.
        if (ending == null || (!ending.initialized()
                && !(GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.EndingZoneRuntimeState))) return false;
        ending.setStartHeld(input.logical().player1().startHeld() || input.logical().player2().startHeld());
        return true;
    }

    // Stable callback identities: owner-bounded module decorators cache service wrappers.
    // Allocating a bound method reference per query exhausts that bounded cache in long credits scenes.
    private final com.openggf.game.internal.NativeLevelInputOwner nativeLevelInputOwner = this::handleNativeLevelInput;
    private final com.openggf.game.LevelInputOverlay nativeLevelInputOverlay = this::handleNativeLevelInput;

    // loc_1693E (sonic3k.asm:30794-30809) needs at least 12 seconds of air to arm.
    // loc_18CE4 (sonic3k.asm:34137-34145) reloads the timer but skips allocation underwater.
    private static final com.openggf.game.internal.GlideLandingDustPolicy GLIDE_LANDING_DUST =
            new com.openggf.game.internal.GlideLandingDustPolicy(false);

    // Player_HitCeiling (sonic3k.asm:24211-24240) and loc_154C4
    // (sonic3k.asm:29007-29036) divert leftward checks at a depth of $14 or greater.
    private static final com.openggf.game.internal.LeftwardAirCeilingPolicy LEFTWARD_AIR_CEILING =
            new com.openggf.game.internal.LeftwardAirCeilingPolicy(0x14);

    private final com.openggf.game.internal.UnofferedServices unofferedServices =
            new com.openggf.game.internal.UnofferedServices();

    private static final com.openggf.level.objects.ObjectManagerInternalAccess.DynamicDeathDisplay DEATH_DISPLAY =
            com.openggf.sprites.playable.NativePlayableRoutine::usesDeathDisplayForNativeRead;
    private static final com.openggf.game.internal.VerticalRingPlacement VERTICAL_RINGS =
            zone -> zone == com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_GLOWING_SPHERE;
    private static final com.openggf.level.render.ZonePictureSource.Factory ZONE_PICTURES =
            Sonic3kZoneArt::new;
    private static final com.openggf.game.internal.WorldTitleCardUpdate TITLE_CARD_UPDATE =
            com.openggf.game.sonic3k.titlecard.S3kTitleCardWorldAccess::update;
    private static final com.openggf.game.internal.LevelEntryPresentation LEVEL_ENTRY =
            (zone, act) -> zone == 0x0D && act == 1;
    private static final java.util.function.Function<com.openggf.game.PlayableEntity,
            com.openggf.level.objects.AbstractObjectInstance> INVINCIBILITY_STARS =
            com.openggf.game.sonic3k.objects.Sonic3kInvincibilityStarsObjectInstance::new;
    private static final java.util.function.Function<AbstractPlayableSprite,
            com.openggf.level.objects.AbstractObjectInstance> INSTA_SHIELD =
            com.openggf.game.sonic3k.objects.InstaShieldObjectInstance::new;
    private static final java.util.function.BiFunction<AbstractPlayableSprite, com.openggf.game.ShieldType,
            com.openggf.level.objects.ShieldObjectInstance> SHIELD =
            (player, type) -> switch (type) {
                case FIRE -> new com.openggf.game.sonic3k.objects.FireShieldObjectInstance(player);
                case LIGHTNING -> new com.openggf.game.sonic3k.objects.LightningShieldObjectInstance(player);
                case BUBBLE -> new com.openggf.game.sonic3k.objects.BubbleShieldObjectInstance(player);
                default -> new com.openggf.level.objects.ShieldObjectInstance(player);
            };

    @SuppressWarnings("unchecked")
    @Override
    public <T> T getGameService(Class<T> type) {
        if (unofferedServices.contains(type)) return null;
        if (type == com.openggf.game.internal.ReadyMadePieces.class) return type.cast(Sonic3kReadyMadePieces.INSTANCE);
        if (type == com.openggf.game.internal.StockActs.class) return type.cast(Sonic3kStockActs.INSTANCE);
        if (type == com.openggf.level.objects.creation.CreationSounds.class)
            return type.cast(com.openggf.game.sonic3k.audio.Sonic3kCreationSounds.SOUNDS);
        if (type == com.openggf.level.objects.DestructionEffects.DestructionConfig.class)
            return type.cast(com.openggf.game.sonic3k.objects.badniks.Sonic3kBadnikConfig.destruction());
        // Sonic loc_11350 (sonic3k.asm:22747-22755), Tails loc_14B7A (sonic3k.asm:27997-28005)
        // and Knuckles loc_17382 (sonic3k.asm:32025-32033) all exempt exact cardinal angles.
        if (type == com.openggf.game.internal.GroundWallCheckAngleGate.class) {
            return type.cast(com.openggf.game.internal.GroundWallCheckAngleGate.SIGN_EXCEPT_CARDINAL);
        }
        if (type == com.openggf.game.PlayableSkinDomain.class) {
            return type.cast(new com.openggf.game.PlayableSkinDomain(
                    java.util.Map.of("sonic", 251, "tails", 251, "knuckles", 251)));
        }
        if (type == com.openggf.game.internal.NativeLetteringSource.class) {
            return type.cast(Sonic3kNativeLettering.INSTANCE);
        }
        if (type == com.openggf.level.objects.ObjectManagerInternalAccess.DynamicDeathDisplay.class) {
            // loc_1AB0E (sonic3k.asm:36040-36046) runs slots 0–3 and 94–109.
            // sub_1AB1A (sonic3k.asm:36051-36060) only draws visible slots 4–93.
            return type.cast(DEATH_DISPLAY);
        }
        if (type == com.openggf.game.internal.CampaignPauseControls.class) {
            // Pause_Loop (sonic3k.asm:1572-1606) uses Slow_motion_flag and P1 Start.
            return type.cast(campaignPauseControls);
        }
        if (type == com.openggf.game.internal.StoredOrderObjectLayout.class)
            return type.cast(com.openggf.game.internal.StoredOrderObjectLayout.ROM);
        if (type == com.openggf.game.internal.LeftwardAirCeilingPolicy.class)
            return type.cast(LEFTWARD_AIR_CEILING);
        if (type == com.openggf.game.internal.FlightRingFuel.class) {
            return type.cast((com.openggf.game.internal.FlightRingFuel) (zone, act) ->
                    zone == com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_DDZ && act == 0);
        }
        if (type == com.openggf.game.internal.VerticalRingPlacement.class) {
            // loc_E8BE (sonic3k.asm:18268-18273) selects the vertical ring window for zone $14.
            return type.cast(VERTICAL_RINGS);
        }
        if (type == LevelDebugPlacementProvider.class) {
            return lockedOnDebugCatalogue ? type.cast(levelDebugPlacement) : null;
        }
        if (type == TitleAttractDemo.class) return type.cast(attractProgram());
        if (type == com.openggf.game.internal.DyingSolidPushPolicy.class)
            return type.cast(com.openggf.game.internal.DyingSolidPushPolicy.CHECK_FULL_SOLID_BOUNDS);
        // HUD_AddToScore (sonic3k.asm:17681-17701) checks the capped score.
        // loc_5C48A (sonic3k.asm:122965-122979) resets the threshold on Continue.
        if (type == com.openggf.game.internal.ScoreAdditionPolicy.class)
            return type.cast(com.openggf.game.internal.RetailScoreAdditionPolicy.SCORE_LIVES);
        if (type == com.openggf.game.internal.GlideLandingDustPolicy.class)
            return type.cast(GLIDE_LANDING_DUST);
        if (type == com.openggf.game.internal.WallGrabSuppression.class)
            return type.cast(wallGrabSuppression);
        if (type == com.openggf.game.sonic3k.objects.IczSnowboardArtLoader.CustomArt.class)
            return type.cast(levelEventManager.snowboardCustomArt());
        if (type == com.openggf.game.internal.ProfileSuperHostRules.class)
            return type.cast(new com.openggf.game.internal.ProfileSuperHostRules(true, false, 60, com.openggf.game.GameId.S3K));
        if (type == com.openggf.game.internal.ProfileSuperEffects.class) return type.cast(new Sonic3kProfileSuperEffects());
        if (type == com.openggf.game.arena.HostedArenaProvider.class)
            return type.cast(new com.openggf.game.sonic3k.competition.S3kHostedArenaProvider());
        if (type == com.openggf.game.internal.StandingInputPolicy.class)
            return type.cast(com.openggf.game.internal.StandingInputPolicy.DOWN_FIRST);
        if (type == com.openggf.game.nativemenu.NativeTitleModeProvider.class) return type.cast(nativeTitleModes);
        if (type == com.openggf.game.session.NativeSessionResetPolicy.class)
            return type.cast(Sonic3kSessionResetPolicy.INSTANCE);
        if (type == com.openggf.game.session.WorldSessionPolicyProvider.class) {
            return type.cast(com.openggf.game.sonic3k.mutators.Sonic3kMutatorPolicyProvider.INSTANCE);
        }
        if (type == Sonic3kCheatFlags.class) {
            return (T) cheatFlags;
        }
        if (type == com.openggf.level.render.ZonePictureSource.Factory.class) {
            // Mod scenes' zone pictures and title cards: detached builds that read only the ROM.
            return type.cast(ZONE_PICTURES);
        }
        if (type == com.openggf.game.internal.SidekickCpuInitializationPolicy.class) {
            return (T) com.openggf.game.sonic3k.sidekick.Sonic3kSidekickCpuInitializationPolicy.INSTANCE;
        }
        if (type == com.openggf.game.internal.HudWarningPolicyProvider.class) {
            // Render_HUD / loc_DB68 tests bit 3 of Level_frame_counter,
            // independently of Timer_frame and Update_HUD_timer.
            return (T) new com.openggf.game.internal.HudWarningPolicyProvider() {
                @Override public boolean isFlashFrame(int frame) { return (frame & 8) == 0; }
                @Override public boolean isTimerWarning(int seconds, int rings) { return seconds / 60 == 9; }
            };
        }
        if (type == com.openggf.game.internal.HudLivesNumberProvider.class) {
            return (T) new com.openggf.game.internal.HudLivesNumberProvider() {
                // HUD_Lives writes PlayerLifeIcon+9/+11 inside Map_HUD's second lives piece ($210E).
                @Override public int paletteLine() { return 1; }

                // HUD_Lives (sonic3k.asm:18185-18238) divides the live byte by ten.
                // The full quotient indexes ArtUnc_LivesDigits, immediately followed by
                // ArtUnc_DebugDigits (sonic3k.asm:18244-18249). Use raw tiles, including punctuation.
                @Override public int tensPattern(int lives, int digitBase, int debugBase) {
                    int tens = (lives & 0xFF) / 10;
                    if (tens == 0) return -1;
                    if (tens < 10) return digitBase + tens;
                    return debugBase > 0 ? debugBase + (tens - 10) : -1;
                }

                @Override public int unitsPattern(int lives, int digitBase) {
                    return digitBase + (lives & 0xFF) % 10;
                }
            };
        }
        if (type == com.openggf.game.internal.WorldRewindAdapterFactory.class)
            return type.cast(worldDataFactory);
        if (type == com.openggf.game.internal.NativePhysicalLevelLoad.Writer.class)
            return type.cast(worldDataWriter);
        // No concrete owner alias: an explicit world and authenticated lifecycle are required.
        if (type == com.openggf.game.sonic3k.render.S3kPhysicalDisplayWorld.class) return null;
        if (type == com.openggf.game.session.WorldPlcLifecycleFactory.class) {
            return type.cast(worldPlcFactory);
        }
        if (type == com.openggf.game.internal.WorldTitleCardUpdate.class) {
            return type.cast(TITLE_CARD_UPDATE);
        }
        // A reused module cannot select a world. These aliases are available
        // only through that world's injected services / explicit engine bridge.
        if (type == Sonic3kLevelTitlePlcService.class
                || type == Sonic3kGameOverPlcService.class
                || type == com.openggf.game.resources.PlcLifecycleService.class)
            return null;
        if (type == com.openggf.game.internal.NativeLevelInputOwner.class)
            return type.cast(nativeLevelInputOwner);
        if (type == com.openggf.game.LevelInputOverlay.class)
            return type.cast(nativeLevelInputOverlay);
        if (type == com.openggf.game.internal.LevelEntryPresentation.class) {
            // Level loc_5FFC selects PaletteWhiteOut for the ending scene.
            return type.cast(LEVEL_ENTRY);
        }
        if (type == Sonic3kLevelEventManager.class) return (T) levelEventManager;
        if (type == Sonic3kTitleCardManager.class) return (T) titleCardManager;
        if (type == Sonic3kZoneRegistry.class) return (T) zoneRegistry;
        if (type == com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageManager.class)
            return (T) specialStageManager;
        return unofferedServices.record(type);
    }

    @Override
    public List<com.openggf.game.rewind.RewindSnapshottable<?>> rewindAdapters() {
        return List.of(); // The world registers its PLC owner with core adapters.
    }

    @Override
    public void onNewGameFromTitle(com.openggf.game.GameStateManager gameState) {
        // A startup scene can abandon an act mid-load and reuse the same gameplay
        // context. Level clears both Kos queues before the new title can submit
        // its art (loc_5FC4, sonic3k.asm:7543-7547).
        if (GameServices.runtimeArtCoordinatorOrNull() instanceof S3kRuntimeArtCoordinator art) {
            art.clearForLevelEntry();
        }
    }

    @Override
    public void onLevelLoad() {
        // Reset oscillation values used by moving platforms, etc.
        OscillationManager.reset();
        // Reset button/trigger state for the new level
        Sonic3kLevelTriggerManager.reset();
    }

    @Override
    public SpecialStageProvider getSpecialStageProvider() {
        return specialStageProvider;
    }

    @Override
    public BonusStageProvider getBonusStageProvider() {
        return bonusStageCoordinator;
    }

    @Override
    public boolean supportsSidekick() {
        return true;
    }

    /**
     * The Doomsday flight controller's init ({@code loc_81554}, sonic3k.asm:173372-173377) zeroes
     * the whole Player 2 object before the first level frame, so a Sonic and Tails game plays the
     * zone as Sonic alone.
     */
    @Override
    public boolean isSidekickSuppressedForZone(int zoneId) {
        return zoneId == com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_DDZ
                && !S3kHeroesFlight.admitted(com.openggf.game.GameServices.spritesOrNull());
    }

    @Override
    public boolean isNativeFlightReady(String mode, int zone, int act,
            AbstractPlayableSprite player, com.openggf.level.objects.ObjectManager objects) {
        return "FINALE".equals(mode)
                && zone == com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_DDZ && act == 0
                && player.isSuperSonic() && player.getSuperStateController() != null
                && player.getSuperStateController().getState() == com.openggf.sprites.playable.SuperState.SUPER
                && player.isObjectControlAllowsCpu()
                && objects.getActiveObjects().stream().anyMatch(object ->
                        object instanceof com.openggf.game.sonic3k.objects.DdzFlightControllerObjectInstance
                                && !object.isDestroyed());
    }

    @Override
    public void resolveDetachedSectionSheets(com.openggf.level.Level level,
            com.openggf.data.Rom rom, RomByteReader reader,
            int zone, int act, java.util.Set<String> wanted,
            java.util.Map<String, com.openggf.level.objects.ObjectSpriteSheet> sheets)
            throws IOException {
        var art = new Sonic3kObjectArt(level, reader);
        for (var entry : Sonic3kPlcArtRegistry.getPlan(zone, act).standaloneArtFor(rom)) {
            if (wanted.contains(entry.key())) sheets.put(entry.key(), art.loadStandaloneSheet(rom, entry));
        }
        if (wanted.contains("robotnik_ship")) {
            putStandaloneSheet(sheets, art, rom, "robotnik_ship", Sonic3kConstants.ART_NEM_ROBOTNIK_SHIP_ADDR,
                    com.openggf.level.resources.CompressionType.NEMESIS, Sonic3kConstants.MAP_ROBOTNIK_SHIP_ADDR, 0, -1);
        }
        if (wanted.contains("cnz_end_boss")) {
            var parts = com.openggf.level.resources.PlcParser.decompressAll(rom,
                    Sonic3kPlcLoader.parsePlc(rom, Sonic3kConstants.PLC_CNZ_END_BOSS));
            if (!parts.isEmpty()) sheets.put("cnz_end_boss", new com.openggf.level.objects.ObjectSpriteSheet(
                    parts.getFirst(), S3kSpriteDataLoader.loadMappingFrames(reader, Sonic3kConstants.MAP_CNZ_END_BOSS_ADDR), 1, 1));
        }
        if (wanted.contains("lrz_end_boss")) {
            for (var entry : Sonic3kPlcArtRegistry.getPlan(0x16, 0).standaloneArt()) {
                if (entry.key().equals("lrz_end_boss")) sheets.put(entry.key(), art.loadStandaloneSheet(rom, entry));
            }
        }
        if (wanted.contains("dez_end_boss")) {
            putStandaloneSheet(sheets, art, rom, "dez_end_boss", Sonic3kConstants.ART_KOSM_DEZ_END_BOSS_ADDR,
                    com.openggf.level.resources.CompressionType.KOSINSKI_MODULED, Sonic3kConstants.MAP_DEZ_END_BOSS_ADDR, 1, 40);
        }
        if (wanted.contains("dez_miniboss")) {
            putStandaloneSheet(sheets, art, rom, "dez_miniboss", Sonic3kConstants.ART_KOSM_DEZ_MINIBOSS_ADDR,
                    com.openggf.level.resources.CompressionType.KOSINSKI_MODULED, Sonic3kConstants.MAP_DEZ_MINIBOSS_ADDR, 1, 39);
        }
        if (wanted.contains("dez_robotnik_run")) {
            putStandaloneSheet(sheets, art, rom, "dez_robotnik_run", Sonic3kConstants.ART_NEM_FBZ_ROBOTNIK_RUN_ADDR,
                    com.openggf.level.resources.CompressionType.NEMESIS, Sonic3kConstants.MAP_FBZ_ROBOTNIK_RUN_ADDR, 0, 7);
        }
        if (wanted.contains("typing_ddz_hull")) sheets.put("typing_ddz_hull", buildDdzHullSheet(level));
        if (zone == 0x0C && wanted.contains("ddz_misc")) {
            var misc = sheets.get("ddz_misc");
            sheets.put("ddz_misc", new com.openggf.level.objects.ObjectSpriteSheet(
                    misc.getPatterns(), copyFrames(misc), 2, misc.getFrameDelay()));
        }
        if (wanted.contains("typing_ddz_asteroid")) {
            var misc = art.loadStandaloneSheet(rom,
                    Sonic3kPlcArtRegistry.getPlan(0x0C, 0).standaloneArt().stream()
                            .filter(entry -> entry.key().equals("ddz_misc")).findFirst().orElseThrow());
            sheets.put("typing_ddz_asteroid", new com.openggf.level.objects.ObjectSpriteSheet(
                    misc.getPatterns(), copyFrames(misc), 1, misc.getFrameDelay()));
        }
    }

    private record DetachedPlaneTile(Pattern pixels, boolean flipX, boolean flipY, int palette, boolean priority) { }

    private static com.openggf.level.objects.ObjectSpriteSheet buildDdzHullSheet(com.openggf.level.Level level) {
        List<Pattern> patterns = new ArrayList<>();
        List<SpriteMappingFrame> frames = new ArrayList<>();
        for (int quadrant = 0; quadrant < 4; quadrant++) {
            int sourceX = 0x200 + (quadrant & 1) * 128;
            int sourceY = 0x100 + (quadrant >> 1) * 128;
            List<com.openggf.level.render.SpriteMappingPiece> pieces = new ArrayList<>();
            for (int py = 0; py < 128; py += 32) for (int px = 0; px < 128; px += 32) {
                DetachedPlaneTile[][] tiles = new DetachedPlaneTile[4][4];
                java.util.Set<Integer> attributes = new java.util.LinkedHashSet<>();
                for (int tx = 0; tx < 4; tx++) for (int ty = 0; ty < 4; ty++) {
                    DetachedPlaneTile tile = samplePlaneTile(level, sourceX + px + tx * 8, sourceY + py + ty * 8);
                    tiles[tx][ty] = tile;
                    if (tileHasPixels(tile.pixels())) attributes.add(tile.palette() | (tile.priority() ? 4 : 0));
                }
                for (int attribute : attributes) {
                    int base = patterns.size();
                    for (int tx = 0; tx < 4; tx++) for (int ty = 0; ty < 4; ty++) {
                        DetachedPlaneTile tile = tiles[tx][ty];
                        Pattern packed = new Pattern();
                        if (tile.pixels() != null && (tile.palette() | (tile.priority() ? 4 : 0)) == attribute) {
                            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                                packed.setPixel(x, y, tile.pixels().getPixel(tile.flipX() ? 7 - x : x,
                                        tile.flipY() ? 7 - y : y));
                            }
                        }
                        patterns.add(packed);
                    }
                    pieces.add(new com.openggf.level.render.SpriteMappingPiece(px, py, 4, 4, base, false, false,
                            attribute & 3, (attribute & 4) != 0));
                }
            }
            frames.add(new SpriteMappingFrame(List.copyOf(pieces)));
        }
        return new com.openggf.level.objects.ObjectSpriteSheet(patterns.toArray(Pattern[]::new), List.copyOf(frames), 0, 1);
    }

    private static DetachedPlaneTile samplePlaneTile(com.openggf.level.Level level, int x, int y) {
        int block = level.getMap().getValue(0, x / 128, y / 128) & 0xFF;
        var chunk = level.getBlock(block).getChunkDesc((x & 127) / 16, (y & 127) / 16);
        int tx = (x & 15) / 8, ty = (y & 15) / 8;
        var pattern = level.getChunk(chunk.getChunkIndex()).getPatternDesc(
                chunk.getHFlip() ? 1 - tx : tx, chunk.getVFlip() ? 1 - ty : ty);
        return new DetachedPlaneTile(level.getPattern(pattern.getPatternIndex()),
                chunk.getHFlip() ^ pattern.getHFlip(), chunk.getVFlip() ^ pattern.getVFlip(),
                pattern.getPaletteIndex(), pattern.getPriority());
    }

    private static boolean tileHasPixels(Pattern pattern) {
        if (pattern == null) return false;
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) if (pattern.getPixel(x, y) != 0) return true;
        return false;
    }

    private static List<SpriteMappingFrame> copyFrames(com.openggf.level.objects.ObjectSpriteSheet sheet) {
        List<SpriteMappingFrame> frames = new ArrayList<>();
        for (int i = 0; i < sheet.getFrameCount(); i++) frames.add(sheet.getFrame(i));
        return List.copyOf(frames);
    }

    private static void putStandaloneSheet(java.util.Map<String, com.openggf.level.objects.ObjectSpriteSheet> sheets,
            Sonic3kObjectArt art, com.openggf.data.Rom rom, String key, int address,
            com.openggf.level.resources.CompressionType compression, int map, int palette,
            int frames) throws IOException {
        sheets.put(key, art.loadStandaloneSheet(rom, new Sonic3kPlcArtRegistry.StandaloneArtEntry(
                key, address, compression, 0, map, palette, -1, frames)));
    }

    @Override
    public java.util.function.Function<com.openggf.game.PlayableEntity,
            com.openggf.level.objects.AbstractObjectInstance> getInvincibilityStarsFactory() {
        return INVINCIBILITY_STARS;
    }

    @Override
    public java.util.function.BiFunction<AbstractPlayableSprite, com.openggf.game.ShieldType,
            com.openggf.level.objects.ShieldObjectInstance> getShieldFactory() {
        // Same objects whether S3K is the host or the cross-game donor.
        return donorProvider.getShieldFactory();
    }

    @Override
    public java.util.function.Function<AbstractPlayableSprite,
            com.openggf.level.objects.AbstractObjectInstance> getInstaShieldFactory() {
        return donorProvider.getInstaShieldFactory();
    }

    @Override
    public DonorCapabilities getDonorCapabilities() {
        return Sonic3kDonorCapabilities.HOST;
    }

    @Override
    public CrossGameDonorProvider getCrossGameDonorProvider() {
        return donorProvider;
    }

    /** Lazily-constructed singleton holding S3K donation metadata. */
    private static final class Sonic3kDonorCapabilities implements DonorCapabilities {

        private enum CharacterProfile { HOST_SONIC, SONIC, TAILS, KNUCKLES }

        static final Sonic3kDonorCapabilities HOST = new Sonic3kDonorCapabilities(CharacterProfile.HOST_SONIC);
        static final Sonic3kDonorCapabilities DONOR = new Sonic3kDonorCapabilities(CharacterProfile.SONIC);
        private static final Sonic3kDonorCapabilities TAILS = new Sonic3kDonorCapabilities(CharacterProfile.TAILS);
        private static final Sonic3kDonorCapabilities KNUCKLES = new Sonic3kDonorCapabilities(CharacterProfile.KNUCKLES);
        private final CharacterProfile profile;
        private Sonic3kDonorCapabilities(CharacterProfile profile) { this.profile = profile; }
        @Override public DonorCapabilities forPlayableCharacter(PlayerCharacter archetype) {
            if (archetype == PlayerCharacter.TAILS_ALONE) return TAILS;
            if (archetype == PlayerCharacter.KNUCKLES) return KNUCKLES;
            return this == HOST ? HOST : DONOR;
        }
        private static final java.util.Map<Integer, com.openggf.game.AnimationFamilies.Binding> TAILS_FAMILIES =
                com.openggf.game.AnimationFamilies.load("/animation-families/s3k-tails.json");
        private static final java.util.Map<Integer, com.openggf.game.AnimationFamilies.Binding> KNUCKLES_FAMILIES =
                com.openggf.game.AnimationFamilies.load("/animation-families/s3k-knuckles.json");
        private static final java.util.Map<Integer, NativeFramePose> TAILS_POSES = loadTailsPoses();
        private static java.util.Map<Integer, NativeFramePose> loadTailsPoses() {
            try (var input = Sonic3kGameModule.class.getResourceAsStream("/animation-families/s3k-tails-poses.json")) {
                return java.util.Map.copyOf(EngineMappers.json().readValue(input,
                        new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<Integer, NativeFramePose>>() { }));
            } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        }


        private static final java.util.Map<Integer, NativeFramePose> SONIC_KNUCKLES_POSES =
                buildSonicKnucklesPoses();

        private static java.util.Map<Integer, NativeFramePose> buildSonicKnucklesPoses() {
            var poses = new java.util.LinkedHashMap<Integer, NativeFramePose>();
            for (int f = 0x55; f <= 0x5B; f++) poses.put(f, new NativeFramePose("twist/" + (f - 0x55), CanonicalAnimation.WAIT));
            for (int f = 0x69; f <= 0x77; f++) poses.put(f, new NativeFramePose("tumble/" + (f - 0x69), CanonicalAnimation.ROLL));
            for (int f = 0x78; f <= 0x7F; f++) poses.put(f, new NativeFramePose("swing/" + (f - 0x78), CanonicalAnimation.HANG));
            for (int f = 0x8A; f <= 0x8D; f++) poses.put(f, new NativeFramePose("carry/" + (f - 0x8A), CanonicalAnimation.ROLL));
            for (int f = 0x90; f <= 0x93; f++) poses.put(f, new NativeFramePose("hang/" + (f - 0x90), CanonicalAnimation.HANG));
            for (int f = 0x96; f <= 0x9A; f++) poses.put(f, new NativeFramePose("roll/" + (f - 0x96), CanonicalAnimation.ROLL));
            for (int f = 0x31; f <= 0x3C; f++) poses.put(f, new NativeFramePose("gravity-loop/" + (f - 0x31), CanonicalAnimation.ROLL));
            for (int f = 0x49; f <= 0x54; f++) poses.put(f, new NativeFramePose("cage-entry/" + (f - 0x49), CanonicalAnimation.RUN));
            for (int f = 0x5C; f <= 0x62; f++) poses.put(f, new NativeFramePose("pole/" + (f - 0x5C), CanonicalAnimation.HANG));
            for (int f = 0x63; f <= 0x68; f++) poses.put(f, new NativeFramePose("bar/" + (f - 0x63), CanonicalAnimation.HANG));
            for (int f = 0x80; f <= 0x85; f++) poses.put(f, new NativeFramePose("chain/" + (f - 0x80), CanonicalAnimation.HANG));
            for (int f = 0x94; f <= 0x95; f++) poses.put(f, new NativeFramePose("bar-end/" + (f - 0x94), CanonicalAnimation.HANG));
            for (int f = 0xB4; f <= 0xB5; f++) poses.put(f, new NativeFramePose("cutscene-hurt/" + (f - 0xB4), CanonicalAnimation.HURT));
            for (int f = 0xDF; f <= 0xE3; f++) poses.put(f, new NativeFramePose("wall-run/" + (f - 0xDF), CanonicalAnimation.RUN));
            for (int f = 0xE4; f <= 0xEA; f++) poses.put(f, new NativeFramePose("parachute/" + (f - 0xE4), CanonicalAnimation.HANG));
            for (int f = 0xEF; f <= 0xFA; f++) poses.put(f, new NativeFramePose("corkscrew/" + (f - 0xEF), CanonicalAnimation.ROLL));
            poses.put(0x24, new NativeFramePose("bar/release", CanonicalAnimation.WALK));
            poses.put(0xB0, new NativeFramePose("emerald/look-tails", CanonicalAnimation.LOOK_UP));
            poses.put(0xC4, new NativeFramePose("emerald/look", CanonicalAnimation.LOOK_UP));
            poses.put(0xD6, new NativeFramePose("emerald/look-knux", CanonicalAnimation.LOOK_UP));
            poses.put(0xDA, new NativeFramePose("gravity-tube/spin", CanonicalAnimation.ROLL));
            poses.put(0xBA, new NativeFramePose("ride/stand", CanonicalAnimation.WAIT));
            poses.put(0xC0, new NativeFramePose("crane/release", CanonicalAnimation.WAIT));
            poses.put(0xCA, new NativeFramePose("crane/fall", CanonicalAnimation.HURT));
            poses.put(0xCB, new NativeFramePose("hang/crane", CanonicalAnimation.HANG));
            return java.util.Map.copyOf(poses);
        }

        @Override public java.util.Map<Integer, NativeFramePose> getNativeFramePoses() {
            return profile == CharacterProfile.TAILS ? TAILS_POSES : SONIC_KNUCKLES_POSES;
        }

        private static final java.util.Set<PlayerCharacter> CHARACTERS =
                java.util.Set.of(
                        PlayerCharacter.SONIC_ALONE,
                        PlayerCharacter.SONIC_AND_TAILS,
                        PlayerCharacter.TAILS_ALONE,
                        PlayerCharacter.KNUCKLES);

        private static final java.util.Map<Integer, com.openggf.game.AnimationFamilies.Binding> FAMILIES =
                com.openggf.game.AnimationFamilies.load("/animation-families/s3k.json");

        // Creator sheets can author their own pictures in the two legacy slots.
        // Keep those host bindings without exporting the cartridge's unused scripts.
        private static final java.util.Map<Integer, AnimationFamilies.Binding> HOST_FAMILIES = hostFamilies();

        private static java.util.Map<Integer, AnimationFamilies.Binding> hostFamilies() {
            var bindings = new java.util.HashMap<>(FAMILIES);
            for (var slot : java.util.List.of(Sonic3kAnimationIds.BALANCE3, Sonic3kAnimationIds.BALANCE4)) {
                var pose = slot.toCanonical();
                bindings.put(slot.id(), new AnimationFamilies.Binding(pose, pose, FAMILIES.get(slot.id()).phases()));
            }
            return java.util.Map.copyOf(bindings);
        }

        @Override public java.util.Map<Integer, com.openggf.game.AnimationFamilies.Binding> getAnimationFamilies() {
            return switch (profile) {
                case TAILS -> TAILS_FAMILIES;
                case KNUCKLES -> KNUCKLES_FAMILIES;
                case HOST_SONIC -> HOST_FAMILIES;
                case SONIC -> FAMILIES;
            };
        }

        private static final java.util.Map<CanonicalAnimation, CanonicalAnimation> SONIC_COMPATIBILITY =
                buildSonicFallbacks();
        private static final AnimationVocabulary HOST_VOCABULARY =
                new AnimationVocabulary(HOST_FAMILIES, SONIC_COMPATIBILITY);
        private static final AnimationVocabulary SONIC_VOCABULARY =
                new AnimationVocabulary(FAMILIES, SONIC_COMPATIBILITY);
        private static final AnimationVocabulary TAILS_VOCABULARY =
                new AnimationVocabulary(TAILS_FAMILIES, buildTailsFallbacks());
        private static final AnimationVocabulary KNUCKLES_VOCABULARY =
                new AnimationVocabulary(KNUCKLES_FAMILIES, buildKnucklesFallbacks());

        private static java.util.Map<CanonicalAnimation, CanonicalAnimation> buildSonicFallbacks() {
            var map = new java.util.EnumMap<CanonicalAnimation, CanonicalAnimation>(CanonicalAnimation.class);
            for (var binding : FAMILIES.values()) {
                if (binding.animation() != null) map.put(binding.animation(), binding.animation());
            }
            map.putAll(java.util.Map.ofEntries(
                    // S1-specific animations -> nearest S3K Sonic native fallback
                    java.util.Map.entry(CanonicalAnimation.STOP,        CanonicalAnimation.SKID),
                    java.util.Map.entry(CanonicalAnimation.WARP1,       CanonicalAnimation.ROLL),
                    java.util.Map.entry(CanonicalAnimation.WARP2,       CanonicalAnimation.ROLL),
                    java.util.Map.entry(CanonicalAnimation.WARP3,       CanonicalAnimation.ROLL),
                    java.util.Map.entry(CanonicalAnimation.WARP4,       CanonicalAnimation.ROLL),
                    java.util.Map.entry(CanonicalAnimation.FLOAT3,      CanonicalAnimation.FLOAT2),
                    java.util.Map.entry(CanonicalAnimation.FLOAT4,      CanonicalAnimation.FLOAT2),
                    java.util.Map.entry(CanonicalAnimation.LEAP1,       CanonicalAnimation.SPRING),
                    java.util.Map.entry(CanonicalAnimation.LEAP2,       CanonicalAnimation.SPRING),
                    java.util.Map.entry(CanonicalAnimation.SURF,        CanonicalAnimation.WAIT),
                    java.util.Map.entry(CanonicalAnimation.GET_AIR,     CanonicalAnimation.BUBBLE),
                    java.util.Map.entry(CanonicalAnimation.SHRINK,      CanonicalAnimation.DEATH),
                    java.util.Map.entry(CanonicalAnimation.WATER_SLIDE, CanonicalAnimation.HURT_FALL),
                    java.util.Map.entry(CanonicalAnimation.NULL_ANIM,   CanonicalAnimation.BLANK),
                    // Sonic_Balance (sonic3k.asm:22566-22627) turns toward the drop.
                    // AniSonic1D/1E retain S2 frame numbers, not backwards balance art.
                    java.util.Map.entry(CanonicalAnimation.BALANCE3,    CanonicalAnimation.BALANCE),
                    java.util.Map.entry(CanonicalAnimation.BALANCE4,    CanonicalAnimation.BALANCE2),
                    // S2-specific animations not in S3K -> nearest S3K Sonic native fallback
                    java.util.Map.entry(CanonicalAnimation.SLIDE,       CanonicalAnimation.HURT_FALL),
                    java.util.Map.entry(CanonicalAnimation.HURT2,       CanonicalAnimation.HURT),
                    // Tails/Knuckles-only animations -> nearest S3K Sonic native fallback
                    java.util.Map.entry(CanonicalAnimation.GLIDE,       CanonicalAnimation.FLOAT2),
                    java.util.Map.entry(CanonicalAnimation.GLIDE_DROP,  CanonicalAnimation.SPRING),
                    java.util.Map.entry(CanonicalAnimation.GLIDE_LAND,  CanonicalAnimation.WAIT),
                    java.util.Map.entry(CanonicalAnimation.GLIDE_SLIDE, CanonicalAnimation.HURT_FALL),
                    java.util.Map.entry(CanonicalAnimation.TAILS_FLY,   CanonicalAnimation.SPRING),
                    java.util.Map.entry(CanonicalAnimation.TAILS_FLY_ASCEND, CanonicalAnimation.SPRING),
                    java.util.Map.entry(CanonicalAnimation.TAILS_FLY_CARRY, CanonicalAnimation.SPRING),
                    java.util.Map.entry(CanonicalAnimation.TAILS_FLY_CARRY_ASCEND, CanonicalAnimation.SPRING),
                    java.util.Map.entry(CanonicalAnimation.TAILS_FLY_TIRED, CanonicalAnimation.SPRING),
                    java.util.Map.entry(CanonicalAnimation.TAILS_SWIM,  CanonicalAnimation.FLOAT2),
                    java.util.Map.entry(CanonicalAnimation.TAILS_SWIM_ASCEND, CanonicalAnimation.FLOAT2),
                    java.util.Map.entry(CanonicalAnimation.TAILS_SWIM_CARRY, CanonicalAnimation.FLOAT2),
                    java.util.Map.entry(CanonicalAnimation.TAILS_SWIM_TIRED, CanonicalAnimation.FLOAT2),
                    // CD-specific animations -> nearest S3K Sonic native fallback
                    java.util.Map.entry(CanonicalAnimation.PEELOUT,     CanonicalAnimation.RUN),
                    java.util.Map.entry(CanonicalAnimation.GIVE_UP,     CanonicalAnimation.WAIT),
                    java.util.Map.entry(CanonicalAnimation.HANG_POLE,   CanonicalAnimation.HANG2),
                    java.util.Map.entry(CanonicalAnimation.STAND_ROTATE, CanonicalAnimation.FLOAT2),
                    java.util.Map.entry(CanonicalAnimation.RUN_3D,      CanonicalAnimation.RUN),
                    java.util.Map.entry(CanonicalAnimation.ROLL_3D,     CanonicalAnimation.ROLL),
                    java.util.Map.entry(CanonicalAnimation.FALL_AWAY,   CanonicalAnimation.ROLL),
                    java.util.Map.entry(CanonicalAnimation.GROW,        CanonicalAnimation.HURT),
                    java.util.Map.entry(CanonicalAnimation.SHRINK_MINI, CanonicalAnimation.HURT),
                    java.util.Map.entry(CanonicalAnimation.BOOSTER,     CanonicalAnimation.RUN),
                    // Creator homing strike fallbacks
                    java.util.Map.entry(CanonicalAnimation.HOMING_DIVE, CanonicalAnimation.ROLL),
                    java.util.Map.entry(CanonicalAnimation.HOMING_DIVE_FORWARD, CanonicalAnimation.ROLL),
                    java.util.Map.entry(CanonicalAnimation.HOMING_DIVE_FORWARD_UP, CanonicalAnimation.ROLL),
                    java.util.Map.entry(CanonicalAnimation.HOMING_DIVE_UP, CanonicalAnimation.ROLL),
                    java.util.Map.entry(CanonicalAnimation.HOMING_DIVE_FORWARD_DOWN, CanonicalAnimation.ROLL),
                    java.util.Map.entry(CanonicalAnimation.HOMING_DIVE_DOWN, CanonicalAnimation.ROLL)
            ));
            return java.util.Collections.unmodifiableMap(map);
        }

        private static java.util.Map<CanonicalAnimation, CanonicalAnimation> buildTailsFallbacks() {
            // S3K Tails has flight/swim at 0x20-0x28 and Super Transform at 0x29,
            // but lacks BALANCE3/4 (0x1D/0x1E are walk frames), GET_UP, TAILS_CARRIED.
            // Set_PlayerEndingPose (sonic3k.asm:182073-182084) writes $13 to both
            // players. AniTails13 plays $A5/$A6, independently of AniTails12 (blink).
            var map = new java.util.EnumMap<CanonicalAnimation, CanonicalAnimation>(CanonicalAnimation.class);
            map.putAll(SONIC_COMPATIBILITY);
            for (var binding : TAILS_FAMILIES.values()) {
                if (binding.animation() != null) map.put(binding.animation(), binding.animation());
            }
            map.put(CanonicalAnimation.BALANCE3,      CanonicalAnimation.BALANCE);
            map.put(CanonicalAnimation.BALANCE4,      CanonicalAnimation.BALANCE);
            map.put(CanonicalAnimation.GET_UP,        CanonicalAnimation.WAIT);
            map.put(CanonicalAnimation.TAILS_CARRIED, CanonicalAnimation.HANG);
            map.put(CanonicalAnimation.FLY,           CanonicalAnimation.TAILS_FLY);
            map.put(CanonicalAnimation.GLIDE,         CanonicalAnimation.TAILS_FLY);
            return java.util.Collections.unmodifiableMap(map);
        }

        private static java.util.Map<CanonicalAnimation, CanonicalAnimation> buildKnucklesFallbacks() {
            // S3K Knuckles owns 0x20-0x23 (GLIDE / GLIDE_DROP / GLIDE_LAND / GLIDE_SLIDE)
            // and lacks Sonic's TAILS_CARRIED (0x22) and Tails' flight/swim scripts.
            // AniKnuckles0A/0B and AniKnuckles1D/1E retain copy-pasted Sonic frame IDs
            // (0x1D/0x1E index Knuckles' push/glide-drop frames), so BLINK/GET_UP fall
            // back to WAIT and BALANCE3/BALANCE4 fall back to BALANCE.
            var map = new java.util.EnumMap<CanonicalAnimation, CanonicalAnimation>(CanonicalAnimation.class);
            map.putAll(SONIC_COMPATIBILITY);
            for (var binding : KNUCKLES_FAMILIES.values()) {
                if (binding.animation() != null) map.put(binding.animation(), binding.animation());
            }
            map.put(CanonicalAnimation.BLINK,         CanonicalAnimation.WAIT);
            map.put(CanonicalAnimation.GET_UP,        CanonicalAnimation.WAIT);
            map.put(CanonicalAnimation.BALANCE3,      CanonicalAnimation.BALANCE);
            map.put(CanonicalAnimation.BALANCE4,      CanonicalAnimation.BALANCE);
            map.put(CanonicalAnimation.TAILS_CARRIED, CanonicalAnimation.HANG2);
            map.put(CanonicalAnimation.FLY,           CanonicalAnimation.GLIDE);
            map.put(CanonicalAnimation.TAILS_FLY,     CanonicalAnimation.GLIDE);
            map.put(CanonicalAnimation.TAILS_FLY_ASCEND, CanonicalAnimation.GLIDE);
            map.put(CanonicalAnimation.TAILS_FLY_CARRY, CanonicalAnimation.GLIDE);
            map.put(CanonicalAnimation.TAILS_FLY_CARRY_ASCEND, CanonicalAnimation.GLIDE);
            map.put(CanonicalAnimation.TAILS_FLY_TIRED, CanonicalAnimation.GLIDE_DROP);
            return java.util.Collections.unmodifiableMap(map);
        }

        @Override
        public java.util.Set<PlayerCharacter> getPlayableCharacters() { return CHARACTERS; }

        @Override
        public boolean hasSpindash() { return true; }

        @Override
        public boolean hasSuperTransform() { return true; }

        @Override
        public boolean hasHyperTransform() { return true; }

        @Override
        public boolean hasInstaShield() { return true; }

        @Override
        public boolean hasTailsFlight() { return true; }

        @Override
        public boolean hasElementalShields() { return true; }

        @Override
        public boolean hasSidekick() { return true; }

        private AnimationVocabulary vocabulary() {
            return switch (profile) {
                case TAILS -> TAILS_VOCABULARY;
                case KNUCKLES -> KNUCKLES_VOCABULARY;
                case HOST_SONIC -> HOST_VOCABULARY;
                case SONIC -> SONIC_VOCABULARY;
            };
        }

        @Override
        public java.util.Map<CanonicalAnimation, CanonicalAnimation> getAnimationFallbacks() {
            return vocabulary().fallbacks();
        }

        @Override
        public int resolveNativeId(CanonicalAnimation canonical) {
            // CPU recovery asks for the generic flying pose before art is bound.
            if (profile == CharacterProfile.TAILS && canonical == CanonicalAnimation.FLY) {
                canonical = CanonicalAnimation.TAILS_FLY;
            }
            return vocabulary().resolve(canonical);
        }

        @Override
        public com.openggf.sprites.art.PlayerSpriteArtProvider getPlayerArtProvider(
                com.openggf.data.RomByteReader reader) {
            var art = new Sonic3kPlayerArt(reader);
            return art::loadForCharacter;
        }
    }

    private static final class Sonic3kCrossGameDonorProvider implements CrossGameDonorProvider,
            com.openggf.game.internal.DonorLifeArt, com.openggf.game.internal.DonorEffectArt {
        @Override
        public ObjectArtProvider loadEffectArt(Rom rom, com.openggf.sprites.render.ShieldPatternBanks shieldBanks)
                throws IOException {
            return Sonic3kObjectArtProvider.donorEffects(rom, shieldBanks);
        }

        @Override public java.util.Map<Character, com.openggf.game.CharacterPresentation.Image> nameFont(com.openggf.data.Rom rom)
                throws java.io.IOException { return Sonic3kCharacterFont.title(rom); }
        @Override
        public com.openggf.game.CharacterPresentation.SignFrame signBoard(RomByteReader reader, String character) {
            // DPLC_EndSigns frames 1 and 2 each load two adjacent 3x4 pieces.
            int first = switch (character) {
                case "tails" -> 0x38;    // $038B, $044B
                case "knuckles" -> 0x50; // $050B, $05CB
                default -> -1;
            };
            if (first < 0) return null;
            var tiles = com.openggf.util.PatternDecompressor.fromBytes(
                    reader.slice(Sonic3kConstants.ART_UNC_END_SIGNS_ADDR + first * 32, 24 * 32));
            var board = com.openggf.game.presentation.CharacterNameComposer.extract(tiles, 0, 6, 4, 0, 0, 48, 32);
            return new com.openggf.game.CharacterPresentation.SignFrame(board, null);
        }

        @Override
        public FinishArt finishArt(RomByteReader reader, String character) throws IOException {
            if (!"knuckles".equals(character)) return null;
            // Map_ContinueIcons frames 7 and 8 use six tiles each on the fourth palette line.
            var palette = new Palette();
            palette.fromSegaFormat(reader.slice(Sonic3kConstants.CONTINUE_PALETTE_ADDR + 3 * 32, 32));
            try (var channel = com.openggf.data.RomChannel.at(reader, Sonic3kConstants.ART_NEM_CONTINUE_ICONS_ADDR)) {
                var icons = com.openggf.util.PatternDecompressor.fromBytes(
                        com.openggf.data.compression.NemesisReader.decompress(channel));
                return new FinishArt(signBoard(reader, character),
                        new Portrait(java.util.Arrays.copyOfRange(icons, 0x22, 0x2E), palette));
            }
        }

        @Override public int lifeArtAddress(RomByteReader reader, String character) {
            return S3kPlayerArt.forCode(character, GameServices.configuration()).lifeArt;
        }

        @Override
        public java.util.function.BiFunction<AbstractPlayableSprite, com.openggf.game.ShieldType,
                com.openggf.level.objects.ShieldObjectInstance> getShieldFactory() {
            return SHIELD;
        }

        @Override
        public java.util.function.Function<AbstractPlayableSprite,
                com.openggf.level.objects.AbstractObjectInstance> getInstaShieldFactory() {
            return INSTA_SHIELD;
        }

        @Override
        public DonorCapabilities getDonorCapabilities() {
            return Sonic3kDonorCapabilities.DONOR;
        }

        @Override
        public com.openggf.sprites.art.PlayerSpriteArtProvider createPlayerArtProvider(RomByteReader reader) {
            return Sonic3kDonorCapabilities.DONOR.getPlayerArtProvider(reader);
        }

        @Override
        public com.openggf.sprites.art.SpindashDustArtProvider createSpindashDustArtProvider(RomByteReader reader) {
            Sonic3kDustArt dustArt = new Sonic3kDustArt(reader);
            return dustArt::loadForCharacter;
        }

        @Override
        public GameAudioProfile getAudioProfile() {
            return new Sonic3kAudioProfile();
        }

        @Override
        public Palette loadCharacterPalette(RomByteReader reader, String characterCode) {
            int paletteAddr;
            int paletteSize = Palette.PALETTE_SIZE_IN_ROM;
            if ("knuckles".equalsIgnoreCase(characterCode)) {
                paletteAddr = Sonic3kConstants.KNUCKLES_PALETTE_ADDR;
                paletteSize = 32;
            } else {
                paletteAddr = Sonic3kConstants.SONIC_PALETTE_ADDR;
            }
            byte[] data = reader.slice(paletteAddr, paletteSize);
            Palette palette = new Palette();
            palette.fromSegaFormat(data);
            return palette;
        }

        @Override
        public Palette loadHostCompatiblePalette(RomByteReader reader, String characterCode) {
            if (!"knuckles".equalsIgnoreCase(characterCode)) {
                return null;
            }
            byte[] data = reader.slice(Sonic3kConstants.KNUCKLES_S2_PALETTE_ADDR,
                    Palette.PALETTE_SIZE_IN_ROM);
            Palette palette = new Palette();
            palette.fromSegaFormat(data);
            Palette.Color gold = palette.getColor(14);
            Palette.Color idx4 = palette.getColor(4);
            idx4.r = gold.r;
            idx4.g = gold.g;
            idx4.b = gold.b;
            return palette;
        }

        @Override
        public SuperStateController createSuperStateController(AbstractPlayableSprite player) {
            return new Sonic3kSuperStateController(player);
        }

        @Override
        public boolean hasSeparateTailsTailArt() {
            return true;
        }

        @Override
        public SpriteArtSet loadTailsTailArt(RomByteReader reader) throws IOException {
            return new Sonic3kPlayerArt(reader).loadTailsTail();
        }

        @Override
        public SpriteArtSet loadInstaShieldArt(RomByteReader reader) throws IOException {
            Pattern[] tiles = S3kSpriteDataLoader.loadArtTiles(reader,
                    Sonic3kConstants.ART_UNC_INSTA_SHIELD_ADDR,
                    Sonic3kConstants.ART_UNC_INSTA_SHIELD_SIZE);
            List<SpriteMappingFrame> mappings = S3kSpriteDataLoader.loadMappingFrames(
                    reader, Sonic3kConstants.MAP_INSTA_SHIELD_ADDR);
            List<SpriteDplcFrame> dplcs = S3kSpriteDataLoader.loadDplcFrames(
                    reader, Sonic3kConstants.DPLC_INSTA_SHIELD_ADDR);

            if (dplcs.size() > mappings.size()) {
                dplcs = new ArrayList<>(dplcs.subList(0, mappings.size()));
            }
            while (dplcs.size() < mappings.size()) {
                dplcs.add(new SpriteDplcFrame(List.of()));
            }

            int bankSize = S3kSpriteDataLoader.resolveBankSize(dplcs, mappings);
            SpriteAnimationSet animSet = S3kSpriteDataLoader.loadAnimationSet(reader,
                    Sonic3kConstants.ANI_INSTA_SHIELD_ADDR,
                    Sonic3kConstants.ANI_INSTA_SHIELD_COUNT);

            return new SpriteArtSet(tiles, mappings, dplcs,
                    0, Sonic3kConstants.ART_TILE_SHIELD, 1, bankSize, null, animSet);
        }
    }
}
