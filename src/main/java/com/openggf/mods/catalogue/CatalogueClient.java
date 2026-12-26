package com.openggf.mods.catalogue;

import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.ModApiVersion;
import com.openggf.mods.ModCatalogEntry;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.RepositoryScanFailure;
import com.openggf.mods.VersionRange;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.image.PixelImage;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A single pinned, opt-in catalogue. Only scanInstalled runs at boot, entirely offline.
 * Discovery, preview and package requests are separate worker operations.
 */
public final class CatalogueClient {
    public static final String URL_PROPERTY = "openggf.catalogue.url";
    public static final String KEY_PROPERTY = "openggf.catalogue.key";
    public static final String DIRECTORY_PROPERTY = "openggf.catalogue.directory";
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
                        new CatalogueVerifier(feed.verifies()::test, state), Clock.systemUTC(), reserved, manual, worker);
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
            var key = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(pin)));
            var source = url.isEmpty() ? CatalogueSource.directory(Path.of(directory)) : CatalogueSource.https(url);
            return new CatalogueClient(state, source, new CatalogueVerifier(key, state), Clock.systemUTC(), reserved, manual, worker);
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

    CatalogueClient(Path state, CatalogueSource source, CatalogueVerifier verifier, Clock clock,
                    Set<String> reserved, boolean manual) {
        this(state, source, verifier, clock, reserved, manual, null);
    }

    private CatalogueClient(Path state, CatalogueSource source, CatalogueVerifier verifier, Clock clock,
                            Set<String> reserved, boolean manual, PackageCheck worker) {
        this.state = state;
        this.source = source;
        this.verifier = verifier;
        this.worker = worker;
        this.store = new CatalogueStore(state, verifier, worker);
        this.cache = new PreviewCache(state);
        this.clock = clock;
        this.reserved = Set.copyOf(reserved);
        this.manual = manual;
    }

    /** A manual copy of the very same bytes remains under the player's control. */
    public boolean owns(ModDescriptor descriptor) {
        return state.resolve(descriptor.sha256() + ".jar").equals(descriptor.sourcePath());
    }

    public List<ModCatalogEntry> scanInstalled() {
        if (worker != null) throw new IllegalStateException("The player cannot scan pack archives");
        try {
            CatalogueFiles.requireSafePath(state);
            if (Files.notExists(state, LinkOption.NOFOLLOW_LINKS)) return List.of();
            return verifier.locked(() -> store.scan(reserved));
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
        return CatalogueVerifier.locked(state, () -> client == null
                ? CatalogueVerifier.withdrawals(state) : client.verifier.sessionWithdrawals());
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
                byte[] bytes = source.read(CatalogueVerifier.INDEX, ModCatalogue.MAX_BYTES);
                byte[] signature = source.read(CatalogueVerifier.SIGNATURE, 64);
                checkCancelled();
                if (downloading.getAndSet(false)) accepted = verifier.accept(bytes, signature, clock.instant());
            } catch (IOException failure) {
                checkCancelled();
                LOG.log(Level.FINE, "Catalogue refresh failed, checking the signed cache", failure);
            }
            return shelf(accepted == null);
        }
    }

    public Shelf shelf(boolean offline) throws IOException {
        CatalogueFiles.directory(state);
        return verifier.locked(() -> {
            var usage = cache.usage();
            var index = Files.notExists(state.resolve("last-accepted"), LinkOption.NOFOLLOW_LINKS)
                    ? null : verifier.cached().index();
            return new Shelf(index, store.installed(), reserved, offline, index == null || expired(index),
                    usage.bytes(), usage.limitMiB());
        });
    }

    private ModCatalogue listed(Screenshot shot) throws IOException {
        var index = verifier.cached().index();
        if (index.listings().stream().noneMatch(listing -> listing.screenshots().contains(shot)))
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
        if (expired(accepted.index()) || !accepted.index().releases().contains(release) || !eligible(release)
                || reserved.contains(release.id()))
            throw new IOException("Release is no longer eligible");
        return accepted;
    }

    /** The exact version shown in the confirmation must still match when committing. */
    public void install(Release release, Release expected) throws IOException {
        current(release);
        checkDestination(release, expected);
        Path pending = Files.createTempFile(state, ".download-", ".tmp");
        try {
            try (var in = source.open("packages/" + release.fileName(), release.size());
                 var out = Files.newOutputStream(pending, LinkOption.NOFOLLOW_LINKS)) {
                CatalogueFiles.copyPackage(in, out, release);
            }
            store.checkInstall(pending, release);
            verifier.locked(() -> {
                checkCancelled();
                checkDestination(release, expected);
                store.publish(pending, release, expected, current(release));
                return null;
            });
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    private void checkDestination(Release release, Release expected) throws IOException {
        var installed = store.installed();
        var old = installed.get(release.id());
        if (old == null ? expected != null : !old.current.equals(expected) || !old.updateAvailable(release))
            throw new IOException("Not a new installation or update");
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
            if (conflict(file, release.id())) throw new IOException("Manual mod conflict");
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
            if (expired(index) || reserved.contains(expected.id()) || !eligible(previous))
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
