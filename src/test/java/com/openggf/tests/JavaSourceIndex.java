package com.openggf.tests;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * One lazy source walk per guard instance. Only paths are retained. A literal
 * can select candidates for a rule when every match contains it verbatim,
 * even before comments or string literals are masked.
 */
public final class JavaSourceIndex {
    private final Path root;
    private final Set<String> literals = new LinkedHashSet<>();
    private Map<String, List<Path>> sites;

    @SafeVarargs
    public JavaSourceIndex(Path root, List<String>... groups) {
        this.root = root;
        for (var group : groups) {
            literals.addAll(group);
        }
    }

    public synchronized List<Path> containing(String literal) throws IOException {
        if (!literals.contains(literal)) {
            throw new IllegalArgumentException("Unregistered source literal: " + literal);
        }
        if (sites == null) {
            sites = scan();
        }
        return sites.get(literal);
    }

    /** Preserve source order and visit a file once even if several rules match. */
    public List<Path> containingAny(List<String> tokens) throws IOException {
        Set<Path> paths = new TreeSet<>();
        for (String token : tokens) {
            paths.addAll(containing(token));
        }
        return List.copyOf(paths);
    }

    private Map<String, List<Path>> scan() throws IOException {
        Map<String, List<Path>> matches = new LinkedHashMap<>();
        for (String token : literals) {
            matches.put(token, new ArrayList<>());
        }
        try (var paths = Files.walk(root)) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                String source = Files.readString(path);
                matches.forEach((token, files) -> {
                    if (source.contains(token)) {
                        files.add(path);
                    }
                });
            }
        }
        matches.replaceAll((token, files) -> List.copyOf(files));
        return matches;
    }
}
