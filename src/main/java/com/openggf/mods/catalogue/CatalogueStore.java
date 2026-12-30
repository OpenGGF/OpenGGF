package com.openggf.mods.catalogue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.io.ModAssetRoot;
import com.openggf.mods.InvalidModEntry;
import com.openggf.mods.ModCatalogEntry;
import com.openggf.mods.ModCompositionMetadata;
import com.openggf.mods.ModDependency;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.ModType;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import com.openggf.mods.catalogue.CatalogueFiles.Stamp;
import com.openggf.mods.catalogue.ModCatalogue.Official;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.marketplace.ModShelf.Failure;
import com.openggf.mods.marketplace.ModShelf.ShelfException;
import com.openggf.mods.marketplace.ModShelf.Version;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The installed index is the single commit point. Content and signed receipts are immutable,
 * and an unreferenced file is never discovered. All mutations hold the verifier's state lock.
 */
final class CatalogueStore {
    private static final Logger LOG = Logger.getLogger(CatalogueStore.class.getName());
    private static final ObjectMapper JSON = ModCatalogue.mapper();
    private final Path state;
    private final Path index;
    private final CatalogueVerifier verifier;
    private final ModStateStore preferences;
    private final CatalogueClient.PackageCheck worker;
    private final CatalogueDevice device;
    private final Map<String, Version> builtIn;
    /** What this start found, so showing the shelf again does not read unchanged packages again. */
    private final Map<Release, Found> found = new HashMap<>();

    private record Found(Stamp stamp, ModCatalogEntry entry, boolean read) { }

    CatalogueStore(Path state, CatalogueVerifier verifier, CatalogueDevice device,
                   CatalogueClient.PackageCheck worker, Map<String, Version> builtIn) {
        this.builtIn = Map.copyOf(builtIn);
        this.device = device;
        this.state = state;
        index = state.resolve("installed.json");
        this.verifier = verifier;
        this.worker = worker;
        preferences = worker == null ? new ModStateStore(state.getParent()) : null;
    }

    private record Copy(Release release, String receipt) {
        Copy { ModCatalogue.requireHash(receipt); }
    }

    private record Library(List<Copy> installed, List<Copy> previous) {
        Library {
            installed = List.copyOf(installed);
            previous = List.copyOf(previous);
            var ids = new HashSet<String>();
            var hashes = new HashSet<String>();
            long total = 0;
            for (Copy item : installed) {
                if (!ids.add(item.release.id()) || !hashes.add(item.release.sha256()))
                    throw new IllegalArgumentException("Duplicate installed package");
                total += item.release.size();
            }
            for (Copy item : previous) {
                if (!ids.remove(item.release.id()) || !hashes.add(item.release.sha256()))
                    throw new IllegalArgumentException("Invalid previous package");
                total += item.release.size();
            }
            if (installed.size() > ModCatalogue.MAX_RELEASES || total > CataloguePack.LIMITS.maxRepositoryValidationBytes())
                throw new IllegalArgumentException("Installed package budget exceeded");
        }

        Copy find(String id, List<Copy> copies) {
            return copies.stream().filter(x -> x.release.id().equals(id)).findFirst().orElse(null);
        }

        Library replace(String id, Copy next, Copy backup) {
            var active = new ArrayList<>(installed);
            var retained = new ArrayList<>(previous);
            active.removeIf(c -> c.release.id().equals(id));
            retained.removeIf(c -> c.release.id().equals(id));
            if (next != null) active.add(next);
            if (backup != null) retained.add(backup);
            return new Library(active, retained);
        }

        Set<Path> files(Path state) {
            var files = new HashSet<Path>();
            for (var list : List.of(installed, previous)) for (Copy item : list) {
                files.add(state.resolve(item.release.fileName()));
                files.add(state.resolve(item.receipt + ".receipt"));
            }
            return files;
        }
    }

    private Library load() throws IOException {
        CatalogueFiles.requireSafePath(index);
        if (Files.notExists(index, LinkOption.NOFOLLOW_LINKS)) return new Library(List.of(), List.of());
        var library = JSON.readValue(CatalogueFiles.read(index, ModCatalogue.MAX_BYTES), Library.class);
        if (library == null) throw new IOException("Invalid installed catalogue");
        return library;
    }

    Map<String, CatalogueClient.Installed> installed() throws IOException {
        var library = load();
        if (worker != null && !library.installed.isEmpty()) {
            // The pointers are mutable. Authenticate the metadata before using it as player-facing text.
            var floor = verifier.cached().index();
            var groups = new LinkedHashMap<String, List<Copy>>();
            for (var copies : List.of(library.installed, library.previous))
                for (Copy copy : copies) groups.computeIfAbsent(copy.receipt, ignored -> new ArrayList<>()).add(copy);
            for (var group : groups.entrySet()) {
                var signed = proof(group.getKey(), floor);
                for (Copy copy : group.getValue()) requireListed(copy, signed);
            }
        }
        var result = new LinkedHashMap<String, CatalogueClient.Installed>();
        for (Copy copy : library.installed) {
            Copy previous = library.find(copy.release.id(), library.previous);
            result.put(copy.release.id(), new CatalogueClient.Installed(copy.release, previous == null ? null : previous.release));
        }
        return Map.copyOf(result);
    }

    Set<String> receipts() throws IOException {
        var receipts = new HashSet<String>();
        for (Copy copy : load().installed) receipts.add(copy.receipt);
        return receipts;
    }

    /**
     * No root JAR enumeration here, including on prelinked hosts. Never accept a bare local pointer.
     *
     * @param activeIds the mods to read and check in full, or null for all. The rest are switched off,
     *                  so they are only described from their signed receipt.
     */
    List<ModCatalogEntry> scan(Set<String> reserved, Set<String> activeIds) throws IOException {
        // The game's own copy stands in for an update which cannot be used, so there is nothing to report.
        return check(reserved, activeIds, false).stream()
                .filter(item -> item.entry() instanceof ModDescriptor || !builtIn.containsKey(item.release().id()))
                .map(Checked::entry).toList();
    }

    /** Whether this version may be used where the game has a copy of its own. */
    boolean beatsBuiltIn(Release release) {
        Version own = builtIn.get(release.id());
        return own == null || SemanticVersion.parse(release.version()).compareTo(SemanticVersion.parse(own.number())) > 0;
    }

    /** @param official the signed details from the installed copy's own proof, or null for data and invalid proofs */
    record Checked(Release release, Official official, ModCatalogEntry entry) { }

    /** The results of the last scan, except for packages which changed or arrived since. */
    List<Checked> check(Set<String> reserved) throws IOException {
        return check(reserved, null, true);
    }

    private List<Checked> check(Set<String> reserved, Set<String> activeIds, boolean browsing) throws IOException {
        if (worker != null) throw new IllegalStateException("The player cannot read pack archives");
        var library = load();
        found.keySet().retainAll(library.installed.stream().map(Copy::release).toList());
        if (library.installed.isEmpty()) return List.of();
        // Without a list this build can read, nothing is known to be safe to run. The next refresh repairs it.
        var last = verifier.last();
        var entries = new ArrayList<Checked>();
        // Read each shared proof once without retaining an entire catalogue per installation.
        var groups = new LinkedHashMap<String, List<Copy>>();
        for (Copy copy : library.installed)
            groups.computeIfAbsent(copy.receipt, ignored -> new ArrayList<>()).add(copy);
        for (var group : groups.entrySet()) {
            ModCatalogue signed, floor;
            try {
                if (last == null) throw new IOException("No accepted catalogue");
                floor = last.index();
                signed = proof(group.getKey(), floor);
            } catch (IOException invalid) {
                for (Copy copy : group.getValue())
                    entries.add(new Checked(copy.release, null, rejected(copy, "Invalid signed installation receipt")));
                continue;
            }
            for (Copy copy : group.getValue()) {
                ModCatalogEntry entry;
                try {
                    if (reserved.contains(copy.release.id())) throw new IOException("Mod ID already in use");
                    if (!beatsBuiltIn(copy.release)) throw new IOException("The built-in version is as new");
                    boolean active = activeIds == null || activeIds.contains(copy.release.id());
                    Path file = admit(copy, signed, floor);
                    var stamp = Stamp.of(file);
                    var known = found.get(copy.release);
                    if (known != null && known.stamp.equals(stamp) && (known.read || browsing || !active)) entry = known.entry;
                    else {
                        entry = active ? read(copy, file, signed.official(copy.release))
                                : describe(copy.release, file, signed.official(copy.release));
                        if (!Thread.currentThread().isInterrupted())
                            found.put(copy.release, new Found(stamp, entry, active));
                    }
                } catch (IOException | IllegalArgumentException invalid) {
                    entry = rejected(copy, invalid.getMessage());
                }
                entries.add(new Checked(copy.release, signed.official(copy.release), entry));
            }
        }
        return List.copyOf(entries);
    }

    private ModCatalogEntry read(Copy copy, Path file, Official details) {
        try {
            checkFile(file, copy.release);
            return validate(file, copy.release, CataloguePack.Check.BOOT, details);
        } catch (IOException | IllegalArgumentException invalid) {
            return rejected(copy, invalid.getMessage());
        }
    }

    /**
     * A switched-off mod, from the signed listing its package must match. Nothing can load from it:
     * switching it on reloads the title, and that start reads and checks the package itself.
     */
    private ModDescriptor describe(Release release, Path file, Official details) {
        boolean code = verifier.official();
        var manifest = new ModManifest(1, release.id(), release.name(), SemanticVersion.parse(release.version()),
                release.authors(), release.description(), VersionRange.parse(release.engineApiRange()), ModType.PATCH,
                release.baseGame(), code ? "openggf.SwitchedOff" : null, details == null ? List.of() : details.requires().entrySet().stream()
                .map(mod -> new ModDependency(mod.getKey(), VersionRange.parse(">=" + mod.getValue()))).toList(), Map.of(), Map.of(), null,
                OptionalInt.empty(), ModCompositionMetadata.EMPTY, null);
        return new ModDescriptor(file, manifest, release.sha256(), code, List.of());
    }

    private InvalidModEntry rejected(Copy copy, String message) {
        return new InvalidModEntry(state.resolve(copy.release.fileName()), List.of(new ModFinding(
                ModFindingSeverity.ERROR, "CATALOGUE_PACK_REJECTED", copy.release.id() + " — " + message, null)));
    }

    private ModCatalogue proof(String digest, ModCatalogue floor) throws IOException {
        var proof = verifier.receipt(state.resolve(digest + ".receipt"));
        if (!CatalogueFiles.sha256(proof.signed()).equals(digest) || proof.index().revision() > floor.revision())
            throw new IOException("Installation receipt differs from the accepted catalogue history");
        return proof.index();
    }

    private static void requireListed(Copy copy, ModCatalogue signed) throws IOException {
        if (!signed.releases().contains(copy.release)) throw new IOException("Release missing from signed receipt");
    }

    /** Everything that can refuse a stored copy without reading it. */
    private Path admit(Copy copy, ModCatalogue signed, ModCatalogue floor) throws IOException {
        Release release = copy.release;
        if (floor.revokedSha256().contains(release.sha256())) throw new IOException("Package withdrawn");
        requireListed(copy, signed);
        if (!device.runs(signed, release)) throw new IOException("Waiting for a version for this copy of OpenGGF");
        Path file = state.resolve(release.fileName());
        requireSize(file, release);
        return file;
    }

    InputStream openPack(Release release) throws IOException {
        var copy = expected(load(), release.id(), release);
        var floor = verifier.cached().index();
        return Files.newInputStream(admit(copy, proof(copy.receipt, floor), floor), LinkOption.NOFOLLOW_LINKS);
    }

    private static void requireSize(Path file, Release release) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) != release.size())
            throw new IOException("Installed package is missing or resized");
    }

    /** @param details as for {@link #validate}. An isolated player only ever handles data packs. */
    void checkInstall(Path file, Release release, Official details) throws IOException {
        if (worker != null) worker.verify(file, release);
        else validate(file, release, CataloguePack.Check.INSTALL, details);
    }

    private static void checkFile(Path file, Release release) throws IOException {
        requireSize(file, release);
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            CatalogueFiles.copyPackage(in, OutputStream.nullOutputStream(), release);
        }
    }

    /** @param details the signed details of one of our own mods, or null for a data pack */
    static ModDescriptor validate(Path file, Release release, CataloguePack.Check check, Official details) throws IOException {
        boolean code = details != null;
        try (var assets = ModAssetRoot.jar(file.getParent(), file, CataloguePack.LIMITS, release.size())) {
            if (!assets.immutableSha256().equals(release.sha256())) throw new IOException("Package changed");
            var checked = CataloguePack.validate(assets, check, code ? release.kind() : null);
            if (!checked.release().equals(release)) throw new IOException("Package differs from signed listing");
            if (code && !CataloguePack.requires(checked.manifest()).equals(details.requires()))
                throw new IOException("Package needs other mods than its signed listing says");
            boolean classes = code && assets.validatedEntryNames().stream().anyMatch(name -> name.endsWith(".class"));
            return new ModDescriptor(file, checked.manifest(), release.sha256(), classes, List.of());
        }
    }

    static boolean newer(Release next, Release current) {
        return next.kind() == current.kind() && next.baseGame().equals(current.baseGame()) && later(next, current);
    }

    private static boolean later(Release next, Release current) {
        return next.id().equals(current.id())
                && SemanticVersion.parse(next.version()).compareTo(SemanticVersion.parse(current.version())) > 0;
    }

    /** A data pack may never change its purpose. Our own mods may be filed under another kind later. */
    boolean updates(Release next, Release current) {
        return verifier.official() ? later(next, current) : newer(next, current);
    }

    private Copy expected(Library library, String id, Release expected) throws IOException {
        Copy old = library.find(id, library.installed);
        if (old == null ? expected != null : !old.release.equals(expected))
            throw new IOException("Installed version changed. Refresh Discover.");
        return old;
    }

    /** @param floor the last accepted list, which can be newer than the receipt of a local file */
    void publish(Path pending, Release release, Release expected, CatalogueVerifier.Receipt receipt, ModCatalogue floor)
            throws IOException {
        var before = load();
        Copy old = expected(before, release.id(), expected);
        boolean code = verifier.official();
        // Installing the same official version again repairs a damaged copy.
        boolean repair = code && old != null && old.release.equals(release);
        if (old != null && !repair && !updates(release, old.release)) throw new IOException("Expected a newer compatible release");
        String digest = CatalogueFiles.sha256(receipt.signed());
        var withdrawn = floor.revokedSha256();
        Copy keep = repair ? before.find(release.id(), before.previous) : old;
        if (!repair && keep != null && withdrawn.contains(keep.release.sha256())) {
            // An emergency replacement can skip over a withdrawn version.
            keep = before.find(release.id(), before.previous);
            if (keep != null && withdrawn.contains(keep.release.sha256())) keep = null;
        }
        var after = before.replace(release.id(), new Copy(release, digest), keep);
        Path proof = state.resolve(digest + ".receipt");
        Path target = state.resolve(release.fileName());
        CatalogueFiles.requireSafePath(target);
        checkFile(pending, release);
        var created = new HashSet<Path>();
        try {
            if (repair) replace(pending, target, System.getProperty("os.name", "").startsWith("Windows"));
            else if (Files.notExists(target, LinkOption.NOFOLLOW_LINKS)) {
                Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE);
                created.add(target);
            } else checkFile(target, release);
            if (Files.notExists(proof, LinkOption.NOFOLLOW_LINKS)) {
                CatalogueFiles.atomicWrite(proof, receipt.signed());
                created.add(proof);
            } else if (repair) CatalogueFiles.atomicWrite(proof, receipt.signed());
            else proof(digest, floor);
            // Only a mod of ours which the player has, or had inside an older game, keeps its choice.
            // Everything new starts switched off.
            commit(code && (old != null || builtIn.containsKey(release.id())
                    || FormerlyBundled.NAMES.containsKey(release.id())) ? null : release.id(), before, after);
        } catch (IOException | IllegalArgumentException | SecurityException failure) {
            discard(created, before);
            throw failure;
        }
    }

    /** The game itself runs from a private copy, but Windows refuses while any program has this file open. */
    static void replace(Path pending, Path target, boolean windows) throws IOException {
        try {
            Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AccessDeniedException refused) {
            // The pending file was just written beside it, so only the file itself can be refused.
            if (!windows || !target.toFile().canWrite()) throw refused;
            throw new ShelfException(Failure.BUSY, "Cannot replace " + target.getFileName()
                    + " while another program has it open", 0, refused);
        }
    }

    void rollback(Release expected, Release previous, ModCatalogue floor) throws IOException {
        var before = load();
        expected(before, expected.id(), expected);
        var restore = before.find(expected.id(), before.previous);
        if (restore == null || !restore.release.equals(previous) || !updates(expected, previous))
            throw new IOException("No matching rollback available");
        var signed = proof(restore.receipt, floor);
        Path file = admit(restore, signed, floor);
        checkFile(file, previous);
        checkInstall(file, previous, signed.official(previous));
        commit(verifier.official() ? null : expected.id(), before, before.replace(expected.id(), restore, null));
    }

    void remove(Release expected, boolean sharedId) throws IOException {
        var before = load();
        expected(before, expected.id(), expected);
        commit(sharedId ? null : expected.id(), before, before.replace(expected.id(), null, null));
    }

    private void commit(String disableId, Library before, Library after) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(after);
        if (bytes.length > ModCatalogue.MAX_BYTES) throw new IOException("Installed catalogue too large");
        // Stage the whole index before touching the player's settings. The new bytes
        // must never become visible with enablement or trust inherited from the old ID.
        try (var staged = CatalogueFiles.stage(index, bytes)) {
            if (disableId == null || worker != null) staged.publish();
            else publishDisabled(disableId, staged);
        }
        discard(before.files(state), after);
    }

    private void publishDisabled(String id, CatalogueFiles.Staged staged) throws IOException {
        // A vanished manual mod can leave behind enabled/trusted preferences for this ID.
        // The caller reloads the manager immediately after a successful change.
        var saved = preferences.load();
        if (saved.message().isPresent()) throw new IOException("Cannot read mod preferences");
        var previous = saved.state();
        var scrubbed = new ModState(previous.formatVersion(), previous.entries().stream()
                .map(entry -> entry.id().equals(id) ? new ModState.Entry(id, false, entry.order()) : entry).toList());
        if (scrubbed.equals(previous)) {
            staged.publish();
            return;
        }
        if (preferences.save(scrubbed) instanceof ModStateSaveResult.Failed failure) throw new IOException(failure.message());
        try {
            staged.publish();
        } catch (IOException | SecurityException failure) {
            // Do not overwrite an independent edit made while the index was being committed.
            var current = preferences.load();
            if (current.message().isPresent() || !current.state().equals(scrubbed))
                failure.addSuppressed(new IOException("Mod preferences changed during recovery"));
            else if (preferences.save(previous) instanceof ModStateSaveResult.Failed restore)
                failure.addSuppressed(new IOException(restore.message()));
            throw failure;
        }
    }

    private void discard(Set<Path> removed, Library keep) {
        removed.removeAll(keep.files(state));
        for (var path : removed) {
            try {
                CatalogueFiles.requireSafePath(path);
                if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) Files.delete(path);
            } catch (IOException failure) {
                LOG.log(Level.WARNING, "Unable to reclaim inactive catalogue content", failure);
            }
        }
    }
}
