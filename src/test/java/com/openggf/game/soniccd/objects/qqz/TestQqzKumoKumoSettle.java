package com.openggf.game.soniccd.objects.qqz;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Kumo Kumo's settle routine (KumoKumoObject_0_Routine6, objects/r5/kumo_kumo.asm:83-87) has no {@code rts}: the
 * landing's next frame also runs Routine8 and takes the first of its {@code $B4} ticks, so the spider is back in
 * Routine2 180 frames after the frame it landed and hops (Y up 8, then {@code -$80000 + $4000}) one frame later.
 * The R51B spider at X {@code $12C8} lands on native row 2113 (Y {@code $3CF}), is in Routine2 on row 2293 and is
 * at Y {@code $3BF} in Routine4 on row 2294 (rehost-long/R51B aux_state). The player is held outside the
 * {@code [-$50, $50)} watch window, so only the timer ends the wait.
 */
class TestQqzKumoKumoSettle {
    private static final int SPIDER_X = 0x12C8;
    private static final int LIMIT = 400;

    @Test
    void hopsOneHundredEightyFramesAfterLanding() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R51B;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            AbstractPlayableSprite sonic = camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var objects = GameServices.level().getObjectManager();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);

            var spawn = level.getObjects().stream()
                    .filter(o -> o.objectId() == 0x23 && o.x() == SPIDER_X && o.subtype() == 0)
                    .findFirst().orElseThrow();
            int[] pin = {spawn.x() - 0x80, spawn.y() - 0x20};
            pinPlayer(sonic, pin);
            camera.updatePosition(true);
            objects.reset(camera.getX());

            int landed = -1, landedY = -1, waitEnded = -1, hopY = -1;
            for (int frame = 0; frame < LIMIT && hopY < 0; frame++) {
                pinPlayer(sonic, pin);
                runner.stepIdleFrames(1);
                ObjKumoKumo spider = objects.getActiveObjects().stream()
                        .filter(ObjKumoKumo.class::isInstance).map(ObjKumoKumo.class::cast)
                        .filter(o -> !o.isDestroyed() && o.getSpawn().x() == SPIDER_X)
                        .findFirst().orElse(null);
                if (spider == null) continue;
                if (landed < 0 && spider.routine() == 6) {
                    landed = frame;
                    landedY = spider.getY();
                } else if (landed >= 0 && waitEnded < 0 && spider.routine() == 2) {
                    waitEnded = frame;
                } else if (waitEnded >= 0 && spider.routine() == 4) {
                    assertEquals(waitEnded + 1, frame, "the hop runs on the frame after the wait ends");
                    hopY = spider.getY();
                }
            }
            assertTrue(landed >= 0, "the spider landed");
            assertTrue(waitEnded >= 0, "the wait ended");
            assertEquals(0x3CF, landedY, "native landing Y");
            assertEquals(180, waitEnded - landed, "Routine6 falls into Routine8 and takes its first tick");
            assertEquals(landedY - 0x10, hopY, "Y up 8, then -$7C000");
        }
    }

    private static void pinPlayer(AbstractPlayableSprite sonic, int[] pin) {
        sonic.setCentreX((short) pin[0]);
        sonic.setCentreY((short) pin[1]);
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        sonic.setInvulnerableFrames(0x78);
    }
}
