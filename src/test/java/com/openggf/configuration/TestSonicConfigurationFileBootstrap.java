package com.openggf.configuration;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.openggf.game.launch.HubProgressStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSonicConfigurationFileBootstrap {
    private static final YAMLMapper YAML_MAPPER = new YAMLMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() { };

    @TempDir
    Path tempDir;

    /**
     * Reads a saved config.yaml (grouped/nested) back to a flat map using the same
     * flattening logic the service uses on load.
     */
    private static Map<String, Object> readFlatYaml(Path path) throws IOException {
        Map<String, Object> nested = YAML_MAPPER.readValue(path.toFile(), MAP_TYPE);
        return ConfigFlattener.flatten(nested).flat();
    }

    @Test
    void existingValuesAreKeptAndDefaultsAreNeverBackfilled() throws IOException {
        Path configPath = tempDir.resolve("config.yaml");

        // Write a minimal nested YAML: UP lives at input.player1.up
        Map<String, Object> player1 = new LinkedHashMap<>();
        player1.put("up", "W");
        Map<String, Object> inputSection = new LinkedHashMap<>();
        inputSection.put("player1", player1);
        Map<String, Object> sparseConfig = new LinkedHashMap<>();
        sparseConfig.put("input", inputSection);
        YAML_MAPPER.writeValue(configPath.toFile(), sparseConfig);

        SonicConfigurationService service = SonicConfigurationService.createStandalone(tempDir);

        Map<String, Object> persisted = readFlatYaml(configPath);
        assertEquals("W", persisted.get(SonicConfiguration.UP.name()),
                "Existing value should be preserved");
        assertFalse(persisted.containsKey(SonicConfiguration.SCREEN_WIDTH.name()),
                "defaults are never written into the player's file");
        assertFalse(persisted.containsKey(SonicConfiguration.DOWN.name()),
                "key binding defaults are never written into the player's file");
        assertFalse(persisted.containsKey(SonicConfiguration.DEFAULT_ROM.name()),
                "string defaults are never written into the player's file");
        assertEquals(640, service.getInt(SonicConfiguration.SCREEN_WIDTH),
                "an absent key reads its registered default");
        assertEquals("DOWN", service.getString(SonicConfiguration.DOWN));
        assertTrue(Files.readString(configPath).contains(
                ConfigYamlWriter.FORMAT_KEY + ": " + ConfigYamlWriter.SPARSE_FORMAT),
                "the converted file declares the sparse format");
    }

    @Test
    void ensureConfigFileExists_createsDefaultConfigWhenMissing() throws IOException {
        Path configPath = tempDir.resolve("config.yaml");

        SonicConfigurationService service = SonicConfigurationService.createStandalone(tempDir);

        assertFalse(Files.exists(configPath));

        service.ensureConfigFileExists();

        assertTrue(Files.exists(configPath), "First startup should materialize config.yaml");

        Map<String, Object> savedConfig = readFlatYaml(configPath);
        assertTrue(savedConfig.isEmpty(),
                "a fresh install writes no settings: every key reads its default");
        assertEquals(640, service.getInt(SonicConfiguration.SCREEN_WIDTH));
        assertFalse(service.getString(SonicConfiguration.DEFAULT_ROM).isEmpty());
        assertTrue(Files.readString(configPath).contains(ConfigYamlWriter.FORMAT_KEY));
        // The registered defaults are what every unset key reads.
        assertEquals("NORMAL", service.getString(SonicConfiguration.WIDESCREEN_DORMANT_STYLE));
        assertEquals("Q", service.getString(SonicConfiguration.FRAME_STEP_KEY));
        assertEquals("", service.getString(SonicConfiguration.PLAYBACK_MOVIE_PATH));
        assertTrue(service.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED));
        assertEquals("act", service.getString(SonicConfiguration.REWIND_BUDGET_SCOPE));
        assertEquals("10", service.getString(SonicConfiguration.REWIND_BUDGET_SECONDS));
        assertTrue(service.getBoolean(SonicConfiguration.REWIND_REFILL_ON_LIFE_LOSS));
        assertTrue(service.getBoolean(SonicConfiguration.REWIND_BONUS_STAGES));
        assertTrue(service.getBoolean(SonicConfiguration.REWIND_SPECIAL_STAGES));
        assertFalse(service.getBoolean(SonicConfiguration.LIVE_REWIND_DETERMINISM_AUDIT));
        assertEquals("R", service.getString(SonicConfiguration.LIVE_REWIND_KEY));
        assertTrue(service.getBoolean(SonicConfiguration.TITLE_SCREEN_ON_STARTUP));
        assertFalse(service.getBoolean(SonicConfiguration.LEVEL_SELECT_ON_STARTUP));
        assertTrue(service.getBoolean(SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP));
        assertTrue(service.getBoolean(SonicConfiguration.SKIP_MOD_ZONE_TITLE_CARDS));
        assertFalse(savedConfig.containsKey(SonicConfiguration.SCREEN_WIDTH_PIXELS.name()),
                "derived width must not be persisted");
        assertTrue(service.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        assertTrue(service.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_SHOW_TIMER));
        assertTrue(service.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_SHOW_ZONE));
    }

    @Test
    void malformedConfigIsQuarantinedBeforeSavingDefaults() throws IOException {
        Path configPath = tempDir.resolve("config.yaml");
        Path corruptPath = tempDir.resolve("config.yaml.corrupt");
        String malformed = "debug: [";

        Files.writeString(configPath, malformed);

        SonicConfigurationService service = SonicConfigurationService.createStandalone(tempDir);
        service.saveConfig();

        assertTrue(Files.exists(corruptPath), "malformed config should be quarantined");
        assertEquals(malformed, Files.readString(corruptPath),
                "quarantine copy must preserve the unreadable config bytes");
        assertTrue(Files.exists(configPath), "saving should create a fresh config.yaml");
        assertTrue(readFlatYaml(configPath).isEmpty(), "a fresh file carries no settings");
        assertEquals("s2", service.getString(SonicConfiguration.DEFAULT_ROM));
    }

    @Test
    void failedReadProtectsPreferencesFromLaterSavesAndKeepsPresenceOffUntilRetry() throws IOException {
        var original = SonicConfigurationService.createStandalone(tempDir);
        original.setConfigValue(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED, false);
        original.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        original.saveConfig();
        Path file = tempDir.resolve("config.yaml");
        String before = Files.readString(file);

        var unavailable = SonicConfigurationService.createStandalone(tempDir, ignored -> {
            throw new IOException("sharing violation");
        });
        assertFalse(unavailable.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        var key = SonicConfiguration.HUB_LAST_GAME;
        String previous = unavailable.getString(key);
        String next = "s2".equals(previous) ? "s1" : "s2";
        assertThrows(IOException.class,
                () -> ConfigurationPersistence.apply(unavailable, Map.of(key, next)));
        assertEquals(previous, unavailable.getString(key));
        unavailable.saveConfig();
        assertEquals(before, Files.readString(file));

        var retry = SonicConfigurationService.createStandalone(tempDir);
        assertFalse(retry.getBoolean(SonicConfiguration.AUDIO_ENABLED));
        assertFalse(retry.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        ConfigurationPersistence.apply(retry, Map.of(key, next));
        assertEquals(next, SonicConfigurationService.createStandalone(tempDir).getString(key));
    }

    @Test
    void temporaryYamlFailureCannotTriggerLegacyMigration() throws IOException {
        Path yaml = tempDir.resolve("config.yaml");
        Path json = tempDir.resolve("config.json");
        String preferences = "discord:\n  enabled: false\n";
        String legacy = "{\"FPS\": 42}";
        Files.writeString(yaml, preferences);
        Files.writeString(json, legacy);

        var service = SonicConfigurationService.createStandalone(tempDir, ignored -> {
            throw new IOException("sharing violation");
        });
        assertEquals(preferences, Files.readString(yaml));
        assertEquals(legacy, Files.readString(json));
        assertFalse(Files.exists(tempDir.resolve("config.json.bak")));
        assertFalse(service.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
    }

    @Test
    void transientConfigReadFailureLeavesExistingFileInPlace() throws IOException {
        Path configPath = tempDir.resolve("config.yaml");
        Files.writeString(configPath, "audio:\n  enabled: false\n");

        SonicConfigurationService service = SonicConfigurationService.createStandalone(tempDir, file -> {
            throw new IOException("sharing violation");
        });

        assertEquals("audio:\n  enabled: false\n", Files.readString(configPath));
        assertFalse(Files.exists(tempDir.resolve("config.yaml.corrupt")),
                "transient I/O must not quarantine config.yaml");
        assertTrue(service.getBoolean(SonicConfiguration.AUDIO_ENABLED),
                "service falls back to bundled defaults when the file is temporarily unreadable");
    }

    @Test
    void successfulQuarantineKeepsNormalDefaultsIncludingDiscordPresence() throws IOException {
        Path configPath = tempDir.resolve("config.yaml");
        Files.writeString(configPath, "debug: [");

        SonicConfigurationService service = SonicConfigurationService.createStandalone(tempDir);

        assertTrue(Files.exists(tempDir.resolve("config.yaml.corrupt")));
        assertTrue(service.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        service.saveConfig();
        assertTrue(Files.isRegularFile(configPath));
    }

    @Test
    void failedQuarantineProtectsMalformedConfigAndKeepsPresenceOffUntilRetry() throws IOException {
        Path configPath = tempDir.resolve("config.yaml");
        Path legacyPath = tempDir.resolve("config.json");
        String malformed = "debug: [";
        String legacy = "{\"FPS\": 42}";
        Files.writeString(configPath, malformed);
        Files.writeString(legacyPath, legacy);
        Files.writeString(tempDir.resolve("config.yaml.corrupt"), "occupied");
        for (int i = 1; i < 1000; i++) {
            Files.createFile(tempDir.resolve("config.yaml.corrupt." + i));
        }

        SonicConfigurationService blocked = SonicConfigurationService.createStandalone(tempDir);

        assertFalse(blocked.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        blocked.ensureConfigFileExists();
        blocked.saveConfig();
        assertThrows(IOException.class,
                () -> ConfigurationPersistence.apply(blocked, Map.of(SonicConfiguration.HUB_LAST_GAME, "s1")));
        assertEquals(malformed, Files.readString(configPath));
        assertEquals(legacy, Files.readString(legacyPath));
        assertFalse(Files.exists(tempDir.resolve("config.json.bak")));

        Files.delete(tempDir.resolve("config.yaml.corrupt"));
        SonicConfigurationService recovered = SonicConfigurationService.createStandalone(tempDir);
        assertEquals(malformed, Files.readString(tempDir.resolve("config.yaml.corrupt")));
        assertEquals(42, recovered.getInt(SonicConfiguration.FPS));
        assertTrue(recovered.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
    }

    @Test
    void indeterminateYamlExistenceProtectsPreferencesUntilHealthyRestart() throws IOException {
        Path restricted = Files.createDirectory(tempDir.resolve("restricted"));
        var original = SonicConfigurationService.createStandalone(restricted);
        original.setConfigValue(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED, false);
        original.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        original.setConfigValue(SonicConfiguration.FPS, 50);
        original.saveConfig();
        Path yaml = restricted.resolve("config.yaml");
        Path json = restricted.resolve("config.json");
        String before = Files.readString(yaml);
        String legacy = "{\"FPS\": 42}";
        Files.writeString(json, legacy);

        Set<PosixFilePermission> originalPerms = Files.getPosixFilePermissions(restricted);
        SonicConfigurationService blocked;
        boolean exercisedIndeterminate;
        try {
            Files.setPosixFilePermissions(restricted, EnumSet.noneOf(PosixFilePermission.class));
            exercisedIndeterminate = !Files.exists(yaml) && !Files.notExists(yaml);
            blocked = SonicConfigurationService.createStandalone(restricted);
        } finally {
            Files.setPosixFilePermissions(restricted, originalPerms);
        }

        if (exercisedIndeterminate) {
            assertFalse(blocked.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
            blocked.ensureConfigFileExists();
            blocked.saveConfig();
            assertThrows(IOException.class,
                    () -> ConfigurationPersistence.apply(blocked, Map.of(SonicConfiguration.HUB_LAST_GAME, "s1")));
            assertEquals(before, Files.readString(yaml));
            assertEquals(legacy, Files.readString(json));
            assertFalse(Files.exists(restricted.resolve("config.json.bak")));

            var recovered = SonicConfigurationService.createStandalone(restricted);
            assertFalse(recovered.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
            assertFalse(recovered.getBoolean(SonicConfiguration.AUDIO_ENABLED));
            assertEquals(50, recovered.getInt(SonicConfiguration.FPS));
        }
    }

    @Test
    void danglingYamlSymlinkIsProtectedAndKeepsPresenceOffUntilTargetReturns() throws IOException {
        Path target = tempDir.resolve("external-config.yaml");
        Path yaml = tempDir.resolve("config.yaml");
        Path json = tempDir.resolve("config.json");
        Files.createSymbolicLink(yaml, target);
        Files.writeString(json, "{\"FPS\": 42}");

        SonicConfigurationService blocked = SonicConfigurationService.createStandalone(tempDir);

        assertFalse(blocked.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        blocked.ensureConfigFileExists();
        blocked.saveConfig();
        assertThrows(IOException.class,
                () -> ConfigurationPersistence.apply(blocked, Map.of(SonicConfiguration.HUB_LAST_GAME, "s1")));
        assertTrue(Files.isSymbolicLink(yaml));
        assertFalse(Files.exists(target));
        assertFalse(Files.exists(tempDir.resolve("config.json.bak")));

        Files.writeString(target, "discord:\n  enabled: false\ndisplay:\n  fps: 50\n");
        SonicConfigurationService recovered = SonicConfigurationService.createStandalone(tempDir);
        assertFalse(recovered.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        assertEquals(50, recovered.getInt(SonicConfiguration.FPS));
    }

    @Test
    void hubGameChangeAndSettingsDraftCannotOverwritePreferencesAfterReadFailure() throws IOException {
        var original = SonicConfigurationService.createStandalone(tempDir);
        original.setConfigValue(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED, false);
        original.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        original.setConfigValue(SonicConfiguration.FPS, 50);
        original.saveConfig();
        Path file = tempDir.resolve("config.yaml");
        String before = Files.readString(file);

        var unavailable = SonicConfigurationService.createStandalone(tempDir, ignored -> {
            throw new IOException("sharing violation");
        });
        assertFalse(unavailable.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));

        HubProgressStore hubStore = new HubProgressStore(unavailable);
        hubStore.rememberGame("s1");
        hubStore.flush();
        assertEquals(before, Files.readString(file));

        EngineSettingsDraft draft = new EngineSettingsDraft(unavailable);
        assertEquals(false, draft.value(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        draft.set(SonicConfiguration.FPS, "50");
        assertThrows(IOException.class, draft::apply);
        assertEquals(before, Files.readString(file));

        var retry = SonicConfigurationService.createStandalone(tempDir);
        assertFalse(retry.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        assertFalse(retry.getBoolean(SonicConfiguration.AUDIO_ENABLED));
        assertEquals(50, retry.getInt(SonicConfiguration.FPS));

        HubProgressStore healthyStore = new HubProgressStore(retry);
        healthyStore.rememberGame("s1");
        healthyStore.flush();
        var afterSave = SonicConfigurationService.createStandalone(tempDir);
        assertEquals("s1", afterSave.getString(SonicConfiguration.HUB_LAST_GAME));
        assertFalse(afterSave.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        assertFalse(afterSave.getBoolean(SonicConfiguration.AUDIO_ENABLED));
        assertEquals(50, afterSave.getInt(SonicConfiguration.FPS));
    }
}
