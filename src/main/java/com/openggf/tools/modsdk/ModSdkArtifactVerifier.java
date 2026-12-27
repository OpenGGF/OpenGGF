package com.openggf.tools.modsdk;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.ClassEntry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import javax.tools.ToolProvider;

/** Post-package verification for the two-artifact SDK distribution contract. */
public final class ModSdkArtifactVerifier {
    /** SDK classes the level editor runs, so every engine artifact carries them; pom.xml keeps the same list. */
    public static final Set<String> SHARED_WITH_ENGINE = Set.of("ArtConverter", "BakedSheetWriter", "JarPackager",
            "ModJarValidator", "NoClobberPublisher");
    private static final String TOOLS = "com/openggf/tools/modsdk/";

    private ModSdkArtifactVerifier() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 4) {
            throw new IllegalArgumentException("engine, fat engine, SDK and Javadoc jars required");
        }
        Path engine=Path.of(args[0]), fat=Path.of(args[1]), sdk=Path.of(args[2]);
        rejectTooling(engine); rejectTooling(fat); verifySdk(sdk);
        requireOwnClasses(engine); requireOwnClasses(fat);
        verifyJavadoc(Path.of(args[3]));
        verifyCompiledConsumer(fat, sdk);
        Result combined = launch(fat, sdk);
        if (combined.exitCode != 1 || !combined.output.contains("MOD_JAR_INVALID"))
            throw new IllegalStateException("CLI did not launch with both artifacts: " + combined.output);
        Result sdkOnly = launch(null, sdk);
        if (sdkOnly.exitCode == 0 || !sdkOnly.output.contains("NoClassDefFoundError"))
            throw new IllegalStateException("SDK unexpectedly ran standalone: " + sdkOnly.output);
    }

    private static void verifyJavadoc(Path jar) throws IOException {
        try (JarFile archive = new JarFile(jar.toFile())) {
            for (String page : List.of("index.html", "com/openggf/mods/scene/SceneLaunch.html")) {
                var entry = archive.getJarEntry(page);
                if (entry == null || entry.getSize() <= 0) {
                    throw new IllegalStateException("SDK Javadoc is missing " + page + " in " + jar);
                }
            }
        }
    }

    private static void verifyCompiledConsumer(Path engine, Path sdk) throws IOException, InterruptedException {
        Path work = Files.createTempDirectory(sdk.toAbsolutePath().getParent(), "mod-sdk-consumer-");
        Path source = work.resolve("SdkConsumer.java");
        try {
            Files.writeString(source, """
                    import com.openggf.mods.scene.SceneLaunch;
                    import java.util.List;
                    public class SdkConsumer {
                        public static void main(String[] args) {
                            var launch = new SceneLaunch("s2", "sonic", List.of("tails"));
                            if (!launch.gameId().equals("s2") || !launch.mainCharacter().equals("sonic")
                                    || !launch.sidekicks().equals(List.of("tails"))) {
                                throw new AssertionError(launch);
                            }
                        }
                    }
                    """);
            String separator = java.io.File.pathSeparator;
            int compilation = ToolProvider.getSystemJavaCompiler().run(null, null, null,
                    "--release", "25", "-classpath", engine + separator + sdk,
                    "-Xplugin:OpenGGFSupported", "-d", work.toString(), source.toString());
            if (compilation != 0) {
                throw new IllegalStateException("Could not compile the supported SDK consumer");
            }
            Result result = runJava(engine + separator + work, "SdkConsumer");
            if (result.exitCode != 0) {
                throw new IllegalStateException("Compiled SDK consumer could not run on the engine: " + result.output);
            }
        } finally {
            Files.deleteIfExists(work.resolve("SdkConsumer.class"));
            Files.deleteIfExists(source);
            Files.deleteIfExists(work);
        }
    }

    static void rejectTooling(Path jar) throws IOException {
        try (JarFile archive=new JarFile(jar.toFile())) {
            if (archive.stream().anyMatch(entry -> isPrivateTooling(entry.getName())
                    || entry.getName().startsWith("META-INF/openggf-mod-sdk/")
                    || entry.getName().startsWith("com/openggf/tools/modtestkit/")
                    || entry.getName().startsWith("com/openggf/mods/testing/")))
                throw new IllegalStateException("Engine artifact leaks creator tooling: " + jar);
        }
    }

    /**
     * Every class of ours that a packaged class names must be packaged too. A missing one only shows when a player
     * reaches that code, and tests run from target/classes, where nothing is missing.
     */
    static void requireOwnClasses(Path jar) throws IOException {
        try (JarFile archive = new JarFile(jar.toFile())) {
            Set<String> missing = new TreeSet<>();
            for (var entry : Collections.list(archive.entries())) {
                if (!entry.getName().startsWith("com/openggf/") || !entry.getName().endsWith(".class")) continue;
                byte[] bytes;
                try (var input = archive.getInputStream(entry)) { bytes = input.readAllBytes(); }
                for (var constant : ClassFile.of().parse(bytes).constantPool()) {
                    if (!(constant instanceof ClassEntry used)) continue;
                    String name = used.asInternalName().replaceFirst("^\\[+L?", "").replace(";", "");
                    if (name.startsWith("com/openggf/") && archive.getJarEntry(name + ".class") == null) {
                        missing.add(name + " (used by " + entry.getName() + ")");
                    }
                }
            }
            if (!missing.isEmpty()) {
                throw new IllegalStateException(jar + " leaves out classes it uses:\n" + String.join("\n", missing));
            }
        }
    }

    private static boolean isPrivateTooling(String entry) {
        if (!entry.startsWith(TOOLS) || entry.equals(TOOLS)) return false;
        String type = entry.substring(TOOLS.length()).replaceFirst("(\\$.*)?\\.class$", "");
        return !SHARED_WITH_ENGINE.contains(type);
    }

    private static void verifySdk(Path jar) throws IOException {
        try (JarFile archive=new JarFile(jar.toFile())) {
            List<String> files=archive.stream().filter(entry -> !entry.isDirectory()).map(e -> e.getName()).toList();
            if (!files.contains("com/openggf/tools/modsdk/GgfModCli.class")
                    || !files.contains("META-INF/openggf-mod-sdk/templates/pom.xml.template")
                    || !files.contains("META-INF/openggf-mod-sdk/starters/index.txt")
                    || !files.contains("META-INF/openggf-build.properties"))
                throw new IllegalStateException("SDK artifact is incomplete");
            String starterRoot = "META-INF/openggf-mod-sdk/starters/";
            try (var input = archive.getInputStream(archive.getJarEntry(starterRoot + "index.txt"))) {
                var expected = new java.util.HashSet<String>();
                expected.add(starterRoot + "index.txt");
                new String(input.readAllBytes(), StandardCharsets.UTF_8).lines()
                        .forEach(name -> expected.add(starterRoot + name));
                var actual = files.stream().filter(name -> name.startsWith(starterRoot))
                        .collect(java.util.stream.Collectors.toSet());
                if (!actual.equals(expected)) throw new IllegalStateException("SDK starter inventory is incomplete or contains generated outputs");
            }
            if (files.stream().anyMatch(name -> name.startsWith("com/openggf/")
                    && !name.startsWith("com/openggf/tools/modsdk/")))
                throw new IllegalStateException("SDK artifact leaks engine internals");
        }
    }

    private static Result launch(Path engine, Path sdk) throws IOException, InterruptedException {
        String cp=engine == null ? sdk.toString()
                : engine + java.io.File.pathSeparator + sdk;
        return runJava(cp, "com.openggf.tools.modsdk.GgfModCli",
                "validate", sdk.resolveSibling("artifact-verifier-missing.jar").toString());
    }

    private static Result runJava(String classpath, String main, String... args)
            throws IOException, InterruptedException {
        String javaExecutable = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name", "").startsWith("Windows") ? "java.exe" : "java").toString();
        var command = new java.util.ArrayList<>(List.of(javaExecutable, "-cp", classpath, main));
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command)
                .redirectErrorStream(true).start();
        String output=new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Result(process.waitFor(),output);
    }

    private record Result(int exitCode,String output) { }
}
