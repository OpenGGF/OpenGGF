package openggf.timeattack;

import com.openggf.tools.modsdk.GgfModCli;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The bundled Time Attack mod must package through {@code ggfmod} with warnings as errors, exactly
 * as the release build packages it: only public Mod API engine types, no static state the mod
 * validator rejects, no classes in reserved engine packages.
 */
class TestTimeAttackModPackage {
    @TempDir
    Path temp;

    @Test
    void modPackagesThroughGgfmodWithWarningsAsErrors() throws Exception {
        Path project = Path.of("racing/time-attack");
        Path classes = Files.createDirectory(temp.resolve("classes"));
        List<String> args = new ArrayList<>(List.of("--release", "25", "-nowarn",
                "-cp", System.getProperty("java.class.path"), "-d", classes.toString()));
        try (Stream<Path> files = Files.walk(project.resolve("src/main/java"))) {
            files.filter(p -> p.toString().endsWith(".java")).sorted().forEach(p -> args.add(p.toString()));
        }
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new)));
        Path resources = project.resolve("src/main/resources");
        try (Stream<Path> files = Files.walk(resources)) {
            for (Path source : files.sorted().toList()) {
                Path target = classes.resolve(resources.relativize(source).toString());
                if (Files.isDirectory(source)) Files.createDirectories(target);
                else Files.copy(source, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }

        ByteArrayOutputStream report = new ByteArrayOutputStream();
        Path jar = temp.resolve("time-attack.jar");
        int status = GgfModCli.run(new String[] {"package", "--input", classes.toString(),
                "--out", jar.toString(), "--warnings", "error"},
                new PrintStream(report, true, StandardCharsets.UTF_8));
        String text = report.toString(StandardCharsets.UTF_8);
        assertEquals(0, status, text);
        assertTrue(text.contains("Validation passed: 0 findings"), text);

        // Verify the packaged catalog translates the mod name, title entry and scene live across all 19 locales.
        Path repo = Files.createDirectory(temp.resolve("repo"));
        Files.copy(jar, repo.resolve("time-attack.jar"));
        try (var kit = com.openggf.mods.testing.ModTestKit.openTrusted(repo, temp.resolve("saves"))) {
            var descriptor = kit.catalog().effective().orderedEnabled().getFirst();
            assertTrue(descriptor.findings().isEmpty(), descriptor.findings()::toString);
            assertTrue(descriptor.messages().present());
            assertEquals(List.of("ar", "bn", "de", "es", "es-419", "fr", "hi", "id", "it", "ja",
                    "ko", "pl", "pt-BR", "pt-PT", "ru", "th", "ur", "zh-Hans", "zh-Hant"),
                    descriptor.messages().locales());
            assertEquals("Time Attack", descriptor.displayName());
            assertEquals("Time Attack", kit.titleEntry("time-attack").displayLabel());

            var gameplay = new com.openggf.mods.scene.SceneGameplay() {
                @Override public List<String> availableGames() { return List.of("s2"); }
                @Override public com.openggf.mods.run.RunHandle launch(com.openggf.mods.run.RunSpec spec,
                                                                       com.openggf.mods.run.RunHost runHost) {
                    throw new UnsupportedOperationException("No run launch in package test");
                }
            };
            var svc = new com.openggf.mods.scene.host.SceneServices(null, null, temp.resolve("saves"),
                    null, () -> { }, () -> { }, null, gameplay);
            kit.sceneHost().open(kit.titleEntry("time-attack").scene(), svc, 400, 224);
            kit.tick();
            assertFalse(kit.draw().isEmpty());

            com.openggf.i18n.UiMessages.selectLanguage("de");
            assertEquals("Zeitangriff", descriptor.displayName());
            assertEquals("Zeitangriff", kit.titleEntry("time-attack").displayLabel());
            kit.tick();
            assertFalse(kit.draw().isEmpty());

            com.openggf.i18n.UiMessages.selectLanguage("ja");
            assertEquals("タイムアタック", descriptor.displayName());
            kit.tick();
            assertFalse(kit.draw().isEmpty());

            com.openggf.i18n.UiMessages.selectLanguage("ar");
            assertEquals("سباق الزمن", descriptor.displayName());
            kit.tick();
            assertFalse(kit.draw().isEmpty());

            com.openggf.i18n.UiMessages.selectLanguage("es-419");
            assertEquals("Contrarreloj", descriptor.displayName());
            assertTrue(kit.findings().isEmpty(), kit.findings()::toString);
            assertTrue(kit.disabledOwners().isEmpty());
        } finally {
            com.openggf.i18n.UiMessages.selectLanguage("en");
        }
    }

    @Test
    void releaseBuildBundlesTheMod() throws Exception {
        String pom = Files.readString(Path.of("pom.xml"));
        var document = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder().parse(new java.io.ByteArrayInputStream(pom.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        String configured = document.getElementsByTagName("openggf.bundled.mods").item(0).getTextContent();
        assertTrue(java.util.Arrays.asList(configured.split(",")).contains("racing/time-attack"),
                "Time Attack remains a bundled first-party mod alongside other bundles");
    }
}
