package com.openggf.data;

import com.openggf.platform.HexBytes;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.zip.CRC32;

/**
 * Size, CRC32 and SHA-1 of a byte range. Callers decide which images to admit.
 * Session and attract identities use the separate SHA-256 helpers.
 */
public record RomFingerprint(long size, String crc32Hex, String sha1Hex) {
    private static final int BLOCK_SIZE = 8192;

    public static RomFingerprint of(byte[] data) {
        return of(data, 0, data.length);
    }

    public static RomFingerprint of(byte[] data, int offset, int length) {
        CRC32 crc = new CRC32();
        crc.update(data, offset, length);
        MessageDigest sha1 = sha1();
        sha1.update(data, offset, length);
        return finish(length, crc, sha1);
    }

    /** Fingerprint exactly the logical view, including every part of a lock-on image. */
    public static RomFingerprint fromReader(RomByteReader reader) {
        CRC32 crc = new CRC32();
        MessageDigest sha1 = sha1();
        int length = update(reader, sha1, crc);
        return finish(length, crc, sha1);
    }

    public static String sha256(RomByteReader reader) throws NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        update(reader, digest, null);
        return HexBytes.format(digest.digest());
    }

    public static String sha256(Rom rom) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        if (rom.getClass() == Rom.class) {
            rom.updateDigest(digest);
        } else {
            // An adapter can supply its own bytes (or I/O failure) through readAllBytes.
            digest.update(rom.readAllBytes());
        }
        return HexBytes.format(digest.digest());
    }

    static int update(RomByteReader reader, MessageDigest digest, CRC32 crc) {
        int size = reader.size();
        // Only the stock reader guarantees that copyTo sees the same bytes as slice.
        byte[] scratch = reader.getClass() == RomByteReader.class ? new byte[Math.min(BLOCK_SIZE, size)] : null;
        for (int offset = 0; offset < size;) {
            int count = Math.min(BLOCK_SIZE, size - offset);
            byte[] block = scratch;
            if (block == null) block = reader.slice(offset, count);
            else reader.copyTo(offset, block, 0, count);
            if (crc != null) crc.update(block, 0, count);
            digest.update(block, 0, count);
            offset += count;
        }
        return size;
    }

    private static MessageDigest sha1() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 unavailable", e);
        }
    }

    private static RomFingerprint finish(int length, CRC32 crc, MessageDigest sha1) {
        return new RomFingerprint(length,
                String.format("%08X", crc.getValue()),
                HexBytes.formatUpper(sha1.digest()));
    }

    /** True when the CRC32 and SHA-1 both match, ignoring case. */
    public boolean matches(String crc32Hex, String sha1Hex) {
        return this.crc32Hex.equalsIgnoreCase(crc32Hex) && this.sha1Hex.equalsIgnoreCase(sha1Hex);
    }

    @Override
    public String toString() {
        return "size=" + size + " CRC32=" + crc32Hex + " SHA-1=" + sha1Hex;
    }
}
