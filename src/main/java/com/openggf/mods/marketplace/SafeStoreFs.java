package com.openggf.mods.marketplace;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.FileLockInterruptionException;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * Hardened filesystem boundary for the isolated package store.
 * Keeps every managed blob, state file, staging file, and trial artifact strictly outside legacy
 * {@code mods/} discovery, rejects symlinks and path traversal, verifies root identity across
 * mutations, streams artifacts under strict byte bounds, and commits state atomically.
 */
final class SafeStoreFs {
    private static final int STREAM_BUFFER_BYTES = 8192;
    private static final String OWNER_MARKER_FILE = ".staging-owner";
    private static final String STORE_LOCK_FILE = ".store.lock";

    private static final Object LOCK_REGISTRY_GUARD = new Object();
    private static final Map<Path, StoreLockEntry> IN_JVM_LOCKS = new HashMap<>();

    @FunctionalInterface
    interface InitializedStoreAction<T> {
        T run(RootIdentity root) throws PackageIntegrityException;
    }

    @FunctionalInterface
    interface ExistingStoreAction<T> {
        T run(Optional<RootIdentity> root) throws PackageIntegrityException;
    }

    interface StoreIoHooks {
        StoreIoHooks NOOP = new StoreIoHooks() {
        };

        default void beforeLockAcquire(Path lockPath) throws IOException {
        }

        default void beforeAtomicStatePublish(Path targetPath, Path tempPath) throws IOException {
        }

        default void beforeBlobPublish(Path targetPath, Path tempPath) throws IOException {
        }
    }

    private static final class StoreLockEntry {
        final ReentrantLock mutex = new ReentrantLock(true);
        int waiters;
        FileChannel channel;
        FileLock fileLock;
        BasicFileAttributes lockFileAttrs;
        int fileLockDepth;
    }

    private final Path storeRoot;
    private final Path legacyModsRoot;
    private final StoreIoHooks hooks;

    SafeStoreFs(Path storeRoot, Path legacyModsRoot, StoreIoHooks hooks) throws PackageIntegrityException {
        Objects.requireNonNull(storeRoot, "storeRoot");
        Path normalizedRoot = storeRoot.toAbsolutePath().normalize();
        if (!storeRoot.equals(normalizedRoot)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Isolated store root must be absolute and normalized: " + storeRoot);
        }
        Path fileName = normalizedRoot.getFileName();
        if (fileName == null || fileName.toString().equalsIgnoreCase("mods")) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Isolated store root must not be named 'mods': " + normalizedRoot);
        }
        Path normalizedLegacy = null;
        if (legacyModsRoot != null) {
            normalizedLegacy = legacyModsRoot.toAbsolutePath().normalize();
            validateDisjointFromLegacyMods(normalizedRoot, normalizedLegacy);
        }
        this.storeRoot = normalizedRoot;
        this.legacyModsRoot = normalizedLegacy;
        this.hooks = Objects.requireNonNull(hooks, "hooks");
        validateAncestorsNoSymlink(normalizedRoot);
        if (Files.exists(normalizedRoot, LinkOption.NOFOLLOW_LINKS)) {
            assertNoLegacyModStateFile(normalizedRoot);
        }
    }

    Path storeRoot() {
        return storeRoot;
    }

    Path blobsDir() {
        return storeRoot.resolve("blobs");
    }

    Path stateDir() {
        return storeRoot.resolve("state");
    }

    Path stagingDir() {
        return storeRoot.resolve("staging");
    }

    Path trialsDir() {
        return storeRoot.resolve("trials");
    }

    Path profilePath() {
        return stateDir().resolve("profile.json");
    }

    Path watermarksPath() {
        return stateDir().resolve("catalog-watermark.json");
    }

    Path revocationsPath() {
        return stateDir().resolve("revocations.json");
    }

    Path lockFilePath() {
        return storeRoot.resolve(STORE_LOCK_FILE);
    }

    static int activeInJvmLockCount() {
        synchronized (LOCK_REGISTRY_GUARD) {
            return IN_JVM_LOCKS.size();
        }
    }

    Path blobPathForDigest(String sha256) {
        String valid = MarketplaceSyntax.requireSha256(sha256, "sha256");
        return blobsDir().resolve(valid.substring(0, 2)).resolve(valid + ".jar");
    }

    Path trialDir(String trialId) {
        return trialsDir().resolve(MarketplaceSyntax.requireTrialId(trialId));
    }

    Path trialBlobsDir(String trialId) {
        return trialDir(trialId).resolve("blobs");
    }

    Path trialBlobPath(String trialId, String sha256) {
        String valid = MarketplaceSyntax.requireSha256(sha256, "sha256");
        return trialBlobsDir(trialId).resolve(valid + ".jar");
    }

    Path trialRecordPath(String trialId) {
        return trialDir(trialId).resolve("trial.json");
    }

    Path trialConsumedPath(String trialId) {
        return trialDir(trialId).resolve("consumed.json");
    }

    boolean storeExists() throws PackageIntegrityException {
        if (Files.isSymbolicLink(storeRoot)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Isolated store root must not be a symbolic link: " + storeRoot);
        }
        return Files.exists(storeRoot, LinkOption.NOFOLLOW_LINKS);
    }

    <T> T withInitializedStoreLock(InitializedStoreAction<T> action) throws PackageIntegrityException {
        Objects.requireNonNull(action, "action");
        Path lockKey = canonicalStoreKey();
        StoreLockEntry entry = acquireInJvmLock(lockKey);
        boolean osLockAcquired = false;
        Throwable actionFailure = null;
        try {
            if (entry.fileLockDepth == 0) {
                prepareStoreRootDir();
                acquireOsFileLock(entry);
                osLockAcquired = true;
            } else {
                verifyHeldOsFileLock(entry);
                entry.fileLockDepth++;
                osLockAcquired = true;
            }
            RootIdentity root = ensureInitializedRoot();
            return action.run(root);
        } catch (PackageIntegrityException | RuntimeException | Error ex) {
            actionFailure = ex;
            throw ex;
        } finally {
            try {
                if (osLockAcquired) {
                    releaseOsFileLock(entry, actionFailure);
                }
            } finally {
                releaseInJvmLock(lockKey, entry);
            }
        }
    }

    <T> T withExistingStoreLock(ExistingStoreAction<T> action) throws PackageIntegrityException {
        Objects.requireNonNull(action, "action");
        Path lockKey = canonicalStoreKey();
        StoreLockEntry entry = acquireInJvmLock(lockKey);
        boolean osLockAcquired = false;
        Throwable actionFailure = null;
        try {
            Optional<RootIdentity> root;
            if (entry.fileLockDepth > 0) {
                verifyHeldOsFileLock(entry);
                entry.fileLockDepth++;
                osLockAcquired = true;
                root = captureExistingRoot();
            } else if (storeExists()) {
                assertNoLegacyModStateFile(storeRoot);
                acquireOsFileLock(entry);
                osLockAcquired = true;
                root = captureExistingRoot();
            } else {
                root = Optional.empty();
            }
            return action.run(root);
        } catch (PackageIntegrityException | RuntimeException | Error ex) {
            actionFailure = ex;
            throw ex;
        } finally {
            try {
                if (osLockAcquired) {
                    releaseOsFileLock(entry, actionFailure);
                }
            } finally {
                releaseInJvmLock(lockKey, entry);
            }
        }
    }

    private void prepareStoreRootDir() throws PackageIntegrityException {
        try {
            if (legacyModsRoot != null) {
                validateDisjointFromLegacyMods(storeRoot, legacyModsRoot);
            }
            validateAncestorsNoSymlink(storeRoot);
            if (Files.notExists(storeRoot, LinkOption.NOFOLLOW_LINKS)) {
                Files.createDirectories(storeRoot);
            } else if (!Files.isDirectory(storeRoot, LinkOption.NOFOLLOW_LINKS)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Isolated store root is not a non-symlink directory: " + storeRoot);
            }
            assertNoLegacyModStateFile(storeRoot);
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Unable to initialize isolated store root: " + ex.getMessage(), ex);
        }
    }

    private Path canonicalStoreKey() throws PackageIntegrityException {
        if (legacyModsRoot != null) {
            validateDisjointFromLegacyMods(storeRoot, legacyModsRoot);
        }
        validateAncestorsNoSymlink(storeRoot);
        try {
            if (Files.exists(storeRoot, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isDirectory(storeRoot, LinkOption.NOFOLLOW_LINKS)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Isolated store root is not a non-symlink directory: " + storeRoot);
                }
                return storeRoot.toRealPath();
            }
            Path existing = storeRoot.getParent();
            List<Path> missingSuffix = new ArrayList<>();
            missingSuffix.add(storeRoot.getFileName());
            while (existing != null && Files.notExists(existing, LinkOption.NOFOLLOW_LINKS)) {
                if (existing.getFileName() != null) {
                    missingSuffix.add(existing.getFileName());
                }
                existing = existing.getParent();
            }
            if (existing == null) {
                return storeRoot;
            }
            Path resolved = existing.toRealPath();
            for (int i = missingSuffix.size() - 1; i >= 0; i--) {
                resolved = resolved.resolve(missingSuffix.get(i));
            }
            return resolved.normalize();
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Unable to resolve canonical store path: " + ex.getMessage(), ex);
        }
    }

    private static StoreLockEntry acquireInJvmLock(Path lockKey) throws PackageIntegrityException {
        StoreLockEntry entry;
        synchronized (LOCK_REGISTRY_GUARD) {
            entry = IN_JVM_LOCKS.computeIfAbsent(lockKey, ignored -> new StoreLockEntry());
            entry.waiters++;
        }
        boolean locked = false;
        try {
            entry.mutex.lockInterruptibly();
            locked = true;
            return entry;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Interrupted while waiting for isolated store lock: " + lockKey, ex);
        } finally {
            if (!locked) {
                releaseInJvmRegistryRef(lockKey, entry);
            }
        }
    }

    private static void releaseInJvmLock(Path lockKey, StoreLockEntry entry) {
        try {
            entry.mutex.unlock();
        } finally {
            releaseInJvmRegistryRef(lockKey, entry);
        }
    }

    private static void releaseInJvmRegistryRef(Path lockKey, StoreLockEntry entry) {
        synchronized (LOCK_REGISTRY_GUARD) {
            entry.waiters--;
            if (entry.waiters == 0 && IN_JVM_LOCKS.get(lockKey) == entry) {
                IN_JVM_LOCKS.remove(lockKey);
            }
        }
    }

    private void acquireOsFileLock(StoreLockEntry entry) throws PackageIntegrityException {
        Path lockPath = lockFilePath();
        validateAncestorsNoSymlink(storeRoot);
        if (Files.isSymbolicLink(storeRoot) || !Files.isDirectory(storeRoot, LinkOption.NOFOLLOW_LINKS)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Isolated store root is not a non-symlink directory: " + storeRoot);
        }
        assertNoLegacyModStateFile(storeRoot);
        if (Files.isSymbolicLink(lockPath)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Store lock file must not be a symbolic link: " + lockPath);
        }
        if (Files.exists(lockPath, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(lockPath, LinkOption.NOFOLLOW_LINKS)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Store lock path is not a regular file: " + lockPath);
        }

        FileChannel channel = null;
        FileLock lock = null;
        boolean committed = false;
        try {
            hooks.beforeLockAcquire(lockPath);
            channel = FileChannel.open(
                    lockPath,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.READ,
                    StandardOpenOption.WRITE,
                    LinkOption.NOFOLLOW_LINKS);
            BasicFileAttributes beforeLock = Files.readAttributes(
                    lockPath, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!beforeLock.isRegularFile() || beforeLock.isSymbolicLink()) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Store lock path is not a regular non-symlink file: " + lockPath);
            }
            lock = channel.lock();
            RootIdentity root = RootIdentity.capture(storeRoot);
            verifyNoSymlinkChain(root, lockPath);
            BasicFileAttributes afterLock = Files.readAttributes(
                    lockPath, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!afterLock.isRegularFile() || afterLock.isSymbolicLink()
                    || !sameFileKey(beforeLock, afterLock)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Store lock file identity changed during lock acquisition: " + lockPath);
            }
            entry.channel = channel;
            entry.fileLock = lock;
            entry.lockFileAttrs = afterLock;
            entry.fileLockDepth = 1;
            committed = true;
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (OverlappingFileLockException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Store lock is already held by an overlapping lock in this JVM: " + lockPath,
                    ex);
        } catch (FileLockInterruptionException ex) {
            Thread.currentThread().interrupt();
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Interrupted while acquiring store file lock: " + lockPath,
                    ex);
        } catch (IOException ex) {
            if (Files.isSymbolicLink(lockPath)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Store lock file must not be a symbolic link: " + lockPath,
                        ex);
            }
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Unable to acquire store file lock " + lockPath + ": " + ex.getMessage(),
                    ex);
        } finally {
            if (!committed) {
                if (lock != null && lock.isValid()) {
                    try {
                        lock.release();
                    } catch (IOException ignored) {
                        // Best-effort cleanup on failed lock acquisition.
                    }
                }
                if (channel != null) {
                    try {
                        channel.close();
                    } catch (IOException ignored) {
                        // Best-effort cleanup on failed lock acquisition.
                    }
                }
            }
        }
    }

    private void verifyHeldOsFileLock(StoreLockEntry entry) throws PackageIntegrityException {
        if (entry.channel == null || !entry.channel.isOpen()
                || entry.fileLock == null || !entry.fileLock.isValid()) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Held isolated store lock is no longer valid");
        }
        Path lockPath = lockFilePath();
        RootIdentity root = RootIdentity.capture(storeRoot);
        verifyNoSymlinkChain(root, lockPath);
        try {
            BasicFileAttributes current = Files.readAttributes(
                    lockPath, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!current.isRegularFile() || current.isSymbolicLink()
                    || !sameFileKey(entry.lockFileAttrs, current)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Store lock file identity changed during nested operation: " + lockPath);
            }
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Unable to verify held store lock: " + ex.getMessage(),
                    ex);
        }
    }

    private void releaseOsFileLock(StoreLockEntry entry, Throwable actionFailure)
            throws PackageIntegrityException {
        entry.fileLockDepth--;
        if (entry.fileLockDepth > 0) {
            return;
        }
        FileLock lock = entry.fileLock;
        FileChannel channel = entry.channel;
        entry.fileLock = null;
        entry.channel = null;
        entry.lockFileAttrs = null;
        Throwable releaseError = null;
        try {
            if (lock != null && lock.isValid()) {
                lock.release();
            }
        } catch (IOException ex) {
            releaseError = ex;
        } finally {
            try {
                if (channel != null) {
                    channel.close();
                }
            } catch (IOException ex) {
                if (releaseError == null) {
                    releaseError = ex;
                } else {
                    releaseError.addSuppressed(ex);
                }
            }
        }
        if (releaseError != null) {
            if (actionFailure != null) {
                actionFailure.addSuppressed(releaseError);
            } else {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                        "Failed to release isolated store lock: " + releaseError.getMessage(),
                        releaseError);
            }
        }
    }

    RootIdentity ensureInitializedRoot() throws PackageIntegrityException {
        prepareStoreRootDir();
        RootIdentity identity = RootIdentity.capture(storeRoot);
        ensureManagedDir(identity, blobsDir());
        ensureManagedDir(identity, stateDir());
        ensureManagedDir(identity, stagingDir());
        ensureManagedDir(identity, trialsDir());
        identity.verify();
        return identity;
    }

    Optional<RootIdentity> captureExistingRoot() throws PackageIntegrityException {
        if (!storeExists()) {
            return Optional.empty();
        }
        assertNoLegacyModStateFile(storeRoot);
        return Optional.of(RootIdentity.capture(storeRoot));
    }

    void ensureManagedDir(RootIdentity identity, Path dir) throws PackageIntegrityException {
        identity.verify();
        ensureInsideRootSyntax(dir);
        try {
            Path relative = storeRoot.relativize(dir);
            Path current = storeRoot;
            for (Path segment : relative) {
                current = current.resolve(segment);
                if (Files.isSymbolicLink(current)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Managed store directory cannot be a symlink: " + current);
                }
                if (Files.notExists(current, LinkOption.NOFOLLOW_LINKS)) {
                    Files.createDirectory(current);
                } else if (!Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Managed store path is not a directory: " + current);
                }
            }
            Path realDir = dir.toRealPath();
            if (!realDir.startsWith(identity.realPath())) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Managed store directory escaped store root: " + dir);
            }
            identity.verify();
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Unable to prepare managed directory " + dir + ": " + ex.getMessage(), ex);
        }
    }

    Optional<byte[]> readBoundedStateFile(RootIdentity identity, Path filePath) throws PackageIntegrityException {
        identity.verify();
        ensureInsideRootSyntax(filePath);
        verifyNoSymlinkChain(identity, filePath);
        if (Files.notExists(filePath, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        try {
            BasicFileAttributes before = Files.readAttributes(
                    filePath, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!before.isRegularFile() || before.isSymbolicLink()) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "State file is not a regular non-symlink file: " + filePath);
            }
            if (before.size() > StoreStateCodec.MAX_STATE_BYTES) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                        "State file exceeds metadata size limit: " + filePath);
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream((int) Math.max(64, before.size()));
            long total = 0;
            try (FileChannel channel = FileChannel.open(filePath, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                ByteBuffer buffer = ByteBuffer.allocate(STREAM_BUFFER_BYTES);
                while (channel.read(buffer) != -1) {
                    buffer.flip();
                    int len = buffer.remaining();
                    total += len;
                    if (total > StoreStateCodec.MAX_STATE_BYTES) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                                "State file grew past metadata limit during read: " + filePath);
                    }
                    output.write(buffer.array(), 0, len);
                    buffer.clear();
                }
            }
            BasicFileAttributes after = Files.readAttributes(
                    filePath, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!sameFileKey(before, after)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "State file identity changed during read: " + filePath);
            }
            identity.verify();
            return Optional.of(output.toByteArray());
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Unable to read state file " + filePath + ": " + ex.getMessage(), ex);
        }
    }

    void writeStateAtomically(RootIdentity identity, Path targetPath, byte[] encoded)
            throws PackageIntegrityException {
        Objects.requireNonNull(encoded, "encoded");
        if (encoded.length == 0 || encoded.length > StoreStateCodec.MAX_STATE_BYTES) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                    "Encoded state size out of bounds");
        }
        identity.verify();
        ensureInsideRootSyntax(targetPath);
        ensureManagedDir(identity, targetPath.getParent());
        StagingSession staging = openStaging(identity);
        try {
            Path tempFile = staging.dir().resolve("state-" + UUID.randomUUID() + ".tmp");
            Object tempKey = writeTempFileForced(tempFile, encoded);
            verifyOwnedFileExact(tempFile, tempKey, encoded, staging);
            verifyNoSymlinkChain(identity, targetPath);
            hooks.beforeAtomicStatePublish(targetPath, tempFile);
            Files.move(tempFile, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            identity.verify();
            verifyOwnedFileExact(targetPath, tempKey, encoded, staging);
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Atomic state publication failed for " + targetPath.getFileName() + ": " + ex.getMessage(), ex);
        } finally {
            staging.closeQuietly(identity);
        }
    }

    /**
     * Streams raw artifact bytes under strict upper-bound and exact-length/SHA-256 verification,
     * publishing atomically into {@code targetPath}. Never parses or opens the bytes as a JAR/ZIP.
     */
    Path ingestBoundedArtifactStream(
            RootIdentity identity,
            StagingSession staging,
            InputStream sourceStream,
            String expectedSha256,
            long expectedSizeBytes,
            long maxArtifactBytes,
            Path targetPath) throws PackageIntegrityException {
        Objects.requireNonNull(sourceStream, "sourceStream");
        MarketplaceSyntax.requireSha256(expectedSha256, "expectedSha256");
        if (expectedSizeBytes <= 0 || expectedSizeBytes > maxArtifactBytes) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                    "Expected artifact size (" + expectedSizeBytes + ") exceeds limit (" + maxArtifactBytes + ")");
        }
        identity.verify();
        staging.verify();
        ensureInsideRootSyntax(targetPath);
        ensureManagedDir(identity, targetPath.getParent());
        verifyNoSymlinkChain(identity, targetPath);

        Path tempFile = staging.dir().resolve("blob-" + UUID.randomUUID() + ".tmp");
        try {
            MessageDigest sha = MarketplaceSyntax.newSha256();
            long total = 0;
            byte[] buf = new byte[STREAM_BUFFER_BYTES];
            Object tempKey;
            try (FileChannel channel = FileChannel.open(
                    tempFile,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE,
                    LinkOption.NOFOLLOW_LINKS)) {
                BasicFileAttributes createdAttrs = Files.readAttributes(
                        tempFile, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                tempKey = createdAttrs.fileKey();
                int read;
                while ((read = sourceStream.read(buf)) != -1) {
                    if (read == 0) {
                        continue;
                    }
                    total += read;
                    if (total > maxArtifactBytes) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                                "Incoming artifact stream exceeded maxArtifactBytes (" + maxArtifactBytes + ")");
                    }
                    if (total > expectedSizeBytes) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.ARTIFACT_SIZE_MISMATCH,
                                "Incoming artifact stream exceeded expected exact length (" + expectedSizeBytes + ")");
                    }
                    sha.update(buf, 0, read);
                    ByteBuffer writeBuf = ByteBuffer.wrap(buf, 0, read);
                    while (writeBuf.hasRemaining()) {
                        channel.write(writeBuf);
                    }
                }
                if (total != expectedSizeBytes) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.ARTIFACT_SIZE_MISMATCH,
                            "Incoming artifact stream truncated: expected " + expectedSizeBytes
                                    + " bytes but got " + total);
                }
                channel.force(true);
            }

            String actualSha256 = MarketplaceSyntax.toLowerHex(sha.digest());
            if (!MarketplaceSyntax.sha256Equals(expectedSha256, actualSha256)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.ARTIFACT_HASH_MISMATCH,
                        "Incoming artifact SHA-256 mismatch: expected " + expectedSha256
                                + " but computed " + actualSha256);
            }

            BasicFileAttributes afterWrite = Files.readAttributes(
                    tempFile, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!afterWrite.isRegularFile() || afterWrite.isSymbolicLink()
                    || afterWrite.size() != expectedSizeBytes
                    || (tempKey != null && afterWrite.fileKey() != null && !tempKey.equals(afterWrite.fileKey()))) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Staged artifact temporary file changed identity before publication");
            }

            if (Files.exists(targetPath, LinkOption.NOFOLLOW_LINKS)) {
                // Content-addressed target already exists: verify its exact digest and length on disk!
                verifyExistingBlob(identity, targetPath, expectedSha256, expectedSizeBytes);
                Files.deleteIfExists(tempFile);
                return targetPath;
            }

            hooks.beforeBlobPublish(targetPath, tempFile);
            try {
                Files.move(tempFile, targetPath, StandardCopyOption.ATOMIC_MOVE);
            } catch (FileAlreadyExistsException raced) {
                verifyExistingBlob(identity, targetPath, expectedSha256, expectedSizeBytes);
                Files.deleteIfExists(tempFile);
                return targetPath;
            }
            identity.verify();
            verifyExistingBlob(identity, targetPath, expectedSha256, expectedSizeBytes);
            return targetPath;
        } catch (PackageIntegrityException ex) {
            deleteQuietly(tempFile);
            throw ex;
        } catch (IOException ex) {
            deleteQuietly(tempFile);
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Failed to ingest artifact stream: " + ex.getMessage(), ex);
        }
    }

    /** Verifies an on-disk blob file inside the store against exact length and SHA-256. */
    void verifyExistingBlob(
            RootIdentity identity,
            Path blobPath,
            String expectedSha256,
            long expectedSizeBytes) throws PackageIntegrityException {
        identity.verify();
        ensureInsideRootSyntax(blobPath);
        verifyNoSymlinkChain(identity, blobPath);
        if (Files.notExists(blobPath, LinkOption.NOFOLLOW_LINKS)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                    "Expected artifact blob missing on disk: " + blobPath.getFileName());
        }
        VerifiedArtifact probe = new VerifiedArtifact(
                "probe",
                new com.openggf.mods.SemanticVersion(0, 0, 1),
                "probe.jar",
                expectedSha256,
                expectedSizeBytes,
                IsolationMode.ISOLATED_CODE,
                blobPath);
        VerifiedArtifactReader.verify(probe, storeRoot, java.util.Set.of());
        identity.verify();
    }

    StagingSession openStaging(RootIdentity identity) throws PackageIntegrityException {
        identity.verify();
        ensureManagedDir(identity, stagingDir());
        String token = UUID.randomUUID().toString();
        Path dir = stagingDir().resolve("txn-" + token);
        Path marker = dir.resolve(OWNER_MARKER_FILE);
        try {
            Files.createDirectory(dir);
            Files.write(marker, token.getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            return new StagingSession(dir, marker, token);
        } catch (IOException ex) {
            deleteDirectoryTreeQuietly(identity, dir);
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Unable to create staging session: " + ex.getMessage(), ex);
        }
    }

    void deleteDirectoryTree(RootIdentity identity, Path dir) throws PackageIntegrityException {
        identity.verify();
        ensureInsideRootSyntax(dir);
        if (dir.equals(storeRoot)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Refusing to delete isolated store root");
        }
        if (Files.notExists(dir, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        verifyNoSymlinkChain(identity, dir);
        try {
            List<Path> entries;
            try (var stream = Files.walk(dir)) {
                entries = stream.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
            }
            for (Path entry : entries) {
                if (!entry.toAbsolutePath().normalize().startsWith(storeRoot)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Deletion target escaped store root: " + entry);
                }
                Files.deleteIfExists(entry);
            }
            identity.verify();
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Unable to remove directory tree " + dir + ": " + ex.getMessage(), ex);
        }
    }

    private void deleteDirectoryTreeQuietly(RootIdentity identity, Path dir) {
        try {
            deleteDirectoryTree(identity, dir);
        } catch (PackageIntegrityException ignored) {
            // Best-effort cleanup after failure.
        }
    }

    void verifyNoSymlinkChain(RootIdentity identity, Path target) throws PackageIntegrityException {
        ensureInsideRootSyntax(target);
        Path relative = storeRoot.relativize(target);
        Path current = storeRoot;
        for (Path segment : relative) {
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Symbolic link rejected inside isolated store: " + current);
            }
        }
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            try {
                Path realTarget = target.toRealPath();
                if (!realTarget.startsWith(identity.realPath())) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Resolved path escapes isolated store root: " + realTarget);
                }
            } catch (IOException ex) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                        "Unable to resolve path inside store: " + ex.getMessage(), ex);
            }
        }
    }

    private Object writeTempFileForced(Path tempFile, byte[] encoded) throws IOException {
        try (FileChannel channel = FileChannel.open(
                tempFile,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS)) {
            BasicFileAttributes attrs = Files.readAttributes(
                    tempFile, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            ByteBuffer buf = ByteBuffer.wrap(encoded);
            while (buf.hasRemaining()) {
                channel.write(buf);
            }
            channel.force(true);
            return attrs.fileKey();
        }
    }

    private void verifyOwnedFileExact(Path path, Object expectedKey, byte[] expectedBytes, StagingSession staging)
            throws IOException, PackageIntegrityException {
        staging.verify();
        if (Files.isSymbolicLink(path) || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "State publication target is not a regular non-symlink file: " + path);
        }
        BasicFileAttributes attrs = Files.readAttributes(
                path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (expectedKey != null && attrs.fileKey() != null && !expectedKey.equals(attrs.fileKey())) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "State file identity changed during atomic publication: " + path);
        }
        ByteArrayOutputStream actual = new ByteArrayOutputStream(expectedBytes.length);
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            ByteBuffer buf = ByteBuffer.allocate(STREAM_BUFFER_BYTES);
            while (channel.read(buf) != -1) {
                buf.flip();
                actual.write(buf.array(), 0, buf.remaining());
                buf.clear();
                if (actual.size() > StoreStateCodec.MAX_STATE_BYTES) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                            "Published state file exceeded metadata limit");
                }
            }
        }
        if (!Arrays.equals(expectedBytes, actual.toByteArray())) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Published state content did not match expected bytes");
        }
    }

    private void ensureInsideRootSyntax(Path target) throws PackageIntegrityException {
        Path normalized = target.toAbsolutePath().normalize();
        if (!normalized.startsWith(storeRoot)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Path escapes isolated store root: " + target);
        }
    }

    private static void validateDisjointFromLegacyMods(Path root, Path legacyModsRoot)
            throws PackageIntegrityException {
        if (root.equals(legacyModsRoot)
                || root.startsWith(legacyModsRoot)
                || legacyModsRoot.startsWith(root)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Isolated package store must stay strictly outside legacy mods/ directory: " + root);
        }
        try {
            if (Files.exists(root) && Files.exists(legacyModsRoot)) {
                Path realRoot = root.toRealPath();
                Path realLegacy = legacyModsRoot.toRealPath();
                if (realRoot.equals(realLegacy)
                        || realRoot.startsWith(realLegacy)
                        || realLegacy.startsWith(realRoot)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Isolated package store real path overlaps legacy mods/ directory");
                }
            }
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Unable to verify separation from legacy mods/ directory: " + ex.getMessage(), ex);
        }
    }

    private static void validateAncestorsNoSymlink(Path target) throws PackageIntegrityException {
        if (Files.isSymbolicLink(target)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Isolated store root must not be a symbolic link: " + target);
        }
        Path parent = target.getParent();
        if (parent != null && Files.isSymbolicLink(parent)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Isolated store parent directory must not be a symbolic link: " + parent);
        }
    }

    private static void assertNoLegacyModStateFile(Path root) throws PackageIntegrityException {
        Path modStateFile = root.resolve("modstate.json");
        if (Files.exists(modStateFile, LinkOption.NOFOLLOW_LINKS)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Refusing to use directory containing legacy modstate.json as isolated store: " + root);
        }
    }

    private static boolean sameFileKey(BasicFileAttributes before, BasicFileAttributes after) {
        if (before.fileKey() != null && after.fileKey() != null) {
            return before.fileKey().equals(after.fileKey());
        }
        return before.size() == after.size()
                && Objects.equals(before.creationTime(), after.creationTime());
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // Best-effort temp cleanup.
        }
    }

    final class StagingSession implements AutoCloseable {
        private final Path dir;
        private final Path marker;
        private final String token;
        private boolean closed;

        private StagingSession(Path dir, Path marker, String token) {
            this.dir = dir;
            this.marker = marker;
            this.token = token;
        }

        Path dir() {
            return dir;
        }

        void verify() throws PackageIntegrityException {
            try {
                if (Files.isSymbolicLink(dir)
                        || !Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)
                        || Files.isSymbolicLink(marker)
                        || !Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Unverified staging directory: " + dir);
                }
                String actualToken = new String(Files.readAllBytes(marker), StandardCharsets.UTF_8);
                if (!token.equals(actualToken)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Staging ownership marker mismatch: " + dir);
                }
            } catch (PackageIntegrityException ex) {
                throw ex;
            } catch (IOException ex) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                        "Unable to verify staging session: " + ex.getMessage(), ex);
            }
        }

        void closeQuietly(RootIdentity identity) {
            if (closed) {
                return;
            }
            closed = true;
            try {
                identity.verify();
                verify();
                deleteDirectoryTree(identity, dir);
            } catch (PackageIntegrityException ignored) {
                // Refuse cleanup if root or staging ownership is no longer verified.
            }
        }

        @Override
        public void close() {
            // Caller invokes closeQuietly(identity) explicitly; keep AutoCloseable for safety.
            if (!closed) {
                closed = true;
            }
        }
    }

    record RootIdentity(
            Path root,
            Path realPath,
            Object fileKey,
            FileTime creationTime,
            Path parent,
            Path parentRealPath,
            Object parentFileKey,
            FileTime parentCreationTime) {

        static RootIdentity capture(Path root) throws PackageIntegrityException {
            try {
                Path parent = root.getParent();
                if (parent == null || Files.isSymbolicLink(parent)
                        || !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Isolated store parent is not a non-symlink directory: " + parent);
                }
                Path parentReal = parent.toRealPath();
                BasicFileAttributes parentAttrs = Files.readAttributes(
                        parent, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (Files.isSymbolicLink(root)
                        || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Isolated store root is not a non-symlink directory: " + root);
                }
                Path real = root.toRealPath();
                BasicFileAttributes rootAttrs = Files.readAttributes(
                        root, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (real.getParent() == null || !real.getParent().equals(parentReal)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Isolated store root escaped its parent identity");
                }
                RootIdentity identity = new RootIdentity(
                        root, real, rootAttrs.fileKey(), rootAttrs.creationTime(),
                        parent, parentReal, parentAttrs.fileKey(), parentAttrs.creationTime());
                identity.verify();
                return identity;
            } catch (PackageIntegrityException ex) {
                throw ex;
            } catch (IOException ex) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Unable to stabilize isolated store root identity: " + ex.getMessage(), ex);
            }
        }

        void verify() throws PackageIntegrityException {
            try {
                if (Files.isSymbolicLink(parent)
                        || !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)
                        || !parent.toRealPath().equals(parentRealPath)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Isolated store parent identity changed during operation");
                }
                BasicFileAttributes currentParent = Files.readAttributes(
                        parent, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!sameIdentity(parentFileKey, parentCreationTime, currentParent)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Isolated store parent file key changed during operation");
                }
                if (Files.isSymbolicLink(root)
                        || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)
                        || !root.toRealPath().equals(realPath)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Isolated store root identity changed during operation");
                }
                BasicFileAttributes currentRoot = Files.readAttributes(
                        root, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!sameIdentity(fileKey, creationTime, currentRoot)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Isolated store root file key changed during operation");
                }
            } catch (PackageIntegrityException ex) {
                throw ex;
            } catch (IOException ex) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Unable to verify isolated store root identity: " + ex.getMessage(), ex);
            }
        }

        private static boolean sameIdentity(Object expectedKey, FileTime expectedCreation,
                                            BasicFileAttributes current) {
            return expectedKey != null && current.fileKey() != null
                    ? expectedKey.equals(current.fileKey())
                    : expectedCreation != null && expectedCreation.equals(current.creationTime());
        }
    }
}
