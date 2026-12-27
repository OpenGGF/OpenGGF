package com.openggf.audio.output;

import com.openggf.audio.presentation.AudioPresentationFrameView;
import com.openggf.platform.PcmDevice;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Bounded final-PCM speaker sink. The device receives stereo frames
 * and never owns a mixer voice, decoder, or presentation cursor.
 */
public class QueuedPcmSink implements AudioPresentationSink {
    public static final int DEVICE_BUFFER_FRAMES = PcmDevice.BUFFER_STEREO_FRAMES;
    private static final long WARNING_INTERVAL_NANOS = 1_000_000_000L;
    // Match the former streamer: one 21 ms buffer is not enough to absorb
    // ordinary game-loop scheduling jitter without stopping the AL source.
    private static final int DEVICE_QUEUE_TARGET = 3;
    // Keep one FIFO buffer beyond the device queue so regulation starts at its target.
    private static final int DEVICE_PRIME_FRAMES =
            DEVICE_BUFFER_FRAMES * (DEVICE_QUEUE_TARGET + 1);
    // A bounded ledger for source discontinuities still behind audible PCM.
    // Unusually delayed/unavailable cursors fail explicitly instead of growing it.
    private static final int SOURCE_GAP_CAPACITY = 64;

    private final PcmDevice device;
    private final Consumer<Throwable> failureHandler;
    private final LongSupplier nanoTime;
    private final Consumer<String> warning;
    private final int sampleRate;
    private final SpeakerPacketFifo fifo;
    private final short[] packetScratch;
    private final short[] deviceScratch =
            new short[DEVICE_BUFFER_FRAMES * 2];

    private final QueueDepthServo servo = new QueueDepthServo();
    private long backlogStereoFrames;
    private boolean warned;
    private long lastWarningNanos;
    private boolean paused;
    private boolean failed;
    private boolean closed;
    private long deviceEnqueuedStereoFrames;
    private boolean streamPrimed;
    private long previousUnderruns;
    private long recoveryEndFrame;
    private long recoveryPeakFrames;
    private long consumedSourceGapFrames;
    private long lastConsumedStereoFrames;
    private final long[] sourceGapBoundaries = new long[SOURCE_GAP_CAPACITY];
    private final long[] sourceGapFrames = new long[SOURCE_GAP_CAPACITY];
    private int sourceGapHead, sourceGapCount;

    public QueuedPcmSink(
            PcmDevice device,
            Consumer<Throwable> failureHandler,
            LongSupplier nanoTime,
            Consumer<String> warning) {
        this.device = Objects.requireNonNull(device, "device");
        this.failureHandler =
                Objects.requireNonNull(failureHandler, "failureHandler");
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
        this.warning = Objects.requireNonNull(warning, "warning");
        int initializedRate;
        try {
            initializedRate = device.initialize();
            if (device.supportsPlaybackRate()) device.setPlaybackRate(1.0);
        } catch (Throwable failure) {
            closeDeviceAfterFailure(failure);
            throw failure;
        }
        if (initializedRate <= 0) {
            IllegalStateException failure = new IllegalStateException(
                    "PCM device returned an invalid sample rate");
            closeDeviceAfterFailure(failure);
            throw failure;
        }
        sampleRate = initializedRate;
        fifo = new SpeakerPacketFifo(sampleRate);
        packetScratch = new short[Math.multiplyExact(sampleRate, 2)];
    }

    @Override
    public int sampleRate() {
        return sampleRate;
    }

    @Override
    public void accept(AudioPresentationFrameView frame) {
        Objects.requireNonNull(frame, "frame");
        if (closed || failed || paused) {
            return;
        }
        int stereoFrames = frame.stereoFrames();
        if (stereoFrames > sampleRate) {
            fail(new IllegalArgumentException(
                    "presentation packet exceeds one second"));
            return;
        }
        frame.copyTo(packetScratch, 0);
        offerCopiedPacket(stereoFrames);
    }

    /** Accepts final worker PCM at this sink's negotiated rate; copies before returning. */
    public void acceptStereoPcm(short[] samples) {
        Objects.requireNonNull(samples, "samples");
        if (samples.length % 2 != 0 || samples.length / 2 > sampleRate) {
            throw new IllegalArgumentException("Invalid final stereo PCM packet");
        }
        if (closed || failed || paused) return;
        System.arraycopy(samples, 0, packetScratch, 0, samples.length);
        offerCopiedPacket(samples.length / 2);
    }

    private void offerCopiedPacket(int stereoFrames) {
        long droppedBefore = fifo.droppedStereoFrames();
        fifo.offer(packetScratch, stereoFrames);
        if (fifo.droppedStereoFrames() != droppedBefore) {
            // A drop removes the oldest not-yet-device PCM. Attach the source-time
            // gap after already queued device packets, rather than jumping the
            // audible cursor while those preceding packets are still sounding.
            if (!recordSourceGap(fifo.droppedStereoFrames() - droppedBefore)) return;
            warnOverrun();
        }
    }

    public void updateDevice() {
        if (closed || failed || paused) {
            return;
        }
        try {
            if (device.discardInterruptedStream()) {
                // Keep the presentation cursor in the same source coordinate. The
                // host has retired its queue, so the join is already audible.
                retireSourceGaps(device.consumedStereoFrames());
                int skipped = fifo.queuedStereoFrames();
                if (skipped > 0 && !recordSourceGap(skipped)) return;
                fifo.skipWithCrossfade(skipped, false);
                if (streamPrimed) resetPlaybackRate();
                streamPrimed = false;
                backlogStereoFrames = recoveryEndFrame = recoveryPeakFrames = 0;
                return;
            }
            PcmDevice.QueueState queue = device.update();
            PcmDevice.StreamBuffering streaming = device.streamBuffering();
            int deviceQueuedBuffers = queue.queuedBuffers();
            // Retire old boundaries before recording another one, even when no
            // scene reads the audible cursor. An unavailable cursor retires nothing.
            if (sourceGapCount > 0) retireSourceGaps(device.consumedStereoFrames());
            backlogStereoFrames = fifo.queuedStereoFrames() + queue.queuedSourceFrames();
            int target = streaming == null ? DEVICE_PRIME_FRAMES : streaming.primeFrames();
            boolean hasQueuedAudio = streaming == null ? deviceQueuedBuffers > 0 : queue.queuedSourceFrames() > 0;
            boolean started = streaming == null ? deviceEnqueuedStereoFrames > 0 : streamPrimed;
            if (!recoverSpeakerBacklog(queue.queuedSourceFrames(), target,
                    started && !hasQueuedAudio, queue.playing() && hasQueuedAudio)) return;
            if (device.supportsPlaybackRate()) {
                double previous = servo.ratio;
                servo.update(nanoTime.getAsLong(), backlogStereoFrames, target, queue.playing() && hasQueuedAudio);
                if (previous != servo.ratio) device.setPlaybackRate(servo.ratio);
            }
            if (streaming != null) {
                writeStream(streaming, queue.queuedSourceFrames());
                return;
            }
            int requiredFrames = deviceQueuedBuffers == 0
                    ? DEVICE_PRIME_FRAMES : DEVICE_BUFFER_FRAMES;
            while (deviceQueuedBuffers < DEVICE_QUEUE_TARGET
                    && fifo.queuedStereoFrames() >= requiredFrames) {
                int drained = fifo.drain(
                        deviceScratch, DEVICE_BUFFER_FRAMES);
                device.enqueue(deviceScratch, drained, sampleRate);
                deviceEnqueuedStereoFrames += drained;
                deviceQueuedBuffers++;
                requiredFrames = DEVICE_BUFFER_FRAMES;
            }
        } catch (IllegalStateException | UnsatisfiedLinkError failure) {
            // The device reports output errors as IllegalStateException. A missing
            // native entry point also prevents output. Let other faults escape.
            fail(failure);
        }
    }

    private boolean recoverSpeakerBacklog(long queuedFrames, int primeFrames, boolean starved, boolean playing) {
        if (starved) {
            extendRecovery(primeFrames);
        }
        long played = deviceEnqueuedStereoFrames - queuedFrames;
        boolean recovering = played < recoveryEndFrame;
        // Slow ticks can take several refills to repay the stall. A new peak
        // extends recovery, but an ordinary packet replacing played PCM does not.
        if (recovering && backlogStereoFrames > recoveryPeakFrames) extendRecovery(primeFrames);
        // Leave one buffer of slack while recovering. During normal startup
        // and drift correction, allow a whole prime of packet and pump jitter.
        int margin = recovering ? Math.min(DEVICE_BUFFER_FRAMES, primeFrames) : primeFrames;
        long excess = backlogStereoFrames - primeFrames;
        if (excess <= margin || fifo.queuedStereoFrames() == 0) return true;

        // Preserve queued device buffers. Only skip at the join with the software
        // FIFO, so the audible cursor advances across the gap at that join.
        int skip = (int) Math.min(fifo.queuedStereoFrames(), excess);
        if (!recordSourceGap(skip)) return false;
        fifo.skipWithCrossfade(skip, playing);
        backlogStereoFrames -= skip;
        extendRecovery(primeFrames);
        return true;
    }

    private void extendRecovery(int primeFrames) {
        recoveryPeakFrames = backlogStereoFrames;
        recoveryEndFrame = deviceEnqueuedStereoFrames + primeFrames;
    }

    private void writeStream(PcmDevice.StreamBuffering buffering, long queuedFrames) {
        // A new source, focus interruption or rewind flush needs the startup reserve.
        // Holding playable PCM after starvation extends the audible gap.
        int primeFrames = Math.min(buffering.primeFrames(), sampleRate);
        if (!streamPrimed && fifo.queuedStereoFrames() < primeFrames) return;
        int space = (int) Math.max(0, buffering.targetFrames() - queuedFrames);
        while (Math.min(space, fifo.queuedStereoFrames()) >= buffering.minimumWriteFrames()) {
            int pending = fifo.peek(deviceScratch, Math.min(space, DEVICE_BUFFER_FRAMES));
            int written = device.writeAvailable(deviceScratch, pending, sampleRate);
            if (written < 0 || written > pending) throw new IllegalStateException("invalid PCM write count");
            if (written > 0) streamPrimed = true;
            fifo.discard(written);
            deviceEnqueuedStereoFrames += written;
            space -= written;
            if (written < pending) return;
        }
    }

    @Override
    public void onReverseBoundary() {
        if (closed || failed) {
            return;
        }
        fifo.flush();
        deviceEnqueuedStereoFrames = 0;
        streamPrimed = false;
        recoveryEndFrame = 0;
        recoveryPeakFrames = 0;
        lastConsumedStereoFrames = 0;
        clearSourceGaps();
        try {
            resetPlaybackRate();
            backlogStereoFrames = 0;
            previousUnderruns += device.underrunCount();
            device.flush();
        } catch (IllegalStateException | UnsatisfiedLinkError failure) {
            fail(failure);
        }
    }

    public void pause() {
        if (!closed && !failed && !paused) {
            paused = true;
            try {
                resetPlaybackRate();
                device.pause();
            } catch (Throwable failure) {
                fail(failure);
            }
        }
    }

    public void resume() {
        if (!closed && !failed && paused) {
            paused = false;
            try {
                resetPlaybackRate();
                device.resume();
            } catch (Throwable failure) {
                fail(failure);
            }
        }
    }

    public boolean isRateRegulated() {
        return !closed && !failed && device.supportsPlaybackRate();
    }

    public double playbackRate() { return servo.ratio; }

    /** Last serviced combined FIFO and device backlog, in source frames. */
    public long backlogStereoFrames() { return backlogStereoFrames; }

    /** Number of excursions to either rate limit, retained across transport resets. */
    public long saturationCount() { return servo.saturations; }

    private void resetPlaybackRate() {
        servo.reset();
        if (device.supportsPlaybackRate()) device.setPlaybackRate(1.0);
    }

    public int queuedStereoFrames() {
        return fifo.queuedStereoFrames();
    }

    public long droppedStereoFrames() {
        return fifo.droppedStereoFrames();
    }

    public long consumedStereoFrames() {
        if (closed || failed) return -1;
        try {
            long consumed = device.consumedStereoFrames();
            if (consumed < 0) return consumed;
            retireSourceGaps(consumed);
            // Resetting pitch at pause can briefly move the latency estimate backward.
            // Retain the last audible observation within this flushed source coordinate.
            lastConsumedStereoFrames = Math.max(lastConsumedStereoFrames, consumed + consumedSourceGapFrames);
            return lastConsumedStereoFrames;
        } catch (Throwable failure) {
            fail(failure);
            return -1;
        }
    }

    private boolean recordSourceGap(long frames) {
        if (sourceGapCount > 0) {
            int last = (sourceGapHead + sourceGapCount - 1) % SOURCE_GAP_CAPACITY;
            if (sourceGapBoundaries[last] == deviceEnqueuedStereoFrames) {
                sourceGapFrames[last] += frames;
                return true;
            }
        }
        if (sourceGapCount == SOURCE_GAP_CAPACITY) {
            fail(new IllegalStateException("PCM cursor left 64 source-time gap boundaries unconsumed"));
            return false;
        }
        int next = (sourceGapHead + sourceGapCount) % SOURCE_GAP_CAPACITY;
        sourceGapBoundaries[next] = deviceEnqueuedStereoFrames;
        sourceGapFrames[next] = frames;
        sourceGapCount++;
        return true;
    }

    private void retireSourceGaps(long consumed) {
        if (consumed < 0) return;
        while (sourceGapCount > 0 && sourceGapBoundaries[sourceGapHead] <= consumed) {
            consumedSourceGapFrames += sourceGapFrames[sourceGapHead];
            sourceGapHead = (sourceGapHead + 1) % SOURCE_GAP_CAPACITY;
            sourceGapCount--;
        }
    }

    private void clearSourceGaps() {
        sourceGapHead = 0;
        sourceGapCount = 0;
        consumedSourceGapFrames = 0;
    }

    /** Device underruns over the lifetime of this sink, including earlier transports. */
    public long cumulativeUnderrunCount() {
        return previousUnderruns + underrunCount();
    }

    public long underrunCount() {
        if (closed || failed) return 0;
        try {
            return device.underrunCount();
        } catch (Throwable failure) {
            fail(failure);
            return 0;
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        fifo.flush();
        clearSourceGaps();
        try {
            resetPlaybackRate();
        } finally {
            device.close();
        }
    }

    private void warnOverrun() {
        long now = nanoTime.getAsLong();
        if (!warned || now - lastWarningNanos >= WARNING_INTERVAL_NANOS) {
            warned = true;
            lastWarningNanos = now;
            warning.accept("PCM speaker FIFO overrun; dropped oldest PCM");
        }
    }

    private void fail(Throwable failure) {
        if (failed || closed) {
            return;
        }
        failed = true;
        fifo.flush();
        try {
            close();
        } catch (Throwable cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
        failureHandler.accept(failure);
    }

    private void closeDeviceAfterFailure(Throwable primary) {
        try {
            device.close();
        } catch (Throwable cleanupFailure) {
            primary.addSuppressed(cleanupFailure);
        }
    }

    /** Host output policy only. Error is seconds of source PCM, never game time. */
    private final class QueueDepthServo {
        // One second rejects packet and host-pump jitter without hiding crystal drift.
        private static final double BACKLOG_FILTER_SECONDS = 1.0;
        // A ten-second critically damped response keeps pitch changes below musical transients.
        private static final double RESPONSE_SECONDS = 10.0;
        // The unfiltered backlog plant is an integrator, so these poles give critical damping.
        private static final double PROPORTIONAL_GAIN = 2.0 / RESPONSE_SECONDS;
        // The same response poles remove a constant producer/device frequency error.
        private static final double INTEGRAL_GAIN = 1.0 / (RESPONSE_SECONDS * RESPONSE_SECONDS);
        // Half a percent covers the display lock band plus ordinary device crystal error.
        private static final double MAX_RATE_TRIM = 0.005;
        // Traverse the full trim in one response time; 100 ms latency then costs at most 0.12 frames at 48 kHz.
        private static final double MAX_RATE_SLEW_PER_SECOND = MAX_RATE_TRIM / RESPONSE_SECONDS;

        private double ratio = 1.0;
        private double filteredError;
        private double integral;
        private long previousNanos;
        private boolean observing;
        private boolean saturated;
        private long saturations;

        private void reset() {
            ratio = 1.0;
            filteredError = 0;
            integral = 0;
            observing = false;
            saturated = false;
        }

        private void update(long now, long backlog, int target, boolean playing) {
            if (!playing || backlog == 0) {
                reset();
                return;
            }
            double error = (backlog - target) / (double) sampleRate;
            if (!observing) {
                previousNanos = now;
                filteredError = error;
                observing = true;
                return;
            }
            double seconds = (now - previousNanos) / 1_000_000_000.0;
            if (seconds <= 0) return;
            previousNanos = now;
            filteredError += -Math.expm1(-seconds / BACKLOG_FILTER_SECONDS) * (error - filteredError);
            double proportional = PROPORTIONAL_GAIN * filteredError;
            double candidateIntegral = integral + INTEGRAL_GAIN * filteredError * seconds;
            double requested = proportional + candidateIntegral;
            double slew = MAX_RATE_SLEW_PER_SECOND * seconds;
            double trim = Math.clamp(Math.clamp(requested, -MAX_RATE_TRIM, MAX_RATE_TRIM),
                    ratio - 1.0 - slew, ratio - 1.0 + slew);
            // Conditional integration prevents windup at both the clamp and slew boundaries.
            if ((requested - trim) * filteredError <= 0) integral = candidateIntegral;
            boolean atLimit = Math.abs(requested) >= MAX_RATE_TRIM;
            if (atLimit && !saturated) saturations++;
            saturated = atLimit;
            ratio = 1.0 + trim;
        }
    }

}
