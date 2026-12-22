package com.openggf.tools.modsdk;

import com.openggf.ContentImportService;
import com.openggf.io.ModAssetRoot;
import com.openggf.mods.catalogue.CatalogueFiles;
import com.openggf.mods.catalogue.CataloguePack;
import com.openggf.mods.catalogue.CatalogueVerifier;
import com.openggf.mods.catalogue.ModCatalogue;
import com.openggf.mods.catalogue.ModCatalogue.Release;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Offline publisher and consumer rehearsal. Neither command consults the player's mods directory. */
final class CatalogueRepository {
    private CatalogueRepository() { }

    static ModCatalogue build(Path input, Path output, Path signingKey, long revision, Instant expires,
                              List<String> revoked) throws IOException, GeneralSecurityException {
        return build(input, output, signingKey, revision, expires, revoked, null);
    }

    static ModCatalogue build(Path input, Path output, Path signingKey, long revision, Instant expires,
                              List<String> revoked, Path listings) throws IOException, GeneralSecurityException {
        Path source = directory(input);
        Path target = output.toAbsolutePath().normalize();
        if (target.toFile().getCanonicalFile().toPath().startsWith(source) || Files.exists(target, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Choose a new repository outside the input directory");
        if (!expires.isAfter(Instant.now())) throw new IOException("Catalogue expiry must be in the future");
        List<String> withdrawals = revoked.stream().sorted().toList();
        List<Input> inputs = preflight(source);
        Files.createDirectories(target.getParent());
        Path staging = Files.createTempDirectory(target.getParent(), ".catalogue-");
        boolean published = false;
        try {
            var index = prepare(source, inputs, staging, revision, expires, withdrawals, listings);
            if (listings != null && signingKey.toRealPath().startsWith(directory(listings)))
                throw new IOException("Keep signing keys outside the listings");
            byte[] bytes = index.encode();
            Files.write(staging.resolve(CatalogueVerifier.INDEX), bytes, StandardOpenOption.CREATE_NEW);
            Files.write(staging.resolve(CatalogueVerifier.SIGNATURE), sign(bytes, signingKey, source),
                    StandardOpenOption.CREATE_NEW);
            Files.move(staging, target);
            published = true;
            return index;
        } finally {
            if (!published) deleteScratch(staging);
        }
    }

    static ModCatalogue check(Path input, Path listings, List<String> revoked) throws IOException, GeneralSecurityException {
        Path source = directory(input);
        Path staging = Files.createTempDirectory("openggf-submission-check-");
        try {
            var index = prepare(source, preflight(source), staging, 1, Instant.now().plusSeconds(3600), revoked, listings);
            index.encode();
            return index;
        } finally {
            deleteScratch(staging);
        }
    }

    private static ModCatalogue prepare(Path source, List<Input> inputs, Path staging, long revision, Instant expires,
                                        List<String> revoked, Path listings) throws IOException, GeneralSecurityException {
        Path packages = Files.createDirectory(staging.resolve("packages"));
        var releases = new ArrayList<Release>();
        for (Input item : inputs) {
            try (var assets = ModAssetRoot.jar(source, item.file(), CataloguePack.LIMITS, item.size())) {
                Release release = CataloguePack.inspect(assets);
                copyChecked(assets.immutableContentPath(), packages.resolve(release.fileName()), release);
                releases.add(release);
            }
        }
        releases.sort(Comparator.comparing(Release::id));
        if (listings == null)
            return new ModCatalogue(ModCatalogue.FORMAT, revision, expires.toString(), releases, revoked);
        var gallery = GallerySubmissions.prepare(directory(listings), releases, Files.createDirectory(staging.resolve("previews")));
        return new ModCatalogue(ModCatalogue.GALLERY_FORMAT, revision, expires.toString(), releases, revoked, gallery);
    }

    private record Input(Path file, long size) { }

    private static List<Input> preflight(Path source) throws IOException {
        var inputs = new ArrayList<Input>();
        long remaining = CataloguePack.LIMITS.maxRepositoryValidationBytes();
        try (var files = Files.newDirectoryStream(source)) {
            for (Path file : files) {
                if (inputs.size() == ModCatalogue.MAX_RELEASES) throw new IOException("Too many catalogue packages");
                if (!file.getFileName().toString().endsWith(".jar") || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Expected only regular .jar files in the input directory");
                long size = Files.size(file);
                if (size < 1 || size > ModCatalogue.MAX_PACKAGE_BYTES)
                    throw new IOException("Expected a non-empty package of at most 32 MiB: " + file);
                if (size > remaining) throw new IOException("Catalogue exceeds the repository byte budget");
                remaining -= size;
                inputs.add(new Input(file, size));
            }
        }
        return inputs;
    }

    static ModCatalogue verify(Path repository, Path publicKey, Path state)
            throws IOException, GeneralSecurityException {
        Path root = directory(repository);
        var trusted = KeyFactory.getInstance("Ed25519").generatePublic(
                new X509EncodedKeySpec(keyBytes(publicKey, root)));
        ModCatalogue index = new CatalogueVerifier(trusted, state).accept(root, Instant.now());
        for (var listing : index.listings()) {
            for (var shot : listing.screenshots()) {
                Path file = directory(root.resolve("previews")).resolve(shot.fileName());
                CatalogueFiles.image(CatalogueFiles.read(file, shot.size()), shot);
            }
        }
        if (index.releases().isEmpty()) return index;
        Path packages = directory(root.resolve("packages"));
        for (Release release : index.releases()) {
            Path scratch = Files.createTempDirectory("openggf-catalogue-check-");
            try {
                // Check the length and digest before opening any ZIP or parsing creator metadata.
                Path local = scratch.resolve("download.jar");
                copyChecked(packages.resolve(release.fileName()), local, release);
                try (var assets = ModAssetRoot.jar(scratch, local, CataloguePack.LIMITS, release.size())) {
                    if (!CataloguePack.inspect(assets).equals(release))
                        throw new IOException("Package differs from signed listing " + release.id());
                    rehearseImport(scratch.toRealPath().resolve("mods"), assets.immutableContentPath(), release);
                }
            } finally {
                deleteScratch(scratch);
            }
        }
        return index;
    }

    private static void rehearseImport(Path mods, Path snapshot, Release release) throws IOException {
        var importer = new ContentImportService(mods, Set.of(), CataloguePack.LIMITS);
        try (var prepared = importer.inspect(snapshot)) {
            var descriptor = prepared.modDescriptor();
            if (descriptor.containsCode() || descriptor.manifest().entrypoint() != null
                    || !descriptor.sha256().equals(release.sha256()))
                throw new IOException("Unexpected import content for " + release.id());
            importer.installMod(prepared);
        }
    }

    private static byte[] sign(byte[] bytes, Path signingKey, Path input)
            throws IOException, GeneralSecurityException {
        byte[] encoded = keyBytes(signingKey, input);
        try {
            var key = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(encoded));
            var signer = Signature.getInstance("Ed25519");
            signer.initSign(key);
            signer.update(bytes);
            return signer.sign();
        } finally {
            Arrays.fill(encoded, (byte) 0);
        }
    }

    private static byte[] keyBytes(Path path, Path distribution) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || path.toRealPath().startsWith(distribution))
            throw new IOException("Use a separate key file outside the catalogue");
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(1025);
            if (bytes.length > 1024) throw new IOException("Oversized catalogue key");
            return bytes;
        }
    }

    private static void copyChecked(Path source, Path target, Release release)
            throws IOException, GeneralSecurityException {
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) || Files.size(source) != release.size())
            throw new IOException("Missing or resized package " + release.id());
        try (var in = Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS);
             var out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
            CatalogueFiles.copyPackage(in, out, release);
        }
    }

    private static Path directory(Path path) throws IOException {
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Expected a regular directory: " + path);
        return path.toRealPath();
    }

    private static void deleteScratch(Path root) throws IOException {
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }
}
