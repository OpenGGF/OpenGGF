package com.openggf.tools.modsdk;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.BundledModManifest;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.ModMessageCatalog;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Build step that turns the configured first-party mod projects into the jars bundled with an
 * engine build and writes the build-pinned {@link BundledModManifest}.
 *
 * <p>Each project uses the example layout ({@code src/main/java}, {@code src/main/resources}
 * with {@code META-INF/openggf-mod.yaml}). Sources compile with {@code javac --release 25}
 * against the engine build classpath. Packaging rejects validation errors and warnings;
 * only examples on the supported-consumption migration list may retain internal API
 * reference warnings. Jars are
 * written as {@code <id>-<version>.jar}; the manifest records id, version, file, SHA-256 and
 * size, and is always written (possibly empty) so a stale list never survives a rebuild.
 *
 * <p>An optional generated-resource overlay directory is copied into every bundled mod after its
 * own resources and before {@code ggfmod package} validates, packs and hashes it. It is generic
 * build output (for example {@code network-defaults.properties} from {@link BundledNetworkDefaults});
 * a generated entry that collides with a project resource fails the build, so a committed copy
 * can never shadow the build's value.
 *
 * <p>For trusted first-party source projects Maven supplies {@code --trusted-generator-python}.
 * This runs a project's optional {@code generate_resources.py} on its copied resources, just as
 * the Creator Kit does. The ordinary package and validation commands never run project scripts.
 * Additional generated assets are read from
 * {@code target/bundled-mod-resources/<project>}. Optional {@code bundled.properties}
 * in the project sets {@code enabledByDefault=true|false}. The fallback is true
 * and can be overridden with {@code --default-enabled=false}.
 *
 * <p>Usage: {@code BundledModPackager <basedir> <jar-output-dir> <manifest-output>
 * [<project>[,<project>...]] [--overlay=<directory>] [--default-enabled=true|false]
 * [--trusted-generator-python=<executable>]},
 * with project paths relative to {@code basedir}.
 * Maven runs it at {@code prepare-package} with the {@code openggf.bundled.mods} property.
 *
 * <p>Origin: Time Attack bundled-mod extraction, lane B (2026-10-08).
 */
public final class BundledModPackager {
    private static final String MOD_MANIFEST = "META-INF/openggf-mod.yaml";

    private BundledModPackager() { }

    private static final String OVERLAY_OPTION = "--overlay=";
    private static final String DEFAULT_ENABLED_OPTION = "--default-enabled=";
    private static final String GENERATOR_OPTION = "--trusted-generator-python=";

    public static void main(String[] args) throws Exception {
        List<String> positional = new ArrayList<>();
        Path overlay = null;
        String defaultEnabled = "true";
        String generatorPython = null;
        for (String arg : args) {
            if (arg.startsWith(OVERLAY_OPTION)) overlay = Path.of(arg.substring(OVERLAY_OPTION.length()));
            else if (arg.startsWith(GENERATOR_OPTION)) generatorPython = arg.substring(GENERATOR_OPTION.length());
            else if (arg.startsWith(DEFAULT_ENABLED_OPTION)) {
                defaultEnabled = arg.substring(DEFAULT_ENABLED_OPTION.length());
            }
            else positional.add(arg);
        }
        if (positional.size() < 3 || positional.size() > 4) {
            System.err.println("Usage: BundledModPackager <basedir> <jar-output-dir> <manifest-output> "
                    + "[<project>[,<project>...]] [--overlay=<directory>] [--default-enabled=true|false] "
                    + "[--trusted-generator-python=<executable>]");
            System.exit(2);
        }
        try {
            BundledModManifest manifest = packageProjects(Path.of(positional.get(0)), Path.of(positional.get(1)),
                    Path.of(positional.get(2)), projects(positional.size() == 4 ? positional.get(3) : ""), overlay,
                    defaultEnabled, generatorPython, System.getProperty("java.class.path"), System.out);
            System.out.println("Bundled mods: " + manifest.mods().size());
        } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
            System.err.println("Bundled mod packaging failed: " + failure.getMessage());
            System.exit(1);
        }
    }

    /** Comma- or whitespace-separated project list; blank entries are ignored. */
    static List<String> projects(String configured) {
        return Arrays.stream(Objects.requireNonNull(configured, "configured").split("[,\\s]+"))
                .map(String::strip).filter(value -> !value.isEmpty()).toList();
    }

    public static BundledModManifest packageProjects(Path basedir, Path jarOutput, Path manifestOutput,
                                                     List<String> projects, String classpath,
                                                     PrintStream log) throws IOException {
        return packageProjects(basedir, jarOutput, manifestOutput, projects, null, classpath, log);
    }

    /** @param overlay generated resources added to every mod after its own, or null for none */
    public static BundledModManifest packageProjects(Path basedir, Path jarOutput, Path manifestOutput,
                                                     List<String> projects, Path overlay, String classpath,
                                                     PrintStream log) throws IOException {
        return packageProjects(basedir, jarOutput, manifestOutput, projects, overlay, "true", null, classpath, log);
    }

    static BundledModManifest packageProjects(Path basedir, Path jarOutput, Path manifestOutput,
                                              List<String> projects, Path overlay, String defaultEnabled,
                                              String generatorPython, String classpath, PrintStream log) throws IOException {
        if (!defaultEnabled.equals("true") && !defaultEnabled.equals("false")) {
            throw new IllegalArgumentException("--default-enabled must be true or false");
        }
        if (overlay != null && !Files.isDirectory(overlay, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Generated resource overlay is not a directory: " + overlay);
        }
        Path base = basedir.toAbsolutePath().normalize();
        Path output = jarOutput.toAbsolutePath().normalize();
        Path work = output.resolveSibling(output.getFileName() + "-work");
        recreate(output);
        deleteTree(work);
        Path pendingMigration = base.resolve("tools/modding/supported-consumption-pending.txt");
        List<String> legacyExamples = Files.isRegularFile(pendingMigration)
                ? Files.readAllLines(pendingMigration).stream().map(String::strip).toList()
                : List.of();
        List<BundledModManifest.Entry> entries = new ArrayList<>();
        for (String project : projects) {
            Path root = base.resolve(project).normalize();
            if (!root.startsWith(base)) {
                throw new IllegalArgumentException("Bundled mod project must stay inside " + base + ": " + project);
            }
            Path resources = root.resolve("src/main/resources");
            if (!Files.isRegularFile(resources.resolve(MOD_MANIFEST), LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalArgumentException("Bundled mod project has no " + MOD_MANIFEST + ": " + project);
            }
            Path classes = Files.createDirectories(work.resolve(root.getFileName().toString()).resolve("classes"));
            compile(root.resolve("src/main/java"), classes, classpath);
            copyTree(resources, classes);
            if (generatorPython != null) generateResources(base, root, classes, generatorPython, classpath);
            Path generated = base.resolve("target/bundled-mod-resources").resolve(project);
            if (Files.isDirectory(generated)) applyOverlay(generated, classes);
            if (overlay != null) applyOverlay(overlay, classes);
            compactOversizedCatalog(classes.resolve("i18n"));
            ModManifest manifest;
            try {
                manifest = new ModManifestParser(ModInputLimits.production())
                        .parse(Files.readAllBytes(classes.resolve(MOD_MANIFEST)));
            } catch (ModManifestException failure) {
                throw new IllegalArgumentException("Invalid manifest in " + project + ": " + failure.getMessage(), failure);
            }
            Path jar = output.resolve(manifest.id() + "-" + manifest.version() + ".jar");
            boolean legacyExample = base.resolve("examples").equals(root.getParent())
                    && legacyExamples.contains(root.getFileName().toString());
            Set<String> allowedWarnings = legacyExample ? Set.of("NON_API_ENGINE_REFERENCE") : Set.of();
            try {
                ModJarValidator.Report report = JarPackager.packageDirectoryAllowingWarnings(classes, jar, allowedWarnings);
                if (!report.findings().isEmpty()) {
                    log.println(project + " retains " + report.findings().size() + " legacy engine API warnings");
                }
            } catch (JarPackager.ValidationFailure failure) {
                failure.report().numberedLines().forEach(log::println);
                throw new IllegalStateException("ggfmod package rejected " + project + " (warnings are errors)", failure);
            }
            java.util.Properties defaults = new java.util.Properties();
            Path settings = root.resolve("bundled.properties");
            if (Files.exists(settings)) {
                try (var input = Files.newInputStream(settings)) { defaults.load(input); }
            }
            String enabled = defaults.getProperty("enabledByDefault", defaultEnabled);
            if (!enabled.equals("true") && !enabled.equals("false")) {
                throw new IllegalArgumentException("enabledByDefault must be true or false: " + project);
            }
            byte[] bytes = Files.readAllBytes(jar);
            entries.add(new BundledModManifest.Entry(manifest.id(), manifest.version(),
                    jar.getFileName().toString(), sha256(bytes), bytes.length, Boolean.parseBoolean(enabled)));
            log.println("Bundled " + manifest.id() + " " + manifest.version() + " from " + project);
        }
        BundledModManifest manifest = new BundledModManifest(entries);
        writeAtomically(manifestOutput.toAbsolutePath().normalize(), manifest.toJson());
        deleteTree(work);
        return manifest;
    }

    private static void generateResources(Path base, Path project, Path classes, String python,
                                          String classpath) throws IOException {
        Path script = project.resolve("generate_resources.py");
        if (Files.notExists(script, LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isRegularFile(script, LinkOption.NOFOLLOW_LINKS)
                || !script.toRealPath().equals(base.toRealPath().resolve(base.relativize(script)))) {
            throw new IllegalArgumentException("Expected an unlinked project generator: " + script);
        }
        ProcessBuilder builder = new ProcessBuilder(python, script.toString(), classes.toString())
                .directory(project.toFile()).inheritIO();
        builder.environment().put("OPENGGF_CLI_CLASSPATH", classpath);
        Process process = builder.start();
        try {
            int exit = process.waitFor();
            if (exit != 0) throw new IOException("Resource generation failed for " + project + " (exit " + exit + ")");
        } catch (InterruptedException interrupted) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted generating resources for " + project, interrupted);
        }
    }

    private static void compile(Path sources, Path classes, String classpath) throws IOException {
        if (!Files.isDirectory(sources, LinkOption.NOFOLLOW_LINKS)) return;
        List<String> files;
        try (Stream<Path> walk = Files.walk(sources)) {
            files = walk.filter(path -> path.toString().endsWith(".java")).map(Path::toString).sorted().toList();
        }
        if (files.isEmpty()) return;
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        if (javac == null) throw new IllegalStateException("Bundled mod packaging requires a JDK compiler");
        List<String> arguments = new ArrayList<>(List.of("--release", "25", "-encoding", "UTF-8",
                "-cp", classpath, "-d", classes.toString()));
        arguments.addAll(files);
        if (javac.run(null, null, null, arguments.toArray(String[]::new)) != 0) {
            throw new IllegalStateException("javac failed for " + sources);
        }
    }

    private static void copyTree(Path source, Path target) throws IOException {
        try (Stream<Path> walk = Files.walk(source)) {
            for (Path path : walk.sorted().toList()) {
                if (Files.isSymbolicLink(path)) {
                    throw new IllegalArgumentException("Bundled mod resources must not contain links: " + path);
                }
                Path destination = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) Files.createDirectories(destination);
                else Files.copy(path, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /**
     * Pretty-printed translations can outgrow the combined budget in the all-mods edition.
     * Only compact the staging copy. Keep credits, hashes and explicit approvals. The reader
     * treats an absent review flag as false. The normal validator still checks every limit.
     */
    static void compactOversizedCatalog(Path root) throws IOException {
        if (!Files.isDirectory(root)) return;
        List<Path> files;
        try (var docs = Files.find(root, 2, (path, attrs) ->
                attrs.isRegularFile() && path.getFileName().toString().endsWith(".arb"))) {
            files = docs.limit(ModMessageCatalog.MAX_DOCUMENTS + 1).toList();
        }
        if (files.size() > ModMessageCatalog.MAX_DOCUMENTS) return;
        long total = 0;
        for (Path file : files) {
            long size = Files.size(file);
            if (size > ModInputLimits.production().maxMetadataBytes()) return;
            total += size;
        }
        if (total <= ModMessageCatalog.MAX_TOTAL_BYTES) return;

        var json = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
        for (Path file : files) {
            var doc = json.readTree(Files.readString(file));
            if (file.getParent().equals(root.resolve("locales"))) {
                for (var entry : doc.properties()) {
                    String key = entry.getKey();
                    if (key.startsWith("@") && !key.startsWith("@@")
                            && entry.getValue().path("x-openggf") instanceof ObjectNode stamp
                            && BooleanNode.FALSE.equals(stamp.get("reviewed"))) {
                        stamp.remove("reviewed");
                    }
                }
            }
            Files.writeString(file, json.writeValueAsString(doc));
        }
    }

    /** Adds generated files; an entry already present from the project's resources is an error. */
    static void applyOverlay(Path overlay, Path classes) throws IOException {
        try (Stream<Path> walk = Files.walk(overlay)) {
            for (Path path : walk.sorted().toList()) {
                if (Files.isSymbolicLink(path)) {
                    throw new IllegalArgumentException("Generated resources must not contain links: " + path);
                }
                if (path.equals(overlay)) continue;
                Path destination = classes.resolve(overlay.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination);
                } else if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IllegalArgumentException("Generated resource collides with a project resource: "
                            + overlay.relativize(path));
                } else {
                    Files.copy(path, destination);
                }
            }
        }
    }

    private static void recreate(Path directory) throws IOException {
        Files.createDirectories(directory);
        try (Stream<Path> children = Files.list(directory)) {
            for (Path child : children.toList()) {
                if (child.getFileName().toString().endsWith(".jar")) Files.delete(child);
            }
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return;
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }

    private static void writeAtomically(Path target, byte[] bytes) throws IOException {
        Files.createDirectories(target.getParent());
        Path staging = Files.createTempFile(target.getParent(), ".bundled-mods-", ".tmp");
        try {
            Files.write(staging, bytes);
            try {
                Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
