package com.openggf.game.sonic2;

import com.openggf.platform.HexBytes;
import com.openggf.serialization.EngineMappers;
import static com.openggf.game.sonic2.Sonic2RomAddresses.address;

import com.openggf.game.internal.DonorSuperSonicArt;
import com.openggf.game.internal.TeamPreview;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.sonic2.slotmachine.CNZPrizeSoundState;
import com.openggf.audio.GameAudioProfile;
import com.openggf.game.Game;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameOverFlowProvider;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.constants.Sonic2ObjectConstants;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.resources.Sonic2PlcService;
import com.openggf.game.resources.PlcLifecycleService;
import com.openggf.game.sonic2.credits.Sonic2EndingProvider;
import com.openggf.game.sonic2.dataselect.S2SaveSnapshotProvider;
import com.openggf.game.sonic2.dataselect.S2DataSelectImageCacheManager;
import com.openggf.game.sonic2.debug.Sonic2DebugModeProvider;
import com.openggf.game.internal.LevelDebugPlacementProvider;
import com.openggf.game.sonic2.debug.Sonic2LevelDebugPlacement;
import com.openggf.game.sonic2.levelselect.Sonic2LevelSelect;
import com.openggf.game.sonic2.objects.BlueBallsObjectInstance;
import com.openggf.game.sonic2.objects.BonusBlockObjectInstance;
import com.openggf.game.sonic2.objects.MTZLongPlatformObjectInstance;
import com.openggf.game.sonic2.objects.SmashableGroundObjectInstance;
import com.openggf.game.sonic2.objects.Sonic2ObjectRegistry;
import com.openggf.game.sonic2.scroll.Sonic2Ripple;
import com.openggf.game.sonic2.scroll.Sonic2ScrollHandlerProvider;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic2.titlecard.TitleCardManager;
import com.openggf.game.sonic2.titlescreen.TitleScreenManager;
import com.openggf.game.AnimationVocabulary;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.CheckpointState;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.CrossGameDonorProvider;
import com.openggf.game.DonorCapabilities;
import com.openggf.game.EndingProvider;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic2.constants.Sonic2AnimationIds;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.WaterDataProvider;
import com.openggf.game.LevelInitProfile;
import com.openggf.game.LevelGamestate;
import com.openggf.game.OscillationManager;
import com.openggf.game.PhysicsProvider;
import com.openggf.game.LevelSelectProvider;
import com.openggf.game.LevelState;
import com.openggf.game.RespawnState;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.ZoneRegistry;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.ScrollHandlerProvider;
import com.openggf.game.ZoneFeatureProvider;
import com.openggf.game.RomOffsetProvider;
import com.openggf.game.DebugModeProvider;
import com.openggf.game.DebugOverlayProvider;
import com.openggf.game.GameId;
import com.openggf.game.ObjectArtProvider;
import com.openggf.game.ZoneArtProvider;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.dataselect.CrossGameDataSelectPresentations;
import com.openggf.game.dataselect.DataSelectHostProfile;
import com.openggf.game.dataselect.DataSelectPresentationProvider;
import com.openggf.game.startup.DonatedDataSelectWarmupTask;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.timing.Sonic2LevelMusicScheduler;
import com.openggf.game.sonic2.dataselect.S2DataSelectProfile;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.PlaneSwitcherConfig;
import com.openggf.level.objects.TouchResponseTable;
import com.openggf.level.Palette;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableNativeFloorReset;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.SuperStateController;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.Optional;

import static java.security.MessageDigest.getInstance;

public class Sonic2GameModule implements GameModule, com.openggf.game.internal.SpriteTableBuildProfile,
        com.openggf.game.internal.RetailRomAware,
        com.openggf.level.resources.HostedEntryLinkage.Contributor {
    @Override
    public void linkHostedEntryTypes() {
        Sonic2ScrollHandlerProvider.linkHostedEntryTypes();
        Sonic2.linkHostedEntryTypes();
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                com.openggf.game.sonic2.objects.bosses.Sonic2CPZBossInstance.class,
                com.openggf.game.sonic2.objects.bosses.Sonic2ARZBossInstance.class,
                com.openggf.game.sonic2.objects.bosses.Sonic2CNZBossInstance.class,
                com.openggf.game.sonic2.objects.bosses.Sonic2HTZBossInstance.class,
                com.openggf.game.sonic2.objects.bosses.Sonic2MCZBossInstance.class,
                com.openggf.game.sonic2.objects.bosses.Sonic2OOZBossInstance.class,
                com.openggf.game.sonic2.objects.bosses.Sonic2MTZBossInstance.class,
                com.openggf.game.sonic2.objects.bosses.Sonic2WFZBossInstance.class,
                com.openggf.game.sonic2.objects.bosses.Sonic2DEZEggmanInstance.class,
                com.openggf.game.sonic2.objects.bosses.Sonic2DeathEggRobotInstance.class);
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                com.openggf.game.sonic2.objects.MonitorObjectInstance.class,
                com.openggf.game.sonic2.objects.ARZPlatformObjectInstance.class,
                com.openggf.game.sonic2.objects.CPZPlatformObjectInstance.class,
                com.openggf.game.sonic2.objects.ElevatorObjectInstance.class,
                com.openggf.game.sonic2.objects.CollapsingPlatformObjectInstance.class,
                com.openggf.game.sonic2.objects.MTZLongPlatformObjectInstance.class);
    }

    @Override public java.util.List<String> getStockRunCharacters() { return java.util.List.of("sonic", "tails"); }
    @Override
    public PlacedRings placedRingEmission() {
        return PlacedRings.BEFORE_OBJECT_BUCKETS;
    }

    @Override public PlacedRingY placedRingY() { return PlacedRingY.MASK_11_BEFORE_BIAS; }
    @Override public boolean lostRingHighPriority() { return false; }


    private static final com.openggf.game.common.CommonObjectPlacementEncoding OBJECT_PLACEMENT_ENCODING =
            new com.openggf.game.common.CommonObjectPlacementEncoding();
    private final CNZPrizeSoundState cnzPrizeSoundState =
            new CNZPrizeSoundState();
    private final Sonic2BadnikChain badnikChain = new Sonic2BadnikChain();
    private final com.openggf.game.sonic2.objects.Sonic2RaceSwapApplier raceSwaps = new com.openggf.game.sonic2.objects.Sonic2RaceSwapApplier();
    private final GameAudioProfile audioProfile = new Sonic2AudioProfile();
    private final Sonic2LevelEventManager levelEventManager = new Sonic2LevelEventManager();
    private final Sonic2PlayerArtModeAuthority playerArtModeAuthority = () ->
            Sonic2PlayerArtModeAuthority.onePlayer(levelEventManager.getPlayerCharacter()).initialLifePlc();
    private static final com.openggf.game.internal.UntrackedEntriesSpawnWhileLive UNTRACKED_COPIES =
            new com.openggf.game.internal.UntrackedEntriesSpawnWhileLive() { };
    private final Sonic2ZoneRegistry zoneRegistry = new Sonic2ZoneRegistry();
    private final com.openggf.game.sonic2.debug.Sonic2SpecialStageSpriteDebug specialStageSpriteDebug =
            new com.openggf.game.sonic2.debug.Sonic2SpecialStageSpriteDebug();
    private final com.openggf.game.sonic2.specialstage.Sonic2SpecialStageManager specialStageManager =
            new com.openggf.game.sonic2.specialstage.Sonic2SpecialStageManager(specialStageSpriteDebug);
    private final SpecialStageProvider specialStageProvider = new Sonic2SpecialStageProvider(specialStageManager);
    private final DebugModeProvider debugModeProvider =
            new Sonic2DebugModeProvider(specialStageManager, specialStageSpriteDebug);
    private final Sonic2LevelMusicScheduler levelMusicScheduler =
            new Sonic2LevelMusicScheduler();
    private final LevelInitProfile levelInitProfile = new Sonic2LevelInitProfile(
            levelEventManager, playerArtModeAuthority, levelMusicScheduler);
    private final TitleCardManager titleCardProvider = new TitleCardManager();
    private final Sonic2Ripple ripple = Sonic2Ripple.live();
    private final TitleScreenManager titleScreenProvider = new TitleScreenManager(null, ripple);
    private final com.openggf.game.sonic2.options.Sonic2NativeModeProvider nativeModes =
            new com.openggf.game.sonic2.options.Sonic2NativeModeProvider();
    private final com.openggf.game.internal.CampaignPauseControls campaignPauseControls =
            new com.openggf.game.internal.CampaignPauseControls(nativeModes.optionsState()::isSlowMotionUnlocked, true);
    private final Sonic2LevelSelect levelSelectProvider = new Sonic2LevelSelect();
    private final Sonic2LevelDebugPlacement levelDebugPlacement = new Sonic2LevelDebugPlacement();
    private final S2DataSelectProfile dataSelectHostProfile = new S2DataSelectProfile(this::getZoneRegistry);
    private final CrossGameDonorProvider donorProvider = new Sonic2CrossGameDonorProvider();
    private final Sonic2ModZoneAdapter modZoneAdapter = new Sonic2ModZoneAdapter(this);
    private DataSelectPresentationProvider dataSelectPresentationProvider;
    private S2DataSelectImageCacheManager dataSelectImageCacheManager;
    private Sonic2ObjectArtProvider objectArtProvider;
    private Sonic2ZoneFeatureProvider zoneFeatureProvider;
    private PhysicsProvider physicsProvider;
    private final WaterDataProvider waterDataProvider = new Sonic2WaterDataProvider();
    private final ZoneArtProvider zoneArtProvider = new Sonic2ZoneArtProvider();
    private final Sonic2ModLevelSettingsProvider modLevelSettingsProvider = new Sonic2ModLevelSettingsProvider();
    private final com.openggf.game.preview.TitlePreviewProvider titlePreviewProvider =
            new com.openggf.game.sonic2.titlescreen.Sonic2TitlePreviewProvider();
    private final S2SaveSnapshotProvider saveSnapshotProvider = new S2SaveSnapshotProvider();
    private ScrollHandlerProvider scrollHandlerProvider;
    private Sonic2RomOffsetProvider romOffsetProvider;
    private com.openggf.data.RetailRomRevision romOffsetRevision;
    private ObjectRegistry objectRegistry;
    private Rom activeRom;
    private com.openggf.game.sonic2.attract.Sonic2AttractProgram attractProgram;
    private RomByteReader boundRetailReader;
    private Sonic2RevisionProfile revisionProfile = Sonic2RevisionProfile.COMPATIBLE;
    private com.openggf.level.rings.RingSpriteSheet additiveRingSheet;
    private Sonic2PlcService plcService;

    @Override
    public String getIdentifier() {
        return "Sonic2";
    }

    @Override
    public int getTailsTailVramBase() {
        return Sonic2Constants.ART_TILE_TAILS_TAILS;
    }

    @Override
    public GameId getGameId() {
        return GameId.S2;
    }

    @Override
    public com.openggf.game.profiles.trace.TracePlaybackProfile getTracePlaybackProfile() {
        return com.openggf.game.profiles.trace.TracePlaybackProfile.SONIC_2;
    }

    @Override
    public Game createGame(Rom rom) {
        bindRetailRom(rom);
        activeRom = java.util.Objects.requireNonNull(rom, "rom");
        additiveRingSheet = null;
        plcService = new Sonic2PlcService(rom);
        return new Sonic2(rom);
    }

    @Override
    public void bindRetailRom(Rom rom) {
        try {
            RomByteReader reader = RomByteReader.fromRom(java.util.Objects.requireNonNull(rom, "rom"));
            if (boundRetailReader == reader) return;
            if (boundRetailReader != null) {
                throw new IllegalStateException("A Sonic 2 module belongs to one ROM snapshot; create a new module");
            }
            boundRetailReader = reader;
            // Lock-on modules own independent patches and behavior profiles.
            if (getClass() == Sonic2GameModule.class) {
                revisionProfile = new Sonic2RevisionProfile(com.openggf.data.RetailRomRevision.detect(reader));
            }
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException("Cannot bind Sonic 2 retail ROM", failure);
        }
    }

    public com.openggf.data.RetailRomRevision retailRevision() { return revisionProfile.revision(); }

    @Override
    public synchronized com.openggf.level.rings.RingSpriteSheet getAdditiveLevelRingSpriteSheet()
            throws java.io.IOException {
        if (activeRom == null) throw new IllegalStateException("Sonic 2 game has not been created");
        if (additiveRingSheet == null) {
            additiveRingSheet = new Sonic2RingArt(activeRom, RomByteReader.fromRom(activeRom)).load();
        }
        return additiveRingSheet;
    }

    /** Host-owned character line used by ROM-backed additive S2 zones. */
    Palette getAdditiveLevelCharacterPalette() throws java.io.IOException {
        if (activeRom == null) throw new IllegalStateException("Sonic 2 game has not been created");
        String mainCharacter = ActiveGameplayTeamResolver.resolveMainCharacterCode(
                GameServices.configuration());
        if (CrossGameFeatureProvider.isActive()) {
            Palette hostCompatible = GameServices.crossGameFeatures()
                    .loadHostCompatiblePalette(mainCharacter);
            if (hostCompatible != null) {
                return hostCompatible.deepCopy();
            }
        }
        Palette palette = donorProvider.loadCharacterPalette(
                RomByteReader.fromRom(activeRom), mainCharacter);
        return java.util.Objects.requireNonNull(palette, "active character palette").deepCopy();
    }

    @Override
    public com.openggf.game.modzone.ModZoneAdapter getModZoneAdapter() {
        return modZoneAdapter;
    }

    @Override public com.openggf.game.modzone.ModLevelSettingsProvider getModLevelSettingsProvider() {
        return modLevelSettingsProvider;
    }

    @Override
    public List<com.openggf.game.rewind.RewindSnapshottable<?>> rewindAdapters() {
        return plcService == null
                ? List.of(levelMusicScheduler, cnzPrizeSoundState, badnikChain, raceSwaps)
                : List.of(plcService, levelMusicScheduler, cnzPrizeSoundState, badnikChain, raceSwaps);
    }

    @Override
    public ObjectRegistry createObjectRegistry() {
        if (objectRegistry == null) {
            objectRegistry = new Sonic2ObjectRegistry();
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
        return new TouchResponseTable(romReader,
                Sonic2RomAddresses.address(romReader, Sonic2ObjectConstants.TOUCH_SIZES_ADDR),
                Sonic2ObjectConstants.TOUCH_ENTRY_COUNT);
    }

    @Override
    public int getPlaneSwitcherObjectId() {
        return Sonic2ObjectIds.LAYER_SWITCHER;
    }

    @Override
    public int getCheckpointObjectId() {
        return Sonic2ObjectIds.CHECKPOINT;
    }

    @Override
    public PlaneSwitcherConfig getPlaneSwitcherConfig() {
        return new PlaneSwitcherConfig(
                Sonic2ObjectConstants.PATH0_TOP_SOLID_BIT,
                Sonic2ObjectConstants.PATH0_LRB_SOLID_BIT,
                Sonic2ObjectConstants.PATH1_TOP_SOLID_BIT,
                Sonic2ObjectConstants.PATH1_LRB_SOLID_BIT);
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

    @Override
    public TitleCardProvider getTitleCardProvider() {
        return titleCardProvider;
    }

    @Override
    public com.openggf.level.objects.ObjectInstance createNativeSpring(
            com.openggf.level.objects.ObjectSpawn spawn,
            String name,
            com.openggf.level.objects.mod.NativeSpringRecipe recipe) {
        return switch (recipe.sideEntry()) {
            case NATIVE_ONLY -> new com.openggf.game.sonic2.objects.SpringObjectInstance(spawn, name);
            case ROLLING_APPROACH_PRESERVE_MOMENTUM ->
                    new com.openggf.game.sonic2.objects.Sonic2RollingSideEntryUpSpring(spawn, name);
        };
    }

    private final GameOverFlowProvider gameOverFlowProvider = new Sonic2GameOverFlowProvider();

    @Override
    public GameOverFlowProvider getGameOverFlowProvider() {
        return gameOverFlowProvider;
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
        return 7;
    }

    @Override
    public int getChaosEmeraldCount() {
        return 7;
    }

    @Override
    public ScrollHandlerProvider getScrollHandlerProvider() {
        if (scrollHandlerProvider == null) {
            scrollHandlerProvider = new Sonic2ScrollHandlerProvider(false, ripple);
        }
        return scrollHandlerProvider;
    }

    // Lazily cached — same instance across level loads. Reset via module replacement.
    @Override
    public ZoneFeatureProvider getZoneFeatureProvider() {
        if (zoneFeatureProvider == null) {
            zoneFeatureProvider = new Sonic2ZoneFeatureProvider();
        }
        return zoneFeatureProvider;
    }

    @Override
    public WaterDataProvider getWaterDataProvider() {
        return waterDataProvider;
    }

    @Override
    public RomOffsetProvider getRomOffsetProvider() {
        var revision = retailRevision();
        if (romOffsetProvider == null || romOffsetRevision != revision) {
            romOffsetProvider = new Sonic2RomOffsetProvider(revision);
            romOffsetRevision = revision;
        }
        return romOffsetProvider;
    }

    // Module-owned instance so special-stage debug/controller state stays coherent.
    @Override
    public DebugModeProvider getDebugModeProvider() {
        return debugModeProvider;
    }

    @Override
    public DebugOverlayProvider getDebugOverlayProvider() {
        // Debug overlay content is currently handled by the generic DebugRenderer
        // Future: Create Sonic2DebugOverlayProvider for game-specific overlay content
        return null;
    }

    @Override
    public ZoneArtProvider getZoneArtProvider() {
        return zoneArtProvider;
    }

    private static void resetFloorAnimation(AbstractPlayableSprite player) {
        // Sonic_ResetOnFloor_Part3 and Tails_ResetOnFloor_Part3
        // (s2.asm:38142-38154,41033-41052) replace Hang2 with Walk.
        if (player.getAnimationId() == Sonic2AnimationIds.HANG2.id()) {
            player.setAnimationId(Sonic2AnimationIds.WALK);
        }
    }

    private final com.openggf.game.internal.UnofferedServices unofferedServices =
            new com.openggf.game.internal.UnofferedServices();

    private static final com.openggf.level.objects.ObjectManagerInternalAccess.DynamicDeathDisplay DEATH_DISPLAY =
            com.openggf.sprites.playable.NativePlayableRoutine::isAtOrBeyondDeathForNativeRead;
    private static final PlayableNativeFloorReset.AnimationPolicy FLOOR_ANIMATION =
            Sonic2GameModule::resetFloorAnimation;
    private final com.openggf.level.render.ZonePictureSource.Factory zonePictures = rom ->
            new com.openggf.level.render.DetachedLevelPictures(1, 0,
                    () -> new Sonic2(rom).buildDetachedLevel(
                            com.openggf.level.LevelData.CHEMICAL_PLANT_1.levelIndex()), 512, 512,
            (zone, act) -> {
                // Any act of the public zone registry, for SceneRomArt.levelKit.
                if (zone < 0 || zone >= zoneRegistry.getZoneCount()) return null;
                var acts = zoneRegistry.getLevelDataForZone(zone);
                if (act < 0 || act >= acts.size()) return null;
                int levelIndex = acts.get(act).levelIndex();
                return () -> new Sonic2(rom).buildDetachedLevel(levelIndex);
            }).withBackgrounds((zone, act, kit) -> {
                var tables = new com.openggf.game.sonic2.scroll.ParallaxTables(rom);
                com.openggf.level.scroll.ZoneScrollHandler scroll = switch (zone) {
                    case 0 -> new com.openggf.game.sonic2.scroll.SwScrlEhz(tables);
                    case 1 -> new com.openggf.game.sonic2.scroll.SwScrlCpz(tables);
                    case 5 -> new com.openggf.game.sonic2.scroll.SwScrlMcz(tables, () -> false);
                    default -> null;
                };
                return scroll == null ? null : new com.openggf.level.render.DetachedBackground(
                        kit.backdrop().picture(), scroll, act, 512, 512);
            });

    @SuppressWarnings("unchecked")
    @Override
    public <T> T getGameService(Class<T> type) {
        if (unofferedServices.contains(type)) return null;
        if (type == com.openggf.game.internal.ReadyMadePieces.class) return type.cast(Sonic2ReadyMadePieces.INSTANCE);
        if (type == com.openggf.game.internal.StockActs.class) return type.cast(Sonic2StockActs.INSTANCE);
        if (type == com.openggf.level.objects.creation.CreationSounds.class)
            return type.cast(com.openggf.game.sonic2.audio.Sonic2CreationSounds.SOUNDS);
        if (type == com.openggf.level.objects.DestructionEffects.DestructionConfig.class)
            return type.cast(com.openggf.game.sonic2.objects.badniks.Sonic2BadnikConfig.DESTRUCTION);
        // Obj01_CheckWallsOnGround (s2.asm:36817-36834) and Obj02_CheckWallsOnGround
        // (s2.asm:39835-39852): fixBugs=0 omits the fixed branch's cardinal exception.
        // Lock-on Knuckles uses the same test (docs/kis2disasm/s2.asm:39390-39397).
        if (type == com.openggf.game.internal.GroundWallCheckAngleGate.class) {
            return type.cast(com.openggf.game.internal.GroundWallCheckAngleGate.SIGN_UNLESS_PUBLISHED);
        }
        if (type == com.openggf.game.internal.NativeLetteringSource.class) {
            return type.cast(Sonic2NativeLettering.INSTANCE);
        }
        if (type == com.openggf.game.internal.CampaignPauseControls.class) {
            // PauseGame (s2.asm:1571-1617) uses Slow_motion_flag and Start from either pad.
            return type.cast(campaignPauseControls);
        }
        if (type == com.openggf.game.internal.StageRingTouchOrder.class) {
            // TouchResponse (s2.asm:85174-85185) and the lock-on TouchResponse
            // (docs/kis2disasm/s2.asm:88424-88434) call Touch_Rings first.
            return type.cast(com.openggf.game.internal.StageRingTouchOrder.BEFORE_OBJECTS);
        }
        // ChkLoadObj skips a live placement only through its saved bit.
        // Untracked records go straight to AllocateObject in both versions
        // (s2.asm:33598-33610, docs/kis2disasm/s2.asm:35228-35240).
        if (type == com.openggf.game.internal.UntrackedEntriesSpawnWhileLive.class)
            return type.cast(UNTRACKED_COPIES);
        if (type == com.openggf.game.internal.StoredOrderObjectLayout.class)
            return type.cast(com.openggf.game.internal.StoredOrderObjectLayout.ROM);
        if (type == LevelDebugPlacementProvider.class) return type.cast(levelDebugPlacement);
        if (type == com.openggf.level.objects.ObjectManagerInternalAccess.DynamicDeathDisplay.class) {
            // RunObjects (s2.asm:29805-29822) checks the primary routine before
            // dispatch. RunObjectsWhenPlayerIsDead (s2.asm:29854-29860) still
            // executes the reserved slots. The two-player runtime omits this policy.
            return type.cast(DEATH_DISPLAY);
        }
        if (type == com.openggf.game.internal.ProfileSuperHostRules.class)
            return type.cast(new com.openggf.game.internal.ProfileSuperHostRules(false, false, 0, com.openggf.game.GameId.S2));
        if (type == com.openggf.game.internal.BadnikChainPolicy.class) return type.cast(badnikChain);
        if (type == PlayableNativeFloorReset.AnimationPolicy.class) {
            return type.cast(FLOOR_ANIMATION);
        }
        if (type == com.openggf.game.arena.RaceSwapApplier.class) return type.cast(raceSwaps);
        if (type == com.openggf.game.PlayableSkinDomain.class) {
            return type.cast(new com.openggf.game.PlayableSkinDomain(
                    java.util.Map.of("sonic", 214, "tails", 139)));
        }
        if (type == com.openggf.game.resources.PlayerArtTransferPlan.class) {
            return type.cast(new com.openggf.game.resources.PlayerArtTransferPlan(java.util.Map.of(
                    "sonic", new com.openggf.game.resources.PlayerArtBank(
                            Sonic2Constants.ART_UNC_SONIC_ADDR, 0xF000, -1, 0, -1),
                    "tails", new com.openggf.game.resources.PlayerArtBank(
                            Sonic2Constants.ART_UNC_TAILS_ADDR, 0xF400, -1, 0, -1),
                    "tails-tails", new com.openggf.game.resources.PlayerArtBank(
                            Sonic2Constants.ART_UNC_TAILS_ADDR, 0xF600, -1, 0, -1)),
                    com.openggf.game.resources.PlayerArtTransferPlan.TransferModel.QUEUED_FOR_VBLANK));
        }
        if (type == com.openggf.game.internal.StandingInputPolicy.class)
            return type.cast(com.openggf.game.internal.StandingInputPolicy.UP_FIRST);
        if (type == com.openggf.data.RetailRomRevision.class) return type.cast(retailRevision());
        if (type == Sonic2RevisionProfile.class) return type.cast(revisionProfile);
        if (type == Sonic2Ripple.class) return type.cast(ripple);
        boolean verifiedStock = getClass() == Sonic2GameModule.class
                && revisionProfile.revision().belongsTo(com.openggf.data.RomIdentity.S2);
        if (type == com.openggf.game.internal.TitleAttractDemo.class) {
            if (!verifiedStock) return null;
            if (attractProgram == null) {
                try {
                    attractProgram = new com.openggf.game.sonic2.attract.Sonic2AttractProgram(
                            boundRetailReader, nativeModes.overseasGraphics());
                } catch (java.io.IOException failure) {
                    throw new java.io.UncheckedIOException("Cannot read the native title demo", failure);
                }
            }
            return type.cast(attractProgram);
        }
        if (type == com.openggf.game.internal.RingCollectionPolicy.class)
            return verifiedStock ? type.cast(revisionProfile) : null;
        // AddPoints (s2.asm:87804-87822) advances Next_Extra_life_score once.
        // Extra_life_flags belongs to ring collection. ContinueScreen (s2.asm:10410-10425) resets the score threshold.
        if (type == com.openggf.game.internal.ScoreAdditionPolicy.class)
            return verifiedStock
                    ? type.cast(com.openggf.game.internal.RetailScoreAdditionPolicy.SCORE_LIVES) : null;
        if (type == com.openggf.game.nativemenu.NativeTitleModeProvider.class
                || type == com.openggf.game.sonic2.options.Sonic2NativeModeProvider.class) return type.cast(nativeModes);
        if (type == com.openggf.level.render.ZonePictureSource.Factory.class) {
            // Public ZoneRegistry zone 1 / act 0 is CPZ1. Level index 2 resolves ROM zone $0D.
            return type.cast(zonePictures);
        }
        if (type == com.openggf.game.internal.NativeLostRingLifetime.class)
            return type.cast(com.openggf.game.internal.NativeLostRingLifetime.DELETE_OFFSCREEN_ON_FLOOR_PROBE);
        if (type == CNZPrizeSoundState.class) return (T) cnzPrizeSoundState;
        if (type == S2DataSelectImageCacheManager.class) return (T) getDataSelectImageCacheManager();
        if (type == Sonic2LevelEventManager.class) return (T) levelEventManager;
        if (type == Sonic2ZoneRegistry.class) return (T) zoneRegistry;
        if (type == com.openggf.game.sonic2.debug.Sonic2SpecialStageSpriteDebug.class)
            return (T) specialStageSpriteDebug;
        if (type == com.openggf.game.sonic2.specialstage.Sonic2SpecialStageManager.class)
            return (T) specialStageManager;
        if (type == Sonic2PlcService.class) return (T) plcService;
        if (type == PlcLifecycleService.class) return (T) plcService;
        return unofferedServices.record(type);
    }

    @Override
    public Optional<DonatedDataSelectWarmupTask> getDonatedDataSelectWarmupTask() {
        S2DataSelectImageCacheManager manager = getDataSelectImageCacheManager();
        if (manager instanceof DonatedDataSelectWarmupTask warmup) {
            return Optional.of(warmup);
        }
        return Optional.empty();
    }

    // Resolve each reset owner when the module is built. On a cartridge
    // change the previous game must keep its oscillators and counters
    // until the frame thread actually publishes this world.
    private final List<Runnable> levelResets = List.of(
            OscillationManager::reset,
            BlueBallsObjectInstance::resetGlobalState,
            BonusBlockObjectInstance::resetGroupCounters,
            ButtonVineTriggerManager::reset,
            // Level RAM clearing includes Chain_Bonus_counter (s2.asm:4807-4811).
            badnikChain::reset,
            MTZLongPlatformObjectInstance::resetGlobalState,
            cnzPrizeSoundState::resetForMissingSnapshot);

    @Override
    public void onLevelLoad() {
        for (var reset : levelResets) reset.run();
    }

    @Override
    public void resetModuleScopedState() {
        plcService = null;
        attractProgram = null;
        ripple.clear();
        // A new parallax owner needs fresh handlers, background camera and dynamic HTZ art.
        scrollHandlerProvider = null;
    }

    @Override
    public com.openggf.game.ContinueScreenProvider createContinueScreenProvider() {
        return new com.openggf.game.sonic2.continuescreen.Sonic2ContinueScreenProvider();
    }

    @Override
    public com.openggf.game.preview.TitlePreviewProvider getTitlePreviewProvider() {
        return titlePreviewProvider;
    }

    @Override
    public TitleScreenProvider getTitleScreenProvider() {
        titleScreenProvider.setNativeMenuAvailability(nativeModes.competitionAvailable());
        return titleScreenProvider;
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

    // Lazily cached — same instance across level loads. Reset via module replacement.
    @Override
    public ObjectArtProvider getObjectArtProvider() {
        if (objectArtProvider == null) {
            objectArtProvider = new Sonic2ObjectArtProvider();
        }
        return objectArtProvider;
    }

    // Lazily cached — same instance across level loads. Reset via module replacement.
    @Override
    public PhysicsProvider getPhysicsProvider() {
        if (physicsProvider == null) {
            physicsProvider = new Sonic2PhysicsProvider();
        }
        return physicsProvider;
    }

    @com.openggf.game.EngineOnly
    public static TeamPreview teamPreview() {
        return TeamPreview.cartridge(GameId.S2, POLICIES.rules(),
                true, new Sonic2CrossGameDonorProvider());
    }

    private static final com.openggf.game.rules.GamePolicies POLICIES =
            new com.openggf.game.rules.GamePolicies(
                    com.openggf.game.rules.GameRules.SONIC_2, com.openggf.game.sonic2.audio.Sonic2AudioRules.RULES);

    @Override
    public com.openggf.game.rules.GamePolicies getPolicies() {
        return POLICIES;
    }

    @Override
    public LevelInitProfile getLevelInitProfile() {
        return levelInitProfile;
    }

    @Override
    public SuperStateController createSuperStateController(
            AbstractPlayableSprite player) {
        // Native S2 grants a Super form to Sonic and to nobody else. The whole
        // transformation path lives in Sonic's own object: Sonic_CheckGoSuper
        // is reached from Sonic_JumpHeight inside Obj01_MdJump
        // (docs/s2disasm/s2.asm:37432, :37455), and Sonic_Super is called from
        // Obj01_Control (:36249). Obj02 (Tails) has no counterpart of either --
        // Super Tails is an S3K feature and needs the super emeralds, which S2
        // does not have. Level setup asks for a controller once per playable,
        // sidekick included, so the decline belongs here: the module is the
        // owner of "which characters this game lets transform". A borrowed
        // character uses the move donor's own transformation and emerald rules.
        var moves = CrossGameFeatureInternalAccess.movesFor(player);
        if (moves != null && player != null && (player instanceof Sonic
                || CrossGameFeatureInternalAccess.customTeam() != null
                || CrossGameFeatureInternalAccess.suppliesCharacter(moves, player.characterKey())))
            return moves.createSuperStateController(player);
        if (!(player instanceof Sonic)) return null;
        return new Sonic2SuperStateController(player);
    }

    @Override
    public boolean supportsSidekick() {
        return true;
    }

    @Override
    public boolean isSidekickSuppressedForZone(int zoneId) {
        return zoneId == Sonic2ZoneConstants.ZONE_SCZ
            || zoneId == Sonic2ZoneConstants.ZONE_WFZ
            || zoneId == Sonic2ZoneConstants.ZONE_DEZ;
    }

    @Override
    public boolean isNativeFlightReady(String mode, int zone, int act,
            AbstractPlayableSprite player, com.openggf.level.objects.ObjectManager objects) {
        return "ESCORT".equals(mode) && zone == Sonic2ZoneConstants.ZONE_SCZ && act == 0
                && !player.getAir()
                && objects.getRidingObject(player) instanceof com.openggf.game.sonic2.objects.TornadoObjectInstance tornado
                && !tornado.isDestroyed() && tornado.isSczRideStartPreludeObject()
                && objects.isRidingObject(player, tornado) && objects.hasObjectStandingBit(player, tornado);
    }

    @Override
    public EndingProvider getEndingProvider() {
        return new Sonic2EndingProvider();
    }

    @Override
    public com.openggf.game.save.SaveSnapshotProvider getSaveSnapshotProvider() {
        return saveSnapshotProvider;
    }

    private S2DataSelectImageCacheManager getDataSelectImageCacheManager() {
        if (dataSelectImageCacheManager == null) {
            dataSelectImageCacheManager = new WarmupAwareS2DataSelectImageCacheManager(
                    com.openggf.platform.PlatformRuntime.storage().imageCache().resolve("s2"),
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
            throw new IllegalStateException("Unable to hash Sonic 2 ROM for data select image generation", e);
        }
    }

    public interface S2DataSelectImageWarmup {
        void ensureGenerationStarted();
    }

    private static final class WarmupAwareS2DataSelectImageCacheManager
            extends S2DataSelectImageCacheManager implements S2DataSelectImageWarmup, DonatedDataSelectWarmupTask {

        private WarmupAwareS2DataSelectImageCacheManager(Path cacheRoot,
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

    @Override
    public DonorCapabilities getDonorCapabilities() {
        return Sonic2DonorCapabilities.INSTANCE;
    }

    @Override
    public CrossGameDonorProvider getCrossGameDonorProvider() {
        return donorProvider;
    }

    /** Lazily-constructed singleton holding S2 donation metadata. */
    private static final class Sonic2DonorCapabilities implements DonorCapabilities {

        static final Sonic2DonorCapabilities INSTANCE = new Sonic2DonorCapabilities();
        private static final Sonic2DonorCapabilities TAILS = new Sonic2DonorCapabilities(true);
        private final boolean tails;
        private Sonic2DonorCapabilities() { this(false); }
        private Sonic2DonorCapabilities(boolean tails) { this.tails = tails; }
        @Override public DonorCapabilities forPlayableCharacter(PlayerCharacter archetype) {
            return archetype == PlayerCharacter.TAILS_ALONE ? TAILS : INSTANCE;
        }
        private static final java.util.Map<Integer, com.openggf.game.AnimationFamilies.Binding> TAILS_FAMILIES =
                com.openggf.game.AnimationFamilies.load("/animation-families/s2-tails.json");
        private static final java.util.Map<Integer, NativeFramePose> TAILS_POSES = loadTailsPoses();
        private static java.util.Map<Integer, NativeFramePose> loadTailsPoses() {
            try (var input = Sonic2GameModule.class.getResourceAsStream("/animation-families/s2-tails-poses.json")) {
                return java.util.Map.copyOf(EngineMappers.json().readValue(input,
                        new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<Integer, NativeFramePose>>() { }));
            } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        }


        @Override public java.util.Map<Integer, NativeFramePose> getNativeFramePoses() {
            if (tails) return TAILS_POSES;
            return java.util.Map.of(1, new NativeFramePose("wait/stand", CanonicalAnimation.WAIT));
        }

        private static final java.util.Set<PlayerCharacter> CHARACTERS =
                java.util.Set.of(
                        PlayerCharacter.SONIC_ALONE,
                        PlayerCharacter.SONIC_AND_TAILS,
                        PlayerCharacter.TAILS_ALONE);

        private static final java.util.Map<Integer, com.openggf.game.AnimationFamilies.Binding> FAMILIES =
                com.openggf.game.AnimationFamilies.load("/animation-families/s2.json");

        @Override public java.util.Map<Integer, com.openggf.game.AnimationFamilies.Binding> getAnimationFamilies() {
            return tails ? TAILS_FAMILIES : FAMILIES;
        }

        private static final java.util.Map<CanonicalAnimation, CanonicalAnimation> SONIC_COMPATIBILITY =
                buildSonicFallbacks();
        private static final AnimationVocabulary SONIC_VOCABULARY =
                new AnimationVocabulary(FAMILIES, SONIC_COMPATIBILITY);
        private static final AnimationVocabulary TAILS_VOCABULARY =
                new AnimationVocabulary(TAILS_FAMILIES, buildTailsFallbacks());

        private static java.util.Map<CanonicalAnimation, CanonicalAnimation> buildSonicFallbacks() {
            return DonorCapabilities.buildFallbackMap(
                    Sonic2AnimationIds.values(), Sonic2AnimationIds::toCanonical,
                    java.util.Map.ofEntries(
                            // S1-specific animations -> nearest S2 Sonic native fallback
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
                            java.util.Map.entry(CanonicalAnimation.WATER_SLIDE, CanonicalAnimation.SLIDE),
                            java.util.Map.entry(CanonicalAnimation.NULL_ANIM,   CanonicalAnimation.BLANK),
                            // S3K-specific animations -> nearest S2 Sonic native fallback
                            java.util.Map.entry(CanonicalAnimation.VICTORY,     CanonicalAnimation.WAIT),
                            java.util.Map.entry(CanonicalAnimation.GLIDE,       CanonicalAnimation.FLOAT2),
                            java.util.Map.entry(CanonicalAnimation.GLIDE_DROP,  CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.GLIDE_LAND,  CanonicalAnimation.WAIT),
                            java.util.Map.entry(CanonicalAnimation.GLIDE_SLIDE, CanonicalAnimation.SLIDE),
                            java.util.Map.entry(CanonicalAnimation.HURT_FALL,   CanonicalAnimation.SLIDE),
                            java.util.Map.entry(CanonicalAnimation.HURT_INTRO,  CanonicalAnimation.SLIDE),
                            java.util.Map.entry(CanonicalAnimation.TAILS_CARRIED, CanonicalAnimation.HANG),
                            java.util.Map.entry(CanonicalAnimation.TAILS_FLY,   CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.TAILS_FLY_ASCEND, CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.TAILS_FLY_CARRY, CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.TAILS_FLY_CARRY_ASCEND, CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.TAILS_FLY_TIRED, CanonicalAnimation.SPRING),
                            java.util.Map.entry(CanonicalAnimation.TAILS_SWIM,  CanonicalAnimation.FLOAT2),
                            java.util.Map.entry(CanonicalAnimation.TAILS_SWIM_ASCEND, CanonicalAnimation.FLOAT2),
                            java.util.Map.entry(CanonicalAnimation.TAILS_SWIM_CARRY, CanonicalAnimation.FLOAT2),
                            java.util.Map.entry(CanonicalAnimation.TAILS_SWIM_TIRED, CanonicalAnimation.FLOAT2),
                            // CD-specific animations -> nearest S2 Sonic native fallback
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
        }

        private static java.util.Map<CanonicalAnimation, CanonicalAnimation> buildTailsFallbacks() {
            // S2 Tails lacks BALANCE2/3/4 (slots 0x0C/0x1D/0x1E are Dummy3/4/5)
            // and SUPER_TRANSFORM (0x1F is HaulAss). Slot 0x0B (Dummy2, frames 7,8,8,9 -> $FD,5)
            // is bound to family GET_UP in s2-tails.json and resolves directly.
            var map = new java.util.EnumMap<CanonicalAnimation, CanonicalAnimation>(CanonicalAnimation.class);
            map.putAll(SONIC_COMPATIBILITY);
            map.put(CanonicalAnimation.BALANCE2,        CanonicalAnimation.BALANCE);
            map.put(CanonicalAnimation.BALANCE3,        CanonicalAnimation.BALANCE);
            map.put(CanonicalAnimation.BALANCE4,        CanonicalAnimation.BALANCE);
            map.put(CanonicalAnimation.SUPER_TRANSFORM, CanonicalAnimation.WAIT);
            map.put(CanonicalAnimation.BLANK,           CanonicalAnimation.BLANK);
            map.put(CanonicalAnimation.NULL_ANIM,       CanonicalAnimation.BLANK);
            map.put(CanonicalAnimation.FLY,             CanonicalAnimation.TAILS_FLY);
            map.put(CanonicalAnimation.TAILS_FLY,       CanonicalAnimation.TAILS_FLY);
            map.put(CanonicalAnimation.TAILS_FLY_ASCEND, CanonicalAnimation.TAILS_FLY);
            map.put(CanonicalAnimation.TAILS_FLY_CARRY, CanonicalAnimation.TAILS_FLY);
            map.put(CanonicalAnimation.TAILS_FLY_CARRY_ASCEND, CanonicalAnimation.TAILS_FLY);
            map.put(CanonicalAnimation.TAILS_FLY_TIRED, CanonicalAnimation.TAILS_FLY);
            map.put(CanonicalAnimation.TAILS_SWIM,      CanonicalAnimation.TAILS_FLY);
            map.put(CanonicalAnimation.TAILS_SWIM_ASCEND, CanonicalAnimation.TAILS_FLY);
            map.put(CanonicalAnimation.TAILS_SWIM_CARRY, CanonicalAnimation.TAILS_FLY);
            map.put(CanonicalAnimation.TAILS_SWIM_TIRED, CanonicalAnimation.TAILS_FLY);
            return java.util.Collections.unmodifiableMap(map);
        }

        @Override
        public java.util.Set<PlayerCharacter> getPlayableCharacters() { return CHARACTERS; }

        @Override
        public boolean hasSpindash() { return true; }

        @Override
        public boolean hasSuperTransform() { return true; }

        @Override
        public boolean hasHyperTransform() { return false; }

        @Override
        public boolean hasInstaShield() { return false; }

        @Override
        public boolean hasTailsFlight() { return false; }

        @Override
        public boolean hasElementalShields() { return false; }

        @Override
        public boolean hasSidekick() { return true; }

        private AnimationVocabulary vocabulary() {
            return tails ? TAILS_VOCABULARY : SONIC_VOCABULARY;
        }

        @Override
        public java.util.Map<CanonicalAnimation, CanonicalAnimation> getAnimationFallbacks() {
            return vocabulary().fallbacks();
        }

        @Override
        public int resolveNativeId(CanonicalAnimation canonical) {
            // CPU recovery asks for the generic flying pose before art is bound.
            if (tails && canonical == CanonicalAnimation.FLY) canonical = CanonicalAnimation.TAILS_FLY;
            return vocabulary().resolve(canonical);
        }

        @Override
        public com.openggf.sprites.art.PlayerSpriteArtProvider getPlayerArtProvider(
                com.openggf.data.RomByteReader reader) {
            var art = new Sonic2PlayerArt(reader);
            return art::loadForCharacter;
        }
    }

    private static final class Sonic2CrossGameDonorProvider implements CrossGameDonorProvider,
            com.openggf.game.internal.DonorLifeArt, DonorSuperSonicArt {
        @Override
        public DonorSuperSonicArt.Presentation loadSuperSonicArt(RomByteReader reader) {
            return Sonic2SuperStateController.loadPresentation(reader);
        }

        @Override public java.util.Map<Character, com.openggf.game.CharacterPresentation.Image> nameFont(com.openggf.data.Rom rom)
                throws java.io.IOException { return Sonic2CharacterFont.title(rom); }
        @Override
        public com.openggf.game.CharacterPresentation.SignFrame signBoard(RomByteReader reader, String character)
                throws java.io.IOException {
            if (!"tails".equals(character)) return null;
            // Obj0D_MapUnc_195BE frame 1: column $3A, 4x4 centre $3E, then $3A mirrored.
            try (var channel = com.openggf.data.RomChannel.at(reader, Sonic2Constants.ART_NEM_SIGNPOST_ADDR)) {
                var tiles = com.openggf.util.PatternDecompressor.fromBytes(
                        com.openggf.data.compression.NemesisReader.decompress(channel));
                var left = com.openggf.game.presentation.CharacterNameComposer.extract(tiles, 0x3A, 5, 4, 0, 0, 40, 32);
                byte[] source = left.pixels();
                byte[] board = new byte[48 * 32];
                for (int y = 0; y < 32; y++) {
                    System.arraycopy(source, y * 40, board, y * 48, 40);
                    for (int x = 0; x < 8; x++) board[y * 48 + 47 - x] = source[y * 40 + x];
                }
                return new com.openggf.game.CharacterPresentation.SignFrame(
                        new com.openggf.game.CharacterPresentation.Image(48, 32, board), null);
            }
        }

        @Override public int lifeArtAddress(RomByteReader reader, String character) {
            return "tails".equals(character) ? Sonic2TailsName.from(GameServices.configuration()).lifeArt
                    : Sonic2Constants.ART_NEM_SONIC_LIFE_ADDR;
        }

        @Override
        public DonorCapabilities getDonorCapabilities() {
            return Sonic2DonorCapabilities.INSTANCE;
        }

        @Override
        public com.openggf.sprites.art.PlayerSpriteArtProvider createPlayerArtProvider(RomByteReader reader) {
            return Sonic2DonorCapabilities.INSTANCE.getPlayerArtProvider(reader);
        }

        @Override
        public com.openggf.sprites.art.SpindashDustArtProvider createSpindashDustArtProvider(RomByteReader reader) {
            Sonic2DustArt dustArt = new Sonic2DustArt(reader);
            return dustArt::loadForCharacter;
        }

        @Override
        public GameAudioProfile getAudioProfile() {
            return new Sonic2AudioProfile();
        }

        @Override
        public Palette loadCharacterPalette(RomByteReader reader, String characterCode) {
            byte[] data = reader.slice(address(reader, Sonic2Constants.SONIC_TAILS_PALETTE_ADDR), Palette.PALETTE_SIZE_IN_ROM);
            Palette palette = new Palette();
            palette.fromSegaFormat(data);
            return palette;
        }

        @Override
        public SuperStateController createSuperStateController(AbstractPlayableSprite player) {
            if (CrossGameFeatureInternalAccess.customTeam() != null && !(player instanceof Sonic))
                return null;
            return new Sonic2SuperStateController(player);
        }
    }
}
