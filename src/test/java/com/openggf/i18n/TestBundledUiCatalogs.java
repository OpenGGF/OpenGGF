package com.openggf.i18n;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import static org.junit.jupiter.api.Assertions.*;

class TestBundledUiCatalogs {
    @Test
    void mixedDirectionArgumentsAndPunctuationKeepTheirGlyphsAndBaseDirection() {
        var text = com.openggf.graphics.text.HostText.shared();
        var language = com.openggf.graphics.text.TextLanguage.of("ar");
        var line = text.shape("\u2068Sonic\u2069 فتح (إعدادات) / + ← →", com.openggf.graphics.text.TextFace.COMPACT, language);
        assertTrue(line.complete(), () -> line.missing().toString());
        assertTrue(line.rightToLeft(), "An isolated Latin argument must not choose the paragraph direction");
        assertTrue(text.shape("123", com.openggf.graphics.text.TextFace.COMPACT, language).rightToLeft(),
                "Neutral labels use the interface direction");
        assertEquals(0, text.shape("", com.openggf.graphics.text.TextFace.COMPACT, language).width(),
                "An empty RTL paragraph has no bidi runs to reorder");
    }
    @Test
    void bundledIndexLoadsTheCombinedInitialLanguageSetWithoutJavaRegistration() {
        var repository = CatalogRepository.bundled();
        assertEquals(0, repository.loadedPackCount(), "Boot must not eagerly load non-English locales");
        Set<String> required = Set.of("en", "zh-Hans", "zh-Hant", "hi", "es", "es-419", "ar", "fr", "bn",
                "pt-BR", "pt-PT", "id", "ur", "ja", "it", "de", "ru", "pl", "ko", "th");
        var actual = repository.languages().stream().map(UiLanguage::tag).collect(Collectors.toSet());
        assertEquals(0, repository.loadedPackCount(), "languages() must not retain locale packs");
        assertTrue(actual.containsAll(required), () -> "Missing initial languages: " + required.stream().filter(t -> !actual.contains(t)).toList());
        for (UiLanguage language : repository.languages()) {
            var view = repository.view(language.tag(), 0);
            assertFalse(view.text("language.picker.title").isBlank());
            assertFalse(view.text("settings.unsaved_count", Map.of("count", 2)).isBlank());
            assertTrue(repository.loadedPackCount() <= 2,
                    () -> "Expected only active locale and parent(s) in RAM, got " + repository.loadedPackCount());
        }
    }

    @Test
    void unindexedHostLoadsOnlyTheRequestedChainAndKeepsTranslationChecks(@TempDir Path temp) throws Exception {
        Path root = Files.createDirectories(temp.resolve("host #1/i18n"));
        Files.createFile(root.resolve(CatalogRepository.HOST_MARKER));
        Path source = Files.createDirectories(root.resolve("source"));
        Path locales = Files.createDirectories(root.resolve("locales"));
        Files.writeString(source.resolve("100% #1.arb"), """
                {"@@locale":"en","save":"Save"}
                """);
        String stamp = CatalogRepository.directory(root).sourceHash("save");
        Files.writeString(locales.resolve("es.arb"), """
                {"@@locale":"es","save":"Guardar","@save":{"x-openggf":{"sourceHash":"%s"}}}
                """.formatted(stamp));
        Files.writeString(locales.resolve("es-419.arb"), """
                {"@@locale":"es-419","@@parents":["es"],"save":"Unstamped"}
                """);
        Files.writeString(locales.resolve("fr.arb"), """
                {"@@locale":"fr","save":"Obsolete","@save":{"x-openggf":{"sourceHash":"old"}}}
                """);

        try (var loader = new URLClassLoader(new URL[]{root.getParent().toUri().toURL()}, null)) {
            var repo = CatalogRepository.bundled(loader);
            assertEquals("Save", repo.view("en", 0).text("save"));
            assertEquals(0, repo.loadedPackCount());
            assertEquals(CatalogRepository.directory(root).languages(), repo.languages());
            assertEquals(0, repo.loadedPackCount());
            assertEquals("Guardar", repo.view("es-419", 0).text("save"));
            assertEquals(2, repo.loadedPackCount());
            assertEquals("Save", repo.view("fr", 0).text("save"));
            assertEquals(1, repo.loadedPackCount());
        }
    }

    @Test
    void unindexedHostDefersBrokenLocaleDocumentsButDirectoryAuditsStayEager(@TempDir Path temp) throws Exception {
        Path root = Files.createDirectories(temp.resolve("i18n"));
        Files.createFile(root.resolve(CatalogRepository.HOST_MARKER));
        Path source = Files.createDirectories(root.resolve("source")).resolve("core.arb");
        Files.writeString(source, """
                {"@@locale":"en","save":"Save"}
                """);
        Path locale = Files.createDirectories(root.resolve("locales")).resolve("de.arb");
        Files.writeString(locale, "{");
        try (var loader = new URLClassLoader(new URL[]{temp.toUri().toURL()}, null)) {
            var repo = CatalogRepository.bundled(loader);
            assertEquals("Save", repo.view("en", 0).text("save"));
            assertThrows(IllegalArgumentException.class, repo::languages);
            assertThrows(IllegalArgumentException.class, () -> repo.view("de", 0));
            assertThrows(IllegalArgumentException.class, repo::validateAll);
            assertThrows(IllegalArgumentException.class, () -> CatalogRepository.directory(root));

            // A decoder that stops at the JSON object's closing brace would miss this.
            Files.writeString(locale, "{\"@@locale\":\"de\"}" + " ".repeat(65536));
            Files.write(locale, new byte[]{(byte) 0xff}, java.nio.file.StandardOpenOption.APPEND);
            assertThrows(UncheckedIOException.class, () -> repo.view("de", 0));
            assertThrows(UncheckedIOException.class, repo::languages);
            Files.write(source, new byte[]{(byte) 0xff});
            assertThrows(UncheckedIOException.class, () -> CatalogRepository.bundled(loader));
        }
    }

    /**
     * A mod's own i18n/ tree ahead of the engine on a creator test, IDE or split
     * classes/resources classpath must not shadow the host catalog, and no layout here
     * relies on a .class resource (DEX and native-image hosts have none).
     */
    @Test
    void modCatalogEarlierOnTheClasspathDoesNotShadowTheHostCatalog(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp)
            throws Exception {
        java.nio.file.Path mod = temp.resolve("mod");
        java.nio.file.Path locale = java.nio.file.Files.createDirectories(mod.resolve("i18n/locales")).resolve("ar.arb");
        java.nio.file.Files.writeString(locale, "{\"@@locale\": \"ar\", \"mod.name\": \"x\"}");
        java.nio.file.Files.createDirectories(mod.resolve("i18n/source"));
        java.nio.file.Files.writeString(mod.resolve("i18n/source/mod.arb"), "{\"@@locale\": \"en\", \"mod.name\": \"Mod\"}");
        java.nio.file.Files.writeString(mod.resolve("i18n/catalogs.list"), "source/mod.arb\nlocales/ar.arb\n");
        var host = CatalogRepository.bundled();
        String expected = host.view("ar", 0).text("language.picker.title");

        String marker = getClass().getClassLoader().getResource("i18n/" + CatalogRepository.HOST_MARKER).toString();
        java.nio.file.Path hostTree = java.nio.file.Path.of(java.net.URI.create(marker)).getParent();
        java.nio.file.Path hostIndexed = temp.resolve("host-indexed");
        try (var files = java.nio.file.Files.walk(hostTree)) {
            for (var file : files.filter(java.nio.file.Files::isRegularFile).toList()) {
                var target = hostIndexed.resolve("i18n").resolve(hostTree.relativize(file).toString());
                java.nio.file.Files.createDirectories(target.getParent());
                java.nio.file.Files.copy(file, target);
            }
        }
        // Packaged or Maven resource layout: the host i18n/ tree holds the marker and the generated index.
        assertHostCatalog(new java.net.URL[]{mod.toUri().toURL(), hostIndexed.toUri().toURL()}, locale, host, expected);

        // Split classes/resources output with no generated index, mod resources first.
        java.nio.file.Path classes = java.nio.file.Files.createDirectories(temp.resolve("classes/com/openggf")).getParent().getParent();
        java.nio.file.Path resources = temp.resolve("resources");
        try (var files = java.nio.file.Files.walk(hostTree)) {
            for (var file : files.filter(java.nio.file.Files::isRegularFile).toList()) {
                if (file.getFileName().toString().equals("catalogs.list")) continue;
                var target = resources.resolve("i18n").resolve(hostTree.relativize(file).toString());
                java.nio.file.Files.createDirectories(target.getParent());
                java.nio.file.Files.copy(file, target);
            }
        }
        assertHostCatalog(new java.net.URL[]{classes.toUri().toURL(), mod.toUri().toURL(), resources.toUri().toURL()},
                locale, host, expected);

        // Indexed mod JAR before an indexed host JAR, neither holding a .class resource.
        assertHostCatalog(new java.net.URL[]{jar(mod, temp.resolve("mod.jar")), jar(hostIndexed, temp.resolve("host.jar"))},
                null, host, expected);

        // Without the host's marker nothing is mistaken for the host catalog.
        try (var loader = new java.net.URLClassLoader(new java.net.URL[]{classes.toUri().toURL(), mod.toUri().toURL()}, null)) {
            assertThrows(java.io.UncheckedIOException.class, () -> CatalogRepository.bundled(loader));
        }
    }

    private static java.net.URL jar(java.nio.file.Path tree, java.nio.file.Path out) throws Exception {
        try (var zip = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(out));
             var files = java.nio.file.Files.walk(tree)) {
            for (var file : files.filter(java.nio.file.Files::isRegularFile).sorted().toList()) {
                zip.putNextEntry(new java.util.zip.ZipEntry(tree.relativize(file).toString().replace('\\', '/')));
                java.nio.file.Files.copy(file, zip);
                zip.closeEntry();
            }
        }
        return out.toUri().toURL();
    }

    private static void assertHostCatalog(java.net.URL[] path, java.nio.file.Path modLocale, CatalogRepository host,
                                          String expected) throws Exception {
        try (var loader = new java.net.URLClassLoader(path, null)) {
            assertTrue(loader.getResource("i18n/locales/ar.arb").toString().contains(
                    modLocale == null ? "mod.jar!" : modLocale.toUri().toURL().toString()), "the mod file comes first");
            assertNull(loader.getResource("com/openggf/i18n/CatalogRepository.class"), "no class resources");
            var repository = CatalogRepository.bundled(loader);
            assertFalse(repository.ids().contains("mod.name"));
            assertEquals(host.ids(), repository.ids());
            assertEquals(expected, repository.view("ar", 0).text("language.picker.title"));
        }
    }

    @Test
    void pluralBranchesThatServeSeveralNumbersPrintTheNumber() throws Exception {
        String hidden = "{count, plural, one {un anneau} other {# anneaux}}";
        assertEquals(java.util.List.of("\"one\" of count serves [0, 1] but prints no number"),
                PluralNumbers.hidden("fr", hidden));
        assertEquals(java.util.List.of(), PluralNumbers.hidden("de", hidden), "German one is only 1");
        for (String shown : java.util.List.of("{count, plural, one {# anneau} other {# anneaux}}",
                "{count, plural, =1 {un anneau} one {# anneau} other {# anneaux}}",
                "{count, plural, =0 {aucun anneau} one {un anneau} other {# anneaux}}",
                "{count, plural, one {l\u2019anneau} other {les anneaux}}"))
            assertEquals(java.util.List.of(), PluralNumbers.hidden("fr", shown), shown);
        assertEquals(1, PluralNumbers.hidden("fr",
                "{a, plural, one {vide {b, plural, one {#} other {#}}} other {#}}").size(),
                "A nested plural prints its own number, not the outer one");

        java.util.List<String> problems = new java.util.ArrayList<>();
        for (var module : TestUiCatalogUsageGuard.catalogModules())
            problems.addAll(PluralNumbers.hidden(module.resolve("src/main/resources/i18n")));
        assertTrue(problems.isEmpty(), () -> String.join("\n", problems));
    }

    @Test
    void everyResolvedMessageFormatsAndShapesWithoutMissingGlyphs() {
        var repository = CatalogRepository.bundled();
        var text = com.openggf.graphics.text.HostText.shared();
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (UiLanguage language : repository.languages()) {
            var view = repository.view(language.tag(), 0);
            var context = com.openggf.graphics.text.TextLanguage.of(view.locale());
            for (String id : repository.ids()) {
                java.util.Map<String, Object> arguments = new java.util.HashMap<>();
                repository.contract(id).forEach((name, kind) ->
                        arguments.put(name, kind == CatalogPattern.Kind.NUMBER ? 2 : "Sonic"));
                String message = view.text(id, arguments);
                for (String line : com.openggf.graphics.text.HostText.lines(message)) {
                    var shaped = text.shape(line, com.openggf.graphics.text.TextFace.COMPACT, context);
                    if (!shaped.complete() && missing.size() < 20)
                        missing.add(language.tag() + ": " + id + ": " + shaped.missing());
                }
            }
        }
        assertTrue(missing.isEmpty(), () -> "Unrenderable translated messages: " + missing);
    }
}
