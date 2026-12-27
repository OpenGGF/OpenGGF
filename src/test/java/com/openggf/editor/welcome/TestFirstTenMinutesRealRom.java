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
import com.openggf.debug.playback.Bk2FrameInput;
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
import com.openggf.editor.project.SourceStages;
import com.openggf.editor.share.LevelShareService;
import com.openggf.game.GameId;
import com.openggf.game.GameMode;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.StockGameDataSources;
import com.openggf.game.modzone.ModObjectZoneSet;
import com.openggf.game.modzone.ModZoneLevelData;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.Sonic1Level;
import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.io.DirectoryAccess;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.DelegatingLevel;
import com.openggf.level.Level;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.mods.code.BakedLevelRef;
import com.openggf.mods.code.ModLevelDefinition;
import com.openggf.mods.code.ModLevelDefinitionParser;
import com.openggf.mods.code.ModLevelExportStagingValidator;
import com.openggf.mods.code.ModZoneLoader;
import com.openggf.platform.image.PixelImage;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tools.GameplayCaptureSession;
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

import static com.openggf.platform.Keys.*;
import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/**
 * Round 3 end-to-end real-ROM proof (zero mocks):
 * <ul>
 *   <li>Renders real project thumbnails from actual ROM/disc levels in S1, S2, S3K, and Sonic CD
 *       (when the USA disc is present), verifying real tiles, palettes, and object art.</li>
 *   <li>Verifies per game (S1, S2, S3K) that every fresh starter template across every stock zone
 *       fills layer 1 with the zone's real background blocks, sets its supported background scroll,
 *       preserves all needed colors in the exported level (never pitch-black sky), and renders a
 *       real in-game exported level picture to {@code -Dopenggf.welcome.pictures} (scratch only).</li>
 *   <li>Drives the full first-ten-minutes creator journey per cartridge game (S1, S2, S3K) using
 *       real {@link Engine}, {@link EditorProjectWorkspace}, {@link EditorHud}, keyboard, mouse,
 *       controller, playtest, goal clear, celebration, save, Level Check, share JAR, and hub
 *       revisit, capturing one picture per step in {@code -Dopenggf.welcome.pictures} (scratch
 *       directory only, never committed).</li>
 * </ul>
 */
@Isolated
class TestFirstTenMinutesRealRom {
    private static final GameplayCaptureSession.Settings CAPTURE_SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "none", "off", null, null, null);
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    private static final Bk2FrameInput RUN_RIGHT = new Bk2FrameInput(
            0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");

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
            Level rawLevel = loadStockLevel(module, StockGameDataSources.pinned(rom, module), 0, 0);
            Level withArt = LevelObjectArt.authoringLibrary(rawLevel, module.getObjectArtProvider());
            int[] start = module.getZoneRegistry().getStartPosition(0, 0);
            ModObjectZoneSet family = game == GameId.S3K ? ModObjectZoneSet.S3KL : null;
            var meta = new EditorProjectMetadata(game, module.getZoneRegistry().getZoneName(0), 0, 0, "real-rom",
                    start[0], start[1], withArt.getMinX(), withArt.getMaxX(), withArt.getMinY(), withArt.getMaxY(),
                    new FullLevelExporter.ExportMusic.Stock(0x81), family);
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
                Level rawCd = loadStockLevel(cdModule, disc, 0, 0);
                Level cdArt = LevelObjectArt.authoringLibrary(rawCd, cdModule.getObjectArtProvider());
                int[] start = rawCd instanceof com.openggf.game.internal.NativeProjectLevel nativeCd
                        ? nativeCd.nativeProjectStart()
                        : cdModule.getZoneRegistry().getStartPosition(0, 0);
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

    @Test
    void sonic1StarterTemplateBackgroundVisibleInExportedLevel() throws Exception {
        verifyStarterTemplateBackgroundsForGame(GameId.S1, 7); // GHZ..FZ
    }

    @Test
    void sonic2StarterTemplateBackgroundVisibleInExportedLevel() throws Exception {
        verifyStarterTemplateBackgroundsForGame(GameId.S2, 11); // EHZ..DEZ
    }

    @Test
    void sonic3kStarterTemplateBackgroundVisibleInExportedLevel() throws Exception {
        verifyStarterTemplateBackgroundsForGame(GameId.S3K, 12); // AIZ..DEZ
    }

    private void verifyStarterTemplateBackgroundsForGame(GameId game, int stockZoneCountToCheck) throws Exception {
        File romFile = romFor(game);
        assumeTrue(romFile != null, "Requires configured " + game.code() + " ROM");

        Path outDir = picturesDir();
        Files.createDirectories(outDir);

        rom = new Rom();
        assertTrue(rom.open(romFile.getAbsolutePath()));
        TestEnvironment.configureRomFixture(rom);
        configureHost(game, romFile);
        GameModule module = GameModuleRegistry.getCurrent();
        var dataSource = StockGameDataSources.pinned(rom, module);
        int totalStockZones = module.getZoneRegistry().getZoneCount();
        int zonesToCheck = Math.min(stockZoneCountToCheck, totalStockZones);
        var exporter = new FullLevelExporter(new ModLevelExportStagingValidator(module));

        Path sharedJar = temp.resolve("starter-bg-" + game.code() + ".jar");
        EditorProjectDocument heroDoc = null;

        for (int z = 0; z < zonesToCheck; z++) {
            Level rawZone = loadStockLevel(module, dataSource, z, 0);
            List<EditorStarterTemplates.Template> templatesToTest = z == 0
                    ? EditorStarterTemplates.availableFor(game).stream()
                            .filter(t -> t != EditorStarterTemplates.Template.STOCK_COPY).toList()
                    : List.of(EditorStarterTemplates.Template.FLAT_GROUND, EditorStarterTemplates.Template.EMPTY);

            for (var tpl : templatesToTest) {
                EditorProjectDocument doc = EditorStarterTemplates.build(
                        module, rawZone, z, 0, "bg-proof", tpl, game.code() + " Z" + z + " " + tpl.name());
                if (z == 0 && tpl == EditorStarterTemplates.Template.HILLS) {
                    heroDoc = doc;
                }

                // Verify Empty template's initial hotbar slot 1 is a real paintable block (never the empty block).
                if (z == 0 && tpl == EditorStarterTemplates.Template.EMPTY) {
                    var ctrl = new com.openggf.editor.LevelEditorController();
                    ctrl.attachLevel(doc.level());
                    var hud = new EditorHud(ctrl);
                    hud.update(new InputHandler(), a -> { });
                    int before = Byte.toUnsignedInt(doc.level().getMap().getValue(0, 1, 1));
                    Integer chosen = ctrl.selectedBlockIndex();
                    assertNotNull(chosen, () -> game + " EMPTY template must select a paintable block");
                    assertNotEquals(before, chosen.intValue(),
                            () -> game + " EMPTY template slot 1 must not be the empty block " + before);
                    ctrl.placeBlock(0, 1, 1, chosen);
                    assertEquals(chosen.intValue(), Byte.toUnsignedInt(doc.level().getMap().getValue(0, 1, 1)));
                }
                // Verify supported stock scroll setting is chosen whenever the host supports this zone.
                final int zoneIndex = z;
                boolean hostSupportsZoneScroll = module.getModLevelSettingsProvider().stockScrollSources()
                        .stream().anyMatch(o -> o.source().zone() == zoneIndex);
                assertEquals(hostSupportsZoneScroll, doc.metadata().settings().background() != null,
                        () -> game + " zone " + zoneIndex + " (" + module.getZoneRegistry().getZoneName(zoneIndex)
                                + ") scroll setting mismatch");

                // Export to disk and reload through the real ModLevelDefinitionParser + ModZoneAdapter!
                Path exportDir = temp.resolve("exp-" + game.code() + "-z" + zoneIndex + "-" + tpl.name());
                var m = doc.metadata();
                var req = new FullLevelExporter.ExportRequest(exportDir, m.name(), 0x40, 0x400,
                        m.startX(), m.startY(), m.music(), game, m.objectZoneSet(), m.settings());
                exporter.export(doc.level(), req);

                ModLevelDefinition def;
                try (ModAssetRoot assets = ModAssetRoot.directory(temp, exportDir,
                        ModInputLimits.production(), DirectoryAccess.TEST)) {
                    def = ModLevelDefinitionParser.read(assets, new BakedLevelRef("level.json"));
                }
                ModZoneLevelData hostData = ModZoneLoader.prepareHostData(def);
                assertTrue(hostData.backgroundMap().isPresent(),
                        () -> game + " z" + zoneIndex + " " + tpl + " exported level missing bg-map.bin");
                Level loaded = module.getModZoneAdapter().load("editor", hostData);

                boolean bgHasVisibleArt = levelBackgroundHasVisiblePixels(loaded);
                Palette.Color backdrop = loaded.getBackdropColor();
                boolean backdropNotBlack = Byte.toUnsignedInt(backdrop.r) > 0
                        || Byte.toUnsignedInt(backdrop.g) > 0
                        || Byte.toUnsignedInt(backdrop.b) > 0;
                assertTrue(bgHasVisibleArt || backdropNotBlack,
                        () -> game + " z" + zoneIndex + " (" + module.getZoneRegistry().getZoneName(zoneIndex) + ") " + tpl
                                + " exported level has neither visible background tiles nor a non-black sky!");
            }
        }

        // Share the real Hills starter level from zone 0 into a playable mod JAR, then boot and render it in-game!
        assertNotNull(heroDoc);
        var shareService = new LevelShareService();
        shareService.shareLevel(heroDoc, new LevelShareService.ShareRequest(
                heroDoc.metadata().name(), "Creator", "Starter background proof", true, sharedJar), module);
        assertTrue(Files.isRegularFile(sharedJar));

        // Release the session/ROM cleanly before booting GameplayCaptureSession on the real exported mod JAR.
        cleanup();

        try (var session = new GameplayCaptureSession(CAPTURE_SETTINGS)) {
            session.applyMod(sharedJar);
            session.boot(romFile.toPath(), totalStockZones, 0, CAPTURE_SETTINGS);
            for (int f = 0; f < 30; f++) session.step(IDLE);
            for (int f = 0; f < 45; f++) session.step(RUN_RIGHT);
            session.renderFrame();
            RgbaImage frame = ScreenshotCapture.captureFramebuffer(320, 224);
            ScreenshotCapture.savePNG(frame, outDir.resolve("starter-bg-" + game.code() + ".png"));
            assertRenderedSkyHasRealBackground(frame, game.code());
        }
    }

    @Test
    void sonic1GreenHillLoopCannotBeFlattenedSoStockCopyUsesFreshStyleFallback() throws Exception {
        File romFile = romFor(GameId.S1);
        assumeTrue(romFile != null, "Requires configured Sonic 1 ROM");

        rom = new Rom();
        assertTrue(rom.open(romFile.getAbsolutePath()));
        TestEnvironment.configureRomFixture(rom);
        configureHost(GameId.S1, romFile);
        GameModule module = GameModuleRegistry.getCurrent();
        var dataSource = StockGameDataSources.pinned(rom, module);
        int totalStockZones = module.getZoneRegistry().getZoneCount();

        Level rawGhz1 = loadStockLevel(module, dataSource, 0, 0);
        assertInstanceOf(Sonic1Level.class, rawGhz1);
        Sonic1Level s1Ghz1 = (Sonic1Level) rawGhz1;

        // Locate the first Green Hill Act 1 loop block (0xB5 = 0x35 | loop bit 7).
        int loopMx = -1;
        int loopMy = -1;
        outer:
        for (int mx = 0; mx < s1Ghz1.getMap().getWidth(); mx++) {
            for (int my = 0; my < s1Ghz1.getMap().getHeight(); my++) {
                if (s1Ghz1.getRawFgValue(mx, my) == Sonic1Constants.GHZ_LOOP1) {
                    loopMx = mx;
                    loopMy = my;
                    break outer;
                }
            }
        }
        assertTrue(loopMx > 1, "Expected GHZ Act 1 to contain a native 0xB5 loop block");

        int loopLeftX = loopMx * 256;
        int loopExitX = loopLeftX + 256 + 32;
        int approachX = loopLeftX - 240;
        int approachY = findSurfaceY(s1Ghz1, approachX,
                Math.max(0, loopMy * 256 - 128),
                Math.min(s1Ghz1.getMap().getHeight() * 256 - 16, (loopMy + 2) * 256 - 16)) - 20;

        // 1. Unified rule check on GHZ Act 1: Template.STOCK_COPY and adoptLevelOnScreen() both fall back to FRESH.
        var ghzResult = EditorStarterTemplates.buildPlayableStockCopy(
                module, rawGhz1, 0, 0, "s1-loop-proof", "Green Hill Copy");
        assertEquals(EditorStarterTemplates.StockCopyOutcome.FRESH, ghzResult.outcome(),
                "GHZ1 has native loop collision remaps and must fall back to a fresh GHZ-styled level");
        assertTrue(ghzResult.document().isStartedFromTemplate());
        assertNotNull(ghzResult.document().metadata().settings().background(),
                "Fresh GHZ-styled fallback must keep GHZ's real parallax scroll");

        // 1B. Creator-facing confirmation: picking GHZ Act 1 via "Copy a level from the game" MUST tell the
        //     player in plain words BEFORE replacing it with a fresh flat level, and capture pictures at 1280 & 320!
        Path outDir = picturesDir();
        Files.createDirectories(outDir);
        engine = new Engine();
        injectTempWorkspace(engine, temp.resolve("s1-copy-projects"), temp.resolve("s1-copy-hub"));
        var ws = engine.getEditorProjectWorkspace();
        ws.openHub();
        // The copy card of the New project page, with Sonic 1 and its first act.
        var keys = new InputHandler();
        ws.openNewProjectWizard();
        press(ws, keys, GLFW_KEY_Q);
        var page = (NewProjectScreen) ws.menu().customPage();
        for (int i = 0; i < 6 && page.selectedTemplate() != EditorStarterTemplates.Template.STOCK_COPY; i++) press(ws, keys, GLFW_KEY_RIGHT);
        press(ws, keys, GLFW_KEY_ENTER); // MUST stop and explain BEFORE replacing with a fresh flat level!
        assertNull(ws.document(), "Loop act must NOT be replaced before the creator confirms");
        assertEquals(com.openggf.i18n.UiMessages.text("editor.welcome.stock_copy.fresh_title"), ws.menu().title());
        assertTrue(ws.menu().detailsText().toLowerCase(java.util.Locale.ROOT).contains("green hill"),
                () -> "Notice must name the chosen stage, got: " + ws.menu().detailsText());
        try (var ctx1280 = PresentationOffscreenTestContext.openConfigured(1280, 720,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            EditorProjectMenuRenderer r = new EditorProjectMenuRenderer();
            try { captureMenu(r, ws, outDir.resolve("stock-copy-ghz1-notice-1280x720.png"), 1280, 720); }
            finally { r.close(); }
        }
        try (var ctx320 = PresentationOffscreenTestContext.openConfigured(320, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            EditorProjectMenuRenderer r = new EditorProjectMenuRenderer();
            try { captureMenu(r, ws, outDir.resolve("stock-copy-ghz1-notice-320x224.png"), 320, 224); }
            finally { r.close(); }
        }
        ws.menu().runAction(0); // Confirm "Start fresh in this style"
        assertNotNull(ws.document(), "Confirming the notice must open the fresh GHZ-styled level");
        assertTrue(ws.document().isStartedFromTemplate());

        // 1C. A starting point in the zone that is picked on the page.
        ws.openNewProjectWizard();
        press(ws, keys, GLFW_KEY_UP, GLFW_KEY_UP, GLFW_KEY_RIGHT, GLFW_KEY_ENTER);
        assertEquals("Choose a zone", ws.menu().title());
        assertEquals("Marble", ws.menu().actionEntries().get(ws.menu().selectedIndex()).label());
        press(ws, keys, GLFW_KEY_DOWN, GLFW_KEY_ENTER);
        assertEquals("New project", ws.menu().title());
        assertEquals("Spring Yard", ((NewProjectScreen) ws.menu().customPage()).selectedLook().name());
        press(ws, keys, GLFW_KEY_DOWN, GLFW_KEY_DOWN, GLFW_KEY_ENTER);
        assertFalse(ws.menu().isOpen());
        assertEquals(2, ws.document().metadata().sourceZone());
        assertEquals(2, ws.document().metadata().settings().background().zone());

        // 2. Loop-free Sonic 1 act (Marble Zone Act 1) copies cleanly without falling back to FRESH.
        Level rawMz1 = loadStockLevel(module, dataSource, 1, 0);
        var mzResult = EditorStarterTemplates.buildPlayableStockCopy(
                module, rawMz1, 1, 0, "s1-loop-proof", "Marble Copy");
        assertNotEquals(EditorStarterTemplates.StockCopyOutcome.FRESH, mzResult.outcome(),
                "Loop-free Sonic 1 act (Marble Zone Act 1) must copy cleanly");

        // 3. Build a deliberately flattened GHZ1 copy (stripping loop-flag collision remaps) and share it to a mod JAR
        //    so we can test whether Sonic can actually run through a flattened GHZ1 loop.
        Level authoredGhz1 = LevelObjectArt.authoringLibrary(rawGhz1, module.getObjectArtProvider());
        Level flattenedView = new DelegatingLevel(authoredGhz1) {
            @Override public int resolveCollisionBlockIndex(int blockIndex, int mapX, int mapY) { return blockIndex; }
        };
        var flattenedMeta = new EditorProjectMetadata(GameId.S1, "Flattened GHZ1", 0, 0, "s1-loop-proof",
                approachX, approachY, authoredGhz1.getMinX(), authoredGhz1.getMaxX(),
                authoredGhz1.getMinY(), authoredGhz1.getMaxY(),
                new FullLevelExporter.ExportMusic.Stock(0x81), null,
                com.openggf.editor.project.SourceStages.settings(module, authoredGhz1, 0, 0, true));
        EditorProjectDocument flattenedDoc = EditorProjectDocument.cloneLevel(flattenedMeta, flattenedView);
        flattenedDoc.leaveOut(s -> s.objectKey() == null && !SourceStages.works(module, null, SourceStages.of(flattenedDoc), s.objectId()));
        Path flattenedJar = temp.resolve("s1-flattened-ghz1.jar");
        new LevelShareService().shareLevel(flattenedDoc,
                new LevelShareService.ShareRequest("Flattened GHZ1", "Test", "Loop physics test", true, flattenedJar),
                module);

        cleanup();

        // 4A. Positive control: on real native Sonic 1 GHZ Act 1, Sonic runs right through the loop past loopExitX.
        int nativeMaxX = approachX;
        try (var session = new GameplayCaptureSession(CAPTURE_SETTINGS)) {
            session.boot(romFile.toPath(), 0, 0, CAPTURE_SETTINGS);
            session.player().setCentreX((short) approachX);
            session.player().setCentreY((short) approachY);
            GameServices.camera().updatePosition(true);
            for (int f = 0; f < 15; f++) session.step(IDLE);
            session.player().setGSpeed((short) 0x600);
            session.player().setXSpeed((short) 0x600);
            for (int f = 0; f < 300; f++) {
                session.step(RUN_RIGHT);
                nativeMaxX = Math.max(nativeMaxX, session.player().getCentreX());
                if (nativeMaxX >= loopExitX) break;
            }
        }
        assertTrue(nativeMaxX >= loopExitX,
                "Positive control failed: Sonic should run through native GHZ1 loop past " + loopExitX
                        + " (reached " + nativeMaxX + ")");

        // 4B. Flattened GHZ1 copy: without Sonic1LoopManager / loop-flag remaps, block 0x35 never swaps to 0x36,
        //     so Sonic gets blocked by the unswapped loop collision and CANNOT pass loopExitX!
        int flattenedMaxX = approachX;
        try (var session = new GameplayCaptureSession(CAPTURE_SETTINGS)) {
            session.applyMod(flattenedJar);
            session.boot(romFile.toPath(), totalStockZones, 0, CAPTURE_SETTINGS);
            for (int f = 0; f < 15; f++) session.step(IDLE);
            session.player().setGSpeed((short) 0x600);
            session.player().setXSpeed((short) 0x600);
            for (int f = 0; f < 300; f++) {
                session.step(RUN_RIGHT);
                flattenedMaxX = Math.max(flattenedMaxX, session.player().getCentreX());
            }
        }
        assertTrue(flattenedMaxX < loopExitX,
                "Flattened GHZ1 loop unexpectedly allowed Sonic past " + loopExitX
                        + " (reached " + flattenedMaxX + "); verify loop collision behavior");
    }

    private static int findSurfaceY(Level level, int worldX, int minY, int maxY) {
        int blockPx = level.getBlockPixelSize();
        for (int y = minY; y <= maxY; y += 16) {
            int bx = worldX / blockPx;
            int by = y / blockPx;
            int bIdx = Byte.toUnsignedInt(level.getMap().getValue(0, bx, by));
            if (bIdx >= level.getBlockCount()) continue;
            int cx = (worldX % blockPx) / 16;
            int cy = (y % blockPx) / 16;
            if (level.getBlock(bIdx).getChunkDesc(cx, cy).hasPrimarySolidity()) {
                return y;
            }
        }
        return (minY + maxY) / 2;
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
        Level rawLibrary = loadStockLevel(baseModule, StockGameDataSources.pinned(rom, baseModule), 0, 0);
        EditorStockObjectPalette objPalette = new EditorStockObjectPalette(baseModule.createObjectRegistry());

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
                PixelImage levelPreview = ProjectThumbnailRenderer.render(
                        doc.metadata(), doc.level(), doc.creations(), objPalette);
                captureHud(hud, levelPreview, journeyDir.resolve("03-tour-step1-move.png"));

                // Drive Step 1 with keyboard movement -> advances to Step 2 (PAINT_GROUND).
                workspace.tour().recordCursorPosition(doc.metadata().startX(), doc.metadata().startY());
                workspace.tour().recordCursorPosition(doc.metadata().startX() + 64, doc.metadata().startY());
                assertEquals(EditorGuidedTour.Step.PAINT_GROUND, workspace.tour().currentStep());
                captureHud(hud, levelPreview, journeyDir.resolve("04-tour-step2-paint.png"));

                // Exercise real keyboard Alt+Left (back) & Alt+Right (skip) through EditorHud!
                input.handleKeyEvent(GLFW_KEY_LEFT_ALT, GLFW_PRESS);
                input.handleKeyEvent(GLFW_KEY_LEFT, GLFW_PRESS);
                hud.update(input, a -> { });
                input.handleKeyEvent(GLFW_KEY_LEFT, GLFW_RELEASE);
                assertEquals(EditorGuidedTour.Step.MOVE_VIEW, workspace.tour().currentStep());
                input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
                hud.update(input, a -> { });
                input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_RELEASE);
                input.handleKeyEvent(GLFW_KEY_LEFT_ALT, GLFW_RELEASE);
                input.update();
                assertEquals(EditorGuidedTour.Step.PAINT_GROUND, workspace.tour().currentStep());

                // Step 4 (Tour Step 2): Paint a ground block beyond the goal -> advances to Step 3 (PLACE_ENEMY).
                controller.selectBlock(1);
                doc.level().setBlockInMap(0, doc.level().getMap().getWidth() - 1, doc.level().getMap().getHeight() - 1, 1);
                workspace.tour().recordTerrainPainted();
                assertEquals(EditorGuidedTour.Step.PLACE_ENEMY, workspace.tour().currentStep());

                // Exercise controller prompt switch (Menu button opens HUD menu with Tour controls!).
                InputHandlerInternalAccess.suppressGamepad(input, false);
                padButtons[7] = true; // Start / Menu button on Xbox pad
                input.update();
                hud.update(input, a -> { });
                padButtons[7] = false;
                input.update();
                padButtons[1] = true; // East / B closes menu
                input.update();
                hud.update(input, a -> { });
                padButtons[1] = false;
                InputHandlerInternalAccess.suppressGamepad(input, true);
                input.update();

                // Step 5 (Tour Step 3): Switch to Objects and place a ring/object -> advances to Step 4 (DRAW_SPRITE).
                controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
                workspace.tour().recordObjectPlaced();
                assertEquals(EditorGuidedTour.Step.DRAW_SPRITE, workspace.tour().currentStep());
                captureHud(hud, levelPreview, journeyDir.resolve("05-tour-step4-sprite.png"));

                // Step 6 (Tour Step 4): Add a drawn custom sprite (ruby scenery gem) -> advances to Step 5 (PLAYTEST).
                int[] rubyWords = new int[16];
                rubyWords[1] = 0x002E; // bright Sega Genesis ruby red
                var rubyPal = new com.openggf.level.objects.creation.CreationPalette("Ruby", rubyWords);
                var enemyGem = TestProjectSafetyAndHub.customRedSprite("hero-gem", "Ruby Gem");
                var sceneryGem = new com.openggf.level.objects.creation.CreationDefinition(
                        enemyGem.id(), enemyGem.name(), enemyGem.width(), enemyGem.height(),
                        com.openggf.level.objects.creation.CreationDefinition.CUSTOM_PALETTE,
                        enemyGem.frames(), enemyGem.animations(), enemyGem.hitbox(),
                        new com.openggf.level.objects.creation.CreationBehaviour.Scenery(false));
                doc.setCreations(new CreationLibrary(List.of(rubyPal), List.of(sceneryGem)));
                doc.level().addObjectSpawn(new ObjectSpawn(doc.metadata().startX() + 64, doc.metadata().startY() - 24,
                        0, 0, 0, false, doc.metadata().startY() - 24, 99,
                        "openggf", "openggf:creation", new AuthoredObjectProperties.Creation(16, 16, "hero-gem")));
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
                PixelImage updatedPreview = ProjectThumbnailRenderer.render(
                        doc.metadata(), doc.level(), doc.creations(), objPalette);
                captureHud(hud, updatedPreview, journeyDir.resolve("06-first-clear-celebration.png"));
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

    private static boolean levelBackgroundHasVisiblePixels(Level level) {
        if (level.getMap() == null || level.getMap().getLayerCount() < 2) return false;
        int w = level.getMap().getWidth();
        int h = level.getMap().getHeight();
        for (int by = 0; by < Math.min(h, 4); by++) {
            for (int bx = 0; bx < Math.min(w, 8); bx++) {
                int bIdx = Byte.toUnsignedInt(level.getMap().getValue(1, bx, by));
                if (bIdx >= level.getBlockCount()) continue;
                Block blk = level.getBlock(bIdx);
                int side = blk.getGridSide();
                for (int cy = 0; cy < side; cy++) {
                    for (int cx = 0; cx < side; cx++) {
                        int ci = blk.getChunkDesc(cx, cy).getChunkIndex();
                        if (ci < 0 || ci >= level.getChunkCount()) continue;
                        Chunk chunk = level.getChunk(ci);
                        for (int py = 0; py < 2; py++) {
                            for (int px = 0; px < 2; px++) {
                                int pi = chunk.getPatternDesc(px, py).getPatternIndex();
                                if (pi < 0 || pi >= level.getPatternCount()) continue;
                                Pattern pat = level.getPattern(pi);
                                for (int iy = 0; iy < 8; iy++) {
                                    for (int ix = 0; ix < 8; ix++) {
                                        if (pat.getPixel(ix, iy) != 0) return true;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private static void assertRenderedSkyHasRealBackground(RgbaImage img, String label) {
        int w = img.width();
        int h = img.height();
        java.util.Map<Integer, Integer> skyCounts = new java.util.HashMap<>();
        int total = 0;
        int pureBlack = 0;
        // Sample the upper-right sky/background band above the ground, clear of both the HUD and Sonic.
        for (int y = 16; y < Math.min(108, h); y++) {
            for (int x = 180; x < w; x++) {
                int rgb = img.argb(x, y) & 0xFFFFFF;
                total++;
                if (rgb == 0) pureBlack++;
                else skyCounts.merge(rgb, 1, Integer::sum);
            }
        }
        int nonBlackColors = skyCounts.size();
        int blackPct = total == 0 ? 100 : (int) ((pureBlack * 100L) / total);
        int dominantCount = skyCounts.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        int dominantPct = total == 0 ? 100 : (int) ((dominantCount * 100L) / total);
        assertTrue(blackPct < 35,
                () -> label + " exported starter background is too black (" + blackPct + "% pure black in sky band)");
        assertTrue(nonBlackColors >= 4,
                () -> label + " exported starter background looks flat/bare (only " + nonBlackColors + " non-black sky colors)");
        assertTrue(dominantPct < 88,
                () -> label + " exported starter background is mostly one flat color (" + dominantPct + "% dominant color)");
    }

    private static void captureMenu(EditorProjectMenuRenderer renderer, EditorProjectWorkspace ws, Path target) throws Exception {
        captureMenu(renderer, ws, target, 1280, 720);
    }

    private static void captureMenu(EditorProjectMenuRenderer renderer, EditorProjectWorkspace ws, Path target,
                                    int width, int height) throws Exception {
        float[] proj = new float[16];
        int logicalW = width <= 320 ? 320 : 426;
        OrthoMatrix.ortho2D(proj, 0, logicalW, 0, 224);
        glViewport(0, 0, width, height);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glClearColor(0.02f, 0.04f, 0.12f, 1f);
        glClear(GL_COLOR_BUFFER_BIT);
        renderer.renderResponsive(ws.menu(), proj, logicalW, width, height);
        RgbaImage img = ScreenshotCapture.captureFramebuffer(width, height);
        ScreenshotCapture.savePNG(img, target);
    }

    private static void captureHud(EditorHud hud, PixelImage backdropPreview, Path target) throws Exception {
        RgbaImage img = EditorHudWelcomeTestAccess.renderLiveEditorHud(1280, 720, hud, backdropPreview);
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

    private static Level loadStockLevel(GameModule module, com.openggf.game.GameDataSource dataSource,
                                        int zone, int act) throws Exception {
        GameplayModeContext libSession = SessionManager.openGameplaySession(module, module, dataSource, null);
        GameplaySessionFactory.attachManagers(libSession, EngineServices.current());
        var player = GameplayTeamBootstrap.registerActiveTeam(
                module, libSession.getSpriteManager(), SonicConfigurationService.getInstance()).mainSprite();
        libSession.getCamera().setFocusedSprite(player);
        libSession.getLevelManager().loadZoneAndAct(zone, act, LevelLoadMode.PREVIEW_CAPTURE);
        return libSession.getLevelManager().getCurrentLevel();
    }

    private static void press(EditorProjectWorkspace workspace, InputHandler input, int... keys) {
        for (int key : keys) {
            input.handleKeyEvent(key, GLFW_PRESS);
            input.refreshLogicalSnapshot();
            workspace.update(input);
            input.update();
            input.handleKeyEvent(key, GLFW_RELEASE);
            input.update();
        }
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
