package com.openggf.tools.fbzvisual;

import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL30.*;

/** Desktop FBZ probe texture readback. */
final class TilemapTextureReadback {
    private TilemapTextureReadback() {}

    static byte[] read(int texture, boolean indexed) {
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
            byte[] bytes = new byte[size];
            buffer.get(bytes);
            return bytes;
        } finally {
            if (buffer != null) MemoryUtil.memFree(buffer);
            glPixelStorei(GL_PACK_ALIGNMENT, pack);
            glBindTexture(GL_TEXTURE_2D, previous);
        }
    }
}
