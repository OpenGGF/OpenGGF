package com.openggf.game.sonic3k;

import com.openggf.audio.GameSound;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.Game;
import com.openggf.sprites.art.PlayerSpriteArtProvider;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.sprites.art.SpindashDustArtProvider;
import com.openggf.data.compression.KosinskiInspectionCache;
import com.openggf.game.DynamicStartPositionProvider;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadPaletteOverrideProvider;
import com.openggf.game.session.SessionManager;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.animation.AnimatedPaletteManager;
import com.openggf.level.animation.AnimatedPaletteProvider;
import com.openggf.level.animation.AnimatedPatternManager;
import com.openggf.level.animation.AnimatedPatternProvider;
import com.openggf.level.resources.DeferredLevelResourceTracker;
import com.openggf.level.resources.DeferredLevelResourceLoader;
import com.openggf.level.resources.DeferredLevelResourceManifest;
import com.openggf.level.resources.PreparableLevelLoader;
import com.openggf.level.resources.PreparedLevelBuild;
import com.openggf.level.resources.LevelResourcePlan;
import com.openggf.level.resources.LoadOp;
import com.openggf.game.sonic3k.events.S3kSeamlessMutationExecutor;
import com.openggf.game.sonic3k.objects.AizIntroTerrainSwap;
import com.openggf.game.sonic3k.resources.Sonic3kDeferredLevelResourceProfile;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;

import java.util.concurrent.Callable;
import java.util.LinkedHashSet;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Game implementation for Sonic 3 &amp; Knuckles.
 *
 * <p>Handles level loading by reading the LevelLoadBlock table to determine
 * ROM addresses for all level resources, then using LevelResourcePlan to
 * compose them via the standard resource loading pipeline.
 *
 * <p>The current module loads level resources, objects, rings, animation and
 * palette providers, zone features, and bonus-stage coordination through the
 * shared runtime pipeline.
 */
public class Sonic3k extends Game implements PlayerSpriteArtProvider, com.openggf.game.internal.PoweredAnimationProvider, SpindashDustArtProvider,
        DynamicStartPositionProvider, AnimatedPatternProvider, AnimatedPaletteProvider,
        LevelLoadPaletteOverrideProvider, DeferredLevelResourceLoader, PreparableLevelLoader {
    private static final Logger LOG = Logger.getLogger(Sonic3k.class.getName());
    private static final int[] ICZ1_LOCK_ON_INTRO_PALETTE_LINE4_COLORS_1_TO_15 = {
            0x0EEE, 0x0EEC, 0x0EEA, 0x0ECA, 0x0EC8,
            0x0EA6, 0x0E86, 0x0E64, 0x0E40, 0x0E00,
            0x0C00, 0x0000, 0x0AEC, 0x0CEA, 0x0E80
    };

    private final Rom rom;
    private final Sonic3kZoneRegistry fallbackZoneRegistry = new Sonic3kZoneRegistry();
    private Sonic3kPlayerArt playerArt;
    private Sonic3kDustArt dustArt;
    private Sonic3kRingArt ringArt;
    private Sonic3kLevelAnimationManager levelAnimationManager;
    // ROM AIZ_vine_angle ($FFFFFEBA) is deliberately OUTSIDE the level-init
    // clear: Level does clearRAM Oscillating_table,(AIZ_vine_angle-Oscillating_table)
    // (sonic3k.asm:10645) and the special stage repeats the same bounded clear
    // (sonic3k.asm:10642-10643 region), both stopping one word short of it, so the
    // word free-runs for the whole session. A Game instance does NOT: LevelManager
    // rebuilds one on every load (LevelManager.java:459), so this state is injected
    // by the session-lived Sonic3kGameModule instead of being owned here.
    private final Sonic3kGlobalAnimationState globalAnimationState;
    private Level levelAnimationLevel;
    private int levelAnimationZone = -1;

    public Sonic3k(Rom rom) throws IOException {
        this(rom, new Sonic3kGlobalAnimationState());
    }

    /**
     * Session-scoped construction: the module supplies the
     * {@code AIZ_vine_angle} carrier so it survives the level loads that
     * replace this {@code Game}.
     */
    Sonic3k(Rom rom, Sonic3kGlobalAnimationState globalAnimationState) throws IOException {
        this.rom = rom;
        this.globalAnimationState = globalAnimationState;
        ensureAddressTablesReady();
    }

    /** Package-private view for the module-ownership pin in {@code TestSonic3kVineAngleOwnership}. */
    Sonic3kGlobalAnimationState globalAnimationState() {
        return globalAnimationState;
    }

    @Override
    public Rom getRom() {
        return com.openggf.data.RomBorrowedViewAccess.borrowedViewUnchecked(rom);
    }

    @Override
    public boolean isCompatible() {
        return true; // Detection already handled by Sonic3kRomDetector
    }

    @Override
    public String getIdentifier() {
        return "Sonic3k";
    }

    @Override
    public List<String> getTitleCards() {
        return List.of(
                "Angel Island Zone - Act 1", "Angel Island Zone - Act 2",
                "Hydrocity Zone - Act 1", "Hydrocity Zone - Act 2",
                "Marble Garden Zone - Act 1", "Marble Garden Zone - Act 2",
                "Carnival Night Zone - Act 1", "Carnival Night Zone - Act 2",
                "Flying Battery Zone - Act 1", "Flying Battery Zone - Act 2",
                "IceCap Zone - Act 1", "IceCap Zone - Act 2",
                "Launch Base Zone - Act 1", "Launch Base Zone - Act 2",
                "Mushroom Hill Zone - Act 1", "Mushroom Hill Zone - Act 2",
                "Sandopolis Zone - Act 1", "Sandopolis Zone - Act 2",
                "Lava Reef Zone - Act 1", "Lava Reef Zone - Act 2",
                "Sky Sanctuary Zone - Act 1", "Sky Sanctuary Zone - Act 2",
                "Death Egg Zone - Act 1", "Death Egg Zone - Act 2",
                "The Doomsday Zone");
    }

    /** {@code cmpi.b #3,(Last_star_post_hit).w} (sonic3k.asm:7716). */
    private static final int AIZ2_ACT_1_MUSIC_POST = 3;

    @Override
    public int getMusicId(int levelIdx) throws IOException {
        // Convert levelIdx to zone/act
        int s3kIdx = levelIdx;
        if (levelIdx >= 0xC0) {
            s3kIdx = levelIdx - 0xC0;
        }

        int zone = s3kIdx / 2;
        int act = s3kIdx % 2;

        // loc_622A (sonic3k.asm:7720-7730): only a fresh original-SK
        // Knuckles MHZ1 entry selects mus_Knuckles instead of the playlist.
        if (zone == Sonic3kZoneIds.ZONE_MHZ && act == 0
                && Sonic3kCartridgePolicy.isStandaloneSk(rom) && GameServices.hasRuntime()) {
            var main = GameServices.sprites().getMainPlayable();
            var checkpoint = GameServices.level().getCheckpointState();
            if (main != null && com.openggf.game.CharacterKey.KNUCKLES.equals(main.characterKey())
                    && (checkpoint == null || checkpoint.getLastCheckpointIndex() <= 0)) {
                return com.openggf.game.sonic3k.audio.Sonic3kMusic.KNUCKLES.id;
            }
        }
        // loc_61FC (sonic3k.asm:7705-7718): post 3 stands before the fire breath
        // miniboss, where AIZ2's resources are loaded but act 1's tune is still playing.
        // The results clear the mark for act 2 (loc_2DD06, sonic3k.asm:62753-62755). Leaving a
        // special stage sets bit 7 of it (loc_978E, sonic3k.asm:12153-12157), which fails the test.
        if (zone == Sonic3kZoneIds.ZONE_AIZ && act == 1 && GameServices.hasRuntime()
                && !GameServices.level().hasBigRingReturn()) {
            var checkpoint = GameServices.level().getCheckpointState();
            if (checkpoint != null && checkpoint.getStarPostActivationMark() == AIZ2_ACT_1_MUSIC_POST) {
                act = 0;
            }
        }
        if (GameServices.hasRuntime()) {
            return GameServices.module().getZoneRegistry().getMusicId(zone, act);
        }
        return fallbackZoneRegistry.getMusicId(zone, act);
    }

    @Override
    public Map<GameSound, Integer> getSoundMap() {
        return new Sonic3kAudioProfile().getSoundMap();
    }

    @Override
    public com.openggf.game.internal.PoweredAnimationSource loadPoweredAnimations(com.openggf.game.PlayerCharacter archetype) throws IOException {
        if (archetype != com.openggf.game.PlayerCharacter.TAILS_ALONE) return loadPoweredAnimations();
        var nativeArt = loadPlayerSpriteArt("tails");
        var profile = (com.openggf.sprites.animation.ScriptedVelocityAnimationProfile) nativeArt.animationProfile();
        var families = new Sonic3kGameModule().getDonorCapabilities()
                .forPlayableCharacter(archetype).getAnimationFamilies();
        // Tails has no alternate Super Sonic movement table. Keep his own ROM clocks.
        return new com.openggf.game.internal.PoweredAnimationSource(nativeArt.animationSet(), families,
                profile.getWalkSlopeFrameStride() * 2, profile.getRunSlopeFrameStride() * 2, 0, 0, 0);
    }

    @Override
    public com.openggf.game.internal.PoweredAnimationSource loadPoweredAnimations() throws IOException {
        loadPlayerSpriteArt("sonic");
        var families = new java.util.HashMap<>(new Sonic3kGameModule().getDonorCapabilities().getAnimationFamilies());
        families.put(33, new com.openggf.game.AnimationFamilies.Binding(null, com.openggf.game.CanonicalAnimation.WAIT, java.util.List.of(6)));
        return new com.openggf.game.internal.PoweredAnimationSource(playerArt.loadSuperSonicAnimationSet(), families, 8, 4, 0, 0, 0);
    }

    @Override
    public SpriteArtSet loadPlayerSpriteArt(String characterCode) throws IOException {
        if (playerArt == null) {
            playerArt = new Sonic3kPlayerArt(RomByteReader.fromRom(rom));
        }
        return playerArt.loadForCharacter(characterCode);
    }

    @Override
    public SpriteArtSet loadSpindashDustArt(String characterCode) throws IOException {
        if (dustArt == null) {
            dustArt = new Sonic3kDustArt(RomByteReader.fromRom(rom));
        }
        return dustArt.loadForCharacter(characterCode);
    }

    @Override
    public Palette loadCharacterPalette(String characterCode) {
        if (characterCode == null) {
            return null;
        }
        int paletteAddr;
        int paletteSize = Palette.PALETTE_SIZE_IN_ROM;
        if ("knuckles".equalsIgnoreCase(characterCode)) {
            paletteAddr = Sonic3kConstants.KNUCKLES_PALETTE_ADDR;
            paletteSize = 32; // Pal_Knuckles: 1 palette line
        } else {
            paletteAddr = Sonic3kConstants.SONIC_PALETTE_ADDR;
        }
        try {
            byte[] data = rom.readBytes(paletteAddr, paletteSize);
            Palette palette = new Palette();
            palette.fromSegaFormat(data);
            return palette;
        } catch (IOException e) {
            LOG.warning("Failed to load character palette for " + characterCode + ": " + e.getMessage());
            return null;
        }
    }

    Palette loadActiveMainCharacterPalette() {
        return loadCharacterPalette(resolveActiveMainCharacterCode());
    }

    com.openggf.level.rings.RingSpriteSheet loadRingSpriteSheet() throws IOException {
        return ringArt().load();
    }

    @Override
    public AnimatedPatternManager loadAnimatedPatternManager(Level level, int zoneIndex) throws IOException {
        if (level == null) {
            return null;
        }
        return getOrCreateLevelAnimationManager(level, zoneIndex);
    }

    @Override
    public AnimatedPaletteManager loadAnimatedPaletteManager(Level level, int zoneIndex) throws IOException {
        if (level == null) {
            return null;
        }
        return getOrCreateLevelAnimationManager(level, zoneIndex);
    }

    private Sonic3kLevelAnimationManager getOrCreateLevelAnimationManager(Level level, int zoneIndex) throws IOException {
        if (levelAnimationManager != null
                && levelAnimationLevel == level
                && levelAnimationZone == zoneIndex) {
            return levelAnimationManager;
        }
        int actIndex = GameServices.level().getCurrentAct();
        Sonic3kLoadBootstrap bootstrap = Sonic3kBootstrapResolver.resolve(zoneIndex, actIndex);
        levelAnimationManager = new Sonic3kLevelAnimationManager(
                RomByteReader.fromRom(rom), level, zoneIndex, actIndex, bootstrap.isSkipIntro(),
                globalAnimationState);
        levelAnimationLevel = level;
        levelAnimationZone = zoneIndex;
        return levelAnimationManager;
    }

    @Override
    public Level loadLevel(int levelIdx) throws IOException {
        return loadLevelWithDeferredResources(
                levelIdx, DeferredLevelResourceTracker.none());
    }

    /**
     * Publishes the fresh level terrain KosM streams through the native S3K
     * runtime queue. The level loader has already decoded the same ROM sources
     * synchronously; this submission models the ROM's hardware-owned handoff
     * without making gameplay depend on trace data.
     */
    @Override
    public void queueFreshLevelRuntimeArt(int levelIdx) throws IOException {
        // LoadLevelLoadBlock uses the same resolved selection as the CPU load.
        // Saved2_* has already been consumed by the delayed title handoff;
        // resolving bootstrap again here would select the opening intro art.
        var currentLevel = GameServices.level().getCurrentLevel();
        if (!(currentLevel instanceof Sonic3kLevel loadedLevel)) {
            throw new IllegalStateException("Fresh S3K terrain requires an installed S3K level");
        }
        // Authored native levels already contain their baked terrain and have no
        // LoadLevelLoadBlock ROM selection. This producer owns only stock terrain
        // KosM parents; player, object and results art keep their separate owners.
        if (!loadedLevel.hasStockRomZoneIdentity()) {
            return;
        }
        var sources = loadedLevel.terrainArtSources();
        int primaryArtAddr = sources.primary();
        int secondaryArtAddr = sources.secondary();
        S3kRuntimeArtCoordinator coordinator = S3kRuntimeArtCoordinator.current();
        // LoadLevelLoadBlock queues both parents at the call and only then
        // blocks at loc_7870 until Kos_modules_left reaches zero
        // (docs/skdisasm/sonic3k.asm:9763 and 9734 queue the two parents,
        // 9736-9743 is the wait; Level: calls it at :7793), so the
        // parents are in the FIFO before anything else can reach it. Nothing
        // in Level: defers that queueing, and the enemy art that follows comes
        // later still, from Obj_TitleCardWait2's LoadEnemyArt (:62338). A
        // deferred publication inverted that order: it released the slots it
        // had, and the following level frames' object art took all four before
        // the deferred batch could retry, leaving the terrain art permanently
        // starved behind a full FIFO.
        // Reaching LoadLevelLoadBlock means the card's own modules have already
        // drained (Obj_TitleCardCreate waits on Kos_modules_left, :62209-62211).
        // A caller that arrives while they are still outstanding is ahead of
        // that gate, and waits for the queue rather than queueing behind it.
        if (coordinator.freshLevelArtWaitsForModuleQueue()) {
            coordinator.deferFreshLevelRuntimeArt(
                    rom, primaryArtAddr, secondaryArtAddr);
        } else {
            coordinator.submitFreshLevelRuntimeArt(
                    rom, primaryArtAddr, secondaryArtAddr);
        }
    }

    @Override
    public Level loadLevelWithDeferredResources(
            int levelIdx,
            DeferredLevelResourceTracker deferredResources)
            throws IOException {
        LevelBuildInputs inputs = captureLevelBuildInputs(levelIdx, true);
        com.openggf.game.sonic3k.resources.S3kFrontendPatternResidency.validate(inputs.frontendPatterns());
        // Load_Level does not clear Block_table. Capture only this synchronous,
        // executing predecessor; prepared builds have no predecessor identity.
        var levelManager = GameServices.levelOrNull();
        Sonic3kLevel.ResidentChunkPatterns residentChunks =
                levelManager != null && inputs.retainResidentDefinitions()
                        && levelManager.getCurrentLevel() instanceof Sonic3kLevel resident
                        && resident.hasStockRomZoneIdentity()
                        ? resident.residentChunkPatterns() : Sonic3kLevel.ResidentChunkPatterns.EMPTY;
        Sonic3kLevel level = buildLevel(levelIdx, deferredResources, true, inputs, residentChunks);
        finishLevelLoad(level, levelIdx);
        com.openggf.game.sonic3k.resources.S3kFrontendPatternResidency.installed(inputs.frontendPatterns());
        return level;
    }

    /** Immutable source selection made before Get_LevelSizeStart consumes saved-entry ownership. */
    record FreshLoadSelection(LevelBuildInputs inputs,
            com.openggf.game.internal.NativeLevelLoadInputs displayInputs,
            com.openggf.game.internal.NativeLevelLoadInputs dataInputs,
            com.openggf.game.internal.NativeLevelLoadInputs setupInputs,
            com.openggf.game.internal.NativeLevelLoadInputs initialObjectInputs) { }

    FreshLoadSelection selectFreshLevelLoad(int levelIndex) throws IOException {
        LevelBuildInputs inputs = captureLevelBuildInputs(levelIndex, true);
        int[] identity = zoneAndActOf(levelIndex);
        var resources = Sonic3kLevelResourceProfile.resolve(identity[0], identity[1]);
        int llb = Sonic3kConstants.LEVEL_LOAD_BLOCK_ADDR
                + resolveLevelLoadBlockIndex(identity[0], identity[1], inputs.bootstrap()) * 24;
        int layoutEntry = Sonic3kConstants.LEVEL_PTRS_ADDR
                + resources.tableIndex() * Sonic3kConstants.LEVEL_PTRS_ENTRY_SIZE;
        int layout = resources.customResources().isPresent()
                ? resources.requireCustomResources().layoutAddress()
                : getLayoutAddr(resources.romZone(), resources.romAct());
        int playerMode = switch (com.openggf.game.session.ActiveGameplayTeamResolver
                .resolvePlayerCharacter(GameServices.configuration())) {
            case SONIC_AND_TAILS -> 0; case SONIC_ALONE -> 1;
            case TAILS_ALONE -> 2; case KNUCKLES -> 3;
        };
        var reader = RomByteReader.fromRom(rom);
        var regions = java.util.List.of(
                new com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection(llb, 24),
                new com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection(layoutEntry, 4));
        // These are source choices, never resident-cache contents or decoded progress.
        var choices = new java.util.ArrayList<Integer>();
        for (int offset = 0; offset < 24; offset += 4) choices.add(rom.read32BitAddr(llb + offset) & 0xFFFFFF);
        var custom = resources.customResources().orElse(null);
        if (custom != null) {
            choices.set(0, custom.primaryArtAddress()); choices.set(1, custom.secondaryArtAddress());
            choices.set(2, custom.primaryBlocksAddress()); choices.set(3, custom.secondaryBlocksAddress());
            choices.set(4, custom.primaryChunksAddress()); choices.set(5, custom.secondaryChunksAddress());
        }
        var overlay = resolveGameplayOverlay(identity[0], identity[1], inputs.bootstrap(),
                resolveLevelLoadBlockIndex(identity[0], identity[1], inputs.bootstrap()), choices.get(1), choices.get(3));
        choices.set(1, overlay.secondaryArtAddr()); choices.set(3, overlay.secondaryBlocksAddr());
        choices.add(layout);
        int resourceIndex = resources.romZone() * 2 + resources.romAct();
        // Pinned LevelSetupArray at $4E458 interleaves setup/event pairs, 32 bytes per zone.
        // j_LevelSetup $1C2AA -> LevelSetup $4E35C; sonic3k.asm:102251-102305.
        int setupEntry = 0x04E458 + resources.romZone() * 32 + resources.romAct() * 8;
        int startEntry = (playerMode == 3 ? Sonic3kConstants.KNUX_START_LOCATIONS_ADDR
                : Sonic3kConstants.SONIC_START_LOCATIONS_ADDR) + resourceIndex * 4;
        return new FreshLoadSelection(inputs,
                com.openggf.game.internal.NativeLevelLoadInputs.fromRom(reader, java.util.List.of(), java.util.List.of(0)),
                com.openggf.game.internal.NativeLevelLoadInputs.fromRom(reader, regions, choices),
                com.openggf.game.internal.NativeLevelLoadInputs.fromRom(reader, java.util.List.of(
                        new com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection(setupEntry, 8),
                        new com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection(
                                getLevelBoundariesAddr(resources.romZone(), resources.romAct(), inputs.bootstrap()), 8)), java.util.List.of(playerMode)),
                com.openggf.game.internal.NativeLevelLoadInputs.fromRom(reader, java.util.List.of(
                        new com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection(Sonic3kConstants.SPRITE_LOC_PTRS_ADDR + resourceIndex * 4, 4),
                        new com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection(Sonic3kConstants.RING_LOC_PTRS_ADDR + resourceIndex * 4, 4),
                        new com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection(startEntry, 4)), java.util.List.of(playerMode)));
    }

    Sonic3kLevel loadFreshLevelPrefix(int levelIndex, FreshLoadSelection selected) throws IOException {
        com.openggf.game.sonic3k.resources.S3kFrontendPatternResidency.validate(selected.inputs().frontendPatterns());
        Sonic3kLevel level = buildLevel(levelIndex, DeferredLevelResourceTracker.none(), true,
                selected.inputs(), Sonic3kLevel.ResidentChunkPatterns.EMPTY, Sonic3kLevel.TerrainBuild.NATIVE_DEFERRED);
        finishLevelLoad(level, levelIndex);
        com.openggf.game.sonic3k.resources.S3kFrontendPatternResidency.installed(selected.inputs().frontendPatterns());
        return level;
    }

    /** Captures live character/bootstrap choices before the ROM worker starts. */
    @Override
    public Callable<PreparedLevelBuild> prepareLevelBuildTask(int levelIndex, String mutationKey) {
        LevelBuildInputs inputs = captureLevelBuildInputs(levelIndex, false);
        return () -> {
            Sonic3kLevel level = buildLevel(
                    levelIndex, DeferredLevelResourceTracker.none(), false, inputs);
            S3kSeamlessMutationExecutor.prepareLayoutForMutation(level, mutationKey);
            int[] zoneAct = zoneAndActOf(levelIndex);
            warmKosInspections(zoneAct[0], zoneAct[1], inputs.bootstrap());
            if (S3kSeamlessMutationExecutor.MUTATION_AIZ1_POST_RELOAD_ACT2.equals(mutationKey)) {
                // This plan's mapping builders read only these detached ROM patterns.
                level.attachPreparedLevelArt(Sonic3kObjectArtProvider.buildLevelArtSheets(
                        level, zoneAct[0], zoneAct[1], RomByteReader.fromRom(rom)));
            }
            level.attachPreparedStandaloneArt(
                    Sonic3kObjectArtProvider.buildStandaloneArtSheets(rom, zoneAct[0], zoneAct[1]));
            return new PreparedSonic3kLevelBuild(levelIndex, level, inputs.frontendPatterns(), null, null);
        };
    }

    static void linkHostedEntryTypes() {
        linkHostedEntryTypes(true);
    }

    private static void linkHostedEntryTypes(boolean includeIslandIntro) {
        // Link the loop's existing first-frame owners, without advancing a
        // single timer or creating placements in the live world.
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                Sonic3kLevel.class, Sonic3kZoneFeatureProvider.class, Sonic3kPlcLoader.class,
                Sonic3kObjectArtProvider.class, Sonic3kPlcArtRegistry.class, Sonic3kPlayerArt.class,
                Sonic3kLevelAnimationManager.class, Sonic3kPatternAnimator.class, Sonic3kPaletteCycler.class,
                com.openggf.game.sonic3k.audio.Sonic3kAudioProfile.class,
                com.openggf.game.sonic3k.audio.smps.Sonic3kSmpsLoader.class,
                com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator.class,
                com.openggf.game.sonic3k.resources.S3kKosModuleQueue.class,
                com.openggf.game.sonic3k.resources.S3kKosDecompressionQueue.class,
                com.openggf.game.sonic3k.render.S3kPhysicalDisplayWorld.class,
                com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.class,
                com.openggf.game.sonic3k.timing.S3kVIntDma.class,
                com.openggf.game.sonic3k.timing.S3kVIntInstructionCycles.class,
                com.openggf.game.sonic3k.objects.Sonic3kMonitorObjectInstance.class,
                com.openggf.game.sonic3k.Sonic3kStandaloneStartup.class,
                com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager.class,
                com.openggf.game.sonic3k.runtime.LbzZoneRuntimeState.class,
                S3kPaletteWriteSupport.class);
        if (includeIslandIntro) {
            // The event and rendering queries inspect these types even
            // before the camera reaches the first encounter.
            com.openggf.level.resources.HostedEntryLinkage.prepare(
                    com.openggf.game.sonic3k.objects.AizBattleshipInstance.class,
                    com.openggf.game.sonic3k.objects.AizMinibossInstance.class,
                    com.openggf.game.sonic3k.objects.AizMinibossBodyChild.class,
                    com.openggf.game.sonic3k.objects.AizMinibossArmChild.class,
                    com.openggf.game.sonic3k.objects.AizMinibossFlameBarrelChild.class,
                    com.openggf.game.sonic3k.objects.AizMinibossSwingMotion.class,
                    com.openggf.game.sonic3k.difficulty.AizMinibossAttackPolicy.class,
                    com.openggf.game.sonic3k.objects.AizEndBossInstance.class,
                    com.openggf.game.sonic3k.objects.Aiz2BossEndSequenceState.class);
        }
    }

    @Override
    public PreparedLevelBuild buildHostedEntry(int levelIndex, String character, EntryUse use) throws IOException {
        int[] target = zoneAndActOf(levelIndex);
        var inputs = new LevelBuildInputs(Sonic3kBootstrapResolver.resolve(target[0], target[1]).mode(),
                character, false, null, new byte[0], false);
        var level = buildLevel(levelIndex, DeferredLevelResourceTracker.none(), false, inputs);
        if (use == EntryUse.PLAY) warmKosInspections(target[0], target[1], inputs.bootstrap());
        level.attachPreparedLevelArt(Sonic3kObjectArtProvider.buildLevelArtSheets(
                level, target[0], target[1], RomByteReader.fromRom(rom)));
        level.attachPreparedStandaloneArt(Sonic3kObjectArtProvider.buildStandaloneArtSheets(
                rom, target[0], target[1]));
        linkHostedEntryTypes(target[0] == Sonic3kZoneIds.ZONE_AIZ);
        return new PreparedSonic3kLevelBuild(levelIndex, level, null, inputs, null);
    }

    @Override
    public Callable<PreparedLevelBuild> prepareResidentActTransitionTask(
            int levelIndex, boolean omitSecondaryLevelPlc) {
        int[] target = zoneAndActOf(levelIndex);
        LevelBuildInputs inputs = captureRomBuildInputs(target, omitSecondaryLevelPlc, true, new byte[0]);
        if (Sonic3kDeferredLevelResourceProfile.forLevelLoadBlock(
                resolveLevelLoadBlockIndex(target[0], target[1], inputs.bootstrap())) != null) {
            return null;
        }
        return () -> {
            Sonic3kLevel level = buildLevel(levelIndex, DeferredLevelResourceTracker.none(), false,
                    inputs, Sonic3kLevel.ResidentChunkPatterns.EMPTY, Sonic3kLevel.TerrainBuild.TRANSITION_PREFIX);
            level.attachPreparedStandaloneArt(
                    Sonic3kObjectArtProvider.buildStandaloneArtSheets(rom, target[0], target[1]));
            return new PreparedSonic3kLevelBuild(levelIndex, level, inputs.frontendPatterns(), null, inputs);
        };
    }

    @Override
    public boolean transitionInputsStillMatch(PreparedLevelBuild build,
                                              DeferredLevelResourceTracker deferredResources) {
        if (!(build instanceof PreparedSonic3kLevelBuild prepared)) {
            return false;
        }
        LevelBuildInputs expected = prepared.transitionInputs();
        if (expected == null) {
            return !deferredResources.hasExplicitPolicy();
        }
        var manager = GameServices.levelOrNull();
        var request = manager == null ? null : manager.getExecutingSeamlessTransitionRequest();
        return deferredResources.isEmpty() && request != null
                && sameBuildInputs(expected, captureRomBuildInputs(zoneAndActOf(prepared.levelIndex()),
                        request.omitSecondaryLevelPlc(), true, new byte[0]));
    }

    /**
     * A reload's synchronous {@link #loadLevel} builds from {@link #captureLevelBuildInputs}
     * with no resident predecessor definitions unless it is a seamless transition or a
     * native continuation; those keep the live Block_table and chunk patterns
     * ({@code Load_Level} does not clear them), so they stay synchronous here. Otherwise
     * the build is a function of these inputs and the ROM alone.
     */
    @Override
    public Callable<PreparedLevelBuild> prepareReloadBuildTask(int levelIndex) {
        LevelBuildInputs inputs = captureLevelBuildInputs(levelIndex, true);
        if (inputs.retainResidentDefinitions()) {
            return null;
        }
        return () -> {
            Sonic3kLevel level = buildLevel(levelIndex, DeferredLevelResourceTracker.none(), false, inputs);
            int[] zoneAct = zoneAndActOf(levelIndex);
            warmKosInspections(zoneAct[0], zoneAct[1], inputs.bootstrap());
            level.attachPreparedLevelArt(Sonic3kObjectArtProvider.buildLevelArtSheets(
                    level, zoneAct[0], zoneAct[1], RomByteReader.fromRom(rom)));
            level.attachPreparedStandaloneArt(
                    Sonic3kObjectArtProvider.buildStandaloneArtSheets(rom, zoneAct[0], zoneAct[1]));
            return new PreparedSonic3kLevelBuild(levelIndex, level, inputs.frontendPatterns(), inputs, null);
        };
    }

    @Override
    public boolean reloadInputsStillMatch(PreparedLevelBuild build) {
        if (!(build instanceof PreparedSonic3kLevelBuild prepared) || prepared.reloadInputs() == null) {
            return false;
        }
        return sameBuildInputs(prepared.reloadInputs(), captureLevelBuildInputs(prepared.levelIndex(), true));
    }

    private static boolean sameBuildInputs(LevelBuildInputs a, LevelBuildInputs b) {
        var seedA = a.frontendPatterns();
        var seedB = b.frontendPatterns();
        boolean sameSeed = seedA == null ? seedB == null : seedB != null && seedA.owner() == seedB.owner()
                && seedA.generation() == seedB.generation()
                && java.util.Arrays.equals(seedA.packed(), seedB.packed());
        return sameSeed && a.bootstrapMode() == b.bootstrapMode()
                && java.util.Objects.equals(a.mainCharacter(), b.mainCharacter())
                && a.omitSecondaryLevelPlc() == b.omitSecondaryLevelPlc()
                && a.retainResidentDefinitions() == b.retainResidentDefinitions()
                && java.util.Arrays.equals(a.residentBlocks(), b.residentBlocks());
    }

    /** Publishes graphics and builds live-service-dependent art on the frame thread. */
    @Override
    public Level installPreparedLevel(PreparedLevelBuild build) throws IOException {
        if (!(build instanceof PreparedSonic3kLevelBuild prepared)) {
            throw new IllegalArgumentException("not an S3K prepared level build: " + build);
        }
        com.openggf.game.sonic3k.resources.S3kFrontendPatternResidency.validate(prepared.frontendPatterns());
        Sonic3kLevel level = prepared.level();
        if (prepared.transitionInputs() != null) {
            var manager = GameServices.level();
            var previous = manager.getCurrentLevel();
            level.finishPreparedTransitionTerrain(previous instanceof Sonic3kLevel resident
                    && resident.hasStockRomZoneIdentity() ? resident : null);
        }
        level.publishGraphics(GameServices.graphics());
        int[] zoneAct = zoneAndActOf(prepared.levelIndex());
        if (prepared.transitionInputs() == null && prepared.reloadInputs() == null && !level.hasPreparedLevelArt()) {
            level.attachPreparedLevelArt(Sonic3kObjectArtProvider.buildLevelArtSheets(
                    level, zoneAct[0], zoneAct[1], RomByteReader.fromRom(rom)));
        }
        finishLevelLoad(level, prepared.levelIndex());
        com.openggf.game.sonic3k.resources.S3kFrontendPatternResidency.installed(prepared.frontendPatterns());
        return level;
    }

    /** {@code reloadInputs} is set only for a reload build, which must match them at install. */
    private record PreparedSonic3kLevelBuild(int levelIndex, Sonic3kLevel level,
            com.openggf.game.sonic3k.resources.S3kFrontendPatternResidency.Seed frontendPatterns,
            LevelBuildInputs reloadInputs, LevelBuildInputs transitionInputs)
            implements PreparedLevelBuild {
        @Override
        public boolean hasPostMutationLayout() {
            return transitionInputs == null;
        }
    }

    /**
     * A level built for presentation only (mod scene backdrops and overviews): the same ROM decode as a
     * prepared build, but with explicit inputs instead of {@link #captureLevelBuildInputs},
     * so the result never depends on the user's intro setting, the session team or a live
     * level, and nothing is published to graphics. Sonic's character palette and PLCs are
     * used. Never installed; reads only the ROM, on the calling thread.
     */
    Sonic3kLevel buildDetachedLevel(int zone, int act, Sonic3kLoadBootstrap.Mode bootstrapMode)
            throws IOException {
        return buildLevel(zone * Sonic3kConstants.ACTS_PER_ZONE_STRIDE + act, DeferredLevelResourceTracker.none(),
                false, new LevelBuildInputs(bootstrapMode, "sonic", false, null, new byte[0], false));
    }

    private record LevelBuildInputs(Sonic3kLoadBootstrap.Mode bootstrapMode, String mainCharacter,
                                    boolean omitSecondaryLevelPlc,
            com.openggf.game.sonic3k.resources.S3kFrontendPatternResidency.Seed frontendPatterns,
            byte[] residentBlocks, boolean retainResidentDefinitions) {
        LevelBuildInputs { residentBlocks = residentBlocks.clone(); }
        Sonic3kLoadBootstrap bootstrap() {
            // Level construction consumes only the mode, never the mutable start-position array.
            return new Sonic3kLoadBootstrap(bootstrapMode, null);
        }
    }

    private LevelBuildInputs captureLevelBuildInputs(int levelIndex, boolean synchronousLoad) {
        int[] zoneAct = zoneAndActOf(levelIndex);
        var levelManager = GameServices.levelOrNull();
        var transitionRequest = levelManager != null
                ? levelManager.getExecutingSeamlessTransitionRequest() : null;
        // loc_7F310 -> StartNewLevel preserves RAM_start across a native Act3
        // continuation; LoadLevelLoadBlock2 overwrites only its decoded prefix.
        // beginLoad already validated the continuation's target before entering
        // LOADING. Require this exact destination too; a cold/manual/unrelated
        // build or a prepared worker must not borrow arbitrary live definitions.
        boolean nativeContinuation = synchronousLoad && levelManager != null
                && com.openggf.level.LevelContinuationCarry.bypassesInitialPresentation(levelManager)
                && levelManager.getCurrentZone() == zoneAct[0]
                && levelManager.getCurrentAct() == zoneAct[1];
        // Both native definition tables share this owner/target qualification.
        // Known16 bytes are captured only by the synchronous load entry above;
        // prepared/default builds still pass ResidentChunkPatterns.EMPTY.
        boolean retainResidentDefinitions = transitionRequest != null || nativeContinuation;
        return captureRomBuildInputs(zoneAct, transitionRequest != null && transitionRequest.omitSecondaryLevelPlc(),
                retainResidentDefinitions,
                retainResidentDefinitions
                        && levelManager.getCurrentLevel() instanceof Sonic3kLevel resident
                        && resident.hasStockRomZoneIdentity() ? resident.residentBlockBytes() : new byte[0]);
    }

    private LevelBuildInputs captureRomBuildInputs(int[] zoneAct, boolean omitSecondaryLevelPlc,
                                                    boolean retainResidentDefinitions, byte[] residentBlocks) {
        var frontendPatterns = com.openggf.game.sonic3k.resources.S3kFrontendPatternResidency.currentOrNull();
        return new LevelBuildInputs(
                Sonic3kBootstrapResolver.resolve(zoneAct[0], zoneAct[1]).mode(),
                resolveActiveMainCharacterCode(), omitSecondaryLevelPlc,
                frontendPatterns == null ? null : frontendPatterns.seed(),
                residentBlocks, retainResidentDefinitions);
    }

    /**
     * Inspects the target level's LevelLoadBlock Kosinski streams into
     * {@link KosinskiInspectionCache} so the transition owner's later
     * {@code Queue_Kos}/{@code Queue_Kos_Module} submissions of the same
     * streams do not decode them on the submitting frame. Values only; the
     * submissions themselves still happen where the ROM makes them.
     */
    private void warmKosInspections(int zone, int act, Sonic3kLoadBootstrap bootstrap) throws IOException {
        int llbIndex = resolveLevelLoadBlockIndex(zone, act, bootstrap);
        int llbAddr = Sonic3kConstants.LEVEL_LOAD_BLOCK_ADDR
                + llbIndex * Sonic3kConstants.LEVEL_LOAD_BLOCK_ENTRY_SIZE;
        int primaryArt = rom.read32BitAddr(llbAddr) & 0x00FFFFFF;
        int secondaryArt = rom.read32BitAddr(llbAddr + 4) & 0x00FFFFFF;
        int primaryBlocks = rom.read32BitAddr(llbAddr + 8) & 0x00FFFFFF;
        int secondaryBlocks = rom.read32BitAddr(llbAddr + 12) & 0x00FFFFFF;
        int primaryChunks = rom.read32BitAddr(llbAddr + 16) & 0x00FFFFFF;
        int secondaryChunks = rom.read32BitAddr(llbAddr + 20) & 0x00FFFFFF;
        for (int source : new int[] {primaryBlocks, secondaryBlocks, primaryChunks, secondaryChunks}) {
            if (source > 0) {
                KosinskiInspectionCache.inspectStandard(rom, source);
            }
        }
        for (int source : new int[] {primaryArt, secondaryArt}) {
            if (source > 0) {
                KosinskiInspectionCache.inspectModuled(rom, source);
            }
        }
    }

    /** Converts a level index (with the optional 0xC0 lock-on offset) to {zone, act}. */
    private static int[] zoneAndActOf(int levelIdx) {
        int s3kIdx = levelIdx >= 0xC0 ? levelIdx - 0xC0 : levelIdx;
        return new int[] {s3kIdx / 2, s3kIdx % 2};
    }

    /**
     * Load-time steps that follow level construction on the frame thread:
     * lock-on palette overrides and the AIZ intro overlay preload.
     */
    private void finishLevelLoad(Sonic3kLevel level, int levelIdx) {
        int[] zoneAct = zoneAndActOf(levelIdx);
        int zone = zoneAct[0];
        int act = zoneAct[1];
        Sonic3kLoadBootstrap bootstrap = Sonic3kBootstrapResolver.resolve(zone, act);
        applyLockOnStartupPalette(level, zone, act);

        // Pre-decompress AIZ intro overlay data during level load so the
        // terrain swap at camera X=0x1400 doesn't pay the Kosinski decode cost.
        // This path also runs in raw level-loading tests without a gameplay
        // runtime, so keep it ROM-backed rather than resolving ObjectServices.
        boolean isAizIntro = zone == 0 && act == 0
                && bootstrap != null
                && bootstrap.mode() == Sonic3kLoadBootstrap.Mode.INTRO;
        if (isAizIntro) {
            AizIntroTerrainSwap.preloadOverlayData(rom);
        }
    }

    private synchronized Sonic3kRingArt ringArt() {
        if (ringArt == null) {
            ringArt = new Sonic3kRingArt(rom);
        }
        return ringArt;
    }

    /**
     * ROM-only level construction shared by the synchronous load and the
     * prepared (off-thread) build. Reads the ROM and immutable configuration
     * only; {@code publishGraphics} false defers palette/pattern publication
     * to {@link Sonic3kLevel#publishGraphics}.
     */
    private Sonic3kLevel buildLevel(
            int levelIdx,
            DeferredLevelResourceTracker deferredResources,
            boolean publishGraphics)
            throws IOException {
        return buildLevel(levelIdx, deferredResources, publishGraphics,
                captureLevelBuildInputs(levelIdx, false));
    }

    private Sonic3kLevel buildLevel(
            int levelIdx,
            DeferredLevelResourceTracker deferredResources,
            boolean publishGraphics,
            LevelBuildInputs inputs) throws IOException {
        return buildLevel(levelIdx, deferredResources, publishGraphics, inputs,
                Sonic3kLevel.ResidentChunkPatterns.EMPTY);
    }

    private Sonic3kLevel buildLevel(
            int levelIdx, DeferredLevelResourceTracker deferredResources,
            boolean publishGraphics, LevelBuildInputs inputs,
            Sonic3kLevel.ResidentChunkPatterns residentChunks) throws IOException {
        return buildLevel(levelIdx, deferredResources, publishGraphics, inputs, residentChunks, Sonic3kLevel.TerrainBuild.FULL);
    }

    private Sonic3kLevel buildLevel(
            int levelIdx, DeferredLevelResourceTracker deferredResources,
            boolean publishGraphics, LevelBuildInputs inputs,
            Sonic3kLevel.ResidentChunkPatterns residentChunks, Sonic3kLevel.TerrainBuild terrainBuild) throws IOException {
        int[] zoneAct = zoneAndActOf(levelIdx);
        int zone = zoneAct[0];
        int act = zoneAct[1];
        Sonic3kLoadBootstrap bootstrap = inputs.bootstrap();
        Sonic3kLevelResourceProfile resourceProfile =
                Sonic3kLevelResourceProfile.resolve(zone, act);
        int resourceZone = resourceProfile.romZone();
        int resourceAct = resourceProfile.romAct();

        LOG.info(String.format("Loading S3K level: zone=%d act=%d (levelIdx=0x%X)", zone, act, levelIdx));

        // Read LevelLoadBlock entry for this zone/act
        int llbIndex = resolveLevelLoadBlockIndex(zone, act, bootstrap);
        if (llbIndex != zone * Sonic3kConstants.ACTS_PER_ZONE_STRIDE + act) {
            LOG.info(String.format("  Using alternate LevelLoadBlock index %d for bootstrap mode %s",
                    llbIndex, bootstrap.mode()));
        }
        int llbAddr = Sonic3kConstants.LEVEL_LOAD_BLOCK_ADDR
                + llbIndex * Sonic3kConstants.LEVEL_LOAD_BLOCK_ENTRY_SIZE;

        // Parse 24-byte LevelLoadBlock entry
        int word0 = rom.read32BitAddr(llbAddr);       // (plc1 << 24) | primaryArtAddr
        int word1 = rom.read32BitAddr(llbAddr + 4);   // (plc2 << 24) | secondaryArtAddr
        int word2 = rom.read32BitAddr(llbAddr + 8);   // (palette << 24) | primaryBlocksAddr
        int word3 = rom.read32BitAddr(llbAddr + 12);  // (palette << 24) | secondaryBlocksAddr
        int word4 = rom.read32BitAddr(llbAddr + 16);  // primaryChunksAddr
        int word5 = rom.read32BitAddr(llbAddr + 20);  // secondaryChunksAddr

        int plcPrimary = (word0 >>> 24) & 0xFF;
        int plcSecondary = (word1 >>> 24) & 0xFF;
        int primaryArtAddr = word0 & 0x00FFFFFF;
        int secondaryArtAddr = word1 & 0x00FFFFFF;
        int paletteIndex = (word2 >> 24) & 0xFF;
        int primaryBlocksAddr = word2 & 0x00FFFFFF;
        int secondaryBlocksAddr = word3 & 0x00FFFFFF;
        int primaryChunksAddr = word4 & 0x00FFFFFF;
        int secondaryChunksAddr = word5 & 0x00FFFFFF;
        var customResources = resourceProfile.customResources().orElse(null);
        if (customResources != null) {
            // HPZS is assembled from explicit ROM sources by the special-stage
            // return path; consume the typed profile instead of relying on the
            // coincidentally adjacent generic table layout.
            plcPrimary = customResources.primaryPlc();
            plcSecondary = customResources.secondaryPlc();
            primaryArtAddr = customResources.primaryArtAddress();
            secondaryArtAddr = customResources.secondaryArtAddress();
            primaryBlocksAddr = customResources.primaryBlocksAddress();
            secondaryBlocksAddr = customResources.secondaryBlocksAddress();
            primaryChunksAddr = customResources.primaryChunksAddress();
            secondaryChunksAddr = customResources.secondaryChunksAddress();
        }
        Sonic3kDeferredLevelResourceProfile deferredProfile =
                Sonic3kDeferredLevelResourceProfile.forLevelLoadBlock(
                        llbIndex);
        SecondaryResourceSources deferredSources =
                deferredProfile != null
                        ? readSecondaryResourceSources(
                                deferredProfile
                                        .deferredSourceLevelLoadBlockIndex())
                        : null;
        DeferredLevelResourceManifest expectedDeferredManifest =
                deferredProfile != null
                        ? deferredProfile.manifest(
                                deferredSources.art(),
                                deferredSources.chunks(),
                                deferredSources.blocks())
                        : DeferredLevelResourceManifest.EMPTY;
        DeferredLevelResourceTracker activeDeferredResources =
                deferredResources != null
                        ? deferredResources
                        : DeferredLevelResourceTracker.none();
        if (!activeDeferredResources.hasExplicitPolicy()
                && deferredProfile != null
                && deferredProfile.initiallyDeferred()) {
            activeDeferredResources =
                    expectedDeferredManifest.newTracker();
        }
        if (activeDeferredResources.hasExplicitPolicy()
                && deferredProfile != null) {
            activeDeferredResources.verifyExactRequest(
                    expectedDeferredManifest);
        }

        ResolvedGameplayOverlay overlay = resolveGameplayOverlay(
                zone, act, bootstrap, llbIndex,
                secondaryArtAddr, secondaryBlocksAddr);
        secondaryArtAddr = overlay.secondaryArtAddr();
        secondaryBlocksAddr = overlay.secondaryBlocksAddr();
        if (overlay.applied()) {
            LOG.info(String.format("  AIZ1 overlay bridge active: art2=0x%06X blocks2=0x%06X",
                    secondaryArtAddr, secondaryBlocksAddr));
        }

        LOG.info(String.format("  LLB entry: plc1=0x%02X plc2=0x%02X art1=0x%06X art2=0x%06X " +
                        "blocks1=0x%06X blocks2=0x%06X chunks1=0x%06X chunks2=0x%06X pal=%d",
                plcPrimary, plcSecondary,
                primaryArtAddr, secondaryArtAddr, primaryBlocksAddr, secondaryBlocksAddr,
                primaryChunksAddr, secondaryChunksAddr, paletteIndex));

        // Build resource plan
        LevelResourcePlan.Builder planBuilder = LevelResourcePlan.builder();
        // Patterns (KosM)
        planBuilder.addPatternOp(LoadOp.kosinskiMBase(primaryArtAddr));
        if (secondaryArtAddr != primaryArtAddr && secondaryArtAddr > 0) {
            boolean deferred = deferredProfile != null
                    && deferredProfile.defersPatterns()
                    && activeDeferredResources.omitIfRequested(
                            deferredProfile.patternDescriptor(
                                    secondaryArtAddr));
            if (!deferred) {
                planBuilder.addPatternOp(
                        LoadOp.kosinskiMAppend(secondaryArtAddr));
            }
        }
        addLevelPlcPatternOps(planBuilder, zone, act, bootstrap, plcPrimary, plcSecondary,
                inputs.mainCharacter(), inputs.omitSecondaryLevelPlc());

        // Blocks (16x16, Kosinski) - "chunks" in engine terminology.
        // ROM LoadLevelLoadBlock2 reuses a1 across both Kos_Decomp calls, so the
        // second stream appends immediately after the first in Block_table.
        planBuilder.addChunkOp(LoadOp.kosinskiBase(primaryBlocksAddr));
        if (secondaryBlocksAddr != primaryBlocksAddr && secondaryBlocksAddr > 0) {
            boolean deferred = deferredProfile != null
                    && deferredProfile.defersChunks()
                    && activeDeferredResources.omitIfRequested(
                            deferredProfile.chunkDescriptor(
                                    secondaryBlocksAddr));
            if (!deferred) {
                planBuilder.addChunkOp(
                        LoadOp.kosinskiAppend(secondaryBlocksAddr));
            }
        }

        // Chunks (128x128, Kosinski) - "blocks" in engine terminology.
        // Same as above: destination pointer is preserved by Kos_Decomp, so
        // the secondary stream appends after primary in RAM_start.
        planBuilder.addBlockOp(LoadOp.kosinskiBase(primaryChunksAddr));
        if (secondaryChunksAddr != primaryChunksAddr && secondaryChunksAddr > 0) {
            boolean deferred = deferredProfile != null
                    && deferredProfile.defersBlocks()
                    && activeDeferredResources.omitIfRequested(
                            deferredProfile.blockDescriptor(
                                    secondaryChunksAddr));
            if (!deferred) {
                planBuilder.addBlockOp(
                        LoadOp.kosinskiAppend(secondaryChunksAddr));
            }
        }
        if (deferredProfile != null
                && deferredProfile.deferredSourceLevelLoadBlockIndex()
                        != llbIndex) {
            for (var descriptor
                    : expectedDeferredManifest.descriptors()) {
                if (!activeDeferredResources.omitIfRequested(descriptor)) {
                    throw new IllegalStateException(
                            "target profile did not request its deferred declaration: "
                                    + descriptor);
                }
            }
        }
        activeDeferredResources.verifyFullyConsumed();

        // Collision indices (loaded directly, not through resource plan)
        // Returns [primaryAddr, secondaryAddr, interleavedFlag]
        CollisionAddressInfo collisionInfo =
                getCollisionAddresses(resourceZone, resourceAct);
        int primaryCollisionAddr = collisionInfo.primaryAddress();
        int secondaryCollisionAddr = collisionInfo.secondaryAddress();
        boolean interleavedCollision = collisionInfo.interleaved();

        LevelResourcePlan plan = planBuilder.build();

        // Get layout address from LevelPtrs
        int layoutAddr = customResources != null
                ? customResources.layoutAddress()
                : getLayoutAddr(resourceZone, resourceAct);

        // Get level boundaries address from LevelSizes
        int boundariesAddr =
                getLevelBoundariesAddr(resourceZone, resourceAct, bootstrap);
        Integer boundariesMinXOverride = null;
        if (zone == 0 && act == 0
                && bootstrap != null
                && bootstrap.mode() == Sonic3kLoadBootstrap.Mode.INTRO) {
            // ROM Get_LevelSizeStart uses AIZ intro LevelSizes profile, then overrides min X to 0
            // for the intro start (x=$40, y=$420).
            boundariesMinXOverride = 0;
        } else if (zone == Sonic3kZoneIds.ZONE_MHZ && act == 0
                && !"knuckles".equalsIgnoreCase(inputs.mainCharacter())) {
            // ROM Get_LevelSizeStart loc_1BF1E (sonic3k.asm:38254-38265): for MHZ1
            // (Current_zone_and_act==$0700) played as Sonic/Tails (Player_mode<3,
            // cmpi.w #3/bhs.s skip) with Sonic 3 locked on (SK_alone_flag==0), the
            // level-load routine overrides Camera_min_X_pos to $C0.
            // Sonic3kLevelStartCamera separately models its d1=$160 focus;
            // the initial camera calculation does not clamp to this minimum.
            boundariesMinXOverride = 0xC0;
        }

        // Get palette address
        int levelPaletteAddr = customResources != null
                ? customResources.introPaletteAddress()
                : getLevelPaletteAddr(paletteIndex);

        // Character palette — Knuckles uses Pal_Knuckles, Sonic/Tails share Pal_SonicTails
        String mainCharCode = inputs.mainCharacter();
        int characterPaletteAddr;
        if ("knuckles".equalsIgnoreCase(mainCharCode)) {
            characterPaletteAddr = Sonic3kConstants.KNUCKLES_PALETTE_ADDR;
        } else {
            characterPaletteAddr = Sonic3kConstants.SONIC_PALETTE_ADDR;
        }

        // Load objects and rings
        RomByteReader romReader = RomByteReader.fromRom(rom);
        var objectPlacement = new Sonic3kObjectPlacement(romReader);
        var objectSpawns = objectPlacement.load(resourceZone, resourceAct);

        var ringPlacement = new Sonic3kRingPlacement(romReader);
        var ringSpawns = ringPlacement.load(resourceZone, resourceAct);

        var ringSpriteSheet = ringArt().load();

        LOG.info(String.format("  S3K loaded %d objects, %d rings for zone=%d act=%d",
                objectSpawns.size(), ringSpawns.size(), zone, act));

        Sonic3kLevel level = new Sonic3kLevel(rom, zone, plan,
                primaryCollisionAddr, secondaryCollisionAddr, interleavedCollision,
                layoutAddr, boundariesAddr,
                characterPaletteAddr, levelPaletteAddr,
                boundariesMinXOverride,
                objectSpawns, ringSpawns, ringSpriteSheet,
                publishGraphics,
                new Sonic3kLevel.TerrainArtSources(primaryArtAddr, secondaryArtAddr),
                inputs.frontendPatterns() == null ? new byte[0] : inputs.frontendPatterns().packed(),
                inputs.residentBlocks(), residentChunks, terrainBuild);
        if (customResources == null && resourceZone == Sonic3kZoneIds.ZONE_MGZ && resourceAct == 1) {
            level.useNativeBackgroundLayoutWorkspace();
        }
        validateCustomBounds(level, customResources);
        return level;
    }

    private static void validateCustomBounds(
            Sonic3kLevel level,
            Sonic3kLevelResourceProfile.CustomLevelResources resources) {
        if (resources == null) {
            return;
        }
        if (level.getMinX() != resources.minX()
                || level.getMaxX() != resources.maxX()
                || level.getMinY() != resources.minY()
                || level.getMaxY() != resources.maxY()) {
            throw new IllegalStateException(String.format(
                    "custom S3K bounds drift: loaded=[%04X,%04X,%04X,%04X] profile=[%04X,%04X,%04X,%04X]",
                    level.getMinX(), level.getMaxX(), level.getMinY(), level.getMaxY(),
                    resources.minX(), resources.maxX(), resources.minY(), resources.maxY()));
        }
    }

    @Override
    public void applyLevelLoadPaletteOverrides(Level level, int zone, int act) {
        if (level instanceof Sonic3kLevel sonic3kLevel) {
            applyLockOnStartupPalette(sonic3kLevel, zone, act);
            applyHpzSanctuaryPaletteLifecycle(zone, act);
        }
    }

    private void applyHpzSanctuaryPaletteLifecycle(int zone, int act) {
        if (Sonic3kLevelResourceProfile.resolve(zone, act).eventKind()
                != Sonic3kLevelResourceProfile.EventKind.HPZ_SPECIAL_STAGE_HUB) {
            return;
        }
        var resources = Sonic3kLevelResourceProfile.resolve(zone, act)
                .requireCustomResources();
        var registry = GameServices.paletteOwnershipRegistryOrNull();
        if (registry == null) {
            return;
        }
        try {
            // Obj_HPZSSEntryControl loc_90998 stages Target_palette_line_2:
            // Player_mode 3 borrows Pal_SonicTails; all other modes borrow
            // Pal_CutsceneKnux. Target line 1 remains the player's own palette.
            int secondaryPalette = com.openggf.game.session.ActiveGameplayTeamResolver
                    .resolvePlayerCharacter(GameServices.configuration())
                    == com.openggf.game.PlayerCharacter.KNUCKLES
                    ? Sonic3kConstants.PAL_SONIC_TAILS_ADDR
                    : Sonic3kConstants.PAL_CUTSCENE_KNUX_ADDR;
            registry.applyTargetPatch(S3kPaletteOwners.HPZ_PALETTE_CONTROL,
                    1, 0, rom.readBytes(secondaryPalette, Palette.PALETTE_SIZE_IN_ROM));
            // loc_909B0 stages the two scenery lines from Pal_HPZ+$20.
            byte[] mainPalette = rom.readBytes(
                    resources.sanctuaryPaletteAddress(true)
                            + Palette.PALETTE_SIZE_IN_ROM,
                    2 * Palette.PALETTE_SIZE_IN_ROM);
            for (int line = 0; line < 2; line++) {
                registry.applyTargetPatch(
                        S3kPaletteOwners.HPZ_PALETTE_CONTROL,
                        line + 2,
                        0,
                        java.util.Arrays.copyOfRange(
                                mainPalette,
                                line * Palette.PALETTE_SIZE_IN_ROM,
                                (line + 1) * Palette.PALETTE_SIZE_IN_ROM));
            }
            // Obj_HPZSSEntryControl writes these over target line 4 before
            // the fade-in. Pal_HPZ's source colors are the red placeholder.
            registry.applyTargetPatch(
                    S3kPaletteOwners.HPZ_PALETTE_CONTROL,
                    3,
                    1,
                    new byte[]{0x06, (byte) 0xA0, 0x06, 0x60});
        } catch (IOException e) {
            throw new IllegalStateException(
                    "failed to stage HPZ sanctuary target palette", e);
        }
    }

    private static void applyLockOnStartupPalette(Sonic3kLevel level, int zone, int act) {
        if (zone == Sonic3kZoneIds.ZONE_ICZ && act == 0) {
            // Lockon S3/Screen Events.asm ICZ1_SetIntroPal updates line 4 after
            // Pal_ICZ1 loads; without it the opening mountain BG uses the cave colors.
            GraphicsManager graphics = GameServices.graphics();
            S3kPaletteWriteSupport.applyContiguousPatch(
                    GameServices.paletteOwnershipRegistryOrNull(),
                    level,
                    graphics,
                    S3kPaletteOwners.ICZ_STARTUP_PALETTE,
                    S3kPaletteOwners.PRIORITY_ZONE_EVENT,
                    3,
                    1,
                    paletteWordsToBytes(ICZ1_LOCK_ON_INTRO_PALETTE_LINE4_COLORS_1_TO_15));
            S3kPaletteWriteSupport.resolvePendingWritesNow(
                    GameServices.paletteOwnershipRegistryOrNull(),
                    level,
                    graphics);
        }
    }

    private static byte[] paletteWordsToBytes(int[] segaWords) {
        byte[] colorData = new byte[segaWords.length * Palette.BYTES_PER_COLOR];
        for (int i = 0; i < segaWords.length; i++) {
            int segaWord = segaWords[i];
            int offset = i * Palette.BYTES_PER_COLOR;
            colorData[offset] = (byte) ((segaWord >>> 8) & 0xFF);
            colorData[offset + 1] = (byte) (segaWord & 0xFF);
        }
        return colorData;
    }

    @Override
    public int[] getBackgroundScroll(int levelIdx, int cameraX, int cameraY) {
        // Simple parallax: BG at half camera speed
        return new int[]{cameraX / 2, cameraY / 2};
    }

    @Override
    public boolean canRelocateLevels() {
        return false;
    }

    @Override
    public boolean canSave() {
        return false;
    }

    @Override
    public boolean relocateLevels(boolean unsafe) {
        return false;
    }

    @Override
    public boolean save(int levelIdx, Level level) {
        return false;
    }

    @Override
    public int[] getStartPosition(int zoneIndex, int actIndex) throws IOException {
        Sonic3kLoadBootstrap bootstrap = Sonic3kBootstrapResolver.resolve(zoneIndex, actIndex);
        if (bootstrap.hasIntroStartPosition()) {
            return bootstrap.introStartPosition();
        }

        int startTableAddr = getCharacterStartTableAddr();
        if (!isReadable(startTableAddr, Sonic3kConstants.START_LOCATION_ENTRY_SIZE)) {
            return null;
        }

        Sonic3kLevelResourceProfile resourceProfile =
                Sonic3kLevelResourceProfile.resolve(zoneIndex, actIndex);
        int entryIndex = resourceProfile.tableIndex();
        int entryAddr = startTableAddr + entryIndex * Sonic3kConstants.START_LOCATION_ENTRY_SIZE;

        if (!isReadable(entryAddr, Sonic3kConstants.START_LOCATION_ENTRY_SIZE)) {
            return null;
        }

        int x = rom.read16BitAddr(entryAddr);
        int y = rom.read16BitAddr(entryAddr + 2);
        return new int[]{x, y};
    }

    // ===== Private helpers =====

    private void ensureAddressTablesReady() throws IOException {
        if (hasValidCoreTables()) {
            LOG.info("S3K core tables validated using verified constants.");
            return;
        }

        LOG.warning("S3K constants failed sanity checks; running ROM scanner fallback.");
        Sonic3kConstants.setScanned(false);
        new Sonic3kRomScanner(rom).scan();

        if (!hasValidCoreTables()) {
            throw new IOException("S3K address table validation failed after scanner fallback.");
        }
    }

    private boolean hasValidCoreTables() throws IOException {
        return hasValidLevelLoadBlock()
                && hasValidLevelPointers()
                && hasValidSolidIndexes()
                && hasValidStartLocations();
    }

    private boolean hasValidLevelLoadBlock() throws IOException {
        int llbAddr = Sonic3kConstants.LEVEL_LOAD_BLOCK_ADDR
                + bootstrapValidationIndex() * Sonic3kConstants.LEVEL_LOAD_BLOCK_ENTRY_SIZE;
        if (!isReadable(llbAddr, Sonic3kConstants.LEVEL_LOAD_BLOCK_ENTRY_SIZE)) {
            return false;
        }

        int word0 = rom.read32BitAddr(llbAddr);
        int word2 = rom.read32BitAddr(llbAddr + 8);
        int word4 = rom.read32BitAddr(llbAddr + 16);

        int primaryArtAddr = word0 & 0x00FFFFFF;
        int primaryBlocksAddr = word2 & 0x00FFFFFF;
        int primaryChunksAddr = word4 & 0x00FFFFFF;

        return isReadable(primaryArtAddr, 2)
                && isReadable(primaryBlocksAddr, 2)
                && isReadable(primaryChunksAddr, 2);
    }

    private boolean hasValidLevelPointers() throws IOException {
        int levelPtrsAddr = Sonic3kConstants.LEVEL_PTRS_ADDR
                + bootstrapValidationIndex() * Sonic3kConstants.LEVEL_PTRS_ENTRY_SIZE;
        if (!isReadable(levelPtrsAddr, Sonic3kConstants.LEVEL_PTRS_ENTRY_SIZE)) {
            return false;
        }

        int layoutAddr = rom.read32BitAddr(levelPtrsAddr);
        if (!isReadable(layoutAddr, Sonic3kConstants.LEVEL_LAYOUT_HEADER_SIZE)) {
            return false;
        }

        int fgCols = rom.read16BitAddr(layoutAddr);
        int bgCols = rom.read16BitAddr(layoutAddr + 2);
        int fgRows = rom.read16BitAddr(layoutAddr + 4);
        int bgRows = rom.read16BitAddr(layoutAddr + 6);
        return fgCols > 0 && fgCols <= Sonic3kConstants.MAP_WIDTH
                && bgCols > 0 && bgCols <= Sonic3kConstants.MAP_WIDTH
                && fgRows > 0 && fgRows <= Sonic3kConstants.MAP_HEIGHT
                && bgRows > 0 && bgRows <= Sonic3kConstants.MAP_HEIGHT;
    }

    private boolean hasValidSolidIndexes() throws IOException {
        int solidIndexesAddr = Sonic3kConstants.SOLID_INDEXES_ADDR
                + bootstrapValidationIndex() * Sonic3kConstants.SOLID_INDEXES_ENTRY_SIZE;
        if (!isReadable(solidIndexesAddr, Sonic3kConstants.SOLID_INDEXES_ENTRY_SIZE)) {
            return false;
        }

        int rawPtr = rom.read32BitAddr(solidIndexesAddr);
        CollisionAddressInfo decoded = decodeCollisionPointer(rawPtr);
        int primarySize = decoded.interleaved()
                ? Sonic3kConstants.COLLISION_INDEX_SIZE * 2
                : Sonic3kConstants.COLLISION_INDEX_SIZE;
        int secondarySize = primarySize;
        return isReadable(decoded.primaryAddress(), primarySize)
                && isReadable(decoded.secondaryAddress(), secondarySize);
    }

    private boolean hasValidStartLocations() throws IOException {
        int startAddr = Sonic3kConstants.SONIC_START_LOCATIONS_ADDR
                + bootstrapValidationIndex() * Sonic3kConstants.START_LOCATION_ENTRY_SIZE;
        if (!isReadable(startAddr, Sonic3kConstants.START_LOCATION_ENTRY_SIZE)) {
            return false;
        }
        int x = rom.read16BitAddr(startAddr);
        int y = rom.read16BitAddr(startAddr + 2);
        return x > 0 && y > 0;
    }

    private int bootstrapValidationIndex() {
        // loc_539A (sonic3k.asm:6631-6644): SK's native first level is $0700.
        // AIZ pointers in the same table intentionally refer to absent S3 bytes.
        // Validate the cartridge's own entry without scanning/mutating shared offsets.
        return Sonic3kCartridgePolicy.isStandaloneSk(rom) ? Sonic3kZoneIds.ZONE_MHZ * 2 : 0;
    }

    private boolean isReadable(int addr, int size) throws IOException {
        if (addr <= 0 || size <= 0) {
            return false;
        }
        long romSize = rom.getSize();
        long start = Integer.toUnsignedLong(addr);
        long end = start + size;
        return start < romSize && end <= romSize;
    }

    private int getCharacterStartTableAddr() {
        String mainCharacterCode = resolveActiveMainCharacterCode();
        if ("knuckles".equalsIgnoreCase(mainCharacterCode)) {
            return Sonic3kConstants.KNUX_START_LOCATIONS_ADDR;
        }
        return Sonic3kConstants.SONIC_START_LOCATIONS_ADDR;
    }

    private Aiz1GameplayOverlay readAiz1GameplayOverlayFromIntroEntry() throws IOException {
        int introIndex = Sonic3kConstants.LEVEL_LOAD_BLOCK_AIZ1_INTRO_INDEX;
        SecondaryResourceSources sources =
                readSecondaryResourceSources(introIndex);

        int entryAddr = Sonic3kConstants.LEVEL_LOAD_BLOCK_ADDR
                + introIndex * Sonic3kConstants.LEVEL_LOAD_BLOCK_ENTRY_SIZE;
        if (!isReadable(entryAddr, Sonic3kConstants.LEVEL_LOAD_BLOCK_ENTRY_SIZE)) {
            return null;
        }
        if (!isReadable(sources.art(), 2)
                || !isReadable(sources.chunks(), 2)) {
            return null;
        }

        return new Aiz1GameplayOverlay(
                sources.art(), sources.chunks());
    }

    private ResolvedGameplayOverlay resolveGameplayOverlay(
            int zone,
            int act,
            Sonic3kLoadBootstrap bootstrap,
            int levelLoadBlockIndex,
            int secondaryArtAddr,
            int secondaryBlocksAddr) throws IOException {
        boolean applyAiz1OverlayBridge = zone == 0
                && act == 0
                && bootstrap != null
                && bootstrap.isSkipIntro()
                && levelLoadBlockIndex
                != Sonic3kConstants.LEVEL_LOAD_BLOCK_AIZ1_INTRO_INDEX;
        if (!applyAiz1OverlayBridge) {
            return new ResolvedGameplayOverlay(
                    secondaryArtAddr, secondaryBlocksAddr, false);
        }
        Aiz1GameplayOverlay override = readAiz1GameplayOverlayFromIntroEntry();
        if (override == null) {
            LOG.warning("AIZ1 overlay bridge requested but intro overlay entry was invalid.");
            return new ResolvedGameplayOverlay(
                    secondaryArtAddr, secondaryBlocksAddr, false);
        }
        return new ResolvedGameplayOverlay(
                override.secondaryArtAddr(),
                secondaryBlocksAddr < 0
                        ? secondaryBlocksAddr
                        : override.secondaryBlocksAddr(),
                true);
    }

    private SecondaryResourceSources readSecondaryResourceSources(
            int levelLoadBlockIndex) throws IOException {
        int entryAddr = Sonic3kConstants.LEVEL_LOAD_BLOCK_ADDR
                + levelLoadBlockIndex
                * Sonic3kConstants.LEVEL_LOAD_BLOCK_ENTRY_SIZE;
        if (!isReadable(
                entryAddr,
                Sonic3kConstants.LEVEL_LOAD_BLOCK_ENTRY_SIZE)) {
            throw new IOException(
                    "Deferred LevelLoadBlock entry is outside the ROM: "
                            + levelLoadBlockIndex);
        }
        return new SecondaryResourceSources(
                rom.read32BitAddr(entryAddr + 4) & 0x00FF_FFFF,
                rom.read32BitAddr(entryAddr + 12) & 0x00FF_FFFF,
                rom.read32BitAddr(entryAddr + 20) & 0x00FF_FFFF);
    }

    /**
     * Gets the primary and secondary collision data addresses for a zone.
     *
     * <p>SolidIndexes entries are 32-bit pointers to collision index data, one per act
     * (indexed as zone*2+act). The format is determined by address comparison, matching
     * the original LoadSolids routine (sonic3k.asm:9584-9593):
     * <ul>
     *   <li>Address >= S3_LEVEL_SOLID_DATA (0x260000): non-interleaved (S3 zones)</li>
     *   <li>Address < S3_LEVEL_SOLID_DATA: interleaved (SK zones)</li>
     * </ul>
     *
     * <p>Non-interleaved: primary 0x600 bytes, then secondary 0x600 bytes.
     * Interleaved: primary and secondary alternate bytes in 0xC00 block.
     *
     * @return CollisionAddressInfo with decoded addresses and format
     */
    private CollisionAddressInfo getCollisionAddresses(int zone, int act) throws IOException {
        int solidIndexesAddr = Sonic3kConstants.SOLID_INDEXES_ADDR;
        if (solidIndexesAddr == 0) {
            LOG.warning("SolidIndexes address not set - no collision data");
            return new CollisionAddressInfo(0, 0, false);
        }

        // SolidIndexes has one entry per act: index = zone*2 + act
        int entryAddr = solidIndexesAddr + (zone * 2 + act) * Sonic3kConstants.SOLID_INDEXES_ENTRY_SIZE;
        int rawPtr = rom.read32BitAddr(entryAddr);
        CollisionAddressInfo decoded = decodeCollisionPointer(rawPtr);

        LOG.info(String.format("  Collision: raw=0x%08X primary=0x%06X secondary=0x%06X interleaved=%b",
                rawPtr, decoded.primaryAddress(), decoded.secondaryAddress(), decoded.interleaved()));

        return decoded;
    }

    static CollisionAddressInfo decodeCollisionPointer(int rawPtr) {
        int pointerNoHighBit = rawPtr & 0x7FFFFFFF;
        int address = pointerNoHighBit & 0x00FFFFFF;
        boolean highBitMarker = (rawPtr & 0x80000000) != 0;
        boolean lowBitMarker = (address & 1) != 0;

        // Matches both S3Complete and non-S3Complete pointer encodings:
        // - low bit marker (+1) for non-interleaved entries
        // - high bit marker for S3Complete builds
        // - address threshold fallback for standard combined ROMs
        boolean nonInterleaved = highBitMarker
                || lowBitMarker
                || address >= Sonic3kConstants.S3_LEVEL_SOLID_DATA;

        if (nonInterleaved) {
            return new CollisionAddressInfo(
                    address,
                    address + Sonic3kConstants.COLLISION_INDEX_SIZE,
                    false
            );
        }
        return new CollisionAddressInfo(address, address + 1, true);
    }

    static record CollisionAddressInfo(int primaryAddress, int secondaryAddress, boolean interleaved) {}
    private record Aiz1GameplayOverlay(int secondaryArtAddr, int secondaryBlocksAddr) {}

    private record ResolvedGameplayOverlay(
            int secondaryArtAddr, int secondaryBlocksAddr, boolean applied) {}
    private record SecondaryResourceSources(int art, int chunks, int blocks) {}

    /**
     * Gets the layout data ROM address for a zone/act from the LevelPtrs table.
     */
    private int getLayoutAddr(int zone, int act) throws IOException {
        int levelPtrsAddr = Sonic3kConstants.LEVEL_PTRS_ADDR;
        if (levelPtrsAddr == 0) {
            LOG.warning("LevelPtrs address not set");
            return 0;
        }

        int index = zone * Sonic3kConstants.ACTS_PER_ZONE_STRIDE + act;
        int ptr = rom.read32BitAddr(levelPtrsAddr + index * Sonic3kConstants.LEVEL_PTRS_ENTRY_SIZE) & 0x00FFFFFF;

        LOG.info(String.format("  Layout pointer: zone=%d act=%d -> 0x%06X", zone, act, ptr));
        return ptr;
    }

    static int resolveLevelLoadBlockIndex(int zone, int act, Sonic3kLoadBootstrap bootstrap) {
        int baseIndex = Sonic3kLevelResourceProfile.resolve(zone, act).tableIndex();

        // ROM parity (LoadLevelLoadBlock / LoadLevelLoadBlock2):
        // For AIZ1 Sonic/Tails with no starpost (intro path), d0 is NOT overridden
        // to $0D00, so resources come from normal AIZ1 (zone/act entry 0).
        // The $0D00 override (entry 26) applies to post-intro/skip-intro paths.
        if (zone == 0
                && act == 0
                && bootstrap != null
                && bootstrap.mode() == Sonic3kLoadBootstrap.Mode.SKIP_INTRO) {
            return Sonic3kConstants.LEVEL_LOAD_BLOCK_AIZ1_INTRO_INDEX;
        }
        return baseIndex;
    }

    /**
     * Gets the level boundaries address from the LevelSizes table.
     */
    private int getLevelBoundariesAddr(int zone, int act, Sonic3kLoadBootstrap bootstrap) {
        int levelSizesAddr = Sonic3kConstants.LEVEL_SIZES_ADDR;
        if (levelSizesAddr == 0) {
            return 0;
        }

        int index = zone * Sonic3kConstants.ACTS_PER_ZONE_STRIDE + act;
        // ROM parity: Get_LevelSizeStart always indexes by Current_zone_and_act,
        // so AIZ1 always uses entry 0 (minX=$1308) regardless of intro/skip state.
        // Entry 26 is only used by LoadLevelLoadBlock for *resource* loading.
        // Mode.INTRO overrides min X to 0 via boundariesMinXOverride.
        return levelSizesAddr + index * Sonic3kConstants.LEVEL_SIZES_ENTRY_SIZE;
    }

    /**
     * Gets the level palette ROM address from the palette index.
     *
     * <p>S3K palette pointers are stored in PalPointers table, format:
     * dc.l sourceAddr, dc.w ramDest, dc.w (count-1)
     * (8 bytes per entry, same as S2).
     *
     * <p>If PalPointers address is not yet scanned, returns 0.
     */
    private int getLevelPaletteAddr(int paletteIndex) throws IOException {
        int palPointersAddr = Sonic3kConstants.PAL_POINTERS_ADDR;
        if (palPointersAddr == 0) {
            LOG.fine("PalPointers address not set - using default palette");
            return 0;
        }
        int entryAddr = palPointersAddr + paletteIndex * 8;
        return rom.read32BitAddr(entryAddr) & 0x00FFFFFF;
    }

    private void addLevelPlcPatternOps(LevelResourcePlan.Builder planBuilder,
                                       int zone,
                                       int act,
                                       Sonic3kLoadBootstrap bootstrap,
                                       int plcPrimary,
                                       int plcSecondary,
                                       String mainCharacterCode,
                                       boolean omitSecondaryForTransition) {
        boolean aizIntro = zone == 0
                && act == 0
                && bootstrap != null
                && bootstrap.mode() == Sonic3kLoadBootstrap.Mode.INTRO;
        if (aizIntro) {
            // ROM Level startup sequence for AIZ intro:
            // 1) Level PLC is requested from LevelLoadBlock (PLC_0B for AIZ1),
            // 2) then Load_PLC_2 #1 clears the queue and loads common HUD art,
            // 3) then Load_PLC #$0A appends intro-sprite art.
            // So effective startup overlays are PLC_01 + PLC_0A only.
            //
            // PLC 0x0A (intro waves, 344 tiles at $03D1-$0528) overlaps with
            // spikes/springs ($0494-$04C3). In the ROM, PLCs process
            // incrementally over VBlanks so the overwrite is staggered. In our
            // engine, all overlays apply at once, so we load intro sprites FIRST
            // and spikes/springs PLC LAST to keep them correct for gameplay.
            appendPlcPatternOps(planBuilder, 0x0A);
            appendPlcPatternOps(planBuilder, 0x01);
            appendPlcPatternOps(planBuilder, 0x4E);
            return;
        }

        LinkedHashSet<Integer> plcOrder = new LinkedHashSet<>();
        plcOrder.addAll(selectLevelPlcs(plcPrimary, plcSecondary, omitSecondaryForTransition));
        // ROM startup path always loads active-character PLC after level PLC setup.
        plcOrder.add(resolveStartupCharacterPlcIndex(mainCharacterCode));
        // PLC 0x4E (spikes/springs art). In the ROM this is loaded at runtime by
        // specific objects (signpost, boss defeat) via Load_PLC_Raw, but since those
        // aren't implemented yet, load it at startup so spikes/springs render.
        plcOrder.add(0x4E);

        for (int plcIndex : plcOrder) {
            appendPlcPatternOps(planBuilder, plcIndex);
        }
    }

    static java.util.List<Integer> selectLevelPlcs(int primary, int secondary,
                                                    boolean omitSecondary) {
        LinkedHashSet<Integer> selected = new LinkedHashSet<>();
        if (primary != 0) selected.add(primary);
        if (!omitSecondary && secondary != 0) selected.add(secondary);
        return java.util.List.copyOf(selected);
    }

    private static int resolveStartupCharacterPlcIndex(String mainCharacterCode) {
        if ("knuckles".equalsIgnoreCase(mainCharacterCode)) {
            return 0x05;
        }
        if ("tails".equalsIgnoreCase(mainCharacterCode)) {
            return 0x07;
        }
        return 0x01;
    }

    private String resolveActiveMainCharacterCode() {
        var worldSession = SessionManager.getCurrentWorldSession();
        if (worldSession != null
                && worldSession.getSaveSessionContext() != null
                && worldSession.getSaveSessionContext().selectedTeam() != null) {
            return worldSession.getSaveSessionContext().selectedTeam().mainCharacter();
        }
        return GameServices.configuration().getString(SonicConfiguration.MAIN_CHARACTER_CODE);
    }

    private void appendPlcPatternOps(LevelResourcePlan.Builder planBuilder, int plcIndex) {
        try {
            var plc = Sonic3kPlcLoader.parsePlc(rom, plcIndex);
            planBuilder.recordPatternLoadCue(plcIndex);
            List<LoadOp> ops = Sonic3kPlcLoader.toPatternOps(plc);
            for (LoadOp op : ops) {
                planBuilder.addPatternOp(op);
            }
        } catch (IOException e) {
            LOG.warning(String.format("Failed to parse PLC 0x%02X from ROM: %s", plcIndex, e.getMessage()));
        }
    }

}
