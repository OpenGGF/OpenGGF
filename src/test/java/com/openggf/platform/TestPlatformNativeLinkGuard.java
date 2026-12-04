package com.openggf.platform;

import com.openggf.tests.TestSessionOutputPaths;
import org.junit.jupiter.api.Test;

import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.Utf8Entry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ratchet the other hosts' existing native links while enforcing the GL and memory boundary. */
class TestPlatformNativeLinkGuard {
    private static final Pattern LWJGL = Pattern.compile("org/lwjgl/[\\w$/]+");

    @Test
    void onlyDesktopAndToolsOwnNewNativeLinks() throws Exception {
        Path root = TestSessionOutputPaths.compiledClasses().resolve("com/openggf");
        assertTrue(Files.isRegularFile(root.resolve("graphics/GraphicsManager.class")));
        assertTrue(Files.isRegularFile(root.resolve("platform/gl/GL.class")));
        var actual = new TreeSet<String>();
        try (var paths = Files.walk(root)) {
            for (Path path : paths.filter(candidate -> candidate.toString().endsWith(".class")).toList()) {
                String name = root.relativize(path).toString().replace('\\', '/');
                if (name.startsWith("tools/") || name.startsWith("bench/") || name.startsWith("platform/desktop/"))
                    continue;
                int nestedClass = name.indexOf('$');
                String owner = name.substring(0, nestedClass >= 0 ? nestedClass : name.length() - ".class".length());
                // The pool includes class owners, descriptors and method-handle targets.
                for (var entry : ClassFile.of().parse(path).constantPool()) {
                    if (!(entry instanceof Utf8Entry text)) continue;
                    var references = LWJGL.matcher(text.stringValue());
                    while (references.find()) actual.add(owner + " " + references.group());
                }
            }
        }
        var allowed = new TreeSet<String>();
        try (var stream = getClass().getResourceAsStream("/architecture/platform-native-links.txt")) {
            assertNotNull(stream);
            for (String line : new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                if (!line.isBlank() && !line.startsWith("#")) allowed.add(line);
            }
        }
        assertTrue(allowed.stream().noneMatch(link -> link.contains("org/lwjgl/opengl/")
                || link.contains("org/lwjgl/opengles/") || link.contains("org/lwjgl/system/Memory")
                || link.endsWith("org/lwjgl/BufferUtils")), "GL and memory have no shared exceptions");
        var unexpected = new TreeSet<>(actual);
        unexpected.removeAll(allowed);
        assertTrue(unexpected.isEmpty(), () -> "Route these links through the platform boundary: " + unexpected);
        allowed.removeAll(actual);
        assertTrue(allowed.isEmpty(), () -> "Remove retired native links from platform-native-links.txt: " + allowed);
    }
}
