package com.openggf.i18n;

import com.openggf.platform.HexBytes;
import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ibm.icu.util.LocaleMatcher;
import com.ibm.icu.util.ULocale;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Function;

/** Strict catalog boundary, independent of configuration, graphics and network services. */
final class CatalogRepository {
    static final ObjectMapper JSON = EngineMappers.json(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build());
    static final ObjectNode EMPTY_METADATA = JSON.createObjectNode();

    record Source(String pattern, boolean critical, String hash, CatalogPattern compiled) { }
    record Pack(String tag, String name, String quality, List<String> parents,
                Map<String, CatalogPattern> messages, int translated, int stale) { }

    private interface PackLoader {
        Set<String> availableTags();
        Map<String, Pack> loadChain(String tag) throws IOException;
        List<UiLanguage> loadLanguages() throws IOException;
    }

    private final Map<String, Source> source;
    private final PackLoader loader;
    private final Set<String> availableTags;
    private final Map<String, Pack> eagerPacks;
    private Map<String, Pack> cachedPacks = Map.of();
    private volatile List<UiLanguage> languages;

    private CatalogRepository(Map<String, Source> source, Map<String, Pack> packs) {
        this.source = Map.copyOf(source);
        this.loader = null;
        this.eagerPacks = Map.copyOf(packs);
        this.availableTags = this.eagerPacks.keySet();
        List<UiLanguage> options = new ArrayList<>();
        options.add(new UiLanguage("en", "English", "source", source.size(), source.size(), 0));
        this.eagerPacks.values().stream().sorted(Comparator.comparing(Pack::tag)).forEach(pack ->
                options.add(new UiLanguage(pack.tag(), pack.name(), pack.quality(), pack.translated(),
                        source.size(), pack.stale())));
        this.languages = List.copyOf(options);
    }

    private CatalogRepository(Map<String, Source> source, PackLoader loader) {
        this.source = Map.copyOf(source);
        this.loader = loader;
        this.eagerPacks = null;
        this.availableTags = Set.copyOf(loader.availableTags());
    }

    static CatalogRepository bundled() {
        return bundled(CatalogRepository.class.getClassLoader());
    }

    /** Host-only resource that marks the root of OpenGGF's own catalog; mods never ship it. */
    static final String HOST_MARKER = "openggf-host-catalog.list";
    static final String RAW_INDEX = "catalogs.list";
    static final String COMPACT_CATALOG = "catalogs.json";
    static final String COMPACT_INDEX = "catalogs.index.json";

    /**
     * Reads the host catalog only from the {@code i18n/} directory that holds {@link #HOST_MARKER}.
     * A mod project's {@code i18n/} tree (same layout, other messages) can come earlier on a
     * creator test, IDE or split classes/resources classpath, and must never shadow the host
     * catalog by name. The marker is a resource, not a class file, so DEX and native-image hosts
     * find it too. Prefers {@link #RAW_INDEX} when present for development builds, then
     * {@link #COMPACT_CATALOG} for distribution builds, then an unindexed {@code file:} directory
     * for IDE runs. With no marked root the host catalog is missing, which is an error.
     */
    static CatalogRepository bundled(ClassLoader loader) {
        return bundled(loader, false);
    }

    static CatalogRepository bundled(ClassLoader loader, boolean requirePacked) {
        try {
            java.net.URL marker = loader.getResource("i18n/" + HOST_MARKER);
            if (marker == null) throw new IOException("No OpenGGF host catalog (i18n/" + HOST_MARKER + ") on the classpath");
            String text = marker.toExternalForm();
            String base = text.substring(0, text.length() - HOST_MARKER.length());
            try (InputStream index = sibling(loader, base, RAW_INDEX)) {
                if (index != null) {
                    if (requirePacked) throw new IllegalStateException("Editable catalog index found in distribution");
                    return indexed(base, index);
                }
            }
            CompactCatalog.StreamOpener compactOpener = siblingOpener(loader, base, COMPACT_CATALOG);
            if (compactOpener != null) {
                CompactCatalog.StreamOpener indexOpener = siblingOpener(loader, base, COMPACT_INDEX);
                return openCompactLazy(compactOpener, indexOpener);
            }
            if (requirePacked) throw new IllegalStateException("Missing packaged i18n/" + COMPACT_CATALOG);
            return unindexedDirectory(marker);
        } catch (IOException e) { throw new UncheckedIOException("Unable to load UI catalogs", e); }
    }

    private static CatalogRepository openCompactLazy(CompactCatalog.StreamOpener compactOpener,
                                                     CompactCatalog.StreamOpener indexOpener) throws IOException {
        CompactCatalog.Index index = CompactCatalog.readIndex(compactOpener);
        Map<String, Source> source = Map.copyOf(index.source());
        Map<String, CompactCatalog.LocaleHeader> headers = Map.copyOf(index.locales());
        PackLoader packLoader = new PackLoader() {
            @Override
            public Set<String> availableTags() {
                return headers.keySet();
            }

            @Override
            public Map<String, Pack> loadChain(String tag) throws IOException {
                Set<String> needed = new LinkedHashSet<>();
                collectParents(tag, headers, needed);
                return CompactCatalog.loadLocales(compactOpener, source, needed);
            }

            @Override
            public List<UiLanguage> loadLanguages() throws IOException {
                if (indexOpener != null) {
                    try (InputStream in = indexOpener.open()) {
                        if (in != null) {
                            return CompactCatalog.decodeLanguageIndex(in);
                        }
                    }
                }
                return CompactCatalog.computeLanguages(compactOpener, source);
            }
        };
        return new CatalogRepository(source, packLoader);
    }

    private static void collectParents(String tag, Map<String, CompactCatalog.LocaleHeader> headers, Set<String> out) {
        if ("en".equals(tag) || !out.add(tag)) return;
        CompactCatalog.LocaleHeader header = headers.get(tag);
        if (header == null) throw new IllegalArgumentException("Missing fallback locale " + tag);
        for (String parent : header.parents()) {
            collectParents(parent, headers, out);
        }
    }

    private static CompactCatalog.StreamOpener siblingOpener(ClassLoader loader, String base, String name) throws IOException {
        try (InputStream probe = sibling(loader, base, name)) {
            if (probe == null) return null;
        }
        return () -> {
            InputStream stream = sibling(loader, base, name);
            if (stream == null) throw new IOException("Missing catalog resource: i18n/" + name);
            return stream;
        };
    }

    private static InputStream sibling(ClassLoader loader, String base, String name) throws IOException {
        String url = base + name;
        // File and jar roots can be opened directly even on marker-only class loaders.
        // For other protocols (native image, DEX), use the loader's own URL handler.
        if (url.startsWith("file:") || url.startsWith("jar:")) {
            try { return java.net.URI.create(url).toURL().openStream(); }
            catch (java.io.FileNotFoundException | java.nio.file.NoSuchFileException absent) { return null; }
        }
        for (var resources = loader.getResources("i18n/" + name); resources.hasMoreElements();) {
            var resource = resources.nextElement();
            if (url.equals(resource.toExternalForm())) return resource.openStream();
        }
        return null;
    }

    private static CatalogRepository indexed(String base, InputStream index) throws IOException {
        var names = decodeUtf8(index.readAllBytes()).lines()
                .map(item -> item.strip().replace('\\', '/')).toList();
        return openRawLazy(names, name -> readUrlJson(base, name));
    }

    @FunctionalInterface
    private interface DocumentReader {
        JsonNode read(String name) throws IOException;
    }

    private static CatalogRepository openRawLazy(List<String> names, DocumentReader reader) throws IOException {
        List<String> sourceNames = new ArrayList<>();
        Map<String, String> localePaths = new LinkedHashMap<>();
        for (String name : names) {
            if (name.isEmpty()) continue;
            if (!(name.startsWith("source/") || name.startsWith("locales/")) || name.contains(".."))
                throw new IOException("Invalid catalog index entry: " + name);
            if (name.startsWith("source/")) {
                sourceNames.add(name);
            } else {
                if (!name.endsWith(".arb")) throw new IOException("Invalid catalog index entry: " + name);
                String rawTag = name.substring("locales/".length(), name.length() - ".arb".length());
                String tag = canonicalTag(rawTag);
                if (tag.equals("en") || !name.equals("locales/" + tag + ".arb")) {
                    throw new IllegalArgumentException("Locale tag must match filename: " + name);
                }
                if (localePaths.putIfAbsent(tag, name) != null) {
                    throw new IllegalArgumentException("Duplicate locale " + tag);
                }
            }
        }
        Collections.sort(sourceNames);
        Map<String, Source> source = new LinkedHashMap<>();
        MessageDigest digest = sha256();
        for (String name : sourceNames) {
            JsonNode document = reader.read(name);
            addSourceDocument(name, document, source, digest);
        }
        if (source.isEmpty()) throw new IllegalArgumentException("No English source messages");
        Map<String, Source> frozenSource = Map.copyOf(source);
        Map<String, String> frozenLocalePaths = Map.copyOf(localePaths);

        PackLoader packLoader = new PackLoader() {
            @Override
            public Set<String> availableTags() {
                return frozenLocalePaths.keySet();
            }

            @Override
            public Map<String, Pack> loadChain(String tag) throws IOException {
                Map<String, Pack> chain = new LinkedHashMap<>();
                MessageDigest localDigest = sha256();
                loadRecursive(tag, chain, new HashSet<>(), localDigest);
                return chain;
            }

            private void loadRecursive(String tag, Map<String, Pack> chain, Set<String> visiting,
                                       MessageDigest localDigest) throws IOException {
                if ("en".equals(tag)) return;
                if (!visiting.add(tag)) throw new IllegalArgumentException("Locale fallback cycle: " + visiting);
                Pack pack = chain.get(tag);
                if (pack == null) {
                    String path = frozenLocalePaths.get(tag);
                    if (path == null) throw new IllegalArgumentException("Missing fallback locale " + tag);
                    JsonNode document = reader.read(path);
                    addPack(path, document, frozenSource, chain, localDigest);
                    pack = chain.get(tag);
                }
                for (String parent : pack.parents()) {
                    if (!parent.equals("en") && (!Locale.forLanguageTag(parent).getLanguage().equals(
                            Locale.forLanguageTag(tag).getLanguage()) || !script(parent).equals(script(tag)))) {
                        throw new IllegalArgumentException("Fallback crosses language/script: " + tag + " -> " + parent);
                    }
                    loadRecursive(parent, chain, new HashSet<>(visiting), localDigest);
                }
            }

            @Override
            public List<UiLanguage> loadLanguages() throws IOException {
                List<UiLanguage> options = new ArrayList<>();
                options.add(new UiLanguage("en", "English", "source", frozenSource.size(), frozenSource.size(), 0));
                MessageDigest localDigest = sha256();
                List<String> sortedTags = new ArrayList<>(frozenLocalePaths.keySet());
                Collections.sort(sortedTags);
                for (String tag : sortedTags) {
                    String path = frozenLocalePaths.get(tag);
                    JsonNode document = reader.read(path);
                    options.add(summarizeLocaleDocument(path, document, frozenSource, localDigest));
                }
                return List.copyOf(options);
            }
        };
        return new CatalogRepository(frozenSource, packLoader);
    }

    private static JsonNode readUrlJson(String base, String name) throws IOException {
        InputStream opened;
        try { opened = java.net.URI.create(base + name).toURL().openStream(); }
        catch (java.io.FileNotFoundException | java.nio.file.NoSuchFileException missing) {
            throw new IOException("Missing catalog: " + name, missing);
        }
        try (var reader = new BufferedReader(new InputStreamReader(opened, StandardCharsets.UTF_8.newDecoder()), 16384);
             var parser = JSON.createParser(reader)) {
            return readObject(name, parser);
        }
    }

    private static JsonNode readFileJson(Path root, String name) throws IOException {
        // Resolve literal filenames here. A '%' or '#' in a source filename isn't URL syntax.
        try (var reader = Files.newBufferedReader(root.resolve(name));
             var parser = JSON.createParser(reader)) {
            JsonNode node = readObject(name, parser);
            // Jackson stops at the closing brace. Keep the old whole-file UTF-8 check even
            // when trailing whitespace extends beyond the reader's last decoded buffer.
            reader.skip(Long.MAX_VALUE);
            return node;
        }
    }

    private static JsonNode readObject(String name, JsonParser parser) throws IOException {
        try {
            JsonNode node = JSON.readTree(parser);
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException("Catalog must be an object: " + name);
            }
            return node;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid JSON catalog " + name, e);
        }
    }

    static CatalogRepository fromCompactJson(String json) {
        return fromParsedDocuments(CompactCatalog.decode(json), null);
    }

    private static String decodeUtf8(byte[] bytes) throws IOException {
        return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    }

    /**
     * IDE launches skip Maven's index generation. Discover only names under the host marker.
     * As with the generated index, malformed locale JSON fails on selection or listing.
     * Selection and full audits also validate patterns and parent chains.
     */
    private static CatalogRepository unindexedDirectory(java.net.URL marker) throws IOException {
        if (!"file".equals(marker.getProtocol()))
            throw new IOException("Missing generated i18n/" + RAW_INDEX + " or i18n/" + COMPACT_CATALOG + "; run Maven compile");
        try {
            Path root = Path.of(marker.toURI()).getParent();
            List<String> names;
            try (var files = Files.walk(root)) {
                names = files.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".arb"))
                        .map(p -> root.relativize(p).toString().replace(java.io.File.separatorChar, '/')).toList();
            }
            return openRawLazy(names, name -> readFileJson(root, name));
        } catch (java.net.URISyntaxException e) { throw new IOException(e); }
    }

    static CatalogRepository directory(Path root) throws IOException {
        return fromDocuments(readDirectoryDocuments(root));
    }

    static Map<String, String> readDirectoryDocuments(Path root) throws IOException {
        Map<String, String> documents = new TreeMap<>();
        try (var files = Files.walk(root)) {
            for (Path path : files.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".arb")).sorted().toList())
                documents.put(root.relativize(path).toString().replace('\\', '/'), Files.readString(path));
        }
        return documents;
    }

    static CatalogRepository fromDocuments(Map<String, String> documents) {
        return fromDocuments(documents, null);
    }

    /**
     * With a {@code rejected} sink, a broken locale document (or one whose fallback chain is broken)
     * is reported and left out, so the rest still load; English source errors always throw.
     * Without a sink every error throws, as the bundled host catalogs require.
     */
    static CatalogRepository fromDocuments(Map<String, String> documents,
                                           java.util.function.Consumer<String> rejected) {
        return fromParsedDocuments(parseDocuments(documents, rejected), rejected);
    }

    static Map<String, JsonNode> parseDocuments(Map<String, String> documents,
                                                java.util.function.Consumer<String> rejected) {
        Map<String, JsonNode> parsed = new TreeMap<>();
        documents.forEach((path, document) -> {
            try {
                JsonNode node = JSON.readTree(document);
                if (node == null || !node.isObject()) throw new IllegalArgumentException("Catalog must be an object: " + path);
                parsed.put(path, node);
            } catch (IOException | IllegalArgumentException e) {
                IllegalArgumentException failure = e instanceof IllegalArgumentException invalid ? invalid
                        : new IllegalArgumentException("Invalid JSON catalog " + path, e);
                if (rejected == null || !path.startsWith("locales/")) throw failure;
                rejected.accept(failure.getMessage());
            }
        });
        return parsed;
    }

    static CatalogRepository fromParsedDocuments(Map<String, JsonNode> parsed,
                                                 java.util.function.Consumer<String> rejected) {
        Map<String, Source> source = new LinkedHashMap<>();
        MessageDigest digest = sha256();
        parsed.forEach((path, document) -> {
            if (!path.startsWith("source/")) return;
            addSourceDocument(path, document, source, digest);
        });
        if (source.isEmpty()) throw new IllegalArgumentException("No English source messages");
        Map<String, Pack> packs = new LinkedHashMap<>();
        parsed.forEach((path, document) -> {
            if (!path.startsWith("locales/")) return;
            try {
                addPack(path, document, source, packs, digest);
            } catch (IllegalArgumentException e) {
                if (rejected == null) throw e;
                String message = String.valueOf(e.getMessage());
                rejected.accept(message.startsWith(path) ? message : path + ": " + message);
            }
        });
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Pack pack : List.copyOf(packs.values())) {
                try {
                    validateParents(pack.tag(),
                            tag -> packs.containsKey(tag) ? packs.get(tag).parents() : null, new HashSet<>());
                } catch (IllegalArgumentException e) {
                    if (rejected == null) throw e;
                    rejected.accept("locales/" + pack.tag() + ".arb: " + e.getMessage());
                    packs.remove(pack.tag());
                    changed = true;
                }
            }
        }
        return new CatalogRepository(source, packs);
    }

    static void addSourceDocument(String path, JsonNode document, Map<String, Source> source, MessageDigest digest) {
        if (!document.path("@@locale").asText().equals("en"))
            throw new IllegalArgumentException("Source must be English: " + path);
        document.fields().forEachRemaining(entry -> {
            String id = entry.getKey();
            if (id.startsWith("@")) return;
            requireMessage(id, entry.getValue());
            JsonNode metadata = document.path("@" + id);
            String pattern = entry.getValue().asText();
            CatalogPattern compiled = checkedPattern(path, id, pattern, metadata, ULocale.ENGLISH, null);
            boolean critical = metadata.path("x-openggf").path("critical").asBoolean(false);
            Source old = source.putIfAbsent(id, new Source(pattern, critical, fingerprint(pattern, metadata, digest), compiled));
            if (old != null) throw new IllegalArgumentException("Duplicate source message " + id);
        });
    }

    private static void addPack(String path, JsonNode document, Map<String, Source> source,
                                Map<String, Pack> packs, MessageDigest digest) {
        String tag = canonicalTag(document.path("@@locale").asText());
        if (tag.equals("en") || !path.equals("locales/" + tag + ".arb"))
            throw new IllegalArgumentException("Locale tag must match filename: " + path);
        List<String> parents = new ArrayList<>();
        JsonNode parentNode = document.path("@@parents");
        if (!parentNode.isMissingNode() && !parentNode.isArray()) throw new IllegalArgumentException("@@parents must be an array: " + path);
        parentNode.forEach(parent -> parents.add(canonicalTag(parent.asText())));
        if (!parents.contains("en")) parents.add("en");
        ULocale uLocale = ULocale.forLanguageTag(tag);
        Map<String, CatalogPattern> messages = new LinkedHashMap<>();
        int[] stale = {0}, translated = {0};
        document.fields().forEachRemaining(entry -> {
            String id = entry.getKey();
            if (id.startsWith("@")) return;
            Source original = source.get(id);
            if (original == null) throw new IllegalArgumentException("Unknown message " + id + " in " + path);
            requireMessage(id, entry.getValue());
            String pattern = entry.getValue().asText();
            if (pattern.isEmpty()) return;
            CatalogPattern compiled = checkedPattern(path, id, pattern, EMPTY_METADATA,
                    uLocale, original.compiled().arguments());
            try { compiled.validateTranslationOf(original.compiled()); }
            catch (IllegalArgumentException e) { throw new IllegalArgumentException(path + ": " + id + ": " + e.getMessage(), e); }
            JsonNode stamp = document.path("@" + id).path("x-openggf");
            if (!original.hash().equals(stamp.path("sourceHash").asText())) { stale[0]++; return; }
            boolean reviewed = stamp.path("reviewed").asBoolean(false)
                    && hash(pattern, digest).equals(stamp.path("translationHash").asText());
            if (original.critical() && !reviewed) return;
            // The same words as in English ("{name} {level}") still take this language's number
            // format and text direction, and win over a parent locale. They do not count as coverage.
            messages.put(id, compiled);
            if (!pattern.equals(original.pattern())) translated[0]++;
        });
        Pack pack = new Pack(tag, document.path("@@name").asText(tag),
                document.path("@@quality").asText("community draft"), List.copyOf(parents), Map.copyOf(messages),
                translated[0], stale[0]);
        if (packs.putIfAbsent(tag, pack) != null) throw new IllegalArgumentException("Duplicate locale " + tag);
    }

    private static UiLanguage summarizeLocaleDocument(String path, JsonNode document,
                                                      Map<String, Source> source, MessageDigest digest) {
        String tag = canonicalTag(document.path("@@locale").asText());
        if (tag.equals("en") || !path.equals("locales/" + tag + ".arb"))
            throw new IllegalArgumentException("Locale tag must match filename: " + path);
        int[] stale = {0}, translated = {0};
        document.fields().forEachRemaining(entry -> {
            String id = entry.getKey();
            if (id.startsWith("@")) return;
            Source original = source.get(id);
            if (original == null) throw new IllegalArgumentException("Unknown message " + id + " in " + path);
            requireMessage(id, entry.getValue());
            String pattern = entry.getValue().asText();
            if (pattern.isEmpty()) return;
            JsonNode stamp = document.path("@" + id).path("x-openggf");
            if (!original.hash().equals(stamp.path("sourceHash").asText())) { stale[0]++; return; }
            boolean reviewed = stamp.path("reviewed").asBoolean(false)
                    && hash(pattern, digest).equals(stamp.path("translationHash").asText());
            if (original.critical() && !reviewed) return;
            if (!pattern.equals(original.pattern())) translated[0]++;
        });
        return new UiLanguage(tag, document.path("@@name").asText(tag),
                document.path("@@quality").asText("community draft"),
                translated[0], source.size(), stale[0]);
    }

    private static void requireMessage(String id, JsonNode value) {
        if (!isValidMessageId(id) || !value.isTextual()) throw new IllegalArgumentException("Invalid message " + id);
    }

    static boolean isValidMessageId(String id) {
        int len = id.length();
        if (len == 0) return false;
        char first = id.charAt(0);
        if (!((first >= 'A' && first <= 'Z') || (first >= 'a' && first <= 'z'))) return false;
        for (int i = 1; i < len; i++) {
            char c = id.charAt(i);
            if (!((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9') || c == '_' || c == '.' || c == '-')) {
                return false;
            }
        }
        return true;
    }

    static CatalogPattern checkedPattern(String path, String id, String pattern, JsonNode metadata,
                                         ULocale locale, Map<String, CatalogPattern.Kind> contract) {
        try { return new CatalogPattern(pattern, metadata, locale, contract); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException(path + ": " + id + ": " + e.getMessage(), e); }
    }

    static void validateParents(String tag, Function<String, List<String>> parentsOf, Set<String> seen) {
        if (tag.equals("en")) return;
        if (!seen.add(tag)) throw new IllegalArgumentException("Locale fallback cycle: " + seen);
        List<String> parents = parentsOf.apply(tag);
        if (parents == null) throw new IllegalArgumentException("Missing fallback locale " + tag);
        for (String parent : parents) {
            if (!parent.equals("en") && (!Locale.forLanguageTag(parent).getLanguage().equals(
                    Locale.forLanguageTag(tag).getLanguage()) || !script(parent).equals(script(tag))))
                throw new IllegalArgumentException("Fallback crosses language/script: " + tag + " -> " + parent);
            validateParents(parent, parentsOf, new HashSet<>(seen));
        }
    }

    LocaleView view(String requested, long revision) {
        String tag = negotiate(requested);
        if (tag.equals("en")) {
            Map<String, CatalogPattern> resolved = new LinkedHashMap<>(source.size() * 2);
            source.forEach((id, original) -> resolved.put(id, original.compiled()));
            return new LocaleView(Locale.ENGLISH, revision, resolved);
        }
        Map<String, Pack> activePacks = packsFor(tag);
        Map<String, CatalogPattern> resolved = new LinkedHashMap<>(source.size() * 2);
        source.forEach((id, original) -> resolved.put(id, resolve(tag, id, activePacks)));
        return new LocaleView(Locale.forLanguageTag(tag), revision, resolved);
    }

    private Map<String, Pack> packsFor(String tag) {
        if (eagerPacks != null) return eagerPacks;
        synchronized (this) {
            if (cachedPacks.containsKey(tag)) return cachedPacks;
            try {
                Map<String, Pack> loaded = Map.copyOf(loader.loadChain(tag));
                if (!loaded.containsKey(tag)) {
                    throw new IllegalStateException("Failed to load locale " + tag);
                }
                cachedPacks = loaded;
                return loaded;
            } catch (IOException e) {
                throw new UncheckedIOException("Unable to load UI locale " + tag, e);
            }
        }
    }

    /** Loads and validates every available locale; used by offline catalog validation tools. */
    void validateAll() {
        if (loader == null) return;
        for (String tag : availableTags) {
            packsFor(tag);
        }
    }

    /** Number of non-English locale packs currently held in memory (for lazy-loading tests). */
    synchronized int loadedPackCount() {
        return eagerPacks != null ? eagerPacks.size() : cachedPacks.size();
    }

    /** Package-private check for {@link CatalogTool#checkPackaged}: loads a pack directly to verify index counts. */
    Pack loadPackForAudit(String tag) {
        return packsFor(tag).get(tag);
    }

    private CatalogPattern resolve(String tag, String id, Map<String, Pack> activePacks) {
        if (tag.equals("en")) return source.get(id).compiled();
        Pack pack = activePacks.get(tag);
        CatalogPattern local = pack.messages().get(id);
        if (local != null) return local;
        for (String parent : pack.parents()) {
            if (!parent.equals("en") && hasMessage(parent, id, activePacks)) return resolve(parent, id, activePacks);
        }
        return source.get(id).compiled();
    }

    private boolean hasMessage(String tag, String id, Map<String, Pack> activePacks) {
        if (tag.equals("en")) return true;
        Pack pack = activePacks.get(tag);
        return pack.messages().containsKey(id)
                || pack.parents().stream().filter(p -> !p.equals("en")).anyMatch(p -> hasMessage(p, id, activePacks));
    }

    private String negotiate(String requested) {
        return negotiate(requested, availableTags);
    }

    static String negotiate(String requested, Collection<String> availableTags) {
        String tag;
        try { tag = canonicalTag(requested); } catch (IllegalArgumentException e) { return "en"; }
        if (tag.equals("en") || availableTags.contains(tag)) return tag;
        ULocale wanted = ULocale.forLanguageTag(tag);
        String wantedScript = script(tag);
        List<ULocale> candidates = availableTags.stream()
                .filter(candidate -> Locale.forLanguageTag(candidate).getLanguage().equals(wanted.getLanguage()))
                .filter(candidate -> script(candidate).equals(wantedScript))
                .sorted().map(ULocale::forLanguageTag).toList();
        if (candidates.isEmpty()) return "en";
        return LocaleMatcher.builder().setSupportedULocales(candidates).build().getBestMatch(wanted).toLanguageTag();
    }

    static String canonicalTag(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing language tag");
        Locale locale;
        try { locale = new Locale.Builder().setLanguageTag(value.strip()).build(); }
        catch (IllformedLocaleException e) { throw new IllegalArgumentException("Invalid language tag: " + value, e); }
        if (locale.getLanguage().isEmpty() || locale.hasExtensions() || locale.getLanguage().equals("und"))
            throw new IllegalArgumentException("Unsupported language tag: " + value);
        return locale.toLanguageTag();
    }

    static String script(String tag) { return ULocale.addLikelySubtags(ULocale.forLanguageTag(tag)).getScript(); }
    String sourceHash(String id) {
        Source item = source.get(id);
        if (item == null) throw new IllegalArgumentException("Unknown message " + id);
        return item.hash();
    }
    Set<String> ids() { return source.keySet(); }
    Map<String, CatalogPattern.Kind> contract(String id) { return source.get(id).compiled().arguments(); }

    List<UiLanguage> languages() {
        List<UiLanguage> current = languages;
        if (current != null) return current;
        synchronized (this) {
            if (languages != null) return languages;
            try {
                languages = List.copyOf(loader.loadLanguages());
                return languages;
            } catch (IOException e) {
                throw new UncheckedIOException("Unable to load UI language list", e);
            }
        }
    }

    static String fingerprint(String pattern, JsonNode metadata) {
        return fingerprint(pattern, metadata, sha256());
    }

    static String fingerprint(String pattern, JsonNode metadata, MessageDigest digest) {
        List<String> parts = new ArrayList<>();
        metadata.path("placeholders").fields().forEachRemaining(e -> parts.add(e.getKey() + ":" + e.getValue().path("type").asText("String")));
        parts.sort(String::compareTo);
        return hash(pattern + "\n" + metadata.path("description").asText() + "\n" + String.join("\n", parts), digest);
    }

    static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    static String hash(String text) {
        return hash(text, sha256());
    }

    static String hash(String text, MessageDigest digest) {
        digest.reset();
        return HexBytes.format(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
