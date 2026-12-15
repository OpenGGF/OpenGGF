package com.openggf.graphics;

import com.openggf.util.ShortIndexedView;
import com.openggf.platform.memory.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

import static com.openggf.platform.gl.GL.*;

/**
 * GPU-side per-scanline vertical scroll buffer.
 *
 * Stores signed pixel offsets as normalized float values in a one-row texture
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
        glBindTexture(GL_TEXTURE_2D, textureId);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexImage2D(
                GL_TEXTURE_2D,
                0,
                GL_R32F,
                entryCount,
                1,
                0,
                GL_RED,
                GL_FLOAT,
                (FloatBuffer) null);
        glBindTexture(GL_TEXTURE_2D, 0);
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
        glBindTexture(GL_TEXTURE_2D, textureId);
        boolean bufferOffsets = driver().supportsPixelUnpackOffsets();
        if (bufferOffsets) {
            uploadBytes.clear();
            long offset = unpackStream.stage(uploadBytes);
            try {
                glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, entryCount, 1, GL_RED, GL_FLOAT, offset);
            } finally {
                PixelUnpackStream.unbind();
            }
        } else {
            uploadBuffer.flip();
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, entryCount, 1, GL_RED, GL_FLOAT, uploadBuffer);
        }
        glBindTexture(GL_TEXTURE_2D, 0);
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
        glBindTexture(GL_TEXTURE_2D, textureId);
    }

    public void unbind(int textureUnit) {
        glActiveTexture(GL_TEXTURE0 + textureUnit);
        glBindTexture(GL_TEXTURE_2D, 0);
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
