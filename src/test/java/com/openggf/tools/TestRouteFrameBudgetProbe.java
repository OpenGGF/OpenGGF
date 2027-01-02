package com.openggf.tools;

import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameMode;
import org.junit.jupiter.api.Test;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestRouteFrameBudgetProbe {
    @Test
    void verifiesThePlayedBoardAndRewardSetBeforeAcceptingAVisit() {
        var eighth = RouteFrameBudgetProbe.specialRequest("s3k", "super-8");
        RouteFrameBudgetProbe.checkLayout(eighth, 7, EmeraldRewardKind.SUPER_EMERALD);
        assertThrows(IllegalStateException.class, () ->
                RouteFrameBudgetProbe.checkLayout(eighth, 7, EmeraldRewardKind.CHAOS_EMERALD));
        assertThrows(IllegalStateException.class, () ->
                RouteFrameBudgetProbe.checkLayout(null, 1, EmeraldRewardKind.CHAOS_EMERALD));
        RouteFrameBudgetProbe.checkLayout(RouteFrameBudgetProbe.specialRequest("scd", "secret"),
                7, EmeraldRewardKind.CHAOS_EMERALD);
        assertThrows(IllegalArgumentException.class, () -> RouteFrameBudgetProbe.specialRequest("scd", "8"));
        assertThrows(IllegalArgumentException.class, () -> RouteFrameBudgetProbe.specialRequest("s1", "7"));
        assertThrows(IllegalArgumentException.class, () -> RouteFrameBudgetProbe.specialRequest("s2", "super-1"));
        assertThrows(IllegalArgumentException.class, () -> RouteFrameBudgetProbe.specialRequest("s3k", "0"));
    }

    @Test
    void refusesASuperEmeraldVisitThatCannotReturnToItsHost() {
        var error = assertThrows(IllegalArgumentException.class, () -> RouteFrameBudgetProbe.main(new String[] {
                "--opening", "--game", "s3k", "--zone", "0", "--act", "0", "--frames", "3600",
                "--enter", "SPECIAL_STAGE", "--special-layout", "super-2", "--frame-log", "unused.csv"
        }));
        assertEquals("Super Emerald visits require --zone 23 --act 1 (the sanctuary)", error.getMessage());
    }

    @Test
    void jumpingOpeningDeliversARealButtonEdgeThroughTheRecordedInputPath() {
        var previous = RouteFrameBudgetProbe.openingInput(0, true, null);
        int held = 0;
        int presses = 0;
        for (int frame = 1; frame <= 81; frame++) {
            var current = RouteFrameBudgetProbe.openingInput(frame, true, null);
            var player = RecordedInputSnapshots.fromBk2(current, previous).player1();
            assertEquals(INPUT_RIGHT, player.heldMask() & INPUT_RIGHT);
            if ((player.heldMask() & INPUT_JUMP) != 0) held++;
            if ((player.pressedMask() & INPUT_JUMP) != 0) presses++;
            previous = current;
        }
        assertEquals(21, held);
        assertEquals(1, presses);
        var control = RouteFrameBudgetProbe.openingInput(0, false, null);
        assertEquals(INPUT_RIGHT, RecordedInputSnapshots.fromBk2(control, null).player1().heldMask());
        var neutral = RouteFrameBudgetProbe.openingInput(59, false, GameMode.SPECIAL_STAGE);
        assertEquals(0, RecordedInputSnapshots.fromBk2(neutral, null).player1().heldMask());
    }
}
