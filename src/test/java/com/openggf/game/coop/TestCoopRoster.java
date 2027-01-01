package com.openggf.game.coop;

import com.openggf.control.CoopInputFrame;
import com.openggf.control.PlayerInputState;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameplayLaunchTeam;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.openggf.control.PlayerInputState.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class TestCoopRoster {
    @Test
    void flyingAndRunningMarkersShareSpaceBelowTheHudEvenAtNativeMargins() {
        var sonic = CharacterKey.SONIC;
        var roster = new CoopRoster(new GameplayLaunchTeam(sonic, List.of(sonic, sonic, sonic)), CoopSession.CameraRule.PACE);
        var hud = new CoopHud(roster);
        // On a short surface even two markers may need the same clamped row.
        assertEquals(9, hud.place(0, 200, 9, 0, 20));
        assertEquals(9, hud.place(1, 200, 9, 0, 20));
        assertTrue(hud.place(2, 32, 10, 0, 20) < 20);
        int[] rows = new int[4];
        for (int origin : new int[] {-240, 0, 40, 240}) {
            for (int y : new int[] {-20, 34, 72, 100, 160, 225}) {
                for (int i = 0; i < rows.length; i++) {
                    rows[i] = hud.place(i, Math.max(10, origin + 24) + i, y, origin, 224);
                    assertTrue(rows[i] >= (origin < 0 ? 9 : CoopHud.counterBottom(roster) + 10));
                    assertTrue(rows[i] <= (origin < 0 ? 213 : 186));
                    for (int j = 0; j < i; j++) assertTrue(Math.abs(rows[i] - rows[j]) >= 19);
                }
            }
        }
    }

    @Test
    void identicalCharactersHaveIndependentSixButtonEdgesAcrossARewind() {
        var sonic = CharacterKey.SONIC;
        var roster = new CoopRoster(new GameplayLaunchTeam(sonic, List.of(sonic, sonic, sonic)), CoopSession.CameraRule.PACE);
        assertEquals(4, roster.seats().stream().map(CoopRoster.Seat::bodyCode).distinct().count());
        var start = new CoopInputFrame(8, 4, 0x480, 0x10);
        var next = new CoopInputFrame(0, 0, 0x780, 0x70);
        roster.admit(start, roster.controls().held());
        assertTrue(roster.input(2).startPressed());
        var saved = roster.controls();
        roster.admit(next, roster.controls().held());
        List<PlayerInputState> expected = roster.seats().stream().map(s -> roster.input(s.slot())).toList();
        assertEquals(8, next.released(0, start));
        assertFalse(roster.input(2).startPressed());
        assertTrue(roster.input(2).actionPressed(X) && roster.input(2).actionPressed(Y));
        assertFalse(roster.input(2).actionPressed(Z));
        assertTrue(roster.input(3).actionPressed(A) && roster.input(3).actionPressed(C));
        assertFalse(roster.input(3).actionPressed(B));
        roster.admit(CoopInputFrame.NEUTRAL, roster.controls().held());
        roster.restoreControls(saved);
        roster.admit(next, roster.controls().held());
        assertEquals(expected, roster.seats().stream().map(s -> roster.input(s.slot())).toList());
        assertEquals(2, roster.controls().tick());
        for (int held = 0; held <= 0x7ff; held++) {
            var frame = new CoopInputFrame(0, 0, 0, held);
            assertEquals(held, CoopInputFrame.encode(frame.input(3, CoopInputFrame.NEUTRAL)));
        }
    }
}
