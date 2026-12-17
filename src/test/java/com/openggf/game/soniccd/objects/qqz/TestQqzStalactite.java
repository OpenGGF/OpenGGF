package com.openggf.game.soniccd.objects.qqz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestQqzStalactite {
    @Test
    void spikeStaysDangerousUntilItsTopHasCrossedTheFloor() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var stage = CdStagePayload.R51C;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage));
            var sonic = GameServices.camera().getFocusedSprite();
            var runner = new HeadlessTestRunner(sonic);
            var levels = GameServices.level();
            var level = (CdLevel) levels.getCurrentLevel();
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            assertFalse(level.flags().ctrlLocked);
            var objects = levels.getObjectManager();
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            // R51C has a spike at ($3B8,$310) above several thin strips of floor.
            sonic.setCentreX((short) 0x3B8);
            sonic.setCentreY((short) 0x350);
            sonic.setAir(true);
            GameServices.camera().updatePosition(true);
            objects.reset(GameServices.camera().getX());
            runner.stepIdleFrames(1);
            assertNotNull(spike());
            assertEquals(4, spike().routine());
            assertEquals(0x310, spike().getY());
            sonic.setCentreX((short) 0x400);
            // R51C long recording, slot 33. The trigger is at 2050. The tip
            // has cleared a strip by 2081, while the top enters it at 2085.
            runner.stepIdleFrames(35);
            var falling = spike();
            assertNotNull(falling, "the spike is still dangerous while its top enters the floor");
            assertEquals(0x3A4, falling.getY());
            assertEquals(0xB9, falling.getCollisionFlags());
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var touching = rewind.capture();
            checkLastTurn(runner);
            rewind.restore(touching);
            assertNotSame(falling, spike());
            checkLastTurn(runner);
        }
    }

    private static void checkLastTurn(HeadlessTestRunner runner) {
        runner.stepIdleFrames(1);
        assertEquals(0x3AD, spike().getY());
        assertEquals(0xB9, spike().getCollisionFlags());
        runner.stepIdleFrames(1);
        assertNull(spike());
    }

    private static ObjStalactite spike() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(ObjStalactite.class::isInstance).map(ObjStalactite.class::cast)
                .filter(o -> o.getSpawn().x() == 0x3B8 && o.getSpawn().y() == 0x310)
                .findFirst().orElse(null);
    }
}
