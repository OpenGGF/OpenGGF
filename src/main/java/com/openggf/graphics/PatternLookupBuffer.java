package com.openggf.graphics;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE;

/**
 * 1D texture that maps pattern index to atlas tile coordinates.
 * Stores RGBA8 where R=tileX, G=tileY, B=atlas page.
 */
public final class PatternLookupBuffer {
    private int textureId = 0;
    private int size = 0;
    // Persistent native staging, grown only when the table grows; freed in cleanup().
    private ByteBuffer uploadBuffer;
    // The bytes the texture currently holds (valid only while uploadedValid).
    private byte[] uploadedData = new byte[0];
    private int uploadedLength;
    private boolean uploadedValid;

    public void init(int size) {
        if (size <= 0) {
            return;
        }
        if (textureId == 0) {
            textureId = glGenTextures();
        }
        this.size = size;
        uploadedValid = false;

        glBindTexture(GL_TEXTURE_1D, textureId);
        glTexImage1D(GL_TEXTURE_1D, 0, GL_RGBA8, size, 0, GL_RGBA,
                GL_UNSIGNED_BYTE, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_1D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_1D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_1D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glBindTexture(GL_TEXTURE_1D, 0);
    }

    public void upload(byte[] data, int size) {
        if (data == null || size <= 0) {
            return;
        }
        if (textureId == 0 || this.size != size) {
            init(size);
        }
        int length = data.length;
        if (uploadedValid && uploadedLength == length
                && java.util.Arrays.equals(uploadedData, 0, length, data, 0, length)) {
            return;
        }
        if (uploadBuffer == null || uploadBuffer.capacity() < length) {
            if (uploadBuffer != null) {
                MemoryUtil.memFree(uploadBuffer);
            }
            uploadBuffer = MemoryUtil.memAlloc(length);
        }
        uploadBuffer.clear();
        uploadBuffer.put(data);
        uploadBuffer.flip();
        glBindTexture(GL_TEXTURE_1D, textureId);
        glTexSubImage1D(GL_TEXTURE_1D, 0, 0, size, GL_RGBA, GL_UNSIGNED_BYTE, uploadBuffer);
        glBindTexture(GL_TEXTURE_1D, 0);
        if (uploadedData.length < length) {
            uploadedData = new byte[length];
        }
        System.arraycopy(data, 0, uploadedData, 0, length);
        uploadedLength = length;
        uploadedValid = true;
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
        uploadedValid = false;
        if (uploadBuffer != null) {
            MemoryUtil.memFree(uploadBuffer);
            uploadBuffer = null;
        }
    }
}
