package com.openggf.audio.output;

import com.openggf.platform.PcmDevice;
import com.openggf.platform.desktop.OpenAlDevice;

import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Desktop compatibility factory for callers that explicitly open an OpenAL device. */
public final class OpenAlPcmSink extends QueuedPcmSink {
    public interface Device extends PcmDevice { }

    public OpenAlPcmSink(PcmDevice device, Consumer<Throwable> failure, LongSupplier clock,
                         Consumer<String> warning) {
        super(device, failure, clock, warning);
    }

    public static OpenAlPcmSink openDefault(Consumer<Throwable> failure, Consumer<String> warning) {
        return new OpenAlPcmSink(new OpenAlDevice(false), failure, System::nanoTime, warning);
    }

    public static OpenAlPcmSink openIsolatedDefault(Consumer<Throwable> failure, Consumer<String> warning) {
        return new OpenAlPcmSink(new OpenAlDevice(true), failure, System::nanoTime, warning);
    }

    static long audibleSampleFrame(long completedFrames, long offsetFixed32,
                                   long latencyNanos, int sampleRate, double playbackRatio) {
        return OpenAlDevice.audibleSampleFrame(completedFrames, offsetFixed32, latencyNanos, sampleRate, playbackRatio);
    }
}
