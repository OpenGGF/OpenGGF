package com.openggf.widescreen;

import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@RequiresRom(SonicGame.SONIC_3K)
class TestAngelIslandLevelLimits {
    // An immediate table entry in Act 1 and an eased limit in Knuckles' Act 2.
    // In both drops, using the wide left edge puts the death line above the floor.
    @ParameterizedTest
    @CsvSource({"sonic, 0, 0x1BB0, 0x410, 0x4DC", "knuckles, 1, 0x1310, 0x600, 0x76C"})
    void landsOnTheFloorBeyondThePreviousLimit(String lead, int act, int x, int y, int floorY) throws Exception {
        var settings = new GameplayCaptureSession.Settings(800, lead, "", "off",
                null, x, y, null, false, false, null, null, false, null, false, false, "EDGE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_AIZ, act, settings);
            for (int i = 0; i < 90; i++) session.step(null);
            assertFalse(session.player().getDead());
            assertFalse(session.player().getAir());
            assertEquals(floorY, session.player().getCentreY());
        }
    }
}
