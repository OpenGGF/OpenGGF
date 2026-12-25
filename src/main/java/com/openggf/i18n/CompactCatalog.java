package com.openggf.i18n;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.*;

/**
 * Lossless distribution format for the host catalog. English documents are unchanged.
 * Each column is [message ID, optional shared metadata]. A locale stores one string
 * (or null for a missing message) per column, plus its original headers and any
 * metadata that differs. The ordinary ARB validator owns all message semantics.
 */
final class CompactCatalog {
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

    private static void checkDocument(Map.Entry<String, JsonNode> entry, String prefix) {
        String path = entry.getKey();
        if (!path.startsWith(prefix) || !path.endsWith(".arb") || path.contains("..") || !entry.getValue().isObject())
            throw new IllegalArgumentException("Invalid compact catalog document: " + path);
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
