package com.openggf.game.sonic1.specialstage;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.SpecialStageViewport;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_1)
class TestSonic1SpecialStageBackdrop {
    @ParameterizedTest
    @ValueSource(ints = {320, 400})
    void birdsCloudsFishAndBubblesSurviveCacheReuseAndRewind(int width) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "none", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.DISPLAY_COLOR_PROFILE, "RAW_RGB");
            config.setSessionOverride(SonicConfiguration.DISPLAY_COLOR_EXPANSION, "LIMITED");
            config.setSessionOverride(SonicConfiguration.DISPLAY_SPRITE_SCANLINE_LIMIT, true);
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            var provider = new Sonic1SpecialStageProvider();
            try {
                provider.initializeStage(0);
                provider.setSpecialStageViewport(SpecialStageViewport.fromLogicalWidth(width));
                var manager = provider.getManager();
                manager.advanceToEntryPresentation();
                manager.toggleDebugMode(); // Hold the maze still while the backdrop keeps cycling.
                advanceTo(manager, 12);
                var snapshot = manager.captureRewindSnapshot();
                var birds = draw(provider, width);
                assertArrayEquals(birds.pixels(), draw(provider, width).pixels(), "cached planes");

                advanceTo(manager, 6);
                var fish = draw(provider, width);
                manager.restoreRewindSnapshot(snapshot);
                assertArrayEquals(birds.pixels(), draw(provider, width).pixels(), "rewound planes");
                // SS_BG_Modes selects the lower half of plane 4 for birds and
                // the upper half of plane 3 for fish. Unobstructed pixels of both
                // layers, read from BizHawk's pictures of the same tick (REV01,
                // first emerald run, rows 162 and 1264). The three cloud pixels
                // also pin the plane's horizontal position.
                int left = (width - 320) / 2;
                assertAll(
                        () -> assertEquals(0xff44aa22, birds.argb(left + 37, 92), "bird"),
                        () -> assertEquals(0xffcceeee, birds.argb(left + 44, 18), "cloud"),
                        () -> assertEquals(0xffaaccee, birds.argb(left + 45, 18), "cloud edge"),
                        () -> assertEquals(0xff6688ee, birds.argb(left + 46, 18), "sky beside the cloud"),
                        () -> assertEquals(0xff008888, fish.argb(left + 31, 32), "fish"),
                        () -> assertEquals(0xff002266, fish.argb(left + 52, 180), "bubble"));
            } finally {
                provider.reset();
            }
        }
    }

    private static void advanceTo(Sonic1SpecialStageManager manager, int mode) {
        // One full SS_Timing_Values cycle, including two 512-tick holds per animal.
        for (int i = 0; i < 2 * (10 * 4 + 4 * 8 + 2 * 512); i++) {
            manager.update();
            if (manager.captureComparisonState().bgAnimState() == mode) {
                // Sample the eighth tick of the moving art, clear of the morph.
                for (int j = 1; j < 8; j++) manager.update();
                return;
            }
        }
        fail("Missing special stage backdrop mode " + mode);
    }

    private static RgbaImage draw(Sonic1SpecialStageProvider provider, int width) {
        GameServices.camera().setX((short) 0);
        GameServices.camera().setY((short) 0);
        glViewport(0, 0, width, 224);
        provider.setClearColor();
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        provider.draw();
        GameServices.graphics().flush();
        return ScreenshotCapture.captureFramebuffer(width, 224);
    }
}
