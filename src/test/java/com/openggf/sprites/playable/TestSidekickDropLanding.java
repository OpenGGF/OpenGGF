package com.openggf.sprites.playable;

import com.openggf.game.GameServices;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestSidekickDropLanding {
    @Test
    void knucklesDropsOntoTheUpperChemicalPlantTrackWithSonicAndTails() throws Exception {
        var donor = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor != null, "S3K supplies Knuckles");
        // Straddle the path switch at the entrance to the first loop. Let the
        // switch select each player's path before sending the partners back in.
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "tails,knuckles",
                "s3k", donor.toPath(), 0x418, 0x1DC);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 1, 0, settings);
            var partners = GameServices.sprites().getSidekicks();
            var knuckles = partners.get(1);
            for (int i = 0; i < 4; i++) session.step(null);
            assertNotEquals(session.player().getTopSolidBit(), knuckles.getTopSolidBit());
            for (var partner : partners) partner.getCpuController().despawn();

            for (int i = 0; i < 500; i++) {
                session.step(null);
                if (!knuckles.getAir() && knuckles.getCpuController().getState() == SidekickCpuController.State.NORMAL) {
                    assertTrue(Math.abs(knuckles.getCentreY() - session.player().getCentreY()) < 8,
                            "Knuckles landed on the lower track");
                    assertEquals(session.player().getTopSolidBit(), knuckles.getTopSolidBit());
                    assertEquals(session.player().getLrbSolidBit(), knuckles.getLrbSolidBit());
                    return;
                }
            }
            fail("Knuckles did not finish his return");
        }
    }
}
