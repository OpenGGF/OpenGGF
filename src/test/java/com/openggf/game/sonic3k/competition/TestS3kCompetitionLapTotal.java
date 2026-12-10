package com.openggf.game.sonic3k.competition;

import com.openggf.game.sonic3k.competition.S3kCompetitionSession.Arena;
import com.openggf.game.sonic3k.competition.S3kCompetitionSession.Config;
import com.openggf.game.sonic3k.competition.S3kCompetitionSession.Mode;
import com.openggf.game.sonic3k.competition.objects.CompetitionHudObjectInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Competition_total_laps as a configured byte: finish, HUD frame, lap table and rewind. */
class TestS3kCompetitionLapTotal {
    @ParameterizedTest @ValueSource(ints = {1, 3, 5, 9})
    void raceFinishesExactlyAfterTheConfiguredLapsAndNotBefore(int total) {
        var world = new CompetitionTestWorld(Mode.TIME_ATTACK, total);
        assertEquals(total, world.session.totalLaps());
        world.session.signalGo(); world.cross(0, true);
        for (int lap = 0; lap < total - 1; lap++) world.completeLap(0, 60);
        assertFalse(world.session.finished(0), "one lap remains");
        // The final lap's 60 native passes run with lap == total: no early finish.
        world.completeLap(0, 60);
        assertFalse(world.session.finished(0), "the finish is marked by the next native pass");
        world.session.afterFrame();
        assertTrue(world.session.finished(0));
        assertEquals(total + 1, world.session.lap(0));
        assertEquals(total * 100, world.session.timeCentiseconds(0),
                "every configured lap is booked, including laps above the native five-long table");
        var result = world.session.result().players().getFirst();
        assertTrue(result.finished());
        assertEquals(Math.max(5, total), result.lapCentiseconds().size());
        assertEquals(Collections.nCopies(total, 100), result.lapCentiseconds().subList(0, total));
        assertEquals(1, world.savedTimeAttackRecords.size(), "the session still reaches native sub_37430");
        world.step(0x78);
        assertTrue(world.results.isEmpty(), "loc_372EE waits until the $78 counter goes negative");
        world.step(1);
        assertEquals(1, world.results.size());
    }

    @Test
    void matchRaceWaitsForBothPlayersOverAThreeLapTotal() {
        var world = new CompetitionTestWorld(Mode.MATCH_RACE, 3);
        world.session.signalGo(); world.cross(0, true); world.cross(1, true);
        for (int lap = 0; lap < 3; lap++) world.completeLap(0, 30);
        world.session.afterFrame();
        assertTrue(world.session.finished(0));
        assertFalse(world.session.finished(1));
        assertFalse(world.session.finishFromLoser(1), "P2 has not completed three laps");
        for (int lap = 0; lap < 3; lap++) world.completeLap(1, 30);
        assertTrue(world.session.finishFromLoser(1));
        assertTrue(world.savedTimeAttackRecords.isEmpty());
    }

    @Test
    void timeOverUsesTheConfiguredTotal() {
        var world = new CompetitionTestWorld(Mode.TIME_ATTACK, 2);
        world.session.signalGo(); world.cross(0, true);
        world.completeLap(0, 10);
        world.session.setNativeLapTimerFrames(0, 36000);
        world.session.tickGoalTimer(0);
        assertTrue(world.session.finished(0));
        assertTrue(world.session.timeOver(0), "lap 2 of 2 has not crossed");
    }

    @Test
    void hudLapFrameFollowsLoc37092() {
        // min(current, total) by a signed byte compare, then mod 10.
        assertEquals(0, CompetitionHudObjectInstance.lapFrame(0, 5));
        assertEquals(3, CompetitionHudObjectInstance.lapFrame(3, 5));
        assertEquals(5, CompetitionHudObjectInstance.lapFrame(6, 5));
        assertEquals(1, CompetitionHudObjectInstance.lapFrame(2, 1));
        assertEquals(3, CompetitionHudObjectInstance.lapFrame(4, 3));
        assertEquals(9, CompetitionHudObjectInstance.lapFrame(9, 9));
        assertEquals(9, CompetitionHudObjectInstance.lapFrame(10, 9));
        assertEquals(8, CompetitionHudObjectInstance.lapFrame(8, 9));
        // A negative byte is below any total and keeps its unsigned value mod 10.
        assertEquals(0x80 % 10, CompetitionHudObjectInstance.lapFrame(0x80, 5));
    }

    @Test
    void rewindRoundTripsANonDefaultTotalAndItsLapTable() {
        var world = new CompetitionTestWorld(Mode.TIME_ATTACK, 9);
        world.session.signalGo(); world.cross(0, true);
        for (int lap = 0; lap < 6; lap++) world.completeLap(0, 20 + lap);
        var before = world.session.capture();
        assertEquals(9, before.totalLaps());
        assertEquals(9, before.players().getFirst().lapTimes().size());
        for (int lap = 0; lap < 3; lap++) world.completeLap(0, 40);
        world.session.afterFrame();
        var expected = world.session.capture();
        assertTrue(world.session.finished(0));
        world.session.restore(before);
        assertEquals(before, world.session.capture());
        assertFalse(world.session.finished(0));
        for (int lap = 0; lap < 3; lap++) world.completeLap(0, 40);
        world.session.afterFrame();
        assertEquals(expected, world.session.capture());
    }

    @Test
    void restoreRejectsALapTableFromAnotherTotal() {
        var nine = new CompetitionTestWorld(Mode.TIME_ATTACK, 9);
        var five = new CompetitionTestWorld(Mode.TIME_ATTACK, 5);
        var captured = five.session.capture();
        assertThrows(IllegalArgumentException.class, () -> nine.session.restore(captured));
    }

    @Test
    void configValidatesTheByteRangeAndKeepsNativeDefaults() {
        assertEquals(5, new Config(Mode.MATCH_RACE, Arena.AZURE_LAKE, true, 2).totalLaps());
        assertEquals(5, new Config(Mode.GRAND_PRIX, Arena.AZURE_LAKE, true).totalLaps());
        assertEquals(5, new Config(Mode.TIME_ATTACK, Arena.AZURE_LAKE, false, 1, 3).lapTimeSlots());
        assertEquals(9, new Config(Mode.TIME_ATTACK, Arena.AZURE_LAKE, false, 1, 9).lapTimeSlots());
        for (int bad : List.of(0, 10, -1))
            assertThrows(IllegalArgumentException.class, () -> new Config(Mode.MATCH_RACE, Arena.AZURE_LAKE, false, 1, bad));
        assertThrows(IllegalArgumentException.class, () -> new Config(Mode.GRAND_PRIX, Arena.AZURE_LAKE, true, 2, 3),
                "Grand Prix chains arenas under the native five-lap total");
    }
}
