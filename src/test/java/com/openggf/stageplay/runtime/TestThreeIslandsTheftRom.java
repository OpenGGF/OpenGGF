package com.openggf.stageplay.runtime;

import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.objects.CutsceneKnucklesHpzInstance;
import com.openggf.game.sonic3k.objects.HPZMasterEmeraldObjectInstance;
import com.openggf.game.sonic3k.objects.HpzEmeraldTheftPlayerControlObjectInstance;
import com.openggf.game.sonic3k.objects.HpzRobotnikShipObjectInstance;
import com.openggf.game.sonic3k.objects.HpzShipCraneObjectInstance;
import com.openggf.game.sonic3k.objects.HpzShipSparkEmitterObjectInstance;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.stageplay.StageplayStore;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestThreeIslandsTheftRom {
    @Test void flashbackLiftsTheAltarEmeraldAndShocksKnuckles() throws Exception {
        var scene = StageplayStore.read(Path.of(
                "examples/three-islands/src/main/resources/stageplay/knuckles-joins.stageplay"));
        SessionManager.clear();
        EngineServices.current().graphics().initHeadless();
        try (var library = SceneRomLibrary.open(Map.of("s3k", RomTestUtils.ensureSonic3kRomAvailable().toPath()));
             var world = StageplayLiveWorld.openOffline(library)) {
            int start = scene.sceneChanges().getFirst().frame();
            int end = scene.sceneChanges().get(1).frame();
            world.resolve(scene, StageplayTimeline.sample(scene, start));
            var manager = world.groundLevel().getObjectManager();
            var emerald = manager.getActiveObjects().stream().filter(HPZMasterEmeraldObjectInstance.class::isInstance)
                    .findFirst().orElseThrow();
            int altarY = emerald.getY();
            boolean lifted = false;
            for (int frame = start + 1; frame < end; frame++) {
                world.resolve(scene, StageplayTimeline.sample(scene, frame));
                var objects = manager.getActiveObjects();
                assertFalse(objects.stream().anyMatch(HpzEmeraldTheftPlayerControlObjectInstance.class::isInstance));
                if (!lifted && emerald.getY() < altarY) {
                    assertTrue(objects.stream().anyMatch(HpzRobotnikShipObjectInstance.class::isInstance));
                    assertTrue(objects.stream().anyMatch(HpzShipCraneObjectInstance.class::isInstance));
                    lifted = true;
                }
                if (objects.stream().anyMatch(o -> o instanceof CutsceneKnucklesHpzInstance knuckles
                        && knuckles.routineForTest() == 0x3C)) {
                    assertTrue(lifted);
                    assertTrue(objects.stream().anyMatch(HpzShipSparkEmitterObjectInstance.class::isInstance));
                    return;
                }
            }
            fail("Knuckles never reached the native electric shock before the cut");
        }
    }
}
