package com.openggf.game.sonic3k.competition;

import com.openggf.control.InputActionMasks;
import com.openggf.control.PlayerInputState;
import com.openggf.game.arena.ArenaMode;
import com.openggf.game.arena.ArenaOptions;
import com.openggf.game.arena.HostedArenaRequest;
import com.openggf.game.arena.RaceClock;
import com.openggf.game.sonic3k.competition.objects.CompetitionGoalObjectInstance;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

/** Hosted arena lap totals and native modes through the real ROM-backed competition world. */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kHostedArenaLapTotals {
    @ParameterizedTest
    @CsvSource({"0,1,MATCH_RACE,true", "1,3,MATCH_RACE,false", "3,9,MATCH_RACE,true",
            "0,3,TIME_ATTACK,false", "4,9,TIME_ATTACK,false", "2,1,TIME_ATTACK,false"})
    void hostedArenaFinishesExactlyAfterTheConfiguredLaps(int arenaIndex, int laps, ArenaMode mode,
            boolean items) throws Exception {
        try (var fixture = new HostedArenaFixture()) {
            byte[] recordsBefore = fixture.records.encode();
            var arena = new S3kHostedArenaSession(fixture.host,
                    new HostedArenaRequest(arenaIndex, "sonic", items, new ArenaOptions(mode, laps)), () -> {});
            var session = fixture.host.session();
            var expectedMode = mode == ArenaMode.TIME_ATTACK
                    ? S3kCompetitionSession.Mode.TIME_ATTACK : S3kCompetitionSession.Mode.MATCH_RACE;
            assertEquals(expectedMode, session.config().mode());
            assertEquals(1, session.config().participantCount());
            assertEquals(items, session.config().itemsEnabled());
            assertEquals(laps, session.totalLaps());
            assertEquals(laps, arena.geometry().lapCount());
            assertEquals(laps, fixture.host.scroll().capture().totalLaps(), "CGZ_BackgroundInit reads the same byte");
            var player = session.player(0);
            session.signalGo();
            player.setObjectControl(1); player.setSolidBits(0xC, 0xD);
            var goal = fixture.host.world().context().getObjectManager().getActiveObjects().stream()
                    .filter(CompetitionGoalObjectInstance.class::isInstance).findFirst().orElseThrow();
            // The first crossing starts lap 1; each later crossing completes a lap.
            for (int crossing = 0; crossing <= laps; crossing++) {
                assertFalse(arena.trackFinished(), "finished before crossing " + crossing);
                player.setCentre(goal.getX() - 0x40, goal.getY());
                for (int wait = 0; wait < 4; wait++) fixture.iteration(() -> arena.step(PlayerInputState.neutral()));
                player.setCentre(goal.getX() + 1, goal.getY());
                fixture.iteration(() -> arena.step(PlayerInputState.neutral()));
                assertEquals(crossing, arena.observation().race().completedLaps());
                if (crossing < laps) assertFalse(session.finished(0), "lap " + crossing + " of " + laps);
            }
            fixture.iteration(() -> arena.step(PlayerInputState.neutral()));
            assertTrue(session.finished(0));
            assertTrue(arena.trackFinished());
            assertEquals(RaceClock.Failure.NONE, arena.observation().race().failure());
            assertFalse(arena.observation().race().running());
            for (int i = 0; i < 0x100 && !arena.resultsRequested(); i++)
                fixture.iteration(() -> arena.step(PlayerInputState.neutral()));
            assertTrue(arena.resultsRequested(), "the native result wait still completes");
            assertEquals(-1, fixture.host.newRecordIndex(), "sub_37430 stays a no-op for hosted runs");
            assertArrayEquals(recordsBefore, fixture.records.encode());
            arena.close();
        }
    }

    @Test
    void hostedTimeAttackPauseOffersNoNativeSelectionExit() throws Exception {
        try (var fixture = new HostedArenaFixture()) {
            new S3kHostedArenaSession(fixture.host,
                    new HostedArenaRequest(0, "knuckles", false, new ArenaOptions(ArenaMode.TIME_ATTACK, 3)), () -> {});
            var start = PlayerInputState.of(0, 0, 0, 0, true, true);
            var b = PlayerInputState.of(0, 0, InputActionMasks.ACTION_B, InputActionMasks.ACTION_B, false, false);
            fixture.nativeStep(start);
            fixture.nativeStep(PlayerInputState.neutral());
            assertTrue(fixture.host.pause().gamePaused(), "the native pause remains a ROM path");
            fixture.nativeStep(b);
            fixture.nativeStep(PlayerInputState.neutral());
            assertEquals(S3kCompetitionPause.Exit.NONE, fixture.host.pause().pendingExit());
            assertTrue(fixture.host.pause().gamePaused(), "B does not leave a hosted Time Attack");
        }
    }

    @Test
    void timeAttackWithItemsAndOutOfRangeTotalsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new HostedArenaRequest(0, "sonic", true, new ArenaOptions(ArenaMode.TIME_ATTACK, 5)));
        assertThrows(IllegalArgumentException.class, () -> new ArenaOptions(ArenaMode.MATCH_RACE, 0));
        assertThrows(IllegalArgumentException.class, () -> new ArenaOptions(ArenaMode.MATCH_RACE, 10));
        assertEquals(ArenaOptions.DEFAULT, new HostedArenaRequest(0, "sonic", true).options());
    }

    @Test
    void nativeMenuMatchRaceKeepsFiveLaps() throws Exception {
        try (var fixture = new HostedArenaFixture()) {
            fixture.menuLaunch(false);
            var session = fixture.host.session();
            assertEquals(S3kCompetitionSession.DEFAULT_LAPS, session.config().totalLaps());
            assertEquals(5, session.totalLaps());
            assertFalse(fixture.host.hostedRun());
        }
    }
}
