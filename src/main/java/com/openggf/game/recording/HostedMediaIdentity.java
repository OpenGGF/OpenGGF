package com.openggf.game.recording;

import com.openggf.platform.HexBytes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Objects;
import java.util.zip.CRC32;

/** Fingerprint of a verified hosted source's normalized content, independent of its container. */
public record HostedMediaIdentity(String game, long crc32, String sha1) {
    public HostedMediaIdentity {
        Objects.requireNonNull(game, "game");
        sha1 = Objects.requireNonNull(sha1, "sha1").toUpperCase(Locale.ROOT);
        if (!sha1.matches("[0-9A-F]{40}")) throw new IllegalArgumentException("not a SHA-1: " + sha1);
        if (crc32 < 0 || crc32 > 0xFFFFFFFFL) throw new IllegalArgumentException("not a CRC32: " + crc32);
    }

    public static HostedMediaIdentity ofContentIdentity(String game, String identity) {
        // Keep the original hosted-source fingerprint domain for existing manifests.
        byte[] content = ("route-source/v1\0" + identity).getBytes(StandardCharsets.UTF_8);
        var crc = new CRC32();
        crc.update(content);
        try {
            byte[] sha1 = MessageDigest.getInstance("SHA-1").digest(content);
            return new HostedMediaIdentity(game, crc.getValue(), HexBytes.format(sha1));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
