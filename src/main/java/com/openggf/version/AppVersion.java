package com.openggf.version;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public final class AppVersion {
    private static final String RESOURCE_PATH = "/version.properties";
    private static final String VERSION_PROPERTY = "app.version";
    private static final String BASE_VERSION_PROPERTY = "app.baseVersion";
    private static final String COMMIT_PROPERTY = "app.commit";
    private static final String DIRTY_PROPERTY = "app.dirty";
    private static final String MARKET_TEST_PROPERTY = "app.marketTest";
    private static final String DEFAULT_VERSION = "dev";
    private static final BuildIdentity ENGINE_BUILD =
            loadIdentity(AppVersion.class.getResourceAsStream(RESOURCE_PATH));
    private static final BuildIdentity IDENTITY = withReleaseName(ENGINE_BUILD,
            System.getProperty(AppVersion.RELEASE_NAME_PROPERTY));

    private AppVersion() {
    }

    public static String get() {
        return identity().displayVersion();
    }

    public static BuildIdentity identity() {
        return IDENTITY;
    }

    /** What the engine was compiled as, whatever name its package shows players. */
    public static BuildIdentity engineBuild() {
        return ENGINE_BUILD;
    }

    /** Read another package's version without consulting a local checkout or display overrides. */
    public static BuildIdentity packagedIdentity(InputStream properties) {
        return loadIdentity(properties, ignored -> null);
    }

    /**
     * Set by a packaged host, such as the Android app with its release name, before the engine starts.
     * Players then see one version: the name the package was released under.
     */
    public static final String RELEASE_NAME_PROPERTY = "openggf.releaseName";

    static BuildIdentity withReleaseName(BuildIdentity identity, String releaseName) {
        String name = trim(releaseName);
        // A rehearsal build always says so.
        if (identity.marketTest() && !name.endsWith(BuildIdentity.MARKET_TEST)) name = "";
        return name.isEmpty() ? identity : new BuildIdentity(name, identity.commit(), identity.dirty());
    }

    private static String loadVersion(InputStream input) {
        return loadIdentity(input).displayVersion();
    }

    static BuildIdentity loadIdentity(InputStream input) {
        return loadIdentity(input, AppVersion::loadRuntimeGitIdentity);
    }

    static BuildIdentity loadIdentity(InputStream input, Function<String, BuildIdentity> runtimeIdentityProvider) {
        try (InputStream stream = input) {
            if (stream == null) {
                return defaultIdentity();
            }
            Properties properties = new Properties();
            properties.load(stream);
            String baseVersion = firstNonBlank(
                    properties.getProperty(BASE_VERSION_PROPERTY),
                    properties.getProperty(VERSION_PROPERTY),
                    DEFAULT_VERSION);
            if (Boolean.parseBoolean(filteredValue(properties.getProperty(MARKET_TEST_PROPERTY))))
                baseVersion += BuildIdentity.MARKET_TEST;
            String commit = filteredValue(properties.getProperty(COMMIT_PROPERTY));
            String dirtyValue = filteredValue(properties.getProperty(DIRTY_PROPERTY));
            boolean dirty = Boolean.parseBoolean(dirtyValue);
            BuildIdentity identity = new BuildIdentity(baseVersion, commit, dirty);
            if (identity.isPrerelease() && commit.isEmpty()) {
                BuildIdentity runtimeIdentity = runtimeIdentityProvider.apply(baseVersion);
                if (runtimeIdentity != null && !trim(runtimeIdentity.commit()).isEmpty()) {
                    return runtimeIdentity;
                }
            }
            return identity;
        } catch (IOException | IllegalArgumentException e) {
            return defaultIdentity();
        }
    }

    private static BuildIdentity loadRuntimeGitIdentity(String baseVersion) {
        String commit = runGit("rev-parse", "--short=9", "HEAD");
        if (commit.isEmpty()) {
            return new BuildIdentity(baseVersion, "", false);
        }
        boolean dirty = !runGit("status", "--porcelain").isEmpty();
        return new BuildIdentity(baseVersion, commit, dirty);
    }

    private static String runGit(String... args) {
        try {
            String[] command = new String[args.length + 1];
            command[0] = "git";
            System.arraycopy(args, 0, command, 1, args.length);
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();
            boolean completed = process.waitFor(2, TimeUnit.SECONDS);
            if (!completed) {
                process.destroyForcibly();
                return "";
            }
            byte[] output = process.getInputStream().readAllBytes();
            if (process.exitValue() != 0) {
                return "";
            }
            return new String(output, StandardCharsets.UTF_8).trim();
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return "";
        }
    }

    private static BuildIdentity defaultIdentity() {
        return new BuildIdentity(DEFAULT_VERSION, "", false);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            String trimmed = filteredValue(value);
            if (!trimmed.isEmpty()) {
                return trimmed;
            }
        }
        return DEFAULT_VERSION;
    }

    private static String filteredValue(String value) {
        String trimmed = trim(value);
        if (trimmed.startsWith("${") && trimmed.endsWith("}")) {
            return "";
        }
        return trimmed;
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
