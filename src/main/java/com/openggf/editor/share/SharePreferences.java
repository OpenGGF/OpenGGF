package com.openggf.editor.share;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.serialization.EngineMappers;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Remembers the creator's last-used author name and per-project share metadata
 * (title, one-line description, allow-remix preference) across sessions.
 */
public final class SharePreferences {
    private static final Logger LOG = Logger.getLogger(SharePreferences.class.getName());
    private static final int MAX_BYTES = 256 * 1024;
    private static final int MAX_PROJECTS = 128;
    private static final ObjectMapper MAPPER = strictMapper();

    public record Entry(String title, String author, String description, boolean allowRemix) {
        public Entry {
            title = title == null ? "" : title.strip();
            author = author == null ? "" : author.strip();
            description = description == null ? "" : description.strip();
        }
    }

    public record Snapshot(String lastAuthor, Map<String, Entry> projects) {
        public static final Snapshot EMPTY = new Snapshot("", Map.of());

        public Snapshot {
            lastAuthor = lastAuthor == null ? "" : lastAuthor.strip();
            projects = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(projects, "projects")));
        }

        public Entry defaultsFor(String projectKey, String fallbackTitle) {
            Entry saved = projects.get(projectKey);
            if (saved != null) {
                return new Entry(
                        saved.title().isEmpty() ? fallbackTitle : saved.title(),
                        saved.author().isEmpty() ? lastAuthor : saved.author(),
                        saved.description(),
                        saved.allowRemix());
            }
            return new Entry(fallbackTitle == null ? "" : fallbackTitle, lastAuthor, "", true);
        }

        public Snapshot remember(String projectKey, Entry entry) {
            Objects.requireNonNull(entry, "entry");
            Map<String, Entry> next = new LinkedHashMap<>(projects);
            if (projectKey != null && !projectKey.isBlank()) {
                next.remove(projectKey);
                next.put(projectKey, entry);
                while (next.size() > MAX_PROJECTS) {
                    String oldest = next.keySet().iterator().next();
                    next.remove(oldest);
                }
            }
            String nextAuthor = entry.author().isEmpty() ? lastAuthor : entry.author();
            return new Snapshot(nextAuthor, next);
        }
    }

    private final Path file;

    public SharePreferences(Path file) {
        this.file = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
    }

    public Path file() {
        return file;
    }

    public Snapshot load() {
        if (Files.isSymbolicLink(file) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return Snapshot.EMPTY;
        }
        try {
            long size = Files.size(file);
            if (size <= 0 || size > MAX_BYTES) {
                return Snapshot.EMPTY;
            }
            byte[] bytes = Files.readAllBytes(file);
            try (JsonParser parser = MAPPER.createParser(bytes)) {
                JsonNode root = MAPPER.readTree(parser);
                if (root == null || !root.isObject() || parser.nextToken() != null) {
                    return Snapshot.EMPTY;
                }
                String lastAuthor = textOrEmpty(root.get("lastAuthor"));
                Map<String, Entry> projects = new LinkedHashMap<>();
                JsonNode projectsNode = root.get("projects");
                if (projectsNode != null && projectsNode.isObject()) {
                    var fields = projectsNode.fields();
                    while (fields.hasNext() && projects.size() < MAX_PROJECTS) {
                        var item = fields.next();
                        JsonNode val = item.getValue();
                        if (!val.isObject()) continue;
                        projects.put(item.getKey(), new Entry(
                                textOrEmpty(val.get("title")),
                                textOrEmpty(val.get("author")),
                                textOrEmpty(val.get("description")),
                                !val.has("allowRemix") || val.get("allowRemix").asBoolean(true)));
                    }
                }
                return new Snapshot(lastAuthor, projects);
            }
        } catch (IOException unreadable) {
            LOG.log(Level.FINE, "Could not read share preferences from " + file, unreadable);
            return Snapshot.EMPTY;
        }
    }

    public void save(Snapshot snapshot) throws IOException {
        Objects.requireNonNull(snapshot, "snapshot");
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.put("formatVersion", 1);
        root.put("lastAuthor", snapshot.lastAuthor());
        ObjectNode projects = root.putObject("projects");
        for (Map.Entry<String, Entry> item : snapshot.projects().entrySet()) {
            Entry e = item.getValue();
            ObjectNode node = projects.putObject(item.getKey());
            node.put("title", e.title());
            node.put("author", e.author());
            node.put("description", e.description());
            node.put("allowRemix", e.allowRemix());
        }
        byte[] bytes = MAPPER.writeValueAsBytes(root);
        if (bytes.length > MAX_BYTES) {
            throw new IOException("Share preferences exceed size limit");
        }
        Path parent = Objects.requireNonNull(file.getParent(), "preferences parent");
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, ".share-prefs-", ".tmp");
        boolean published = false;
        try {
            Files.write(temp, bytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            published = true;
        } finally {
            if (!published) {
                Files.deleteIfExists(temp);
            }
        }
    }

    private static String textOrEmpty(JsonNode node) {
        return node != null && node.isTextual() ? node.textValue() : "";
    }

    private static ObjectMapper strictMapper() {
        StreamReadConstraints limits = StreamReadConstraints.builder()
                .maxDocumentLength(MAX_BYTES)
                .maxNestingDepth(8)
                .maxTokenCount(20_000)
                .maxStringLength(1024)
                .maxNameLength(256)
                .build();
        JsonFactory factory = JsonFactory.builder()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(limits)
                .build();
        return EngineMappers.json(factory);
    }
}
