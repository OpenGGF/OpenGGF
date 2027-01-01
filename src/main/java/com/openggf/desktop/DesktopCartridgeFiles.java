package com.openggf.desktop;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** A single linked cartridge with optional small sidecars. No member name becomes a path. */
final class DesktopCartridgeFiles {
    private static final int MIB = 1024 * 1024;
    private static final int MAX_ARCHIVE = 8 * MIB;
    private static final int MAX_ENTRIES = 128;
    private static final String ONE_IMAGE = "Expected one cartridge image (1, 2 or 3 MiB)";
    private static final String TOO_LARGE = "Cartridge archive exceeds the size limit";

    private DesktopCartridgeFiles() {}

    static InputStream open(Path path) throws IOException {
        if (!Files.isRegularFile(path)) throw new IOException("Expected a cartridge file");
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".zip") && !name.endsWith(".7z")) return Files.newInputStream(path);
        if (Files.size(path) > MAX_ARCHIVE) throw new IOException(TOO_LARGE);
        return name.endsWith(".zip") ? zip(path) : sevenZip(path);
    }

    private static InputStream zip(Path file) throws IOException {
        try (var archive = new ZipFile(file.toFile())) {
            var entries = archive.entries();
            var limit = new Limits();
            ZipEntry image = null;
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                if (limit.accept(entry.getSize(), entry.isDirectory())) image = entry;
            }
            if (image == null) throw new IOException(ONE_IMAGE);
            return read(archive.getInputStream(image), image.getSize());
        }
    }

    private static InputStream sevenZip(Path file) throws IOException {
        try (var archive = SevenZFile.builder().setPath(file).setMaxMemoryLimitKiB(64 * 1024).get()) {
            var limit = new Limits();
            SevenZArchiveEntry image = null;
            for (var entry : archive.getEntries()) {
                if (limit.accept(entry.getSize(), entry.isDirectory())) image = entry;
            }
            if (image == null) throw new IOException(ONE_IMAGE);
            return read(archive.getInputStream(image), image.getSize());
        }
    }

    private static InputStream read(InputStream member, long length) throws IOException {
        try (member) {
            byte[] data = member.readNBytes((int) length + 1);
            if (data.length != length) throw new IOException("Inconsistent cartridge length");
            return new ByteArrayInputStream(data);
        }
    }

    private static final class Limits {
        private int count;
        private long remaining = MAX_ARCHIVE;
        private boolean found;

        boolean accept(long size, boolean directory) throws IOException {
            if (++count > MAX_ENTRIES || size < 0 || size > remaining) throw new IOException(TOO_LARGE);
            remaining -= size;
            if (directory || size < MIB || size % MIB != 0 || size > 3 * MIB) return false;
            if (found) throw new IOException(ONE_IMAGE);
            found = true;
            return true;
        }
    }
}
