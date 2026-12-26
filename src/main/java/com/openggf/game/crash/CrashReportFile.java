package com.openggf.game.crash;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Saves each report beside the other per-install folders ({@code mods/}, {@code projects/}). */
public final class CrashReportFile {
    private static final Logger LOGGER = Logger.getLogger(CrashReportFile.class.getName());
    public static final Path DEFAULT_DIRECTORY = Path.of("crash-reports");
    private static final DateTimeFormatter NAME =
            DateTimeFormatter.ofPattern("'crash-'yyyyMMdd-HHmmss-SSS'.txt'").withZone(ZoneOffset.UTC);

    private CrashReportFile() { }

    /**
     * Writes the full report and returns where it went, or empty when the folder cannot be written.
     * The fault is logged in full either way, so a failed save loses nothing the log keeps.
     */
    public static Optional<Path> write(CrashReport report, Path directory) {
        return write(report, directory, "Engine fault ended the session");
    }

    /** As {@link #write(CrashReport, Path)}, logging the report under {@code headline}. */
    public static Optional<Path> write(CrashReport report, Path directory, String headline) {
        String text = report.fullText();
        LOGGER.log(Level.SEVERE, headline + "\n" + text);
        try {
            Files.createDirectories(directory);
            return Optional.of(writeNew(directory, NAME.format(report.time()), text).toAbsolutePath().normalize());
        } catch (IOException | SecurityException unwritable) {
            LOGGER.warning("Could not save the crash report in " + directory.toAbsolutePath() + ": " + unwritable);
            return Optional.empty();
        }
    }

    /** Two reports in the same millisecond (two mods turned off together) each keep their own file. */
    private static Path writeNew(Path directory, String name, String text) throws IOException {
        String stem = name.substring(0, name.length() - ".txt".length());
        for (int attempt = 1; ; attempt++) {
            Path file = directory.resolve(attempt == 1 ? name : stem + "-" + attempt + ".txt");
            try {
                Files.writeString(file, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE);
                return file;
            } catch (FileAlreadyExistsException taken) {
                if (attempt >= 100) throw taken;
            }
        }
    }
}
