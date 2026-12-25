package com.openggf.audio.presentation;

import com.openggf.audio.AudioBenchmarkMemoryProbe;
import com.openggf.audio.LiveCaptureAudioHandle;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.audio.output.AudioPresentationSink;
import com.openggf.audio.output.NoDeviceAudioSink;
import com.openggf.audio.presentation.AudioPresentationCommand.MusicVoiceEntry;
import com.openggf.audio.presentation.AudioPresentationCommand.ReplaceMusic;
import com.openggf.audio.presentation.AudioPresentationCommand.PushMusicOverride;
import com.openggf.audio.presentation.AudioPresentationCommand.ReplaceRawPcm;
import com.openggf.audio.presentation.AudioPresentationCommand.ResetRingAlternation;
import com.openggf.audio.presentation.AudioPresentationCommand.SampleVoiceDescriptor;
import com.openggf.audio.presentation.AudioPresentationCommand.SetSpeedMultiplier;
import com.openggf.audio.presentation.AudioPresentationCommand.StartSampleSfx;
import com.openggf.audio.presentation.AudioPresentationCommand.StopAllSfx;
import com.openggf.audio.rewind.AudioSourceDescriptor;
import com.openggf.audio.runtime.AudioFrameClock;
import com.openggf.audio.smps.SmpsCoordFlagHandlerOwner;
import com.openggf.audio.smps.SmpsCoordFlagRuntimeState;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import com.openggf.audio.session.SmpsDriverSession;
import com.openggf.audio.session.SmpsSessionTestSupport;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertFalse;

class TestAudioPresentationProducer {
    @Test
    void closeAfterStreamedDetachKeepsRetiredSnapshotsStrictAndRetiresEveryHandle() {
        StreamedMusicPort port = mock(StreamedMusicPort.class);
        AudioPresentationSourceFactory factory = streamedFactory(port);
        AudioVoiceRegistry registry = new AudioVoiceRegistry(factory, factory,
                new SmpsCoordFlagHandlerOwner(new SmpsCoordFlagRuntimeState()), ignored -> { });
        SmpsDriverSession session = spy(SmpsSessionTestSupport.installed(48_000));
        RecordingSink sink = spy(new RecordingSink(48_000, 800));
        AudioPresentationProducer producer = new AudioPresentationProducer(48_000, 60, 800, 2,
                registry, new AudioPresentationCommandQueue(registry::isRendering),
                new AudioPresentationMixer(800, registry::onVoiceFailure), sink, session);
        LiveCaptureAudioHandle capture = producer.attachCapture(60);
        var replay = producer.recordReplay(1);
        try {
            registry.apply(new ReplaceMusic(factory.streamedStockOverride(1, 0x81)));
            PresentationVoice voice = registry.orderedVoiceAt(0);
            voice.mixInto(new long[2], 1);
            assertTrue(voice.snapshot() instanceof PresentationVoiceSnapshot.Streamed);
            factory.retireStreamedMusicPort();
            port.close();
            assertThrows(IllegalStateException.class, voice::snapshot);

            producer.close();
            producer.close();

            assertTrue(producer.isClosed());
            assertThrows(IllegalStateException.class, voice::snapshot);
            assertEquals(0, registry.orderedVoiceCount());
            assertFalse(registry.hasActiveMusicMetadata());
            assertEquals(0, factory.streamedCursorCountForTesting());
            assertThrows(IllegalStateException.class,
                    () -> capture.drainPresentationFrame(new short[1600]));
            assertTrue(replay.isClosed());
            assertThrows(IllegalStateException.class, session::captureSnapshot);
            verify(sink, times(1)).close();
            verify(session, times(1)).close();
            capture.close();
            replay.close();
        } finally {
            producer.close();
            factory.retireStreamedMusicPort();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void terminalCloseAttemptsSuspendedAndLaterVoicesAfterFailureAndReentrantClose(boolean errorFirst) {
        StreamedMusicPort port = mock(StreamedMusicPort.class);
        AudioPresentationSourceFactory factory = spy(streamedFactory(port));
        AudioVoiceRegistry registry = new AudioVoiceRegistry(factory, factory,
                new SmpsCoordFlagHandlerOwner(new SmpsCoordFlagRuntimeState()), ignored -> { });
        SmpsDriverSession session = spy(SmpsSessionTestSupport.installed(48_000));
        RecordingSink sink = spy(new RecordingSink(48_000, 800));
        AudioPresentationProducer producer = new AudioPresentationProducer(48_000, 60, 800, 2,
                registry, new AudioPresentationCommandQueue(registry::isRendering),
                new AudioPresentationMixer(800, registry::onVoiceFailure), sink, session);
        LiveCaptureAudioHandle capture = producer.attachCapture(60);
        try {
            registry.apply(new ReplaceMusic(factory.streamedStockOverride(1, 0x81)));
            PresentationVoice base = registry.orderedVoiceAt(0);
            registry.apply(new PushMusicOverride(factory.streamedStockOverride(2, 0x82)));
            PresentationVoice suspended = registry.orderedVoiceAt(0);
            registry.apply(new PushMusicOverride(factory.streamedStockOverride(3, 0x83)));
            registry.orderedVoiceAt(0).mixInto(new long[2], 1);
            registry.setSfxBlocked(false);
            SampleBackedVoice raw = spy(SampleBackedVoice.oneShot(4, 0,
                    new DecodedPcm("failed-disposal", 2, 48_000, new short[] {10, 20, 30, 40}),
                    48_000, 1, 1));
            ReplaceRawPcm rawCommand = ReplaceRawPcm.fromVoice(raw, new byte[] {1, 2});
            doReturn(raw).when(factory).recreateVoice(rawCommand.voice());
            registry.apply(rawCommand);
            SampleBackedVoice last = spy(SampleBackedVoice.oneShot(5, 0,
                    new DecodedPcm("last-disposal", 2, 48_000, new short[] {30, 40, 50, 60}),
                    48_000, 1, 1));
            SampleVoiceDescriptor lastDescriptor = SampleVoiceDescriptor.fromVoice(last);
            doReturn(last).when(factory).recreateVoice(lastDescriptor);
            registry.apply(new StartSampleSfx(lastDescriptor));
            assertEquals(3, registry.orderedVoiceCount(), "active music, raw PCM and sample SFX must all be admitted");
            registry.apply(new ResetRingAlternation(false));
            registry.setPendingRestore(true);
            registry.setSfxBlocked(true);
            Throwable first = errorFirst ? new AssertionError("first stop")
                    : new IllegalStateException("first stop");
            Throwable later = errorFirst ? new IllegalStateException("later stop")
                    : new AssertionError("later stop");
            clearInvocations(port);
            doAnswer(invocation -> {
                assertTrue(producer.isClosed());
                assertThrows(IllegalStateException.class,
                        () -> capture.drainPresentationFrame(new short[1600]));
                assertEquals(0, registry.orderedVoiceCount());
                AudioPresentationSnapshot empty = registry.snapshot();
                assertTrue(empty.overrideStack().isEmpty());
                assertFalse(empty.pendingRestore());
                assertFalse(empty.sfxBlocked());
                assertTrue(empty.ringLeft());
                assertEquals(0, empty.nextVoiceId());
                producer.close();
                throw first;
            }).when(port).stop();
            doThrow(later).when(raw).stop();

            Throwable thrown = assertThrows(Throwable.class, producer::close);

            assertSame(first, thrown);
            assertArrayEquals(new Throwable[] {later}, thrown.getSuppressed());
            assertThrows(IllegalStateException.class, base::snapshot);
            assertThrows(IllegalStateException.class, suspended::snapshot);
            assertTrue(last.isComplete(), "failure must not strand later owned voices");
            assertEquals(1, factory.streamedCursorCountForTesting(),
                    "only the cursor whose physical stop failed remains for session retirement");
            assertEquals(0, registry.orderedVoiceCount());
            assertTrue(producer.isClosed());
            producer.close();
            verify(port, times(1)).stop();
            verify(raw, times(1)).stop();
            verify(last, times(1)).stop();
            verify(sink, times(1)).close();
            verify(session, times(1)).close();
            assertThrows(IllegalStateException.class, session::captureSnapshot);
            assertThrows(IllegalStateException.class,
                    () -> capture.drainPresentationFrame(new short[1600]));
        } finally {
            doNothing().when(port).stop();
            producer.close();
            factory.retireStreamedMusicPort();
            port.close();
        }
    }

    @Test
    void speakerReplacementRequestedDuringAcceptFinishesTheFrameThenNotifiesTheScene() {
        var owner = new AtomicReference<AudioPresentationProducer>();
        var notifications = new java.util.concurrent.atomic.AtomicInteger();
        RecordingSink replacement = new RecordingSink(8, 4);
        RecordingSink failing = new RecordingSink(8, 4) {
            @Override public void accept(AudioPresentationFrameView frame) {
                super.accept(frame);
                owner.get().replaceSink(replacement);
                assertEquals(0, notifications.get(), "notification waits for final packet publication");
            }
        };
        var producer = emptyProducer(8, 2, failing);
        owner.set(producer);
        producer.setScenePcmSource(new ScenePcmSource() {
            public void render(short[] pcm, int frames) { Arrays.fill(pcm, (short) 77); }
            public void onSpeakerFailure() { notifications.incrementAndGet(); }
        });
        try (var capture = producer.attachCapture(2)) {
            producer.present(1, PresentationMode.FORWARD);
            assertEquals(1, notifications.get());
            short[] pcm = new short[8];
            assertEquals(4, capture.drainPresentationFrame(pcm));
            assertArrayEquals(new short[] {77, 77, 77, 77, 77, 77, 77, 77}, pcm);
            producer.present(2, PresentationMode.FORWARD);
            assertEquals(1, replacement.acceptCount);
            assertEquals(1, notifications.get());
        } finally { producer.close(); }
    }

    /** Frames presented before anything is measured. */
    private static final int WARM_FRAMES = 10_000;
    /** Frames measured once the shape is compiled. */
    private static final int MEASURED_FRAMES = 10_000;
    /** Warm frames driven through the probe call site itself. */
    private static final int PROBE_WARM_FRAMES = 1_000;
    /** Frames per warm invocation of the measured method. */
    private static final int WARM_CHUNK_FRAMES = 100;

    @Test
    void finiteSceneMusicUsesTheSameSpeakerCaptureAndReverseHistoryPacket() {
        Fixture fixture = fixture(8, 2, constantStereo("background", 8, (short) 123, (short) -321));
        fixture.submitTone();
        fixture.producer.setHistoryArmed(true);
        fixture.producer.setScenePcmSource((target, frames) -> {
            for (int index = 0; index < frames; index++) {
                target[index * 2] = (short) (index * 101);
                target[index * 2 + 1] = (short) (-index * 79);
            }
        });
        LiveCaptureAudioHandle capture = fixture.producer.attachCapture(2);
        fixture.producer.present(1, PresentationMode.FORWARD);
        short[] expected = {0, 0, 101, -79, 202, -158, 303, -237};
        short[] actual = new short[8];
        assertEquals(4, capture.drainPresentationFrame(actual));
        assertArrayEquals(expected, actual);
        assertArrayEquals(expected, fixture.sink.lastPacket(4));
        fixture.producer.beginReverse(1.0);
        fixture.producer.present(2, PresentationMode.REVERSE);
        assertArrayEquals(new short[] {303, -237, 202, -158, 101, -79, 0, 0}, fixture.sink.lastPacket(4));
        capture.close();
        fixture.producer.close();
    }

    @Test
    void preparedDriverCrossfadeUsesOneSinkAndRetiresTheOldSourceOnTheLastSample() {
        // A four-frame stereo packet, with opposite polarities for the two sessions.
        var sink = new RecordingSink(8, 4);
        var outgoing = constantSession((short) 800);
        var incoming = constantSession((short) -800);
        var old = fixture(8, 2, rampStereo("old", 32), sink, outgoing);
        var next = fixture(8, 2, rampStereo("new", 32), sink, incoming);
        try {
            old.producer.setHistoryArmed(true);
            old.producer.present(0, PresentationMode.FORWARD);
            var before = old.producer.transactionFingerprint().history();
            assertEquals(4, before.storedFrames());
            next.producer.crossfadeFrom(old.producer, 2);
            var start = next.producer.transactionFingerprint().history();
            assertEquals(before.epoch() + 1, start.epoch());
            assertEquals(0, start.storedFrames());
            assertEquals(0, start.nextFrameIndex());
            next.producer.present(1, PresentationMode.FORWARD);
            assertArrayEquals(new short[] {600, 600, 400, 400, 200, 200, 0, 0}, sink.lastPacket(4));
            next.producer.present(2, PresentationMode.FORWARD);
            assertArrayEquals(new short[] {-200, -200, -400, -400, -600, -600, -800, -800}, sink.lastPacket(4));
            assertArrayEquals(new short[] {600, 600, 400, 400, 200, 200, 0, 0,
                            -200, -200, -400, -400, -600, -600, -800, -800},
                    next.producer.transactionFingerprint().history().readablePcm().samples(),
                    "the outgoing graph must not clear the mixed packets when it closes");
            next.producer.present(3, PresentationMode.FORWARD);
            assertEquals(4, sink.acceptCount);
            assertEquals(16, sink.totalStereoFrames);
            verify(outgoing, times(3)).serviceForward();
            verify(incoming, times(3)).serviceForward();
            assertThrows(IllegalStateException.class, outgoing::captureSnapshot);
        } finally {
            next.producer.close();
            old.producer.close();
        }
    }

    @Test
    void independentNoDeviceSinksMixIntoCaptureAndRejectADifferentOutputDevice() {
        var old = fixture(8, 2, rampStereo("old", 32), new NoDeviceAudioSink(8), constantSession((short) 800));
        var next = fixture(8, 2, rampStereo("new", 32), new NoDeviceAudioSink(8), constantSession((short) -800));
        var bound = fixture(8, 2, rampStereo("device", 32), new RecordingSink(8, 4), constantSession((short) 100));
        try (var capture = next.producer.attachCapture(2)) {
            old.producer.present(0, PresentationMode.FORWARD);
            assertThrows(IllegalArgumentException.class, () -> bound.producer.crossfadeFrom(old.producer, 2));
            next.producer.crossfadeFrom(old.producer, 2);
            next.producer.present(1, PresentationMode.FORWARD);
            short[] mixed = new short[8];
            assertEquals(4, capture.drainPresentationFrame(mixed));
            assertArrayEquals(new short[] {600, 600, 400, 400, 200, 200, 0, 0}, mixed);
        } finally {
            bound.producer.close();
            next.producer.close();
            old.producer.close();
        }
    }

    private static SmpsDriverSession constantSession(short value) {
        var session = spy(SmpsSessionTestSupport.installed(8));
        doAnswer(call -> {
            short[] pcm = call.getArgument(0);
            int offset = call.getArgument(1);
            int frames = call.getArgument(2);
            Arrays.fill(pcm, offset, offset + frames * 2, value);
            return frames;
        }).when(session).renderFrames(any(short[].class), anyInt(), anyInt());
        return session;
    }

    @Test
    void sixtyNtscPacketsAt48000ContainExactly48000StereoFrames() {
        RecordingSink sink = new RecordingSink(48_000, 801);
        AudioPresentationProducer producer = emptyProducer(48_000, 60, sink);

        for (int frame = 0; frame < 60; frame++) {
            producer.present(frame, PresentationMode.FORWARD);
        }

        assertEquals(48_000, sink.totalStereoFrames);
        assertEquals(60, sink.acceptCount);
    }

    @Test
    void fiftyPalPacketsAt48000ContainExactly48000StereoFrames() {
        RecordingSink sink = new RecordingSink(48_000, 960);
        AudioPresentationProducer producer = emptyProducer(48_000, 50, sink);

        for (int frame = 0; frame < 50; frame++) {
            producer.present(frame, PresentationMode.FORWARD);
        }

        assertEquals(48_000, sink.totalStereoFrames);
        assertEquals(50, sink.acceptCount);
    }

    @Test
    void forwardAppliesCommandsMixesAppendsHistoryAndBroadcastsOnce() {
        Fixture fixture = fixture(8, 2, constantStereo("forward", 8, (short) 123, (short) -321));
        fixture.submitTone();
        fixture.producer.setHistoryArmed(true);

        fixture.producer.present(7, PresentationMode.FORWARD);

        assertEquals(1, fixture.sink.acceptCount);
        assertEquals(7, fixture.sink.lastPresentationFrame);
        assertEquals(PresentationMode.FORWARD, fixture.sink.lastMode);
        assertArrayEquals(repeatStereo(4, (short) 123, (short) -321), fixture.sink.lastPacket(4));
        assertEquals(4L << 32, sampleCursor(fixture.registry));

        fixture.producer.beginReverse(1.0);
        fixture.producer.present(8, PresentationMode.REVERSE);
        assertArrayEquals(
                repeatStereo(4, (short) 123, (short) -321),
                fixture.sink.lastPacket(4),
                "forward final PCM must be available from producer-owned history");
    }

    @Test
    void silentBroadcastsFreshClockSizedZerosWithoutAdvancingVoiceOrHistory() {
        Fixture fixture = fixture(8, 2, constantStereo("silent", 8, (short) 100, (short) 200));
        fixture.submitTone();

        fixture.producer.present(0, PresentationMode.SILENT);

        assertEquals(1, fixture.sink.acceptCount);
        assertEquals(PresentationMode.SILENT, fixture.sink.lastMode);
        assertArrayEquals(new short[8], fixture.sink.lastPacket(4));
        assertEquals(0L, sampleCursor(fixture.registry));

        fixture.producer.beginReverse(1.0);
        fixture.producer.present(1, PresentationMode.REVERSE);
        assertArrayEquals(new short[8], fixture.sink.lastPacket(4),
                "silent presentation must not enter forward history");
        assertEquals(0L, sampleCursor(fixture.registry));
    }

    @Test
    void forwardRateRendersRateTimesTheSourceAndDecimatesItIntoOnePacket() {
        // maxStereoFrames is 4 here, so a 7-frame source pull also crosses the
        // chunk boundary the resampler splits the mixer passes on.
        Fixture fixture = fixture(8, 2, rampStereo("fast-forward", 16));
        fixture.submitTone();
        fixture.producer.setHistoryArmed(true);
        fixture.producer.setForwardRate(2.0);

        fixture.producer.present(0, PresentationMode.FORWARD);

        assertArrayEquals(new short[] {0, 100, 2, 102, 4, 104, 6, 106},
                fixture.sink.lastPacket(4),
                "every other source frame lands in the one clocked packet");
        assertEquals(4, fixture.sink.copiedFrames,
                "the packet stays one outer frame long whatever the rate");
        assertEquals(7L << 32, sampleCursor(fixture.registry),
                "the voice advances by the source frames the rate consumed");

        fixture.producer.beginReverse(1.0);
        fixture.producer.present(1, PresentationMode.REVERSE);
        assertArrayEquals(new short[] {6, 106, 4, 104, 2, 102, 0, 100},
                fixture.sink.lastPacket(4),
                "history holds the decimated packet that was actually heard");
    }

    @Test
    void fractionalForwardRateSpacesPickedSourceFramesUnevenly() {
        Fixture fixture = fixture(8, 2, rampStereo("one-and-a-half", 16));
        fixture.submitTone();
        fixture.producer.setForwardRate(1.5);

        fixture.producer.present(0, PresentationMode.FORWARD);

        assertArrayEquals(new short[] {0, 100, 2, 102, 3, 103, 5, 105},
                fixture.sink.lastPacket(4));
        assertEquals(6L << 32, sampleCursor(fixture.registry));
    }

    @Test
    void maximumGameplayRateIsSupportedAndBounded() {
        Fixture fixture = fixture(8, 2, rampStereo("max-speed", 256));
        fixture.submitTone();
        fixture.producer.setForwardRate(1000.0);
        fixture.producer.present(0, PresentationMode.FORWARD);
        assertArrayEquals(new short[] {0, 100, 32, 132, 64, 164, 96, 196},
                fixture.sink.lastPacket(4));
        assertEquals(97L << 32, sampleCursor(fixture.registry));
    }

    @Test
    void quarterRateLegacyVoiceConsumesOneSampleAndPublishesOnePacketOnEachPresentation() {
        Fixture f = fixture(8, 2, rampStereo("quarter-legacy", 32));
        try {
            f.submitTone();
            f.producer.setForwardRate(0.25);
            for (int outer = 0; outer < 4; outer++) {
                f.producer.present(outer, PresentationMode.FORWARD);
                assertArrayEquals(repeatStereo(4, (short) outer, (short) (outer + 100)), f.sink.lastPacket(4));
                assertEquals((long) (outer + 1) << 32, sampleCursor(f.registry));
            }
            assertEquals(AudioPresentationSnapshot.ForwardTiming.INITIAL.phase(), f.producer.snapshot().forwardTiming().phase());
            assertEquals(4, f.sink.acceptCount);
        } finally { f.producer.close(); }
    }

    @Test
    void sampleOnlyQuarterRateClearsThePreviousChunkWhenItsVoiceEnds() {
        Fixture f = fixture(8, 2, constantStereo("quarter-end", 1, (short) 123, (short) -321));
        try {
            f.submitTone();
            f.producer.setForwardRate(0.25);
            f.producer.present(0, PresentationMode.FORWARD);
            assertArrayEquals(repeatStereo(4, (short) 123, (short) -321), f.sink.lastPacket(4));
            assertEquals(0, f.registry.orderedVoiceCount());
            f.producer.present(1, PresentationMode.FORWARD);
            assertArrayEquals(new short[8], f.sink.lastPacket(4),
                    "no session or remaining PCM voice may reuse the previous source chunk");
            assertEquals(2, f.sink.acceptCount);
            assertEquals(0.5, f.producer.snapshot().forwardTiming().phase());
        } finally { f.producer.close(); }
    }

    @ParameterizedTest
    @CsvSource({"0.25,1,50", "0.5,2,50", "1,4,50", "1.5,6,50", "2,8,50", "4,16,50",
            "0.25,1,60", "0.5,2,60", "1,4,60", "1.5,6,60", "2,8,60", "4,16,60"})
    void nativeSmpsServiceAndPcmConsumptionFollowFractionalSourceTime(double rate, int services, int hz) {
        int frameSamples = 44_100 / hz;
        int sourceFrames = frameSamples * services;
        SmpsDriverSession session = spy(SmpsSessionTestSupport.installed(44_100));
        Fixture f = fixture(44_100, hz, rampStereo("paced-smps", frameSamples * 16 + 16),
                new RecordingSink(44_100, frameSamples), session);
        try {
            f.submitTone();
            f.producer.setForwardRate(rate);
            for (int outer = 0; outer < 4; outer++) f.producer.present(outer, PresentationMode.FORWARD);
            verify(session, times(services)).serviceForward();
            assertEquals((long) sourceFrames << 32, sampleCursor(f.registry));
            assertEquals(4, f.sink.acceptCount, "SMPS source service never multiplies wall-clock packet publication");
            assertEquals(frameSamples * 4L, f.sink.totalStereoFrames);
            assertEquals(0, f.producer.snapshot().forwardTiming().phase());
            f.producer.present(4, PresentationMode.SILENT);
            verify(session, times(services)).serviceForward();
            assertEquals((long) sourceFrames << 32, sampleCursor(f.registry));
            assertArrayEquals(new short[frameSamples * 2], f.sink.lastPacket(frameSamples));
        } finally { f.producer.close(); }
    }

    @ParameterizedTest
    @CsvSource({"0.25,2", "1.5,12", "4,32"})
    void nativeFractionalRateSnapshotReplaysSameSourceIntervalAndPcm(double rate, int consumedSamples) {
        SmpsDriverSession session = SmpsSessionTestSupport.installed(8);
        Fixture f = fixture(8, 2, rampStereo("paced-restore", 128), new RecordingSink(8, 4), session);
        try {
            f.submitTone(); f.producer.setForwardRate(rate);
            f.producer.present(0, PresentationMode.FORWARD);
            var saved = f.producer.snapshot();
            f.producer.present(1, PresentationMode.FORWARD);
            short[] expected = f.sink.lastPacket(4);
            var after = f.producer.snapshot().forwardTiming();
            f.producer.restore(saved, f.resolver, false);
            f.producer.present(2, PresentationMode.FORWARD);
            assertArrayEquals(expected, f.sink.lastPacket(4));
            assertEquals(after, f.producer.snapshot().forwardTiming());
            assertEquals((long) consumedSamples << 32, sampleCursor(f.registry));
        } finally { f.producer.close(); }
    }

    @Test
    void nativeQuarterRateRenderFailureRollsBackSourcePhaseVoiceAndDriverBeforeRetry() {
        SmpsDriverSession session = spy(SmpsSessionTestSupport.installed(8));
        Fixture f = fixture(8, 2, rampStereo("quarter-retry", 32), new RecordingSink(8, 4), session);
        try {
            f.submitTone();
            f.producer.setForwardRate(0.25);
            doThrow(new IllegalStateException("injected source render failure"))
                    .doCallRealMethod().when(session).renderFrames(any(short[].class), anyInt(), anyInt());
            var before = f.producer.snapshot();
            assertThrows(IllegalStateException.class, () -> f.producer.present(0, PresentationMode.FORWARD));
            assertEquals(before.forwardTiming(), f.producer.snapshot().forwardTiming());
            assertEquals(0, f.registry.orderedVoiceCount(), "uncommitted queued tone is removed with the failed transaction");
            assertEquals(0, f.sink.acceptCount);
            f.producer.present(1, PresentationMode.FORWARD);
            assertArrayEquals(repeatStereo(4, (short) 0, (short) 100), f.sink.lastPacket(4));
            assertEquals(1L << 32, sampleCursor(f.registry));
            assertEquals(0.25, f.producer.snapshot().forwardTiming().phase());
        } finally { f.producer.close(); }
    }

    @Test
    void nonPositiveOrNaNForwardRateFallsBackToRealTime() {
        Fixture fixture = fixture(8, 2, rampStereo("bad-rate", 16));
        fixture.submitTone();

        fixture.producer.setForwardRate(0.0);
        fixture.producer.present(0, PresentationMode.FORWARD);
        assertArrayEquals(new short[] {0, 100, 1, 101, 2, 102, 3, 103},
                fixture.sink.lastPacket(4));

        fixture.producer.setForwardRate(Double.NaN);
        fixture.producer.present(1, PresentationMode.FORWARD);
        assertArrayEquals(new short[] {4, 104, 5, 105, 6, 106, 7, 107},
                fixture.sink.lastPacket(4));
    }

    @Test
    void forwardRateDoesNotApplyToReverseOrSilentPresentation() {
        Fixture fixture = fixture(8, 2, rampStereo("mode-scoped", 16));
        fixture.submitTone();
        fixture.producer.setHistoryArmed(true);
        fixture.producer.present(0, PresentationMode.FORWARD);
        fixture.producer.setForwardRate(4.0);

        fixture.producer.present(1, PresentationMode.SILENT);
        assertArrayEquals(new short[8], fixture.sink.lastPacket(4));
        assertEquals(4L << 32, sampleCursor(fixture.registry),
                "a silent frame renders no source however fast forward is set");

        fixture.producer.beginReverse(1.0);
        fixture.producer.present(2, PresentationMode.REVERSE);
        assertArrayEquals(new short[] {3, 103, 2, 102, 1, 101, 0, 100},
                fixture.sink.lastPacket(4),
                "reverse keeps its own cursor rate");
    }

    @Test
    void reverseBroadcastsHistoryWithoutAdvancingVoiceOrAppendingHistory() {
        Fixture fixture = fixture(4, 2, rampStereo("reverse", 8));
        fixture.submitTone();
        fixture.producer.setHistoryArmed(true);
        fixture.producer.present(0, PresentationMode.FORWARD);
        long cursorAfterForward = sampleCursor(fixture.registry);

        fixture.producer.beginReverse(1.0);
        fixture.producer.present(1, PresentationMode.REVERSE);

        assertEquals(cursorAfterForward, sampleCursor(fixture.registry));
        assertEquals(PresentationMode.REVERSE, fixture.sink.lastMode);
        assertArrayEquals(new short[] {1, 101, 0, 100}, fixture.sink.lastPacket(2));
        assertEquals(2, fixture.sink.acceptCount);
    }

    @Test
    void sinkAndTwoCaptureHandlesReceiveEqualCopiesOfOneProducerPacket() {
        Fixture fixture = fixture(8, 2, rampStereo("copies", 8));
        LiveCaptureAudioHandle first = fixture.producer.attachCapture(2);
        LiveCaptureAudioHandle second = fixture.producer.attachCapture(2);
        fixture.submitTone();

        fixture.producer.present(0, PresentationMode.FORWARD);
        short[] firstPacket = new short[first.maxStereoFramesPerPacket() * 2];
        short[] secondPacket = new short[second.maxStereoFramesPerPacket() * 2];
        int firstFrames = first.drainPresentationFrame(firstPacket);
        int secondFrames = second.drainPresentationFrame(secondPacket);

        assertEquals(4, firstFrames);
        assertEquals(firstFrames, secondFrames);
        assertArrayEquals(fixture.sink.lastPacket(firstFrames),
                Arrays.copyOf(firstPacket, firstFrames * 2));
        assertArrayEquals(firstPacket, secondPacket);
    }

    @Test
    void captureDrainNeverAdvancesProducerAndSecondDrainReturnsFreshSilence() {
        Fixture fixture = fixture(4, 2, rampStereo("drain", 8));
        LiveCaptureAudioHandle capture = fixture.producer.attachCapture(2);
        fixture.submitTone();
        fixture.producer.present(0, PresentationMode.FORWARD);
        long voiceCursor = sampleCursor(fixture.registry);
        int sinkCount = fixture.sink.acceptCount;

        short[] first = new short[capture.maxStereoFramesPerPacket() * 2];
        short[] second = new short[capture.maxStereoFramesPerPacket() * 2];
        assertEquals(2, capture.drainPresentationFrame(first));
        assertEquals(2, capture.drainPresentationFrame(second));

        assertArrayEquals(new short[] {0, 100, 1, 101}, first);
        assertArrayEquals(new short[4], second);
        assertEquals(voiceCursor, sampleCursor(fixture.registry));
        assertEquals(sinkCount, fixture.sink.acceptCount);
    }

    @ParameterizedTest
    @CsvSource({"50,25", "60,30", "50,50", "60,60", "50,100", "60,120", "50,144", "60,144"})
    void captureRepacketsASecondOfUndrainedProductionWithoutLoss(int producerHz, int captureHz) {
        int sampleRate = 1001; // Deliberately fractional at both region rates.
        DecodedPcm source = new DecodedPcm("cadence", 2, sampleRate,
                rampStereo("samples", sampleRate).copySamples());
        Fixture fixture = fixture(sampleRate, producerHz, source);
        fixture.submitTone();
        try (var capture = fixture.producer.attachCapture(captureHz)) {
            // Production does not need a picture or a recorder drain.
            for (int tick = 0; tick < producerHz; tick++) {
                fixture.producer.present(tick, PresentationMode.FORWARD);
            }
            var beforeDrain = fixture.producer.transactionFingerprint();
            short[] result = new short[sampleRate * 2];
            short[] packet = new short[capture.maxStereoFramesPerPacket() * 2];
            int written = 0;
            for (int picture = 0; picture < captureHz; picture++) {
                int count = capture.drainPresentationFrame(packet);
                System.arraycopy(packet, 0, result, written * 2, count * 2);
                written += count;
            }
            assertEquals(sampleRate, written);
            assertEquals(sampleRate, capture.totalStereoFrames());
            assertArrayEquals(source.copySamples(), result);
            assertEquals(beforeDrain, fixture.producer.transactionFingerprint(),
                    "zero, one or multiple drains must never advance a voice, history or producer clock");
        }
    }

    @Test
    void captureOverflowFailsOnlyTheTapBeforeConsumingItsClock() {
        Fixture fixture = fixture(5, 2, rampStereo("bounded", 32));
        fixture.submitTone();
        try (var stalled = fixture.producer.attachCapture(2)) {
            for (int tick = 0; tick < 5; tick++) fixture.producer.present(tick, PresentationMode.FORWARD);
            assertEquals(12, fixture.sink.totalStereoFrames, "speaker production must continue past tap capacity");
            var phase = stalled.clockSnapshot();
            assertThrows(IllegalStateException.class, () -> stalled.drainPresentationFrame(new short[6]));
            assertEquals(phase, stalled.clockSnapshot(), "fallback silence must inherit the unconsumed phase");
            try (var fresh = fixture.producer.attachCapture(2)) {
                fixture.producer.present(5, PresentationMode.FORWARD);
                short[] packet = new short[6];
                assertEquals(3, fresh.drainPresentationFrame(packet));
                assertArrayEquals(fixture.sink.lastPacket(3), packet,
                        "an exhausted tap cannot poison another capture or the producer");
            }
        }
    }

    @Test
    void queuedCaptureKeepsForwardSilenceAndReversePacketsInAudibleOrder() {
        Fixture fixture = fixture(4, 2, rampStereo("modes", 16));
        fixture.submitTone();
        fixture.producer.setHistoryArmed(true);
        try (var capture = fixture.producer.attachCapture(2)) {
            fixture.producer.present(0, PresentationMode.FORWARD);
            short[] forward = fixture.sink.lastPacket(2);
            fixture.producer.present(1, PresentationMode.SILENT); // pause / frame-step
            assertEquals(2L << 32, sampleCursor(fixture.registry));
            fixture.producer.beginReverse(1.0);
            fixture.producer.present(2, PresentationMode.REVERSE);
            short[] reverse = fixture.sink.lastPacket(2);
            short[] packet = new short[4];
            var beforeDrain = fixture.producer.transactionFingerprint();
            capture.drainPresentationFrame(packet);
            assertArrayEquals(forward, packet);
            capture.drainPresentationFrame(packet);
            assertArrayEquals(new short[4], packet);
            capture.drainPresentationFrame(packet);
            assertArrayEquals(reverse, packet);
            assertEquals(beforeDrain, fixture.producer.transactionFingerprint());
        }
    }

    @Test
    void captureRetainsSplitPacketTailsAcrossRingWraps() {
        Fixture fixture = fixture(5, 2, rampStereo("wrap", 32));
        fixture.submitTone();
        try (var capture = fixture.producer.attachCapture(3)) {
            short[] packet = new short[4];
            int produced = 0, drained = 0, tick = 0;
            AudioFrameClock output = new AudioFrameClock(5, 3);
            // Three seconds passes through a two-second ring, in fractional
            // producer packets and differently sized capture packets.
            for (int picture = 0; picture < 9; picture++) {
                int requested = output.samplesForNextFrame();
                while (produced < drained + requested) {
                    fixture.producer.present(tick++, PresentationMode.FORWARD);
                    produced = (int) fixture.sink.totalStereoFrames;
                }
                assertEquals(requested, capture.drainPresentationFrame(packet));
                for (int frame = 0; frame < requested; frame++) {
                    assertEquals(drained + frame, packet[frame * 2]);
                    assertEquals(drained + frame + 100, packet[frame * 2 + 1]);
                }
                drained += requested;
            }
            assertEquals(15, drained);
            assertEquals(6, tick);
        }
    }

    @Test
    void emptyDrainsDoNotReplaySamplesOrDiscardAFuturePacketTail() {
        Fixture fixture = fixture(8, 2, rampStereo("underflow", 32));
        fixture.submitTone();
        try (var capture = fixture.producer.attachCapture(4)) {
            short[] packet = new short[4];
            capture.drainPresentationFrame(packet);
            assertArrayEquals(new short[4], packet);
            assertEquals(0, fixture.sink.acceptCount);
            fixture.producer.present(0, PresentationMode.FORWARD);
            capture.drainPresentationFrame(packet);
            assertArrayEquals(new short[] {0, 100, 1, 101}, packet);
            capture.drainPresentationFrame(packet);
            assertArrayEquals(new short[] {2, 102, 3, 103}, packet);
            capture.drainPresentationFrame(packet);
            assertArrayEquals(new short[4], packet);
            assertEquals(1, fixture.sink.acceptCount);
        }
    }

    @Test
    void offOwnerDrainRejectsBeforeMovingTheCaptureClockOrQueue() throws InterruptedException {
        Fixture fixture = fixture(4, 2, rampStereo("owner", 8));
        fixture.submitTone();
        try (var capture = fixture.producer.attachCapture(2)) {
            fixture.producer.present(0, PresentationMode.FORWARD);
            var phase = capture.clockSnapshot();
            var failure = new AtomicReference<Throwable>();
            Thread thread = new Thread(() -> {
                try { capture.drainPresentationFrame(new short[4]); }
                catch (Throwable problem) { failure.set(problem); }
            });
            thread.start();
            thread.join();
            assertInstanceOf(IllegalStateException.class, failure.get());
            assertEquals(phase, capture.clockSnapshot());
            short[] packet = new short[4];
            capture.drainPresentationFrame(packet);
            assertArrayEquals(fixture.sink.lastPacket(2), packet);
        }
    }

    @Test
    void captureClockSnapshotPreservesFractionalPhaseExactly() {
        AudioPresentationProducer producer =
                emptyProducer(5, 2, new NoDeviceAudioSink(5));
        LiveCaptureAudioHandle capture = producer.attachCapture(2);
        short[] packet = new short[capture.maxStereoFramesPerPacket() * 2];

        producer.present(0, PresentationMode.SILENT);
        assertEquals(2, capture.drainPresentationFrame(packet));
        assertEquals(2, capture.totalStereoFrames());
        assertEquals(new AudioFrameClock.Snapshot(5, 2, 2, 1),
                capture.clockSnapshot());

        producer.present(1, PresentationMode.SILENT);
        assertEquals(3, capture.drainPresentationFrame(packet));
        assertEquals(5, capture.totalStereoFrames());
        assertEquals(new AudioFrameClock.Snapshot(5, 2, 5, 0),
                capture.clockSnapshot());
    }

    /**
     * The drain's capacity guard sits deliberately ahead of
     * {@code captureClock.samplesForNextFrame()}: a rejected drain must not
     * burn a clocked frame, or the caller's retry would silently skip audio and
     * permanently desynchronize the lease from the producer.
     */
    @Test
    void undersizedCaptureTargetIsRejectedBeforeTheCaptureClockAdvances() {
        Fixture fixture = fixture(5, 2, rampStereo("undersized-drain", 16));
        fixture.submitTone();
        LiveCaptureAudioHandle capture = fixture.producer.attachCapture(2);
        fixture.producer.present(0, PresentationMode.FORWARD);
        short[] undersized =
                new short[capture.maxStereoFramesPerPacket() * 2 - 1];

        assertThrows(IllegalArgumentException.class,
                () -> capture.drainPresentationFrame(undersized));

        assertEquals(0, capture.totalStereoFrames(),
                "a rejected drain must not consume a clocked frame");
        short[] target = new short[capture.maxStereoFramesPerPacket() * 2];
        assertEquals(2, capture.drainPresentationFrame(target),
                "the retry must still receive the full clocked frame");
        assertArrayEquals(new short[] {0, 100, 1, 101},
                Arrays.copyOf(target, 4),
                "the rejected drain must not have consumed the fresh packet");
        assertEquals(2, capture.totalStereoFrames());
        capture.close();
    }

    /**
     * The mixer's accumulation/scratch/output buffers and the composite voice's
     * scratch are grown once and reused, so a fractional clock's long frame
     * followed by a short one is the case where stale samples would leak. 5/2
     * clocks 2, 3, 2 stereo frames.
     */
    @Test
    void aShortPacketAfterALongOneCarriesNoResidueFromTheLongerFrame() {
        Fixture fixture = fixture(5, 2, rampStereo("long-then-short", 16));
        fixture.submitTone();

        fixture.producer.present(0, PresentationMode.FORWARD);
        assertArrayEquals(new short[] {0, 100, 1, 101},
                fixture.sink.lastPacket(2));
        fixture.producer.present(1, PresentationMode.FORWARD);
        assertArrayEquals(new short[] {2, 102, 3, 103, 4, 104},
                fixture.sink.lastPacket(3),
                "the buffers grow on the long frame");

        fixture.producer.present(2, PresentationMode.FORWARD);

        assertArrayEquals(new short[] {5, 105, 6, 106},
                fixture.sink.lastPacket(2),
                "the short packet must contain only its own clocked frames, "
                        + "with no tail from the grown buffers");
        assertEquals(7, fixture.sink.totalStereoFrames,
                "three 5/2 packets must clock exactly seven stereo frames");
    }

    @Test
    void lateCaptureAttachAlignsWithFractionalForwardPackets() {
        Fixture fixture = fixture(5, 2, rampStereo("late-forward", 16));
        fixture.submitTone();
        fixture.producer.present(0, PresentationMode.FORWARD);
        assertArrayEquals(new short[] {0, 100, 1, 101},
                fixture.sink.lastPacket(2));

        LiveCaptureAudioHandle capture = fixture.producer.attachCapture(2);
        assertEquals(new AudioFrameClock.Snapshot(5, 2, 0, 1),
                capture.clockSnapshot());
        short[] captured =
                new short[capture.maxStereoFramesPerPacket() * 2];

        fixture.producer.present(1, PresentationMode.FORWARD);
        assertEquals(3, capture.drainPresentationFrame(captured));
        assertArrayEquals(fixture.sink.lastPacket(3), captured);
        assertEquals(new AudioFrameClock.Snapshot(5, 2, 3, 0),
                capture.clockSnapshot());

        fixture.producer.present(2, PresentationMode.FORWARD);
        assertEquals(2, capture.drainPresentationFrame(captured));
        assertArrayEquals(fixture.sink.lastPacket(2),
                Arrays.copyOf(captured, 4));
        assertEquals(new AudioFrameClock.Snapshot(5, 2, 5, 1),
                capture.clockSnapshot());
    }

    @Test
    void everyPresentedFrameReusesTheSameSynchronousViewObject() {
        IdentitySink sink = new IdentitySink(48_000);
        AudioPresentationProducer producer = emptyProducer(48_000, 60, sink);

        producer.present(0, PresentationMode.FORWARD);
        producer.present(1, PresentationMode.SILENT);
        producer.present(2, PresentationMode.FORWARD);

        assertEquals(3, sink.acceptCount);
        assertSame(sink.first, sink.second);
        assertSame(sink.first, sink.third);
        assertEquals(2, sink.lastObservedPresentationFrame,
                "accept must complete synchronously inside present");
    }

    @Test
    void retainedConsumersMustCopyBecauseTheViewMutatesOnTheNextPresent() {
        RetainingSink sink = new RetainingSink(4);
        Fixture fixture = fixture(4, 2, rampStereo("mutable-view", 8), sink);
        fixture.submitTone();

        fixture.producer.present(0, PresentationMode.FORWARD);
        AudioPresentationFrameView retained = sink.retained;
        short firstSample = retained.sampleAt(0, 1);
        fixture.producer.present(1, PresentationMode.SILENT);

        assertEquals(100, firstSample);
        assertEquals(0, retained.sampleAt(0, 0));
        assertEquals(PresentationMode.SILENT, retained.mode());
    }

    /**
     * The one measured shape for the warmed-allocation check. The warm-up and
     * the measured run both call this method, so the JVM compiles it at method
     * entry instead of OSR-compiling — and later deoptimizing — a loop inside
     * the measured window. A deoptimization materializes scalar-replaced
     * objects onto the heap and the per-thread allocation counter charges those
     * bytes to the measuring thread, which is what made the older inline
     * 2,000-frame loop report 80 or 176 bytes under full-suite ordering while
     * passing in isolation.
     */
    private static void presentForwardFrames(
            AudioPresentationProducer producer, long startFrame, int frames) {
        for (int index = 0; index < frames; index++) {
            producer.present(startFrame + index, PresentationMode.FORWARD);
        }
    }

    @Test
    void warmedProducerAllocatesNoFramePacketOrConsumerArray() {
        AudioPresentationProducer producer =
                emptyProducer(48_000, 60, new NoDeviceAudioSink(48_000));
        producer.setHistoryArmed(true);
        producer.attachCapture(60);
        producer.attachCapture(60);

        long frame = 0;
        for (int chunk = 0;
                chunk < (WARM_FRAMES - PROBE_WARM_FRAMES) / WARM_CHUNK_FRAMES;
                chunk++) {
            presentForwardFrames(producer, frame, WARM_CHUNK_FRAMES);
            frame += WARM_CHUNK_FRAMES;
        }
        // Warm the probe call site itself with a discarded measured run.
        AudioBenchmarkMemoryProbe probe = AudioBenchmarkMemoryProbe.create();
        long probeWarmFrame = frame;
        probe.measureTimedRun(() -> presentForwardFrames(
                producer, probeWarmFrame, PROBE_WARM_FRAMES));
        frame += PROBE_WARM_FRAMES;
        assertEquals(WARM_FRAMES, frame, "the warm phase presents 10,000 frames");

        long measuredFrame = frame;
        AudioBenchmarkMemoryProbe.RunResult result = probe.measureTimedRun(
                () -> presentForwardFrames(
                        producer, measuredFrame, MEASURED_FRAMES));

        producer.close();
        Assumptions.assumeTrue(result.allocatedBytesSupported(),
                "this JVM cannot report per-thread allocated bytes");
        assertEquals(0L, result.allocatedBytes(),
                "warmed present must reuse its frame view, PCM, and consumer storage");
    }

    @Test
    void frameViewExposesSampleAtAndCopyToButNoRawSampleArray() {
        List<String> publicShortArrayMethods = new ArrayList<>();
        for (Method method : AudioPresentationFrameView.class.getMethods()) {
            if (method.getReturnType() == short[].class) {
                publicShortArrayMethods.add(method.getName());
            }
        }

        assertTrue(Arrays.stream(AudioPresentationFrameView.class.getMethods())
                .anyMatch(method -> method.getName().equals("sampleAt")));
        assertTrue(Arrays.stream(AudioPresentationFrameView.class.getMethods())
                .anyMatch(method -> method.getName().equals("copyTo")));
        assertTrue(publicShortArrayMethods.isEmpty(),
                "the synchronous view must not expose its mutable backing array");
    }

    @Test
    void sampleAtCopyToSpeakerAndTwoCaptureCopiesAreBitEqual() {
        InspectingSink sink = new InspectingSink(8);
        Fixture fixture = fixture(8, 2, rampStereo("bit-equal", 8), sink);
        LiveCaptureAudioHandle first = fixture.producer.attachCapture(2);
        LiveCaptureAudioHandle second = fixture.producer.attachCapture(2);
        fixture.submitTone();

        fixture.producer.present(0, PresentationMode.FORWARD);
        short[] firstPcm = new short[8];
        short[] secondPcm = new short[8];
        int frames = first.drainPresentationFrame(firstPcm);
        assertEquals(frames, second.drainPresentationFrame(secondPcm));

        assertArrayEquals(sink.copied, Arrays.copyOf(firstPcm, frames * 2));
        assertArrayEquals(firstPcm, secondPcm);
        assertArrayEquals(sink.readBySampleAt, sink.copied);
    }

    @Test
    void silentAppliesStructuralSampleAndScalarCommandsInOriginalOrder() {
        DecodedPcm sampleA = constantStereo(
                "sample-A", 8, (short) 100, (short) 200);
        DecodedPcm musicB = constantStereo(
                "music-B", 8, (short) 300, (short) 400);
        List<String> resolutionOrder = new ArrayList<>();
        MultiPcmFixture fixture = multiPcmFixture(
                8, 2, sampleA, musicB, resolutionOrder);
        submit(fixture, StartSampleSfx.fromVoice(
                SampleBackedVoice.oneShot(
                        1, 1, sampleA, 8, 1.0f, 1.0f)));
        submit(fixture, new SetSpeedMultiplier(2));
        submit(fixture, new ReplaceMusic(MusicVoiceEntry.fromVoice(
                2, AudioSourceDescriptor.baseMusic(7),
                SampleBackedVoice.loopingMusic(2, musicB, 8, 1.0f))));
        submit(fixture, new StopAllSfx());

        fixture.producer.present(0, PresentationMode.SILENT);

        assertEquals(List.of("sample-A", "music-B"), resolutionOrder);
        assertEquals(List.of(
                        "StartSampleSfx",
                        "SetSpeedMultiplier",
                        "ReplaceMusic",
                        "StopAllSfx"),
                fixture.applicationOrder);
        AudioPresentationSnapshot snapshot = fixture.registry.snapshot();
        assertEquals(2, snapshot.speedMultiplier());
        assertEquals(2L, snapshot.activeMusic().voiceId());
        assertEquals(1, fixture.registry.orderedVoiceCount());
        assertEquals(2, fixture.registry.orderedVoiceAt(0).voiceId());
        assertArrayEquals(new short[8], fixture.sink.lastPacket(4));
    }

    @Test
    void silentStartThenStopLeavesNoVoiceWithoutRenderingEitherCommand() {
        DecodedPcm sampleA = constantStereo(
                "sample-A", 8, (short) 100, (short) 200);
        List<String> resolutionOrder = new ArrayList<>();
        MultiPcmFixture fixture = multiPcmFixture(
                8, 2, sampleA, sampleA, resolutionOrder);
        submit(fixture, StartSampleSfx.fromVoice(
                SampleBackedVoice.oneShot(
                        1, 1, sampleA, 8, 1.0f, 1.0f)));
        submit(fixture, new StopAllSfx());

        fixture.producer.present(0, PresentationMode.SILENT);

        assertEquals(List.of("sample-A"), resolutionOrder);
        assertEquals(0, fixture.registry.orderedVoiceCount());
        assertArrayEquals(new short[8], fixture.sink.lastPacket(4));
    }

    @Test
    void silentSpeedChangeThenMusicReplacementPreservesDependencyOrder() {
        DecodedPcm sampleA = constantStereo(
                "unused-A", 8, (short) 100, (short) 200);
        DecodedPcm musicB = constantStereo(
                "music-B", 8, (short) 300, (short) 400);
        List<String> resolutionOrder = new ArrayList<>();
        MultiPcmFixture fixture = multiPcmFixture(
                8, 2, sampleA, musicB, resolutionOrder);
        submit(fixture, new SetSpeedMultiplier(2));
        submit(fixture, new ReplaceMusic(MusicVoiceEntry.fromVoice(
                2, AudioSourceDescriptor.baseMusic(7),
                SampleBackedVoice.loopingMusic(2, musicB, 8, 1.0f))));

        fixture.producer.present(0, PresentationMode.SILENT);

        AudioPresentationSnapshot snapshot = fixture.registry.snapshot();
        assertEquals(List.of("music-B"), resolutionOrder);
        assertEquals(2, snapshot.speedMultiplier());
        assertEquals(2L, snapshot.activeMusic().voiceId());
        PresentationVoiceSnapshot.Sample musicSnapshot =
                (PresentationVoiceSnapshot.Sample)
                        fixture.registry.orderedVoiceAt(0).snapshot();
        assertEquals(0, musicSnapshot.sourcePositionQ32(),
                "silent command application must not render replacement music");
    }

    @Test
    void offOwnerCaptureCloseFailureDoesNotPoisonTheAttachedHandle()
            throws InterruptedException {
        Fixture fixture = fixture(4, 2, rampStereo("owner-close", 8));
        LiveCaptureAudioHandle capture = fixture.producer.attachCapture(2);
        fixture.submitTone();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread closer = new Thread(() -> {
            try {
                capture.close();
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });

        closer.start();
        closer.join();
        assertInstanceOf(IllegalStateException.class, failure.get());
        fixture.producer.present(0, PresentationMode.FORWARD);
        short[] packet = new short[4];

        assertEquals(2, capture.drainPresentationFrame(packet),
                "a rejected off-owner close must leave the handle attached and usable");
        assertArrayEquals(new short[] {0, 100, 1, 101}, packet);
        capture.close();
    }

    private static AudioPresentationProducer emptyProducer(
            int sampleRate, int frameRate, AudioPresentationSink sink) {
        int maxFrames = (sampleRate + frameRate - 1) / frameRate;
        AudioVoiceRegistry registry = new AudioVoiceRegistry();
        return new AudioPresentationProducer(
                sampleRate, frameRate, sampleRate, 4, registry,
                new AudioPresentationCommandQueue(registry::isRendering),
                new AudioPresentationMixer(maxFrames, registry::onVoiceFailure),
                sink);
    }

    private static AudioPresentationSourceFactory streamedFactory(StreamedMusicPort port) {
        AtomicReference<StreamedMusicPort.State> state = new AtomicReference<>();
        when(port.outputRate()).thenReturn(48_000);
        when(port.hasStockOverride(anyInt())).thenReturn(true);
        when(port.hasSource()).thenAnswer(invocation -> state.get() != null);
        when(port.captureState()).thenAnswer(invocation -> Optional.ofNullable(state.get()));
        doAnswer(invocation -> {
            int musicId = invocation.getArgument(0);
            state.set(new StreamedMusicPort.State(new StreamedMusicPort.TrackRef("stock", "" + musicId),
                    musicId, 0, 0, StreamedMusicPort.FadeState.idle(), 1));
            return null;
        }).when(port).playStockOverride(anyInt());
        when(port.restoreState(any())).thenAnswer(invocation -> {
            state.set(invocation.getArgument(0));
            return true;
        });
        doAnswer(invocation -> {
            state.set(null);
            return null;
        }).when(port).stop();
        when(port.mixInto(any(short[].class), anyInt())).thenAnswer(invocation -> {
            int frames = invocation.getArgument(1);
            short[] output = invocation.getArgument(0);
            StreamedMusicPort.State before = state.get();
            if (before == null) return 0;
            Arrays.fill(output, 0, frames * 2, (short) 100);
            state.set(new StreamedMusicPort.State(before.track(), before.logicalMusicId(),
                    before.sourceFramePosition() + frames, before.pauseMask(), before.fade(), before.rate()));
            return frames;
        });
        AudioPresentationSourceFactory factory = new AudioPresentationSourceFactory(() -> true,
                new SmpsCoordFlagHandlerOwner(new SmpsCoordFlagRuntimeState()),
                AudioPresentationSourceFactory.Settings.defaults());
        factory.installStreamedMusicPort(port);
        return factory;
    }

    private static Fixture fixture(
            int sampleRate, int frameRate, DecodedPcm pcm) {
        return fixture(sampleRate, frameRate, pcm,
                new RecordingSink(sampleRate,
                        (sampleRate + frameRate - 1) / frameRate));
    }

    private static Fixture fixture(
            int sampleRate, int frameRate, DecodedPcm pcm,
            AudioPresentationSink sink) {
        return fixture(sampleRate, frameRate, pcm, sink, null);
    }

    private static Fixture fixture(int sampleRate, int frameRate, DecodedPcm pcm,
                                   AudioPresentationSink sink, SmpsDriverSession session) {
        AudioPresentationDependencyResolver resolver =
                new AudioPresentationDependencyResolver() {
                    @Override
                    public DecodedPcm resolvePcm(String assetId) {
                        assertEquals(pcm.assetId(), assetId);
                        return pcm;
                    }

                };
        AudioVoiceRegistry registry = new AudioVoiceRegistry(
                noSmps(), resolver,
                new SmpsCoordFlagHandlerOwner(new SmpsCoordFlagRuntimeState()),
                warning -> {
                    throw new AssertionError(warning);
                }, session);
        int maxFrames = (sampleRate + frameRate - 1) / frameRate;
        AudioPresentationCommandQueue commands =
                new AudioPresentationCommandQueue(registry::isRendering);
        AudioPresentationProducer producer = new AudioPresentationProducer(
                sampleRate, frameRate, sampleRate, 2, registry, commands,
                new AudioPresentationMixer(maxFrames, registry::onVoiceFailure),
                sink, session);
        return new Fixture(registry, commands, producer,
                sink instanceof RecordingSink recording ? recording : null, pcm, resolver);
    }

    private static SmpsSfxInstantiation noSmps() {
        return new SmpsSfxInstantiation() {
            @Override
            public com.openggf.audio.smps.SmpsSequencer instantiateCached(
                    ResolvedSmpsSfxSource source,
                    com.openggf.audio.driver.SmpsDriver currentOwner) {
                throw new AssertionError("no SMPS SFX expected");
            }

        };
    }

    private static MultiPcmFixture multiPcmFixture(
            int sampleRate,
            int frameRate,
            DecodedPcm first,
            DecodedPcm second,
            List<String> resolutionOrder) {
        AudioPresentationDependencyResolver resolver =
                new AudioPresentationDependencyResolver() {
                    @Override
                    public DecodedPcm resolvePcm(String assetId) {
                        resolutionOrder.add(assetId);
                        if (assetId.equals(first.assetId())) {
                            return first;
                        }
                        if (assetId.equals(second.assetId())) {
                            return second;
                        }
                        throw new AssertionError("unexpected PCM " + assetId);
                    }

                };
        AudioVoiceRegistry registry = new AudioVoiceRegistry(
                noSmps(), resolver,
                new SmpsCoordFlagHandlerOwner(new SmpsCoordFlagRuntimeState()),
                warning -> {
                    throw new AssertionError(warning);
                });
        AudioPresentationCommandQueue commands =
                new AudioPresentationCommandQueue(registry::isRendering);
        RecordingSink sink = new RecordingSink(
                sampleRate, (sampleRate + frameRate - 1) / frameRate);
        List<String> applicationOrder = new ArrayList<>();
        AudioPresentationProducer producer = new AudioPresentationProducer(
                sampleRate, frameRate, sampleRate, 2, registry, commands,
                new AudioPresentationMixer(
                        (sampleRate + frameRate - 1) / frameRate,
                        registry::onVoiceFailure),
                sink,
                command -> {
                    applicationOrder.add(command.getClass().getSimpleName());
                    registry.apply(command);
                });
        return new MultiPcmFixture(
                registry, commands, producer, sink, applicationOrder);
    }

    private static void submit(
            MultiPcmFixture fixture, AudioPresentationCommand command) {
        fixture.commands.submit(
                command, () -> true, fixture.registry::apply);
    }

    private static long sampleCursor(AudioVoiceRegistry registry) {
        PresentationVoiceSnapshot.Sample snapshot =
                (PresentationVoiceSnapshot.Sample) registry.orderedVoiceAt(0).snapshot();
        return snapshot.sourcePositionQ32();
    }

    private static DecodedPcm constantStereo(
            String id, int frames, short left, short right) {
        return new DecodedPcm(id, 2, 8, repeatStereo(frames, left, right));
    }

    private static DecodedPcm rampStereo(String id, int frames) {
        short[] samples = new short[frames * 2];
        for (int frame = 0; frame < frames; frame++) {
            samples[frame * 2] = (short) frame;
            samples[frame * 2 + 1] = (short) (frame + 100);
        }
        return new DecodedPcm(id, 2, 4, samples);
    }

    private static short[] repeatStereo(
            int frames, short left, short right) {
        short[] samples = new short[frames * 2];
        for (int frame = 0; frame < frames; frame++) {
            samples[frame * 2] = left;
            samples[frame * 2 + 1] = right;
        }
        return samples;
    }

    private record Fixture(
            AudioVoiceRegistry registry,
            AudioPresentationCommandQueue commands,
            AudioPresentationProducer producer,
            RecordingSink sink,
            DecodedPcm pcm,
            AudioPresentationDependencyResolver resolver) {
        private void submitTone() {
            SampleBackedVoice voice = SampleBackedVoice.oneShot(
                    1, 1, pcm, pcm.sampleRate(), 1.0f, 1.0f);
            commands.submit(StartSampleSfx.fromVoice(voice), () -> true, registry::apply);
        }
    }

    private record MultiPcmFixture(
            AudioVoiceRegistry registry,
            AudioPresentationCommandQueue commands,
            AudioPresentationProducer producer,
            RecordingSink sink,
            List<String> applicationOrder) {
    }

    private static class RecordingSink implements AudioPresentationSink {
        private final int sampleRate;
        private final short[] copy;
        private int copiedFrames;
        private int acceptCount;
        private long totalStereoFrames;
        private long lastPresentationFrame;
        private PresentationMode lastMode;

        private RecordingSink(int sampleRate, int maxFrames) {
            this.sampleRate = sampleRate;
            copy = new short[maxFrames * 2];
        }

        @Override
        public int sampleRate() {
            return sampleRate;
        }

        @Override
        public void accept(AudioPresentationFrameView frame) {
            acceptCount++;
            totalStereoFrames += frame.stereoFrames();
            lastPresentationFrame = frame.presentationFrame();
            lastMode = frame.mode();
            copiedFrames = frame.stereoFrames();
            frame.copyTo(copy, 0);
        }

        private short[] lastPacket(int frames) {
            assertEquals(frames, copiedFrames);
            return Arrays.copyOf(copy, frames * 2);
        }

        @Override
        public void onReverseBoundary() {
        }

        @Override
        public void close() {
        }
    }

    private static final class IdentitySink implements AudioPresentationSink {
        private final int sampleRate;
        private AudioPresentationFrameView first;
        private AudioPresentationFrameView second;
        private AudioPresentationFrameView third;
        private int acceptCount;
        private long lastObservedPresentationFrame;

        private IdentitySink(int sampleRate) {
            this.sampleRate = sampleRate;
        }

        @Override
        public int sampleRate() {
            return sampleRate;
        }

        @Override
        public void accept(AudioPresentationFrameView frame) {
            if (acceptCount == 0) {
                first = frame;
            } else if (acceptCount == 1) {
                second = frame;
            } else {
                third = frame;
            }
            acceptCount++;
            lastObservedPresentationFrame = frame.presentationFrame();
        }

        @Override public void onReverseBoundary() {}
        @Override public void close() {}
    }

    private static final class RetainingSink implements AudioPresentationSink {
        private final int sampleRate;
        private AudioPresentationFrameView retained;

        private RetainingSink(int sampleRate) {
            this.sampleRate = sampleRate;
        }

        @Override public int sampleRate() { return sampleRate; }
        @Override public void accept(AudioPresentationFrameView frame) { retained = frame; }
        @Override public void onReverseBoundary() {}
        @Override public void close() {}
    }

    private static final class InspectingSink implements AudioPresentationSink {
        private final int sampleRate;
        private short[] copied;
        private short[] readBySampleAt;

        private InspectingSink(int sampleRate) {
            this.sampleRate = sampleRate;
        }

        @Override public int sampleRate() { return sampleRate; }

        @Override
        public void accept(AudioPresentationFrameView frame) {
            copied = new short[frame.stereoFrames() * 2];
            readBySampleAt = new short[copied.length];
            frame.copyTo(copied, 0);
            for (int stereoFrame = 0; stereoFrame < frame.stereoFrames(); stereoFrame++) {
                readBySampleAt[stereoFrame * 2] = frame.sampleAt(stereoFrame, 0);
                readBySampleAt[stereoFrame * 2 + 1] = frame.sampleAt(stereoFrame, 1);
            }
        }

        @Override public void onReverseBoundary() {}
        @Override public void close() {}
    }
}
