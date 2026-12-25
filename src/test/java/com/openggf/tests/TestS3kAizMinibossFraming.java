package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The ordinary post-fire approach, without a scene host or a runway. */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kAizMinibossFraming {
    @Test
    void centreFireBreathWithoutChangingTheNativeMovementWalls(@TempDir Path temp) throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 1)
                .startPosition((short) 0xF60, (short) 0x2FB).startPositionIsCentre().build();
        // AIZ1_AIZ2_Transition (sonic3k.asm:104678) keeps apparent act 1.
        // AIZ2_SonicResize2 (sonic3k.asm:39107-39132) then spawns Fire Breath.
        GameServices.level().setApparentAct(0);
        var config = SonicConfigurationService.createStandalone(temp);
        var camera = GameServices.camera();
        try {
            config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 426);
            config.setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS, 240);
            config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
            camera.refreshViewportDimensions(config);
            camera.updatePosition(true);
            assertEquals(426, camera.getWidth());
            int previous = camera.getX();
            int locked = 0;
            for (int i = 0; i < 240 && locked < 30; i++) {
                fixture.stepFrame(false, false, false, true, false);
                assertFalse(fixture.sprite().getDead());
                if (camera.getMinX() == 0x10E0 && camera.getMaxX() == 0x10E0) {
                    assertEquals(53, 0x10E0 - camera.getX(), "left inset");
                    assertEquals(53, camera.getX() + 426 - (0x10E0 + 320), "right inset");
                    locked++;
                }
                if (previous >= 0x1000) assertTrue(camera.getX() >= previous, "no snap back at lock");
                previous = camera.getX();
            }
            assertEquals(30, locked, "the normal post-fire fight reached its native lock");
        } finally {
            camera.refreshViewportDimensions(GameServices.configuration());
        }
    }
}
