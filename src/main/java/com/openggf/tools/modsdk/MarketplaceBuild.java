package com.openggf.tools.modsdk;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.io.ModAssetRoot;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.catalogue.CatalogueFiles;
import com.openggf.mods.catalogue.CataloguePack;
import com.openggf.mods.catalogue.CatalogueShelf;
import com.openggf.mods.catalogue.CatalogueVerifier;
import com.openggf.mods.catalogue.ModCatalogue;
import com.openggf.mods.catalogue.ModCatalogue.Kind;
import com.openggf.mods.catalogue.ModCatalogue.Official;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.marketplace.ModShelf.State;
import com.openggf.mods.marketplace.ModShelf.Transfer;
import com.openggf.mods.validation.ModValidator;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Checks approved mod packages, signs a feed for review and rehearses it through the real marketplace.
 * Run it with {@code tools/modding/marketplace/build.py}. It only ever signs with test keys it made
 * itself. {@code market.py} signs with the real ones, and {@link #verify} then checks its list the same way.
 */
final class MarketplaceBuild {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};
    private static final int DAYS = 30;
    private static final String ALL_MODS = "OpenGGF-mods.zip";

    private MarketplaceBuild() { }

    private record Item(Release release, Official details, byte[] cover) { }

    /**
     * Arguments: packages, covers, settings JSON, test key folder, revision, new output folder.
     * Or: verify, signed feed, settings JSON, list key, code keys, new output folder.
     */
    public static void main(String[] args) throws Exception {
        if (args.length == 6 && args[0].equals("verify")) {
            verify(Path.of(args[1]).toAbsolutePath().normalize(), new ObjectMapper().readTree(Path.of(args[2]).toFile()),
                    args[3], args[4], Path.of(args[5]).toAbsolutePath().normalize());
            return;
        }
        if (args.length != 6) throw new IllegalArgumentException("Run tools/modding/marketplace/build.py");
        build(Path.of(args[0]), Path.of(args[1]), new ObjectMapper().readTree(Path.of(args[2]).toFile()),
                Path.of(args[3]), Long.parseLong(args[4]), Path.of(args[5]).toAbsolutePath().normalize());
    }

    static void build(Path packages, Path covers, JsonNode settings, Path keys, long revision, Path output)
            throws Exception {
        Path realKeys = real(keys), realOutput = real(output);
        if (realKeys.startsWith(realOutput) || realOutput.startsWith(realKeys))
            throw new IOException("Keep the keys apart from what is published: " + realKeys + " and " + realOutput);
        Files.createDirectory(output);
        boolean passed = false;
        try {
            assemble(packages, covers, settings, keys, revision, output);
            refuseKeys(output, keys);
            passed = true;
        } finally {
            if (!passed) delete(output); // A folder that failed a check must not be there to publish.
        }
        System.out.println("Ready to review: " + output.resolve("review.md"));
    }

    /** Installs every mod from an already signed feed, as a player would, and makes the files for Import. */
    static void verify(Path feed, JsonNode settings, String listKeys, String codeKeys, Path output) throws Exception {
        if (real(output).startsWith(real(feed))) throw new IOException("Keep the output apart from the feed");
        var list = ModCatalogue.mapper().readValue(Files.readAllBytes(feed.resolve(CatalogueVerifier.INDEX)), ModCatalogue.class);
        var items = list.releases().stream().map(release -> new Item(release, list.official(release), null)).toList();
        for (Item item : items) {
            String id = item.release().id();
            JsonNode listed = settings.path("mods").path(id);
            if (listed.isMissingNode())
                throw new IOException(id + ": " + settings.path("heldBack").path(id).asText("Not listed in this checkout"));
            checkCreator(item.release(), item.details().cover(), listed);
            if (listed.has("credit") && !item.details().whatsNew().equals(credit(listed)))
                throw new IOException(id + ": signed creator credit differs from creators.json");
        }
        Files.createDirectory(output);
        boolean passed = false;
        try {
            Path downloads = Files.createDirectory(output.resolve("downloads"));
            for (Item item : items) download(feed, item, downloads);
            zip(feed, items, downloads.resolve(ALL_MODS));
            rehearse(feed, downloads, items, builtIn(settings), listKeys, codeKeys, output);
            Files.delete(output.resolve("test-feed.args")); // Only for feeds signed with test keys.
            report(feed, items, "Revision " + list.revision() + ", expires " + list.expires() + ".", output.resolve("review.md"));
            passed = true;
        } finally {
            if (!passed) delete(output);
        }
        System.out.println(items.size() + " mods installed from the signed feed and from files. " + output.resolve("review.md"));
    }

    private static Set<String> builtIn(JsonNode settings) {
        var builtIn = new HashSet<String>();
        settings.path("builtIn").forEach(id -> builtIn.add(id.asText()));
        return builtIn;
    }

    /** Where a path really is, though its last folders may not exist yet. */
    private static Path real(Path path) throws IOException {
        Path existing = path.toAbsolutePath().normalize();
        Path wanted = existing;
        while (Files.notExists(existing, LinkOption.NOFOLLOW_LINKS)) existing = existing.getParent();
        return existing.toRealPath().resolve(existing.relativize(wanted));
    }

    private static void delete(Path folder) throws IOException {
        try (var files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
        }
    }

    /** The last check: neither key, as saved or as text, is in any file or package. */
    private static void refuseKeys(Path output, Path keys) throws IOException {
        var secrets = new ArrayList<String>();
        for (String name : List.of("code", "list")) {
            byte[] key = Files.readAllBytes(keys.resolve("test-" + name + ".pkcs8"));
            byte[] seed = Arrays.copyOfRange(key, key.length - 32, key.length); // PKCS #8 ends with it.
            secrets.add(new String(seed, StandardCharsets.ISO_8859_1));
            secrets.add(HexFormat.of().formatHex(seed));
            for (byte[] form : List.of(key, seed)) secrets.add(Base64.getEncoder().withoutPadding().encodeToString(form));
        }
        try (var files = Files.walk(output)) {
            for (Path file : files.filter(Files::isRegularFile).toList())
                refuseKeys(output.relativize(file).toString(), Files.readAllBytes(file), secrets);
        }
    }

    private static void refuseKeys(String name, byte[] bytes, List<String> secrets) throws IOException {
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        if (name.endsWith(".pkcs8") || secrets.stream().anyMatch(text::contains))
            throw new IOException(name + " holds a private key");
        if (!name.endsWith(".jar") && !name.endsWith(".zip")) return;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; )
                refuseKeys(name + "!/" + entry.getName(), zip.readAllBytes(), secrets);
        }
    }

    private static void assemble(Path packages, Path covers, JsonNode settings, Path keys, long revision, Path output)
            throws Exception {
        String minimum = settings.required("minimumEngine").asText();
        PrivateKey code = key(keys, "code"), list = key(keys, "list");
        var items = new ArrayList<Item>();
        var problems = new ArrayList<String>();
        var expected = new TreeMap<String, JsonNode>();
        settings.required("mods").properties().forEach(mod -> expected.put(mod.getKey(), mod.getValue()));
        List<Path> jars;
        try (var files = Files.list(packages)) {
            jars = files.filter(file -> file.toString().endsWith(".jar")).sorted().toList();
        }
        for (Path jar : jars) {
            try {
                Item item = item(jar, covers, expected, minimum, code);
                if (expected.remove(item.release().id()) == null) throw new IOException("More than one package");
                items.add(item);
            } catch (IOException | IllegalArgumentException refused) {
                problems.add(jar.getFileName() + ": " + refused.getMessage());
            }
        }
        expected.keySet().forEach(id -> problems.add(id + ": no package was built"));
        var builtIn = builtIn(settings);
        for (Item item : items) {
            problems.addAll(unmet(item, items, builtIn));
            // Withdrawing a creator's package must never take a required OpenGGF mod with it.
            JsonNode mods = settings.path("mods");
            if (!mods.path(item.release().id()).has("credit"))
                for (String id : item.details().requires().keySet())
                    if (mods.path(id).has("credit")) problems.add(item.release().id() + ": depends on creator mod " + id);
        }
        if (!problems.isEmpty()) throw new IOException("Not published:\n  " + String.join("\n  ", problems));
        items.sort(Comparator.comparing(item -> item.release().id()));

        Path feed = output.resolve("feed");
        Files.createDirectories(feed.resolve("packages"));
        Files.createDirectories(feed.resolve("previews"));
        for (Item item : items) {
            Files.write(feed.resolve("previews").resolve(item.details().cover().fileName()), item.cover());
        }
        for (Path jar : jars) Files.copy(jar, feed.resolve("packages").resolve(CatalogueFiles.sha256(Files.readAllBytes(jar)) + ".jar"));
        byte[] index = new ModCatalogue(ModCatalogue.OFFICIAL_FORMAT, revision,
                Instant.now().plus(DAYS, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS).toString(),
                items.stream().map(Item::release).toList(), List.of(), List.of(),
                items.stream().map(Item::details).toList()).encode();
        Files.write(feed.resolve(CatalogueVerifier.INDEX), index);
        Files.write(feed.resolve(CatalogueVerifier.SIGNATURE), sign(list, index));
        Path downloads = Files.createDirectory(output.resolve("downloads"));
        for (Item item : items) download(feed, item, downloads);
        zip(feed, items, downloads.resolve(ALL_MODS));
        rehearse(feed, downloads, items, builtIn, publicKey(keys, "list"), publicKey(keys, "code"), output);
        report(feed, items, "Signed with test keys. Nothing here is live.", output.resolve("review.md"));
        System.out.println(items.size() + " mods checked, signed with test keys and installed from the feed and from files");
    }

    private static Item item(Path jar, Path covers, Map<String, JsonNode> expected, String minimum, PrivateKey code)
            throws IOException, GeneralSecurityException {
        try (var assets = ModAssetRoot.jar(jar.toAbsolutePath().getParent(), jar.toAbsolutePath(),
                CataloguePack.LIMITS, Files.size(jar))) {
            // The kind and the platforms come from the settings, which are keyed by the ID inside the package.
            Release unlisted = CataloguePack.inspectOfficial(assets, Kind.GAME);
            JsonNode listed = expected.get(unlisted.id());
            if (listed == null) throw new IOException("Not listed in mods.json");
            if (CatalogueClient.GAME_ONLY.contains(unlisted.id()))
                throw new IOException("Only ever comes with the game, because it decides online results");
            if (listed.has("credit") && !jar.getFileName().toString().equals(unlisted.id() + ".jar"))
                throw new IOException("Creator package ID differs from the approved ID");
            minimum = listed.path("minimumEngine").asText(minimum);
            Release release = CataloguePack.inspectOfficial(assets, Kind.valueOf(listed.required("kind").asText()));
            var unavailable = new HashMap<String, String>();
            listed.path("unavailable").properties().forEach(reason -> unavailable.put(reason.getKey(), reason.getValue().asText()));
            var entries = Set.copyOf(assets.validatedEntryNames());
            if (entries.contains(ModClassLoaderFactory.ANDROID_CODE) == unavailable.containsKey("android"))
                throw new IOException("Expected Android code, or a reason why the mod does not run there");

            var manifest = manifest(assets);
            // Anything outside the published Mod API, down to single methods, would tie the mod to one engine build.
            var checked = new ModValidator(ModValidator.ValidationMode.SUPPORTED_ONLY)
                    .validate(assets.immutableContentPath(), manifest.entrypoint());
            if (!checked.eligible()) throw new IOException("Uses code outside the Mod API: "
                    + checked.findings().stream().map(Object::toString).distinct().limit(5).toList());

            byte[] cover = Files.readAllBytes(covers.resolve(release.id() + ".png"));
            var picture = new Screenshot(CatalogueFiles.sha256(cover), cover.length, ModShelf.COVER_WIDTH, ModShelf.COVER_HEIGHT);
            checkCreator(release, picture, listed);
            requireOpaque(cover);
            CatalogueFiles.image(cover, picture);
            // Written for one version, so last version's news can never go out with this one.
            JsonNode news = listed.path("whatsNew");
            if (!news.isMissingNode() && !news.path(release.version()).isTextual())
                throw new IOException("Say what is new in " + release.version());
            String whatsNew = listed.has("credit") ? credit(listed) : news.path(release.version()).asText("");
            var requires = CataloguePack.requires(manifest);
            var details = new Official(release.id(), minimum, unavailable, requires, whatsNew, picture,
                    Base64.getEncoder().encodeToString(sign(code,
                            Official.statement(release, minimum, unavailable, requires, whatsNew))));
            return new Item(release, details, cover);
        }
    }

    private static ModManifest manifest(ModAssetRoot assets) throws IOException {
        try {
            return new com.openggf.mods.ModManifestParser(CataloguePack.LIMITS).parse(assets.readBounded(
                    com.openggf.mods.DefaultModRepositoryScanner.MANIFEST_PATH, CataloguePack.LIMITS.maxMetadataBytes()));
        } catch (ModManifestException invalid) {
            throw new IOException(invalid.getMessage(), invalid);
        }
    }

    /** Format 3 signs this field. The release check also compares it to the permanent owner. */
    private static String credit(JsonNode listed) { return "Player-made by " + listed.get("credit").asText(); }

    private static void checkCreator(Release release, Screenshot cover, JsonNode listed) throws IOException {
        if (!listed.has("credit")) return;
        if (!release.version().equals(listed.required("version").asText()))
            throw new IOException(release.id() + ": version differs from creators.json");
        // Released clients compare the full listing to the manifest, including every author.
        if (release.authors().stream().anyMatch(author -> author.toLowerCase(java.util.Locale.ROOT).contains("openggf")))
            throw new IOException(release.id() + ": creator mods cannot name OpenGGF as an author");
        if (!release.authors().contains(listed.get("credit").asText()))
            throw new IOException(release.id() + ": creator credit missing from manifest authors");
        if (!cover.sha256().equals(listed.required("coverSha256").asText()))
            throw new IOException(release.id() + ": cover differs from creators.json");
    }

    /** A mod whose required mods are not in the same list, or do not run on a platform it runs on, could never be used. */
    private static List<String> unmet(Item item, List<Item> items, Set<String> builtIn) {
        var unmet = new ArrayList<String>();
        item.details().requires().forEach((id, version) -> {
            var offer = items.stream().filter(other -> other.release().id().equals(id)).findFirst().orElse(null);
            if (offer == null ? !builtIn.contains(id) : SemanticVersion.parse(offer.release().version())
                    .compareTo(SemanticVersion.parse(version)) < 0)
                unmet.add(item.release().id() + ": needs " + id + " " + version + ", which this list does not offer");
            else if (offer != null && !item.details().unavailable().keySet().containsAll(offer.details().unavailable().keySet()))
                unmet.add(item.release().id() + ": needs " + id + ", which runs on fewer platforms");
        });
        return unmet;
    }

    /** Eight-bit RGB without interlacing, which every platform's decoder handles alike. */
    private static void requireOpaque(byte[] png) throws IOException {
        if (png.length < 29 || !Arrays.equals(png, 0, 8, PNG, 0, 8)
                || ByteBuffer.wrap(png, 24, 5).getInt() != 0x08020000 || png[28] != 0)
            throw new IOException("Expected an opaque, non-interlaced RGB cover");
    }

    private static void download(Path feed, Item item, Path target) throws IOException {
        Path file = target.resolve(item.release().id() + "-" + item.release().version() + ".zip");
        zip(feed, List.of(item), file);
    }

    /** What Import reads. tools/modding/marketplace/offline.py makes the same file from the live marketplace. */
    private static void zip(Path feed, List<Item> items, Path file) throws IOException {
        var names = new java.util.LinkedHashSet<>(List.of(CatalogueVerifier.INDEX, CatalogueVerifier.SIGNATURE));
        for (Item item : items) {
            names.add("previews/" + item.details().cover().fileName());
            names.add("packages/" + item.release().fileName());
        }
        try (var zip = new ZipOutputStream(Files.newOutputStream(file, StandardOpenOption.CREATE_NEW))) {
            for (String name : names) {
                var entry = new ZipEntry(name);
                entry.setTimeLocal(java.time.LocalDateTime.of(1980, 1, 1, 0, 0));
                zip.putNextEntry(entry);
                Files.copy(feed.resolve(name), zip);
                zip.closeEntry();
            }
        }
        if (Files.size(file) > ModCatalogue.MAX_DOWNLOAD_BYTES)
            throw new IOException(file.getFileName() + " is larger than the " + (ModCatalogue.MAX_DOWNLOAD_BYTES >> 20)
                    + " MiB which Import accepts");
    }

    /** Installs everything as a player would, from the feed, from each file, and from the one file with all of them. */
    private static void rehearse(Path feed, Path downloads, List<Item> items, Set<String> builtIn, String listKeys,
                                 String codeKeys, Path output) throws Exception {
        var settings = new Properties();
        settings.putAll(Map.of("directory", feed.toString(), "listKeys", listKeys, "codeKeys", codeKeys));
        // Java and the native build both take these as they stand, if they were built with -Dopenggf.marketTest=true.
        Files.write(output.resolve("test-feed.args"), settings.entrySet().stream()
                .map(setting -> "-Dopenggf.marketplace." + setting.getKey() + "=" + setting.getValue()).sorted().toList());
        Path scratch = Files.createTempDirectory(output, ".rehearsal-");
        try {
            ModShelf online = shelf(scratch.resolve("online"), builtIn, settings), offline = shelf(scratch.resolve("files"), builtIn, settings),
                    together = shelf(scratch.resolve("one-file"), builtIn, settings);
            var offered = online.refresh(new Transfer());
            for (Item item : items) {
                String id = item.release().id();
                if (item.details().unavailable().containsKey("java")) continue;
                online.install(entry(offered, id), new Transfer());
                offline.importFile(downloads.resolve(id + "-" + item.release().version() + ".zip"), new Transfer());
            }
            if (!together.importFile(downloads.resolve(ALL_MODS), new Transfer()).failed().isEmpty())
                throw new IOException("Did not install everything from " + ALL_MODS);
            for (var shelf : List.of(online, offline, together)) {
                var now = shelf.current();
                for (Item item : items)
                    if (!item.details().unavailable().containsKey("java")
                            && entry(now, item.release().id()).state() != State.INSTALLED)
                        throw new IOException("Did not install: " + entry(now, item.release().id()));
            }
        } finally {
            delete(scratch);
        }
    }

    private static ModShelf shelf(Path mods, Set<String> builtIn, Properties settings) throws IOException {
        Files.createDirectories(mods);
        var official = CatalogueClient.rehearsal(mods, builtIn, settings);
        if (official == null) throw new IOException("The marketplace refused the test feed");
        return new CatalogueShelf(official, null, mods, game -> true);
    }

    private static ModShelf.Entry entry(ModShelf.Snapshot snapshot, String id) throws IOException {
        return snapshot.entries().stream().filter(entry -> entry.id().equals(id)).findFirst()
                .orElseThrow(() -> new IOException("Not on the shelf: " + id));
    }

    private static String cell(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace("|", "&#124;")
                .replace("\n", " ").replace("\r", " ").replace("[", "&#91;");
    }

    private static void report(Path feed, List<Item> items, String signed, Path file) throws IOException {
        var text = new StringBuilder("# Marketplace feed for review\n\n" + signed + "\n\n"
                + "| Mod | Version | Kind | Game | Manifest authors | Credit / What's new | Size | Requires | conflictsWith | Not available on |"
                + "\n|---|---|---|---|---|---|---:|---|---|---|\n");
        long total = 0;
        for (Item item : items) {
            Release mod = item.release();
            total += mod.size();
            // conflictsWith is only in the manifest. Read it after the signed feed has passed rehearsal.
            Path jar = feed.resolve("packages").resolve(mod.fileName());
            ModManifest manifest;
            try (var assets = ModAssetRoot.jar(jar.getParent(), jar, CataloguePack.LIMITS, mod.size())) {
                manifest = manifest(assets);
            }
            var reasons = new ArrayList<String>();
            item.details().unavailable().forEach((platform, reason) -> reasons.add(platform + ": " + cell(reason)));
            text.append("| ").append(cell(mod.name())).append(" | ").append(mod.version()).append(" | ")
                    .append(mod.kind().name().toLowerCase(java.util.Locale.ROOT)).append(" | ").append(mod.baseGame())
                    .append(" | ").append(cell(String.join(", ", manifest.authors())))
                    .append(" | ").append(cell(item.details().whatsNew()))
                    .append(" | ").append(size(mod.size())).append(" | ").append(String.join("<br>", item.details().requires()
                            .entrySet().stream().map(need -> need.getKey() + " " + need.getValue()).toList()))
                    .append(" | ").append(String.join(", ", manifest.composition().conflictsWith()))
                    .append(" | ").append(String.join("<br>", reasons)).append(" |\n");
        }
        text.append("\n**").append(items.size()).append(" mods, ").append(size(total)).append(".** Lowest engine build: ")
                .append(items.stream().map(item -> SemanticVersion.parse(item.details().minimumEngine()))
                        .max(Comparator.naturalOrder()).map(Object::toString).orElse("none"))
                .append(". Every mod uses only the published Mod API, has a valid cover, and installed from both the feed and its file.\n");
        Files.write(file, text.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String size(long bytes) { return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1_000_000.0); }

    private static PrivateKey key(Path folder, String name) throws IOException, GeneralSecurityException {
        Path file = folder.resolve("test-" + name + ".pkcs8");
        if (Files.notExists(file)) {
            Files.createDirectories(folder);
            var pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            if (Files.getFileStore(folder).supportsFileAttributeView("posix"))
                Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.write(file, pair.getPrivate().getEncoded());
            Files.writeString(folder.resolve("test-" + name + ".pub"),
                    Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()));
        }
        return KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(file)));
    }

    private static String publicKey(Path folder, String name) throws IOException {
        return Files.readString(folder.resolve("test-" + name + ".pub"));
    }

    private static byte[] sign(PrivateKey key, byte[] bytes) throws GeneralSecurityException {
        var signer = Signature.getInstance("Ed25519");
        signer.initSign(key);
        signer.update(bytes);
        return signer.sign();
    }
}
