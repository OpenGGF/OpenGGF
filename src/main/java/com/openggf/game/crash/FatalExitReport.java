package com.openggf.game.crash;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The desktop process's last word. A fault the window's crash page cannot show ends the process:
 * an {@link Error} (a stack overflow, running out of memory, a class a native build left out), a
 * fault outside a frame, or a second fault while the crash page is open. The desktop build keeps
 * no log file and a double-clicked executable closes its console with it, so the player saw the
 * game close and nothing else.
 *
 * <p>{@link #install} makes this the process's default uncaught-exception handler. It saves the
 * report through {@link CrashReportFile}, then prints the fault as the JVM's own handler does. It
 * never catches the fault or keeps the process alive: the failed thread ends as before. When the
 * engine's thread dies the process ends with it, so a marker names the report and the next
 * launch's games menu shows it once ({@link #takeUnseen}); a normal quit or a killed process runs
 * no handler and leaves no marker. Another thread that dies is reported once per process without a
 * marker. A memory reserve is released before reporting so an {@link OutOfMemoryError} can still
 * be written. A second fault while it runs only prints; a fault inside it is dropped by the JVM
 * after the original fault is printed.
 *
 * <p>Desktop only: Android's session thread saves and shows its own report.
 */
public final class FatalExitReport implements Thread.UncaughtExceptionHandler {
    private static final Logger LOGGER = Logger.getLogger(FatalExitReport.class.getName());
    /** Names the report of the last process that ended on a fault, until the games menu shows it. */
    static final String UNSEEN_MARKER = "unseen-exit.txt";
    private static final int RESERVE_BYTES = 4 << 20;

    private final Path directory;
    private final Thread engineThread;
    private final AtomicBoolean reporting = new AtomicBoolean();
    private final AtomicBoolean otherThreadReported = new AtomicBoolean();
    private volatile byte[] reserve = new byte[RESERVE_BYTES];

    FatalExitReport(Path directory, Thread engineThread) {
        this.directory = Objects.requireNonNull(directory, "directory");
        this.engineThread = Objects.requireNonNull(engineThread, "engineThread");
    }

    /** Installs the handler for this process; {@code engineThread} is the thread whose death ends it. */
    public static FatalExitReport install(Path directory, Thread engineThread) {
        FatalExitReport handler = new FatalExitReport(directory, engineThread);
        Thread.setDefaultUncaughtExceptionHandler(handler);
        return handler;
    }

    @Override
    public void uncaughtException(Thread thread, Throwable failure) {
        reserve = null;
        // No catch: the JVM ignores anything this handler throws (Thread.UncaughtExceptionHandler),
        // and the finally still prints the fault the player hit, not the reporting failure.
        try {
            if (reporting.compareAndSet(false, true)) {
                try {
                    report(thread, failure);
                } finally {
                    reporting.set(false);
                }
            }
        } finally {
            // As java.lang.ThreadGroup.uncaughtException prints it.
            System.err.print("Exception in thread \"" + thread.getName() + "\" ");
            failure.printStackTrace(System.err);
        }
    }

    /** Saves the report; true when a file was written. Package-visible for tests. */
    boolean report(Thread thread, Throwable failure) {
        boolean fatal = thread == engineThread;
        if (!fatal && !otherThreadReported.compareAndSet(false, true)) return false;
        CrashReport report = CrashReport.capture(failure, List.of(
                new CrashReport.Field("Exit", fatal ? "OpenGGF closed after this fault"
                        : "A background thread stopped; OpenGGF kept running"),
                new CrashReport.Field("Thread", thread.getName())));
        Optional<Path> file = CrashReportFile.write(report, directory,
                fatal ? "Fault closed OpenGGF" : "Uncaught fault on thread " + thread.getName());
        if (fatal) file.ifPresent(this::mark);
        return file.isPresent();
    }

    /**
     * The report of the last process that ended on a fault, once: the marker is removed whether or
     * not the report still exists. Only a report file in {@code directory} is returned.
     */
    public static Optional<Path> takeUnseen(Path directory) {
        Path marker = directory.resolve(UNSEEN_MARKER);
        if (!Files.isRegularFile(marker)) return Optional.empty();
        String name;
        try {
            name = Files.readString(marker, StandardCharsets.UTF_8).strip();
            Files.delete(marker);
        } catch (IOException unreadable) {
            LOGGER.log(Level.WARNING, "Could not read the last exit's crash report marker", unreadable);
            return Optional.empty();
        }
        if (name.isEmpty() || name.contains("/") || name.contains("\\")) return Optional.empty();
        Path report = directory.resolve(name);
        return Files.isRegularFile(report) ? Optional.of(report.toAbsolutePath().normalize()) : Optional.empty();
    }

    /** {@code path} with the player's home folder shown as {@code ~}, as crash reports name it. */
    public static String displayPath(Path path) {
        String home = System.getProperty("user.home", "");
        String text = path.toString();
        return home.length() < 2 ? text : text.replace(home, "~");
    }

    private void mark(Path report) {
        try {
            Files.writeString(directory.resolve(UNSEEN_MARKER), report.getFileName().toString(),
                    StandardCharsets.UTF_8);
        } catch (IOException unwritable) {
            LOGGER.log(Level.WARNING, "Could not mark the crash report for the next launch", unwritable);
        }
    }
}
