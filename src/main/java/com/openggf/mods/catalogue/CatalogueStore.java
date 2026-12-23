package com.openggf.mods.catalogue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.io.ModAssetRoot;
import com.openggf.mods.InvalidModEntry;
import com.openggf.mods.ModCatalogEntry;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.catalogue.ModCatalogue.Release;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    CatalogueStore(Path state, CatalogueVerifier verifier, CatalogueClient.PackageCheck worker) {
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

    /** No root JAR enumeration here, including on prelinked hosts. Never accept a bare local pointer. */
    List<ModCatalogEntry> scan(Set<String> reserved) throws IOException {
        var library = load();
        if (library.installed.isEmpty()) return List.of();
        var floor = verifier.cached().index();
        var entries = new ArrayList<ModCatalogEntry>();
        // Read each shared proof once without retaining an entire catalogue per installation.
        var groups = new LinkedHashMap<String, List<Copy>>();
        for (Copy copy : library.installed)
            groups.computeIfAbsent(copy.receipt, ignored -> new ArrayList<>()).add(copy);
        for (var group : groups.entrySet()) {
            ModCatalogue signed;
            try {
                signed = proof(group.getKey(), floor);
            } catch (IOException invalid) {
                for (Copy copy : group.getValue()) entries.add(rejected(copy, "Invalid signed installation receipt"));
                continue;
            }
            for (Copy copy : group.getValue()) {
                try {
                    if (reserved.contains(copy.release.id())) throw new IOException("Mod ID already in use");
                    entries.add(inspect(copy, signed, floor, CataloguePack.Check.BOOT));
                } catch (IOException | IllegalArgumentException invalid) {
                    entries.add(rejected(copy, invalid.getMessage()));
                }
            }
        }
        return List.copyOf(entries);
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

    private Path verifiedPath(Copy copy, ModCatalogue signed, ModCatalogue floor) throws IOException {
        Release release = copy.release;
        if (floor.revokedSha256().contains(release.sha256())) throw new IOException("Package withdrawn");
        requireListed(copy, signed);
        Path file = state.resolve(release.fileName());
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) != release.size())
            throw new IOException("Installed package is missing or resized");
        return file;
    }

    InputStream openPack(Release release) throws IOException {
        var copy = expected(load(), release.id(), release);
        var floor = verifier.cached().index();
        var file = verifiedPath(copy, proof(copy.receipt, floor), floor);
        return Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
    }

    private ModDescriptor inspect(Copy copy, ModCatalogue signed, ModCatalogue floor, CataloguePack.Check check)
            throws IOException {
        var file = verifiedPath(copy, signed, floor);
        var release = copy.release;
        checkFile(file, release);
        return validate(file, release, check);
    }

    void checkInstall(Path file, Release release) throws IOException {
        if (worker != null) worker.verify(file, release);
        else validate(file, release, CataloguePack.Check.INSTALL);
    }

    private static void checkFile(Path file, Release release) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) != release.size())
            throw new IOException("Installed package is missing or resized");
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            CatalogueFiles.copyPackage(in, OutputStream.nullOutputStream(), release);
        }
    }

    static ModDescriptor validate(Path file, Release release, CataloguePack.Check check) throws IOException {
        try (var assets = ModAssetRoot.jar(file.getParent(), file, CataloguePack.LIMITS, release.size())) {
            if (!assets.immutableSha256().equals(release.sha256())) throw new IOException("Package changed");
            var checked = CataloguePack.validate(assets, check);
            if (!checked.release().equals(release)) throw new IOException("Package differs from signed listing");
            return new ModDescriptor(file, checked.manifest(), release.sha256(), false, List.of());
        }
    }

    static boolean newer(Release next, Release current) {
        return next.id().equals(current.id()) && next.kind() == current.kind()
                && next.baseGame().equals(current.baseGame())
                && SemanticVersion.parse(next.version()).compareTo(SemanticVersion.parse(current.version())) > 0;
    }

    private Copy expected(Library library, String id, Release expected) throws IOException {
        Copy old = library.find(id, library.installed);
        if (old == null ? expected != null : !old.release.equals(expected))
            throw new IOException("Installed version changed. Refresh Discover.");
        return old;
    }

    void publish(Path pending, Release release, Release expected, CatalogueVerifier.Receipt receipt) throws IOException {
        var before = load();
        Copy old = expected(before, release.id(), expected);
        if (old != null && !newer(release, old.release)) throw new IOException("Expected a newer compatible release");
        String digest = CatalogueFiles.sha256(receipt.signed());
        var withdrawn = receipt.index().revokedSha256();
        Copy keep = old;
        if (keep != null && withdrawn.contains(keep.release.sha256())) {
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
            if (Files.notExists(target, LinkOption.NOFOLLOW_LINKS)) {
                Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE);
                created.add(target);
            } else checkFile(target, release);
            if (Files.notExists(proof, LinkOption.NOFOLLOW_LINKS)) {
                CatalogueFiles.atomicWrite(proof, receipt.signed());
                created.add(proof);
            } else proof(digest, receipt.index());
            commit(release.id(), before, after);
        } catch (IOException | IllegalArgumentException | SecurityException failure) {
            discard(created, before);
            throw failure;
        }
    }

    void rollback(Release expected, Release previous, ModCatalogue floor) throws IOException {
        var before = load();
        expected(before, expected.id(), expected);
        var restore = before.find(expected.id(), before.previous);
        if (restore == null || !restore.release.equals(previous) || !newer(expected, previous))
            throw new IOException("No matching rollback available");
        var file = verifiedPath(restore, proof(restore.receipt, floor), floor);
        checkFile(file, previous);
        checkInstall(file, previous);
        commit(expected.id(), before, before.replace(expected.id(), restore, null));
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
