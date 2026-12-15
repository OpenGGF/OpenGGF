package com.openggf.tests;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Walk into the ordinary fights without a host, forced boss state or test camera locks. */
class TestBossArenaFraming {
    @TempDir Path temp;

    @Test @RequiresRom(SonicGame.SONIC_1)
    void greenHillRatchetsUpToTheOriginalActLimit() throws Exception {
        // DLE_GHZ3_Boss / DLE_GHZ3_End (_inc/DynamicLevelEvents.asm:168-198).
        enter(0, 2, 0x29F0, 0x3AC, 0x2960, 0x2960, 426, "EDGE", 30);
    }

    @ParameterizedTest @RequiresRom(SonicGame.SONIC_2)
    @CsvSource({"320,EDGE", "400,EDGE", "426,EDGE", "426,NATIVE"})
    void chemicalPlantKeepsTheNativePlayerWalls(int width, String mode) throws Exception {
        // LevEvents_CPZ2_Routine2 (s2.asm:21637-21655).
        int stop = enter(1, 1, 0x2AA8, 0x4EC, 0x2A20, 0x2A20, width, mode, 80);
        // Sonic_LevelBound (s2.asm:37233-37251) omits the extra $40 while
        // Current_Boss_ID is set. The player's centre stops 24px from the wall.
        assertEquals(0x2A20 + 320 - 24, stop);
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void emeraldHillFitsTheFullFourHundredPixelRoom() throws Exception {
        // LevEvents_EHZ2_Routine2 (s2.asm:20428-20445).
        enter(0, 1, 0x28A0, 0x42D, 0x28F0, 0x2940, 426, "EDGE", 30);
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void iceCapClosesTheSharedGate() throws Exception {
        // Obj_ICZEndBoss (sonic3k.asm:150646-150680).
        enter(5, 1, 0x43B0, 0x6B0, 0x4390, 0x4390, 426, "EDGE", 30);
    }

    private int enter(int zone, int act, int playerX, int playerY, int left, int right,
                      int width, String mode, int framesInRoom) throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(zone, act)
                .startPosition((short) playerX, (short) playerY).startPositionIsCentre().build();
        var config = SonicConfigurationService.createStandalone(temp);
        var camera = GameServices.camera();
        try {
            config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, width);
            config.setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS, width == 426 ? 240 : 224);
            config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, mode);
            camera.refreshViewportDimensions(config);
            camera.updatePosition(true);
            int logicalWidth = mode.equals("NATIVE") ? 320 : width;
            assertEquals(logicalWidth, camera.getWidth());
            assertEquals(width, CameraPresentationAccess.width(camera));
            int margin = (logicalWidth - 320 - (right - left)) / 2;
            int previous = camera.getX();
            int locked = 0;
            for (int frame = 0; frame < 300 && locked < framesInRoom; frame++) {
                fixture.stepFrame(false, false, false, true, false);
                assertFalse(fixture.sprite().getDead());
                int visible = camera.getX();
                assertTrue(Math.abs(visible - previous) <= camera.getFastScrollCap(),
                        "entry jumped from " + previous + " to " + visible);
                previous = visible;
                if (camera.getMinX() == left && camera.getMaxX() == right) {
                    // A room with travel can take up to half its travel
                    // at the boundary easing rate to fit around a still player.
                    if (locked >= 24 || left == right && logicalWidth > 320) {
                        assertEquals(margin, left - visible, "left inset");
                        assertEquals(margin, visible + logicalWidth - (right + 320), "right inset");
                    }
                    locked++;
                } else {
                    assertEquals(0, locked, "the player walls stay put after the gate closes");
                }
            }
            assertEquals(framesInRoom, locked, "natural lock, last position %04X/%04X, bounds %04X..%04X"
                    .formatted(fixture.sprite().getCentreX(), camera.getX(), camera.getMinX(), camera.getMaxX()));
            return fixture.sprite().getCentreX();
        } finally {
            camera.refreshViewportDimensions(GameServices.configuration());
        }
    }
}
