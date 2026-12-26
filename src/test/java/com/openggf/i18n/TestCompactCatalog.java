package com.openggf.i18n;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class TestCompactCatalog {

    @Test
    void realBundledCatalogPacksLosslesslyDeterministicallyAndShrinksSubstantially(@TempDir Path temp) throws Exception {
        Path i18nRoot = Path.of("src/main/resources/i18n");
        assertTrue(Files.isDirectory(i18nRoot), "Expected host i18n sources at " + i18nRoot.toAbsolutePath());

        Path packed1 = temp.resolve("out1/catalogs.json");
        Path packed2 = temp.resolve("out2/catalogs.json");
        CatalogTool.main(new String[]{"--pack", i18nRoot.toString(), packed1.toString()});
        CatalogTool.main(new String[]{"--pack", i18nRoot.toString(), packed2.toString()});

        byte[] bytes1 = Files.readAllBytes(packed1);
        byte[] bytes2 = Files.readAllBytes(packed2);
        assertArrayEquals(bytes1, bytes2, "Compact pack output must be byte-for-byte deterministic");
        byte[] index1 = Files.readAllBytes(packed1.resolveSibling(CatalogRepository.COMPACT_INDEX));
        byte[] index2 = Files.readAllBytes(packed2.resolveSibling(CatalogRepository.COMPACT_INDEX));
        assertArrayEquals(index1, index2, "Language index output must be byte-for-byte deterministic");
        assertTrue(bytes1.length > 0 && bytes1[0] == '{' && bytes1[bytes1.length - 1] == '}',
                "Compact artifact must be uncompressed UTF-8 JSON");

        // Exact lossless JSON document roundtrip across all 26 host ARB files.
        Map<String, String> rawTexts = CatalogRepository.readDirectoryDocuments(i18nRoot);
        Map<String, JsonNode> rawParsed = CatalogRepository.parseDocuments(rawTexts, null);
        Map<String, JsonNode> compactDecoded = CompactCatalog.decode(new String(bytes1, StandardCharsets.UTF_8));
        assertEquals(rawParsed.keySet(), compactDecoded.keySet(), "Document paths must match exactly");
        for (String path : rawParsed.keySet()) {
            assertEquals(rawParsed.get(path), compactDecoded.get(path),
                    () -> "Lossless JSON mismatch for " + path);
        }

        // Exact runtime CatalogRepository equivalence across all 20 languages and every message.
        CatalogRepository rawRepo = CatalogRepository.directory(i18nRoot);
        CatalogRepository compactRepo = CatalogRepository.fromCompactJson(new String(bytes1, StandardCharsets.UTF_8));
        assertEquals(new ArrayList<>(rawRepo.ids()), new ArrayList<>(compactRepo.ids()),
                "Source message IDs and iteration order must match");
        assertEquals(rawRepo.languages(), compactRepo.languages(),
                "Language list, coverage, stale counts and qualities must match");

        for (UiLanguage language : rawRepo.languages()) {
            LocaleView rawView = rawRepo.view(language.tag(), 3);
            LocaleView compactView = compactRepo.view(language.tag(), 3);
            assertEquals(rawView.locale(), compactView.locale());
            for (String id : rawRepo.ids()) {
                Map<String, Object> args = new HashMap<>();
                rawRepo.contract(id).forEach((name, kind) ->
                        args.put(name, kind == CatalogPattern.Kind.NUMBER ? 2 : "Sonic"));
                assertEquals(rawView.text(id, args), compactView.text(id, args),
                        () -> "Formatted text mismatch for " + language.tag() + " / " + id);
            }
        }

        // Compression budget check: deflate-9 of compact artifact must shrink dramatically vs raw ARBs.
        int rawDeflatedSum = 0;
        for (String text : rawTexts.values()) {
            rawDeflatedSum += deflateSize(text.getBytes(StandardCharsets.UTF_8));
        }
        int rawDeflated = rawDeflatedSum;
        int compactDeflated = deflateSize(bytes1);
        assertTrue(compactDeflated * 3 < rawDeflated,
                () -> "Expected >3x compressed reduction, got compact=" + compactDeflated + " vs raw=" + rawDeflated);

        // Packaged JAR containing marker + catalogs.json + catalogs.index.json passes CatalogTool.checkPackaged
        // and lazily loads only the active locale (+ parents), matching eager directory output for every message.
        Path packagedDir = temp.resolve("packaged-host");
        Files.createDirectories(packagedDir.resolve("i18n"));
        Files.copy(i18nRoot.resolve(CatalogRepository.HOST_MARKER),
                packagedDir.resolve("i18n/" + CatalogRepository.HOST_MARKER));
        Files.write(packagedDir.resolve("i18n/" + CatalogRepository.COMPACT_CATALOG), bytes1);
        URL packagedJarNoIndex = jar(packagedDir, temp.resolve("packaged-host-no-index.jar"));
        try (URLClassLoader loader = new URLClassLoader(new URL[]{packagedJarNoIndex}, null)) {
            assertDoesNotThrow(() -> CatalogTool.checkPackaged(loader));
            CatalogRepository lazyNoIndex = CatalogRepository.bundled(loader, true);
            assertEquals(0, lazyNoIndex.loadedPackCount(), "Boot must not load non-English packs");
            assertEquals(rawRepo.languages(), lazyNoIndex.languages(),
                    "Streaming language list without index file must match eager catalog");
            assertEquals(0, lazyNoIndex.loadedPackCount(), "languages() must not retain locale packs");
        }
        Files.write(packagedDir.resolve("i18n/" + CatalogRepository.COMPACT_INDEX), index1);
        URL packagedJar = jar(packagedDir, temp.resolve("packaged-host.jar"));
        try (URLClassLoader loader = new URLClassLoader(new URL[]{packagedJar}, null)) {
            assertDoesNotThrow(() -> CatalogTool.checkPackaged(loader));
            CatalogRepository lazy = CatalogRepository.bundled(loader, true);
            assertEquals(0, lazy.loadedPackCount(), "Boot must load English only");
            assertEquals(rawRepo.languages(), lazy.languages(), "Indexed language list must match eager catalog");
            assertEquals(0, lazy.loadedPackCount(), "Indexed languages() must not load locale packs");
            assertEquals(rawRepo.view("en", 0).text("language.picker.title"),
                    lazy.view("en", 0).text("language.picker.title"));
            assertEquals(0, lazy.loadedPackCount(), "English view must not load non-English packs");

            lazy.view("ja", 1);
            assertEquals(1, lazy.loadedPackCount(), "Japanese view should hold only ja");
            lazy.view("es-419", 2);
            assertEquals(2, lazy.loadedPackCount(), "es-419 should hold only es-419 and its parent es");
            lazy.view("fr", 3);
            assertEquals(1, lazy.loadedPackCount(), "Switching to fr must evict previous non-English packs");

            for (UiLanguage language : rawRepo.languages()) {
                LocaleView rawView = rawRepo.view(language.tag(), 5);
                LocaleView lazyView = lazy.view(language.tag(), 5);
                assertEquals(rawView.locale(), lazyView.locale());
                for (String id : rawRepo.ids()) {
                    Map<String, Object> args = new HashMap<>();
                    rawRepo.contract(id).forEach((name, kind) ->
                            args.put(name, kind == CatalogPattern.Kind.NUMBER ? 2 : "Sonic"));
                    assertEquals(rawView.text(id, args), lazyView.text(id, args),
                            () -> "Lazy compact text mismatch for " + language.tag() + " / " + id);
                }
            }
        }

        // checkPackaged rejects a dev layout where catalogs.list is still present beside catalogs.json.
        Files.writeString(packagedDir.resolve("i18n/" + CatalogRepository.RAW_INDEX), "source/menus.arb\n");
        try (URLClassLoader loader = new URLClassLoader(new URL[]{packagedDir.toUri().toURL()}, null)) {
            assertThrows(IllegalStateException.class, () -> CatalogTool.checkPackaged(loader));
        }
    }

    @Test
    void losslessRoundtripPreservesMissingVsPresentMetadataStampsCriticalReviewsAndExtras() throws Exception {
        String sourceA = """
                {
                  "@@locale": "en",
                  "action.save": "Save",
                  "@action.save": {"description": "Save button"},
                  "legal.notice": "Canonical terms",
                  "@legal.notice": {"x-openggf": {"critical": true}},
                  "item.count": "{count, plural, one {# item} other {# items}}",
                  "@item.count": {"placeholders": {"count": {"type": "int"}}}
                }
                """;
        String sourceB = """
                {
                  "@@locale": "en",
                  "empty.test": "Non-empty English",
                  "copy.test": "Same text",
                  "orphan.target": "Target message"
                }
                """;
        CatalogRepository base = CatalogRepository.fromDocuments(Map.of(
                "source/a.arb", sourceA,
                "source/b.arb", sourceB));
        String saveHash = base.sourceHash("action.save");
        String legalHash = base.sourceHash("legal.notice");
        String countHash = base.sourceHash("item.count");
        String copyHash = base.sourceHash("copy.test");
        String reviewedLegal = "Conditions relues";
        String reviewedLegalHash = sha256(reviewedLegal);

        // fr: reviewed critical, empty string message, English copy, present message without @meta,
        // missing message WITH @meta, @meta set to JSON null, orphan @unknown key, custom @@header.
        String fr = """
                {
                  "@@locale": "fr",
                  "@@name": "Français",
                  "@@quality": "human",
                  "@@custom": {"nested": [1, 2, true]},
                  "action.save": "Enregistrer",
                  "@action.save": {"x-openggf": {"sourceHash": "%s", "origin": "human", "reviewed": true}},
                  "legal.notice": "%s",
                  "@legal.notice": {"x-openggf": {"sourceHash": "%s", "origin": "human", "reviewed": true, "translationHash": "%s"}},
                  "item.count": "{count, plural, one {# article} other {# articles}}",
                  "empty.test": "",
                  "@empty.test": null,
                  "copy.test": "Same text",
                  "@copy.test": {"x-openggf": {"sourceHash": "%s", "origin": "human"}},
                  "@orphan.target": {"x-openggf": {"note": "metadata without message"}},
                  "@obsolete.legacy": {"note": "orphan metadata not in source ids"}
                }
                """.formatted(saveHash, reviewedLegal, legalHash, reviewedLegalHash, copyHash);

        // es: unreviewed critical, stale translation, current plural.
        String es = """
                {
                  "@@locale": "es",
                  "@@name": "Español",
                  "@@quality": "machine",
                  "action.save": "Guardar antiguo",
                  "@action.save": {"x-openggf": {"sourceHash": "%s", "origin": "machine"}},
                  "legal.notice": "Términos sin revisar",
                  "@legal.notice": {"x-openggf": {"sourceHash": "%s", "origin": "machine", "reviewed": false, "translationHash": "%s"}},
                  "item.count": "{count, plural, one {# elemento} other {# elementos}}",
                  "@item.count": {"x-openggf": {"sourceHash": "%s", "origin": "machine"}}
                }
                """.formatted("0".repeat(64), legalHash, sha256("Términos sin revisar"), countHash);

        // es-419: inherits from es, overrides only action.save with a current stamp, plus tampered critical hash.
        String es419 = """
                {
                  "@@locale": "es-419",
                  "@@name": "Español (Latinoamérica)",
                  "@@quality": "machine",
                  "@@parents": ["es"],
                  "action.save": "Guardar",
                  "@action.save": {"x-openggf": {"sourceHash": "%s", "origin": "human", "reviewed": true}},
                  "legal.notice": "Términos modificados",
                  "@legal.notice": {"x-openggf": {"sourceHash": "%s", "origin": "human", "reviewed": true, "translationHash": "%s"}}
                }
                """.formatted(saveHash, legalHash, sha256("Different text"));

        // eo: locale with zero messages.
        String eo = "{\"@@locale\":\"eo\",\"@@name\":\"Esperanto\"}";

        Map<String, String> docs = new LinkedHashMap<>();
        docs.put("source/a.arb", sourceA);
        docs.put("source/b.arb", sourceB);
        docs.put("locales/fr.arb", fr);
        docs.put("locales/es.arb", es);
        docs.put("locales/es-419.arb", es419);
        docs.put("locales/eo.arb", eo);

        byte[] packed = encodeDocuments(docs);
        Map<String, JsonNode> expectedParsed = CatalogRepository.parseDocuments(docs, null);
        Map<String, JsonNode> actualParsed = CompactCatalog.decode(new String(packed, StandardCharsets.UTF_8));
        assertEquals(expectedParsed, actualParsed, "Every document and field must roundtrip losslessly");

        // Explicitly check presence vs absence and null vs absent on reconstructed fr document.
        JsonNode decodedFr = actualParsed.get("locales/fr.arb");
        assertTrue(decodedFr.has("empty.test"));
        assertEquals("", decodedFr.get("empty.test").asText());
        assertTrue(decodedFr.has("@empty.test"));
        assertTrue(decodedFr.get("@empty.test").isNull());
        assertFalse(decodedFr.has("@item.count"), "Missing @item.count must stay absent");
        assertFalse(decodedFr.has("orphan.target"), "Missing message must stay absent");
        assertTrue(decodedFr.has("@orphan.target"), "Metadata on missing message must be preserved");
        assertTrue(decodedFr.has("@obsolete.legacy"), "Orphan extra metadata must be preserved");

        CatalogRepository rawRepo = CatalogRepository.fromDocuments(docs);
        CatalogRepository compactRepo = CatalogRepository.fromCompactJson(new String(packed, StandardCharsets.UTF_8));
        assertEquals(rawRepo.languages(), compactRepo.languages());

        // Verify critical review gating, stale handling, English-copy exclusion, and @@parents fallback.
        assertEquals("Conditions relues", compactRepo.view("fr", 0).text("legal.notice"));
        assertEquals("Canonical terms", compactRepo.view("es", 0).text("legal.notice"));
        assertEquals("Canonical terms", compactRepo.view("es-419", 0).text("legal.notice"));
        assertEquals("Save", compactRepo.view("es", 0).text("action.save"));
        assertEquals("Guardar", compactRepo.view("es-419", 0).text("action.save"));
        assertEquals("2 elementos", compactRepo.view("es-419", 0).text("item.count", Map.of("count", 2)));
        assertEquals("Save", compactRepo.view("eo", 0).text("action.save"));

        // English-only catalog (0 locales) also roundtrips cleanly.
        Map<String, String> englishOnly = Map.of("source/a.arb", sourceA);
        byte[] englishPacked = encodeDocuments(englishOnly);
        assertEquals(CatalogRepository.parseDocuments(englishOnly, null), CompactCatalog.decode(new String(englishPacked, StandardCharsets.UTF_8)));
        assertEquals(List.of("en"), CatalogRepository.fromCompactJson(new String(englishPacked, StandardCharsets.UTF_8))
                .languages().stream().map(UiLanguage::tag).toList());
    }

    @Test
    void packRejectsDuplicateJsonKeysAndInvalidInputsBeforeSchemaTransform(@TempDir Path temp) throws Exception {
        // Duplicate key in source ARB.
        Path dupSource = temp.resolve("dup-source");
        Files.createDirectories(dupSource.resolve("source"));
        Files.writeString(dupSource.resolve("source/core.arb"),
                "{\"@@locale\":\"en\",\"save\":\"Save\",\"save\":\"Again\"}");
        Path out1 = temp.resolve("out1.json");
        assertThrows(IllegalArgumentException.class,
                () -> CatalogTool.main(new String[]{"--pack", dupSource.toString(), out1.toString()}));
        assertFalse(Files.exists(out1));

        // Duplicate key in locale ARB.
        Path dupLocale = temp.resolve("dup-locale");
        Files.createDirectories(dupLocale.resolve("source"));
        Files.createDirectories(dupLocale.resolve("locales"));
        Files.writeString(dupLocale.resolve("source/core.arb"), "{\"@@locale\":\"en\",\"save\":\"Save\"}");
        Files.writeString(dupLocale.resolve("locales/fr.arb"),
                "{\"@@locale\":\"fr\",\"save\":\"Enregistrer\",\"save\":\"Sauver\"}");
        Path out2 = temp.resolve("out2.json");
        assertThrows(IllegalArgumentException.class,
                () -> CatalogTool.main(new String[]{"--pack", dupLocale.toString(), out2.toString()}));
        assertFalse(Files.exists(out2));

        // Renamed placeholder argument in locale ARB.
        Path badArg = temp.resolve("bad-arg");
        Files.createDirectories(badArg.resolve("source"));
        Files.createDirectories(badArg.resolve("locales"));
        Files.writeString(badArg.resolve("source/core.arb"), "{\"@@locale\":\"en\",\"greet\":\"Hi {name}\"}");
        Files.writeString(badArg.resolve("locales/fr.arb"), "{\"@@locale\":\"fr\",\"greet\":\"Salut {nom}\"}");
        assertThrows(IllegalArgumentException.class,
                () -> CatalogTool.main(new String[]{"--pack", badArg.toString(), temp.resolve("out3.json").toString()}));

        // Stray ARB outside source/ and locales/.
        Path stray = temp.resolve("stray");
        Files.createDirectories(stray.resolve("source"));
        Files.writeString(stray.resolve("source/core.arb"), "{\"@@locale\":\"en\",\"save\":\"Save\"}");
        Files.writeString(stray.resolve("stray.arb"), "{\"@@locale\":\"en\"}");
        assertThrows(IllegalArgumentException.class,
                () -> CatalogTool.main(new String[]{"--pack", stray.toString(), temp.resolve("out4.json").toString()}));

        // Invalid CLI arguments and missing input directory.
        assertThrows(IllegalArgumentException.class, () -> CatalogTool.main(new String[]{"--pack"}));
        assertThrows(IllegalArgumentException.class, () -> CatalogTool.main(new String[]{"--unknown"}));
        assertThrows(IllegalArgumentException.class,
                () -> CatalogTool.main(new String[]{"--pack", temp.resolve("missing-dir").toString(), temp.resolve("o.json").toString()}));
    }

    @Test
    void bundledLoaderHandlesCompactDirJarPrecedenceUnindexedModShadowingAndNativeProtocol(@TempDir Path temp)
            throws Exception {
        String rawSource = "{\"@@locale\":\"en\",\"greeting\":\"Hello raw\"}";
        String rawHash = CatalogRepository.fromDocuments(Map.of("source/core.arb", rawSource)).sourceHash("greeting");
        String rawFr = "{\"@@locale\":\"fr\",\"@@name\":\"Français\",\"greeting\":\"Bonjour brut\","
                + "\"@greeting\":{\"x-openggf\":{\"sourceHash\":\"" + rawHash + "\"}}}";

        String compactSource = "{\"@@locale\":\"en\",\"greeting\":\"Hello compact\"}";
        String compactHash = CatalogRepository.fromDocuments(Map.of("source/core.arb", compactSource)).sourceHash("greeting");
        String compactFr = "{\"@@locale\":\"fr\",\"@@name\":\"Français\",\"greeting\":\"Bonjour compact\","
                + "\"@greeting\":{\"x-openggf\":{\"sourceHash\":\"" + compactHash + "\"}}}";
        byte[] compactBytes = encodeDocuments(Map.of(
                "source/core.arb", compactSource,
                "locales/fr.arb", compactFr));

        // Mod earlier on classpath with its own catalogs.list, malformed catalogs.json, and locales/fr.arb.
        Path modDir = temp.resolve("mod");
        Files.createDirectories(modDir.resolve("i18n/source"));
        Files.createDirectories(modDir.resolve("i18n/locales"));
        Files.writeString(modDir.resolve("i18n/source/mod.arb"), "{\"@@locale\":\"en\",\"mod.only\":\"Mod\"}");
        Files.writeString(modDir.resolve("i18n/locales/fr.arb"), "{\"@@locale\":\"fr\",\"mod.only\":\"Mod FR\"}");
        Files.writeString(modDir.resolve("i18n/catalogs.list"), "source/mod.arb\nlocales/fr.arb\n");
        Files.writeString(modDir.resolve("i18n/catalogs.json"), "{not valid json");
        URL modJar = jar(modDir, temp.resolve("mod.jar"));

        // 1. Compact directory (marker + catalogs.json, no catalogs.list, no *.arb) behind mod, including spaces in path.
        Path compactDir = temp.resolve("host compact dir");
        Files.createDirectories(compactDir.resolve("i18n"));
        Files.writeString(compactDir.resolve("i18n/" + CatalogRepository.HOST_MARKER), "# host marker\n");
        Files.write(compactDir.resolve("i18n/" + CatalogRepository.COMPACT_CATALOG), compactBytes);
        try (URLClassLoader loader = new URLClassLoader(new URL[]{modDir.toUri().toURL(), compactDir.toUri().toURL()}, null)) {
            CatalogRepository repo = CatalogRepository.bundled(loader);
            assertEquals("Hello compact", repo.view("en", 0).text("greeting"));
            assertEquals("Bonjour compact", repo.view("fr", 0).text("greeting"));
            assertFalse(repo.ids().contains("mod.only"));
        }

        // 2. Compact JAR (marker + catalogs.json, no .class, no catalogs.list, no *.arb) behind mod JAR.
        URL compactJar = jar(compactDir, temp.resolve("host-compact.jar"));
        try (URLClassLoader loader = new URLClassLoader(new URL[]{modJar, compactJar}, null)) {
            CatalogRepository repo = CatalogRepository.bundled(loader);
            assertEquals("Hello compact", repo.view("en", 0).text("greeting"));
            assertEquals("Bonjour compact", repo.view("fr", 0).text("greeting"));
            assertFalse(repo.ids().contains("mod.only"));
        }

        // 3. Precedence: when BOTH catalogs.list (raw) AND catalogs.json (compact) exist, raw index wins (dir & JAR).
        Path bothDir = temp.resolve("host-both");
        Files.createDirectories(bothDir.resolve("i18n/source"));
        Files.createDirectories(bothDir.resolve("i18n/locales"));
        Files.writeString(bothDir.resolve("i18n/" + CatalogRepository.HOST_MARKER), "# host marker\n");
        Files.writeString(bothDir.resolve("i18n/" + CatalogRepository.RAW_INDEX), "source/core.arb\nlocales/fr.arb\n");
        Files.writeString(bothDir.resolve("i18n/source/core.arb"), rawSource);
        Files.writeString(bothDir.resolve("i18n/locales/fr.arb"), rawFr);
        Files.write(bothDir.resolve("i18n/" + CatalogRepository.COMPACT_CATALOG), compactBytes);
        try (URLClassLoader loader = new URLClassLoader(new URL[]{modDir.toUri().toURL(), bothDir.toUri().toURL()}, null)) {
            CatalogRepository repo = CatalogRepository.bundled(loader);
            assertEquals("Hello raw", repo.view("en", 0).text("greeting"));
            assertEquals("Bonjour brut", repo.view("fr", 0).text("greeting"));
        }
        URL bothJar = jar(bothDir, temp.resolve("host-both.jar"));
        try (URLClassLoader loader = new URLClassLoader(new URL[]{modJar, bothJar}, null)) {
            CatalogRepository repo = CatalogRepository.bundled(loader);
            assertEquals("Hello raw", repo.view("en", 0).text("greeting"));
            assertEquals("Bonjour brut", repo.view("fr", 0).text("greeting"));
        }

        // 4. IDE / unindexed file directory (marker + raw *.arb, no catalogs.list, no catalogs.json) behind mod.
        Path unindexedDir = temp.resolve("host-unindexed");
        Files.createDirectories(unindexedDir.resolve("i18n/source"));
        Files.createDirectories(unindexedDir.resolve("i18n/locales"));
        Files.writeString(unindexedDir.resolve("i18n/" + CatalogRepository.HOST_MARKER), "# host marker\n");
        Files.writeString(unindexedDir.resolve("i18n/source/core.arb"), rawSource);
        Files.writeString(unindexedDir.resolve("i18n/locales/fr.arb"), rawFr);
        try (URLClassLoader loader = new URLClassLoader(new URL[]{modDir.toUri().toURL(), unindexedDir.toUri().toURL()}, null)) {
            CatalogRepository repo = CatalogRepository.bundled(loader);
            assertEquals("Hello raw", repo.view("en", 0).text("greeting"));
            assertEquals("Bonjour brut", repo.view("fr", 0).text("greeting"));
        }

        // 5. Without the host marker, a compact catalogs.json alone is never mistaken for the host catalog.
        Path unmarked = temp.resolve("unmarked");
        Files.createDirectories(unmarked.resolve("i18n"));
        Files.write(unmarked.resolve("i18n/" + CatalogRepository.COMPACT_CATALOG), compactBytes);
        try (URLClassLoader loader = new URLClassLoader(new URL[]{unmarked.toUri().toURL()}, null)) {
            assertThrows(UncheckedIOException.class, () -> CatalogRepository.bundled(loader));
        }

        // 6. Native-image-like non-file protocol where missing entries throw plain IOException (not FileNotFoundException).
        ClassLoader nativeCompactLoader = inMemoryResourceLoader(Map.of(
                "i18n/" + CatalogRepository.HOST_MARKER, "# host\n".getBytes(StandardCharsets.UTF_8),
                "i18n/" + CatalogRepository.COMPACT_CATALOG, compactBytes));
        CatalogRepository nativeRepo = CatalogRepository.bundled(nativeCompactLoader);
        assertEquals("Hello compact", nativeRepo.view("en", 0).text("greeting"));
        assertEquals("Bonjour compact", nativeRepo.view("fr", 0).text("greeting"));

        // Non-file protocol with marker only (missing both catalogs.list and catalogs.json) fails closed.
        ClassLoader nativeMissingLoader = inMemoryResourceLoader(Map.of(
                "i18n/" + CatalogRepository.HOST_MARKER, "# host\n".getBytes(StandardCharsets.UTF_8)));
        assertThrows(UncheckedIOException.class, () -> CatalogRepository.bundled(nativeMissingLoader));

        // 7. Fallback probe for a ClassLoader overriding only findResource (not findResources).
        URL markerUrl = compactDir.resolve("i18n/" + CatalogRepository.HOST_MARKER).toUri().toURL();
        ClassLoader findResourceOnly = new ClassLoader(null) {
            @Override
            protected URL findResource(String name) {
                return ("i18n/" + CatalogRepository.HOST_MARKER).equals(name) ? markerUrl : null;
            }
        };
        assertEquals("Hello compact", CatalogRepository.bundled(findResourceOnly).view("en", 0).text("greeting"));
    }

    @Test
    void malformedCompactResourcesFailClosedWithoutFallingBack(@TempDir Path temp) throws Exception {
        String rawSource = "{\"@@locale\":\"en\",\"greeting\":\"Hello raw\"}";

        // Malformed catalogs.json beside valid raw .arb files must fail closed (never fall back to unindexed dir).
        Path brokenBesideRaw = temp.resolve("broken-beside-raw");
        Files.createDirectories(brokenBesideRaw.resolve("i18n/source"));
        Files.writeString(brokenBesideRaw.resolve("i18n/" + CatalogRepository.HOST_MARKER), "# host\n");
        Files.writeString(brokenBesideRaw.resolve("i18n/source/core.arb"), rawSource);
        Files.writeString(brokenBesideRaw.resolve("i18n/" + CatalogRepository.COMPACT_CATALOG), "{\"format\":\"bad\"}");
        try (URLClassLoader loader = new URLClassLoader(new URL[]{brokenBesideRaw.toUri().toURL()}, null)) {
            assertThrows(IllegalArgumentException.class, () -> CatalogRepository.bundled(loader));
        }

        // Invalid UTF-8 bytes in catalogs.json fail closed.
        Path badUtf8 = temp.resolve("bad-utf8");
        Files.createDirectories(badUtf8.resolve("i18n"));
        Files.writeString(badUtf8.resolve("i18n/" + CatalogRepository.HOST_MARKER), "# host\n");
        Files.write(badUtf8.resolve("i18n/" + CatalogRepository.COMPACT_CATALOG), new byte[]{(byte) 0xFF, (byte) 0xFE});
        try (URLClassLoader loader = new URLClassLoader(new URL[]{badUtf8.toUri().toURL()}, null)) {
            assertThrows(UncheckedIOException.class, () -> CatalogRepository.bundled(loader));
        }

        // Baseline valid compact JSON tree for targeted structural corruption cases.
        String sourceHash = CatalogRepository.fromDocuments(Map.of("source/core.arb", rawSource)).sourceHash("greeting");
        String validJson = new String(encodeDocuments(Map.of(
                "source/core.arb", rawSource,
                "locales/fr.arb", "{\"@@locale\":\"fr\",\"greeting\":\"Bonjour\","
                        + "\"@greeting\":{\"x-openggf\":{\"sourceHash\":\"" + sourceHash + "\"}}}")),
                StandardCharsets.UTF_8);
        assertEquals("Bonjour", CatalogRepository.fromCompactJson(validJson).view("fr", 0).text("greeting"));

        // Truncated JSON, trailing garbage, non-object root, duplicate keys inside compact JSON.
        assertThrows(IllegalArgumentException.class, () -> CatalogRepository.fromCompactJson("{"));
        assertThrows(IllegalArgumentException.class, () -> CatalogRepository.fromCompactJson(validJson + " {}"));
        assertThrows(IllegalArgumentException.class, () -> CatalogRepository.fromCompactJson("[]"));
        assertThrows(IllegalArgumentException.class,
                () -> CatalogRepository.fromCompactJson(validJson.replace("\"version\":1", "\"version\":1,\"version\":1")));

        // Targeted mutations of the parsed schema.
        assertMalformed(validJson, root -> root.put("version", 2));
        assertMalformed(validJson, root -> root.put("version", "1"));
        assertMalformed(validJson, root -> root.put("version", 1.5));
        assertMalformed(validJson, root -> root.put("unknownTop", true));
        assertMalformed(validJson, root -> root.remove("columns"));
        assertMalformed(validJson, root -> ((ObjectNode) root.get("sources")).removeAll());
        assertMalformed(validJson, root -> ((ObjectNode) root.get("sources")).set("source/../evil.arb",
                CatalogRepository.JSON.createObjectNode()));
        assertMalformed(validJson, root -> ((ObjectNode) root.get("sources")).set("other/core.arb",
                CatalogRepository.JSON.createObjectNode()));
        assertMalformed(validJson, root -> ((ArrayNode) root.get("columns")).removeAll());
        assertMalformed(validJson, root -> ((ArrayNode) root.get("columns").get(0)).set(0, "something.else"));
        assertMalformed(validJson, root -> ((ArrayNode) root.get("columns").get(0)).add("extra"));
        assertMalformed(validJson, root -> locale(root).put("unexpectedField", 1));
        assertMalformed(validJson, root -> ((ArrayNode) locale(root).get("values")).addNull());
        assertMalformed(validJson, root -> ((ArrayNode) locale(root).get("values")).set(0, 42));
        assertMalformed(validJson, root -> ((ObjectNode) locale(root).get("attributes")).put("greeting", "shadow"));
        assertMalformed(validJson, root -> {
            ObjectNode locales = (ObjectNode) root.get("locales");
            locales.set("locales/../evil.arb", locales.get("locales/fr.arb").deepCopy());
        });
        // Structurally valid compact JSON with invalid ICU pattern fails closed via CatalogRepository validation.
        assertMalformed(validJson, root -> {
            ObjectNode fr = (ObjectNode) root.get("locales").get("locales/fr.arb");
            ((ArrayNode) fr.get("values")).set(0, "{broken");
        });
    }

    private static byte[] encodeDocuments(Map<String, String> documents) throws IOException {
        return CompactCatalog.encode(CatalogRepository.parseDocuments(documents, null));
    }

    private static ObjectNode locale(ObjectNode root) {
        return (ObjectNode) root.get("locales").get("locales/fr.arb");
    }

    private static void assertMalformed(String validJson, java.util.function.Consumer<ObjectNode> corrupt) throws Exception {
        ObjectNode node = (ObjectNode) CatalogRepository.JSON.readTree(validJson);
        corrupt.accept(node);
        String mutated = CatalogRepository.JSON.writeValueAsString(node);
        assertThrows(IllegalArgumentException.class, () -> CatalogRepository.fromCompactJson(mutated),
                () -> "Expected rejection for mutated compact JSON: " + mutated);
    }

    private static URL jar(Path tree, Path out) throws Exception {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out));
             var files = Files.walk(tree)) {
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                zip.putNextEntry(new ZipEntry(tree.relativize(file).toString().replace('\\', '/')));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
        return out.toUri().toURL();
    }

    /** Simulates a non-file resource protocol (e.g. GraalVM native-image) whose missing streams throw plain IOException. */
    private static ClassLoader inMemoryResourceLoader(Map<String, byte[]> resources) {
        URLStreamHandler handler = new URLStreamHandler() {
            @Override
            protected URLConnection openConnection(URL url) {
                return new URLConnection(url) {
                    @Override
                    public void connect() { }

                    @Override
                    public InputStream getInputStream() throws IOException {
                        String path = url.getPath();
                        if (path.startsWith("/")) path = path.substring(1);
                        byte[] data = resources.get(path);
                        if (data == null) {
                            throw new IOException("Resource not found: " + path);
                        }
                        return new ByteArrayInputStream(data);
                    }
                };
            }
        };
        return new ClassLoader(null) {
            @Override
            protected URL findResource(String name) {
                if (!resources.containsKey(name)) return null;
                try {
                    return URL.of(URI.create("mem:/" + name), handler);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }

            @Override
            protected Enumeration<URL> findResources(String name) {
                URL found = findResource(name);
                return found == null ? Collections.emptyEnumeration() : Collections.enumeration(List.of(found));
            }
        };
    }

    private static int deflateSize(byte[] input) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        deflater.setInput(input);
        deflater.finish();
        byte[] buffer = new byte[8192];
        int total = 0;
        while (!deflater.finished()) {
            total += deflater.deflate(buffer);
        }
        deflater.end();
        return total;
    }

    private static String sha256(String text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
