package com.openggf.trace.replay;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.TraceFixtureRoot;
import com.openggf.tests.trace.TraceReplayTestSession;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceFixtures;
import com.openggf.trace.TraceReplayBootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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
    @RequiresRom(SonicGame.SONIC_2)
    void starPostReturnRestoresItsSavedCollisionPath() throws Exception {
        var trace = boot(S2 + "seg10_cpz2", 1, 1);
        fixture.sprite().setTopSolidBit((byte) 0x0C);
        fixture.sprite().setLrbSolidBit((byte) 0x0D);
        TraceSegmentCarriedStateImport.importAtSegmentEntry(trace, fixture.sprite());
        assertPath(0x0E, 0x0F);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void runChainStarPostReturnKeepsItsCollisionPath() throws Exception {
        var trace = boot(S2 + "seg10_cpz2", 1, 1);
        fixture.sprite().setTopSolidBit((byte) 0x0C);
        fixture.sprite().setLrbSolidBit((byte) 0x0D);
        TraceReplaySessionBootstrap.applyPreparedLevelBootstrap(trace, fixture, false);
        assertPath(0x0C, 0x0D);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void deathRestartImportsNoCollisionPath() throws Exception {
        var trace = boot(S2 + "seg26_scz1", 8, 0);
        fixture.sprite().setTopSolidBit((byte) 0x0E);
        fixture.sprite().setLrbSolidBit((byte) 0x0F);
        TraceSegmentCarriedStateImport.importAtSegmentEntry(trace, fixture.sprite());
        assertPath(0x0E, 0x0F);
    }

    private void assertPath(int top, int lrb) {
        assertEquals(top, fixture.sprite().getTopSolidBit());
        assertEquals(lrb, fixture.sprite().getLrbSolidBit());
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
        // Only the standalone start import writes rings; the entry hands on the live count.
        TraceReplaySessionBootstrap.applyBonusStageEntry(trace);
        assertEquals(7, rings());
    }

    @ParameterizedTest
    @CsvSource({"13,0,true,false", "13,1,false,false", "14,0,false,false", "18,1,false,false",
            "19,0,true,true", "20,0,true,true", "21,0,false,false", "22,1,true,false", "23,1,true,false"})
    void savedShieldUsesTheNativePowerupLoadGate(int zone, int act, boolean fallback, boolean primary) {
        assertEquals(fallback ? ShieldType.FIRE : null,
                TraceSegmentCarriedStateImport.savedShieldForLoad(zone, act,
                        Map.of("saved_status_secondary", 0, "saved2_status_secondary", 0x13)));
        assertEquals(primary ? ShieldType.LIGHTNING : null,
                TraceSegmentCarriedStateImport.savedShieldForLoad(zone, act,
                        Map.of("saved_status_secondary", 0x21)));
    }

    @Test
    void onlyTheNativeWinningSavedByteSuppliesAnElementalShield() {
        assertNull(TraceSegmentCarriedStateImport.savedShieldForLoad(11, 1,
                Map.of("saved_status_secondary", 0x21, "saved2_status_secondary", 0x13)));
        assertEquals(ShieldType.LIGHTNING, TraceSegmentCarriedStateImport.savedShieldForLoad(0x14, 0,
                Map.of("saved_status_secondary", 0x21, "saved2_status_secondary", 0x13)));
        assertEquals(ShieldType.LIGHTNING, TraceSegmentCarriedStateImport.savedShieldForLoad(0x14, 0,
                Map.of("saved_status_secondary", 0x21, "saved2_status_secondary", 0x113)));
        assertNull(TraceSegmentCarriedStateImport.savedShieldForLoad(11, 1,
                Map.of("saved2_status_secondary", 0x13)));
        assertEquals(ShieldType.FIRE, TraceSegmentCarriedStateImport.savedShieldForLoad(11, 1,
                Map.of("saved_status_secondary", 1, "saved2_status_secondary", 0x13)));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void deathEggSanctuaryEntryRestoresItsSavedFireShieldOnceWithoutAct3() throws Exception {
        var trace = boot(S3K + "dez23_6", 23, 1);
        assertEquals(0, trace.metadata().levelEntryRam().get("act3_flag"));

        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        assertEquals(ShieldType.FIRE, fixture.sprite().getShieldType());

        fixture.sprite().removeShield();
        TraceReplaySessionBootstrap.applyBootstrap(withoutHardwareTiming(trace), fixture, -1);
        assertNull(fixture.sprite().getShieldType(), "bootstrap does not restore it a second time");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void runChainDestinationKeepsItsLiveShield() throws Exception {
        var trace = boot(S3K + "dez23_6", 23, 1);
        fixture.sprite().giveShield(ShieldType.LIGHTNING);

        TraceReplaySessionBootstrap.applyPreparedLevelBootstrap(withoutHardwareTiming(trace), fixture, false);

        assertEquals(ShieldType.LIGHTNING, fixture.sprite().getShieldType());
    }

    @Test
    void pachinkoPrimarySavedShieldPreemptsTheSaved2Fallback() throws Exception {
        var trace = TraceData.load(TraceFixtureRoot.resolve(
                Path.of("src/test/resources/traces", S3K + "pachinko")));
        var ram = trace.metadata().levelEntryRam();
        assertEquals(0x21, ram.get("saved_status_secondary"));
        assertEquals(0x21, ram.get("saved2_status_secondary"));
        assertEquals(ShieldType.LIGHTNING, TraceSegmentCarriedStateImport.savedShieldForLoad(0x14, 0, ram));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void pachinkoRestoresItsPrimaryLightningShieldOnce() throws Exception {
        var trace = boot(S3K + "pachinko", 0x14, 0);

        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        TraceReplaySessionBootstrap.applyBonusStageEntry(trace);
        assertEquals(ShieldType.LIGHTNING, fixture.sprite().getShieldType());

        fixture.sprite().removeShield();
        TraceReplaySessionBootstrap.applyBootstrap(withoutHardwareTiming(trace), fixture, -1);
        assertNull(fixture.sprite().getShieldType(), "bootstrap does not restore it a second time");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void runChainPachinkoKeepsTheShieldItsPredecessorSupplied() throws Exception {
        var trace = boot(S3K + "pachinko", 0x14, 0);
        fixture.sprite().giveShield(ShieldType.BUBBLE);

        TraceReplaySessionBootstrap.applyPreparedLevelBootstrap(withoutHardwareTiming(trace), fixture, false);
        TraceReplaySessionBootstrap.applyBonusStageEntry(trace);

        assertEquals(ShieldType.BUBBLE, fixture.sprite().getShieldType());
    }

    private static TraceData withoutHardwareTiming(TraceData trace) {
        var frames = IntStream.range(0, trace.frameCount()).mapToObj(trace::getFrame).toList();
        return TraceFixtures.trace(trace.metadata(), frames);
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
