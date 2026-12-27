package com.openggf.game.crash;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Saves a crash report when a mod's code fails and the engine turns the mod off, and holds a
 * short notice for the player until the games menu can show it. Play goes on without the mod,
 * so this is not the crash page: it only makes the failure explain itself.
 *
 * <p>Only a window-owning engine installs a sink; tests and headless tools keep logging only.
 * Each mod is reported once per process and the process writes at most
 * {@value #MAX_REPORTS_PER_PROCESS} reports, so a mod that keeps failing cannot fill the disk or
 * loop.
 */
public final class ModFaultReports {
    static final int MAX_REPORTS_PER_PROCESS = 8;
    private static final AtomicReference<ModFaultReports> PROCESS = new AtomicReference<>();

    /** The failed mod as the player knows it; {@code report} is empty when the folder was unwritable. */
    public record Notice(String modName, Optional<Path> report, CrashReport crashReport) {
        public Notice {
            Objects.requireNonNull(modName, "modName");
            Objects.requireNonNull(report, "report");
            Objects.requireNonNull(crashReport, "crashReport");
        }

        /** Where the report is, with the home folder shown as {@code ~}. */
        public Optional<String> reportLocation() {
            return report.map(path -> crashReport.redact(path.toString()));
        }
    }

    /** A failed mod's identity from its manifest. */
    public record Mod(String id, String name, String version) {
        public Mod {
            Objects.requireNonNull(id, "id");
            name = name == null || name.isBlank() ? id : name;
            version = version == null || version.isBlank() ? "unknown" : version;
        }
    }

    private final Path directory;
    private final Supplier<List<CrashReport.Field>> sessionFacts;
    private final Set<String> reportedOwners = new HashSet<>();
    private final ArrayDeque<Notice> notices = new ArrayDeque<>();
    private int written;

    ModFaultReports(Path directory, Supplier<List<CrashReport.Field>> sessionFacts) {
        this.directory = Objects.requireNonNull(directory, "directory");
        this.sessionFacts = Objects.requireNonNull(sessionFacts, "sessionFacts");
    }

    /**
     * Installs this process's sink. {@code sessionFacts} reads the broken session's facts, each on
     * its own (the window's crash boundary owns that reading). The returned handle removes the
     * sink again only while it is still the installed one.
     */
    public static AutoCloseable install(Path directory, Supplier<List<CrashReport.Field>> sessionFacts) {
        ModFaultReports installed = new ModFaultReports(directory, sessionFacts);
        PROCESS.set(installed);
        return () -> PROCESS.compareAndSet(installed, null);
    }

    /**
     * Reports one mod fault to the installed sink; false when none is installed, the mod was
     * already reported, the process budget is spent, or reporting itself failed.
     *
     * @param callback the engine call site that ran the mod's code, or {@code null} when unknown
     * @param stage    what the engine was doing for the mod, e.g. {@code callback} or {@code registration}
     */
    public static boolean report(Mod mod, String stage, String callback, Throwable failure) {
        ModFaultReports sink = PROCESS.get();
        return sink != null && sink.record(mod, stage, callback, failure);
    }

    /** The oldest notice the player has not seen, removing it. */
    public static Optional<Notice> takeNotice() {
        ModFaultReports sink = PROCESS.get();
        if (sink == null) return Optional.empty();
        synchronized (sink) {
            return Optional.ofNullable(sink.notices.poll());
        }
    }

    synchronized boolean record(Mod mod, String stage, String callback, Throwable failure) {
        Objects.requireNonNull(mod, "mod");
        Objects.requireNonNull(failure, "failure");
        if (written >= MAX_REPORTS_PER_PROCESS || !reportedOwners.add(mod.id())) return false;
        written++;
        List<CrashReport.Field> fields = new ArrayList<>();
        fields.add(new CrashReport.Field("Fault", "Mod " + (stage == null ? "callback" : stage)
                + " failed; the mod was turned off"));
        fields.add(new CrashReport.Field("Failed mod", mod.id() + " " + mod.version()));
        fields.add(new CrashReport.Field("Mod name", mod.name()));
        fields.add(new CrashReport.Field("Callback", callback));
        fields.add(new CrashReport.Field("Mod code", modFrame(failure)));
        fields.addAll(sessionFacts.get());
        CrashReport report = CrashReport.capture(failure, fields);
        Optional<Path> file = CrashReportFile.write(report, directory,
                "Mod " + mod.id() + " failed and was turned off");
        notices.add(new Notice(mod.name(), file, report));
        return true;
    }

    /**
     * The first frame of the innermost cause outside the engine and the Java runtime: the mod's own
     * code, when the mod's classes ran at all.
     */
    static String modFrame(Throwable failure) {
        Throwable each = failure;
        Set<Throwable> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        while (seen.add(each) && each.getCause() != null && !seen.contains(each.getCause())) each = each.getCause();
        for (Throwable candidate = each; candidate != null; candidate = candidate == failure ? null : failure) {
            for (StackTraceElement frame : candidate.getStackTrace()) {
                String owner = frame.getClassName();
                if (owner.startsWith("com.openggf.") || owner.startsWith("java.") || owner.startsWith("javax.")
                        || owner.startsWith("jdk.") || owner.startsWith("sun.")) continue;
                return frame.toString();
            }
        }
        return null;
    }
}
