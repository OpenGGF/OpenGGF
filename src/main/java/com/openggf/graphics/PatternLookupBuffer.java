package com.openggf.graphics;

import com.openggf.platform.memory.MemoryUtil;

import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.*;

/**
 * one-row texture that maps pattern index to atlas tile coordinates.
 * Stores RGBA8 where R=tileX, G=tileY.
 */
public final class PatternLookupBuffer {
    private int textureId = 0;
    private int size = 0;
    private ByteBuffer uploadBuffer;

    public void init(int size) {
        if (size <= 0) {
            return;
        }
        if (textureId == 0) {
            textureId = glGenTextures();
        }
        this.size = size;

        glBindTexture(GL_TEXTURE_2D, textureId);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, size, 1, 0, GL_RGBA,
                GL_UNSIGNED_BYTE, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    public void upload(byte[] data, int size) {
        if (data == null || size <= 0) {
            return;
        }
        if (textureId == 0 || this.size != size) {
            init(size);
        }
        if (uploadBuffer == null || uploadBuffer.capacity() < data.length) {
            uploadBuffer = MemoryUtil.memAlloc(data.length);
        }
        uploadBuffer.clear().put(data).flip();
        glBindTexture(GL_TEXTURE_2D, textureId);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, size, 1, GL_RGBA, GL_UNSIGNED_BYTE, uploadBuffer);
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    public int getTextureId() {
        return textureId;
    }

    public int getSize() {
        return size;
    }

    public void cleanup() {
        if (textureId != 0) {
            glDeleteTextures(textureId);
        }
        textureId = 0;
        size = 0;
        uploadBuffer = null;
    }
}
