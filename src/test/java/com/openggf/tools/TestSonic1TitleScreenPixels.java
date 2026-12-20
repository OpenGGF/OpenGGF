package com.openggf.tools;

import com.openggf.game.GameServices;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.sonic1.titlescreen.Sonic1TitleScreenManager;
import com.openggf.game.titlescreen.SegaPaletteFade;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.Palette;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_1)
class TestSonic1TitleScreenPixels {
    @ParameterizedTest
    @CsvSource({"320, 320", "400, 600"})
    void sonicEmergesAboveTheRibbonInBothTitlePasses(int width, int outputWidth) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "none", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings, outputWidth)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            assertTrue(session.usesNullAudioBackend());
            var title = assertInstanceOf(Sonic1TitleScreenManager.class, session.loop().getTitleScreenProvider());
            for (int i = 0; i < 600 && title.getState() != TitleScreenProvider.State.ACTIVE; i++) session.step(null);
            assertEquals(TitleScreenProvider.State.ACTIVE, title.getState());

            // Hold Plane B black, as it is for level select. Now the only moving pixels belong to Sonic.
            title.setBackgroundOverride(new Sonic1TitleScreenManager.BackgroundOverride() {
                @Override public void update(int frameCounter) { }
                @Override public boolean draw(GraphicsManager g, int w, SegaPaletteFade.Mode mode, int steps) {
                    return true;
                }
                @Override public Palette.Color backdrop(SegaPaletteFade.Mode mode, int steps) {
                    return new Palette.Color((byte) 0, (byte) 0, (byte) 0);
                }
            });
            try {
                RgbaImage logo = session.render();
                // TSon_Delay expires on tick 30. The first visible pose crosses the limiter at row 104.
                for (int i = 0; i < 30; i++) session.step(null);
                RgbaImage live = session.render();
                int split = 104 * outputWidth;
                assertFalse(Arrays.equals(logo.pixels(), split - outputWidth, split,
                        live.pixels(), split - outputWidth, split), "Sonic should reach row 103");
                assertTrue(Arrays.equals(logo.pixels(), split, logo.pixels().length,
                        live.pixels(), split, live.pixels().length), "Sonic must be hidden from row 104 down");

                // Reuse the title palette so the two paths must composite identical pixels.
                glClearColor(0, 0, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                title.drawFrozenForLevelSelect();
                GameServices.graphics().flushScreenSpace();
                RgbaImage frozen = ScreenshotCapture.captureFramebuffer(outputWidth, live.height());
                assertArrayEquals(live.pixels(), frozen.pixels());
            } finally {
                title.setBackgroundOverride(null);
            }
        }
    }
}
