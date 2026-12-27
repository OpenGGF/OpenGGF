package com.openggf.i18n;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Offline authoring validation, release catalog packing, and packaged distribution checks. */
public final class CatalogTool {
    private CatalogTool() { }

    /**
     * Checks each catalog root given, or the bundled host catalog when there is none. The release
     * build uses {@code --pack} and {@code --check-packaged}.
     */
    public static void main(String[] args) throws Exception {
        if (args.length == 3 && "--pack".equals(args[0])) {
            Path inputDir = Path.of(args[1]);
            Path outputFile = Path.of(args[2]);
            PackSummary summary = pack(inputDir, outputFile);
            System.out.println("Packed " + summary.sourceMessages() + " source messages and "
                    + summary.languages() + " locale catalogs into " + outputFile
                    + " (" + summary.bytes() + " bytes).");
            return;
        }
        if (args.length == 1 && "--check-packaged".equals(args[0])) {
            checkPackaged();
            return;
        }
        for (String root : args)
            if (root.startsWith("-")) throw new IllegalArgumentException(
                    "Usage: CatalogTool [<i18n-directory>... | --pack <i18n-input-directory> <output-file> | --check-packaged]");
        if (args.length == 0) {
            CatalogRepository bundled = CatalogRepository.bundled();
            bundled.validateAll();
            report(bundled);
        }
        List<String> problems = new ArrayList<>();
        for (String root : args) {
            if (args.length > 1) System.out.println("== " + root);
            report(CatalogRepository.directory(Path.of(root)));
            problems.addAll(PluralNumbers.hidden(Path.of(root)));
        }
        if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("\n", problems));
    }

    private static void report(CatalogRepository catalogs) {
        System.out.println("Validated " + catalogs.ids().size() + " source messages and "
                + catalogs.languages().size() + " locale catalogs using the runtime ICU parser.");
        for (UiLanguage language : catalogs.languages())
            System.out.println(language.tag() + ": " + language.translated() + "/" + language.total()
                    + " current entries, " + language.stale() + " stale; " + language.quality());
    }

    /**
     * Verifies a packaged distribution's compact host catalog and embedded ICU data without a ROM.
     * Invoked by the universal JAR packaging check and {@code NativeEngine --audit}.
     */
    public static void checkPackaged() {
        checkPackaged(CatalogTool.class.getClassLoader());
    }

    static void checkPackaged(ClassLoader loader) {
        CatalogRepository catalogs = CatalogRepository.bundled(loader, true);
        Set<String> tags = new HashSet<>();
        for (UiLanguage language : catalogs.languages()) {
            tags.add(language.tag());
            if (!"en".equals(language.tag())) {
                CatalogRepository.Pack pack = catalogs.loadPackForAudit(language.tag());
                if (pack == null || !pack.name().equals(language.name()) || !pack.quality().equals(language.quality())
                        || pack.translated() != language.translated() || pack.stale() != language.stale()
                        || catalogs.ids().size() != language.total()) {
                    throw new IllegalStateException("Packaged language index disagrees with catalog for " + language.tag());
                }
            }
            LocaleView view = catalogs.view(language.tag(), 0);
            for (String id : catalogs.ids()) {
                Map<String, Object> arguments = new HashMap<>();
                catalogs.contract(id).forEach((name, kind) ->
                        arguments.put(name, kind == CatalogPattern.Kind.NUMBER ? 2 : "Sonic"));
                String formatted = view.text(id, arguments);
                if (formatted == null) {
                    throw new IllegalStateException("Null formatted message for " + language.tag() + ": " + id);
                }
            }
        }
        if (!tags.contains("en") || tags.size() < 2) {
            throw new IllegalStateException("Unexpected packaged language set: " + tags);
        }
        if (tags.contains("zh-Hans") && !tags.contains("zh-CN") && !"zh-Hans".equals(catalogs.view("zh-CN", 0).locale().toLanguageTag())) {
            throw new IllegalStateException("Expected zh-CN to negotiate to zh-Hans");
        }
        if (tags.contains("zh-Hant") && !tags.contains("zh-TW") && !"zh-Hant".equals(catalogs.view("zh-TW", 0).locale().toLanguageTag())) {
            throw new IllegalStateException("Expected zh-TW to negotiate to zh-Hant");
        }
        checkEmbeddedModIcuFormatting();
        System.out.println("Verified packaged compact catalog (" + catalogs.ids().size()
                + " source messages, " + catalogs.languages().size()
                + " languages) and embedded ICU formatting.");
    }

    private static void checkEmbeddedModIcuFormatting() {
        // Both data sets are needed by supported mod number skeletons, even if
        // the currently translated menus don't exercise them.
        var loaded = ScopedCatalog.load(Map.of("source/mod.arb", """
                {"@@locale":"en",
                 "length":"{n, number, ::measure-unit/length-meter unit-width-full-name}",
                 "price":"{n, number, ::currency/EUR unit-width-full-name}",
                 "yen":"{n, number, ::currency/JPY unit-width-full-name}",
                 "place":"{n, selectordinal, one {#st} two {#nd} few {#rd} other {#th}}"}
                """));
        if (!loaded.problems().isEmpty()) throw new IllegalStateException("Mod catalog: " + loaded.problems());
        LocaleView mod = loaded.catalog().view(Locale.ENGLISH, 0);
        if (!"10 meters".equals(mod.text("length", Map.of("n", 10)))
                || !"10.00 euros".equals(mod.text("price", Map.of("n", 10)))
                // ICU silently defaults to two decimal places if it cannot load currency metadata.
                || !"10 Japanese yen".equals(mod.text("yen", Map.of("n", 10)))
                || !"3rd".equals(mod.text("place", Map.of("n", 3))))
            throw new IllegalStateException("Missing ICU unit, currency or ordinal data for mods");
    }

    private record PackSummary(int sourceMessages, int languages, int bytes) { }

    private static PackSummary pack(Path inputDir, Path outputFile) throws IOException {
        if (!Files.isDirectory(inputDir)) {
            throw new IllegalArgumentException("Catalog input directory does not exist: " + inputDir);
        }
        Map<String, String> documents = CatalogRepository.readDirectoryDocuments(inputDir);
        Map<String, JsonNode> parsed = CatalogRepository.parseDocuments(documents, null);
        CatalogRepository validated = CatalogRepository.fromParsedDocuments(parsed, null);
        byte[] compact = CompactCatalog.encode(parsed);
        if (!parsed.equals(CompactCatalog.decode(new String(compact, StandardCharsets.UTF_8))))
            throw new IllegalStateException("Packing changed the original ARB documents");
        Path parent = outputFile.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(outputFile, compact);
        Path indexFile = outputFile.toAbsolutePath().resolveSibling(CatalogRepository.COMPACT_INDEX);
        Files.write(indexFile, CompactCatalog.encodeLanguageIndex(validated.languages()));
        return new PackSummary(validated.ids().size(), validated.languages().size(), compact.length);
    }
}
