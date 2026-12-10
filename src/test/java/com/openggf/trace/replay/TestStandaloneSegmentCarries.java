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

    @ParameterizedTest
    @CsvSource({
            "1,0,5,5,0,65,true",
            "5,1,5,5,0,65,true",
            "1,0,5,0,1,65,true",
            "1,0,0,5,0,65,false",
            "1,0,5,0,0,65,false",
            "13,1,5,5,0,65,false",
            "21,0,5,5,0,65,false",
            "1,0,5,5,0,97,false",
            "1,0,5,5,0,81,false"
    })
    void primaryBubbleNeedsTheNativeLoadAndSurvivingBank(
            int zone, int act, int lastPost, int savedPost, int bonusFlag, int primary, boolean restore) {
        var ram = Map.of("saved_status_secondary", primary,
                "saved_last_star_post_hit", savedPost, "special_bonus_entry_flag", bonusFlag);
        assertEquals(restore, TraceSegmentCarriedStateImport.restoresPrimaryBubble(zone, act, lastPost, ram));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void hydrocityReturnRestoresThePrimaryBubbleShieldOnce() throws Exception {
        var trace = boot("s3k/runs/s3k-knuckles-complete-superemeralds/hcz_4", 1, 0);
        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        assertEquals(ShieldType.BUBBLE, fixture.sprite().getShieldType());

        fixture.sprite().removeShield();
        TraceReplaySessionBootstrap.applyBootstrap(withoutHardwareTiming(trace), fixture, -1);
        assertNull(fixture.sprite().getShieldType());
    }

    /**
     * loc_6A28 restores these Lightning banks natively, and Player 1's recorded
     * entry row holds the shield whatever the main character (the recorder labels
     * the Player 1 slot "sonic"). The rings the predecessor took stay consumed
     * because the kept Ring_status_table is rebuilt from its ring_consumed events,
     * so the shield cannot attract them again. It is applied once, at entry.
     */
    @ParameterizedTest
    @CsvSource({
            "s3k/runs/s3k-knuckles-complete-superemeralds/aiz_4,0,1",
            "s3k/runs/s3-knux-multibonus-ss/aiz_4,0,1",
            "s3k/runs/s3k-tails-full-chain-all-emeralds/ssz_3,11,1"
    })
    @RequiresRom(SonicGame.SONIC_3K)
    void savedLightningIsCarriedOnceFromTheRecordedEntryRow(String segment, int zone, int act)
            throws Exception {
        var trace = boot(segment, zone, act);
        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        assertEquals(ShieldType.LIGHTNING, fixture.sprite().getShieldType());

        fixture.sprite().removeShield();
        TraceReplaySessionBootstrap.applyBootstrap(withoutHardwareTiming(trace), fixture, -1);
        assertNull(fixture.sprite().getShieldType(), "nothing re-imports the shield after entry");
    }

    /** loc_69E0 restores these and the destination starts with no predecessor ring state. */
    @ParameterizedTest
    @CsvSource({
            "s3k/runs/s3k-sonic-tails-complete-emeralds/dez23_6,23,1,FIRE",
            "s3k/runs/s3k-sonic-tails-complete-emeralds/pachinko,20,0,LIGHTNING"
    })
    @RequiresRom(SonicGame.SONIC_3K)
    void savedShieldIsCarriedOnce(String segment, int zone, int act, ShieldType expected) throws Exception {
        var trace = boot(segment, zone, act);
        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        assertEquals(expected, fixture.sprite().getShieldType());

        fixture.sprite().removeShield();
        TraceReplaySessionBootstrap.applyBootstrap(withoutHardwareTiming(trace), fixture, -1);
        assertNull(fixture.sprite().getShieldType(), "nothing re-imports the shield after entry");
    }

    /** Zone, act, Last_star_post_hit, primary, Saved2, carried shield (empty for none). */
    @ParameterizedTest
    @CsvSource({
            "0,1,7,0,33,",
            "1,0,2,33,0,",
            "20,0,0,33,33,LIGHTNING",
            "19,0,0,33,33,LIGHTNING",
            "23,1,0,0,19,FIRE",
            "23,0,0,0,19,FIRE",
            "22,0,0,0,65,BUBBLE",
            "0,1,0,0,19,",
            "24,0,0,0,19,",
            "7,0,6,17,0,FIRE",
            "1,0,3,0,65,BUBBLE",
            "21,0,0,17,17,"
    })
    void carriedShieldFollowsTheLoadAndDeclinesKeptRingState(
            int zone, int act, int lastPost, int primary, int saved2, ShieldType expected) {
        var ram = Map.of("saved_status_secondary", primary, "saved2_status_secondary", saved2,
                "saved_last_star_post_hit", lastPost, "special_bonus_entry_flag", 0);
        assertEquals(expected, TraceSegmentCarriedStateImport.carriedShieldForLoad(zone, act, lastPost, ram));
    }

    @Test
    void survivingPrimaryLightningOutranksSaved2() {
        var ram = Map.of("saved_status_secondary", 0x21, "saved2_status_secondary", 0x41,
                "saved_last_star_post_hit", 5, "special_bonus_entry_flag", 0);
        assertEquals(ShieldType.LIGHTNING, TraceSegmentCarriedStateImport.primaryShieldForLoad(1, 0, 5, ram));
        assertFalse(TraceSegmentCarriedStateImport.restoresPrimaryBubble(1, 0, 5, ram));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void preparedHydrocityReturnKeepsTheLiveShield() throws Exception {
        var trace = boot("s3k/runs/s3k-knuckles-complete-superemeralds/hcz_4", 1, 0);
        fixture.sprite().giveShield(ShieldType.FIRE);
        TraceReplaySessionBootstrap.applyPreparedLevelBootstrap(withoutHardwareTiming(trace), fixture, false);
        assertEquals(ShieldType.FIRE, fixture.sprite().getShieldType());
    }

    private static TraceData withoutHardwareTiming(TraceData trace) {
        var frames = IntStream.range(0, trace.frameCount()).mapToObj(trace::getFrame).toList();
        return TraceFixtures.trace(trace.metadata(), frames);
    }

    private static int rings() {
        return GameServices.level().getLevelGamestate().getRings();
    }
}
