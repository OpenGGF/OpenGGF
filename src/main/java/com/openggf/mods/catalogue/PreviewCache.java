package com.openggf.mods.catalogue;

import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.platform.image.PixelImage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/** Disk previews only. Installed versions, receipts and the withdrawal floor never participate in eviction. */
final class PreviewCache {
    static final int DEFAULT_MIB = 128;
    private static final int MAX_FILES = ModCatalogue.MAX_RELEASES * 3;
    private static final Pattern FILE_NAME = Pattern.compile("[0-9a-f]{64}\\.png");
    private final Path folder;
    private final Path preference;

    PreviewCache(Path state) {
        folder = state.resolve("previews");
        preference = state.resolve("preview-mib");
    }

    record Usage(int limitMiB, long bytes) { }
    private record Cached(Path file, FileTime used, long size) { }

    private int limit() throws IOException {
        if (Files.notExists(preference, LinkOption.NOFOLLOW_LINKS)) return DEFAULT_MIB;
        byte[] bytes = CatalogueFiles.read(preference, 1);
        if (bytes.length != 1 || Byte.toUnsignedInt(bytes[0]) > DEFAULT_MIB)
            throw new IOException("Invalid preview limit");
        return Byte.toUnsignedInt(bytes[0]);
    }

    Usage usage() throws IOException {
        int limit = limit();
        return new Usage(limit, trim((long) limit << 20, MAX_FILES));
    }

    Usage resize(int mib) throws IOException {
        if (mib < 0 || mib > DEFAULT_MIB) throw new IllegalArgumentException("Invalid cache size");
        CatalogueFiles.atomicWrite(preference, new byte[] { (byte) mib });
        return usage();
    }

    Usage clear() throws IOException {
        return new Usage(limit(), trim(0, 0));
    }

    PixelImage cached(Screenshot shot, boolean offline) throws IOException {
        Path target = folder.resolve(shot.fileName());
        CatalogueFiles.requireSafePath(target);
        if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            try {
                var image = CatalogueFiles.image(CatalogueFiles.read(target, shot.size()), shot);
                Files.getFileAttributeView(target, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                        .setTimes(FileTime.fromMillis(System.currentTimeMillis()), null, null);
                return image;
            } catch (IOException invalid) {
                if (offline) throw invalid;
                Files.deleteIfExists(target);
            }
        }
        if (offline) throw new IOException("Preview unavailable offline");
        return null;
    }

    void store(Screenshot shot, byte[] bytes) throws IOException {
        Path target = folder.resolve(shot.fileName());
        long budget = (long) limit() << 20;
        if (budget >= bytes.length) {
            CatalogueFiles.directory(folder);
            trim(budget - bytes.length, MAX_FILES - 1);
            CatalogueFiles.atomicWrite(target, bytes);
        }
    }

    private long trim(long budget, int count) throws IOException {
        CatalogueFiles.requireSafePath(folder);
        if (Files.notExists(folder, LinkOption.NOFOLLOW_LINKS)) return 0;
        List<Cached> files = new ArrayList<>();
        long total = 0;
        try (var stream = Files.newDirectoryStream(folder)) {
            for (Path path : stream) {
                if (!FILE_NAME.matcher(path.getFileName().toString()).matches()) continue;
                var info = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!info.isRegularFile()) continue;
                files.add(new Cached(path, info.lastModifiedTime(), info.size()));
                total += info.size();
            }
        }
        files.sort(Comparator.comparing(Cached::used).thenComparing(Cached::file));
        int remaining = files.size();
        for (Cached file : files) {
            if (total <= budget && remaining <= count) break;
            Files.delete(file.file());
            total -= file.size();
            remaining--;
        }
        return total;
    }
}
