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
import com.openggf.mods.marketplace.ModShelf.Version;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.image.PixelImage;
import com.openggf.version.AppVersion;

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
    /**
     * Mods which only ever come with the game. Rooms and verifiers compare the engine build, not the mod, so
     * another Time Attack in the same build could change online results without anyone noticing.
     */
    public static final Set<String> GAME_ONLY = Set.of("time-attack");
    private static final String OFFICIAL = "openggf.marketplace.";
    private static final String WEBZONE = "/META-INF/openggf/webzone-catalogue.properties";
    private static final String PUBLIC_URL = "PUBLIC_MOD_CATALOGUE_URL";
    private static final String PUBLIC_KEY = "PUBLIC_MOD_CATALOGUE_KEY";
    private static final String OFFICIAL_PINS = "/META-INF/openggf/marketplace.properties";
    private static final Logger LOG = Logger.getLogger(CatalogueClient.class.getName());
    private final Path state;
    private final CatalogueSource source;
    private final CatalogueVerifier verifier;
    private static final String TOLD = "held-back-told.txt";
    private final CatalogueStore store;
    private final PreviewCache cache;
    private final Clock clock;
    private final Set<String> reserved;
    private final boolean manual;
    private final CatalogueDevice device;
    private final Map<String, Version> builtIn;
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
                        CatalogueDevice.current(), worker, Map.of());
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
                    CatalogueDevice.current(), worker, Map.of());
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

    /** Whether this build was made to rehearse the marketplace. Every other build knows one marketplace only. */
    static boolean marketTest = AppVersion.engineBuild().marketTest();

    /**
     * The marketplace for OpenGGF's own signed mods, or null while this build's settings for it are empty.
     * Any build can turn it off with an empty address. Only a build made for rehearsals, which says so in its
     * version, reads other settings. They replace all of its own, so test keys never mix with a real feed.
     */
    public static CatalogueClient official(Path mods, Set<String> reserved, boolean manual) {
        Path state = mods.resolve(".official");
        var host = PlatformRuntime.host();
        var feed = host == null ? null : host.marketplaceFeed();
        if (feed == null && !manual) return null;
        try {
            if (feed != null) return new CatalogueClient(state,
                    CatalogueSource.market(feed.url(), String.join(",", feed.redirectHosts())),
                    new CatalogueVerifier(feed.list()::test, feed.code()::test, state), Clock.systemUTC(), reserved, manual);
            return rehearsal(mods, reserved, officialSettings());
        } catch (IllegalArgumentException | IOException invalid) {
            LOG.log(Level.WARNING, "Invalid official marketplace configuration. Its mods stay off.", invalid);
            return null;
        }
    }

    /**
     * A marketplace with exactly these settings, for the tools which check a feed before it is published.
     *
     * @return null when they are all empty
     */
    public static CatalogueClient rehearsal(Path mods, Set<String> reserved, Properties settings) {
        Path state = mods.resolve(".official");
        String url = settings.getProperty("url", "").strip(), directory = settings.getProperty("directory", "").strip();
        String listKeys = settings.getProperty("listKeys", "").strip(), codeKeys = settings.getProperty("codeKeys", "").strip();
        if (url.isEmpty() && directory.isEmpty() && listKeys.isEmpty() && codeKeys.isEmpty()) return null;
        if (url.isEmpty() == directory.isEmpty() || listKeys.isEmpty() || codeKeys.isEmpty())
            throw new IllegalArgumentException("Expected one official source, a list key and a code key");
        String hosts = settings.getProperty("redirectHosts", "").strip();
        var source = url.isEmpty() ? CatalogueSource.directory(Path.of(directory))
                : CatalogueSource.market(url, hosts);
        return new CatalogueClient(state, source, new CatalogueVerifier(anyOf(listKeys), anyOf(codeKeys), state),
                Clock.systemUTC(), reserved, true);
    }

    private static CatalogueVerifier.Key anyOf(String keys) {
        var pinned = new ArrayList<CatalogueVerifier.Key>();
        try {
            for (String key : keys.split(",")) pinned.add(CatalogueVerifier.ed25519(publicKey(key)));
        } catch (GeneralSecurityException invalid) {
            throw new IllegalArgumentException("Invalid marketplace key", invalid);
        }
        return CatalogueVerifier.anyOf(pinned);
    }

    /**
     * The same marketplace for the release check of a packaged game, or null while this build has none.
     *
     * @param url another address for the same list, or null. The keys are always this build's
     */
    public static CatalogueClient officialAt(Path mods, String url) throws IOException {
        if (!marketTest && List.of("url", "directory", "listKeys", "codeKeys", "redirectHosts").stream()
                .anyMatch(name -> System.getProperty(OFFICIAL + name) != null))
            throw new IllegalArgumentException("This build only takes its own marketplace settings");
        var settings = officialSettings();
        if (url != null && !settings.getProperty("listKeys", "").isBlank()) {
            settings.remove("directory");
            settings.setProperty("url", url);
        }
        return rehearsal(mods, Set.of(), settings);
    }

    private static Properties officialSettings() throws IOException {
        var settings = new Properties();
        for (String name : List.of("url", "directory", "listKeys", "codeKeys", "redirectHosts")) {
            String value = System.getProperty(OFFICIAL + name);
            if (value != null) settings.setProperty(name, value);
        }
        if (!marketTest) {
            if (settings.equals(Map.of("url", ""))) return settings;
            if (!settings.isEmpty()) LOG.warning("This build ignores openggf.marketplace settings other than an empty address");
            settings.clear();
        }
        if (settings.isEmpty()) try (var stream = CatalogueClient.class.getResourceAsStream(OFFICIAL_PINS)) {
            if (stream != null) settings.load(stream);
        }
        return settings;
    }

    private static PublicKey publicKey(String spki) throws GeneralSecurityException {
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(spki)));
    }

    CatalogueClient(Path state, CatalogueSource source, CatalogueVerifier verifier, Clock clock,
                    Set<String> reserved, boolean manual) {
        this(state, source, verifier, clock, reserved, manual, CatalogueDevice.current());
    }

    CatalogueClient(Path state, CatalogueSource source, CatalogueVerifier verifier, Clock clock,
                    Set<String> reserved, boolean manual, CatalogueDevice device) {
        this(state, source, verifier, clock, reserved, manual, device, null, Map.of());
    }

    private CatalogueClient(Path state, CatalogueSource source, CatalogueVerifier verifier, Clock clock,
                            Set<String> reserved, boolean manual, CatalogueDevice device, PackageCheck worker,
                            Map<String, Version> builtIn) {
        this.device = device;
        this.worker = worker;
        this.builtIn = Map.copyOf(builtIn);
        this.state = state;
        this.source = source;
        this.verifier = verifier;
        this.store = new CatalogueStore(state, verifier, device, worker, builtIn);
        this.cache = new PreviewCache(state);
        this.clock = clock;
        var refused = new HashSet<>(reserved);
        if (verifier.official()) refused.addAll(GAME_ONLY);
        this.reserved = Set.copyOf(refused);
        this.manual = manual;
    }

    /**
     * The same marketplace in a game which carries these mods itself. A newer signed version may be downloaded
     * over one of them, and the game's own copy is back when that version is removed or cannot be used.
     */
    public CatalogueClient withBuiltIn(Map<String, Version> mods) {
        return new CatalogueClient(state, source, verifier, clock, reserved, manual, device, worker, mods);
    }

    /** The version inside the game, or null. */
    Version builtIn(String id) { return builtIn.get(id); }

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
            var usage = usage();
            var accepted = verifier.last();
            var index = accepted == null ? null : accepted.index();
            var receipts = store.receipts();
            if (accepted != null) receipts.add(CatalogueFiles.sha256(accepted.signed()));
            verifier.retain(receipts);
            return new Shelf(index, store.installed(), reserved, offline, index == null || expired(index),
                    usage.bytes(), usage.limitMiB());
        });
    }

    /** Pictures are extras: a folder of them which can't be read hides no mod. */
    private PreviewCache.Usage usage() {
        try {
            return cache.usage();
        } catch (IOException | SecurityException failure) {
            LOG.log(Level.WARNING, "Cannot read the saved mod pictures", failure);
            return new PreviewCache.Usage(PreviewCache.DEFAULT_MIB, 0);
        }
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

    /** Whether the saved list has any of these for this device. With no list to ask, it might. */
    boolean mayOffer(List<String> ids) {
        try {
            if (Files.notExists(state, LinkOption.NOFOLLOW_LINKS)) return true;
            var last = verifier.locked(verifier::last);
            return last == null || ids.stream().map(last.index()::release)
                    .anyMatch(release -> release != null && device.runs(last.index(), release));
        } catch (IOException unknown) {
            return true;
        }
    }

    /** Whether the saved list has this mod, for any device. */
    boolean lists(String id) {
        try {
            if (Files.notExists(state, LinkOption.NOFOLLOW_LINKS)) return false;
            var last = verifier.locked(verifier::last);
            return last != null && last.index().release(id) != null;
        } catch (IOException unknown) {
            return false;
        }
    }

    /** The held-back mods this player has been told about. A damaged note only means telling them again. */
    Set<String> told() {
        try {
            Path note = state.resolve(TOLD);
            return Files.exists(note, LinkOption.NOFOLLOW_LINKS) ? Set.copyOf(Files.readAllLines(note)) : Set.of();
        } catch (IOException | IllegalArgumentException damaged) {
            return Set.of();
        }
    }

    void tell(List<String> ids) throws IOException {
        var all = new java.util.TreeSet<>(told());
        all.addAll(ids);
        Files.createDirectories(state);
        CatalogueFiles.atomicWrite(state.resolve(TOLD), String.join("\n", all).getBytes(java.nio.charset.StandardCharsets.UTF_8));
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
     * A hand-installed mod counts as installed: the next start compares its version.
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
            var own = builtIn.get(id);
            if (own != null && SemanticVersion.parse(own.number()).compareTo(lowest) >= 0) continue;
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
            CatalogueFiles.tidy(pending);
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
     * Opens an official download saved as a file: a ZIP holding the signed list, and one or more of its packages
     * with their covers, under the names the feed uses. It needs no connection, and its list may have expired.
     */
    Download open(Path file) throws IOException {
        // Before the ZIP reader sees it: that one reads the whole directory of a file into memory.
        if (Files.size(file) > ModCatalogue.MAX_DOWNLOAD_BYTES)
            throw new ShelfException(Failure.NOT_OFFICIAL, "Larger than any official download");
        ZipFile zip;
        try {
            zip = new ZipFile(file.toFile());
        } catch (ZipException invalid) {
            throw refused(startsWithList(file), invalid);
        }
        try {
            return new Download(zip);
        } catch (IOException | RuntimeException failure) {
            zip.close();
            throw failure;
        }
    }

    /** @param ours whether the refused file looks like one of our downloads. It only chooses what the player reads. */
    private static ShelfException refused(boolean ours, IOException cause) {
        return ours ? new ShelfException(Failure.BAD_DOWNLOAD, "Damaged official download", 0, cause)
                : new ShelfException(Failure.NOT_OFFICIAL, "Not an official download", 0, cause);
    }

    /** One of our downloads which was cut short is no longer a ZIP, but the list is its first file. */
    private static boolean startsWithList(Path file) throws IOException {
        int name = 30; // A ZIP's first name follows its fixed header.
        try (var in = Files.newInputStream(file)) {
            byte[] start = in.readNBytes(name + CatalogueVerifier.INDEX.length());
            return start.length > name && start[0] == 'P' && start[1] == 'K' && CatalogueVerifier.INDEX.equals(
                    new String(start, name, start.length - name, java.nio.charset.StandardCharsets.ISO_8859_1));
        }
    }

    final class Download implements AutoCloseable {
        private final ZipFile zip;
        private final CatalogueVerifier.Receipt proof;
        private final Map<Release, byte[]> covers = new java.util.LinkedHashMap<>();
        private final List<Release> wanted;

        private Download(ZipFile zip) throws IOException {
            this.zip = zip;
            try {
                if (zip.size() > 2 + 2 * ModCatalogue.MAX_RELEASES) throw new IOException("Too many files in the download");
                var names = zip.stream().map(ZipEntry::getName).collect(java.util.stream.Collectors.toSet());
                proof = verifier.imported(read(zip, CatalogueVerifier.INDEX, ModCatalogue.MAX_BYTES),
                        read(zip, CatalogueVerifier.SIGNATURE, 64));
                var expected = new HashSet<>(Set.of(CatalogueVerifier.INDEX, CatalogueVerifier.SIGNATURE));
                for (Release release : proof.index().releases()) {
                    if (!names.contains("packages/" + release.fileName())) continue;
                    Screenshot picture = proof.index().official(release).cover();
                    byte[] cover = read(zip, "previews/" + picture.fileName(), picture.size());
                    CatalogueFiles.image(cover, picture);
                    covers.put(release, cover);
                    expected.addAll(List.of("packages/" + release.fileName(), "previews/" + picture.fileName()));
                }
                if (covers.isEmpty() || !names.equals(expected) || zip.size() != names.size())
                    throw new IOException("Unexpected files in the download");
            } catch (IOException invalid) {
                throw refused(zip.getEntry(CatalogueVerifier.INDEX) != null
                        && zip.getEntry(CatalogueVerifier.SIGNATURE) != null, invalid);
            }
            CatalogueFiles.directory(state);
            verifier.adopt(proof);
            // Someone who chose one mod is told why it can't be had. Of many, take the ones which add something.
            wanted = covers.size() == 1 ? List.copyOf(covers.keySet()) : useful();
        }

        private List<Release> useful() throws IOException {
            var withdrawn = verifier.cached().index().revokedSha256();
            var usable = byId(store.check(reserved));
            var useful = new java.util.ArrayList<Release>();
            for (Release release : covers.keySet()) {
                var have = usable.get(release.id());
                if (!withdrawn.contains(release.sha256()) && device.runs(proof.index(), release)
                        && !claimed().contains(release.id()) && store.beatsBuiltIn(release)
                        && (have == null || store.updates(release, have.release())
                        || !(have.entry() instanceof ModDescriptor) && have.release().equals(release)))
                    useful.add(release);
            }
            return List.copyOf(useful);
        }

        /** The ones to install, in the list's order. */
        List<Release> wanted() { return wanted; }

        void install(Release release, Transfer transfer) throws IOException {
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
                } catch (ZipException invalid) {
                    throw refused(true, invalid);
                }
                publish(pending, release, expected, proof, transfer);
            } finally {
                CatalogueFiles.tidy(pending);
            }
            // The mod is installed now, whatever becomes of its picture.
            try {
                verifier.locked(() -> {
                    cache.store(proof.index().official(release).cover(), covers.get(release));
                    return null;
                });
            } catch (IOException | SecurityException failure) {
                LOG.log(Level.WARNING, "Cannot save the picture of " + release.id(), failure);
            }
        }

        @Override public void close() throws IOException { zip.close(); }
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

    boolean beatsBuiltIn(Release release) { return store.beatsBuiltIn(release); }

    /** Installed copies with the result of this boot's checks. */
    List<CatalogueStore.Checked> check() throws IOException {
        CatalogueFiles.requireSafePath(state);
        if (Files.notExists(state, LinkOption.NOFOLLOW_LINKS)) return List.of();
        return verifier.locked(() -> store.check(reserved));
    }

    /** IDs which belong to a mod the player added. Those are never replaced. */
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
        if (!store.beatsBuiltIn(release)) throw new ShelfException(Failure.CHANGED, "The built-in version is as new");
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
            boolean shared = reserved.contains(expected.id()) || builtIn.containsKey(expected.id())
                    || manualEntries().stream().anyMatch(file -> conflict(file, expected.id()));
            store.remove(expected, shared);
            return null;
        });
    }

    private static void checkCancelled() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Catalogue action cancelled");
    }
}
