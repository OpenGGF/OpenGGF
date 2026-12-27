package com.openggf.i18n;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ibm.icu.util.ULocale;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Lossless distribution format for the host catalog. English documents are unchanged.
 * Each column is [message ID, optional shared metadata]. A locale stores one string
 * (or null for a missing message) per column, plus its original headers and any
 * metadata that differs. The ordinary ARB validator owns all message semantics.
 */
final class CompactCatalog {
    @FunctionalInterface
    interface StreamOpener {
        InputStream open() throws IOException;
    }

    record Stamp(String sourceHash, boolean reviewed, String translationHash) {
        static final Stamp EMPTY = new Stamp("", false, "");
    }

    record LocaleHeader(String tag, String path, String name, String quality, List<String> parents) { }

    record Index(Map<String, CatalogRepository.Source> source, Map<String, LocaleHeader> locales) { }

    private CompactCatalog() { }

    static byte[] encode(Map<String, JsonNode> documents) throws IOException {
        ObjectNode root = CatalogRepository.JSON.createObjectNode().put("version", 1);
        ObjectNode sources = root.putObject("sources");
        Map<String, JsonNode> locales = new TreeMap<>();
        new TreeMap<>(documents).forEach((path, document) -> {
            if (path.startsWith("source/")) sources.set(path, document);
            else if (path.startsWith("locales/")) locales.put(path, document);
            else throw new IllegalArgumentException("Unexpected catalog path: " + path);
        });

        List<String> ids = messageIds(sources);
        ArrayNode columns = root.putArray("columns");
        for (String id : ids) {
            ArrayNode column = columns.addArray().add(id);
            JsonNode shared = sharedMetadata(id, locales.values());
            if (shared != null) column.add(shared);
        }
        ObjectNode translations = root.putObject("locales");
        locales.forEach((path, document) -> {
            ObjectNode locale = translations.putObject(path);
            ObjectNode attributes = locale.putObject("attributes");
            document.properties().forEach(entry -> {
                if (entry.getKey().startsWith("@")) attributes.set(entry.getKey(), entry.getValue());
            });
            ArrayNode values = locale.putArray("values");
            for (int i = 0; i < ids.size(); i++) {
                String id = ids.get(i);
                values.add(document.get(id));
                String key = "@" + id;
                if (document.has(id) && Objects.equals(attributes.get(key), columns.get(i).get(1)))
                    attributes.remove(key);
            }
        });
        return CatalogRepository.JSON.writeValueAsBytes(root);
    }

    static byte[] encodeLanguageIndex(List<UiLanguage> languages) throws IOException {
        ObjectNode root = CatalogRepository.JSON.createObjectNode().put("version", 1);
        ArrayNode items = root.putArray("languages");
        for (UiLanguage language : languages) {
            items.addObject()
                    .put("tag", language.tag())
                    .put("name", language.name())
                    .put("quality", language.quality())
                    .put("translated", language.translated())
                    .put("total", language.total())
                    .put("stale", language.stale());
        }
        return CatalogRepository.JSON.writeValueAsBytes(root);
    }

    static List<UiLanguage> decodeLanguageIndex(InputStream input) throws IOException {
        try (var reader = strictUtf8Reader(input)) {
            JsonNode root = CatalogRepository.JSON.reader()
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(reader);
            if (root == null || !root.isObject() || root.size() != 2
                    || !root.path("version").isInt() || root.get("version").intValue() != 1
                    || !root.path("languages").isArray()) {
                throw new IllegalArgumentException("Invalid compact catalog language index");
            }
            List<UiLanguage> result = new ArrayList<>();
            for (JsonNode entry : root.get("languages")) {
                if (!entry.isObject() || !entry.path("tag").isTextual() || !entry.path("name").isTextual()
                        || !entry.path("quality").isTextual() || !entry.path("translated").isInt()
                        || !entry.path("total").isInt() || !entry.path("stale").isInt()) {
                    throw new IllegalArgumentException("Invalid compact catalog language index entry");
                }
                result.add(new UiLanguage(
                        entry.get("tag").asText(),
                        entry.get("name").asText(),
                        entry.get("quality").asText(),
                        entry.get("translated").intValue(),
                        entry.get("total").intValue(),
                        entry.get("stale").intValue()));
            }
            return List.copyOf(result);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid compact catalog language index", e);
        }
    }

    // Share the most frequent stamp. A missing @id must remain distinct from an
    // explicit JSON null, so keep all stamps local if a translation has none.
    private static JsonNode sharedMetadata(String id, Collection<JsonNode> locales) {
        Map<JsonNode, Integer> counts = new LinkedHashMap<>();
        for (JsonNode locale : locales) {
            if (!locale.has(id)) continue;
            JsonNode metadata = locale.get("@" + id);
            if (metadata == null) return null;
            counts.merge(metadata, 1, Integer::sum);
        }
        return counts.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse(null);
    }

    static Map<String, JsonNode> decode(String json) {
        JsonNode root;
        try {
            root = CatalogRepository.JSON.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(json);
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid compact catalog JSON", e);
        }
        if (root == null || !root.isObject() || root.size() != 4 || !root.path("version").isInt()
                || root.get("version").intValue() != 1 || !root.path("sources").isObject()
                || !root.path("columns").isArray() || !root.path("locales").isObject())
            throw new IllegalArgumentException("Invalid or unsupported compact catalog");

        Map<String, JsonNode> documents = new TreeMap<>();
        JsonNode sources = root.get("sources");
        for (var entry : sources.properties()) {
            checkDocument(entry, "source/");
            documents.put(entry.getKey(), entry.getValue());
        }
        List<String> ids = messageIds(sources);
        JsonNode columns = root.get("columns");
        if (ids.isEmpty() || columns.size() != ids.size())
            throw new IllegalArgumentException("Compact catalog columns differ from English messages");
        for (int i = 0; i < ids.size(); i++) {
            JsonNode column = columns.get(i);
            if (!column.isArray() || column.size() > 2 || !ids.get(i).equals(column.path(0).textValue()))
                throw new IllegalArgumentException("Invalid compact catalog column for " + ids.get(i));
        }
        for (var entry : root.get("locales").properties()) {
            checkDocument(entry, "locales/");
            JsonNode locale = entry.getValue();
            JsonNode values = locale.path("values");
            if (locale.size() != 2 || !values.isArray() || values.size() != ids.size()
                    || !(locale.get("attributes") instanceof ObjectNode document))
                throw new IllegalArgumentException("Invalid compact locale: " + entry.getKey());
            if (document.properties().stream().anyMatch(field -> !field.getKey().startsWith("@")))
                throw new IllegalArgumentException("Unexpected message in locale attributes: " + entry.getKey());
            for (int i = 0; i < ids.size(); i++) {
                JsonNode value = values.get(i);
                if (value.isNull()) continue;
                String id = ids.get(i);
                if (!value.isTextual()) throw new IllegalArgumentException("Invalid translation: " + id);
                document.set(id, value);
                JsonNode shared = columns.get(i).get(1);
                if (shared != null && !document.has("@" + id)) document.set("@" + id, shared);
            }
            documents.put(entry.getKey(), document);
        }
        return documents;
    }

    /**
     * Streams only the English source documents and locale headers from {@code catalogs.json},
     * skipping {@code columns} and every locale's {@code values} array without building tree nodes.
     */
    static Index readIndex(StreamOpener opener) throws IOException {
        Map<String, CatalogRepository.Source> source = new LinkedHashMap<>();
        Map<String, LocaleHeader> locales = new LinkedHashMap<>();
        MessageDigest digest = CatalogRepository.sha256();
        boolean sawVersion = false, sawSources = false, sawColumns = false, sawLocales = false;
        try (var reader = strictUtf8Reader(opener.open());
             JsonParser parser = CatalogRepository.JSON.getFactory().createParser(reader)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IllegalArgumentException("Invalid or unsupported compact catalog");
            }
            while (parser.nextToken() != JsonToken.END_OBJECT) {
                String field = parser.currentName();
                JsonToken valueToken = parser.nextToken();
                switch (field) {
                    case "version" -> {
                        if (valueToken != JsonToken.VALUE_NUMBER_INT || parser.getIntValue() != 1) {
                            throw new IllegalArgumentException("Invalid or unsupported compact catalog");
                        }
                        sawVersion = true;
                    }
                    case "sources" -> {
                        if (valueToken != JsonToken.START_OBJECT) {
                            throw new IllegalArgumentException("Invalid or unsupported compact catalog");
                        }
                        while (parser.nextToken() != JsonToken.END_OBJECT) {
                            String path = parser.currentName();
                            checkDocumentPath(path, "source/");
                            if (parser.nextToken() != JsonToken.START_OBJECT) {
                                throw new IllegalArgumentException("Invalid compact catalog document: " + path);
                            }
                            JsonNode document = CatalogRepository.JSON.readTree(parser);
                            CatalogRepository.addSourceDocument(path, document, source, digest);
                        }
                        sawSources = true;
                    }
                    case "columns" -> {
                        if (valueToken != JsonToken.START_ARRAY) {
                            throw new IllegalArgumentException("Invalid or unsupported compact catalog");
                        }
                        parser.skipChildren();
                        sawColumns = true;
                    }
                    case "locales" -> {
                        if (valueToken != JsonToken.START_OBJECT) {
                            throw new IllegalArgumentException("Invalid or unsupported compact catalog");
                        }
                        while (parser.nextToken() != JsonToken.END_OBJECT) {
                            String path = parser.currentName();
                            checkDocumentPath(path, "locales/");
                            if (parser.nextToken() != JsonToken.START_OBJECT) {
                                throw new IllegalArgumentException("Invalid compact catalog document: " + path);
                            }
                            LocaleHeader header = readLocaleHeaderSkippingValues(parser, path);
                            if (locales.putIfAbsent(header.tag(), header) != null) {
                                throw new IllegalArgumentException("Duplicate locale " + header.tag());
                            }
                        }
                        sawLocales = true;
                    }
                    default -> throw new IllegalArgumentException("Invalid or unsupported compact catalog");
                }
            }
            if (parser.nextToken() != null) {
                throw new IllegalArgumentException("Invalid compact catalog JSON");
            }
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid compact catalog JSON", e);
        }
        if (!sawVersion || !sawSources || !sawColumns || !sawLocales) {
            throw new IllegalArgumentException("Invalid or unsupported compact catalog");
        }
        if (source.isEmpty()) {
            throw new IllegalArgumentException("No English source messages");
        }
        for (LocaleHeader header : locales.values()) {
            CatalogRepository.validateParents(header.tag(),
                    tag -> locales.containsKey(tag) ? locales.get(tag).parents() : null, new HashSet<>());
        }
        return new Index(source, locales);
    }

    /**
     * Loads and validates only the requested locale tags (typically the active locale and its
     * {@code @@parents} chain) in a single streaming pass over {@code catalogs.json}.
     */
    static Map<String, CatalogRepository.Pack> loadLocales(StreamOpener opener,
                                                           Map<String, CatalogRepository.Source> source,
                                                           Set<String> neededTags) throws IOException {
        Map<String, CatalogRepository.Pack> loaded = new LinkedHashMap<>();
        MessageDigest digest = CatalogRepository.sha256();
        String[] colIds = null;
        Stamp[] colStamps = null;
        try (var reader = strictUtf8Reader(opener.open());
             JsonParser parser = CatalogRepository.JSON.getFactory().createParser(reader)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IllegalArgumentException("Invalid or unsupported compact catalog");
            }
            while (parser.nextToken() != JsonToken.END_OBJECT) {
                String field = parser.currentName();
                JsonToken valueToken = parser.nextToken();
                switch (field) {
                    case "version", "sources" -> parser.skipChildren();
                    case "columns" -> {
                        if (valueToken != JsonToken.START_ARRAY) {
                            throw new IllegalArgumentException("Invalid or unsupported compact catalog");
                        }
                        List<String> idList = new ArrayList<>(source.size());
                        List<Stamp> stampList = new ArrayList<>(source.size());
                        readColumns(parser, source, idList, stampList);
                        colIds = idList.toArray(String[]::new);
                        colStamps = stampList.toArray(Stamp[]::new);
                    }
                    case "locales" -> {
                        if (valueToken != JsonToken.START_OBJECT || colIds == null) {
                            throw new IllegalArgumentException("Invalid or unsupported compact catalog");
                        }
                        while (parser.nextToken() != JsonToken.END_OBJECT) {
                            String path = parser.currentName();
                            checkDocumentPath(path, "locales/");
                            if (parser.nextToken() != JsonToken.START_OBJECT) {
                                throw new IllegalArgumentException("Invalid compact catalog document: " + path);
                            }
                            String pathTag = path.substring("locales/".length(), path.length() - ".arb".length());
                            if (!neededTags.contains(pathTag)) {
                                parser.skipChildren();
                                continue;
                            }
                            CatalogRepository.Pack pack = readLocalePack(parser, path, source, colIds, colStamps, digest);
                            loaded.put(pack.tag(), pack);
                        }
                    }
                    default -> throw new IllegalArgumentException("Invalid or unsupported compact catalog");
                }
            }
            if (parser.nextToken() != null) {
                throw new IllegalArgumentException("Invalid compact catalog JSON");
            }
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid compact catalog JSON", e);
        }
        return loaded;
    }

    /**
     * Fallback language-list summary computed directly from {@code catalogs.json} without compiling
     * ICU patterns or retaining any translated message maps.
     */
    static List<UiLanguage> computeLanguages(StreamOpener opener,
                                             Map<String, CatalogRepository.Source> source) throws IOException {
        List<UiLanguage> options = new ArrayList<>();
        options.add(new UiLanguage("en", "English", "source", source.size(), source.size(), 0));
        Map<String, UiLanguage> byTag = new TreeMap<>();
        MessageDigest digest = CatalogRepository.sha256();
        String[] colIds = null;
        Stamp[] colStamps = null;
        try (var reader = strictUtf8Reader(opener.open());
             JsonParser parser = CatalogRepository.JSON.getFactory().createParser(reader)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IllegalArgumentException("Invalid or unsupported compact catalog");
            }
            while (parser.nextToken() != JsonToken.END_OBJECT) {
                String field = parser.currentName();
                JsonToken valueToken = parser.nextToken();
                switch (field) {
                    case "version", "sources" -> parser.skipChildren();
                    case "columns" -> {
                        if (valueToken != JsonToken.START_ARRAY) {
                            throw new IllegalArgumentException("Invalid or unsupported compact catalog");
                        }
                        List<String> idList = new ArrayList<>(source.size());
                        List<Stamp> stampList = new ArrayList<>(source.size());
                        readColumns(parser, source, idList, stampList);
                        colIds = idList.toArray(String[]::new);
                        colStamps = stampList.toArray(Stamp[]::new);
                    }
                    case "locales" -> {
                        if (valueToken != JsonToken.START_OBJECT || colIds == null) {
                            throw new IllegalArgumentException("Invalid or unsupported compact catalog");
                        }
                        while (parser.nextToken() != JsonToken.END_OBJECT) {
                            String path = parser.currentName();
                            checkDocumentPath(path, "locales/");
                            if (parser.nextToken() != JsonToken.START_OBJECT) {
                                throw new IllegalArgumentException("Invalid compact catalog document: " + path);
                            }
                            UiLanguage lang = countLocaleLanguage(parser, path, source, colIds, colStamps, digest);
                            byTag.put(lang.tag(), lang);
                        }
                    }
                    default -> throw new IllegalArgumentException("Invalid or unsupported compact catalog");
                }
            }
            if (parser.nextToken() != null) {
                throw new IllegalArgumentException("Invalid compact catalog JSON");
            }
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid compact catalog JSON", e);
        }
        options.addAll(byTag.values());
        return List.copyOf(options);
    }

    private static void readColumns(JsonParser parser, Map<String, CatalogRepository.Source> source,
                                    List<String> idList, List<Stamp> stampList) throws IOException {
        Set<String> expectedIds = new TreeSet<>(source.keySet());
        Iterator<String> expectedIter = expectedIds.iterator();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            if (parser.currentToken() != JsonToken.START_ARRAY || !expectedIter.hasNext()) {
                throw new IllegalArgumentException("Compact catalog columns differ from English messages");
            }
            String expectedId = expectedIter.next();
            JsonToken idToken = parser.nextToken();
            if (idToken != JsonToken.VALUE_STRING || !expectedId.equals(parser.getText())) {
                throw new IllegalArgumentException("Invalid compact catalog column for " + expectedId);
            }
            Stamp stamp = Stamp.EMPTY;
            JsonToken next = parser.nextToken();
            if (next != JsonToken.END_ARRAY) {
                stamp = readStamp(parser, next);
                if (parser.nextToken() != JsonToken.END_ARRAY) {
                    throw new IllegalArgumentException("Invalid compact catalog column for " + expectedId);
                }
            }
            idList.add(expectedId);
            stampList.add(stamp);
        }
        if (expectedIter.hasNext()) {
            throw new IllegalArgumentException("Compact catalog columns differ from English messages");
        }
    }

    private static LocaleHeader readLocaleHeaderSkippingValues(JsonParser parser, String path) throws IOException {
        boolean sawAttributes = false, sawValues = false;
        String rawLocale = "";
        String name = null;
        String quality = null;
        List<String> parents = new ArrayList<>();
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            String key = parser.currentName();
            JsonToken tok = parser.nextToken();
            if ("attributes".equals(key)) {
                if (tok != JsonToken.START_OBJECT) {
                    throw new IllegalArgumentException("Invalid compact locale: " + path);
                }
                while (parser.nextToken() != JsonToken.END_OBJECT) {
                    String attr = parser.currentName();
                    if (!attr.startsWith("@")) {
                        throw new IllegalArgumentException("Unexpected message in locale attributes: " + path);
                    }
                    JsonToken valTok = parser.nextToken();
                    switch (attr) {
                        case "@@locale" -> rawLocale = valTok == JsonToken.VALUE_STRING ? parser.getText() : "";
                        case "@@name" -> {
                            if (valTok == JsonToken.VALUE_STRING) name = parser.getText();
                            else parser.skipChildren();
                        }
                        case "@@quality" -> {
                            if (valTok == JsonToken.VALUE_STRING) quality = parser.getText();
                            else parser.skipChildren();
                        }
                        case "@@parents" -> {
                            if (valTok != JsonToken.START_ARRAY) {
                                throw new IllegalArgumentException("@@parents must be an array: " + path);
                            }
                            while (parser.nextToken() != JsonToken.END_ARRAY) {
                                parents.add(CatalogRepository.canonicalTag(
                                        parser.currentToken() == JsonToken.VALUE_STRING ? parser.getText() : ""));
                            }
                        }
                        default -> parser.skipChildren();
                    }
                }
                sawAttributes = true;
            } else if ("values".equals(key)) {
                if (tok != JsonToken.START_ARRAY) {
                    throw new IllegalArgumentException("Invalid compact locale: " + path);
                }
                parser.skipChildren();
                sawValues = true;
            } else {
                throw new IllegalArgumentException("Invalid compact locale: " + path);
            }
        }
        if (!sawAttributes || !sawValues) {
            throw new IllegalArgumentException("Invalid compact locale: " + path);
        }
        String tag = CatalogRepository.canonicalTag(rawLocale);
        if (tag.equals("en") || !path.equals("locales/" + tag + ".arb")) {
            throw new IllegalArgumentException("Locale tag must match filename: " + path);
        }
        if (!parents.contains("en")) parents.add("en");
        return new LocaleHeader(tag, path, name != null ? name : tag,
                quality != null ? quality : "community draft", List.copyOf(parents));
    }

    private static CatalogRepository.Pack readLocalePack(JsonParser parser, String path,
                                                         Map<String, CatalogRepository.Source> source,
                                                         String[] colIds, Stamp[] colStamps,
                                                         MessageDigest digest) throws IOException {
        boolean sawAttributes = false, sawValues = false;
        String rawLocale = "";
        String name = null;
        String quality = null;
        List<String> parents = new ArrayList<>();
        Map<String, Stamp> overrides = new HashMap<>();
        List<String> bufferedValues = null;
        Map<String, CatalogPattern> messages = null;
        int stale = 0, translated = 0;

        while (parser.nextToken() != JsonToken.END_OBJECT) {
            String key = parser.currentName();
            JsonToken tok = parser.nextToken();
            if ("attributes".equals(key)) {
                if (tok != JsonToken.START_OBJECT) {
                    throw new IllegalArgumentException("Invalid compact locale: " + path);
                }
                while (parser.nextToken() != JsonToken.END_OBJECT) {
                    String attr = parser.currentName();
                    if (!attr.startsWith("@")) {
                        throw new IllegalArgumentException("Unexpected message in locale attributes: " + path);
                    }
                    JsonToken valTok = parser.nextToken();
                    if ("@@locale".equals(attr)) {
                        rawLocale = valTok == JsonToken.VALUE_STRING ? parser.getText() : "";
                    } else if ("@@name".equals(attr)) {
                        if (valTok == JsonToken.VALUE_STRING) name = parser.getText();
                        else parser.skipChildren();
                    } else if ("@@quality".equals(attr)) {
                        if (valTok == JsonToken.VALUE_STRING) quality = parser.getText();
                        else parser.skipChildren();
                    } else if ("@@parents".equals(attr)) {
                        if (valTok != JsonToken.START_ARRAY) {
                            throw new IllegalArgumentException("@@parents must be an array: " + path);
                        }
                        while (parser.nextToken() != JsonToken.END_ARRAY) {
                            parents.add(CatalogRepository.canonicalTag(
                                    parser.currentToken() == JsonToken.VALUE_STRING ? parser.getText() : ""));
                        }
                    } else if (!attr.startsWith("@@")) {
                        overrides.put(attr.substring(1), readStamp(parser, valTok));
                    } else {
                        parser.skipChildren();
                    }
                }
                sawAttributes = true;
            } else if ("values".equals(key)) {
                if (tok != JsonToken.START_ARRAY) {
                    throw new IllegalArgumentException("Invalid compact locale: " + path);
                }
                if (sawAttributes) {
                    String tag = validateLocaleTag(rawLocale, path);
                    ULocale uLocale = ULocale.forLanguageTag(tag);
                    messages = new LinkedHashMap<>();
                    int index = 0;
                    while (parser.nextToken() != JsonToken.END_ARRAY) {
                        if (index >= colIds.length) {
                            throw new IllegalArgumentException("Invalid compact locale: " + path);
                        }
                        JsonToken elem = parser.currentToken();
                        if (elem != JsonToken.VALUE_NULL) {
                            if (elem != JsonToken.VALUE_STRING) {
                                throw new IllegalArgumentException("Invalid translation: " + colIds[index]);
                            }
                            String pattern = parser.getText();
                            if (!pattern.isEmpty()) {
                                int status = processTranslation(path, colIds[index], pattern,
                                        source.get(colIds[index]), uLocale,
                                        overrides.getOrDefault(colIds[index], colStamps[index]),
                                        messages, digest);
                                if (status == -1) stale++;
                                else if (status == 1) translated++;
                            }
                        }
                        index++;
                    }
                    if (index != colIds.length) {
                        throw new IllegalArgumentException("Invalid compact locale: " + path);
                    }
                } else {
                    bufferedValues = new ArrayList<>(colIds.length);
                    while (parser.nextToken() != JsonToken.END_ARRAY) {
                        JsonToken elem = parser.currentToken();
                        if (elem == JsonToken.VALUE_NULL) bufferedValues.add(null);
                        else if (elem == JsonToken.VALUE_STRING) bufferedValues.add(parser.getText());
                        else throw new IllegalArgumentException("Invalid translation in " + path);
                    }
                    if (bufferedValues.size() != colIds.length) {
                        throw new IllegalArgumentException("Invalid compact locale: " + path);
                    }
                }
                sawValues = true;
            } else {
                throw new IllegalArgumentException("Invalid compact locale: " + path);
            }
        }
        if (!sawAttributes || !sawValues) {
            throw new IllegalArgumentException("Invalid compact locale: " + path);
        }
        String tag = validateLocaleTag(rawLocale, path);
        if (!parents.contains("en")) parents.add("en");
        if (messages == null) {
            ULocale uLocale = ULocale.forLanguageTag(tag);
            messages = new LinkedHashMap<>();
            for (int i = 0; i < colIds.length; i++) {
                String pattern = bufferedValues.get(i);
                if (pattern == null || pattern.isEmpty()) continue;
                int status = processTranslation(path, colIds[i], pattern, source.get(colIds[i]), uLocale,
                        overrides.getOrDefault(colIds[i], colStamps[i]), messages, digest);
                if (status == -1) stale++;
                else if (status == 1) translated++;
            }
        }
        return new CatalogRepository.Pack(tag, name != null ? name : tag,
                quality != null ? quality : "community draft", List.copyOf(parents),
                Map.copyOf(messages), translated, stale);
    }

    private static UiLanguage countLocaleLanguage(JsonParser parser, String path,
                                                  Map<String, CatalogRepository.Source> source,
                                                  String[] colIds, Stamp[] colStamps,
                                                  MessageDigest digest) throws IOException {
        boolean sawAttributes = false, sawValues = false;
        String rawLocale = "";
        String name = null;
        String quality = null;
        Map<String, Stamp> overrides = new HashMap<>();
        List<String> bufferedValues = null;
        int stale = 0, translated = 0;

        while (parser.nextToken() != JsonToken.END_OBJECT) {
            String key = parser.currentName();
            JsonToken tok = parser.nextToken();
            if ("attributes".equals(key)) {
                if (tok != JsonToken.START_OBJECT) {
                    throw new IllegalArgumentException("Invalid compact locale: " + path);
                }
                while (parser.nextToken() != JsonToken.END_OBJECT) {
                    String attr = parser.currentName();
                    if (!attr.startsWith("@")) {
                        throw new IllegalArgumentException("Unexpected message in locale attributes: " + path);
                    }
                    JsonToken valTok = parser.nextToken();
                    if ("@@locale".equals(attr)) {
                        rawLocale = valTok == JsonToken.VALUE_STRING ? parser.getText() : "";
                    } else if ("@@name".equals(attr)) {
                        if (valTok == JsonToken.VALUE_STRING) name = parser.getText();
                        else parser.skipChildren();
                    } else if ("@@quality".equals(attr)) {
                        if (valTok == JsonToken.VALUE_STRING) quality = parser.getText();
                        else parser.skipChildren();
                    } else if (!attr.startsWith("@@")) {
                        overrides.put(attr.substring(1), readStamp(parser, valTok));
                    } else {
                        parser.skipChildren();
                    }
                }
                sawAttributes = true;
            } else if ("values".equals(key)) {
                if (tok != JsonToken.START_ARRAY) {
                    throw new IllegalArgumentException("Invalid compact locale: " + path);
                }
                if (sawAttributes) {
                    int index = 0;
                    while (parser.nextToken() != JsonToken.END_ARRAY) {
                        if (index >= colIds.length) {
                            throw new IllegalArgumentException("Invalid compact locale: " + path);
                        }
                        JsonToken elem = parser.currentToken();
                        if (elem != JsonToken.VALUE_NULL) {
                            if (elem != JsonToken.VALUE_STRING) {
                                throw new IllegalArgumentException("Invalid translation: " + colIds[index]);
                            }
                            String pattern = parser.getText();
                            if (!pattern.isEmpty()) {
                                int status = classifyTranslation(pattern, source.get(colIds[index]),
                                        overrides.getOrDefault(colIds[index], colStamps[index]), digest);
                                if (status == -1) stale++;
                                else if (status == 1) translated++;
                            }
                        }
                        index++;
                    }
                    if (index != colIds.length) {
                        throw new IllegalArgumentException("Invalid compact locale: " + path);
                    }
                } else {
                    bufferedValues = new ArrayList<>(colIds.length);
                    while (parser.nextToken() != JsonToken.END_ARRAY) {
                        JsonToken elem = parser.currentToken();
                        if (elem == JsonToken.VALUE_NULL) bufferedValues.add(null);
                        else if (elem == JsonToken.VALUE_STRING) bufferedValues.add(parser.getText());
                        else throw new IllegalArgumentException("Invalid translation in " + path);
                    }
                    if (bufferedValues.size() != colIds.length) {
                        throw new IllegalArgumentException("Invalid compact locale: " + path);
                    }
                }
                sawValues = true;
            } else {
                throw new IllegalArgumentException("Invalid compact locale: " + path);
            }
        }
        if (!sawAttributes || !sawValues) {
            throw new IllegalArgumentException("Invalid compact locale: " + path);
        }
        String tag = validateLocaleTag(rawLocale, path);
        if (bufferedValues != null) {
            for (int i = 0; i < colIds.length; i++) {
                String pattern = bufferedValues.get(i);
                if (pattern == null || pattern.isEmpty()) continue;
                int status = classifyTranslation(pattern, source.get(colIds[i]),
                        overrides.getOrDefault(colIds[i], colStamps[i]), digest);
                if (status == -1) stale++;
                else if (status == 1) translated++;
            }
        }
        return new UiLanguage(tag, name != null ? name : tag,
                quality != null ? quality : "community draft", translated, source.size(), stale);
    }

    /** Returns -1 if stale, 0 if skipped (unreviewed critical) or identical to English, 1 if translated. */
    private static int processTranslation(String path, String id, String pattern,
                                          CatalogRepository.Source original, ULocale uLocale,
                                          Stamp stamp, Map<String, CatalogPattern> messages,
                                          MessageDigest digest) {
        CatalogPattern compiled = CatalogRepository.checkedPattern(path, id, pattern,
                CatalogRepository.EMPTY_METADATA, uLocale, original.compiled().arguments());
        try {
            compiled.validateTranslationOf(original.compiled());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(path + ": " + id + ": " + e.getMessage(), e);
        }
        if (!original.hash().equals(stamp.sourceHash())) return -1;
        if (original.critical()
                && !(stamp.reviewed() && CatalogRepository.hash(pattern, digest).equals(stamp.translationHash()))) {
            return 0;
        }
        messages.put(id, compiled);
        return pattern.equals(original.pattern()) ? 0 : 1;
    }

    private static int classifyTranslation(String pattern, CatalogRepository.Source original,
                                           Stamp stamp, MessageDigest digest) {
        if (!original.hash().equals(stamp.sourceHash())) return -1;
        if (original.critical()
                && !(stamp.reviewed() && CatalogRepository.hash(pattern, digest).equals(stamp.translationHash()))) {
            return 0;
        }
        return pattern.equals(original.pattern()) ? 0 : 1;
    }

    private static Stamp readStamp(JsonParser parser, JsonToken current) throws IOException {
        if (current != JsonToken.START_OBJECT) {
            parser.skipChildren();
            return Stamp.EMPTY;
        }
        String sourceHash = "";
        boolean reviewed = false;
        String translationHash = "";
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            String field = parser.currentName();
            JsonToken tok = parser.nextToken();
            if ("x-openggf".equals(field) && tok == JsonToken.START_OBJECT) {
                while (parser.nextToken() != JsonToken.END_OBJECT) {
                    String sub = parser.currentName();
                    JsonToken subTok = parser.nextToken();
                    switch (sub) {
                        case "sourceHash" -> {
                            if (subTok == JsonToken.VALUE_STRING) sourceHash = parser.getText();
                            else parser.skipChildren();
                        }
                        case "reviewed" -> {
                            if (subTok == JsonToken.VALUE_TRUE) reviewed = true;
                            else if (subTok == JsonToken.VALUE_FALSE) reviewed = false;
                            else if (subTok == JsonToken.VALUE_STRING) reviewed = "true".equals(parser.getText());
                            else if (subTok == JsonToken.VALUE_NUMBER_INT) reviewed = parser.getIntValue() != 0;
                            else parser.skipChildren();
                        }
                        case "translationHash" -> {
                            if (subTok == JsonToken.VALUE_STRING) translationHash = parser.getText();
                            else parser.skipChildren();
                        }
                        default -> parser.skipChildren();
                    }
                }
            } else {
                parser.skipChildren();
            }
        }
        if (sourceHash.isEmpty() && !reviewed && translationHash.isEmpty()) {
            return Stamp.EMPTY;
        }
        return new Stamp(sourceHash, reviewed, translationHash);
    }

    private static String validateLocaleTag(String rawLocale, String path) {
        String tag = CatalogRepository.canonicalTag(rawLocale);
        if (tag.equals("en") || !path.equals("locales/" + tag + ".arb")) {
            throw new IllegalArgumentException("Locale tag must match filename: " + path);
        }
        return tag;
    }

    private static BufferedReader strictUtf8Reader(InputStream input) {
        return new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8.newDecoder()), 16384);
    }

    private static void checkDocument(Map.Entry<String, JsonNode> entry, String prefix) {
        String path = entry.getKey();
        if (!path.startsWith(prefix) || !path.endsWith(".arb") || path.contains("..") || !entry.getValue().isObject())
            throw new IllegalArgumentException("Invalid compact catalog document: " + path);
    }

    private static void checkDocumentPath(String path, String prefix) {
        if (!path.startsWith(prefix) || !path.endsWith(".arb") || path.contains("..")) {
            throw new IllegalArgumentException("Invalid compact catalog document: " + path);
        }
    }

    private static List<String> messageIds(JsonNode sources) {
        Set<String> ids = new TreeSet<>();
        for (JsonNode source : sources)
            source.properties().forEach(entry -> {
                if (!entry.getKey().startsWith("@")) ids.add(entry.getKey());
            });
        return List.copyOf(ids);
    }
}
