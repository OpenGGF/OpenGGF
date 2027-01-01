package com.openggf;

import com.openggf.mods.catalogue.SignedFeed;
import com.openggf.tools.modsdk.JarPackager;
import com.openggf.tools.modsdk.ProjectScaffolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.tools.ToolProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the Release workflow asks of a packaged game, against a feed in a folder. */
class TestMarketplaceCheck {
    private static final String KEYS = "openggf.marketplace.listKeys", CODE = "openggf.marketplace.codeKeys";
    @TempDir Path temp;
    private SignedFeed feed;

    @BeforeEach void publish() throws Exception {
        feed = new SignedFeed(temp.resolve("feed"));
        Path theme = temp.resolve("theme.jar");
        JarPackager.packageDirectory(new ProjectScaffolder().scaffold(temp.resolve("theme"), "theme", "example.theme", "music")
                .resolve("src/main/resources"), theme);
        feed.publish(theme, helloScene());
    }

    @AfterEach void cleanup() { feed.close(); }

    /** The mod the release check really gets, built from its own source. */
    private Path helloScene() throws Exception {
        Path main = Path.of("examples/hello-scene/src/main"), built = temp.resolve("hello-scene");
        try (var files = Files.walk(main.resolve("resources"))) {
            for (Path file : files.toList()) Files.copy(file, built.resolve(main.resolve("resources").relativize(file).toString()));
        }
        var command = new ArrayList<>(List.of("--release", "25", "-proc:none", "-cp", System.getProperty("java.class.path"),
                "-d", built.toString()));
        try (var files = Files.walk(main.resolve("java"))) {
            files.map(Path::toString).filter(file -> file.endsWith(".java")).forEach(command::add);
        }
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, command.toArray(String[]::new)));
        Path jar = temp.resolve("hello-scene.jar");
        JarPackager.packageDirectory(built, jar);
        return jar;
    }

    private static String check(String site, String mod) throws Exception {
        var log = new ByteArrayOutputStream();
        MarketplaceCheck.run(site, mod, new PrintStream(log, true, StandardCharsets.UTF_8));
        return log.toString(StandardCharsets.UTF_8);
    }

    private static String refused(String site, String mod) {
        return assertThrows(Exception.class, () -> check(site, mod)).getMessage();
    }

    @Test void getsAModRunsItsCodeAndLeavesNothingBehind() throws Exception {
        var before = leftovers();
        String version = Files.readAllLines(Path.of("examples/hello-scene/src/main/resources/META-INF/openggf-mod.yaml")).stream()
                .filter(line -> line.startsWith("version: ")).findFirst().orElseThrow().substring("version: ".length());
        for (String mod : new String[]{null, "hello-scene"}) {
            var lines = check(null, mod).lines().toList();
            assertEquals("List: 2 mods", lines.getFirst());
            assertTrue(lines.get(1).startsWith("Got: hello-scene " + version + ", "), lines.toString());
            assertEquals(List.of("Started again: the code of hello-scene ran", "Removed: hello-scene", "PASS marketplace"),
                    lines.subList(2, lines.size()));
        }
        assertTrue(refused(null, "theme").contains("has no code"));
        assertTrue(refused(null, "unknown").contains("can't be had here"));
        assertEquals(before, leftovers(), "not even after a failure");
    }

    private static List<String> leftovers() throws Exception {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.startsWith("openggf-marketplace-check-"))
                    .sorted().toList();
        }
    }

    @Test void onlyTheKeysOfThisBuildCount() throws Exception {
        String list = System.getProperty(KEYS), code = System.getProperty(CODE);
        System.setProperty(KEYS, code);
        assertTrue(refused(null, null).contains("which this build trusts"));
        System.setProperty(KEYS, list);
        System.setProperty(CODE, list);
        assertThrows(Exception.class, () -> check(null, null));
        System.setProperty(CODE, code);
        check(null, null);

        // Another address replaces the folder, and nothing else.
        assertTrue(refused("https://localhost:1/", null).contains("no answer"));
        assertThrows(IllegalArgumentException.class, () -> check("http://localhost/", null));
        assertThrows(IllegalArgumentException.class, () -> check(temp.resolve("feed").toString(), null));

        System.setProperty("openggf.marketplace.url", "");
        try {
            System.clearProperty("openggf.marketplace.directory");
            System.setProperty(KEYS, "");
            System.setProperty(CODE, "");
            assertTrue(refused(null, null).contains("no marketplace"));
            assertTrue(refused("https://localhost:1/", null).contains("no marketplace"), "an address brings no keys");
            feed.close(); // Now this is an ordinary build again.
            System.setProperty(KEYS, list);
            assertTrue(refused(null, null).contains("only takes its own"));
        } finally {
            System.clearProperty("openggf.marketplace.url");
            System.clearProperty(KEYS);
        }
    }
}
