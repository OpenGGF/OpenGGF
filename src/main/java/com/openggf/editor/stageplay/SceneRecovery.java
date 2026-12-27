package com.openggf.editor.stageplay;

import com.fasterxml.jackson.databind.ObjectMapper;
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

    /** A scene that was not saved: its {@code assetRoot} is where its pictures and sounds are, {@code origin} the file it was opened from. */
    record Copy(String id, String name, Path assetRoot, Path origin, long savedAtMillis) { }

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
                if (!Files.isRegularFile(scene(id))) continue;
                try {
                    var about = mapper.readValue(Files.readAllBytes(file), About.class);
                    copies.add(new Copy(id, about.name(), Path.of(about.assetRoot()), about.origin() == null ? null : Path.of(about.origin()), about.savedAtMillis()));
                } catch (IOException | IllegalArgumentException unreadable) { LOGGER.warning("Ignoring a scene copy: " + unreadable.getMessage()); }
            }
        } catch (IOException unreadable) { LOGGER.warning("Cannot look for scene copies: " + unreadable.getMessage()); }
        copies.sort(Comparator.comparingLong(Copy::savedAtMillis).reversed());
        return List.copyOf(copies);
    }

    /** Scenes never change once they are made, so writing one later still writes what it was now. */
    Future<Boolean> write(Copy copy, StageplayScene scene) {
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
                return true;
            } catch (IOException failure) {
                LOGGER.warning("Scene copy skipped: " + failure.getMessage());
                return false;
            }
        });
    }

    StageplayScene read(Copy copy) throws IOException { return StageplayStore.readScene(scene(copy.id())); }

    void delete(String id) {
        worker.submit(() -> {
            try {
                Files.deleteIfExists(about(id));
                Files.deleteIfExists(scene(id));
            } catch (IOException failure) { LOGGER.warning("Scene copy stays: " + failure.getMessage()); }
        });
    }

    static boolean await(Future<?> work) {
        try { return !Boolean.FALSE.equals(work.get()); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return false; }
        catch (ExecutionException failure) { LOGGER.warning("Scene copy failed: " + failure.getCause()); return false; }
    }

    private Path scene(String id) { return folder.resolve(id + SCENE); }
    private Path about(String id) { return folder.resolve(id + ABOUT); }
}
