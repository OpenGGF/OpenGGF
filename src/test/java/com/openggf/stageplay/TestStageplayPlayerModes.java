package com.openggf.stageplay;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static com.openggf.stageplay.StageplayDocument.*;
import static org.junit.jupiter.api.Assertions.*;

/** Live players switch to Posed and back at keys; v9 documents still load with no switches. */
class TestStageplayPlayerModes {
    private static final JsonMapper JSON = new JsonMapper();

    private static ActorKey live(int frame, double x, double y) {
        return new ActorKey(frame, x, y, 0, -1, Facing.RIGHT, true, 1, Interpolation.HOLD);
    }
    private static ActorKey posed(int frame, double x, double y) {
        return new ActorKey(frame, x, y, 4, 2, Facing.LEFT, true, 1.5, Interpolation.LINEAR);
    }
    private static StageplayDocument scene(List<ActorKey> keys, List<PuppetCommand> commands, List<PlayerModeKey> modes) {
        return StageplayDocument.empty("s2", 0, 0, 0, 0, 320, 224).withSet(new SetSource("s2", 0, 0, "", ""))
                .withDurationFrames(200)
                .withActors(List.of(new Actor("hero", "Hero", "s2", "sonic", keys)))
                .withPuppets(List.of(new PuppetTrack("hero", true, 0, commands, modes)));
    }
    private static List<PlayerModeKey> posedBetween(int from, int to) {
        return List.of(new PlayerModeKey(from, PlayerMode.POSED), new PlayerModeKey(to, PlayerMode.LIVE));
    }

    @Test void switchesAlternateFromLiveAndNeedAKeyAtTheirFrame() {
        assertThrows(IllegalArgumentException.class, () -> new PuppetTrack("hero", true, 0, List.of(),
                List.of(new PlayerModeKey(10, PlayerMode.LIVE))), "The first switch must leave Live");
        assertThrows(IllegalArgumentException.class, () -> new PuppetTrack("hero", true, 0, List.of(),
                List.of(new PlayerModeKey(10, PlayerMode.POSED), new PlayerModeKey(10, PlayerMode.LIVE))));
        assertThrows(IllegalArgumentException.class, () -> new PuppetTrack("hero", true, 0, List.of(),
                List.of(new PlayerModeKey(10, PlayerMode.POSED), new PlayerModeKey(20, PlayerMode.POSED))));
        assertThrows(IllegalArgumentException.class, () -> scene(List.of(live(0, 100, 200), posed(50, 120, 180)),
                List.of(), posedBetween(50, 80)), "A hand-back needs the player's key at its frame");

        var document = scene(List.of(live(0, 100, 200), posed(50, 120, 180), posed(60, 140, 170), live(80, 150, 190)),
                List.of(), posedBetween(50, 80));
        var track = document.puppets().getFirst();
        assertEquals(PlayerMode.LIVE, document.playerModeAt("hero", 49));
        assertEquals(PlayerMode.POSED, document.playerModeAt("hero", 50));
        assertEquals(PlayerMode.POSED, document.playerModeAt("hero", 79));
        assertEquals(PlayerMode.LIVE, document.playerModeAt("hero", 80));
        assertTrue(track.handsBackAt(80));
        assertFalse(track.handsBackAt(50));
        assertEquals(50, track.nextSwitch(0, 200));
        assertEquals(80, track.nextSwitch(50, 200));
        assertEquals(200, track.nextSwitch(80, 200));
    }

    @Test void posedKeysAreFreeButLiveKeysOnlyMoveAtEntriesAndHandBacks() {
        assertThrows(IllegalArgumentException.class, () -> scene(List.of(live(0, 100, 200), posed(40, 120, 180)),
                List.of(), List.of()), "A key in a Live interval cannot hand-key a pose");
        assertThrows(IllegalArgumentException.class, () -> scene(List.of(live(0, 100, 200), posed(50, 120, 180),
                live(80, 150, 190), live(90, 160, 190)), List.of(), posedBetween(50, 80)),
                "A Live key after the hand-back keeps the hand-back placement");
        assertDoesNotThrow(() -> scene(List.of(live(0, 100, 200), posed(50, 120, 180), live(80, 150, 190),
                live(90, 150, 190)), List.of(), posedBetween(50, 80)));
    }

    @Test void liveActionsAndHeldButtonsStayOutOfPosedIntervals() {
        var keys = List.of(live(0, 100, 200), posed(50, 120, 180), live(80, 150, 190));
        assertThrows(IllegalArgumentException.class, () -> scene(keys,
                List.of(new PuppetCommand("go", 60, PuppetCommandKind.MOVE_TO, 300, 190, .5, 0)), posedBetween(50, 80)));
        assertThrows(IllegalArgumentException.class, () -> scene(keys,
                List.of(new PuppetCommand("jump", 45, PuppetCommandKind.JUMP, 0, 0, 0, 12)), posedBetween(50, 80)),
                "A held jump cannot continue into Posed");
        assertDoesNotThrow(() -> scene(keys, List.of(new PuppetCommand("jump", 30, PuppetCommandKind.JUMP, 0, 0, 0, 12),
                new PuppetCommand("go", 80, PuppetCommandKind.MOVE_TO, 300, 190, .5, 0)), posedBetween(50, 80)));
    }

    @Test void posedIntervalsSampleTheirHandKeysAndLiveIntervalsHoldPlacement() {
        var document = scene(List.of(live(0, 100, 200), posed(50, 120, 180), posed(60, 140, 170), live(80, 150, 190)),
                List.of(), posedBetween(50, 80));
        var mid = StageplayTimeline.sample(document, 55).actors().getFirst();
        assertEquals(130, mid.x(), 1e-9);
        assertEquals(175, mid.y(), 1e-9);
        assertEquals(2, mid.pose());
        assertEquals(150, StageplayTimeline.sample(document, 90).actors().getFirst().x(), 1e-9);
    }

    @Test void versionNineDocumentsLoadWithNoSwitchesAndWriteAsCurrent() throws IOException {
        var document = scene(List.of(live(0, 100, 200)),
                List.of(new PuppetCommand("go", 0, PuppetCommandKind.MOVE_TO, 300, 200, .5, 0)), List.of());
        var tree = (ObjectNode) JSON.readTree(StageplayStore.encode(document));
        assertEquals(VERSION, tree.path("version").intValue());
        tree.put("version", PREVIOUS_VERSION);
        ((ObjectNode) tree.path("puppets").get(0)).remove("modes");
        var upgraded = StageplayStore.decode(JSON.writeValueAsBytes(tree));
        assertEquals(document, upgraded);
        assertEquals(VERSION, upgraded.version());

        ((ObjectNode) tree.path("puppets").get(0)).putArray("modes");
        assertThrows(IOException.class, () -> StageplayStore.decode(JSON.writeValueAsBytes(tree)),
                "Version 9 had no mode switches");
        var current = (ObjectNode) JSON.readTree(StageplayStore.encode(document));
        ((ObjectNode) current.path("puppets").get(0)).remove("modes");
        assertThrows(IOException.class, () -> StageplayStore.decode(JSON.writeValueAsBytes(current)),
                "Version 10 requires the complete shape");
    }

    @Test void switchedDocumentsRoundTripThroughTheStore() throws IOException {
        var document = scene(List.of(live(0, 100, 200), posed(50, 120, 180), live(80, 150, 190)),
                List.of(new PuppetCommand("go", 0, PuppetCommandKind.MOVE_TO, 300, 200, .5, 0)), posedBetween(50, 80));
        assertEquals(document, StageplayStore.decode(StageplayStore.encode(document)));
    }
}
