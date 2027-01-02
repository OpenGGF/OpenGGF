package com.openggf.game.sonic1;

import com.openggf.game.sonic1.events.Sonic1LZWaterEvents;
import com.openggf.game.rewind.RewindSnapshottable;

import com.openggf.platform.HexBytes;
import com.openggf.serialization.EngineMappers;
import static com.openggf.game.sonic1.Sonic1RomProfile.resolve;

import com.openggf.audio.GameAudioProfile;
import com.openggf.game.internal.TeamPreview;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.Game;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.internal.TitleAttractDemo;
import com.openggf.game.internal.LevelDebugPlacementProvider;
import com.openggf.game.sonic1.debug.Sonic1LevelDebugPlacement;
import com.openggf.game.sonic1.attract.Sonic1AttractProgram;
import com.openggf.game.GameOverFlowProvider;
import com.openggf.game.sonic1.audio.Sonic1AudioProfile;
import com.openggf.game.sonic1.events.Sonic1LevelEventManager;
import com.openggf.game.sonic1.dataselect.S1DataSelectImageCacheManager;
import com.openggf.game.sonic1.objects.Sonic1StomperDoorObjectInstance;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.game.sonic1.specialstage.Sonic1SpecialStageProvider;
import com.openggf.game.sonic1.titlescreen.Sonic1TitleScreenManager;
import com.openggf.game.DebugOverlayProvider;
import com.openggf.game.EndingProvider;
import com.openggf.game.GameModule;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.internal.UntrackedEntriesSpawnWhileLive;
import com.openggf.game.LevelInitProfile;
import com.openggf.game.LevelSelectProvider;
import com.openggf.game.LevelState;
import com.openggf.game.ObjectArtProvider;
import com.openggf.game.PhysicsProvider;
import com.openggf.game.RespawnState;
import com.openggf.game.ScrollHandlerProvider;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.WaterDataProvider;
import com.openggf.game.ZoneFeatureProvider;
import com.openggf.game.ZoneRegistry;
import com.openggf.game.dataselect.CrossGameDataSelectPresentations;
import com.openggf.game.dataselect.DataSelectHostProfile;
import com.openggf.game.dataselect.DataSelectPresentationProvider;
import com.openggf.game.startup.DonatedDataSelectWarmupTask;
import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.game.sonic1.resources.Sonic1PlcService;
import com.openggf.game.sonic1.resources.Sonic1RuntimeArtCoordinator;
import com.openggf.game.RuntimeArtCoordinator;
import com.openggf.game.timing.HardwareTimingService;
import com.openggf.game.resources.PlcLifecycleService;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.credits.Sonic1EndingProvider;
import com.openggf.game.sonic1.dataselect.S1DataSelectProfile;
import com.openggf.game.sonic1.dataselect.S1SaveSnapshotProvider;
import com.openggf.game.sonic1.levelselect.Sonic1LevelSelectManager;
import com.openggf.game.sonic1.objects.Sonic1ObjectRegistry;
import com.openggf.game.sonic1.scroll.Sonic1ScrollHandlerProvider;
import com.openggf.game.CheckpointState;
import com.openggf.game.AnimationVocabulary;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.CrossGameDonorProvider;
import com.openggf.game.DonorCapabilities;
import com.openggf.game.GameId;
import com.openggf.game.LevelGamestate;
import com.openggf.game.OscillationManager;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.GameServices;
import com.openggf.game.sonic1.constants.Sonic1AnimationIds;
import com.openggf.game.sonic1.titlecard.Sonic1TitleCardManager;
import com.openggf.game.profiles.trace.TracePlaybackProfile;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.PlaneSwitcherConfig;
import com.openggf.level.objects.TouchResponseTable;
import com.openggf.level.Palette;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SuperStateController;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.Optional;

import static java.security.MessageDigest.getInstance;

/**
 * GameModule implementation for Sonic the Hedgehog 1 (Mega Drive/Genesis).
 */
public class Sonic1GameModule implements com.openggf.game.internal.RetailRomAware, GameModule, com.openggf.game.internal.SpriteTableBuildProfile,
        com.openggf.level.resources.HostedEntryLinkage.Contributor {
    @Override
    public void linkHostedEntryTypes() {
        Sonic1ScrollHandlerProvider.linkHostedEntryTypes();
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                Sonic1.class, Sonic1Level.class, Sonic1ZoneFeatureProvider.class,
                Sonic1ObjectArtProvider.class, Sonic1ObjectArt.class, Sonic1PlayerArt.class,
                Sonic1PatternAnimator.class, Sonic1PaletteCycler.class,
                com.openggf.game.sonic1.audio.Sonic1AudioProfile.class,
                com.openggf.game.sonic1.audio.smps.Sonic1SmpsLoader.class);
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                com.openggf.game.sonic1.objects.bosses.Sonic1GHZBossInstance.class,
                com.openggf.game.sonic1.objects.bosses.Sonic1MZBossInstance.class,
                com.openggf.game.sonic1.objects.bosses.Sonic1SYZBossInstance.class,
                com.openggf.game.sonic1.objects.bosses.Sonic1LZBossInstance.class,
                com.openggf.game.sonic1.objects.bosses.Sonic1SLZBossInstance.class,
                com.openggf.game.sonic1.objects.bosses.Sonic1FZBossInstance.class,
                com.openggf.game.sonic1.objects.bosses.Sonic1ScrapEggmanInstance.class);
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                com.openggf.game.sonic1.objects.Sonic1MonitorObjectInstance.class,
                com.openggf.game.sonic1.objects.Sonic1PlatformObjectInstance.class,
                com.openggf.game.sonic1.objects.Sonic1MovingBlockObjectInstance.class,
                com.openggf.game.sonic1.objects.Sonic1LabyrinthBlockObjectInstance.class,
                com.openggf.game.sonic1.objects.Sonic1ElevatorObjectInstance.class);
    }

    @Override public java.util.List<String> getStockRunCharacters() { return java.util.List.of("sonic"); }

    @Override
    public PlacedRings placedRingEmission() {
        return PlacedRings.OBJECT_SLOTS;
    }

    @Override public boolean lostRingHighPriority() { return false; }


    // OPL_SpawnObj (_inc/ObjPosLoad.asm:257-275) checks the loaded bit
    // only for flagged entries. An unflagged entry goes straight to
    // FindFreeObj on each pass across it, even with an older copy alive.
    private static final UntrackedEntriesSpawnWhileLive UNTRACKED_COPIES =
            new UntrackedEntriesSpawnWhileLive() { };
    private static final Sonic1ObjectPlacementEncoding OBJECT_PLACEMENT_ENCODING =
            new Sonic1ObjectPlacementEncoding();
    private final boolean overseasConsole;
    private final com.openggf.game.internal.CampaignPauseControls campaignPauseControls;

    public Sonic1GameModule() {
        this(true);
    }

    /** Uses the host's console territory. Both verified ROM revisions support multiple territories. */
    @com.openggf.game.EngineOnly
    public Sonic1GameModule(boolean overseasConsole) {
        this.overseasConsole = overseasConsole;
        this.titleScreenProvider = new Sonic1TitleScreenManager(
                overseasConsole, () -> retailRomRevision.isRev00());
        campaignPauseControls = new com.openggf.game.internal.CampaignPauseControls(
                titleScreenProvider::isSlowMotionUnlocked, false);
    }

    private final Sonic1AudioProfile audioProfile = new Sonic1AudioProfile();
    private final SpecialStageProvider specialStageProvider = new Sonic1SpecialStageProvider();
    private final Sonic1LevelEventManager levelEventManager = new Sonic1LevelEventManager();
    private final Sonic1ZoneRegistry zoneRegistry = new Sonic1ZoneRegistry();
    private final Sonic1SwitchManager switchManager = new Sonic1SwitchManager();
    private final Sonic1SwitchStateRewindAdapter switchStateRewindAdapter =
            new Sonic1SwitchStateRewindAdapter();
    private final Sonic1StomperDoorSingletonRewindAdapter stomperDoorSingletonRewindAdapter =
            new Sonic1StomperDoorSingletonRewindAdapter();
    private final Sonic1ConveyorState conveyorState = new Sonic1ConveyorState();
    private final Sonic1FloatingBlockState floatingBlockState = new Sonic1FloatingBlockState();
    private final Sonic1TitleCardManager titleCardProvider = new Sonic1TitleCardManager();
    private final Sonic1TitleScreenManager titleScreenProvider;
    private final Sonic1LevelDebugPlacement levelDebugPlacement = new Sonic1LevelDebugPlacement();
    private final Sonic1LevelSelectManager levelSelectProvider = new Sonic1LevelSelectManager();
    private final S1DataSelectProfile dataSelectHostProfile = new S1DataSelectProfile();
    private final CrossGameDonorProvider donorProvider = new Sonic1CrossGameDonorProvider();
    private DataSelectPresentationProvider dataSelectPresentationProvider;
    private S1DataSelectImageCacheManager dataSelectImageCacheManager;
    private final LevelInitProfile levelInitProfile =
            new Sonic1LevelInitProfile(levelEventManager, switchManager, conveyorState);
    private final PhysicsProvider physicsProvider = new Sonic1PhysicsProvider();
    private final WaterDataProvider waterDataProvider = new Sonic1WaterDataProvider();
    private final Sonic1ModLevelSettingsProvider modLevelSettingsProvider = new Sonic1ModLevelSettingsProvider();
    private final com.openggf.game.preview.TitlePreviewProvider titlePreviewProvider =
            new com.openggf.game.sonic1.titlescreen.Sonic1TitlePreviewProvider();
    private final S1SaveSnapshotProvider saveSnapshotProvider = new S1SaveSnapshotProvider();
    private ScrollHandlerProvider scrollHandlerProvider;
    private ZoneFeatureProvider zoneFeatureProvider;
    private ObjectArtProvider objectArtProvider;
    private ObjectRegistry objectRegistry;
    private Sonic1PlcService plcService;
    private Rom additiveRom;
    private com.openggf.level.rings.RingSpriteSheet additiveRingSheet;
    private final Sonic1ModZoneAdapter modZoneAdapter = new Sonic1ModZoneAdapter(this);

    @Override
    public com.openggf.game.modzone.ModZoneAdapter getModZoneAdapter() { return modZoneAdapter; }

    @Override public com.openggf.game.modzone.ModLevelSettingsProvider getModLevelSettingsProvider() {
        return modLevelSettingsProvider;
    }

    @Override
    public synchronized com.openggf.level.rings.RingSpriteSheet getAdditiveLevelRingSpriteSheet()
            throws java.io.IOException {
        if (additiveRom==null) throw new IllegalStateException("Sonic 1 game has not been created");
        if (additiveRingSheet==null) additiveRingSheet=new Sonic1RingArt(additiveRom).load();
        return additiveRingSheet;
    }

    Palette getAdditiveLevelCharacterPalette() throws java.io.IOException {
        if (additiveRom==null) throw new IllegalStateException("Sonic 1 game has not been created");
        String character=com.openggf.game.session.ActiveGameplayTeamResolver.resolveMainCharacterCode(GameServices.configuration());
        if (CrossGameFeatureProvider.isActive()) {
            Palette donated=GameServices.crossGameFeatures().loadHostCompatiblePalette(character);
            if(donated!=null) return donated.deepCopy();
        }
        return java.util.Objects.requireNonNull(donorProvider.loadCharacterPalette(RomByteReader.fromRom(additiveRom),character)).deepCopy();
    }


    @Override
    public String getIdentifier() {
        return "Sonic1";
    }

    @Override
    public GameId getGameId() {
        return GameId.S1;
    }

    @Override
    public TracePlaybackProfile getTracePlaybackProfile() {
        return TracePlaybackProfile.SONIC_1;
    }

    /**
     * S1 {@code ExItem_Main} loads {@code move.b #7,obTimeFrame(a0)} for the
     * badnik-death explosion (docs/s1disasm/_incObj/24, 27 &amp; 3F
     * Explosions.asm), so the explosion's frame 0 is held 8 game frames — unlike
     * S2/S3K which load {@code 3}. See {@link GameModule#explosionInitialAnimDuration()}.
     */
    @Override
    public int explosionInitialAnimDuration() {
        return 7;
    }

    private com.openggf.data.RetailRomRevision retailRomRevision = com.openggf.data.RetailRomRevision.UNKNOWN;

    private RomByteReader boundRetailReader;
    private Sonic1AttractProgram attractProgram;

    @Override
    public void bindRetailRom(Rom rom) {
        try {
            RomByteReader reader = RomByteReader.fromRom(rom);
            if (reader == boundRetailReader) return;
            if (boundRetailReader != null) {
                throw new IllegalStateException("This Sonic 1 module already belongs to another ROM snapshot; create a new module");
            }
            boundRetailReader = reader;
            retailRomRevision = com.openggf.data.RetailRomRevision.detect(rom);
            audioProfile.bindRetailRom(retailRomRevision);
            if (retailRomRevision.belongsTo(com.openggf.data.RomIdentity.S1)) {
                attractProgram = new Sonic1AttractProgram(reader, retailRomRevision);
            }
        } catch (java.io.IOException error) {
            throw new IllegalStateException("Cannot identify the Sonic 1 ROM", error);
        }
    }

    public com.openggf.data.RetailRomRevision getRetailRomRevision() {
        return retailRomRevision;
    }

    @Override
    public Game createGame(Rom rom) {
        bindRetailRom(rom);
        additiveRom = java.util.Objects.requireNonNull(rom);
        additiveRingSheet = null;
        plcService = new Sonic1PlcService(rom);
        // Fresh level assembly needs fresh feature and art state even on a same-zone reload.
        // The ending also prepares art before the normal onLevelLoad callback.
        zoneFeatureProvider = null;
        objectArtProvider = null;
        return new Sonic1(rom);
    }

    // The module can publish adapters before initZoneFeatures creates this act's water owner.
    private final RewindSnapshottable<Sonic1LZWaterEvents.State> waterEventsAdapter =
            new RewindSnapshottable<>() {
                private Sonic1LZWaterEvents current() {
                    return zoneFeatureProvider instanceof Sonic1ZoneFeatureProvider features
                            ? features.getWaterEvents() : null;
                }

                @Override public String key() { return "s1-water-events"; }
                @Override public Sonic1LZWaterEvents.State capture() {
                    var events = current();
                    return events == null ? Sonic1LZWaterEvents.State.INACTIVE : events.capture();
                }
                @Override public void restore(Sonic1LZWaterEvents.State state) {
                    var events = current();
                    if (events != null) events.restore(state);
                }
            };

    private final com.openggf.game.sonic1.scroll.Sonic1CheckpointScrollRewindAdapter checkpointScrollRewindAdapter =
            new com.openggf.game.sonic1.scroll.Sonic1CheckpointScrollRewindAdapter();

    @Override
    public List<RewindSnapshottable<?>> rewindAdapters() {
        if (plcService == null) {
            return List.of(switchStateRewindAdapter, stomperDoorSingletonRewindAdapter,
                    checkpointScrollRewindAdapter, waterEventsAdapter);
        }
        return List.of(plcService, switchStateRewindAdapter, stomperDoorSingletonRewindAdapter,
                checkpointScrollRewindAdapter, waterEventsAdapter);
    }

    @Override
    public ObjectRegistry createObjectRegistry() {
        if (objectRegistry == null) {
            objectRegistry = new Sonic1ObjectRegistry();
        }
        return objectRegistry;
    }

    @Override
    public com.openggf.level.objects.ObjectPlacementEncoding getObjectPlacementEncoding() {
        return OBJECT_PLACEMENT_ENCODING;
    }

    @Override
    public GameAudioProfile getAudioProfile() {
        return audioProfile;
    }

    @Override
    public TouchResponseTable createTouchResponseTable(RomByteReader romReader) {
        // S1 ReactToItem .sizes table: 36 entries at 0x1B5E4.
        // S1 uses `lea .sizes-2(pc,d0.w)` so effective base is .sizes-2 = 0x1B5E2.
        return new TouchResponseTable(romReader,
                resolve(romReader, Sonic1Constants.TOUCH_SIZES_ADDR), Sonic1Constants.TOUCH_ENTRY_COUNT);
    }

    @Override
    public int getPlaneSwitcherObjectId() {
        // Sonic 1 does not have a dedicated plane switcher object
        return 0;
    }

    @Override
    public int getCheckpointObjectId() {
        return Sonic1ObjectIds.LAMPPOST;
    }

    @Override
    public PlaneSwitcherConfig getPlaneSwitcherConfig() {
        return new PlaneSwitcherConfig((byte) 0, (byte) 0, (byte) 0, (byte) 0);
    }

    @Override
    public LevelEventProvider getLevelEventProvider() {
        return levelEventManager;
    }

    @Override
    public RespawnState createRespawnState() {
        return new CheckpointState();
    }

    @Override
    public LevelState createLevelState() {
        return new LevelGamestate();
    }

    private final GameOverFlowProvider gameOverFlowProvider = new Sonic1GameOverFlowProvider();

    @Override
    public GameOverFlowProvider getGameOverFlowProvider() {
        return gameOverFlowProvider;
    }

    @Override
    public TitleCardProvider getTitleCardProvider() {
        return titleCardProvider;
    }

    @Override
    public com.openggf.game.ContinueScreenProvider createContinueScreenProvider() {
        return new com.openggf.game.sonic1.continuescreen.Sonic1ContinueScreenProvider();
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
    public ZoneRegistry getZoneRegistry() {
        return zoneRegistry;
    }

    @Override
    public SpecialStageProvider getSpecialStageProvider() {
        return specialStageProvider;
    }

    @Override
    public int getSpecialStageCycleCount() {
        return 6;
    }

    @Override
    public int getChaosEmeraldCount() {
        return 6;
    }

    @Override
    public void onNewGameFromTitle(GameStateManager gameState) {
        // S1 PlayLevel (sonic.asm:2278-2281), also reached by LevSel_Level:
        // clear v_lastspecial, v_emeralds and both v_emldlist longwords.
        gameState.configureSpecialStageProgress(gameState.getSpecialStageCount(), gameState.getChaosEmeraldCount());
    }

    @Override
    public ScrollHandlerProvider getScrollHandlerProvider() {
        if (scrollHandlerProvider == null) {
            scrollHandlerProvider = new Sonic1ScrollHandlerProvider();
        }
        return scrollHandlerProvider;
    }

    @Override
    public ZoneFeatureProvider getZoneFeatureProvider() {
        if (zoneFeatureProvider == null) {
            zoneFeatureProvider = new Sonic1ZoneFeatureProvider();
        }
        return zoneFeatureProvider;
    }

    @Override
    public WaterDataProvider getWaterDataProvider() {
        return waterDataProvider;
    }

    @Override
    public DebugOverlayProvider getDebugOverlayProvider() {
        return null;
    }

    @Override
    public LevelSelectProvider getLevelSelectProvider() {
        return levelSelectProvider;
    }

    @Override
    public com.openggf.game.DataSelectProvider getDataSelectProvider() {
        return getDataSelectPresentationProvider();
    }

    @Override
    public DataSelectPresentationProvider getDataSelectPresentationProvider() {
        if (dataSelectPresentationProvider == null) {
            dataSelectPresentationProvider = CrossGameDataSelectPresentations.donated(
                    CrossGameDataSelectPresentations.DONOR_S3K, dataSelectHostProfile);
        }
        return dataSelectPresentationProvider;
    }

    @Override
    public DataSelectHostProfile getDataSelectHostProfile() {
        return dataSelectHostProfile;
    }

    @Override
    public ObjectArtProvider getObjectArtProvider() {
        if (objectArtProvider == null) {
            objectArtProvider = new Sonic1ObjectArtProvider();
        }
        return objectArtProvider;
    }

    @Override
    public void applyPlaneSwitching(AbstractPlayableSprite player) {
        levelEventManager.getLoopManager().update(player);
    }

    @Override
    public RuntimeArtCoordinator createRuntimeArtCoordinator(
            HardwareTimingService timing) {
        return new Sonic1RuntimeArtCoordinator(timing, () -> plcService);
    }

    @Override
    public boolean projectsHudTimerAtPublication() {
        // VBlank_UpdateScreen runs HUD_Update when it publishes the prepared picture
        // (docs/s1disasm/sonic.asm:816-866).
        return retailRomRevision.belongsTo(com.openggf.data.RomIdentity.S1);
    }

    private final com.openggf.game.internal.UnofferedServices unofferedServices =
            new com.openggf.game.internal.UnofferedServices();

    private static final com.openggf.level.objects.ObjectManagerInternalAccess.DynamicDeathDisplay DEATH_DISPLAY =
            com.openggf.sprites.playable.NativePlayableRoutine::isAtOrBeyondDeathForNativeRead;
    private static final com.openggf.game.internal.DyingSolidPushPolicy REV00_DYING_PUSH = () -> true;
    private final com.openggf.game.internal.CreditsDemoInputProfile creditsDemoInput =
            () -> retailRomRevision == com.openggf.data.RetailRomRevision.S1_REV01;
    /**
     * HUD_Flash (_incObj/21 HUD.asm:26-56): bit 3 of v_framebyte picks the red frame, so the labels keep
     * flashing after the act's clock stops. Both releases ship the FixBugs = 0 branch: holding any ring
     * keeps TIME yellow past nine minutes too. The fixed branch would flash TIME with or without rings.
     */
    private static final com.openggf.game.internal.HudWarningPolicyProvider HUD_FLASH =
            new com.openggf.game.internal.HudWarningPolicyProvider() {
                @Override public boolean isFlashFrame(int frame) { return (frame & 8) == 0; }
                // v_timemin stays at 9 once the time runs out, while the engine's clock reads ten minutes.
                @Override public boolean isTimerWarning(int seconds, int rings) { return rings == 0 && seconds >= 9 * 60; }
            };
    private static final com.openggf.game.internal.BubbleWobbleProfile REV00_BUBBLE_WOBBLE =
            (index, defaultOffset) -> index == 0x20 ? 4 : defaultOffset;
    private static final com.openggf.game.internal.NativeFixedLevelObjectPass FIXED_LEVEL_OBJECTS =
            () -> {
                var level = GameServices.levelOrNull();
                if (level == null || level.getObjectManager() == null) return;
                var camera = GameServices.cameraOrNull();
                com.openggf.game.sonic1.objects.Sonic1FixedEndCardSlot.updateFixedPass(
                        level.getObjectManager(), level.getObjectManager().getVblaCounter(),
                        camera == null ? null : camera.getFocusedSprite());
            };
    private final com.openggf.level.render.ZonePictureSource.Factory zonePictures = rom ->
            new com.openggf.level.render.DetachedLevelPictures(0, 0,
                    () -> new Sonic1(rom).buildDetachedPictureLevel(
                            com.openggf.level.LevelData.S1_GREEN_HILL_1.levelIndex()), 512, 512,
            (zone, act) -> {
                // Any act of the public zone registry, for SceneRomArt.levelKit.
                if (zone < 0 || zone >= zoneRegistry.getZoneCount()) return null;
                var acts = zoneRegistry.getLevelDataForZone(zone);
                if (act < 0 || act >= acts.size()) return null;
                int levelIndex = acts.get(act).levelIndex();
                return () -> new Sonic1(rom).buildDetachedPictureLevel(levelIndex);
            }).withBackgrounds((zone, act, kit) -> {
                com.openggf.level.scroll.ZoneScrollHandler scroll = switch (zone) {
                    case 2 -> new com.openggf.game.sonic1.scroll.SwScrlSyz();
                    case 4 -> new com.openggf.game.sonic1.scroll.SwScrlSlz();
                    default -> null;
                };
                return scroll == null ? null : new com.openggf.level.render.DetachedBackground(
                        kit.backdrop().picture(), scroll, act, 512, 512);
            });
    private static final java.util.function.BiFunction<Integer, Integer,
            com.openggf.level.objects.AbstractObjectInstance> WATER_SPLASH =
            com.openggf.game.sonic1.objects.Sonic1SplashObjectInstance::new;

    @SuppressWarnings("unchecked")
    @Override
    public <T> T getGameService(Class<T> type) {
        if (unofferedServices.contains(type)) return null;
        if (type == com.openggf.game.internal.GamePoseSource.class) return type.cast(Sonic1GamePoses.INSTANCE);
        if (type == com.openggf.game.internal.ReadyMadePieces.class) return type.cast(Sonic1ReadyMadePieces.INSTANCE);
        if (type == com.openggf.game.internal.StockActs.class) return type.cast(Sonic1StockActs.INSTANCE);
        if (type == com.openggf.level.objects.creation.CreationSounds.class)
            return type.cast(com.openggf.game.sonic1.audio.Sonic1CreationSounds.SOUNDS);
        if (type == com.openggf.level.objects.DestructionEffects.DestructionConfig.class)
            return type.cast(com.openggf.game.sonic1.objects.badniks.Sonic1DestructionConfig.S1_DESTRUCTION_CONFIG);
        // Sonic_WallSpeedAdjust (_incObj/01 Sonic.asm:540-556): FixBugs=0 skips on
        // the sign alone. The fixed branch adds the cardinal exception.
        if (type == com.openggf.game.internal.GroundWallCheckAngleGate.class) {
            return type.cast(com.openggf.game.internal.GroundWallCheckAngleGate.SIGN_UNLESS_PUBLISHED);
        }
        if (type == UntrackedEntriesSpawnWhileLive.class) return type.cast(UNTRACKED_COPIES);
        if (type == com.openggf.game.internal.CampaignPauseControls.class) {
            // PauseGame (_inc/PauseGame.asm:6-40) reads f_slomocheat, independent of the placement flag.
            return type.cast(campaignPauseControls);
        }
        if (type == com.openggf.game.internal.StoredOrderObjectLayout.class)
            return type.cast(com.openggf.game.internal.StoredOrderObjectLayout.ROM);
        if (type == com.openggf.level.objects.ObjectManagerInternalAccess.DynamicDeathDisplay.class) {
            // ExecuteObjects (_inc/ExecuteObjects.asm:10-15,38-55) samples obRoutine
            // before slot 0. From the pass after a fatal hit, only the first 32
            // slots execute. A frozen solid cannot clear the player's standing bit.
            return type.cast(DEATH_DISPLAY);
        }
        if (type == LevelDebugPlacementProvider.class) return type.cast(levelDebugPlacement);
        if (type == TitleAttractDemo.class) return type.cast(attractProgram);
        if (type == com.openggf.game.internal.ProfileSuperHostRules.class)
            return type.cast(new com.openggf.game.internal.ProfileSuperHostRules(false, true, 0, com.openggf.game.GameId.S1));
        if (type == com.openggf.game.internal.StandingInputPolicy.class)
            return type.cast(com.openggf.game.internal.StandingInputPolicy.UP_FIRST);
        if (type == com.openggf.game.internal.LostRingDisplayProfile.Spin.class)
            return type.cast(com.openggf.game.internal.LostRingDisplayProfile.Spin.CONTINUOUS);
        if (type == com.openggf.data.RetailRomRevision.class) return (T) retailRomRevision;
        if (type == com.openggf.game.internal.DyingSolidPushPolicy.class) {
            return retailRomRevision == com.openggf.data.RetailRomRevision.S1_REV00
                    ? type.cast(REV00_DYING_PUSH) : null;
        }
        if (type == com.openggf.game.internal.CreditsDemoInputProfile.class) {
            return retailRomRevision.belongsTo(com.openggf.data.RomIdentity.S1)
                    ? type.cast(creditsDemoInput) : null;
        }
        if (type == com.openggf.game.internal.HudWarningPolicyProvider.class) return type.cast(HUD_FLASH);
        if (type == com.openggf.game.internal.BubbleWobbleProfile.class) {
            return retailRomRevision == com.openggf.data.RetailRomRevision.S1_REV00
                    ? type.cast(REV00_BUBBLE_WOBBLE) : null;
        }
        if (type == com.openggf.game.internal.ScoreAdditionPolicy.class) {
            if (getClass() != Sonic1GameModule.class
                    || !retailRomRevision.belongsTo(com.openggf.data.RomIdentity.S1)) return null;
            // AddPoints (sub AddPoints.asm:18-58) caps both revisions. Only REV01
            // advances v_scorelife and only the domestic console awards a life.
            // Cont_GotoLevel (sonic.asm:3535-3545) leaves v_scorelife intact.
            return type.cast(retailRomRevision.isRev00()
                    ? com.openggf.game.internal.ScoreAdditionPolicy.RETAIL_CAPPED
                    : overseasConsole
                            ? com.openggf.game.internal.RetailScoreAdditionPolicy.THRESHOLD_ONLY
                            : com.openggf.game.internal.RetailScoreAdditionPolicy.SCORE_LIVES_RETAINED_ON_CONTINUE);
        }
        if (type == com.openggf.game.PlayableSkinDomain.class) {
            return type.cast(new com.openggf.game.PlayableSkinDomain(
                    java.util.Map.of("sonic", Sonic1Constants.SONIC_MAPPING_FRAME_COUNT)));
        }
        if (type == com.openggf.game.resources.PlayerArtTransferPlan.class) {
            int artBase = retailRomRevision == com.openggf.data.RetailRomRevision.S1_REV00
                    ? Sonic1RomProfile.revision00Address(Sonic1Constants.ART_UNC_SONIC_ADDR)
                    : Sonic1Constants.ART_UNC_SONIC_ADDR;
            return type.cast(new com.openggf.game.resources.PlayerArtTransferPlan(
                    java.util.Map.of("sonic", new com.openggf.game.resources.PlayerArtBank(
                            artBase, 0xF000, 0xC800, 0x2E0, -1)),
                    com.openggf.game.resources.PlayerArtTransferPlan.TransferModel.STAGED_FOR_VINT));
        }
        if (type == com.openggf.game.internal.NativeFixedLevelObjectPass.class) {
            // ExecuteObjects walks reserved v_endcard (SST23) before the
            // allocatable v_lvlobjspace (SST32), independently of the zone's
            // DynamicLevelEvents script (_inc/ExecuteObjects.asm:9-30;
            // _Variables.asm:76-85). Authored hosts retain this native pass.
            return type.cast(FIXED_LEVEL_OBJECTS);
        }
        if (type == com.openggf.level.render.ZonePictureSource.Factory.class) {
            // Public zone 0 / act 0 is Green Hill 1; its ROM level index is $80.
            return type.cast(zonePictures);
        }
        if (type == S1DataSelectImageCacheManager.class) return (T) getDataSelectImageCacheManager();
        if (type == Sonic1LevelEventManager.class) return (T) levelEventManager;
        if (type == Sonic1ZoneRegistry.class) return (T) zoneRegistry;
        if (type == Sonic1SwitchManager.class) return (T) switchManager;
        if (type == Sonic1ConveyorState.class) return (T) conveyorState;
        if (type == Sonic1FloatingBlockState.class) return (T) floatingBlockState;
        if (type == Sonic1PlcService.class) return (T) plcService;
        if (type == PlcLifecycleService.class) return (T) plcService;
        return unofferedServices.record(type);
    }

    @Override
    public Optional<DonatedDataSelectWarmupTask> getDonatedDataSelectWarmupTask() {
        S1DataSelectImageCacheManager manager = getDataSelectImageCacheManager();
        if (manager instanceof DonatedDataSelectWarmupTask warmup) {
            return Optional.of(warmup);
        }
        return Optional.empty();
    }

    @Override
    public void onLevelLoad() {
        // Reset oscillation values to Sonic 1 settings.
        // S1 differs from S2 in oscillators 8+ (amplitude, initial values).
        // Reference: docs/s1disasm/_inc/Oscillatory Routines.asm
        OscillationManager.resetForSonic1();
        // Reset switch state for new level (Sonic 1 f_switch array)
        switchManager.reset();
        // Reset v_obj6B singleton flag for SBZ3 StomperDoor
        Sonic1StomperDoorObjectInstance.resetSbz3Flag();
        // Reset conveyor belt state for new level (Sonic 1 f_conveyrev + v_obj63)
        conveyorState.reset();
        // Reset REV01 f_obj56 for every fresh level/restart.
        floatingBlockState.reset();
    }

    @Override
    public void resetModuleScopedState() {
        plcService = null;
        // The next ParallaxManager must start with fresh handlers and checkpoint scroll banks.
        scrollHandlerProvider = null;
        zoneFeatureProvider = null;
        objectArtProvider = null;
    }

    @Override
    public java.util.function.BiFunction<Integer, Integer,
            com.openggf.level.objects.AbstractObjectInstance> getWaterSplashFactory() {
        // S1 LZ splash art from ObjectRenderManager (Object 0x08).
        return WATER_SPLASH;
    }

    @Override
    public PhysicsProvider getPhysicsProvider() {
        return physicsProvider;
    }

    @com.openggf.game.EngineOnly
    public static TeamPreview teamPreview() {
        return TeamPreview.cartridge(GameId.S1, POLICIES.rules(),
                false, new Sonic1CrossGameDonorProvider());
    }

    private static final com.openggf.game.rules.GamePolicies POLICIES =
            new com.openggf.game.rules.GamePolicies(
                    com.openggf.game.rules.GameRules.SONIC_1, com.openggf.game.sonic1.audio.Sonic1AudioRules.RULES);

    @Override
    public com.openggf.game.rules.GamePolicies getPolicies() {
        return POLICIES;
    }

    @Override
    public int getRemappedFeatureZone(int logicalZone, int act, int levelZoneIndex) {
        // S1 SBZ act 3 is loaded from LZ zone data; remap to SBZ for feature lookups
        if (logicalZone == Sonic1ZoneConstants.ZONE_SBZ
                && act == 2
                && levelZoneIndex == Sonic1Constants.ZONE_LZ) {
            return Sonic1Constants.ZONE_SBZ;
        }
        return -1;
    }

    @Override
    public int getRemappedFeatureAct(int logicalZone, int act, int levelZoneIndex) {
        if (logicalZone == Sonic1ZoneConstants.ZONE_SBZ
                && act == 2
                && levelZoneIndex == Sonic1Constants.ZONE_LZ) {
            return 2;
        }
        return -1;
    }

    @Override
    public int getRomAct(int logicalZone, int act, int levelZoneIndex) {
        // Scrap Brain act 3 is the LZ slot's act 4: v_zone=id_LZ, v_act=act4.
        // sonic.asm:2755-2768 enables water for the whole id_LZ slot, and
        // sonic.asm:2779 then picks the SBZ3 underwater palette off act4.
        if (logicalZone == Sonic1ZoneConstants.ZONE_SBZ
                && act == 2
                && levelZoneIndex == Sonic1Constants.ZONE_LZ) {
            return 3;
        }
        // The ROM has no separate Final Zone level id: FZ is SBZ act 3, so
        // v_zone=id_SBZ and v_act reads act3 there. The engine models FZ as its
        // own logical zone whose act index restarts at 0.
        if (logicalZone == Sonic1ZoneConstants.ZONE_FZ) {
            return 2;
        }
        return -1;
    }

    @Override
    public EndingProvider getEndingProvider() {
        return new Sonic1EndingProvider();
    }

    @Override
    public com.openggf.game.save.SaveSnapshotProvider getSaveSnapshotProvider() {
        return saveSnapshotProvider;
    }

    @Override
    public LevelInitProfile getLevelInitProfile() {
        return levelInitProfile;
    }

    @Override
    public boolean hasTrailInvincibilityStars() {
        return true;
    }

    @Override
    public SuperStateController createSuperStateController(AbstractPlayableSprite player) {
        var moves = CrossGameFeatureInternalAccess.movesFor(player);
        if (moves != null) return moves.createSuperStateController(player);
        return null; // Vanilla S1 has no Super Sonic
    }

    @Override
    public DonorCapabilities getDonorCapabilities() {
        return Sonic1DonorCapabilities.INSTANCE;
    }

    @Override
    public CrossGameDonorProvider getCrossGameDonorProvider() {
        return donorProvider;
    }

    private S1DataSelectImageCacheManager getDataSelectImageCacheManager() {
        if (dataSelectImageCacheManager == null) {
            dataSelectImageCacheManager = new WarmupAwareS1DataSelectImageCacheManager(
                    com.openggf.platform.PlatformRuntime.storage().imageCache().resolve("s1"),
                    GameServices.configuration(),
                    this::romSha256,
                    EngineMappers.json());
        }
        return dataSelectImageCacheManager;
    }

    private String romSha256() {
        try {
            Rom rom = GameServices.rom().getRom();
            MessageDigest digest = getInstance("SHA-256");
            return HexBytes.format(digest.digest(rom.readAllBytes()));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to hash Sonic 1 ROM for data select image generation", e);
        }
    }

    public interface S1DataSelectImageWarmup {
        void ensureGenerationStarted();
    }

    private static final class WarmupAwareS1DataSelectImageCacheManager
            extends S1DataSelectImageCacheManager implements S1DataSelectImageWarmup, DonatedDataSelectWarmupTask {

        private WarmupAwareS1DataSelectImageCacheManager(Path cacheRoot,
                                                         com.openggf.configuration.SonicConfigurationService config,
                                                         java.util.function.Supplier<String> romSha256Supplier,
                                                         ObjectMapper mapper) {
            super(cacheRoot, config, romSha256Supplier, mapper);
        }

        @Override
        public void ensureGenerationStarted() {
            super.ensureGenerationStarted();
        }

        @Override
        public void start() {
            ensureGenerationStarted();
        }

        @Override
        public boolean isRunning() {
            return isGenerationRunning();
        }
    }

    /** Lazily-constructed singleton holding S1 donation metadata. */
    private static final class Sonic1DonorCapabilities implements DonorCapabilities {

        static final Sonic1DonorCapabilities INSTANCE = new Sonic1DonorCapabilities();

        @Override public java.util.Map<Integer, NativeFramePose> getNativeFramePoses() {
            return java.util.Map.of(3, new NativeFramePose("wait/fidget", CanonicalAnimation.WAIT));
        }

        private static final java.util.Set<PlayerCharacter> CHARACTERS =
                java.util.Set.of(PlayerCharacter.SONIC_ALONE);

        private static final java.util.Map<Integer, com.openggf.game.AnimationFamilies.Binding> FAMILIES =
                com.openggf.game.AnimationFamilies.load("/animation-families/s1.json");

        @Override public java.util.Map<Integer, com.openggf.game.AnimationFamilies.Binding> getAnimationFamilies() {
            return FAMILIES;
        }

        private static final AnimationVocabulary VOCABULARY =
                new AnimationVocabulary(FAMILIES, buildFallbacks());

        private static java.util.Map<CanonicalAnimation, CanonicalAnimation> buildFallbacks() {
            return DonorCapabilities.buildFallbackMap(
                    Sonic1AnimationIds.values(), Sonic1AnimationIds::toCanonical,
                    java.util.Map.ofEntries(
                            // Shared-family equivalents in S1
                            java.util.Map.entry(CanonicalAnimation.SKID,            CanonicalAnimation.STOP),
                            java.util.Map.entry(CanonicalAnimation.BUBBLE,          CanonicalAnimation.GET_AIR),
                            java.util.Map.entry(CanonicalAnimation.SLIDE,           CanonicalAnimation.WATER_SLIDE),
                            java.util.Map.entry(CanonicalAnimation.HURT_FALL,       CanonicalAnimation.WATER_SLIDE),
                            java.util.Map.entry(CanonicalAnimation.HURT_INTRO,      CanonicalAnimation.WATER_SLIDE),
                            java.util.Map.entry(CanonicalAnimation.HURT2,           CanonicalAnimation.HURT),
                            java.util.Map.entry(CanonicalAnimation.BLANK,           CanonicalAnimation.NULL_ANIM),
                            // Non-native animations -> nearest S1 native fallback
                            java.util.Map.entry(CanonicalAnimation.SPINDASH,        CanonicalAnimation.DUCK),
                            java.util.Map.entry(CanonicalAnimation.BLINK,           CanonicalAnimation.WAIT),
                            java.util.Map.entry(CanonicalAnimation.GET_UP,          CanonicalAnimation.WAIT),
                            java.util.Map.entry(CanonicalAnimation.VICTORY,         CanonicalAnimation.WAIT),
                            java.util.Map.entry(CanonicalAnimation.GLIDE,           CanonicalAnimation.FLOAT2),
                            java.util.Map.entry(CanonicalAnimation.GLIDE_DROP,      CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.GLIDE_LAND,      CanonicalAnimation.WAIT),
                            java.util.Map.entry(CanonicalAnimation.GLIDE_SLIDE,     CanonicalAnimation.PUSH),
                            java.util.Map.entry(CanonicalAnimation.HANG2,           CanonicalAnimation.HANG),
                            java.util.Map.entry(CanonicalAnimation.HANG_POLE,       CanonicalAnimation.HANG),
                            java.util.Map.entry(CanonicalAnimation.TAILS_CARRIED,   CanonicalAnimation.HANG),
                            java.util.Map.entry(CanonicalAnimation.BALANCE2,        CanonicalAnimation.BALANCE),
                            java.util.Map.entry(CanonicalAnimation.BALANCE3,        CanonicalAnimation.BALANCE),
                            java.util.Map.entry(CanonicalAnimation.BALANCE4,        CanonicalAnimation.BALANCE),
                            java.util.Map.entry(CanonicalAnimation.FLY,             CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.TAILS_FLY,       CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.TAILS_FLY_ASCEND, CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.TAILS_FLY_CARRY, CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.TAILS_FLY_CARRY_ASCEND, CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.TAILS_FLY_TIRED, CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.TAILS_SWIM,      CanonicalAnimation.FLOAT2),
                            java.util.Map.entry(CanonicalAnimation.TAILS_SWIM_ASCEND, CanonicalAnimation.FLOAT2),
                            java.util.Map.entry(CanonicalAnimation.TAILS_SWIM_CARRY, CanonicalAnimation.FLOAT2),
                            java.util.Map.entry(CanonicalAnimation.TAILS_SWIM_TIRED, CanonicalAnimation.FLOAT2),
                            java.util.Map.entry(CanonicalAnimation.SUPER_TRANSFORM, CanonicalAnimation.WAIT),
                            java.util.Map.entry(CanonicalAnimation.PEELOUT,         CanonicalAnimation.RUN),
                            java.util.Map.entry(CanonicalAnimation.GIVE_UP,         CanonicalAnimation.WAIT),
                            java.util.Map.entry(CanonicalAnimation.STAND_ROTATE,    CanonicalAnimation.FLOAT2),
                            java.util.Map.entry(CanonicalAnimation.RUN_3D,          CanonicalAnimation.RUN),
                            java.util.Map.entry(CanonicalAnimation.ROLL_3D,         CanonicalAnimation.ROLL),
                            java.util.Map.entry(CanonicalAnimation.FALL_AWAY,       CanonicalAnimation.ROLL),
                            java.util.Map.entry(CanonicalAnimation.GROW,            CanonicalAnimation.HURT),
                            java.util.Map.entry(CanonicalAnimation.SHRINK_MINI,     CanonicalAnimation.HURT),
                            java.util.Map.entry(CanonicalAnimation.BOOSTER,         CanonicalAnimation.RUN),
                            java.util.Map.entry(CanonicalAnimation.HOMING_DIVE,     CanonicalAnimation.ROLL),
                            java.util.Map.entry(CanonicalAnimation.HOMING_DIVE_FORWARD, CanonicalAnimation.ROLL),
                            java.util.Map.entry(CanonicalAnimation.HOMING_DIVE_FORWARD_UP, CanonicalAnimation.ROLL),
                            java.util.Map.entry(CanonicalAnimation.HOMING_DIVE_UP,  CanonicalAnimation.ROLL),
                            java.util.Map.entry(CanonicalAnimation.HOMING_DIVE_FORWARD_DOWN, CanonicalAnimation.ROLL),
                            java.util.Map.entry(CanonicalAnimation.HOMING_DIVE_DOWN, CanonicalAnimation.ROLL)
                    ));
        }

        @Override
        public java.util.Set<PlayerCharacter> getPlayableCharacters() { return CHARACTERS; }

        @Override
        public boolean hasSpindash() { return false; }

        @Override
        public boolean hasSuperTransform() { return false; }

        @Override
        public boolean hasHyperTransform() { return false; }

        @Override
        public boolean hasInstaShield() { return false; }

        @Override
        public boolean hasTailsFlight() { return false; }

        @Override
        public boolean hasElementalShields() { return false; }

        @Override
        public boolean hasSidekick() { return false; }

        @Override
        public java.util.Map<CanonicalAnimation, CanonicalAnimation> getAnimationFallbacks() {
            return VOCABULARY.fallbacks();
        }

        @Override
        public int resolveNativeId(CanonicalAnimation canonical) {
            int familyId = VOCABULARY.resolve(canonical);
            if (familyId >= 0) return familyId;
            return Sonic1AnimationIds.fromCanonical(canonical);
        }

        @Override
        public com.openggf.sprites.art.PlayerSpriteArtProvider getPlayerArtProvider(
                com.openggf.data.RomByteReader reader) {
            var art = new Sonic1PlayerArt(reader);
            return art::loadForCharacter;
        }
    }

    private static final class Sonic1CrossGameDonorProvider implements CrossGameDonorProvider, com.openggf.game.internal.DonorLifeArt {
        @Override public java.util.Map<Character, com.openggf.game.CharacterPresentation.Image> nameFont(com.openggf.data.Rom rom)
                throws java.io.IOException { return Sonic1CharacterFont.title(rom); }
        @Override public int lifeArtAddress(RomByteReader reader, String character) { return resolve(reader, Sonic1Constants.ART_NEM_LIFE_ICON_ADDR); }

        @Override
        public DonorCapabilities getDonorCapabilities() {
            return Sonic1DonorCapabilities.INSTANCE;
        }

        @Override
        public com.openggf.sprites.art.PlayerSpriteArtProvider createPlayerArtProvider(RomByteReader reader) {
            return Sonic1DonorCapabilities.INSTANCE.getPlayerArtProvider(reader);
        }

        @Override
        public GameAudioProfile getAudioProfile() {
            return new Sonic1AudioProfile();
        }

        @Override
        public Palette loadCharacterPalette(RomByteReader reader, String characterCode) {
            int paletteAddr = resolveSonicPaletteAddress(reader);
            byte[] data = reader.slice(paletteAddr, Palette.PALETTE_SIZE_IN_ROM);
            Palette palette = new Palette();
            palette.fromSegaFormat(data);
            return palette;
        }

        @Override
        public Palette loadUnderwaterCharacterPalette(RomByteReader reader, String characterCode) {
            byte[] data = reader.slice(resolve(reader, Sonic1Constants.PAL_LZ_SONIC_UNDERWATER_ADDR),
                    Palette.PALETTE_SIZE_IN_ROM);
            Palette palette = new Palette();
            palette.fromSegaFormat(data);
            return palette;
        }

        private int resolveSonicPaletteAddress(RomByteReader reader) {
            // PalPointers differs between REV00 and REV01. Identify Pal_Sonic by
            // the same destination/size contract used by the native level loader
            // instead of treating the REV00 data address as revision-independent.
            for (int paletteId = 2; paletteId < 10; paletteId++) {
                int entryAddr = resolve(reader, Sonic1Constants.PALETTE_TABLE_ADDR) + paletteId * 8;
                int destination = reader.readU16BE(entryAddr + 4);
                int byteCount = (reader.readU16BE(entryAddr + 6) + 1) * 4;
                if (destination == 0xFB00 && byteCount == Palette.PALETTE_SIZE_IN_ROM) {
                    return reader.readU32BE(entryAddr);
                }
            }
            return resolve(reader, Sonic1Constants.SONIC_PALETTE_ADDR);
        }
    }
}
