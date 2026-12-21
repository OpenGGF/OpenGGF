package com.openggf.tools.modsdk;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TimeZone;
import java.util.jar.JarFile;
import com.openggf.io.ModInputLimits;

import static com.openggf.mods.ModApiFixtures.CURRENT_API_RANGE;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestJarPackager {
    @TempDir Path temp;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 1, 2})
    void infersOneConcreteEntrypointFromCompiledClasses(int count) throws Exception {
        Path input = temp.resolve("input");
        Path manifest = input.resolve("META-INF/openggf-mod.yaml");
        Files.createDirectories(manifest.getParent());
        String yaml = """
                id: infer-mod
                name: Inferred Mod
                version: 1.0.0
                engineApiRange: ">=0.7.0 <0.8.0"
                type: patch
                baseGame: any
                """;
        Files.writeString(manifest, yaml);
        Path source = temp.resolve("First.java");
        String classes = """
                package test.inference;
                import com.openggf.mods.code.GgfMod;
                import com.openggf.mods.code.ModContext;
                abstract class Base implements GgfMod {
                    public void register(ModContext context) {}
                }
                """;
        if (count >= 1) classes += "public final class First extends Base {}\n";
        Files.writeString(source, classes);
        var args = new java.util.ArrayList<>(List.of("-classpath", System.getProperty("java.class.path"),
                "-d", input.toString(), source.toString()));
        if (count == 2) {
            Path second = temp.resolve("Second.java");
            Files.writeString(second, "package test.inference; public final class Second extends Base {}");
            args.add(second.toString());
        }
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(
                null, null, null, args.toArray(String[]::new)));
        Path jar = temp.resolve("inferred.jar");
        var messages = new java.io.ByteArrayOutputStream();
        int exit = GgfModCli.run(new String[]{"package", "--input", input.toString(), "--out", jar.toString()},
                new java.io.PrintStream(messages, true, StandardCharsets.UTF_8));
        if (count == 1) {
            assertEquals(0, exit, messages::toString);
            try (var packed = new JarFile(jar.toFile());
                 var contents = packed.getInputStream(packed.getJarEntry("META-INF/openggf-mod.yaml"))) {
                var inferred = new com.openggf.mods.ModManifestParser().parse(contents.readAllBytes());
                assertEquals("test.inference.First", inferred.entrypoint());
            }
            try (var development = com.openggf.mods.DevelopmentModSource.snapshot(input, ModInputLimits.production())) {
                var descriptor = (com.openggf.mods.ModDescriptor) development.scan().getFirst();
                assertEquals("test.inference.First", descriptor.manifest().entrypoint());
            }
        } else {
            assertEquals(1, exit);
            String candidates = count == 0 ? "none" : "test.inference.First, test.inference.Second";
            assertTrue(messages.toString().contains("candidates: " + candidates), messages::toString);
            assertFalse(Files.exists(jar));
        }
        assertEquals(yaml, Files.readString(manifest), "Source manifest stays intact");
    }

    @Test
    void packageBytesAreIndependentOfHostTimeZone() throws Exception {
        Path input = validInput(temp.resolve("time-zone-input"));
        TimeZone previous = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            Path utc = temp.resolve("utc.jar");
            JarPackager.packageDirectory(input, utc);
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
            Path pacific = temp.resolve("pacific.jar");
            JarPackager.packageDirectory(input, pacific);
            assertArrayEquals(Files.readAllBytes(utc), Files.readAllBytes(pacific),
                    "unchanged mod content must produce the same distributable on each host");
        } finally {
            TimeZone.setDefault(previous);
        }
    }

    @Test
    void packagesAValidDirectoryInStableNameOrderWithFixedTimestamps() throws Exception {
        Path input = validInput(temp.resolve("input"));
        Files.createDirectories(input.resolve("z"));
        Files.writeString(input.resolve("z/last.txt"), "last");
        Files.writeString(input.resolve("a-first.txt"), "first");

        Path first = temp.resolve("first.jar");
        Path second = temp.resolve("second.jar");
        JarPackager.packageDirectory(input, first);
        Thread.sleep(20);
        JarPackager.packageDirectory(input, second);

        assertArrayEquals(Files.readAllBytes(first), Files.readAllBytes(second));
        assertTrue(new ModJarValidator().validate(first).valid());
        try (JarFile jar = new JarFile(first.toFile())) {
            List<String> names = jar.stream().map(entry -> entry.getName()).toList();
            assertEquals(names.stream().sorted().toList(), names);
            assertTrue(jar.stream().allMatch(entry -> entry.getTimeLocal().equals(JarPackager.ENTRY_TIME)));
        }
    }

    @Test
    void validationFailureDoesNotPublishOrReplaceAnOutput() throws Exception {
        Path invalid = temp.resolve("invalid");
        Files.createDirectories(invalid.resolve("META-INF"));
        Files.writeString(invalid.resolve("META-INF/openggf-mod.yaml"), "not: canonical\n");
        Path output = temp.resolve("invalid.jar");

        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> JarPackager.packageDirectory(invalid, output));
        assertTrue(failure.getMessage().contains("MANIFEST_INVALID"), failure::getMessage);
        assertFalse(Files.exists(output));

        Path valid = validInput(temp.resolve("valid"));
        Files.writeString(output, "keep", StandardCharsets.UTF_8);
        assertThrows(IllegalArgumentException.class,
                () -> JarPackager.packageDirectory(valid, output));
        assertEquals("keep", Files.readString(output));
    }

    @Test
    void rejectsUnsafeCaseCollidingAndReservedEntryNames() {
        assertThrows(IllegalArgumentException.class,
                () -> JarPackager.validateEntryNames(List.of("art/Foo.bin", "art/foo.bin")));
        assertThrows(IllegalArgumentException.class,
                () -> JarPackager.validateEntryNames(List.of("assets/CON.txt")));
        assertThrows(IllegalArgumentException.class,
                () -> JarPackager.validateEntryNames(List.of("META-INF/MANIFEST.MF")));
        assertThrows(IllegalArgumentException.class,
                () -> JarPackager.validateEntryNames(List.of("bad\\name")));
        assertThrows(IllegalArgumentException.class,
                () -> JarPackager.validateEntryNames(List.of("../escape")));
    }

    @Test void packagesImmutableSnapshotAndEnforcesSourceAndAggregateCaps() throws Exception {
        Path input=validInput(temp.resolve("snapshot"));Files.writeString(input.resolve("race.txt"),"before");
        Path output=temp.resolve("snapshot.jar");
        JarPackager.packageDirectory(input,output,ModInputLimits.production(),ignored->{
            try{Files.writeString(input.resolve("race.txt"),"after");}catch(Exception error){throw new RuntimeException(error);}});
        try(JarFile jar=new JarFile(output.toFile())){assertEquals("before",new String(
                jar.getInputStream(jar.getJarEntry("race.txt")).readAllBytes(),StandardCharsets.UTF_8));}

        Path capped=validInput(temp.resolve("capped"));Files.write(capped.resolve("large.bin"),new byte[600]);
        Path cappedOut=temp.resolve("capped.jar");ModInputLimits limits=ModInputLimits.loweringBuilder()
                .maxAssetBytes(512).maxModValidationBytes(700).build();
        assertThrows(Exception.class,()->JarPackager.packageDirectory(capped,cappedOut,limits,ignored->{}));
        assertFalse(Files.exists(cappedOut));
        Path aggregate=validInput(temp.resolve("aggregate"));Files.write(aggregate.resolve("one.bin"),new byte[400]);
        Files.write(aggregate.resolve("two.bin"),new byte[400]);Path aggregateOut=temp.resolve("aggregate.jar");
        assertThrows(Exception.class,()->JarPackager.packageDirectory(aggregate,aggregateOut,limits,ignored->{}));
        assertFalse(Files.exists(aggregateOut));
    }

    @Test void targetCreatedAtPublicationBoundaryIsNeverReplaced() throws Exception {
        Path input=validInput(temp.resolve("publish-race"));Path output=temp.resolve("publish-race.jar");
        assertThrows(Exception.class,()->JarPackager.packageDirectory(input,output,ModInputLimits.production(),
                ignored->{},()->{try{Files.writeString(output,"competitor");}
                    catch(Exception error){throw new RuntimeException(error);}}));
        assertEquals("competitor",Files.readString(output));
        try(var files=Files.list(temp)){assertFalse(files.anyMatch(p->p.getFileName().toString().startsWith(".ggfmod-package-")));}
    }

    private static Path validInput(Path root) throws Exception {
        Files.createDirectories(root.resolve("META-INF"));
        Files.writeString(root.resolve("META-INF/openggf-mod.yaml"), """
                formatVersion: 1
                id: package-fixture
                name: Package Fixture
                version: 1.0.0
                authors: [Test]
                description: Deterministic package fixture
                engineApiRange: "%s"
                type: patch
                baseGame: s2
                dependencies: []
                audioOverrides: {}
                artOverrides: {}
                patternWindows: 1
                """.formatted(CURRENT_API_RANGE));
        return root;
    }
}
