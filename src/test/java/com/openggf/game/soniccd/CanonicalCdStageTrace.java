package com.openggf.game.soniccd;

import com.openggf.tests.trace.TraceFixtureRoot;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The install paths also resolve against the shared external fixture-root override. */
public final class CanonicalCdStageTrace {
    private static final Path ROOT = Path.of("src/test/resources/traces/scd");

    private CanonicalCdStageTrace() { }

    public static Path installedPath(CdStagePayload stage) {
        return ROOT.resolve(stage.name());
    }

    public static Path require(CdStagePayload stage) {
        Path directory = TraceFixtureRoot.resolve(installedPath(stage));
        assumeTrue(Files.isRegularFile(directory.resolve("metadata.json")),
                "Canonical Sonic CD trace awaits approved installation: " + stage);
        return directory;
    }
}
