package com.openggf.mods.marketplace;

import com.openggf.game.ModKeySyntax;
import com.openggf.mods.SemanticVersion;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Plain-Java facade for Phase 6 isolated mod package management and integrity.
 *
 * <p>Key invariants:
 * <ul>
 *   <li>All catalogs are verified via caller-supplied pinned Ed25519 keys over exact payload bytes
 *       with expiry, rollback watermark, and SHA-256 digest revocation enforcement.</li>
 *   <li>No mod JAR is ever opened, parsed, or class-loaded in the host process; artifacts are
 *       handled strictly as bounded opaque byte streams verified for exact length and SHA-256.</li>
 *   <li>All installed artifacts, state files, staging files, and one-use trial artifacts remain
 *       outside legacy {@code mods/} discovery and never write or grant {@code modstate.json} trust.</li>
 *   <li>Install, update, rollback, uninstall, and enablement commit atomically via single-file
 *       profile replacement.</li>
 *   <li>One-use trials never mutate the active profile and are atomically consumed at most once,
 *       with full on-disk reverification on read.</li>
 *   <li>All store transactions and reads are serialized across manager instances and OS processes
 *       for the duration of each call, with no locks retained across the manager lifecycle.</li>
 * </ul>
 */
public final class IsolatedPackageManager {
    public static final int DEFAULT_MAX_ROLLBACK_HISTORY = 16;
    public static final Duration DEFAULT_TRIAL_TTL = Duration.ofMinutes(15);
    public static final Duration MAX_TRIAL_TTL = Duration.ofHours(24);

    private final SafeStoreFs fs;
    private final CatalogTrustPolicy trustPolicy;
    private final SemanticVersion hostModApiVersion;
    private final Clock clock;
    private final int maxRollbackHistory;
    private final Duration defaultTrialTtl;

    private IsolatedPackageManager(Builder builder) throws PackageIntegrityException {
        this.trustPolicy = Objects.requireNonNull(builder.trustPolicy, "trustPolicy");
        this.hostModApiVersion = Objects.requireNonNull(builder.hostModApiVersion, "hostModApiVersion");
        this.clock = Objects.requireNonNull(builder.clock, "clock");
        if (builder.maxRollbackHistory < 1 || builder.maxRollbackHistory > StoreStateCodec.MAX_HISTORY_ENTRIES) {
            throw new IllegalArgumentException(
                    "maxRollbackHistory must be between 1 and " + StoreStateCodec.MAX_HISTORY_ENTRIES);
        }
        this.maxRollbackHistory = builder.maxRollbackHistory;
        Objects.requireNonNull(builder.defaultTrialTtl, "defaultTrialTtl");
        if (builder.defaultTrialTtl.isNegative() || builder.defaultTrialTtl.isZero()
                || builder.defaultTrialTtl.compareTo(MAX_TRIAL_TTL) > 0) {
            throw new IllegalArgumentException("defaultTrialTtl must be positive and at most 24 hours");
        }
        this.defaultTrialTtl = builder.defaultTrialTtl;
        this.fs = new SafeStoreFs(builder.storeRoot, builder.legacyModsRoot, builder.ioHooks);
    }

    public static Builder builder(
            Path storeRoot,
            CatalogTrustPolicy trustPolicy,
            SemanticVersion hostModApiVersion) {
        return new Builder(storeRoot, trustPolicy, hostModApiVersion);
    }

    public Path storeRoot() {
        return fs.storeRoot();
    }

    public CatalogTrustPolicy trustPolicy() {
        return trustPolicy;
    }

    public SemanticVersion hostModApiVersion() {
        return hostModApiVersion;
    }

    /**
     * Verifies a signed JSON catalog envelope against {@link #trustPolicy()} and persisted
     * rollback watermarks, then atomically persists any new revocations and updated watermark.
     */
    public VerifiedCatalog verifyAndRecordCatalog(byte[] envelopeJson)
            throws PackageIntegrityException {
        SignedCatalogEnvelope envelope = SignedCatalogEnvelope.parse(envelopeJson, trustPolicy.maxCatalogBytes());
        return verifyAndRecordCatalog(envelope.payloadBytes(), envelope.signatures());
    }

    /**
     * Verifies detached signature(s) over exact catalog payload bytes against {@link #trustPolicy()}
     * and persisted rollback watermarks, then atomically persists any new revocations and updated watermark.
     */
    public VerifiedCatalog verifyAndRecordCatalog(
            byte[] exactPayloadBytes,
            List<CatalogSignature> signatures) throws PackageIntegrityException {
        Objects.requireNonNull(exactPayloadBytes, "exactPayloadBytes");
        Objects.requireNonNull(signatures, "signatures");
        return fs.withExistingStoreLock(existingRoot -> {
            Instant now = clock.instant();
            if (existingRoot.isPresent()) {
                SafeStoreFs.RootIdentity root = fs.ensureInitializedRoot();
                return verifyAndPersistCatalogUnderLock(root, exactPayloadBytes, signatures, now, null);
            }
            // Verify statelessly first so invalid catalogs never create store directories.
            VerifiedCatalog preVerified = CatalogVerifier.verifyDetached(
                    exactPayloadBytes,
                    signatures,
                    trustPolicy,
                    now,
                    ignored -> Optional.empty());
            return fs.withInitializedStoreLock(root ->
                    verifyAndPersistCatalogUnderLock(root, exactPayloadBytes, signatures, now, preVerified));
        });
    }

    private VerifiedCatalog verifyAndPersistCatalogUnderLock(
            SafeStoreFs.RootIdentity root,
            byte[] exactPayloadBytes,
            List<CatalogSignature> signatures,
            Instant now,
            VerifiedCatalog preVerified) throws PackageIntegrityException {
        Map<String, CatalogWatermark> watermarks = loadWatermarkMap(root);
        VerifiedCatalog verified = (preVerified != null && watermarks.isEmpty())
                ? preVerified
                : CatalogVerifier.verifyDetached(
                        exactPayloadBytes,
                        signatures,
                        trustPolicy,
                        now,
                        catalogId -> Optional.ofNullable(watermarks.get(catalogId)));

        // Persist revocations BEFORE advancing the watermark so revocation enforcement never weakens.
        Map<String, RevokedDigest> mergedRevocations = loadRevocationMap(root);
        boolean revocationsChanged = false;
        for (RevokedDigest rev : verified.document().revocations()) {
            if (!mergedRevocations.containsKey(rev.sha256())) {
                mergedRevocations.put(rev.sha256(), rev);
                revocationsChanged = true;
            }
        }
        if (revocationsChanged) {
            fs.writeStateAtomically(
                    root,
                    fs.revocationsPath(),
                    StoreStateCodec.encodeRevocations(new ArrayList<>(mergedRevocations.values())));
        }

        CatalogWatermark nextWatermark = verified.watermark();
        CatalogWatermark previous = watermarks.get(nextWatermark.catalogId());
        if (previous == null || nextWatermark.catalogVersion() > previous.catalogVersion()) {
            watermarks.put(nextWatermark.catalogId(), nextWatermark);
            fs.writeStateAtomically(
                    root,
                    fs.watermarksPath(),
                    StoreStateCodec.encodeWatermarks(new ArrayList<>(watermarks.values())));
        }
        return verified;
    }

    /**
     * Verifies a signed JSON catalog envelope against {@link #trustPolicy()} and persisted
     * rollback watermarks without mutating local watermark or revocation files.
     */
    public VerifiedCatalog verifyCatalogReadOnly(byte[] envelopeJson)
            throws PackageIntegrityException {
        Objects.requireNonNull(envelopeJson, "envelopeJson");
        return fs.withExistingStoreLock(existingRoot -> {
            Map<String, CatalogWatermark> watermarks = existingRoot.isPresent()
                    ? loadWatermarkMap(existingRoot.get())
                    : Map.of();
            return CatalogVerifier.verifyEnvelopeJson(
                    envelopeJson,
                    trustPolicy,
                    clock.instant(),
                    catalogId -> Optional.ofNullable(watermarks.get(catalogId)));
        });
    }

    public Optional<CatalogWatermark> catalogWatermark(String catalogId)
            throws PackageIntegrityException {
        MarketplaceSyntax.requireCatalogId(catalogId);
        return fs.withExistingStoreLock(root -> {
            if (!root.isPresent()) {
                return Optional.empty();
            }
            return Optional.ofNullable(loadWatermarkMap(root.get()).get(catalogId));
        });
    }

    public Set<String> revokedDigests() throws PackageIntegrityException {
        return fs.withExistingStoreLock(root -> {
            if (!root.isPresent()) {
                return Set.of();
            }
            return Collections.unmodifiableSet(new LinkedHashSet<>(loadRevocationMap(root.get()).keySet()));
        });
    }

    public long currentProfileGeneration() throws PackageIntegrityException {
        return fs.withExistingStoreLock(root -> {
            if (!root.isPresent()) {
                return 0L;
            }
            return loadProfile(root.get()).generation();
        });
    }

    /**
     * Atomically installs {@code modId@version} and any missing pinned transitive dependencies
     * from {@code verifiedCatalog}, verifying bounded streams for exact length and SHA-256.
     */
    public VerifiedPackageSnapshot install(
            VerifiedCatalog verifiedCatalog,
            String modId,
            SemanticVersion version,
            boolean enabled,
            ArtifactStreamSource artifactSource) throws PackageIntegrityException {
        Objects.requireNonNull(verifiedCatalog, "verifiedCatalog");
        ModKeySyntax.requireManifestId(modId);
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(artifactSource, "artifactSource");

        requireCatalogUnexpired(verifiedCatalog, clock.instant());
        List<CatalogRelease> closure = verifiedCatalog.resolveDependencyClosure(modId, version);
        return fs.withInitializedStoreLock(root -> {
            Instant now = clock.instant();
            requireCatalogUnexpired(verifiedCatalog, now);
            Set<String> allRevocations = combinedRevocations(root, verifiedCatalog);
            validateClosureEligibility(closure, allRevocations);

            StoreStateCodec.ProfileDocument currentProfile = loadProfile(root);
            Map<String, StoreStateCodec.StoredPackage> currentById = indexPackages(currentProfile.packages());

            StoreStateCodec.StoredPackage existingRoot = currentById.get(modId);
            CatalogRelease targetRelease = closure.get(closure.size() - 1);
            if (existingRoot != null) {
                if (existingRoot.explicitlyInstalled()) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.ALREADY_INSTALLED,
                            "Package is already installed: " + modId + "@" + existingRoot.version());
                }
                if (!matchesRelease(existingRoot, targetRelease)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                            "Package " + modId + " is already installed as a dependency at version "
                                    + existingRoot.version() + " which conflicts with " + version);
                }
            }

            // Verify all dependencies do not conflict with already-installed packages.
            for (int i = 0; i < closure.size() - 1; i++) {
                CatalogRelease depRelease = closure.get(i);
                StoreStateCodec.StoredPackage installedDep = currentById.get(depRelease.modId());
                if (installedDep != null && !matchesRelease(installedDep, depRelease)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                            "Dependency " + depRelease.modId() + "@" + depRelease.version()
                                    + " conflicts with already-installed " + installedDep.version());
                }
            }

            // Stage and verify every artifact blob BEFORE touching profile.json.
            stageAndPublishBlobs(root, closure, artifactSource);

            // Build next profile state.
            Map<String, StoreStateCodec.StoredPackage> nextById = new LinkedHashMap<>(currentById);
            for (int i = 0; i < closure.size() - 1; i++) {
                CatalogRelease depRelease = closure.get(i);
                if (!nextById.containsKey(depRelease.modId())) {
                    nextById.put(depRelease.modId(), toStoredPackage(depRelease, false, false, now));
                }
            }
            nextById.put(modId, toStoredPackage(targetRelease, enabled, true, now));
            validateStoredProfileGraph(nextById);

            StoreStateCodec.ProfileDocument nextProfile = buildNextProfile(
                    currentProfile,
                    new ArrayList<>(nextById.values()),
                    now,
                    "install:" + modId + "@" + version);
            fs.writeStateAtomically(root, fs.profilePath(), StoreStateCodec.encodeProfile(nextProfile));

            return buildVerifiedSnapshot(root, nextById, modId, allRevocations);
        });
    }

    /**
     * Atomically updates an already-installed package to a strictly newer {@code targetVersion},
     * verifying all new artifacts and dependency pins before replacing {@code profile.json}.
     */
    public VerifiedPackageSnapshot update(
            VerifiedCatalog verifiedCatalog,
            String modId,
            SemanticVersion targetVersion,
            ArtifactStreamSource artifactSource) throws PackageIntegrityException {
        Objects.requireNonNull(verifiedCatalog, "verifiedCatalog");
        ModKeySyntax.requireManifestId(modId);
        Objects.requireNonNull(targetVersion, "targetVersion");
        Objects.requireNonNull(artifactSource, "artifactSource");

        requireCatalogUnexpired(verifiedCatalog, clock.instant());
        return fs.withExistingStoreLock(maybeRoot -> {
            if (!maybeRoot.isPresent()) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                        "Cannot update package that is not installed: " + modId);
            }
            Instant now = clock.instant();
            requireCatalogUnexpired(verifiedCatalog, now);
            SafeStoreFs.RootIdentity root = fs.ensureInitializedRoot();
            StoreStateCodec.ProfileDocument currentProfile = loadProfile(root);
            Map<String, StoreStateCodec.StoredPackage> currentById = indexPackages(currentProfile.packages());
            StoreStateCodec.StoredPackage existing = currentById.get(modId);
            if (existing == null) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                        "Cannot update package that is not installed: " + modId);
            }
            if (targetVersion.compareTo(existing.version()) <= 0) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.INVALID_UPDATE,
                        "Update target version " + targetVersion + " must be strictly newer than installed "
                                + existing.version() + " for " + modId);
            }
            // Reject if any other installed package pins an exact dependency on modId.
            for (StoreStateCodec.StoredPackage other : currentById.values()) {
                if (other.modId().equals(modId)) {
                    continue;
                }
                for (PinnedDependency dep : other.dependencies()) {
                    if (dep.modId().equals(modId)) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                                "Cannot update " + modId + " to " + targetVersion
                                        + " because installed package " + other.modId() + "@" + other.version()
                                        + " pins " + modId + "@" + dep.version());
                    }
                }
            }

            List<CatalogRelease> closure = verifiedCatalog.resolveDependencyClosure(modId, targetVersion);
            Set<String> allRevocations = combinedRevocations(root, verifiedCatalog);
            validateClosureEligibility(closure, allRevocations);

            // Compute packages that remain if modId is replaced and orphaned implicit dependencies are pruned.
            Map<String, StoreStateCodec.StoredPackage> withoutTarget = new LinkedHashMap<>(currentById);
            withoutTarget.remove(modId);
            Map<String, StoreStateCodec.StoredPackage> prunedRemaining = pruneUnreferencedImplicit(withoutTarget);

            // Ensure new dependencies do not conflict with remaining installed packages.
            for (int i = 0; i < closure.size() - 1; i++) {
                CatalogRelease depRelease = closure.get(i);
                StoreStateCodec.StoredPackage retained = prunedRemaining.get(depRelease.modId());
                if (retained != null && !matchesRelease(retained, depRelease)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                            "Update of " + modId + " requires " + depRelease.modId() + "@" + depRelease.version()
                                    + " which conflicts with installed " + retained.version());
                }
            }

            // Stage and verify all needed blobs BEFORE touching profile.json.
            stageAndPublishBlobs(root, closure, artifactSource);

            Map<String, StoreStateCodec.StoredPackage> nextById = new LinkedHashMap<>(prunedRemaining);
            for (int i = 0; i < closure.size() - 1; i++) {
                CatalogRelease depRelease = closure.get(i);
                if (!nextById.containsKey(depRelease.modId())) {
                    nextById.put(depRelease.modId(), toStoredPackage(depRelease, false, false, now));
                }
            }
            CatalogRelease updatedRelease = closure.get(closure.size() - 1);
            nextById.put(modId, toStoredPackage(
                    updatedRelease, existing.enabled(), existing.explicitlyInstalled(), now));
            validateStoredProfileGraph(nextById);

            StoreStateCodec.ProfileDocument nextProfile = buildNextProfile(
                    currentProfile,
                    new ArrayList<>(nextById.values()),
                    now,
                    "update:" + modId + "@" + existing.version() + "->" + targetVersion);
            fs.writeStateAtomically(root, fs.profilePath(), StoreStateCodec.encodeProfile(nextProfile));

            return buildVerifiedSnapshot(root, nextById, modId, allRevocations);
        });
    }

    /**
     * Atomically uninstalls {@code modId} if no other installed package depends on it.
     * Optionally prunes implicit dependencies that are no longer needed.
     */
    public ProfileSnapshot uninstall(String modId, boolean pruneUnusedDependencies)
            throws PackageIntegrityException {
        ModKeySyntax.requireManifestId(modId);
        return fs.withExistingStoreLock(maybeRoot -> {
            SafeStoreFs.RootIdentity root = maybeRoot.orElseThrow(() -> new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                    "Cannot uninstall package that is not installed: " + modId));
            StoreStateCodec.ProfileDocument currentProfile = loadProfile(root);
            Map<String, StoreStateCodec.StoredPackage> currentById = indexPackages(currentProfile.packages());
            StoreStateCodec.StoredPackage target = currentById.get(modId);
            if (target == null) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                        "Cannot uninstall package that is not installed: " + modId);
            }
            for (StoreStateCodec.StoredPackage other : currentById.values()) {
                if (other.modId().equals(modId)) {
                    continue;
                }
                for (PinnedDependency dep : other.dependencies()) {
                    if (dep.modId().equals(modId)) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                                "Cannot uninstall " + modId + " while " + other.modId() + "@" + other.version()
                                        + " depends on it");
                    }
                }
            }
            Map<String, StoreStateCodec.StoredPackage> nextById = new LinkedHashMap<>(currentById);
            nextById.remove(modId);
            if (pruneUnusedDependencies) {
                nextById = pruneUnreferencedImplicit(nextById);
            }
            validateStoredProfileGraph(nextById);

            Instant now = clock.instant();
            StoreStateCodec.ProfileDocument nextProfile = buildNextProfile(
                    currentProfile,
                    new ArrayList<>(nextById.values()),
                    now,
                    "uninstall:" + modId + "@" + target.version());
            fs.writeStateAtomically(root, fs.profilePath(), StoreStateCodec.encodeProfile(nextProfile));
            return toProfileSnapshot(root, nextProfile);
        });
    }

    /** Atomically rolls back to the most recent recorded historical generation. */
    public ProfileSnapshot rollbackToPreviousGeneration() throws PackageIntegrityException {
        return fs.withExistingStoreLock(maybeRoot -> {
            SafeStoreFs.RootIdentity root = maybeRoot.orElseThrow(() -> new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.ROLLBACK_UNAVAILABLE,
                    "No rollback generation is available"));
            StoreStateCodec.ProfileDocument currentProfile = loadProfile(root);
            if (currentProfile.history().isEmpty()) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.ROLLBACK_UNAVAILABLE,
                        "No rollback generation is available");
            }
            long targetGen = currentProfile.history().get(currentProfile.history().size() - 1).generation();
            return rollbackToGeneration(targetGen);
        });
    }

    /**
     * Atomically rolls back to {@code targetGeneration}, first verifying that no artifact in the
     * target snapshot has been revoked, API-invalidated, missing, or tampered on disk.
     */
    public ProfileSnapshot rollbackToGeneration(long targetGeneration)
            throws PackageIntegrityException {
        return fs.withExistingStoreLock(maybeRoot -> {
            SafeStoreFs.RootIdentity root = maybeRoot.orElseThrow(() -> new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.ROLLBACK_UNAVAILABLE,
                    "Rollback generation not found: " + targetGeneration));
            StoreStateCodec.ProfileDocument currentProfile = loadProfile(root);
            StoreStateCodec.HistorySnapshot target = null;
            for (StoreStateCodec.HistorySnapshot snap : currentProfile.history()) {
                if (snap.generation() == targetGeneration) {
                    target = snap;
                    break;
                }
            }
            if (target == null) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.ROLLBACK_UNAVAILABLE,
                        "Rollback generation not found: " + targetGeneration);
            }

            Set<String> revoked = loadRevocationMap(root).keySet();
            Map<String, StoreStateCodec.StoredPackage> targetById = indexPackages(target.packages());
            validateStoredProfileGraph(targetById);
            for (StoreStateCodec.StoredPackage pkg : target.packages()) {
                if (isRevoked(pkg.artifact().sha256(), revoked)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.DIGEST_REVOKED,
                            "Cannot roll back to generation " + targetGeneration
                                    + ": artifact for " + pkg.modId() + "@" + pkg.version() + " is revoked");
                }
                if (!pkg.modApiRange().contains(hostModApiVersion)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.API_INCOMPATIBLE,
                            "Cannot roll back to generation " + targetGeneration
                                    + ": " + pkg.modId() + "@" + pkg.version()
                                    + " is incompatible with host Mod API " + hostModApiVersion);
                }
                Path blobPath = fs.blobPathForDigest(pkg.artifact().sha256());
                fs.verifyExistingBlob(root, blobPath, pkg.artifact().sha256(), pkg.artifact().sizeBytes());
            }

            Instant now = clock.instant();
            StoreStateCodec.ProfileDocument nextProfile = buildNextProfile(
                    currentProfile,
                    target.packages(),
                    now,
                    "rollback:gen-" + targetGeneration);
            fs.writeStateAtomically(root, fs.profilePath(), StoreStateCodec.encodeProfile(nextProfile));
            return toProfileSnapshot(root, nextProfile);
        });
    }

    public List<RollbackGenerationSummary> listRollbackHistory()
            throws PackageIntegrityException {
        return fs.withExistingStoreLock(root -> {
            if (!root.isPresent()) {
                return List.of();
            }
            StoreStateCodec.ProfileDocument profile = loadProfile(root.get());
            List<RollbackGenerationSummary> summaries = new ArrayList<>(profile.history().size());
            for (StoreStateCodec.HistorySnapshot snap : profile.history()) {
                summaries.add(new RollbackGenerationSummary(
                        snap.generation(), snap.recordedAt(), snap.packages().size(), snap.reason()));
            }
            return List.copyOf(summaries);
        });
    }

    /**
     * Atomically enables or disables an installed package inside the isolated profile.
     * Enabling a package first reverifies the package and its entire transitive dependency closure
     * on disk and checks revocations. Never modifies legacy {@code modstate.json}.
     */
    public ProfileSnapshot setEnabled(String modId, boolean enabled)
            throws PackageIntegrityException {
        ModKeySyntax.requireManifestId(modId);
        return fs.withExistingStoreLock(maybeRoot -> {
            SafeStoreFs.RootIdentity root = maybeRoot.orElseThrow(() -> new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                    "Package is not installed: " + modId));
            StoreStateCodec.ProfileDocument currentProfile = loadProfile(root);
            Map<String, StoreStateCodec.StoredPackage> currentById = indexPackages(currentProfile.packages());
            StoreStateCodec.StoredPackage existing = currentById.get(modId);
            if (existing == null) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                        "Package is not installed: " + modId);
            }
            if (enabled) {
                Set<String> revoked = loadRevocationMap(root).keySet();
                buildVerifiedSnapshot(root, currentById, modId, revoked);
            }
            if (existing.enabled() == enabled) {
                return toProfileSnapshot(root, currentProfile);
            }
            Map<String, StoreStateCodec.StoredPackage> nextById = new LinkedHashMap<>(currentById);
            nextById.put(modId, existing.withEnabled(enabled));
            Instant now = clock.instant();
            StoreStateCodec.ProfileDocument nextProfile = buildNextProfile(
                    currentProfile,
                    new ArrayList<>(nextById.values()),
                    now,
                    (enabled ? "enable:" : "disable:") + modId);
            fs.writeStateAtomically(root, fs.profilePath(), StoreStateCodec.encodeProfile(nextProfile));
            return toProfileSnapshot(root, nextProfile);
        });
    }

    /** Lists all installed packages with live on-disk integrity, dependency, and revocation checks. */
    public List<InstalledPackageStatus> listInstalledPackages()
            throws PackageIntegrityException {
        return fs.withExistingStoreLock(root -> {
            if (!root.isPresent()) {
                return List.of();
            }
            StoreStateCodec.ProfileDocument profile = loadProfile(root.get());
            return evaluateInstalledStatuses(root.get(), profile);
        });
    }

    /**
     * Reverifies {@code modId} and its entire pinned transitive dependency closure on disk and
     * returns an immutable {@link VerifiedPackageSnapshot} ready for isolated execution.
     */
    public VerifiedPackageSnapshot readVerifiedPackage(String modId)
            throws PackageIntegrityException {
        ModKeySyntax.requireManifestId(modId);
        return fs.withExistingStoreLock(maybeRoot -> {
            SafeStoreFs.RootIdentity root = maybeRoot.orElseThrow(() -> new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                    "Package is not installed: " + modId));
            StoreStateCodec.ProfileDocument profile = loadProfile(root);
            Map<String, StoreStateCodec.StoredPackage> byId = indexPackages(profile.packages());
            Set<String> revoked = loadRevocationMap(root).keySet();
            return buildVerifiedSnapshot(root, byId, modId, revoked);
        });
    }

    /**
     * Reverifies all enabled isolated packages and their pinned transitive dependencies on disk
     * and returns an immutable {@link ActivationPlan} for the parent/isolated runtime.
     */
    public ActivationPlan resolveActivationPlan() throws PackageIntegrityException {
        return fs.withExistingStoreLock(maybeRoot -> {
            Instant now = clock.instant();
            if (!maybeRoot.isPresent()) {
                return new ActivationPlan(0L, now, List.of(), List.of(), List.of());
            }
            SafeStoreFs.RootIdentity root = maybeRoot.get();
            StoreStateCodec.ProfileDocument profile = loadProfile(root);
            Map<String, StoreStateCodec.StoredPackage> byId = indexPackages(profile.packages());
            Set<String> revoked = loadRevocationMap(root).keySet();

            List<VerifiedPackageSnapshot> active = new ArrayList<>();
            Map<String, VerifiedArtifact> deduplicatedArtifacts = new LinkedHashMap<>();
            List<ActivationPlan.ActivationRejection> rejected = new ArrayList<>();

            for (StoreStateCodec.StoredPackage pkg : profile.packages()) {
                if (!pkg.enabled()) {
                    continue;
                }
                try {
                    VerifiedPackageSnapshot snapshot = buildVerifiedSnapshot(root, byId, pkg.modId(), revoked);
                    active.add(snapshot);
                    for (VerifiedArtifact art : snapshot.orderedArtifacts()) {
                        deduplicatedArtifacts.putIfAbsent(art.modId() + "@" + art.version() + ":" + art.sha256(), art);
                    }
                } catch (PackageIntegrityException ex) {
                    rejected.add(new ActivationPlan.ActivationRejection(
                            pkg.modId(),
                            pkg.version(),
                            mapErrorToHealth(ex.errorCode()),
                            ex.getMessage()));
                }
            }
            return new ActivationPlan(
                    profile.generation(),
                    now,
                    active,
                    new ArrayList<>(deduplicatedArtifacts.values()),
                    rejected);
        });
    }

    /** Stages a one-use trial using {@link #DEFAULT_TRIAL_TTL}. Never mutates the active profile. */
    public StagedTrial stageTrial(
            VerifiedCatalog verifiedCatalog,
            String modId,
            SemanticVersion version,
            ArtifactStreamSource artifactSource) throws PackageIntegrityException {
        return stageTrial(verifiedCatalog, modId, version, defaultTrialTtl, artifactSource);
    }

    /**
     * Stages a one-use isolated trial in a dedicated {@code trials/<trialId>/} directory.
     * Never reads or writes {@code profile.json}, never touches legacy {@code mods/}, and verifies
     * every bounded artifact stream for exact length and SHA-256.
     */
    public StagedTrial stageTrial(
            VerifiedCatalog verifiedCatalog,
            String modId,
            SemanticVersion version,
            Duration ttl,
            ArtifactStreamSource artifactSource) throws PackageIntegrityException {
        Objects.requireNonNull(verifiedCatalog, "verifiedCatalog");
        ModKeySyntax.requireManifestId(modId);
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(ttl, "ttl");
        Objects.requireNonNull(artifactSource, "artifactSource");
        if (ttl.isNegative() || ttl.isZero() || ttl.compareTo(MAX_TRIAL_TTL) > 0) {
            throw new IllegalArgumentException("Trial ttl must be positive and at most 24 hours");
        }

        requireCatalogUnexpired(verifiedCatalog, clock.instant());
        List<CatalogRelease> closure = verifiedCatalog.resolveDependencyClosure(modId, version);
        return fs.withInitializedStoreLock(root -> {
            Instant now = clock.instant();
            requireCatalogUnexpired(verifiedCatalog, now);
            Set<String> allRevocations = combinedRevocations(root, verifiedCatalog);
            validateClosureEligibility(closure, allRevocations);

            String trialId = UUID.randomUUID().toString();
            Path trialDir = fs.trialDir(trialId);
            Path trialBlobsDir = fs.trialBlobsDir(trialId);
            SafeStoreFs.StagingSession staging = fs.openStaging(root);
            boolean committed = false;
            try {
                fs.ensureManagedDir(root, trialBlobsDir);
                List<StoreStateCodec.TrialArtifactRecord> artifactRecords = new ArrayList<>(closure.size());
                List<VerifiedArtifact> stagedArtifacts = new ArrayList<>(closure.size());
                for (CatalogRelease release : closure) {
                    Path targetBlob = fs.trialBlobPath(trialId, release.artifact().sha256());
                    // Android also stages this closure before install. Reuse an exact local pin
                    // under the store lock, then verify the copy again as it enters the trial.
                    Path cached = fs.blobPathForDigest(release.artifact().sha256());
                    boolean reusable;
                    try {
                        fs.verifyExistingBlob(root, cached, release.artifact().sha256(), release.artifact().sizeBytes());
                        reusable = true;
                    } catch (PackageIntegrityException invalid) {
                        // A trial can fetch a clean copy independently. Never bypass unsafe paths.
                        switch (invalid.errorCode()) {
                            case PACKAGE_NOT_FOUND, ARTIFACT_HASH_MISMATCH, ARTIFACT_SIZE_MISMATCH -> reusable = false;
                            default -> throw invalid;
                        }
                    }
                    try (InputStream stream = reusable ? Files.newInputStream(cached, LinkOption.NOFOLLOW_LINKS)
                            : artifactSource.openStream(release)) {
                        if (stream == null) {
                            throw new PackageIntegrityException(
                                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                                    "ArtifactStreamSource returned null stream for "
                                            + release.modId() + "@" + release.version());
                        }
                        fs.ingestBoundedArtifactStream(
                                root,
                                staging,
                                stream,
                                release.artifact().sha256(),
                                release.artifact().sizeBytes(),
                                trustPolicy.maxArtifactBytes(),
                                targetBlob);
                    } catch (IOException ex) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                                "Error reading stream for trial artifact " + release.modId()
                                        + "@" + release.version() + ": " + ex.getMessage(), ex);
                    }
                    artifactRecords.add(new StoreStateCodec.TrialArtifactRecord(
                            release.modId(),
                            release.version(),
                            release.artifact().fileName(),
                            release.artifact().sha256(),
                            release.artifact().sizeBytes(),
                            release.artifact().isolationMode()));
                    stagedArtifacts.add(new VerifiedArtifact(
                            release.modId(),
                            release.version(),
                            release.artifact().fileName(),
                            release.artifact().sha256(),
                            release.artifact().sizeBytes(),
                            release.artifact().isolationMode(),
                            targetBlob));
                }
                CatalogRelease primary = closure.get(closure.size() - 1);
                Instant expiresAt = now.plus(ttl);
                StoreStateCodec.TrialRecordDocument doc = new StoreStateCodec.TrialRecordDocument(
                        StoreStateCodec.FORMAT_VERSION,
                        trialId,
                        primary.modId(),
                        primary.version(),
                        primary.modApiRange(),
                        now,
                        expiresAt,
                        artifactRecords);
                fs.writeStateAtomically(root, fs.trialRecordPath(trialId), StoreStateCodec.encodeTrial(doc));
                committed = true;
                return new StagedTrial(trialId, primary.modId(), primary.version(), now, expiresAt, stagedArtifacts);
            } finally {
                staging.closeQuietly(root);
                if (!committed) {
                    try {
                        fs.deleteDirectoryTree(root, trialDir);
                    } catch (PackageIntegrityException ignored) {
                        // Best-effort cleanup of failed trial staging.
                    }
                }
            }
        });
    }

    /**
     * Atomically consumes a one-use trial, reverifying every trial artifact on disk against its
     * exact byte length, SHA-256, API compatibility, and persisted revocations. Any second call
     * for the same {@code trialId} fails with {@link PackageIntegrityException.ErrorCode#TRIAL_ALREADY_CONSUMED}.
     * Never mutates the active installed profile.
     */
    public VerifiedTrialSnapshot consumeTrial(String trialId) throws PackageIntegrityException {
        String validTrialId;
        try {
            validTrialId = MarketplaceSyntax.requireTrialId(trialId);
        } catch (IllegalArgumentException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Invalid trialId: " + trialId, ex);
        }
        return fs.withExistingStoreLock(maybeRoot -> {
            SafeStoreFs.RootIdentity root = maybeRoot.orElseThrow(() -> new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                    "Trial does not exist: " + validTrialId));
            Path trialDir = fs.trialDir(validTrialId);
            Path recordPath = fs.trialRecordPath(validTrialId);
            Path consumedPath = fs.trialConsumedPath(validTrialId);
            fs.verifyNoSymlinkChain(root, trialDir);
            fs.verifyNoSymlinkChain(root, recordPath);
            fs.verifyNoSymlinkChain(root, consumedPath);

            if (Files.exists(consumedPath, LinkOption.NOFOLLOW_LINKS)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.TRIAL_ALREADY_CONSUMED,
                        "Trial has already been consumed: " + validTrialId);
            }
            byte[] recordBytes = fs.readBoundedStateFile(root, recordPath)
                    .orElseThrow(() -> new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                            "Trial does not exist: " + validTrialId));
            StoreStateCodec.TrialRecordDocument doc = StoreStateCodec.decodeTrial(recordBytes);
            if (!doc.trialId().equals(validTrialId)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                        "Trial record id mismatch");
            }
            Instant now = clock.instant();
            if (now.isAfter(doc.expiresAt())) {
                fs.deleteDirectoryTree(root, trialDir);
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.TRIAL_EXPIRED,
                        "Trial expired at " + doc.expiresAt() + ": " + validTrialId);
            }

            // Atomically transition trial.json -> consumed.json to enforce strict one-use semantics.
            try {
                Files.move(recordPath, consumedPath, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException ex) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.TRIAL_ALREADY_CONSUMED,
                        "Unable to claim one-use trial " + validTrialId + ": " + ex.getMessage(), ex);
            }

            if (!doc.modApiRange().contains(hostModApiVersion)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.API_INCOMPATIBLE,
                        "Trial package " + doc.modId() + "@" + doc.version()
                                + " is incompatible with host Mod API " + hostModApiVersion);
            }
            Set<String> revoked = loadRevocationMap(root).keySet();
            List<VerifiedArtifact> ordered = new ArrayList<>(doc.orderedArtifacts().size());
            for (StoreStateCodec.TrialArtifactRecord art : doc.orderedArtifacts()) {
                if (isRevoked(art.sha256(), revoked)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.DIGEST_REVOKED,
                            "Trial artifact digest is revoked: " + art.modId() + "@" + art.version());
                }
                Path blobPath = fs.trialBlobPath(validTrialId, art.sha256());
                fs.verifyExistingBlob(root, blobPath, art.sha256(), art.sizeBytes());
                ordered.add(new VerifiedArtifact(
                        art.modId(),
                        art.version(),
                        art.fileName(),
                        art.sha256(),
                        art.sizeBytes(),
                        art.isolationMode(),
                        blobPath));
            }
            VerifiedArtifact primary = ordered.get(ordered.size() - 1);
            List<VerifiedArtifact> deps = ordered.size() > 1
                    ? ordered.subList(0, ordered.size() - 1)
                    : List.of();
            VerifiedPackageSnapshot snapshot = new VerifiedPackageSnapshot(
                    doc.modId(), doc.version(), doc.modApiRange(), primary, deps, ordered);
            return new VerifiedTrialSnapshot(validTrialId, snapshot, now, trialDir);
        });
    }

    /** Deletes a staged or consumed trial directory without touching the active profile. */
    public boolean discardTrial(String trialId) throws PackageIntegrityException {
        String validTrialId;
        try {
            validTrialId = MarketplaceSyntax.requireTrialId(trialId);
        } catch (IllegalArgumentException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                    "Invalid trialId: " + trialId, ex);
        }
        return fs.withExistingStoreLock(root -> {
            if (!root.isPresent()) {
                return false;
            }
            Path trialDir = fs.trialDir(validTrialId);
            if (Files.notExists(trialDir, LinkOption.NOFOLLOW_LINKS)) {
                return false;
            }
            fs.deleteDirectoryTree(root.get(), trialDir);
            return true;
        });
    }

    /** Removes all expired trial directories and returns how many were removed. */
    public int cleanupExpiredTrials() throws PackageIntegrityException {
        return fs.withExistingStoreLock(maybeRoot -> {
            if (!maybeRoot.isPresent()) {
                return 0;
            }
            SafeStoreFs.RootIdentity root = maybeRoot.get();
            Path trialsDir = fs.trialsDir();
            if (Files.notExists(trialsDir, LinkOption.NOFOLLOW_LINKS)) {
                return 0;
            }
            fs.verifyNoSymlinkChain(root, trialsDir);
            Instant now = clock.instant();
            int removed = 0;
            List<Path> children;
            try (var stream = Files.list(trialsDir)) {
                children = stream.collect(Collectors.toList());
            } catch (IOException ex) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                        "Unable to list trials directory: " + ex.getMessage(), ex);
            }
            for (Path child : children) {
                if (Files.isSymbolicLink(child) || !Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                String name = child.getFileName().toString();
                try {
                    MarketplaceSyntax.requireTrialId(name);
                } catch (IllegalArgumentException ignored) {
                    continue;
                }
                Path metaPath = Files.exists(fs.trialRecordPath(name), LinkOption.NOFOLLOW_LINKS)
                        ? fs.trialRecordPath(name)
                        : fs.trialConsumedPath(name);
                Optional<byte[]> bytes = fs.readBoundedStateFile(root, metaPath);
                if (!bytes.isPresent()) {
                    continue;
                }
                StoreStateCodec.TrialRecordDocument doc = StoreStateCodec.decodeTrial(bytes.get());
                if (now.isAfter(doc.expiresAt())) {
                    fs.deleteDirectoryTree(root, child);
                    removed++;
                }
            }
            return removed;
        });
    }

    /**
     * Deletes content-addressed blobs under {@code blobs/} that are referenced by neither the
     * active profile nor any retained rollback history snapshot.
     */
    public int garbageCollectUnreferencedBlobs() throws PackageIntegrityException {
        return fs.withExistingStoreLock(maybeRoot -> {
            if (!maybeRoot.isPresent()) {
                return 0;
            }
            SafeStoreFs.RootIdentity root = maybeRoot.get();
            Path blobsDir = fs.blobsDir();
            if (Files.notExists(blobsDir, LinkOption.NOFOLLOW_LINKS)) {
                return 0;
            }
            fs.verifyNoSymlinkChain(root, blobsDir);
            StoreStateCodec.ProfileDocument profile = loadProfile(root);
            Set<String> referenced = new HashSet<>();
            for (StoreStateCodec.StoredPackage pkg : profile.packages()) {
                referenced.add(pkg.artifact().sha256());
            }
            for (StoreStateCodec.HistorySnapshot snap : profile.history()) {
                for (StoreStateCodec.StoredPackage pkg : snap.packages()) {
                    referenced.add(pkg.artifact().sha256());
                }
            }
            int deleted = 0;
            List<Path> prefixDirs;
            try (var stream = Files.list(blobsDir)) {
                prefixDirs = stream.collect(Collectors.toList());
            } catch (IOException ex) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                        "Unable to list blobs directory: " + ex.getMessage(), ex);
            }
            for (Path prefixDir : prefixDirs) {
                if (Files.isSymbolicLink(prefixDir) || !Files.isDirectory(prefixDir, LinkOption.NOFOLLOW_LINKS)) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                            "Unexpected non-directory or symlink inside blobs/: " + prefixDir);
                }
                List<Path> files;
                try (var stream = Files.list(prefixDir)) {
                    files = stream.collect(Collectors.toList());
                } catch (IOException ex) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                            "Unable to list blob bucket: " + ex.getMessage(), ex);
                }
                for (Path file : files) {
                    if (Files.isSymbolicLink(file) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.UNSAFE_PATH,
                                "Unexpected non-regular or symlink entry inside blobs/: " + file);
                    }
                    String fileName = file.getFileName().toString();
                    if (fileName.endsWith(".jar") && fileName.length() == 68) {
                        String digest = fileName.substring(0, 64);
                        if (!referenced.contains(digest)) {
                            try {
                                Files.deleteIfExists(file);
                                deleted++;
                            } catch (IOException ex) {
                                throw new PackageIntegrityException(
                                        PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                                        "Failed to delete unreferenced blob " + fileName + ": " + ex.getMessage(), ex);
                            }
                        }
                    }
                }
            }
            root.verify();
            return deleted;
        });
    }

    private void stageAndPublishBlobs(
            SafeStoreFs.RootIdentity root,
            List<CatalogRelease> closure,
            ArtifactStreamSource artifactSource) throws PackageIntegrityException {
        SafeStoreFs.StagingSession staging = fs.openStaging(root);
        try {
            for (CatalogRelease release : closure) {
                Path targetBlob = fs.blobPathForDigest(release.artifact().sha256());
                if (Files.exists(targetBlob, LinkOption.NOFOLLOW_LINKS)) {
                    fs.verifyExistingBlob(root, targetBlob,
                            release.artifact().sha256(), release.artifact().sizeBytes());
                    continue;
                }
                try (InputStream stream = artifactSource.openStream(release)) {
                    if (stream == null) {
                        throw new PackageIntegrityException(
                                PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                                "ArtifactStreamSource returned null stream for "
                                        + release.modId() + "@" + release.version());
                    }
                    fs.ingestBoundedArtifactStream(
                            root,
                            staging,
                            stream,
                            release.artifact().sha256(),
                            release.artifact().sizeBytes(),
                            trustPolicy.maxArtifactBytes(),
                            targetBlob);
                } catch (IOException ex) {
                    throw new PackageIntegrityException(
                            PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                            "Failed reading stream for " + release.modId() + "@" + release.version()
                                    + ": " + ex.getMessage(), ex);
                }
            }
        } finally {
            staging.closeQuietly(root);
        }
    }

    private VerifiedPackageSnapshot buildVerifiedSnapshot(
            SafeStoreFs.RootIdentity root,
            Map<String, StoreStateCodec.StoredPackage> byId,
            String modId,
            Set<String> revokedDigests) throws PackageIntegrityException {
        StoreStateCodec.StoredPackage target = byId.get(modId);
        if (target == null) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                    "Package is not installed: " + modId);
        }
        List<StoreStateCodec.StoredPackage> closure = resolveStoredClosure(target, byId);
        List<VerifiedArtifact> ordered = new ArrayList<>(closure.size());
        for (StoreStateCodec.StoredPackage pkg : closure) {
            if (isRevoked(pkg.artifact().sha256(), revokedDigests)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.DIGEST_REVOKED,
                        "Artifact digest is revoked for " + pkg.modId() + "@" + pkg.version());
            }
            if (!pkg.modApiRange().contains(hostModApiVersion)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.API_INCOMPATIBLE,
                        "Package " + pkg.modId() + "@" + pkg.version()
                                + " requires Mod API " + pkg.modApiRange()
                                + " but host is " + hostModApiVersion);
            }
            Path blobPath = fs.blobPathForDigest(pkg.artifact().sha256());
            fs.verifyExistingBlob(root, blobPath, pkg.artifact().sha256(), pkg.artifact().sizeBytes());
            ordered.add(new VerifiedArtifact(
                    pkg.modId(),
                    pkg.version(),
                    pkg.artifact().fileName(),
                    pkg.artifact().sha256(),
                    pkg.artifact().sizeBytes(),
                    pkg.artifact().isolationMode(),
                    blobPath));
        }
        VerifiedArtifact primary = ordered.get(ordered.size() - 1);
        List<VerifiedArtifact> deps = ordered.size() > 1
                ? ordered.subList(0, ordered.size() - 1)
                : List.of();
        return new VerifiedPackageSnapshot(
                target.modId(), target.version(), target.modApiRange(), primary, deps, ordered);
    }

    private List<InstalledPackageStatus> evaluateInstalledStatuses(
            SafeStoreFs.RootIdentity root,
            StoreStateCodec.ProfileDocument profile) throws PackageIntegrityException {
        Map<String, StoreStateCodec.StoredPackage> byId = indexPackages(profile.packages());
        Set<String> revoked = loadRevocationMap(root).keySet();
        List<InstalledPackageStatus> statuses = new ArrayList<>(profile.packages().size());
        for (StoreStateCodec.StoredPackage pkg : profile.packages()) {
            PackageHealthStatus health = PackageHealthStatus.VERIFIED;
            Optional<String> diagnostic = Optional.empty();
            try {
                buildVerifiedSnapshot(root, byId, pkg.modId(), revoked);
            } catch (PackageIntegrityException ex) {
                health = mapErrorToHealth(ex.errorCode());
                diagnostic = Optional.of(ex.getMessage());
            }
            statuses.add(new InstalledPackageStatus(
                    pkg.modId(),
                    pkg.version(),
                    pkg.modApiRange(),
                    pkg.artifact(),
                    pkg.dependencies(),
                    pkg.enabled(),
                    pkg.explicitlyInstalled(),
                    pkg.installedAt(),
                    health,
                    diagnostic));
        }
        return List.copyOf(statuses);
    }

    private ProfileSnapshot toProfileSnapshot(
            SafeStoreFs.RootIdentity root,
            StoreStateCodec.ProfileDocument profile) throws PackageIntegrityException {
        return new ProfileSnapshot(
                profile.generation(),
                profile.updatedAt(),
                evaluateInstalledStatuses(root, profile));
    }

    private StoreStateCodec.ProfileDocument buildNextProfile(
            StoreStateCodec.ProfileDocument current,
            List<StoreStateCodec.StoredPackage> nextPackages,
            Instant now,
            String transitionReason) {
        List<StoreStateCodec.HistorySnapshot> nextHistory = new ArrayList<>(current.history());
        nextHistory.add(new StoreStateCodec.HistorySnapshot(
                current.generation(),
                now,
                transitionReason,
                current.packages()));
        while (nextHistory.size() > maxRollbackHistory) {
            nextHistory.remove(0);
        }
        return new StoreStateCodec.ProfileDocument(
                StoreStateCodec.FORMAT_VERSION,
                current.generation() + 1L,
                now,
                nextPackages,
                nextHistory);
    }

    private void requireCatalogUnexpired(VerifiedCatalog catalog, Instant now) throws PackageIntegrityException {
        if (now.isAfter(catalog.document().expiresAt())) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.CATALOG_EXPIRED,
                    "Verified catalog " + catalog.document().catalogId()
                            + " v" + catalog.document().catalogVersion()
                            + " expired at " + catalog.document().expiresAt());
        }
    }

    private void validateClosureEligibility(List<CatalogRelease> closure, Set<String> allRevocations)
            throws PackageIntegrityException {
        for (CatalogRelease release : closure) {
            if (!release.modApiRange().contains(hostModApiVersion)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.API_INCOMPATIBLE,
                        "Release " + release.modId() + "@" + release.version()
                                + " requires Mod API " + release.modApiRange()
                                + " but host is " + hostModApiVersion);
            }
            if (isRevoked(release.artifact().sha256(), allRevocations)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.DIGEST_REVOKED,
                        "Release " + release.modId() + "@" + release.version()
                                + " has a revoked artifact digest: " + release.artifact().sha256());
            }
        }
    }

    private Set<String> combinedRevocations(SafeStoreFs.RootIdentity root, VerifiedCatalog catalog)
            throws PackageIntegrityException {
        Set<String> all = new HashSet<>(loadRevocationMap(root).keySet());
        all.addAll(catalog.document().revokedDigestSet());
        return all;
    }

    private StoreStateCodec.ProfileDocument loadProfile(SafeStoreFs.RootIdentity root)
            throws PackageIntegrityException {
        Optional<byte[]> bytes = fs.readBoundedStateFile(root, fs.profilePath());
        if (!bytes.isPresent()) {
            return StoreStateCodec.ProfileDocument.empty(clock.instant());
        }
        return StoreStateCodec.decodeProfile(bytes.get());
    }

    private Map<String, CatalogWatermark> loadWatermarkMap(SafeStoreFs.RootIdentity root)
            throws PackageIntegrityException {
        Optional<byte[]> bytes = fs.readBoundedStateFile(root, fs.watermarksPath());
        Map<String, CatalogWatermark> map = new LinkedHashMap<>();
        if (bytes.isPresent()) {
            for (CatalogWatermark wm : StoreStateCodec.decodeWatermarks(bytes.get())) {
                map.put(wm.catalogId(), wm);
            }
        }
        return map;
    }

    private Map<String, RevokedDigest> loadRevocationMap(SafeStoreFs.RootIdentity root)
            throws PackageIntegrityException {
        Optional<byte[]> bytes = fs.readBoundedStateFile(root, fs.revocationsPath());
        Map<String, RevokedDigest> map = new LinkedHashMap<>();
        if (bytes.isPresent()) {
            for (RevokedDigest rev : StoreStateCodec.decodeRevocations(bytes.get())) {
                map.put(rev.sha256(), rev);
            }
        }
        return map;
    }

    private static Map<String, StoreStateCodec.StoredPackage> indexPackages(
            List<StoreStateCodec.StoredPackage> packages) {
        Map<String, StoreStateCodec.StoredPackage> map = new LinkedHashMap<>();
        for (StoreStateCodec.StoredPackage pkg : packages) {
            map.put(pkg.modId(), pkg);
        }
        return map;
    }

    private static boolean matchesRelease(StoreStateCodec.StoredPackage stored, CatalogRelease release) {
        return stored.modId().equals(release.modId())
                && stored.version().equals(release.version())
                && stored.artifact().isolationMode() == release.artifact().isolationMode()
                && stored.artifact().sizeBytes() == release.artifact().sizeBytes()
                && MarketplaceSyntax.sha256Equals(stored.artifact().sha256(), release.artifact().sha256());
    }

    private static StoreStateCodec.StoredPackage toStoredPackage(
            CatalogRelease release,
            boolean enabled,
            boolean explicitlyInstalled,
            Instant installedAt) {
        return new StoreStateCodec.StoredPackage(
                release.modId(),
                release.version(),
                release.modApiRange(),
                release.artifact(),
                release.dependencies(),
                enabled,
                explicitlyInstalled,
                installedAt);
    }

    private static Map<String, StoreStateCodec.StoredPackage> pruneUnreferencedImplicit(
            Map<String, StoreStateCodec.StoredPackage> packages) {
        Set<String> reachable = new HashSet<>();
        for (StoreStateCodec.StoredPackage pkg : packages.values()) {
            if (pkg.explicitlyInstalled()) {
                markReachable(pkg.modId(), packages, reachable);
            }
        }
        Map<String, StoreStateCodec.StoredPackage> kept = new LinkedHashMap<>();
        for (StoreStateCodec.StoredPackage pkg : packages.values()) {
            if (reachable.contains(pkg.modId())) {
                kept.put(pkg.modId(), pkg);
            }
        }
        return kept;
    }

    private static void markReachable(
            String modId,
            Map<String, StoreStateCodec.StoredPackage> packages,
            Set<String> reachable) {
        if (!reachable.add(modId)) {
            return;
        }
        StoreStateCodec.StoredPackage pkg = packages.get(modId);
        if (pkg == null) {
            return;
        }
        for (PinnedDependency dep : pkg.dependencies()) {
            markReachable(dep.modId(), packages, reachable);
        }
    }

    private static void validateStoredProfileGraph(Map<String, StoreStateCodec.StoredPackage> byId)
            throws PackageIntegrityException {
        for (StoreStateCodec.StoredPackage pkg : byId.values()) {
            resolveStoredClosure(pkg, byId);
        }
    }

    private static List<StoreStateCodec.StoredPackage> resolveStoredClosure(
            StoreStateCodec.StoredPackage root,
            Map<String, StoreStateCodec.StoredPackage> byId) throws PackageIntegrityException {
        List<StoreStateCodec.StoredPackage> ordered = new ArrayList<>();
        Set<String> visiting = new HashSet<>();
        Set<String> visited = new HashSet<>();
        dfsStored(root, byId, visiting, visited, ordered, 0);
        return List.copyOf(ordered);
    }

    private static void dfsStored(
            StoreStateCodec.StoredPackage current,
            Map<String, StoreStateCodec.StoredPackage> byId,
            Set<String> visiting,
            Set<String> visited,
            List<StoreStateCodec.StoredPackage> ordered,
            int depth) throws PackageIntegrityException {
        if (depth > 32) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                    "Installed dependency graph exceeds max depth at " + current.modId());
        }
        if (visited.contains(current.modId())) {
            return;
        }
        if (!visiting.add(current.modId())) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                    "Cyclic dependency detected in installed profile at " + current.modId());
        }
        for (PinnedDependency dep : current.dependencies()) {
            StoreStateCodec.StoredPackage target = byId.get(dep.modId());
            if (target == null) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                        "Installed package " + current.modId() + "@" + current.version()
                                + " is missing pinned dependency " + dep.modId() + "@" + dep.version());
            }
            if (!target.version().equals(dep.version())
                    || target.artifact().sizeBytes() != dep.sizeBytes()
                    || !MarketplaceSyntax.sha256Equals(target.artifact().sha256(), dep.sha256())) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                        "Installed dependency mismatch for " + current.modId() + " -> " + dep.modId());
            }
            dfsStored(target, byId, visiting, visited, ordered, depth + 1);
        }
        visiting.remove(current.modId());
        visited.add(current.modId());
        ordered.add(current);
    }

    private static boolean isRevoked(String sha256, Set<String> revokedDigests) {
        for (String revoked : revokedDigests) {
            if (MarketplaceSyntax.sha256Equals(revoked, sha256)) {
                return true;
            }
        }
        return false;
    }

    private static PackageHealthStatus mapErrorToHealth(PackageIntegrityException.ErrorCode code) {
        return switch (code) {
            case DIGEST_REVOKED -> PackageHealthStatus.REVOKED;
            case ARTIFACT_HASH_MISMATCH, ARTIFACT_SIZE_MISMATCH, UNSAFE_PATH -> PackageHealthStatus.TAMPERED;
            case PACKAGE_NOT_FOUND -> PackageHealthStatus.MISSING_ARTIFACT;
            case API_INCOMPATIBLE -> PackageHealthStatus.API_INCOMPATIBLE;
            default -> PackageHealthStatus.DEPENDENCY_BROKEN;
        };
    }

    public static final class Builder {
        private final Path storeRoot;
        private final CatalogTrustPolicy trustPolicy;
        private final SemanticVersion hostModApiVersion;
        private Path legacyModsRoot;
        private Clock clock = Clock.systemUTC();
        private int maxRollbackHistory = DEFAULT_MAX_ROLLBACK_HISTORY;
        private Duration defaultTrialTtl = DEFAULT_TRIAL_TTL;
        private SafeStoreFs.StoreIoHooks ioHooks = SafeStoreFs.StoreIoHooks.NOOP;

        private Builder(Path storeRoot, CatalogTrustPolicy trustPolicy, SemanticVersion hostModApiVersion) {
            this.storeRoot = Objects.requireNonNull(storeRoot, "storeRoot");
            this.trustPolicy = Objects.requireNonNull(trustPolicy, "trustPolicy");
            this.hostModApiVersion = Objects.requireNonNull(hostModApiVersion, "hostModApiVersion");
        }

        public Builder legacyModsRoot(Path legacyModsRoot) {
            this.legacyModsRoot = Objects.requireNonNull(legacyModsRoot, "legacyModsRoot");
            return this;
        }

        public Builder clock(Clock clock) {
            this.clock = Objects.requireNonNull(clock, "clock");
            return this;
        }

        public Builder maxRollbackHistory(int maxRollbackHistory) {
            this.maxRollbackHistory = maxRollbackHistory;
            return this;
        }

        public Builder defaultTrialTtl(Duration defaultTrialTtl) {
            this.defaultTrialTtl = Objects.requireNonNull(defaultTrialTtl, "defaultTrialTtl");
            return this;
        }

        Builder ioHooks(SafeStoreFs.StoreIoHooks ioHooks) {
            this.ioHooks = Objects.requireNonNull(ioHooks, "ioHooks");
            return this;
        }

        public IsolatedPackageManager build() throws PackageIntegrityException {
            return new IsolatedPackageManager(this);
        }
    }
}
