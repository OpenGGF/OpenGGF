package com.openggf.tests.trace;

import com.openggf.trace.TraceMetadata;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestTraceFixtureRootOverride {
    @Test
    void runEntryAttachesTheMovieThatEstablishesItsClockEpoch() throws Exception {
        Path game = Path.of("src/test/resources/traces/s3k");
        Path segment = game.resolve("runs/s3k-knuckles-complete-superemeralds/hpz");
        var meta = TraceMetadata.load(segment.resolve("metadata.json"));
        assertEquals(game.resolve("_movies").resolve(meta.sourceBk2()),
                AbstractTraceReplayTest.declaredMovie(segment, meta));
        // A sibling movie with the right name cannot authorize another member.
        assertThrows(java.io.IOException.class, () ->
                AbstractTraceReplayTest.declaredMovie(segment.resolveSibling("aiz"), meta));
    }

    @Test
    void absentOverrideKeepsTheInstalledFixturePath() {
        Path requested = Path.of("src/test/resources/traces/s1/credits_00_ghz1");
        assertEquals(requested, TraceFixtureRoot.resolve(requested, null));
    }

    @Test
    void overrideMapsOnlyTheRelativePathBelowTheCanonicalTraceRoot() {
        Path directory = Path.of("target", "fixture-paths").toAbsolutePath();
        // Never clear the real override. The next replay may reuse this JVM.
        Path root = directory.resolve("candidate");
        Path source = Path.of("src/test/resources/traces/s1/credits_00_ghz1");
        Path control = directory.resolve("changed");
        Path target = root.resolve("s1/credits_00_ghz1");
        assertEquals(target, TraceFixtureRoot.resolve(source, root.toString()));
        assertEquals(target, TraceFixtureRoot.resolve(source.toAbsolutePath(), root.toString()));
        assertEquals(control, TraceFixtureRoot.resolve(control, root.toString()));
        assertThrows(IllegalArgumentException.class,
                () -> TraceFixtureRoot.resolve(Path.of("some/other/data"), root.toString()));
        assertThrows(IllegalArgumentException.class,
                () -> TraceFixtureRoot.resolve(Path.of("src/test/resources/traces/../elsewhere"), root.toString()));
        assertThrows(IllegalArgumentException.class, () -> TraceFixtureRoot.resolve(
                Path.of("src/test/resources/traces/../elsewhere").toAbsolutePath(), root.toString()));
    }

    @Test
    void authorityGuardConfinesOverrideLiteralToTheTestFixtureResolver() throws Exception {
        assertEquals(java.util.List.of(
                        Path.of("src/test/java/com/openggf/tests/trace/TestTraceFixtureRootOverride.java"),
                        Path.of("src/test/java/com/openggf/tests/trace/TraceFixtureRoot.java")),
                java.nio.file.Files.walk(Path.of("src"))
                        .filter(path -> path.toString().endsWith(".java"))
                        .filter(path -> {
                            try {
                                return java.nio.file.Files.readString(path)
                                        .contains("openggf.trace.fixtureRoot");
                            } catch (java.io.IOException exception) {
                                throw new java.io.UncheckedIOException(exception);
                            }
                        })
                        .map(Path::normalize)
                        .sorted()
                        .toList());

        String resolver = java.nio.file.Files.readString(Path.of(
                "src/test/java/com/openggf/tests/trace/TraceFixtureRoot.java"));
        for (String forbidden : java.util.List.of(
                "com.openggf.game", "com.openggf.level", "com.openggf.sprites",
                "com.openggf.physics", "TraceData", "TraceEvent", "Files.write",
                "Files.create", "setGame", "hydrate", "reflect")) {
            assertFalse(resolver.contains(forbidden),
                    "candidate-root resolver gained gameplay, parser, write, or reflective authority: "
                            + forbidden);
        }
    }
}
