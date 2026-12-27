package com.openggf.editor.stageplay;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.serialization.EngineMappers;
import com.openggf.stageplay.StageplayScene;
import com.openggf.stageplay.StageplayStore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.logging.Logger;

/**
 * Copies of scenes with unsaved work, for when the program ends before they are saved. Each scene has its own copy in
 * the editor's folder; writing happens beside the editor so that directing never waits for the disk.
 */
final class SceneRecovery {
    private static final Logger LOGGER = Logger.getLogger(SceneRecovery.class.getName());
    private static final String SCENE = ".stageplay", ABOUT = ".json";

    /**
     * A scene that was not saved: its {@code assetRoot} is where its pictures and sounds are, {@code origin} the file it
     * was opened from, and {@code revision} what the copy held when it was listed.
     */
    record Copy(String id, String name, Path assetRoot, Path origin, long savedAtMillis, String revision) { }

    private record About(String name, String assetRoot, String origin, long savedAtMillis) { }

    private final Path folder;
    private final ObjectMapper mapper = EngineMappers.json();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "openggf-scene-recovery");
        thread.setDaemon(true);
        return thread;
    });

    SceneRecovery(Path folder) { this.folder = Objects.requireNonNull(folder, "folder").toAbsolutePath().normalize(); }

    /** Newest first. A copy that cannot be read is left alone and not offered. */
    List<Copy> list() {
        await(worker.submit(() -> { }));
        if (!Files.isDirectory(folder)) return List.of();
        var copies = new ArrayList<Copy>();
        try (var files = Files.list(folder)) {
            for (Path file : files.filter(path -> path.toString().endsWith(ABOUT)).toList()) {
                String name = file.getFileName().toString(), id = name.substring(0, name.length() - ABOUT.length());
                if (has(id)) find(id).ifPresent(copies::add);
            }
        } catch (IOException unreadable) { LOGGER.warning("Cannot look for scene copies: " + unreadable.getMessage()); }
        copies.sort(Comparator.comparingLong(Copy::savedAtMillis).reversed());
        return List.copyOf(copies);
    }

    private Optional<Copy> find(String id) {
        try {
            var about = mapper.readValue(Files.readAllBytes(about(id)), About.class);
            return Optional.of(new Copy(id, about.name(), Path.of(about.assetRoot()), about.origin() == null ? null : Path.of(about.origin()),
                    about.savedAtMillis(), EditorProjectStore.revision(scene(id))));
        } catch (IOException | IllegalArgumentException unreadable) {
            LOGGER.warning("Ignoring a scene copy: " + unreadable.getMessage());
            return Optional.empty();
        }
    }

    /** Whether there is a copy under {@code id}. */
    boolean has(String id) { return Files.isRegularFile(about(id)) && Files.isRegularFile(scene(id)); }

    /**
     * Scenes never change once they are made, so writing one later still writes what it was now. {@code from}, the copy
     * that the scene was brought back from or null, has had its day once this one is there.
     */
    Future<Boolean> write(Copy copy, StageplayScene scene, Copy from) {
        return worker.submit(() -> {
            try {
                Files.createDirectories(folder);
                StageplayStore.write(scene(copy.id()), scene);
                Path staged = Files.createTempFile(folder, ".scene-", ".tmp");
                try {
                    Files.write(staged, mapper.writeValueAsBytes(new About(copy.name(), copy.assetRoot().toString(),
                            copy.origin() == null ? null : copy.origin().toString(), copy.savedAtMillis())));
                    Files.move(staged, about(copy.id()), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } finally { Files.deleteIfExists(staged); }
                if (from != null) removeAsListed(from);
                return true;
            } catch (IOException failure) {
                LOGGER.warning("Scene copy skipped: " + failure.getMessage());
                return false;
            }
        });
    }

    StageplayScene read(Copy copy) throws IOException { return StageplayStore.readScene(scene(copy.id())); }

    void delete(String id) { worker.submit(() -> remove(id)); }

    /** Deletes a copy that was listed, unless somebody has written it again since. */
    void discard(Copy listed) { worker.submit(() -> removeAsListed(listed)); }

    private void removeAsListed(Copy listed) {
        if (has(listed.id()) && find(listed.id()).filter(listed::equals).isPresent()) remove(listed.id());
    }

    private void remove(String id) {
        try {
            Files.deleteIfExists(about(id));
            Files.deleteIfExists(scene(id));
        } catch (IOException failure) { LOGGER.warning("Scene copy stays: " + failure.getMessage()); }
    }

    static boolean await(Future<?> work) {
        try { return !Boolean.FALSE.equals(work.get()); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return false; }
        catch (ExecutionException failure) { LOGGER.warning("Scene copy failed: " + failure.getCause()); return false; }
    }

    private Path scene(String id) { return folder.resolve(id + SCENE); }
    private Path about(String id) { return folder.resolve(id + ABOUT); }
}
