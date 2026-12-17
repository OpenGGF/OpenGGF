package com.openggf.game.rewind;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * December 2026 beta audit. In a clean disposable checkout, list the object classes
 * credited to group tests and check the cited class names against the compiled tests.
 * Supply an empty output directory with -Daudit.graph.dir. Class presence does not
 * establish that the cited method ran or that it checked the object.
 */
final class TestRewindGraphInventory {
    @Test
    void exportDeclarations() throws IOException {
        Path dir = Path.of(System.getProperty("audit.graph.dir"));
        Files.createDirectories(dir);
        Path root = Path.of("target/test-classes");
        Set<String> compiled = new TreeSet<>();
        try (var paths = Files.walk(root.resolve("com/openggf"))) {
            paths.filter(p -> p.toString().endsWith(".class"))
                    .map(root::relativize)
                    .map(p -> p.toString().replace(java.io.File.separatorChar, '.'))
                    .map(name -> name.substring(0, name.length() - ".class".length()))
                    .forEach(compiled::add);
        }
        var declarations = new TreeMap<>(RewindRoundTripHarness.declaredGraphCoverage());
        if (compiled.isEmpty() || declarations.isEmpty()) throw new IllegalStateException("Empty inventory");
        var rows = new ArrayList<String>();
        for (Map.Entry<String, String> entry : declarations.entrySet()) {
            String name = entry.getValue().split("#", 2)[0];
            var matches = compiled.stream()
                    .filter(c -> c.equals(name) || (!name.contains(".")
                            && (c.endsWith("." + name) || c.endsWith("$" + name))))
                    .toList();
            rows.add(String.join("\t", entry.getKey(), entry.getValue(), switch (matches.size()) {
                case 0 -> "absent";
                case 1 -> "present";
                default -> "ambiguous";
            }, String.join(",", matches)));
        }
        Files.write(dir.resolve("declarations.tsv"), rows, StandardOpenOption.CREATE_NEW);
        Files.write(dir.resolve("wanted.txt"), declarations.keySet(), StandardOpenOption.CREATE_NEW);
    }
}
