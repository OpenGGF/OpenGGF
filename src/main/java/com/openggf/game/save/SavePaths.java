package com.openggf.game.save;

import com.openggf.game.GameId;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;

/** Process save-root policy; production defaults to the historical working-directory path. */
public final class SavePaths {
    public static final String ROOT_PROPERTY = "openggf.saveRoot";

    public static final String CD_BACKUP_RAM = "soniccd";
    public static final String S3_COMPETITION = "s3-competition";
    public static final String S3K_COMPETITION = "s3k-competition";
    private static final String MODDED = "modded";

    private SavePaths() { }

    /** Top-level native save directories cannot also be legacy creator storage. */
    public static boolean isNativeDirectory(String name) {
        return MODDED.equals(name) || CD_BACKUP_RAM.equals(name)
                || S3_COMPETITION.equals(name) || S3K_COMPETITION.equals(name)
                || Arrays.stream(GameId.values()).anyMatch(game -> game.code().equals(name));
    }

    /** Keeps the legacy root for stock launches and bounds the directory name for large mod sets. */
    public static Path forMods(Path root, Set<String> modIds) {
        if (modIds.isEmpty()) return root;
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            // Length prefixes distinguish sets such as [a, bc] and [ab, c].
            for (String id : modIds.stream().sorted().toList()) {
                digest.update((id.length() + ":" + id).getBytes(StandardCharsets.UTF_8));
            }
            return root.resolve(MODDED).resolve(HexFormat.of().formatHex(digest.digest()));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    public static Path root() {
        String configured = System.getProperty(ROOT_PROPERTY);
        return configured == null || configured.isBlank() ? Path.of("saves") : Path.of(configured);
    }
}
