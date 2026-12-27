package com.openggf.game.soniccd.zones.qqz;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestQqzBackgroundSwap {
    @Test
    void secondActChangesTheBackgroundJustPastTheSecondMarker() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var game = new GameplayCaptureSession(settings)) {
            int zone = SonicCdZoneRegistry.zoneIndex(CdStagePayload.R52A);
            game.boot(disc, new SonicCdGameModule(), zone, SonicCdZoneRegistry.actIndex(CdStagePayload.R52A), settings);
            for (int i = 0; i < 90; i++) game.step(null);
            var scroll = (QqzScrollHandler) GameServices.parallax().getHandler(zone);
            game.player().setCentreX((short) 0x1C00);
            scroll.init(1, 0x1B60, 0x100);
            assertEquals(1, scroll.backgroundChange());
            game.player().setCentreX((short) 0x1C01);
            scroll.update(new int[256], 0x1B60, 0x100, 1, 1);
            assertEquals(2, scroll.backgroundChange());
            assertEquals(176, scroll.backgroundCameraY() >>> 16, "InitBgScroll reloads the even plan");

            // Past and both futures share programs between acts.
            for (var stage : new CdStagePayload[]{CdStagePayload.R52B, CdStagePayload.R52C, CdStagePayload.R52D}) {
                var second = new QqzScrollHandler(stage);
                second.init(1, 0x1B60, 0x100);
                assertEquals(2, second.backgroundChange(), stage.name());
            }
            var first = new QqzScrollHandler(CdStagePayload.R51A);
            first.init(0, 0x1B60, 0x100);
            assertEquals(1, first.backgroundChange());
        }
    }
}
