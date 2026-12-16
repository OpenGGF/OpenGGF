package com.openggf.editor.stageplay;

import com.openggf.stageplay.StageplayDocument;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.openggf.stageplay.StageplayDocument.*;
import static org.junit.jupiter.api.Assertions.*;

/** Editor vocabulary (Live, Held, Posed) and the one-step Live/Posed switch edits. */
class TestStageplayModeNames {
    private static ActorKey live(int frame, double x) {
        return new ActorKey(frame, x, 200, 0, -1, Facing.RIGHT, true, 1, Interpolation.HOLD);
    }
    private static StageplayDocument scene(List<PuppetCommand> commands) {
        return StageplayDocument.empty("s2", 0, 0, 0, 0, 320, 224).withSet(new SetSource("s2", 0, 0, "", ""))
                .withDurationFrames(200)
                .withActors(List.of(new Actor("hero", "Hero", "s2", "sonic", List.of(live(0, 100), live(100, 100)))))
                .withPuppets(List.of(new PuppetTrack("hero", true, 0, commands)));
    }

    @Test void labelsAcceptTheNewNamesAndTheSavedNames() {
        assertEquals(PlayerMode.LIVE, StageplayModeNames.playerMode("live"));
        assertEquals(PlayerMode.LIVE, StageplayModeNames.playerMode("PUPPET"));
        assertEquals(PlayerMode.POSED, StageplayModeNames.playerMode("Posed"));
        assertEquals(PlayerMode.POSED, StageplayModeNames.playerMode("POSER"));
        assertEquals(ObjectMode.FREE, StageplayModeNames.objectMode("LIVE"));
        assertEquals(ObjectMode.PUPPET, StageplayModeNames.objectMode("held"));
        assertEquals(ObjectMode.POSE, StageplayModeNames.objectMode("POSED"));
        assertEquals(ObjectMode.PUPPET, StageplayModeNames.objectMode("PUPPET"));
        for (var mode : ObjectMode.values())
            assertEquals(mode, StageplayModeNames.objectMode(StageplayModeNames.objectName(mode)));
        assertThrows(IllegalArgumentException.class, () -> StageplayModeNames.playerMode("HELD"));
        assertThrows(IllegalArgumentException.class, () -> StageplayModeNames.objectMode("FROZEN"));
    }

    @Test void switchingToPosedKeysTheSpriteAndReleasesHeldButtonsAtTheSwitch() {
        var document = scene(List.of(new PuppetCommand("go", 0, PuppetCommandKind.MOVE_TO, 300, 200, .5, 0),
                new PuppetCommand("jump", 30, PuppetCommandKind.JUMP, 0, 0, 0, 12),
                new PuppetCommand("late", 60, PuppetCommandKind.MOVE_TO, 400, 200, .5, 0)));
        var key = new ActorKey(35, 180.5, 150.25, 2, 5, Facing.LEFT, true, 1, Interpolation.HOLD);
        var posed = StageplayWorkspace.withPlayerMode(document, "hero",
                StageplayModeNames.switchToPosed(document.puppets().getFirst(), 35), key);
        var track = posed.puppets().getFirst();
        assertEquals(List.of(new PlayerModeKey(35, PlayerMode.POSED)), track.modes());
        assertEquals(List.of("go", "jump"), track.commands().stream().map(PuppetCommand::id).toList(),
                "Actions in the new Posed interval are removed");
        assertEquals(5, track.commands().get(1).holdFrames(), "The jump is released at the switch");
        assertTrue(posed.actors().getFirst().keys().contains(key));
        assertThrows(IllegalArgumentException.class, () -> StageplayModeNames.switchToPosed(track, 50));

        var back = StageplayWorkspace.withPlayerMode(posed, "hero", StageplayModeNames.handBack(track, 70),
                StageplayModeNames.handBackKey(70, 220, 160, Facing.LEFT, true));
        var handed = back.puppets().getFirst();
        assertEquals(List.of(new PlayerModeKey(35, PlayerMode.POSED), new PlayerModeKey(70, PlayerMode.LIVE)), handed.modes());
        var later = back.actors().getFirst().keys().stream().filter(k -> k.frame() == 100).findFirst().orElseThrow();
        assertEquals(220, later.x(), "Live keys after a hand-back hold its placement");
        assertEquals(Facing.LEFT, later.facing());

        var removed = StageplayWorkspace.withPlayerMode(back, "hero", StageplayModeNames.removeSwitch(handed, 35), null);
        assertTrue(removed.puppets().getFirst().modes().isEmpty(),
                "Removing the only Posed switch also drops the hand-back that no longer changes the mode");
        assertEquals(PlayerMode.LIVE, removed.playerModeAt("hero", 50));
        assertTrue(removed.actors().getFirst().keys().stream().allMatch(k -> k.animation() == 0 && k.pose() == -1));
    }
}
