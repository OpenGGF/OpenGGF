package com.openggf.game.soniccd;

import com.openggf.game.GameServices;
import com.openggf.graphics.PatternAtlasInternalAccess;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static org.junit.jupiter.api.Assertions.assertEquals;

@EnabledOnOs(OS.LINUX)
class TestPpzR11aPatternAtlas {
    @Test
    void freshPresentStageFitsOnOneAtlasPage() throws Exception {
        String previousBackend = System.setProperty("openggf.headless.gl", "surfaceless-egl");
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var session = new GameplayCaptureSession(settings)) {
            session.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R11A),
                    SonicCdZoneRegistry.actIndex(CdStagePayload.R11A), settings);
            session.renderFrame();
            var atlas = GameServices.graphics().getPatternAtlas();
            String occupancy = PatternAtlasInternalAccess.describeOccupancy(atlas);
            System.out.println("R11A atlas: " + occupancy);
            assertEquals(1, atlas.getAtlasCount(), occupancy);
        } finally {
            if (previousBackend == null) {
                System.clearProperty("openggf.headless.gl");
            } else {
                System.setProperty("openggf.headless.gl", previousBackend);
            }
        }
    }
}
