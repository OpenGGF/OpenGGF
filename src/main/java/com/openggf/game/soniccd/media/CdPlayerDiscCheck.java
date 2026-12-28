package com.openggf.game.soniccd.media;

import com.openggf.game.internal.MediaCheckProgress;
import com.openggf.game.soniccd.CdDiscDataSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Opens a player's Sonic CD disc, reusing a recorded passed check when the file is unchanged
 * ({@link CdDiscCheckRecord}) and running the full check otherwise. Only the player's launch, a borrowed
 * CD Sonic and his team icon, the shelf's title preview and its menu music come here; tools, tests,
 * replays and anything that uses the identity as evidence open the disc with
 * {@link CdHostedMedia#openVerified}, which always hashes it.
 *
 * <p>One check runs per disc at a time. The shelf's title preview usually starts the first full check
 * in the background; a launch that arrives meanwhile waits for it, showing its progress, and then
 * finds the record the preview wrote instead of hashing the disc a second time.
 */
final class CdPlayerDiscCheck {
    private static final Logger LOGGER = Logger.getLogger(CdPlayerDiscCheck.class.getName());
    /** How often a waiting launch reports the running check's progress. */
    private static final long WAIT_REPORT_MILLIS = 33;

    private static final class Running {
        volatile double fraction;
        boolean done;
    }

    private static final Object LOCK = new Object();
    private static final Map<Path, Running> RUNNING = new HashMap<>();

    private CdPlayerDiscCheck() { }

    static CdDiscDataSource open(Path disc, Path record, MediaCheckProgress progress) throws IOException {
        Objects.requireNonNull(record, "record");
        Objects.requireNonNull(progress, "progress");
        Path key = disc.toAbsolutePath().normalize();
        Running mine = new Running();
        while (true) {
            Running other;
            synchronized (LOCK) {
                other = RUNNING.get(key);
                if (other == null) RUNNING.put(key, mine);
            }
            if (other == null) break;
            waitFor(other, progress);
        }
        try {
            return check(disc, record, fraction -> {
                mine.fraction = fraction;
                progress.checked(fraction);
            });
        } finally {
            synchronized (LOCK) {
                mine.done = true;
                RUNNING.remove(key, mine);
                LOCK.notifyAll();
            }
        }
    }

    /** Waits for another check of the same disc, reporting its progress outside the lock. */
    private static void waitFor(Running other, MediaCheckProgress progress) throws IOException {
        while (true) {
            double fraction;
            synchronized (LOCK) {
                if (other.done) return;
                try {
                    LOCK.wait(WAIT_REPORT_MILLIS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new java.io.InterruptedIOException("Interrupted while another disc check ran");
                }
                if (other.done) return;
                fraction = other.fraction;
            }
            progress.checked(fraction);
        }
    }

    private static CdDiscDataSource check(Path disc, Path record, MediaCheckProgress progress) throws IOException {
        CdDiscCheckRecord.Stamp[] stamp = new CdDiscCheckRecord.Stamp[1];
        CdProgramAssets assets = CdProgramAssets.open(disc, Optional.empty(), Optional.empty(), progress, image -> {
            stamp[0] = CdDiscCheckRecord.stampOf(image).orElse(null);
            return stamp[0] == null ? Optional.empty() : CdDiscCheckRecord.recall(record, stamp[0]);
        });
        CdDiscDataSource source = CdDiscDataSource.of(assets);
        try {
            CdHostedMedia.requireRetail(source, disc.getFileName().toString());
        } catch (IOException refused) {
            closeQuietly(source, refused);
            if (!assets.identityRecalled()) throw refused;
            // A record that no longer passes is dropped, and the disc gets its full check.
            CdDiscCheckRecord.forget(record);
            return CdHostedMedia.openVerified(disc, progress);
        }
        if (!assets.identityRecalled() && stamp[0] != null) {
            try {
                // The stamp read before the check must still hold, so the record names the file that was hashed.
                if (stamp[0].equals(CdDiscCheckRecord.stampOf(assets.discImage()).orElse(null))) {
                    CdDiscCheckRecord.remember(record, stamp[0], assets.identity());
                }
            } catch (IOException unwritten) {
                LOGGER.warning("Could not record the passed Sonic CD disc check: " + unwritten.getMessage());
            }
        }
        return source;
    }

    private static void closeQuietly(CdDiscDataSource source, IOException refused) {
        try {
            source.close();
        } catch (IOException closeFailure) {
            refused.addSuppressed(closeFailure);
        }
    }
}
