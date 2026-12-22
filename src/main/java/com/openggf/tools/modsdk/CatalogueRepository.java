package com.openggf.tools.modsdk;

import com.openggf.ContentImportService;
import com.openggf.io.ModAssetRoot;
import com.openggf.mods.catalogue.CatalogueVerifier;
import com.openggf.mods.catalogue.ModCatalogue;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.platform.HexBytes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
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
            var index = new ModCatalogue(ModCatalogue.FORMAT, revision, expires.toString(), releases, withdrawals);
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
        var digest = MessageDigest.getInstance("SHA-256");
        long remaining = release.size();
        try (var in = Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS);
             var out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
            byte[] buffer = new byte[32 * 1024];
            for (int count; (count = in.read(buffer)) != -1; ) {
                remaining -= count;
                if (remaining < 0) throw new IOException("Package grew during copy " + release.id());
                digest.update(buffer, 0, count);
                out.write(buffer, 0, count);
            }
        }
        if (remaining != 0 || !HexBytes.format(digest.digest()).equals(release.sha256()))
            throw new IOException("Package digest mismatch for " + release.id());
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
