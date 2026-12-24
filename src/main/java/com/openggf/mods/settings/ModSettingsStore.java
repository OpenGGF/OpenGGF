package com.openggf.mods.settings;

import com.openggf.mods.ModStorage;
import com.openggf.mods.scene.host.ModStorageFactory;
import com.openggf.mods.state.VersionedSettings;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Owner-scoped persistence for ordinary mod settings on top of {@link ModStorage}.
 *
 * <p>Values are stored in {@code <saveRoot>/mods/<owner>/settings.txt} using canonical
 * {@link VersionedSettings} format ({@code formatVersion=1}). Loading never overwrites a
 * malformed or unreadable file; only an explicit {@link #save} writes new bytes.</p>
 */
public final class ModSettingsStore {
    public static final String SETTINGS_FILE = "settings.txt";

    public enum LoadStatus {
        /** No saved file exists yet; schema defaults are active. */
        DEFAULT,
        /** Saved file loaded cleanly and every known option validated. */
        LOADED,
        /** Format version matched, but one or more entries were malformed and fell back to defaults. */
        PARTIAL_RECOVERY,
        /** Saved file was unreadable, corrupt, or had an unsupported formatVersion; all defaults shown. */
        RECOVERED_DEFAULTS
    }

    public record LoadResult(ModSettingsValues values, LoadStatus status,
                             List<String> recoveredOptionIds, String diagnostic) {
        public LoadResult {
            Objects.requireNonNull(values, "values");
            Objects.requireNonNull(status, "status");
            recoveredOptionIds = List.copyOf(Objects.requireNonNull(recoveredOptionIds, "recoveredOptionIds"));
        }

        public boolean recovered() {
            return status == LoadStatus.PARTIAL_RECOVERY || status == LoadStatus.RECOVERED_DEFAULTS;
        }
    }

    public sealed interface SaveResult permits SaveResult.Saved, SaveResult.Failed {
        boolean successful();

        record Saved() implements SaveResult {
            @Override public boolean successful() { return true; }
        }

        record Failed(String message) implements SaveResult {
            public Failed {
                message = message == null || message.isBlank() ? "Save failed" : message;
            }

            @Override public boolean successful() { return false; }
        }

        static SaveResult saved() { return new Saved(); }

        static SaveResult failed(String message) { return new Failed(message); }
    }

    private final ModStorage storage;

    public ModSettingsStore(ModStorage storage) {
        this.storage = Objects.requireNonNull(storage, "storage");
    }

    public static ModSettingsStore forOwner(Path saveRoot, String verifiedOwner) {
        return new ModSettingsStore(ModStorageFactory.forOwner(
                Objects.requireNonNull(saveRoot, "saveRoot"), verifiedOwner));
    }

    public LoadResult load(ModSettingsSchema schema) {
        Objects.requireNonNull(schema, "schema");
        Optional<String> raw;
        boolean listed;
        try {
            raw = storage.read(SETTINGS_FILE);
            listed = raw.isPresent() || storage.list().contains(SETTINGS_FILE);
        } catch (SecurityException | java.io.UncheckedIOException unavailable) {
            return new LoadResult(schema.defaults(), LoadStatus.RECOVERED_DEFAULTS, allIds(schema),
                    safeMessage(unavailable));
        }
        if (raw.isEmpty()) {
            if (!listed) {
                return new LoadResult(schema.defaults(), LoadStatus.DEFAULT, List.of(), null);
            }
            return new LoadResult(schema.defaults(), LoadStatus.RECOVERED_DEFAULTS, allIds(schema),
                    "Saved settings file could not be read");
        }
        return parseLoaded(schema, raw.get());
    }

    public SaveResult save(ModSettingsSchema schema, ModSettingsValues values) {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(values, "values");
        try {
            ModSettingsValues validated = new ModSettingsValues(schema, values.asMap());
            String encoded = validated.serialize(schema);
            LoadResult verified = parseLoaded(schema, encoded);
            if (verified.status() != LoadStatus.LOADED || !verified.values().equals(validated)) {
                return SaveResult.failed("Serialized settings failed round-trip verification");
            }
            boolean written = storage.write(SETTINGS_FILE, encoded);
            return written ? SaveResult.saved() : SaveResult.failed("Storage rejected settings write");
        } catch (SecurityException | java.io.UncheckedIOException | IllegalArgumentException failure) {
            return SaveResult.failed(safeMessage(failure));
        }
    }

    private static LoadResult parseLoaded(ModSettingsSchema schema, String text) {
        if (text.isBlank()) {
            return new LoadResult(schema.defaults(), LoadStatus.RECOVERED_DEFAULTS, allIds(schema),
                    "Saved settings file is empty");
        }
        Map<String, String> entries = new LinkedHashMap<>();
        Set<String> duplicateKeys = new LinkedHashSet<>();
        boolean malformedLine = false;
        String versionRaw = null;
        boolean duplicateVersion = false;
        for (String line : text.split("\\R", -1)) {
            if (line.isEmpty()) continue;
            if (line.isBlank()) {
                malformedLine = true;
                continue;
            }
            int equal = line.indexOf('=');
            if (equal <= 0) {
                malformedLine = true;
                continue;
            }
            String key = line.substring(0, equal).trim();
            String value = line.substring(equal + 1).trim();
            if (key.isEmpty()) {
                malformedLine = true;
                continue;
            }
            if (VersionedSettings.VERSION_KEY.equals(key)) {
                if (versionRaw != null) duplicateVersion = true;
                else versionRaw = value;
                continue;
            }
            if (entries.containsKey(key)) {
                duplicateKeys.add(key);
            } else {
                entries.put(key, value);
            }
        }
        if (duplicateVersion || versionRaw == null) {
            return new LoadResult(schema.defaults(), LoadStatus.RECOVERED_DEFAULTS, allIds(schema),
                    "Missing or duplicate formatVersion");
        }
        int version;
        try {
            version = Integer.parseInt(versionRaw);
        } catch (NumberFormatException invalid) {
            return new LoadResult(schema.defaults(), LoadStatus.RECOVERED_DEFAULTS, allIds(schema),
                    "Invalid formatVersion: " + versionRaw);
        }
        if (version != ModSettingsSchema.CURRENT_FORMAT_VERSION) {
            return new LoadResult(schema.defaults(), LoadStatus.RECOVERED_DEFAULTS, allIds(schema),
                    "Unsupported settings formatVersion: " + version);
        }

        Map<String, Object> resolved = new LinkedHashMap<>(schema.entries().size());
        List<String> recovered = new ArrayList<>();
        for (ModSettingsSchema.Entry entry : schema.entries()) {
            String id = entry.id();
            if (duplicateKeys.contains(id)) {
                resolved.put(id, entry.option().defaultValue());
                recovered.add(id);
                continue;
            }
            String rawValue = entries.get(id);
            if (rawValue == null) {
                resolved.put(id, entry.option().defaultValue());
                continue;
            }
            try {
                resolved.put(id, ModSettingsValues.parseWireValue(entry.option(), rawValue));
            } catch (IllegalArgumentException invalid) {
                resolved.put(id, entry.option().defaultValue());
                recovered.add(id);
            }
        }
        ModSettingsValues values = new ModSettingsValues(schema, resolved);
        if (malformedLine || !recovered.isEmpty()) {
            String reason = !recovered.isEmpty()
                    ? "Recovered invalid setting values: " + String.join(", ", recovered)
                    : "Ignored malformed line(s) in saved settings";
            return new LoadResult(values, LoadStatus.PARTIAL_RECOVERY, recovered, reason);
        }
        return new LoadResult(values, LoadStatus.LOADED, List.of(), null);
    }

    private static List<String> allIds(ModSettingsSchema schema) {
        return schema.entries().stream().map(ModSettingsSchema.Entry::id).toList();
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }
}
