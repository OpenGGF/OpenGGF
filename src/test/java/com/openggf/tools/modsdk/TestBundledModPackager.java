package com.openggf.tools.modsdk;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.ModSubsystem;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.BundledModManifest;
import com.openggf.mods.BundledModSource;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.mods.code.ModRuntime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipInputStream;

import static com.openggf.mods.ModApiFixtures.CURRENT_API_RANGE;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The bundled-mod build step end to end with a test-only payload: package a real example
 * project the way Maven does, then boot it from both distribution shapes and load its code.
 */
class TestBundledModPackager {
    private static final Path BASEDIR = Path.of("").toAbsolutePath();

    @TempDir Path temp;

    @Test void projectDefaultsAreWrittenIntoThePinnedManifest() throws Exception {
        Path checkout = temp.resolve("checkout");
        Path project = checkout.resolve("examples/hello-scene");
        try (var files = Files.walk(BASEDIR.resolve("examples/hello-scene/src"))) {
            for (Path source : files.toList()) {
                Path destination = project.resolve("src").resolve(
                        BASEDIR.resolve("examples/hello-scene/src").relativize(source));
                if (Files.isDirectory(source)) Files.createDirectories(destination);
                else Files.copy(source, destination);
            }
        }
        Files.writeString(project.resolve("bundled.properties"), "enabledByDefault=false\n");
        // Android uses an isolated Maven build directory, with its own generated art.
        Path build = temp.resolve("isolated-build");
        Path generated = Files.createDirectories(build.resolve(
                "bundled-mod-resources/examples/hello-scene"));
        Files.writeString(generated.resolve("bundled-art.txt"), "prepared art");
        Path output = build.resolve("bundled");
        BundledModManifest manifest = BundledModPackager.packageProjects(checkout, output,
                temp.resolve("manifest.json"), List.of("examples/hello-scene"),
                System.getProperty("java.class.path"), System.out);
        assertFalse(manifest.mods().getFirst().enabledByDefault());
        try (java.util.jar.JarFile jar = new java.util.jar.JarFile(
                output.resolve(manifest.mods().getFirst().file()).toFile())) {
            assertEquals("prepared art", new String(jar.getInputStream(
                    jar.getJarEntry("bundled-art.txt")).readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test void examplePayloadPackagesBootsTrustedAndLoadsFromAnInstallDirectory() throws Exception {
        Path install = temp.resolve("install");
        Path classes = Files.createDirectories(temp.resolve("engine-classes"));
        Path manifestFile = classes.resolve(BundledModManifest.RESOURCE);

        BundledModManifest manifest = packageProjects(install.resolve("bundled"), manifestFile,
                List.of("examples/hello-scene"));

        BundledModManifest.Entry entry = manifest.mods().getFirst();
        assertEquals("hello-scene", entry.id());
        assertEquals("Hello Scene", entry.listing().name());
        assertEquals("s3k", entry.listing().baseGame());
        assertEquals("OpenGGF contributors", entry.listing().authors());
        assertFalse(entry.listing().description().isBlank());
        assertEquals("hello-scene-" + entry.version() + ".jar", entry.file());
        assertEquals(manifest, BundledModManifest.parse(Files.readAllBytes(manifestFile)));
        byte[] jar = Files.readAllBytes(install.resolve("bundled").resolve(entry.file()));
        assertEquals(entry.size(), jar.length);
        assertEquals(entry.sha256(), BundledModPackager.sha256(jar));
        try (ZipInputStream archive = new ZipInputStream(new ByteArrayInputStream(jar))) {
            int classCount = 0;
            for (var payload = archive.getNextEntry(); payload != null; payload = archive.getNextEntry()) {
                if (!payload.getName().endsWith(".class")) continue;
                byte[] header = archive.readNBytes(8);
                assertEquals(8, header.length, payload.getName());
                assertEquals(69, Short.toUnsignedInt(ByteBuffer.wrap(header).getShort(6)),
                        "bundled classes must target Java 25: " + payload.getName());
                classCount++;
            }
            assertTrue(classCount > 0, "the packaged example must contain compiled classes");
        }

        assertFalse(Files.exists(install.resolve("bundled-work")), "compile scratch is removed");

        BundledModManifest again = packageProjects(temp.resolve("rebuild"), temp.resolve("rebuild.json"),
                List.of("examples/hello-scene"));
        assertEquals(entry.sha256(), again.mods().getFirst().sha256(), "packaging is reproducible");

        try (URLClassLoader resources = new URLClassLoader(new URL[]{classes.toUri().toURL()}, null)) {
            assertLoadsTrusted(resources, Optional.of(install), entry);
        }
    }

    @Test void universalJarShapeEmbedsThePayloadAndExtractsItToTheCache() throws Exception {
        Path classpath = Files.createDirectories(temp.resolve("universal"));
        Path jars = temp.resolve("target/bundled");
        BundledModManifest manifest = packageProjects(jars, classpath.resolve(BundledModManifest.RESOURCE),
                List.of("examples/hello-scene"));
        BundledModManifest.Entry entry = manifest.mods().getFirst();
        Path embedded = classpath.resolve(BundledModManifest.EMBEDDED_PREFIX + entry.file());
        Files.createDirectories(embedded.getParent());
        Files.copy(jars.resolve(entry.file()), embedded);

        try (URLClassLoader resources = new URLClassLoader(new URL[]{classpath.toUri().toURL()}, null)) {
            assertLoadsTrusted(resources, Optional.empty(), entry);
        }
        assertTrue(Files.isRegularFile(temp.resolve("saves/bundled-mod-cache").resolve(entry.sha256() + ".jar")));
    }

    @Test void emptyListWritesAnEmptyManifestAndRemovesStaleJars() throws Exception {
        Path output = Files.createDirectories(temp.resolve("bundled"));
        Files.write(output.resolve("stale-1.0.0.jar"), new byte[]{1});
        Path manifestFile = temp.resolve("classes/" + BundledModManifest.RESOURCE);

        BundledModManifest manifest = packageProjects(output, manifestFile, BundledModPackager.projects(" , "));

        assertTrue(manifest.isEmpty());
        assertEquals(BundledModManifest.EMPTY, BundledModManifest.parse(Files.readAllBytes(manifestFile)));
        try (var files = Files.list(output)) {
            assertEquals(List.of(), files.toList());
        }
        assertEquals(List.of("a", "b/c"), BundledModPackager.projects("a, b/c\n"));
    }

    private static void copyHelloScene(Path project) throws Exception {
        try (var files = Files.walk(BASEDIR.resolve("examples/hello-scene/src/main"))) {
            for (Path source : files.toList()) {
                Path destination = project.resolve("src/main").resolve(
                        BASEDIR.resolve("examples/hello-scene/src/main").relativize(source));
                if (Files.isDirectory(source)) Files.createDirectories(destination);
                else Files.copy(source, destination);
            }
        }
    }

    @Test void projectsWithTheSameFolderNameHaveIndependentClassesAndResources() throws Exception {
        Path checkout = temp.resolve("checkout");
        List<String> projects = List.of("first/pack", "second/pack");
        for (String project : projects) copyHelloScene(checkout.resolve(project));
        Path first = checkout.resolve("first/pack/src/main");
        Files.writeString(first.resolve("java/OnlyFirst.java"), "class OnlyFirst {}");
        Files.writeString(first.resolve("resources/private.txt"), "first project only");
        Path second = checkout.resolve("second/pack/src/main/resources/META-INF/openggf-mod.yaml");
        Files.writeString(second, Files.readString(second).replace("id: hello-scene", "id: second-scene"));

        Path output = temp.resolve("bundled");
        var manifest = BundledModPackager.packageProjects(checkout, output, temp.resolve("manifest.json"),
                projects, System.getProperty("java.class.path"), System.out);
        assertEquals(2, manifest.mods().size());
        for (var entry : manifest.mods()) {
            try (var jar = new java.util.jar.JarFile(output.resolve(entry.file()).toFile())) {
                boolean firstProject = entry.id().equals("hello-scene");
                assertEquals(firstProject, jar.getEntry("OnlyFirst.class") != null, entry.id());
                assertEquals(firstProject, jar.getEntry("private.txt") != null, entry.id());
            }
        }
    }

    @Test void onlyTrustedBuildsGenerateResourcesAndValidateTheResult() throws Exception {
        Path checkout = temp.resolve("test checkout");
        String name = "examples/translated";
        Path project = checkout.resolve(name);
        copyHelloScene(project);
        Path script = project.resolve("generate_resources.py");
        Files.writeString(script, """
                import os, sys
                from pathlib import Path
                output = Path(sys.argv[1])
                assert output.is_absolute() and os.environ["OPENGGF_CLI_CLASSPATH"]
                assert (output / "i18n/locales/de.arb").is_file()
                (output / "generated.txt").write_bytes(Path("input.txt").read_bytes())
                """);
        Path out = temp.resolve("out");
        String classpath = System.getProperty("java.class.path");
        // The ordinary entry point must not run a project script. Its input doesn't even exist yet.
        var plain = BundledModPackager.packageProjects(checkout, out, temp.resolve("plain.json"),
                List.of(name), classpath, System.out);
        Files.writeString(project.resolve("input.txt"), "built asset");
        String python = System.getProperty("bundled.python",
                System.getProperty("os.name", "").startsWith("Windows") ? "python" : "python3");
        var generated = BundledModPackager.packageProjects(checkout, out, temp.resolve("generated.json"),
                List.of(name), null, "true", python, classpath, System.out);
        var entry = generated.mods().getFirst();
        assertNotEquals(plain.mods().getFirst().sha256(), entry.sha256());
        try (var jar = new java.util.jar.JarFile(out.resolve(entry.file()).toFile())) {
            assertEquals("built asset", new String(jar.getInputStream(jar.getJarEntry("generated.txt")).readAllBytes(),
                    StandardCharsets.UTF_8));
        }
        assertFalse(Files.exists(project.resolve("src/main/resources/generated.txt")));

        Files.writeString(script, "import sys, pathlib\npathlib.Path(sys.argv[1], 'i18n/locales/de.arb').write_text('{')");
        Path rejected = temp.resolve("rejected.json");
        ByteArrayOutputStream log = new ByteArrayOutputStream();
        assertThrows(IllegalStateException.class, () -> BundledModPackager.packageProjects(checkout, out,
                rejected, List.of(name), null, "true", python, classpath, new PrintStream(log)));
        assertTrue(log.toString(StandardCharsets.UTF_8).contains("MOD_CATALOG_LOCALE_INVALID"));
        Files.writeString(script, "raise SystemExit(7)");
        var failure = assertThrows(java.io.IOException.class, () -> BundledModPackager.packageProjects(checkout,
                out, rejected, List.of(name), null, "true", python, classpath, System.out));
        assertTrue(failure.getMessage().contains("exit 7"), failure::getMessage);
        assertFalse(Files.exists(rejected));
    }

    /** Bundled racing/boss-rush mods ship i18n/ like examples; a broken catalog fails the build. */
    @Test void bundledProjectsPackTheirTextCatalogAndRejectABrokenOne() throws Exception {
        Path checkout = temp.resolve("checkout");
        Path project = checkout.resolve("racing/translated");
        copyHelloScene(project);
        Path output = temp.resolve("out");
        BundledModManifest manifest = BundledModPackager.packageProjects(checkout, output,
                temp.resolve("m.json"), List.of("racing/translated"), System.getProperty("java.class.path"),
                System.out);
        try (java.util.jar.JarFile jar = new java.util.jar.JarFile(
                output.resolve(manifest.mods().getFirst().file()).toFile())) {
            assertNotNull(jar.getJarEntry("i18n/source/hello-scene.arb"));
            assertNotNull(jar.getJarEntry("i18n/locales/de.arb"));
            assertNotNull(jar.getJarEntry("i18n/locales/es-419.arb"));
        }

        Files.writeString(project.resolve("src/main/resources/i18n/locales/de.arb"), "{ not json");
        ByteArrayOutputStream log = new ByteArrayOutputStream();
        IllegalStateException failure = assertThrows(IllegalStateException.class, () ->
                BundledModPackager.packageProjects(checkout, output, temp.resolve("m.json"),
                        List.of("racing/translated"), System.getProperty("java.class.path"),
                        new PrintStream(log, true, StandardCharsets.UTF_8)));
        assertTrue(failure.getMessage().contains("warnings are errors"), failure.getMessage());
        assertTrue(log.toString(StandardCharsets.UTF_8).contains("MOD_CATALOG_LOCALE_INVALID"),
                () -> log.toString(StandardCharsets.UTF_8));

        // Only the engine build may carry the host catalog marker.
        Files.copy(BASEDIR.resolve("examples/hello-scene/src/main/resources/i18n/locales/de.arb"),
                project.resolve("src/main/resources/i18n/locales/de.arb"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(project.resolve("src/main/resources/" + com.openggf.i18n.ScopedCatalog.HOST_MARKER_ENTRY), "#");
        ByteArrayOutputStream markerLog = new ByteArrayOutputStream();
        assertThrows(IllegalStateException.class, () ->
                BundledModPackager.packageProjects(checkout, output, temp.resolve("m.json"),
                        List.of("racing/translated"), System.getProperty("java.class.path"),
                        new PrintStream(markerLog, true, StandardCharsets.UTF_8)));
        assertTrue(markerLog.toString(StandardCharsets.UTF_8).contains("MOD_CATALOG_HOST_MARKER"),
                () -> markerLog.toString(StandardCharsets.UTF_8));
    }

    @Test void validatorWarningsFailUnlessTheExampleIsOnTheMigrationList() throws Exception {
        Path project = temp.resolve("checkout/examples/leaky");
        Files.createDirectories(project.resolve("src/main/java/leaky"));
        Files.writeString(project.resolve("src/main/java/leaky/LeakyMod.java"), """
                package leaky;
                public final class LeakyMod implements com.openggf.mods.code.GgfMod {
                    @Override public void register(com.openggf.mods.code.ModContext context) {
                        // Engine internals outside the @ModApi surface are a validator warning.
                        com.openggf.game.save.SavePaths.root();
                    }
                }
                """);
        Path manifest = project.resolve("src/main/resources/META-INF/openggf-mod.yaml");
        Files.createDirectories(manifest.getParent());
        Files.writeString(manifest, """
                formatVersion: 1
                id: leaky
                name: Leaky
                version: 1.0.0
                authors: [OpenGGF]
                description: Uses an engine internal.
                engineApiRange: "%s"
                type: patch
                baseGame: s2
                entrypoint: leaky.LeakyMod
                dependencies: []
                audioOverrides: {}
                artOverrides: {}
                """.formatted(CURRENT_API_RANGE));
        Path checkout = temp.resolve("checkout");
        ByteArrayOutputStream log = new ByteArrayOutputStream();
        IllegalStateException failure = assertThrows(IllegalStateException.class, () ->
                BundledModPackager.packageProjects(checkout, temp.resolve("out"), temp.resolve("m.json"),
                        List.of("examples/leaky"), System.getProperty("java.class.path"),
                        new PrintStream(log, true, StandardCharsets.UTF_8)));
        assertTrue(failure.getMessage().contains("warnings are errors"), failure.getMessage());
        assertTrue(log.toString(StandardCharsets.UTF_8).contains("NON_API_ENGINE_REFERENCE"));
        assertFalse(Files.exists(temp.resolve("m.json")), "a failed build publishes no manifest");

        Path migrationList = checkout.resolve("tools/modding/supported-consumption-pending.txt");
        Files.createDirectories(migrationList.getParent());
        Files.writeString(migrationList, "leaky\n");
        BundledModManifest bundled = BundledModPackager.packageProjects(checkout,
                temp.resolve("out"), temp.resolve("m.json"), List.of("examples/leaky"),
                System.getProperty("java.class.path"), System.out);
        assertEquals("leaky", bundled.mods().getFirst().id());

        assertThrows(IllegalArgumentException.class, () -> BundledModPackager.packageProjects(checkout,
                temp.resolve("out"), temp.resolve("m.json"), List.of("../outside"),
                System.getProperty("java.class.path"), System.out));
    }

    @Test void generatedOverlayIsPackedIntoEveryModBeforeHashingAndReadableAsAnAsset() throws Exception {
        Path overlay = Files.createDirectories(temp.resolve("overlay"));
        BundledNetworkDefaults.write(overlay, "next", "multi-next.openggf.com");
        BundledModManifest manifest = BundledModPackager.packageProjects(BASEDIR, temp.resolve("next"),
                temp.resolve("next.json"), List.of("examples/hello-scene"), overlay,
                System.getProperty("java.class.path"), System.out);
        BundledModManifest.Entry entry = manifest.mods().getFirst();
        Path jar = temp.resolve("next").resolve(entry.file());
        try (var assets = com.openggf.io.ModAssetRoot.jar(temp.resolve("next"), jar)) {
            String text = new String(assets.readBounded(BundledNetworkDefaults.RESOURCE, 1024), StandardCharsets.UTF_8);
            assertTrue(text.contains("multiplayer.defaultMaster=multi-next.openggf.com\n"), text);
        }
        // The overlay is part of the hashed jar: another channel's build pins a different hash.
        BundledNetworkDefaults.write(overlay, "master", "multi.openggf.com");
        BundledModManifest master = BundledModPackager.packageProjects(BASEDIR, temp.resolve("master"),
                temp.resolve("master.json"), List.of("examples/hello-scene"), overlay,
                System.getProperty("java.class.path"), System.out);
        assertNotEquals(entry.sha256(), master.mods().getFirst().sha256());
        // Broken case: a generated entry may never replace a committed project resource.
        Files.createDirectories(overlay.resolve("META-INF"));
        Files.writeString(overlay.resolve("META-INF/openggf-mod.yaml"), "shadow");
        IllegalArgumentException collision = assertThrows(IllegalArgumentException.class,
                () -> BundledModPackager.packageProjects(BASEDIR, temp.resolve("shadow"), temp.resolve("shadow.json"),
                        List.of("examples/hello-scene"), overlay, System.getProperty("java.class.path"), System.out));
        assertTrue(collision.getMessage().contains("collides"), collision.getMessage());
        assertThrows(IllegalArgumentException.class, () -> BundledModPackager.packageProjects(BASEDIR,
                temp.resolve("missing"), temp.resolve("missing.json"), List.of("examples/hello-scene"),
                temp.resolve("no-overlay"), System.getProperty("java.class.path"), System.out));
    }

    @Test void buildWiringGeneratesNetworkDefaultsBeforePackagingWithTheOverlay() throws Exception {
        String pom = Files.readString(BASEDIR.resolve("pom.xml"));
        int generate = pom.indexOf("<id>generate-bundled-mod-resources</id>");
        int packageMods = pom.indexOf("<id>prepare-bundled-mods</id>");
        assertTrue(generate > 0 && generate < packageMods, "the overlay is generated before packaging");
        assertTrue(pom.contains("<argument>--catalogue=${project.basedir}/racing/deploy/master-channels.properties</argument>"));
        assertTrue(pom.contains("<argument>--channel=${openggf.multiplayer.channel}</argument>"));
        assertTrue(pom.contains("<argument>--overlay=${project.build.directory}/bundled-mod-overlay</argument>"));
        assertTrue(pom.contains("<openggf.multiplayer.channel>develop</openggf.multiplayer.channel>"),
                "local builds default to develop's master");
    }

    @Test void buildWiringEmbedsUniversalJarsAndPackagesNativeBundledMods() throws Exception {
        String pom = Files.readString(BASEDIR.resolve("pom.xml"));
        assertTrue(pom.contains("<id>prepare-bundled-mods</id>"));
        assertTrue(pom.contains("com.openggf.tools.modsdk.BundledModPackager"));
        assertTrue(pom.contains("<argument>${project.build.outputDirectory}/META-INF/openggf/bundled-mods.json</argument>"));
        assertTrue(pom.contains("<openggf.bundled.embed.directory>${project.build.directory}/bundled</openggf.bundled.embed.directory>"),
                "the universal-jar profile embeds target/bundled");
        assertFalse(pom.contains("<openggf.bundled.skip>true</openggf.bundled.skip>"), "native builds package the same mods");
        String assembly = Files.readString(BASEDIR.resolve("src/assembly/openggf-jar-with-dependencies.xml"));
        assertTrue(assembly.contains("<directory>${openggf.bundled.embed.directory}</directory>"));
        assertTrue(assembly.contains("<outputDirectory>openggf-bundled</outputDirectory>"));
        String nativeResources = Files.readString(BASEDIR.resolve(
                "src/main/resources/META-INF/native-image/com.openggf/OpenGGF/resource-config.json"));
        String recipe = Files.readString(BASEDIR.resolve("tools/native-image/build.py"));
        assertTrue(recipe.contains("META-INF/openggf/bundled-mods.json"), "native image retains the pinned manifest");
        var includes = new ObjectMapper().readTree(nativeResources).at("/resources/includes");
        String directory = "META-INF/openggf/";
        String catalogue = directory + "webzone-catalogue.properties";
        boolean includesCatalogue = false;
        for (var include : includes) {
            String pattern = include.required("pattern").asText();
            if (pattern.contains(directory)) {
                assertEquals(directory + "webzone-catalogue\\.properties", pattern,
                        "only the WebZone settings belong in the static native resource list");
            }
            includesCatalogue |= catalogue.matches(pattern);
            for (String other : List.of("bundled-mods.json", "other.properties", "private/payload.jar")) {
                assertFalse((directory + other).matches(pattern), () -> "broad native resource pattern: " + pattern);
            }
        }
        assertTrue(includesCatalogue, "the native player needs the signed catalogue settings");
        String release = Files.readString(BASEDIR.resolve(".github/workflows/release.yml"));
        assertTrue(release.contains("require_bundled(archive_path, names)"), "native archives are checked");
        assertTrue(release.contains("META-INF/openggf/bundled-mods.json"), "the universal jar manifest is checked");
    }

    private BundledModManifest packageProjects(Path output, Path manifest, List<String> projects) throws Exception {
        return BundledModPackager.packageProjects(BASEDIR, output, manifest, projects,
                System.getProperty("java.class.path"), System.out);
    }

    private void assertLoadsTrusted(ClassLoader resources, Optional<Path> install, BundledModManifest.Entry entry)
            throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods-" + install.isPresent()));
        ModSubsystem subsystem = ModSubsystem.normalBootLoader(() -> mods.toAbsolutePath().normalize(),
                ModInputLimits.production(), (game, id) -> true, new Boundary(),
                limits -> BundledModSource.open(resources, install,
                        temp.resolve("saves/bundled-mod-cache"), limits)).get();
        try {
            ModDescriptor effective = subsystem.processCatalog().effective().orderedEnabled().getFirst();
            assertEquals(entry.id(), effective.manifest().id());
            assertEquals(entry.sha256(), effective.sha256());
            assertFalse(effective.hasErrors(), () -> effective.findings().toString());
            assertEquals(java.util.Set.of(entry.id()), subsystem.trustedCodeOwners());
            try (ModRuntime runtime = new ModClassLoaderFactory(getClass().getClassLoader())
                    .create(subsystem.processCatalog().effective(), subsystem.trustedCodeOwners())) {
                assertEquals(java.util.Map.of(), runtime.rejectedOwners(), "the engine validator accepts the jar");
                assertTrue(runtime.owners().contains(entry.id()));
                assertNotNull(runtime.loadOwned(entry.id(), "hello.HelloSceneMod"));
            }
            assertFalse(Files.exists(mods.resolve("modstate.json")));
        } finally {
            subsystem.close();
        }
    }

    private static final class Boundary implements ModSubsystem.SessionAudioBoundary {
        @Override public void install(com.openggf.audio.StreamedMusicPort port) { }
        @Override public void clear() { }
    }
}
