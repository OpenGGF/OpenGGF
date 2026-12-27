package com.openggf.game.crash;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestFatalExitReport {
    private static int recurse(int depth) { return recurse(depth + 1) + 1; }

    private static List<Path> reports(Path folder) throws Exception {
        try (var files = Files.list(folder)) {
            return files.filter(path -> path.getFileName().toString().startsWith("crash-")).toList();
        }
    }

    /** Runs {@code body} on a thread that dies through {@code handler}, as the JVM delivers it. */
    private static void dieOn(Thread thread) throws Exception {
        thread.start();
        thread.join(30_000);
        assertFalse(thread.isAlive());
    }

    @Test
    void aStackOverflowThatEndsTheEngineThreadIsSavedAndShownOnceNextLaunch(@TempDir Path folder) throws Exception {
        Thread engine = new Thread(() -> recurse(0), "main");
        engine.setUncaughtExceptionHandler(new FatalExitReport(folder, engine));
        PrintStream console = System.err;
        var printed = new ByteArrayOutputStream();
        System.setErr(new PrintStream(printed, true, StandardCharsets.UTF_8));
        try {
            dieOn(engine);
        } finally {
            System.setErr(console);
        }
        assertTrue(printed.toString(StandardCharsets.UTF_8).startsWith("Exception in thread \"main\" java.lang.StackOverflowError"),
                "the fault is still printed as the JVM prints it");
        Path report = reports(folder).getFirst();
        String text = Files.readString(report);
        assertTrue(text.contains("Exit: OpenGGF closed after this fault"), text);
        assertTrue(text.contains("StackOverflowError"), text);

        assertEquals(report.toAbsolutePath().normalize(), FatalExitReport.takeUnseen(folder).orElseThrow());
        assertTrue(FatalExitReport.takeUnseen(folder).isEmpty(), "the notice is shown once");
    }

    @Test
    void anotherThreadIsReportedOnceAndNeverCountsAsAnExit(@TempDir Path folder) throws Exception {
        var handler = new FatalExitReport(folder, Thread.currentThread());
        assertTrue(handler.report(new Thread("audio"), new IllegalStateException("first")));
        assertFalse(handler.report(new Thread("audio"), new IllegalStateException("second")));
        assertEquals(1, reports(folder).size());
        assertTrue(FatalExitReport.takeUnseen(folder).isEmpty(), "the process kept running");
    }

    @Test
    void anOutOfMemoryErrorIsStillWritten(@TempDir Path folder) throws Exception {
        var handler = new FatalExitReport(folder, Thread.currentThread());
        assertTrue(handler.report(Thread.currentThread(), new OutOfMemoryError("Java heap space")));
        assertTrue(Files.readString(reports(folder).getFirst()).contains("OutOfMemoryError: Java heap space"));
    }

    @Test
    void aFaultWhileReportingStillPrintsTheOriginalFault(@TempDir Path folder) {
        var fault = new IllegalStateException("original") {
            @Override public void printStackTrace(PrintWriter writer) { throw new IllegalStateException("report broke"); }
        };
        var handler = new FatalExitReport(folder, Thread.currentThread());
        PrintStream console = System.err;
        var printed = new ByteArrayOutputStream();
        System.setErr(new PrintStream(printed, true, StandardCharsets.UTF_8));
        try {
            // The JVM drops what a handler throws; the player's fault must already be printed.
            assertThrows(IllegalStateException.class, () -> handler.uncaughtException(Thread.currentThread(), fault));
        } finally {
            System.setErr(console);
        }
        assertTrue(printed.toString(StandardCharsets.UTF_8).contains("original"));
    }

    @Test
    void anUnwritableFolderAndAForeignMarkerAreIgnored(@TempDir Path folder) throws Exception {
        Path blocked = folder.resolve("not-a-folder");
        Files.writeString(blocked, "in the way");
        assertFalse(new FatalExitReport(blocked, Thread.currentThread())
                .report(Thread.currentThread(), new IllegalStateException("x")));

        Files.writeString(folder.resolve(FatalExitReport.UNSEEN_MARKER), "../outside.txt");
        assertTrue(FatalExitReport.takeUnseen(folder).isEmpty());
        assertFalse(Files.exists(folder.resolve(FatalExitReport.UNSEEN_MARKER)));
        assertTrue(FatalExitReport.takeUnseen(folder).isEmpty(), "no marker after a normal quit");
    }
}
