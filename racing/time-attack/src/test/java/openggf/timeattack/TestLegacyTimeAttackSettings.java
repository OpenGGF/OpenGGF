package openggf.timeattack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class TestLegacyTimeAttackSettings {
    @TempDir Path directory;

    @Test void importsGeneratedYamlScalarsCommentsAndQuotedTextWithoutChangingTheOriginal() throws Exception {
        String yaml = """
                format: 2
                timeAttack:
                  retryKey: F6 # retry
                  menuKey: F10
                  net:
                    hostPort: 30001
                    displayName: 'Tails'' #1'
                    lastJoinAddress: "host:1234#code"
                    masterUrl: "wss://example.test/master?token=one#two"
                    masterTrustInsecure: true
                  hud:
                    minimap: false
                other:
                  retryKey: F1
                """;
        Path source = Files.writeString(directory.resolve("config.yaml"), yaml);
        MemoryModStorage storage = new MemoryModStorage();
        LegacyTimeAttackSettings.importOnce(storage, directory);
        TimeAttackSettings settings = TimeAttackSettings.load(storage);
        assertEquals(295, settings.retryKey());
        assertEquals(30001, settings.hostPort());
        assertEquals("Tails' #1", settings.displayName());
        assertFalse(settings.encode().contains("lastJoinAddress"));
        assertFalse(settings.encode().contains("host:1234#code"));
        // A non-blank legacy URL becomes a Custom master, as written.
        assertEquals(new MasterSelection.Custom("wss://example.test/master?token=one#two"), settings.masterSelection());
        assertTrue(settings.masterTrustInsecure());
        assertFalse(settings.minimap());
        assertEquals(yaml, Files.readString(source));
        Files.writeString(source, "timeAttack:\n  retryKey: F1\n");
        LegacyTimeAttackSettings.importOnce(storage, directory);
        assertEquals(295, TimeAttackSettings.load(storage).retryKey());
    }

    @Test void importsLegacyJsonBackupAndLetsYamlOverridesWin() throws Exception {
        Files.writeString(directory.resolve("config.json.bak"), """
                {"TIME_ATTACK_RETRY_KEY": 294,
                 "TIME_ATTACK_NET_HOST_PORT": 30002,
                 "TIME_ATTACK_NET_DISPLAY_NAME": "Tails \\u00e9",
                 "TIME_ATTACK_HUD_MINIMAP": false}
                """);
        Files.writeString(directory.resolve("config.yaml"), "timeAttack:\n  net:\n    hostPort: 30003\n");
        MemoryModStorage storage = new MemoryModStorage();
        LegacyTimeAttackSettings.importOnce(storage, directory);
        TimeAttackSettings settings = TimeAttackSettings.load(storage);
        assertEquals(294, settings.retryKey());
        assertEquals(30003, settings.hostPort());
        assertEquals("Tails é", settings.displayName());
        assertFalse(settings.minimap());
    }

    @Test void liveJsonRetryOutranksYamlBackupsButNotLiveYaml() throws Exception {
        Files.writeString(directory.resolve("config.json"), "{\"TIME_ATTACK_RETRY_KEY\":295}");
        Files.writeString(directory.resolve("config.yaml.bak.2"), "timeAttack: {retryKey: F1}\n");
        Path live = Files.writeString(directory.resolve("config.yaml"), "format: 2\n");
        var storage = new MemoryModStorage();
        LegacyTimeAttackSettings.importOnce(storage, directory);
        assertEquals(295, TimeAttackSettings.load(storage).retryKey());
        Files.writeString(live, "timeAttack: {retryKey: F2}\n");
        var second = new MemoryModStorage();
        LegacyTimeAttackSettings.importOnce(second, directory);
        assertEquals(291, TimeAttackSettings.load(second).retryKey());
    }

    @Test void existingModSettingsAreNeverOverwritten() throws Exception {
        Files.writeString(directory.resolve("config.yaml"), "timeAttack:\n  retryKey: F1\n");
        MemoryModStorage storage = new MemoryModStorage();
        storage.write(TimeAttackSettings.FILE_NAME, "retryKey=295\nhostPort=31000\n");
        LegacyTimeAttackSettings.importOnce(storage, directory);
        assertEquals(295, TimeAttackSettings.load(storage).retryKey());
        assertEquals(31000, TimeAttackSettings.load(storage).hostPort());
    }

    @Test void badValuesDoNotDiscardOtherValidPreferences() throws Exception {
        Files.writeString(directory.resolve("config.yaml"), """
                timeAttack:
                  retryKey: NOT_A_KEY
                  net:
                    hostPort: -1
                    displayName: "Runner"
                    masterTrustInsecure: perhaps
                """);
        MemoryModStorage storage = new MemoryModStorage();
        LegacyTimeAttackSettings.importOnce(storage, directory);
        TimeAttackSettings settings = TimeAttackSettings.load(storage);
        assertEquals(82, settings.retryKey());
        assertEquals(27888, settings.hostPort());
        assertEquals("Runner", settings.displayName());
        assertFalse(settings.masterTrustInsecure());
    }

    @Test void brokenOlderBackupCannotHideALaterRetryKey() throws Exception {
        Files.writeString(directory.resolve("config.yaml.bak"), "timeAttack: [");
        MemoryModStorage storage = new MemoryModStorage();
        assertThrows(java.io.IOException.class, () -> LegacyTimeAttackSettings.importOnce(storage, directory));
        assertTrue(storage.list().isEmpty());
        Files.writeString(directory.resolve("config.yaml.bak.2"), "timeAttack: {retryKey: F6}\n");
        Files.writeString(directory.resolve("config.yaml"), "format: 2\n");
        LegacyTimeAttackSettings.importOnce(storage, directory);
        assertEquals(295, TimeAttackSettings.load(storage).retryKey());
    }

    @Test void oversizedConfigDoesNotCreateAMigrationResult() throws Exception {
        Files.write(directory.resolve("config.yaml"), new byte[1024 * 1024 + 1]);
        MemoryModStorage storage = new MemoryModStorage();
        assertThrows(java.io.IOException.class, () -> LegacyTimeAttackSettings.importOnce(storage, directory));
        assertTrue(storage.list().isEmpty());
    }
    @Test void newestNumberedBackupRestoresPreferencesLostDuringCoreConfigRewrite() throws Exception {
        Files.writeString(directory.resolve("config.yaml.bak"), "timeAttack: {retryKey: F1}\n");
        Files.writeString(directory.resolve("config.yaml.bak.2"), "timeAttack: {retryKey: F2}\n");
        Files.writeString(directory.resolve("config.yaml.bak.10"), "timeAttack: {retryKey: F6}\n");
        Files.writeString(directory.resolve("config.yaml"), "format: 2\naudio: {volume: 0.5}\n");
        MemoryModStorage storage = new MemoryModStorage();
        LegacyTimeAttackSettings.importOnce(storage, directory);
        assertEquals(295, TimeAttackSettings.load(storage).retryKey());
    }


    @org.junit.jupiter.api.Test void aBlankLegacyMasterUrlKeepsTheBuildDefault() {
        TimeAttackSettings blank = new TimeAttackSettings();
        LegacyTimeAttackSettings.apply(blank, java.util.Map.of("TIME_ATTACK_NET_MASTER_URL", "  "));
        assertEquals(new MasterSelection.BuildDefault(), blank.masterSelection());
        TimeAttackSettings custom = new TimeAttackSettings();
        LegacyTimeAttackSettings.apply(custom, java.util.Map.of("TIME_ATTACK_NET_MASTER_URL", "multi.openggf.com"));
        assertEquals(new MasterSelection.Custom("multi.openggf.com"), custom.masterSelection());
    }
}
