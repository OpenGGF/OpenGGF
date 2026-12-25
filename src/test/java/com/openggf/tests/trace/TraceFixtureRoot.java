package com.openggf.tests.trace;

import java.nio.file.Path;

/** Resolves read-only replay fixtures from an optional complete scratch fleet. */
public final class TraceFixtureRoot {
    static final String OVERRIDE_PROPERTY = "openggf.trace.fixtureRoot";
    private static final Path INSTALLED_ROOT = Path.of("src/test/resources/traces");

    private TraceFixtureRoot() {
    }

    public static Path resolve(Path installedPath) {
        return resolve(installedPath, System.getProperty(OVERRIDE_PROPERTY));
    }

    static Path resolve(Path installedPath, String override) {
        if (override == null || override.isBlank()) {
            return installedPath;
        }
        Path normalized = installedPath.normalize();
        if (normalized.isAbsolute()) {
            // External disc references and deliberately changed test copies
            // have no entry in a candidate fleet. Keep those controls local.
            Path installed = INSTALLED_ROOT.toAbsolutePath().normalize();
            if (!normalized.startsWith(installed)) {
                if (installedPath.startsWith(installed)) {
                    throw new IllegalArgumentException("fixture escapes the trace root: " + installedPath);
                }
                return installedPath;
            }
            normalized = INSTALLED_ROOT.resolve(installed.relativize(normalized));
        }
        if (!normalized.startsWith(INSTALLED_ROOT)) {
            throw new IllegalArgumentException(
                    "candidate fixture override can resolve only installed trace paths: " + installedPath);
        }
        return Path.of(override).resolve(INSTALLED_ROOT.relativize(normalized)).normalize();
    }
}
