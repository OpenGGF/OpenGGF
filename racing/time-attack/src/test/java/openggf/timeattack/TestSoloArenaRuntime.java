package openggf.timeattack;

import com.openggf.game.arena.ArenaMode;
import com.openggf.game.arena.ArenaOptions;
import com.openggf.game.arena.MonitorRule;
import com.openggf.game.arena.RaceClock;
import com.openggf.game.arena.RaceEventResult;
import com.openggf.game.arena.RaceSignal;
import com.openggf.game.arena.TrackGeometry;
import com.openggf.mods.run.LevelStartCause;
import com.openggf.mods.run.PlayerPose;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunStep;
import com.openggf.mods.run.TrackKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Solo arenas (Time Attack v2, design D19): native-GO clock, chosen laps, mod-owned bests, relaunch. */
class TestSoloArenaRuntime {
    private static final PlayerPose POSE = new PlayerPose(100, 100, 0, false, false, 2, false);

    private static TimeAttackRuntime armed(Path dir, int laps, boolean items) {
        var runtime = new TimeAttackRuntime(new GhostStore(dir), dir.resolve("id"), () -> false);
        runtime.armForLaunch(TimeAttackLaunchRequest.soloArena(1, "sonic", List.of(), laps, items));
        runtime.onLevelReady(new RunLevelStart(runtime.runSpec(), "fp", false, 4096, 512, LevelStartCause.LAUNCH,
                new TrackGeometry(1024, 0, 64, laps)));
        return runtime;
    }

    private static RunStep step(long ordinal, int held, boolean finished, RaceClock race) {
        return new RunStep(ordinal, held, false, POSE, finished, -1, false, race, RaceSignal.NONE, RaceEventResult.NONE);
    }

    /** Countdown steps, then {@code laps} laps of {@code lapFrames} frames; returns the next ordinal. */
    private static long race(TimeAttackRuntime runtime, int laps, int lapFrames) {
        long ordinal = 0;
        // Native countdown: the player holds right throughout, the race clock is not running.
        for (int i = 0; i < 30; i++) runtime.afterStep(step(ordinal++, 0x08, false, new RaceClock(false, 1, 0, RaceClock.Failure.NONE)));
        assertFalse(runtime.isAttemptRunning(), "a first input during the native countdown does not start the clock");
        for (int lap = 0; lap < laps; lap++) {
            for (int f = 0; f < lapFrames; f++) {
                boolean closes = f == lapFrames - 1;
                int completed = closes ? lap + 1 : lap;
                boolean finished = closes && lap == laps - 1;
                runtime.afterStep(step(ordinal++, 0x08, finished,
                        new RaceClock(!finished, Math.min(laps, completed + 1), completed, RaceClock.Failure.NONE)));
                if (lap == 0 && f == 0) assertTrue(runtime.isAttemptRunning(), "the clock starts at the native GO");
            }
        }
        return ordinal;
    }

    @Test
    void skyChaseIsTimedFromReleaseBecauseTheTornadoCarriesThePlayer() {
        assertEquals(TimeAttackAttempt.TimingRule.RELEASE, TimeAttackRuntime.timingRuleFor(TrackKind.ACT,
                CompetitionRoomSettings.Mode.TIME_ATTACK, "s2", 8, 0));
        assertEquals(TimeAttackAttempt.TimingRule.FIRST_INPUT, TimeAttackRuntime.timingRuleFor(TrackKind.ACT,
                CompetitionRoomSettings.Mode.TIME_ATTACK, "s2", 9, 0));
        assertEquals(TimeAttackAttempt.TimingRule.RELEASE, TimeAttackRuntime.timingRuleFor(TrackKind.ACT,
                CompetitionRoomSettings.Mode.COMPETITION, "s2", 8, 0));
        assertEquals(TimeAttackAttempt.TimingRule.RELEASE, TimeAttackRuntime.timingRuleFor(TrackKind.ACT,
                CompetitionRoomSettings.Mode.TIME_ATTACK, "s3k", 12, 0),
                "Doomsday flies Sonic in under object_control before release");
    }

    @Test
    void soloArenaRunsUnderTheArenaPolicyWithRaceClockTimingAndItsLapTotal(@TempDir Path dir) {
        var runtime = armed(dir, 3, false);
        var spec = runtime.runSpec();
        assertEquals(TrackKind.ARENA, spec.kind());
        assertEquals(new ArenaOptions(ArenaMode.TIME_ATTACK, 3), spec.arenaOptions());
        assertEquals(MonitorRule.OFF, spec.policy().monitors());
        assertEquals(TimeAttackAttempt.TimingRule.RACE_CLOCK,
                TimeAttackRuntime.timingRuleFor(TrackKind.ARENA, CompetitionRoomSettings.Mode.TIME_ATTACK));
        race(runtime, 3, 100);
        assertTrue(runtime.isAttemptFinished());
        assertArrayEquals(new int[]{99, 100, 100}, runtime.lapFrames());
        var hud = runtime.hudState();
        assertEquals(3, hud.competition().lapCount());
        assertTrue(hud.competition().isArena());
        assertFalse(hud.competition().isCompetition());
        assertTrue(hud.newBest(), "a solo arena finish saves a best");
    }

    @Test
    void savedBestIsKeyedByLapsAndItemsAndRacedNextTime(@TempDir Path dir) throws Exception {
        race(armed(dir, 3, false), 3, 100);
        var store = new GhostStore(dir);
        var best = store.loadBest(GhostStore.RecordKey.arena("s3k", 1, "sonic", 3, MonitorRule.OFF)).orElseThrow();
        assertEquals(TrackKind.ARENA, best.header().trackKind());
        assertEquals(299, best.header().finalTimeFrames());
        assertTrue(store.loadBest(GhostStore.RecordKey.arena("s3k", 1, "sonic", 3, MonitorRule.COMPETITION_ITEMS)).isEmpty());
        assertTrue(store.loadBest(GhostStore.RecordKey.arena("s3k", 1, "sonic", 5, MonitorRule.OFF)).isEmpty());
        assertTrue(store.loadBest("s3k", 1, 0, "sonic").isEmpty(), "Hydrocity 1 keeps its own record");

        var next = armed(dir, 3, false);
        assertEquals(299, next.hudState().bestTimeFrames(), "the record is raced next time");
        assertEquals(List.of(99, 100, 100), next.hudState().bestLapFrames());
        assertEquals(1, next.activeGhostsForTest().size());
        var panel = TimeAttackHud.layout(320, 224, next.hudState());
        assertNotNull(panel, "a solo arena draws its lap column");
        assertTrue(panel.lines().stream().anyMatch(l -> l.text().startsWith("LAP 1/3")), panel.lines().toString());
        assertTrue(panel.lines().stream().anyMatch(l -> l.text().startsWith("RECORD ")), panel.lines().toString());

        var items = armed(dir, 3, true);
        assertEquals(-1, items.hudState().bestTimeFrames(), "items on is another record");
    }

    @Test
    void arenaDeathRespawnContinuesTheAttempt(@TempDir Path dir) {
        var runtime = armed(dir, 1, false);
        runtime.afterStep(step(0, 0, false, new RaceClock(true, 1, 0, RaceClock.Failure.NONE)));
        runtime.afterStep(new RunStep(1, 0, false, POSE, false, -1, false, new RaceClock(true, 1, 0, RaceClock.Failure.NONE),
                RaceSignal.ARENA_DEATH_RESPAWN, RaceEventResult.NONE));
        runtime.onLevelReady(new RunLevelStart(runtime.runSpec(), "fp", false, 4096, 512,
                LevelStartCause.ARENA_DEATH_RESPAWN, new TrackGeometry(1024, 0, 64, 1)));
        assertTrue(runtime.isAttemptRunning());
        runtime.afterStep(step(2, 0, true, new RaceClock(false, 1, 1, RaceClock.Failure.NONE)));
        assertTrue(runtime.isAttemptFinished());
        assertArrayEquals(new int[]{2}, runtime.lapFrames());
    }

    @Test
    void retryLeavesAndAsksForARelaunchAndAFinishLeavesAfterItsLinger(@TempDir Path dir) {
        var runtime = armed(dir, 1, false);
        int[] leaves = {0};
        RunHandle handle = new RunHandle() {
            @Override public void retry() { throw new UnsupportedOperationException("Arena runs cannot retry"); }
            @Override public void leave() { leaves[0]++; }
            @Override public void spectate(boolean active, int dx, int dy) { }
            @Override public boolean isActive() { return true; }
        };
        runtime.attachHandle(handle);
        runtime.requestRetry();
        assertEquals(1, leaves[0]);
        assertTrue(runtime.consumeRelaunchRequested());
        assertFalse(runtime.consumeRelaunchRequested());

        var finished = armed(dir, 1, false);
        finished.attachHandle(handle);
        race(finished, 1, 50);
        assertTrue(finished.isAttemptFinished());
        var input = new com.openggf.mods.run.RunInput() {
            @Override public com.openggf.control.LogicalInputSnapshot input() { return null; }
            @Override public boolean keyDown(int key) { return false; }
            @Override public boolean keyPressed(int key) { return false; }
        };
        for (int i = 0; i < TimeAttackRuntime.ARENA_FINISH_LINGER_FRAMES; i++) finished.admitStep(input);
        assertEquals(2, leaves[0], "the finished race returns to the menu after its result has been shown");
        finished.onRunEnded(com.openggf.mods.run.RunEndReason.LEFT);
        assertTrue(finished.consumeLastRunFinished());
    }

    @Test
    void leaveConfirmationDoesNotAlsoRetry(@TempDir Path dir) {
        var runtime = armed(dir, 1, false);
        int[] leaves = {0};
        runtime.attachHandle(new RunHandle() {
            @Override public void retry() { fail(); }
            @Override public void leave() { leaves[0]++; }
            @Override public void spectate(boolean active, int dx, int dy) { }
            @Override public boolean isActive() { return true; }
        });
        runtime.setRetryKey(() -> com.openggf.mods.scene.SceneKeys.SPACE);
        record Press(int code, com.openggf.control.LogicalInputSnapshot input)
                implements com.openggf.mods.run.RunInput {
            public boolean keyDown(int key) { return key == code; }
            public boolean keyPressed(int key) { return key == code; }
        }
        var idle = com.openggf.control.PlayerInputState.neutral();
        var start = com.openggf.control.PlayerInputState.of(0, 0, 0, 0, true, true);
        int down = com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
        var choose = com.openggf.control.PlayerInputState.of(down, down, 0, 0, false, false);
        var accept = com.openggf.control.PlayerInputState.of(0, 0, 1, 1, false, false);
        runtime.admitStep(new Press(-1, com.openggf.control.LogicalInputSnapshot.ofPlayers(start, idle)));
        runtime.admitStep(new Press(-1, com.openggf.control.LogicalInputSnapshot.ofPlayers(choose, idle)));
        runtime.admitStep(new Press(com.openggf.mods.scene.SceneKeys.SPACE,
                com.openggf.control.LogicalInputSnapshot.ofPlayers(accept, idle)));
        assertEquals(1, leaves[0]);
        assertFalse(runtime.consumeRelaunchRequested());
    }

    @Test
    void soloArenaMenuRestartsOrLeavesWithoutChatOrADnfQuestion() {
        var menu = new openggf.timeattack.mp.RaceLobbyScreen.RaceMenu(true);
        assertEquals(List.of("Restart race", "Leave race"), menu.rows().stream()
                .map(r -> ((openggf.timeattack.mp.RaceLobbyScreen.Action) r).label()).toList());
        assertEquals(openggf.timeattack.mp.RaceLobbyScreen.RaceMenu.Outcome.RETRY, menu.update(false, false, true, false));
        menu.update(false, true, false, false);
        assertEquals(openggf.timeattack.mp.RaceLobbyScreen.RaceMenu.Outcome.FORFEIT, menu.update(false, false, true, false));
    }
}
