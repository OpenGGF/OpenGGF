package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestSszActOnePresentation {
    private static GameplayCaptureSession.Settings settings(int width, boolean launch) {
        return new GameplayCaptureSession.Settings(width, "sonic", "tails,knuckles", "off", null,
                launch ? 0x1A40 : null, launch ? 0x66C : null, null, false, false,
                launch ? null : 4344, null, launch, 50, false, launch, "NATIVE", "NORMAL");
    }

    private static void boot(GameplayCaptureSession game, GameplayCaptureSession.Settings settings) throws Exception {
        game.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_SSZ, 0, settings);
    }

    @Test
    void wideArrivalKeepsTheEntireCloudStrip() throws Exception {
        var settings = settings(400, false);
        try (var game = new GameplayCaptureSession(settings)) {
            boot(game, settings);
            for (int i = 0; i < 300; i++) game.step(null);
            game.render();
            // loc_5786A fills 32 blocks starting at layout X $1C00, even as the bands drift.
            var tiles = GameServices.level().getTilemapManager();
            assertEquals(0x1C00, tiles.getBgTilemapBaseX());
            assertEquals(64, tiles.getBackgroundTilemapWidthTiles());
        }
    }
}
