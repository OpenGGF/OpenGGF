package com.openggf.tools;

import com.openggf.platform.memory.BufferUtils;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Reads RGBA8 texture bytes identically on desktop GL and ES. */
public final class RgbaTextureTestReadback {
    private RgbaTextureTestReadback() {}

    public static byte[] read(int texture, int width, int height) {
        int previous = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int framebuffer = glGenFramebuffers();
        try {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            glReadBuffer(GL_COLOR_ATTACHMENT0);
            assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_READ_FRAMEBUFFER));
            byte[] result = new byte[Math.multiplyExact(Math.multiplyExact(width, height), 4)];
            var pixels = BufferUtils.createByteBuffer(result.length);
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            pixels.get(result);
            return result;
        } finally {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, previous);
            glDeleteFramebuffers(framebuffer);
        }
    }
}
