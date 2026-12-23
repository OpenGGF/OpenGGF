package com.openggf.isolation.catalog;

import com.openggf.game.ModKeySyntax;
import com.openggf.isolation.SessionPlan;
import com.openggf.mods.ModApiVersion;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.marketplace.ArtifactStreamSource;
import com.openggf.mods.marketplace.CatalogPackage;
import com.openggf.mods.marketplace.CatalogRelease;
import com.openggf.mods.marketplace.CatalogTrustPolicy;
import com.openggf.mods.marketplace.Ed25519SignatureProvider;
import com.openggf.mods.marketplace.InstalledPackageStatus;
import com.openggf.mods.marketplace.IsolationMode;
import com.openggf.mods.marketplace.IsolatedPackageManager;
import com.openggf.mods.marketplace.PackageHealthStatus;
import com.openggf.mods.marketplace.PackageIntegrityException;
import com.openggf.mods.marketplace.PinnedDependency;
import com.openggf.mods.marketplace.SignedCatalogEnvelope;
import com.openggf.mods.marketplace.StagedTrial;
import com.openggf.mods.marketplace.TrustedCatalogKey;
import com.openggf.mods.marketplace.VerifiedArtifact;
import com.openggf.mods.marketplace.VerifiedCatalog;
import com.openggf.mods.marketplace.VerifiedTrialSnapshot;
import com.openggf.platform.HexBytes;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Trusted signed catalog bridge over {@link IsolatedPackageManager}.
 *
 * <p>No network I/O occurs during {@link #open(Path, Path)} or {@link #list()}; remote metadata
 * fetches happen only when the caller invokes {@link #refresh()}, and artifact downloads happen
 * only for exact SHA-256 and byte-length pins during {@link #installOrUpdate(String)} or
 * {@link #prepare(String, boolean)} with {@code trial = true}.
 */
public final class SessionCatalog implements AutoCloseable {
    public record Item(String id, String name, String version, boolean installed, boolean update, boolean revoked,
                       boolean unavailable) {
        public Item(String id, String name, String version, boolean installed, boolean update, boolean revoked) {
            this(id, name, version, installed, update, revoked, revoked);
        }
        public Item {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(version, "version");
        }
    }

    /** Metadata for the exact eligible release and its pinned dependencies, without fetching any files. */
    public record Offer(String summary, String version, long bytes, boolean includesCode, boolean installable) { }
    public record Listing(Item item, Offer offer, List<String> orderedDigests) {
        public Listing { orderedDigests = List.copyOf(orderedDigests); }
    }

    private static Offer offer(CatalogPackage pack, ReleaseSelection selection, boolean installable) {
        if (selection.eligibleRelease == null) return null;
        long bytes = 0;
        boolean code = false;
        for (CatalogRelease release : selection.eligibleClosure) {
            bytes += release.artifact().sizeBytes();
            code |= release.artifact().isolationMode() == IsolationMode.ISOLATED_CODE;
        }
        return new Offer(pack.summary(), selection.eligibleRelease.version().toString(), bytes, code, installable);
    }

    private static final String STORE_DIR_NAME = "isolated-packages";
    private static final int MAX_SESSION_ARTIFACTS = 32;
    private static final long MAX_SESSION_ARTIFACT_BYTES = CatalogDistributionConfig.MAX_SESSION_ARTIFACT_BYTES;
    private static final long MAX_SESSION_TOTAL_BYTES = 192L << 20;
    private static final int VERIFY_BUFFER_BYTES = 8192;

    private final CatalogDistributionConfig config;
    private final TrustedHttpsClient transport;
    private final IsolatedPackageManager manager;
    private final SignedCatalogCache cache;
    private final SemanticVersion hostModApiVersion;
    private final Clock clock;

    private VerifiedCatalog cachedCatalog;
    private ActiveTrial activeTrial;

    private SessionCatalog(
            CatalogDistributionConfig config,
            TrustedHttpsClient transport,
            IsolatedPackageManager manager,
            SignedCatalogCache cache,
            SemanticVersion hostModApiVersion,
            Clock clock) {
        this.config = config;
        this.transport = transport;
        this.manager = manager;
        this.cache = cache;
        this.hostModApiVersion = hostModApiVersion;
        this.clock = clock;
    }

    /**
     * Opens the local isolated package store and loads optional distribution catalog configuration
     * from {@code META-INF/openggf/isolated-catalog.properties}. Never performs network I/O.
     */
    public static SessionCatalog open(Path appFiles, Path modsDirectory) throws IOException {
        return open(appFiles, modsDirectory, Ed25519SignatureProvider.jdkDefault());
    }

    public static SessionCatalog open(Path appFiles, Path modsDirectory,
                                      Ed25519SignatureProvider signatures) throws IOException {
        Optional<CatalogDistributionConfig> config = CatalogDistributionConfig.loadFromClasspath(
                SessionCatalog.class.getClassLoader(), Objects.requireNonNull(signatures));
        return openInternal(
                appFiles,
                modsDirectory,
                config.orElse(null),
                null,
                ModApiVersion.CURRENT,
                Clock.systemUTC(),
                System::nanoTime);
    }

    static SessionCatalog openForTesting(
            Path appFiles,
            Path modsDirectory,
            CatalogDistributionConfig config,
            TrustedHttpsClient.HopClient hopClient,
            SemanticVersion hostModApiVersion,
            Clock clock,
            LongSupplier nanoClock) throws IOException {
        return openInternal(appFiles, modsDirectory, config, hopClient, hostModApiVersion, clock, nanoClock);
    }

    private static SessionCatalog openInternal(
            Path appFiles,
            Path modsDirectory,
            CatalogDistributionConfig config,
            TrustedHttpsClient.HopClient hopClient,
            SemanticVersion hostModApiVersion,
            Clock clock,
            LongSupplier nanoClock) throws IOException {
        Objects.requireNonNull(appFiles, "appFiles");
        Objects.requireNonNull(hostModApiVersion, "hostModApiVersion");
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(nanoClock, "nanoClock");

        Path storeRoot = appFiles.toAbsolutePath().normalize().resolve(STORE_DIR_NAME);
        CatalogTrustPolicy trustPolicy = config != null ? config.trustPolicy() : unconfiguredInertPolicy();
        IsolatedPackageManager.Builder builder = IsolatedPackageManager.builder(
                        storeRoot, trustPolicy, hostModApiVersion)
                .clock(clock);
        if (modsDirectory != null) {
            builder.legacyModsRoot(modsDirectory.toAbsolutePath().normalize());
        }

        IsolatedPackageManager manager;
        try {
            manager = builder.build();
            manager.cleanupExpiredTrials();
        } catch (PackageIntegrityException ex) {
            throw asIoException("Unable to open isolated package store", ex);
        }

        TrustedHttpsClient transport = config == null
                ? null
                : (hopClient == null
                        ? new TrustedHttpsClient(config)
                        : new TrustedHttpsClient(config, hopClient, nanoClock));
        SignedCatalogCache cache = new SignedCatalogCache(manager.storeRoot());
        SessionCatalog catalog = new SessionCatalog(config, transport, manager, cache, hostModApiVersion, clock);
        if (config != null) {
            catalog.loadCachedCatalogIfValid();
        }
        return catalog;
    }

    public boolean configured() {
        return config != null;
    }

    public List<Item> list() throws IOException {
        return listings().stream().map(Listing::item).toList();
    }

    public synchronized List<Listing> listings() throws IOException {
        List<InstalledPackageStatus> installedList;
        Set<String> persistedRevocations;
        try {
            installedList = manager.listInstalledPackages();
            persistedRevocations = manager.revokedDigests();
        } catch (PackageIntegrityException ex) {
            throw asIoException("Unable to inspect installed packages", ex);
        }

        Map<String, InstalledPackageStatus> installedById = new LinkedHashMap<>();
        for (InstalledPackageStatus status : installedList) {
            installedById.put(status.modId(), status);
        }

        VerifiedCatalog remote = activeRemoteCatalog();
        Set<String> allRevocations = new HashSet<>(persistedRevocations);
        Map<String, CatalogPackage> remoteById = new LinkedHashMap<>();
        if (remote != null) {
            allRevocations.addAll(remote.document().revokedDigestSet());
            for (CatalogPackage pkg : remote.document().packages()) {
                remoteById.put(pkg.modId(), pkg);
            }
        }

        List<Listing> items = new ArrayList<>();
        Set<String> emitted = new HashSet<>();

        for (InstalledPackageStatus status : installedList) {
            String id = status.modId();
            emitted.add(id);
            CatalogPackage remotePkg = remoteById.get(id);
            String name = remotePkg != null ? remotePkg.displayName() : id;
            boolean revoked = status.healthStatus() == PackageHealthStatus.REVOKED
                    || isRevoked(status.artifact().sha256(), allRevocations);
            boolean update = false;
            Offer available = null;
            if (remote != null && remotePkg != null) {
                ReleaseSelection selection = selectLatestRelease(remote, remotePkg, allRevocations);
                if (selection.eligibleRelease != null
                        && canApplyUpdate(status, selection.eligibleRelease, selection.eligibleClosure, installedById)) {
                    update = true;
                }
                if (update || selection.eligibleRelease != null && matchesRelease(status, selection.eligibleRelease))
                    available = offer(remotePkg, selection, update);
            }
            items.add(new Listing(new Item(id, name, status.version().toString(), true, update, revoked,
                    revoked || status.healthStatus() != PackageHealthStatus.VERIFIED), available, status.orderedDigests()));
        }

        if (remote != null) {
            for (CatalogPackage remotePkg : remote.document().packages()) {
                if (emitted.contains(remotePkg.modId())) {
                    continue;
                }
                ReleaseSelection selection = selectLatestRelease(remote, remotePkg, allRevocations);
                if (selection.eligibleRelease != null) {
                    items.add(new Listing(new Item(
                            remotePkg.modId(),
                            remotePkg.displayName(),
                            selection.eligibleRelease.version().toString(),
                            false,
                            false,
                            false), offer(remotePkg, selection, dependenciesFit(selection.eligibleClosure, installedById)),
                            selection.eligibleClosure.stream().map(release -> release.artifact().sha256()).toList()));
                } else if (selection.latestCompatibleRevoked != null) {
                    items.add(new Listing(new Item(
                            remotePkg.modId(),
                            remotePkg.displayName(),
                            selection.latestCompatibleRevoked.version().toString(),
                            false,
                            false,
                            true), null, List.of()));
                }
            }
        }

        items.sort(Comparator.comparing(row -> row.item().id()));
        return Collections.unmodifiableList(items);
    }

    public synchronized void refresh() throws IOException {
        if (config == null || transport == null) {
            throw new IOException("Isolated catalog source is not configured");
        }
        int maxEnvelopeBytes = SignedCatalogEnvelope.maxEnvelopeBytesForPayloadLimit(config.maxCatalogBytes());
        byte[] envelopeBytes = transport.fetchBytes(
                config.catalogUrl(), maxEnvelopeBytes, config.catalogTotalTimeout());
        VerifiedCatalog verified;
        try {
            verified = manager.verifyAndRecordCatalog(envelopeBytes);
        } catch (PackageIntegrityException ex) {
            throw asIoException("Catalog verification failed", ex);
        }
        cache.writeAtomically(envelopeBytes);
        this.cachedCatalog = verified;
    }

    public synchronized void installOrUpdate(String id) throws IOException {
        installOrUpdate(id, null);
    }

    @FunctionalInterface public interface CompatibilityCheck {
        void verify(List<SessionPlan.Artifact> artifacts) throws IOException;
    }

    public synchronized void installOrUpdate(String id, CompatibilityCheck check) throws IOException {
        if (check == null) {
            commitInstall(id, pinnedArtifactSource());
            return;
        }
        // Keep the verified handles open so the store consumes exactly what the worker checked.
        try {
            var pins = prepare(id, true);
            check.verify(pins);
            commitInstall(id, release -> pins.stream()
                    .filter(pin -> pin.sha256().equals(release.artifact().sha256()))
                    .findFirst().orElseThrow(IOException::new).source().open());
        } finally {
            releaseTrial();
        }
    }

    private void commitInstall(String id, ArtifactStreamSource streamSource) throws IOException {
        String validId = requireExactModId(id);
        VerifiedCatalog remote = requireActiveRemoteCatalog();
        CatalogPackage pkg = findExactPackage(remote, validId);
        Set<String> allRevocations = combinedRevocations(remote);
        CatalogRelease target = requireEligibleRelease(remote, pkg, allRevocations);

        Map<String, InstalledPackageStatus> installedById = loadInstalledMap();
        InstalledPackageStatus existing = installedById.get(validId);

        try {
            if (existing == null) {
                manager.install(remote, validId, target.version(), streamSource);
                return;
            }
            int cmp = target.version().compareTo(existing.version());
            if (cmp > 0) {
                manager.update(remote, validId, target.version(), streamSource);
                return;
            }
            if (cmp == 0) {
                if (!existing.explicitlyInstalled()) {
                    manager.install(remote, validId, target.version(), streamSource);
                    return;
                }
                if (existing.healthStatus() == PackageHealthStatus.VERIFIED) {
                    return;
                }
                throw new IOException("Installed package " + validId + "@" + existing.version()
                        + " is not healthy (" + existing.healthStatus() + ")");
            }
            throw new IOException("Installed version " + existing.version() + " of " + validId
                    + " is newer than catalog release " + target.version());
        } catch (PackageIntegrityException ex) {
            throw asIoException("Failed to install or update " + validId, ex);
        }
    }

    public synchronized void uninstall(String id) throws IOException {
        String validId = requireExactModId(id);
        try {
            manager.uninstall(validId, true);
        } catch (PackageIntegrityException ex) {
            throw asIoException("Failed to uninstall " + validId, ex);
        }
    }

    public synchronized void rollback() throws IOException {
        try {
            manager.rollbackToPreviousGeneration();
        } catch (PackageIntegrityException ex) {
            throw asIoException("Rollback failed", ex);
        }
    }

    public synchronized boolean canRollback() throws IOException {
        try {
            return !manager.listRollbackHistory().isEmpty();
        } catch (PackageIntegrityException ex) {
            throw asIoException("Unable to inspect rollback history", ex);
        }
    }

    /** Keep the complete set the user reviewed pinned across concurrent installs or updates. */
    public synchronized List<SessionPlan.Artifact> prepare(Listing selection) throws IOException {
        Item item = selection.item();
        if (item.unavailable() || selection.orderedDigests().isEmpty()) throw new IOException("Unavailable package");
        var artifacts = prepare(item.id(), !item.installed());
        if (!selection.orderedDigests().equals(artifacts.stream().map(SessionPlan.Artifact::sha256).toList())) {
            if (!item.installed()) releaseTrial();
            throw new IOException("Selection changed since it was listed");
        }
        return artifacts;
    }

    public synchronized List<SessionPlan.Artifact> prepare(String id, boolean trial) throws IOException {
        String validId = requireExactModId(id);
        if (!trial) {
            return prepareInstalled(validId);
        }
        return prepareTrial(validId);
    }

    public synchronized void releaseTrial() {
        ActiveTrial current = this.activeTrial;
        this.activeTrial = null;
        if (current == null) {
            return;
        }
        current.release(manager);
    }

    @Override
    public void close() {
        releaseTrial();
    }

    /** Revocations apply to identical bytes from every source, including the file picker. */
    public synchronized void checkRevocations(Iterable<SessionPlan.Artifact> artifacts) throws IOException {
        try {
            Set<String> blocked = manager.revokedDigests();
            for (SessionPlan.Artifact artifact : artifacts) {
                if (blocked.contains(artifact.sha256())) throw new IOException("Package has been revoked");
            }
        } catch (PackageIntegrityException invalid) {
            throw asIoException("Cannot verify revocations", invalid);
        }
    }

    private List<SessionPlan.Artifact> prepareInstalled(String id) throws IOException {
        List<VerifiedArtifact> ordered;
        try {
            ordered = manager.readVerifiedPackage(id).orderedArtifacts();
        } catch (PackageIntegrityException ex) {
            throw asIoException("Unable to prepare installed package " + id, ex);
        }
        validateSessionArtifactBounds(ordered);

        List<SessionPlan.Artifact> planArtifacts = new ArrayList<>(ordered.size());
        Path storeRoot = manager.storeRoot();
        for (VerifiedArtifact artifact : ordered) {
            planArtifacts.add(new SessionPlan.Artifact(
                    artifact.sizeBytes(),
                    artifact.sha256(),
                    () -> openInstalledBlobStream(artifact, storeRoot), null, artifact.isolationMode() == IsolationMode.ISOLATED_CODE));
        }
        return Collections.unmodifiableList(planArtifacts);
    }

    private List<SessionPlan.Artifact> prepareTrial(String id) throws IOException {
        releaseTrial();
        VerifiedCatalog remote = requireActiveRemoteCatalog();
        CatalogPackage pkg = findExactPackage(remote, id);
        Set<String> allRevocations = combinedRevocations(remote);
        CatalogRelease target = requireEligibleRelease(remote, pkg, allRevocations);

        StagedTrial staged;
        try {
            staged = manager.stageTrial(remote, id, target.version(), pinnedArtifactSource());
        } catch (PackageIntegrityException ex) {
            throw asIoException("Unable to stage trial for " + id, ex);
        }

        List<FileChannel> openedChannels = new ArrayList<>();
        boolean activated = false;
        try {
            VerifiedTrialSnapshot consumed = manager.consumeTrial(staged.trialId());
            List<VerifiedArtifact> ordered = consumed.packageSnapshot().orderedArtifacts();
            validateSessionArtifactBounds(ordered);

            Path storeRoot = manager.storeRoot();
            for (VerifiedArtifact artifact : ordered) {
                openedChannels.add(openAndVerifyPinnedChannel(artifact, storeRoot));
            }
            ActiveTrial trialHandle = new ActiveTrial(staged.trialId(), openedChannels);
            List<SessionPlan.Artifact> planArtifacts = new ArrayList<>(ordered.size());
            for (int i = 0; i < ordered.size(); i++) {
                VerifiedArtifact artifact = ordered.get(i);
                int channelIndex = i;
                planArtifacts.add(new SessionPlan.Artifact(
                        artifact.sizeBytes(),
                        artifact.sha256(),
                        () -> trialHandle.openStream(channelIndex, artifact.sizeBytes()), null,
                        artifact.isolationMode() == IsolationMode.ISOLATED_CODE));
            }
            this.activeTrial = trialHandle;
            activated = true;
            return Collections.unmodifiableList(planArtifacts);
        } catch (PackageIntegrityException ex) {
            throw asIoException("Unable to consume trial for " + id, ex);
        } finally {
            if (!activated) {
                closeChannelsQuietly(openedChannels);
                discardTrialQuietly(manager, staged.trialId());
            }
        }
    }

    private InputStream openInstalledBlobStream(VerifiedArtifact artifact, Path storeRoot) throws IOException {
        try {
            if (isRevoked(artifact.sha256(), manager.revokedDigests())) {
                throw new IOException("Artifact digest is revoked: " + artifact.modId() + "@" + artifact.version());
            }
        } catch (PackageIntegrityException ex) {
            throw asIoException("Unable to verify revocations before reading artifact", ex);
        }
        FileChannel channel = openAndVerifyPinnedChannel(artifact, storeRoot);
        return new OwnedFileChannelInputStream(channel, artifact.sizeBytes());
    }

    private FileChannel openAndVerifyPinnedChannel(VerifiedArtifact artifact, Path storeRoot) throws IOException {
        Path normalizedRoot = storeRoot.toAbsolutePath().normalize();
        Path path = artifact.verifiedPath().toAbsolutePath().normalize();
        if (!path.startsWith(normalizedRoot)) {
            throw new IOException("Artifact path escapes isolated store root");
        }
        if (Files.isSymbolicLink(normalizedRoot)) {
            throw new IOException("Isolated store root must not be a symbolic link");
        }
        Path relative = normalizedRoot.relativize(path);
        Path current = normalizedRoot;
        for (Path segment : relative) {
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) {
                throw new IOException("Symbolic link rejected along artifact path");
            }
        }
        Path realRoot = normalizedRoot.toRealPath();
        Path realPath = path.toRealPath();
        if (!realPath.startsWith(realRoot)) {
            throw new IOException("Resolved artifact path escapes isolated store root");
        }
        BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attrs.isRegularFile() || attrs.isSymbolicLink()) {
            throw new IOException("Artifact path is not a regular file");
        }
        FileChannel channel = FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
        boolean ok = false;
        try {
            long size = channel.size();
            if (size != artifact.sizeBytes()) {
                throw new IOException("Artifact size mismatch: expected " + artifact.sizeBytes() + " got " + size);
            }
            MessageDigest sha = newSha256();
            ByteBuffer buffer = ByteBuffer.allocate(VERIFY_BUFFER_BYTES);
            long offset = 0L;
            while (offset < size) {
                buffer.clear();
                int toRead = (int) Math.min(buffer.capacity(), size - offset);
                buffer.limit(toRead);
                int read = channel.read(buffer, offset);
                if (read <= 0) {
                    throw new IOException("Artifact truncated during verification");
                }
                sha.update(buffer.array(), 0, read);
                offset += read;
            }
            String actualSha = HexBytes.format(sha.digest());
            if (!sha256Equals(artifact.sha256(), actualSha)) {
                throw new IOException("Artifact SHA-256 mismatch on disk for " + artifact.modId());
            }
            ok = true;
            return channel;
        } finally {
            if (!ok) {
                try {
                    channel.close();
                } catch (IOException ignored) {
                    // Best-effort cleanup on verification failure.
                }
            }
        }
    }

    private void loadCachedCatalogIfValid() throws IOException {
        int maxEnvelopeBytes = SignedCatalogEnvelope.maxEnvelopeBytesForPayloadLimit(config.maxCatalogBytes());
        Optional<byte[]> cachedBytes = cache.read(maxEnvelopeBytes);
        if (!cachedBytes.isPresent()) {
            return;
        }
        try {
            this.cachedCatalog = manager.verifyCatalogReadOnly(cachedBytes.get());
        } catch (PackageIntegrityException ignored) {
            // Expired, rolled-back, key-rotated, or corrupted remote cache is ignored so local play still works.
            this.cachedCatalog = null;
        }
    }

    private VerifiedCatalog activeRemoteCatalog() {
        VerifiedCatalog current = this.cachedCatalog;
        if (current == null || config == null) {
            return null;
        }
        Instant now = clock.instant();
        if (now.isAfter(current.document().expiresAt())) {
            this.cachedCatalog = null;
            return null;
        }
        return current;
    }

    private VerifiedCatalog requireActiveRemoteCatalog() throws IOException {
        if (config == null || transport == null) {
            throw new IOException("Isolated catalog source is not configured");
        }
        VerifiedCatalog current = activeRemoteCatalog();
        if (current == null) {
            throw new IOException("No valid cached catalog available; refresh first");
        }
        return current;
    }

    private ArtifactStreamSource pinnedArtifactSource() {
        return release -> {
            URI downloadUrl = config.resolveDownloadUri(release.artifact());
            long maxBytes = Math.min(config.maxArtifactBytes(), MAX_SESSION_ARTIFACT_BYTES);
            return transport.openBoundedStream(
                    downloadUrl,
                    release.artifact().sizeBytes(),
                    maxBytes,
                    config.artifactTotalTimeout());
        };
    }

    private Set<String> combinedRevocations(VerifiedCatalog remote) throws IOException {
        try {
            Set<String> all = new HashSet<>(manager.revokedDigests());
            all.addAll(remote.document().revokedDigestSet());
            return all;
        } catch (PackageIntegrityException ex) {
            throw asIoException("Unable to read persisted revocations", ex);
        }
    }

    private Map<String, InstalledPackageStatus> loadInstalledMap() throws IOException {
        try {
            List<InstalledPackageStatus> installed = manager.listInstalledPackages();
            Map<String, InstalledPackageStatus> map = new LinkedHashMap<>();
            for (InstalledPackageStatus status : installed) {
                map.put(status.modId(), status);
            }
            return map;
        } catch (PackageIntegrityException ex) {
            throw asIoException("Unable to inspect installed packages", ex);
        }
    }

    private CatalogPackage findExactPackage(VerifiedCatalog remote, String exactId) throws IOException {
        Optional<CatalogPackage> pkg = remote.document().findPackage(exactId);
        if (!pkg.isPresent()) {
            throw new IOException("Package not found in catalog: " + exactId);
        }
        return pkg.get();
    }

    private CatalogRelease requireEligibleRelease(
            VerifiedCatalog remote, CatalogPackage pkg, Set<String> allRevocations) throws IOException {
        ReleaseSelection selection = selectLatestRelease(remote, pkg, allRevocations);
        if (selection.eligibleRelease != null) {
            return selection.eligibleRelease;
        }
        if (selection.latestCompatibleRevoked != null) {
            throw new IOException("All compatible releases for " + pkg.modId() + " are revoked");
        }
        if (!selection.sawApiCompatibleRelease) {
            throw new IOException("No release of " + pkg.modId()
                    + " is compatible with host Mod API " + hostModApiVersion);
        }
        throw new IOException("No eligible release available for " + pkg.modId());
    }

    private ReleaseSelection selectLatestRelease(
            VerifiedCatalog remote, CatalogPackage pkg, Set<String> allRevocations) {
        List<CatalogRelease> releases = pkg.releases();
        boolean sawApiCompatible = false;
        CatalogRelease latestCompatibleRevoked = null;

        for (int i = releases.size() - 1; i >= 0; i--) {
            CatalogRelease release = releases.get(i);
            List<CatalogRelease> closure;
            try {
                closure = remote.resolveDependencyClosure(pkg.modId(), release.version());
            } catch (PackageIntegrityException ex) {
                continue;
            }
            boolean closureApiCompatible = true;
            boolean closureRevoked = false;
            boolean closureDownloadableAndBounded = closure.size() <= MAX_SESSION_ARTIFACTS;
            long totalBytes = 0L;

            for (CatalogRelease item : closure) {
                if (!item.modApiRange().contains(hostModApiVersion)) {
                    closureApiCompatible = false;
                }
                if (isRevoked(item.artifact().sha256(), allRevocations)) {
                    closureRevoked = true;
                }
                long size = item.artifact().sizeBytes();
                totalBytes += size;
                if (size > MAX_SESSION_ARTIFACT_BYTES
                        || (config != null && size > config.maxArtifactBytes())
                        || totalBytes > MAX_SESSION_TOTAL_BYTES) {
                    closureDownloadableAndBounded = false;
                }
                if (config != null && closureDownloadableAndBounded) {
                    try {
                        config.resolveDownloadUri(item.artifact());
                    } catch (IOException ex) {
                        closureDownloadableAndBounded = false;
                    }
                }
            }

            if (closureApiCompatible) {
                sawApiCompatible = true;
                if (closureRevoked) {
                    if (latestCompatibleRevoked == null) {
                        latestCompatibleRevoked = release;
                    }
                } else if (closureDownloadableAndBounded) {
                    return new ReleaseSelection(release, closure, null, true);
                }
            }
        }
        return new ReleaseSelection(null, null, latestCompatibleRevoked, sawApiCompatible);
    }

    private boolean canApplyUpdate(
            InstalledPackageStatus existing,
            CatalogRelease candidate,
            List<CatalogRelease> closure,
            Map<String, InstalledPackageStatus> installedById) {
        if (candidate.version().compareTo(existing.version()) <= 0) {
            return false;
        }
        for (InstalledPackageStatus other : installedById.values()) {
            if (other.modId().equals(existing.modId())) {
                continue;
            }
            for (PinnedDependency dep : other.dependencies()) {
                if (dep.modId().equals(existing.modId())) {
                    return false;
                }
            }
        }
        // Compute remaining packages after removing existing and pruning orphaned implicit dependencies.
        Map<String, InstalledPackageStatus> remaining = new HashMap<>(installedById);
        remaining.remove(existing.modId());
        Set<String> reachable = new HashSet<>();
        for (InstalledPackageStatus pkg : remaining.values()) {
            if (pkg.explicitlyInstalled()) {
                markReachable(pkg.modId(), remaining, reachable);
            }
        }
        remaining.keySet().retainAll(reachable);
        return dependenciesFit(closure, remaining);
    }

    private static boolean dependenciesFit(List<CatalogRelease> closure, Map<String, InstalledPackageStatus> remaining) {
        for (int i = 0; i < closure.size() - 1; i++) {
            CatalogRelease dep = closure.get(i);
            InstalledPackageStatus retained = remaining.get(dep.modId());
            if (retained != null && !matchesRelease(retained, dep)) {
                return false;
            }
        }
        return true;
    }

    private static void markReachable(
            String modId,
            Map<String, InstalledPackageStatus> packages,
            Set<String> reachable) {
        if (!reachable.add(modId)) {
            return;
        }
        InstalledPackageStatus pkg = packages.get(modId);
        if (pkg == null) {
            return;
        }
        for (PinnedDependency dep : pkg.dependencies()) {
            markReachable(dep.modId(), packages, reachable);
        }
    }

    private static boolean matchesRelease(InstalledPackageStatus status, CatalogRelease release) {
        return status.modId().equals(release.modId())
                && status.version().equals(release.version())
                && status.artifact().isolationMode() == release.artifact().isolationMode()
                && status.artifact().sizeBytes() == release.artifact().sizeBytes()
                && sha256Equals(status.artifact().sha256(), release.artifact().sha256());
    }

    private static void validateSessionArtifactBounds(List<VerifiedArtifact> ordered) throws IOException {
        if (ordered.isEmpty() || ordered.size() > MAX_SESSION_ARTIFACTS) {
            throw new IOException("Package selection exceeds session artifact count limit ("
                    + MAX_SESSION_ARTIFACTS + ")");
        }
        long total = 0L;
        for (VerifiedArtifact artifact : ordered) {
            if (artifact.sizeBytes() < 1L || artifact.sizeBytes() > MAX_SESSION_ARTIFACT_BYTES) {
                throw new IOException("Artifact " + artifact.modId() + " exceeds session package size limit");
            }
            total += artifact.sizeBytes();
            if (total > MAX_SESSION_TOTAL_BYTES) {
                throw new IOException("Total package selection exceeds session byte limit ("
                        + MAX_SESSION_TOTAL_BYTES + ")");
            }
        }
    }

    private static String requireExactModId(String id) throws IOException {
        Objects.requireNonNull(id, "id");
        try {
            return ModKeySyntax.requireManifestId(id);
        } catch (IllegalArgumentException ex) {
            throw new IOException("Invalid package id: " + id, ex);
        }
    }

    private static CatalogTrustPolicy unconfiguredInertPolicy() {
        // Non-secret inert placeholder with a verifier that always rejects; never verifies any catalog.
        return CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromRawEd25519("unconfigured-inert", new byte[TrustedCatalogKey.RAW_KEY_BYTES]))
                .signatureProvider((pub, msg, sig) -> false)
                .maxArtifactBytes(MAX_SESSION_ARTIFACT_BYTES)
                .build();
    }

    private static boolean isRevoked(String sha256, Set<String> revokedDigests) {
        for (String revoked : revokedDigests) {
            if (sha256Equals(revoked, sha256)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sha256Equals(String expectedHex, String actualHex) {
        if (expectedHex == null || actualHex == null
                || expectedHex.length() != 64 || actualHex.length() != 64) {
            return false;
        }
        return MessageDigest.isEqual(
                expectedHex.getBytes(StandardCharsets.US_ASCII),
                actualHex.getBytes(StandardCharsets.US_ASCII));
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static IOException asIoException(String prefix, PackageIntegrityException ex) {
        String detail = ex.getMessage();
        String message = detail == null || detail.isEmpty()
                ? prefix + " (" + ex.errorCode() + ")"
                : prefix + ": " + detail;
        return new IOException(message, ex);
    }

    private static void closeChannelsQuietly(List<FileChannel> channels) {
        for (FileChannel channel : channels) {
            try {
                channel.close();
            } catch (IOException ignored) {
                // Best-effort cleanup of file handle.
            }
        }
    }

    private static void discardTrialQuietly(IsolatedPackageManager manager, String trialId) {
        try {
            manager.discardTrial(trialId);
        } catch (PackageIntegrityException ignored) {
            // Best-effort cleanup of trial directory.
        }
    }

    private static final class ReleaseSelection {
        final CatalogRelease eligibleRelease;
        final List<CatalogRelease> eligibleClosure;
        final CatalogRelease latestCompatibleRevoked;
        final boolean sawApiCompatibleRelease;

        ReleaseSelection(
                CatalogRelease eligibleRelease,
                List<CatalogRelease> eligibleClosure,
                CatalogRelease latestCompatibleRevoked,
                boolean sawApiCompatibleRelease) {
            this.eligibleRelease = eligibleRelease;
            this.eligibleClosure = eligibleClosure;
            this.latestCompatibleRevoked = latestCompatibleRevoked;
            this.sawApiCompatibleRelease = sawApiCompatibleRelease;
        }
    }

    private static final class ActiveTrial {
        private final String trialId;
        private final List<FileChannel> channels;
        private volatile boolean released;

        ActiveTrial(String trialId, List<FileChannel> channels) {
            this.trialId = trialId;
            this.channels = List.copyOf(channels);
        }

        InputStream openStream(int channelIndex, long expectedSize) throws IOException {
            if (released) {
                throw new IOException("Trial has been released");
            }
            FileChannel channel = channels.get(channelIndex);
            if (!channel.isOpen()) {
                throw new IOException("Trial artifact handle is closed");
            }
            return new PinnedTrialChannelInputStream(this, channel, expectedSize);
        }

        void release(IsolatedPackageManager manager) {
            if (released) {
                return;
            }
            released = true;
            closeChannelsQuietly(channels);
            discardTrialQuietly(manager, trialId);
        }
    }

    private static final class PinnedTrialChannelInputStream extends InputStream {
        private final ActiveTrial owner;
        private final FileChannel channel;
        private final long size;
        private long position;
        private boolean closed;

        PinnedTrialChannelInputStream(ActiveTrial owner, FileChannel channel, long size) {
            this.owner = owner;
            this.channel = channel;
            this.size = size;
        }

        @Override
        public int read() throws IOException {
            byte[] single = new byte[1];
            int count = read(single, 0, 1);
            return count == -1 ? -1 : (single[0] & 0xFF);
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            Objects.requireNonNull(b, "b");
            if (off < 0 || len < 0 || len > b.length - off) {
                throw new IndexOutOfBoundsException();
            }
            if (closed || owner.released) {
                throw new IOException("Trial stream is closed");
            }
            if (len == 0) {
                return 0;
            }
            if (position >= size) {
                return -1;
            }
            int toRead = (int) Math.min(len, size - position);
            ByteBuffer buffer = ByteBuffer.wrap(b, off, toRead);
            int read = channel.read(buffer, position);
            if (read < 0) {
                throw new IOException("Trial artifact truncated while reading");
            }
            position += read;
            return read;
        }

        @Override
        public void close() {
            closed = true;
            // Shared trial channel stays open until SessionCatalog.releaseTrial().
        }
    }

    private static final class OwnedFileChannelInputStream extends InputStream {
        private final FileChannel channel;
        private final long size;
        private long position;
        private boolean closed;

        OwnedFileChannelInputStream(FileChannel channel, long size) {
            this.channel = channel;
            this.size = size;
        }

        @Override
        public int read() throws IOException {
            byte[] single = new byte[1];
            int count = read(single, 0, 1);
            return count == -1 ? -1 : (single[0] & 0xFF);
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            Objects.requireNonNull(b, "b");
            if (off < 0 || len < 0 || len > b.length - off) {
                throw new IndexOutOfBoundsException();
            }
            if (closed) {
                throw new IOException("Stream closed");
            }
            if (len == 0) {
                return 0;
            }
            if (position >= size) {
                return -1;
            }
            int toRead = (int) Math.min(len, size - position);
            ByteBuffer buffer = ByteBuffer.wrap(b, off, toRead);
            int read = channel.read(buffer, position);
            if (read < 0) {
                throw new IOException("Artifact truncated while reading");
            }
            position += read;
            return read;
        }

        @Override
        public void close() throws IOException {
            if (!closed) {
                closed = true;
                channel.close();
            }
        }
    }
}
