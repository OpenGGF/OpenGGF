package com.openggf.trace.timing;

import com.openggf.data.RomByteReader;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Decision;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.PreparedPhase;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.openggf.trace.timing.InitializationTimingEvent.Operation.HOLD;
import static com.openggf.trace.timing.InitializationTimingEvent.Operation.RESUME;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestStandaloneInitializationTimingClosureGuard {
    @Test
    void acceptsTheFinalHoldOfAMatchedDestinationAndLeavesItPending() {
        var load = pendingDestination();
        assertFalse(load.port().verifyStandaloneLeafComplete(8, 10));
        assertEquals(Decision.HOLD, load.port().next(load.objects()));
        assertThrows(IllegalStateException.class, load.port()::verifyRunComplete);
    }

    @Test
    void rejectsAnEarlierHoldAtTheReportedEndOfTheLeaf() {
        var load = pendingDestination();
        assertThrows(IllegalStateException.class, () -> load.port().verifyStandaloneLeafComplete(8, 11));
        load.port().beginRawFrame(11);
        assertThrows(IllegalStateException.class, () -> load.port().verifyStandaloneLeafComplete(8, 11));
    }

    @Test
    void rejectsAStillOpenSourceLoadOnTheFinalRow() {
        var load = pendingDestination();
        assertThrows(IllegalStateException.class, () -> load.port().verifyStandaloneLeafComplete(9, 10));
    }

    @Test
    void onlyAHeldPresentationCanExposePendingDestinationArt() {
        var load = pendingDestination(Phase.INITIAL_PRESENTATION);
        assertTrue(load.port().verifyStandaloneLeafComplete(8, 10));
        assertEquals(Decision.HOLD, load.port().next(load.objects()));
        assertThrows(IllegalStateException.class, load.port()::verifyRunComplete);
    }

    private static PendingLoad pendingDestination() {
        return pendingDestination(Phase.INITIAL_OBJECTS);
    }

    private static PendingLoad pendingDestination(Phase phase) {
        var inputs = NativeLevelLoadInputs.fromRom(
                new RomByteReader(new byte[]{1, 2}), List.of(), List.of(2));
        var display = new PreparedPhase(1, 1, Phase.DISPLAY_CLEAR, inputs);
        var objects = new PreparedPhase(1, 2, phase, inputs);
        var port = new InitializationTimingReplayPort(new InitializationTimingSchedule(List.of(
                new InitializationTimingEvent(9, 0, 1, 1, InitializationTimingEvent.Phase.DISPLAY_CLEAR,
                        display.fingerprint(), RESUME),
                new InitializationTimingEvent(10, 0, 1, 2, InitializationTimingEvent.Phase.valueOf(phase.name()),
                        objects.fingerprint(), HOLD))));
        port.beginRawFrame(9);
        assertEquals(Decision.RESUME, port.next(display));
        port.beginRawFrame(10);
        assertEquals(Decision.HOLD, port.next(objects));
        return new PendingLoad(port, objects);
    }

    private record PendingLoad(InitializationTimingReplayPort port, PreparedPhase objects) { }
}
