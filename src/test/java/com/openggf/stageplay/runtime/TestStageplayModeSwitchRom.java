package com.openggf.stageplay.runtime;

import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.openggf.stageplay.StageplayDocument.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A Live player switches to Posed at a key and hands back to native physics later. The hand-back
 * starts from the posed key's position with zero speed in the air; the game's own floor check
 * decides on the next tick whether the player lands or keeps falling.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestStageplayModeSwitchRom {
    private static final int POSE = 40, HAND_BACK = 80, END = 160;

    @BeforeEach void graphics() { EngineServices.current().graphics().initHeadless(); }

    private static ActorKey live(int frame, double x, double y) {
        return new ActorKey(frame, x, y, 0, -1, Facing.RIGHT, true, 1, Interpolation.HOLD);
    }

    private static StageplayDocument scene(List<ActorKey> keys, List<PlayerModeKey> modes) {
        var source = new SetSource("s2", 0, 0, "", "");
        return StageplayDocument.empty("s2", 0, 0, 0, 528, 640, 224).withSet(source).withDurationFrames(END)
                .withCamera(List.of(new CameraKey(0, 0, 528, 1, Interpolation.HOLD)))
                .withWorldCommands(List.of(new WorldCommand("clear", 0, WorldCommandKind.CLEAR_OBJECTS, "", ObjectTarget.none())))
                .withActors(List.of(new Actor("hero", "Sonic", "s2", "sonic", keys)))
                .withPuppets(List.of(new PuppetTrack("hero", true, 0, List.of(), modes)));
    }

    private static List<StageplayTimeline.Frame> run(StageplayResources resources, StageplayDocument scene) {
        var frames = new ArrayList<StageplayTimeline.Frame>();
        for (int frame = 0; frame < END; frame++)
            frames.add(resources.resolveFrame(scene, StageplayTimeline.sample(scene, frame)));
        return frames;
    }

    private static void retireInitialWorld(SceneRomLibrary library) {
        if (SessionManager.getCurrentGameplayMode() != null) {
            try (var initial = StageplayLiveWorld.adoptOffline(library, SessionManager.getCurrentGameplayMode())) {
                initial.reset();
            }
        }
    }

    @Test void groundedAndAirborneHandBacksLetNativePhysicsDecideAndRewindAcrossTheSwitch() throws Exception {
        try (var library = SceneRomLibrary.open(Map.of("s2", RomTestUtils.ensureSonic2RomAvailable().toPath()));
             var resources = new StageplayResources(library, false)) {
            retireInitialWorld(library);
            try (var world = StageplayLiveWorld.openOffline(library)) {
                resources.setLiveWorld(world);
                // Where native physics stands the player before the switch.
                var standing = run(resources, scene(List.of(live(0, 100, 656)), List.of())).get(POSE - 1);
                var stance = standing.actors().getFirst();
                assertFalse(standing.puppets().getFirst().airborne(), standing.toString());
                double floorY = stance.y();
                double handX = stance.x();

                // Posed: a hand-keyed slide along the floor, then a grounded hand-back at the same height.
                var grounded = scene(List.of(live(0, 100, 656),
                        new ActorKey(POSE, stance.x(), floorY, 0, 3, Facing.RIGHT, true, 1, Interpolation.LINEAR),
                        live(HAND_BACK, handX, floorY)),
                        List.of(new PlayerModeKey(POSE, PlayerMode.POSED), new PlayerModeKey(HAND_BACK, PlayerMode.LIVE)));
                var g = run(resources, grounded);
                var posedMid = g.get(60);
                assertEquals(StageplayTimeline.PuppetStatus.POSED, posedMid.puppets().getFirst().status());
                assertEquals(StageplayTimeline.sample(grounded, 60).actors().getFirst().x(),
                        posedMid.actors().getFirst().x(), 1e-9, "Posed frames show the authored keys");
                assertEquals(3, posedMid.actors().getFirst().pose());
                assertTrue(g.get(POSE).world().events().stream().anyMatch(e -> e.kind().equals("POSED")));
                assertTrue(g.get(HAND_BACK).world().events().stream().anyMatch(e -> e.kind().equals("LIVE")));
                var handed = g.get(HAND_BACK);
                assertEquals(handX, handed.actors().getFirst().x(), 1.0, "Native physics resumes at the posed key");
                assertEquals(0, handed.puppets().getFirst().velocityX(), "Hand-back starts with zero speed");
                var settled = g.get(HAND_BACK + 4).puppets().getFirst();
                assertFalse(settled.airborne(), "The native floor check lands a hand-back at floor height");
                assertEquals(floorY, g.get(HAND_BACK + 4).actors().getFirst().y(), 1.0);

                // Rewind across both switches: seeking back into the Posed interval and forward again replays.
                var later = g.get(120);
                resources.resolveFrame(grounded, StageplayTimeline.sample(grounded, 50));
                assertEquals(later, resources.resolveFrame(grounded, StageplayTimeline.sample(grounded, 120)));
                resources.resolveFrame(grounded, StageplayTimeline.sample(grounded, 20));
                assertEquals(posedMid, resources.resolveFrame(grounded, StageplayTimeline.sample(grounded, 60)));
                assertEquals(g.get(HAND_BACK + 4),
                        resources.resolveFrame(grounded, StageplayTimeline.sample(grounded, HAND_BACK + 4)));

                // An airborne hand-back keeps falling under native gravity until the floor catches it.
                double airY = floorY - 96;
                var airborne = scene(List.of(live(0, 100, 656),
                        new ActorKey(POSE, stance.x(), floorY, 0, -1, Facing.RIGHT, true, 1, Interpolation.LINEAR),
                        live(HAND_BACK, handX, airY)),
                        List.of(new PlayerModeKey(POSE, PlayerMode.POSED), new PlayerModeKey(HAND_BACK, PlayerMode.LIVE)));
                var a = run(resources, airborne);
                assertEquals(airY, a.get(HAND_BACK).actors().getFirst().y(), 1.0);
                for (int frame = HAND_BACK + 1; frame <= HAND_BACK + 4; frame++) {
                    assertTrue(a.get(frame).puppets().getFirst().airborne(), "Still falling at frame " + frame);
                    assertTrue(a.get(frame).actors().getFirst().y() > a.get(frame - 1).actors().getFirst().y());
                }
                assertTrue(a.subList(HAND_BACK + 5, END).stream().anyMatch(f -> !f.puppets().getFirst().airborne()),
                        "The fall lands on native terrain");
                assertEquals(handX, a.get(END - 1).actors().getFirst().x(), 1.0, "Zero speed: no horizontal drift");
            }
            assertNull(SessionManager.getCurrentWorldSession());
        }
    }
}
