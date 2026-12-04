package com.openggf;

import com.openggf.audio.output.AudioPresentationSink;
import com.openggf.audio.output.QueuedPcmSink;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameMode;
import com.openggf.game.session.EngineContext;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PcmDevice;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.StorageLocations;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class TestEnginePlatformHost {
    @TempDir Path data;

    @Test
    void liveEntryPresentsAndSuspendsOnCallerThreadThenReleasesHost() {
        var host = new FakeHost(data);
        Engine.run(host, () -> {
            assertSame(host, PlatformRuntime.host());
            var base = EngineContext.fromLegacySingletonsForBootstrap();
            var config = SonicConfigurationService.createStandalone(data);
            config.setConfigValue(SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
            config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, true);
            return new EngineContext(config, base.graphics(), base.audio(), base.roms(), base.profiler(),
                    base.debugOverlay(), base.playbackDebug(), base.romDetection(), base.crossGameFeatures());
        });

        assertTrue(Files.exists(data.resolve("config.yaml")));
        assertEquals(2, host.window.presented);
        assertEquals(1, host.device.pauses);
        assertEquals(1, host.device.resumes);
        assertTrue(host.device.closed);
        assertTrue(host.window.closed);
        assertTrue(host.window.refresh >= 50 && host.window.refresh <= 60);
        assertNull(PlatformRuntime.host());
        assertNull(PlatformRuntime.window());
    }

    private static final class FakeHost implements PlatformHost {
        final Thread owner = Thread.currentThread();
        final StorageLocations storage;
        final FakeDevice device = new FakeDevice();
        FakeWindow window;

        FakeHost(Path data) { this.storage = StorageLocations.rootedAt(data); }

        public HostWindow openWindow(String title, int width, int height, HostWindow.Events events) {
            assertSame(owner, Thread.currentThread());
            return window = new FakeWindow(events);
        }

        public StorageLocations storage() { return storage; }
        public HostCapabilities capabilities() { return HostCapabilities.BASIC; }
        public AudioPresentationSink openSound(Consumer<Throwable> failure, Consumer<String> warning) {
            return new QueuedPcmSink(device, failure, System::nanoTime, warning);
        }

        private final class FakeWindow implements HostWindow {
            final HostWindow.Events events;
            final PresentationOffscreenTestContext context;
            int presented;
            int lifecycleStep;
            double refresh;
            boolean exit;
            boolean closed;

            FakeWindow(HostWindow.Events events) {
                this.events = events;
                context = PresentationOffscreenTestContext.openConfigured(640, 448,
                        PresentationOffscreenTestContext.LegacyProfile.CORE_41);
            }

            public Size size() { return new Size(640, 448); }
            public Size framebufferSize() { return size(); }
            public Output output() { return new Output(1, 60); }
            public void requestFrameRate(double hz) { refresh = hz; }

            public void pollEvents() {
                assertSame(owner, Thread.currentThread());
                if (presented == 0) return;
                switch (lifecycleStep++) {
                    case 0 -> {
                        events.lifecycle(Lifecycle.PAUSE);
                        events.lifecycle(Lifecycle.SURFACE_LOST);
                    }
                    case 1 -> {
                        assertEquals(1, presented);
                        assertEquals(1, device.pauses);
                        events.lifecycle(Lifecycle.RESUME);
                    }
                    case 2 -> {
                        assertEquals(1, presented);
                        events.lifecycle(Lifecycle.SURFACE_REGAINED);
                    }
                    default -> {
                        if (presented >= 2) events.exitRequested();
                    }
                }
            }

            public void swapBuffers() {
                assertSame(owner, Thread.currentThread());
                assertTrue(presented == 0 || lifecycleStep >= 3);
                assertEquals(GameMode.MASTER_TITLE_SCREEN, Engine.getInstance().getCurrentGameMode());
                presented++;
            }

            public boolean shouldClose() { return exit; }
            public void requestExit() { exit = true; }

            public void close() {
                context.close();
                closed = true;
            }
        }
    }

    private static final class FakeDevice implements PcmDevice {
        int pauses;
        int resumes;
        boolean closed;
        public int initialize() { return 48_000; }
        public void enqueue(short[] pcm, int frames, int rate) { }
        public QueueState update() { return new QueueState(0, 0, false); }
        public void flush() { }
        public void pause() { pauses++; }
        public void resume() { resumes++; }
        public void close() { closed = true; }
    }
}
