package com.openggf.stageplay.runtime;

import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayGestures;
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
 * A Live S3K Sonic standing in AIZ1. Natively his Wait script (AniSonic05) leaves the standing
 * frame $BA after 50 entries of 6 ticks; the idle-hold key marker (cast {@code idle: false}) keeps
 * $BA. A gesture-marked run of Live keys (a GESTURE action) shows its catalogued ROM entries for its hold and then hands the picture back to the native animator.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestStageplayIdleAndGesturesRom {
    private static final int END = 420, STAND = 0xBA;

    @BeforeEach void graphics() { EngineServices.current().graphics().initHeadless(); }

    /** A GESTURE as the screenplay compiler encodes it: marked Live keys from its frame to its end. */
    private record Gesture(int frame, String name, int hold) { }

    private static StageplayDocument scene(boolean idleOff, Gesture... gestures) {
        var source = new SetSource("s3k", 0, 0, "", "");
        int animation = idleOff ? StageplayGestures.IDLE_HOLD_ANIMATION : 0, pose = idleOff ? StageplayGestures.IDLE_HOLD_POSE : -1;
        var keys = new ArrayList<ActorKey>(List.of(key(0, animation, pose)));
        for (var gesture : gestures) {
            var entry = StageplayGestures.find("s3k", "sonic", gesture.name()).orElseThrow();
            keys.add(key(gesture.frame(), entry.animation(), entry.first()));
            keys.add(key(gesture.frame() + gesture.hold(), animation, pose));
        }
        return StageplayDocument.empty("s3k", 0, 0, 6300, 920, 320, 224).withSet(source).withDurationFrames(END)
                .withCamera(List.of(new CameraKey(0, 6300, 920, 1, Interpolation.HOLD)))
                .withWorldCommands(List.of(new WorldCommand("clear", 0, WorldCommandKind.CLEAR_OBJECTS, "", ObjectTarget.none())))
                .withActors(List.of(new Actor("hero", "Sonic", "s3k", "sonic", keys)))
                .withPuppets(List.of(new PuppetTrack("hero", true, 0, List.of(), List.of())));
    }

    private static ActorKey key(int frame, int animation, int pose) {
        return new ActorKey(frame, 6400, 1040, animation, pose, Facing.RIGHT, true, 1, Interpolation.HOLD);
    }

    /** The displayed mapping frame and the native animation after each tick. */
    private record Shown(int mapping, int animation, boolean airborne, List<String> events) { }

    private static List<Shown> run(StageplayResources resources, StageplayLiveWorld world, StageplayDocument scene) {
        var shown = new ArrayList<Shown>();
        for (int frame = 0; frame < END; frame++) {
            var sample = resources.resolveFrame(scene, StageplayTimeline.sample(scene, frame));
            var sprite = world.routeSprite("hero");
            shown.add(new Shown(sprite.getMappingFrame(), sprite.getAnimationId(), sample.puppets().getFirst().airborne(),
                    sample.world().events().stream().map(e -> e.kind() + ":" + e.detail()).toList()));
        }
        return shown;
    }

    private static void retireInitialWorld(SceneRomLibrary library) {
        if (SessionManager.getCurrentGameplayMode() != null) {
            try (var initial = StageplayLiveWorld.adoptOffline(library, SessionManager.getCurrentGameplayMode())) {
                initial.reset();
            }
        }
    }

    @Test void idleOffHoldsTheStandingFrameAndGesturesShowCataloguedRomFramesThenReturnToLive() throws Exception {
        try (var library = SceneRomLibrary.open(Map.of("s3k", RomTestUtils.ensureSonic3kRomAvailable().toPath()));
             var resources = new StageplayResources(library, false)) {
            retireInitialWorld(library);
            try (var world = StageplayLiveWorld.openOffline(library)) {
                resources.setLiveWorld(world);

                var idle = run(resources, world, scene(false));
                int settled = firstStanding(idle);
                assertTrue(settled < 120, "Sonic lands and stands: " + idle.subList(0, 20));
                // Native: Wait entry 50 ($BB) arrives 50 * 6 ticks after the stand begins.
                assertTrue(idle.subList(settled + 310, END).stream().anyMatch(s -> s.mapping() != STAND),
                        "Native idle reaches its boredom stages");

                var held = run(resources, world, scene(true));
                assertEquals(settled, firstStanding(held), "Physics is unchanged by the idle switch");
                for (int frame = settled; frame < END; frame++) {
                    assertEquals(STAND, held.get(frame).mapping(), "Idle off holds the standing frame at " + frame);
                    assertEquals(5, held.get(frame).animation(), "Still the native Wait animation");
                }

                // GESTURE point: Wait entry 98 ($D9) for its hold, then native control resumes.
                var point = StageplayGestures.find("s3k", "sonic", "point").orElseThrow();
                int start = settled + 20, hold = 45;
                var gestured = run(resources, world, scene(true, new Gesture(start, "point", hold)));
                assertTrue(gestured.get(start).events().contains("GESTURE:point"));
                for (int frame = start; frame < start + hold; frame++)
                    assertEquals(point.mappingFrames().getFirst(), gestured.get(frame).mapping(), "Pointing at " + frame);
                for (int frame = start + hold; frame < END; frame++)
                    assertEquals(STAND, gestured.get(frame).mapping(), "Back to the held stand at " + frame);
                assertFalse(gestured.get(start + hold + 1).airborne());

                // A looping gesture cycles its ROM entries at the script's own delay.
                var tap = StageplayGestures.find("s3k", "sonic", "foot-tap").orElseThrow();
                var tapping = run(resources, world, scene(false, new Gesture(start, "foot-tap", 60)));
                var seen = new java.util.HashSet<Integer>();
                for (int frame = start; frame < start + 60; frame++) {
                    assertTrue(tap.mappingFrames().contains(tapping.get(frame).mapping()), "Tapping at " + frame);
                    seen.add(tapping.get(frame).mapping());
                }
                assertEquals(java.util.Set.copyOf(tap.mappingFrames()), seen);
                assertEquals(STAND, tapping.get(start + 61).mapping(), "Idle on restarts the native Wait script");

                // A PLAY gesture runs the ROM's own victory script (AniSonic13), forced over the stand.
                var victory = StageplayGestures.find("s3k", "sonic", "victory").orElseThrow();
                var cheering = run(resources, world, scene(true, new Gesture(start, "victory", 90)));
                for (int frame = start; frame < start + 90; frame++) {
                    assertEquals(victory.animation(), cheering.get(frame).animation());
                    assertTrue(victory.mappingFrames().contains(cheering.get(frame).mapping()), "Victory at " + frame);
                }
                assertEquals(STAND, cheering.get(start + 92).mapping());
                assertEquals(5, cheering.get(start + 92).animation(), "The native animator owns the picture again");

                // A pose from another script (AniSonic0A, Blink) holds over the native Wait selection.
                var facing = StageplayGestures.find("s3k", "sonic", "face-camera").orElseThrow();
                var turned = run(resources, world, scene(true, new Gesture(start, "face-camera", 30)));
                for (int frame = start; frame < start + 30; frame++)
                    assertEquals(facing.mappingFrames().getFirst(), turned.get(frame).mapping(), "Facing at " + frame);
                assertEquals(STAND, turned.get(start + 31).mapping());

                // Rewind across a gesture replays the same picture.
                var replay = scene(true, new Gesture(start, "point", hold));
                resources.resolveFrame(replay, StageplayTimeline.sample(replay, start + 10));
                assertEquals(point.mappingFrames().getFirst(), world.routeSprite("hero").getMappingFrame());
                resources.resolveFrame(replay, StageplayTimeline.sample(replay, Math.max(0, start - 30)));
                resources.resolveFrame(replay, StageplayTimeline.sample(replay, start + hold + 5));
                assertEquals(STAND, world.routeSprite("hero").getMappingFrame());
            }
            assertNull(SessionManager.getCurrentWorldSession());
        }
    }

    private static int firstStanding(List<Shown> shown) {
        for (int frame = 0; frame < shown.size(); frame++)
            if (!shown.get(frame).airborne() && shown.get(frame).mapping() == STAND) return frame;
        throw new AssertionError("Never stood: " + shown.subList(0, Math.min(40, shown.size())));
    }
}
