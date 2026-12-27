package com.openggf.isolation;

import com.openggf.ContentImportService.SharedInstallStatus;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomManager;
import com.openggf.isolation.catalog.SessionCatalog;
import com.openggf.mods.marketplace.Ed25519SignatureProvider;
import com.openggf.mods.BundledModManifest;
import com.openggf.mods.BundledModSource;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.platform.StorageLocations;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Runs on the player I/O thread. A package is opaque even when bundled. Display text
 * comes from trusted metadata, a filename or the card that a worker made of a shared level.
 * A mod manifest is never read here.
 */
final class SessionLibrary implements AutoCloseable {
    enum Source { INCLUDED, LOCAL, INSTALLED, CATALOGUE, PICKED, WEBZONE }
    record Entry(Source origin, String id, String label, String version, boolean update, boolean unavailable,
                 SessionPlan.Artifact bundle, Path path, BundledModManifest.Listing display,
                 SessionCatalog.Listing selection, SharedLevelCard level) {
        Entry(Source origin, String id, String label, String version, boolean update, boolean unavailable,
              SessionPlan.Artifact bundle, Path path, BundledModManifest.Listing display, SessionCatalog.Listing selection) {
            this(origin, id, label, version, update, unavailable, bundle, path, display, selection, null);
        }
        SessionCatalog.Offer offer() { return selection == null ? null : selection.offer(); }
        boolean catalog() { return origin == Source.CATALOGUE || origin == Source.INSTALLED; }

        boolean sameInstallation(Entry next) {
            return !next.unavailable && origin == next.origin && id.equals(next.id) && version.equals(next.version)
                    && (selection == null || selection.orderedDigests().equals(next.selection.orderedDigests()))
                    && Objects.equals(path, next.path) && (bundle == null || bundle.sha256().equals(next.bundle.sha256()));
        }
    }
    record Listing(List<Entry> items, boolean configured, boolean rollback, List<RomIdentity> games,
                   CatalogueClient webZone, boolean packError) { }
    record Installation(Listing listing, Entry installed) { }
    private static final int FILES_PER_DIRECTORY = 256;

    private final StorageLocations storage;
    private final boolean external;
    private final Ed25519SignatureProvider signatures;
    private final Path imports;
    private final RomManager roms;
    private final PlayerPlatform player;
    private CatalogueClient webZone;
    private SessionCatalog catalog;

    SessionLibrary(PlayerPlatform player, RomManager roms) {
        this(player, roms, null);
    }

    SessionLibrary(PlayerPlatform player, RomManager roms, SessionCatalog catalog) {
        this.player = player;
        this.catalog = catalog;
        this.storage = player.storage();
        this.external = player.acceptsExternalPackages();
        this.signatures = player.catalogSignatures();
        this.imports = storage.files().toAbsolutePath().normalize().resolve("isolated-imports");
        this.roms = roms;
    }

    Listing list() throws IOException {
        List<Entry> items = new ArrayList<>();
        addIncluded(items);
        if (catalog == null) catalog = SessionCatalog.open(storage.files().toAbsolutePath().normalize(),
                storage.mods().toAbsolutePath().normalize(), signatures);
        var games = SessionPlan.GAMES.stream().filter(roms::isLogicalRomAvailable).toList();
        if (!external) return new Listing(List.copyOf(items), false, false, games, null, false);
        var reserved = items.stream().map(Entry::id).collect(java.util.stream.Collectors.toUnmodifiableSet());
        var webZone = CatalogueClient.forSessions(storage.files().toAbsolutePath().normalize(), reserved,
                player.catalogueFeed(), player.allowsCatalogueProperties(),
                (file, expected) -> DataPackCheck.verify(player.sessionLauncher(), file, expected));
        boolean packError = false;
        if (webZone != null) {
            try {
                for (var release : webZone.sessionPacks()) {
                    var pin = SessionPlan.Artifact.dataPack(release, () -> webZone.openSessionPack(release));
                    items.add(new Entry(Source.WEBZONE, release.id(), clean(release.name()), release.version(),
                            false, false, pin, null, null, null));
                }
            } catch (IOException invalidStore) {
                // Never trust an unreadable receipt. Keep independent sources usable.
                packError = true;
            }
        }
        this.webZone = webZone;
        addFiles(storage.mods(), items);
        addFiles(imports, items);
        for (var row : catalog.listings()) {
            var item = row.item();
            boolean unsupported = row.offer() != null && row.offer().includesCode() && !player.acceptsCreatorCode();
            if (unsupported && !item.installed()) continue;
            items.add(new Entry(item.installed() ? Source.INSTALLED : Source.CATALOGUE, item.id(),
                    clean(item.name()), item.version(), item.update() && !unsupported, item.unavailable(), null, null,
                    null, unsupported ? new SessionCatalog.Listing(item, null, row.orderedDigests()) : row));
        }
        return new Listing(List.copyOf(items), catalog.configured(), catalog.canRollback(), games, webZone, packError);
    }

    private void addIncluded(List<Entry> entries) throws IOException {
        var resources = SessionLibrary.class.getClassLoader();
        try (var in = resources.getResourceAsStream(BundledModManifest.RESOURCE)) {
            if (in == null) return;
            var manifest = BundledModManifest.parse(in.readNBytes(BundledModManifest.MAX_MANIFEST_BYTES + 1));
            for (var mod : manifest.mods()) {
                String name = BundledModManifest.EMBEDDED_PREFIX + mod.file();
                SessionPlan.Artifact bundle = new SessionPlan.Artifact(mod.size(), mod.sha256(), () -> {
                    InputStream embedded = resources.getResourceAsStream(name);
                    if (embedded != null) return embedded;
                    Path dir = BundledModSource.installDirectory().orElseThrow(IOException::new)
                            .resolve(BundledModSource.BUNDLED_DIRECTORY);
                    return Files.newInputStream(dir.resolve(mod.file()), LinkOption.NOFOLLOW_LINKS);
                });
                String label = mod.listing() == null ? mod.id().replace('-', ' ') : clean(mod.listing().name());
                entries.add(new Entry(Source.INCLUDED, mod.id(), label,
                        mod.version().toString(), false, false, bundle, null, mod.listing(), null));
            }
        }
    }

    private static void addFiles(Path dir, List<Entry> entries) throws IOException {
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return;
        try (var files = Files.list(dir)) {
            for (var path : files.limit(2048).filter(SessionLibrary::packageName)
                    .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .sorted(Comparator.comparing(Path::getFileName)).limit(FILES_PER_DIRECTORY).toList()) {
                entries.add(known(local(path, Source.LOCAL)));
            }
        }
    }

    private static boolean packageName(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".jar") || name.endsWith(".ggfmod");
    }

    static Entry local(Path path, Source source) {
        if (!packageName(path)) throw new IllegalArgumentException("Choose a mod package");
        String name = path.getFileName().toString();
        String label = name.replaceFirst("^[0-9a-f]{64}-", "");
        return new Entry(source, name, clean(label), "", false, false, null, path, null, null);
    }

    /** Adds what a worker once said of this file, if it is a shared level that this library keeps. */
    private static Entry known(Entry file) {
        Path note = note(file.path());
        if (!Files.isRegularFile(note, LinkOption.NOFOLLOW_LINKS) || !file.id().matches("[a-f0-9]{64}-.+")) return file;
        try (var in = new DataInputStream(new ByteArrayInputStream(readNote(note)))) {
            var card = SharedLevelCard.read(in, file.id().substring(0, 64));
            return new Entry(file.origin(), file.id(), card.title(), "", false, false, null, file.path(), null, null, card);
        } catch (IOException unreadable) {
            return file; // Still playable like any other package.
        }
    }

    private static byte[] readNote(Path note) throws IOException {
        try (var in = Files.newInputStream(note, LinkOption.NOFOLLOW_LINKS)) {
            return in.readNBytes(SharedLevelCard.MAX_BYTES);
        }
    }

    private static Path note(Path file) { return file.resolveSibling(file.getFileName() + ".level"); }

    /** What adding this level would do. The library keeps one version of a level, as the mods folder does. */
    static SharedInstallStatus status(Listing listing, SharedLevelCard card) {
        var status = SharedInstallStatus.NEW;
        for (var entry : listing.items()) {
            if (entry.level() == null) {
                if (entry.origin() != Source.LOCAL && entry.origin() != Source.CATALOGUE && entry.id().equals(card.modId()))
                    return SharedInstallStatus.CONFLICT_NON_EDITOR;
            } else if (entry.level().modId().equals(card.modId())) {
                if (entry.level().sha256().equals(card.sha256())) return SharedInstallStatus.SAME_BYTES;
                status = SharedInstallStatus.UPDATE_AVAILABLE;
            }
        }
        return status;
    }

    /** Keeps a shared level that a worker described, in the place of an older version of it. */
    Entry add(Path file, SharedLevelCard card) throws IOException {
        var before = list();
        if (status(before, card) == SharedInstallStatus.CONFLICT_NON_EDITOR) throw new IOException("Another mod has this ID");
        var picked = local(file, Source.PICKED);
        if (!SessionPlan.Artifact.local(file).sha256().equals(card.sha256())) throw new IOException("Package changed since inspection");
        var kept = install(picked).installed();
        var bytes = new ByteArrayOutputStream();
        card.write(new DataOutputStream(bytes));
        Path staging = Files.createTempFile(imports, ".incoming-", ".tmp");
        try {
            Files.write(staging, bytes.toByteArray(), LinkOption.NOFOLLOW_LINKS);
            Files.move(staging, note(kept.path()), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(staging);
        }
        for (var old : before.items()) {
            if (old.level() != null && old.level().modId().equals(card.modId()) && !old.path().equals(kept.path())
                    && removable(old)) uninstall(old);
        }
        return known(kept);
    }

    static String clean(String text) {
        return text.replaceAll("[\\p{Cc}\\p{Cf}]", " ").strip();
    }

    Installation install(Entry entry) throws IOException {
        if (!external || entry.unavailable() && !entry.update()) throw new IOException("Unavailable");
        if (entry.catalog()) {
            catalog.installOrUpdate(entry.id(), player.requiresMarketplaceCheck()
                    ? pins -> DataPackCheck.marketplace(player.sessionLauncher(), pins) : null);
            Listing result = list();
            return new Installation(result, result.items().stream()
                    .filter(item -> item.origin() == Source.INSTALLED && item.id().equals(entry.id()))
                    .findFirst().orElseThrow(IOException::new));
        }
        if (entry.origin() != Source.PICKED) throw new IOException("Invalid source");
        var selected = SessionPlan.Artifact.local(entry.path());
        checkRevocations(List.of(selected));
        Files.createDirectories(imports);
        if (!Files.isDirectory(imports, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid imports");
        String name = entry.label().replaceAll("[^a-zA-Z0-9_.-]", "_");
        if (name.length() > 128) name = name.substring(name.length() - 128);
        Path destination = imports.resolve(selected.sha256() + "-" + name);
        // Never silently install a package past the browsing limit.
        if (!Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
            try (var existing = Files.list(imports)) {
                if (existing.filter(SessionLibrary::packageName).limit(FILES_PER_DIRECTORY).count() >= FILES_PER_DIRECTORY) {
                    throw new IOException("Import store full");
                }
            }
        }
        Path staging = Files.createTempFile(imports, ".incoming-", ".tmp");
        try {
            try (var in = selected.source().open(); var out = Files.newOutputStream(staging, LinkOption.NOFOLLOW_LINKS,
                    java.nio.file.StandardOpenOption.WRITE)) {
                byte[] buffer = new byte[65536];
                long left = selected.size();
                while (left > 0) {
                    int n = in.read(buffer, 0, (int) Math.min(left, buffer.length));
                    if (n <= 0) throw new IOException("Short file");
                    out.write(buffer, 0, n);
                    left -= n;
                }
                if (in.read() != -1) throw new IOException("Package grew during import");
            }
            if (!SessionPlan.Artifact.local(staging).sha256().equals(selected.sha256())) {
                throw new IOException("Package changed during import");
            }
            Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(staging);
        }
        Listing result = list();
        return new Installation(result, result.items().stream().filter(item -> destination.equals(item.path()))
                .findFirst().orElseThrow(IOException::new));
    }

    boolean removable(Entry entry) {
        return entry.origin() == Source.WEBZONE || entry.origin() == Source.INSTALLED || (entry.origin() == Source.LOCAL
                && imports.equals(entry.path().getParent()) && entry.id().matches("[a-f0-9]{64}-[a-zA-Z0-9_.-]+"));
    }

    void uninstall(Entry entry) throws IOException {
        if (!removable(entry)) throw new IOException("Not managed");
        if (entry.origin() == Source.INSTALLED) catalog.uninstall(entry.id());
        else if (entry.origin() == Source.WEBZONE) webZone.remove(entry.bundle().dataPack());
        else if (Files.isDirectory(imports, LinkOption.NOFOLLOW_LINKS)) {
            Files.deleteIfExists(entry.path());
            Files.deleteIfExists(note(entry.path()));
        }
    }

    void refresh() throws IOException { catalog.refresh(); }
    void rollback() throws IOException { catalog.rollback(); }
    void releaseTrial() { if (catalog != null) catalog.releaseTrial(); }
    @Override public void close() { if (catalog != null) catalog.close(); }

    void checkRevocations(Iterable<SessionPlan.Artifact> artifacts) throws IOException {
        catalog.checkRevocations(artifacts);
        var withdrawn = CatalogueClient.sessionWithdrawals(storage.files(), webZone);
        for (var artifact : artifacts) {
            if (withdrawn.contains(artifact.sha256())) throw new IOException("Package has been withdrawn");
        }
    }

    /** Pairing and permission prompts may outlive either catalogue's last accepted revision. */
    SessionLauncher launcher(SessionPlan plan) {
        var launcher = player.sessionLauncher();
        if (launcher == null) return null;
        return () -> {
            checkRevocations(plan.artifacts());
            return launcher.launch();
        };
    }

    SessionPlan prepare(List<Entry> chosen, List<RomIdentity> grants, boolean hub, boolean trial) throws IOException {
        var packages = new LinkedHashMap<String, SessionPlan.Artifact>();
        for (Entry entry : chosen) {
            if (entry.unavailable() || (!external && entry.origin() != Source.INCLUDED)) {
                throw new IOException("Package unavailable");
            }
            if (entry.catalog()) {
                if (trial && chosen.size() > 1) throw new IOException("Trial requires one catalogue selection");
                if (!trial && entry.origin() == Source.CATALOGUE) throw new IOException("Package is not installed");
                var pins = catalog.prepare(entry.selection());
                if (trial && player.requiresMarketplaceCheck()) DataPackCheck.marketplace(player.sessionLauncher(), pins);
                for (var pin : pins) {
                    var previous = packages.get(pin.sha256());
                    if (previous != null && previous.expectedCode() != null
                            && !previous.expectedCode().equals(pin.expectedCode())) throw new IOException("Conflicting package modes");
                    if (previous == null || previous.expectedCode() == null) packages.put(pin.sha256(), pin);
                }
            } else if (entry.origin() == Source.WEBZONE) {
                var pin = entry.bundle();
                // A group may also name these bytes as a loose package. Always enforce the data-only contract.
                try (var ignored = webZone.openSessionPack(pin.dataPack())) {
                    var previous = packages.put(pin.sha256(), pin);
                    if (previous != null && Boolean.TRUE.equals(previous.expectedCode())) throw new IOException("Conflicting package modes");
                }
            } else {
                var pin = entry.bundle() != null ? entry.bundle() : SessionPlan.Artifact.local(entry.path());
                if (removable(entry) && !entry.id().startsWith(pin.sha256() + "-")) throw new IOException("Modified file");
                packages.putIfAbsent(pin.sha256(), pin);
            }
        }
        checkRevocations(packages.values());
        var cartridges = new ArrayList<SessionPlan.Cartridge>();
        for (var grant : grants) cartridges.add(new SessionPlan.Cartridge(grant, roms.openLogicalRom(grant)));
        return new SessionPlan(List.copyOf(packages.values()), cartridges, hub);
    }
}
