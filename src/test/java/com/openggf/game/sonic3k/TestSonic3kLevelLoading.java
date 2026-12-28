package com.openggf.game.sonic3k;

import com.openggf.game.sonic3k.scroll.Sonic3kZoneConstants;
import com.openggf.game.sonic3k.constants.S3kZoneSet;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.Sonic3kStarPostObjectInstance.BonusStarVariant;
import com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import com.openggf.camera.Camera;
import com.openggf.game.GameServices;
import com.openggf.game.palette.PaletteSurface;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelData;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.physics.GroundSensor;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.util.PatternDecompressor;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests that all Sonic 3&K zones can be loaded without errors.
 * Verifies resource plans, level boundaries, and start positions.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestSonic3kLevelLoading {

    private LevelManager levelManager;
    private String mainCharacter;
    private Object oldSkipIntros;

    @Test
    void returnTerrainKeepsResolvedSourcesAfterSavedReturnIsConsumed() throws Exception {
        var config = SonicConfigurationService.getInstance();
        config.setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, false);
        preparePlayable();
        levelManager.saveBigRingReturn(new com.openggf.level.BigRingReturnState(
                0x1800, 0x400, 0x1780, 0x300, 12,
                (byte) 0, (byte) 0, 0x390, 0, 0));
        levelManager.loadZoneAndAct(Sonic3kZoneConstants.ZONE_AIZ, 0);
        levelManager.clearBigRingReturn();
        assertEquals(Sonic3kLoadBootstrap.Mode.INTRO,
                Sonic3kBootstrapResolver.resolve(0, 0).mode());
        var art = S3kRuntimeArtCoordinator.current();
        art.resetForMissingSnapshot();
        levelManager.getGame().queueFreshLevelRuntimeArt(
                LevelData.S3K_ANGEL_ISLAND_1.getLevelIndex());
        var parents = GameServices.hardwareTiming().capture().jobs().stream()
                .filter(job -> job.kind() == com.openggf.game.timing.HardwareWorkKind.KOS_MODULE_QUEUE)
                .toList();
        var secondary = parents.get(parents.size() - 1);
        assertEquals(0x3A944E, secondary.romSourceAddress(),
                "deferred terrain must retain the actual return load's post-intro parent");
        assertEquals(5, secondary.moduleCount());
    }

    @Test
    void headlessFreshRuntimeLoadArmsHandoffWithoutRetainingRenderedTitleCard()
            throws Exception {
        preparePlayable();

        levelManager.loadZoneAndActForFreshRuntime(
                Sonic3kZoneConstants.ZONE_HCZ, 0);

        Sonic3kTitleCardManager titleCard = (Sonic3kTitleCardManager)
                GameServices.module().getTitleCardProvider();
        assertEquals(LevelData.S3K_HYDROCITY_1.getLevelIndex(),
                titleCard.capture().freshLevelRuntimeArtHandoffLevelIndex());
        assertFalse(levelManager.consumeTitleCardRequest(),
                "headless rendering is omitted while its native owner tail is retained");
        assertFalse(com.openggf.game.session.WorldPlcLifecycleAccess.require(
                levelManager.getWorldSession(), Sonic3kLevelTitlePlcService.class).isBusy(),
                "loc_62CC must release the title's Nemesis queue before later events append art");

        Sonic3kObjectArtProvider objectArt = (Sonic3kObjectArtProvider)
                GameServices.module().getObjectArtProvider();
        for (int tick = 0; tick < 35; tick++) {
            objectArt.processRuntimeArtQueue();
        }
        assertEquals(-1,
                titleCard.capture().freshLevelRuntimeArtHandoffLevelIndex(),
                "the omitted owner publishes the armed handoff at native teardown");
        assertTrue(S3kRuntimeArtCoordinator.current().capture()
                        .deferredPrimarySource() >= 0,
                "headless suppression must still create fresh terrain work");
    }

    @Test
    void headlessTitleCardLoadArmsTheSameFreshRuntimeHandoffExactlyOnce()
            throws Exception {
        preparePlayable();

        levelManager.loadZoneAndActWithTitleCard(
                Sonic3kZoneConstants.ZONE_HCZ, 0);

        Sonic3kTitleCardManager titleCard = (Sonic3kTitleCardManager)
                GameServices.module().getTitleCardProvider();
        assertEquals(LevelData.S3K_HYDROCITY_1.getLevelIndex(),
                titleCard.capture().freshLevelRuntimeArtHandoffLevelIndex());
        assertTrue(levelManager.consumeTitleCardRequest(),
                "whole-run headless load retains the rendered title-card request");
        assertTrue(com.openggf.game.session.WorldPlcLifecycleAccess.require(
                levelManager.getWorldSession(), Sonic3kLevelTitlePlcService.class).isBusy(),
                "a presented card still owns the live title wait");
    }

    @Test
    void newGameFromTitleRetiresInterruptedMushroomHillEnemyArt() throws Exception {
        preparePlayable();
        levelManager.loadZoneAndActWithTitleCard(Sonic3kZoneConstants.ZONE_MHZ, 1);
        levelManager.consumeTitleCardRequest();
        var objects = (Sonic3kObjectArtProvider) GameServices.module().getObjectArtProvider();
        objects.reloadEnemyKosArt();
        var queue = S3kRuntimeArtCoordinator.current().moduleQueue();
        assertFalse(queue.hasCapacity(), queue::pendingModuleDiagnostics);
        queue.processModuleQueueAfterObjects();
        var abandoned = GameServices.hardwareTiming().pendingHandles();

        GameServices.gameState().startNewGameFromTitle();
        levelManager.loadZoneAndActWithTitleCard(Sonic3kZoneConstants.ZONE_AIZ, 1);
        assertTrue(levelManager.consumeTitleCardRequest());
        GameServices.module().getTitleCardProvider().initialize(Sonic3kZoneConstants.ZONE_AIZ, 1);
        var pending = GameServices.hardwareTiming().pendingHandles();
        assertTrue(java.util.Collections.disjoint(abandoned, pending));
        assertEquals(4, pending.size());
    }

    @BeforeEach
    void setUp() {
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        oldSkipIntros = config.getConfigValue(SonicConfiguration.S3K_SKIP_INTROS);
        config.setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, true);
        mainCharacter = config.getString(SonicConfiguration.MAIN_CHARACTER_CODE);
        GraphicsManager.getInstance().initHeadless();
        levelManager = GameServices.level();
    }

    @AfterEach
    void tearDown() {
        SonicConfigurationService.getInstance().setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, oldSkipIntros != null ? oldSkipIntros : false);
    }

    @Test
    void playerSpriteArtLoadsSuccessfully() throws Exception {
        Sonic sprite = new Sonic(mainCharacter, (short) 100, (short) 400);
        GameServices.sprites().addSprite(sprite);
        Camera camera = GameServices.camera();
        camera.setFocusedSprite(sprite);
        camera.setFrozen(false);

        levelManager.loadZoneAndAct(Sonic3kZoneConstants.ZONE_AIZ, 0);
        GroundSensor.setLevelManager(levelManager);
        camera.updatePosition(true);

        assertNotNull(sprite.getSpriteRenderer(),
                "Sprite renderer should be set after loading S3K level");
    }

    private void preparePlayable() {
        Sonic sprite = new Sonic(mainCharacter, (short) 100, (short) 400);
        GameServices.sprites().addSprite(sprite);
        Camera camera = GameServices.camera();
        camera.setFocusedSprite(sprite);
        camera.setFrozen(false);
    }

    @Test
    void checkpointBonusStarsReplaceOnlyTheirThreeRomTiles() throws Exception {
        preparePlayable();
        levelManager.loadZoneAndAct(Sonic3kZoneConstants.ZONE_AIZ, 0);
        var art = GameServices.module().getObjectArtProvider();
        var base = art.getSheet(ObjectArtKeys.CHECKPOINT_STAR).getPatterns();
        var rom = GameServices.rom().getRom();
        byte[] expectedPixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        byte[] actualPixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        for (var variant : BonusStarVariant.values()) {
            var sheet = art.getSheet(variant.artKey);
            assertNotNull(sheet, variant.artKey);
            var tiles = sheet.getPatterns();
            var expected = PatternDecompressor.kosinskiModuled(rom, variant.artSourceAddress);
            assertEquals(3, expected.length);
            assertEquals(base.length, tiles.length);
            for (int i = 0; i < tiles.length; i++) {
                if (i < 8 || i >= 11) {
                    assertSame(base[i], tiles[i], variant.artKey);
                    continue;
                }
                assertNotSame(base[i], tiles[i], variant.artKey);
                expected[i - 8].copyInto(expectedPixels, 0);
                tiles[i].copyInto(actualPixels, 0);
                assertArrayEquals(expectedPixels, actualPixels, variant.artKey + " tile " + i);
            }
        }
    }

    @Test
    void aizIntroLayoutDimensionsMatchHeader() throws Exception {
        Sonic sprite = new Sonic(mainCharacter, (short) 100, (short) 400);
        GameServices.sprites().addSprite(sprite);
        Camera camera = GameServices.camera();
        camera.setFocusedSprite(sprite);
        camera.setFrozen(false);

        levelManager.loadZoneAndAct(Sonic3kZoneConstants.ZONE_AIZ, 0);
        GroundSensor.setLevelManager(levelManager);
        camera.updatePosition(true);

        Level level = levelManager.getCurrentLevel();
        assertNotNull(level, "AIZ1 level should not be null");
        assertInstanceOf(Sonic3kLevel.class, level, "AIZ1 should load as Sonic3kLevel");

        // skdisasm AIZ intro layout header: FG 97x13, BG 66x11
        assertEquals(97, level.getLayerWidthBlocks(0), "AIZ1 FG layout width");
        assertEquals(13, level.getLayerHeightBlocks(0), "AIZ1 FG layout height");
        assertEquals(66, level.getLayerWidthBlocks(1), "AIZ1 BG layout width");
        assertEquals(11, level.getLayerHeightBlocks(1), "AIZ1 BG layout height");
    }

    @Test
    void aizIntroBlockZeroIsNotSanitizedEmpty() throws Exception {
        Sonic sprite = new Sonic(mainCharacter, (short) 100, (short) 400);
        GameServices.sprites().addSprite(sprite);
        Camera camera = GameServices.camera();
        camera.setFocusedSprite(sprite);
        camera.setFrozen(false);

        levelManager.loadZoneAndAct(Sonic3kZoneConstants.ZONE_AIZ, 0);
        GroundSensor.setLevelManager(levelManager);
        camera.updatePosition(true);

        Level level = levelManager.getCurrentLevel();
        assertNotNull(level, "AIZ1 level should not be null");

        Block block0 = level.getBlock(0);
        assertNotNull(block0, "Block 0 should exist");
        assertNotEquals(0, block0.getChunkDesc(0, 0).get(),
                "S3K AIZ intro uses non-empty block 0 in layout data");
    }

    @Test
    void aizIntroChunkZeroIsValidAndReferenced() throws Exception {
        Sonic sprite = new Sonic(mainCharacter, (short) 100, (short) 400);
        GameServices.sprites().addSprite(sprite);
        Camera camera = GameServices.camera();
        camera.setFocusedSprite(sprite);
        camera.setFrozen(false);

        levelManager.loadZoneAndAct(Sonic3kZoneConstants.ZONE_AIZ, 0);
        GroundSensor.setLevelManager(levelManager);
        camera.updatePosition(true);

        Level level = levelManager.getCurrentLevel();
        assertNotNull(level, "AIZ1 level should not be null");

        Chunk chunk0 = level.getChunk(0);
        assertNotNull(chunk0, "Chunk 0 should exist");

        boolean chunk0HasPatternData = false;
        for (int py = 0; py < 2 && !chunk0HasPatternData; py++) {
            for (int px = 0; px < 2; px++) {
                if (chunk0.getPatternDesc(px, py).get() != 0) {
                    chunk0HasPatternData = true;
                    break;
                }
            }
        }
        assertTrue(chunk0HasPatternData, "S3K AIZ intro uses non-empty chunk 0 data");

        boolean chunk0ReferencedByBlocks = false;
        for (int blockIndex = 0; blockIndex < level.getBlockCount() && !chunk0ReferencedByBlocks; blockIndex++) {
            Block block = level.getBlock(blockIndex);
            if (block == null) {
                continue;
            }
            for (int cy = 0; cy < 8 && !chunk0ReferencedByBlocks; cy++) {
                for (int cx = 0; cx < 8; cx++) {
                    if (block.getChunkDesc(cx, cy).getChunkIndex() == 0) {
                        chunk0ReferencedByBlocks = true;
                        break;
                    }
                }
            }
        }
        assertTrue(chunk0ReferencedByBlocks, "S3K AIZ intro block data references chunk index 0");
    }

    @Test
    void icz1StartsWithLockOnIntroMountainPalette() throws Exception {
        Sonic sprite = new Sonic(mainCharacter, (short) 100, (short) 400);
        GameServices.sprites().addSprite(sprite);
        Camera camera = GameServices.camera();
        camera.setFocusedSprite(sprite);
        camera.setFrozen(false);

        levelManager.loadZoneAndAct(Sonic3kZoneConstants.ZONE_ICZ, 0);
        GroundSensor.setLevelManager(levelManager);
        camera.updatePosition(true);

        Level level = levelManager.getCurrentLevel();
        assertNotNull(level, "ICZ1 level should not be null");

        int[] introPaletteLine4 = {
                0x0EEE, 0x0EEC, 0x0EEA, 0x0ECA, 0x0EC8,
                0x0EA6, 0x0E86, 0x0E64, 0x0E40, 0x0E00,
                0x0C00, 0x0000, 0x0AEC, 0x0CEA, 0x0E80
        };
        Palette line4 = level.getPalette(3);
        for (int i = 0; i < introPaletteLine4.length; i++) {
            assertColorWord(line4.getColor(i + 1), introPaletteLine4[i],
                    "ICZ1 intro mountain palette line 4 color " + (i + 1));
            assertEquals(S3kPaletteOwners.ICZ_STARTUP_PALETTE,
                    GameServices.paletteOwnershipRegistry().ownerAt(PaletteSurface.NORMAL, 3, i + 1),
                    "ICZ1 intro mountain palette line 4 color " + (i + 1) + " owner");
        }
    }

    @Test
    void superEmeraldSanctuaryLoadsRom1701LayoutBoundsAndObjectSet() throws Exception {
        Sonic sprite = new Sonic(mainCharacter, (short) 0x1640, (short) 0x03AC);
        GameServices.sprites().addSprite(sprite);
        Camera camera = GameServices.camera();
        camera.setFocusedSprite(sprite);
        camera.setFrozen(false);

        levelManager.loadZoneAndAct(Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA, 1);
        GroundSensor.setLevelManager(levelManager);

        Sonic3kLevel level = assertInstanceOf(
                Sonic3kLevel.class, levelManager.getCurrentLevel());
        assertEquals(0x1500, level.getMinX());
        assertEquals(0x1640, level.getMaxX());
        assertEquals(0x0320, level.getMinY());
        assertEquals(0x0320, level.getMaxY());
        assertEquals(S3kZoneSet.SKL, level.getObjectZoneSet());
        assertEquals(52, level.getLayerWidthBlocks(0));
        assertEquals(24, level.getLayerHeightBlocks(0));
        assertEquals(32, level.getLayerWidthBlocks(1));
        assertEquals(6, level.getLayerHeightBlocks(1));
        assertTrue(level.getPatternLoadCueSchedule().contains(0x48));
        assertColorWord(level.getPalette(3).getColor(0), 0x0000,
                "Pal_HPZIntro must be the visible entry palette");
        assertArrayEquals(new byte[]{0x00, 0x00},
                GameServices.paletteOwnershipRegistry()
                        .targetSegaData(0, 0, 1),
                "character target palette line must remain untouched");
        assertArrayEquals(GameServices.rom().getRom().readBytes(
                        com.openggf.game.sonic3k.constants.Sonic3kConstants.PAL_CUTSCENE_KNUX_ADDR, 32),
                GameServices.paletteOwnershipRegistry().targetSegaData(1, 0, 16),
                "loc_90998 must stage Pal_CutsceneKnux for Sonic before first dispatch");
        assertArrayEquals(new byte[]{0x00, 0x00},
                GameServices.paletteOwnershipRegistry()
                        .targetSegaData(2, 0, 1),
                "Pal_HPZ+$20 first word must target palette line 3");
        assertArrayEquals(new byte[]{0x02, 0x22},
                GameServices.paletteOwnershipRegistry()
                        .targetSegaData(3, 0, 1),
                "Pal_HPZ+$40 first word must target palette line 4");
        assertArrayEquals(new byte[]{0x06, (byte) 0xA0, 0x06, 0x60},
                GameServices.paletteOwnershipRegistry()
                        .targetSegaData(3, 1, 2),
                "B5 controller must make the Master Emerald green before fade-in");
        assertEquals("none",
                GameServices.paletteOwnershipRegistry().targetOwnerAt(0, 0));
        assertEquals(S3kPaletteOwners.HPZ_PALETTE_CONTROL,
                GameServices.paletteOwnershipRegistry().targetOwnerAt(1, 0));
        assertEquals(S3kPaletteOwners.HPZ_PALETTE_CONTROL,
                GameServices.paletteOwnershipRegistry().targetOwnerAt(2, 0));
        assertEquals(S3kPaletteOwners.HPZ_PALETTE_CONTROL,
                GameServices.paletteOwnershipRegistry().targetOwnerAt(3, 0));
        assertEquals(0x1640, sprite.getCentreX());
        assertEquals(0x03AC, sprite.getCentreY());
        assertEquals(0x15A0, camera.getX() & 0xFFFF);
        // Fresh Level: Get_LevelSizeStart clamps to $320, then the initial
        // DeformBgLayer moves the still-grounded body by $6 before LevelSetup.
        // loc_1C202 (sonic3k.asm:38601-38613) subtracts $FFFF+1 as a word:
        // zero cannot borrow, so the native final camera is $326, not $320.
        assertEquals(0x0326, camera.getY() & 0xFFFF);
    }

    @Test
    void hiddenPalaceActLoadsRom1601BoundsAndObjectSet() throws Exception {
        preparePlayable();

        levelManager.loadZoneAndAct(Sonic3kZoneIds.ZONE_HPZ, 1);

        Sonic3kLevel level = assertInstanceOf(
                Sonic3kLevel.class, levelManager.getCurrentLevel());
        // LevelSizes "HPZ" row (sonic3k.asm:38182).
        assertEquals(0x0000, level.getMinX());
        assertEquals(0x1880, level.getMaxX());
        assertEquals(0x0000, level.getMinY());
        assertEquals(0x0B20, level.getMaxY());
        assertEquals(S3kZoneSet.SKL, level.getObjectZoneSet());
        assertEquals(Sonic3kZoneIds.ZONE_HPZ, levelManager.getCurrentZone());
        assertEquals(1, levelManager.getCurrentAct());
    }

    @Test
    void rawZoneTableLrzBossSlotLoads() throws Exception {
        preparePlayable();

        levelManager.loadZoneAndAct(Sonic3kZoneIds.ZONE_HPZ, 0);

        assertEquals(Sonic3kZoneIds.ZONE_HPZ, levelManager.getCurrentZone());
        assertEquals(0, levelManager.getCurrentAct());
        assertEquals(Sonic3kZoneIds.ZONE_HPZ, levelManager.getRomZoneId());
    }

    static Stream<Arguments> zoneActProvider() {
        return Stream.of(
                Arguments.of(Sonic3kZoneConstants.ZONE_AIZ, 0, "Angel Island Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_AIZ, 1, "Angel Island Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_HCZ, 0, "Hydrocity Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_HCZ, 1, "Hydrocity Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_MGZ, 0, "Marble Garden Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_MGZ, 1, "Marble Garden Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_CNZ, 0, "Carnival Night Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_CNZ, 1, "Carnival Night Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_FBZ, 0, "Flying Battery Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_FBZ, 1, "Flying Battery Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_ICZ, 0, "IceCap Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_ICZ, 1, "IceCap Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_LBZ, 0, "Launch Base Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_LBZ, 1, "Launch Base Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_MHZ, 0, "Mushroom Hill Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_MHZ, 1, "Mushroom Hill Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_SOZ, 0, "Sandopolis Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_SOZ, 1, "Sandopolis Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_LRZ, 0, "Lava Reef Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_LRZ, 1, "Lava Reef Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_SSZ, 0, "Sky Sanctuary Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_SSZ, 1, "Sky Sanctuary Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_DEZ, 0, "Death Egg Act 1"),
                Arguments.of(Sonic3kZoneConstants.ZONE_DEZ, 1, "Death Egg Act 2"),
                Arguments.of(Sonic3kZoneConstants.ZONE_DDZ, 0, "Doomsday")
        );
    }

    @ParameterizedTest(name = "{2}")
    @MethodSource("zoneActProvider")
    void zoneLoads(int zone, int act, String label) throws Exception {
        Sonic sprite = new Sonic(mainCharacter, (short) 100, (short) 400);
        GameServices.sprites().addSprite(sprite);
        Camera camera = GameServices.camera();
        camera.setFocusedSprite(sprite);
        camera.setFrozen(false);

        levelManager.loadZoneAndAct(zone, act);
        GroundSensor.setLevelManager(levelManager);
        camera.updatePosition(true);

        Level level = levelManager.getCurrentLevel();
        assertNotNull(level, label + ": level should not be null");

        int minX = level.getMinX();
        int maxX = level.getMaxX();
        int minY = level.getMinY();
        int maxY = level.getMaxY();

        assertTrue(maxX > minX,
                label + ": maxX (" + maxX + ") should be > minX (" + minX + ")");
        assertTrue(maxY > minY,
                label + ": maxY (" + maxY + ") should be > minY (" + minY + ")");

        Sonic3kZoneRegistry registry = new Sonic3kZoneRegistry();
        int[] startPos = registry.getStartPosition(zone, act);
        // DDZ (Doomsday) has ROM-accurate start X=0
        if (zone != Sonic3kZoneConstants.ZONE_DDZ) {
            assertTrue(startPos[0] != 0, label + ": start X should be non-zero");
        }
        assertTrue(startPos[1] != 0, label + ": start Y should be non-zero");
    }

    private static void assertColorWord(Palette.Color actual, int segaWord, String message) {
        Palette.Color expected = colorFromSegaWord(segaWord);
        assertEquals(expected.r & 0xFF, actual.r & 0xFF, message + " red");
        assertEquals(expected.g & 0xFF, actual.g & 0xFF, message + " green");
        assertEquals(expected.b & 0xFF, actual.b & 0xFF, message + " blue");
    }

    private static Palette.Color colorFromSegaWord(int segaWord) {
        Palette.Color color = new Palette.Color();
        byte[] data = {
                (byte) ((segaWord >>> 8) & 0xFF),
                (byte) (segaWord & 0xFF)
        };
        color.fromSegaFormat(data, 0);
        return color;
    }
}
