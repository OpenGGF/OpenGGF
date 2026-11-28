package com.openggf.mods;

import com.openggf.io.ModAssetRoot;
import com.openggf.io.PixelImage;
import com.openggf.io.PngCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestModCardArt {
    @TempDir Path directory;

    @Test
    void readsPackagedPngWithoutLoadingModCode() throws IOException {
        int[] argb = new int[124 * 76];
        argb[0] = 0xFF123456;
        argb[1] = 0x7889ABCD;
        var pixels = new PixelImage(124, 76, argb);
        try (var assets = packageAsset(encode(pixels))) {
            var card = ModCardArt.read(assets, "art/card.png");
            assertEquals(124, card.width());
            assertEquals(76, card.height());
            assertArrayEquals(new byte[] {0x12, 0x34, 0x56, (byte) 0xFF,
                    (byte) 0x89, (byte) 0xAB, (byte) 0xCD, 0x78}, java.util.Arrays.copyOf(card.rgba(), 8));
        }
    }

    @Test
    void rejectsAspectThatDoesNotMatchTheCardArtArea() throws IOException {
        try (var assets = packageAsset(encode(PixelImage.blank(124, 124)))) {
            assertThrows(IOException.class, () -> ModCardArt.read(assets, "art/card.png"));
        }
    }

    @Test
    void rejectsLargeImageBeforeDecode() throws IOException {
        try (var assets = packageAsset(encode(PixelImage.blank(257, 1)))) {
            assertThrows(IOException.class, () -> ModCardArt.read(assets, "art/card.png"));
        }
    }

    private byte[] encode(PixelImage image) throws IOException {
        Path path = directory.resolve("image.png");
        PngCodec.write(path, image);
        return Files.readAllBytes(path);
    }

    private ModAssetRoot packageAsset(byte[] bytes) throws IOException {
        Path path = directory.resolve("fixture.jar");
        try (var jar = new JarOutputStream(Files.newOutputStream(path))) {
            jar.putNextEntry(new JarEntry("art/card.png"));
            jar.write(bytes);
            jar.closeEntry();
        }
        return ModAssetRoot.jar(directory, path);
    }
}
