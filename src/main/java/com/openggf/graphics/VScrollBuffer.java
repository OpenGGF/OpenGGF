package com.openggf.graphics;

import com.openggf.util.ShortIndexedView;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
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
    // Persistent native staging buffer, reused across frames. Lazily allocated on
    // first upload (after GL init, so headless code paths never touch native
    // memory); freed in cleanup().
    private ByteBuffer uploadBytes;
    private FloatBuffer uploadBuffer;
    // What the texture currently holds. Only this class writes the texture, so
    // re-staged identical offsets (a still camera, flat deformation) need no upload.
    private final float[] uploadedData;
    private boolean uploadedValid;
    // Changed entries reach the texture through a pixel-unpack buffer so the frame
    // thread does not wait for the driver to consume client memory.
    private final PixelUnpackStream unpackStream = new PixelUnpackStream(64 * 1024);

    public VScrollBuffer() {
        this(VISIBLE_LINES);
    }

    public VScrollBuffer(int entryCount) {
        this.entryCount = Math.max(1, entryCount);
        this.scrollData = new float[this.entryCount];
        this.uploadedData = new float[this.entryCount];
    }

    public void init() {
        if (initialized) {
            return;
        }

        uploadedValid = false;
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

        for (int i = 0; i < entryCount; i++) {
            int raw = i < vScroll.length ? vScroll[i] : 0;
            float normalized = raw / 32767.0f;
            if (normalized > 1.0f) {
                normalized = 1.0f;
            } else if (normalized < -1.0f) {
                normalized = -1.0f;
            }
            scrollData[i] = normalized;
        }

        uploadStagedData();
    }

    private void uploadStagedData() {
        if (uploadedValid && java.util.Arrays.equals(uploadedData, scrollData)) {
            return;
        }
        if (uploadBytes == null) {
            uploadBytes = MemoryUtil.memAlloc(entryCount * Float.BYTES);
            uploadBuffer = uploadBytes.asFloatBuffer();
        }
        uploadBuffer.clear();
        uploadBuffer.put(scrollData);
        uploadBytes.clear();
        glBindTexture(GL_TEXTURE_1D, textureId);
        long offset = unpackStream.stage(uploadBytes);
        try {
            glTexSubImage1D(GL_TEXTURE_1D, 0, 0, entryCount, GL_RED, GL_FLOAT, offset);
        } finally {
            PixelUnpackStream.unbind();
        }
        glBindTexture(GL_TEXTURE_1D, 0);
        System.arraycopy(scrollData, 0, uploadedData, 0, entryCount);
        uploadedValid = true;
    }

    /** Uploads a read-only frame view without requiring an intermediate array copy. */
    public void upload(ShortIndexedView vScroll) {
        if (!initialized || vScroll == null) {
            return;
        }

        for (int i = 0; i < entryCount; i++) {
            int raw = i < vScroll.size() ? vScroll.get(i) : 0;
            float normalized = raw / 32767.0f;
            if (normalized > 1.0f) {
                normalized = 1.0f;
            } else if (normalized < -1.0f) {
                normalized = -1.0f;
            }
            scrollData[i] = normalized;
        }

        uploadStagedData();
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
        uploadedValid = false;
        unpackStream.delete();
        if (uploadBytes != null) {
            MemoryUtil.memFree(uploadBytes);
            uploadBytes = null;
            uploadBuffer = null;
        }
    }
}
