package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.scroll.SwScrlIcz;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The stock projector and a mod using the same planes must switch windows together. */
@RequiresRom(SonicGame.SONIC_3K)
class TestIceCapBackgroundWindow {
    @Test
    void onlyTheActOneCaveStreamsAcrossAnUltrawidePicture() throws Exception {
        var settings = new GameplayCaptureSession.Settings(800, "sonic", "", "off", null, 0x3AF3, 0x6F1,
                null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 5, 0, settings);
            for (int i = 0; i < 10; i++) session.step(null);
            var tiles = session.render(false);
            assertEquals(800, tiles.width());
            assertEquals(1024, GameServices.parallax().getBgPeriodWidth());
            int[] lines = new int[224];
            for (var scroll : new SwScrlIcz[] {new SwScrlIcz(), SwScrlIcz.detachedPresentation()}) {
                // ICZ1_BackgroundInit (sonic3k.asm:110163-110184) uses unsigned camera X.
                scroll.update(lines, 0x393F, 0x68C, 1, 0);
                assertEquals(512, scroll.getBgPeriodWidth());
                assertEquals(0x1880, scroll.getBgCameraX());
                scroll.update(lines, 0x3940, 0x68C, 2, 0);
                assertEquals(1024, scroll.getBgPeriodWidth());
                // ICZ1_Deform (sonic3k.asm:110467-110480) halves X and subtracts $1D80.
                assertEquals(-0xE0, scroll.getBgCameraX());
                assertEquals(0xE0, (short) lines[0]);
                assertEquals(0xE0, (short) lines[223]);
                scroll.update(lines, -2, 0x68C, 3, 0);
                assertEquals(-0x1D81, scroll.getBgCameraX());
                scroll.update(lines, 0x400, 0x788, 4, 1);
                assertEquals(512, scroll.getBgPeriodWidth());
                scroll.update(lines, 0x3900, 0x620, 5, 1);
                assertEquals(512, scroll.getBgPeriodWidth());
            }
        }
    }
}
