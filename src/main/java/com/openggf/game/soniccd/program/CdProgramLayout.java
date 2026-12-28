package com.openggf.game.soniccd.program;

import com.openggf.game.soniccd.CdReleaseVariant;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The title, special stage and movie programs are linked independently on each disc.
 * The base catalogues describe the US files. The regional generator verifies every
 * shared block and supplies the changed extents, including the PAL demo recordings.
 */
public final class CdProgramLayout {
    private static final String RESOURCE = "/soniccd/regional-programs.tsv";
    private static final Map<String, Locations> CHANGES = load();

    public record Range(int offset, int length) { }
    private record Locations(Range usa, Range japan, Range europe) { }

    private CdProgramLayout() { }

    public static Range range(CdReleaseVariant variant, String file, String name, int offset, int length) {
        var locations = CHANGES.get(file + "/" + name);
        var original = new Range(offset, length);
        if (locations == null) return original;
        if (!locations.usa().equals(original)) {
            throw new IllegalStateException("Stale Sonic CD regional catalogue for " + name);
        }
        return switch (variant) {
            case USA -> original;
            case JAPAN -> locations.japan();
            case EUROPE -> locations.europe();
        };
    }

    private static Map<String, Locations> load() {
        var entries = new HashMap<String, Locations>();
        var stream = Objects.requireNonNull(CdProgramLayout.class.getResourceAsStream(RESOURCE), RESOURCE);
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.US_ASCII))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.startsWith("#") || line.startsWith("file\t") || line.isBlank()) continue;
                String[] cells = line.split("\t");
                if (cells.length != 8) throw new IllegalStateException("Bad row in " + RESOURCE + ": " + line);
                String key = cells[0] + "/" + cells[1];
                if (entries.put(key,
                        new Locations(pair(cells, 2), pair(cells, 4), pair(cells, 6))) != null) {
                    throw new IllegalStateException("Duplicate block in " + RESOURCE + ": " + key);
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return Map.copyOf(entries);
    }

    private static Range pair(String[] cells, int at) {
        return new Range(Integer.parseInt(cells[at], 16), Integer.parseInt(cells[at + 1], 16));
    }
}
