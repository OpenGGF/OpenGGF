package com.openggf.platform;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestPlatformRuntime {
    @Test
    void clearReleasesTheLiveBindingsAndDecoderOverride() {
        PlatformHost standalone = PlatformRuntime.hostOrDesktop();
        assertSame(standalone, PlatformRuntime.hostOrDesktop());

        PlatformHost host = mock(PlatformHost.class);
        HostWindow window = mock(HostWindow.class);
        VorbisDecoder hostDecoder = mock(VorbisDecoder.class);
        VorbisDecoder override = mock(VorbisDecoder.class);
        when(host.vorbisDecoder()).thenReturn(hostDecoder);
        try {
            PlatformRuntime.install(host);
            PlatformRuntime.attachWindow(window);
            assertSame(window, PlatformRuntime.window());
            assertSame(host, PlatformRuntime.hostOrDesktop());
            assertSame(hostDecoder, VorbisDecoder.current());
            VorbisDecoder.install(override);
            assertSame(override, VorbisDecoder.current());

            PlatformRuntime.clear();
            assertNull(PlatformRuntime.host());
            assertNull(PlatformRuntime.window());
            assertSame(standalone, PlatformRuntime.hostOrDesktop());

            PlatformRuntime.install(host);
            assertSame(hostDecoder, VorbisDecoder.current());
        } finally {
            PlatformRuntime.clear();
        }
    }
}
