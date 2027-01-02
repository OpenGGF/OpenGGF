package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

@RequiresRom(SonicGame.SONIC_3K)
class TestIczSnowboardPresentation {
    @Test
    void nativeMarginsKeepTheEntireMountainStrip() throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null,
                null, null, null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var game = new GameplayCaptureSession(settings)) {
            game.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_ICZ, 0, settings);
            for (int i = 0; i < 180; i++) game.step(null);
            game.render();
            var tiles = GameServices.level().getTilemapManager();
            assertEquals(0x1880, tiles.getBgTilemapBaseX());
            assertEquals(64, tiles.getBackgroundTilemapWidthTiles());
        }
    }
}
