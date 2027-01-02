package com.openggf.tools.modsdk;

import com.openggf.game.PlayableSkinValidation;
import com.openggf.io.ModInputLimits;
import com.openggf.level.Pattern;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.ModType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.SortedSet;
import java.util.TreeSet;

/** Builds only the declared poses. A template folder may also hold private references and old conversions. */
final class PlayableSkinPack {
    private static final String MANIFEST = DefaultModRepositoryScanner.MANIFEST_PATH;

    private PlayableSkinPack() { }

    static String assetName(int frame) {
        return "art/pose-" + frame + ".ggfs";
    }

    static int pack(Path input, Path output) throws IOException {
        Path work = input.toAbsolutePath().normalize();
        requireFolder(work);
        requireFolder(work.resolve("pack"));
        requireFolder(work.resolve("pack/META-INF"));
        Path file = requireFile(work.resolve("pack").resolve(MANIFEST));
        ModInputLimits limits = ModInputLimits.production();
        byte[] yaml;
        try (var stream = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            yaml = stream.readNBytes(Math.toIntExact(limits.maxMetadataBytes() + 1));
        }
        ModManifest manifest;
        try {
            manifest = new ModManifestParser(limits).parse(yaml);
        } catch (ModManifestException invalid) {
            throw new IllegalArgumentException(file + ": " + invalid.getMessage(), invalid);
        }
        SortedSet<Integer> frames = frames(manifest);

        // Never package the working folder or write conversions back to the artist's project.
        Path staging = Files.createTempDirectory("ggfmod-skin-");
        try {
            Files.createDirectory(staging.resolve("META-INF"));
            Files.write(staging.resolve(MANIFEST), yaml);
            Files.createDirectory(staging.resolve("art"));
            ArtConverter converter = new ArtConverter(limits);
            for (int frame : frames) {
                String stem = "pose-" + frame;
                Path png = requireFile(work.resolve(stem + ".png"));
                Path sheet = requireFile(work.resolve(stem + "-sheet.yaml"));
                try {
                    var built = converter.buildSheet(png, sheet);
                    PlayableSkinValidation.validateSheet(built.sheet());
                    requireDrawing(built.sheet().patterns());
                    Files.write(staging.resolve(assetName(frame)), built.encodedGgfs());
                } catch (IllegalArgumentException invalid) {
                    throw new IllegalArgumentException(stem + ": " + invalid.getMessage(), invalid);
                }
            }
            JarPackager.packageDirectoryWithReport(staging, output, true);
            return frames.size();
        } finally {
            try (var files = Files.walk(staging)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static void requireDrawing(Pattern[] tiles) {
        for (Pattern tile : tiles) {
            for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
                for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                    if (tile.getPixel(x, y) != 0) return;
                }
            }
        }
        throw new IllegalArgumentException("Blank pose. Paint with colours 1–15 from the sheet palette.");
    }

    private static SortedSet<Integer> frames(ModManifest manifest) {
        if (manifest.type() != ModType.PATCH || manifest.entrypoint() != null || manifest.campaign() != null
                || !manifest.audioOverrides().isEmpty() || !manifest.sfxOverrides().isEmpty() || manifest.artOverrides().isEmpty()) {
            throw new IllegalArgumentException("Use the data-only playable pose manifest from skin template --id.");
        }
        var frames = new TreeSet<Integer>();
        manifest.artOverrides().forEach((raw, asset) -> {
            int frame = PlayableSkinValidation.validateKey(manifest.baseGame(), raw).frameIndex();
            if (!assetName(frame).equals(asset)) {
                throw new IllegalArgumentException(raw + " must map to " + assetName(frame));
            }
            if (!frames.add(frame)) {
                throw new IllegalArgumentException("Only one character can use pose-" + frame + ".png per template.");
            }
        });
        return frames;
    }

    private static void requireFolder(Path path) throws IOException {
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Expected a template folder from skin template --id: " + path);
        }
    }

    private static Path requireFile(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Expected a regular template file: " + path);
        }
        return path;
    }
}
