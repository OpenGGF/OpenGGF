package com.openggf.game.soniccd;

import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedSuperForm;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.common.CdSpikes;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Sonic CD has no Super form, so its spikes only knew about the invincibility monitor. */
@Isolated
class TestCdSuperSpikes {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @Test
    void borrowedSuperSonicKeepsHisRings() throws Exception {
        var donor = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor != null, "S3K donor ROM required");
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "s3k", donor.toPath(), null, null);
        try (var game = new GameplayCaptureSession(settings)) {
            game.boot(DISC.borrow(), new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R11A),
                    SonicCdZoneRegistry.actIndex(CdStagePayload.R11A), settings);
            for (int i = 0; i < 240; i++) game.step(null); // a form ends at once until the stage clock runs
            var player = game.player();
            player.addRings(75);
            GameServices.module().getGameService(HostedSuperForm.class).giveAllCollectibles();
            player.getSuperStateController().debugActivate();
            for (int i = 0; i < 100; i++) game.step(null);
            assertTrue(player.isSuperSonic());
            int rings = player.getRingCount();
            var spawn = new ObjectSpawn(player.getCentreX(), player.getCentreY(), 0x0A, 0, 0, false, 0);
            GameServices.level().getObjectManager().createDynamicObject(() -> new CdSpikes(spawn));
            player.setCentreY((short) (spawn.y() - 0x50));
            player.setAir(true);
            boolean stood = false;
            for (int i = 0; i < 60; i++) {
                game.step(null);
                stood |= player.isOnObject();
            }
            assertTrue(stood, "landed on the spikes");
            assertTrue(player.isSuperSonic());
            assertTrue(player.getRingCount() >= rings - 2, "only the form's own drain");
        }
    }
}
