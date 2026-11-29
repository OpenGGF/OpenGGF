package com.openggf.graphics;

import com.openggf.util.ShortIndexedView;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL13.GL_TEXTURE0;
import static org.lwjgl.opengl.GL13.glActiveTexture;
import static org.lwjgl.opengl.GL30.GL_R32F;

/**
 * GPU-side per-scanline vertical scroll buffer.
 *
 * Stores signed pixel offsets as normalized float values in a 1D texture
 * sampled by the parallax background shader.
 */
public final class VScrollBuffer {

    public static final int VISIBLE_LINES = 224;

    private int textureId = -1;
    private final int entryCount;
    private final float[] scrollData;
    private boolean initialized = false;
    private boolean uploaded;
    // Persistent native staging buffer, reused across frames. Lazily allocated on
    // first upload (after GL init, so headless code paths never touch native
    // memory); freed in cleanup().
    private FloatBuffer uploadBuffer;

    public VScrollBuffer() {
        this(VISIBLE_LINES);
    }

    public VScrollBuffer(int entryCount) {
        this.entryCount = Math.max(1, entryCount);
        this.scrollData = new float[this.entryCount];
    }

    public void init() {
        if (initialized) {
            return;
        }

        textureId = glGenTextures();
        glBindTexture(GL_TEXTURE_1D, textureId);
        glTexParameteri(GL_TEXTURE_1D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_1D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_1D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexImage1D(
                GL_TEXTURE_1D,
                0,
                GL_R32F,
                entryCount,
                0,
                GL_RED,
                GL_FLOAT,
                (FloatBuffer) null);
        glBindTexture(GL_TEXTURE_1D, 0);
        initialized = true;
    }

    public void upload(short[] vScroll) {
        if (!initialized || vScroll == null) {
            return;
        }

        boolean changed = !uploaded;
        uploaded = false;
        for (int i = 0; i < entryCount; i++) {
            changed |= stage(i, i < vScroll.length ? vScroll[i] : 0);
        }

        uploadStagedData(changed);
    }

    private boolean stage(int index, int raw) {
        float normalized = Math.max(-1.0f, raw / 32767.0f);
        boolean changed = normalized != scrollData[index];
        scrollData[index] = normalized;
        return changed;
    }

    private void uploadStagedData(boolean changed) {
        if (!changed) {
            glBindTexture(GL_TEXTURE_1D, 0);
            uploaded = true;
            return;
        }
        if (uploadBuffer == null) {
            uploadBuffer = MemoryUtil.memAllocFloat(entryCount);
        }
        uploadBuffer.clear();
        uploadBuffer.put(scrollData);
        uploadBuffer.flip();
        glBindTexture(GL_TEXTURE_1D, textureId);
        glTexSubImage1D(
                GL_TEXTURE_1D,
                0,
                0,
                entryCount,
                GL_RED,
                GL_FLOAT,
                uploadBuffer);
        glBindTexture(GL_TEXTURE_1D, 0);
        uploaded = true;
    }

    /** Uploads a read-only frame view without requiring an intermediate array copy. */
    public void upload(ShortIndexedView vScroll) {
        if (!initialized || vScroll == null) {
            return;
        }

        boolean changed = !uploaded;
        uploaded = false;
        int size = vScroll.size();
        for (int i = 0; i < entryCount; i++) {
            changed |= stage(i, i < size ? vScroll.get(i) : 0);
        }

        uploadStagedData(changed);
    }

    public void bind(int textureUnit) {
        if (!initialized) {
            return;
        }
        glActiveTexture(GL_TEXTURE0 + textureUnit);
        glBindTexture(GL_TEXTURE_1D, textureId);
    }

    public void unbind(int textureUnit) {
        glActiveTexture(GL_TEXTURE0 + textureUnit);
        glBindTexture(GL_TEXTURE_1D, 0);
    }

    public int getTextureId() {
        return textureId;
    }

    public int getEntryCount() {
        return entryCount;
    }

    public void cleanup() {
        if (textureId > 0) {
            glDeleteTextures(textureId);
            textureId = -1;
        }
        initialized = false;
        uploaded = false;
        if (uploadBuffer != null) {
            MemoryUtil.memFree(uploadBuffer);
            uploadBuffer = null;
        }
    }
}
