package com.openggf.audio;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.platform.desktop.DesktopHost;

/** Desktop compatibility backend for standalone callers. */
public class LWJGLAudioBackend extends HostAudioBackend {
    public LWJGLAudioBackend(SonicConfigurationService config, PerformanceProfiler profiler,
                             MusicRestoreSink restore) {
        super(config, profiler, restore, new DesktopHost());
    }

    public LWJGLAudioBackend(SonicConfigurationService config, PerformanceProfiler profiler,
                             MusicRestoreSink restore, AudioManager legacyConfigAuthority) {
        super(config, profiler, restore, legacyConfigAuthority, new DesktopHost());
    }
}
