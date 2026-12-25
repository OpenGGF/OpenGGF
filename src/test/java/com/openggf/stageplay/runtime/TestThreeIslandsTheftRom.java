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
    // The flashback shows only the part Knuckles allows: the ship and crane lift the emerald while he stands at the altar.
    // The shot cuts before his leap, so the native shock never plays on screen.
    @Test void flashbackLiftsTheAltarEmeraldBeforeKnucklesLeaps() throws Exception {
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
                assertFalse(objects.stream().anyMatch(o -> o instanceof CutsceneKnucklesHpzInstance knuckles
                        && knuckles.routineForTest() == 0x3C), "the shock belongs after the cut");
                assertFalse(objects.stream().anyMatch(HpzShipSparkEmitterObjectInstance.class::isInstance),
                        "the spark chains belong after the cut");
            }
            assertTrue(lifted, "the crane never lifted the emerald before the cut");
        }
    }
}
