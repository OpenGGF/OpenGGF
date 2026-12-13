package com.openggf;

import com.openggf.audio.AudioManagerTestDiagnostics;
import com.openggf.audio.AudioPresentationTuning;
import com.openggf.audio.AudioRules;
import com.openggf.audio.GameAudioProfile;
import com.openggf.audio.NullAudioBackend;
import com.openggf.audio.session.SmpsDriverSession;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.synth.FmCoreSelection;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.RunwayBackgroundProbe;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunSpec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;

import static com.openggf.TestHostedCartridgeHandoff.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Lifetime of the private world, retained pixels and sound graph across a real publication. */
class TestHostedRunwayLifetime {
    private final RunHandle.Destination target = new RunHandle.Destination("s3k", AIZ, 0);
    private GameplayCaptureSession session;
    private RunHandle handle;
    private RunwayBackgroundProbe probe;
    private final ArrayList<RunEndReason> returned = new ArrayList<>();

    @BeforeEach
    void open() throws Exception {
        var rom = RomTestUtils.ensureSonic2RomAvailable();
        var next = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null && next != null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        var spec = new RunSpec("s2", EHZ.zone(), EHZ.act(), "sonic", policy,
                RunArea.entryAt(EHZ.centreX(), EHZ.centreY()));
        session = new GameplayCaptureSession(settings);
        handle = openSource(session, settings, rom, spec, GameId.S3K, next, new ArrayList<>(), returned::add);
        GameServices.configuration().setSessionOverride(GameId.S2.romGame().configurationKey(), rom.getAbsolutePath());
        probe = new RunwayBackgroundProbe();
        equipRunner(handle);
        handle.startRunway(EHZ_STRIP);
        assertTrue(handle.prepareEncounter(target));
        dispatch(session, handle, INPUT_RIGHT, true);
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
    }

    @AfterEach void close() {
        if (session != null) session.close();
    }

    @Test void outgoingActorMatchesSourceShieldAfterTheWorkerRemapsItsCopy() {
        for (int i = 0; i < 60; i++) {
            probe.captureSourceShield();
            step(session, INPUT_RIGHT);
            if (probe.checkSourceShield()) return;
            session.renderFrame();
        }
        fail("no outgoing actor");
    }

    private void waitForStride() {
        for (int i = 0; i < 360 && !handle.encounterReady(); i++) {
            step(session, INPUT_RIGHT);
            session.renderFrame();
        }
        assertTrue(handle.encounterReady());
        assertTrue(probe.retainingRunner());
    }

    @Test void cancellingAfterStagingReleasesTheRunwayAndKeepsTheLiveDriver() {
        var current = liveDriver();
        waitForStride();
        handle.retry();
        step(session, 0);
        session.renderFrame();
        assertFalse(probe.retainingRunner(), "retired sky, floor and actor must be gone");
        assertSame(current, liveDriver());
        assertDoesNotThrow(current::captureSnapshot);
    }

    private SmpsDriverSession liveDriver() {
        return AudioManagerTestDiagnostics.presentationField(GameServices.audio(), "shadowSmpsSession",
                SmpsDriverSession.class);
    }

    private enum OutputChange { SAMPLE_RATE, DEVICE, REGION, FM_CORE }

    @ParameterizedTest @EnumSource(OutputChange.class)
    void changeAfterReservationRebuildsOnlySoundOnTheOldTrack(OutputChange change) throws Exception {
        var original = SessionManager.getCurrentGameplayMode();
        var first = GameServices.rom().getRom();
        var config = GameServices.configuration();
        var audio = GameServices.audio();
        waitForStride();
        assertTrue(handle.advanceEncounter(target));
        switch (change) {
            case SAMPLE_RATE -> audio.setBackend(new NullAudioBackend() {
                @Override public int outputSampleRate() { return 44_100; }
            });
            case DEVICE -> audio.setBackend(new NullAudioBackend());
            case REGION -> {
                var key = SonicConfiguration.REGION;
                config.setSessionOverride(key, "PAL".equalsIgnoreCase(config.getString(key)) ? "NTSC" : "PAL");
            }
            case FM_CORE -> {
                var key = SonicConfiguration.AUDIO_FM_CORE;
                config.setSessionOverride(key, "fast".equalsIgnoreCase(config.getString(key)) ? "accurate" : "fast");
            }
        }
        try (var hold = PreparedLevelWorkerTestSync.holdWorker()) {
            for (int i = 0; i < 30; i++) {
                step(session, INPUT_RIGHT);
                session.renderFrame();
                assertSame(original, SessionManager.getCurrentGameplayMode(), "the old world must stay playable");
                assertSame(first, GameServices.rom().getRom());
                assertTrue(handle.isActive());
                assertFalse(session.loop().resolveFadeManager().isActive());
            }
        }
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        for (int i = 0; i < 360 && original == SessionManager.getCurrentGameplayMode(); i++) {
            step(session, INPUT_RIGHT);
            session.renderFrame();
        }
        assertEquals(GameId.S3K, GameServices.module().getGameId());
        assertNotSame(original, SessionManager.getCurrentGameplayMode());
        if (change == OutputChange.SAMPLE_RATE) assertEquals(44_100, audio.outputSampleRate());
        var tuning = AudioManagerTestDiagnostics.presentationField(audio, "shadowTuning", AudioPresentationTuning.class);
        assertEquals("PAL".equalsIgnoreCase(config.getString(SonicConfiguration.REGION))
                ? SmpsSequencer.Region.PAL : SmpsSequencer.Region.NTSC, tuning.region());
        assertEquals(FmCoreSelection.fromConfig(config.getString(SonicConfiguration.AUDIO_FM_CORE)),
                liveDriver().captureSnapshot().profile().settings().fmCore());
    }

    @Test void deviceRejectingTheNewProfileAbortsWithoutSwitchingWorlds() throws Exception {
        var original = SessionManager.getCurrentGameplayMode();
        var first = GameServices.rom().getRom();
        var audio = GameServices.audio();
        var profile = audio.getAudioProfile();
        waitForStride();
        assertTrue(handle.advanceEncounter(target));
        var device = new NullAudioBackend() {
            boolean rejected;
            @Override public void setAudio(GameAudioProfile next, AudioRules rules) {
                if (next != null && next != profile) {
                    rejected = true;
                    throw new IllegalStateException("Device rejected the destination profile");
                }
            }
        };
        audio.setBackend(device);
        step(session, INPUT_RIGHT);
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        for (int i = 0; i < 360 && returned.isEmpty(); i++) {
            step(session, INPUT_RIGHT);
            session.renderFrame();
        }
        assertTrue(device.rejected);
        assertEquals(java.util.List.of(RunEndReason.ABORTED), returned);
        assertSame(original, SessionManager.getCurrentGameplayMode());
        assertSame(first, GameServices.rom().getRom());
        assertSame(profile, audio.getAudioProfile());
        assertFalse(probe.retainingRunner());
    }

    @Test void twoReadersServeTheWholeRoundTrip() throws Exception {
        var readers = GameServices.rom();
        var first = readers.getRom();
        var second = readers.getSecondaryRom("s3k");
        assertNotSame(first, second);
        try (var borrow = com.openggf.data.RomManager.forPreparedLoad(second)) {
            assertSame(second, borrow.getRom());
        }
        assertTrue(second.isOpen());
        waitForStride();
        assertTrue(handle.advanceEncounter(target));
        step(session, INPUT_RIGHT);
        assertEquals(GameId.S3K, GameServices.module().getGameId());
        assertSame(second, readers.getRom());
        assertSame(first, readers.getSecondaryRom("s2"), "return must reuse the original open reader");
        session.renderFrame();
        assertNotNull(handle.runwayJoin());
        for (int i = 0; i < 140 && handle.runwayJoin() != null; i++) {
            step(session, INPUT_RIGHT);
            session.renderFrame();
        }
        assertNull(handle.runwayJoin());
        handle.startRunway(new RunHandle.Runway(0x1100, 128, 0xD00, 0x1500, 0x1250));
        var home = new RunHandle.Destination("s2", EHZ_APPROACH);
        assertTrue(handle.prepareEncounter(home));
        dispatch(session, handle, INPUT_RIGHT, true);
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        var runner = session.player();
        for (int i = 0; i < 540 && !handle.encounterReady(); i++) {
            // Release after running down the incline to settle at the normal top speed.
            step(session, runner.getGSpeed() > runner.getMax() ? 0 : INPUT_RIGHT);
            session.renderFrame();
        }
        assertTrue(handle.advanceEncounter(home));
        step(session, INPUT_RIGHT);
        assertEquals(GameId.S2, GameServices.module().getGameId());
        assertSame(first, readers.getRom());
        assertSame(second, readers.getSecondaryRom("s3k"));
        assertTrue(first.isOpen() && second.isOpen(), "two live readers for both directions");
    }
}
