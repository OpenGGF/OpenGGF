package com.openggf.graphics;

import com.openggf.util.IntIndexedView;
import com.openggf.platform.memory.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

import static com.openggf.platform.gl.GL.*;

/**
 * GPU-side horizontal scroll buffer for per-scanline parallax scrolling.
 * Emulates Mega Drive VDP HScroll RAM by storing per-line scroll values
 * in a one-row texture that the parallax shader samples.
 *
 * The texture stores one entry per logical row (normally 224, or 448 for
 * progressive double-height presentation), with each
 * entry containing the background X scroll offset normalized to -1..1.
 *
 * IMPORTANT: Uses R32F format (32-bit float) instead of R16F because:
 * - 16-bit half-float only has 11 significant bits of mantissa
 * - At high scroll values (e.g., cameraX=25000), precision loss causes
 * visible "jitter" as fractional positions are rounded
 * - 32-bit float provides 23 bits of mantissa, sufficient for sub-pixel
 * precision across the entire level range
 */
public final class HScrollBuffer {

    public static final int VISIBLE_LINES = 224;

    private int textureId = -1;
    private float[] scrollData = new float[VISIBLE_LINES];
    private int allocatedLines = VISIBLE_LINES;
    public int lineCount() { return scrollData.length; }
    private void selectLines(int requested) {
        int lines = requested == 448 ? 448 : VISIBLE_LINES;
        if (scrollData.length != lines) scrollData = new float[lines];
    }
    private final boolean foregroundWord;
    private boolean initialized = false;
    // Persistent native staging buffer, reused across frames (BG HScroll uploads
    // every frame). Lazily allocated on first upload (after GL init, so headless
    // code paths never touch native memory); freed in cleanup().
    private ByteBuffer uploadBytes;
    private FloatBuffer uploadBuffer;
    // Changed lines reach the texture through a pixel-unpack buffer: a client-memory
    // texture upload makes the driver consume the pointer before returning, which
    // serialises the frame thread with the driver queue (see PixelUnpackStream).
    private final PixelUnpackStream unpackStream = new PixelUnpackStream(UNPACK_STREAM_CAPACITY);
    private static final int UNPACK_STREAM_CAPACITY = 256 * 1024;
    // What the texture currently holds. A stationary camera re-stages identical lines every
    // frame; only this class writes the texture, so equal staged data needs no upload.
    private float[] uploadedData = new float[0];
    private boolean uploadedValid;

    public HScrollBuffer() {
        this(false);
    }

    public HScrollBuffer(boolean foregroundWord) {
        this.foregroundWord = foregroundWord;
    }

    /**
     * Initialize the OpenGL texture for scroll data.
     * Must be called on the GL thread after context is created.
     */
    public void init() {
        if (initialized) {
            return;
        }

        allocatedLines = VISIBLE_LINES;
        uploadedValid = false;
        textureId = glGenTextures();

        glBindTexture(GL_TEXTURE_2D, textureId);

        // Use nearest filtering - we want exact per-line values
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);

        // Clamp to edge - shouldn't sample outside valid range
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);

        // Allocate texture with R32F format for full precision
        // R16F (half-float) only has 11 significant bits, causing jitter at high X
        glTexImage2D(
                GL_TEXTURE_2D,
                0,
                GL_R32F,
                VISIBLE_LINES,
                1,
                0,
                GL_RED,
                GL_FLOAT,
                (FloatBuffer) null);

        glBindTexture(GL_TEXTURE_2D, 0);
        initialized = true;
    }

    /**
     * Upload new scroll data to the GPU texture.
     *
     * @param hScroll Packed scroll array from ParallaxManager.
     *                Lower 16 bits contain BG scroll value.
     */
    public void upload(int[] hScroll) {
        if (!initialized || hScroll == null) {
            return;
        }

        stageForUpload(hScroll);

        uploadStagedData();
    }

    void stageForUpload(int[] hScroll) {
        selectLines(hScroll.length);
        for (int i = 0; i < scrollData.length; i++) {
            scrollData[i] = normalize(i < hScroll.length ? hScroll[i] : 0);
        }
    }

    float stagedScrollAt(int line) {
        return scrollData[line];
    }

    private float normalize(int packed) {
        int raw = foregroundWord
                ? (short) ((packed >>> 16) & 0xFFFF)
                : (short) (packed & 0xFFFF);
        return Math.max(-1.0f, Math.min(1.0f, raw / 32767.0f));
    }

    private void uploadStagedData() {
        if (uploadedValid && allocatedLines == scrollData.length
                && java.util.Arrays.equals(uploadedData, scrollData)) {
            // Draw passes own the sampling bindings they install. A skipped upload
            // leaves the active unit and its current binding untouched.
            return;
        }
        if (uploadBuffer == null || uploadBuffer.capacity() < scrollData.length) {
            if (uploadBytes != null) MemoryUtil.memFree(uploadBytes);
            uploadBytes = MemoryUtil.memAlloc(scrollData.length * Float.BYTES);
            uploadBuffer = uploadBytes.asFloatBuffer();
        }
        // A moving water band commonly changes only the bottom few lines.
        // Keep a single contiguous transfer even when some middle lines match.
        int first = 0, end = scrollData.length;
        boolean tracked = driver() instanceof com.openggf.platform.gl.GlesState;
        if (tracked && uploadedValid && allocatedLines == end) {
            while (first < end && uploadedData[first] == scrollData[first]) first++;
            while (end > first && uploadedData[end - 1] == scrollData[end - 1]) end--;
        }
        uploadBuffer.clear();
        uploadBuffer.put(scrollData, first, end - first);
        uploadBytes.clear().limit(scrollData.length * Float.BYTES);

        int previous = 0;
        if (tracked) {
            previous = glGetInteger(GL_ACTIVE_TEXTURE);
            glActiveTexture(GL_TEXTURE0 + (foregroundWord ? 5 : 10));
        }
        glBindTexture(GL_TEXTURE_2D, textureId);
        if (allocatedLines != scrollData.length) {
            glTexImage2D(GL_TEXTURE_2D, 0, GL_R32F, scrollData.length, 1, 0, GL_RED, GL_FLOAT, (FloatBuffer) null);
            allocatedLines = scrollData.length;
        }
        boolean bufferOffsets = !tracked && driver().supportsPixelUnpackOffsets();
        if (bufferOffsets) {
            long offset = unpackStream.stage(uploadBytes);
            try {
                glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, scrollData.length, 1, GL_RED, GL_FLOAT, offset);
            } finally {
                PixelUnpackStream.unbind();
            }
        } else {
            uploadBuffer.flip();
            glTexSubImage2D(GL_TEXTURE_2D, 0, first, 0, end - first, 1, GL_RED, GL_FLOAT, uploadBuffer);
        }
        if (tracked) glActiveTexture(previous);
        else glBindTexture(GL_TEXTURE_2D, 0);
        if (uploadedData.length != scrollData.length) uploadedData = new float[scrollData.length];
        System.arraycopy(scrollData, 0, uploadedData, 0, scrollData.length);
        uploadedValid = true;
    }

    /** Uploads a logical-size read-only view, zero-filling missing scanlines. */
    public void upload(IntIndexedView hScroll) {
        if (!initialized || hScroll == null) {
            return;
        }
        selectLines(hScroll.size());
        for (int i = 0; i < scrollData.length; i++) {
            int packed = i < hScroll.size() ? hScroll.get(i) : 0;
            scrollData[i] = normalize(packed);
        }
        uploadStagedData();
    }

    /**
     * Bind the scroll texture to a texture unit for shader sampling.
     *
     * @param textureUnit Texture unit index (0-15)
     */
    public void bind(int textureUnit) {
        if (!initialized) {
            return;
        }
        glActiveTexture(GL_TEXTURE0 + textureUnit);
        glBindTexture(GL_TEXTURE_2D, textureId);
    }

    /**
     * Unbind the scroll texture.
     */
    public void unbind(int textureUnit) {
        glActiveTexture(GL_TEXTURE0 + textureUnit);
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    /**
     * Get the OpenGL texture ID.
     */
    public int getTextureId() {
        return textureId;
    }

    /**
     * Check if the buffer has been initialized.
     */
    public boolean isInitialized() {
        return initialized;
    }

    /**
     * Clean up OpenGL resources.
     */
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
