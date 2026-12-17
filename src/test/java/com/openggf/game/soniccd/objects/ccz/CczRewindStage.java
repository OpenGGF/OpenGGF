package com.openggf.game.soniccd.objects.ccz;

import com.openggf.camera.Camera;
import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.level.objects.ObjectManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;

import static org.junit.jupiter.api.Assertions.assertFalse;

/** Load a disc stage and hand control to the player before testing destructive rewind. */
final class CczRewindStage {
    final Camera camera;
    final AbstractPlayableSprite sonic;
    final CdLevel level;
    final ObjectManager objects;
    final HeadlessTestRunner runner;

    CczRewindStage(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload payload) throws Exception {
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                SonicCdZoneRegistry.actIndex(payload));
        camera = GameServices.camera();
        sonic = camera.getFocusedSprite();
        level = (CdLevel) GameServices.level().getCurrentLevel();
        objects = GameServices.level().getObjectManager();
        runner = new HeadlessTestRunner(sonic);
        for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) {
            runner.stepIdleFrames(1);
        }
        assertFalse(level.flags().ctrlLocked, "Stage never released player control");
    }
}
