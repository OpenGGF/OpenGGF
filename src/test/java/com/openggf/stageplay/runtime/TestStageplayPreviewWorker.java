package com.openggf.stageplay.runtime;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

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

    private static void assertHeadless(ProcessBuilder worker) {
        assertTrue(worker.command().contains("-Xmx2g"));
        assertFalse(worker.environment().containsKey("DISPLAY"));
        assertFalse(worker.environment().containsKey("WAYLAND_DISPLAY"));
        if (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("linux")) {
            assertTrue(worker.command().contains("-Dopenggf.headless.gl=surfaceless-egl"));
        }
    }
}
