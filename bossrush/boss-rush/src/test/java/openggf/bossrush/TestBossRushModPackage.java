package openggf.bossrush;

import com.openggf.tools.modsdk.BundledModPackager;
import com.openggf.mods.testing.ModTestKit;
import com.openggf.mods.ui.MenuTheme;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;
import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;

class TestBossRushModPackage {
    @TempDir Path temp;

    @Test
    void releaseIncludesABuildPinnedBossRushModEnabledByDefault() throws Exception {
        String project = "bossrush/boss-rush";
        var pom = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(Path.of("pom.xml").toFile());
        String packaged = pom.getElementsByTagName("openggf.bundled.mods").item(0).getTextContent();
        assertTrue(List.of(packaged.split(",")).contains(project));

        Path output = temp.resolve("bundled");
        var manifest = BundledModPackager.packageProjects(Path.of("").toAbsolutePath(), output,
                temp.resolve("manifest.json"), List.of(project), System.getProperty("java.class.path"), System.out);
        var entry = manifest.mods().getFirst();
        assertEquals("boss-rush", entry.id());
        assertTrue(entry.enabledByDefault());
        Path jar = output.resolve(entry.file());
        assertEquals(entry.size(), Files.size(jar));
        try (var archive = new JarFile(jar.toFile())) {
            assertNotNull(archive.getJarEntry("META-INF/openggf-mod.yaml"));
            assertNotNull(archive.getJarEntry("openggf/bossrush/BossRushMod.class"));
            assertNotNull(archive.getJarEntry("i18n/source/boss-rush.arb"));
            assertNotNull(archive.getJarEntry("i18n/locales/ja.arb"));
            assertNotNull(archive.getJarEntry("i18n/locales/ar.arb"));
        }

        try (var kit = com.openggf.mods.testing.ModTestKit.openTrusted(output, temp.resolve("saves"))) {
            var descriptor = kit.catalog().effective().orderedEnabled().getFirst();
            assertTrue(descriptor.findings().isEmpty(), descriptor.findings()::toString);
            assertTrue(descriptor.messages().present());
            assertEquals(List.of("ar", "bn", "de", "es", "es-419", "fr", "hi", "id", "it", "ja",
                    "ko", "pl", "pt-BR", "pt-PT", "ru", "th", "ur", "zh-Hans", "zh-Hant"),
                    descriptor.messages().locales());
            assertEquals("Boss Rush", descriptor.displayName());
            assertEquals("Boss Rush", kit.titleEntry("boss-rush").displayLabel());

            var gameplay = new com.openggf.mods.scene.SceneGameplay() {
                @Override public List<String> availableGames() { return List.of("s1", "s2", "s3k"); }
                @Override public com.openggf.mods.run.RunHandle launch(com.openggf.mods.run.RunSpec spec,
                                                                       com.openggf.mods.run.RunHost runHost) {
                    throw new UnsupportedOperationException("No run launch in package test");
                }
            };
            var svc = new com.openggf.mods.scene.host.SceneServices(null, null, temp.resolve("saves"),
                    null, () -> { }, () -> { }, null, gameplay);
            kit.sceneHost().open(kit.titleEntry("boss-rush").scene(), svc, 320, 224);
            kit.tick();
            assertFalse(kit.draw().isEmpty());

            com.openggf.i18n.UiMessages.selectLanguage("ja");
            assertEquals("ボスラッシュ", descriptor.displayName());
            assertEquals("ボスラッシュ", kit.titleEntry("boss-rush").displayLabel());
            kit.tick();
            assertFalse(kit.draw().isEmpty());

            com.openggf.i18n.UiMessages.selectLanguage("ar");
            assertEquals("مواجهة الزعماء", descriptor.displayName());
            kit.tick();
            assertFalse(kit.draw().isEmpty());

            com.openggf.i18n.UiMessages.selectLanguage("es-419");
            assertEquals("Asalto de jefes", descriptor.displayName());
            // The full route includes the flight exception, so all four rule notices must fit
            // between Difficulty and Start even at the narrowest supported width.
            press(kit, GLFW_KEY_DOWN);
            press(kit, GLFW_KEY_DOWN);
            press(kit, GLFW_KEY_DOWN);
            press(kit, GLFW_KEY_RIGHT);
            press(kit, GLFW_KEY_DOWN);
            for (String tag : java.util.stream.Stream.concat(java.util.stream.Stream.of("en"),
                    descriptor.messages().locales().stream()).toList()) {
                com.openggf.i18n.UiMessages.selectLanguage(tag);
                kit.tick();
                var frame = kit.draw();
                double start = frame.stream().filter(op -> op.tint() == MenuTheme.FOCUS_FILL)
                        .mapToDouble(op -> op.y0()).min().orElseThrow();
                assertTrue(start > 175, tag + " skips locked setup rows");
                var lastLine = frame.stream().filter(op -> op.tint() == MenuTheme.GREEN
                        && op.y0() > 85 && op.y0() < MenuTheme.FOOTER_Y).toList();
                assertFalse(lastLine.isEmpty(), tag + " shows the records rule");
                assertTrue(lastLine.stream().allMatch(op -> op.y1() <= start && op.x0() >= 0 && op.x1() <= 320),
                        () -> tag + " rule reaches y=" + lastLine.stream().mapToDouble(op -> op.y1()).max()
                                + " with Start at " + start);
            }
            assertTrue(kit.findings().isEmpty(), kit.findings()::toString);
            assertTrue(kit.disabledOwners().isEmpty());
        } finally {
            com.openggf.i18n.UiMessages.selectLanguage("en");
        }
    }

    private static void press(ModTestKit kit, int key) {
        kit.input().key(key, true);
        kit.tick();
        kit.input().key(key, false);
        kit.tick();
    }
}
