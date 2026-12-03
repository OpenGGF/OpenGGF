package com.openggf.tests;

import com.openggf.tools.modsdk.GgfModCli;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Builds the maintained Lab through the candidate mod packager for production-path tests. */
public final class ExampleMutatorsPackage {
    private ExampleMutatorsPackage() { }

    public static Path build(Path directory) throws IOException {
        Path project = Path.of("examples/example-mutators");
        Path classes = Files.createDirectories(directory.resolve("classes"));
        var args = new ArrayList<>(List.of("--release", "25", "-classpath", System.getProperty("java.class.path"),
                "-d", classes.toString()));
        try (var sources = Files.walk(project.resolve("src/main/java"))) {
            sources.filter(path -> path.toString().endsWith(".java")).sorted().map(Path::toString).forEach(args::add);
        }
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new)));
        Path manifest = classes.resolve("META-INF/openggf-mod.yaml");
        Files.createDirectories(manifest.getParent());
        Files.copy(project.resolve("src/main/resources/META-INF/openggf-mod.yaml"), manifest);
        Path jar = directory.resolve("example-mutators.jar");
        assertEquals(0, GgfModCli.run(new String[] {
                "package", "--input", classes.toString(), "--out", jar.toString(), "--warnings", "error"
        }, System.out));
        return jar;
    }
}
