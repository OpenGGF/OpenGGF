package com.openggf.editor.welcome;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.project.AtomicFiles;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.project.ProjectChangedException;
import com.openggf.game.GameId;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.image.PixelImage;
import com.openggf.serialization.EngineMappers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.logging.Logger;

/**
 * Persistent recent-projects index, off-main-thread cached thumbnail generator, recoverable trash,
 * and host folder reveal for the Project Hub. Scales smoothly from 0 to 200+ projects without
 * loading full level payloads while browsing.
 */
public final class ProjectHubIndex implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(ProjectHubIndex.class.getName());
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT);

    public record ProjectEntry(
            Path path,
            String name,
            GameId gameId,
            long lastEditedMillis,
            Path thumbnailPath,
            boolean reachable
    ) {
        public ProjectEntry(Path path, String name, GameId gameId, long lastEditedMillis, Path thumbnailPath) {
            this(path, name, gameId, lastEditedMillis, thumbnailPath, true);
        }

        public ProjectEntry {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(gameId, "gameId");
        }
    }

    public record TrashEntry(
            Path trashedFile,
            Path originalPath,
            String name,
            GameId gameId,
            long deletedAtMillis
    ) { }

    private record StoredEntry(String path, String name, String gameCode, long lastEditedMillis, String thumbnailPath) { }
    private record StoredIndex(List<StoredEntry> entries) { }
    private record TrashMeta(String originalPath, String name, String gameCode, long deletedAtMillis) { }

    @FunctionalInterface
    public interface FolderOpener {
        boolean openFolder(Path target) throws IOException;
    }

    private final Path projectsRoot;
    private final Path hubRoot;
    private final Path indexFile;
    private final Path thumbsDir;
    private final Path trashDir;
    private final ObjectMapper mapper = EngineMappers.json();
    private final EditorProjectStore store = new EditorProjectStore();
    private final FolderOpener folderOpener;
    private final ExecutorService thumbWorker;
    private final ConcurrentHashMap<Path, Long> renderedCacheKeys = new ConcurrentHashMap<>();
    private volatile Future<?> lastThumbTask;

    public ProjectHubIndex(Path projectsRoot) {
        this(projectsRoot, projectsRoot.resolve(".openggf-hub"), ProjectHubIndex::defaultOpenFolder);
    }

    public ProjectHubIndex(Path projectsRoot, Path hubRoot) {
        this(projectsRoot, hubRoot, ProjectHubIndex::defaultOpenFolder);
    }

    public ProjectHubIndex(Path projectsRoot, Path hubRoot, FolderOpener folderOpener) {
        this.projectsRoot = Objects.requireNonNull(projectsRoot, "projectsRoot").toAbsolutePath().normalize();
        this.hubRoot = Objects.requireNonNull(hubRoot, "hubRoot").toAbsolutePath().normalize();
        this.indexFile = this.hubRoot.resolve("index.json");
        this.thumbsDir = this.hubRoot.resolve("thumbs");
        this.trashDir = this.hubRoot.resolve("trash");
        this.folderOpener = Objects.requireNonNull(folderOpener, "folderOpener");
        this.thumbWorker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "openggf-hub-thumbs");
            t.setDaemon(true);
            return t;
        });
    }

    public Path projectsRoot() { return projectsRoot; }
    public Path hubRoot() { return hubRoot; }

    /**
     * Lists all indexed projects (keeping temporarily unreachable files, e.g. on an unplugged drive,
     * marked {@code reachable = false} so they return automatically when the drive reconnects) plus
     * any projects discovered in {@link #projectsRoot}, newest first.
     */
    public List<ProjectEntry> listProjects() {
        Map<Path, ProjectEntry> byPath = new LinkedHashMap<>();
        boolean dirty = false;

        for (StoredEntry stored : loadStoredEntries()) {
            if (stored == null || stored.path() == null || stored.name() == null || stored.gameCode() == null) continue;
            try {
                Path path = Path.of(stored.path()).toAbsolutePath().normalize();
                GameId game = GameId.fromCode(stored.gameCode());
                Path thumb = (stored.thumbnailPath() != null && !stored.thumbnailPath().isBlank())
                        ? Path.of(stored.thumbnailPath()) : thumbnailPathFor(path);
                if (!Files.isRegularFile(thumb)) thumb = null;
                boolean reachable = Files.isRegularFile(path);
                long lastEdited = stored.lastEditedMillis();
                if (reachable) {
                    long mtime = Files.getLastModifiedTime(path).toMillis();
                    lastEdited = Math.max(lastEdited, mtime);
                }
                byPath.put(path, new ProjectEntry(path, stored.name(), game, lastEdited, thumb, reachable));
            } catch (IOException | IllegalArgumentException ignored) {
                // Keep unreadable/unplugged paths rather than silently erasing them from the index.
            }
        }

        // Also discover any .ogfproject files placed directly in projectsRoot.
        if (Files.isDirectory(projectsRoot)) {
            try (var stream = Files.list(projectsRoot)) {
                for (Path file : stream.toList()) {
                    Path abs = file.toAbsolutePath().normalize();
                    if (!Files.isRegularFile(abs)
                            || !abs.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ogfproject")
                            || byPath.containsKey(abs)) continue;
                    ProjectEntry peeked = peekProjectHeader(abs);
                    if (peeked != null) {
                        byPath.put(abs, peeked);
                        dirty = true;
                    }
                }
            } catch (IOException ignored) { }
        }

        List<ProjectEntry> sorted = new ArrayList<>(byPath.values());
        sorted.sort(Comparator.comparingLong(ProjectEntry::lastEditedMillis).reversed()
                .thenComparing(ProjectEntry::name, String.CASE_INSENSITIVE_ORDER));
        if (dirty) saveEntries(sorted);
        return List.copyOf(sorted);
    }

    /** Records a saved project and schedules its thumbnail PNG off the main thread. */
    public ProjectEntry recordSaved(EditorProjectDocument document, Path file) {
        return recordSaved(document, file, null);
    }

    /** Records a saved project and schedules its real-level thumbnail PNG off the main thread. */
    public ProjectEntry recordSaved(EditorProjectDocument document, Path file, EditorStockObjectPalette objectPalette) {
        Objects.requireNonNull(document, "document");
        Path abs = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        Path thumbPath = thumbnailPathFor(abs);
        scheduleThumbnail(document, abs, thumbPath, objectPalette, false);
        long now = System.currentTimeMillis();
        ProjectEntry entry = new ProjectEntry(abs, document.metadata().name(), document.metadata().gameId(), now, thumbPath);
        upsertEntry(entry);
        return entry;
    }

    /** Updates the index after opening a project (generating a cached thumbnail off-thread if missing). */
    public ProjectEntry recordOpened(EditorProjectDocument document, Path file) {
        return recordOpened(document, file, null);
    }

    /** Updates the index after opening a project (generating a cached thumbnail off-thread if missing). */
    public ProjectEntry recordOpened(EditorProjectDocument document, Path file, EditorStockObjectPalette objectPalette) {
        Objects.requireNonNull(document, "document");
        if (file == null) return null;
        Path abs = file.toAbsolutePath().normalize();
        Path thumbPath = thumbnailPathFor(abs);
        scheduleThumbnail(document, abs, thumbPath, objectPalette, true);
        long mtime = System.currentTimeMillis();
        try { mtime = Files.getLastModifiedTime(abs).toMillis(); } catch (IOException ignored) { }
        ProjectEntry entry = new ProjectEntry(abs, document.metadata().name(), document.metadata().gameId(), mtime, thumbPath);
        upsertEntry(entry);
        return entry;
    }

    private void scheduleThumbnail(
            EditorProjectDocument document,
            Path projectPath,
            Path thumbPath,
            EditorStockObjectPalette objectPalette,
            boolean skipIfPresent) {
        long cacheKey = computeThumbnailCacheKey(document, objectPalette != null);
        if (skipIfPresent && Files.isRegularFile(thumbPath)) {
            renderedCacheKeys.putIfAbsent(projectPath, cacheKey);
            return;
        }
        Long previous = renderedCacheKeys.get(projectPath);
        if (previous != null && previous == cacheKey && Files.isRegularFile(thumbPath)) {
            return;
        }
        EditorProjectStore.Snapshot snapshot = EditorProjectStore.captureSnapshot(document);
        renderedCacheKeys.put(projectPath, cacheKey);
        lastThumbTask = thumbWorker.submit(() -> {
            try {
                PixelImage image = ProjectThumbnailRenderer.render(
                        snapshot.metadata(), snapshot.level(), snapshot.creations(), objectPalette);
                ProjectThumbnailRenderer.writePngAtomic(thumbPath, image);
            } catch (IOException | IllegalArgumentException failure) {
                renderedCacheKeys.remove(projectPath, cacheKey);
                LOGGER.warning("Unable to render project thumbnail: " + failure.getMessage());
            }
        });
    }

    private static long computeThumbnailCacheKey(EditorProjectDocument doc, boolean hasPalette) {
        var level = doc.level();
        var map = level.getMap();
        long h = 1125899906842597L;
        h = 31 * h + Objects.hashCode(doc.metadata());
        h = 31 * h + Objects.hashCode(doc.creations());
        h = 31 * h + Objects.hashCode(doc.looks());
        h = 31 * h + (hasPalette ? 1 : 0);
        h = 31 * h + level.getObjects().size();
        h = 31 * h + level.getRings().size();
        for (int i = 0; i < Math.min(32, level.getObjects().size()); i++) {
            h = 31 * h + Objects.hashCode(level.getObjects().get(i));
        }
        int layers = Math.min(2, map.getLayerCount());
        int w = map.getWidth(), height = map.getHeight();
        for (int l = 0; l < layers; l++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < w; x++) {
                    h = 31 * h + (map.getValue(l, x, y) & 0xFF);
                }
            }
        }
        return h;
    }

    /** Waits for any queued background thumbnail writes to finish (for deterministic tests and shutdown). */
    public void flushThumbnails() {
        Future<?> task = lastThumbTask;
        if (task == null) return;
        try { task.get(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        catch (ExecutionException e) { LOGGER.warning("Thumbnail worker error: " + e.getCause()); }
    }

    @Override
    public void close() {
        flushThumbnails();
        thumbWorker.shutdownNow();
    }

    /** Renames a saved project's authored name inside its .ogfproject file and refreshes the index. */
    public ProjectEntry rename(ProjectEntry entry, String newName) throws IOException {
        Objects.requireNonNull(entry, "entry");
        if (newName == null || newName.isBlank()) {
            throw new IllegalArgumentException(UiMessages.text("editor.welcome.error.name_blank"));
        }
        String trimmed = newName.strip();
        EditorProjectDocument doc = store.open(entry.path());
        doc.setMetadata(doc.metadata().withName(trimmed));
        store.save(entry.path(), doc);
        return recordSaved(doc, entry.path());
    }

    /** Duplicates a saved project to a new sibling file with an independent copy and thumbnail. */
    public ProjectEntry duplicate(ProjectEntry entry) throws IOException {
        Objects.requireNonNull(entry, "entry");
        EditorProjectDocument doc = store.open(entry.path());
        String copyName = UiMessages.text("editor.welcome.hub.copy_name", Map.of("name", entry.name()));
        EditorProjectDocument copy = doc.duplicate(doc.metadata().withName(copyName));
        Path parent = entry.path().getParent() != null ? entry.path().getParent() : projectsRoot;
        Path dest = uniqueProjectPath(parent, fileStem(copyName));
        store.save(dest, copy);
        return recordSaved(copy, dest);
    }

    /** Explicitly forgets an unreachable project entry from the hub index (never deletes any file). */
    public void forgetEntry(Path path) {
        if (path == null) return;
        removeEntry(path);
    }

    public TrashEntry moveToTrash(ProjectEntry entry) throws IOException {
        return moveToTrash(entry, EditorProjectStore.revision(entry.path()));
    }

    /** Write the restore information first, then take only the version the creator agreed to remove. */
    public TrashEntry moveToTrash(ProjectEntry entry, String confirmedRevision) throws IOException {
        Objects.requireNonNull(entry, "entry");
        EditorProjectStore.requireUnchanged(entry.path(), confirmedRevision);
        Files.createDirectories(trashDir);
        long now = System.currentTimeMillis();
        String baseName = entry.path().getFileName().toString();
        Path trashedFile = trashDir.resolve(now + "-" + baseName);
        Path metaFile = trashDir.resolve(trashedFile.getFileName() + ".meta.json");
        while (Files.exists(trashedFile) || Files.exists(metaFile)) {
            now++;
            trashedFile = trashDir.resolve(now + "-" + baseName);
            metaFile = trashDir.resolve(trashedFile.getFileName() + ".meta.json");
        }
        TrashMeta meta = new TrashMeta(entry.path().toString(), entry.name(), entry.gameId().code(), now);
        Path tmpMeta = Files.createTempFile(trashDir, ".trash-", ".meta.tmp");
        try {
            Files.write(tmpMeta, mapper.writeValueAsBytes(meta));
            AtomicFiles.create(tmpMeta, metaFile);
        } finally {
            Files.deleteIfExists(tmpMeta);
        }
        try {
            trashProject(entry.path(), trashedFile, confirmedRevision);
        } catch (IOException | RuntimeException moveFailure) {
            try { Files.deleteIfExists(metaFile); } catch (IOException ignored) { }
            throw moveFailure;
        }
        removeEntry(entry.path());
        return new TrashEntry(trashedFile, entry.path(), entry.name(), entry.gameId(), now);
    }

    /**
     * A link followed by deleting the project name can delete a sync program's newer file.
     * Take the name in one rename, on the project's own volume even when Trash lives elsewhere.
     * If the program stops mid-move, the sibling is itself a project the hub can open.
     */
    private static void trashProject(Path source, Path target, String confirmedRevision) throws IOException {
        Path taken = Files.createTempFile(source.toAbsolutePath().getParent(), "Recovered-", ".ogfproject");
        try {
            Files.move(source, taken, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException failure) {
            Files.deleteIfExists(taken);
            throw failure;
        }
        finishTrash(source, taken, target, confirmedRevision);
    }

    static void finishTrash(Path source, Path taken, Path target, String confirmedRevision) throws IOException {
        try {
            if (Files.isSymbolicLink(taken) || !Objects.equals(confirmedRevision, EditorProjectStore.revision(taken))) {
                throw new ProjectChangedException(source);
            }
            AtomicFiles.create(taken, target);
        } catch (IOException | RuntimeException failure) {
            try {
                // Claim the old name exclusively. Never fall back to a check followed by a rename
                // over a live project on a file system without links.
                Files.createLink(source, taken);
                Files.delete(taken);
            } catch (IOException | UnsupportedOperationException | SecurityException cannotRestore) {
                // The old name may be taken or the volume may prohibit links. Keep the first failure
                // and its recovery error together, and leave the recoverable file in place.
                failure.addSuppressed(cannotRestore);
                LOGGER.warning("Could not put " + source + " back. Its contents are in " + taken);
            }
            throw failure;
        }
    }

    /** Lists deleted projects currently recoverable from Trash, newest deleted first. */
    public List<TrashEntry> listTrash() {
        if (!Files.isDirectory(trashDir)) return List.of();
        List<TrashEntry> items = new ArrayList<>();
        java.util.Set<Path> seenFiles = new java.util.HashSet<>();
        try (var stream = Files.list(trashDir)) {
            List<Path> children = stream.toList();
            for (Path metaFile : children) {
                String name = metaFile.getFileName().toString();
                if (!name.endsWith(".meta.json")) continue;
                Path projectFile = trashDir.resolve(name.substring(0, name.length() - ".meta.json".length()));
                if (!Files.isRegularFile(projectFile)) continue;
                try {
                    TrashMeta meta = mapper.readValue(Files.readAllBytes(metaFile), TrashMeta.class);
                    items.add(new TrashEntry(projectFile, Path.of(meta.originalPath()), meta.name(),
                            GameId.fromCode(meta.gameCode()), meta.deletedAtMillis()));
                    seenFiles.add(projectFile.toAbsolutePath().normalize());
                } catch (IOException | IllegalArgumentException ignored) { }
            }
            // Defense in depth: also surface any orphaned .ogfproject file in Trash whose metadata was lost.
            for (Path candidate : children) {
                Path abs = candidate.toAbsolutePath().normalize();
                if (seenFiles.contains(abs) || !Files.isRegularFile(abs)
                        || !abs.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ogfproject")) continue;
                ProjectEntry peeked = peekProjectHeader(abs);
                if (peeked == null) continue;
                String rawName = abs.getFileName().toString();
                String cleanName = rawName.replaceFirst("^\\d+-", "");
                items.add(new TrashEntry(abs, projectsRoot.resolve(cleanName), peeked.name(),
                        peeked.gameId(), peeked.lastEditedMillis()));
            }
        } catch (IOException ignored) {
            return List.of();
        }
        items.sort(Comparator.comparingLong(TrashEntry::deletedAtMillis).reversed());
        return List.copyOf(items);
    }

    /** Restores a trashed project back to its original location (or a unique sibling if taken). */
    public ProjectEntry restoreFromTrash(TrashEntry entry) throws IOException {
        Objects.requireNonNull(entry, "entry");
        Path dest = entry.originalPath().toAbsolutePath().normalize();
        if (Files.exists(dest)) {
            Path parent = dest.getParent() != null ? dest.getParent() : projectsRoot;
            dest = uniqueProjectPath(parent, fileStem(entry.name()));
        } else if (dest.getParent() != null) {
            Files.createDirectories(dest.getParent());
        }
        AtomicFiles.create(entry.trashedFile(), dest);
        Files.deleteIfExists(trashDir.resolve(entry.trashedFile().getFileName() + ".meta.json"));
        EditorProjectDocument doc = store.open(dest);
        return recordSaved(doc, dest);
    }

    public boolean canShowInFolder() {
        return PlatformRuntime.capabilities().externalProcesses();
    }

    public boolean showInFolder(Path projectFile) {
        if (!canShowInFolder() || projectFile == null) return false;
        try {
            return folderOpener.openFolder(projectFile.toAbsolutePath().normalize());
        } catch (IOException | UnsupportedOperationException failure) {
            LOGGER.warning("Unable to reveal project folder: " + failure.getMessage());
            return false;
        }
    }

    /** Chooses a unique default project path under {@link #projectsRoot} for a new project name. */
    public Path suggestProjectPath(String name) {
        return uniqueProjectPath(projectsRoot, fileStem(name));
    }

    public static String formatRelativeTime(long lastEditedMillis, long nowMillis) {
        long deltaSec = Math.max(0L, (nowMillis - lastEditedMillis) / 1000L);
        if (deltaSec < 60L) return UiMessages.text("editor.welcome.time.just_now");
        long minutes = deltaSec / 60L;
        if (minutes < 60L) return UiMessages.text("editor.welcome.time.minutes_ago", Map.of("count", (int) minutes));
        long hours = minutes / 60L;
        if (hours < 24L) return UiMessages.text("editor.welcome.time.hours_ago", Map.of("count", (int) hours));
        long days = hours / 24L;
        if (days < 14L) return UiMessages.text("editor.welcome.time.days_ago", Map.of("count", (int) days));
        long weeks = days / 7L;
        if (weeks < 8L) return UiMessages.text("editor.welcome.time.weeks_ago", Map.of("count", (int) weeks));
        return SHORT_DATE.format(Instant.ofEpochMilli(lastEditedMillis).atZone(ZoneId.systemDefault()));
    }

    /** Formats a human-friendly change summary for a saved version row (never a raw file name). */
    public static String formatVersionChanges(ProjectSafetyService.SavedVersion version) {
        Objects.requireNonNull(version, "version");
        if (!version.hasBaseline()) return UiMessages.text("editor.welcome.versions.initial");
        List<String> parts = new ArrayList<>();
        if (version.blocksChanged() > 0) {
            parts.add(UiMessages.text("editor.welcome.versions.blocks", Map.of("count", version.blocksChanged())));
        }
        if (version.objectsChanged() > 0) {
            parts.add(UiMessages.text("editor.welcome.versions.objects", Map.of("count", version.objectsChanged())));
        }
        if (version.ringsChanged() > 0) {
            parts.add(UiMessages.text("editor.welcome.versions.rings", Map.of("count", version.ringsChanged())));
        }
        if (version.spritesChanged() > 0) {
            parts.add(UiMessages.text("editor.welcome.versions.sprites", Map.of("count", version.spritesChanged())));
        }
        if (parts.isEmpty()) return UiMessages.text("editor.welcome.versions.minor_edits");
        String sep = UiMessages.text("editor.welcome.versions.separator");
        return String.join(sep, parts);
    }

    private Path thumbnailPathFor(Path projectFile) {
        return thumbsDir.resolve(ProjectSafetyService.hashPath(projectFile) + ".png");
    }

    private void upsertEntry(ProjectEntry entry) {
        List<ProjectEntry> current = new ArrayList<>(listProjects());
        current.removeIf(existing -> existing.path().equals(entry.path()));
        current.addFirst(entry);
        saveEntries(current);
    }

    private void removeEntry(Path path) {
        Path abs = path.toAbsolutePath().normalize();
        List<ProjectEntry> current = new ArrayList<>(listProjects());
        if (current.removeIf(existing -> existing.path().equals(abs))) {
            saveEntries(current);
        }
    }

    private List<StoredEntry> loadStoredEntries() {
        if (!Files.isRegularFile(indexFile)) return List.of();
        try {
            StoredIndex index = mapper.readValue(Files.readAllBytes(indexFile), StoredIndex.class);
            return index == null || index.entries() == null ? List.of() : index.entries();
        } catch (IOException failure) {
            LOGGER.warning("Ignoring unreadable project hub index: " + failure.getMessage());
            return List.of();
        }
    }

    private void saveEntries(List<ProjectEntry> entries) {
        try {
            Files.createDirectories(hubRoot);
            List<StoredEntry> stored = entries.stream()
                    .map(e -> new StoredEntry(e.path().toString(), e.name(), e.gameId().code(),
                            e.lastEditedMillis(), e.thumbnailPath() == null ? null : e.thumbnailPath().toString()))
                    .toList();
            Path tmp = Files.createTempFile(hubRoot, ".index-", ".json.tmp");
            try {
                Files.write(tmp, mapper.writeValueAsBytes(new StoredIndex(stored)));
                AtomicFiles.replace(tmp, indexFile);
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException failure) {
            LOGGER.warning("Unable to persist project hub index: " + failure.getMessage());
        }
    }

    /** Lightweight header read for discovering unindexed .ogfproject files without full level decoding. */
    private ProjectEntry peekProjectHeader(Path file) {
        try {
            JsonNode root = mapper.readTree(file.toFile());
            JsonNode meta = root.path("payload").path("metadata");
            String name = meta.path("name").asText("");
            String gameCode = meta.path("gameCode").asText("");
            if (name.isBlank() || gameCode.isBlank()) return null;
            GameId game = GameId.fromCode(gameCode);
            long mtime = Files.getLastModifiedTime(file).toMillis();
            Path thumb = thumbnailPathFor(file);
            return new ProjectEntry(file, name, game, mtime, Files.isRegularFile(thumb) ? thumb : null);
        } catch (IOException | IllegalArgumentException ignored) {
            return null;
        }
    }

    /** A project file in {@code dir} that is not there yet, named after {@code stem}. */
    public static Path uniqueProjectPath(Path dir, String stem) {
        Path candidate = dir.resolve(stem + ".ogfproject").toAbsolutePath().normalize();
        int n = 2;
        while (Files.exists(candidate)) {
            candidate = dir.resolve(stem + "-" + n + ".ogfproject").toAbsolutePath().normalize();
            n++;
        }
        return candidate;
    }

    /** A file name for something called {@code text}, in any script, that every system accepts. */
    public static String fileStem(String text) {
        String s = text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}\\p{M}_-]+", "-");
        if (s.codePointCount(0, s.length()) > 48) s = s.substring(0, s.offsetByCodePoints(0, 48));
        s = s.replaceAll("^-+|-+$", "");
        if (s.isBlank()) return "level";
        // Windows keeps these names for devices.
        return s.matches("con|prn|aux|nul|com\\d|lpt\\d") ? s + "-level" : s;
    }

    private static boolean defaultOpenFolder(Path file) throws IOException {
        Path folder = Files.isDirectory(file) ? file : file.getParent();
        if (folder == null || !Files.exists(folder)) return false;
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        ProcessBuilder pb;
        if (os.contains("win")) {
            pb = new ProcessBuilder("explorer.exe", "/select,", file.toString());
        } else if (os.contains("mac")) {
            pb = new ProcessBuilder("open", "-R", file.toString());
        } else {
            pb = new ProcessBuilder("xdg-open", folder.toString());
        }
        pb.start();
        return true;
    }
}
