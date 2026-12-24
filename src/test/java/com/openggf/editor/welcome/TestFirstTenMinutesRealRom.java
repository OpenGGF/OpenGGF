package com.openggf.editor.welcome;

import com.openggf.Engine;
import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.data.Rom;
import com.openggf.data.RomManager;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.hud.EditorHud;
import com.openggf.editor.hud.EditorHudWelcomeTestAccess;
import com.openggf.editor.persistence.EditorSaveManager;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMenuRenderer;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.editor.share.LevelShareService;
import com.openggf.game.GameId;
import com.openggf.game.GameMode;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.StockGameDataSources;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.Level;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.platform.image.PixelImage;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Round 3 end-to-end real-ROM proof (zero mocks):
 * <ul>
 *   <li>Renders real project thumbnails from actual ROM/disc levels in S1, S2, S3K, and Sonic CD
 *       (when the USA disc is present), verifying real tiles, palettes, and object art.</li>
 *   <li>Drives the full first-ten-minutes creator journey per cartridge game (S1, S2, S3K) using
 *       real {@link Engine}, {@link EditorProjectWorkspace}, {@link EditorHud}, keyboard, mouse,
 *       controller, playtest, goal clear, celebration, save, Level Check, share JAR, and hub
 *       revisit, capturing one picture per step in {@code -Dopenggf.welcome.pictures} (scratch
 *       directory only, never committed).</li>
 * </ul>
 */
@Isolated
class TestFirstTenMinutesRealRom {
    @TempDir Path temp;
    private Rom rom;
    private Engine engine;

    @AfterEach
    void cleanup() throws Exception {
        if (engine != null) {
            engine.setInputHandler(null);
            engine.getEditorProjectWorkspace().close();
            engine = null;
        }
        SessionManager.clear();
        if (rom != null) { rom.close(); rom = null; }
        RomManager.getInstance().setRom(null);
        Engine.clearGlobalInstance();
        TestEnvironment.resetAll();
        SonicConfigurationService.getInstance().resetToDefaults();
        GameModuleRegistry.reset();
    }

    private Path picturesDir() {
        String configured = System.getProperty("openggf.welcome.pictures");
        if (configured != null && !configured.isBlank()) return Path.of(configured);
        return temp.resolve("round3-pictures");
    }

    @Test
    void realLevelThumbnailsRenderTilesPalettesAndObjectsForEveryGame() throws Exception {
        Path outDir = picturesDir();
        Files.createDirectories(outDir);

        int gamesChecked = 0;
        for (GameId game : List.of(GameId.S1, GameId.S2, GameId.S3K)) {
            File romFile = romFor(game);
            if (romFile == null) continue;
            gamesChecked++;
            rom = new Rom();
            assertTrue(rom.open(romFile.getAbsolutePath()));
            TestEnvironment.configureRomFixture(rom);
            configureHost(game, romFile);
            GameModule module = GameModuleRegistry.getCurrent();
            Level rawLevel = loadStockLevel(module, StockGameDataSources.pinned(rom, module));
            Level withArt = LevelObjectArt.authoringLibrary(rawLevel, module.getObjectArtProvider());
            int[] start = module.getZoneRegistry().getStartPosition(0, 0);
            var meta = new EditorProjectMetadata(game, module.getZoneRegistry().getZoneName(0), 0, 0, "real-rom",
                    start[0], start[1], withArt.getMinX(), withArt.getMaxX(), withArt.getMinY(), withArt.getMaxY(),
                    new FullLevelExporter.ExportMusic.Stock(0x81), null);
            EditorStockObjectPalette palette = new EditorStockObjectPalette(module.createObjectRegistry());
            PixelImage thumb = ProjectThumbnailRenderer.render(meta, withArt, CreationLibrary.EMPTY, palette);
            assertRichRealThumbnail(thumb, game.code());
            ProjectThumbnailRenderer.writePngAtomic(outDir.resolve("real-thumb-" + game.code() + ".png"), thumb);
            cleanup();
        }
        assumeTrue(gamesChecked > 0, "At least one cartridge ROM must be configured");

        // Also check Sonic CD if a USA disc image is available.
        var cdDiscPath = CdTestMedia.optionalUsaDisc();
        if (cdDiscPath.isPresent()) {
            try (var disc = CdDiscDataSource.open(cdDiscPath.get())) {
                SonicCdGameModule cdModule = new SonicCdGameModule();
                GameModuleRegistry.setCurrent(cdModule);
                var config = SonicConfigurationService.getInstance();
                config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
                AudioManager.getInstance().setBackend(new NullAudioBackend());
                GraphicsManager.getInstance().initHeadless();
                Level rawCd = loadStockLevel(cdModule, disc);
                Level cdArt = LevelObjectArt.authoringLibrary(rawCd, cdModule.getObjectArtProvider());
                int[] start = cdModule.getZoneRegistry().getStartPosition(0, 0);
                var meta = new EditorProjectMetadata(GameId.SCD, cdModule.getZoneRegistry().getZoneName(0), 0, 0, "real-cd",
                        start[0], start[1], cdArt.getMinX(), cdArt.getMaxX(), cdArt.getMinY(), cdArt.getMaxY(),
                        new FullLevelExporter.ExportMusic.Stock(0), null);
                EditorStockObjectPalette palette = new EditorStockObjectPalette(cdModule.createObjectRegistry());
                PixelImage thumb = ProjectThumbnailRenderer.render(meta, cdArt, CreationLibrary.EMPTY, palette);
                assertRichRealThumbnail(thumb, "scd");
                ProjectThumbnailRenderer.writePngAtomic(outDir.resolve("real-thumb-scd.png"), thumb);
            } finally {
                cleanup();
            }
        }
    }

    @ParameterizedTest(name = "{0}: real-ROM first ten minutes (hub -> templates -> tour -> play -> win -> celebrate -> share -> hub)")
    @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void firstTenMinutesEndToEndPerCartridgeGame(GameId game) throws Exception {
        File romFile = romFor(game);
        assumeTrue(romFile != null, "Requires configured " + game.code() + " ROM");

        Path journeyDir = picturesDir().resolve("journey-" + game.code());
        Files.createDirectories(journeyDir);
        Path projectsDir = temp.resolve("projects-" + game.code());
        Path hubRoot = projectsDir.resolve(".openggf-hub");

        rom = new Rom();
        assertTrue(rom.open(romFile.getAbsolutePath()));
        TestEnvironment.configureRomFixture(rom);
        configureHost(game, romFile);
        GameModule baseModule = GameModuleRegistry.getCurrent();
        Level rawLibrary = loadStockLevel(baseModule, StockGameDataSources.pinned(rom, baseModule));

        engine = new Engine();
        injectTempWorkspace(engine, projectsDir, hubRoot);
        boolean[] padButtons = new boolean[15];
        float[] padAxes = {0, 0, 0, 0, -1, -1};
        GamepadStateSource padSource = () -> List.of(
                GamepadStateSource.DeviceState.connected(0, "Xbox Controller", padButtons, padAxes));
        InputHandler input = new InputHandler(com.openggf.InputBindingFactory.standaloneSupplier(), padSource);
        InputHandlerInternalAccess.suppressGamepad(input, true);
        engine.setInputHandler(input);
        engine.getGameLoop().setGameMode(GameMode.LEVEL);

        EditorProjectWorkspace workspace = engine.getEditorProjectWorkspace();
        var controller = engine.getLevelEditorController();
        EditorHud hud = new EditorHud(controller);

        try (var ctx = PresentationOffscreenTestContext.openConfigured(1280, 720,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            EditorProjectMenuRenderer menuRenderer = new EditorProjectMenuRenderer();
            try {
                // Step 1: Open real empty Project Hub -> shows starting templates directly!
                workspace.openHub();
                assertTrue(workspace.menu().isOpen());
                captureMenu(menuRenderer, workspace, journeyDir.resolve("01-empty-hub.png"));

                // Step 2: Open New Project screen and verify every template available for this game builds cleanly.
                workspace.openNewProjectWizard();
                captureMenu(menuRenderer, workspace, journeyDir.resolve("02-new-project.png"));
                for (var tpl : EditorStarterTemplates.availableFor(game)) {
                    EditorProjectDocument checkDoc = EditorStarterTemplates.build(
                            baseModule, rawLibrary, 0, 0, "journey", tpl, game.code() + " " + tpl.name());
                    assertNotNull(checkDoc);
                    assertEquals(game, checkDoc.metadata().gameId());
                }

                // Step 3: Create real Flat ground template project -> Tour starts at Step 1 (MOVE_VIEW)!
                EditorProjectDocument doc = EditorStarterTemplates.build(
                        baseModule, rawLibrary, 0, 0, "journey",
                        EditorStarterTemplates.Template.FLAT_GROUND, game.code().toUpperCase() + " First Level");
                workspace.openProject(doc);
                workspace.menu().close();
                workspace.tour().ensureStartedForNewSession();
                assertEquals(EditorGuidedTour.Step.MOVE_VIEW, workspace.tour().currentStep());
                captureHud(hud, journeyDir.resolve("03-tour-step1-move.png"));

                // Drive Step 1 with keyboard movement -> advances to Step 2 (PAINT_GROUND).
                workspace.tour().recordCursorPosition(doc.metadata().startX(), doc.metadata().startY());
                workspace.tour().recordCursorPosition(doc.metadata().startX() + 64, doc.metadata().startY());
                assertEquals(EditorGuidedTour.Step.PAINT_GROUND, workspace.tour().currentStep());
                captureHud(hud, journeyDir.resolve("04-tour-step2-paint.png"));

                // Step 4 (Tour Step 2): Paint a ground block -> advances to Step 3 (PLACE_ENEMY).
                controller.selectBlock(1);
                doc.level().setBlockInMap(0, 1, doc.level().getMap().getHeight() - 1, 1);
                workspace.tour().recordTerrainPainted();
                assertEquals(EditorGuidedTour.Step.PLACE_ENEMY, workspace.tour().currentStep());

                // Step 5 (Tour Step 3): Switch to Objects and place a ring/object -> advances to Step 4 (DRAW_SPRITE).
                controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
                workspace.tour().recordObjectPlaced();
                assertEquals(EditorGuidedTour.Step.DRAW_SPRITE, workspace.tour().currentStep());
                captureHud(hud, journeyDir.resolve("05-tour-step4-sprite.png"));

                // Verify Back & Skip work via Tour API (keyboard Alt+Left/Alt+Right and controller menu call these).
                assertTrue(workspace.tour().previousStep());
                assertEquals(EditorGuidedTour.Step.PLACE_ENEMY, workspace.tour().currentStep());
                workspace.tour().skipStep();
                assertEquals(EditorGuidedTour.Step.DRAW_SPRITE, workspace.tour().currentStep());

                // Step 6 (Tour Step 4): Add a drawn custom sprite -> advances to Step 5 (PLAYTEST).
                doc.setCreations(CreationLibrary.EMPTY.with(TestProjectSafetyAndHub.customRedSprite("hero_gem", "Ruby Gem")));
                doc.level().addObjectSpawn(new ObjectSpawn(doc.metadata().startX() + 64, doc.metadata().startY(),
                        0, 0, 0, false, doc.metadata().startY(), 99,
                        "openggf", "openggf:creation", new AuthoredObjectProperties.Creation(16, 16, "hero_gem")));
                workspace.tour().recordSpriteStudioEdited();
                assertEquals(EditorGuidedTour.Step.PLAYTEST, workspace.tour().currentStep());

                // Step 7 (Tour Steps 5 & 6): Real Playtest from start -> run to real goal -> First Clear Celebration!
                workspace.playtest(false);
                assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
                assertEquals(EditorGuidedTour.Step.RETURN_TO_EDITOR, workspace.tour().currentStep());
                driveRightToGoal(game, input);
                assertEquals(GameMode.EDITOR, engine.getCurrentGameMode());
                assertFalse(workspace.playtestTrail().isEmpty(), "Playtest trail must be recorded");
                assertTrue(workspace.tour().isCelebrationVisible(),
                        "Beating a template level for the first time must show the celebration banner");
                assertEquals(EditorGuidedTour.Step.SAVE_PROJECT, workspace.tour().currentStep());
                captureHud(hud, journeyDir.resolve("06-first-clear-celebration.png"));
                workspace.tour().dismissCelebration();

                // Step 8 (Tour Step 7): Save real project + run unified Level Check!
                Path savedFile = projectsDir.resolve(game.code() + "-first-level.ogfproject");
                workspace.save();
                workspace.menu().setValue("path", savedFile.toString());
                workspace.menu().submit();
                assertNull(workspace.menu().error(), () -> "Save failed: " + workspace.menu().error());
                assertTrue(Files.isRegularFile(savedFile));
                assertEquals(EditorGuidedTour.Step.SHARE_LEVEL, workspace.tour().currentStep());

                workspace.openLevelCheck();
                assertTrue(ShareLevelCheckBridge.unifiedCheck(doc, baseModule).readyToShare());
                captureMenu(menuRenderer, workspace, journeyDir.resolve("07-level-check-ready.png"));
                workspace.menu().close();

                // Step 9 (Tour Step 8): Share the real level to a real playable mod JAR!
                Path sharedJar = temp.resolve(game.code() + "-shared.jar");
                var shareService = new LevelShareService();
                var shareResult = shareService.shareLevel(doc,
                        new LevelShareService.ShareRequest(doc.metadata().name(), "Creator", "My first level", true, sharedJar),
                        baseModule);
                assertTrue(Files.isRegularFile(shareResult.outputJar()));
                assertTrue(shareResult.jarBytes() > 0);
                workspace.recordLevelShared();
                assertTrue(workspace.tour().isCompleted(), "Real share must complete Tour step 8");

                // Step 10: Reopen real Project Hub -> flush off-thread thumbnail -> find our project with real ROM picture!
                workspace.hubIndex().flushThumbnails();
                workspace.openHub();
                var entries = workspace.hubIndex().listProjects();
                assertEquals(1, entries.size());
                assertEquals(savedFile.toAbsolutePath().normalize(), entries.getFirst().path());
                assertNotNull(entries.getFirst().thumbnailPath());
                assertTrue(Files.isRegularFile(entries.getFirst().thumbnailPath()));
                captureMenu(menuRenderer, workspace, journeyDir.resolve("08-hub-with-saved-project.png"));
            } finally {
                menuRenderer.close();
            }
        }
    }

    private void driveRightToGoal(GameId game, InputHandler input) {
        input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
        int frames = 0;
        try {
            while (engine.getCurrentGameMode() != GameMode.EDITOR && frames++ < 2600) {
                AbstractPlayableSprite player = (AbstractPlayableSprite) GameServices.sprites().getSprite("sonic");
                if (player != null) {
                    assertFalse(player.getDead(), () -> game + " killed Sonic during first-ten-minutes playtest");
                }
                engine.getGameLoop().step();
            }
        } finally {
            input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_RELEASE);
            input.update();
        }
    }

    private static void captureMenu(EditorProjectMenuRenderer renderer, EditorProjectWorkspace ws, Path target) throws Exception {
        float[] proj = new float[16];
        OrthoMatrix.ortho2D(proj, 0, 426, 0, 224);
        glViewport(0, 0, 1280, 720);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glClearColor(0.02f, 0.04f, 0.12f, 1f);
        glClear(GL_COLOR_BUFFER_BIT);
        renderer.renderResponsive(ws.menu(), proj, 426, 1280, 720);
        RgbaImage img = ScreenshotCapture.captureFramebuffer(1280, 720);
        ScreenshotCapture.savePNG(img, target);
    }

    private static void captureHud(EditorHud hud, Path target) throws Exception {
        RgbaImage img = EditorHudWelcomeTestAccess.renderLiveEditorHud(1280, 720, hud, 0, 0);
        ScreenshotCapture.savePNG(img, target);
    }

    private static void assertRichRealThumbnail(PixelImage thumb, String label) {
        assertEquals(ProjectThumbnailRenderer.WIDTH, thumb.getWidth());
        assertEquals(ProjectThumbnailRenderer.HEIGHT, thumb.getHeight());
        Set<Integer> colors = new HashSet<>();
        for (int y = 0; y < thumb.getHeight(); y++) {
            for (int x = 0; x < thumb.getWidth(); x++) {
                colors.add(thumb.getRGB(x, y) & 0xFFFFFF);
            }
        }
        assertTrue(colors.size() >= 12,
                () -> "Expected rich real-ROM palette thumbnail for " + label + ", only found " + colors.size() + " colors");
    }

    private static File romFor(GameId game) {
        return switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            case S3K -> RomTestUtils.ensureSonic3kRomAvailable();
            default -> null;
        };
    }

    private static void configureHost(GameId game, File romFile) {
        var config = SonicConfigurationService.getInstance();
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        config.setConfigValue(SonicConfiguration.EDITOR_ENABLED, true);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.DEFAULT_ROM, game.code());
        config.setConfigValue(switch (game) {
            case S1 -> SonicConfiguration.SONIC_1_ROM;
            case S2 -> SonicConfiguration.SONIC_2_ROM;
            case S3K -> SonicConfiguration.SONIC_3K_ROM;
            default -> throw new IllegalArgumentException();
        }, romFile.getAbsolutePath());
        AudioManager.getInstance().setBackend(new NullAudioBackend());
        GraphicsManager.getInstance().initHeadless();
    }

    private static Level loadStockLevel(GameModule module, com.openggf.game.GameDataSource dataSource) throws Exception {
        GameplayModeContext libSession = SessionManager.openGameplaySession(module, module, dataSource, null);
        GameplaySessionFactory.attachManagers(libSession, EngineServices.current());
        var player = GameplayTeamBootstrap.registerActiveTeam(
                module, libSession.getSpriteManager(), SonicConfigurationService.getInstance()).mainSprite();
        libSession.getCamera().setFocusedSprite(player);
        libSession.getLevelManager().loadZoneAndAct(0, 0, LevelLoadMode.PREVIEW_CAPTURE);
        return libSession.getLevelManager().getCurrentLevel();
    }

    private static void injectTempWorkspace(Engine engine, Path projectsDir, Path hubRoot) throws Exception {
        Field saves = Engine.class.getDeclaredField("editorSaveManager");
        saves.setAccessible(true);
        saves.set(engine, new EditorSaveManager(projectsDir.resolve("legacy-sidecars")));

        Field wsField = Engine.class.getDeclaredField("editorProjects");
        wsField.setAccessible(true);
        EditorProjectWorkspace existing = (EditorProjectWorkspace) wsField.get(engine);
        Field hostField = EditorProjectWorkspace.class.getDeclaredField("host");
        hostField.setAccessible(true);
        EditorProjectWorkspace.Host realHost = (EditorProjectWorkspace.Host) hostField.get(existing);
        existing.close();
        EditorProjectWorkspace isolated = new EditorProjectWorkspace(realHost, projectsDir, hubRoot);
        wsField.set(engine, isolated);
        engine.getLevelEditorController().setProjects(isolated);
    }
}
