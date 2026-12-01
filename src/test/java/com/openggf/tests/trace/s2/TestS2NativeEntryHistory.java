package com.openggf.tests.trace.s2;

import com.openggf.GameLoop;
import com.openggf.control.InputHandler;
import com.openggf.game.GameServices;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.TraceReplayTestSession;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceReplayBootstrap;
import com.openggf.trace.replay.TraceReplaySessionBootstrap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_2)
class TestS2NativeEntryHistory {
    @ParameterizedTest
    @CsvSource({
            "s2, s2-sonic-tails-complete-emeralds, seg7_ehz2, 0, 1",
            "s2, s2-sonic-tails-complete-emeralds, seg25_scz1, 8, 0",
            "s2, s2-sonic-tails-complete-emeralds, seg26_scz1, 8, 0",
            "s2, s2-sonic-tails-complete-emeralds, seg27_wfz1, 9, 0",
            "kis2, kis2-full-run-all-emeralds, seg8_ehz2, 0, 1",
            "kis2, kis2-full-run-all-emeralds, seg26_scz1, 8, 0",
            "kis2, kis2-full-run-all-emeralds, seg27_scz1, 8, 0",
            "kis2, kis2-full-run-all-emeralds, seg28_wfz1, 9, 0"
    })
    void nativeTitleReleaseReplaysHistory(String game, String run, String segment, int zone, int act)
            throws Exception {
        var trace = TraceData.load(Path.of("src/test/resources/traces", game, "runs", run, segment));
        var fixture = prepareNativeTitle(trace, zone, act);

        var expected = trace.preTracePlayerHistorySnapshot();
        var player = fixture.sprite();
        assertEquals((expected.historyPos() / 4 - 1) & 63, player.historyPos());
        assertArrayEquals(expected.xHistory(), player.copyXHistory());
        assertArrayEquals(expected.yHistory(), player.copyYHistory());
        assertArrayEquals(expected.inputHistory(), player.copyInputHistory());
        assertArrayEquals(expected.statusHistory(), player.copyStatusHistory());

        fixture.stepFrame(false, false, false, false, false);
        var art = GameServices.captureDynamicArtDiagnostics();
        assertTrue(art.published());
        assertEquals(0, art.frame());
    }

    @Test
    void stockCheckpointTitleCollectsFirstRingOnce() throws Exception {
        var trace = TraceData.load(Path.of("src/test/resources/traces/s2/runs/"
                + "s2-sonic-tails-complete-emeralds/seg4_ehz1"));
        prepareNativeTitle(trace, 0, 0);

        assertEquals(3, GameServices.level().getCheckpointState().getLastCheckpointIndex());
        assertEquals(1, GameServices.level().getLevelGamestate().getRings());
    }

    private static HeadlessTestFixture prepareNativeTitle(TraceData trace, int zone, int act)
            throws Exception {
        TraceReplaySessionBootstrap.prepareConfiguration(trace, trace.metadata());
        TraceReplayTestSession.reopenForRecordedTeam(trace.metadata());
        assertFalse(TraceReplayBootstrap.shouldApplyMetadataStartPositionForTraceReplay(trace));
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(zone, act)
                .withEntryProvenance(TraceReplayBootstrap.entryProvenanceForTraceReplay(trace))
                .withFreshLevelStartLifecycle()
                .build();
        assertNotNull(TraceReplaySessionBootstrap.prepareNativeS2TitleEntry(
                trace, fixture, () -> new GameLoop(new InputHandler())));
        return fixture;
    }
}
