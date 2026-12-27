package com.openggf.tools.modsdk;

import com.openggf.tests.TestSessionOutputPaths;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class TestModSdkArtifactVerifier {
    @TempDir Path work;

    @Test
    void rejectsARealSupportClassLeakedIntoEitherEngineArtifact() throws Exception {
        Path archive = jarWithCompiled("leaked.jar", "com/openggf/mods/testing/ModTestKit.class");
        var failure = assertThrows(IllegalStateException.class, () -> ModSdkArtifactVerifier.rejectTooling(archive));
        assertTrue(failure.getMessage().contains("Engine artifact leaks creator tooling"));
    }

    @Test
    void acceptsGameplayRegistryInAnEngineArtifact() throws Exception {
        Path archive = jarWithCompiled("engine.jar", "com/openggf/game/rewind/RewindRegistry.class");
        assertDoesNotThrow(() -> ModSdkArtifactVerifier.rejectTooling(archive));
    }

    @Test
    void keepsPrivateToolsOutButTheEditorsOwnIn() throws Exception {
        Path cli = jarWithCompiled("cli.jar", "com/openggf/tools/modsdk/GgfModCli.class");
        assertThrows(IllegalStateException.class, () -> ModSdkArtifactVerifier.rejectTooling(cli));
        Path nested = jarWithCompiled("nested.jar", "com/openggf/tools/modsdk/ModJarValidator$Report.class");
        assertDoesNotThrow(() -> ModSdkArtifactVerifier.rejectTooling(nested));
    }

    @Test
    void refusesAJarThatLeavesOutAClassItUses() throws Exception {
        String editor = "com/openggf/editor/assets/EditorArtImport.class";
        Path archive = jarWithCompiled("editor.jar", editor);
        var failure = assertThrows(IllegalStateException.class, () -> ModSdkArtifactVerifier.requireOwnClasses(archive));
        assertTrue(failure.getMessage().contains("com/openggf/tools/modsdk/ArtConverter (used by " + editor + ")"));
        Path complete = jarWithCompiled("complete.jar", "com/openggf/tools/modsdk/NoClobberPublisher.class");
        assertDoesNotThrow(() -> ModSdkArtifactVerifier.requireOwnClasses(complete));
    }

    /** The plain jar is built from pom.xml and the released one from the assembly; forgetting either breaks one of them. */
    @Test
    void bothEngineJarsAreToldToCarryTheSameSharedClasses() throws Exception {
        var plain = java.util.regex.Pattern.compile("modsdk\\[\\\\\\\\/]\\(\\?!\\(([\\w|]+)\\)").matcher(Files.readString(Path.of("pom.xml")));
        assertTrue(plain.find());
        assertEquals(ModSdkArtifactVerifier.SHARED_WITH_ENGINE, java.util.Set.of(plain.group(1).split("\\|")));
        var released = java.util.regex.Pattern.compile("<include>com/openggf/tools/modsdk/(\\w+)\\*\\.class</include>")
                .matcher(Files.readString(Path.of("src/assembly/openggf-jar-with-dependencies.xml")))
                .results().map(match -> match.group(1)).collect(java.util.stream.Collectors.toSet());
        assertEquals(ModSdkArtifactVerifier.SHARED_WITH_ENGINE, released);
    }

    private Path jarWithCompiled(String name, String relative) throws Exception {
        Path archive = work.resolve(name);
        try (var output = new JarOutputStream(Files.newOutputStream(archive))) {
            output.putNextEntry(new JarEntry(relative));
            Files.copy(TestSessionOutputPaths.compiledClasses().resolve(relative), output);
            output.closeEntry();
        }
        return archive;
    }
}
