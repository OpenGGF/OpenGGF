package com.openggf.game.save;

import com.openggf.game.soniccd.backupram.CdBackupRam;
import com.openggf.game.soniccd.backupram.CdBackupRamHost;
import com.openggf.game.soniccd.backupram.CdBackupRamVolume;
import com.openggf.game.soniccd.backupram.CdSaveRecord;
import com.openggf.game.soniccd.backupram.CdSaveVariables;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TestCdSaveAvailability {
    @TempDir
    Path root;

    @Test
    void unreadableSlotCannotBeReplacedByInitializationOrLaterGameplay() throws IOException {
        var initial = new byte[CdSaveRecord.FILE_BYTES];
        var original = CdBackupRam.open(initial, CdBackupRamHost.durable(root), 0);
        assertEquals(CdBackupRam.Init.READY, original.initialize());
        var progress = new CdSaveVariables(0x0401, 0x15, 2, 1, 0, 3, 7);
        original.writeVariables(progress);
        var saves = new SaveManager(root);
        saves.flushPendingWrites();
        Path file = root.resolve("soniccd/slot0.json");
        byte[] before = Files.readAllBytes(file);

        var busy = new SaveManager(root, path -> {
            assertEquals(file, path);
            throw new IOException("temporarily locked");
        });
        var visit = CdBackupRam.open(initial, CdBackupRamHost.durable(busy), 0);
        assertFalse(visit.initialize().fatal());
        busy.flushPendingWrites();
        assertArrayEquals(before, Files.readAllBytes(file), "startup replaced the save");
        assertTrue(visit.saveDisabled());
        var transientProgress = new CdSaveVariables(0x0100, 1, 0, 0, 0, 1, 1);
        visit.writeVariables(transientProgress);
        assertEquals(transientProgress, visit.readVariables());
        visit.deviceChanged();
        busy.flushPendingWrites();
        assertArrayEquals(before, Files.readAllBytes(file), "a later write replaced the save");
        assertFalse(Files.exists(file.resolveSibling("slot0.json.corrupt")));

        var next = CdBackupRam.open(initial, CdBackupRamHost.durable(root), 0);
        assertEquals(CdBackupRam.Init.READY, next.initialize());
        assertEquals(progress, next.readVariables());
    }

    @Test
    void malformedDeviceIsPreservedBeforeAReplacementBecomesWritable() throws IOException {
        var initial = new byte[CdSaveRecord.FILE_BYTES];
        var host = CdBackupRamHost.durable(root);
        var bad = new byte[CdBackupRamVolume.INTERNAL_BYTES - 1];
        Arrays.fill(bad, (byte) 0x27);
        host.commitReset(new CdBackupRamHost.Images(bad, null));
        var saves = new SaveManager(root);
        Path file = root.resolve("soniccd/slot0.json");
        byte[] broken = Files.readAllBytes(file);
        Path previous = file.resolveSibling("slot0.json.corrupt");
        Files.writeString(previous, "older backup");

        var visit = CdBackupRam.open(initial, host, 0);
        assertEquals(CdBackupRam.Init.READY, visit.initialize());
        saves.flushPendingWrites();
        assertEquals("older backup", Files.readString(previous));
        assertArrayEquals(broken, Files.readAllBytes(file.resolveSibling("slot0.json.corrupt.1")));
        assertEquals(SaveSlotState.VALID, saves.readSlotSummary("soniccd", 0).state());
        assertArrayEquals(visit.internal().image(), host.load().orElseThrow().internal());
    }

    @Test
    void unavailableStorageUsesHostOutcomeAndStaysUnwritableAcrossRestoreAndDeviceChanged() throws IOException {
        var initial = new byte[CdSaveRecord.FILE_BYTES];
        var original = CdBackupRam.open(initial, CdBackupRamHost.durable(root), 0);
        assertEquals(CdBackupRam.Init.READY, original.initialize());
        var progress = new CdSaveVariables(0x050C, 0x1F, 0x70, 12, 0, 4, 0x3F);
        original.writeVariables(progress);
        var saves = new SaveManager(root);
        saves.flushPendingWrites();
        Path file = root.resolve("soniccd/slot0.json");
        byte[] before = Files.readAllBytes(file);

        var busy = new SaveManager(root, path -> {
            throw new IOException("transient read lock");
        });
        var visit = CdBackupRam.open(initial, CdBackupRamHost.durable(busy), 0);
        CdBackupRam.Init outcome = visit.initialize();
        assertEquals(CdBackupRam.Init.HOST_UNAVAILABLE, outcome);
        assertFalse(outcome.fatal());
        assertTrue(visit.saveDisabled());
        assertEquals(0, visit.commits());

        var tempProgress = new CdSaveVariables(0x0103, 1, 0x10, 3, 0, 1, 1);
        visit.writeVariables(tempProgress);
        assertEquals(tempProgress, visit.readVariables());

        // Even a rewind snapshot claiming saveDisabled=false cannot re-enable writes for this visit.
        var forgedEnabled = new CdBackupRam.Snapshot(
                visit.internal().image(), null, false, visit.readSave().encode());
        visit.rewindAdapter().restore(forgedEnabled);
        assertTrue(visit.saveDisabled());
        var moreTemp = new CdSaveVariables(0x0206, 3, 0x50, 6, 0, 2, 3);
        visit.writeVariables(moreTemp);
        assertEquals(moreTemp, visit.readVariables());
        visit.internal().format();
        visit.deviceChanged();
        busy.flushPendingWrites();

        assertEquals(0, visit.commits());
        assertArrayEquals(before, Files.readAllBytes(file));
        assertFalse(Files.exists(file.resolveSibling("slot0.json.corrupt")));

        var recovered = CdBackupRam.open(initial, CdBackupRamHost.durable(root), 0);
        assertEquals(CdBackupRam.Init.READY, recovered.initialize());
        assertFalse(recovered.saveDisabled());
        assertEquals(progress, recovered.readVariables());
    }

    @Test
    void genuinelyMissingSlotRemainsWritableForPathAndSaveManagerHosts(@TempDir Path secondRoot) throws IOException {
        var initial = new byte[CdSaveRecord.FILE_BYTES];
        var progress = new CdSaveVariables(0x0309, 7, 0x70, 9, 0, 2, 7);

        var byPath = CdBackupRam.open(initial, CdBackupRamHost.durable(root), 0);
        assertEquals(CdBackupRam.Init.READY, byPath.initialize());
        byPath.writeVariables(progress);
        new SaveManager(root).flushPendingWrites();
        var reloadedPath = CdBackupRam.open(initial, CdBackupRamHost.durable(root), 0);
        assertEquals(CdBackupRam.Init.READY, reloadedPath.initialize());
        assertEquals(progress, reloadedPath.readVariables());

        var manager = new SaveManager(secondRoot);
        var byManager = CdBackupRam.open(initial, CdBackupRamHost.durable(manager), 0);
        assertEquals(CdBackupRam.Init.READY, byManager.initialize());
        byManager.writeVariables(progress);
        manager.flushPendingWrites();
        var reloadedManager = CdBackupRam.open(initial, CdBackupRamHost.durable(manager), 0);
        assertEquals(CdBackupRam.Init.READY, reloadedManager.initialize());
        assertEquals(progress, reloadedManager.readVariables());
    }

    @Test
    void structurallyBrokenDeviceIsPreservedWhenSlotPathIsUnknownOrUnmovable(@TempDir Path lockedRoot) throws IOException {
        var initial = new byte[CdSaveRecord.FILE_BYTES];
        var bad = new byte[CdBackupRamVolume.INTERNAL_BYTES - 1];
        Arrays.fill(bad, (byte) 0x5A);

        // durable(SaveManager) does not know the slot path to move the broken file aside.
        var saves = new SaveManager(root);
        CdBackupRamHost.durable(root).commitReset(new CdBackupRamHost.Images(bad, null));
        Path file = root.resolve("soniccd/slot0.json");
        byte[] broken = Files.readAllBytes(file);

        var unknownPathVisit = CdBackupRam.open(initial, CdBackupRamHost.durable(saves), 0);
        assertEquals(CdBackupRam.Init.HOST_UNAVAILABLE, unknownPathVisit.initialize());
        assertTrue(unknownPathVisit.saveDisabled());
        unknownPathVisit.writeVariables(new CdSaveVariables(0x0100, 1, 0, 0, 0, 1, 1));
        unknownPathVisit.deviceChanged();
        saves.flushPendingWrites();
        assertArrayEquals(broken, Files.readAllBytes(file), "unknown-path durable host must preserve broken save");
        assertFalse(Files.exists(file.resolveSibling("slot0.json.corrupt")));

        // durable(Path) must also preserve the broken file if moving it to a unique backup fails.
        CdBackupRamHost.durable(lockedRoot).commitReset(new CdBackupRamHost.Images(bad, null));
        Path lockedDir = lockedRoot.resolve("soniccd");
        Path lockedFile = lockedDir.resolve("slot0.json");
        byte[] lockedBroken = Files.readAllBytes(lockedFile);
        Set<PosixFilePermission> originalPerms = null;
        try {
            originalPerms = Files.getPosixFilePermissions(lockedDir);
            Files.setPosixFilePermissions(lockedDir, EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_EXECUTE));
            if (!Files.isWritable(lockedDir)) {
                var lockedVisit = CdBackupRam.open(initial, CdBackupRamHost.durable(lockedRoot), 0);
                assertEquals(CdBackupRam.Init.HOST_UNAVAILABLE, lockedVisit.initialize());
                assertTrue(lockedVisit.saveDisabled());
                lockedVisit.writeVariables(new CdSaveVariables(0x0100, 1, 0, 0, 0, 1, 1));
                lockedVisit.deviceChanged();
                new SaveManager(lockedRoot).flushPendingWrites();
                assertArrayEquals(lockedBroken, Files.readAllBytes(lockedFile));
                assertFalse(Files.exists(lockedFile.resolveSibling("slot0.json.corrupt")));
            }
        } catch (UnsupportedOperationException ignored) {
            // Non-POSIX filesystem: the unknown-path assertion above still covers unmovable preservation.
        } finally {
            if (originalPerms != null) {
                Files.setPosixFilePermissions(lockedDir, originalPerms);
            }
        }
    }

    @Test
    void malformedCartridgeFieldIsNeverSilentlyDiscardedAndValidCartridgeRoundTrips() throws IOException {
        var initial = new byte[CdSaveRecord.FILE_BYTES];
        var saves = new SaveManager(root);

        // Healthy cartridge round-trip.
        var withCart = CdBackupRam.open(initial, CdBackupRamHost.durable(root), 0x8000);
        assertEquals(CdBackupRam.Init.READY, withCart.initialize());
        assertNotNull(withCart.cartridge());
        saves.flushPendingWrites();
        var reloadedCart = CdBackupRam.open(initial, CdBackupRamHost.durable(root), 0);
        assertEquals(CdBackupRam.Init.READY, reloadedCart.initialize());
        assertNotNull(reloadedCart.cartridge());
        assertArrayEquals(withCart.cartridge().image(), reloadedCart.cartridge().image());

        // Malformed non-string and explicit-null cartridge fields must be treated as broken, not silently dropped.
        String validInternal = Base64.getEncoder().encodeToString(withCart.internal().image());
        Path file = root.resolve("soniccd/slot0.json");
        for (Object badCartridge : new Object[] {123, null}) {
            Map<String, Object> malformed = new LinkedHashMap<>();
            malformed.put("format", "soniccd-backup-ram-1");
            malformed.put("internal", validInternal);
            malformed.put("cartridge", badCartridge);
            saves.writeSlot("soniccd", 0, malformed);
            byte[] before = Files.readAllBytes(file);

            // With durable(SaveManager), the broken save cannot be quarantined and stays protected.
            var protectedVisit = CdBackupRam.open(initial, CdBackupRamHost.durable(saves), 0);
            assertEquals(CdBackupRam.Init.HOST_UNAVAILABLE, protectedVisit.initialize());
            assertTrue(protectedVisit.saveDisabled());
            saves.flushPendingWrites();
            assertArrayEquals(before, Files.readAllBytes(file));

            // With durable(Path), the broken save is quarantined to a unique backup before replacement.
            var quarantinedVisit = CdBackupRam.open(initial, CdBackupRamHost.durable(root), 0);
            assertEquals(CdBackupRam.Init.READY, quarantinedVisit.initialize());
            saves.flushPendingWrites();
            Path expectedBackup = badCartridge != null
                    ? file.resolveSibling("slot0.json.corrupt")
                    : file.resolveSibling("slot0.json.corrupt.1");
            assertArrayEquals(before, Files.readAllBytes(expectedBackup));
        }
    }

    @Test
    void hashWarningWithValidImagesStillRecoversProgress() throws IOException {
        var initial = new byte[CdSaveRecord.FILE_BYTES];
        var original = CdBackupRam.open(initial, CdBackupRamHost.durable(root), 0);
        assertEquals(CdBackupRam.Init.READY, original.initialize());
        var progress = new CdSaveVariables(0x040C, 0x0F, 0x70, 12, 0, 3, 0x1F);
        original.writeVariables(progress);
        var saves = new SaveManager(root);
        saves.flushPendingWrites();

        Path file = root.resolve("soniccd/slot0.json");
        String tampered = Files.readString(file).replace("\"hash\":\"", "\"hash\":\"broken");
        Files.writeString(file, tampered);
        assertEquals(SaveSlotState.HASH_WARNING, saves.readSlotSummary("soniccd", 0).state());

        var recovered = CdBackupRam.open(initial, CdBackupRamHost.durable(root), 0);
        assertEquals(CdBackupRam.Init.READY, recovered.initialize());
        assertFalse(recovered.saveDisabled());
        assertEquals(progress, recovered.readVariables());
        assertFalse(Files.exists(file.resolveSibling("slot0.json.corrupt")));
    }
}
