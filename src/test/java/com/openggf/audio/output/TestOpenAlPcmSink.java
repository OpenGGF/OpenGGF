package com.openggf.audio.output;

import com.openggf.audio.presentation.AudioPresentationCommandQueue;
import com.openggf.audio.presentation.AudioPresentationMixer;
import com.openggf.audio.presentation.AudioPresentationProducer;
import com.openggf.audio.presentation.AudioPresentationCommand;
import com.openggf.audio.presentation.AudioPresentationDependencyResolver;
import com.openggf.audio.presentation.AudioVoiceRegistry;
import com.openggf.audio.presentation.DecodedPcm;
import com.openggf.audio.presentation.PresentationVoiceSnapshot;
import com.openggf.audio.presentation.ResolvedSmpsSfxSource;
import com.openggf.audio.presentation.SampleBackedVoice;
import com.openggf.audio.presentation.SmpsSfxInstantiation;
import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.driver.SmpsDriver;
import com.openggf.audio.smps.SmpsCoordFlagHandlerOwner;
import com.openggf.audio.smps.SmpsCoordFlagRuntimeState;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.LiveCaptureAudioHandle;
import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class TestOpenAlPcmSink {
    @Test
    void transportedFinalPcmIsCopiedBoundedAndObeysPauseAndFlush() {
        FakeDevice device = new FakeDevice(48_000);
        OpenAlPcmSink sink = sink(device);
        try {
            short[] packet = new short[1600];
            java.util.Arrays.fill(packet, (short) 1234);
            // Six 800-frame packets cross the sink's four-buffer prime threshold.
            for (int i = 0; i < 6; i++) sink.acceptStereoPcm(packet);
            java.util.Arrays.fill(packet, (short) 0);
            sink.updateDevice();
            assertEquals(3, device.enqueuedSamples.size());
            for (short[] queued : device.enqueuedSamples) {
                for (short value : queued) assertEquals(1234, value);
            }
            sink.pause();
            int remaining = sink.queuedStereoFrames();
            sink.acceptStereoPcm(new short[1600]);
            assertEquals(remaining, sink.queuedStereoFrames());
            sink.onReverseBoundary();
            assertEquals(0, sink.queuedStereoFrames());
            assertThrows(IllegalArgumentException.class,
                    () -> sink.acceptStereoPcm(new short[3]));
            assertThrows(IllegalArgumentException.class,
                    () -> sink.acceptStereoPcm(new short[96_002]));
        } finally { sink.close(); }
    }

    @Test
    void warmedAudibleCursorQueriesReusePrimitiveLedgerWithoutAllocation(@TempDir Path tempDir) throws Exception {
        allocationCounter(); // Keep the capability assumptions in the JUnit process.
        // Temurin 25 can charge 896 bytes between consecutive counter reads when
        // HotSpot compiles the counter itself, even with no cursor calls. Run the
        // same workload interpreted so the zero-byte assertion needs no allowance.
        Path output = tempDir.resolve("cursor-allocation.log");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classPath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        Process probe = new ProcessBuilder(java, "-Xint", "--enable-native-access=ALL-UNNAMED",
                "-Djava.io.tmpdir=" + tempDir, "-cp", classPath, TestOpenAlPcmSink.class.getName())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
        try {
            assertTrue(probe.waitFor(30, TimeUnit.SECONDS), "Cursor allocation probe timed out");
            assertEquals(0, probe.exitValue(), Files.readString(output));
        } finally {
            if (probe.isAlive()) probe.destroyForcibly();
        }
    }

    private static ThreadMXBean allocationCounter() {
        var rawBean = ManagementFactory.getThreadMXBean();
        Assumptions.assumeTrue(rawBean instanceof ThreadMXBean, "JVM cannot report per-thread allocation");
        ThreadMXBean bean = (ThreadMXBean) rawBean;
        Assumptions.assumeTrue(bean.isThreadAllocatedMemorySupported(), "JVM cannot report per-thread allocation");
        if (!bean.isThreadAllocatedMemoryEnabled()) {
            try {
                bean.setThreadAllocatedMemoryEnabled(true);
            } catch (SecurityException | UnsupportedOperationException ignored) {
                // Skip only the metric when the JVM disallows enabling it.
            }
        }
        Assumptions.assumeTrue(bean.isThreadAllocatedMemoryEnabled(), "JVM cannot enable thread allocation");
        Assumptions.assumeTrue(bean.getThreadAllocatedBytes(Thread.currentThread().threadId()) >= 0,
                "JVM cannot read thread allocation");
        return bean;
    }

    public static void main(String[] args) {
        FakeDevice device = new FakeDevice(48_000);
        OpenAlPcmSink sink = sink(device);
        AudioPresentationProducer producer = producer(sink, 48_000, 60);
        try {
            for (int frame = 0; frame < 6; frame++) producer.present(frame, PresentationMode.SILENT);
            sink.updateDevice();
            for (int frame = 6; frame < 130; frame++) producer.present(frame, PresentationMode.SILENT);
            device.consumed = 3_072;
            long expected = device.consumed + sink.droppedStereoFrames();
            for (int chunk = 0; chunk < 100; chunk++) assertEquals(expected * 100, queryCursor(sink, 100));
            ThreadMXBean bean = allocationCounter();
            long threadId = Thread.currentThread().threadId();
            // Measure only cursor queries, without the shared benchmark probe's
            // polymorphic Runnable call site or its unrelated heap/GC reads.
            // Warm this exact measured loop shape before enforcing the zero budget.
            for (int warm = 0; warm < 20; warm++) {
                assertEquals(expected * 10_000, measureCursor(bean, threadId, sink).checksum());
            }
            CursorMeasurement measured = measureCursor(bean, threadId, sink);
            assertEquals(expected * 10_000, measured.checksum());
            assertEquals(0, measured.allocatedBytes(), "an audible cursor query must reuse primitive gap storage");
        } finally { producer.close(); }
    }

    private static long queryCursor(OpenAlPcmSink sink, int count) {
        long checksum = 0;
        for (int index = 0; index < count; index++) checksum += sink.consumedStereoFrames();
        return checksum;
    }

    private static CursorMeasurement measureCursor(ThreadMXBean bean, long threadId, OpenAlPcmSink sink) {
        long before = bean.getThreadAllocatedBytes(threadId);
        long checksum = queryCursor(sink, 10_000);
        long allocated = bean.getThreadAllocatedBytes(threadId) - before;
        return new CursorMeasurement(checksum, allocated);
    }

    private record CursorMeasurement(long checksum, long allocatedBytes) { }

    @Test
    void deviceUpdatesRetireProlongedDropsWithoutAnAudibleCursorReader() {
        FakeDevice device = new FakeDevice(48_000);
        List<Throwable> failures = new ArrayList<>();
        OpenAlPcmSink sink = new OpenAlPcmSink(device, failures::add, () -> 0L, ignored -> { });
        AudioPresentationProducer producer = producer(sink, 48_000, 60);
        long frame = 0;
        try {
            for (int cycle = 0; cycle < 256; cycle++) {
                for (int packet = 0; packet < 121; packet++) producer.present(frame++, PresentationMode.SILENT);
                device.consumed = (long) device.enqueuedFrames.size() * OpenAlPcmSink.DEVICE_BUFFER_FRAMES;
                device.queuedBuffers = 0;
                // Ordinary gameplay updates its device without asking for a scene clock.
                sink.updateDevice();
            }
            assertTrue(failures.isEmpty(), "consumed boundaries must not accumulate while nobody reads the cursor");
            assertTrue(sink.droppedStereoFrames() > 48_000L * 256);
            device.consumed = (long) device.enqueuedFrames.size() * OpenAlPcmSink.DEVICE_BUFFER_FRAMES;
            device.queuedBuffers = 0;
            sink.updateDevice();
            assertEquals(device.consumed + sink.droppedStereoFrames(), sink.consumedStereoFrames(),
                    "the first cursor read includes every already consumed source-time gap exactly once");
            assertEquals(device.consumed + sink.droppedStereoFrames(), sink.consumedStereoFrames());
            sink.onReverseBoundary();
            assertEquals(0, sink.consumedStereoFrames());
        } finally { producer.close(); }
    }

    @Test
    void coalescesAtCapacityAndFailsOnceRatherThanLosingAnotherUnconsumedBoundary() {
        FakeDevice device = new FakeDevice(48_000);
        List<Throwable> failures = new ArrayList<>();
        OpenAlPcmSink sink = new OpenAlPcmSink(device, failures::add, () -> 0L, ignored -> { });
        AudioPresentationProducer producer = producer(sink, 48_000, 60);
        long frame = 0;
        try {
            for (int packet = 0; packet < 6; packet++) producer.present(frame++, PresentationMode.SILENT);
            sink.updateDevice();
            for (int boundary = 0; boundary < 64; boundary++) {
                for (int packet = 0; packet < 121; packet++) producer.present(frame++, PresentationMode.SILENT);
                if (boundary < 63) {
                    device.queuedBuffers = 0;
                    sink.updateDevice();
                }
            }
            for (int packet = 0; packet < 400; packet++) producer.present(frame++, PresentationMode.SILENT);
            assertTrue(failures.isEmpty(), "more drops at the last boundary must coalesce even at capacity");
            assertEquals(0, sink.consumedStereoFrames(), "none of the queued predecessors has been consumed");
            device.queuedBuffers = 0;
            sink.updateDevice();
            for (int packet = 0; packet < 121; packet++) producer.present(frame++, PresentationMode.SILENT);
            assertEquals(1, failures.size());
            assertTrue(failures.getFirst() instanceof IllegalStateException);
            assertTrue(failures.getFirst().getMessage().contains("64 source-time gap boundaries"));
            assertEquals(1, device.closeCount);
            assertEquals(-1, sink.consumedStereoFrames(), "failed timing must never return a fabricated cursor");
            sink.updateDevice();
            assertEquals(1, failures.size());
        } finally { producer.close(); }
    }

    @Test
    void aDeviceWithoutConsumedCursorSupportNeverInventsOneAfterDropsOrFlush() {
        OpenAlPcmSink.Device device = new OpenAlPcmSink.Device() {
            @Override public int initialize() { return 48_000; }
            @Override public void enqueue(short[] pcm, int frames, int sampleRate) { }
            @Override public QueueState update() { return new QueueState(0, 0, false); }
            @Override public void flush() { }
            @Override public void pause() { }
            @Override public void resume() { }
            @Override public void close() { }
        };
        OpenAlPcmSink sink = new OpenAlPcmSink(device, failure -> { throw new AssertionError(failure); },
                () -> 0L, ignored -> { });
        AudioPresentationProducer producer = producer(sink, 48_000, 60);
        try {
            for (int frame = 0; frame < 130; frame++) producer.present(frame, PresentationMode.SILENT);
            sink.updateDevice();
            assertTrue(sink.droppedStereoFrames() > 0);
            assertEquals(-1, sink.consumedStereoFrames());
            sink.onReverseBoundary();
            assertEquals(-1, sink.consumedStereoFrames());
        } finally { producer.close(); }
    }

    @Test
    void reportsSpeakerStarvationEvenWhenSoftwarePacketRemainderIsPending() {
        FakeDevice device = new FakeDevice(48_000);
        OpenAlPcmSink sink = sink(device);
        AudioPresentationProducer producer = producer(sink, 48_000, 60);
        try {
            for (int frame = 0; frame < 6; frame++) producer.present(frame, PresentationMode.SILENT);
            sink.updateDevice();
            device.consumed = 3_072;
            device.underruns = 1;
            assertEquals(1_728, sink.queuedStereoFrames());
            assertEquals(1, sink.underrunCount());
            assertEquals(1, sink.underrunCount(), "reading a transition must not count it again");
            sink.onReverseBoundary();
            assertEquals(0, sink.underrunCount());
        } finally { producer.close(); }
    }
    @Test
    void audibleClockSubtractsDeviceLatencyAndPreservesFractionalSampleOffset() {
        long tenAndAHalf = (10L << 32) + (1L << 31);
        assertEquals(109, com.openggf.desktop.OpenAlDevice.audibleSampleFrame(100, tenAndAHalf, 1_500_000, 1_000, 1.0));
        assertEquals(0, com.openggf.desktop.OpenAlDevice.audibleSampleFrame(0, tenAndAHalf, 20_000_000, 1_000, 1.0));
        assertEquals(110, com.openggf.desktop.OpenAlDevice.audibleSampleFrame(100, tenAndAHalf, 0, 1_000, 1.0));
    }
    @Test
    void audibleLatencyUsesPitchAndTheSlewApproximationIsSubFrame() {
        long offset = 10_000L << 32;
        assertEquals(5_176, com.openggf.desktop.OpenAlDevice.audibleSampleFrame(0, offset, 100_000_000, 48_000, 1.005));
        assertEquals(5_224, com.openggf.desktop.OpenAlDevice.audibleSampleFrame(0, offset, 100_000_000, 48_000, 0.995));
        double latencySeconds = 0.1;
        double sourceFrameError = 0.5 * 48_000 * 0.0005 * latencySeconds * latencySeconds;
        assertEquals(0.12, sourceFrameError, 1e-12,
                "500 ppm/s over 100 ms needs no pitch-history ring");
        long previous = 0;
        for (int observation = 0; observation < 1_000; observation++) {
            double ratio = 0.995 + Math.min(0.01, observation * 0.000001);
            long cursor = com.openggf.desktop.OpenAlDevice.audibleSampleFrame(0,
                    (10_000L + observation * 480L) << 32, 100_000_000, 48_000, ratio);
            assertTrue(cursor >= previous);
            previous = cursor;
        }
    }

    @Test
    void latencyRecalculationAtPauseCannotMoveAnObservedCursorBackward() {
        var clock = new AtomicLong();
        FakeDevice device = new FakeDevice(48_000);
        device.supportsRate = true;
        device.latencyNanos = 50_000_000;
        device.queuedBuffers = 1;
        OpenAlPcmSink sink = new OpenAlPcmSink(device,
                failure -> { throw new AssertionError(failure); }, clock::get, ignored -> { });
        try {
            for (int i = 0; i <= 60; i++) {
                clock.set(i * 1_000_000_000L);
                sink.updateDevice();
            }
            assertEquals(0.995, device.ratio, 1e-12);
            device.consumed = 2_500;
            assertEquals(112, sink.consumedStereoFrames());
            sink.pause();
            assertEquals(1.0, device.ratio);
            assertEquals(112, sink.consumedStereoFrames(), "unity latency subtraction alone would return 100");
            sink.resume();
            assertEquals(112, sink.consumedStereoFrames());
            device.consumed += 1_000;
            assertEquals(1_100, sink.consumedStereoFrames());
            sink.onReverseBoundary();
            assertEquals(0, sink.consumedStereoFrames(), "flush begins a fresh source coordinate");
        } finally { sink.close(); }
    }

    @Test
    void regulatedSpeakerLeavesCaptureHistoryClockAndProducerPcmIdentical() {
        FakeDevice regulatedDevice = new FakeDevice(48_000);
        regulatedDevice.supportsRate = true;
        FakeDevice controlDevice = new FakeDevice(48_000);
        AtomicLong clock = new AtomicLong();
        OpenAlPcmSink regulated = new OpenAlPcmSink(regulatedDevice,
                failure -> { throw new AssertionError(failure); }, clock::get, ignored -> { });
        OpenAlPcmSink control = new OpenAlPcmSink(controlDevice,
                failure -> { throw new AssertionError(failure); }, clock::get, ignored -> { });
        short[] source = stereoRamp(48_000);
        var producer = producer(regulated, 48_000, 60, sourceRegistry(48_000, source));
        var nominal = producer(control, 48_000, 60, sourceRegistry(48_000, source));
        try {
            producer.setHistoryArmed(true);
            nominal.setHistoryArmed(true);
            try (var capture = producer.attachCapture(60); var reference = nominal.attachCapture(60)) {
                short[] actual = new short[1_600], expected = new short[1_600];
                for (int frame = 0; frame < 100; frame++) {
                    clock.addAndGet(16_666_667L);
                    producer.present(frame, PresentationMode.FORWARD);
                    nominal.present(frame, PresentationMode.FORWARD);
                    regulated.updateDevice();
                    control.updateDevice();
                    assertEquals(800, capture.drainPresentationFrame(actual));
                    assertEquals(800, reference.drainPresentationFrame(expected));
                    assertArrayEquals(expected, actual);
                    assertEquals(nominal.transactionFingerprint().clock(), producer.transactionFingerprint().clock());
                    assertEquals(nominal.transactionFingerprint().history(), producer.transactionFingerprint().history());
                }
                assertTrue(regulated.playbackRate() > 1, "the speaker servo must actually trim during this witness");
                assertTrue(regulated.droppedStereoFrames() > 0, "speaker recovery must leave the recording intact");
                assertEquals(1.0, control.playbackRate());
                producer.beginReverse(1);
                nominal.beginReverse(1);
                producer.present(100, PresentationMode.REVERSE);
                nominal.present(100, PresentationMode.REVERSE);
                assertEquals(800, capture.drainPresentationFrame(actual));
                assertEquals(800, reference.drainPresentationFrame(expected));
                assertArrayEquals(expected, actual, "reverse history bytes also stay unchanged");
            }
        } finally {
            producer.close();
            nominal.close();
        }
        assertEquals(regulatedDevice.enqueuedFrames, controlDevice.enqueuedFrames);
        for (int packet = 0; packet < regulatedDevice.enqueuedSamples.size(); packet++) {
            assertArrayEquals(controlDevice.enqueuedSamples.get(packet), regulatedDevice.enqueuedSamples.get(packet));
        }
    }

    @Test
    void catchUpKeepsQueuedAudioAndSplicesTheNewestTailAtTheAudibleBoundary() {
        FakeDevice device = new FakeDevice(48_000);
        try (OpenAlPcmSink sink = sink(device)) {
            short[] ramp = stereoRamp(10_240);
            sink.acceptStereoPcm(java.util.Arrays.copyOf(ramp, 4_096 * 2));
            sink.updateDevice();
            device.consumed = 3_072;
            device.queuedBuffers = 0;
            sink.acceptStereoPcm(java.util.Arrays.copyOfRange(ramp, 4_096 * 2, 7_168 * 2));
            sink.updateDevice();
            sink.acceptStereoPcm(java.util.Arrays.copyOfRange(ramp, 7_168 * 2, ramp.length));
            sink.updateDevice();
            assertEquals(4_096, sink.backlogStereoFrames());
            assertEquals(3_072, sink.droppedStereoFrames());
            assertEquals(6, device.enqueuedFrames.size(), "leave all three restarted buffers alone");
            device.consumed = 4_096;
            device.queuedBuffers = 2;
            sink.updateDevice();
            short[] splice = device.enqueuedSamples.getLast();
            assertEquals(ramp[6_144 * 2], splice[0], "start without a step after the last queued sample");
            assertArrayEquals(java.util.Arrays.copyOfRange(ramp, (9_216 + 128) * 2, ramp.length),
                    java.util.Arrays.copyOfRange(splice, 128 * 2, splice.length),
                    "after the short blend the newest stereo samples must be intact");
            device.consumed = 6_143;
            assertEquals(6_143, sink.consumedStereoFrames());
            device.consumed++;
            assertEquals(9_216, sink.consumedStereoFrames(), "count the skipped interval exactly once");
            assertEquals(9_216, sink.consumedStereoFrames());

            sink.onReverseBoundary();
            sink.acceptStereoPcm(new short[6_144 * 2]);
            sink.updateDevice();
            assertEquals(3_072, sink.droppedStereoFrames(), "a new transport starts outside stall recovery");
            assertEquals(0, sink.consumedStereoFrames());
        }
    }

    @Test
    void audibleCursorIncludesDroppedSourceTimeOnlyAfterQueuedPredecessors() {
        FakeDevice device = new FakeDevice(48_000);
        OpenAlPcmSink sink = sink(device);
        AudioPresentationProducer producer = producer(sink, 48_000, 60);
        try {
            for (int frame = 0; frame < 6; frame++) producer.present(frame, PresentationMode.SILENT);
            sink.updateDevice();
            for (int frame = 6; frame < 130; frame++) producer.present(frame, PresentationMode.SILENT);
            assertTrue(sink.droppedStereoFrames() > 0);
            assertEquals(0, sink.consumedStereoFrames());
            device.consumed = 3_072;
            assertEquals(3_072 + sink.droppedStereoFrames(), sink.consumedStereoFrames());
            sink.onReverseBoundary();
            assertEquals(0, sink.consumedStereoFrames());
        } finally { producer.close(); }
    }
    @Test
    void primesThreeDeviceBuffersBeforeStartingPlayback() {
        FakeDevice device = new FakeDevice(57_600);
        OpenAlPcmSink sink = sink(device);
        short[] source = stereoRamp(4_800);
        AudioPresentationProducer producer = producer(
                sink, 57_600, 60, sourceRegistry(57_600, source));
        int queued;
        try {
            producer.present(0, PresentationMode.FORWARD);
            producer.present(1, PresentationMode.FORWARD);
            producer.present(2, PresentationMode.FORWARD);
            sink.updateDevice();
            assertEquals(List.of(), device.enqueuedFrames);
            producer.present(3, PresentationMode.FORWARD);
            sink.updateDevice();
            assertTrue(device.enqueuedFrames.isEmpty());
            producer.present(4, PresentationMode.FORWARD);
            sink.updateDevice();
            queued = sink.queuedStereoFrames();
        } finally { producer.close(); }

        assertEquals(List.of(1_024, 1_024, 1_024),
                device.enqueuedFrames);
        assertArrayEquals(java.util.Arrays.copyOf(source, 1_024 * 2),
                device.enqueuedSamples.getFirst());
        assertEquals(1_728, queued);
    }

    @Test
    void reverseBoundaryFlushesDeviceAndSpeakerFifoBeforeReprime() {
        FakeDevice device = new FakeDevice(48_000);
        OpenAlPcmSink sink = sink(device);
        AudioPresentationProducer producer = producer(sink, 48_000, 60);
        try {
            producer.present(0, PresentationMode.SILENT);
            assertEquals(800, sink.queuedStereoFrames());
            producer.beginReverse(1.0);
        } finally { producer.close(); }

        assertEquals(0, sink.queuedStereoFrames());
        assertEquals(1, device.flushCount);
    }

    @Test
    void pausedSinkDoesNotAccumulateSilenceAcrossFocusTransitions() {
        FakeDevice device = new FakeDevice(48_000);
        OpenAlPcmSink sink = sink(device);
        AudioPresentationProducer producer = producer(sink, 48_000, 60);
        try {
            for (int frame = 0; frame < 6; frame++) {
                producer.present(frame, PresentationMode.FORWARD);
            }
            sink.updateDevice();
            assertEquals(1_728, sink.queuedStereoFrames());

            sink.pause();
            sink.pause();
            for (int frame = 6; frame < 184; frame++) {
                producer.present(frame, PresentationMode.SILENT);
                sink.updateDevice();
            }
            sink.pause();

            assertEquals(1_728, sink.queuedStereoFrames());
            assertEquals(1, device.pauseCount);
            sink.resume();
            assertEquals(1, device.resumeCount);
        } finally {
            producer.close();
        }
    }

    @Test
    void stalledDeviceDoesNotBlockProducerAndDropsSpeakerOnlyPcm() {
        FakeDevice device = new FakeDevice(10);
        OpenAlPcmSink sink = sink(device);
        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
            AudioPresentationProducer producer = producer(sink, 10, 1);
            try {
                for (int frame = 0; frame < 10_000; frame++) {
                    producer.present(frame, PresentationMode.SILENT);
                }
            } finally {
                producer.close();
            }
        });
        assertTrue(sink.droppedStereoFrames() > 0);
    }

    @Test
    void overrunWarningIsRateLimitedToOncePerSecond() {
        FakeDevice device = new FakeDevice(10);
        AtomicLong nanos = new AtomicLong();
        List<String> warnings = new ArrayList<>();
        OpenAlPcmSink sink = new OpenAlPcmSink(device, ignored -> {
        }, nanos::get, warnings::add);
        AudioPresentationProducer producer = producer(sink, 10, 1);
        try {
            for (int frame = 0; frame < 5; frame++) {
                producer.present(frame, PresentationMode.SILENT);
            }
            assertEquals(1, warnings.size());
            nanos.set(999_999_999L);
            producer.present(5, PresentationMode.SILENT);
            assertEquals(1, warnings.size());
            nanos.set(1_000_000_000L);
            producer.present(6, PresentationMode.SILENT);
            assertEquals(2, warnings.size());
        } finally {
            producer.close();
        }
    }

    @Test
    void enqueueFailureAtomicallyRequestsNoDeviceReplacementOnce() {
        FakeDevice device = new FakeDevice(61_440);
        device.failEnqueue = true;
        AtomicInteger failures = new AtomicInteger();
        OpenAlPcmSink sink = new OpenAlPcmSink(device,
                ignored -> failures.incrementAndGet(), System::nanoTime,
                ignored -> {
                });
        AudioPresentationProducer producer = producer(sink, 61_440, 60);
        try {
            producer.present(0, PresentationMode.SILENT);
            producer.present(1, PresentationMode.SILENT);
            producer.present(2, PresentationMode.SILENT);
            producer.present(3, PresentationMode.SILENT);
            sink.updateDevice();
            sink.updateDevice();
        } finally { producer.close(); }

        assertEquals(1, failures.get());
        assertEquals(1, device.closeCount);
        assertEquals(0, sink.queuedStereoFrames());
    }

    @Test
    void updateFailureClearsStaleSpeakerPacketsAndRequestsReplacementOnce() {
        FakeDevice device = new FakeDevice(48_000);
        device.failUpdate = true;
        AtomicInteger failures = new AtomicInteger();
        OpenAlPcmSink sink = new OpenAlPcmSink(device,
                ignored -> failures.incrementAndGet(), System::nanoTime,
                ignored -> {
                });
        AudioPresentationProducer producer = producer(sink, 48_000, 60);
        try {
            producer.present(0, PresentationMode.SILENT);
            sink.updateDevice();
            sink.updateDevice();
        } finally { producer.close(); }

        assertEquals(1, failures.get());
        assertEquals(1, device.closeCount);
        assertEquals(0, sink.queuedStereoFrames());
    }

    @Test
    void rateControlProgrammingFaultDoesNotRetireTheDevice() {
        FakeDevice device = new FakeDevice(48_000);
        device.supportsRate = true;
        var fault = new IllegalArgumentException("bad clock input");
        List<Throwable> failures = new ArrayList<>();
        try (var sink = new OpenAlPcmSink(device, failures::add,
                () -> { throw fault; }, ignored -> { })) {
            assertSame(fault, assertThrows(IllegalArgumentException.class, sink::updateDevice));
            assertTrue(failures.isEmpty());
            assertEquals(0, device.closeCount);
        }
    }

    @Test
    void deviceCleanupFailureDoesNotPreventNoDeviceReplacement() {
        FakeDevice device = new FakeDevice(48_000);
        device.failUpdate = true;
        device.failClose = true;
        List<Throwable> failures = new ArrayList<>();
        OpenAlPcmSink sink = new OpenAlPcmSink(device,
                failures::add, System::nanoTime, ignored -> {
                });

        sink.updateDevice();

        assertEquals(1, failures.size());
        assertEquals(1, failures.getFirst().getSuppressed().length);
        assertEquals(1, device.closeCount);
    }

    @Test
    void closeIsIdempotent() {
        FakeDevice device = new FakeDevice(48_000);
        OpenAlPcmSink sink = sink(device);
        sink.close();
        sink.close();

        assertEquals(1, device.closeCount);
    }

    @Test
    void replacingOnlyTheSinkPreservesProducerHistoryClockCaptureAndNextPacket() {
        FakeDevice device = new FakeDevice(48_000);
        OpenAlPcmSink first = sink(device);
        short[] source = stereoRamp(4_800);
        AudioPresentationProducer producer = producer(
                first, 48_000, 60, sourceRegistry(48_000, source));
        RecordingSink controlSink = new RecordingSink(48_000);
        AudioPresentationProducer control = producer(
                controlSink, 48_000, 60, sourceRegistry(48_000, source));
        producer.setHistoryArmed(true);
        control.setHistoryArmed(true);
        producer.present(0, PresentationMode.FORWARD);
        control.present(0, PresentationMode.FORWARD);
        producer.beginReverse(1.0);
        control.beginReverse(1.0);
        LiveCaptureAudioHandle capture = producer.attachCapture(60);
        var before = producer.transactionFingerprint();
        RecordingSink replacement = new RecordingSink(48_000);

        producer.replaceSink(replacement);

        assertEquals(before, producer.transactionFingerprint());
        assertEquals(1, before.voiceIdentities().size());
        assertTrue(before.history().storedFrames() > 0);
        assertTrue(before.reverseActive());
        assertEquals(1, before.captureCount());
        producer.present(1, PresentationMode.REVERSE);
        control.present(1, PresentationMode.REVERSE);
        short[] captured =
                new short[capture.maxStereoFramesPerPacket() * 2];
        int frames = capture.drainPresentationFrame(captured);
        assertEquals(replacement.frames, frames);
        assertTrue(java.util.Arrays.stream(toInts(replacement.samples))
                .anyMatch(sample -> sample != 0));
        assertArrayEquals(controlSink.samples, replacement.samples,
                "sink replacement must not change the exact next PCM packet");
        assertArrayEquals(replacement.samples,
                java.util.Arrays.copyOf(captured, frames * 2));
        capture.close();
        producer.close();
        control.close();
    }

    @Test
    void streamingWritesKeepUnacceptedPcmAndRecoverWithoutRepriming() {
        StreamingDevice device = new StreamingDevice();
        var sink = new QueuedPcmSink(device, failure -> { throw new AssertionError(failure); },
                System::nanoTime, ignored -> { });
        short[] source = stereoRamp(4_800);
        RecordingSink reference = new RecordingSink(48_000);
        var producer = producer(sink, 48_000, 60, sourceRegistry(48_000, source));
        var control = producer(reference, 48_000, 60, sourceRegistry(48_000, source));
        try {
            List<Short> expected = new ArrayList<>();
            for (int frame = 0; frame < 3; frame++) {
                producer.present(frame, PresentationMode.FORWARD);
                control.present(frame, PresentationMode.FORWARD);
                for (short sample : reference.samples) expected.add(sample);
            }
            sink.updateDevice();
            assertEquals(400, device.queued);
            sink.updateDevice();
            assertEquals(1_600, device.queued, "fill the frame target even with a partially consumed chunk");
            assertEquals(expected.subList(0, 3_200), device.written);

            device.queued = 0;
            sink.updateDevice();
            assertEquals(800, device.queued, "send the next packet immediately after starvation");
            assertEquals(expected, device.written);

            sink.onReverseBoundary();
            producer.present(3, PresentationMode.FORWARD);
            sink.updateDevice();
            assertEquals(0, device.queued, "a rewind flush requires a new prime");
        } finally {
            producer.close();
            control.close();
        }
    }

    @Test
    void streamingPrimesWhenFifoIsFullEvenIfTheDeviceRequestsMore() {
        int sampleRate = 2_000;
        StreamingDevice device = new StreamingDevice(sampleRate);
        var sink = new QueuedPcmSink(device, failure -> { throw new AssertionError(failure); },
                System::nanoTime, ignored -> { });
        var producer = producer(sink, sampleRate, 2);
        try {
            producer.present(0, PresentationMode.FORWARD);
            sink.updateDevice();
            assertEquals(0, device.queued);
            producer.present(1, PresentationMode.FORWARD);
            assertEquals(sampleRate, sink.queuedStereoFrames());
            sink.updateDevice();
            sink.updateDevice();
            assertEquals(1_600, device.queued);
        } finally {
            producer.close();
        }
    }

    @Test
    void streamingRecoveryRespectsPartialNativeWriteAndNewRoutePrime() {
        StreamingDevice device = new StreamingDevice();
        try (var sink = new QueuedPcmSink(device, failure -> { throw new AssertionError(failure); },
                System::nanoTime, ignored -> { })) {
            sink.acceptStereoPcm(stereoRamp(2_400));
            sink.updateDevice();
            assertEquals(400, device.queued);
            device.buffering = new StreamingDevice.StreamBuffering(1_800, 2_800, 100);
            sink.acceptStereoPcm(stereoRamp(4_000));
            sink.updateDevice();
            assertEquals(2_800, sink.backlogStereoFrames());
            assertEquals(1_800, device.queued);
            assertEquals(1_000, sink.queuedStereoFrames());
            assertEquals(3_600, sink.droppedStereoFrames());
            assertEquals(0, sink.consumedStereoFrames(), "the old device head still plays");
            device.queued = 1_401;
            assertEquals(399, sink.consumedStereoFrames());
            device.queued--;
            assertEquals(4_000, sink.consumedStereoFrames(), "skip only at the software join");

            device.queued = 0;
            device.underruns++;
            sink.acceptStereoPcm(stereoRamp(3_000));
            sink.updateDevice();
            assertEquals(2_800, sink.backlogStereoFrames(), "starvation uses the smaller recovery margin");
            assertEquals(4_800, sink.droppedStereoFrames());
            assertEquals(0, device.written.get(1_800 * 2).shortValue(), "fade in from silence");
            sink.onReverseBoundary();
            assertEquals(0, sink.consumedStereoFrames());
            assertEquals(0, sink.underrunCount());
            device.underruns++;
            assertEquals(2, sink.cumulativeUnderrunCount());
        }
    }

    @Test
    void focusInterruptionRetiresStalePcmWithoutResettingTheSourceCursor() {
        StreamingDevice device = new StreamingDevice();
        try (var sink = new QueuedPcmSink(device, failure -> { throw new AssertionError(failure); },
                System::nanoTime, ignored -> { })) {
            sink.acceptStereoPcm(stereoRamp(2_400));
            sink.updateDevice();
            device.interrupted = true;
            sink.updateDevice();
            assertEquals(2_400, sink.consumedStereoFrames());
            sink.acceptStereoPcm(stereoRamp(800));
            sink.updateDevice();
            assertEquals(3_200, sink.consumedStereoFrames());
            assertEquals(0, sink.queuedStereoFrames());
            assertEquals(0, device.queued);
            device.interrupted = false;
            sink.acceptStereoPcm(new short[800 * 2]);
            sink.updateDevice();
            assertEquals(0, device.queued, "restore the reserve after focus returns");
            sink.acceptStereoPcm(new short[1_600 * 2]);
            sink.updateDevice();
            assertEquals(1_600, device.queued);
            assertTrue(device.written.subList(400 * 2, device.written.size()).stream().allMatch(s -> s == 0));
            assertEquals(3_200, sink.consumedStereoFrames());
        }
    }

    private static final class StreamingDevice implements OpenAlPcmSink.Device {
        private StreamBuffering buffering = new StreamBuffering(1_600, 2_400, 100);
        private final int sampleRate;
        private final List<Short> written = new ArrayList<>();
        private int queued;
        private boolean partial = true;
        private boolean interrupted;
        private int underruns;
        private int flushedFrames;

        private StreamingDevice() { this(48_000); }
        private StreamingDevice(int sampleRate) { this.sampleRate = sampleRate; }

        @Override public int initialize() { return sampleRate; }
        @Override public StreamBuffering streamBuffering() { return buffering; }
        @Override public QueueState update() { return new QueueState(0, queued, queued > 0); }
        @Override public void enqueue(short[] pcm, int frames, int rate) { throw new AssertionError(); }
        @Override public int writeAvailable(short[] pcm, int frames, int rate) {
            int count = partial ? 400 : frames;
            partial = false;
            for (int sample = 0; sample < count * 2; sample++) written.add(pcm[sample]);
            queued += count;
            return count;
        }
        @Override public boolean discardInterruptedStream() {
            if (interrupted) queued = 0;
            return interrupted;
        }
        @Override public long consumedStereoFrames() { return written.size() / 2 - flushedFrames - queued; }
        @Override public long underrunCount() { return underruns; }
        @Override public void flush() {
            queued = underruns = 0;
            flushedFrames = written.size() / 2;
        }
        @Override public void pause() { }
        @Override public void resume() { }
        @Override public void close() { }
    }

    private static OpenAlPcmSink sink(FakeDevice device) {
        return new OpenAlPcmSink(device, ignored -> {
        }, System::nanoTime, ignored -> {
        });
    }

    private static AudioPresentationProducer producer(
            AudioPresentationSink sink, int sampleRate, int frameRate) {
        return producer(sink, sampleRate, frameRate,
                new AudioVoiceRegistry());
    }

    private static AudioPresentationProducer producer(
            AudioPresentationSink sink, int sampleRate, int frameRate,
            AudioVoiceRegistry registry) {
        int maxFrames = (sampleRate + frameRate - 1) / frameRate;
        return new AudioPresentationProducer(sampleRate, frameRate,
                sampleRate, 0, registry,
                new AudioPresentationCommandQueue(),
                new AudioPresentationMixer(maxFrames), sink);
    }

    private static AudioVoiceRegistry sourceRegistry(
            int sampleRate, short[] source) {
        DecodedPcm pcm = new DecodedPcm(
                "source-bearing-test", 2, sampleRate, source);
        AudioPresentationDependencyResolver resolver =
                new AudioPresentationDependencyResolver() {
                    @Override public DecodedPcm resolvePcm(String assetId) {
                        return pcm;
                    }

                };
        AudioVoiceRegistry registry = new AudioVoiceRegistry(
                new SmpsSfxInstantiation() {
                    @Override public SmpsSequencer instantiateCached(
                            ResolvedSmpsSfxSource ignored,
                            SmpsDriver currentOwner) {
                        return null;
                    }

                },
                resolver,
                new SmpsCoordFlagHandlerOwner(
                        new SmpsCoordFlagRuntimeState()),
                ignored -> {
                });
        SampleBackedVoice voice = SampleBackedVoice.oneShot(
                1, 10, pcm, sampleRate, 1.0f, 1.0f);
        registry.apply(
                AudioPresentationCommand.StartSampleSfx.fromVoice(voice));
        return registry;
    }

    private static short[] stereoRamp(int stereoFrames) {
        short[] samples = new short[stereoFrames * 2];
        for (int sample = 0; sample < samples.length; sample++) {
            samples[sample] = (short) (sample + 1);
        }
        return samples;
    }

    private static int[] toInts(short[] samples) {
        int[] converted = new int[samples.length];
        for (int index = 0; index < samples.length; index++) {
            converted[index] = samples[index];
        }
        return converted;
    }

    private static final class FakeDevice implements OpenAlPcmSink.Device {
        long consumed;
        long underruns;
        long latencyNanos;
        boolean supportsRate;
        double ratio = 1;

        @Override public boolean supportsPlaybackRate() { return supportsRate; }
        @Override public void setPlaybackRate(double ratio) { this.ratio = ratio; }

        @Override public long consumedStereoFrames() {
            return latencyNanos == 0 ? consumed : com.openggf.desktop.OpenAlDevice.audibleSampleFrame(
                    0, consumed << 32, latencyNanos, sampleRate, ratio);
        }
        @Override public long underrunCount() { return underruns; }
        private final int sampleRate;
        private final List<Integer> enqueuedFrames = new ArrayList<>();
        private final List<short[]> enqueuedSamples = new ArrayList<>();
        private boolean failEnqueue;
        private boolean failUpdate;
        private boolean failClose;
        private int flushCount;
        private int closeCount;
        private int queuedBuffers;
        private int pauseCount;
        private int resumeCount;

        private FakeDevice(int sampleRate) {
            this.sampleRate = sampleRate;
        }

        @Override
        public int initialize() {
            return sampleRate;
        }

        @Override
        public void enqueue(
                short[] stereoPcm, int stereoFrames, int sampleRate) {
            if (failEnqueue) {
                throw new IllegalStateException("enqueue");
            }
            enqueuedFrames.add(stereoFrames);
            enqueuedSamples.add(java.util.Arrays.copyOf(
                    stereoPcm, stereoFrames * 2));
            queuedBuffers++;
        }

        @Override
        public QueueState update() {
            if (failUpdate) {
                throw new IllegalStateException("update");
            }
            return new QueueState(queuedBuffers, (long) queuedBuffers * 1_024, queuedBuffers > 0);
        }

        @Override
        public void flush() {
            consumed = 0;
            underruns = 0;
            flushCount++;
            queuedBuffers = 0;
        }

        @Override
        public void pause() {
            pauseCount++;
        }

        @Override
        public void resume() {
            resumeCount++;
        }

        @Override
        public void close() {
            closeCount++;
            if (failClose) {
                throw new IllegalStateException("close");
            }
        }
    }

    private static final class RecordingSink
            implements AudioPresentationSink {
        private final int sampleRate;
        private short[] samples = new short[0];
        private int frames;

        private RecordingSink(int sampleRate) {
            this.sampleRate = sampleRate;
        }

        @Override public int sampleRate() {
            return sampleRate;
        }

        @Override
        public void accept(
                com.openggf.audio.presentation.AudioPresentationFrameView frame) {
            frames = frame.stereoFrames();
            samples = new short[frames * 2];
            frame.copyTo(samples, 0);
        }

        @Override public void onReverseBoundary() {
        }

        @Override public void close() {
        }
    }
}
