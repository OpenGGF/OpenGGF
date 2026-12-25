package com.openggf.trace.replay.runs;

import com.openggf.game.soniccd.backupram.CdBackupRam;
import com.openggf.game.soniccd.backupram.CdBackupRamVolume;
import com.openggf.game.soniccd.backupram.CdSaveRecord;
import com.openggf.game.soniccd.backupram.CdSaveVariables;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestCdBk2SaveStart {
    private static final CdSaveVariables QUARTZ = new CdSaveVariables(0x0309, 0, 0x70, 9, 0, 0, 0);
    @TempDir Path scratch;

    @Test
    void startsWithAValidatedInternalDeviceAndIsolatesItsWrites() throws Exception {
        byte[] save = save();
        var host = CdBk2SaveStart.read(movie("StartsFromSaveRam True", save), sha(save)).orElseThrow();
        var ram = CdBackupRam.open(new byte[CdSaveRecord.FILE_BYTES], host, 0);
        assertNull(ram.cartridge());
        assertEquals(CdBackupRam.Init.READY, ram.initialize());
        assertEquals(QUARTZ, ram.readVariables());

        var changed = new CdSaveVariables(0x040C, 0, 0x70, 12, 0, 0, 0);
        ram.writeVariables(changed);
        assertEquals(changed, ram.readVariables());
        var independent = CdBackupRam.open(new byte[CdSaveRecord.FILE_BYTES], host, 0);
        assertEquals(CdBackupRam.Init.READY, independent.initialize());
        assertEquals(QUARTZ, independent.readVariables());
    }

    @Test
    void rejectsMissingMismatchedAndExternalSaveRam() throws Exception {
        byte[] save = save();
        Path movie = movie("StartsFromSaveRam True", save);
        String hash = sha(save);
        assertThrows(IOException.class, () -> CdBk2SaveStart.read(movie, "0".repeat(64)));
        assertThrows(IOException.class, () -> CdBk2SaveStart.read(movie, null));
        Path noMember = movie("StartsFromSaveRam True", null);
        assertThrows(IOException.class, () -> CdBk2SaveStart.read(noMember, hash));
        Path hidden = movie("StartsFromSaveRam False", save);
        assertThrows(IOException.class, () -> CdBk2SaveStart.read(hidden, hash));
        save[0] = 1;
        Path external = movie("StartsFromSaveRam True", save);
        assertThrows(IOException.class, () -> CdBk2SaveStart.read(external, sha(save)));
        assertTrue(CdBk2SaveStart.read(movie("", null), null).isEmpty());
    }

    private static byte[] save() {
        var internal = CdBackupRamVolume.formatted(CdBackupRamVolume.INTERNAL_BYTES);
        var record = CdSaveRecord.decode(new byte[CdSaveRecord.FILE_BYTES]);
        record.store(QUARTZ);
        assertTrue(internal.write(CdSaveRecord.FILE_NAME, 0, CdSaveRecord.FILE_BLOCKS, record.encode()));
        byte[] external = CdBackupRamVolume.formatted(0x80000).image();
        byte[] save = java.util.Arrays.copyOf(external, external.length + internal.size());
        System.arraycopy(internal.image(), 0, save, external.length, internal.size());
        return save;
    }

    private Path movie(String extraHeader, byte[] image) throws IOException {
        Path path = Files.createTempFile(scratch, "cd-", ".bk2");
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.putNextEntry(new ZipEntry("Header.txt"));
            zip.write(("Core Genplus-gx\nPlatform GEN\nemuVersion Version 2.11\n" + extraHeader + "\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            if (image != null) {
                zip.putNextEntry(new ZipEntry("MovieSaveRam.bin"));
                zip.write(image);
                zip.closeEntry();
            }
        }
        return path;
    }

    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
