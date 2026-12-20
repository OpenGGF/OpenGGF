package com.openggf.i18n;

import org.junit.jupiter.api.Test;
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
        Set<String> required = Set.of("en", "zh-Hans", "zh-Hant", "hi", "es", "es-419", "ar", "fr", "bn",
                "pt-BR", "pt-PT", "id", "ur", "ja", "it", "de", "ru", "pl", "ko", "th");
        var actual = repository.languages().stream().map(UiLanguage::tag).collect(Collectors.toSet());
        assertTrue(actual.containsAll(required), () -> "Missing initial languages: " + required.stream().filter(t -> !actual.contains(t)).toList());
        for (UiLanguage language : repository.languages()) {
            var view = repository.view(language.tag(), 0);
            assertFalse(view.text("language.picker.title").isBlank());
            assertFalse(view.text("settings.unsaved_count", Map.of("count", 2)).isBlank());
        }
    }

    /** A mod's own i18n/ tree ahead of the engine on a creator test classpath must not shadow the host. */
    @Test
    void modCatalogEarlierOnTheClasspathDoesNotShadowTheHostCatalog(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp)
            throws Exception {
        java.nio.file.Path mod = temp.resolve("mod");
        java.nio.file.Path locale = java.nio.file.Files.createDirectories(mod.resolve("i18n/locales")).resolve("ar.arb");
        java.nio.file.Files.writeString(locale, "{\"@@locale\": \"ar\", \"mod.name\": \"x\"}");
        java.nio.file.Files.createDirectories(mod.resolve("i18n/source"));
        java.nio.file.Files.writeString(mod.resolve("i18n/source/mod.arb"), "{\"@@locale\": \"en\", \"mod.name\": \"Mod\"}");
        java.nio.file.Files.writeString(mod.resolve("i18n/catalogs.list"), "source/mod.arb\nlocales/ar.arb\n");
        String index = getClass().getClassLoader().getResource("i18n/catalogs.list").toString();
        java.net.URL engine = java.net.URI.create(index.substring(0, index.length() - "i18n/catalogs.list".length())).toURL();
        try (var loader = new java.net.URLClassLoader(new java.net.URL[]{mod.toUri().toURL(), engine}, null)) {
            assertEquals(locale.toUri().toURL(), loader.getResource("i18n/locales/ar.arb"), "the mod file comes first");
            var repository = CatalogRepository.bundled(loader);
            assertFalse(repository.ids().contains("mod.name"));
            assertEquals(CatalogRepository.bundled().view("ar", 0).text("language.picker.title"),
                    repository.view("ar", 0).text("language.picker.title"));
        }
        // An IDE run without the generated index reads the engine's own directory tree.
        java.nio.file.Path engineTree = temp.resolve("engine");
        java.nio.file.Path hostCatalog = java.nio.file.Path.of(java.net.URI.create(index)).getParent();
        try (var files = java.nio.file.Files.walk(hostCatalog)) {
            for (var file : files.filter(f -> f.toString().endsWith(".arb")).toList()) {
                var target = engineTree.resolve("i18n").resolve(hostCatalog.relativize(file).toString());
                java.nio.file.Files.createDirectories(target.getParent());
                java.nio.file.Files.copy(file, target);
            }
        }
        var marker = engineTree.resolve("com/openggf/i18n/CatalogRepository.class");
        java.nio.file.Files.createDirectories(marker.getParent());
        java.nio.file.Files.write(marker, new byte[]{0});
        java.nio.file.Files.delete(mod.resolve("i18n/catalogs.list"));
        try (var loader = new java.net.URLClassLoader(new java.net.URL[]{mod.toUri().toURL(), engineTree.toUri().toURL()}, null)) {
            var repository = CatalogRepository.bundled(loader);
            assertFalse(repository.ids().contains("mod.name"));
            assertTrue(repository.ids().contains("language.picker.title"));
        }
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
