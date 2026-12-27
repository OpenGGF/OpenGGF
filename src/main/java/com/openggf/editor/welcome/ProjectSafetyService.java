package com.openggf.editor.welcome;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.project.AtomicFiles;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.share.ShareUserMessages;
import com.openggf.game.GameId;
import com.openggf.i18n.UiMessages;
import com.openggf.level.Level;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.rings.RingSpawn;
import com.openggf.platform.HexBytes;
import com.openggf.platform.image.PixelImage;
import com.openggf.serialization.EngineMappers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/**
 * Crash-safe per-project autosave, recovery, and saved-version backup owner.
 *
 * <ul>
 *   <li>Detects changes across everything the snapshot holds (terrain, objects, rings, custom
 *       sprites, custom music/media, metadata, imported tiles), not only terrain edit count.</li>
 *   <li>Gives each open document a recovery slot of its own, under a random id that is never used
 *       again, so that nothing else writes over it.</li>
 *   <li>Preserves the original project path and asset folder across recovery and older versions.</li>
 *   <li>Keeps up to {@link #MAX_SAVED_VERSIONS} prior saved versions with thumbnails and change
 *       summaries for easy visual rollback.</li>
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

    /** @param revision what the copy held when it was listed ({@link EditorProjectStore#revision}) */
    public record RecoveryInfo(
            String slotId,
            String projectName,
            GameId gameId,
            Path originalPath,
            long savedAtMillis,
            Reason reason,
            Path projectFile,
            Path thumbnailFile,
            String revision
    ) { }

    public record SavedVersion(
            Path file,
            Path originalProjectFile,
            Path thumbnailFile,
            long savedAtMillis,
            long sizeBytes,
            int blocksChanged,
            int objectsChanged,
            int ringsChanged,
            int spritesChanged,
            boolean hasBaseline
    ) { }

    private record RecoveryManifest(
            String slotId,
            String projectName,
            String gameCode,
            String originalPath,
            long savedAtMillis,
            String reason
    ) { }

    private record VersionManifest(
            String originalPath,
            long savedAtMillis,
            int blocksChanged,
            int objectsChanged,
            int ringsChanged,
            int spritesChanged,
            boolean hasBaseline
    ) { }

    @FunctionalInterface
    interface ThumbnailWriter {
        void write(EditorProjectStore.Snapshot snapshot, EditorStockObjectPalette palette, Path target) throws IOException;
    }

    private record SnapshotStamp(
            int editGeneration,
            EditorProjectMetadata metadata,
            EditorProjectMedia media,
            CreationLibrary creations,
            Object looks,
            Object shelf,
            int importedTileCount,
            int objectCount,
            int objectHash,
            int ringCount,
            int ringHash,
            int mapDigest,
            Path originPath
    ) { }

    private record QuickStateKey(
            int editGeneration,
            EditorProjectMetadata metadata,
            EditorProjectMedia media,
            CreationLibrary creations,
            Object looks,
            Object shelf,
            int importedTileCount,
            int objectCount,
            int objectHash,
            int ringCount,
            int ringHash,
            Path originPath
    ) { }

    private record PendingWrite(
            String slotId,
            SnapshotStamp stamp,
            EditorProjectStore.Snapshot snapshot,
            EditorStockObjectPalette objectPalette,
            long timestampMillis,
            Reason reason) { }

    private final Path recoveryDir;
    private final Path versionsDir;
    private final long intervalMillis;
    private final ThumbnailWriter thumbnailWriter;
    private final EditorProjectStore store = new EditorProjectStore();
    private final ObjectMapper mapper = EngineMappers.json();
    private final ExecutorService worker;
    private final ConcurrentMap<String, PendingWrite> pendingBySlot = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, SnapshotStamp> lastStampBySlot = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, QuickStateKey> lastIdleKeyBySlot = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> lastAutosaveMillisBySlot = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> lastAttemptMillisBySlot = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Integer> consecutiveFailuresBySlot = new ConcurrentHashMap<>();
    private final Set<String> ownedSlots = ConcurrentHashMap.newKeySet();
    /** The copy that a restored document came from, by the slot of that document. */
    private final ConcurrentMap<String, RecoveryInfo> restoredFrom = new ConcurrentHashMap<>();
    /** What other editors are told about, which keeps them from offering it and never decides what is written. */
    private final WorkInUse projects = new WorkInUse(), copies = new WorkInUse();
    private long lastCopyCheckMillis;
    private final AtomicBoolean drainScheduled = new AtomicBoolean();
    private final AtomicBoolean failureNoticePending = new AtomicBoolean();
    private volatile Future<?> lastFuture;
    private volatile long lastCompletedAutosaveMillis;

    public ProjectSafetyService(Path hubRoot) {
        this(hubRoot, DEFAULT_INTERVAL_MS);
    }

    public ProjectSafetyService(Path hubRoot, long intervalMillis) {
        this(hubRoot, intervalMillis, ProjectSafetyService::defaultWriteThumbnail);
    }

    ProjectSafetyService(Path hubRoot, long intervalMillis, ThumbnailWriter thumbnailWriter) {
        Objects.requireNonNull(hubRoot, "hubRoot");
        if (intervalMillis < 1L) throw new IllegalArgumentException("Autosave interval must be positive");
        this.recoveryDir = hubRoot.toAbsolutePath().normalize().resolve("recovery");
        this.versionsDir = hubRoot.toAbsolutePath().normalize().resolve("versions");
        this.intervalMillis = intervalMillis;
        this.thumbnailWriter = Objects.requireNonNull(thumbnailWriter, "thumbnailWriter");
        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "openggf-editor-autosave");
            t.setDaemon(true);
            return t;
        });
    }

    private static void defaultWriteThumbnail(
            EditorProjectStore.Snapshot snapshot, EditorStockObjectPalette palette, Path target) throws IOException {
        PixelImage thumb = ProjectThumbnailRenderer.render(
                snapshot.metadata(), snapshot.level(), snapshot.creations(), palette);
        ProjectThumbnailRenderer.writePngAtomic(target, thumb);
    }

    public long lastCompletedAutosaveMillis() { return lastCompletedAutosaveMillis; }

    /** Consumes the one-shot failure alert raised when an autosave write fails. */
    public boolean consumeAutosaveFailureNotice() {
        return failureNoticePending.getAndSet(false);
    }

    /** Number of consecutive failed autosave writes for {@code slotId} (0 once a write succeeds). */
    public int consecutiveFailureCount(String slotId) {
        return slotId == null ? 0 : consecutiveFailuresBySlot.getOrDefault(slotId, 0);
    }

    /** Tells other editors that {@code projectFile} is open here. Returns false when it is known to be open in one of them. */
    public boolean claim(Path projectFile) { return projects.take(projectFile); }

    /** Whether {@code projectFile} is known to be open in another editor. */
    public boolean isOpenElsewhere(Path projectFile) { return projectFile != null && projects.elsewhere(projectFile); }

    /** Tells other editors that {@code projectFile}, which may be null, is the only project open here. */
    public void keepOnly(Path projectFile) { projects.keepOnly(projectFile); }

    /** The recovery slot of {@code document}: its own for as long as it is open, or until its copy is cleared. */
    public String slotIdFor(EditorProjectDocument document) {
        Objects.requireNonNull(document, "document");
        String slotId = document.recoverySlotId();
        if (slotId == null || !ownedSlots.contains(slotId)) {
            slotId = UUID.randomUUID().toString();
            ownedSlots.add(slotId);
            document.setRecoverySlotId(slotId);
        }
        return slotId;
    }

    private boolean hasDiskRecoveryInSlot(String slotId) {
        Path slotDir = recoverySlotDir(slotId);
        return Files.isRegularFile(slotDir.resolve(RECOVERY_META))
                && Files.isRegularFile(slotDir.resolve(RECOVERY_PROJECT));
    }

    /**
     * Periodic main-thread tick: checks the autosave timer FIRST (doing zero whole-level comparison
     * between intervals or while idle), then detects changes across ALL snapshot state (terrain,
     * objects, rings, sprites, music/media, looks, shelf, metadata, assets) and queues an off-thread
     * recovery snapshot.
     */
    public boolean maybeAutosave(EditorProjectDocument document, int editGeneration, long nowMillis) {
        return maybeAutosave(document, editGeneration, nowMillis, null);
    }

    public boolean maybeAutosave(
            EditorProjectDocument document, int editGeneration, long nowMillis, EditorStockObjectPalette objectPalette) {
        if (document == null) return false;
        String slotId = slotIdFor(document);
        long prevAttempt = lastAttemptMillisBySlot.getOrDefault(slotId, 0L);
        if (prevAttempt > 0 && nowMillis - prevAttempt < intervalMillis) return false;

        boolean hasFailedAttempt = consecutiveFailuresBySlot.getOrDefault(slotId, 0) > 0 || copyIsGone(slotId, nowMillis);
        QuickStateKey quick = quickKeyOf(document, editGeneration);
        if (!hasFailedAttempt && prevAttempt > 0 && quick.equals(lastIdleKeyBySlot.get(slotId))) {
            // Nothing changed since the last full check and no failed write needs retrying: O(1) exit.
            return false;
        }
        if (!document.isModified()) {
            lastIdleKeyBySlot.put(slotId, quick);
            lastAttemptMillisBySlot.put(slotId, nowMillis);
            return false;
        }
        SnapshotStamp stamp = stampOf(document, editGeneration, quick);
        if (!hasFailedAttempt && stamp.equals(lastStampBySlot.get(slotId)) && lastAutosaveMillisBySlot.getOrDefault(slotId, 0L) > 0) {
            lastIdleKeyBySlot.put(slotId, quick);
            lastAttemptMillisBySlot.put(slotId, nowMillis);
            return false;
        }
        return submitAutosave(document, slotId, stamp, quick, objectPalette, nowMillis, Reason.PERIODIC);
    }

    /** An editor that cannot tell that this one is running may have cleared its copy. */
    private boolean copyIsGone(String slotId, long nowMillis) {
        if (!lastAutosaveMillisBySlot.containsKey(slotId) || nowMillis - lastCopyCheckMillis < intervalMillis) return false;
        lastCopyCheckMillis = nowMillis;
        return !hasDiskRecoveryInSlot(slotId);
    }

    /** Captures an immediate off-thread recovery autosave right before launching a playtest. */
    public boolean autosaveBeforePlaytest(EditorProjectDocument document, int editGeneration, long nowMillis) {
        return autosaveBeforePlaytest(document, editGeneration, nowMillis, null);
    }

    public boolean autosaveBeforePlaytest(
            EditorProjectDocument document, int editGeneration, long nowMillis, EditorStockObjectPalette objectPalette) {
        if (document == null || !document.isModified()) return false;
        String slotId = slotIdFor(document);
        QuickStateKey quick = quickKeyOf(document, editGeneration);
        return submitAutosave(document, slotId, stampOf(document, editGeneration, quick), quick,
                objectPalette, nowMillis, Reason.PRE_PLAYTEST);
    }

    /**
     * Keeps unsaved work right now and waits until it is on disk, for the moment before the program goes down.
     * Returns whether a copy was written.
     */
    public boolean rescue(EditorProjectDocument document, long nowMillis) {
        if (document == null || !document.isModified()) return false;
        // What is still being written came earlier, so its time cannot be taken for this one's.
        flush();
        long stamp = Math.max(nowMillis, lastCompletedAutosaveMillis + 1);
        QuickStateKey quick = quickKeyOf(document, 0);
        submitAutosave(document, slotIdFor(document), stampOf(document, 0, quick), quick, null, stamp, Reason.PERIODIC);
        flush();
        return lastCompletedAutosaveMillis == stamp;
    }

    private boolean submitAutosave(
            EditorProjectDocument document,
            String slotId,
            SnapshotStamp stamp,
            QuickStateKey quick,
            EditorStockObjectPalette objectPalette,
            long nowMillis,
            Reason reason) {
        EditorProjectStore.Snapshot snapshot = EditorProjectStore.captureSnapshot(document);
        copies.take(recoverySlotDir(slotId));
        lastAttemptMillisBySlot.put(slotId, nowMillis);
        lastIdleKeyBySlot.remove(slotId);
        pendingBySlot.put(slotId, new PendingWrite(slotId, stamp, snapshot, objectPalette, nowMillis, reason));
        scheduleDrain();
        return true;
    }

    private static QuickStateKey quickKeyOf(EditorProjectDocument doc, int editGeneration) {
        var level = doc.level();
        return new QuickStateKey(
                editGeneration,
                doc.metadata(),
                doc.media(),
                doc.creations(),
                doc.looks(),
                doc.shelf(),
                doc.importedPatternSlots().cardinality(),
                level.getObjects().size(),
                level.getObjects().hashCode(),
                level.getRings().size(),
                level.getRings().hashCode(),
                doc.originPath());
    }

    private static SnapshotStamp stampOf(EditorProjectDocument doc, int editGeneration, QuickStateKey quick) {
        var map = doc.level().getMap();
        int digest = 1;
        int layers = Math.min(2, map.getLayerCount());
        int w = map.getWidth(), h = map.getHeight();
        for (int l = 0; l < layers; l++) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    digest = 31 * digest + (map.getValue(l, x, y) & 0xFF);
                }
            }
        }
        return new SnapshotStamp(
                editGeneration,
                quick.metadata(),
                quick.media(),
                quick.creations(),
                quick.looks(),
                quick.shelf(),
                quick.importedTileCount(),
                quick.objectCount(),
                quick.objectHash(),
                quick.ringCount(),
                quick.ringHash(),
                digest,
                quick.originPath());
    }

    private void scheduleDrain() {
        if (drainScheduled.compareAndSet(false, true)) {
            lastFuture = worker.submit(this::drainLoop);
        }
    }

    private void drainLoop() {
        try {
            while (!pendingBySlot.isEmpty()) {
                List<String> keys = new ArrayList<>(pendingBySlot.keySet());
                for (String key : keys) {
                    PendingWrite next = pendingBySlot.remove(key);
                    if (next != null) writeRecovery(next);
                }
            }
        } finally {
            drainScheduled.set(false);
            if (!pendingBySlot.isEmpty()) scheduleDrain();
        }
    }

    private void writeRecovery(PendingWrite write) {
        try {
            Path slotDir = recoverySlotDir(write.slotId());
            Files.createDirectories(slotDir);
            Path projTarget = slotDir.resolve(RECOVERY_PROJECT);
            Path thumbTarget = slotDir.resolve(RECOVERY_THUMB);
            Path metaTarget = slotDir.resolve(RECOVERY_META);

            // 1. Write the recovery payload and its manifest BEFORE rendering the thumbnail so a
            // thumbnail failure can never hide a valid recovery copy.
            store.saveSnapshot(projTarget, write.snapshot());

            RecoveryManifest manifest = new RecoveryManifest(
                    write.slotId(),
                    write.snapshot().metadata().name(),
                    write.snapshot().metadata().gameId().code(),
                    write.snapshot().originalPath() == null ? null : write.snapshot().originalPath().toString(),
                    write.timestampMillis(),
                    write.reason().name());
            Path tmpMeta = Files.createTempFile(slotDir, ".recovery-", ".json.tmp");
            try {
                Files.write(tmpMeta, mapper.writeValueAsBytes(manifest));
                AtomicFiles.replace(tmpMeta, metaTarget);
            } finally {
                Files.deleteIfExists(tmpMeta);
            }

            // 2. Record success ONLY once the recovery project and manifest are safely on disk.
            lastStampBySlot.put(write.slotId(), write.stamp());
            lastAutosaveMillisBySlot.put(write.slotId(), write.timestampMillis());
            consecutiveFailuresBySlot.remove(write.slotId());
            failureNoticePending.set(false);
            lastCompletedAutosaveMillis = write.timestampMillis();
            clearRestored(write.slotId());

            // 3. Render thumbnail best-effort; failure never invalidates the recovery bundle.
            try {
                thumbnailWriter.write(write.snapshot(), write.objectPalette(), thumbTarget);
            } catch (IOException | IllegalArgumentException | IllegalStateException thumbFailure) {
                LOGGER.warning("Editor autosave thumbnail skipped (recovery is safe): " + thumbFailure.getMessage());
            }
        } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
            consecutiveFailuresBySlot.merge(write.slotId(), 1, Integer::sum);
            failureNoticePending.set(true);
            LOGGER.warning("Editor autosave failed (will retry): " + failure.getMessage());
        }
    }

    /** Blocks until any in-flight autosave finishes (used by tests and clean shutdown). */
    public void flush() {
        awaitFuture(lastFuture);
        if (!pendingBySlot.isEmpty()) {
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

    /** Every recovery copy on disk, newest first, without those of other editors that are known to be running. */
    public List<RecoveryInfo> listRecoveries() {
        if (!Files.isDirectory(recoveryDir)) return List.of();
        List<RecoveryInfo> list = new ArrayList<>();
        try (var stream = Files.list(recoveryDir)) {
            for (Path child : stream.toList()) {
                if (Files.isDirectory(child) && !copies.elsewhere(child)) {
                    readRecoverySlot(child).ifPresent(list::add);
                }
            }
        } catch (IOException ignored) {
            return List.of();
        }
        // Also recognise a legacy flat recovery if one survived from an earlier pre-release build.
        if (Files.isRegularFile(recoveryDir.resolve(RECOVERY_META))) {
            readRecoverySlot(recoveryDir).ifPresent(list::add);
        }
        list.sort(Comparator.comparingLong(RecoveryInfo::savedAtMillis).reversed());
        return List.copyOf(list);
    }

    /** The copies that nothing open here belongs to: what a creator can bring back. */
    public List<RecoveryInfo> leftBehind() {
        return listRecoveries().stream().filter(copy -> !ownedSlots.contains(copy.slotId())
                && restoredFrom.values().stream().noneMatch(open -> open.slotId().equals(copy.slotId()))).toList();
    }

    /** Returns the most recent unrestored recovery bundle, if any. */
    public Optional<RecoveryInfo> findRecovery() {
        List<RecoveryInfo> all = listRecoveries();
        return all.isEmpty() ? Optional.empty() : Optional.of(all.getFirst());
    }

    private Optional<RecoveryInfo> readRecoverySlot(Path slotDir) {
        Path metaFile = slotDir.resolve(RECOVERY_META);
        Path projFile = slotDir.resolve(RECOVERY_PROJECT);
        if (!Files.isRegularFile(metaFile) || !Files.isRegularFile(projFile)) return Optional.empty();
        try {
            RecoveryManifest manifest = mapper.readValue(Files.readAllBytes(metaFile), RecoveryManifest.class);
            if (manifest == null || manifest.projectName() == null || manifest.gameCode() == null) return Optional.empty();
            GameId game = GameId.fromCode(manifest.gameCode());
            Path orig = (manifest.originalPath() == null || manifest.originalPath().isBlank())
                    ? null : Path.of(manifest.originalPath());
            Reason reason = Reason.PRE_PLAYTEST.name().equals(manifest.reason()) ? Reason.PRE_PLAYTEST : Reason.PERIODIC;
            Path thumbFile = slotDir.resolve(RECOVERY_THUMB);
            String slotId = (manifest.slotId() == null || manifest.slotId().isBlank())
                    ? slotDir.getFileName().toString() : manifest.slotId();
            return Optional.of(new RecoveryInfo(
                    slotId, manifest.projectName(), game, orig, manifest.savedAtMillis(), reason,
                    projFile, Files.isRegularFile(thumbFile) ? thumbFile : null, EditorProjectStore.revision(projFile)));
        } catch (IOException | IllegalArgumentException failure) {
            LOGGER.warning("Ignoring unreadable recovery manifest: " + failure.getMessage());
            return Optional.empty();
        }
    }

    /** Returns the newest copy left behind of {@code projectFile}, if any. */
    public Optional<RecoveryInfo> findRecoveryForPath(Path projectFile) {
        if (projectFile == null) return Optional.empty();
        Path abs = projectFile.toAbsolutePath().normalize();
        return leftBehind().stream().filter(copy -> copy.originalPath() != null
                && copy.originalPath().toAbsolutePath().normalize().equals(abs)).findFirst();
    }

    /** Restores the newest recovery snapshot as an unsaved working document preserving its origin folder. */
    public EditorProjectDocument restoreRecovery() throws IOException {
        RecoveryInfo info = findRecovery().orElseThrow(() -> new IOException("No recovery snapshot is available"));
        return restoreRecovery(info);
    }

    /**
     * Opens a recovery copy as an unsaved document that remembers its original folder. The document gets a slot of its
     * own; the copy it came from is kept until that one is written, or the document is saved or closed.
     */
    public EditorProjectDocument restoreRecovery(RecoveryInfo info) throws IOException {
        Path slotDir = Objects.requireNonNull(info, "info").projectFile().getParent();
        if (copies.elsewhere(slotDir)) throw new IOException("Another editor works on this copy");
        EditorProjectDocument restored = store.openAsUnsaved(info.projectFile(), info.originalPath());
        copies.take(slotDir);
        restoredFrom.put(slotIdFor(restored), info);
        return restored;
    }

    /** Clears the recovery copy of {@code document}, which gets a new slot with its next change. No other copy is touched. */
    public void clearRecoveryFor(EditorProjectDocument document) {
        if (document != null && document.recoverySlotId() != null && ownedSlots.contains(document.recoverySlotId()))
            clearRecoverySlot(document.recoverySlotId());
    }

    /** {@code document} is no longer open here. What has been written of it stays, for any editor to offer. */
    public void leave(EditorProjectDocument document) {
        String slotId = document.recoverySlotId();
        if (slotId == null || !ownedSlots.remove(slotId)) return;
        copies.release(recoverySlotDir(slotId));
        var source = restoredFrom.remove(slotId);
        if (source != null) copies.release(source.projectFile().getParent());
    }

    /** Clears one recovery copy, unless it is known to belong to another running editor. */
    public void clearRecoverySlot(String slotId) {
        if (slotId != null && !slotId.isBlank()) clear(slotId, recoverySlotDir(slotId));
    }

    /** Clears a copy that was listed, unless it has been written again since or is known to belong to another running editor. */
    public void discard(RecoveryInfo info) {
        if (isAsListed(info)) clear(info.slotId(), info.projectFile().getParent());
    }

    /** The project of a copy is written before what is said about it, so both have to be the same still. */
    private boolean isAsListed(RecoveryInfo info) {
        return readRecoverySlot(info.projectFile().getParent())
                .filter(now -> now.savedAtMillis() == info.savedAtMillis() && Objects.equals(now.revision(), info.revision())).isPresent();
    }

    private void clear(String slotId, Path slotDir) {
        if (copies.elsewhere(slotDir)) return;
        pendingBySlot.remove(slotId);
        flush();
        lastStampBySlot.remove(slotId);
        lastIdleKeyBySlot.remove(slotId);
        lastAutosaveMillisBySlot.remove(slotId);
        lastAttemptMillisBySlot.remove(slotId);
        consecutiveFailuresBySlot.remove(slotId);
        ownedSlots.remove(slotId);
        clearRestored(slotId);
        deleteCopy(slotDir);
        copies.release(slotDir);
    }

    /** What a document was restored from is no longer needed, unless somebody has gone on writing it. */
    private void clearRestored(String slotId) {
        var source = restoredFrom.remove(slotId);
        if (source == null) return;
        Path slotDir = source.projectFile().getParent();
        if (!copies.elsewhere(slotDir) && isAsListed(source)) deleteCopy(slotDir);
        copies.release(slotDir);
    }

    private static void deleteCopy(Path slotDir) {
        deleteQuietly(slotDir.resolve(RECOVERY_META));
        deleteQuietly(slotDir.resolve(RECOVERY_PROJECT));
        deleteQuietly(slotDir.resolve(RECOVERY_THUMB));
        deleteQuietly(slotDir);
    }

    /** Clears all recovery copies but those of other running editors (primarily for explicit full cleanup). */
    public void clearRecovery() {
        List.copyOf(ownedSlots).forEach(this::clearRecoverySlot);
        listRecoveries().forEach(this::discard);
    }

    private Path recoverySlotDir(String slotId) {
        String safe = slotId.replaceAll("[^A-Za-z0-9_-]", "_");
        return recoveryDir.resolve(safe);
    }

    // ------------------------------------------------------------------ Saved version history

    /**
     * Copies an existing saved project into the rolling version history (keeping the last 5 saves),
     * together with a real thumbnail and a compact change summary relative to the previous version.
     *
     * @throws ShareUserMessages.UserFacingIOException when there is no copy, so the file must not be replaced
     */
    public void backupBeforeOverwrite(Path projectFile) throws IOException {
        backupBeforeOverwrite(projectFile, null);
    }

    public void backupBeforeOverwrite(Path projectFile, EditorStockObjectPalette objectPalette) throws IOException {
        if (projectFile == null || !Files.isRegularFile(projectFile)) return;
        Path absProject = projectFile.toAbsolutePath().normalize();
        Path dir = versionDirectoryFor(absProject);
        List<SavedVersion> existing = listVersions(absProject);
        long stamp;
        try { stamp = keepVersion(absProject, dir); }
        catch (IOException failure) {
            LOGGER.warning("Unable to record previous saved version: " + failure.getMessage());
            throw new ShareUserMessages.UserFacingIOException(
                    UiMessages.text("editor.welcome.save.no_version", Map.of("file", String.valueOf(absProject.getFileName()))), failure);
        }
        try {
            Path dest = dir.resolve(stamp + ".ogfproject");
            // Decode to render a crisp thumbnail and compute a human-friendly change count vs the prior save.
            try {
                EditorProjectDocument archived = store.openAsUnsaved(dest, absProject);
                PixelImage thumb = ProjectThumbnailRenderer.render(
                        archived.metadata(), archived.level(), archived.creations(), objectPalette);
                ProjectThumbnailRenderer.writePngAtomic(dir.resolve(stamp + ".thumb.png"), thumb);

                int blocksChanged = 0, objectsChanged = 0, ringsChanged = 0, spritesChanged = 0;
                boolean hasBaseline = false;
                if (!existing.isEmpty()) {
                    try {
                        EditorProjectDocument earlier = store.openAsUnsaved(existing.getFirst().file(), absProject);
                        hasBaseline = true;
                        blocksChanged = countBlockDiff(earlier.level(), archived.level());
                        objectsChanged = countObjectDiff(earlier.level().getObjects(), archived.level().getObjects());
                        ringsChanged = countRingDiff(earlier.level().getRings(), archived.level().getRings());
                        spritesChanged = countCreationDiff(earlier.creations(), archived.creations());
                    } catch (IOException | IllegalArgumentException ignored) {
                        hasBaseline = false;
                    }
                }
                VersionManifest meta = new VersionManifest(
                        absProject.toString(), stamp, blocksChanged, objectsChanged, ringsChanged, spritesChanged, hasBaseline);
                Path tmpMeta = Files.createTempFile(dir, ".vermeta-", ".json.tmp");
                try {
                    Files.write(tmpMeta, mapper.writeValueAsBytes(meta));
                    AtomicFiles.replace(tmpMeta, dir.resolve(stamp + ".json"));
                } finally {
                    Files.deleteIfExists(tmpMeta);
                }
            } catch (IOException | IllegalArgumentException ignored) {
                LOGGER.warning("Saved version archived without thumbnail/diff metadata for " + absProject.getFileName());
            }

            pruneVersions(dir);
        } catch (IOException | IllegalArgumentException failure) {
            LOGGER.warning("Older saved versions stay: " + failure.getMessage());
        }
    }

    /** Copies {@code project} into {@code versions}. Returns the moment that names the copy. */
    private static long keepVersion(Path project, Path versions) throws IOException {
        Files.createDirectories(versions);
        Path copy = Files.createTempFile(versions, ".ver-", ".tmp");
        try {
            Files.copy(project, copy, StandardCopyOption.REPLACE_EXISTING);
            for (long stamp = System.currentTimeMillis(); ; stamp++) {
                try { AtomicFiles.create(copy, versions.resolve(stamp + ".ogfproject")); return stamp; }
                catch (FileAlreadyExistsException taken) { /* by another save in the same moment */ }
            }
        } finally { Files.deleteIfExists(copy); }
    }

    /** Lists saved backup versions for {@code projectFile}, newest first. */
    public List<SavedVersion> listVersions(Path projectFile) {
        if (projectFile == null) return List.of();
        Path absProject = projectFile.toAbsolutePath().normalize();
        Path dir = versionDirectoryFor(absProject);
        if (!Files.isDirectory(dir)) return List.of();
        List<SavedVersion> versions = new ArrayList<>();
        try (var stream = Files.list(dir)) {
            for (Path path : stream.toList()) {
                String name = path.getFileName().toString();
                if (!name.endsWith(".ogfproject") || !Files.isRegularFile(path)) continue;
                String stem = name.substring(0, name.length() - ".ogfproject".length());
                long ts = parseTimestamp(name, Files.getLastModifiedTime(path).toMillis());
                Path thumbFile = dir.resolve(stem + ".thumb.png");
                Path metaFile = dir.resolve(stem + ".json");
                int blocks = 0, objects = 0, rings = 0, sprites = 0;
                boolean hasBaseline = false;
                Path origPath = absProject;
                if (Files.isRegularFile(metaFile)) {
                    try {
                        VersionManifest meta = mapper.readValue(Files.readAllBytes(metaFile), VersionManifest.class);
                        if (meta != null) {
                            ts = meta.savedAtMillis() > 0 ? meta.savedAtMillis() : ts;
                            blocks = Math.max(0, meta.blocksChanged());
                            objects = Math.max(0, meta.objectsChanged());
                            rings = Math.max(0, meta.ringsChanged());
                            sprites = Math.max(0, meta.spritesChanged());
                            hasBaseline = meta.hasBaseline();
                            if (meta.originalPath() != null && !meta.originalPath().isBlank()) {
                                origPath = Path.of(meta.originalPath());
                            }
                        }
                    } catch (IOException | IllegalArgumentException ignored) { }
                }
                versions.add(new SavedVersion(
                        path, origPath, Files.isRegularFile(thumbFile) ? thumbFile : null,
                        ts, Files.size(path), blocks, objects, rings, sprites, hasBaseline));
            }
        } catch (IOException ignored) {
            return List.of();
        }
        versions.sort(Comparator.comparingLong(SavedVersion::savedAtMillis).reversed());
        return List.copyOf(versions);
    }

    /** Opens a saved backup version as an unsaved working document preserving its original asset folder. */
    public EditorProjectDocument openVersionAsUnsaved(SavedVersion version) throws IOException {
        Objects.requireNonNull(version, "version");
        return store.openAsUnsaved(version.file(), version.originalProjectFile());
    }

    /** Opens a saved backup version file as an unsaved working document. */
    public EditorProjectDocument openVersionAsUnsaved(Path versionFile) throws IOException {
        return store.openAsUnsaved(versionFile);
    }

    private static int countBlockDiff(Level a, Level b) {
        var ma = a.getMap();
        var mb = b.getMap();
        int maxW = Math.max(ma.getWidth(), mb.getWidth());
        int maxH = Math.max(ma.getHeight(), mb.getHeight());
        int diff = 0;
        for (int y = 0; y < maxH; y++) {
            for (int x = 0; x < maxW; x++) {
                int va = (x < ma.getWidth() && y < ma.getHeight()) ? (ma.getValue(0, x, y) & 0xFF) : -1;
                int vb = (x < mb.getWidth() && y < mb.getHeight()) ? (mb.getValue(0, x, y) & 0xFF) : -1;
                if (va != vb) diff++;
            }
        }
        return diff;
    }

    private static int countObjectDiff(List<ObjectSpawn> a, List<ObjectSpawn> b) {
        Set<ObjectSpawn> setA = new HashSet<>(a);
        Set<ObjectSpawn> setB = new HashSet<>(b);
        int diff = 0;
        for (ObjectSpawn s : setA) if (!setB.contains(s)) diff++;
        for (ObjectSpawn s : setB) if (!setA.contains(s)) diff++;
        return diff;
    }

    private static int countRingDiff(List<RingSpawn> a, List<RingSpawn> b) {
        Set<RingSpawn> setA = new HashSet<>(a);
        Set<RingSpawn> setB = new HashSet<>(b);
        int diff = 0;
        for (RingSpawn r : setA) if (!setB.contains(r)) diff++;
        for (RingSpawn r : setB) if (!setA.contains(r)) diff++;
        return diff;
    }

    private static int countCreationDiff(CreationLibrary a, CreationLibrary b) {
        Map<String, CreationDefinition> mapA = new java.util.HashMap<>();
        for (CreationDefinition c : a.creations()) mapA.put(c.id(), c);
        Map<String, CreationDefinition> mapB = new java.util.HashMap<>();
        for (CreationDefinition c : b.creations()) mapB.put(c.id(), c);
        Set<String> allIds = new HashSet<>(mapA.keySet());
        allIds.addAll(mapB.keySet());
        int diff = 0;
        for (String id : allIds) {
            if (!Objects.equals(mapA.get(id), mapB.get(id))) diff++;
        }
        return diff;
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
            Path file = files.get(i);
            String name = file.getFileName().toString();
            String stem = name.substring(0, name.length() - ".ogfproject".length());
            deleteQuietly(file);
            deleteQuietly(dir.resolve(stem + ".thumb.png"));
            deleteQuietly(dir.resolve(stem + ".json"));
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
        projects.close();
        copies.close();
    }
}
