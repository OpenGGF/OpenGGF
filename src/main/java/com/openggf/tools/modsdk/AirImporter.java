package com.openggf.tools.modsdk;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.CrossGameDonorProvider;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.ModKeySyntax;
import com.openggf.game.PlayableSkinDomain;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.SemanticVersion;
import com.openggf.serialization.EngineMappers;
import com.openggf.tools.modsdk.AirImportReport.Fate;
import com.openggf.tools.modsdk.AirSprites.Picture;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * {@code ggfmod import-air}: starts an OpenGGF project from the music and art of a Sonic 3 A.I.R. mod.
 *
 * <p>This is a tool for the mod's author, not a way to play A.I.R. mods. It carries over what OpenGGF has a
 * place for, and says what it left behind. Scripted mods are refused.
 */
final class AirImporter {
    private static final Pattern VERSION = Pattern.compile("(\\d{1,9})(?:\\.(\\d{1,9}))?(?:\\.(\\d{1,9}))?");

    /** Sprites the game draws that an OpenGGF patch has no slot for. The first match wins. */
    private static final Map<Pattern, String> NO_SLOT = noSlot();

    private final AirMod mod;
    private final AirImportReport report = new AirImportReport();
    private final String name;

    private AirImporter(AirMod mod) {
        this.mod = mod;
        name = firstNonBlank(mod.metadata("DisplayName"), mod.metadata("Name"), mod.folder());
    }

    /** Returns 0, or 1 after explaining why nothing was written. {@code id} and {@code rom} may be null. */
    static int run(Path source, Path out, String id, Path rom, PrintStream console) throws IOException {
        try (AirMod mod = AirMod.open(source)) {
            var importer = new AirImporter(mod);
            try {
                importer.convert(out, id, rom, console);
                return 0;
            } catch (AirMod.Refused refused) {
                console.println("\"" + importer.name + "\" was not imported. " + refused.getMessage());
            }
        } catch (AirMod.Refused refused) {
            console.println(refused.getMessage());
        }
        console.println("Nothing was written.");
        return 1;
    }

    private void convert(Path out, String requestedId, Path rom, PrintStream console) throws IOException {
        if (mod.scripted()) {
            throw new AirMod.Refused("It uses A.I.R. scripts, and OpenGGF cannot run them.\n"
                    + "To bring over only its art and music, import a copy without the scripts folder.");
        }
        String id = requestedId == null ? suggestedId() : ModKeySyntax.requireManifestId(requestedId);
        Path output = out.toAbsolutePath().normalize();
        if (output.getParent() == null || Files.exists(output, LinkOption.NOFOLLOW_LINKS))
            throw new AirMod.Refused("There is already something at " + out + ". Choose a new folder for --out.");
        Files.createDirectories(output.getParent());
        Path staging = Files.createTempDirectory(output.getParent(), output.getFileName() + ".tmp-");
        try {
            Path resources = staging.resolve("src/main/resources");
            Map<Integer, String> audio = AirMusic.convert(mod, resources, report);
            Map<String, String> art = art(resources, rom);
            rawData();
            requiredMods();
            if (!report.any(Fate.CARRIED)) throw nothingToCarry();
            manifest(resources, id, audio, art);
            Files.writeString(staging.resolve("IMPORT.md"), notes(id, !audio.isEmpty(), !art.isEmpty()), StandardCharsets.UTF_8);
            Files.move(staging, output);
        } catch (IOException | RuntimeException | Error failure) {
            ProjectScaffolder.deleteTree(staging, failure);
            throw failure;
        }
        announce(out, id, console);
    }

    // ---- Art ----------------------------------------------------------------------------------------

    private Map<String, String> art(Path resources, Path romPath) throws IOException {
        var overrides = new LinkedHashMap<String, String>();
        AirSprites sprites = AirSprites.read(mod);
        Set<String> template = sprites.pictures.isEmpty() ? Set.of() : AirSprites.templateFingerprints();
        List<String> characters = AirPoses.CHARACTERS.stream()
                .filter(character -> hasRedrawnPose(sprites, template, character)).toList();
        boolean monitors = AirMonitor.complete(sprites, template, report);
        if (romPath == null && (monitors || !characters.isEmpty())) {
            throw new AirMod.Refused("It has redrawn " + (characters.isEmpty() ? "monitors" : "character poses")
                    + ", and those have to be fitted to the game's own colours and frames.\n"
                    + "Run the command again with --rom and your Sonic 3 & Knuckles ROM.");
        }
        for (String character : AirPoses.CHARACTERS) {
            if (!characters.contains(character)) {
                reportPoses(sprites, template, character);
                continue;
            }
            PlayableSkinTool.StockSource stock = stock(romPath, character);
            AirPoses.convert(mod, sprites, template, character, stock.art(), stock.palette(), resources, overrides, report);
        }
        if (monitors) {
            var palette = stock(romPath, "sonic").palette();
            try (Rom rom = new Rom()) {
                if (!rom.open(romPath.toAbsolutePath().toString())) throw new IOException("Unable to open ROM: " + romPath);
                AirMonitor.convert(mod, sprites, palette, RomByteReader.fromRom(rom), resources, overrides, report);
            }
        }
        otherSprites(sprites, template);
        palettes(characters);
        return overrides;
    }

    private static PlayableSkinTool.StockSource stock(Path rom, String character) throws IOException {
        CrossGameDonorProvider donor = PlayableSkinTool.requireDonorProvider(
                GameModuleRegistry.createStockModule(GameId.fromCode("s3k")), "s3k");
        return PlayableSkinTool.loadSource(rom, "s3k", character, donor);
    }

    private static boolean hasRedrawnPose(AirSprites sprites, Set<String> template, String character) {
        for (int frame = 0; frame < PlayableSkinDomain.forBaseGame("s3k").frameCount(character); frame++) {
            Picture picture = sprites.pictures.get(AirPoses.key(character, frame));
            if (picture != null && !template.contains(picture.fingerprint())) return true;
        }
        return false;
    }

    /** A character with no redrawn frame that the game has needs no ROM to say so. */
    private void reportPoses(AirSprites sprites, Set<String> template, String character) {
        Map<Boolean, List<String>> poses = sprites.pictures.keySet().stream()
                .filter(key -> isPose(key) && key.startsWith("character_" + character + "_"))
                .collect(Collectors.partitioningBy(key -> template.contains(sprites.pictures.get(key).fingerprint())));
        report.add(Fate.LEFT_OUT, poses.get(true).size(), "untouched " + AirPoses.kind(character),
                "They match the original art, which a mod can't include");
        report.add(Fate.LEFT_OUT, poses.get(false).size(), "extra " + AirPoses.kind(character),
                AirImportReport.names(poses.get(false)) + ". The game has no such frame");
    }

    /** A.I.R. looks these up in lower case. */
    private static boolean isPose(String key) { return key.matches("character_(sonic|tails|knuckles)_0x[0-9a-f]{2}"); }

    private void otherSprites(AirSprites sprites, Set<String> template) {
        var missing = new LinkedHashMap<String, List<String>>();
        NO_SLOT.values().forEach(kind -> missing.put(kind, new ArrayList<>()));
        var untouched = new ArrayList<String>();
        var foreign = new ArrayList<String>();
        sprites.pictures.forEach((key, picture) -> {
            if (isPose(key) || AirMonitor.owns(key)) return;
            if (template.contains(picture.fingerprint())) untouched.add(key);
            else NO_SLOT.entrySet().stream().filter(family -> family.getKey().matcher(key).lookingAt()).findFirst()
                    .ifPresentOrElse(family -> missing.get(family.getValue()).add(key), () -> foreign.add(key));
        });
        missing.forEach((kind, keys) -> report.add(Fate.MISSING, keys.size(), kind, AirImportReport.names(keys)));
        report.add(Fate.LEFT_OUT, untouched.size(), "untouched sprite",
                AirImportReport.names(untouched) + ". They match the original art, which a mod can't include");
        report.add(Fate.LEFT_OUT, foreign.size(), "A.I.R.-only sprite",
                AirImportReport.names(foreign) + ". Only A.I.R.'s own features or a scripted mod draw these");
        report.add(Fate.LEFT_OUT, sprites.absent.size(), "unused sprite",
                AirImportReport.names(List.copyOf(sprites.absent)) + ". The image is not in the mod, so A.I.R. shows the original too");
        sprites.broken.entrySet().stream().collect(Collectors.groupingBy(Map.Entry::getValue, TreeMap::new,
                        Collectors.mapping(Map.Entry::getKey, Collectors.toList())))
                .forEach((reason, keys) -> report.add(Fate.MISSING, keys.size(), "unreadable sprite", AirImportReport.names(keys) + ". " + reason));
    }

    private static Map<Pattern, String> noSlot() {
        var families = new LinkedHashMap<Pattern, String>();
        String[][] table = {
                {"character_supersonic_0x", "Super Sonic pose"},
                {"character_tails_tails_0x", "Tails' tails pose"},
                {"character_\\w+_(continue|ending|snowboarding)_|endpose_|cutscene_knuckles_|continue_icon_", "cutscene pose"},
                {"bluesphere_", "blue spheres sprite"},
                {"hud_", "HUD sprite"},
                {"result_nameplate_", "results sprite"},
                {"TitleCard|titlecard_", "title card sprite"},
                {"signpost_", "signpost sprite"},
                {"ring_\\d", "ring sprite"},
                {"tornado_", "Tornado sprite"},
                {"bg_title_screen|intro_wideframe", "title screen sprite"},
                {"bg_dataselect", "save screen sprite"},
                {"0x|obj_|bg_dez|(ddz|dez|eggrobo|hcz|mgz|mhz)_", "object sprite"}};
        for (String[] row : table) families.put(Pattern.compile(row[0]), row[1]);
        return families;
    }

    /** Poses take a character's palette with them. Any other palette has nowhere to go. */
    private void palettes(List<String> redrawnCharacters) {
        List<String> unused = mod.list("palettes", ".png").stream().map(path -> path.substring("palettes/".length()))
                .filter(file -> redrawnCharacters.stream().noneMatch(character -> file.equals("character_palette_" + character + ".png"))).toList();
        report.add(Fate.MISSING, unused.size(), "palette", AirImportReport.names(unused)
                + ". A patch can't recolour the original art, which uses the game's own palettes");
    }

    // ---- Everything else ----------------------------------------------------------------------------

    private void rawData() {
        var changes = new ArrayList<String>();
        var levels = new ArrayList<String>();
        var absent = new ArrayList<String>();
        for (String path : mod.list("rawdata", ".json")) {
            try {
                String directory = path.substring(0, path.lastIndexOf('/'));
                mod.json(path).properties().forEach(entry -> {
                    String file = entry.getValue().path("File").asText("");
                    if (file.isEmpty()) return;
                    if (mod.resolve(directory, file) == null) absent.add(file);
                    else (entry.getValue().has("RomInject") ? changes : levels).add(entry.getKey());
                });
            } catch (IOException unreadable) {
                report.add(Fate.MISSING, 1, "raw data list", unreadable.getMessage());
            }
        }
        report.add(Fate.MISSING, changes.size(), "ROM change", AirImportReport.names(changes) + ". OpenGGF doesn't patch the ROM");
        report.add(Fate.MISSING, levels.size(), "level file", AirImportReport.names(levels)
                + ". Rebuild the level in the OpenGGF editor or with ggfmod convert level");
        report.add(Fate.LEFT_OUT, absent.size(), "unused raw data file", AirImportReport.names(absent) + ". The file is not in the mod, so A.I.R. skips it too");
    }

    private void requiredMods() {
        mod.manifest().path("OtherMods").properties().forEach(entry -> {
            if (!Set.of("1", "true").contains(entry.getValue().path("IsRequired").asText("").toLowerCase(Locale.ROOT))) return;
            report.add(Fate.MISSING, 1, "required mod", "`" + firstNonBlank(
                    entry.getValue().path("DisplayName").asText("").strip(), entry.getKey()) + "`. It needs an OpenGGF version of its own");
        });
    }

    private AirMod.Refused nothingToCarry() {
        String parts = (report.list(Fate.MISSING) + report.list(Fate.LEFT_OUT)).stripTrailing();
        return new AirMod.Refused(parts.isEmpty() ? "There is no music or art in it."
                : "OpenGGF can't use anything in it.\n" + parts);
    }

    // ---- Project ------------------------------------------------------------------------------------

    private String suggestedId() throws AirMod.Refused {
        for (String candidate : List.of(mod.metadata("UniqueID"), mod.folder(), mod.metadata("Name"))) {
            String id = Normalizer.normalize(candidate, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                    .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
            if (!id.isEmpty()) return id.length() <= 64 ? id : id.substring(0, 64).replaceAll("-$", "");
        }
        throw new AirMod.Refused("Its name has no letters or digits to make an ID from. Choose one with --id.");
    }

    private void manifest(Path resources, String id, Map<Integer, String> audio, Map<String, String> art) throws IOException {
        String author = mod.metadata("Author"), description = mod.metadata("Description");
        if (author.isEmpty()) report.check("Add yourself to `authors` in META-INF/openggf-mod.yaml. The mod named no author.");
        if (description.isEmpty()) report.check("Write a `description` in META-INF/openggf-mod.yaml. The mod had none.");
        String yaml = """
                formatVersion: 1
                id: %s
                name: %s
                version: %s
                authors: [%s]
                description: %s
                engineApiRange: "%s"
                type: patch
                baseGame: s3k
                dependencies: []
                """.formatted(id, quoted(name), version(), quoted(firstNonBlank(author, "Unknown author")),
                quoted(firstNonBlank(description, name)), ProjectScaffolder.starterApiRange());
        yaml += section("audioOverrides", audio) + section("artOverrides", art);
        byte[] bytes = yaml.getBytes(StandardCharsets.UTF_8);
        try {
            new ModManifestParser().parse(bytes);
        } catch (ModManifestException invalid) {
            throw new IOException("The mod's details don't make a valid manifest: " + invalid.getMessage(), invalid);
        }
        Files.createDirectories(resources.resolve("META-INF"));
        Files.write(resources.resolve("META-INF/openggf-mod.yaml"), bytes);
    }

    private static String section(String name, Map<?, String> overrides) {
        return overrides.isEmpty() ? name + ": {}\n" : name + ":\n" + overrides.entrySet().stream()
                .map(slot -> "  " + (slot.getKey() instanceof String key ? "\"" + key + "\"" : slot.getKey()) + ": " + slot.getValue() + "\n")
                .collect(Collectors.joining());
    }

    /** Authors write anything here. OpenGGF needs three numbers, and starts at 1.0.0. */
    private SemanticVersion version() {
        String text = mod.metadata("ModVersion");
        var number = VERSION.matcher(text);
        var version = new SemanticVersion(1, 0, 0);
        if (number.find()) {
            var found = new SemanticVersion(digits(number.group(1)), digits(number.group(2)), digits(number.group(3)));
            if (found.compareTo(new SemanticVersion(0, 0, 0)) > 0) version = found;
        }
        String stated = text.replaceFirst("(?i)^v(er(sion)?)?[. ]*", "");
        if (!text.isEmpty() && !version.toString().startsWith(stated) && !stated.startsWith(version.toString()))
            report.check("The version \"" + text + "\" became " + version + ". Change it in META-INF/openggf-mod.yaml if that is wrong.");
        return version;
    }

    private static int digits(String text) { return text == null ? 0 : Integer.parseInt(text); }

    /** A JSON string is also a YAML string. */
    private static String quoted(String text) throws IOException { return EngineMappers.json().writeValueAsString(text); }

    // ---- Words --------------------------------------------------------------------------------------

    private String title() {
        return "Imported " + (report.any(Fate.MISSING) ? "part of " : "") + "\"" + name + "\"";
    }

    private void announce(Path out, String id, PrintStream console) {
        console.println(title() + " into " + out + ".");
        for (Fate fate : Fate.values()) if (report.any(fate)) console.println(fate.title + ": " + report.summary(fate) + ".");
        if (report.any(Fate.MISSING))
            console.println("This is not the complete mod. It will look or play differently from the A.I.R. version.");
        console.println((report.any(Fate.MISSING)
                ? "IMPORT.md lists every missing part. Replace them, or describe the mod without them, before you share it."
                : "IMPORT.md lists what to check.") + "\nNext: " + packageCommand(out.toString(), id));
        console.println("Before you share it, make sure you may publish everything in it, including other people's music and art.");
    }

    private static String packageCommand(String project, String id) {
        return "ggfmod package --input " + project + "/src/main/resources --out " + id + ".jar";
    }

    private String notes(String id, boolean music, boolean art) {
        var checks = new ArrayList<>(report.checks());
        if (music) checks.add("Listen to each track in OpenGGF, through its loop.");
        if (art) checks.add("Look at the new art in OpenGGF, in more than one level.");
        checks.add("Make sure you may publish everything in it, including other people's music and art.");
        return "# " + title() + " from Sonic 3 A.I.R.\n\n"
                + (report.any(Fate.MISSING) ? "This is not the complete mod. Replace the missing parts, or describe the mod without them, before you share it.\n\n" : "")
                + "Build it from this folder with `" + packageCommand(".", id) + "`.\n"
                + report.markdown()
                + "\n## Check before you share it\n\n"
                + checks.stream().map(check -> "- " + check + "\n").collect(Collectors.joining());
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) if (!value.isBlank()) return value;
        return "Unnamed mod";
    }
}
