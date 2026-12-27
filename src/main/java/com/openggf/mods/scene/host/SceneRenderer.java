package com.openggf.mods.scene.host;

import static com.openggf.platform.gl.GL.GL_BLEND;
import static com.openggf.platform.gl.GL.GL_FLOAT;
import static com.openggf.platform.gl.GL.GL_NEAREST;
import static com.openggf.platform.gl.GL.GL_ONE_MINUS_SRC_ALPHA;
import static com.openggf.platform.gl.GL.GL_RGBA;
import static com.openggf.platform.gl.GL.GL_RGBA8;
import static com.openggf.platform.gl.GL.GL_SCISSOR_TEST;
import static com.openggf.platform.gl.GL.GL_SRC_ALPHA;
import static com.openggf.platform.gl.GL.GL_TEXTURE_2D;
import static com.openggf.platform.gl.GL.GL_TEXTURE_MAG_FILTER;
import static com.openggf.platform.gl.GL.GL_TEXTURE_MIN_FILTER;
import static com.openggf.platform.gl.GL.GL_TEXTURE_WRAP_S;
import static com.openggf.platform.gl.GL.GL_TEXTURE_WRAP_T;
import static com.openggf.platform.gl.GL.GL_TRIANGLES;
import static com.openggf.platform.gl.GL.GL_UNSIGNED_BYTE;
import static com.openggf.platform.gl.GL.glBindTexture;
import static com.openggf.platform.gl.GL.glBlendFunc;
import static com.openggf.platform.gl.GL.glDeleteTextures;
import static com.openggf.platform.gl.GL.glDisable;
import static com.openggf.platform.gl.GL.glDrawArrays;
import static com.openggf.platform.gl.GL.glEnable;
import static com.openggf.platform.gl.GL.glGenTextures;
import static com.openggf.platform.gl.GL.glScissor;
import static com.openggf.platform.gl.GL.glTexImage2D;
import static com.openggf.platform.gl.GL.glTexParameteri;
import static com.openggf.platform.gl.GL.glTexSubImage2D;
import static com.openggf.platform.gl.GL.GL_CLAMP_TO_EDGE;
import static com.openggf.platform.gl.GL.GL_TEXTURE0;
import static com.openggf.platform.gl.GL.glActiveTexture;
import static com.openggf.platform.gl.GL.GL_ARRAY_BUFFER;
import static com.openggf.platform.gl.GL.GL_DYNAMIC_DRAW;
import static com.openggf.platform.gl.GL.glBindBuffer;
import static com.openggf.platform.gl.GL.glBufferData;
import static com.openggf.platform.gl.GL.glDeleteBuffers;
import static com.openggf.platform.gl.GL.glGenBuffers;
import static com.openggf.platform.gl.GL.glEnableVertexAttribArray;
import static com.openggf.platform.gl.GL.glGetUniformLocation;
import static com.openggf.platform.gl.GL.glUniform1i;
import static com.openggf.platform.gl.GL.glUniform2i;
import static com.openggf.platform.gl.GL.glUniformMatrix4fv;
import static com.openggf.platform.gl.GL.glVertexAttribPointer;
import static com.openggf.platform.gl.GL.glBindVertexArray;
import static com.openggf.platform.gl.GL.glDeleteVertexArrays;
import static com.openggf.platform.gl.GL.glGenVertexArrays;

import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.ShaderProgram;
import com.openggf.mods.scene.SceneImage;
import com.openggf.platform.memory.MemoryUtil;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;

/**
 * Submits a scene's recorded {@link SceneDrawOp}s with one small shader, batching
 * consecutive quads that share a texture and clip. {@link SceneTextureCache} allocates
 * image regions on first draw and reclaims them after {@link SceneTextureCache#IDLE_FRAMES}
 * idle frames. {@link #releaseTextures()} deletes the rest when the scene closes.
 * Engine-internal.
 */
final class SceneRenderer implements SceneTextureCache.Gpu {
    private static final int FLOATS_PER_VERTEX = 12;
    private static final int FLOATS_PER_QUAD = FLOATS_PER_VERTEX * 6;
    private static final int MAX_QUADS = 2048;
    // Large stills upload once. Keep at most one atlas page of reusable storage for them.
    private static final int MAX_STATIC_SCRATCH =
            SceneTextureCache.ATLAS_SIZE * SceneTextureCache.ATLAS_SIZE * Integer.BYTES;
    private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    private ShaderProgram shader;
    private int projectionLocation;
    private int textureLocation;
    private int fadeLocation;
    private int vao;
    private int vbo;
    private int boundTexture;
    private FloatBuffer vertices;
    private ByteBuffer pixels;
    private final SceneTextureCache textures = new SceneTextureCache(this);

    void init() throws IOException {
        shader = new ShaderProgram("shaders/shader_scene.vert", "shaders/shader_scene.frag");
        projectionLocation = glGetUniformLocation(shader.getProgramId(), "ProjectionMatrix");
        textureLocation = glGetUniformLocation(shader.getProgramId(), "Texture");
        fadeLocation = glGetUniformLocation(shader.getProgramId(), "HudPaletteFade");
        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, (long) MAX_QUADS * FLOATS_PER_QUAD * Float.BYTES, GL_DYNAMIC_DRAW);
        int stride = FLOATS_PER_VERTEX * Float.BYTES;
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 2, GL_FLOAT, false, stride, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 2, GL_FLOAT, false, stride, 2L * Float.BYTES);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 4, GL_FLOAT, false, stride, 4L * Float.BYTES);
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(3, 4, GL_FLOAT, false, stride, 8L * Float.BYTES);
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        vertices = MemoryUtil.memAllocFloat(MAX_QUADS * FLOATS_PER_QUAD);
    }

    boolean initialized() {
        return shader != null;
    }

    /**
     * Draws {@code ops}. {@code logicalWidth/Height} is the canvas size; {@code viewport}
     * is the framebuffer rectangle {x, y, w, h} the logical screen is scaled into.
     */
    void render(List<SceneDrawOp> ops, float[] projection, int logicalWidth, int logicalHeight, int[] viewport) {
        render(ops, projection, logicalWidth, logicalHeight, viewport, null);
    }

    void render(List<SceneDrawOp> ops, float[] projection, int logicalWidth, int logicalHeight, int[] viewport,
                PaletteFadePresentation fade) {
        try {
            if (!ops.isEmpty()) {
                submit(ops, projection, logicalWidth, logicalHeight, viewport, fade, false);
            }
        } finally {
            textures.endFrame();
        }
    }

    /**
     * Resubmit only the last displayed overlay. The cache remains on that frame throughout
     * the return fade, even if a creator reused a streaming image in onRunEnded.
     */
    void replay(List<SceneDrawOp> ops, float[] projection, int logicalWidth, int logicalHeight,
                int[] viewport, PaletteFadePresentation fade) {
        if (!ops.isEmpty()) submit(ops, projection, logicalWidth, logicalHeight, viewport, fade, true);
    }

    private void submit(List<SceneDrawOp> ops, float[] projection, int logicalWidth, int logicalHeight,
            int[] viewport, PaletteFadePresentation fade, boolean replay) {
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        shader.use();
        glUniformMatrix4fv(projectionLocation, false, projection);
        glUniform1i(textureLocation, 0);
        // Screen fades run later. Only a displayed native fade that includes the HUD
        // line belongs here. Reset the uniform on ordinary scenes using this renderer.
        int mode = fade == null || !fade.affects(0) ? 0 : switch (fade.mode()) {
            case NONE -> 0;
            case FROM_BLACK -> 1;
            case TO_BLACK -> 2;
            case FROM_WHITE -> 3;
            case TO_WHITE -> 4;
        };
        glUniform2i(fadeLocation, mode, mode == 0 ? 0 : Math.min(fade.steps(), PaletteFadePresentation.COLOR_STEPS));
        glActiveTexture(GL_TEXTURE0);
        boundTexture = -1; // Other passes may have changed unit zero since our last submission.
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);

        // Upload and resolve any atlas promotions before drawing. Uploads rebind texture unit zero.
        if (!replay) {
            boolean pixelAligned = pixelAlignedCanvas(projection, logicalWidth, logicalHeight, viewport);
            textures.prepare(ops, pixelAligned);
        }
        SceneDrawOp batchClip = null;
        int quads = 0;
        vertices.clear();
        for (SceneDrawOp op : ops) {
            SceneTextureCache.Region region = textures.region(op.image());
            boolean clipChanged = batchClip == null || !op.sameClip(batchClip);
            if (quads > 0 && (region.texture() != boundTexture || clipChanged || quads == MAX_QUADS)) {
                flush(quads);
                quads = 0;
                vertices.clear();
            }
            bindTexture(region.texture());
            if (clipChanged) {
                applyClip(op, batchClip != null && batchClip.clipped(), logicalWidth, logicalHeight, viewport);
                batchClip = op;
            }
            putQuad(op, region, logicalHeight);
            quads++;
        }
        if (quads > 0) {
            flush(quads);
        }
        if (batchClip != null && batchClip.clipped()) glDisable(GL_SCISSOR_TEST);
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        bindTexture(0);
        shader.stop();
    }

    /** The usual orthographic canvas with an integer number of framebuffer pixels per logical pixel. */
    private static boolean pixelAlignedCanvas(float[] p, int width, int height, int[] viewport) {
        return width > 0 && height > 0 && viewport[2] % width == 0 && viewport[3] % height == 0
                && p[0] == 2f / width && p[5] == 2f / height && p[12] == -1 && p[13] == -1
                && p[1] == 0 && p[4] == 0 && p[3] == 0 && p[7] == 0 && p[15] == 1;
    }

    private void flush(int quads) {
        vertices.flip();
        // Replace the storage instead of overwriting offset zero of the previous draw.
        // That draw may still be reading the buffer: glBufferSubData serialises each
        // texture/clip batch with the GPU (particularly costly on macOS). All vertices
        // are replaced here, so the driver can retire the old storage asynchronously.
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_DYNAMIC_DRAW);
        glDrawArrays(GL_TRIANGLES, 0, quads * 6);
    }

    private static void applyClip(SceneDrawOp op, boolean enabled, int logicalWidth, int logicalHeight,
            int[] viewport) {
        if (!op.clipped()) {
            glDisable(GL_SCISSOR_TEST);
            return;
        }
        float sx = viewport[2] / (float) logicalWidth;
        float sy = viewport[3] / (float) logicalHeight;
        int x = viewport[0] + Math.round(op.clipX() * sx);
        int y = viewport[1] + Math.round((logicalHeight - op.clipY() - op.clipHeight()) * sy);
        if (!enabled) glEnable(GL_SCISSOR_TEST);
        glScissor(x, y, Math.max(0, Math.round(op.clipWidth() * sx)), Math.max(0, Math.round(op.clipHeight() * sy)));
    }

    private void putQuad(SceneDrawOp op, SceneTextureCache.Region region, int logicalHeight) {
        float u0;
        float v0;
        float u1;
        float v1;
        if (op.image() == null) {
            u0 = v0 = u1 = v1 = 0.5f / region.textureWidth();
        } else {
            // Dedicated textures retain the original UV arithmetic, including nearest-sampling ties.
            float w = region.textureWidth(), h = region.textureHeight();
            u0 = (region.x() + op.u0()) / w;
            u1 = (region.x() + op.u1()) / w;
            v0 = (region.y() + op.v0()) / h;
            v1 = (region.y() + op.v1()) / h;
        }
        // Logical y grows downwards; the projection's y grows upwards.
        float left = op.x0();
        float right = op.x1();
        float top = logicalHeight - op.y0();
        float bottom = logicalHeight - op.y1();
        int t = op.tint();
        float r = ((t >> 16) & 0xFF) / 255f;
        float g = ((t >> 8) & 0xFF) / 255f;
        float b = (t & 0xFF) / 255f;
        float a = ((t >>> 24) & 0xFF) / 255f;
        int f = op.flash();
        float fr = ((f >> 16) & 0xFF) / 255f;
        float fg = ((f >> 8) & 0xFF) / 255f;
        float fb = (f & 0xFF) / 255f;
        float fa = ((f >>> 24) & 0xFF) / 255f;
        vertex(left, bottom, u0, v1, r, g, b, a, fr, fg, fb, fa);
        vertex(left, top, u0, v0, r, g, b, a, fr, fg, fb, fa);
        vertex(right, top, u1, v0, r, g, b, a, fr, fg, fb, fa);
        vertex(left, bottom, u0, v1, r, g, b, a, fr, fg, fb, fa);
        vertex(right, top, u1, v0, r, g, b, a, fr, fg, fb, fa);
        vertex(right, bottom, u1, v1, r, g, b, a, fr, fg, fb, fa);
    }

    private void vertex(float x, float y, float u, float v, float r, float g, float b, float a,
            float fr, float fg, float fb, float fa) {
        vertices.put(x).put(y).put(u).put(v).put(r).put(g).put(b).put(a).put(fr).put(fg).put(fb).put(fa);
    }

    private ByteBuffer scratch(int bytes) {
        if (pixels == null || pixels.capacity() < bytes) {
            if (pixels != null) MemoryUtil.memFree(pixels);
            int capacity = Integer.highestOneBit(bytes - 1) << 1;
            pixels = MemoryUtil.memAlloc(capacity);
        }
        return pixels.clear();
    }

    private static int rgbaWord(int argb) {
        int rgba = Integer.rotateLeft(argb, 8);
        return LITTLE_ENDIAN ? Integer.reverseBytes(rgba) : rgba;
    }

    /** Read the image directly, without materialising the defensive pixels() copy. */
    private static ByteBuffer pack(SceneImage image, boolean padded, ByteBuffer rgba) {
        int w = image.width(), h = image.height(), border = padded ? 1 : 0;
        for (int y = -border; y < h + border; y++) {
            int row = Math.max(0, Math.min(y, h - 1));
            if (padded) rgba.putInt(rgbaWord(image.pixel(0, row)));
            for (int x = 0; x < w; x++) {
                rgba.putInt(rgbaWord(image.pixel(x, row)));
            }
            if (padded) rgba.putInt(rgbaWord(image.pixel(w - 1, row)));
        }
        return rgba.flip();
    }

    private void bindTexture(int texture) {
        if (boundTexture != texture) {
            glBindTexture(GL_TEXTURE_2D, texture);
            boundTexture = texture;
        }
    }

    private int createTexture(int width, int height, ByteBuffer data) {
        int id = glGenTextures();
        bindTexture(id);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
        return id;
    }

    @Override public int createAtlas(int side) {
        int id = createTexture(side, side, null);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE,
                scratch(Integer.BYTES).putInt(0xFFFFFFFF).flip());
        return id;
    }

    @Override public void uploadAtlas(int texture, int x, int y, SceneImage image) {
        bindTexture(texture);
        int width = image.width() + 2, height = image.height() + 2;
        glTexSubImage2D(GL_TEXTURE_2D, 0, x, y, width, height, GL_RGBA, GL_UNSIGNED_BYTE,
                pack(image, true, scratch(width * height * Integer.BYTES)));
    }

    @Override public int upload(SceneImage image) {
        int bytes = image.width() * image.height() * Integer.BYTES;
        boolean temporary = !image.isStreaming() && bytes > MAX_STATIC_SCRATCH;
        ByteBuffer data = temporary ? MemoryUtil.memAlloc(bytes) : scratch(bytes);
        try {
            return createTexture(image.width(), image.height(), pack(image, false, data));
        } finally {
            if (temporary) MemoryUtil.memFree(data);
        }
    }

    @Override public void reupload(int texture, SceneImage image) {
        bindTexture(texture);
        int bytes = image.width() * image.height() * Integer.BYTES;
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, image.width(), image.height(),
                GL_RGBA, GL_UNSIGNED_BYTE, pack(image, false, scratch(bytes)));
    }

    @Override public void delete(int texture) {
        glDeleteTextures(texture);
    }

    /** Release image storage, including the largest upload, while keeping the shader and vertex buffers. */
    void releaseTextures() {
        textures.releaseAll();
        if (pixels != null) {
            MemoryUtil.memFree(pixels);
            pixels = null;
        }
    }

    void cleanup() {
        releaseTextures();
        if (shader != null) {
            glDeleteBuffers(vbo);
            glDeleteVertexArrays(vao);
            shader.cleanup();
            shader = null;
        }
        if (vertices != null) {
            MemoryUtil.memFree(vertices);
            vertices = null;
        }
    }
}
