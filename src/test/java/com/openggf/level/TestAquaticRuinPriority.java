package com.openggf.level;

import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_2)
class TestAquaticRuinPriority {
    @Test
    void highLeavesCoverTheLowBrickWallAtTheFirstSpring() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, 0x8e0, 0x3d0);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 2, 0, settings);
            for (int i = 0; i < 10; i++) session.step(null);
            var tiles = session.render(false);
            // The bush in front of the wall is also the mask that hides Sonic.
            int green = 0;
            for (int y = 80; y < 116; y++) {
                for (int x = 142; x < 178; x++) {
                    int rgb = tiles.argb(x, y);
                    if ((rgb >> 8 & 255) > (rgb >> 16 & 255)) green++;
                }
            }
            assertTrue(green > 100, "visible foliage pixels: " + green);
        }
    }
}
