package com.openggf.game.sonic2.kis2;

import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.Game;
import com.openggf.sprites.art.PlayerSpriteArtProvider;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.BuiltInRomDetectors;
import com.openggf.game.ContinueScreenProvider;
import com.openggf.game.CrossGameDonorProvider;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.ObjectArtProvider;
import com.openggf.game.PhysicsProvider;
import com.openggf.game.WaterDataProvider;
import com.openggf.game.internal.GlideLandingDustPolicy;
import com.openggf.game.internal.LevelDebugPlacementProvider;
import com.openggf.game.sonic2.debug.Sonic2LevelDebugPlacement;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.patch.LogicalRom;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.profiles.trace.TracePlaybackProfile;
import com.openggf.game.sonic2.Sonic2ArtOverlays;
import com.openggf.game.sonic2.Sonic2ObjectArtProvider;
import com.openggf.game.sonic2.objects.FlipperObjectInstance;
import com.openggf.game.sonic2.Sonic2WaterDataProvider;
import com.openggf.game.sonic2.constants.Sonic2AnimationIds;
import com.openggf.game.sonic2.continuescreen.Sonic2ContinueScreenProvider;
import com.openggf.game.sonic2.objects.ResultsScreenObjectInstance.NativeNameSlide;
import com.openggf.game.sonic2.scroll.Sonic2Ripple;
import com.openggf.game.sonic2.scroll.Sonic2ScrollHandlerProvider;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic2.slotmachine.CNZSlotMachineManager;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.sprites.playable.PlayableNativeFloorReset;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Sonic 2 decorated by the Knuckles in Sonic 2 lock-on. Overrides only what
 * the lock-on program changes: physics, the game data (layouts, art, palette),
 * the object-art overlays, the underwater palettes and the continue icon;
 * everything else delegates to stock S2.
 *
 * <p>Tier one (S&amp;K half and S2 cart) is always available. Tier two opens the
 * optional {@link LogicalRom#KIS2} image through the patch context; when the
 * user-supplied dump is absent the module keeps tier-one behaviour exactly.
 */
final class Kis2GameModule extends DelegatingGameModule implements com.openggf.game.internal.NativeRewindPublicationOwner {

    private static final Logger LOGGER = Logger.getLogger(Kis2GameModule.class.getName());

    // SlotMachine_Routine3 (docs/kis2disasm/s2.asm:62699-62705):
    // the fallback uses the unmasked index with this chip program's data address.
    private static final int SLOT_SEQUENCE_1 = 0x325AC1;

    // Obj86_UpwardsType (docs/kis2disasm/s2.asm:61630-61648) selects these chip
    // tables. SlopedSolid_cont (docs/kis2disasm/s2.asm:36917-36933) can read past
    // a table at the mirrored right edge, making the selected ROM bank observable.
    private static final int FLIPPER_SLOPE_TABLE_0 = 0x324B5E;
    private static final int FLIPPER_SLOPE_TABLE_SIZE = 0x24;

    // loc_315780 (docs/kis2disasm/s2.asm:38234-38246) arms Sonic_Dust when air_left >= 12.
    // Obj08_SkidDust (docs/kis2disasm/s2.asm:45930-45957) allocates even underwater.
    private static final GlideLandingDustPolicy GLIDE_LANDING_DUST = new GlideLandingDustPolicy(true);

    // Obj3A_SubObjectMetadata (docs/kis2disasm/s2.asm:29499-29505) places
    // the master name at screen X -88 and moves it to the centre plus 24.
    private static final NativeNameSlide RESULTS_NAME_SLIDE = new NativeNameSlide(-88, 160 + 24);

    // Level (docs/kis2disasm/s2.asm:5084-5091) masks ClearScreen and LoadTitleCard.
    // The lock-on OOZ2 load follows the ten-row NTSC default. SSPlaneB_Background
    // (docs/kis2disasm/s2.asm:9526-9554) contributes one masked startup row.
    private static final TracePlaybackProfile TRACE_PLAYBACK = new TracePlaybackProfile(
            10, List.of(), -1, 1, true, false, TracePlaybackProfile.RecordedLevelIdentityProfile.DIRECT);

    /** Which lock-on windows the module reads. */
    enum Fidelity {
        /** S&amp;K half and S2 cart only. */
        TIER_ONE,
        /** The full lock-on address space including the chip. */
        TIER_TWO
    }

    private final PatchContext context;
    private LevelDebugPlacementProvider levelDebugPlacement;
    private PhysicsProvider physicsProvider;
    private ObjectArtProvider objectArtProvider;
    private RomByteReader sk;
    private PlayerSpriteArtProvider skKnucklesArt;
    private Kis2Game game;
    private com.openggf.game.sonic2.resources.Sonic2PlcService chipPlcService;
    private boolean kis2ImageProbed;
    private RomByteReader kis2Image;
    private Kis2ChipArt chipArt;
    private WaterDataProvider chipWaterDataProvider;
    private Kis2SpecialStageProvider specialStageProvider;
    private Kis2TitleScreen titleScreen;
    private com.openggf.game.sonic2.titlecard.TitleCardManager titleCardProvider;
    private com.openggf.game.sonic2.attract.Sonic2AttractProgram attractProgram;
    private Kis2LevelSelect levelSelect;
    private com.openggf.level.objects.ObjectRegistry objectRegistry;
    private com.openggf.game.ScrollHandlerProvider scrollHandlerProvider;
    private com.openggf.game.sonic2.Sonic2ZoneFeatureProvider zoneFeatureProvider;
    private com.openggf.game.DebugModeProvider debugModeProvider;
    private com.openggf.game.DonorCapabilities donorCapabilities;

    private final com.openggf.game.internal.CampaignPauseControls campaignPauseControls =
            new com.openggf.game.internal.CampaignPauseControls(
                    () -> titleScreen != null && titleScreen.isSlowMotionUnlocked(), true);

    Kis2GameModule(GameModule base, PatchContext context) {
        super(base, Kis2Constants.PATCH_ID);
        this.context = context;
    }

    @Override
    public com.openggf.game.DonorCapabilities getDonorCapabilities() {
        if (donorCapabilities == null) {
            var s2Caps = base().getDonorCapabilities();
            if (s2Caps == null) return null;
            var s3kKnuckles = BuiltInRomDetectors.forGame(GameId.S3K)
                    .createModule().getDonorCapabilities()
                    .forPlayableCharacter(com.openggf.game.PlayerCharacter.KNUCKLES);
            var characters = java.util.EnumSet.copyOf(s2Caps.getPlayableCharacters());
            characters.add(com.openggf.game.PlayerCharacter.KNUCKLES);
            var playableCharacters = java.util.Collections.unmodifiableSet(characters);
            donorCapabilities = new com.openggf.game.DonorCapabilities() {
                @Override public java.util.Set<com.openggf.game.PlayerCharacter> getPlayableCharacters() { return playableCharacters; }
                @Override public com.openggf.game.DonorCapabilities forPlayableCharacter(com.openggf.game.PlayerCharacter archetype) {
                    if (archetype == com.openggf.game.PlayerCharacter.KNUCKLES) return s3kKnuckles;
                    return s2Caps.forPlayableCharacter(archetype);
                }
                @Override public boolean hasSpindash() { return s2Caps.hasSpindash(); }
                @Override public boolean hasSuperTransform() { return s2Caps.hasSuperTransform(); }
                @Override public boolean hasHyperTransform() { return s2Caps.hasHyperTransform(); }
                @Override public boolean hasInstaShield() { return s2Caps.hasInstaShield(); }
                @Override public boolean hasTailsFlight() { return s2Caps.hasTailsFlight(); }
                @Override public boolean hasElementalShields() { return s2Caps.hasElementalShields(); }
                @Override public boolean hasSidekick() { return s2Caps.hasSidekick(); }
                @Override public java.util.Map<com.openggf.game.CanonicalAnimation, com.openggf.game.CanonicalAnimation> getAnimationFallbacks() {
                    return s2Caps.getAnimationFallbacks();
                }
                @Override public int resolveNativeId(com.openggf.game.CanonicalAnimation canonical) {
                    return s2Caps.resolveNativeId(canonical);
                }
                @Override public java.util.Map<Integer, com.openggf.game.AnimationFamilies.Binding> getAnimationFamilies() {
                    return s2Caps.getAnimationFamilies();
                }
                @Override public java.util.Map<Integer, NativeFramePose> getNativeFramePoses() {
                    return s2Caps.getNativeFramePoses();
                }
                @Override public PlayerSpriteArtProvider getPlayerArtProvider(RomByteReader reader) {
                    return s2Caps.getPlayerArtProvider(reader);
                }
            };
        }
        return donorCapabilities;
    }

    @Override
    public Game createGame(Rom rom) {
        // Run the base module's side effects (PLC service, active ROM) and
        // replace only the game data object.
        base().createGame(rom);
        chipPlcService = lockOnPlcRom().map(image ->
                new com.openggf.game.sonic2.resources.Sonic2PlcService(
                        image, Kis2Constants.ART_LOAD_CUES)).orElse(null);
        game = new Kis2Game(rom, skReader(), skKnucklesArt(), kis2Image().orElse(null), chipArt().orElse(null));
        return game;
    }

    @Override
    public Game createGame(GameDataSource source) {
        return createGame(source.rom().orElseThrow(() ->
                new IllegalStateException("Knuckles in Sonic 2 requires a ROM data source")));
    }

    @Override
    public PhysicsProvider getPhysicsProvider() {
        if (physicsProvider == null) {
            physicsProvider = new Kis2PhysicsProvider(() -> attractProgram != null && attractProgram.demoMode());
        }
        return physicsProvider;
    }

    @Override
    public ObjectArtProvider getObjectArtProvider() {
        if (objectArtProvider == null) {
            var overlays = artOverlays();
            objectArtProvider = lockOnPlcRom().map(image ->
                    new Sonic2ObjectArtProvider(overlays, image, Kis2Constants.S2_WINDOW_START))
                    .orElseGet(() -> new Sonic2ObjectArtProvider(overlays));
        }
        return objectArtProvider;
    }

    private Optional<Rom> lockOnPlcRom() {
        return kis2Image().map(image -> Rom.fromReader(image, "KiS2 lock-on PLC address space"));
    }

    private static final com.openggf.game.rules.GamePolicies POLICIES =
            new com.openggf.game.rules.GamePolicies(
                    Kis2Rules.RULES, com.openggf.game.sonic2.audio.Sonic2AudioRules.RULES);

    @Override
    public com.openggf.game.rules.GamePolicies getPolicies() {
        return POLICIES;
    }

    @Override
    public TracePlaybackProfile getTracePlaybackProfile() {
        return kis2Image().isPresent() ? TRACE_PLAYBACK : super.getTracePlaybackProfile();
    }

    @Override
    public com.openggf.level.objects.ObjectRegistry createObjectRegistry() {
        if (objectRegistry == null) objectRegistry = new com.openggf.game.sonic2.objects.Sonic2ObjectRegistry(
                new com.openggf.game.sonic2.Sonic2ObjectBehaviorProfile(true, true, true, true, true, true, true));
        return objectRegistry;
    }

    @Override
    public com.openggf.game.ScrollHandlerProvider getScrollHandlerProvider() {
        if (scrollHandlerProvider == null) scrollHandlerProvider =
                new Sonic2ScrollHandlerProvider(true, base().getGameService(Sonic2Ripple.class));
        return scrollHandlerProvider;
    }

    @Override
    public com.openggf.game.ZoneFeatureProvider getZoneFeatureProvider() {
        if (zoneFeatureProvider == null) {
            var image = kis2Image();
            Supplier<CNZSlotMachineManager> slotMachineFactory = image
                    .<Supplier<CNZSlotMachineManager>>map(rom -> () ->
                            new CNZSlotMachineManager(index -> rom.readU8(SLOT_SEQUENCE_1 + index)))
                    .orElse(CNZSlotMachineManager::new);
            zoneFeatureProvider = new com.openggf.game.sonic2.Sonic2ZoneFeatureProvider(
                    new com.openggf.game.sonic2.Sonic2WindTunnelProfile(0x420, true, true),
                    image.map(Kis2SlotArt::new).orElse(null), slotMachineFactory);
        }
        return zoneFeatureProvider;
    }

    @Override
    public com.openggf.game.LevelSelectProvider getLevelSelectProvider() {
        if (kis2Image().isEmpty()) return base().getLevelSelectProvider();
        if (levelSelect == null) levelSelect = new Kis2LevelSelect();
        return levelSelect;
    }

    @Override
    public com.openggf.game.TitleScreenProvider getTitleScreenProvider() {
        if (kis2Image().isEmpty()) return base().getTitleScreenProvider();
        if (titleScreen == null) {
            titleScreen = new Kis2TitleScreen(lockOnAddressSpace(), base().getTitleScreenProvider(),
                    base().getGameService(Sonic2Ripple.class));
        }
        return titleScreen;
    }

    @Override
    public com.openggf.game.TitleCardProvider getTitleCardProvider() {
        if (titleCardProvider == null) {
            // LoadTitleCard0 (docs/kis2disasm/s2.asm:30672-30679): gameRevision=3
            // overwrites ArtTile_ArtNem_TitleCard+$5A..+$5B with $44444444
            // (palette index 4, green in Pal_BGND) after ArtNem_TitleCard loads.
            titleCardProvider = com.openggf.game.sonic2.titlecard.TitleCardManager
                    .withBackgroundFillColorIndex(4);
        }
        return titleCardProvider;
    }

    @Override
    public com.openggf.game.EndingProvider getEndingProvider() {
        if (kis2Image().isEmpty()) return base().getEndingProvider();
        return new com.openggf.game.sonic2.credits.Sonic2EndingProvider(
                new Kis2EndingPresentation(lockOnAddressSpace(), new Kis2PlayerArt(skReader(), skKnucklesArt())));
    }

    private LockOnAddressSpace lockOnAddressSpace() {
        RomByteReader dump = kis2Image().orElseThrow();
        return LockOnAddressSpace.tierTwo(skReader(), dump.window(Kis2Constants.S2_WINDOW_START,
                Kis2Constants.S2_WINDOW_END - Kis2Constants.S2_WINDOW_START), dump);
    }

    @Override
    public com.openggf.game.SpecialStageProvider getSpecialStageProvider() {
        if (kis2Image().isEmpty()) return base().getSpecialStageProvider();
        if (specialStageProvider == null) specialStageProvider = new Kis2SpecialStageProvider(lockOnAddressSpace());
        return specialStageProvider;
    }

    @Override
    public com.openggf.game.DebugModeProvider getDebugModeProvider() {
        if (kis2Image().isEmpty()) return base().getDebugModeProvider();
        if (debugModeProvider == null) {
            var manager = ((Kis2SpecialStageProvider) getSpecialStageProvider()).getManager();
            debugModeProvider = new com.openggf.game.sonic2.debug.Sonic2DebugModeProvider(
                    manager, manager.getDebugSprites());
        }
        return debugModeProvider;
    }

    @Override
    public List<com.openggf.game.rewind.RewindSnapshottable<?>> rewindAdapters() {
        var adapters = new java.util.ArrayList<com.openggf.game.rewind.RewindSnapshottable<?>>();
        for (var adapter : base().rewindAdapters()) {
            adapters.add(chipPlcService != null
                    && adapter instanceof com.openggf.game.sonic2.resources.Sonic2PlcService
                    ? chipPlcService : adapter);
        }
        return List.copyOf(adapters);
    }

    @Override
    public void resetModuleScopedState() {
        super.resetModuleScopedState();
        scrollHandlerProvider = null;
        chipPlcService = null;
        attractProgram = null;
    }

    private static final PlayableNativeFloorReset.AnimationPolicy FLOOR_ANIMATION =
            player -> {
                // Sonic_ResetOnFloor_Part3 (docs/kis2disasm/s2.asm:40997-41019).
                int anim = player.getAnimationId();
                if (anim >= Kis2Constants.ANIM_GLIDE
                        || anim == Sonic2AnimationIds.HANG2.id()) {
                    player.setAnimationId(Sonic2AnimationIds.WALK);
                }
            };

    @Override
    public <T> T getGameService(Class<T> type) {
        if (type == com.openggf.game.internal.CampaignPauseControls.class && kis2Image().isPresent()) {
            // TailsNameCheat writes both unlock bytes (docs/kis2disasm/s2.asm:4924-4940).
            return type.cast(campaignPauseControls);
        }
        if (type == LevelDebugPlacementProvider.class && kis2Image().isPresent()) {
            if (levelDebugPlacement == null) {
                levelDebugPlacement = new Sonic2LevelDebugPlacement(kis2Image().orElseThrow());
            }
            return type.cast(levelDebugPlacement);
        }
        if (type == com.openggf.game.internal.TitleAttractDemo.class) {
            // Tier one lacks the chip program and its input streams.
            if (kis2Image().isEmpty()) return null;
            if (attractProgram == null) {
                try {
                    attractProgram = com.openggf.game.sonic2.attract.Sonic2AttractProgram.forLockOn(
                            kis2Image().orElseThrow());
                } catch (java.io.IOException failure) {
                    throw new java.io.UncheckedIOException("Cannot read the lock-on title demo", failure);
                }
            }
            return type.cast(attractProgram);
        }
        if (type == FlipperObjectInstance.SlopeTableReader.class) {
            return kis2Image().map(rom -> type.cast((FlipperObjectInstance.SlopeTableReader)
                    (curve, index) -> (byte) rom.readU8(
                            FLIPPER_SLOPE_TABLE_0 + curve * FLIPPER_SLOPE_TABLE_SIZE + index)))
                    .orElse(null);
        }
        if (type == PlayableNativeFloorReset.AnimationPolicy.class) {
            return type.cast(FLOOR_ANIMATION);
        }
        if (type == GlideLandingDustPolicy.class) return type.cast(GLIDE_LANDING_DUST);
        if (type == NativeNameSlide.class) return type.cast(RESULTS_NAME_SLIDE);
        // These inherited rules do not probe the optional chip or initialize special stages.
        if (type == Sonic2Ripple.class || type == com.openggf.game.internal.BadnikChainPolicy.class
                || type == com.openggf.game.internal.StageRingTouchOrder.class) {
            return base().getGameService(type);
        }
        if (type == com.openggf.game.resources.PlayerArtTransferPlan.class) {
            var basePlan = base().getGameService(com.openggf.game.resources.PlayerArtTransferPlan.class);
            var banks = new java.util.HashMap<>(basePlan.banks());
            // LoadTailsDynPLC_Part2 queues ArtUnc_Tails in TPLC_ReadEntry
            // (docs/kis2disasm/s2.asm:44803-44829). The decoder reads the same
            // tiles through the S2 cartridge reader, while the DMA source
            // address belongs to that cartridge's window on the lock-on bus.
            banks.replaceAll((owner, bank) -> bank.romArtBase() < 0 ? bank
                    : new com.openggf.game.resources.PlayerArtBank(
                            LockOnAddressSpace.busAddress(LockOnAddressSpace.Window.S2, bank.romArtBase()),
                            bank.vramDestination(), bank.stagingRamAddress(),
                            bank.stagingByteLength(), bank.convertedRamAddress()));
            // LoadSonicDynPLC_Part2 ($31741A) converts the S&K runs into RAM;
            // its $317538 tail jump queues one contiguous DMA.
            banks.put("knuckles", new com.openggf.game.resources.PlayerArtBank(
                    -1, 0xF000, -1, 0, 0xFFF100));
            return type.cast(new com.openggf.game.resources.PlayerArtTransferPlan(banks, basePlan.model()));
        }
        if (type == com.openggf.game.internal.StandingInputPolicy.class)
            return type.cast(com.openggf.game.internal.StandingInputPolicy.UP_FIRST);
        // Lock-on code owns its own shipped behavior. Its attached S2 cart's
        // address/data revision must not select stock monitor or ring fixes.
        if (type == com.openggf.game.sonic2.Sonic2RevisionProfile.class)
            return type.cast(com.openggf.game.sonic2.Sonic2RevisionProfile.COMPATIBLE);
        if (type == com.openggf.game.internal.RingCollectionPolicy.class) return null;
        // The chip's AddPoints at $339470 (KiS2 c336fede, lines 91119-91137)
        // retains the stock threshold, HUD updates and music operand.
        if (type == com.openggf.game.internal.ScoreAdditionPolicy.class)
            return type.cast(com.openggf.game.internal.RetailScoreAdditionPolicy.SCORE_LIVES);
        if (type == com.openggf.data.RetailRomRevision.class) return base().getGameService(type);
        if (chipPlcService != null
                && (type == com.openggf.game.sonic2.resources.Sonic2PlcService.class
                    || type == com.openggf.game.resources.PlcLifecycleService.class)) {
            return type.cast(chipPlcService);
        }
        if (kis2Image().isPresent()) {
            var provider = (Kis2SpecialStageProvider) getSpecialStageProvider();
            if (type == com.openggf.game.sonic2.specialstage.Sonic2SpecialStageManager.class)
                return type.cast(provider.getManager());
            if (type == com.openggf.game.sonic2.debug.Sonic2SpecialStageSpriteDebug.class)
                return type.cast(provider.getManager().getDebugSprites());
        }
        return base().getGameService(type);
    }

    @Override
    public com.openggf.sprites.playable.SuperStateController createSuperStateController(
            com.openggf.sprites.playable.AbstractPlayableSprite player) {
        if ("knuckles".equalsIgnoreCase(player.getCode())) {
            var moves = CrossGameFeatureInternalAccess.movesFor(player);
            if (moves != null && CrossGameFeatureInternalAccess.customTeam() != null)
                return moves.createSuperStateController(player);
            return kis2Image().map(image -> new Kis2SuperStateController(player, image)).orElse(null);
        }
        return base().createSuperStateController(player);
    }

    /**
     * {@code PalPtr_CPZ_U} and {@code PalPtr_ARZ_U} point at the chip's
     * recoloured underwater lines; every other zone keeps the stock data.
     */
    @Override
    public WaterDataProvider getWaterDataProvider() {
        if (chipWaterDataProvider != null) {
            return chipWaterDataProvider;
        }
        Optional<Kis2ChipArt> chip = chipArt();
        if (chip.isEmpty()) {
            return base().getWaterDataProvider();
        }
        Kis2ChipArt art = chip.get();
        chipWaterDataProvider = new Sonic2WaterDataProvider((zoneId, actId) -> {
            if (zoneId == Sonic2ZoneConstants.ROM_ZONE_CPZ) {
                return art.chemicalPlantUnderwaterPalette();
            }
            if (zoneId == Sonic2ZoneConstants.ROM_ZONE_ARZ) {
                return art.aquaticRuinUnderwaterPalette();
            }
            return null;
        });
        return chipWaterDataProvider;
    }

    /** {@code ArtNem_MiniSonic} is the chip's "Knuckles continue.nem" in KiS2. */
    @Override
    public ContinueScreenProvider createContinueScreenProvider() {
        Optional<Kis2ChipArt> chip = chipArt();
        if (chip.isEmpty()) {
            return base().createContinueScreenProvider();
        }
        return new Sonic2ContinueScreenProvider(() -> chip.get().load(Kis2ChipArt.Asset.CONTINUE_ICON),
                new Kis2ContinuePresentation(new Kis2PlayerArt(skReader(), skKnucklesArt())));
    }

    /** The fidelity the module resolved from the ROMs the context could open. */
    Fidelity fidelity() {
        return kis2Image().isPresent() ? Fidelity.TIER_TWO : Fidelity.TIER_ONE;
    }

    /**
     * Tier two mirrors the patched PLC lists ({@code PlrList_Std1},
     * {@code PlrList_Std2}, {@code PlrList_Signpost}); tier one keeps the
     * S&amp;K life icon only.
     */
    private Sonic2ArtOverlays artOverlays() {
        Optional<Kis2ChipArt> chip = chipArt();
        if (chip.isEmpty()) {
            return Sonic2ArtOverlays.lifeIconOnly(this::loadTierOneLifeIcon);
        }
        Kis2ChipArt art = chip.get();
        return new Sonic2ArtOverlays(
                () -> art.load(Kis2ChipArt.Asset.LIFE_COUNTER),
                List.of(
                        // PlrList_Std2: plreq ArtTile_ArtNem_Powerups+44, ArtNem_PowerupsKnucklesPatch
                        new Sonic2ArtOverlays.SheetPatch(ObjectArtKeys.MONITOR,
                                Kis2Constants.POWERUPS_KNUCKLES_PATCH_TILE,
                                () -> art.load(Kis2ChipArt.Asset.POWERUPS_PATCH)),
                        // PlrList_Std2: plreq ArtTile_ArtNem_Shield, ArtNem_Shield_and_invincible_stars
                        new Sonic2ArtOverlays.SheetPatch(ObjectArtKeys.SHIELD, 0, art::shield),
                        new Sonic2ArtOverlays.SheetPatch(ObjectArtKeys.INVINCIBILITY_STARS, 0,
                                art::invincibilityStars),
                        // PlrList_Signpost: plreq ArtTile_ArtNem_Signpost+34, ArtNem_SignpostKnucklesPatch
                        new Sonic2ArtOverlays.SheetPatch(ObjectArtKeys.SIGNPOST,
                                Kis2Constants.SIGNPOST_KNUCKLES_PATCH_TILE,
                                () -> art.load(Kis2ChipArt.Asset.SIGNPOST_PATCH))),
                new Kis2ResultsArt(kis2Image().orElseThrow())::apply);
    }

    private Pattern[] loadTierOneLifeIcon() {
        // Without the chip, a borrowed Knuckles already supplies the same
        // S&K face. Let the host keep it on his private palette.
        if (CrossGameFeatureInternalAccess.usesS3kLeadArt()) return null;
        try {
            return new Kis2PlayerArt(skReader(), skKnucklesArt()).loadLifeIcon();
        } catch (IOException | RuntimeException e) {
            LOGGER.warning("KiS2 life icon unavailable, keeping the stock Sonic 2 icon: " + e.getMessage());
            return null;
        }
    }

    /**
     * The S&amp;K donor surface over the logical S&amp;K ROM. KiS2 reads the same
     * S&amp;K player tables the S3K donor exposes ({@code ArtUnc_Knuckles},
     * {@code MapUnc_Knuckles}, {@code MapRUnc_Knuckles}, {@code AniKnuckles}), so
     * the donor contract is the explicit cross-game seam; this package never
     * depends on the S3K game package.
     */
    private PlayerSpriteArtProvider skKnucklesArt() {
        if (skKnucklesArt == null) {
            CrossGameDonorProvider donor = BuiltInRomDetectors.forGame(GameId.S3K)
                    .createModule().getCrossGameDonorProvider();
            if (donor == null) {
                throw new IllegalStateException("S&K donor provider unavailable for Knuckles in Sonic 2");
            }
            skKnucklesArt = donor.createPlayerArtProvider(skReader());
        }
        return skKnucklesArt;
    }

    private RomByteReader skReader() {
        if (sk == null) {
            try {
                sk = context.openLogicalRom(LogicalRom.SK);
            } catch (IOException e) {
                throw new UncheckedIOException("Logical S&K ROM unavailable for Knuckles in Sonic 2", e);
            }
        }
        return sk;
    }

    /**
     * The optional full lock-on image. Probed once: the context throws when
     * no user-supplied dump serves {@code KIS2}, which selects tier one.
     */
    private Optional<RomByteReader> kis2Image() {
        if (!kis2ImageProbed) {
            kis2ImageProbed = true;
            try {
                RomByteReader image = context.openLogicalRom(LogicalRom.KIS2);
                if (image != null && image.size() >= Kis2Constants.CHIP_WINDOW_END) {
                    kis2Image = image;
                    LOGGER.info("Knuckles in Sonic 2 tier two: reading the chip through the lock-on dump");
                } else {
                    LOGGER.info("Knuckles in Sonic 2 tier one: the lock-on image is too small for the chip");
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.info("Knuckles in Sonic 2 tier one: no lock-on dump available (" + e.getMessage() + ")");
            }
        }
        return Optional.ofNullable(kis2Image);
    }

    private Optional<Kis2ChipArt> chipArt() {
        if (chipArt == null) {
            Optional<RomByteReader> image = kis2Image();
            if (image.isEmpty()) {
                return Optional.empty();
            }
            RomByteReader dump = image.get();
            RomByteReader s2Window = dump.window(Kis2Constants.S2_WINDOW_START,
                    Kis2Constants.S2_WINDOW_END - Kis2Constants.S2_WINDOW_START);
            chipArt = new Kis2ChipArt(LockOnAddressSpace.tierTwo(skReader(), s2Window, dump));
        }
        return Optional.of(chipArt);
    }
}
