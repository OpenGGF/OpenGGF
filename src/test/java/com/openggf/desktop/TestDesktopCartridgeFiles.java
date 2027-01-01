package com.openggf.desktop;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZMethod;
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class TestDesktopCartridgeFiles {
    private static final int MIB = 1024 * 1024;
    @TempDir Path dir;

    @Test void memberNamesNeverBecomePathsAndSidecarsNeverReachTheReader() throws IOException {
        byte[] image = new byte[MIB];
        image[321] = 5;
        Path raw = Files.write(dir.resolve("sample.gen"), image);
        Path zip = dir.resolve("one.ZIP");
        try (var out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("notes"));
            out.write(9);
            out.putNextEntry(new ZipEntry("../other-name"));
            out.write(image);
        }
        Path packed = dir.resolve("sample.7z");
        try (var out = new SevenZOutputFile(packed.toFile())) {
            out.setContentCompression(SevenZMethod.COPY);
            var entry = new SevenZArchiveEntry();
            entry.setName("inner/subfolder/item");
            out.putArchiveEntry(entry);
            out.write(image);
            out.closeArchiveEntry();
        }
        for (Path path : new Path[]{raw, zip, packed}) {
            try (var input = DesktopCartridgeFiles.open(path)) {
                assertArrayEquals(image, input.readAllBytes(), path.toString());
            }
        }
        try (var contents = Files.list(dir)) {
            assertEquals(3, contents.count());
        }
    }

    @Test void rejectsAmbiguousOversizedAndEmptyArchives() throws IOException {
        for (int[] sizes : new int[][]{{MIB, 3 * MIB}, {MIB, 8 * MIB}, {3}, new int[129]}) {
            Path file = dir.resolve("ambiguous.zip");
            try (var out = new ZipOutputStream(Files.newOutputStream(file))) {
                int counter = 0;
                var block = new byte[8192];
                for (int size : sizes) {
                    out.putNextEntry(new ZipEntry(Integer.toString(counter++)));
                    for (int i = 0; i < size; i += block.length) out.write(block, 0, Math.min(size - i, block.length));
                }
            }
            assertThrows(IOException.class, () -> DesktopCartridgeFiles.open(file));
        }
    }
}
