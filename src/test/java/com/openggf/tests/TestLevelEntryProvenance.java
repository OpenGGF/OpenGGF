package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.LevelState;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.LevelEntryProvenance;
import com.openggf.game.sonic3k.Sonic3kBootstrapResolver;
import com.openggf.game.sonic3k.Sonic3kLoadBootstrap;
import com.openggf.game.sonic3k.objects.AizPlaneIntroInstance;
import com.openggf.game.sonic3k.objects.LevelIntroPlayerRunInstance;
import com.openggf.level.LevelContinuationCarry;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceFixtures;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceReplayBootstrap;
import com.openggf.trace.replay.TraceReplaySessionBootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class TestLevelEntryProvenance {
    private HeadlessTestFixture fixture;
    private final TraceReplaySessionBootstrap.ConfigSnapshot saved =
            TraceReplaySessionBootstrap.snapshotGameplayConfig();

    @AfterEach void restore() {
        // These checks stop at setup, before driving the movie's timing edges.
        // Abort the bounded replay and immediately destroy its owning context.
        if (fixture != null) fixture.abortHardwareTimingReplayRun();
        TestEnvironment.resetAll();
        TraceReplaySessionBootstrap.restoreGameplayConfig(saved);
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void declaredNativeLoadKeepsTheRomStartHistoryAndIgnoresDescriptiveCoordinates() throws Exception {
        var trace = TraceData.load(Path.of("src/test/resources/traces/kis2/ehz1"));
        TraceReplaySessionBootstrap.prepareConfiguration(trace, trace.metadata());
        com.openggf.tests.trace.TraceReplayTestSession.reopenForRecordedTeam(trace.metadata());
        // The recorder observed a start-table load (Last_star_pole_hit clear at
        // LevelSizeLoad, s2.asm:14774-14792), and the native title-card prelude
        // replays the frames to row 0, so the production load owns placement.
        assertEquals(LevelEntryProvenance.NATIVE_LEVEL_START,
                TraceReplayBootstrap.entryProvenanceForTraceReplay(trace));
        assertFalse(TraceReplayBootstrap.shouldApplyMetadataStartPositionForTraceReplay(trace));
        var origin = LevelEntryProvenance.NATIVE_LEVEL_START;
        fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0)
                .withEntryProvenance(origin)
                .startPosition((short) 0x700, (short) 0x700).startPositionIsCentre().build();
        var player = fixture.sprite();
        assertEquals(0x290, player.getCentreY());
        for (short y : player.copyYHistory()) assertEquals(0x293, y & 0xFFFF);
        var beforeX = player.copyXHistory();
        var beforeY = player.copyYHistory();
        int cursor = player.historyPos();
        int cameraY = fixture.camera().getY();
        TraceReplaySessionBootstrap.applyPostLoadLevelInit(trace, origin);
        assertEquals(cameraY, fixture.camera().getY());
        GameplayTeamBootstrap.repositionRegisteredSidekicks(GameServices.module(), GameServices.level(), origin);
        assertArrayEquals(beforeX, player.copyXHistory());
        assertArrayEquals(beforeY, player.copyYHistory());
        assertEquals(cursor, player.historyPos());
        // An intentional reposition changes the body, never the native-init history.
        player.setCentreY((short) 0x500);
        GameplayTeamBootstrap.repositionRegisteredSidekicks(GameServices.module(), GameServices.level(),
                LevelEntryProvenance.POSITIONED_ENTRY);
        assertArrayEquals(beforeY, player.copyYHistory());
        assertEquals(cursor, player.historyPos());
    }

    @Test
    void timingPreludeAloneDoesNotDeclareStartTableOrReturnPlacement() throws Exception {
        var timingOnly = TraceData.load(Path.of("src/test/resources/traces/s2/ehz1_fullrun"));
        assertTrue(timingOnly.metadata().hasNativePreludeBootstrap());
        assertNull(timingOnly.metadata().levelEntryPlacementSource());
        assertEquals(LevelEntryProvenance.UNCLASSIFIED_ENTRY,
                TraceReplayBootstrap.entryProvenanceForTraceReplay(timingOnly));
        assertTrue(TraceReplayBootstrap.shouldApplyMetadataStartPositionForTraceReplay(timingOnly));

        // The separate placement observation identifies the native checkpoint path.
        var restored = TraceData.load(Path.of(
                "src/test/resources/traces/s2/runs/s2-ehz-halfpipe-roundtrip/seg2_ehz1"));
        assertTrue(restored.metadata().hasNativePreludeBootstrap());
        assertEquals(com.openggf.trace.LevelEntryPlacementSource.STARPOST_RESTORE,
                restored.metadata().levelEntryPlacementSource());
        assertEquals(1, TraceReplayBootstrap.s2CheckpointEntryId(restored.metadata()));
        assertEquals(LevelEntryProvenance.RETURN_LEVEL_START,
                TraceReplayBootstrap.entryProvenanceForTraceReplay(restored));
        assertFalse(TraceReplayBootstrap.shouldApplyMetadataStartPositionForTraceReplay(restored));

        var observed = TraceData.load(Path.of("src/test/resources/traces/kis2/ehz1"));
        assertTrue(observed.metadata().hasNativePreludeBootstrap());
        assertEquals(com.openggf.trace.LevelEntryPlacementSource.START_TABLE,
                observed.metadata().levelEntryPlacementSource());
        assertEquals(LevelEntryProvenance.NATIVE_LEVEL_START,
                TraceReplayBootstrap.entryProvenanceForTraceReplay(observed));
    }

    @ParameterizedTest
    @CsvSource({"ssz, 0", "ddz, 1", "hpz22, 0", "dez23_8, 0"})
    @RequiresRom(SonicGame.SONIC_3K)
    void standaloneFreshAssemblyDispatchesLateZoneStartupObjects(String segment, int act) throws Exception {
        var trace = TraceData.load(Path.of(
                "src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds").resolve(segment));
        var meta = trace.metadata();
        TraceReplaySessionBootstrap.prepareConfiguration(trace, meta);
        var provenance = TraceReplayBootstrap.entryProvenanceForTraceReplay(trace);
        var expected = switch (segment) {
            case "hpz22", "dez23_8" -> LevelEntryProvenance.NATIVE_TITLELESS_CONTINUATION;
            default -> LevelEntryProvenance.NATIVE_LEVEL_START;
        };
        assertEquals(expected, provenance);
        assertFalse(TraceReplayBootstrap.shouldApplyMetadataStartPositionForTraceReplay(trace));
        fixture = HeadlessTestFixture.builder().withZoneAndAct(meta.zoneId(), act)
                .withHardwareReadinessAdmissionPolicy(trace.hardwareTimingSchedule().hasRecordedInput()
                        ? com.openggf.game.timing.HardwareReadinessAdmissionPolicy.RECORDED
                        : com.openggf.game.timing.HardwareReadinessAdmissionPolicy.LIVE)
                .withEntryProvenance(TraceReplayBootstrap.entryProvenanceForTraceReplay(trace))
                .startPosition(meta.startX(), meta.startY()).startPositionIsCentre()
                .withFreshLevelStartLifecycle().build();

        var manager = GameServices.level().getObjectManager();
        var lava = manager.activeObjectsOfType(
                com.openggf.game.sonic3k.objects.LrzBossLavaSurfaceObjectInstance.class);
        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        TraceReplaySessionBootstrap.applyBootstrap(trace, fixture, -1);

        // These owners execute in loc_6468's uncounted assembly, before LevelLoop.
        assertEquals(0, GameServices.level().getFrameCounter());
        if (expected == LevelEntryProvenance.NATIVE_TITLELESS_CONTINUATION) {
            assertTrue(manager.activeObjectsOfType(
                    com.openggf.game.sonic3k.objects.S3kFreshTitleCardOwnerObjectInstance.class).isEmpty(),
                    "loc_62B6 omits the Act 3 title owner");
        }
        switch (segment) {
            case "hpz22" -> {
                assertEquals(com.openggf.game.ShieldType.LIGHTNING, fixture.sprite().getShieldType());
                assertEquals(1, lava.size());
                assertSame(lava.getFirst(), manager.activeObjectsOfType(
                        com.openggf.game.sonic3k.objects.LrzBossLavaSurfaceObjectInstance.class).getFirst(),
                        "LRZ3_BackgroundInit's original lava surface survives both bootstrap phases");
                assertAct3RingsAreConsumedOnce(233);
            }
            case "dez23_8" -> {
                assertEquals(com.openggf.game.ShieldType.LIGHTNING, fixture.sprite().getShieldType());
                assertAct3RingsAreConsumedOnce(163);
            }
            case "ssz" -> {
                assertFalse(fixture.sprite().isControlLocked(),
                        "loc_6468 clears the initial P1 lock after Process_Sprites");
                assertEquals(0, fixture.sprite().getForcedInputMask(),
                        "The initial release clears the intro runner's held Right");

                var introRunners = manager.activeObjectsOfType(LevelIntroPlayerRunInstance.class);
                assertEquals(1, introRunners.size());
                introRunners.getFirst().update(0, fixture.sprite());
                assertTrue(fixture.sprite().isControlLocked(), "DEZ1's loc_44A26 locks P1 on dispatch");
                assertEquals(AbstractPlayableSprite.INPUT_RIGHT, fixture.sprite().getForcedInputMask());
            }
            case "ddz" -> {
                assertEquals(0x800, fixture.sprite().getGSpeed(), "loc_5D8BC installs the ending pose speed");
                assertTrue(GameServices.sprites().getRegisteredSidekicks().isEmpty(), "loc_5D8BC clears P2");
            }
            default -> throw new AssertionError(segment);
        }
    }

    private void assertAct3RingsAreConsumedOnce(int expected) {
        var state = GameServices.level().getLevelGamestate();
        var events = GameServices.module().getLevelEventProvider();
        assertEquals(0, state.getRings(), "bootstrap stages the bank for ScreenEvents");
        state.setTimerFrames(79);
        events.update();
        assertEquals(expected, state.getRings());
        assertEquals(79, state.getTimerFrames(), "entry restores only the ring bank");
        state.setRings(12);
        events.update();
        assertEquals(12, state.getRings(), "the destination consumes the bank only once");
        assertEquals(7, GameServices.gameState().getEmeraldCount());
    }

    @ParameterizedTest
    @CsvSource({"0", "missing"})
    @RequiresRom(SonicGame.SONIC_3K)
    void absentPersistenceFlagLeavesStaleRingBankUnused(String flag, @TempDir Path dir) throws Exception {
        var trace = act3Trace(dir, flag);
        var state = bootAct3Destination();
        state.setRings(12);
        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        LevelContinuationCarry.restoreCounters(GameServices.level());
        assertEquals(12, state.getRings());
        assertEquals("LIGHTNING", fixture.sprite().getShieldType().name());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void unrecordedSaved2StatusGivesNoShield(@TempDir Path dir) throws Exception {
        var trace = act3Trace(dir, "255", "");
        bootAct3Destination();
        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        assertNull(fixture.sprite().getShieldType());
    }

    @ParameterizedTest
    @CsvSource({"16,FIRE", "32,LIGHTNING", "33,LIGHTNING", "64,BUBBLE", "112,FIRE"})
    @RequiresRom(SonicGame.SONIC_3K)
    void act3FlagRestoresTheSavedElementalShield(int status, String shield, @TempDir Path dir) throws Exception {
        var trace = act3Trace(dir, "255", ",\"saved2_status_secondary\":" + status);
        bootAct3Destination();
        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        assertEquals(shield, fixture.sprite().getShieldType().name());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void recordedFlagAndRingsDoNotRequireTheTimerField(@TempDir Path dir) throws Exception {
        var trace = act3Trace(dir, "255");
        var state = bootAct3Destination();
        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        assertEquals(0, state.getRings());
        LevelContinuationCarry.restoreCounters(GameServices.level());
        assertEquals(163, state.getRings());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void preparedDestinationKeepsLiveCountersDespiteRecordedAct3Flag(@TempDir Path dir) throws Exception {
        var trace = act3Trace(dir, "255");
        var state = bootAct3Destination();
        state.setRings(12);
        TraceReplaySessionBootstrap.applyPreparedLevelBootstrap(trace, fixture, false);
        LevelContinuationCarry.restoreCounters(GameServices.level());
        assertEquals(12, state.getRings());
        assertNull(fixture.sprite().getShieldType(), "the predecessor's exit owns a run-chain shield");
    }

    private LevelState bootAct3Destination() {
        fixture = HeadlessTestFixture.builder().withZoneAndAct(23, 0)
                .withEntryProvenance(LevelEntryProvenance.NATIVE_LEVEL_START)
                .withFreshLevelStartLifecycle().build();
        return GameServices.level().getLevelGamestate();
    }

    private static TraceData act3Trace(Path dir, String flag) throws Exception {
        return act3Trace(dir, flag, ",\"saved2_status_secondary\":33");
    }

    private static TraceData act3Trace(Path dir, String flag, String saved2) throws Exception {
        var file = dir.resolve("metadata.json");
        String flagField = flag.equals("missing") ? "" : ", \"act3_flag\": " + flag;
        Files.writeString(file, """
                {"trace_schema":5,"game":"s3k","zone":"dez","zone_id":23,"act":1,
                 "level_entry_placement_source":"start_table","start_x":"0x0360","start_y":"0x0020",
                 "level_entry_ram":{"act3_ring_count":163,"saved_status_secondary":0%s%s}}
                """.formatted(flagField, saved2));
        return TraceFixtures.trace(TraceMetadata.load(file), List.of(TraceFixtures.frameWithCounters(0, 0)));
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void shrineLockSurvivesInitialPlayableAssemblyAndNativeReanchoring() throws Exception {
        var trace = TraceData.load(Path.of(
                "src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds/dez23_2"));
        var meta = trace.metadata();
        TraceReplaySessionBootstrap.prepareConfiguration(trace, meta);
        fixture = HeadlessTestFixture.builder().withZoneAndAct(meta.zoneId(), 1)
                .withHardwareReadinessAdmissionPolicy(trace.hardwareTimingSchedule().hasRecordedInput()
                        ? com.openggf.game.timing.HardwareReadinessAdmissionPolicy.RECORDED
                        : com.openggf.game.timing.HardwareReadinessAdmissionPolicy.LIVE)
                .withEntryProvenance(TraceReplayBootstrap.entryProvenanceForTraceReplay(trace))
                .startPosition(meta.startX(), meta.startY()).startPositionIsCentre()
                .withFreshLevelStartLifecycle().build();
        TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
        TraceReplaySessionBootstrap.applyBootstrap(trace, fixture, -1);
        var tails = GameServices.sprites().getRegisteredSidekicks().getFirst();
        // sub_90A4C (sonic3k.asm:197928-197936) writes both native participants.
        assertEquals(0x1640, tails.getCentreX());
        assertEquals(0x3A3, tails.getCentreY());
        assertTrue(tails.isObjectControlSuppressesMovement());
        GameplayTeamBootstrap.repositionRegisteredSidekicks(GameServices.module(), GameServices.level(),
                LevelEntryProvenance.NATIVE_LEVEL_START);
        assertEquals(0x1640, tails.getCentreX());
        assertEquals(0x3A3, tails.getCentreY());
        // A caller explicitly choosing positioned entry does move the whole
        // team, even if a cold intro had acquired the old sidekick body.
        var history = fixture.sprite().copyYHistory();
        GameplayTeamBootstrap.repositionRegisteredSidekicks(GameServices.module(), GameServices.level(),
                LevelEntryProvenance.POSITIONED_ENTRY);
        assertEquals(0x1620, tails.getCentreX());
        assertEquals(0x3A7, tails.getCentreY());
        assertArrayEquals(history, fixture.sprite().copyYHistory());
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void savedAiz1EntryLoadsWithoutThePlaneIntroWhenIntrosAreEnabled() {
        var config = GameServices.configuration();
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, false);
        fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0)
                .withEntryProvenance(LevelEntryProvenance.POSITIONED_RETURN_SPAWN)
                .startPosition((short) 0x1900, (short) 0x4C0).startPositionIsCentre()
                .withFreshLevelStartLifecycle().build();

        assertEquals(Sonic3kLoadBootstrap.Mode.SKIP_INTRO,
                Sonic3kBootstrapResolver.resolve(0, 0).mode());
        assertTrue(GameServices.level().getObjectManager()
                .activeObjectsOfType(AizPlaneIntroInstance.class).isEmpty());
        fixture.stepIdleFrames(1);
        assertFalse(fixture.sprite().isObjectControlSuppressesMovement());
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void explicitPostSpawnFixtureUsesDeclaredBodyAndPreSpawnCamera() {
        var config = com.openggf.configuration.SonicConfigurationService.getInstance();
        config.setConfigValue(com.openggf.configuration.SonicConfiguration.MAIN_CHARACTER_CODE, "tails");
        config.setConfigValue(com.openggf.configuration.SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_GUMBALL, 0)
                .withEntryProvenance(LevelEntryProvenance.POSITIONED_FRESH_SPAWN)
                .startPosition((short) 0x100, (short) 0x124).startPositionIsCentre()
                .withFreshLevelStartLifecycle().build();
        assertEquals(0x124, fixture.sprite().getCentreY());
        assertEquals(0xC0, GameServices.camera().getY());
    }
}
