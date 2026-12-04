package com.openggf.audio;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.platform.PlatformRuntime;

/** Desktop compatibility backend for standalone callers. */
public class LWJGLAudioBackend extends HostAudioBackend {
    public LWJGLAudioBackend(SonicConfigurationService config, PerformanceProfiler profiler,
                             MusicRestoreSink restore) {
        super(config, profiler, restore, PlatformRuntime.desktopHost());
    }

    public LWJGLAudioBackend(SonicConfigurationService config, PerformanceProfiler profiler,
                             MusicRestoreSink restore, AudioManager legacyConfigAuthority) {
        super(config, profiler, restore, legacyConfigAuthority, PlatformRuntime.desktopHost());
    }
}
