package com.openggf.isolation;

import com.openggf.data.RomIdentity;
import com.openggf.data.RomManager;
import com.openggf.isolation.catalog.SessionCatalog;
import com.openggf.mods.marketplace.Ed25519SignatureProvider;
import com.openggf.mods.BundledModManifest;
import com.openggf.mods.BundledModSource;
import com.openggf.platform.StorageLocations;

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

/**
 * Runs on the player I/O thread. A package is opaque even when bundled. Display text
 * comes from trusted metadata or a filename. A mod manifest is never read here.
 */
final class SessionLibrary implements AutoCloseable {
    enum Source { INCLUDED, LOCAL, INSTALLED, CATALOGUE, PICKED }
    record Entry(Source origin, String id, String label, String version, boolean update, boolean revoked,
                 SessionPlan.Artifact bundle, Path path) {
        boolean catalog() { return origin == Source.CATALOGUE || origin == Source.INSTALLED; }
    }
    record Listing(List<Entry> items, boolean configured, boolean rollback, List<RomIdentity> games) { }
    record Installation(Listing listing, Entry installed) { }
    private static final int FILES_PER_DIRECTORY = 256;

    private final StorageLocations storage;
    private final boolean external;
    private final Ed25519SignatureProvider signatures;
    private final Path imports;
    private final RomManager roms;
    private SessionCatalog catalog;

    SessionLibrary(PlayerPlatform player, RomManager roms) {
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
        if (!external) return new Listing(List.copyOf(items), false, false, games);
        addFiles(storage.mods(), items);
        addFiles(imports, items);
        for (var item : catalog.list()) {
            items.add(new Entry(item.installed() ? Source.INSTALLED : Source.CATALOGUE, item.id(),
                    clean(item.name()), item.version(), item.update(), item.revoked(), null, null));
        }
        return new Listing(List.copyOf(items), catalog.configured(), catalog.canRollback(), games);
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
                entries.add(new Entry(Source.INCLUDED, mod.id(), mod.id().replace('-', ' '),
                        mod.version().toString(), false, false, bundle, null));
            }
        }
    }

    private static void addFiles(Path dir, List<Entry> entries) throws IOException {
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return;
        try (var files = Files.list(dir)) {
            for (var path : files.limit(2048).filter(SessionLibrary::packageName)
                    .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .sorted(Comparator.comparing(Path::getFileName)).limit(FILES_PER_DIRECTORY).toList()) {
                entries.add(local(path, Source.LOCAL));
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
        return new Entry(source, name, clean(label), "", false, false, null, path);
    }

    private static String clean(String text) {
        return text.replaceAll("[\\p{Cc}\\p{Cf}]", " ").strip();
    }

    Installation install(Entry entry) throws IOException {
        if (!external || entry.revoked() && !entry.update()) throw new IOException("Unavailable");
        if (entry.catalog()) {
            catalog.installOrUpdate(entry.id());
            Listing result = list();
            return new Installation(result, result.items().stream()
                    .filter(item -> item.origin() == Source.INSTALLED && item.id().equals(entry.id()))
                    .findFirst().orElseThrow(IOException::new));
        }
        if (entry.origin() != Source.PICKED) throw new IOException("Invalid source");
        var selected = SessionPlan.Artifact.local(entry.path());
        catalog.checkRevocations(List.of(selected));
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
        return entry.origin() == Source.INSTALLED || (entry.origin() == Source.LOCAL
                && imports.equals(entry.path().getParent()) && entry.id().matches("[a-f0-9]{64}-[a-zA-Z0-9_.-]+"));
    }

    void uninstall(Entry entry) throws IOException {
        if (!removable(entry)) throw new IOException("Not managed");
        if (entry.origin() == Source.INSTALLED) catalog.uninstall(entry.id());
        else if (Files.isDirectory(imports, LinkOption.NOFOLLOW_LINKS)) Files.deleteIfExists(entry.path());
    }

    void refresh() throws IOException { catalog.refresh(); }
    void rollback() throws IOException { catalog.rollback(); }
    void releaseTrial() { if (catalog != null) catalog.releaseTrial(); }
    @Override public void close() { if (catalog != null) catalog.close(); }

    SessionPlan prepare(List<Entry> chosen, List<RomIdentity> grants, boolean hub, boolean trial) throws IOException {
        var packages = new LinkedHashMap<String, SessionPlan.Artifact>();
        for (Entry entry : chosen) {
            if (entry.revoked() || (!external && entry.origin() != Source.INCLUDED)) {
                throw new IOException("Package unavailable");
            }
            if (entry.catalog()) {
                if (trial && chosen.size() > 1) throw new IOException("Trial requires one catalogue selection");
                for (var pin : catalog.prepare(entry.id(), trial && entry.origin() == Source.CATALOGUE)) {
                    packages.putIfAbsent(pin.sha256(), pin);
                }
            } else {
                var pin = entry.bundle() != null ? entry.bundle() : SessionPlan.Artifact.local(entry.path());
                if (removable(entry) && !entry.id().startsWith(pin.sha256() + "-")) throw new IOException("Modified file");
                packages.putIfAbsent(pin.sha256(), pin);
            }
        }
        catalog.checkRevocations(packages.values());
        var cartridges = new ArrayList<SessionPlan.Cartridge>();
        for (var grant : grants) cartridges.add(new SessionPlan.Cartridge(grant, roms.openLogicalRom(grant)));
        return new SessionPlan(List.copyOf(packages.values()), cartridges, hub);
    }
}
