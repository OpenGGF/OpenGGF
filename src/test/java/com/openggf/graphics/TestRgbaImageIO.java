package com.openggf.graphics;

import com.openggf.platform.image.PngPixels;

import com.openggf.platform.image.PngCodec;
import com.openggf.tests.TestTempFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestRgbaImageIO {

    @Test
    void headerRejectsOverflowBeforeAllocatingRowsOrPixels() {
        var header = ByteBuffer.allocate(33);
        header.putLong(0x89504E470D0A1A0AL).putInt(13).putInt(0x49484452);
        header.putInt(1 << 27).putInt(1).put((byte) 8).put((byte) 6);
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class, () -> PngCodec.info(header.array()));
        header.putInt(16, 32768).putInt(20, 32768);
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class, () -> PngCodec.info(header.array()));
    }

    @Test
    void saveAndLoadPng_roundTripsPixels() throws Exception {
        RgbaImage image = new RgbaImage(2, 2, new int[]{
                0xFFFF0000,
                0xFF00FF00,
                0x00010203,
                0x800A0B0C
        });
        Path png = TestTempFiles.createTempFile("rgba-image", ".png");

        ScreenshotCapture.savePNG(image, png);
        RgbaImage loaded = ScreenshotCapture.loadPNG(png);

        assertEquals(2, loaded.width());
        assertEquals(2, loaded.height());
        assertEquals(0xFFFF0000, loaded.argb(0, 0));
        assertEquals(0xFF00FF00, loaded.argb(1, 0));
        assertTrue(ScreenshotCapture.imagesMatch(image, loaded, 0).matched());
    }

    @ParameterizedTest
    @ValueSource(strings = {"titlescreen/cloud-l.png", "icon/openggf-32.png"})
    void packagedPngsMatchStbRgba(String resource) throws Exception {
        byte[] encoded;
        try (var stream = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(stream);
            encoded = stream.readAllBytes();
        }
        var input = ByteBuffer.allocateDirect(encoded.length).put(encoded).flip();
        var image = PngCodec.decode(encoded);
        try (var stack = MemoryStack.stackPush()) {
            var width = stack.mallocInt(1);
            var height = stack.mallocInt(1);
            var channels = stack.mallocInt(1);
            for (boolean flip : new boolean[] { false, true }) {
                STBImage.stbi_set_flip_vertically_on_load_thread(flip ? 1 : 0);
                ByteBuffer stb = STBImage.stbi_load_from_memory(input, width, height, channels, 4);
                assertNotNull(stb, STBImage::stbi_failure_reason);
                try {
                    assertEquals(width.get(0), image.getWidth());
                    assertEquals(height.get(0), image.getHeight());
                    assertArrayEquals(bytes(stb), bytes(PngPixels.rgba(image, flip)));
                } finally {
                    STBImage.stbi_image_free(stb);
                }
            }
        } finally {
            STBImage.stbi_set_flip_vertically_on_load_thread(0);
        }
    }

    private static byte[] bytes(ByteBuffer buffer) {
        byte[] bytes = new byte[buffer.remaining()];
        buffer.duplicate().get(bytes);
        return bytes;
    }
}
