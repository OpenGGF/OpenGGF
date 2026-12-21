package com.openggf.mods.marketplace;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.Objects;
import java.util.Set;

/**
 * Re-verifying reader for isolated mod artifacts. Every method re-opens the file with
 * {@link LinkOption#NOFOLLOW_LINKS}, rejects symlinks and non-regular files, enforces exact byte
 * length and constant-time SHA-256 matching, and never parses or class-loads JAR contents.
 */
public final class VerifiedArtifactReader {
    private static final int BUFFER_BYTES = 8192;

    private VerifiedArtifactReader() {
    }

    /** Reverifies {@code artifact} on disk against its exact byte length and SHA-256 digest. */
    public static void verify(VerifiedArtifact artifact) throws PackageIntegrityException {
        verify(artifact, null, Set.of());
    }

    /**
     * Reverifies {@code artifact} on disk, enforcing optional containment inside
     * {@code expectedStoreRoot} and rejecting any digest listed in {@code revokedDigests}.
     */
    public static void verify(
            VerifiedArtifact artifact,
            Path expectedStoreRoot,
            Set<String> revokedDigests) throws PackageIntegrityException {
        Objects.requireNonNull(artifact, "artifact");
        Objects.requireNonNull(revokedDigests, "revokedDigests");
        if (isRevoked(artifact.sha256(), revokedDigests)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.DIGEST_REVOKED,
                    "Artifact digest is revoked: " + artifact.sha256());
        }
        Path path = validatePath(artifact.verifiedPath(), expectedStoreRoot);
        try {
            BasicFileAttributes before = Files.readAttributes(
                    path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!before.isRegularFile() || before.isSymbolicLink()) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Artifact path is not a regular non-symlink file: " + path);
            }
            if (before.size() != artifact.sizeBytes()) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.ARTIFACT_SIZE_MISMATCH,
                        "Artifact size mismatch on disk: expected " + artifact.sizeBytes()
                                + " but found " + before.size());
            }
            MessageDigest sha = MarketplaceSyntax.newSha256();
            long total = 0;
            try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                ByteBuffer buffer = ByteBuffer.allocate(BUFFER_BYTES);
                while (channel.read(buffer) != -1) {
                    buffer.flip();
                    int len = buffer.remaining();
                    total += len;
                    if (total > artifact.sizeBytes()) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.ARTIFACT_SIZE_MISMATCH,
                                "Artifact grew beyond expected size during verification: " + artifact.sizeBytes());
                    }
                    sha.update(buffer.array(), 0, len);
                    buffer.clear();
                }
            }
            if (total != artifact.sizeBytes()) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.ARTIFACT_SIZE_MISMATCH,
                        "Artifact truncated during verification: expected " + artifact.sizeBytes()
                                + " but read " + total);
            }
            BasicFileAttributes after = Files.readAttributes(
                    path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!sameFileIdentity(before, after)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Artifact file identity changed during verification: " + path);
            }
            String actualHex = MarketplaceSyntax.toLowerHex(sha.digest());
            if (!MarketplaceSyntax.sha256Equals(artifact.sha256(), actualHex)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.ARTIFACT_HASH_MISMATCH,
                        "Artifact SHA-256 mismatch on disk for " + artifact.modId() + "@" + artifact.version());
            }
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Unable to verify artifact on disk: " + ex.getMessage(), ex);
        }
    }

    /**
     * Reads all verified bytes of {@code artifact} into memory under an explicit {@code maxBytes}
     * bound. Re-checks exact length, SHA-256, non-symlink identity, and revocation before returning.
     */
    public static byte[] readVerifiedBytes(
            VerifiedArtifact artifact,
            long maxBytes,
            Path expectedStoreRoot,
            Set<String> revokedDigests) throws PackageIntegrityException {
        Objects.requireNonNull(artifact, "artifact");
        Objects.requireNonNull(revokedDigests, "revokedDigests");
        if (maxBytes <= 0 || maxBytes > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("maxBytes must be between 1 and Integer.MAX_VALUE");
        }
        if (artifact.sizeBytes() > maxBytes) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                    "Artifact size (" + artifact.sizeBytes() + ") exceeds reader maxBytes (" + maxBytes + ")");
        }
        if (isRevoked(artifact.sha256(), revokedDigests)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.DIGEST_REVOKED,
                    "Artifact digest is revoked: " + artifact.sha256());
        }
        Path path = validatePath(artifact.verifiedPath(), expectedStoreRoot);
        try {
            BasicFileAttributes before = Files.readAttributes(
                    path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!before.isRegularFile() || before.isSymbolicLink()) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Artifact path is not a regular non-symlink file: " + path);
            }
            if (before.size() != artifact.sizeBytes()) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.ARTIFACT_SIZE_MISMATCH,
                        "Artifact size mismatch on disk: expected " + artifact.sizeBytes()
                                + " but found " + before.size());
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) artifact.sizeBytes());
            MessageDigest sha = MarketplaceSyntax.newSha256();
            long total = 0;
            try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                ByteBuffer buffer = ByteBuffer.allocate(BUFFER_BYTES);
                while (channel.read(buffer) != -1) {
                    buffer.flip();
                    int len = buffer.remaining();
                    total += len;
                    if (total > artifact.sizeBytes()) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.ARTIFACT_SIZE_MISMATCH,
                                "Artifact exceeded expected size during read");
                    }
                    sha.update(buffer.array(), 0, len);
                    out.write(buffer.array(), 0, len);
                    buffer.clear();
                }
            }
            if (total != artifact.sizeBytes()) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.ARTIFACT_SIZE_MISMATCH,
                        "Artifact truncated during read: expected " + artifact.sizeBytes()
                                + " but read " + total);
            }
            BasicFileAttributes after = Files.readAttributes(
                    path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!sameFileIdentity(before, after)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Artifact file identity changed during read");
            }
            String actualHex = MarketplaceSyntax.toLowerHex(sha.digest());
            if (!MarketplaceSyntax.sha256Equals(artifact.sha256(), actualHex)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.ARTIFACT_HASH_MISMATCH,
                        "Artifact SHA-256 mismatch during read");
            }
            return out.toByteArray();
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Unable to read verified artifact: " + ex.getMessage(), ex);
        }
    }

    /**
     * Streams verified bytes of {@code artifact} to {@code destination}. Pre-verifies the entire
     * file before writing a single byte and re-hashes during streaming to detect mid-copy tampering.
     */
    public static long copyVerifiedTo(
            VerifiedArtifact artifact,
            OutputStream destination,
            Path expectedStoreRoot,
            Set<String> revokedDigests) throws PackageIntegrityException {
        Objects.requireNonNull(destination, "destination");
        verify(artifact, expectedStoreRoot, revokedDigests);
        Path path = validatePath(artifact.verifiedPath(), expectedStoreRoot);
        try {
            BasicFileAttributes before = Files.readAttributes(
                    path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            MessageDigest sha = MarketplaceSyntax.newSha256();
            long total = 0;
            try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                ByteBuffer buffer = ByteBuffer.allocate(BUFFER_BYTES);
                while (channel.read(buffer) != -1) {
                    buffer.flip();
                    int len = buffer.remaining();
                    total += len;
                    if (total > artifact.sizeBytes()) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.ARTIFACT_SIZE_MISMATCH,
                                "Artifact exceeded expected size during copy");
                    }
                    sha.update(buffer.array(), 0, len);
                    destination.write(buffer.array(), 0, len);
                    buffer.clear();
                }
            }
            BasicFileAttributes after = Files.readAttributes(
                    path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!sameFileIdentity(before, after)
                    || total != artifact.sizeBytes()
                    || !MarketplaceSyntax.sha256Equals(artifact.sha256(), MarketplaceSyntax.toLowerHex(sha.digest()))) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.ARTIFACT_HASH_MISMATCH,
                        "Artifact changed during streaming copy");
            }
            return total;
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Unable to stream verified artifact: " + ex.getMessage(), ex);
        }
    }

    private static boolean isRevoked(String sha256, Set<String> revokedDigests) {
        for (String revoked : revokedDigests) {
            if (MarketplaceSyntax.sha256Equals(revoked, sha256)) {
                return true;
            }
        }
        return false;
    }

    private static Path validatePath(Path path, Path expectedStoreRoot) throws PackageIntegrityException {
        Objects.requireNonNull(path, "path");
        Path normalized = path.toAbsolutePath().normalize();
        if (!path.equals(normalized)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Artifact path must be absolute and normalized: " + path);
        }
        if (Files.isSymbolicLink(normalized)) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Artifact path must not be a symbolic link: " + normalized);
        }
        if (expectedStoreRoot != null) {
            Path normalizedRoot = expectedStoreRoot.toAbsolutePath().normalize();
            if (!normalized.startsWith(normalizedRoot)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                        "Artifact path escapes isolated store root: " + normalized);
            }
            try {
                if (Files.isSymbolicLink(normalizedRoot)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Store root must not be a symbolic link: " + normalizedRoot);
                }
                Path current = normalizedRoot;
                Path relative = normalizedRoot.relativize(normalized);
                for (Path segment : relative) {
                    current = current.resolve(segment);
                    if (Files.isSymbolicLink(current)) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                                "Symbolic link encountered along artifact path: " + current);
                    }
                }
                Path realRoot = normalizedRoot.toRealPath();
                Path realPath = normalized.toRealPath();
                if (!realPath.startsWith(realRoot)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Real artifact path escapes isolated store root: " + realPath);
                }
            } catch (PackageIntegrityException ex) {
                throw ex;
            } catch (IOException ex) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                        "Unable to resolve artifact path: " + ex.getMessage(), ex);
            }
        }
        return normalized;
    }

    private static boolean sameFileIdentity(BasicFileAttributes before, BasicFileAttributes after) {
        if (before.fileKey() != null && after.fileKey() != null) {
            return before.fileKey().equals(after.fileKey());
        }
        return before.size() == after.size()
                && Objects.equals(before.creationTime(), after.creationTime())
                && Objects.equals(before.lastModifiedTime(), after.lastModifiedTime());
    }
}
