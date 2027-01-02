package com.openggf.game.sonic2;

import static com.openggf.game.sonic2.Sonic2RomAddresses.address;

import com.openggf.audio.GameSound;
import com.openggf.game.Game;
import com.openggf.sprites.art.PlayerSpriteArtProvider;
import com.openggf.sprites.art.SpindashDustArtProvider;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.animation.AnimatedPaletteManager;
import com.openggf.level.animation.AnimatedPaletteProvider;
import com.openggf.level.animation.AnimatedPatternManager;
import com.openggf.level.animation.AnimatedPatternProvider;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.resources.DeferredLevelResourceTracker;
import com.openggf.level.resources.LevelResourcePlan;
import com.openggf.level.resources.PreparableLevelLoader;
import com.openggf.level.resources.PreparedLevelBuild;
import com.openggf.level.render.PreparedRunwayBackground;
import com.openggf.level.rings.RingSpawn;
import com.openggf.sprites.art.SpriteArtSet;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

public class Sonic2 extends Game implements PlayerSpriteArtProvider, com.openggf.game.internal.PoweredAnimationProvider, SpindashDustArtProvider,
        AnimatedPatternProvider, AnimatedPaletteProvider, PreparableLevelLoader {

    private final Rom rom;
    private RomByteReader romReader;
    private Sonic2ObjectPlacement objectPlacement;
    private Sonic2RingPlacement ringPlacement;
    private Sonic2RingArt ringArt;
    private Sonic2PlayerArt playerArt;
    private Sonic2DustArt dustArt;
    private Sonic2ObjectArt objectArt;
    private static final int BG_SCROLL_TABLE_ADDR = 0x00C296;

    // Cached BG scroll lookup values (level-constant, avoids per-frame ROM I/O)
    private int cachedBgScrollLevelIdx = -1;
    private int cachedBgScrollZoneIdx;
    private int cachedBgScrollActIdx;
    private int cachedBgScrollOffset;
    private final int[] bgScrollResult = new int[2];

    public Sonic2(Rom rom) {
        this.rom = rom;
    }

    @Override
    public Rom getRom() {
        return com.openggf.data.RomBorrowedViewAccess.borrowedViewUnchecked(rom);
    }

    @Override
    public boolean isCompatible() {
        try {
            String name = rom.readDomesticName();
            return name.contains("SONIC THE") && name.contains("HEDGEHOG 2");
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public String getIdentifier() {
        return "Sonic2";
    }

    @Override
    public List<String> getTitleCards() {
        return List.of(
                "Emerald Hill Zone - Act 1", "Emerald Hill Zone - Act 2",
                "Chemical Plant Zone - Act 1", "Chemical Plant Zone - Act 2",
                "Aquatic Ruins Zone - Act 1", "Aquatic Ruins Zone - Act 2",
                "Casino Night Zone - Act 1", "Casino Night Zone - Act 2",
                "Hill Top Zone - Act 1", "Hill Top Zone - Act 2",
                "Mystic Cave Zone - Act 1", "Mystic Zone - Act 2",
                "Oil Ocean Zone - Act 1", "Oil Ocean Zone - Act 2",
                "Metropolis Zone - Act 1", "Metropolis Zone - Act 2", "Metropolis Zone - Act 3",
                "Sky Chase Zone - Act 1", "Wing Fortress Zone - Act 1",
                "Death Egg Zone - Act 1");
    }

    @Override
    public int getMusicId(int levelIdx) throws IOException {
        switch (levelIdx) {
            case 0: // Emerald Hill 1
            case 1: // Emerald Hill 2
                return Sonic2Music.EMERALD_HILL.id;
            case 2: // Chemical Plant 1
            case 3: // Chemical Plant 2
                return Sonic2Music.CHEMICAL_PLANT.id;
            case 4: // Aquatic Ruin 1
            case 5: // Aquatic Ruin 2
                return Sonic2Music.AQUATIC_RUIN.id;
            case 6: // Casino Night 1
            case 7: // Casino Night 2
                return Sonic2Music.CASINO_NIGHT.id;
            case 8: // Hill Top 1
            case 9: // Hill Top 2
                return Sonic2Music.HILL_TOP.id;
            case 10: // Mystic Cave 1
            case 11: // Mystic Cave 2
                return Sonic2Music.MYSTIC_CAVE.id;
            case 12: // Oil Ocean 1
            case 13: // Oil Ocean 2
                return Sonic2Music.OIL_OCEAN.id;
            case 14: // Metropolis 1
            case 15: // Metropolis 2
            case 16: // Metropolis 3
                return Sonic2Music.METROPOLIS.id;
            case 17: // Sky Chase
                return Sonic2Music.SKY_CHASE.id;
            case 18: // Wing Fortress
                return Sonic2Music.WING_FORTRESS.id;
            case 19: // Death Egg
                return Sonic2Music.DEATH_EGG.id;
            default:
                // Fallback to original logic for unknown levels (e.g. 2P)
                int zoneIdx = rom.readByte(address(rom, Sonic2Constants.LEVEL_SELECT_ADDR) + levelIdx * 2) & 0xFF;
                return rom.readByte(address(rom, Sonic2Constants.MUSIC_PLAYLIST_ADDR) + zoneIdx) & 0xFF;
        }
    }

    @Override
    public Map<GameSound, Integer> getSoundMap() {
        return new Sonic2AudioProfile().getSoundMap();
    }

    @Override
    public Level loadLevel(int levelIdx) throws IOException {
        return buildLevel(levelIdx, true);
    }

    @Override
    public Callable<PreparedLevelBuild> prepareLevelBuildTask(int levelIndex, String mutationKey) {
        return prepareHostedEncounter(levelIndex, false);
    }

    @Override
    public Callable<PreparedLevelBuild> prepareHostedEncounter(int levelIndex, boolean preview) {
        // Patched games can override the synchronous placement and palette sources.
        if (getClass() != Sonic2.class) {
            return null;
        }
        return prepareBuild(levelIndex, preview, STOCK);
    }

    /** Creates a private placement reader. Equality identifies all extra layout and palette sources. */
    @FunctionalInterface
    protected interface LevelDecoder {
        Sonic2ObjectPlacement placement(RomByteReader source);
    }

    private static final LevelDecoder STOCK = Sonic2ObjectPlacement::new;

    protected LevelDecoder reloadDecoder() {
        return getClass() == Sonic2.class ? STOCK : null;
    }

    private Callable<PreparedLevelBuild> prepareBuild(int levelIndex, boolean preview, LevelDecoder decoder) {
        final RomByteReader source;
        try {
            source = RomByteReader.fromRom(rom);
        } catch (IOException failure) {
            return () -> { throw failure; };
        }
        // The patch supplies a detached line. Never carry its live player art
        // or chip cache onto the worker. Cross-game palettes still apply at install.
        Palette palette = characterPaletteOverride();
        return () -> {
            try (Rom buildRom = Rom.fromReader(source, "Sonic 2 prepared level")) {
                // Own the placement and ring-art helpers on the worker as well.
                Sonic2 game = new Sonic2(buildRom);
                game.objectPlacement = decoder.placement(source);
                Sonic2Level level = game.buildLevel(game.getZoneAct(levelIndex), false, false, palette);
                PreparedRunwayBackground background = preview
                        ? Sonic2RunwayBackground.prepare(buildRom, source, level) : null;
                return new PreparedSonic2LevelBuild(levelIndex, level, source, background, decoder);
            }
        };
    }

    static void linkHostedEntryTypes() {
        // Dispatch queues and global reset owners are normally first touched on
        // the title screen or a level fade. Hosted entry has neither.
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                Sonic2Level.class, Sonic2ZoneFeatureProvider.class, Sonic2PlcLoader.class,
                Sonic2ObjectArtProvider.class, Sonic2ObjectArt.class, Sonic2PlayerArt.class,
                Sonic2PatternAnimator.class, Sonic2PaletteCycler.class,
                com.openggf.game.sonic2.audio.Sonic2AudioProfile.class,
                com.openggf.game.sonic2.audio.smps.Sonic2SmpsLoader.class,
                com.openggf.game.sonic2.audio.Sonic2SoundRequestService.class,
                com.openggf.game.sonic2.audio.Sonic2SoundRequestPipeline.class,
                com.openggf.game.sonic2.audio.smps.Sonic2PsgEnvelopes.class,
                com.openggf.game.sonic2.resources.Sonic2RuntimePlcPublisher.class,
                Sonic2ObjectArtProvider.PreparedPlc.class,
                com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance.class,
                com.openggf.game.sonic2.objects.bosses.Sonic2MechaSonicInstance.class,
                com.openggf.game.sonic2.objects.OOZLauncherObjectInstance.class,
                com.openggf.game.sonic2.objects.Sonic2BreakPieceObjectInstance.class,
                com.openggf.game.sonic2.objects.MTZLongPlatformObjectInstance.class);
    }

    @Override
    public PreparedLevelBuild buildHostedEntry(int levelIndex, String character, EntryUse use) throws Exception {
        linkHostedEntryTypes();
        var task = prepareLevelBuildTask(levelIndex, null);
        return task == null ? null : task.call();
    }

    @Override
    public boolean isActTransitionBuildReadyOnly() {
        return true;
    }

    @Override
    public Callable<PreparedLevelBuild> prepareReloadBuildTask(int levelIndex) {
        LevelDecoder decoder = reloadDecoder();
        return decoder == null ? null : prepareBuild(levelIndex, false, decoder);
    }

    @Override
    public boolean reloadInputsStillMatch(PreparedLevelBuild build) {
        // Full entry constructs a new game. Recheck both the decoder and its ROM.
        return build instanceof PreparedSonic2LevelBuild prepared
                && prepared.decoder().equals(reloadDecoder())
                && transitionInputsStillMatch(build, DeferredLevelResourceTracker.none());
    }

    @Override
    public boolean transitionInputsStillMatch(PreparedLevelBuild build, DeferredLevelResourceTracker resources) {
        if (!(build instanceof PreparedSonic2LevelBuild prepared) || resources.hasExplicitPolicy()) {
            return false;
        }
        try {
            return prepared.source() == RomByteReader.fromRom(rom);
        } catch (IOException unavailable) {
            return false;
        }
    }

    @Override
    public Level installPreparedLevel(PreparedLevelBuild build) {
        if (!(build instanceof PreparedSonic2LevelBuild prepared)) {
            throw new IllegalArgumentException("Expected a Sonic 2 prepared level build");
        }
        prepared.level().finishPreparedLoad(rom);
        return prepared.level();
    }

    private record PreparedSonic2LevelBuild(int levelIndex, Sonic2Level level, RomByteReader source,
                                            PreparedRunwayBackground runwayBackground, LevelDecoder decoder)
            implements PreparedLevelBuild {
        @Override
        public boolean hasPostMutationLayout() {
            return false;
        }
    }

    /** Detached stock decode with no live graphics or cross-game palette settings. */
    public Sonic2Level buildDetachedLevel(int levelIdx) throws IOException {
        ZoneAct zoneAct = getZoneAct(levelIdx);
        if (Sonic2LevelResourcePlans.hasCustomPlan(zoneAct.zone())
                || zoneAct.zone() == Sonic2Constants.ZONE_WING_FORTRESS) {
            throw new IllegalArgumentException("Detached pictures do not support resource-plan levels");
        }
        return readDetachedLevel(levelIdx);
    }

    /** The same for every act, with the mountains of Hill Top and the ship of Wing Fortress in place. */
    Sonic2Level readDetachedLevel(int levelIdx) throws IOException {
        Sonic2Level level = buildLevel(getZoneAct(levelIdx), false, false);
        level.extendHtzDynamicArt(rom);
        level.primeDetachedAnimation(Sonic2PatternAnimator.readScriptsForZone(
                RomByteReader.fromRom(rom), level.getZoneIndex()));
        level.fillGaps();
        return level;
    }

    protected Sonic2NativeLevelProgram nativeLevelProgram() throws IOException {
        var reader = RomByteReader.fromRom(rom);
        if (com.openggf.data.RetailRomRevision.detect(reader) != com.openggf.data.RetailRomRevision.S2_REV01) return null;
        return Sonic2NativeLevelProgram.stock(reader);
    }

    /** Reads the title's ROM palette and camera limits before the tile and terrain banks. */
    Sonic2Level loadFreshLevelPrefix(int levelIndex, boolean separateMapLoad) throws IOException {
        var level = buildLevel(levelIndex, true, true);
        level.publishTitlePalette(rom, getCharacterPaletteAddr(), separateMapLoad);
        return level;
    }

    private Sonic2Level buildLevel(int levelIdx, boolean publishGraphics) throws IOException {
        return buildLevel(levelIdx, publishGraphics, false);
    }

    private Sonic2Level buildLevel(int levelIdx, boolean publishGraphics, boolean deferTerrain) throws IOException {
        return buildLevel(getZoneAct(levelIdx), publishGraphics, deferTerrain);
    }

    private Sonic2Level buildLevel(ZoneAct zoneAct, boolean publishGraphics, boolean deferTerrain) throws IOException {
        return buildLevel(zoneAct, publishGraphics, deferTerrain, characterPaletteOverride());
    }

    private Sonic2Level buildLevel(ZoneAct zoneAct, boolean publishGraphics, boolean deferTerrain,
                                   Palette characterPaletteOverride) throws IOException {
        ensurePlacementHelpers();
        int characterPaletteAddr = getCharacterPaletteAddr();

        int[] levelPaletteInfo = getLevelPaletteInfo(zoneAct);
        int levelPalettesAddr = levelPaletteInfo[0];
        int levelPalettesSize = levelPaletteInfo[1];

        int mapAddr = getLevelLayoutAddr(zoneAct);
        int solidTileHeightsAddr = getSolidTileHeightsAddr();
        int solidTileWidthsAddr = getSolidTileWidthsAddr();
        int solidTileAngleAddr = getSolidTileAngleAddr();
        int levelBoundariesAddr = getLevelBoundariesAddr(zoneAct);
        List<ObjectSpawn> objectSpawns = objectPlacement.load(zoneAct);
        List<RingSpawn> ringSpawns = ringPlacement.load(zoneAct);
        var ringSpriteSheet = ringArt.load();

        // Check if this zone requires custom resource plan loading (e.g., HTZ overlays)
        LevelResourcePlan resourcePlan = Sonic2LevelResourcePlans.getPlanForZone(zoneAct.zone());

        if (resourcePlan != null) {
            // Zone uses custom resource plan with overlay composition
            return new Sonic2Level(rom, zoneAct.zone(), characterPaletteAddr, levelPalettesAddr, levelPalettesSize,
                    resourcePlan, mapAddr, solidTileHeightsAddr, solidTileWidthsAddr,
                    solidTileAngleAddr, objectSpawns, ringSpawns, ringSpriteSheet, levelBoundariesAddr,
                    characterPaletteOverride, publishGraphics, deferTerrain);
        }

        // Standard loading via ROM directory tables
        int patternsAddr = getPatternsAddr(zoneAct);
        int chunksAddr = getChunksAddr(zoneAct);
        int blocksAddr = getBlocksAddr(zoneAct);
        int collisionAddr = getCollisionMapAddr(zoneAct);
        int altCollisionAddr = getAltCollisionMapAddr(zoneAct);

        // WFZ shares the SCZ pattern base and overlays the WFZ_Supp supplement (the
        // getaway-ship and other WFZ-specific FG tiles); the ROM applies it as a
        // hardcoded patch (s2.asm:6494-6499), like HTZ. Reuse the standard-resolved
        // addresses and add only the missing pattern overlay.
        if (zoneAct.zone() == Sonic2Constants.ZONE_WING_FORTRESS) {
            LevelResourcePlan wfzPlan = Sonic2LevelResourcePlans.createWfzPlan(
                    patternsAddr, chunksAddr, blocksAddr, collisionAddr, altCollisionAddr);
            return new Sonic2Level(rom, zoneAct.zone(), characterPaletteAddr, levelPalettesAddr, levelPalettesSize,
                    wfzPlan, mapAddr, solidTileHeightsAddr, solidTileWidthsAddr,
                    solidTileAngleAddr, objectSpawns, ringSpawns, ringSpriteSheet, levelBoundariesAddr,
                    characterPaletteOverride, publishGraphics, deferTerrain);
        }

        return new Sonic2Level(rom, zoneAct.zone(), characterPaletteAddr, levelPalettesAddr, levelPalettesSize,
                patternsAddr,
                chunksAddr,
                blocksAddr, mapAddr, collisionAddr, altCollisionAddr, solidTileHeightsAddr, solidTileWidthsAddr,
                solidTileAngleAddr, objectSpawns, ringSpawns, ringSpriteSheet, levelBoundariesAddr,
                characterPaletteOverride, publishGraphics, deferTerrain);
    }

    /**
     * Object-layout source for this game data. A patch that reads layouts
     * from another cart (the S&amp;K lock-on) overrides this seam.
     */
    protected Sonic2ObjectPlacement createObjectPlacement(RomByteReader romReader) {
        return new Sonic2ObjectPlacement(romReader);
    }

    /**
     * Palette line 0 replacement for the level, or {@code null} to read the
     * stock character line from {@code Pal_SonicTails}. A patch that changes
     * the main character's colours overrides this seam.
     */
    protected Palette characterPaletteOverride() {
        return null;
    }

    @Override
    public int[] getBackgroundScroll(int levelIdx, int cameraX, int cameraY) {
        try {
            if (levelIdx != cachedBgScrollLevelIdx) {
                cachedBgScrollZoneIdx = rom.readByte(address(rom, Sonic2Constants.LEVEL_SELECT_ADDR) + levelIdx * 2) & 0xFF;
                cachedBgScrollActIdx = rom.readByte(address(rom, Sonic2Constants.LEVEL_SELECT_ADDR) + levelIdx * 2 + 1) & 0xFF;
                if (cachedBgScrollZoneIdx <= 16) {
                    cachedBgScrollOffset = rom.read16BitAddr(address(rom, BG_SCROLL_TABLE_ADDR) + cachedBgScrollZoneIdx * 2);
                }
                cachedBgScrollLevelIdx = levelIdx;
            }

            if (cachedBgScrollZoneIdx > 16) {
                bgScrollResult[0] = 0;
                bgScrollResult[1] = 0;
                return bgScrollResult;
            }

            int routineAddr = address(rom, BG_SCROLL_TABLE_ADDR) + cachedBgScrollOffset;
            // Dispatch the translated engine algorithms by their owning labels.
            // The ROM's relative pointer remains native to the selected image.
            for (int routine : new int[]{0xC2B8, 0xC2E4, 0xC2F2, 0xC2F4, 0xC320,
                    0xC322, 0xC332, 0xC364, 0xC372, 0xC38A, 0xC38C, 0xC3C6}) {
                if (routineAddr == Sonic2RomAddresses.address(rom, routine)) {
                    routineAddr = routine;
                    break;
                }
            }

            int d0 = cameraX;
            int d1 = cameraY;

            int ee08 = 0; // Y
            int ee0c = 0; // X

            switch (routineAddr) {
                case 0x00C2B8: // Clear/Reset
                case 0x00C2F4: // Clear/Reset
                    ee08 = 0;
                    ee0c = 0;
                    break;

                case 0x00C2E4: // Common parallax scaling
                    d0 = (d0 >>> 2) & 0xFFFF;
                    ee0c = d0;
                    d1 = (d1 >>> 3) & 0xFFFF;
                    ee08 = d1;
                    break;

                case 0x00C2F2:
                case 0x00C320:
                case 0x00C38A:
                    // RTS only. Using 0 as we start fresh.
                    break;

                case 0x00C322: // Scaled + constant, then clear base
                    d0 = (d0 >>> 3) & 0xFFFF;
                    d0 = (d0 + 0x0050) & 0xFFFF;
                    ee0c = d0;
                    ee08 = 0;
                    break;

                case 0x00C332: // Act-dependent baseline shift
                    ee08 = 0;
                    if (cachedBgScrollActIdx != 0) {
                        // Act 2: RTS, so use 0 (or previous? but we assume init so 0)
                    } else {
                        d0 = (d0 | 0x0003) & 0xFFFF;
                        d0 = (d0 - 0x0140) & 0xFFFF;
                        ee0c = d0;
                    }
                    break;

                case 0x00C364: // Clear specific bases
                    ee08 = 0;
                    ee0c = 0;
                    break;

                case 0x00C372: // MTZ - Multi-layer vertical bases
                    // Camera_BG_X_pos = cameraX >> 2
                    d0 = (d0 >>> 2) & 0xFFFF;
                    ee0c = d0;
                    // Camera_BG_Y_pos = cameraY >> 2 (NOT cameraY >> 3!)
                    // Note: Original also sets Camera_BG2_X_pos = cameraY >> 1 (separate var, not
                    // used here)
                    ee08 = (d1 >>> 2) & 0xFFFF;
                    break;

                case 0x00C3C6: // Clear primary bases
                    ee08 = 0;
                    ee0c = 0;
                    break;

                case 0x00C38C: // ARZ - Act-dependent Y offset
                    // Camera_BG_X_pos = (Camera_X_pos * $0119) >> 8
                    long mulRes = (d0 & 0xFFFFL) * 0x0119L;
                    ee0c = (int) ((mulRes >> 8) & 0xFFFF);

                    // Camera_BG_Y_pos is act-dependent
                    if (cachedBgScrollActIdx != 0) {
                        // Act 2: Camera_BG_Y_pos = (Camera_Y_pos - $E0) >> 1
                        ee08 = ((d1 - 0x00E0) >>> 1) & 0xFFFF;
                    } else {
                        // Act 1: Camera_BG_Y_pos = Camera_Y_pos - $180
                        ee08 = (d1 - 0x0180) & 0xFFFF;
                    }
                    break;

                default:
                    // Unknown routine, default to 0
                    break;
            }

            bgScrollResult[0] = ee0c;
            bgScrollResult[1] = ee08;
            return bgScrollResult;
        } catch (IOException e) {
            bgScrollResult[0] = 0;
            bgScrollResult[1] = 0;
            return bgScrollResult;
        }
    }

    @Override
    public com.openggf.game.internal.PoweredAnimationSource loadPoweredAnimations(com.openggf.game.PlayerCharacter archetype) throws IOException {
        if (archetype != com.openggf.game.PlayerCharacter.TAILS_ALONE) return loadPoweredAnimations();
        var nativeArt = loadPlayerSpriteArt("tails");
        var profile = (com.openggf.sprites.animation.ScriptedVelocityAnimationProfile) nativeArt.animationProfile();
        var families = new Sonic2GameModule().getDonorCapabilities()
                .forPlayableCharacter(archetype).getAnimationFamilies();
        // Tails has no alternate Super Sonic movement table. Keep his own ROM clocks.
        return new com.openggf.game.internal.PoweredAnimationSource(nativeArt.animationSet(), families,
                profile.getWalkSlopeFrameStride() * 2, profile.getRunSlopeFrameStride() * 2, 0, 0, 0);
    }

    @Override
    public com.openggf.game.internal.PoweredAnimationSource loadPoweredAnimations() throws IOException {
        loadPlayerSpriteArt("sonic");
        var families = new java.util.HashMap<>(new Sonic2GameModule().getDonorCapabilities().getAnimationFamilies());
        families.put(33, new com.openggf.game.AnimationFamilies.Binding(null, com.openggf.game.CanonicalAnimation.WAIT, java.util.List.of(6)));
        return new com.openggf.game.internal.PoweredAnimationSource(playerArt.loadSuperSonicAnimationSet(), families, 8, 1, 3, 0x20, 0xB5);
    }

    @Override
    public SpriteArtSet loadPlayerSpriteArt(String characterCode) throws IOException {
        ensurePlacementHelpers();
        if (playerArt == null) {
            return null;
        }
        return playerArt.loadForCharacter(characterCode);
    }

    @Override
    public Palette loadCharacterPalette(String characterCode) {
        if (!"sonic".equalsIgnoreCase(characterCode) && !"tails".equalsIgnoreCase(characterCode)) return null;
        try {
            Palette palette = new Palette();
            // Pal_SonicTails is the shared stock line used by both Obj01 and Obj02.
            palette.fromSegaFormat(rom.readBytes(getCharacterPaletteAddr(), Palette.PALETTE_SIZE_IN_ROM));
            return palette;
        } catch (IOException failure) {
            throw new IllegalStateException("Sonic/Tails character palette unavailable", failure);
        }
    }

    @Override
    public SpriteArtSet loadSpindashDustArt(String characterCode) throws IOException {
        ensurePlacementHelpers();
        if (dustArt == null) {
            return null;
        }
        return dustArt.loadForCharacter(characterCode);
    }

    private Sonic2LevelAnimationManager levelAnimationManager;
    private Level levelAnimationLevel;
    private int levelAnimationZone = -1;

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

    private Sonic2LevelAnimationManager getOrCreateLevelAnimationManager(Level level, int zoneIndex) throws IOException {
        if (levelAnimationManager == null || levelAnimationLevel != level || levelAnimationZone != zoneIndex) {
            levelAnimationManager = new Sonic2LevelAnimationManager(rom, level, zoneIndex);
            levelAnimationLevel = level;
            levelAnimationZone = zoneIndex;
        }
        return levelAnimationManager;
    }

    private int getSolidTileHeightsAddr() {
        return Sonic2Constants.SOLID_TILE_VERTICAL_MAP_ADDR;
    }

    private int getSolidTileWidthsAddr() {
        return Sonic2Constants.SOLID_TILE_HORIZONTAL_MAP_ADDR;
    }

    private int getSolidTileAngleAddr() {
        return Sonic2Constants.SOLID_TILE_ANGLE_ADDR;
    }

    @Override
    public boolean canRelocateLevels() {
        return true;
    }

    @Override
    public boolean canSave() {
        return false;
    }

    @Override
    public boolean relocateLevels(boolean unsafe) throws IOException {
        return false;
    }

    @Override
    public boolean save(int levelIdx, Level level) {
        return false;
    }

    int nativeTitleZone(int levelIndex) throws IOException {
        return getZoneAct(levelIndex).zone();
    }

    private ZoneAct getZoneAct(int levelIdx) throws IOException {
        int zoneIdx = Byte.toUnsignedInt(rom.readByte(address(rom, Sonic2Constants.LEVEL_SELECT_ADDR) + levelIdx * 2));
        int actIdx = Byte.toUnsignedInt(rom.readByte(address(rom, Sonic2Constants.LEVEL_SELECT_ADDR) + levelIdx * 2 + 1));
        return new ZoneAct(zoneIdx, actIdx);
    }

    private void ensurePlacementHelpers() throws IOException {
        if (romReader == null) {
            romReader = RomByteReader.fromRom(rom);
        }
        if (objectPlacement == null) {
            objectPlacement = createObjectPlacement(romReader);
        }
        if (ringPlacement == null) {
            ringPlacement = new Sonic2RingPlacement(romReader);
        }
        if (ringArt == null) {
            ringArt = new Sonic2RingArt(rom, romReader);
        }
        if (playerArt == null) {
            playerArt = new Sonic2PlayerArt(romReader);
        }
        if (dustArt == null) {
            dustArt = new Sonic2DustArt(romReader);
        }
        if (objectArt == null) {
            objectArt = new Sonic2ObjectArt(rom, romReader);
        }
    }

    private int getDataAddress(int zoneIdx, int entryOffset) throws IOException {
        return rom.read32BitAddr(address(rom, Sonic2Constants.LEVEL_DATA_DIR) + zoneIdx * Sonic2Constants.LEVEL_DATA_DIR_ENTRY_SIZE + entryOffset);
    }

    private int getCharacterPaletteAddr() {
        return address(rom, Sonic2Constants.SONIC_TAILS_PALETTE_ADDR);
    }

    private int getLevelPalettesAddr(ZoneAct zoneAct) throws IOException {
        return getLevelPaletteInfo(zoneAct)[0];
    }

    /**
     * Returns an array containing { address, size } for the level palettes.
     */
    private int[] getLevelPaletteInfo(ZoneAct zoneAct) throws IOException {
        int dataAddr = getDataAddress(zoneAct.zone(), 8);
        int paletteIndex = dataAddr >> 24;

        int entryAddr = address(rom, Sonic2Constants.LEVEL_PALETTE_DIR) + paletteIndex * 8;
        int address = rom.read32BitAddr(entryAddr);
        int countMinus1 = rom.read16BitAddr(entryAddr + 6);
        int size = (countMinus1 + 1) * 4;

        return new int[] { address, size };
    }

    private int getBlocksAddr(ZoneAct zoneAct) throws IOException {
        return getDataAddress(zoneAct.zone(), 8) & 0xFFFFFF;
    }

    private int getChunksAddr(ZoneAct zoneAct) throws IOException {
        return getDataAddress(zoneAct.zone(), 4) & 0xFFFFFF;
    }

    private int getPatternsAddr(ZoneAct zoneAct) throws IOException {
        return getDataAddress(zoneAct.zone(), 0) & 0xFFFFFF;
    }

    private int getLevelLayoutAddr(ZoneAct zoneAct) throws IOException {
        // The address at LEVEL_LAYOUT_DIR_ADDR_LOC points to another pointer table.
        // We read this base address first.
        int levelLayoutDirAddr = rom.read32BitAddr(address(rom, Sonic2Constants.LEVEL_LAYOUT_DIR_ADDR_LOC));

        // Then, we use the zone and act to find an offset within that table.
        // The table is structured with 4 bytes per zone, and 2 bytes per act.
        int levelOffsetAddr = levelLayoutDirAddr + (zoneAct.zone() * 4) + (zoneAct.act() * 2);

        // The value at this address is a 16-bit offset relative to the start of the
        // table.
        int levelOffset = rom.read16BitAddr(levelOffsetAddr);

        // The final address is the base address of the table plus the offset.
        return levelLayoutDirAddr + levelOffset;
    }

    private int getCollisionMapAddr(ZoneAct zoneAct) throws IOException {
        int zoneIdxLoc = address(rom, Sonic2Constants.COLLISION_LAYOUT_DIR_ADDR) + zoneAct.zone() * 4;
        return rom.read32BitAddr(zoneIdxLoc);
    }

    private int getAltCollisionMapAddr(ZoneAct zoneAct) throws IOException {
        int zoneIdxLoc = address(rom, Sonic2Constants.ALT_COLLISION_LAYOUT_DIR_ADDR) + zoneAct.zone() * 4;
        return rom.read32BitAddr(zoneIdxLoc);
    }

    private int getLevelBoundariesAddr(ZoneAct zoneAct) {
        // 8 bytes per entry. 2 entries per zone (usually 2 acts, sometimes 1).
        // It seems standard Sonic 2 stride is based on 2 acts per zone for this table.
        // Or it's a linear table indexed by (Zone * 2 + Act).
        return address(rom, Sonic2Constants.LEVEL_BOUNDARIES_ADDR) + ((zoneAct.zone() * 2) + zoneAct.act()) * 8;
    }
}
