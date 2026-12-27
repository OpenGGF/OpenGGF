package com.openggf.mods.catalogue;

import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.ModApiVersion;
import com.openggf.mods.ModCatalogEntry;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModState;
import com.openggf.mods.RepositoryScanFailure;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import com.openggf.mods.catalogue.CatalogueFiles.Stamp;
import com.openggf.mods.catalogue.ModCatalogue.Official;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.mods.marketplace.ModShelf.Failure;
import com.openggf.mods.marketplace.ModShelf.ShelfException;
import com.openggf.mods.marketplace.ModShelf.Transfer;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.image.PixelImage;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * A single pinned, opt-in catalogue. Only scanInstalled runs at boot, entirely offline.
 * Discovery, preview and package requests are separate worker operations.
 */
public final class CatalogueClient {
    public static final String URL_PROPERTY = "openggf.catalogue.url";
    public static final String KEY_PROPERTY = "openggf.catalogue.key";
    public static final String DIRECTORY_PROPERTY = "openggf.catalogue.directory";
    private static final String OFFICIAL = "openggf.marketplace.";
    private static final String WEBZONE = "/META-INF/openggf/webzone-catalogue.properties";
    private static final String PUBLIC_URL = "PUBLIC_MOD_CATALOGUE_URL";
    private static final String PUBLIC_KEY = "PUBLIC_MOD_CATALOGUE_KEY";
    private static final Logger LOG = Logger.getLogger(CatalogueClient.class.getName());
    private final Path state;
    private final CatalogueSource source;
    private final CatalogueVerifier verifier;
    private final CatalogueStore store;
    private final PreviewCache cache;
    private final Clock clock;
    private final Set<String> reserved;
    private final boolean manual;
    private final CatalogueDevice device;
    private Map<Path, Stamp> claimedFiles;
    private Set<String> claimed;
    private final PackageCheck worker;

    /** An isolated player must hand data validation to a disposable worker before publication. */
    @FunctionalInterface
    public interface PackageCheck {
        void verify(Path file, Release expected) throws IOException;
    }

    public record Installed(Release current, Release previous) {
        public boolean updateAvailable(Release release) { return CatalogueStore.newer(release, current); }
    }

    public record Shelf(ModCatalogue index, Map<String, Installed> installed, Set<String> reserved,
                        boolean offline, boolean expired, long previewBytes, int limitMiB) {
        public long packageBytes() {
            return installed.values().stream().mapToLong(item ->
                    item.current.size() + (item.previous == null ? 0 : item.previous.size())).sum();
        }

        public boolean withdrawn(Release release) {
            return index != null && index.revokedSha256().contains(release.sha256());
        }
    }

    /** Public configuration comes from the host. The downloaded repository supplies no trust material. */
    public static CatalogueClient configured(Path mods, Set<String> reserved, boolean manual) {
        var host = PlatformRuntime.host();
        return configured(mods.resolve(".catalogue"), reserved, manual, host == null ? null : host.catalogueFeed(),
                manual, null);
    }

    /** Separate from loose packages and the old enable/trust file. Never scan archives in the player. */
    public static CatalogueClient forSessions(Path files, Set<String> reserved, PlatformHost.CatalogueFeed feed,
                                               boolean desktopProperties, PackageCheck worker) {
        return configured(files.resolve("webzone-packs"), reserved, false, feed, desktopProperties,
                java.util.Objects.requireNonNull(worker));
    }

    private static CatalogueClient configured(Path state, Set<String> reserved, boolean manual,
                                               PlatformHost.CatalogueFeed feed, boolean desktopProperties,
                                               PackageCheck worker) {
        try {
            if (feed != null) {
                return new CatalogueClient(state, CatalogueSource.https(feed.url()),
                        new CatalogueVerifier(feed.verifies()::test, state), Clock.systemUTC(), reserved, manual,
                        CatalogueDevice.current(), worker);
            }
            if (!desktopProperties) return null;
            String url = System.getProperty(URL_PROPERTY);
            String directory = System.getProperty(DIRECTORY_PROPERTY);
            String pin = System.getProperty(KEY_PROPERTY);
            // A partial override never inherits the distribution's URL or public key.
            if (url == null && directory == null && pin == null) {
                var defaults = webZoneSettings(worker != null);
                url = defaults.url();
                pin = defaults.pin();
            }
            if (url == null) url = "";
            if (directory == null) directory = "";
            if (pin == null) pin = "";
            if (url.isEmpty() && directory.isEmpty() && pin.isEmpty()) return null;
            if (url.isEmpty() == directory.isEmpty() || pin.isEmpty() || pin.length() > 1024)
                throw new IllegalArgumentException("Expected one catalogue source and an independent public key");
            var key = publicKey(pin);
            var source = url.isEmpty() ? CatalogueSource.directory(Path.of(directory)) : CatalogueSource.https(url);
            return new CatalogueClient(state, source, new CatalogueVerifier(key, state), Clock.systemUTC(), reserved, manual,
                    CatalogueDevice.current(), worker);
        } catch (IllegalArgumentException | GeneralSecurityException | IOException invalid) {
            LOG.log(Level.WARNING, "Invalid mod catalogue configuration. Discover will show bundled mods only.", invalid);
            return null;
        }
    }

    private record WebZoneSettings(String url, String pin) { }

    /** Only an isolated player also accepts the pair from a WebZone build's environment. */
    private static WebZoneSettings webZoneSettings(boolean environment) throws IOException {
        if (environment) {
            String url = System.getenv().getOrDefault(PUBLIC_URL, "");
            String pin = System.getenv().getOrDefault(PUBLIC_KEY, "");
            if (!url.isEmpty() || !pin.isEmpty()) return new WebZoneSettings(url, pin);
        }
        try (var stream = CatalogueClient.class.getResourceAsStream(WEBZONE)) {
            if (stream == null) return new WebZoneSettings("", "");
            var defaults = new Properties();
            defaults.load(stream);
            if (!defaults.stringPropertyNames().equals(Set.of(PUBLIC_URL, PUBLIC_KEY)))
                throw new IOException("Expected only the WebZone URL and public key");
            return new WebZoneSettings(defaults.getProperty(PUBLIC_URL), defaults.getProperty(PUBLIC_KEY));
        }
    }

    /**
     * The store for OpenGGF's own signed mods. Released builds have no feed or keys for it, so this
     * returns null unless a test supplies them.
     */
    public static CatalogueClient official(Path mods, Set<String> reserved, boolean manual) {
        Path state = mods.resolve(".official");
        var host = PlatformRuntime.host();
        try {
            var feed = host == null ? null : host.marketplaceFeed();
            if (feed != null) {
                return new CatalogueClient(state, CatalogueSource.https(feed.url(), feed.redirectHosts()),
                        new CatalogueVerifier(feed.list()::test, feed.code()::test, state), Clock.systemUTC(), reserved, manual);
            }
            if (!manual) return null;
            String url = System.getProperty(OFFICIAL + "url", ""), directory = System.getProperty(OFFICIAL + "directory", "");
            String listKey = System.getProperty(OFFICIAL + "listKey", ""), codeKeys = System.getProperty(OFFICIAL + "codeKeys", "");
            if (url.isEmpty() && directory.isEmpty() && listKey.isEmpty() && codeKeys.isEmpty()) return null;
            if (url.isEmpty() == directory.isEmpty() || listKey.isEmpty() || codeKeys.isEmpty())
                throw new IllegalArgumentException("Expected one official source, a list key and a code key");
            String hosts = System.getProperty(OFFICIAL + "redirectHosts", "");
            var source = url.isEmpty() ? CatalogueSource.directory(Path.of(directory))
                    : CatalogueSource.https(url, hosts.isEmpty() ? Set.of() : Set.of(hosts.split(",")));
            var code = new ArrayList<CatalogueVerifier.Key>();
            for (String key : codeKeys.split(",")) code.add(CatalogueVerifier.ed25519(publicKey(key)));
            return new CatalogueClient(state, source, new CatalogueVerifier(CatalogueVerifier.ed25519(publicKey(listKey)),
                    CatalogueVerifier.anyOf(code), state), Clock.systemUTC(), reserved, true);
        } catch (IllegalArgumentException | GeneralSecurityException invalid) {
            LOG.log(Level.WARNING, "Invalid official store configuration. Its mods stay off.", invalid);
            return null;
        }
    }

    private static PublicKey publicKey(String spki) throws GeneralSecurityException {
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(spki)));
    }

    CatalogueClient(Path state, CatalogueSource source, CatalogueVerifier verifier, Clock clock,
                    Set<String> reserved, boolean manual) {
        this(state, source, verifier, clock, reserved, manual, CatalogueDevice.current(), null);
    }

    CatalogueClient(Path state, CatalogueSource source, CatalogueVerifier verifier, Clock clock,
                    Set<String> reserved, boolean manual, CatalogueDevice device) {
        this(state, source, verifier, clock, reserved, manual, device, null);
    }

    private CatalogueClient(Path state, CatalogueSource source, CatalogueVerifier verifier, Clock clock,
                            Set<String> reserved, boolean manual, CatalogueDevice device, PackageCheck worker) {
        this.device = device;
        this.worker = worker;
        this.state = state;
        this.source = source;
        this.verifier = verifier;
        this.store = new CatalogueStore(state, verifier, device, worker);
        this.cache = new PreviewCache(state);
        this.clock = clock;
        this.reserved = Set.copyOf(reserved);
        this.manual = manual;
    }

    /** A manual copy of the very same bytes remains under the player's control. */
    public boolean owns(ModDescriptor descriptor) {
        return state.resolve(descriptor.sha256() + ".jar").equals(descriptor.sourcePath());
    }

    /**
     * The signed hashes behind this boot's {@link #scanInstalled(Set)}, by ID. Only our own code mods
     * earn trust, and it covers those bytes alone: a switched-off copy is still read before it can load.
     */
    public Map<String, String> trusted(List<? extends ModCatalogEntry> scanned) {
        var trusted = new LinkedHashMap<String, String>();
        if (verifier.official()) for (var entry : scanned)
            if (entry instanceof ModDescriptor mod && owns(mod)) trusted.put(mod.manifest().id(), mod.sha256());
        return trusted;
    }

    /**
     * Adds the trust our signature gives to a mod's saved settings. It is worked out at each start
     * and never saved, so a copy that later fails its checks has none. New mods start off.
     */
    public static ModState trust(ModState state, Map<String, String> trusted) {
        var entries = new LinkedHashMap<String, ModState.Entry>();
        int next = 0;
        for (var entry : state.entries()) {
            String sha = trusted.get(entry.id());
            entries.put(entry.id(), sha == null ? entry
                    : new ModState.Entry(entry.id(), entry.enabled(), entry.order(), true, sha));
            next = Math.max(next, entry.order() + 1);
        }
        for (var mod : trusted.entrySet())
            if (!entries.containsKey(mod.getKey()))
                entries.put(mod.getKey(), new ModState.Entry(mod.getKey(), false, next++, true, mod.getValue()));
        return new ModState(ModState.CURRENT_FORMAT_VERSION, List.copyOf(entries.values()));
    }

    public List<ModCatalogEntry> scanInstalled() { return scanInstalled(null); }

    /**
     * Only a full check opens a package, so one that is switched off costs little at boot. The Mods page
     * asks for all of them, and this start's full checks are not repeated.
     *
     * @param activeIds the mods to read and check in full, or null for all. The rest are switched off.
     */
    public List<ModCatalogEntry> scanInstalled(Set<String> activeIds) {
        if (worker != null) throw new IllegalStateException("The player cannot scan pack archives");
        try {
            CatalogueFiles.requireSafePath(state);
            if (Files.notExists(state, LinkOption.NOFOLLOW_LINKS)) return List.of();
            return verifier.locked(() -> store.scan(reserved, activeIds));
        } catch (IOException | IllegalArgumentException | SecurityException failure) {
            LOG.log(Level.WARNING, "Cannot read installed catalogue packs", failure);
            return List.of(new RepositoryScanFailure(state, List.of(new ModFinding(ModFindingSeverity.ERROR,
                    "CATALOGUE_STATE_INVALID", "Could not verify installed catalogue packs", null))));
        }
    }

    public boolean usesWorker() { return worker != null; }

    /** Read only authenticated receipt metadata. The player never opens the archive as a JAR. */
    public List<Release> sessionPacks() throws IOException {
        if (worker == null) throw new IllegalStateException("Expected the isolated player");
        CatalogueFiles.requireSafePath(state);
        if (Files.notExists(state, LinkOption.NOFOLLOW_LINKS)) return List.of();
        return verifier.locked(() -> {
            var installed = store.installed();
            if (installed.isEmpty()) return List.of();
            var floor = verifier.cached().index();
            return installed.values().stream().map(Installed::current)
                    .filter(pack -> !reserved.contains(pack.id()) && eligible(pack)
                            && !floor.revokedSha256().contains(pack.sha256()))
                    .sorted(java.util.Comparator.comparing(Release::name, String.CASE_INSENSITIVE_ORDER)
                            .thenComparing(Release::id)).toList();
        });
    }

    /** Withdrawals follow the bytes even when no feed/key is configured on this launch. */
    public static Set<String> sessionWithdrawals(Path files, CatalogueClient client) throws IOException {
        Path state = files.toAbsolutePath().normalize().resolve("webzone-packs");
        CatalogueFiles.requireSafePath(state);
        if (Files.notExists(state, LinkOption.NOFOLLOW_LINKS)) return Set.of();
        return client == null ? CatalogueVerifier.locked(state, () -> CatalogueVerifier.withdrawals(state))
                : client.verifier.locked(client.verifier::sessionWithdrawals);
    }

    /** Recheck the receipt, current selection and withdrawal floor before sending the pinned stream. */
    public InputStream openSessionPack(Release expected) throws IOException {
        if (worker == null || reserved.contains(expected.id()) || !eligible(expected))
            throw new IOException("Not a playable data pack");
        CatalogueFiles.requireSafePath(state);
        return verifier.locked(() -> store.openPack(expected));
    }

    public Shelf refresh() throws IOException {
        return newRefresh().load();
    }

    public Refresh newRefresh() { return new Refresh(); }

    /** Back may abandon a transfer. Once acceptance starts the title must consume any
     * withdrawal, even if reading storage statistics subsequently fails. */
    public final class Refresh {
        private final AtomicBoolean downloading = new AtomicBoolean(true);
        private ModCatalogue accepted;

        private Refresh() { }

        public boolean cancel() { return downloading.getAndSet(false); }

        public boolean withdrawsAny(Set<String> loaded) {
            return accepted != null && accepted.revokedSha256().stream().anyMatch(loaded::contains);
        }

        public Shelf load() throws IOException {
            CatalogueFiles.directory(state);
            try {
                Fetched list = fetch();
                if (downloading.getAndSet(false)) accepted = accept(list);
            } catch (IOException failure) {
                checkCancelled();
                LOG.log(Level.FINE, "Catalogue refresh failed, checking the signed cache", failure);
            }
            return shelf(accepted == null);
        }
    }

    record Fetched(byte[] bytes, byte[] signature) { }

    Fetched fetch() throws IOException {
        byte[] bytes = source.read(CatalogueVerifier.INDEX, ModCatalogue.MAX_BYTES);
        byte[] signature = source.read(CatalogueVerifier.SIGNATURE, 64);
        checkCancelled();
        return new Fetched(bytes, signature);
    }

    ModCatalogue accept(Fetched list) throws IOException {
        CatalogueFiles.directory(state);
        return verifier.accept(list.bytes(), list.signature(), clock.instant());
    }

    public Shelf shelf(boolean offline) throws IOException {
        CatalogueFiles.directory(state);
        return verifier.locked(() -> {
            var usage = cache.usage();
            var accepted = verifier.last();
            var index = accepted == null ? null : accepted.index();
            var receipts = store.receipts();
            if (accepted != null) receipts.add(CatalogueFiles.sha256(accepted.signed()));
            verifier.retain(receipts);
            return new Shelf(index, store.installed(), reserved, offline, index == null || expired(index),
                    usage.bytes(), usage.limitMiB());
        });
    }

    private ModCatalogue listed(Screenshot shot) throws IOException {
        var index = verifier.cached().index();
        if (index.listings().stream().noneMatch(listing -> listing.screenshots().contains(shot))
                && index.official().stream().noneMatch(item -> item.cover().equals(shot))
                && (!verifier.official() || store.check(reserved).stream().noneMatch(item -> item.official() != null
                        && item.official().cover().equals(shot))))
            throw new IOException("Preview is no longer listed");
        return index;
    }

    public PixelImage preview(Screenshot shot, boolean offline) throws IOException {
        CatalogueFiles.requireSafePath(state);
        var hit = verifier.locked(() -> cache.cached(shot, expired(listed(shot)) || offline));
        if (hit != null) return hit;
        // A slow image transfer must not hold up a withdrawal or a title reload.
        byte[] bytes = source.read("previews/" + shot.fileName(), shot.size());
        PixelImage image = CatalogueFiles.image(bytes, shot);
        return verifier.locked(() -> {
            checkCancelled();
            if (expired(listed(shot))) throw new IOException("Catalogue expired while downloading screenshot");
            cache.store(shot, bytes);
            return image;
        });
    }

    public void resizePreviews(int mib) throws IOException {
        CatalogueFiles.requireSafePath(state);
        verifier.locked(() -> cache.resize(mib));
    }

    public void clearPreviews() throws IOException {
        CatalogueFiles.requireSafePath(state);
        verifier.locked(cache::clear);
    }

    private boolean expired(ModCatalogue index) {
        return !Instant.parse(index.expires()).isAfter(clock.instant());
    }

    public static boolean compatible(Release release) {
        return ModApiVersion.supports(VersionRange.parse(release.engineApiRange()));
    }

    private boolean eligible(Release release) {
        return compatible(release) && (worker == null || com.openggf.catalog.StockGameCatalog.isCartridgeCode(release.baseGame()));
    }

    private CatalogueVerifier.Receipt current(Release release) throws IOException {
        CatalogueFiles.requireSafePath(state);
        var accepted = verifier.cached();
        var list = accepted.index();
        if (list.revokedSha256().contains(release.sha256()))
            throw new ShelfException(Failure.WITHDRAWN, "Release was withdrawn");
        if (expired(list)) throw new ShelfException(Failure.LIST_EXPIRED, "Catalogue has expired");
        if (!list.releases().contains(release)) throw new ShelfException(Failure.CHANGED, "Release is no longer listed");
        requireSupported(list, release);
        return accepted;
    }

    private void requireSupported(ModCatalogue list, Release release) throws IOException {
        if (!eligible(release) || !device.runs(list, release) || reserved.contains(release.id()))
            throw new ShelfException(Failure.NOT_SUPPORTED, "Release cannot run here");
        Official details = list.official(release);
        if (details == null || details.requires().isEmpty()) return;
        String missing = missing(details, verifier.cached().index(), byId(store.check(reserved)));
        if (missing != null) throw new ShelfException(missing);
    }

    static Map<String, CatalogueStore.Checked> byId(List<CatalogueStore.Checked> installed) {
        var byId = new HashMap<String, CatalogueStore.Checked>();
        for (var item : installed) byId.put(item.release().id(), item);
        return byId;
    }

    /**
     * The name and lowest version of the first required mod which is neither installed nor on offer, or null.
     * A damaged, withdrawn or waiting copy does not count, nor does one whose own needs are not met.
     * A built-in or hand-installed mod counts as installed: the next start compares its version.
     */
    String missing(Official details, ModCatalogue offers, Map<String, CatalogueStore.Checked> installed) throws IOException {
        return details == null ? null : missing(details, offers, installed, new HashSet<>(Set.of(details.id())));
    }

    private String missing(Official details, ModCatalogue offers, Map<String, CatalogueStore.Checked> installed,
                           Set<String> path) throws IOException {
        for (var needed : details.requires().entrySet()) {
            String id = needed.getKey();
            if (claimed().contains(id)) continue;
            var lowest = SemanticVersion.parse(needed.getValue());
            var have = installed.get(id);
            Release offer = offers == null ? null : offers.release(id);
            String missing = (offer != null ? offer.name() : have != null ? have.release().name() : id) + " " + needed.getValue();
            if (!path.add(id)) return missing; // A circle can never start.
            if (have != null && have.entry() instanceof ModDescriptor && reaches(have.release(), lowest)) {
                // Installing it again would not help, so name what it lacks.
                missing = missing(have.official(), offers, installed, path);
            }
            if (missing != null && offer != null && reaches(offer, lowest) && device.runs(offers, offer)
                    && missing(offers.official(offer), offers, installed, path) == null) missing = null;
            path.remove(id); // Two mods may need the same one.
            if (missing != null) return missing;
        }
        return null;
    }

    private static boolean reaches(Release release, SemanticVersion lowest) {
        return SemanticVersion.parse(release.version()).compareTo(lowest) >= 0;
    }

    /** The exact version shown in the confirmation must still match when committing. */
    public void install(Release release, Release expected) throws IOException {
        install(release, expected, new Transfer());
    }

    void install(Release release, Release expected, Transfer transfer) throws IOException {
        verifier.locked(() -> current(release));
        checkDestination(release, expected);
        requireSpace(release.size());
        Path pending = Files.createTempFile(state, ".download-", ".tmp");
        try {
            try (var in = network(source, "packages/" + release.fileName(), release.size());
                 var out = Files.newOutputStream(pending, LinkOption.NOFOLLOW_LINKS)) {
                CatalogueFiles.copyPackage(in, out, release, transfer);
            }
            publish(pending, release, expected, null, transfer);
        } catch (ShelfException | InterruptedIOException known) {
            throw known;
        } catch (IOException failure) {
            requireSpace(0);
            throw failure;
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    /** @param proof the list which came with a local file, or null to require the current one */
    private void publish(Path pending, Release release, Release expected, CatalogueVerifier.Receipt proof,
                         Transfer transfer) throws IOException {
        // The list can change during a download. That says nothing about the download itself.
        var listed = proof == null ? verifier.locked(() -> current(release)) : proof;
        try {
            store.checkInstall(pending, release, listed.index().official(release));
        } catch (InterruptedIOException cancelled) {
            throw cancelled;
        } catch (IOException invalid) {
            throw new ShelfException(Failure.BAD_DOWNLOAD, invalid.getMessage(), 0, invalid);
        }
        verifier.locked(() -> {
            checkCancelled();
            checkDestination(release, expected);
            var receipt = proof == null ? current(release) : proof;
            var floor = verifier.cached().index();
            if (floor.revokedSha256().contains(release.sha256()))
                throw new ShelfException(Failure.WITHDRAWN, "Release was withdrawn");
            transfer.commit();
            store.publish(pending, release, expected, receipt, floor);
            return null;
        });
    }

    /**
     * An official download saved as a file: a ZIP holding the signed list, one package and its cover,
     * under the names the feed uses. It needs no connection, and its list may have expired.
     */
    void importFile(Path file, Transfer transfer) throws IOException {
        try (var zip = new ZipFile(file.toFile())) {
            var names = zip.stream().map(ZipEntry::getName).limit(5).toList();
            CatalogueVerifier.Receipt proof;
            Release release;
            byte[] cover;
            try {
                proof = verifier.imported(read(zip, CatalogueVerifier.INDEX, ModCatalogue.MAX_BYTES),
                        read(zip, CatalogueVerifier.SIGNATURE, 64));
                release = proof.index().releases().stream().filter(item -> names.contains("packages/" + item.fileName()))
                        .findFirst().orElseThrow(() -> new IOException("Package is not in its signed list"));
                Screenshot picture = proof.index().official(release).cover();
                cover = read(zip, "previews/" + picture.fileName(), picture.size());
                CatalogueFiles.image(cover, picture);
                if (names.size() != 4) throw new IOException("Unexpected files in the download");
            } catch (IOException invalid) {
                throw new ShelfException(Failure.NOT_OFFICIAL, "Not an official download", 0, invalid);
            }
            CatalogueFiles.directory(state);
            verifier.adopt(proof);
            if (verifier.cached().index().revokedSha256().contains(release.sha256()))
                throw new ShelfException(Failure.WITHDRAWN, "Release was withdrawn");
            verifier.locked(() -> {
                requireSupported(proof.index(), release);
                return null;
            });
            Installed installed = store.installed().get(release.id());
            Release expected = installed == null ? null : installed.current;
            checkDestination(release, expected);
            requireSpace(release.size());
            Path pending = Files.createTempFile(state, ".import-", ".tmp");
            try {
                try (var in = zip.getInputStream(zip.getEntry("packages/" + release.fileName()));
                     var out = Files.newOutputStream(pending, LinkOption.NOFOLLOW_LINKS)) {
                    CatalogueFiles.copyPackage(in, out, release, transfer);
                }
                publish(pending, release, expected, proof, transfer);
            } finally {
                Files.deleteIfExists(pending);
            }
            verifier.locked(() -> {
                cache.store(proof.index().official(release).cover(), cover);
                return null;
            });
        } catch (ZipException invalid) {
            throw new ShelfException(Failure.NOT_OFFICIAL, "Not an official download", 0, invalid);
        }
    }

    private static byte[] read(ZipFile zip, String name, int limit) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null) throw new IOException("Missing " + name);
        try (var in = zip.getInputStream(entry)) {
            byte[] bytes = in.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("Oversized " + name);
            return bytes;
        }
    }

    /** Keeps a dropped connection apart from a full disk. */
    private static InputStream network(CatalogueSource source, String name, long size) throws IOException {
        InputStream body;
        try {
            body = source.open(name, size);
        } catch (IOException failure) {
            throw offline(failure);
        }
        return new FilterInputStream(body) {
            @Override public int read() throws IOException {
                try { return super.read(); } catch (IOException failure) { throw offline(failure); }
            }
            @Override public int read(byte[] bytes, int offset, int length) throws IOException {
                try { return super.read(bytes, offset, length); } catch (IOException failure) { throw offline(failure); }
            }
        };
    }

    private static IOException offline(IOException failure) {
        boolean cancelled = failure instanceof InterruptedIOException && !(failure instanceof SocketTimeoutException);
        return cancelled || failure instanceof ShelfException ? failure
                : new ShelfException(Failure.OFFLINE, "Download failed", 0, failure);
    }

    private void requireSpace(long bytes) throws ShelfException {
        // Leave room for the receipt and the installed list as well.
        long missing = bytes + (1 << 20) - state.toFile().getUsableSpace();
        if (missing > 0) throw new ShelfException(Failure.NOT_ENOUGH_SPACE, "Not enough space", missing, null);
    }

    CatalogueDevice device() { return device; }

    boolean updates(Release next, Release current) { return store.updates(next, current); }

    /** Installed copies with the result of this boot's checks. */
    List<CatalogueStore.Checked> check() throws IOException {
        CatalogueFiles.requireSafePath(state);
        if (Files.notExists(state, LinkOption.NOFOLLOW_LINKS)) return List.of();
        return verifier.locked(() -> store.check(reserved));
    }

    /** IDs which belong to a built-in mod or one the player added. Those are never replaced. */
    synchronized Set<String> claimed() throws IOException {
        if (!manual) return reserved;
        var files = new HashMap<Path, Stamp>();
        if (Files.isDirectory(state.getParent())) try (var children = Files.list(state.getParent())) {
            for (Path file : children.filter(path -> path.toString().endsWith(".jar")).toList())
                files.put(file, Stamp.of(file));
        }
        if (!files.equals(claimedFiles)) {
            var ids = new HashSet<>(reserved);
            for (var entry : manualEntries())
                if (entry instanceof ModDescriptor descriptor) ids.add(descriptor.manifest().id());
            claimed = Set.copyOf(ids);
            claimedFiles = files;
        }
        return claimed;
    }

    private void checkDestination(Release release, Release expected) throws IOException {
        var installed = store.installed();
        var old = installed.get(release.id());
        boolean repair = old != null && verifier.official() && old.current.equals(release);
        if (old == null ? expected != null : !old.current.equals(expected) || !repair && !store.updates(release, old.current))
            throw new ShelfException(Failure.CHANGED, "Not a new installation or update");
        checkRepository(release, installed);
    }

    private List<ModCatalogEntry> manualEntries() {
        return manual ? new DefaultModRepositoryScanner().scan(state.getParent()) : List.of();
    }

    private static boolean conflict(ModCatalogEntry file, String id) {
        return file instanceof RepositoryScanFailure
                || file instanceof ModDescriptor descriptor && descriptor.manifest().id().equals(id);
    }

    private void checkRepository(Release release, Map<String, Installed> installed) throws IOException {
        if (!manual) return;
        var limits = CataloguePack.LIMITS;
        var files = manualEntries();
        int count = files.size() + installed.size() + (installed.containsKey(release.id()) ? 0 : 1);
        long bytes = release.size();
        for (Installed item : installed.values())
            if (!item.current.id().equals(release.id())) bytes += item.current.size();
        for (var file : files) {
            if (conflict(file, release.id())) throw new ShelfException(Failure.NOT_SUPPORTED, "Manual mod conflict");
            var info = Files.readAttributes(file.sourcePath(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (info.isRegularFile()) bytes += info.size();
        }
        if (count > limits.maxModJars() || bytes > limits.maxRepositoryValidationBytes())
            throw new IOException("Mod repository budget exceeded");
    }

    public void rollback(Release expected, Release previous) throws IOException {
        CatalogueFiles.requireSafePath(state);
        verifier.locked(() -> {
            var index = verifier.cached().index();
            // Going back to our own signed code needs no fresh list, so it works offline.
            if (!verifier.official() && expired(index) || reserved.contains(expected.id()) || !eligible(previous))
                throw new IOException("Rollback unavailable");
            checkRepository(previous, store.installed());
            store.rollback(expected, previous, index);
            return null;
        });
    }

    public void remove(Release expected) throws IOException {
        CatalogueFiles.requireSafePath(state);
        verifier.locked(() -> {
            // A newly installed manual or bundled mod may have claimed the ID. Reclaim only
            // the catalogue's own files in that case, leaving the other owner's settings alone.
            boolean shared = reserved.contains(expected.id())
                    || manualEntries().stream().anyMatch(file -> conflict(file, expected.id()));
            store.remove(expected, shared);
            return null;
        });
    }

    private static void checkCancelled() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Catalogue action cancelled");
    }
}
