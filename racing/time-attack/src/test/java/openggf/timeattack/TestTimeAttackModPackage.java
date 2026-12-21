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

        // Verify the packaged catalog translates the mod name, named card entry and scene live across all 19 locales.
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
            assertEquals("Time Attack", kit.cardEntry("time-attack", "online").displayLabel());

            var gameplay = new com.openggf.mods.scene.SceneGameplay() {
                @Override public List<String> availableGames() { return List.of("s2"); }
                @Override public com.openggf.mods.run.RunHandle launch(com.openggf.mods.run.RunSpec spec,
                                                                       com.openggf.mods.run.RunHost runHost) {
                    throw new UnsupportedOperationException("No run launch in package test");
                }
            };
            var svc = new com.openggf.mods.scene.host.SceneServices(null, null, temp.resolve("saves"),
                    null, () -> { }, () -> { }, null, gameplay);
            kit.sceneHost().open(kit.cardEntry("time-attack", "online").scene(), svc, 400, 224);
            kit.tick();
            assertFalse(kit.draw().isEmpty());

            com.openggf.i18n.UiMessages.selectLanguage("de");
            assertEquals("Zeitangriff", descriptor.displayName());
            assertEquals("Zeitangriff", kit.cardEntry("time-attack", "online").displayLabel());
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

            // Live language switch updates cached menu statuses ("Saved") immediately without re-saving.
            com.openggf.i18n.UiMessages.selectLanguage("en");
            var liveMessages = descriptor.messages();
            Path ghosts = Files.createDirectory(temp.resolve("live-ghosts"));
            Path idDir = Files.createDirectory(temp.resolve("live-id"));
            Files.writeString(idDir.resolve("player-identity.key"), "dummy");
            var liveScene = new TimeAttackScene(ghosts, idDir, "", liveMessages);
            liveScene.enter(new com.openggf.mods.scene.SceneContext() {
                @Override public String ownerModId() { return "time-attack"; }
                @Override public int width() { return 320; }
                @Override public int height() { return 224; }
                @Override public long ticks() { return 0; }
                @Override public boolean buttonDown(int buttons) { return false; }
                @Override public boolean buttonPressed(int buttons) { return false; }
                @Override public boolean buttonRepeated(int buttons) { return false; }
                @Override public boolean keyDown(int key) { return false; }
                @Override public boolean keyPressed(int key) { return false; }
                @Override public com.openggf.mods.ModMessages messages() { return liveMessages; }
                @Override public com.openggf.mods.scene.SceneStorage storage() {
                    return new com.openggf.mods.scene.SceneStorage() {
                        final java.util.Map<String, String> files = new java.util.HashMap<>();
                        @Override public java.util.Optional<String> read(String name) { return java.util.Optional.ofNullable(files.get(name)); }
                        @Override public boolean write(String name, String value) { files.put(name, value); return true; }
                        @Override public java.util.Optional<byte[]> readBytes(String name) { return java.util.Optional.empty(); }
                        @Override public boolean writeBytes(String name, byte[] value) { return false; }
                        @Override public boolean delete(String name) { return files.remove(name) != null; }
                        @Override public List<String> list() { return List.copyOf(files.keySet()); }
                    };
                }
                @Override public com.openggf.mods.scene.SceneGameplay gameplay() { return gameplay; }
                @Override public com.openggf.control.LogicalInputSnapshot input() { return com.openggf.control.LogicalInputSnapshot.neutral(); }
                @Override public com.openggf.control.PhysicalInput physicalInput() { return com.openggf.control.PhysicalInput.neutral(); }
                @Override public com.openggf.mods.scene.SceneMouse mouse() { return com.openggf.mods.scene.SceneMouse.none(); }
                @Override public com.openggf.mods.scene.SceneClipboard clipboard() { return text -> () -> com.openggf.mods.scene.SceneClipboard.Result.UNAVAILABLE; }
                @Override public com.openggf.mods.scene.SceneArt art() { return null; }
                @Override public com.openggf.mods.scene.SceneAudio audio() { return null; }
                @Override public void exitToGameTitle() { }
                @Override public void exitToMasterTitle() { }
            });
            var changed = TimeAttackScene.class.getDeclaredMethod("settingsChanged");
            changed.setAccessible(true);
            changed.invoke(liveScene);
            assertEquals("Saved", liveScene.status());
            com.openggf.i18n.UiMessages.selectLanguage("de");
            assertEquals("Gespeichert", liveScene.status());
            com.openggf.i18n.UiMessages.selectLanguage("ar");
            assertEquals("تم الحفظ", liveScene.status());
            com.openggf.i18n.UiMessages.selectLanguage("th");
            assertEquals("บันทึกแล้ว", liveScene.status());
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
