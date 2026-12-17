package com.openggf.stageplay.runtime;

import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.openggf.stageplay.StageplayDocument.*;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestStageplayObjectCastRom {
    @BeforeEach void graphics() { EngineServices.current().graphics().initHeadless(); }

    private static StageplayLiveWorld world(SceneRomLibrary library) {
        return SessionManager.getCurrentGameplayMode() == null ? StageplayLiveWorld.openOffline(library)
                : StageplayLiveWorld.adoptOffline(library, SessionManager.getCurrentGameplayMode());
    }

    @Test void poseIncludesTheDrillEvenWhenTheSourceBossIsOutsideTheCamera() throws Exception {
        try (var library = SceneRomLibrary.open(Map.of("s2", RomTestUtils.ensureSonic2RomAvailable().toPath()));
             var world = world(library)) {
            var boss = new ObjectActor("boss", "Boss", "s2", 0, 1, Sonic2ObjectIds.EHZ_BOSS, 0, -1, List.of(
                    new ObjectKey(0, 100, 600, 0, -1, Facing.LEFT, true, Interpolation.HOLD, ObjectMode.POSE)), List.of());
            var scene = StageplayDocument.empty("s2", 0, 1, 0, 500, 320, 224).withDurationFrames(20).withObjectActors(List.of(boss));
            var frame = world.resolve(scene, StageplayTimeline.sample(scene, 0));
            var inspection = world.objectInspection().getFirst();
            long childPaths = inspection.parts().stream().map(StageplayObjectInspection.Part::partId)
                    .filter(id -> id.startsWith("root/"))
                    .map(id -> id.substring(0, id.indexOf("/bucket"))).filter(id -> !id.equals("root")).distinct().count();
            assertEquals(7, childPaths, "Each native managed boss component must have a captured visual part");
            assertTrue(inspection.parts().stream().allMatch(part -> !part.mappingFrames().isEmpty()));
            assertTrue(SessionManager.getCurrentGameplayMode().getLevelManager().getObjectManager().getActiveObjects().stream()
                    .noneMatch(object -> object.getClass().getSimpleName().contains("EHZBoss")), "The final shared world owns only the visual proxy");
            assertTrue(frame.world().objects().stream().anyMatch(object -> object.type().equals("Stageplay:boss:POSE")));
            var end = world.resolve(scene, StageplayTimeline.sample(scene, 15));
            world.resolve(scene, StageplayTimeline.sample(scene, 0));
            assertEquals(end, world.resolve(scene, StageplayTimeline.sample(scene, 15)));
        }
    }
}
