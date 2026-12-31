package com.openggf.tools.modsdk;

import com.openggf.StockMusicDomains;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.serialization.EngineMappers;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/** Command-line entrypoint for the OpenGGF mod SDK. */
public final class GgfModCli {
    private GgfModCli() {
    }

    public static void main(String[] args) {
        System.exit(run(args, System.out));
    }

    public static int run(String[] args, PrintStream output) {
        return run(args, output, path -> new ModJarValidator().validate(path));
    }

    static int run(String[] args, PrintStream output,
                   Function<Path, ModJarValidator.Report> validator) {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(validator, "validator");
        if (args.length == 0) return usage(output);
        // Catalogue input and signing failures have their own diagnostics. Unexpected
        // faults must propagate instead of being reported as a rejected package.
        if ("catalogue".equals(args[0])) return runCatalogue(args, output);
        // Local creator tools report input and file errors. Surface unexpected engine faults.
        try {
            switch (args[0]) {
                case "skin" -> { return PlayableSkinTool.run(java.util.Arrays.copyOfRange(args, 1, args.length), output); }
                case "preview" -> { return CreatorPreview.run(java.util.Arrays.copyOfRange(args, 1, args.length), output); }
                case "music-tracks" -> { return musicTracks(args, output); }
                case "import-air" -> { return importAir(args, output); }
            }
        } catch (IllegalArgumentException | IOException | UncheckedIOException | SecurityException error) {
            output.println("ERROR CLI_INPUT_INVALID " + safeMessage(error));
            return 1;
        }
        try {
            return switch (args[0]) {
                case "validate" -> validate(args, output, validator);
                case "convert" -> convert(args, output);
                case "init" -> init(args, output);
                case "package" -> packageMod(args, output);
                case "run" -> runEngine(args, output);
                case "art-keys" -> artKeys(args, output);
                case "sprites" -> SpriteSheetDump.run(java.util.Arrays.copyOfRange(args, 1, args.length), output);
                case "head-inventory" -> HeadAnatomyInventory.run(java.util.Arrays.copyOfRange(args, 1, args.length), output);
                case "object-head-inventory" -> ObjectHeadAnatomyInventory.run(java.util.Arrays.copyOfRange(args, 1, args.length), output);
                default -> usage(output);
            };
        } catch (InvalidPathException error) {
            if (jsonRequested(args)) return jsonFailure(args, output, "CLI_INPUT_INVALID", "Invalid path");
            output.println("ERROR CLI_INPUT_INVALID Invalid path");
            return 1;
        } catch (Exception error) {
            String message = error.getMessage();
            if (jsonRequested(args)) return jsonFailure(args, output, "COMMAND_FAILED", safeMessage(error));
            output.println("ERROR COMMAND_FAILED "
                    + (message == null || message.isBlank() ? error.getClass().getSimpleName() : message));
            return 1;
        }
    }

    private static int validate(String[] args, PrintStream output,
                                Function<Path, ModJarValidator.Report> validator) {
        if (args.length < 2) return usage(output);
        Map<String, String> options = flags(args, 2);
        requireExactFlags(options, Set.of("--format", "--warnings"));
        boolean strictWarnings = warningPolicy(options);
        String format = reportFormat(options);
        ModJarValidator.Report report;
        try {
            report = Objects.requireNonNull(validator.apply(Path.of(args[1])), "validator report");
        } catch (InvalidPathException error) {
            if (format.equals("json")) return jsonFailure(args, output, "CLI_INPUT_INVALID", "Invalid mod jar path");
            output.println("1. ERROR CLI_INPUT_INVALID Invalid mod jar path");
            return 1;
        } catch (RuntimeException error) {
            String message = error.getMessage();
            if (format.equals("json")) return jsonFailure(args, output, "VALIDATION_FAILED", safeMessage(error));
            output.println("1. ERROR VALIDATION_FAILED "
                    + (message == null || message.isBlank() ? error.getClass().getSimpleName() : message));
            return 1;
        }
        printReport(report, format, strictWarnings, output);
        return report.valid() && (!strictWarnings || report.findings().isEmpty()) ? 0 : 1;
    }

    private static int convert(String[] args, PrintStream output) throws IOException {
        if (args.length < 2) return usage(output);
        int playableCount = 0;
        int playableIndex = -1;
        for (int i = 2; i < args.length; i++) {
            if ("--playable".equals(args[i])) {
                playableCount++;
                playableIndex = i;
            }
        }
        boolean playable = "art".equals(args[1]) && playableCount == 1 && playableIndex == 2;
        if (playableCount > 0 && !playable) {
            throw new IllegalArgumentException(
                    "Invalid --playable placement; use it once immediately after 'convert art'");
        }
        String[] normalized = playable ? removeArgument(args, 2) : args;
        Map<String,String> flags = flags(normalized, 2);
        switch (args[1]) {
            case "art" -> {
                if (playable) {
                    var result = new PlayableArtConverter().convert(path(flags, "--image"),
                            path(flags, "--sheet"), path(flags, "--out"));
                    output.println("Playable art bank cost="
                            + result.bankSize() + " patterns (one full-frame DPLC run per frame)");
                } else {
                    new ArtConverter().convert(path(flags, "--image"), path(flags, "--sheet"),
                            path(flags, "--out"));
                }
            }
            case "level" -> convertLevel(flags, output);
            case "audio" -> new AudioConverter().convert(required(flags, "--owner"),
                    path(flags, "--manifest"), path(flags, "--root"), path(flags, "--out"));
            default -> { return usage(output); }
        }
        output.println("Conversion completed");
        return 0;
    }

    private static void convertLevel(Map<String, String> flags, PrintStream output) throws IOException {
        boolean fromExport = flags.containsKey("--from-export");
        boolean fromTmx = flags.containsKey("--from-tmx");
        if (fromExport == fromTmx) {
            throw new IllegalArgumentException(
                    "Select exactly one level source: --from-export or --from-tmx");
        }
        if (fromExport) {
            requireExactFlags(flags, Set.of("--from-export", "--out"));
            new LevelConverter().convert(path(flags, "--from-export"), path(flags, "--out"));
            return;
        }

        requireExactFlags(flags, Set.of("--from-tmx", "--palette", "--solid-tiles", "--music", "--out"));
        Path solidTiles = flags.containsKey("--solid-tiles") ? path(flags, "--solid-tiles") : null;
        com.openggf.mods.TrackKey music = flags.containsKey("--music") ? parseTrackKey(flags.get("--music")) : null;
        var result = new TmxLevelImporter().importLevel(path(flags, "--from-tmx"),
                path(flags, "--palette"), solidTiles, path(flags, "--out"), music);
        result.warnings().forEach(warning -> output.println("WARNING " + warning));
    }

    /** Parses a {@code owner:localName} CLI value into a namespaced streamed-music track key. */
    private static com.openggf.mods.TrackKey parseTrackKey(String value) {
        String canonical = com.openggf.game.ModKeySyntax.requireDisplayKey(value);
        int separator = canonical.indexOf(':');
        return new com.openggf.mods.TrackKey(canonical.substring(0, separator), canonical.substring(separator + 1));
    }

    private static void requireExactFlags(Map<String, String> flags, Set<String> allowed) {
        requireExactFlags(flags, allowed, "selected conversion mode");
    }

    private static void requireExactFlags(Map<String, String> flags, Set<String> allowed, String command) {
        for (String flag : flags.keySet()) {
            if (!allowed.contains(flag)) {
                throw new IllegalArgumentException("Invalid flag for " + command + ": " + flag);
            }
        }
    }

    private static String[] removeArgument(String[] args, int index) {
        String[] result = new String[args.length - 1];
        System.arraycopy(args, 0, result, 0, index);
        System.arraycopy(args, index + 1, result, index, args.length - index - 1);
        return result;
    }

    private static int init(String[] args, PrintStream output) throws IOException {
        if (args.length < 2) return usage(output);
        Map<String, String> flags = flags(args, 2);
        requireExactFlags(flags, Set.of("--id", "--package", "--kind", "--game", "--track"), "init");
        String pkg = flags.getOrDefault("--package", "example.mod");
        String game = flags.get("--game");
        String track = flags.get("--track");
        Path result;
        if (flags.containsKey("--kind")) {
            result = new ProjectScaffolder().scaffold(
                    Path.of(args[1]), required(flags, "--id"), pkg, flags.get("--kind"), game, track);
        } else {
            if (game != null || track != null) {
                throw new IllegalArgumentException("--game and --track are only supported with --kind music");
            }
            result = new ProjectScaffolder().scaffold(Path.of(args[1]), required(flags, "--id"), pkg);
        }
        output.println("Created " + result);
        return 0;
    }

    private static int packageMod(String[] args, PrintStream output) throws IOException {
        Map<String,String> flags = flags(args, 1);
        Path out = path(flags, "--out");
        requireExactFlags(flags, Set.of("--input", "--out", "--format", "--warnings"));
        boolean strictWarnings = warningPolicy(flags);
        String format = reportFormat(flags);
        ModJarValidator.Report report;
        try {
            report = JarPackager.packageDirectoryWithReport(path(flags, "--input"), out, strictWarnings);
        } catch (JarPackager.ValidationFailure failure) {
            printReport(failure.report(), format, strictWarnings, output);
            return 1;
        }
        printReport(report, format, strictWarnings, output);
        if ("text".equals(format)) output.println("Packaged " + out.toAbsolutePath().normalize());
        return 0;
    }

    private static int runCatalogue(String[] args, PrintStream output) {
        try {
            return catalogue(args, output);
        } catch (IllegalArgumentException | DateTimeParseException invalid) {
            output.println("ERROR CLI_INPUT_INVALID " + safeMessage(invalid));
        } catch (GeneralSecurityException failure) {
            output.println("ERROR CATALOGUE_KEY Ed25519 operation failed. Check the DER key format ("
                    + failure.getClass().getSimpleName() + ")");
        } catch (IOException | UncheckedIOException | DirectoryIteratorException | SecurityException failure) {
            output.println("ERROR CATALOGUE_REJECTED " + safeMessage(failure));
        }
        return 1;
    }

    private static List<String> withdrawals(Map<String, String> flags) throws IOException {
        if (!flags.containsKey("--revoke-file"))
            return flags.containsKey("--revoke") ? List.of(required(flags, "--revoke").split(",", -1)) : List.of();
        if (flags.containsKey("--revoke")) throw new IllegalArgumentException("Choose one withdrawal source");
        byte[] bytes = com.openggf.mods.catalogue.CatalogueFiles.read(path(flags, "--revoke-file"), 4096 * 66);
        return new String(bytes, java.nio.charset.StandardCharsets.US_ASCII).lines().toList();
    }

    private static int catalogue(String[] args, PrintStream output) throws IOException, GeneralSecurityException {
        if (args.length < 2) return usage(output);
        Map<String, String> flags = flags(args, 2);
        switch (args[1]) {
            case "check" -> {
                requireExactFlags(flags, Set.of("--input", "--listings", "--revoke", "--revoke-file"), "catalogue check");
                var catalogue = CatalogueRepository.check(path(flags, "--input"), path(flags, "--listings"), withdrawals(flags));
                output.println("Checked " + catalogue.releases().size() + " submissions without signing");
            }
            case "build" -> {
                requireExactFlags(flags, Set.of("--input", "--out", "--signing-key", "--revision", "--expires",
                        "--revoke", "--revoke-file", "--listings"), "catalogue build");
                var catalogue = CatalogueRepository.build(path(flags, "--input"), path(flags, "--out"),
                        path(flags, "--signing-key"), Long.parseLong(required(flags, "--revision")),
                        Instant.parse(required(flags, "--expires")), withdrawals(flags),
                        flags.containsKey("--listings") ? path(flags, "--listings") : null);
                output.println("Signed catalogue revision " + catalogue.revision() + " with "
                        + catalogue.releases().size() + " packages and " + catalogue.revokedSha256().size() + " revocations");
            }
            case "verify" -> {
                requireExactFlags(flags, Set.of("--repo", "--public-key", "--state"), "catalogue verify");
                var catalogue = CatalogueRepository.verify(path(flags, "--repo"), path(flags, "--public-key"),
                        path(flags, "--state"));
                output.println("Verified catalogue revision " + catalogue.revision() + " and "
                        + catalogue.releases().size() + " temporary installs");
            }
            default -> { return usage(output); }
        }
        return 0;
    }

    private static boolean warningPolicy(Map<String, String> flags) {
        String policy = flags.getOrDefault("--warnings", "allow");
        if (!Set.of("allow", "error").contains(policy))
            throw new IllegalArgumentException("--warnings must be allow or error");
        return policy.equals("error");
    }

    private static String reportFormat(Map<String, String> flags) {
        String format = flags.getOrDefault("--format", "text");
        if (!Set.of("text", "json").contains(format))
            throw new IllegalArgumentException("--format must be text or json");
        return format;
    }

    private static void printReport(ModJarValidator.Report report, String format, boolean strict,
                                    PrintStream output) {
        long warnings = report.findings().stream()
                .filter(f -> f.severity() == ModJarValidator.Severity.WARNING).count();
        if (format.equals("json")) {
            try {
                Map<String, Object> envelope = new LinkedHashMap<>();
                envelope.put("formatVersion", 1);
                envelope.put("valid", report.valid());
                envelope.put("warnings", warnings);
                envelope.put("warningPolicy", strict ? "error" : "allow");
                envelope.put("findings", report.findings().stream().map(finding -> {
                    Map<String, Object> fields = new LinkedHashMap<>();
                    fields.put("severity", finding.severity());
                    fields.put("code", finding.code());
                    fields.put("location", finding.location());
                    fields.put("member", finding.member());
                    fields.put("message", finding.message());
                    fields.put("guidance", DiagnosticGuidance.forCode(finding.code()));
                    return fields;
                }).toList());
                output.println(EngineMappers.json().writeValueAsString(envelope));
            } catch (IOException failure) { throw new IllegalStateException(failure); }
        } else {
            List<String> lines = report.numberedLines();
            for (int i = 0; i < lines.size(); i++) {
                output.println(lines.get(i));
                var guidance = DiagnosticGuidance.forCode(report.findings().get(i).code());
                output.println("   Next: " + guidance.nextAction() + " See " + guidance.documentation());
            }
            output.println("Validation " + (report.valid() ? "passed" : "failed") + ": "
                    + report.findings().size() + " findings" + (warnings == 0 ? "" : " (" + warnings + " warnings)"));
        }
    }

    // Detect the requested output even when flag parsing itself fails. Only report commands
    // own this contract; other commands retain their existing text output.
    private static boolean jsonRequested(String[] args) {
        return args.length > 0 && Set.of("validate", "package").contains(args[0])
                && hasPair(args, "--format", "json");
    }

    private static boolean hasPair(String[] args, String flag, String value) {
        for (int i = 1; i + 1 < args.length; i++) {
            if (args[i].equals(flag) && args[i + 1].equals(value)) return true;
        }
        return false;
    }

    private static String safeMessage(Exception error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    private static int jsonFailure(String[] args, PrintStream output, String code, String message) {
        printReport(new ModJarValidator.Report(List.of(new ModJarValidator.Finding(
                ModJarValidator.Severity.ERROR, code, "", "", message))), "json",
                hasPair(args, "--warnings", "error"), output);
        return 1;
    }

    private static int artKeys(String[] args, PrintStream output) {
        String game = "any";
        if (args.length == 3 && args[1].equals("--game") && ("any".equals(args[2]) || StockGameCatalog.isStockCode(args[2]))) game = args[2];
        else if (args.length != 1) return usage(output);
        com.openggf.mods.StockArtOverrideCatalog.keys(game).forEach(output::println);
        return 0;
    }

    private static int musicTracks(String[] args, PrintStream output) {
        Map<String, String> flags = flags(args, 1);
        requireExactFlags(flags, Set.of("--game"), "music-tracks");
        boolean all = !flags.containsKey("--game");
        for (String game : all ? StockGameCatalog.stockCodes() : List.of(required(flags, "--game"))) {
            String prefix = all ? game + "\t" : "";
            for (var track : StockMusicDomains.tracks(game)) {
                output.println(prefix + track.id() + "\t" + track.key() + "\t" + track.label());
            }
        }
        return 0;
    }

    private static int importAir(String[] args, PrintStream output) throws IOException {
        if (args.length < 2 || args[1].startsWith("--")) return usage(output);
        Map<String, String> flags = flags(args, 2);
        requireExactFlags(flags, Set.of("--out", "--id", "--rom"), "import-air");
        return AirImporter.run(Path.of(args[1]), path(flags, "--out"), flags.get("--id"),
                flags.containsKey("--rom") ? path(flags, "--rom") : null, output);
    }

    private static int runEngine(String[] args, PrintStream output) throws IOException, InterruptedException {
        if (args.length < 2) return usage(output);
        Process process = new ProcessBuilder(runCommand(Path.of(args[1]), flags(args, 2)))
                .inheritIO().start();
        int exit = process.waitFor();
        if (exit != 0) output.println("Engine exited with status " + exit);
        return normalizeProcessExit(exit);
    }

    static List<String> runCommand(Path buildOutput, Map<String, String> flags) throws IOException {
        requireExactFlags(flags, Set.of("--zone", "--act"), "run");
        if (flags.isEmpty()) return engineCommand(buildOutput);
        String zone = required(flags, "--zone");
        String act = required(flags, "--act");
        if (!act.matches("[1-9][0-9]{0,3}")) throw new IllegalArgumentException("--act starts at 1");
        try (var source = com.openggf.mods.DevelopmentModSource.snapshot(
                buildOutput, com.openggf.io.ModInputLimits.production())) {
            var start = source.startAct(zone, Integer.parseInt(act));
            var command = new ArrayList<>(engineCommand(buildOutput));
            command.add(1, start.jvmArgument());
            return List.copyOf(command);
        }
    }

    static int normalizeProcessExit(int exit){return exit==0?0:1;}

    static List<String> engineCommand(Path buildOutput) {
        return engineCommand(buildOutput, System.getProperty("os.name", ""));
    }

    static List<String> engineCommand(Path buildOutput, String operatingSystem) {
        Path root = Objects.requireNonNull(buildOutput, "buildOutput").toAbsolutePath().normalize();
        if (!java.nio.file.Files.isDirectory(root))
            throw new IllegalArgumentException("Run input must be an exploded build directory: " + root);
        String executable = Path.of(System.getProperty("java.home"), "bin",
                operatingSystem.startsWith("Windows") ? "java.exe" : "java").toString();
        List<String> command = new ArrayList<>();
        command.add(executable);
        command.add("--enable-native-access=ALL-UNNAMED");
        if (operatingSystem.startsWith("Mac")) command.add("-XstartOnFirstThread");
        command.addAll(List.of("-Dopenggf.discord.presence=off", "-cp", System.getProperty("java.class.path"),
                "com.openggf.desktop.DesktopHost$AuthorRun", root.toString()));
        return List.copyOf(command);
    }

    private static Map<String,String> flags(String[] args, int start) {
        if ((args.length - start) % 2 != 0) throw new IllegalArgumentException("Flags require values");
        java.util.LinkedHashMap<String,String> result = new java.util.LinkedHashMap<>();
        for (int i=start;i<args.length;i+=2) {
            if (!args[i].startsWith("--") || result.putIfAbsent(args[i], args[i+1]) != null)
                throw new IllegalArgumentException("Invalid or duplicate flag: " + args[i]);
        }
        return Map.copyOf(result);
    }

    private static String required(Map<String,String> flags, String name) {
        String value = flags.get(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing required flag " + name);
        return value;
    }

    private static Path path(Map<String,String> flags, String name) { return Path.of(required(flags, name)); }

    private static int usage(PrintStream output) {
        output.println("Usage: ggfmod validate <mod.jar> [--format text|json] [--warnings allow|error] | init <dir> --id <id> [--package <java.pkg>] [--kind music|reskin|object|character|zone|scene|standalone] [--game "
                + String.join("|", StockGameCatalog.stockCodes()) + "] [--track <id|key|label>]");
        output.println("       ggfmod import-air <folder|zip> --out <new-project> [--id <mod-id>] [--rom <s3k.gen>]");
        output.println("         Start an OpenGGF project from a Sonic 3 A.I.R. mod you made.");
        output.println("       ggfmod preview audio --project <dir> [--track <id> | --sfx <id>] [--once | --no-audio]");
        output.println("       ggfmod preview sprite [--playable] (--project <dir> | --image <png> --sheet <yaml>) [--out <png>] [--once]");
        output.println("       ggfmod skin poses --game <game> [--rom <file> --char <name>]");
        output.println("       ggfmod skin template --game <game> --rom <file> --char <name> --frame <index[,index...]> --out-dir <dir> [--id <mod-id>] [--include-reference]");
        output.println("       ggfmod skin pack --input <template-dir> --out <mod.jar>");
        output.println("       ggfmod convert art [--playable] --image <png> --sheet <yaml> --out <ggfs|ggfp>");
        output.println("       ggfmod convert level --from-export <dir> --out <dir>");
        output.println("       ggfmod convert level --from-tmx <map.tmx> --palette <GPAL>"
                + " [--solid-tiles <profile-dir>] [--music <owner:localName>] --out <dir>");
        output.println("       ggfmod convert audio --owner <id> --manifest <yaml> --root <dir> --out <dir>");
        output.println("       ggfmod package --input <classes/resources> --out <jar> [--format text|json] [--warnings allow|error] | run <build-output> [--zone <name> --act <number>]");
        output.println("       ggfmod catalogue check --input <jars> --listings <reviews> [--revoke <sha256,...> | --revoke-file <file>]");
        output.println("       ggfmod catalogue build --input <jars> --out <new-repo> --signing-key <pkcs8.der>"
                + " --revision <number> --expires <UTC-instant> [--revoke <sha256,...> | --revoke-file <file>] [--listings <reviews>]");
        output.println("       ggfmod catalogue verify --repo <repo> --public-key <x509.der> --state <private-dir>");
        output.println("       ggfmod sprites <rom> <s1|s2|s3k> <out.png> art=<addr> map=<addr> [comp= dplc= layout="
                + " size= line= offset= pal=<addr>:<colours>:<line>] | char=<sonic|tails|knuckles>");
        output.println("       ggfmod head-inventory <rom> <s1|s2|s3k> <out-directory> (CPU-only players/animations)");
        output.println("       ggfmod object-head-inventory <rom> <s1|s2|s3k> <out-directory> (CPU-only native object art)");
        output.println("       ggfmod art-keys [--game " + String.join("|", StockGameCatalog.stockCodes()) + "|any]");
        output.println("       ggfmod music-tracks [--game " + String.join("|", StockGameCatalog.stockCodes()) + "]");
        return 1;
    }
}
