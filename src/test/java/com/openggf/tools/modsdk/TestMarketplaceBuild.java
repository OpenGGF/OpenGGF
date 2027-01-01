package com.openggf.tools.modsdk;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.catalogue.CatalogueFiles;
import com.openggf.mods.catalogue.CatalogueShelf;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipFile;
import javax.tools.ToolProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestMarketplaceBuild {
    @TempDir Path temp;
    private Path packages, covers;

    @BeforeEach void setUp() throws Exception {
        packages = Files.createDirectory(temp.resolve("packages"));
        covers = Files.createDirectory(temp.resolve("covers"));
        try (var in = Files.newInputStream(Path.of("tools/modding/marketplace/covers/hello-scene.png"))) {
            Files.write(covers.resolve("sample.png"), in.readAllBytes());
        }
    }

    private void pack(String body, boolean android) throws IOException { pack(body, android, "[]"); }

    private void pack(String body, boolean android, String needs) throws IOException { pack(body, android, needs, "sample"); }

    private void pack(String body, boolean android, String needs, String id) throws IOException {
        Path source = Files.writeString(Files.createDirectories(temp.resolve("sample")).resolve("Mod.java"), """
                package sample;
                public final class Mod implements com.openggf.mods.code.GgfMod {
                    @Override public void register(com.openggf.mods.code.ModContext context) { %s }
                }
                """.formatted(body));
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none", "-cp",
                System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")), source.toString()));
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("META-INF/openggf-mod.yaml", """
                formatVersion: 1
                id: %s
                name: Sample
                version: 1.0.0
                authors: [Sky, River]
                composition: {conflictsWith: [another-game]}
                description: A sample.
                engineApiRange: ">=0.8.0 <0.9.0"
                type: patch
                baseGame: s2
                entrypoint: sample.Mod
                dependencies: %s
                audioOverrides: {}
                artOverrides: {}
                """.formatted(id, needs).getBytes(StandardCharsets.UTF_8));
        files.put("sample/Mod.class", Files.readAllBytes(source.resolveSibling("Mod.class")));
        if (android) files.put(ModClassLoaderFactory.ANDROID_CODE, new byte[]{1});
        try (var jar = new JarOutputStream(Files.newOutputStream(packages.resolve("sample.jar")))) {
            for (var file : files.entrySet()) {
                jar.putNextEntry(new JarEntry(file.getKey()));
                jar.write(file.getValue());
            }
        }
    }

    private Path build(String name, String mods) throws Exception {
        return build(temp.resolve(name), mods, temp.resolve("keys"));
    }

    private Path build(Path output, String mods, Path keys) throws Exception {
        MarketplaceBuild.build(packages, covers, new ObjectMapper().readTree(
                "{\"minimumEngine\":\"0.8.1\",\"builtIn\":[\"built-in\"],\"mods\":" + mods + "}"), keys, 1, output);
        return output;
    }

    private void refused(String reason, String name, String mods) {
        var failure = assertThrows(IOException.class, () -> build(name, mods));
        assertTrue(failure.getMessage().contains(reason), failure::getMessage);
        assertFalse(Files.exists(temp.resolve(name).resolve("feed")));
    }

    @Test void signsAFeedAndFilesWhichTheRealMarketplaceInstalls() throws Exception {
        pack("", true);
        Path output = build("out", "{\"sample\":{\"kind\":\"GAME\"}}");
        try (var zip = new ZipFile(output.resolve("downloads/sample-1.0.0.zip").toFile())) {
            assertEquals(4, zip.size());
        }
        assertTrue(Files.readString(output.resolve("review.md")).contains("| Sample | 1.0.0 | game | s2 |"));
        assertTrue(Files.readString(output.resolve("test-feed.args")).contains("-Dopenggf.marketplace.codeKeys="
                + Files.readString(temp.resolve("keys/test-code.pub"))));
        assertNull(System.getProperty("openggf.marketplace.directory"));
        try (var left = Files.list(output)) { assertEquals(4, left.count()); }
        // The same keys sign the next list, so an update reaches the same test build.
        byte[] key = Files.readAllBytes(temp.resolve("keys/test-code.pkcs8"));
        build("again", "{\"sample\":{\"kind\":\"GAME\"}}");
        assertEquals(java.util.Arrays.hashCode(key), java.util.Arrays.hashCode(Files.readAllBytes(temp.resolve("keys/test-code.pkcs8"))));
    }

    @Test void creatorCreditAndCompatibilitySurviveBothInstallPaths() throws Exception {
        pack("", true);
        String mods = """
                {"sample":{"kind":"CHALLENGE","credit":"Sky","version":"1.0.0","coverSha256":"%s",
                "minimumEngine":"0.8.2","unavailable":{"linux":"Requires a controller driver"}}}
                """.formatted(CatalogueFiles.sha256(Files.readAllBytes(covers.resolve("sample.png"))));
        refused("version differs", "wrong-version", mods.replace("1.0.0", "1.1.0"));
        refused("credit missing", "wrong-author", mods.replace("Sky", "Someone"));
        Files.move(packages.resolve("sample.jar"), packages.resolve("another.jar"));
        refused("ID differs", "swapped", mods);
        Files.move(packages.resolve("another.jar"), packages.resolve("sample.jar"));
        Path output = build("creator", mods); // Real feed, single file and all-mods import.
        var properties = new Properties();
        properties.setProperty("directory", output.resolve("feed").toString());
        for (String role : List.of("list", "code"))
            properties.setProperty(role + "Keys", Files.readString(temp.resolve("keys/test-" + role + ".pub")));
        Path folder = Files.createDirectory(temp.resolve("mods"));
        var client = CatalogueClient.rehearsal(folder, Set.of(), properties);
        var shelf = new CatalogueShelf(client, null, folder, game -> true);
        var offer = shelf.refresh(new ModShelf.Transfer()).entries().getFirst();
        assertEquals(List.of("Sky", "River"), offer.authors());
        assertEquals("Player-made by Sky", offer.whatsNew());
        assertEquals(ModShelf.Kind.CHALLENGE, offer.kind());
        Path verified = temp.resolve("verified");
        MarketplaceBuild.verify(output.resolve("feed"), new ObjectMapper().readTree("{\"mods\":" + mods + "}"),
                properties.getProperty("listKeys"), properties.getProperty("codeKeys"), verified);
        String report = Files.readString(verified.resolve("review.md"));
        assertTrue(report.contains("Lowest engine build: 0.8.2"));
        assertTrue(report.contains("| Sky, River | Player-made by Sky |"));
        assertTrue(report.contains("| another-game |"));
    }

    @Test void withdrawingACreatorCannotTakeAnOpenGgfModWithIt() throws Exception {
        pack("", true, "[]", "helper");
        Files.move(packages.resolve("sample.jar"), packages.resolve("helper.jar"));
        Files.copy(covers.resolve("sample.png"), covers.resolve("helper.png"));
        pack("", true, "[{id: helper, versionRange: \">=1.0.0\"}]");
        refused("sample: depends on creator mod helper", "dependent", """
                {"sample":{"kind":"GAME"},
                 "helper":{"kind":"GAME","credit":"Sky","version":"1.0.0","coverSha256":"%s"}}
                """.formatted(CatalogueFiles.sha256(Files.readAllBytes(covers.resolve("helper.png")))));
    }

    @Test void checksAFeedSignedElsewhereWithItsPublicKeysAlone() throws Exception {
        pack("", true);
        Path feed = build("out", "{\"sample\":{\"kind\":\"GAME\"}}").resolve("feed");
        String list = Files.readString(temp.resolve("keys/test-list.pub")), code = Files.readString(temp.resolve("keys/test-code.pub"));
        Path checked = temp.resolve("checked");
        var settings = new ObjectMapper().readTree("{\"mods\":{\"sample\":{\"kind\":\"GAME\"}}}");
        MarketplaceBuild.verify(feed, settings, list, code, checked);
        assertTrue(Files.readString(checked.resolve("review.md")).contains("Revision 1, expires "));
        assertTrue(Files.exists(checked.resolve("downloads/sample-1.0.0.zip")));
        assertTrue(Files.exists(checked.resolve("downloads/OpenGGF-mods.zip")));
        try (var left = Files.list(checked)) { assertEquals(2, left.count(), "no settings for a test build"); }

        // The list key alone must not be enough.
        Path refused = temp.resolve("refused");
        assertThrows(IOException.class, () -> MarketplaceBuild.verify(feed, settings, list, list, refused));
        assertFalse(Files.exists(refused));

        // Nor is a signature, for a mod which this checkout does not offer.
        for (String why : List.of("Not listed", "Unfinished")) {
            var without = new ObjectMapper().readTree(why.equals("Unfinished") ? "{\"mods\":{},\"heldBack\":{\"sample\":\"Unfinished\"}}" : "{}");
            assertTrue(assertThrows(IOException.class, () -> MarketplaceBuild.verify(feed, without, list, code, refused))
                    .getMessage().startsWith("sample: " + why));
            assertFalse(Files.exists(refused));
        }
    }

    @Test void neverPublishesTimeAttack() throws Exception {
        pack("", true, "[]", "time-attack");
        refused("Only ever comes with the game", "racing", "{\"time-attack\":{\"kind\":\"GAME\"}}");
    }

    @Test void listsWhatAModNeedsFromItsManifestAndWhatIsNewInExactlyThisVersion() throws Exception {
        pack("", true, "[{id: built-in, versionRange: \">=1.2.0\"}]");
        String mods = "{\"sample\":{\"kind\":\"GAME\",\"whatsNew\":{\"%s\":\"%s\"}}}";
        refused("Say what is new in 1.0.0", "old-news", mods.formatted("0.9.0", "Older news."));
        refused("one plain line of up to 280", "long-news", mods.formatted("1.0.0", "x".repeat(281)));
        pack("", true, "[{id: helper, versionRange: \">=1.2.0\"}]");
        refused("sample: needs helper 1.2.0, which this list does not offer", "alone", mods.formatted("1.0.0", "New."));
        pack("", true, "[{id: built-in, versionRange: \"1.2.0\"}]");
        refused("by its lowest version only", "exact", mods.formatted("1.0.0", "New."));
    }

    @Test void refusesWhatAPlayerCouldNotUse() throws Exception {
        pack("", false);
        refused("Expected Android code, or a reason", "no-android", "{\"sample\":{\"kind\":\"GAME\"}}");
        refused("other: no package was built", "missing", "{\"sample\":{\"kind\":\"GAME\"},\"other\":{\"kind\":\"GAME\"}}");
        refused("Not listed", "unlisted", "{}");
        pack("com.openggf.GameLoop.class.getName();", true);
        refused("outside the Mod API", "outsider", "{\"sample\":{\"kind\":\"GAME\"}}");
        pack("", true);
        Files.write(covers.resolve("sample.png"), PngCodec.encode(PixelImage.blank(103, 60)));
        refused("sample.jar", "wrong-cover", "{\"sample\":{\"kind\":\"GAME\"}}");
    }

    @Test void neverPutsATestKeyWhereItCouldBePublished() throws Exception {
        pack("", true);
        String mods = "{\"sample\":{\"kind\":\"GAME\"}}";
        Path real = Files.createDirectory(temp.resolve("real"));
        Path alias = temp.resolve("alias");
        try { Files.createSymbolicLink(alias, real); } catch (IOException | UnsupportedOperationException none) { alias = real; }
        for (Path keys : new Path[]{real.resolve("out"), real.resolve("out/feed"), alias.resolve("out/feed/packages"), real, alias}) {
            var failure = assertThrows(IOException.class, () -> build(real.resolve("out"), mods, keys));
            assertTrue(failure.getMessage().contains("Keep the keys apart"), failure::getMessage);
            try (var left = Files.list(real)) { assertEquals(0, left.count(), "nothing was created"); }
        }

        // A key which reached a package some other way.
        build("out", mods);
        try (var jar = java.nio.file.FileSystems.newFileSystem(packages.resolve("sample.jar"))) {
            Files.writeString(jar.getPath("notes.txt"), "key: " + java.util.Base64.getEncoder()
                    .encodeToString(Files.readAllBytes(temp.resolve("keys/test-list.pkcs8"))));
        }
        var failure = assertThrows(IOException.class, () -> build("leak", mods));
        assertTrue(failure.getMessage().contains("holds a private key"), failure::getMessage);
        assertFalse(Files.exists(temp.resolve("leak")), "nothing is left to publish");
    }

    @Test void refusesEngineOnlyMembersOfPublishedTypes() throws Exception {
        pack("com.openggf.graphics.GraphicsManager.getInstance();", true);
        refused("outside the Mod API", "member", "{\"sample\":{\"kind\":\"GAME\"}}");
    }

    @Test void rehearsesAModWhichNeedsABuiltInMod() throws Exception {
        pack("", true, "[{id: built-in, versionRange: \">=1.2.0\"}]");
        Path output = build("out", "{\"sample\":{\"kind\":\"GAME\"}}");
        assertTrue(Files.readString(output.resolve("review.md")).contains("| built-in 1.2.0 |"));
    }
}
