package com.openggf.configuration;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/** Internal persistence boundary for engine-owned, already validated preference edits. */
public final class ConfigurationPersistence {
    private ConfigurationPersistence() { }

    /**
     * Whether the player's configuration file already existed when it was loaded (an earlier
     * install), as opposed to one this run created; read once at startup by the hub's setup guide.
     */
    public static boolean loadedExistingFile(SonicConfigurationService config) {
        return Objects.requireNonNull(config, "config").loadedFromExistingFile();
    }

    /** Directory containing the active config, even before it has been written. */
    public static Path configDirectory(SonicConfigurationService config) {
        return Objects.requireNonNull(config, "config").configDirectory();
    }

    /** Publish the candidate file before exposing any changes to live configuration readers. */
    public static void apply(SonicConfigurationService config, Map<SonicConfiguration, Object> changes)
            throws IOException {
        apply(config, changes, Map.of());
    }

    public static void apply(SonicConfigurationService config, Map<SonicConfiguration, Object> changes,
            Map<HubPreference, String> hubPreferences) throws IOException {
        Objects.requireNonNull(config, "config");
        Map<SonicConfiguration, Object> candidate = Map.copyOf(changes);
        for (SonicConfiguration key : candidate.keySet()) {
            if (!ConfigCatalog.meta(key).persisted()) throw new IllegalArgumentException("Derived setting: " + key);
        }
        config.applySettings(candidate, Map.copyOf(hubPreferences));
    }
}
