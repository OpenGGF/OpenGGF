package com.openggf.game.soniccd.objects.ssz;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.common.CdNullObject;
import com.openggf.game.soniccd.player.CdPlayerStage;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestSszSparkDispatch {
    @Test
    void sparkBlockStillClaimsASlotButTheRaceClearsItOnItsFirstTurn() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue())) {
            for (var stage : List.of(CdStagePayload.R73C, CdStagePayload.R73D, CdStagePayload.R71A)) {
                try (var boot = new HeadlessGameBoot(320, 224)) {
                    var module = new SonicCdGameModule();
                    boot.boot(disc, module, SonicCdZoneRegistry.zoneIndex(stage), SonicCdZoneRegistry.actIndex(stage));
                    var sonic = GameServices.camera().getFocusedSprite();
                    var level = (CdLevel) GameServices.level().getCurrentLevel();
                    var runner = new HeadlessTestRunner(sonic);
                    for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
                    assertFalse(level.flags().ctrlLocked);
                    var registry = module.createObjectRegistry();
                    var booster = new ObjectSpawn(88, 415, 8, 0, 0, false, 0);
                    var flash = new ObjectSpawn(88, 415, 9, 0, 0, false, 0);
                    if (stage == CdStagePayload.R71A) {
                        assertInstanceOf(ObjBooster.class, registry.create(booster));
                        assertInstanceOf(ObjSparks.class, registry.create(flash));
                        continue;
                    }
                    if (stage == CdStagePayload.R73C) {
                        // The opening straight has a spark block under the player's feet.
                        sonic.setCentreX((short) 88);
                        sonic.setCentreY((short) 396);
                        GameServices.level().setFrameCounter(4);
                        var world = GameServices.level().getObjectManager();
                        var profile = CdPlayerStage.of(sonic).profile(level);
                        sonic.setXSpeed((short) 0x9FF);
                        profile.blockCheck(sonic);
                        assertTrue(world.getActiveObjects().stream().noneMatch(o -> o.getSpawn() != null && o.getSpawn().objectId() == 9));
                        sonic.setXSpeed((short) 0xA00);
                        profile.blockCheck(sonic);
                        var allocated = world.getActiveObjects().stream().filter(o -> o.getSpawn() != null && o.getSpawn().objectId() == 9)
                                .findFirst().orElseThrow();
                        runner.stepIdleFrames(1);
                        assertTrue(allocated.isDestroyed(), "the race index retires the spark immediately");
                    }
                    assertInstanceOf(CdNullObject.class, registry.create(booster));
                    assertInstanceOf(CdNullObject.class, registry.create(flash));
                }
            }
        }
    }
}
