package com.openggf.mods.mutators;

import com.openggf.game.save.SavePaths;
import com.openggf.mods.ModStateSaveResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The same per-game preferences back Game Setup and each native world. */
final class MutatorSettings {
    private final MutatorPreferenceStore store;
    private MutatorPreferences preferences;
    private Map<String, MutatorSessionState.Configuration> savedRequested;
    private boolean invalidSchema;
    String error = "";

    MutatorSettings(String game, List<OwnedMutator> definitions) {
        Path root = SavePaths.root().toAbsolutePath().normalize().resolve("mutators");
        store = new MutatorPreferenceStore(root, game);
        try { provisionRoot(root); }
        catch (IOException failure) { error = failure.getMessage(); }
        var loaded = store.load();
        preferences = loaded.preferences();
        if (!loaded.successful()) error = loaded.error();
        try { savedRequested = preferences.forSession(definitions); }
        catch (IllegalArgumentException invalid) {
            error = invalid.getMessage();
            invalidSchema = true;
            savedRequested = Map.of();
        }
    }

    Map<String, MutatorSessionState.Configuration> requested() { return savedRequested; }

    void attach(MutatorSessionState state) { savedRequested = state.requested(); }

    boolean save(MutatorSessionState state) {
        var requested = state.requested();
        var latest = store.load();
        // A suspended world can outlive a visit to Game Setup. Preserve later edits
        // to switches this screen has left alone, along with uninstalled owners.
        var entries = new LinkedHashMap<>(latest.successful() ? latest.preferences().entries() : preferences.entries());
        for (var owned : state.definitions()) {
            var key = owned.key();
            var value = requested.get(key);
            var baseline = savedRequested.get(key);
            if (invalidSchema || !Objects.equals(value, baseline)) {
                int schema = owned.definition().schemaVersion();
                var current = entries.get(key);
                if (invalidSchema || baseline == null || current == null || current.schemaVersion() != schema) {
                    entries.put(key, new MutatorPreferences.Entry(schema, value.enabled(), value.options()));
                } else {
                    var options = new LinkedHashMap<>(current.options());
                    value.options().forEach((option, choice) -> {
                        if (!Objects.equals(choice, baseline.options().get(option))) options.put(option, choice);
                    });
                    boolean enabled = value.enabled() == baseline.enabled() ? current.enabled() : value.enabled();
                    entries.put(key, new MutatorPreferences.Entry(schema, enabled, options));
                }
            }
        }
        MutatorPreferences draft;
        try { draft = new MutatorPreferences(preferences.profile(), entries); }
        catch (IllegalArgumentException invalid) { error = invalid.getMessage(); return false; }
        var result = store.save(draft);
        if (result instanceof ModStateSaveResult.Failed failed) {
            error = failed.message();
            return false;
        }
        preferences = draft;
        savedRequested = requested;
        invalidSchema = false;
        error = "";
        return true;
    }

    /** Creates empty host-owned directories without following existing ancestor symlinks. */
    private static void provisionRoot(Path root) throws IOException {
        var pending = new ArrayDeque<Path>();
        for (Path path = root; path != null; path = path.getParent()) {
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                pending.addFirst(path);
            } else if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Settings path must contain only directories, without symlinks");
            }
        }
        for (Path path : pending) {
            try { Files.createDirectory(path); }
            catch (java.nio.file.FileAlreadyExistsException raced) {
                if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) throw raced;
            }
        }
    }
}
