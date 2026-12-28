package com.openggf.game.sonic1.objects;

import com.openggf.game.GameServices;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestS1Pylon {
    @Test
    void foregroundPylonCrossesTheMiddleOfTheScreen() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var game = new GameplayCaptureSession(settings)) {
            game.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), Sonic1ZoneConstants.ZONE_SLZ, 0, settings);
            for (int i = 0; i < 90; i++) game.step(null);
            var pylon = GameServices.level().getObjectManager().getActiveObjects().stream()
                    .filter(Sonic1PylonObjectInstance.class::isInstance).findFirst().orElseThrow();
            game.player().setCentreX((short) 272);
            // Pyl_Display doubles each camera step and scrolls left.
            assertPylon(game, 112, 144);
            assertPylon(game, 120, 128);
            assertEquals(0, pylon.getPriorityBucket());
        }
    }

    private static void assertPylon(GameplayCaptureSession game, int cameraX, int expectedLeft) {
        GameServices.camera().setX((short) cameraX);
        var tiles = game.render(false);
        var foreground = game.render();
        // Clear strips above the rings and below the floor. Both must contain
        // the full width of the girder, clear of Sonic, the HUD and other sprites.
        for (int top : new int[]{26, 160}) {
            int first = 320, last = -1;
            for (int y = top; y < top + 32; y++) {
                for (int x = 120; x < 192; x++) {
                    if (foreground.argb(x, y) == tiles.argb(x, y)) continue;
                    first = Math.min(first, x);
                    last = Math.max(last, x);
                }
            }
            assertEquals(expectedLeft, first, "left edge at Y " + top);
            assertEquals(expectedLeft + 31, last, "right edge at Y " + top);
        }
    }
}
