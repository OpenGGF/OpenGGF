package com.openggf.editor.welcome;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.game.GameId;
import com.openggf.platform.HexBytes;
import com.openggf.platform.image.PixelImage;
import com.openggf.serialization.EngineMappers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

/**
 * Crash-safe autosave, recovery and saved-version backup owner.
 *
 * <ul>
 *   <li>Autosaves every {@link #DEFAULT_INTERVAL_MS} and before every playtest into a dedicated
 *       recovery directory, strictly off the main thread so editing never hitches.</li>
 *   <li>Never overwrites the creator's own {@code .ogfproject} file until they explicitly save.</li>
 *   <li>Keeps up to {@link #MAX_SAVED_VERSIONS} prior saved versions per project for easy rollback.</li>
 * </ul>
 */
public final class ProjectSafetyService implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(ProjectSafetyService.class.getName());
    public static final long DEFAULT_INTERVAL_MS = 120_000L; // 2 minutes
    public static final int MAX_SAVED_VERSIONS = 5;

    private static final String RECOVERY_PROJECT = "recovery.ogfproject";
    private static final String RECOVERY_THUMB = "recovery.thumb.png";
    private static final String RECOVERY_META = "recovery.json";

    public enum Reason { PERIODIC, PRE_PLAYTEST }

    public record RecoveryInfo(
            String projectName,
            GameId gameId,
            Path originalPath,
            long savedAtMillis,
            Reason reason,
            Path projectFile,
            Path thumbnailFile
    ) { }

    public record SavedVersion(Path file, long savedAtMillis, long sizeBytes) { }

    private record RecoveryManifest(
            String projectName,
            String gameCode,
            String originalPath,
            long savedAtMillis,
            String reason
    ) { }

    private record PendingWrite(EditorProjectStore.Snapshot snapshot, long timestampMillis, Reason reason) { }

    private final Path recoveryDir;
    private final Path versionsDir;
    private final long intervalMillis;
    private final EditorProjectStore store = new EditorProjectStore();
    private final ObjectMapper mapper = EngineMappers.json();
    private final ExecutorService worker;
    private final AtomicReference<PendingWrite> pending = new AtomicReference<>();
    private final AtomicBoolean drainScheduled = new AtomicBoolean();
    private volatile Future<?> lastFuture;
    private volatile long lastAutosaveMillis;
    private volatile long lastCompletedAutosaveMillis;
    private volatile int lastEditGeneration = -1;

    public ProjectSafetyService(Path hubRoot) {
        this(hubRoot, DEFAULT_INTERVAL_MS);
    }

    public ProjectSafetyService(Path hubRoot, long intervalMillis) {
        Objects.requireNonNull(hubRoot, "hubRoot");
        if (intervalMillis < 1L) throw new IllegalArgumentException("Autosave interval must be positive");
        this.recoveryDir = hubRoot.toAbsolutePath().normalize().resolve("recovery");
        this.versionsDir = hubRoot.toAbsolutePath().normalize().resolve("versions");
        this.intervalMillis = intervalMillis;
        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "openggf-editor-autosave");
            t.setDaemon(true);
            return t;
        });
    }

    public long lastCompletedAutosaveMillis() { return lastCompletedAutosaveMillis; }

    /**
     * Periodic main-thread tick: when the document has unsaved edits and {@link #intervalMillis}
     * has elapsed since the previous autosave, snapshots immutably and queues a background write.
     */
    public boolean maybeAutosave(EditorProjectDocument document, int editGeneration, long nowMillis) {
        if (document == null || !document.isModified()) return false;
        if (editGeneration == lastEditGeneration && lastAutosaveMillis > 0) return false;
        if (lastAutosaveMillis > 0 && nowMillis - lastAutosaveMillis < intervalMillis) return false;
        return submitAutosave(document, editGeneration, nowMillis, Reason.PERIODIC);
    }

    /** Captures an immediate off-thread recovery autosave right before launching a playtest. */
    public boolean autosaveBeforePlaytest(EditorProjectDocument document, int editGeneration, long nowMillis) {
        if (document == null || !document.isModified()) return false;
        return submitAutosave(document, editGeneration, nowMillis, Reason.PRE_PLAYTEST);
    }

    private boolean submitAutosave(EditorProjectDocument document, int editGeneration, long nowMillis, Reason reason) {
        EditorProjectStore.Snapshot snapshot = EditorProjectStore.captureSnapshot(document);
        lastAutosaveMillis = nowMillis;
        lastEditGeneration = editGeneration;
        pending.set(new PendingWrite(snapshot, nowMillis, reason));
        scheduleDrain();
        return true;
    }

    private void scheduleDrain() {
        if (drainScheduled.compareAndSet(false, true)) {
            lastFuture = worker.submit(this::drainLoop);
        }
    }

    private void drainLoop() {
        try {
            while (true) {
                PendingWrite next = pending.getAndSet(null);
                if (next == null) break;
                writeRecovery(next);
            }
        } finally {
            drainScheduled.set(false);
            if (pending.get() != null) scheduleDrain();
        }
    }

    private void writeRecovery(PendingWrite write) {
        try {
            Files.createDirectories(recoveryDir);
            Path projTarget = recoveryDir.resolve(RECOVERY_PROJECT);
            Path thumbTarget = recoveryDir.resolve(RECOVERY_THUMB);
            Path metaTarget = recoveryDir.resolve(RECOVERY_META);

            store.saveSnapshot(projTarget, write.snapshot());
            PixelImage thumb = ProjectThumbnailRenderer.render(write.snapshot().metadata(), write.snapshot().level());
            ProjectThumbnailRenderer.writePngAtomic(thumbTarget, thumb);

            RecoveryManifest manifest = new RecoveryManifest(
                    write.snapshot().metadata().name(),
                    write.snapshot().metadata().gameId().code(),
                    write.snapshot().originalPath() == null ? null : write.snapshot().originalPath().toString(),
                    write.timestampMillis(),
                    write.reason().name());
            Path tmpMeta = Files.createTempFile(recoveryDir, ".recovery-", ".json.tmp");
            try {
                Files.write(tmpMeta, mapper.writeValueAsBytes(manifest));
                Files.move(tmpMeta, metaTarget, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmpMeta);
            }
            lastCompletedAutosaveMillis = write.timestampMillis();
        } catch (IOException | IllegalArgumentException failure) {
            LOGGER.warning("Editor autosave skipped: " + failure.getMessage());
        }
    }

    /** Blocks until any in-flight autosave finishes (used by tests and clean shutdown). */
    public void flush() {
        awaitFuture(lastFuture);
        if (pending.get() != null) {
            scheduleDrain();
            awaitFuture(lastFuture);
        }
    }

    private static void awaitFuture(Future<?> future) {
        if (future == null) return;
        try {
            future.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.CancellationException failure) {
            LOGGER.warning("Editor autosave worker ended with failure: " + failure.getMessage());
        }
    }

    /** Returns the available recovery bundle if a valid autosaved snapshot exists on disk. */
    public Optional<RecoveryInfo> findRecovery() {
        Path metaFile = recoveryDir.resolve(RECOVERY_META);
        Path projFile = recoveryDir.resolve(RECOVERY_PROJECT);
        if (!Files.isRegularFile(metaFile) || !Files.isRegularFile(projFile)) return Optional.empty();
        try {
            RecoveryManifest manifest = mapper.readValue(Files.readAllBytes(metaFile), RecoveryManifest.class);
            if (manifest == null || manifest.projectName() == null || manifest.gameCode() == null) return Optional.empty();
            GameId game = GameId.fromCode(manifest.gameCode());
            Path orig = (manifest.originalPath() == null || manifest.originalPath().isBlank())
                    ? null : Path.of(manifest.originalPath());
            Reason reason = Reason.PRE_PLAYTEST.name().equals(manifest.reason()) ? Reason.PRE_PLAYTEST : Reason.PERIODIC;
            Path thumbFile = recoveryDir.resolve(RECOVERY_THUMB);
            return Optional.of(new RecoveryInfo(
                    manifest.projectName(), game, orig, manifest.savedAtMillis(), reason,
                    projFile, Files.isRegularFile(thumbFile) ? thumbFile : null));
        } catch (IOException | IllegalArgumentException failure) {
            LOGGER.warning("Ignoring unreadable recovery manifest: " + failure.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Restores the recovery snapshot as an unsaved working document (never overwriting the user's
     * own project file until they explicitly save).
     */
    public EditorProjectDocument restoreRecovery() throws IOException {
        RecoveryInfo info = findRecovery().orElseThrow(() -> new IOException("No recovery snapshot is available"));
        return store.openAsUnsaved(info.projectFile());
    }

    /** Clears the recovery snapshot after an explicit save, clean close, or user discard. */
    public void clearRecovery() {
        pending.set(null);
        flush();
        lastEditGeneration = -1;
        deleteQuietly(recoveryDir.resolve(RECOVERY_META));
        deleteQuietly(recoveryDir.resolve(RECOVERY_PROJECT));
        deleteQuietly(recoveryDir.resolve(RECOVERY_THUMB));
    }

    // ------------------------------------------------------------------ Saved version history

    /** Copies an existing saved project into the rolling version history (keeping the last 5 saves). */
    public void backupBeforeOverwrite(Path projectFile) {
        if (projectFile == null || !Files.isRegularFile(projectFile)) return;
        try {
            Path dir = versionDirectoryFor(projectFile);
            Files.createDirectories(dir);
            long stamp = System.currentTimeMillis();
            Path dest = dir.resolve(stamp + ".ogfproject");
            while (Files.exists(dest)) {
                stamp++;
                dest = dir.resolve(stamp + ".ogfproject");
            }
            Path tmp = Files.createTempFile(dir, ".ver-", ".tmp");
            try {
                Files.copy(projectFile, tmp, StandardCopyOption.REPLACE_EXISTING);
                Files.move(tmp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
            pruneVersions(dir);
        } catch (IOException | IllegalArgumentException failure) {
            LOGGER.warning("Unable to record previous saved version: " + failure.getMessage());
        }
    }

    /** Lists saved backup versions for {@code projectFile}, newest first. */
    public List<SavedVersion> listVersions(Path projectFile) {
        if (projectFile == null) return List.of();
        Path dir = versionDirectoryFor(projectFile);
        if (!Files.isDirectory(dir)) return List.of();
        List<SavedVersion> versions = new ArrayList<>();
        try (var stream = Files.list(dir)) {
            for (Path path : stream.toList()) {
                String name = path.getFileName().toString();
                if (!name.endsWith(".ogfproject") || !Files.isRegularFile(path)) continue;
                long ts = parseTimestamp(name, Files.getLastModifiedTime(path).toMillis());
                versions.add(new SavedVersion(path, ts, Files.size(path)));
            }
        } catch (IOException ignored) {
            return List.of();
        }
        versions.sort(Comparator.comparingLong(SavedVersion::savedAtMillis).reversed());
        return List.copyOf(versions);
    }

    /** Opens a saved backup version as an unsaved working document (non-destructive). */
    public EditorProjectDocument openVersionAsUnsaved(Path versionFile) throws IOException {
        return store.openAsUnsaved(versionFile);
    }

    private void pruneVersions(Path dir) throws IOException {
        List<Path> files;
        try (var stream = Files.list(dir)) {
            files = stream.filter(p -> p.getFileName().toString().endsWith(".ogfproject"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        }
        int excess = files.size() - MAX_SAVED_VERSIONS;
        for (int i = 0; i < excess; i++) {
            deleteQuietly(files.get(i));
        }
    }

    private Path versionDirectoryFor(Path projectFile) {
        return versionsDir.resolve(hashPath(projectFile));
    }

    static String hashPath(Path path) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(path.toAbsolutePath().normalize().toString().getBytes(StandardCharsets.UTF_8));
            return HexBytes.format(digest).substring(0, 16);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static long parseTimestamp(String fileName, long fallback) {
        String stem = fileName.substring(0, fileName.length() - ".ogfproject".length());
        try { return Long.parseLong(stem); }
        catch (NumberFormatException ignored) { return fallback; }
    }

    private static void deleteQuietly(Path path) {
        try { Files.deleteIfExists(path); }
        catch (IOException ignored) { }
    }

    @Override
    public void close() {
        flush();
        worker.shutdownNow();
    }
}
