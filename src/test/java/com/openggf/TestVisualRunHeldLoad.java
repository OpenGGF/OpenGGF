package com.openggf;

import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission;
import com.openggf.game.session.SessionManager;
import com.openggf.level.NativeLevelLoadAccess;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.TraceFixtureRoot;
import com.openggf.tests.trace.runs.VisualRunReplayHarness;
import com.openggf.trace.TraceRunManifest;
import com.openggf.trace.replay.runs.TraceRunPlaybackCoordinator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_3K)
class TestVisualRunHeldLoad {
    @AfterEach
    void tearDown() {
        VisualRunReplayHarness.tearDown();
    }

    @ParameterizedTest
    @CsvSource({"s3k-sonic-tails-complete-emeralds, special_stage",
            "s3k-tails-full-chain-all-emeralds, bonus_stage",
            "s3k-knuckles-complete-superemeralds, special_stage"})
    void initialFramingAndStageReturnsKeepTheSharedMovieClock(String movie, String interior) throws Exception {
        Path dir = TraceFixtureRoot.resolve(Path.of("src/test/resources/traces/s3k/runs", movie));
        var segments = TraceRunManifest.load(dir.resolve("run_manifest.json")).segments();
        var stage = segments.stream().filter(member -> interior.equals(member.kind())).findFirst().orElseThrow();
        int index = segments.indexOf(stage) + 1;
        var destination = segments.get(index);
        assertEquals("level", destination.kind());
        // Sonic starts in the plane scene. Tails needs the V-int clock
        // through results for Gumball's first random draw. Knuckles dies
        // within the return level and must reload without an extra wait.
        int end = destination.bk2FrameOffset() + destination.traceFrameCount();
        var result = VisualRunReplayHarness.replay(dir, new VisualRunReplayHarness.Stop(end + 1_000, index, true));
        assertEquals(VisualRunReplayHarness.Outcome.REACHED_SEGMENT, result.outcome(), result::toString);
        assertEquals(index, result.currentSegmentIndex());
        assertEquals(end, result.sharedCursor());
    }

    @Test
    void namedAdvanceOpenedDuringProductionOwnsItsFirstHeldRow() throws Exception {
        var opening = new VisualRunReplayHarness.FrameObserver() {
            boolean opened;

            @Override
            public void afterOuterFrame(VisualRunReplayHarness.FrameView frame) {
                var session = TraceSessionLauncher.active();
                if (session == null || session.runCoordinatorTranscript().isEmpty()) return;
                var level = GameServices.level();
                var loads = SessionManager.getCurrentGameplayMode().runLevelLoads();
                long generation = level.getCompletedProductionLoadGeneration();
                int zone = level.getCurrentZone();
                int act = level.getCurrentAct() + 1;

                // A fade opens the destination title between the launcher's
                // pre-production snapshot and the all-mode ownership check.
                session.beforeProductionIteration();
                NativeLevelLoadAccess.beginRepresentedTimingRun(level, phase -> {
                    assertEquals(NativeLevelLoadPhaseAdmission.Phase.DISPLAY_CLEAR, phase.phase());
                    return NativeLevelLoadPhaseAdmission.Decision.HOLD;
                });
                try (var ignored = NativeLevelLoadAccess.beginModeSwitchLoad(level, zone, act)) {
                    loads.markNamedAdvance(level, zone, act);
                    level.loadZoneAndActAtFreshTitleCardBoundary(zone, act);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                session.afterProductionIteration();
                assertTrue(loads.holdsTitleRow(level));
                assertEquals(generation, level.getCompletedProductionLoadGeneration());
                session.runAdvanceTickIfActive(GameMode.LEVEL, GameServices.playbackDebug().getCursorFrame());
                opened = true;
            }
        };
        var result = VisualRunReplayHarness.replay(
                TraceFixtureRoot.resolve(Path.of("src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds")),
                VisualRunReplayHarness.stopAfterSegment(0), opening);
        assertTrue(opening.opened);
        assertEquals(TraceRunPlaybackCoordinator.Phase.CURRENT_SEGMENT, result.phase());
    }
}
