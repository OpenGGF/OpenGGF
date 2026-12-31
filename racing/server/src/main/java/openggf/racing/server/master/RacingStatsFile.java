package openggf.racing.server.master;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** A failed stats file must never stop admission, races, or the master itself. */
final class RacingStatsFile implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(RacingStatsFile.class.getName());
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES);
    private static final int MAX_BYTES = 1024 * 1024;
    private final Path path;
    private final RacingStats stats;
    private final ScheduledExecutorService writer = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("racing-stats").factory());
    private volatile String status = "pending";
    private byte[] lastSaved;

    RacingStatsFile(Path directory, LongSupplier clock) {
        path = directory.resolve("racing-stats.json");
        RacingStats loaded = new RacingStats(clock);
        try (var input = Files.newInputStream(path)) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new IOException("oversized stats file");
            loaded.restore(JSON.readValue(bytes, RacingStats.Checkpoint.class));
            lastSaved = bytes;
            status = "ok";
        } catch (NoSuchFileException firstStart) {
            // The first flush creates it.
        } catch (IOException | RuntimeException unreadable) {
            LOG.log(System.Logger.Level.WARNING, "Cannot load racing-stats.json. Preserving it and using memory only.");
            status = "memory-only";
            loaded = new RacingStats(clock);
        }
        stats = loaded;
    }

    RacingStats stats() { return stats; }
    RacingStats.Report report() { return stats.report(status); }

    void start() {
        if (!"memory-only".equals(status)) {
            writer.scheduleWithFixedDelay(this::flush, 0, 1, TimeUnit.MINUTES);
        }
    }

    /** On the background writer or after it has stopped. Never hold the stats lock during I/O. */
    void flush() {
        if ("memory-only".equals(status)) return;
        try {
            byte[] bytes = JSON.writeValueAsBytes(stats.checkpoint());
            if (bytes.length > MAX_BYTES) throw new IOException("oversized stats file");
            if (!java.util.Arrays.equals(lastSaved, bytes)) {
                Path temp = Files.createTempFile(path.getParent(), ".racing-stats-", ".tmp");
                try {
                    Files.write(temp, bytes);
                    Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    lastSaved = bytes;
                } finally {
                    Files.deleteIfExists(temp);
                }
            }
            status = "ok";
        } catch (IOException | RuntimeException failure) {
            if (!"write-failed".equals(status)) {
                LOG.log(System.Logger.Level.WARNING, "Could not save racing-stats.json. Will retry.");
            }
            status = "write-failed";
        }
    }

    @Override public void close() {
        writer.close();
        flush();
    }
}
