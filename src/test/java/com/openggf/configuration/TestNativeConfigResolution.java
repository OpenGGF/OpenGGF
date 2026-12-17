package com.openggf.configuration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestNativeConfigResolution {

    @TempDir
    Path tempDir;

    @Test
    void macosAppBundleUsesEditableSiblingConfig() throws Exception {
        Path macOsDir = Files.createDirectories(
                tempDir.resolve("OpenGGF.app").resolve("Contents").resolve("MacOS"));
        Path executable = Files.createFile(macOsDir.resolve("OpenGGF.bin"));
        Path editableConfig = Files.createFile(tempDir.resolve("config.yaml"));
        Files.createFile(macOsDir.resolve("config.yaml"));

        assertEquals(editableConfig.toFile(),
                SonicConfigurationService.resolveNativeConfigForExecutable(executable.toFile()));
    }

    @Test
    void nonBundleNativeExecutableUsesExecutableAdjacentConfig() throws Exception {
        Path binDir = Files.createDirectories(tempDir.resolve("bin"));
        Path executable = Files.createFile(binDir.resolve("OpenGGF"));

        assertEquals(binDir.resolve("config.yaml").toFile(),
                SonicConfigurationService.resolveNativeConfigForExecutable(executable.toFile()));
    }

    @Test
    void nativeLegacyJsonMigratesBesideSelectedSettingsNotWorkingDirectory() throws Exception {
        assertLegacyMigratesBeside(Files.createDirectories(tempDir.resolve("install")),
                tempDir.resolve("install").resolve("OpenGGF"));
    }

    @Test
    void macosBundleLegacyJsonMigratesBesideTheApp() throws Exception {
        Path install = Files.createDirectories(tempDir.resolve("install"));
        Path macOsDir = Files.createDirectories(
                install.resolve("OpenGGF.app").resolve("Contents").resolve("MacOS"));
        assertLegacyMigratesBeside(install, macOsDir.resolve("OpenGGF.bin"));
    }

    /**
     * Launched from an unrelated working directory, a native build must migrate the
     * player's legacy config.json beside its selected config.yaml, and must neither
     * read nor rename a config.json that merely sits in the working directory.
     */
    private void assertLegacyMigratesBeside(Path settingsDir, Path executable) throws Exception {
        Files.createFile(executable);
        Path work = Files.createDirectories(tempDir.resolve("work"));
        String player = "{\"DISCORD_RICH_PRESENCE_ENABLED\":false,\"FPS\":50}";
        String foreign = "{\"DISCORD_RICH_PRESENCE_ENABLED\":true,\"FPS\":42}";
        Files.writeString(settingsDir.resolve("config.json"), player);
        Files.writeString(work.resolve("config.json"), foreign);

        String originalUserDirectory = System.getProperty("user.dir");
        SonicConfigurationService service;
        try {
            System.setProperty("user.dir", work.toString());
            service = SonicConfigurationService.createForNativeExecutable(executable.toFile());
            service.ensureConfigFileExists();
        } finally {
            System.setProperty("user.dir", originalUserDirectory);
        }

        assertEquals(50, service.getInt(SonicConfiguration.FPS));
        assertFalse(service.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED));
        assertTrue(Files.isRegularFile(settingsDir.resolve("config.yaml")));
        assertEquals(player, Files.readString(settingsDir.resolve("config.json.bak")));
        assertFalse(Files.exists(settingsDir.resolve("config.json")));
        assertEquals(foreign, Files.readString(work.resolve("config.json")),
                "an unrelated working-directory config.json must stay untouched");
        assertFalse(Files.exists(work.resolve("config.json.bak")));
        assertFalse(Files.exists(work.resolve("config.yaml")));
    }
}
