package com.openggf.game.crash;

import com.openggf.version.AppVersion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.logging.Logger;

/** Temporary desktop report for #1831, saved beside crash reports without raising a fault. */
public final class PitStopReport {
    private PitStopReport() { }

    public static void write(String details, int number) {
        try {
            var directory = Files.createDirectories(CrashReportFile.DEFAULT_DIRECTORY);
            Files.writeString(directory.resolve("pit-stop-" + System.currentTimeMillis() + "-" + number + ".txt"),
                    "OpenGGF " + AppVersion.get() + "\n" + details, StandardOpenOption.CREATE_NEW);
        } catch (IOException | SecurityException failure) {
            Logger.getLogger(PitStopReport.class.getName()).warning("Could not save pit stop report");
        }
    }
}
