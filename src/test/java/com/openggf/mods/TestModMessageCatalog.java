package com.openggf.mods;

import com.openggf.i18n.UiMessages;
import com.openggf.io.ModInputLimits;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** A mod's own catalog: the host's ARB/ICU rules, the player's language, and English fallback. */
class TestModMessageCatalog {
    private static final String SOURCE = """
            {"@@locale": "en",
             "mod.name": "Ring Lab",
             "greeting": "Hello, {name}!",
             "rings": "{count, plural, one {# ring} other {# rings}}",
             "only.english": "Only in English"}
            """;

    @AfterEach
    void restoreEnglish() {
        UiMessages.selectLanguage("en");
    }

    @Test
    void textFollowsThePlayersLanguageThroughParentsThenEnglishWithoutRestart() {
        ModMessageCatalog catalog = catalog(Map.of(
                "source/mod.arb", SOURCE,
                "locales/de.arb", locale("de", "en", Map.of("mod.name", "Ringlabor",
                        "greeting", "Hallo, {name}!", "rings", "{count, plural, one {# Ring} other {# Ringe}}")),
                "locales/es.arb", locale("es", "en", Map.of("greeting", "¡Hola, {name}!")),
                "locales/es-419.arb", locale("es-419", "es", Map.of("mod.name", "Laboratorio de anillos"))));
        assertTrue(catalog.findings().isEmpty(), catalog.findings()::toString);
        assertEquals("Hello, Tails!", catalog.text("greeting", Map.of("name", "Tails")));
        assertEquals("1 ring", catalog.text("rings", Map.of("count", 1)));
        assertEquals("en", catalog.languageTag());

        UiMessages.selectLanguage("de");
        assertEquals("de", catalog.languageTag(), "a layout cached under the tag notices the change");
        assertEquals("Hallo, Tails!", catalog.text("greeting", Map.of("name", "Tails")));
        assertEquals("3 Ringe", catalog.text("rings", Map.of("count", 3)));
        assertEquals("Only in English", catalog.text("only.english"));
        assertEquals("Ringlabor", catalog.textOr(ModMessageCatalog.MOD_NAME, "Ring Lab"));

        UiMessages.selectLanguage("es-419");
        assertEquals("Laboratorio de anillos", catalog.textOr(ModMessageCatalog.MOD_NAME, "Ring Lab"));
        assertEquals("¡Hola, Tails!", catalog.text("greeting", Map.of("name", "Tails")), "es-419 falls back to es");

        UiMessages.selectLanguage("ja");
        assertEquals("Hello, Tails!", catalog.text("greeting", Map.of("name", "Tails")), "no ja catalog: English");
        assertEquals("ja", catalog.languageTag(), "the player's language, even when the mod lacks it");
    }

    @Test
    void missingIdsAndMissingCatalogsReturnTheIdButWrongArgumentsAreACreatorError() {
        ModMessageCatalog catalog = catalog(Map.of("source/mod.arb", SOURCE));
        assertEquals("no.such.message", catalog.text("no.such.message"));
        assertEquals("no.such.message", catalog.text("no.such.message", Map.of("x", 1)));
        assertThrows(IllegalArgumentException.class, () -> catalog.text("greeting", Map.of("who", "Tails")));
        assertThrows(IllegalArgumentException.class, () -> catalog.text("rings", Map.of("count", "three")));

        ModMessageCatalog none = ModMessageCatalog.none("ring-lab");
        assertFalse(none.present());
        assertEquals("greeting", none.text("greeting"));
        assertEquals("Manifest name", none.textOr(ModMessageCatalog.MOD_NAME, "Manifest name"));
    }

    @Test
    void aBrokenLocaleIsReportedAndOnlyThatLanguageFallsBack() {
        ModMessageCatalog catalog = catalog(Map.of(
                "source/mod.arb", SOURCE,
                "locales/de.arb", locale("de", "en", Map.of("greeting", "Hallo, {wer}!")),
                "locales/fr.arb", "{ not json",
                "locales/it.arb", locale("it", "en", Map.of("greeting", "Ciao, {name}!"))));
        assertEquals(List.of("MOD_CATALOG_LOCALE_INVALID", "MOD_CATALOG_LOCALE_INVALID"),
                catalog.findings().stream().map(ModFinding::code).toList(), catalog.findings()::toString);
        assertTrue(catalog.findings().stream().allMatch(f -> f.severity() == ModFindingSeverity.WARNING));
        assertEquals(List.of("it"), catalog.locales());
        UiMessages.selectLanguage("de");
        assertEquals("Hello, Tails!", catalog.text("greeting", Map.of("name", "Tails")));
        UiMessages.selectLanguage("it");
        assertEquals("Ciao, Tails!", catalog.text("greeting", Map.of("name", "Tails")));
    }

    @Test
    void aBrokenSourceKeepsTheManifestTextAndNeverThrows() {
        ModMessageCatalog catalog = catalog(Map.of(
                "source/mod.arb", "{\"@@locale\": \"en\", \"bad\": \"{unclosed\"}",
                "locales/de.arb", locale("de", "en", Map.of())));
        assertEquals(List.of("MOD_CATALOG_INVALID"), catalog.findings().stream().map(ModFinding::code).toList());
        assertFalse(catalog.present());
        assertEquals("bad", catalog.text("bad"));
        assertEquals("Manifest", catalog.textOr(ModMessageCatalog.MOD_DESCRIPTION, "Manifest"));
    }

    @Test
    void reservedHostIdsMustTakeNoArgumentsAndUnknownModIdsAreFlagged() {
        ModMessageCatalog catalog = catalog(Map.of("source/mod.arb", """
                {"@@locale": "en", "mod.name": "Lab {version}", "mod.nickname": "Lab",
                 "mutator.gravity.title": "Gravity"}
                """));
        assertEquals(List.of("MOD_CATALOG_RESERVED_ID", "MOD_CATALOG_RESERVED_ID"),
                catalog.findings().stream().map(ModFinding::code).toList(), catalog.findings()::toString);
        assertEquals("Manifest", catalog.textOr(ModMessageCatalog.MOD_NAME, "Manifest"));
        assertEquals("Gravity", catalog.textOr(ModMessageCatalog.mutatorId("gravity", "title"), "x"));
    }

    @Test
    void catalogsAreBoundedByTheModInputLimits() {
        ModInputLimits limits = ModInputLimits.loweringBuilder().maxCollectionEntries(2).build();
        ModMessageCatalog catalog = ModMessageCatalog.fromDocuments("ring-lab", Map.of("source/mod.arb", SOURCE), limits);
        assertEquals(List.of("MOD_CATALOG_INVALID"), catalog.findings().stream().map(ModFinding::code).toList());
        assertFalse(catalog.present());
    }

    /** Hosted CI runs this without ROMs: every first-party mod catalog passes the runtime ICU parser. */
    @Test
    void everyFirstPartyModCatalogLoadsWithoutFindings() throws Exception {
        // Every examples/* project plus each project pom.xml bundles, as catalogs.py finds them.
        java.util.Set<java.nio.file.Path> projects = new java.util.TreeSet<>();
        try (var examples = java.nio.file.Files.list(java.nio.file.Path.of("examples"))) {
            examples.forEach(projects::add);
        }
        var bundled = java.util.regex.Pattern.compile("<openggf\\.bundled\\.mods>(.*?)</openggf\\.bundled\\.mods>",
                java.util.regex.Pattern.DOTALL).matcher(java.nio.file.Files.readString(java.nio.file.Path.of("pom.xml")));
        while (bundled.find()) {
            for (String name : bundled.group(1).split(",")) if (!name.isBlank()) projects.add(java.nio.file.Path.of(name.strip()));
        }
        assertTrue(projects.contains(java.nio.file.Path.of("racing/time-attack")), "pom.xml bundles Time Attack");
        java.util.List<java.nio.file.Path> roots = projects.stream().map(project -> project.resolve("src/main/resources/i18n"))
                .filter(root -> java.nio.file.Files.isDirectory(root.resolve("source"))).toList();
        assertFalse(roots.isEmpty(), "hello-scene is the reference conversion");
        for (var root : roots) {
            Map<String, String> documents = new java.util.TreeMap<>();
            try (var files = java.nio.file.Files.walk(root)) {
                for (var file : files.filter(f -> f.toString().endsWith(".arb")).toList())
                    documents.put(root.relativize(file).toString().replace('\\', '/'), java.nio.file.Files.readString(file));
            }
            ModMessageCatalog loaded = ModMessageCatalog.fromDocuments("example", documents, ModInputLimits.production());
            assertTrue(loaded.present(), root::toString);
            assertTrue(loaded.findings().isEmpty(), () -> root + ": " + loaded.findings());
        }
    }

    private static ModMessageCatalog catalog(Map<String, String> documents) {
        return ModMessageCatalog.fromDocuments("ring-lab", documents, ModInputLimits.production());
    }

    /** A locale document stamped against SOURCE, as {@code catalogs.py stamp} writes it. */
    private static String locale(String tag, String parent, Map<String, String> messages) {
        Map<String, String> english = Map.of("mod.name", "Ring Lab", "greeting", "Hello, {name}!",
                "rings", "{count, plural, one {# ring} other {# rings}}", "only.english", "Only in English");
        StringBuilder json = new StringBuilder("{\"@@locale\": \"" + tag + "\", \"@@name\": \"" + tag
                + "\", \"@@quality\": \"machine\", \"@@parents\": [\"" + parent + "\"]");
        Map<String, String> ordered = new LinkedHashMap<>(messages);
        ordered.forEach((id, pattern) -> json.append(", \"").append(id).append("\": \"").append(pattern)
                .append("\", \"@").append(id).append("\": {\"x-openggf\": {\"sourceHash\": \"")
                .append(fingerprint(english.get(id))).append("\", \"origin\": \"claude-opus-5-5\", \"reviewed\": false}}"));
        return json.append('}').toString();
    }

    private static String fingerprint(String pattern) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((pattern + "\n\n").getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
