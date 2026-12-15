package com.openggf.tools.fbzvisual;

import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL30.*;

/** Desktop FBZ probe texture readback. */
public final class TilemapTextureReadback {
    private TilemapTextureReadback() {}

    public static byte[] read(int texture, boolean indexed) {
        return read(texture, indexed, 0, 0);
    }

    public static byte[] read(int texture, boolean indexed, int logicalWidth, int logicalHeight) {
        int previous = glGetInteger(GL_TEXTURE_BINDING_2D);
        int format = indexed ? GL_RED : GL_RGBA;
        int channels = indexed ? 1 : 4;
        int pack = glGetInteger(GL_PACK_ALIGNMENT);
        ByteBuffer buffer = null;
        try {
            glBindTexture(GL_TEXTURE_2D, texture);
            int width = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH);
            int height = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT);
            int size = Math.multiplyExact(Math.multiplyExact(width, height), channels);
            if (size <= 0 || size > 64 * 1024 * 1024) throw new IllegalStateException("Invalid diagnostic texture size " + size);
            buffer = MemoryUtil.memAlloc(size);
            glPixelStorei(GL_PACK_ALIGNMENT, 1);
            glGetTexImage(GL_TEXTURE_2D, 0, format, GL_UNSIGNED_BYTE, buffer);
            // Diagnostic consumers address the logical layout, just like
            // the shader. Omit any storage-only guard row and column.
            if (logicalWidth == 0) logicalWidth = width;
            if (logicalHeight == 0) logicalHeight = height;
            if (logicalWidth > width || logicalHeight > height) {
                throw new IllegalStateException("Descriptor plane is smaller than its layout");
            }
            int stride = logicalWidth * channels;
            byte[] bytes = new byte[stride * logicalHeight];
            for (int y = 0; y < logicalHeight; y++) {
                buffer.get(y * width * channels, bytes, y * stride, stride);
            }
            return bytes;
        } finally {
            if (buffer != null) MemoryUtil.memFree(buffer);
            glPixelStorei(GL_PACK_ALIGNMENT, pack);
            glBindTexture(GL_TEXTURE_2D, previous);
        }
    }
}
