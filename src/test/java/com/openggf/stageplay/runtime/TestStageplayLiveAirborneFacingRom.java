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
 * A Live actor that jumps toward a mark stands facing the way it travelled once it comes to rest.
 * Native air control writes the facing from any held direction, so a mid-air arrival brake lands
 * the actor facing backwards; it used to stand that way until a later command turned it (Wait for
 * Me, One More Take, Knuckles Confront). A turn queued while it still slides must also happen.
 * The resolved pose is what export, preview and mod playback draw.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestStageplayLiveAirborneFacingRom {
    private static final int END = 150;

    @BeforeEach void graphics() { EngineServices.current().graphics().initHeadless(); }

    private static StageplayDocument hopToMark() {
        // After the spawn lands: set off, hop, keep steering through the air, then stop on landing.
        return scene(List.of(
                new PuppetCommand("go", 10, PuppetCommandKind.MOVE_TO, 80, 656, .65, 0),
                new PuppetCommand("hop", 11, PuppetCommandKind.JUMP, 0, 0, 0, 20),
                new PuppetCommand("up", 12, PuppetCommandKind.WAIT, 0, 0, 0, 0, ObjectTarget.none(),
                        WaitCondition.AIRBORNE, 10),
                new PuppetCommand("land", 13, PuppetCommandKind.WAIT, 0, 0, 0, 0, ObjectTarget.none(),
                        WaitCondition.GROUNDED, 120),
                new PuppetCommand("halt", 14, PuppetCommandKind.STOP, 0, 0, 0, 0)));
    }

    /** Runs left along the ground and is told to turn right while it still slides. */
    private static StageplayDocument slideThenTurn() {
        return scene(List.of(
                new PuppetCommand("go", 10, PuppetCommandKind.MOVE_TO, 20, 656, 1, 0),
                new PuppetCommand("turn", 35, PuppetCommandKind.FACE_RIGHT, 0, 0, 0, 0)));
    }

    private static StageplayDocument scene(List<PuppetCommand> commands) {
        var source = new SetSource("s2", 0, 0, "", "");
        var key = new ActorKey(0, 200, 656, 0, -1, Facing.LEFT, true, 1, Interpolation.HOLD);
        return StageplayDocument.empty("s2", 0, 0, 0, 528, 640, 224).withSet(source).withDurationFrames(END)
                .withCamera(List.of(new CameraKey(0, 0, 528, 1, Interpolation.HOLD)))
                .withWorldCommands(List.of(new WorldCommand("clear", 0, WorldCommandKind.CLEAR_OBJECTS, "", ObjectTarget.none())))
                .withActors(List.of(new Actor("hero", "Sonic", "s2", "sonic", List.of(key))))
                .withPuppets(List.of(new PuppetTrack("hero", true, 0, commands)));
    }

    private static List<StageplayTimeline.Frame> run(StageplayDocument scene) throws Exception {
        try (var library = SceneRomLibrary.open(Map.of("s2", RomTestUtils.ensureSonic2RomAvailable().toPath()));
             var resources = new StageplayResources(library, false)) {
            if (SessionManager.getCurrentGameplayMode() != null) {
                try (var initial = StageplayLiveWorld.adoptOffline(library, SessionManager.getCurrentGameplayMode())) {
                    initial.reset();
                }
            }
            try (var world = StageplayLiveWorld.openOffline(library)) {
                resources.setLiveWorld(world);
                var frames = new ArrayList<StageplayTimeline.Frame>();
                for (int frame = 0; frame < END; frame++)
                    frames.add(resources.resolveFrame(scene, StageplayTimeline.sample(scene, frame)));
                return frames;
            }
        }
    }

    @Test void aJumpToAMarkLandsAndStandsFacingTheWayItTravelled() throws Exception {
        var frames = run(hopToMark());
        // The spawn starts in the air and lands on the native floor check first.
        int grounded = -1, takeoff = -1, landing = -1;
        for (int i = 0; i < END; i++) {
            boolean air = frames.get(i).puppets().getFirst().airborne();
            if (!air && grounded < 0) grounded = i;
            if (air && grounded >= 0 && takeoff < 0) takeoff = i;
            if (!air && takeoff >= 0 && landing < 0) landing = i;
        }
        assertTrue(takeoff >= 0 && landing > takeoff + 10, "the actor must actually jump and land: " + grounded + "/" + takeoff + ".." + landing);
        var rest = frames.getLast();
        assertFalse(rest.puppets().getFirst().airborne());
        assertEquals(0, rest.puppets().getFirst().velocityX(), 0, "the actor must settle");
        assertTrue(rest.actors().getFirst().x() < 140, "the actor must travel left toward its mark: " + rest.actors().getFirst());

        // The arrival brakes in the air, and native air control turns the actor while it brakes
        // (Sonic_ChgJumpDir). Once it stands still it must face the way it travelled again, at once,
        // rather than standing backwards until some later command turns it.
        int settled = -1;
        for (int i = landing; i < END && settled < 0; i++)
            if (!frames.get(i).puppets().getFirst().airborne() && frames.get(i).puppets().getFirst().velocityX() == 0) settled = i;
        assertTrue(settled > 0 && settled < END - 20, "the actor must come to rest well before the end: " + settled);
        var wrong = new ArrayList<Integer>();
        for (int i = 0; i < END; i++)
            if ((i < takeoff || i > settled + 1) && !frames.get(i).actors().getFirst().flipX()) wrong.add(i);
        assertTrue(wrong.isEmpty(), "Drawn facing right (away from travel and the LEFT anchor) at frames " + wrong
                + "; takeoff " + takeoff + ", landing " + landing + ", settled " + settled);
    }

    @Test void aTurnQueuedWhileTheActorStillSlidesTurnsItOnceTheSlideIsSpent() throws Exception {
        var frames = run(slideThenTurn());
        var turn = frames.get(35);
        assertFalse(turn.puppets().getFirst().airborne(), "the turn is issued on the ground");
        assertTrue(turn.puppets().getFirst().velocityX() < 0, "the turn must be issued while sliding left: " + turn.puppets().getFirst());
        assertTrue(turn.actors().getFirst().flipX(), "still facing the way it ran when the turn is issued");
        var rest = frames.getLast().actors().getFirst();
        assertFalse(rest.flipX(), "FACE_RIGHT must leave the actor drawn facing right, not braked and still facing left: " + rest);
    }
}
