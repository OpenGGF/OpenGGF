package com.openggf.desktop;

import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlFrameProfile;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.tools.RgbaTextureTestReadback;
import com.openggf.platform.memory.BufferUtils;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;

class TestBenchmarkGlDriver {
    @Test
    void countsClientWritesOnceAndPreservesThePixelsAndDriver() {
        try (var context = PresentationOffscreenTestContext.openConfigured(32, 32, ENGINE_CORE)) {
            var original = GL.driver();
            if (GL.isEmbedded()) {
                assertThrows(IllegalStateException.class, GlFrameProfile::open);
                assertSame(original, GL.driver());
                return;
            }
            try (var meter = GlFrameProfile.open()) {
                assertThrows(IllegalStateException.class, GlFrameProfile::open);
                assertSame(meter, GL.driver());
                int texture = glGenTextures();
                int pbo = glGenBuffers();
                try {
                    glBindTexture(GL_TEXTURE_2D, texture);
                    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 2, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
                    glBindBuffer(GL_PIXEL_UNPACK_BUFFER, pbo);
                    glBufferData(GL_PIXEL_UNPACK_BUFFER, 32L, GL_STREAM_DRAW);
                    assertEquals(0, meter.uploads());

                    byte[] pixels = {1, 2, 3, 4, 5, 6, 7, 8};
                    ByteBuffer data = BufferUtils.createByteBuffer(16);
                    data.put(pixels).flip().position(4);
                    glBufferSubData(GL_PIXEL_UNPACK_BUFFER, 8L, data);
                    glTexSubImage2D(GL_TEXTURE_2D, 0, 1, 0, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, 8L);
                    glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
                    data.rewind(); // Eight bytes available, four requested.
                    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, data);
                    glFinish();
                    assertArrayEquals(pixels, RgbaTextureTestReadback.read(texture, 2, 1));
                    assertEquals(GL_NO_ERROR, glGetError());
                    assertEquals(4, meter.bufferBytes());
                    assertEquals(4, meter.textureBytes());
                    assertEquals(4, meter.unpackBytes());
                    assertEquals(3, meter.uploads());
                    assertTrue(meter.uploadNs() >= meter.longestUploadNs());
                    meter.reset();
                    assertEquals(0, meter.textureBytes() + meter.bufferBytes() + meter.unpackBytes());
                    assertEquals(0, meter.finishNs() + meter.uploadNs() + meter.longestUploadNs() + meter.uploads());
                } finally {
                    glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
                    glDeleteBuffers(pbo);
                    glDeleteTextures(texture);
                }
            }
            assertSame(original, GL.driver());
        }
    }

    @Test
    void sizesFloatChannelsAndRejectsUnknownFormatsInsteadOfReportingZero() {
        assertEquals(64, BenchmarkGlDriver.pixels(8, 2, GL_RED, GL_FLOAT));
        assertEquals(256, BenchmarkGlDriver.pixels(8, 2, GL_RGBA, GL_FLOAT));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkGlDriver.pixels(8, 2, -1, GL_FLOAT));
    }
}
