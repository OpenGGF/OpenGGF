package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.S3kDezGravityPuzzleObjectInstance;
import com.openggf.graphics.RgbaImage;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestDeathEggActOnePresentation {
    @Test
    void theFirstTurbineBounceLeavesOnlyThePressedLampRed() throws Exception {
        var settings = entry(0x2500, 0x840);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_COLOR_PROFILE, "RAW_RGB");
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_COLOR_EXPANSION, "FULL");
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_DEZ, 0, settings);
            // Let the turbine blow Sonic into the upper left panel and clear the lamp.
            for (int i = 0; i < 63; i++) session.step(null);
            // The sprite pass uses the camera at the start of this step.
            int cameraX = GameServices.camera().getX();
            int cameraY = GameServices.camera().getY();
            session.step(null);
            var shaft = GameServices.level().getObjectManager().getActiveObjects().stream()
                    .filter(S3kDezGravityPuzzleObjectInstance.class::isInstance)
                    .map(S3kDezGravityPuzzleObjectInstance.class::cast).findFirst().orElseThrow();
            assertEquals(1, shaft.panelBitsForTest());
            RgbaImage frame = session.render();
            int x = shaft.getX() - cameraX;
            int y = shaft.getY() - cameraY - 32;
            // byte_49A5A (sonic3k.asm:96282-96291) centres the mirrored columns at ±28.
            assertTrue(hasColour(frame, x - 28, y, 0xff0000), "pressed panel");
            assertTrue(hasColour(frame, x + 28, y, 0xffff00), "opposite panel");
        }
    }

    private static boolean hasColour(RgbaImage frame, int cx, int cy, int rgb) {
        // Map_DEZGravityPuzzle frames 1 and 2 cover one 8 by 32 column apiece.
        for (int y = cy - 16; y < cy + 16; y++) {
            for (int x = cx - 4; x < cx + 4; x++) {
                if ((frame.argb(x, y) & 0xffffff) == rgb) return true;
            }
        }
        return false;
    }

    @Test
    void redEyeLoadsDrawableBossExplosionsWithItsArt() throws Exception {
        var settings = entry(0x3680, 0x32c);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_DEZ, 0, settings);
            session.step(null);
            var renderer = GameServices.level().getObjectRenderManager().getBossExplosionRenderer();
            assertNotNull(renderer, "PLC $7B supplies the boss explosion sheet");
            assertTrue(renderer.isReady(), "the explosion patterns must reach the atlas");
        }
    }

    private static GameplayCaptureSession.Settings entry(int x, int y) {
        return new GameplayCaptureSession.Settings(320, "sonic", "tails,knuckles", "off", null, x, y);
    }
}
