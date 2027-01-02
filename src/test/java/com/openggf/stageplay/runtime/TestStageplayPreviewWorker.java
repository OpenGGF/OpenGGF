package com.openggf.stageplay.runtime;

import com.openggf.game.session.GameplayWorkers;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestStageplayPreviewWorker {
    @Test
    void nativePreviewRelaunchesTheRunningImageWithoutAJavaInstallation() throws IOException {
        var worker = StageplayOfflinePreview.previewWorker(true);
        var args = worker.command();
        assertEquals(ProcessHandle.current().info().command().orElseThrow(), args.getFirst());
        assertEquals("--stageplay-preview", args.getLast());
        assertFalse(args.contains("-cp"));
        assertFalse(args.contains("-XstartOnFirstThread"));
        assertFalse(args.stream().anyMatch(arg -> arg.startsWith("--enable-native-access")));
        assertHeadless(worker);
    }

    @Test
    void jvmPreviewStillRunsTheDescriptorReaderOnTheGameClasspath() throws IOException {
        var worker = StageplayOfflinePreview.previewWorker(false);
        var args = worker.command();
        assertEquals(Path.of(System.getProperty("java.home"), "bin", "java").toString(), args.getFirst());
        assertTrue(args.contains("-cp"));
        assertEquals(System.getProperty("java.class.path"), args.get(args.indexOf("-cp") + 1));
        assertEquals("com.openggf.tools.StageplayPreviewTool", args.get(args.size() - 2));
        assertEquals("--rom-descriptor", args.getLast());
        assertHeadless(worker);
    }

    @Test void shutdownWaitsOffThreadAndSessionCloseAlsoCatchesLateLaunches() throws Exception {
        var workers = new GameplayWorkers();
        var child = mock(Process.class);
        var handle = mock(ProcessHandle.class);
        when(child.toHandle()).thenReturn(handle);
        when(child.getOutputStream()).thenReturn(java.io.OutputStream.nullOutputStream());
        var waiting = new java.util.concurrent.CompletableFuture<Thread>();
        var release = new java.util.concurrent.CountDownLatch(1);
        when(child.waitFor(anyLong(), any())).thenAnswer(call -> {
            waiting.complete(Thread.currentThread());
            return release.await(5, java.util.concurrent.TimeUnit.SECONDS);
        });
        workers.attach(child);
        try {
            workers.release(child);
            assertNotSame(Thread.currentThread(), waiting.get(5, java.util.concurrent.TimeUnit.SECONDS));
            workers.close();
            verify(handle).destroyForcibly();
        } finally {
            release.countDown();
        }
        var late = mock(Process.class);
        var lateHandle = mock(ProcessHandle.class);
        when(late.toHandle()).thenReturn(lateHandle);
        assertThrows(IllegalStateException.class, () -> workers.attach(late));
        verify(lateHandle).destroyForcibly();
    }

    private static void assertHeadless(ProcessBuilder worker) {
        assertTrue(worker.command().contains("-Xmx2g"));
        assertFalse(worker.environment().containsKey("DISPLAY"));
        assertFalse(worker.environment().containsKey("WAYLAND_DISPLAY"));
        if (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("linux")) {
            assertTrue(worker.command().contains("-Dopenggf.headless.gl=surfaceless-egl"));
        }
    }
}
