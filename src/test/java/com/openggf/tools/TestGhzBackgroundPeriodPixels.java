package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.internal.RetainedPlaneDescriptorSource;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.color.DisplayColorConverter;
import com.openggf.level.LevelDisplayWidth;
import com.openggf.level.LevelManager;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.stageplay.runtime.StageplayLiveWorld;
import com.openggf.stageplay.runtime.StageplayWorldPresentation;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestGhzBackgroundPeriodPixels {
    @Test
    void picturePublishesNextTimeDigitWithoutAdvancingTheGameplayTimer() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            var level = GameServices.level();
            var timer = level.getLevelGamestate();
            assertEquals(4, timer.getTimerFrames(), "the four pre-fade Level_Delay passes advance TIME");
            timer.setTimerFrames(59);
            RgbaImage published = session.render();

            assertEquals(59, timer.getTimerFrames());
            timer.pauseTimer();
            RgbaImage paused = session.render();
            timer.setTimerFrames(60);
            RgbaImage nextSecond = session.render();

            int changed = 0;
            for (int y = 24; y < 40; y++) {
                for (int x = 56; x < 88; x++) {
                    assertEquals(nextSecond.argb(x, y), published.argb(x, y));
                    if (paused.argb(x, y) != published.argb(x, y)) changed++;
                }
            }
            assertTrue(changed > 0, "the last seconds digit must have visibly rolled over");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 800})
    void movingCloudsOutgrowTheInitialPeriodWithoutGrowingTheFramebuffer(int width) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            for (int frame = 0; frame < 20; frame++) session.step(null);
            RgbaImage first = session.render(false);
            int initialCameraX = GameServices.camera().getX();
            var parallax = GameServices.parallax();
            var background = GameServices.graphics().getBackgroundRenderer();
            int initialAllocation = background.getFBOAllocWidth();
            int initialPeriod = parallax.getBgPeriodWidth();
            for (int frame = 20; frame < 1200; frame++) {
                session.step(null);
            }
            assertEquals(initialCameraX, GameServices.camera().getX());
            assertTrue(parallax.getBgPeriodWidth() >= 2048);
            assertTrue(parallax.getBgPeriodWidth() > initialPeriod);
            RgbaImage last = session.render(false);
            assertEquals(width, last.width());
            int changedCloudPixels = 0;
            for (int y = 0; y < 48; y++) {
                for (int x = 0; x < width; x++) {
                    if (first.argb(x, y) != last.argb(x, y)) changedCloudPixels++;
                }
            }
            assertTrue(changedCloudPixels > width, "clouds must visibly scroll with the stationary camera");
            assertEquals(initialAllocation, background.getFBOAllocWidth(),
                    "cloud scroll distance must not grow the raster target");
        }
    }

    @ParameterizedTest
    @CsvSource({"400, EDGE", "400, NATIVE", "800, NATIVE"})
    void widescreenRendersCompleteMountainAndHillBandsWithoutRetainedPlaneCutoff(int width, String drawMode) throws Exception {
        var settings = new GameplayCaptureSession.Settings(
                width, "sonic", "", "off", null, null, null, null,
                false, false, null, null, false, null, false, false, drawMode, "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            var level = GameServices.level();
            var retained = assertInstanceOf(RetainedPlaneDescriptorSource.class, level.getZoneFeatureProvider());

            int backdropArgb = displayedBackdropArgb(level);
            session.step(null);
            assertNoBackdropPixelsInSceneryBands(session.render(false), backdropArgb, "initial frame");
            assertNull(retained.backgroundPlane(),
                    "widescreen GHZ must bypass the 320px retained column strip");

            for (int frame = 0; frame < 120; frame++) {
                session.step(new Bk2FrameInput(frame, AbstractPlayableSprite.INPUT_RIGHT, 0, false, ""));
            }
            assertTrue(GameServices.camera().getX() > 0, "camera must advance while running right");
            assertNoBackdropPixelsInSceneryBands(session.render(false), backdropArgb, "scrolled frame");
            assertEquals(Math.max(width, 512), GameServices.graphics().getBackgroundRenderer().getFBOAllocWidth(),
                    "widescreen layout path must keep the FBO within its initial allocation");
        }
    }

    @Test
    void nativeWidthRetainsPlaneAndMidLevelWidthSwitchRendersCleanly() throws Exception {
        var settings = new GameplayCaptureSession.Settings(
                400, "sonic", "", "off", null, null, null, null,
                false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            var level = GameServices.level();
            var retained = assertInstanceOf(RetainedPlaneDescriptorSource.class, level.getZoneFeatureProvider());
            int backdropArgb = displayedBackdropArgb(level);

            // Switch to native 320px and render so LevelTilemapManager builds and uploads the retained 512px strip.
            applyAspect(level, WidescreenAspect.NATIVE_4_3);
            assertNotNull(retained.backgroundPlane(), "native 320px GHZ must keep its retained column strip");
            session.step(null);
            session.render(false);

            // Switch back to 400px NATIVE widescreen and verify the very first widescreen frame has no cyan cutoff.
            applyAspect(level, WidescreenAspect.WIDE_16_9);
            session.step(null);
            assertNoBackdropPixelsInSceneryBands(session.render(false), backdropArgb,
                    "first widescreen frame after 320->400 switch");
            assertNull(retained.backgroundPlane(), "switching mid-level to widescreen must drop the 320px strip");

            // Switching back to 320px restores the retained strip cleanly.
            applyAspect(level, WidescreenAspect.NATIVE_4_3);
            assertNotNull(retained.backgroundPlane(), "switching back to 320px must restore the retained strip");
            session.step(null);
            session.render(false);
        }
    }

    @Test
    void directedNativeWidthViewPannedAwayFromStreamedWindowHasNoUndrawnScenery() throws Exception {
        Path rom = RomTestUtils.ensureSonic1RomAvailable().toPath();
        var config = GameServices.configuration();
        config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, WidescreenAspect.NATIVE_4_3.name());
        config.setSessionOverride(SonicConfiguration.DISPLAY_WINDOW_AUTOSIZE, false);
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.resolveDisplayAspect();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.setBootToTitle(true);
            boot.boot(rom, 0, 0);
            try (var library = SceneRomLibrary.open(Map.of("s1", rom));
                 var world = StageplayLiveWorld.adoptOffline(library, SessionManager.getCurrentGameplayMode());
                 var presentation = new StageplayWorldPresentation()) {
                var scene = StageplayDocument.empty("s1", 0, 0, 0, 768, 320, 224).withDurationFrames(10);
                world.resolve(scene, StageplayTimeline.sample(scene, 2));
                var level = GameServices.level();
                var retained = assertInstanceOf(RetainedPlaneDescriptorSource.class, level.getZoneFeatureProvider());
                int backdropArgb = displayedBackdropArgb(level);
                org.lwjgl.opengl.GL11.glViewport(0, 0, 320, 224);
                org.lwjgl.opengl.GL11.glClearColor(0f, 0f, 0f, 1f);
                org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT
                        | org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT);
                presentation.draw(GameServices.graphics(), level, 640, 768, 1.0, 320, 224,
                        (x, y, width, height) -> {
                            level.drawCinematicWorld(GameServices.sprites());
                            GameServices.graphics().flush();
                        });
                RgbaImage directed = ScreenshotCapture.captureFramebuffer(320, 224);
                assertNoBackdropPixelsInSceneryBands(directed, backdropArgb, "directed 320px panned shot");
                assertNull(retained.backgroundPlane(),
                        "directed GHZ views must bypass the 320px retained strip so panned shots cannot hit undrawn columns");
            } finally {
                GameServices.graphics().cleanup();
                GameServices.graphics().initHeadless();
            }
        }
    }

    private static void applyAspect(LevelManager level, WidescreenAspect aspect) {
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
        config.resolveDisplayAspect();
        int width = aspect.pixelWidth();
        var graphics = GameServices.graphics();
        graphics.setProjectionWidth(width);
        graphics.applyResolvedDisplayWidth(width);
        var camera = GameServices.cameraOrNull();
        if (camera != null) {
            camera.refreshViewportDimensions(config);
        }
        LevelDisplayWidth.refresh(level);
    }

    private static int displayedBackdropArgb(LevelManager level) {
        var backdrop = level.getCurrentLevel().getBackdropColor();
        var graphics = GameServices.graphics();
        int rgb = DisplayColorConverter.toPackedRgb(
                backdrop.r & 0xFF, backdrop.g & 0xFF, backdrop.b & 0xFF,
                graphics.getDisplayColorProfile(), graphics.getDisplayColorExpansion());
        assertNotEquals(0, rgb, "GHZ backdrop (line 2 color 0) must be non-black cyan");
        return rgb | 0xFF000000;
    }

    private static void assertNoBackdropPixelsInSceneryBands(RgbaImage image, int backdropArgb, String label) {
        // Deform_GHZ places mountains on sourceY 64..111 (48 lines) and hills on sourceY 112..151
        // (40 lines, with the bottom 8px shoreline at 144..151 curving into the cyan lake).
        // Verify both bands independently so neither mountainColumns nor hillColumns can regress.
        int vscrollBg = GameServices.parallax().getVscrollFactorBG();
        assertNoBackdropPixelsInBand(image, backdropArgb,
                Math.max(0, 64 - vscrollBg), Math.min(image.height(), 112 - vscrollBg),
                label + " mountain band");
        assertNoBackdropPixelsInBand(image, backdropArgb,
                Math.max(0, 112 - vscrollBg), Math.min(image.height(), 144 - vscrollBg),
                label + " hill band");
    }

    private static void assertNoBackdropPixelsInBand(
            RgbaImage image, int backdropArgb, int startY, int endY, String label) {
        int exposedBackdrop = 0;
        int nonBlack = 0;
        for (int y = startY; y < endY; y++) {
            for (int x = 0; x < image.width(); x++) {
                int argb = image.argb(x, y);
                if (argb == backdropArgb) {
                    exposedBackdrop++;
                }
                if ((argb & 0x00FFFFFF) != 0) {
                    nonBlack++;
                }
            }
        }
        assertTrue(nonBlack > image.width(),
                label + " rendered blank/black in rows " + startY + ".." + (endY - 1));
        assertEquals(0, exposedBackdrop,
                label + " exposed " + exposedBackdrop + " backdrop pixels in rows "
                        + startY + ".." + (endY - 1));
    }
}
