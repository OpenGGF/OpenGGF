package com.openggf.configuration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TestLegacyConfigMigration {

    @Test void nullYamlFallsBackWithoutCrashingStartup() throws Exception {
        Files.writeString(tempDir.resolve("config.yaml"), "null\n");
        var config = assertDoesNotThrow(() -> SonicConfigurationService.createStandalone(tempDir));
        assertEquals(60, config.getInt(SonicConfiguration.FPS));
    }


    @TempDir
    Path tempDir;

    @Test
    void legacyFlatJsonMigratesToYamlAndBacksUp() throws Exception {
        Path json = tempDir.resolve("config.json");
        Path yaml = tempDir.resolve("config.yaml");
        Path bak = tempDir.resolve("config.json.bak");
        Files.writeString(json, "{ \"AUDIO_ENABLED\": false, \"FPS\": 50 }");

        SonicConfigurationService svc = SonicConfigurationService.createStandalone(tempDir);

        assertFalse(svc.getBoolean(SonicConfiguration.AUDIO_ENABLED), "migrated value preserved");
        assertEquals(50, svc.getInt(SonicConfiguration.FPS));
        assertTrue(Files.exists(yaml), "config.yaml written");
        assertTrue(Files.exists(bak), "old config.json renamed to .bak");
        assertFalse(Files.exists(json), "original config.json removed");
        String text = Files.readString(yaml);
        assertTrue(text.contains("audio:"), text);
    }

    @Test
    void legacyMigrationPreservesExistingBackupWithUniqueName() throws Exception {
        Path json = tempDir.resolve("config.json");
        Path yaml = tempDir.resolve("config.yaml");
        Path bak = tempDir.resolve("config.json.bak");
        Path secondBak = tempDir.resolve("config.json.bak.1");
        Files.writeString(json, "{ \"AUDIO_ENABLED\": false, \"FPS\": 50 }");
        Files.writeString(bak, "previous backup");

        SonicConfigurationService svc = SonicConfigurationService.createStandalone(tempDir);

        assertFalse(svc.getBoolean(SonicConfiguration.AUDIO_ENABLED), "migrated value preserved");
        assertTrue(Files.exists(yaml), "config.yaml written");
        assertEquals("previous backup", Files.readString(bak),
                "existing backup must not be overwritten");
        assertTrue(Files.exists(secondBak), "legacy config should move to a unique backup path");
        assertFalse(Files.exists(json), "original config.json removed");
    }

    @Test
    void legacyReadFailureCannotBeHiddenByWritingDefaultYaml() throws Exception {
        Path json = tempDir.resolve("config.json");
        Path yaml = tempDir.resolve("config.yaml");
        // A directory in place of the file gives a real I/O error, including
        // on systems where the test user can read a file without read bits.
        Files.createDirectory(json);
        var blocked = SonicConfigurationService.createStandalone(tempDir);
        Files.move(json, tempDir.resolve("obstruction"));
        String preferences = "{\"DISCORD_RICH_PRESENCE_ENABLED\":false,\"FPS\":50}";
        Files.writeString(json, preferences);
        blocked.ensureConfigFileExists();
        blocked.saveConfig();

        assertFalse(Files.exists(yaml), "a default YAML file would mask the legacy preferences");
        assertEquals(preferences, Files.readString(json));
        assertFalse(blocked.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));

        var recovered = SonicConfigurationService.createStandalone(tempDir);
        assertEquals(50, recovered.getInt(SonicConfiguration.FPS));
        assertFalse(recovered.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        assertEquals(preferences, Files.readString(tempDir.resolve("config.json.bak")));
        assertTrue(Files.isRegularFile(yaml));
    }

    @Test
    void failedYamlPersistence_keepsLegacyConfigUsableAcrossRestart() throws Exception {
        Path json = tempDir.resolve("config.json");
        Path yaml = tempDir.resolve("config.yaml");
        Files.createDirectory(yaml);
        Files.writeString(yaml.resolve("keep"), "forces write failure");
        Files.writeString(json, "{\"DEFAULT_ROM\":\"s1\"}");

        SonicConfigurationService first = SonicConfigurationService.createStandalone(tempDir);

        assertEquals("s1", first.getString(SonicConfiguration.DEFAULT_ROM));
        assertTrue(Files.exists(json), "legacy source must remain after failed YAML persistence");
        assertFalse(Files.exists(tempDir.resolve("config.json.bak")),
                "migration must not claim success when config.yaml cannot be published");

        SonicConfigurationService second = SonicConfigurationService.createStandalone(tempDir);

        assertEquals("s1", second.getString(SonicConfiguration.DEFAULT_ROM),
                "restart must recover the readable legacy configuration");
        assertTrue(Files.exists(json), "legacy source remains available for another retry");
    }

    @Test
    void legacyReadFailureBlocksSettingsApplyAndKeepsPresenceOffInDraft() throws Exception {
        Path json = tempDir.resolve("config.json");
        Path yaml = tempDir.resolve("config.yaml");
        Files.createDirectory(json);
        var blocked = SonicConfigurationService.createStandalone(tempDir);
        Files.move(json, tempDir.resolve("obstruction"));
        String preferences = "{\"DISCORD_RICH_PRESENCE_ENABLED\":false,\"FPS\":50}";
        Files.writeString(json, preferences);

        assertThrows(IOException.class,
                () -> ConfigurationPersistence.apply(blocked, Map.of(SonicConfiguration.HUB_LAST_GAME, "s1")));
        EngineSettingsDraft draft = new EngineSettingsDraft(blocked);
        assertEquals(false, draft.value(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        draft.set(SonicConfiguration.FPS, "50");
        assertThrows(IOException.class, draft::apply);
        assertFalse(Files.exists(yaml));
        assertEquals(preferences, Files.readString(json));
    }

    @Test
    void indeterminateLegacyJsonExistenceDoesNotCreateYaml() throws Exception {
        Path target = tempDir.resolve("external-config.json");
        Path json = tempDir.resolve("config.json");
        Path yaml = tempDir.resolve("config.yaml");
        Files.createSymbolicLink(json, target);

        var blocked = SonicConfigurationService.createStandalone(tempDir);

        assertFalse(blocked.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        blocked.ensureConfigFileExists();
        blocked.saveConfig();
        assertThrows(IOException.class,
                () -> ConfigurationPersistence.apply(blocked, Map.of(SonicConfiguration.HUB_LAST_GAME, "s1")));
        assertFalse(Files.exists(yaml));
        assertTrue(Files.isSymbolicLink(json));

        String preferences = "{\"DISCORD_RICH_PRESENCE_ENABLED\":false,\"FPS\":50}";
        Files.writeString(target, preferences);
        var recovered = SonicConfigurationService.createStandalone(tempDir);
        assertEquals(50, recovered.getInt(SonicConfiguration.FPS));
        assertFalse(recovered.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        assertTrue(Files.isRegularFile(yaml));
    }

    @Test
    void invalidLegacyJsonStillRecoversWithNormalDefaults() throws Exception {
        Path json = tempDir.resolve("config.json");
        Path yaml = tempDir.resolve("config.yaml");
        Files.writeString(json, "{not valid json");

        var recovered = SonicConfigurationService.createStandalone(tempDir);

        assertTrue(recovered.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        assertEquals(60, recovered.getInt(SonicConfiguration.FPS));
        recovered.saveConfig();
        assertTrue(Files.isRegularFile(yaml));
    }
}
