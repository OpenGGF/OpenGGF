package com.openggf.game.sonic2.kis2;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.data.RomManager;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.patch.LogicalRomResolver;
import com.openggf.game.patch.ModuleResolutionService;
import com.openggf.game.patch.PatchEnablement;
import com.openggf.game.session.BuiltInPatches;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.CheckpointObjectInstance;
import com.openggf.graphics.SpritePresentation;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.graphics.SpriteSatMaskPostProcessor;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.level.rings.RingDrawInternalAccess;
import com.openggf.level.rings.RingManager;
import com.openggf.physics.GroundSensor;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.game.CanonicalAnimation;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * HeadlessGameBoot integration: Sonic 2 with Knuckles requested resolves the
 * KiS2 module, runs the KiS2 physics, spawns Knuckles alone under the
 * faithful roster, honours a configured sidekick, and loads the KiS2 EHZ1
 * layout and palette. Skips without the S2 and S3K ROMs.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestKis2HeadlessBoot {

    @TempDir
    Path tempDir;

    private EngineContext previous;

    @BeforeEach
    void resetState() {
        TestEnvironment.resetAll();
        previous = EngineServices.current();
    }

    @AfterEach
    void cleanup() {
        GroundSensor.setLevelManager(null);
        SessionManager.clear();
        GameModuleRegistry.reset();
        if (previous != null) {
            EngineServices.configure(previous);
        }
        TestEnvironment.resetAll();
    }

    @Test
    void knucklesOnSonic2BootsThePatchedModuleAloneWithKis2PhysicsAndLayouts() throws Exception {
        File s2File = RomTestUtils.ensureSonic2RomAvailable();
        File s3kFile = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(s2File != null && s3kFile != null, "KiS2 headless boot needs the S2 and S3K ROMs");
        byte[] s3kBytes = Files.readAllBytes(s3kFile.toPath());

        try (Rom rom = new Rom()) {
            assumeTrue(rom.open(s2File.getAbsolutePath()), "Configured S2 ROM must be readable");
            SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
            config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            EngineContext injected = injectedContext(config, s3kBytes);
            EngineServices.configure(injected);
            injected.roms().setRom(rom);
            Sonic2GameModule root = new Sonic2GameModule();

            GameplayModeContext gameplay = HeadlessGameBoot.openResolvedSessionForBoot(injected, root);
            GameplaySessionFactory.attachManagers(gameplay, injected);
            injected.graphics().initHeadless();

            GameModule module = SessionManager.requireCurrentGameModule();
            assertInstanceOf(DelegatingGameModule.class, module);
            assertEquals("kis2", ((DelegatingGameModule) module).patchId());
            assertInstanceOf(Kis2PhysicsProvider.class, module.getPhysicsProvider());

            var team = GameplayTeamBootstrap.registerActiveTeam(module, GameServices.sprites(), config);
            assertInstanceOf(Knuckles.class, team.mainSprite());
            assertEquals("knuckles", team.mainSprite().getCode());
            assertTrue(team.sidekicks().isEmpty(), "faithful roster: Knuckles alone");

            GameServices.camera().setFocusedSprite(team.mainSprite());
            GameServices.level().loadZoneAndAct(0, 0);
            GroundSensor.setLevelManager(GameServices.level());
            // Playables bind their runtime state to the session module on their
            // first runtime access (tickStatus / resolveAnimationId), not at
            // construction; the KiS2 profile must be what that binding yields.
            team.mainSprite().resolveAnimationId(CanonicalAnimation.WAIT);
            assertEquals(Kis2Physics.KNUCKLES, team.mainSprite().getPhysicsProfile());

            Level level = GameServices.level().getCurrentLevel();
            assertEquals(157, level.getObjects().size(), "EHZ1 uses the KiS2 layout (BRANCH_DIFFS.md)");
            var skWindow = LogicalRomResolver.windowSkFromCombined(s3kBytes);
            Palette expected = new Kis2PlayerArt(skWindow,
                    com.openggf.game.BuiltInRomDetectors.forGame(com.openggf.game.GameId.S3K)
                            .createModule().getCrossGameDonorProvider().createPlayerArtProvider(skWindow))
                    .loadKnucklesPalette();
            Palette actual = level.getPalette(0);
            for (int i = 0; i < 16; i++) {
                assertEquals(expected.getColor(i).r, actual.getColor(i).r, "palette 0 index " + i + " r");
                assertEquals(expected.getColor(i).g, actual.getColor(i).g, "palette 0 index " + i + " g");
                assertEquals(expected.getColor(i).b, actual.getColor(i).b, "palette 0 index " + i + " b");
            }
        }
    }

    @Test
    void configuredSidekickIsStillHonouredAsADocumentedDivergence() throws Exception {
        File s2File = RomTestUtils.ensureSonic2RomAvailable();
        File s3kFile = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(s2File != null && s3kFile != null, "KiS2 headless boot needs the S2 and S3K ROMs");
        byte[] s3kBytes = Files.readAllBytes(s3kFile.toPath());

        try (Rom rom = new Rom()) {
            assumeTrue(rom.open(s2File.getAbsolutePath()), "Configured S2 ROM must be readable");
            SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
            config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
            config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            EngineContext injected = injectedContext(config, s3kBytes);
            EngineServices.configure(injected);
            injected.roms().setRom(rom);

            GameplayModeContext gameplay = HeadlessGameBoot.openResolvedSessionForBoot(
                    injected, new Sonic2GameModule());
            GameplaySessionFactory.attachManagers(gameplay, injected);
            injected.graphics().initHeadless();

            GameModule module = SessionManager.requireCurrentGameModule();
            assertEquals("kis2", ((DelegatingGameModule) module).patchId());
            var team = GameplayTeamBootstrap.registerActiveTeam(module, GameServices.sprites(), config);
            assertInstanceOf(Knuckles.class, team.mainSprite());
            assertEquals(1, team.sidekicks().size());
            assertEquals("tails_p2", team.sidekicks().getFirst().getCode());
        }
    }

    /**
     * Tier two: the catalogue-backed resolver serves {@code KIS2} from the
     * user-supplied dump, so Casino Night loads the chip layout, line 0 is the
     * chip's {@code Pal_BGND}, the underwater palette is the chip's
     * {@code Pal_CPZ_U} and the level art carries the chip patches.
     */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {320, 426})
    void withTheLockOnDumpTheBootRunsTierTwoWithChipLayoutsPalettesAndArt(int width) throws Exception {
        File s2File = RomTestUtils.ensureSonic2RomAvailable();
        File s3kFile = RomTestUtils.ensureSonic3kRomAvailable();
        var dump = Kis2TestRoms.lockOnDumpOrNull();
        assumeTrue(s2File != null && s3kFile != null && dump != null,
                "KiS2 tier-two boot needs the S2 and S3K ROMs and the lock-on dump");

        try (Rom rom = new Rom()) {
            assumeTrue(rom.open(s2File.getAbsolutePath()), "Configured S2 ROM must be readable");
            SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
            config.setConfigValue(SonicConfiguration.SCREEN_WIDTH_PIXELS, width);
            config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            EngineContext injected = catalogueBackedContext(config);
            EngineServices.configure(injected);
            injected.roms().setRom(rom);
            assumeTrue(injected.roms().resolveLogicalRom(com.openggf.data.RomIdentity.KIS2).isPresent(),
                    "the isolated ROM manager must see the lock-on dump");

            GameplayModeContext gameplay = HeadlessGameBoot.openResolvedSessionForBoot(
                    injected, new Sonic2GameModule());
            GameplaySessionFactory.attachManagers(gameplay, injected);
            injected.graphics().initHeadless();

            GameModule module = SessionManager.requireCurrentGameModule();
            assertEquals("kis2", ((DelegatingGameModule) module).patchId());
            assertEquals(Kis2GameModule.Fidelity.TIER_TWO, ((Kis2GameModule) module).fidelity());

            var team = GameplayTeamBootstrap.registerActiveTeam(module, GameServices.sprites(), config);
            GameServices.camera().setFocusedSprite(team.mainSprite());
            GameServices.level().loadZoneAndAct(3, 0); // Sonic2ZoneRegistry index 3 = Casino Night
            GroundSensor.setLevelManager(GameServices.level());

            Level level = GameServices.level().getCurrentLevel();
            assertEquals(292, level.getObjects().size(), "CNZ1 uses the chip layout (BRANCH_DIFFS.md)");
            assertTrue(team.mainSprite().getAnimationManager().hasDynamicArtDecisionOwner(),
                    "the patched module must wire the real playable art decision owner");

            var chip = new Kis2ChipArt(LockOnAddressSpace.tierTwo(
                    LogicalRomResolver.windowSkFromCombined(Files.readAllBytes(s3kFile.toPath())),
                    com.openggf.data.RomByteReader.fromBytes(Files.readAllBytes(s2File.toPath())), dump));
            assertTrue(level.getPalette(0).dataEquals(chip.backgroundPaletteLine0()), "line 0 is Pal_BGND");
            Palette[] cpz = module.getWaterDataProvider().getUnderwaterPalette(rom,
                    com.openggf.game.sonic2.scroll.Sonic2ZoneConstants.ROM_ZONE_CPZ, 1,
                    com.openggf.game.PlayerCharacter.KNUCKLES);
            assertTrue(cpz[0].dataEquals(chip.chemicalPlantUnderwaterPalette()[0]), "Pal_CPZ_U from the chip");

            var monitor = module.getObjectArtProvider().getSheet(com.openggf.level.objects.ObjectArtKeys.MONITOR);
            var patch = chip.load(Kis2ChipArt.Asset.POWERUPS_PATCH);
            for (int i = 0; i < patch.length; i++) {
                for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
                    for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                        assertEquals(patch[i].getPixel(x, y),
                                monitor.getPatterns()[Kis2Constants.POWERUPS_KNUCKLES_PATCH_TILE + i].getPixel(x, y),
                                "monitor patch tile " + i);
                    }
                }
            }
            assertInstanceOf(com.openggf.game.sonic2.continuescreen.Sonic2ContinueScreenProvider.class,
                    module.createContinueScreenProvider());
            assertEquals(11, module.getObjectArtProvider().getSheet(
                    com.openggf.level.objects.ObjectArtKeys.RESULTS).getFrame(0).pieces().size(),
                    "the actual registered results sheet says KNUCKLES GOT");
            var superController = assertInstanceOf(Kis2SuperStateController.class,
                    module.createSuperStateController(team.mainSprite()));
            team.mainSprite().setSuperStateController(superController);
            team.mainSprite().setRingCount(50);
            assertTrue(!superController.activateFromAirAbility(), "emerald gate remains required");
            for (int i = 0; i < 7; i++) GameServices.gameState().markEmeraldCollected(i);
            assertTrue(superController.activateFromAirAbility());
            assertEquals(Kis2Physics.SUPER_KNUCKLES, team.mainSprite().getPhysicsProfile());
            superController.update();
            assertEquals(50, team.mainSprite().getRingCount(), "no immediate ring drain in KiS2");
            for (int i = 1; i < 20; i++) superController.update();
            var paletteRegistry = GameServices.paletteOwnershipRegistryOrNull();
            if (paletteRegistry != null) {
                Palette[] normal = new Palette[level.getPaletteCount()];
                for (int i = 0; i < normal.length; i++) normal[i] = level.getPalette(i);
                paletteRegistry.resolveInto(normal, null, GameServices.graphics(), normal[0]);
            }
            assertEquals(0x428, com.openggf.game.palette.PaletteWriteSupport.segaWordFromColor(
                    level.getPalette(0).getColor(2)), "chip cycle reaches the host palette through its owner");
            superController.debugDeactivate();
            superController.update();

            assertInstanceOf(Kis2TitleScreen.class, module.getTitleScreenProvider());
            assertTrue(module.getTitleScreenProvider() == module.getTitleScreenProvider());
            var special = assertInstanceOf(Kis2SpecialStageProvider.class, module.getSpecialStageProvider());
            assertTrue(special == module.getSpecialStageProvider(), "provider is session stable");
            assertTrue(special.getManager() == module.getGameService(
                    com.openggf.game.sonic2.specialstage.Sonic2SpecialStageManager.class));
            assertTrue(special.getManager().getDebugSprites() == module.getGameService(
                    com.openggf.game.sonic2.debug.Sonic2SpecialStageSpriteDebug.class));
            var debug = module.getDebugModeProvider().getSpecialStageDebugController();
            debug.toggleAlignmentTestMode();
            assertTrue(special.getManager().isAlignmentTestMode(), "debug commands target the live patched manager");
            debug.toggleAlignmentTestMode();
            for (int stage = 0; stage < 7; stage++) {
                special.initializeStage(stage);
                assertInstanceOf(Kis2SpecialStageDataLoader.class, special.getManager().getDataLoader());
                assertEquals(stage, special.getManager().getCurrentStage());
                replaySpecialStageWindow(special, special.rewindAdapter().orElseThrow());
            }

        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"knuckles", "sonic"})
    void checkpointReloadRestoresOnlyTheGamesSavedRingBank(String character) throws Exception {
        File s2File = RomTestUtils.ensureSonic2RomAvailable();
        File s3kFile = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(s2File != null && s3kFile != null, "S2 and S3K ROMs required");
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(s2File.getAbsolutePath()));
            var config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, character);
            config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            var injected = injectedContext(config, Files.readAllBytes(s3kFile.toPath()));
            EngineServices.configure(injected);
            injected.roms().setRom(rom);
            var gameplay = HeadlessGameBoot.openResolvedSessionForBoot(injected, new Sonic2GameModule());
            GameplaySessionFactory.attachManagers(gameplay, injected);
            injected.graphics().initHeadless();
            var module = SessionManager.requireCurrentGameModule();
            var team = GameplayTeamBootstrap.registerActiveTeam(module, GameServices.sprites(), config);
            var player = team.mainSprite();
            GameServices.camera().setFocusedSprite(player);
            var manager = GameServices.level();
            manager.loadZoneAndAct(0, 0);
            GroundSensor.setLevelManager(manager);
            GameServices.camera().updatePosition(true);
            player.setRingCount(120);
            manager.getLevelGamestate().setRingExtraLifeFlags(2);
            var checkpoint = assertInstanceOf(com.openggf.game.CheckpointState.class, manager.getCheckpointState());
            var objects = manager.getObjectManager();
            assertNotNull(objects.createDynamicObject(() -> new CheckpointObjectInstance(
                    new ObjectSpawn(0x100, 0x290, Sonic2ObjectIds.CHECKPOINT, 1, 0, false, 0), "Star post")));
            player.setCentreX((short) 0x100);
            player.setCentreY((short) 0x290);
            objects.update(GameServices.camera().getX(), player, List.of(), 0, false);
            var saved = checkpoint.captureRewindState();
            assertEquals(1, saved.lastCheckpointIndex());
            assertEquals(120, saved.savedRings());
            assertEquals(2, saved.savedRingExtraLifeFlags());

            // A later bank must not survive rewind to the first checkpoint.
            player.setRingCount(210);
            manager.getLevelGamestate().setRingExtraLifeFlags(6);
            checkpoint.saveCheckpoint(2, 0x180, 0x290, false);
            checkpoint.restoreRewindState(saved);
            player.setRingCount(0);
            manager.getLevelGamestate().setRingExtraLifeFlags(0);
            manager.respawnPlayer();
            assertEquals(character.equals("knuckles"), module.getPolicies().rules().ring().checkpointRestoresSavedRings(),
                    "reload keeps host checkpoint rule");
            assertEquals(120, ((com.openggf.game.CheckpointState) manager.getCheckpointState()).getSavedRings(),
                    "reload carries the bank before restoring the player");
            assertTrue(GameServices.sprites().getSprite(character) == player, "reload retains the active main");
            assertEquals(character.equals("knuckles") ? 120 : 0, player.getRingCount());
            assertEquals(character.equals("knuckles") ? 2 : 0,
                    manager.getLevelGamestate().getRingExtraLifeFlags());
            var restored = assertInstanceOf(com.openggf.game.CheckpointState.class, manager.getCheckpointState());
            assertEquals(120, restored.getSavedRings(), "saved bank survives the level-load clear");
            assertEquals(1, restored.getLastCheckpointIndex());
            // Special-stage return uses the direct restore owner, with the same rule.
            player.setRingCount(17);
            restored.restoreToPlayer(player, GameServices.camera());
            assertEquals(character.equals("knuckles") ? 120 : 0, player.getRingCount());
            manager.loadZoneAndAct(0, 1);
            assertEquals(0, player.getRingCount(), "a new act must not inherit the checkpoint bank");
        }
    }

    @Test
    void lockOnSoundTestCheatEnablesBAndUsesTheChipMonitorRow() throws Exception {
        var s2 = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(Kis2TestRoms.lockOnDumpOrNull() != null, "KiS2 lock-on dump required");
        try (var rom = new Rom()) {
            assertTrue(rom.open(s2.getAbsolutePath()));
            var config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
            config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            var engine = catalogueBackedContext(config);
            EngineServices.configure(engine);
            engine.roms().setRom(rom);
            var context = HeadlessGameBoot.openResolvedSessionForBoot(engine, new Sonic2GameModule());
            GameplaySessionFactory.attachManagers(context, engine);
            engine.graphics().initHeadless();
            var module = SessionManager.requireCurrentGameModule();
            var team = GameplayTeamBootstrap.registerActiveTeam(module, GameServices.sprites(), config);
            var player = assertInstanceOf(Knuckles.class, team.mainSprite());
            GameServices.camera().setFocusedSprite(player);
            var level = GameServices.level();
            level.loadZoneAndAct(0, 0);
            var select = assertInstanceOf(Kis2LevelSelect.class, module.getLevelSelectProvider());

            com.openggf.game.sonic2.debug.TestSonic2NativeDebugPlacement.enableFromSoundTest(
                    select, 1, 9, 9, 4, 1, 0, 1, 8);
            var input = new com.openggf.control.InputHandler();
            updateDebugPad(input, com.openggf.control.InputActionMasks.ACTION_B);
            var placement = com.openggf.game.LevelDebugPlacement.of(GameServices.gameState());
            assertTrue(placement.isActive());

            updateDebugPad(input, com.openggf.control.InputActionMasks.ACTION_A);
            updateDebugPad(input, com.openggf.control.InputActionMasks.ACTION_C);
            assertTrue(level.getObjectManager().getActiveObjects().stream().anyMatch(object -> {
                var spawn = object.getSpawn();
                return spawn.objectId() == 0x26 && spawn.subtype() == 4
                        && spawn.x() == player.getCentreX() && spawn.y() == player.getCentreY();
            }));
            assertEquals(2, com.openggf.game.LevelDebugPlacement.provider(level).entries(level).size());
        }
    }

    /** Tier one (no lock-on chip): no attract program, stock S2 placement rows. */
    @Test
    void withoutTheChipKis2HasNoAttractAndPlacesFromTheStockList() throws Exception {
        File s2File = RomTestUtils.ensureSonic2RomAvailable();
        File s3kFile = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(s2File != null && s3kFile != null, "KiS2 tier one needs the S2 and S3K ROMs");
        try (var rom = new Rom()) {
            assertTrue(rom.open(s2File.getAbsolutePath()));
            var config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
            config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            var engine = injectedContext(config, Files.readAllBytes(s3kFile.toPath()));
            EngineServices.configure(engine);
            engine.roms().setRom(rom);
            var context = HeadlessGameBoot.openResolvedSessionForBoot(engine, new Sonic2GameModule());
            GameplaySessionFactory.attachManagers(context, engine);
            engine.graphics().initHeadless();
            var module = assertInstanceOf(Kis2GameModule.class, SessionManager.requireCurrentGameModule());
            assertEquals(null, module.getGameService(com.openggf.game.internal.TitleAttractDemo.class),
                    "tier one has no chip demo program");
            var served = module.getGameService(com.openggf.game.internal.LevelDebugPlacementProvider.class);
            assertInstanceOf(Sonic2GameModule.class, module.base());
            assertSame(module.base().getGameService(com.openggf.game.internal.LevelDebugPlacementProvider.class),
                    served, "without the image the stock S2 placement service is inherited");

            var team = GameplayTeamBootstrap.registerActiveTeam(module, GameServices.sprites(), config);
            var player = assertInstanceOf(Knuckles.class, team.mainSprite());
            GameServices.camera().setFocusedSprite(player);
            var level = GameServices.level();
            level.loadZoneAndAct(0, 0);
            var provider = com.openggf.game.LevelDebugPlacement.provider(level);
            assertSame(served, provider, "tier one keeps the stock S2 placement");
            int stockRows = new com.openggf.game.sonic2.debug.Sonic2LevelDebugPlacement().entries(level).size();
            assertEquals(stockRows, provider.entries(level).size());
            assertTrue(stockRows > 2, "stock EHZ list, not the chip's two rows");

            var placement = com.openggf.game.LevelDebugPlacement.of(GameServices.gameState());
            placement.enableCheat();
            var input = new com.openggf.control.InputHandler();
            updateDebugPad(input, com.openggf.control.InputActionMasks.ACTION_B);
            assertTrue(placement.isActive());
            updateDebugPad(input, com.openggf.control.InputActionMasks.ACTION_C);
            assertTrue(level.getObjectManager().getActiveObjects().stream().anyMatch(object ->
                    object.getSpawn().x() == player.getCentreX() && object.getSpawn().y() == player.getCentreY()
                            && object.getSpawn().objectId() == provider.entries(level).get(0).objectId()));
            updateDebugPad(input, com.openggf.control.InputActionMasks.ACTION_B);
            assertFalse(placement.isActive());
        }
    }

    private static void updateDebugPad(com.openggf.control.InputHandler input, int action) {
        input.setLogicalOverride(com.openggf.control.LogicalInputSnapshot.ofPlayers(
                com.openggf.control.PlayerInputState.of(0, 0, action, action, false, false),
                com.openggf.control.PlayerInputState.neutral()));
        GameServices.sprites().update(input);
    }

    @Test
    void repeatedFullLoadsRecreateTheActualChipPlcPublication() throws Exception {
        var s2 = RomTestUtils.ensureSonic2RomAvailable();
        assertNotNull(s2);
        assumeTrue(Kis2TestRoms.lockOnDumpOrNull() != null, "KiS2 lock-on dump required");
        assertNotNull(Kis2TestRoms.lockOnDumpOrNull());
        try (var rom = new Rom()) {
            assertTrue(rom.open(s2.getAbsolutePath()));
            var config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
            config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            var engine = catalogueBackedContext(config);
            EngineServices.configure(engine);
            engine.roms().setRom(rom);
            var root = new Sonic2GameModule();
            var context = HeadlessGameBoot.openResolvedSessionForBoot(engine, root);
            GameplaySessionFactory.attachManagers(context, engine);
            engine.graphics().initHeadless();
            var module = SessionManager.requireCurrentGameModule();
            var team = GameplayTeamBootstrap.registerActiveTeam(module, GameServices.sprites(), config);
            GameServices.camera().setFocusedSprite(team.mainSprite());
            var level = GameServices.level();
            level.loadZoneAndAct(0, 0);
            var old = module.getGameService(com.openggf.game.sonic2.resources.Sonic2PlcService.class);
            assertSame(old, module.getGameService(
                    com.openggf.game.resources.PlcLifecycleService.class));
            assertNotSame(old, root.getGameService(
                    com.openggf.game.sonic2.resources.Sonic2PlcService.class));
            long generation = context.getRewindRegistry().courseLayoutVersion();
            level.loadZoneAndAct(0, 0);
            var current = module.getGameService(com.openggf.game.sonic2.resources.Sonic2PlcService.class);
            assertNotSame(old, current);
            assertTrue(context.getRewindRegistry().courseLayoutVersion() > generation);
            assertEquals(current.capture(),
                    context.getRewindRegistry().capture().get(current.key()));
            module.resetModuleScopedState();
            level.loadZoneAndAct(0, 1);
            assertNotSame(current, module.getGameService(
                    com.openggf.game.resources.PlcLifecycleService.class));
        }
    }

    @Test
    void kiS2PlacedRingDisappearsWhenItsCentreCrossesTheTopEdge() throws Exception {
        File s2File = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(Kis2TestRoms.lockOnDumpOrNull() != null, "KiS2 lock-on dump required");
        try (var rom = new Rom()) {
            assertTrue(rom.open(s2File.getAbsolutePath()));
            var config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
            config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            var engine = catalogueBackedContext(config);
            EngineServices.configure(engine);
            engine.roms().setRom(rom);
            var context = HeadlessGameBoot.openResolvedSessionForBoot(engine, new Sonic2GameModule());
            GameplaySessionFactory.attachManagers(context, engine);
            var graphics = engine.graphics();
            graphics.initHeadless();

            var module = assertInstanceOf(Kis2GameModule.class, SessionManager.requireCurrentGameModule());
            assertEquals(Kis2GameModule.Fidelity.TIER_TWO, module.fidelity());
            var team = GameplayTeamBootstrap.registerActiveTeam(module, GameServices.sprites(), config);
            var camera = GameServices.camera();
            camera.setFocusedSprite(team.mainSprite());
            var levelManager = GameServices.level();
            levelManager.loadZoneAndAct(0, 0);
            Level level = levelManager.getCurrentLevel();
            var ring = level.getRings().stream()
                    .filter(spawn -> spawn.y() - 4 >= camera.getMinY() && spawn.y() + 4 <= camera.getMaxY())
                    .findFirst().orElseThrow();
            int cameraX = Math.max(0, ring.x() - 32);
            var rings = new RingManager(List.of(ring), level.getRingSpriteSheet(), null, null, null);
            rings.ensurePatternsCached(graphics, 200);
            rings.reset(cameraX);

            java.util.function.IntFunction<SpritePresentation.Frame> frameAt = cameraY ->
                    SpritePresentationRenderer.prepare(graphics, cameraX, cameraY, () -> {
                        SpriteSatInternalAccess.beginCollection(graphics,
                                SpriteSatMaskPostProcessor.Raster.h40(cameraX, cameraY, 224));
                        RingDrawInternalAccess.drawPlaced(rings, 0, cameraY, camera.screenYWrapValue());
                        graphics.endSpriteSatCollectionAndReplay();
                    });
            assertFalse(frameAt.apply(ring.y() - 4).tiles().isEmpty(), "centre four pixels on screen");
            assertTrue(frameAt.apply(ring.y() + 4).tiles().isEmpty(),
                    "the shipped mask-before-bias cull rejects a ring centred four pixels above the screen");
        }
    }

    private static <T> void replaySpecialStageWindow(Kis2SpecialStageProvider provider,
            com.openggf.game.rewind.RewindSnapshottable<T> adapter) {
        // A short independent window in each auxiliary route exercises the
        // actual manager and registered rewind owner without a long playthrough.
        for (int i = 0; i < 160; i++) provider.update();
        T before = adapter.capture();
        for (int i = 0; i < 12; i++) provider.update();
        var after = provider.getManager().captureComparisonState();
        adapter.restore(before);
        for (int i = 0; i < 12; i++) provider.update();
        assertEquals(after, provider.getManager().captureComparisonState());
    }

    private static EngineContext injectedContext(SonicConfigurationService config, byte[] s3kBytes)
            throws Exception {
        EngineContext old = EngineServices.current();
        ModuleResolutionService resolver = new ModuleResolutionService(BuiltInPatches.registrations(),
                PatchEnablement.ALL_ENABLED, new LogicalRomResolver(() -> s3kBytes), config);
        return new EngineContext(config, old.graphics(), old.audio(), isolatedRomManager(),
                old.profiler(), old.debugOverlay(), old.playbackDebug(), old.romDetection(),
                old.crossGameFeatures(), resolver);
    }

    /** Resolves logical ROMs through the isolated manager's catalogue, as the engine does. */
    private static EngineContext catalogueBackedContext(SonicConfigurationService config) throws Exception {
        Kis2TestRoms.configureExplicitCatalogue(config);
        EngineContext old = EngineServices.current();
        RomManager roms = isolatedRomManager();
        ModuleResolutionService resolver = new ModuleResolutionService(BuiltInPatches.registrations(),
                PatchEnablement.ALL_ENABLED, LogicalRomResolver.fromRomManager(roms), config);
        return new EngineContext(config, old.graphics(), old.audio(), roms,
                old.profiler(), old.debugOverlay(), old.playbackDebug(), old.romDetection(),
                old.crossGameFeatures(), resolver);
    }

    private static RomManager isolatedRomManager() throws Exception {
        var constructor = RomManager.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

}
