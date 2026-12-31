package com.openggf.configuration;

import com.openggf.platform.PlatformRuntime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.logging.Logger;

/** Machine-local evidence of continuing past the startup notice. Tools have no player history. */
public final class StartupNoticeHistory {
    private static final Logger LOGGER = Logger.getLogger(StartupNoticeHistory.class.getName());
    private final Path file;
    private final Clock clock;
    private final LocalDate previous;

    public static StartupNoticeHistory forPlayer() {
        return new StartupNoticeHistory(PlatformRuntime.host() == null ? null : PlatformRuntime.storage().machineState(),
                Clock.systemDefaultZone());
    }

    public StartupNoticeHistory(Path directory, Clock clock) {
        this.file = directory == null ? null : directory.resolve("startup-notice.date");
        this.clock = clock;
        this.previous = read();
    }

    private LocalDate read() {
        try {
            if (file == null || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                    || Files.size(file) != 10) return null;
            return LocalDate.parse(Files.readString(file));
        } catch (IOException | SecurityException | DateTimeParseException ignored) {
            return null;
        }
    }

    public boolean seenBefore() {
        return previous != null;
    }

    public boolean seenToday() {
        try {
            return LocalDate.now(clock).equals(previous) && Files.isWritable(file) && Files.isWritable(file.getParent());
        } catch (SecurityException ignored) {
            return false;
        }
    }

    /** Closing the window during the wait must never count as having seen the notice. */
    public void continued() {
        if (file == null || seenToday()) return;
        try {
            if (!Files.notExists(file, LinkOption.NOFOLLOW_LINKS)
                    && (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || !Files.isWritable(file))) return;
            SonicConfigurationService.writeStringAtomically(file, LocalDate.now(clock).toString());
        } catch (IOException | SecurityException failure) {
            LOGGER.warning("Could not remember startup notice date: " + failure.getMessage());
        }
    }
}
