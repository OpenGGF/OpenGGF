package com.openggf.mods;

import com.openggf.platform.HexBytes;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.PackedModAssetRoot;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * First-party mods shipped with this engine build, trusted with per-mod enable defaults.
 *
 * <p>The trust anchor is the {@link BundledModManifest} on the engine's own classpath, written
 * by the build. Jar bytes come from resources embedded in the universal JVM jar, extracted to a
 * bounded cache under the save root and re-verified on every boot, or else from the
 * {@code bundled/} directory of the application install directory. A jar is offered to the
 * catalog only when its immutable snapshot matches the manifest's SHA-256, size, id and version;
 * it is then validated exactly like any other mod. Anything else becomes an error entry and is
 * never trusted. Manifest ids are reserved: a user-installed jar with the same id is reported
 * and ignored.
 *
 * <p>All work happens in {@link Locator#open}, which {@code ModSubsystem.normalBootLoader} only
 * calls on normal boots, so deterministic and certifying boots neither scan nor extract.
 * The source owns the retained snapshots for the process lifetime; closing is idempotent, and
 * the compiled-mod runtime (closed first at shutdown) may close the ones it loaded earlier.
 */
public final class BundledModSource implements AutoCloseable {
    /** Optional absolute override for the application install directory. */
    public static final String INSTALL_DIR_PROPERTY = "openggf.installDir";
    /** Directory beside the engine jar or native executable that carries bundled jars. */
    public static final String BUNDLED_DIRECTORY = "bundled";
    /** Cache directory, under the save root, for jars extracted from the universal jar. */
    public static final String CACHE_DIRECTORY = "bundled-mod-cache";

    public static final BundledModSource EMPTY = new BundledModSource(
            List.of(), Map.of(), Set.of(), Set.of(), List.of());

    private static final Logger LOG = Logger.getLogger(BundledModSource.class.getName());
    private static final Pattern CACHE_JAR = Pattern.compile("[0-9a-f]{64}\\.jar");
    private static final String STAGING_PREFIX = ".extract-";
    private static final int MAX_CACHE_LISTING = 256;

    private record DeferredEntry(BundledModManifest.Entry entry, URL embedded, Path expected,
                                 Optional<Path> installDirectory) { }

    private final List<ModCatalogEntry> entries;
    private final Map<String, String> trustedSha256ById;
    private final Set<String> reservedIds;
    private final Set<Path> sourcePaths;
    private final List<PackedModAssetRoot> snapshots;
    private final Set<String> disabledByDefault = new LinkedHashSet<>();
    private final List<DeferredEntry> deferred;
    private final Path deferredCache;
    private BundledModManifest shipped = BundledModManifest.EMPTY;

    private BundledModSource(List<ModCatalogEntry> entries, Map<String, String> trustedSha256ById,
                             Set<String> reservedIds, Set<Path> sourcePaths,
                             List<PackedModAssetRoot> snapshots) {
        this(entries, trustedSha256ById, reservedIds, sourcePaths, snapshots, List.of(), null);
    }

    private BundledModSource(List<ModCatalogEntry> entries, Map<String, String> trustedSha256ById,
                             Set<String> reservedIds, Set<Path> sourcePaths,
                             List<PackedModAssetRoot> snapshots, List<DeferredEntry> deferred,
                             Path deferredCache) {
        this.entries = new ArrayList<>(entries);
        this.trustedSha256ById = new LinkedHashMap<>(trustedSha256ById);
        this.reservedIds = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(reservedIds));
        this.sourcePaths = Set.copyOf(sourcePaths);
        this.snapshots = new ArrayList<>(snapshots);
        this.deferred = new ArrayList<>(deferred);
        this.deferredCache = deferredCache;
    }

    /** Opens the bundled source; implementations perform all discovery and extraction. */
    @FunctionalInterface
    public interface Locator {
        Locator NONE = limits -> EMPTY;

        BundledModSource open(ModInputLimits limits);

        /**
         * Opens the bundled source for normal boot with persisted enablement knowledge so
         * switched-off bundled mods can defer extraction, snapshot copying, and inflation until
         * the Mods screen opens or the player enables them.
         */
        default BundledModSource openForBoot(ModInputLimits limits, Set<String> enabledInState,
                                             Set<String> disabledInState) {
            return open(limits);
        }

        /**
         * The engine's own classpath manifest, embedded jars, install directory and save-root
         * cache. An engine without a manifest (for example, unbuilt IDE class directories) returns
         * {@link #EMPTY} before locating anything.
         */
        static Locator production() {
            return new Locator() {
                @Override
                public BundledModSource open(ModInputLimits limits) {
                    return openInternal(limits, null, null);
                }

                @Override
                public BundledModSource openForBoot(ModInputLimits limits, Set<String> enabledInState,
                                                    Set<String> disabledInState) {
                    return openInternal(limits, Objects.requireNonNull(enabledInState, "enabledInState"),
                            Objects.requireNonNull(disabledInState, "disabledInState"));
                }

                private BundledModSource openInternal(ModInputLimits limits, Set<String> enabledInState,
                                                      Set<String> disabledInState) {
                    ClassLoader resources = BundledModSource.class.getClassLoader();
                    if (resources.getResource(BundledModManifest.RESOURCE) == null) return EMPTY;
                    Optional<Path> install = com.openggf.game.session.EngineCallerInspectionBootstrap.allowsExternalCode()
                            ? installDirectory() : Optional.empty();
                    Path cache = com.openggf.game.save.SavePaths
                            .root().resolve(CACHE_DIRECTORY).toAbsolutePath().normalize();
                    return enabledInState == null
                            ? BundledModSource.open(resources, install, cache, limits)
                            : BundledModSource.openDeferred(resources, install, cache, limits,
                            enabledInState, disabledInState);
                }
            };
        }
    }

    /**
     * The application install directory: {@value #INSTALL_DIR_PROPERTY} when set, otherwise the
     * directory holding the engine jar (or, for an exploded class directory such as
     * {@code target/classes}, that directory's parent). Never the working directory.
     */
    public static Optional<Path> installDirectory() {
        String configured = System.getProperty(INSTALL_DIR_PROPERTY);
        if (configured != null && !configured.isBlank()) {
            return Optional.of(Path.of(configured).toAbsolutePath().normalize());
        }
        try {
            var codeSource = BundledModSource.class.getProtectionDomain().getCodeSource();
            if (codeSource == null || codeSource.getLocation() == null) return Optional.empty();
            Path location = Path.of(codeSource.getLocation().toURI()).toAbsolutePath().normalize();
            return Optional.ofNullable(location.getParent());
        } catch (URISyntaxException | RuntimeException unavailable) {
            // Best-effort probe: an unusual code source (custom loader, image) means "unknown".
            return Optional.empty();
        }
    }

    /**
     * Resolves every manifest entry. {@code resources} supplies the manifest and embedded jars;
     * {@code installDirectory} supplies {@code bundled/} jars when no embedded copy exists.
     */
    public static BundledModSource open(ClassLoader resources, Optional<Path> installDirectory,
                                        Path cacheDirectory, ModInputLimits limits) {
        return openDeferred(resources, installDirectory, cacheDirectory, limits, null, null);
    }

    /**
     * Resolves enabled manifest entries immediately and defers switched-off bundled mods until
     * {@link #materializeDeferred(ModInputLimits)} is called when opening the Mods manager.
     * Reserved IDs, source paths and default-disabled flags are always recorded at boot.
     */
    public static BundledModSource openDeferred(ClassLoader resources, Optional<Path> installDirectory,
                                                Path cacheDirectory, ModInputLimits limits,
                                                Set<String> enabledInState, Set<String> disabledInState) {
        Objects.requireNonNull(resources, "resources");
        Objects.requireNonNull(installDirectory, "installDirectory");
        Objects.requireNonNull(cacheDirectory, "cacheDirectory");
        Objects.requireNonNull(limits, "limits");
        Path cache = cacheDirectory.toAbsolutePath().normalize();
        BundledModManifest manifest;
        try (InputStream input = resources.getResourceAsStream(BundledModManifest.RESOURCE)) {
            if (input == null) return EMPTY;
            manifest = BundledModManifest.parse(input.readNBytes(BundledModManifest.MAX_MANIFEST_BYTES + 1));
        } catch (IOException | IllegalArgumentException failure) {
            LOG.log(Level.WARNING, "Bundled mod manifest is unreadable; no bundled mods load", failure);
            return new BundledModSource(List.of(new RepositoryScanFailure(Path.of(BundledModManifest.RESOURCE),
                    List.of(error("BUNDLED_MANIFEST_INVALID",
                            "Bundled mod manifest is invalid: " + safeMessage(failure), null)))),
                    Map.of(), Set.of(), Set.of(), List.of());
        }
        List<ModCatalogEntry> entries = new ArrayList<>();
        Map<String, String> trusted = new LinkedHashMap<>();
        Set<String> reserved = new LinkedHashSet<>();
        Set<Path> paths = new LinkedHashSet<>();
        List<PackedModAssetRoot> snapshots = new ArrayList<>();
        List<DeferredEntry> deferred = new ArrayList<>();
        boolean anyEmbedded = false;
        try {
            for (BundledModManifest.Entry entry : manifest.mods()) {
                reserved.add(entry.id());
                URL embedded = resources.getResource(BundledModManifest.EMBEDDED_PREFIX + entry.file());
                anyEmbedded |= embedded != null;
                Path expected = embedded != null ? cache.resolve(entry.sha256() + ".jar")
                        : installDirectory.map(dir -> dir.resolve(BUNDLED_DIRECTORY).resolve(entry.file()))
                        .orElse(cache.resolve(entry.file()));
                paths.add(expected);
                boolean eager = enabledInState == null
                        || enabledInState.contains(entry.id())
                        || (entry.enabledByDefault() && (disabledInState == null || !disabledInState.contains(entry.id())));
                if (!eager) {
                    deferred.add(new DeferredEntry(entry, embedded, expected, installDirectory));
                    continue;
                }
                if (embedded == null && installDirectory.isEmpty()) {
                    entries.add(invalid(expected, "BUNDLED_MOD_MISSING",
                            "Bundled mod " + entry.id() + " is not embedded and no install directory is known"));
                    continue;
                }
                Resolved resolved = resolve(entry, embedded, expected, cache, limits);
                entries.add(resolved.entry());
                if (resolved.snapshot() != null) {
                    snapshots.add(resolved.snapshot());
                    trusted.put(entry.id(), entry.sha256());
                }
            }
            if (anyEmbedded || Files.isDirectory(cache, LinkOption.NOFOLLOW_LINKS)) {
                pruneCache(cache, manifest);
            }
        } catch (RuntimeException failure) {
            snapshots.forEach(BundledModSource::closeQuietly);
            throw failure;
        }
        BundledModSource source = new BundledModSource(entries, trusted, reserved, paths, snapshots, deferred, cache);
        source.shipped = manifest;
        manifest.mods().stream().filter(entry -> !entry.enabledByDefault())
                .forEach(entry -> source.disabledByDefault.add(entry.id()));
        return source;
    }

    /** True when one or more switched-off bundled mods have not yet been extracted/verified. */
    public synchronized boolean hasDeferred() {
        return !deferred.isEmpty();
    }

    /** IDs of switched-off bundled mods that have not yet been extracted/verified. */
    public synchronized Set<String> deferredIds() {
        if (deferred.isEmpty()) return Set.of();
        Set<String> ids = new LinkedHashSet<>(deferred.size());
        for (DeferredEntry item : deferred) {
            ids.add(item.entry().id());
        }
        return Set.copyOf(ids);
    }

    /** True when {@code id} is a bundled mod that starts enabled unless overridden in modstate.json. */
    public boolean isEnabledByDefault(String id) {
        return reservedIds.contains(id) && !disabledByDefault.contains(id);
    }

    /** Extracts, verifies and opens snapshots only for deferred bundled mods whose IDs are in {@code ids}. */
    public synchronized List<ModCatalogEntry> materializeDeferredIds(Set<String> ids, ModInputLimits limits) {
        Objects.requireNonNull(ids, "ids");
        Objects.requireNonNull(limits, "limits");
        if (deferred.isEmpty() || ids.isEmpty()) return List.of();
        List<ModCatalogEntry> materialized = new ArrayList<>();
        var iterator = deferred.iterator();
        while (iterator.hasNext()) {
            DeferredEntry item = iterator.next();
            if (!ids.contains(item.entry().id())) {
                continue;
            }
            ModCatalogEntry entry = materializeOne(item, limits);
            iterator.remove();
            entries.add(entry);
            materialized.add(entry);
        }
        return List.copyOf(materialized);
    }

    /** Extracts, verifies and opens snapshots for any deferred switched-off bundled mods. */
    public synchronized List<ModCatalogEntry> materializeDeferred(ModInputLimits limits) {
        Objects.requireNonNull(limits, "limits");
        if (deferred.isEmpty()) return List.of();
        List<ModCatalogEntry> materialized = new ArrayList<>();
        var iterator = deferred.iterator();
        while (iterator.hasNext()) {
            DeferredEntry item = iterator.next();
            ModCatalogEntry entry = materializeOne(item, limits);
            iterator.remove();
            entries.add(entry);
            materialized.add(entry);
        }
        return List.copyOf(materialized);
    }

    private ModCatalogEntry materializeOne(DeferredEntry item, ModInputLimits limits) {
        if (item.embedded() == null && item.installDirectory().isEmpty()) {
            return invalid(item.expected(), "BUNDLED_MOD_MISSING",
                    "Bundled mod " + item.entry().id() + " is not embedded and no install directory is known");
        }
        Resolved resolved = resolve(item.entry(), item.embedded(), item.expected(), deferredCache, limits);
        if (resolved.snapshot() != null) {
            snapshots.add(resolved.snapshot());
            trustedSha256ById.put(item.entry().id(), item.entry().sha256());
        }
        return resolved.entry();
    }

    private record Resolved(ModCatalogEntry entry, PackedModAssetRoot snapshot) { }

    private static Resolved resolve(BundledModManifest.Entry entry, URL embedded, Path expected,
                                    Path cache, ModInputLimits limits) {
        PackedModAssetRoot snapshot;
        try {
            if (embedded == null && !Files.exists(expected, LinkOption.NOFOLLOW_LINKS)) {
                return new Resolved(invalid(expected, "BUNDLED_MOD_MISSING",
                        "Bundled mod " + entry.id() + " is missing: " + expected.getFileName()), null);
            }
            snapshot = embedded == null ? verifiedSnapshot(expected, entry, limits)
                    : extract(embedded, entry, cache, expected, limits);
        } catch (IntegrityFailure failure) {
            return new Resolved(invalid(expected, "BUNDLED_MOD_HASH_MISMATCH", failure.getMessage()), null);
        } catch (IOException | SecurityException failure) {
            return new Resolved(invalid(expected, "BUNDLED_MOD_INVALID",
                    "Bundled mod " + entry.id() + " could not be read: " + safeMessage(failure)), null);
        }
        boolean retained = false;
        try {
            List<String> names = snapshot.validatedEntryNames();
            if (!names.contains(DefaultModRepositoryScanner.MANIFEST_PATH)) {
                return new Resolved(invalid(expected, "MANIFEST_MISSING", "Required manifest is missing"), null);
            }
            ModManifest manifest = new ModManifestParser(limits).parse(snapshot.readBounded(
                    DefaultModRepositoryScanner.MANIFEST_PATH, limits.maxMetadataBytes()));
            if (!manifest.id().equals(entry.id()) || !manifest.version().equals(entry.version())) {
                return new Resolved(invalid(expected, "BUNDLED_MOD_IDENTITY_MISMATCH",
                        "Bundled jar declares " + manifest.id() + " " + manifest.version()
                                + " but the build manifest names " + entry.id() + " " + entry.version()), null);
            }
            boolean containsCode = names.stream().anyMatch(name -> name.endsWith(".class"));
            ModDescriptor descriptor = new ModDescriptor(expected, manifest, entry.sha256(),
                    containsCode, List.of(), snapshot);
            retained = true;
            return new Resolved(descriptor, snapshot);
        } catch (ModManifestException failure) {
            return new Resolved(invalid(expected, "MANIFEST_INVALID", safeMessage(failure)), null);
        } catch (IOException | SecurityException failure) {
            return new Resolved(invalid(expected, "BUNDLED_MOD_INVALID",
                    "Bundled mod " + entry.id() + " could not be read: " + safeMessage(failure)), null);
        } finally {
            if (!retained) closeQuietly(snapshot);
        }
    }

    /** Hash the immutable, size-checked snapshot that the runtime will actually load, once per candidate. */
    private static PackedModAssetRoot verifiedSnapshot(Path file, BundledModManifest.Entry entry,
                                                        ModInputLimits limits) throws IOException {
        if (Files.isSymbolicLink(file) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Not a regular file: " + file);
        }
        if (Files.size(file) != entry.size()) throw new IntegrityFailure(entry);
        PackedModAssetRoot snapshot;
        try {
            snapshot = ModAssetRoot.jar(file.getParent(), file, limits, entry.size());
        } catch (IOException invalid) {
            // A broken ZIP can fail bounded validation before we have a snapshot to hash. Distinguish
            // changed bytes (repairable cache) from a matching but invalid build artifact.
            if (entry.size() <= limits.maxJarBytes() && !matchesDigest(file, entry)) throw new IntegrityFailure(entry);
            throw invalid;
        }
        try {
            if (!snapshot.immutableSha256().equals(entry.sha256())) throw new IntegrityFailure(entry);
            return snapshot;
        } catch (IOException | RuntimeException | Error failure) {
            closeQuietly(snapshot);
            throw failure;
        }
    }

    /** Reuse a verified cache snapshot or verify the staged resource before publishing it. */
    private static PackedModAssetRoot extract(URL resource, BundledModManifest.Entry entry, Path cache,
                                               Path target, ModInputLimits limits) throws IOException {
        if (Files.isSymbolicLink(cache)) {
            throw new IOException("Bundled mod cache must not be a symbolic link: " + cache);
        }
        Files.createDirectories(cache);
        if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            try {
                return verifiedSnapshot(target, entry, limits);
            } catch (IntegrityFailure changed) {
                // Never grant trust from the cache name. Replace corrupt bytes from the embedded copy.
            }
        }
        Path staging = Files.createTempFile(cache, STAGING_PREFIX, ".tmp");
        PackedModAssetRoot snapshot = null;
        boolean published = false;
        try {
            long written = 0;
            try (InputStream input = resource.openStream(); OutputStream output = Files.newOutputStream(staging)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    written += read;
                    if (written > entry.size()) {
                        throw new IntegrityFailure("Embedded bundled mod " + entry.id()
                                + " is larger than the build manifest records; it was not loaded");
                    }
                    output.write(buffer, 0, read);
                }
            }
            if (written != entry.size()) throw new IntegrityFailure(entry);
            snapshot = verifiedSnapshot(staging, entry, limits);
            try {
                Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING);
            }
            published = true;
            return snapshot;
        } finally {
            if (!published) {
                if (snapshot != null) closeQuietly(snapshot);
                Files.deleteIfExists(staging);
            }
        }
    }

    /** Deletes engine-named cache files the current manifest no longer references. */
    private static void pruneCache(Path cache, BundledModManifest manifest) {
        if (Files.isSymbolicLink(cache) || !Files.isDirectory(cache, LinkOption.NOFOLLOW_LINKS)) return;
        Set<String> keep = new java.util.HashSet<>();
        manifest.mods().forEach(entry -> keep.add(entry.sha256() + ".jar"));
        try (var children = Files.list(cache)) {
            children.limit(MAX_CACHE_LISTING).forEach(child -> {
                String name = child.getFileName().toString();
                boolean engineOwned = CACHE_JAR.matcher(name).matches()
                        || (name.startsWith(STAGING_PREFIX) && name.endsWith(".tmp"));
                if (!engineOwned || keep.contains(name) || Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)) return;
                try {
                    Files.deleteIfExists(child);
                } catch (IOException | SecurityException failure) {
                    LOG.log(Level.FINE, "Could not prune bundled mod cache entry " + child, failure);
                }
            });
        } catch (IOException | SecurityException failure) {
            LOG.log(Level.FINE, "Could not list bundled mod cache " + cache, failure);
        }
    }

    /**
     * Places bundled entries before user entries. A user-installed jar whose manifest id is
     * reserved by the bundled manifest becomes an error entry, so the bundled copy wins and the
     * duplicate is reported instead of blocking both.
     */
    public List<ModCatalogEntry> withUserEntries(List<? extends ModCatalogEntry> userEntries) {
        return withUserEntries(userEntries, Map.of());
    }

    /**
     * As above, but a newer copy signed by OpenGGF is used instead of the bundled one, which stays
     * available for a start where that copy is gone or fails its checks.
     *
     * @param signed the exact hashes the official marketplace vouches for, by ID
     */
    public List<ModCatalogEntry> withUserEntries(List<? extends ModCatalogEntry> userEntries, Map<String, String> signed) {
        Objects.requireNonNull(userEntries, "userEntries");
        Objects.requireNonNull(signed, "signed");
        Set<String> replaced = new java.util.HashSet<>();
        for (ModCatalogEntry entry : userEntries)
            if (entry instanceof ModDescriptor descriptor && updates(descriptor, signed)) replaced.add(descriptor.manifest().id());
        List<ModCatalogEntry> merged = new ArrayList<>(entries.size() + userEntries.size());
        for (ModCatalogEntry entry : entries)
            if (!(entry instanceof ModDescriptor descriptor) || !replaced.contains(descriptor.manifest().id())) merged.add(entry);
        for (ModCatalogEntry entry : userEntries) {
            if (entry instanceof ModDescriptor descriptor && reservedIds.contains(descriptor.manifest().id())
                    && !updates(descriptor, signed)) {
                List<ModFinding> findings = new ArrayList<>(descriptor.findings());
                findings.add(error("BUNDLED_MOD_ID_RESERVED", "Mod id " + descriptor.manifest().id()
                        + " belongs to a mod bundled with OpenGGF; this installed copy is ignored. "
                        + "Remove it from mods/", DefaultModRepositoryScanner.MANIFEST_PATH));
                merged.add(new InvalidModEntry(descriptor.jarPath(), findings));
            } else {
                merged.add(entry);
            }
        }
        return List.copyOf(merged);
    }

    private boolean updates(ModDescriptor descriptor, Map<String, String> signed) {
        String id = descriptor.manifest().id();
        return descriptor.sha256().equals(signed.get(id)) && shipped.mods().stream().anyMatch(own ->
                own.id().equals(id) && descriptor.manifest().version().compareTo(own.version()) > 0);
    }

    /** What the build manifest lists, whether or not each jar verified. */
    public List<BundledModManifest.Entry> shipped() { return shipped.mods(); }

    /**
     * Applies bundled defaults to persisted startup state: a verified bundled mod without a
     * persisted entry uses its manifest enable default and is placed before user mods, so user overrides still win; an
     * existing entry keeps the player's enabled choice and order. Trust for the verified hash is
     * derived here on every boot and never persisted (see {@link PendingModStateEditor}).
     */
    public ModState applyStartupDefaults(ModState persisted, List<? extends ModCatalogEntry> validated) {
        return applyStartupDefaults(persisted, validated, Map.of());
    }

    /** A signed update of a bundled mod starts with the same defaults as the copy it replaces. */
    public ModState applyStartupDefaults(ModState persisted, List<? extends ModCatalogEntry> validated,
                                         Map<String, String> signed) {
        Objects.requireNonNull(persisted, "persisted");
        Objects.requireNonNull(validated, "validated");
        Map<String, String> present = new LinkedHashMap<>();
        for (ModCatalogEntry entry : validated) {
            if (entry instanceof ModDescriptor descriptor
                    && (descriptor.sha256().equals(trustedSha256ById.get(descriptor.manifest().id()))
                    || updates(descriptor, signed))) {
                present.put(descriptor.manifest().id(), descriptor.sha256());
            }
        }
        if (present.isEmpty()) return persisted;
        Set<String> persistedIds = new java.util.HashSet<>();
        persisted.entries().forEach(entry -> persistedIds.add(entry.id()));
        List<String> added = present.keySet().stream().filter(id -> !persistedIds.contains(id)).toList();
        List<ModState.Entry> result = new ArrayList<>(persisted.entries().size() + added.size());
        for (int index = 0; index < added.size(); index++) {
            String id = added.get(index);
            result.add(new ModState.Entry(id, !disabledByDefault.contains(id), index, true, present.get(id)));
        }
        for (ModState.Entry entry : persisted.entries()) {
            String sha = present.get(entry.id());
            result.add(new ModState.Entry(entry.id(), entry.enabled(), entry.order() + added.size(),
                    sha != null || entry.trusted(), sha != null ? sha : entry.trustedJarSha256()));
        }
        return new ModState(ModState.CURRENT_FORMAT_VERSION, result);
    }

    /** Discovered bundled entries: verified descriptors, error entries, or a manifest failure. */
    public synchronized List<ModCatalogEntry> entries() { return List.copyOf(entries); }

    /** Verified bundled ids and the exact hashes the build manifest trusts for them. */
    public synchronized Map<String, String> trustedSha256ById() {
        return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(trustedSha256ById));
    }

    /** Catalog validation can replace a descriptor's findings, but never its verified snapshot. */
    public synchronized boolean owns(ModDescriptor descriptor) {
        return descriptor.sha256().equals(trustedSha256ById.get(descriptor.manifest().id()))
                && entries.stream().anyMatch(entry -> entry instanceof ModDescriptor verified
                        && verified.manifest().equals(descriptor.manifest())
                        && verified.retainedSource() == descriptor.retainedSource());
    }

    /** Every id the build manifest lists, whether or not its jar verified. */
    public Set<String> reservedIds() { return reservedIds; }

    /** Catalog source paths of bundled entries, for presentation. */
    public Set<Path> sourcePaths() { return sourcePaths; }

    @Override public synchronized void close() {
        snapshots.forEach(BundledModSource::closeQuietly);
    }

    private static void closeQuietly(PackedModAssetRoot snapshot) {
        try {
            snapshot.close();
        } catch (IOException ignored) {
            // The snapshot's temp tree is engine-owned; a later boot does not reuse it.
        }
    }

    private static boolean matchesDigest(Path file, BundledModManifest.Entry entry) throws IOException {
        MessageDigest digest = digest();
        long count = 0;
        try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                count += read;
                if (count > entry.size()) return false;
                digest.update(buffer, 0, read);
            }
        }
        return count == entry.size() && HexBytes.format(digest.digest()).equals(entry.sha256());
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static InvalidModEntry invalid(Path path, String code, String message) {
        return new InvalidModEntry(path, List.of(error(code, message, null)));
    }

    private static ModFinding error(String code, String message, String assetPath) {
        return new ModFinding(ModFindingSeverity.ERROR, code, message, assetPath);
    }

    private static String safeMessage(Throwable failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? failure.getClass().getSimpleName() : message;
    }

    private static final class IntegrityFailure extends IOException {
        IntegrityFailure(String message) { super(message); }
        IntegrityFailure(BundledModManifest.Entry entry) {
            this("Bundled mod " + entry.id() + " does not match the build manifest hash; it was not loaded");
        }
    }
}
