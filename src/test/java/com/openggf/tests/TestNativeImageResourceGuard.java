package com.openggf.tests;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GraalVM native-image embeds only the classpath resources named by
 * {@code resource-config.json}; anything else resolves to a null stream at
 * runtime with no build-time warning. Four resource trees had drifted out of
 * that file after they were added -- {@code load-time-profiles/} (whose absence
 * throws out of {@code Sonic3kGameModule.loadS3kProfile}, crashing every native
 * S3K launch under the default FAST load-time simulation), {@code icon/},
 * {@code net/} (read by {@code BundledProfileSource}) and the mod SDK templates.
 * This guard fails whenever a runtime resource is unreachable from the config,
 * so the drift surfaces on the JVM suite instead of in a shipped native bundle.
 */
class TestNativeImageResourceGuard {

    private static final Path RESOURCE_ROOT =
            Path.of("src/main/resources").toAbsolutePath();
    private static final Path RESOURCE_CONFIG = RESOURCE_ROOT.resolve(
            Path.of("META-INF", "native-image", "com.openggf", "OpenGGF", "resource-config.json"));
    /** Native-image reads this tree itself; it is never a runtime lookup. */
    private static final String NATIVE_IMAGE_METADATA_PREFIX = "META-INF/native-image/";

    @Test
    void everyRuntimeResourceIsReachableFromTheNativeImageConfig() throws IOException {
        List<Pattern> includes = readIncludePatterns();
        assertFalse(includes.isEmpty(),
                "resource-config.json declares no include patterns: " + RESOURCE_CONFIG);

        List<String> unreachable = new ArrayList<>();
        try (Stream<Path> files = Files.walk(RESOURCE_ROOT)) {
            files.filter(Files::isRegularFile)
                    .map(path -> RESOURCE_ROOT.relativize(path).toString().replace('\\', '/'))
                    .filter(name -> !name.startsWith(NATIVE_IMAGE_METADATA_PREFIX))
                    // Host ARBs become one runtime resource during prepare-package.
                    .map(name -> name.startsWith("i18n/") && name.endsWith(".arb") ? "i18n/catalogs.json" : name)
                    .distinct()
                    .sorted()
                    .forEach(name -> {
                        if (includes.stream().noneMatch(pattern -> pattern.matcher(name).matches())) {
                            unreachable.add(name);
                        }
                    });
        }

        assertTrue(unreachable.isEmpty(),
                "these classpath resources are absent from the native image and resolve to a"
                        + " null stream at runtime; add matching include patterns to "
                        + RESOURCE_CONFIG + ": " + unreachable);
    }

    @Test
    void feedSettingsDoNotPullOtherDistributionFilesIntoTheNativeImage() throws IOException {
        // The build recipe adds the bundled manifest separately. The shared rules should
        // match the two public settings files without admitting the whole directory.
        List<Pattern> includes = readIncludePatterns();
        for (String file : List.of("bundled-mods.json", "other.properties", "extras/mod.jar",
                "webzone-catalogue.properties.bak", "isolated-catalogXproperties")) {
            String path = "META-INF/openggf/" + file;
            for (Pattern pattern : includes) {
                assertFalse(pattern.matcher(path).matches(), () -> pattern + " also includes " + path);
            }
        }
    }

    @Test
    void animationProfileRecordsExposeJacksonReflectionMetadata() throws IOException {
        var required = new java.util.HashSet<>(List.of(
                com.openggf.game.AnimationFamilies.Binding.class.getName(),
                com.openggf.game.DonorCapabilities.NativeFramePose.class.getName()));
        var metadata = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                RESOURCE_CONFIG.resolveSibling("reflect-config.json").toFile());
        for (var entry : metadata) {
            if (required.remove(entry.path("name").asText())) {
                for (String access : List.of("allDeclaredConstructors", "allDeclaredMethods", "allDeclaredFields")) {
                    assertTrue(entry.path(access).asBoolean(), entry.path("name") + " requires " + access);
                }
            }
        }
        assertTrue(required.isEmpty(), "animation profile records missing native-image reflection: " + required);
    }

    private static List<Pattern> readIncludePatterns() throws IOException {
        String json = Files.readString(RESOURCE_CONFIG, StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile("\"pattern\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
                .matcher(json);
        List<Pattern> patterns = new ArrayList<>();
        while (matcher.find()) {
            patterns.add(Pattern.compile(unescapeJson(matcher.group(1))));
        }
        return patterns;
    }

    private static String unescapeJson(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                char next = raw.charAt(++i);
                switch (next) {
                    case '"' -> out.append('"');
                    case '\\' -> out.append('\\');
                    case '/' -> out.append('/');
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    // A JSON-escaped backslash pair reaching here is a regex
                    // escape such as \Q or \.; hand both characters to Pattern.
                    default -> out.append('\\').append(next);
                }
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
