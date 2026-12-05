package com.openggf.audio;

import com.openggf.audio.output.AudioPresentationSink;
import com.openggf.audio.output.QueuedPcmSink;
import com.openggf.platform.PlatformHost;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.PerformanceProfiler;

import java.util.function.Consumer;

/** Shared synthesis backend using the active host's final PCM output. */
public class HostAudioBackend extends AbstractSmpsAudioBackend {
    private final PlatformHost host;
    private int deviceSampleRate = 48_000;

    public HostAudioBackend(SonicConfigurationService config, PerformanceProfiler profiler,
                            MusicRestoreSink restore, AudioManager legacyConfigAuthority, PlatformHost host) {
        super(config, profiler, restore, legacyConfigAuthority);
        this.host = host;
    }
    protected HostAudioBackend(SonicConfigurationService config, PerformanceProfiler profiler,
                               MusicRestoreSink restore, PlatformHost host) {
        super(config, profiler, restore);
        this.host = host;
    }

    @Override
    public AudioPresentationSink createPresentationSink(
            Consumer<Throwable> failureHandler,
            Consumer<String> warningHandler) {
        AudioPresentationSink sink = new QueuedPcmSink(
                host.openPcmDevice(false), failureHandler, System::nanoTime, warningHandler);
        deviceSampleRate = sink.sampleRate();
        return sink;
    }

    @Override
    protected int getDeviceSampleRate() {
        return deviceSampleRate;
    }

    @Override protected void hookInitDevice() {
    }

    @Override protected void hookDestroyDevice() {
    }

    @Override protected void hookStartStream() {
    }

    @Override protected void hookStopStreamSource() {
    }

    @Override protected void hookUpdateStream() {
    }

    @Override protected void hookStopAndClearMusicSource() {
    }

    @Override protected void hookStopAndUnqueueAllMusicBuffers() {
    }

    @Override protected void hookStopAndClearAllMusicBuffers() {
    }

    @Override protected void hookRestartStreamIfDry() {
    }

    @Override protected void hookStopAndDeleteWavSfxSources() {
    }

    @Override protected void hookPlayWavSfx(String sfxName, float pitch) {
    }

    @Override protected void hookCleanupStoppedWavSfx() {
    }

    @Override protected void hookPause() {
    }

    @Override protected void hookResume() {
    }

}
