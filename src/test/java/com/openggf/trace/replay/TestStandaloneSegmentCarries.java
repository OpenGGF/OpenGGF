package com.openggf.trace.replay;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.TraceFixtureRoot;
import com.openggf.tests.trace.TraceReplayTestSession;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceReplayBootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ROM-saved values a standalone segment imports once; run-chain destinations keep their own. */
class TestStandaloneSegmentCarries {
    private static final String KIS2 = "kis2/runs/kis2-full-run-all-emeralds/";
    private static final String S3K = "s3k/runs/s3k-sonic-tails-complete-emeralds/";
    private static final String S2 = "s2/runs/s2-sonic-tails-complete-emeralds/";

    private TraceReplaySessionBootstrap.ConfigSnapshot saved;
    private HeadlessTestFixture fixture;

    @BeforeEach
    void saveConfiguration() {
        saved = TraceReplaySessionBootstrap.snapshotGameplayConfig();
        SonicConfigurationService.getInstance().clearSessionOverrides();
    }

    @AfterEach
    void restoreConfiguration() {
        if (fixture != null) {
            fixture.closeHardwareTimingReplayRun();
        }
        TestEnvironment.resetAll();
        TraceReplaySessionBootstrap.restoreGameplayConfig(saved);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void knucklesInSonic2SpecialStageReturnRestoresItsSavedRingsOnce() throws Exception {
        var trace = boot(KIS2 + "seg2_ehz1", 0, 0);

        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        assertEquals(65, rings());

        GameServices.level().getLevelGamestate().setRings(3);
        TraceReplaySessionBootstrap.applyBootstrap(trace, fixture, -1);
        assertEquals(3, rings(), "nothing re-imports the bank after entry");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void stockSonic2ReturnClearsItsRings() throws Exception {
        var trace = boot(S2 + "seg4_ehz1", 0, 0);

        var carried = TraceSegmentCarriedStateImport.importAtSegmentEntry(trace, fixture.sprite());

        assertEquals(1, carried.ringCount(), "the recorder sampled a ring collected behind the title card");
        assertEquals(0, rings(), "Obj79_LoadData clears Ring_count");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void runChainDestinationKeepsItsKnucklesRings() throws Exception {
        var trace = boot(KIS2 + "seg2_ehz1", 0, 0);
        GameServices.level().getLevelGamestate().setRings(7);

        TraceReplaySessionBootstrap.applyPreparedLevelBootstrap(trace, fixture, false);

        assertEquals(7, rings());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void bonusStageKeepsTheLevelsRings() throws Exception {
        var trace = boot(S3K + "gumball", 0x13, 0);
        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        assertEquals(146, rings());
        TraceReplaySessionBootstrap.applyBonusStageEntry(trace);
        assertEquals(146, rings(), "the provider receives the imported count");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void runChainBonusStageKeepsItsLiveRings() throws Exception {
        var trace = boot(S3K + "gumball", 0x13, 0);
        GameServices.level().getLevelGamestate().setRings(7);
        TraceReplaySessionBootstrap.applyPreparedLevelBootstrap(trace, fixture, false);
        assertEquals(7, rings());
    }

    @Test
    void runChainDestinationInstallNeverReachesTheStandaloneImport() throws Exception {
        String launcher = Files.readString(Path.of("src/main/java/com/openggf/TraceSessionLauncher.java"));
        int start = launcher.indexOf("private void installRunComparator(");
        int end = launcher.indexOf("private void adoptRunDestinationProductionIterationOwner(", start);
        assertTrue(start >= 0 && end > start);
        assertFalse(launcher.substring(start, end).contains("prepareNativeS2TitleEntry("));
        assertFalse(launcher.contains("TraceSegmentCarriedStateImport"),
                "the live run owns every carried value after its first segment");
    }

    private TraceData boot(String segment, int zone, int act) throws Exception {
        var trace = TraceData.load(TraceFixtureRoot.resolve(
                Path.of("src/test/resources/traces", segment)));
        var meta = trace.metadata();
        TraceReplaySessionBootstrap.prepareConfiguration(trace, meta);
        TraceReplayTestSession.reopenForRecordedTeam(meta);
        fixture = HeadlessTestFixture.builder().withZoneAndAct(zone, act)
                .withEntryProvenance(TraceReplayBootstrap.entryProvenanceForTraceReplay(trace))
                .startPosition(meta.startX(), meta.startY()).startPositionIsCentre()
                .withFreshLevelStartLifecycle().build();
        return trace;
    }

    private static int rings() {
        return GameServices.level().getLevelGamestate().getRings();
    }
}
