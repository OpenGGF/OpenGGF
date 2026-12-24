package com.openggf.trace.replay.runs;

import com.openggf.platform.HexBytes;
import com.openggf.debug.playback.Bk2Archive;
import com.openggf.game.soniccd.backupram.CdBackupRamHost;
import com.openggf.game.soniccd.backupram.CdBackupRamVolume;

import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Optional;
import java.util.zip.ZipFile;

/** Movie start media for a Sonic CD run. No stage observation supplies backup-RAM bytes. */
final class CdBk2SaveStart {
    private static final int GPGX_EXTERNAL_BYTES = 0x80000;
    private static final int GPGX_SAVE_BYTES = GPGX_EXTERNAL_BYTES + CdBackupRamVolume.INTERNAL_BYTES;
    private static final String MEMBER = "MovieSaveRam.bin";

    private CdBk2SaveStart() { }

    static Optional<CdBackupRamHost> read(Path movie, String expectedSha256) throws IOException {
        try (var zip = new ZipFile(movie.toFile())) {
            var headerEntry = Bk2Archive.findUniqueEntry(zip, "Header.txt");
            if (headerEntry == null) throw new IOException("Sonic CD BK2 is missing Header.txt");
            String header = Bk2Archive.readText(zip, headerEntry, 64 * 1024);
            if (headerFlag(header, "StartsFromSavestate")
                    || Bk2Archive.findUniqueEntry(zip, "Core.bin") != null
                    || Bk2Archive.findUniqueEntry(zip, "CoreText.txt") != null) {
                throw new IOException("Sonic CD run cannot start from a savestate");
            }
            boolean anchored = headerFlag(header, "StartsFromSaveRam");
            var entry = Bk2Archive.findUniqueEntry(zip, MEMBER);
            if (!anchored && entry == null && expectedSha256 == null) return Optional.empty();
            if (!anchored || entry == null || expectedSha256 == null) {
                throw new IOException("Sonic CD SaveRAM start requires the header flag, " + MEMBER + " and its metadata SHA-256");
            }
            if (!"Genplus-gx".equals(headerValue(header, "Core"))
                    || !"GEN".equals(headerValue(header, "Platform"))
                    || !"Version 2.11".equals(headerValue(header, "emuVersion"))) {
                throw new IOException("Sonic CD movie SaveRAM requires BizHawk 2.11 Genplus-gx");
            }
            byte[] save;
            try (var in = Bk2Archive.openEntry(zip, entry, GPGX_SAVE_BYTES)) {
                save = in.readAllBytes();
            }
            if (save.length != GPGX_SAVE_BYTES) throw new IOException("Unexpected BizHawk 2.11 GPGX SaveRAM size");
            if (!sha256(save).equals(expectedSha256)) throw new IOException("Sonic CD movie SaveRAM SHA-256 mismatch");
            byte[] emptyExternal = CdBackupRamVolume.formatted(GPGX_EXTERNAL_BYTES).image();
            if (!Arrays.equals(save, 0, GPGX_EXTERNAL_BYTES, emptyExternal, 0, emptyExternal.length)) {
                throw new IOException("Sonic CD movie SaveRAM includes unsupported external backup data");
            }
            byte[] internal = Arrays.copyOfRange(save, GPGX_EXTERNAL_BYTES, save.length);
            return Optional.of(CdBackupRamHost.replayInternalImage(internal));
        }
    }

    private static boolean headerFlag(String header, String key) throws IOException {
        String value = headerValue(header, key);
        if (value == null || value.equalsIgnoreCase("false")) return false;
        if (value.equalsIgnoreCase("true")) return true;
        throw new IOException("Invalid Sonic CD BK2 header flag " + key);
    }

    private static String headerValue(String header, String key) throws IOException {
        String value = null;
        for (String line : header.split("\\R")) {
            int separator = line.indexOf(' ');
            if (separator < 0 || !line.substring(0, separator).equalsIgnoreCase(key)) continue;
            if (value != null) throw new IOException("Duplicate Sonic CD BK2 header " + key);
            value = line.substring(separator + 1).strip();
        }
        return value;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexBytes.format(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
