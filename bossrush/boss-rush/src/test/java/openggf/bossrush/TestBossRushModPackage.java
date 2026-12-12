package openggf.bossrush;

import com.openggf.tools.modsdk.BundledModPackager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;
import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.jupiter.api.Assertions.*;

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
        }
    }
}
