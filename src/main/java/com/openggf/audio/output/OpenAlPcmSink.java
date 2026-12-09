package com.openggf.audio.output;

import com.openggf.platform.PcmDevice;
import com.openggf.platform.PlatformRuntime;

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
        return new OpenAlPcmSink(PlatformRuntime.desktopHost().openPcmDevice(false), failure, System::nanoTime, warning);
    }

    public static OpenAlPcmSink openIsolatedDefault(Consumer<Throwable> failure, Consumer<String> warning) {
        return new OpenAlPcmSink(PlatformRuntime.desktopHost().openPcmDevice(true), failure, System::nanoTime, warning);
    }

}
