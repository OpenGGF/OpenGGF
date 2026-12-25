package com.openggf.tools.modsdk;

import com.openggf.tools.modpack.JarPackager;
import com.openggf.mods.catalogue.CatalogueVerifier;
import com.openggf.mods.catalogue.ModCatalogue;
import com.openggf.mods.catalogue.ModCatalogue.Kind;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.platform.HexBytes;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Instant;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static com.openggf.mods.DefaultModRepositoryScanner.MANIFEST_PATH;
import static com.openggf.mods.ModApiFixtures.CURRENT_API_RANGE;
import static org.junit.jupiter.api.Assertions.*;

class TestModCatalogue {
    private static final String SHA = "a".repeat(64);
    private final Instant now = Instant.now();
    private final Instant expires = now.plusSeconds(3600);
    @TempDir Path temp;
    private Path repo, state, pin, privateKey;
    private KeyPair keys;

    @BeforeEach
    void createRepository() throws Exception {
        repo = Files.createDirectory(temp.resolve("repo"));
        Files.createDirectory(repo.resolve("packages"));
        state = temp.resolve("state");
        keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        pin = Files.write(temp.resolve("pin.der"), keys.getPublic().getEncoded());
        privateKey = Files.write(temp.resolve("signer.der"), keys.getPrivate().getEncoded());
    }

    @Test
    void catalogueCommandDistinguishesFlagsKeyErrorsAndFailedVerification() throws IOException {
        Path invalid = Files.writeString(temp.resolve("invalid.der"), "must-not-be-printed");
        assertCommandError("CLI_INPUT_INVALID", "catalogue", "verify", "--trust", "yes");
        assertCommandError("CATALOGUE_KEY", "catalogue", "verify", "--repo", repo.toString(),
                "--public-key", invalid.toString(), "--state", state.toString());
        assertCommandError("CATALOGUE_REJECTED", "catalogue", "verify", "--repo", repo.toString(),
                "--public-key", pin.toString(), "--state", state.toString());
        assertFalse(Files.exists(state));
    }

    private static void assertCommandError(String code, String... args) {
        var bytes = new ByteArrayOutputStream();
        assertEquals(1, GgfModCli.run(args, new PrintStream(bytes)));
        String output = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(output.startsWith("ERROR " + code + " "), output);
        assertFalse(output.contains("must-not-be-printed"));
    }

    @Test
    void authenticatesExactBytesUsingAnExternalPinBeforeChangingState() throws Exception {
        var index = index(1, List.of(), List.of());
        sign(index.encode());
        var otherKey = KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic();
        assertThrows(IOException.class, () -> new CatalogueVerifier(otherKey, state).accept(repo, now));
        assertThrows(IOException.class, () -> CatalogueRepository.verify(repo, Files.copy(pin, repo.resolve("key")), state));
        assertThrows(IOException.class, () -> CatalogueRepository.verify(repo, pin, repo.resolve("state")));
        Files.writeString(repo.resolve(CatalogueVerifier.INDEX), " ", StandardOpenOption.APPEND);
        assertThrows(IOException.class, () -> accept(now));
        sign(index.encode());
        assertThrows(IOException.class, () -> accept(expires));
        assertFalse(Files.exists(state));
        assertEquals(index, accept(now));
        assertEquals(index, accept(now));
        try (var channel = FileChannel.open(state.resolve("catalogue.lock"), StandardOpenOption.WRITE);
             var lock = channel.lock()) {
            assertTrue(assertThrows(IOException.class, () -> accept(now)).getMessage().contains("busy"));
        }
        Files.write(state.resolve("last-accepted"), new byte[65]);
        assertThrows(IOException.class, () -> accept(now), "Corrupt state must not silently reset the floor");
    }

    @Test
    void missingDownloadsNeverUndoWithdrawalsAndEvenExpiredStatePreventsRollback() throws Exception {
        var original = index(1, List.of(release(SHA, 1)), List.of());
        sign(original.encode());
        assertEquals(original, accept(now));
        var newer = index(2, List.of(release("b".repeat(64), 10)), List.of(SHA));
        sign(newer.encode());
        assertThrows(IOException.class, () -> CatalogueRepository.verify(repo, pin, state));
        sign(original.encode());
        assertTrue(assertThrows(IOException.class, () -> accept(now)).getMessage().contains("rollback"));
        sign(index(2, List.of(), List.of(SHA)).encode());
        assertTrue(assertThrows(IOException.class, () -> accept(now)).getMessage().contains("reused"));
        sign(index(3, List.of(), List.of()).encode());
        assertTrue(assertThrows(IOException.class, () -> accept(now)).getMessage().contains("revocation"));
        String later = expires.plusSeconds(3600).toString();
        sign(new ModCatalogue(1, 1, later, List.of(), List.of(SHA)).encode());
        assertTrue(assertThrows(IOException.class, () -> accept(expires)).getMessage().contains("rollback"));
        var withdrawal = new ModCatalogue(1, 3, later, List.of(), List.of(SHA));
        sign(withdrawal.encode());
        assertEquals(withdrawal, accept(expires));
    }

    @Test
    void rejectsAmbiguousOrUnboundedSignedMetadata() throws Exception {
        String valid = new String(index(1, List.of(release(SHA, 10)), List.of()).encode(), StandardCharsets.UTF_8);
        for (String invalid : List.of(valid + "{}", valid.replaceFirst("\\{", "{\"revision\":1,"),
                valid.replaceFirst("\\{", "{\"url\":\"file:///bad\","),
                valid.replace("\"revision\":1", "\"revision\":\"1\""),
                valid.replace("\"size\":10", "\"size\":10.1"),
                valid.replace("\"RESKIN\"", "1"), valid.replace(SHA, "../target"),
                valid.replace("\"description\":\"Sample\"", "\"description\":null"))) {
            assertNotEquals(valid, invalid);
            sign(invalid.getBytes(StandardCharsets.UTF_8));
            assertThrows(IOException.class, () -> accept(now), invalid);
        }
        sign(new byte[ModCatalogue.MAX_BYTES + 1]);
        assertTrue(assertThrows(IOException.class, () -> accept(now)).getMessage().contains("Oversized"));
        assertFalse(Files.exists(state));
        assertThrows(IllegalArgumentException.class, () -> release(SHA, ModCatalogue.MAX_PACKAGE_BYTES + 1));
        assertThrows(IllegalArgumentException.class, () -> index(1, List.of(release(SHA, 1)), List.of(SHA)));
        assertThrows(IllegalArgumentException.class, () ->
                index(1, List.of(release(SHA, 1), release("b".repeat(64), 1)), List.of()));
    }

    @Test
    void matchingBytesCannotBePassedOffAsAnotherModAndRevokedBytesCannotBePublished() throws Exception {
        Path starter = new ProjectScaffolder().scaffold(temp.resolve("music"), "theme", "example.theme", "music");
        Path input = Files.createDirectory(temp.resolve("input"));
        Path jar = input.resolve("theme.jar");
        JarPackager.packageDirectory(starter.resolve("src/main/resources"), jar);
        Path output = temp.resolve("output");
        String hash = HexBytes.format(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(jar)));
        assertThrows(IllegalArgumentException.class, () ->
                CatalogueRepository.build(input, output, privateKey, 1, expires, List.of(hash)));
        assertFalse(Files.exists(output));
        var mislabelled = release(hash, Files.size(jar));
        Files.copy(jar, repo.resolve("packages").resolve(mislabelled.fileName()));
        sign(index(1, List.of(mislabelled), List.of()).encode());
        var rejected = assertThrows(IOException.class, () -> CatalogueRepository.verify(repo, pin, state));
        assertTrue(rejected.getMessage().contains("differs from signed listing"), rejected::getMessage);
    }

    @Test
    void rejectsOversizedInputBeforeParsingOrPublishingIt() throws Exception {
        Path input = Files.createDirectory(temp.resolve("input"));
        Path output = temp.resolve("output");
        try (var file = FileChannel.open(input.resolve("oversized.jar"),
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, StandardOpenOption.SPARSE)) {
            file.position(ModCatalogue.MAX_PACKAGE_BYTES);
            file.write(ByteBuffer.wrap(new byte[1]));
        }
        var rejected = assertThrows(IOException.class, () ->
                CatalogueRepository.build(input, output, privateKey, 1, expires, List.of()));
        assertTrue(rejected.getMessage().contains("32 MiB"), rejected::getMessage);
        assertFalse(Files.exists(output));
    }

    @Test
    void refusesSymlinkedPackagesAndStateAliasesBeforeWritingInsideTheRepository() throws Exception {
        Path alias = temp.resolve("alias");
        try { Files.createSymbolicLink(alias, repo); }
        catch (UnsupportedOperationException | IOException unavailable) {
            org.junit.jupiter.api.Assumptions.abort("Symbolic links unavailable");
        }
        var release = release(SHA, 1);
        sign(index(1, List.of(release), List.of()).encode());
        Files.createSymbolicLink(repo.resolve("packages").resolve(release.fileName()),
                Files.write(temp.resolve("external.jar"), new byte[1]));
        assertThrows(IOException.class, () -> CatalogueRepository.verify(repo, pin, alias.resolve("nested/state")));
        assertFalse(Files.exists(repo.resolve("nested")));
        assertTrue(assertThrows(IOException.class, () -> CatalogueRepository.verify(repo, pin, state))
                .getMessage().contains("Missing or resized"));
    }

    @Test
    void aValidSignatureAndMatchingDigestNeverAdmitCodeOrExtraPayloads() throws Exception {
        Path jars = Files.createDirectory(temp.resolve("jars"));
        Path output = temp.resolve("published");
        int revision = 0;
        for (String extra : List.of("example/Hidden.class", "native/library.dll", "nested.jar")) {
            Path jar = jars.resolve("example.jar");
            try (var stream = new JarOutputStream(Files.newOutputStream(jar))) {
                stream.putNextEntry(new JarEntry(MANIFEST_PATH));
                Files.copy(Path.of("src/test/resources/mods/sample-reskin-src").resolve(MANIFEST_PATH), stream);
                stream.putNextEntry(new JarEntry(extra));
                stream.write(0);
            }
            IOException refused = assertThrows(IOException.class, () ->
                    CatalogueRepository.build(jars, output, privateKey, 1, expires, List.of()));
            assertTrue(refused.getMessage().contains(extra), refused::getMessage);
            assertFalse(Files.exists(output));
            String digest = HexBytes.format(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(jar)));
            Release release = release(digest, Files.size(jar));
            Files.copy(jar, repo.resolve("packages").resolve(release.fileName()));
            sign(index(++revision, List.of(release), List.of()).encode());
            var rejected = assertThrows(IOException.class, () -> CatalogueRepository.verify(repo, pin, state));
            assertTrue(rejected.getMessage().contains(extra), rejected::getMessage);
        }
    }

    @Test
    void checksReviewEvidenceWithoutSecretsAndSignsOnlyNormalisedPreviews() throws Exception {
        Path starter = new ProjectScaffolder().scaffold(temp.resolve("music"), "theme", "example.theme", "music");
        Path input = Files.createDirectory(temp.resolve("input"));
        Path jar = input.resolve("theme.jar");
        JarPackager.packageDirectory(starter.resolve("src/main/resources"), jar);
        String hash = HexBytes.format(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(jar)));
        Path reviews = Files.createDirectory(temp.resolve("reviews"));
        Path folder = Files.createDirectory(reviews.resolve("theme"));
        String review = """
                {"sha256":"%s","version":"1.0.0","provenance":"Human review evidence","licence":"CC0",
                 "baseGame":"s2","kind":"MUSIC","added":"2026-12-20","notes":"Adds a theme","featured":true}
                """.formatted(hash);
        Path metadata = Files.writeString(folder.resolve("listing.json"), review.replace(hash, SHA));
        String[] check = {"catalogue", "check", "--input", input.toString(), "--listings", reviews.toString()};
        assertCommandError("CATALOGUE_REJECTED", check);
        Files.writeString(metadata, review.replace("MUSIC", "CAMPAIGN"));
        assertCommandError("CATALOGUE_REJECTED", check);
        Files.writeString(metadata, review.replace("s2", "s1"));
        assertCommandError("CATALOGUE_REJECTED", check);
        Files.writeString(metadata, review);
        var pixels = PixelImage.blank(8, 6);
        pixels.setRGB(3, 4, 0xff008899);
        Path image = folder.resolve("1.png");
        PngCodec.write(image, pixels);
        Files.writeString(image, "private extra data", StandardOpenOption.APPEND);
        var out = new ByteArrayOutputStream();
        assertEquals(0, GgfModCli.run(check, new PrintStream(out)), out::toString);
        Path result = temp.resolve("published");
        var gallery = CatalogueRepository.build(input, result, privateKey, 1, expires, List.of(), reviews);
        assertEquals(gallery, CatalogueRepository.verify(result, pin, state));
        assertTrue(gallery.listings().getFirst().featured());
        assertFalse(Files.readString(result.resolve("catalogue.json")).contains("Human review evidence"));
        var shot = gallery.listings().getFirst().screenshots().getFirst();
        Path published = result.resolve("previews").resolve(shot.fileName());
        assertArrayEquals(PngCodec.encode(pixels), Files.readAllBytes(published));
        Files.write(published, new byte[shot.size()]);
        assertThrows(IOException.class, () -> CatalogueRepository.verify(result, pin, state));
        PngCodec.write(image, PixelImage.blank(641, 1));
        assertCommandError("CLI_INPUT_INVALID", check);
        Files.move(image, folder.resolve("4.png"));
        assertCommandError("CATALOGUE_REJECTED", check);
        Files.writeString(metadata, review.replace("true", "\"true\""));
        assertCommandError("CATALOGUE_REJECTED", check);
    }

    @Test
    void emptyRevisionCanWithdrawButCannotOverwriteAnExistingRepository() throws Exception {
        Path input = Files.createDirectory(temp.resolve("jars"));
        Path output = temp.resolve("withdrawn");
        var built = CatalogueRepository.build(input, output, privateKey, 7, expires, List.of(SHA));
        assertThrows(IOException.class, () -> CatalogueRepository.build(input, output, privateKey, 8, expires, List.of()));
        assertEquals(built, CatalogueRepository.verify(output, pin, state));
        assertEquals(List.of(SHA), built.revokedSha256());
    }

    private Release release(String sha256, long size) {
        return new Release("phase2-reskin", "1.0.0", "Reskin", List.of("Author"), "Sample",
                "s2", CURRENT_API_RANGE, Kind.RESKIN, size, sha256);
    }

    private ModCatalogue index(long revision, List<Release> releases, List<String> withdrawals) {
        return new ModCatalogue(ModCatalogue.FORMAT, revision, expires.toString(), releases, withdrawals);
    }

    private ModCatalogue accept(Instant at) throws IOException {
        return new CatalogueVerifier(keys.getPublic(), state).accept(repo, at);
    }

    private void sign(byte[] bytes) throws Exception {
        var signer = Signature.getInstance("Ed25519");
        signer.initSign(keys.getPrivate());
        signer.update(bytes);
        Files.write(repo.resolve(CatalogueVerifier.INDEX), bytes);
        Files.write(repo.resolve(CatalogueVerifier.SIGNATURE), signer.sign());
    }
}
