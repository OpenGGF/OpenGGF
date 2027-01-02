package com.openggf.widescreen;

import com.openggf.game.TitleScreenProvider;
import com.openggf.graphics.RgbaImage;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kTitleScenery {
    @Test
    void cloudsAndSeaReachBothEdgesWithoutChangingTheCentre() throws Exception {
        var nativeFrame = menu(320);
        var wide = menu(800);
        for (int y = 0; y < nativeFrame.height(); y++) {
            int start = y * wide.width() + (wide.width() - nativeFrame.width()) / 2;
            assertTrue(Arrays.equals(nativeFrame.pixels(), y * 320, (y + 1) * 320,
                    wide.pixels(), start, start + 320), "native row " + y);
        }
        for (int x : new int[]{0, wide.width() - 8}) {
            for (int y : new int[]{192, 200}) {
                int sky = wide.argb(x, 0);
                int start = y * wide.width() + x;
                assertTrue(Arrays.stream(wide.pixels(), start, start + 8).anyMatch(pixel -> pixel != sky),
                        "missing title scenery at " + x + ", " + y);
            }
        }
    }

    private static RgbaImage menu(int width) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            var title = session.loop().getTitleScreenProvider();
            for (int i = 0; i < 600 && title.getState() != TitleScreenProvider.State.ACTIVE; i++) session.step(null);
            assertEquals(TitleScreenProvider.State.ACTIVE, title.getState());
            for (int i = 0; i < 110; i++) session.step(null);
            return session.render();
        }
    }
}
