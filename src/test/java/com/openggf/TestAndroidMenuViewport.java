package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.control.TouchMenuPointer;
import com.openggf.data.RomManager;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameMode;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.MenuChrome;
import com.openggf.game.RomDetectionService;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.OwnedTitleEntry;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.platform.HostWindow;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Headless reproduction and regression coverage for GitHub #1147:
 * Android edge-to-edge main menu viewport scaling, wide layout, and safe-area centring,
 * plus in-game viewport checks across 1600x720, 1280x800, 1340x800, 2400x1080 and 3200x1440.
 */
@Isolated
class TestAndroidMenuViewport {
    private static final String OUT_DIR_PROP = "openggf.test.android.menu.outDir";

    @TempDir
    Path tempDir;

    @AfterEach
    void tearDown() {
        Engine.clearGlobalInstance();
        SessionManager.clear();
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
    }

    @Test
    void phone1600x720MainMenuFillsUsableHeightUsesWideLayoutAndCentersWithinInsets() throws Exception {
        int fbW = 1600;
        int fbH = 720;
        // Plausible 1600x720 Android landscape insets: left camera cutout + top/bottom/right gesture bars.
        // Available height is 720 - 96 - 34 = 590 (< 3 * 224 = 672), which collapsed integer scaling to 2x (640x448).
        HostWindow.Insets insets = new HostWindow.Insets(108, 96, 36, 34);

        try (var gl = PresentationOffscreenTestContext.openConfigured(
                fbW, fbH, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
            config.setConfigValue(SonicConfiguration.DISPLAY_SCALING, "INTEGER");
            config.resolveDisplayAspect();

            GraphicsManager gm = new GraphicsManager();
            gm.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
            EngineContext services = isolatedServices(config, gm);
            EngineServices.configure(services);
            Engine engine = new Engine(services);
            HostWindow window = edgeToEdgeWindow(fbW, fbH, insets);
            bindWindowAndMode(engine, window, fbW, fbH, GameMode.MASTER_TITLE_SCREEN);

            MasterTitleScreen titleScreen = new MasterTitleScreen(config);
            titleScreen.initialize();
            setField(engine, "masterTitleScreen", titleScreen);
            try {
                invokeReshape(engine, fbW, fbH);

                int vx = getIntField(engine, "viewportX");
                int vy = getIntField(engine, "viewportY");
                int vw = getIntField(engine, "viewportWidth");
                int vh = getIntField(engine, "viewportHeight");
                int projW = (int) getDoubleField(engine, "projectionWidth");

                // Render the full 1600x720 framebuffer (menu matte + scissored MasterTitleScreen).
                glViewport(0, 0, fbW, fbH);
                float[] matte = MenuChrome.INK;
                glClearColor(matte[0], matte[1], matte[2], 1f);
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                glViewport(vx, vy, vw, vh);
                glScissor(vx, vy, vw, vh);
                glEnable(GL_SCISSOR_TEST);
                glClear(GL_COLOR_BUFFER_BIT);
                glDisable(GL_SCISSOR_TEST);

                Method drawMasterTitle = Engine.class.getDeclaredMethod("drawMasterTitle");
                drawMasterTitle.setAccessible(true);
                drawMasterTitle.invoke(engine);
                gm.flushScreenSpace();
                glFinish();

                RgbaImage frame = ScreenshotCapture.captureFramebuffer(fbW, fbH);
                maybeSave("menu-1600x720.png", frame);

                int usableHeight = fbH - insets.top() - insets.bottom();
                assertEquals(usableHeight, vh,
                        "Main menu should fill the usable height on 1600x720 instead of dropping to 2x (" + vw + "x" + vh + ")");
                assertTrue(projW >= 400,
                        "Main menu on a wide 1600x720 phone should use the wide menu layout (was " + projW + ")");
                assertTrue(vx >= insets.left(), "Menu viewport must clear left cutout inset");
                assertTrue(vx + vw <= fbW - insets.right(), "Menu viewport must clear right gesture inset");
                assertTrue(vy >= insets.bottom(), "Menu viewport must clear bottom gesture inset");
                assertTrue(vy + vh <= fbH - insets.top(), "Menu viewport must clear top inset");

                int rightMargin = fbW - (vx + vw);
                assertTrue(Math.abs(vx - rightMargin) <= 1,
                        "Menu viewport should be centred horizontally when it clears both side insets: left="
                                + vx + " right=" + rightMargin);

                // Verify the rendered framebuffer actually has menu content inside the viewport and pure matte outside.
                int[] bbox = contentBoundingBox(frame);
                assertNotNull(bbox, "Rendered main menu should have visible non-matte pixels");
                assertTrue(bbox[0] >= vx - 1 && bbox[2] <= vx + vw,
                        "Rendered menu horizontal bounds should lie inside viewport [" + vx + ", " + (vx + vw) + "]");
                assertTrue((bbox[2] - bbox[0] + 1) > 900,
                        "Rendered menu should span wide layout width, got " + (bbox[2] - bbox[0] + 1) + "px");
                assertTrue((bbox[3] - bbox[1] + 1) > 540,
                        "Rendered menu should fill usable height, got " + (bbox[3] - bbox[1] + 1) + "px");
            } finally {
                titleScreen.cleanup();
                gm.cleanup();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            // w,    h,   L,  T,  R,  B,  expectedMenuLogicalW
            "1600,  720, 108, 96, 36, 34, 400",
            "1280,  800,  48, 32,  0, 24, 352",
            "1340,  800,  48, 32,  0, 24, 352",
            "2400, 1080, 110,  0, 32, 48, 400",
            "3200, 1440, 140,  0, 40, 64, 400"
    })
    void mainMenuAndInGameViewportsAcrossPhoneAndTabletSizes(
            int fbW, int fbH, int insL, int insT, int insR, int insB, int expectedMenuLogicalW) throws Exception {
        HostWindow.Insets insets = new HostWindow.Insets(insL, insT, insR, insB);
        int availW = fbW - insL - insR;
        int availH = fbH - insT - insB;

        try (var gl = PresentationOffscreenTestContext.openConfigured(
                320, 224, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
            GraphicsManager gm = new GraphicsManager();
            gm.initHeadless();
            EngineContext services = isolatedServices(config, gm);
            EngineServices.configure(services);
            Engine engine = new Engine(services);
            HostWindow window = edgeToEdgeWindow(fbW, fbH, insets);
            try {
                // 1) Main menu with 4:3 gameplay aspect and INTEGER scaling: menu fills usable height, wide layout, centred.
                config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
                config.setConfigValue(SonicConfiguration.DISPLAY_SCALING, "INTEGER");
                config.resolveDisplayAspect();
                setField(engine, "realWidth", 320.0);
                setField(engine, "realHeight", 224.0);
                bindWindowAndMode(engine, window, fbW, fbH, GameMode.MASTER_TITLE_SCREEN);
                invokeReshape(engine, fbW, fbH);

                int mvx = getIntField(engine, "viewportX");
                int mvy = getIntField(engine, "viewportY");
                int mvw = getIntField(engine, "viewportWidth");
                int mvh = getIntField(engine, "viewportHeight");
                int mProj = (int) getDoubleField(engine, "projectionWidth");

                assertEquals(expectedMenuLogicalW, mProj, "Wide menu logical width at " + fbW + "x" + fbH);
                assertEquals(availH, mvh, "Main menu should fill usable height at " + fbW + "x" + fbH);
                assertTrue(mvx >= insL && mvx + mvw <= fbW - insR, "Menu stays within horizontal safe insets");
                assertTrue(mvy >= insB && mvy + mvh <= fbH - insT, "Menu stays within vertical safe insets");
                // Horizontally centred whenever centred box fits inside horizontal insets.
                int centeredX = (fbW - mvw) / 2;
                if (centeredX >= insL && centeredX + mvw <= fbW - insR) {
                    assertEquals(centeredX, mvx, "Menu should be dead-centred horizontally at " + fbW + "x" + fbH);
                }

                // 2) In-game with INTEGER scaling: MUST preserve exact whole-number scaling and gameplay aspect!
                bindWindowAndMode(engine, window, fbW, fbH, GameMode.LEVEL);
                invokeReshape(engine, fbW, fbH);

                int ivx = getIntField(engine, "viewportX");
                int ivy = getIntField(engine, "viewportY");
                int ivw = getIntField(engine, "viewportWidth");
                int ivh = getIntField(engine, "viewportHeight");
                int iProj = (int) getDoubleField(engine, "projectionWidth");
                int expectedIntScale = Math.min(fbW / 320, fbH / 224);

                assertEquals(320, iProj, "In-game projection restores configured 4:3 width");
                assertEquals(320 * expectedIntScale, ivw, "In-game INTEGER keeps whole-number width at " + fbW + "x" + fbH);
                assertEquals(224 * expectedIntScale, ivh, "In-game INTEGER keeps whole-number height at " + fbW + "x" + fbH);
                assertEquals((fbW - ivw) / 2, ivx, "In-game INTEGER is centred horizontally");
                assertEquals((fbH - ivh) / 2, ivy, "In-game INTEGER is centred vertically");

                // 3) In-game with FIT scaling + 16:9 (400x224): fills edge-to-edge height (or width on 16:10), centred!
                config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
                config.setConfigValue(SonicConfiguration.DISPLAY_SCALING, "FIT");
                config.resolveDisplayAspect();
                setField(engine, "realWidth", 400.0);
                invokeReshape(engine, fbW, fbH);

                int fvx = getIntField(engine, "viewportX");
                int fvy = getIntField(engine, "viewportY");
                int fvw = getIntField(engine, "viewportWidth");
                int fvh = getIntField(engine, "viewportHeight");
                int fProj = (int) getDoubleField(engine, "projectionWidth");
                var expectedFit = DisplayViewport.fitEdgeToEdge(fbW, fbH, 400, 224, false);

                assertEquals(400, fProj, "In-game projection uses 16:9 width");
                assertEquals(expectedFit, new DisplayViewport.Bounds(fvx, fvy, fvw, fvh),
                        "In-game FIT fills edge-to-edge centred at " + fbW + "x" + fbH);
            } finally {
                gm.cleanup();
            }
        }
    }

    @Test
    void titleEntrySceneAndTouchUseThePictureWidthBetweenWideMenus() throws Exception {
        int w = 1280, h = 800;
        try (var gl = PresentationOffscreenTestContext.openConfigured(
                320, 224, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
            config.resolveDisplayAspect();
            var gm = new GraphicsManager();
            gm.initHeadless();
            var services = isolatedServices(config, gm);
            EngineServices.configure(services);
            var engine = new Engine(services);
            var loop = engine.getGameLoop();
            try {
                bindWindowAndMode(engine, edgeToEdgeWindow(w, h, HostWindow.Insets.NONE), w, h, GameMode.MASTER_TITLE_SCREEN);
                setField(engine, "surfaceAvailable", true);
                invokeReshape(engine, w, h);
                assertEquals(352, gm.getProjectionWidth());

                var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                        ignored -> new ModStateSaveResult.Saved(), ignored -> { });
                var scene = new ModScene() {
                    int width, touchX;
                    @Override public void enter(SceneContext ctx) { width = ctx.width(); }
                    @Override public void update(SceneContext ctx) { touchX = ctx.mouse().x(); }
                    @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
                };
                var factory = ModContextTestAccess.ownedScene("test-menu", () -> scene, boundary);
                engine.openTitleEntryScene(new OwnedTitleEntry("test-menu", "Menu", factory), List.of());
                Method prepare = Engine.class.getDeclaredMethod("prepareWindowPicture");
                prepare.setAccessible(true);
                prepare.invoke(engine);
                assertEquals(320, gm.getProjectionWidth());
                assertEquals(gm.getProjectionWidth(), scene.width);

                var input = new InputHandler(InputBindingFactory.supplier(config));
                new TouchMenuPointer().touchScene(input, 0, HostWindow.TouchAction.DOWN,
                        gm.getViewportX() + gm.getViewportWidth() - 1, h / 2);
                loop.modSceneHost.update(input);
                assertEquals(319, scene.touchX);

                loop.returnToMasterTitle();
                prepare.invoke(engine);
                assertEquals(352, gm.getProjectionWidth());
            } finally {
                loop.modSceneHost.cleanup();
                loop.closePresence();
                gm.cleanup();
            }
        }
    }

    @Test
    void desktopPreservesWholeNumberScalingOnMainMenuWhenRequested() throws Exception {
        try (var gl = PresentationOffscreenTestContext.openConfigured(
                320, 224, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
            config.setConfigValue(SonicConfiguration.DISPLAY_SCALING, "INTEGER");
            config.resolveDisplayAspect();
            GraphicsManager gm = new GraphicsManager();
            gm.initHeadless();
            EngineContext services = isolatedServices(config, gm);
            EngineServices.configure(services);
            Engine engine = new Engine(services);
            HostWindow desktopWindow = mock(HostWindow.class);
            when(desktopWindow.edgeToEdge()).thenReturn(false);
            when(desktopWindow.safeArea()).thenReturn(HostWindow.Insets.NONE);
            when(desktopWindow.framebufferSize()).thenReturn(new HostWindow.Size(1920, 1080));
            when(desktopWindow.size()).thenReturn(new HostWindow.Size(1920, 1080));
            try {
                setField(engine, "realWidth", 320.0);
                setField(engine, "realHeight", 224.0);
                bindWindowAndMode(engine, desktopWindow, 1920, 1080, GameMode.MASTER_TITLE_SCREEN);
                invokeReshape(engine, 1920, 1080);

                assertEquals(320, (int) getDoubleField(engine, "projectionWidth"));
                assertEquals(320, getIntField(engine, "viewportX"));
                assertEquals(92, getIntField(engine, "viewportY"));
                assertEquals(1280, getIntField(engine, "viewportWidth"));
                assertEquals(896, getIntField(engine, "viewportHeight"));
            } finally {
                gm.cleanup();
            }
        }
    }

    @Test
    void launchingFourByThreeGameFromWideMenuResetsProjectionWidthDuringLoadAndPauseSettingsSyncsImmediately()
            throws Exception {
        int fbW = 1600;
        int fbH = 720;
        HostWindow.Insets insets = new HostWindow.Insets(108, 96, 36, 34);

        try (var gl = PresentationOffscreenTestContext.openConfigured(
                320, 224, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
            config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
            config.setConfigValue(SonicConfiguration.DISPLAY_SCALING, "INTEGER");
            config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, true);
            config.resolveDisplayAspect();

            GraphicsManager gm = new GraphicsManager();
            gm.initHeadless();
            RomManager roms = mock(RomManager.class);
            RomDetectionService detector = mock(RomDetectionService.class);
            var rom = mock(com.openggf.data.Rom.class);
            when(rom.readAllBytes()).thenReturn(new byte[64]);
            when(roms.getRom()).thenReturn(rom);

            java.util.List<Integer> gmWidthDuringLoad = new java.util.ArrayList<>();
            java.util.List<Integer> engineWidthDuringLoad = new java.util.ArrayList<>();
            var titleProvider = mock(com.openggf.game.TitleScreenProvider.class);
            var module = new com.openggf.game.patch.DelegatingGameModule(
                    new com.openggf.game.sonic2.Sonic2GameModule(), "test:wide-hub-to-43") {
                @Override public String requiredDisplayAspect() { return null; }
                @Override public com.openggf.audio.GameAudioProfile getAudioProfile() { return null; }
                @Override public com.openggf.game.TitleScreenProvider getTitleScreenProvider() { return titleProvider; }
            };
            when(detector.detectAndCreateModule(rom)).thenReturn(java.util.Optional.of(module));

            EngineContext services = new EngineContext(
                    config, gm, com.openggf.audio.AudioManagerInternalAccess.createDeviceFreePresentation(), roms,
                    mock(PerformanceProfiler.class), mock(DebugOverlayManager.class),
                    mock(PlaybackDebugManager.class), detector, mock(CrossGameFeatureProvider.class));
            EngineServices.configure(services);
            Engine engine = new Engine(services);
            org.mockito.Mockito.doAnswer(inv -> {
                gmWidthDuringLoad.add(gm.getProjectionWidth());
                engineWidthDuringLoad.add((int) getDoubleField(engine, "projectionWidth"));
                return null;
            }).when(titleProvider).initialize();

            HostWindow window = edgeToEdgeWindow(fbW, fbH, insets);
            try {
                setField(engine, "realWidth", 320.0);
                setField(engine, "realHeight", 224.0);
                setField(engine, "surfaceAvailable", true);
                bindWindowAndMode(engine, window, fbW, fbH, GameMode.MASTER_TITLE_SCREEN);
                invokeReshape(engine, fbW, fbH);

                // Hub widened projection to 400 on 1600x720 even though gameplay is 4:3.
                assertEquals(400, (int) getDoubleField(engine, "projectionWidth"));
                assertEquals(400, gm.getProjectionWidth());

                // Launch a 4:3 game whose requiredDisplayAspect() is null (applyRequiredDisplayAspect returns early).
                engine.exitMasterTitleScreen("s2");

                // Width must already be 320 DURING the launch load (before any prepareWindowPicture).
                assertEquals(java.util.List.of(320), gmWidthDuringLoad,
                        "GraphicsManager.getProjectionWidth() must be 320 during title/game load");
                assertEquals(java.util.List.of(320), engineWidthDuringLoad,
                        "Engine.projectionWidth must be 320 during title/game load");
                assertEquals(320, gm.getProjectionWidth());
                assertEquals(320, (int) getDoubleField(engine, "projectionWidth"));

                // Pause settings open/close syncs safeMenuViewport and projectionWidth immediately.
                engine.getGameLoop().setGameMode(GameMode.LEVEL);
                var settings = mock(com.openggf.game.EngineSettingsScreen.class);
                when(settings.consumeApplied()).thenReturn(false);
                when(settings.consumeCloseRequested()).thenReturn(true);
                setField(engine, "touchPauseSettings", settings);
                Method sync = Engine.class.getDeclaredMethod("syncSafeMenuViewport");
                sync.setAccessible(true);
                sync.invoke(engine);
                assertEquals(400, gm.getProjectionWidth(), "Opening pause settings widens to menu layout");
                assertEquals(400, (int) getDoubleField(engine, "projectionWidth"));

                Method updateTouchPause = Engine.class.getDeclaredMethod("updateTouchPause");
                updateTouchPause.setAccessible(true);
                updateTouchPause.invoke(engine);
                assertNull(getObjectField(engine, "touchPauseSettings"));
                assertEquals(320, gm.getProjectionWidth(),
                        "Closing pause settings immediately restores 4:3 projection width before next draw");
                assertEquals(320, (int) getDoubleField(engine, "projectionWidth"));
            } finally {
                gm.cleanup();
            }
        }
    }

    private static EngineContext isolatedServices(SonicConfigurationService config, GraphicsManager gm) {
        return new EngineContext(
                config,
                gm,
                mock(AudioManager.class),
                mock(RomManager.class),
                mock(PerformanceProfiler.class),
                mock(DebugOverlayManager.class),
                mock(PlaybackDebugManager.class),
                mock(RomDetectionService.class),
                mock(CrossGameFeatureProvider.class));
    }

    private static HostWindow edgeToEdgeWindow(int w, int h, HostWindow.Insets insets) {
        HostWindow window = mock(HostWindow.class);
        when(window.edgeToEdge()).thenReturn(true);
        when(window.safeArea()).thenReturn(insets);
        when(window.framebufferSize()).thenReturn(new HostWindow.Size(w, h));
        when(window.size()).thenReturn(new HostWindow.Size(w, h));
        return window;
    }

    private static void bindWindowAndMode(Engine engine, HostWindow window, int w, int h, GameMode mode)
            throws Exception {
        setField(engine, "window", window);
        setField(engine, "windowWidth", w);
        setField(engine, "windowHeight", h);
        engine.getGameLoop().setGameMode(mode);
    }

    private static void invokeReshape(Engine engine, int w, int h) throws Exception {
        Method reshape = Engine.class.getDeclaredMethod("reshape", int.class, int.class);
        reshape.setAccessible(true);
        reshape.invoke(engine, w, h);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static int getIntField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(target);
    }

    private static double getDoubleField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getDouble(target);
    }

    private static Object getObjectField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static int[] contentBoundingBox(RgbaImage image) {
        int bg = image.argb(0, 0);
        int bgR = (bg >> 16) & 0xFF, bgG = (bg >> 8) & 0xFF, bgB = bg & 0xFF;
        int minX = image.width(), minY = image.height(), maxX = -1, maxY = -1;
        for (int y = 0; y < image.height(); y++) {
            for (int x = 0; x < image.width(); x++) {
                int argb = image.argb(x, y);
                int dr = Math.abs(((argb >> 16) & 0xFF) - bgR);
                int dg = Math.abs(((argb >> 8) & 0xFF) - bgG);
                int db = Math.abs((argb & 0xFF) - bgB);
                if (dr + dg + db > 25) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        return maxX < 0 ? null : new int[]{minX, minY, maxX, maxY};
    }

    private static void maybeSave(String name, RgbaImage image) throws Exception {
        String outDir = System.getProperty(OUT_DIR_PROP);
        if (outDir == null || outDir.isBlank()) {
            return;
        }
        Path dir = Path.of(outDir);
        Files.createDirectories(dir);
        ScreenshotCapture.savePNG(image, dir.resolve(name));
    }
}
