package com.openggf.i18n;

import com.fasterxml.jackson.databind.JsonNode;
import com.ibm.icu.util.LocaleMatcher;
import com.ibm.icu.util.ULocale;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Engine-only catalog for content the host does not ship, such as one mod's {@code i18n/} tree.
 * It uses the host's ARB schema, ICU parser, argument contracts and {@code @@parents} fallback,
 * but a broken locale document is reported and left out instead of failing the whole catalog,
 * and a broken English source yields an empty catalog. Never throws for catalog content.
 */
public final class ScopedCatalog {
    /** Resource that marks OpenGGF's own catalog root on a classpath; a mod must never ship it. */
    public static final String HOST_MARKER_ENTRY = "i18n/" + CatalogRepository.HOST_MARKER;
    /** A loaded catalog and the problems found while loading it (empty when everything loaded). */
    public record Loaded(ScopedCatalog catalog, List<String> problems) {
        public Loaded {
            problems = List.copyOf(problems);
        }
    }

    private static final ScopedCatalog EMPTY = new ScopedCatalog(null, List.of(), Map.of(), Map.of());

    private final CatalogRepository englishRepository;
    private final List<String> validLocales;
    private final Map<String, List<String>> parentsByTag;
    private final Map<String, byte[]> compressedDocs;
    private String cachedTag;
    private CatalogRepository cachedLocaleRepository;

    private ScopedCatalog(CatalogRepository englishRepository,
                          List<String> validLocales,
                          Map<String, List<String>> parentsByTag,
                          Map<String, byte[]> compressedDocs) {
        this.englishRepository = englishRepository;
        this.validLocales = List.copyOf(validLocales);
        this.parentsByTag = Map.copyOf(parentsByTag);
        this.compressedDocs = Map.copyOf(compressedDocs);
    }

    public static ScopedCatalog empty() {
        return EMPTY;
    }

    /**
     * Loads ARB documents keyed by their path below the catalog root ({@code source/<name>.arb},
     * {@code locales/<tag>.arb}). An absent source tree loads as an empty catalog with no problem.
     * Every locale document is validated so all problems are reported, but only English and the
     * active locale chain are retained as compiled patterns; other valid locales stay compressed
     * until selected.
     */
    public static Loaded load(Map<String, String> documents) {
        List<String> problems = new ArrayList<>();
        if (documents.keySet().stream().noneMatch(path -> path.startsWith("source/"))) {
            if (!documents.isEmpty()) problems.add("Locale catalogs need English messages in i18n/source/");
            return new Loaded(EMPTY, problems);
        }
        try {
            Map<String, JsonNode> parsed = CatalogRepository.parseDocuments(documents, problems::add);
            CatalogRepository validated = CatalogRepository.fromParsedDocuments(parsed, problems::add);
            List<String> validLocales = validated.languages().stream()
                    .map(UiLanguage::tag)
                    .filter(tag -> !tag.equals("en"))
                    .toList();
            if (validLocales.isEmpty()) {
                return new Loaded(new ScopedCatalog(validated, List.of(), Map.of(), Map.of()), problems);
            }
            Map<String, JsonNode> sourceNodes = new TreeMap<>();
            Map<String, byte[]> compressed = new LinkedHashMap<>();
            documents.forEach((path, text) -> {
                if (path.startsWith("source/")) {
                    JsonNode node = parsed.get(path);
                    if (node != null) sourceNodes.put(path, node);
                    compressed.put(path, deflate(text));
                }
            });
            Map<String, List<String>> parents = new LinkedHashMap<>();
            for (String tag : validLocales) {
                String path = "locales/" + tag + ".arb";
                String text = documents.get(path);
                JsonNode node = parsed.get(path);
                if (text != null && node != null) {
                    compressed.put(path, deflate(text));
                    List<String> list = new ArrayList<>();
                    JsonNode parentNode = node.path("@@parents");
                    if (parentNode.isArray()) {
                        parentNode.forEach(p -> list.add(CatalogRepository.canonicalTag(p.asText())));
                    }
                    parents.put(tag, List.copyOf(list));
                }
            }
            CatalogRepository englishOnly = CatalogRepository.fromParsedDocuments(sourceNodes, null);
            return new Loaded(new ScopedCatalog(englishOnly, validLocales, parents, compressed), problems);
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            problems.add(invalid.getMessage() == null ? invalid.getClass().getSimpleName() : invalid.getMessage());
            return new Loaded(EMPTY, problems);
        }
    }

    public boolean isEmpty() {
        return englishRepository == null;
    }

    /** English source message IDs. */
    public Set<String> ids() {
        return englishRepository == null ? Set.of() : englishRepository.ids();
    }

    /** Named arguments {@code id} takes, or an empty set for an unknown ID. */
    public Set<String> argumentNames(String id) {
        return englishRepository == null || !englishRepository.ids().contains(id)
                ? Set.of() : englishRepository.contract(id).keySet();
    }

    /** Locale tags with a loaded translation document, English excluded. */
    public List<String> locales() {
        return validLocales;
    }

    /** The view negotiated for {@code requested}: the same tag, a same-language-and-script relative, or English. */
    public LocaleView view(Locale requested, long revision) {
        if (englishRepository == null) return new LocaleView(Locale.ENGLISH, revision, Map.of());
        String tag = negotiate(requested.toLanguageTag());
        if ("en".equals(tag)) {
            return englishRepository.view("en", revision);
        }
        CatalogRepository localeRepo = localeRepositoryFor(tag);
        return localeRepo.view(tag, revision);
    }

    private synchronized CatalogRepository localeRepositoryFor(String tag) {
        if (tag.equals(cachedTag) && cachedLocaleRepository != null) {
            return cachedLocaleRepository;
        }
        Set<String> chain = new LinkedHashSet<>();
        collectParents(tag, chain);
        Map<String, String> subset = new TreeMap<>();
        compressedDocs.forEach((path, bytes) -> {
            if (path.startsWith("source/")) {
                subset.put(path, inflate(bytes));
            }
        });
        for (String needed : chain) {
            String path = "locales/" + needed + ".arb";
            byte[] bytes = compressedDocs.get(path);
            if (bytes != null) {
                subset.put(path, inflate(bytes));
            }
        }
        CatalogRepository repo = CatalogRepository.fromDocuments(subset, null);
        cachedTag = tag;
        cachedLocaleRepository = repo;
        return repo;
    }

    private void collectParents(String tag, Set<String> out) {
        if ("en".equals(tag) || !out.add(tag)) return;
        for (String parent : parentsByTag.getOrDefault(tag, List.of())) {
            collectParents(parent, out);
        }
    }

    private String negotiate(String requested) {
        String tag;
        try { tag = CatalogRepository.canonicalTag(requested); }
        catch (IllegalArgumentException e) { return "en"; }
        if ("en".equals(tag) || validLocales.contains(tag)) return tag;
        ULocale wanted = ULocale.forLanguageTag(tag);
        String wantedScript = script(tag);
        List<ULocale> candidates = validLocales.stream()
                .filter(candidate -> Locale.forLanguageTag(candidate).getLanguage().equals(wanted.getLanguage()))
                .filter(candidate -> script(candidate).equals(wantedScript))
                .sorted().map(ULocale::forLanguageTag).toList();
        if (candidates.isEmpty()) return "en";
        return LocaleMatcher.builder().setSupportedULocales(candidates).build().getBestMatch(wanted).toLanguageTag();
    }

    private static String script(String tag) {
        return ULocale.addLikelySubtags(ULocale.forLanguageTag(tag)).getScript();
    }

    private static byte[] deflate(String text) {
        byte[] input = text.getBytes(StandardCharsets.UTF_8);
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try {
            deflater.setInput(input);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, input.length / 4));
            byte[] buf = new byte[4096];
            while (!deflater.finished()) {
                int n = deflater.deflate(buf);
                if (n > 0) out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static String inflate(byte[] compressed) {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(compressed);
            ByteArrayOutputStream out = new ByteArrayOutputStream(compressed.length * 4);
            byte[] buf = new byte[4096];
            while (!inflater.finished()) {
                int n = inflater.inflate(buf);
                if (n > 0) out.write(buf, 0, n);
                else if (inflater.needsInput()) break;
            }
            return out.toString(StandardCharsets.UTF_8);
        } catch (DataFormatException e) {
            throw new IllegalStateException("Corrupted in-memory compressed mod catalog", e);
        } finally {
            inflater.end();
        }
    }
}
