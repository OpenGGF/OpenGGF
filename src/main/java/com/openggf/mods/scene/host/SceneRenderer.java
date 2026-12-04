package com.openggf.mods.scene.host;

import static com.openggf.platform.gl.GL.GL_BLEND;
import static com.openggf.platform.gl.GL.GL_FLOAT;
import static com.openggf.platform.gl.GL.GL_NEAREST;
import static com.openggf.platform.gl.GL.GL_ONE_MINUS_SRC_ALPHA;
import static com.openggf.platform.gl.GL.GL_RGBA;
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
import static com.openggf.platform.gl.GL.glUniformMatrix4fv;
import static com.openggf.platform.gl.GL.glVertexAttribPointer;
import static com.openggf.platform.gl.GL.glBindVertexArray;
import static com.openggf.platform.gl.GL.glDeleteVertexArrays;
import static com.openggf.platform.gl.GL.glGenVertexArrays;

import com.openggf.graphics.ShaderProgram;
import com.openggf.mods.scene.SceneImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.List;
import com.openggf.platform.memory.MemoryUtil;

/**
 * Submits a scene's recorded {@link SceneDrawOp}s with one small shader, batching
 * consecutive quads that share a texture and clip. Images become GL textures on first use
 * ({@link SceneTextureCache}); a texture not drawn for {@link SceneTextureCache#IDLE_FRAMES}
 * frames is deleted, and {@link #releaseTextures()} deletes the rest when the scene closes.
 * Engine-internal.
 */
final class SceneRenderer {
    private static final int FLOATS_PER_VERTEX = 12;
    private static final int FLOATS_PER_QUAD = FLOATS_PER_VERTEX * 6;
    private static final int MAX_QUADS = 2048;

    private ShaderProgram shader;
    private int projectionLocation;
    private int textureLocation;
    private int vao;
    private int vbo;
    private FloatBuffer vertices;
    private int whiteTexture;
    private final SceneTextureCache textures = new SceneTextureCache(new SceneTextureCache.Gpu() {
        @Override
        public int upload(SceneImage image) {
            return SceneRenderer.upload(image.width(), image.height(), image.pixels());
        }

        @Override
        public void reupload(int texture, SceneImage image) {
            SceneRenderer.reupload(texture, image.width(), image.height(), image.pixels());
        }

        @Override
        public void delete(int texture) {
            glDeleteTextures(texture);
        }
    });

    void init() throws IOException {
        shader = new ShaderProgram("shaders/shader_scene.vert", "shaders/shader_scene.frag");
        projectionLocation = glGetUniformLocation(shader.getProgramId(), "ProjectionMatrix");
        textureLocation = glGetUniformLocation(shader.getProgramId(), "Texture");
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
        whiteTexture = upload(1, 1, new int[] {0xFFFFFFFF});
    }

    boolean initialized() {
        return shader != null;
    }

    /**
     * Draws {@code ops}. {@code logicalWidth/Height} is the canvas size; {@code viewport}
     * is the framebuffer rectangle {x, y, w, h} the logical screen is scaled into.
     */
    void render(List<SceneDrawOp> ops, float[] projection, int logicalWidth, int logicalHeight, int[] viewport) {
        try {
            if (!ops.isEmpty()) {
                submit(ops, projection, logicalWidth, logicalHeight, viewport);
            }
        } finally {
            textures.endFrame();
        }
    }

    private void submit(List<SceneDrawOp> ops, float[] projection, int logicalWidth, int logicalHeight,
            int[] viewport) {
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        shader.use();
        glUniformMatrix4fv(projectionLocation, false, projection);
        glUniform1i(textureLocation, 0);
        glActiveTexture(GL_TEXTURE0);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);

        // Upload images seen for the first time before drawing: an upload rebinds GL_TEXTURE_2D,
        // which would otherwise change the texture of the batch still waiting to be flushed.
        for (SceneDrawOp op : ops) {
            if (op.image() != null) {
                textures.texture(op.image());
            }
        }
        int batchTexture = -1;
        int[] batchClip = null;
        int quads = 0;
        vertices.clear();
        for (SceneDrawOp op : ops) {
            int texture = op.image() == null ? whiteTexture : textures.texture(op.image());
            if (quads > 0 && (texture != batchTexture || op.clip() != batchClip || quads == MAX_QUADS)) {
                flush(quads);
                quads = 0;
                vertices.clear();
            }
            if (quads == 0) {
                batchTexture = texture;
                batchClip = op.clip();
                glBindTexture(GL_TEXTURE_2D, texture);
                applyClip(batchClip, logicalWidth, logicalHeight, viewport);
            }
            putQuad(op, logicalHeight);
            quads++;
        }
        if (quads > 0) {
            flush(quads);
        }
        glDisable(GL_SCISSOR_TEST);
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindTexture(GL_TEXTURE_2D, 0);
        shader.stop();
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

    private static void applyClip(int[] clip, int logicalWidth, int logicalHeight, int[] viewport) {
        if (clip == null) {
            glDisable(GL_SCISSOR_TEST);
            return;
        }
        float sx = viewport[2] / (float) logicalWidth;
        float sy = viewport[3] / (float) logicalHeight;
        int x = viewport[0] + Math.round(clip[0] * sx);
        int y = viewport[1] + Math.round((logicalHeight - clip[1] - clip[3]) * sy);
        glEnable(GL_SCISSOR_TEST);
        glScissor(x, y, Math.max(0, Math.round(clip[2] * sx)), Math.max(0, Math.round(clip[3] * sy)));
    }

    private void putQuad(SceneDrawOp op, int logicalHeight) {
        float u0;
        float v0;
        float u1;
        float v1;
        if (op.image() == null) {
            u0 = 0;
            v0 = 0;
            u1 = 1;
            v1 = 1;
        } else {
            float w = op.image().width();
            float h = op.image().height();
            u0 = op.u0() / w;
            u1 = op.u1() / w;
            v0 = op.v0() / h;
            v1 = op.v1() / h;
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

    private static int upload(int width, int height, int[] argb) {
        ByteBuffer rgba = MemoryUtil.memAlloc(width * height * 4);
        try {
            for (int p : argb) {
                rgba.put((byte) (p >> 16)).put((byte) (p >> 8)).put((byte) p).put((byte) (p >>> 24));
            }
            rgba.flip();
            int id = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, id);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
            glBindTexture(GL_TEXTURE_2D, 0);
            return id;
        } finally {
            MemoryUtil.memFree(rgba);
        }
    }

    private static void reupload(int texture, int width, int height, int[] argb) {
        ByteBuffer rgba = MemoryUtil.memAlloc(width * height * 4);
        try {
            for (int p : argb) {
                rgba.put((byte) (p >> 16)).put((byte) (p >> 8)).put((byte) p).put((byte) (p >>> 24));
            }
            rgba.flip();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
            glBindTexture(GL_TEXTURE_2D, 0);
        } finally {
            MemoryUtil.memFree(rgba);
        }
    }

    /** Deletes the scene's textures (the shader and buffers are kept for the next visit). */
    void releaseTextures() {
        textures.releaseAll();
    }

    void cleanup() {
        releaseTextures();
        if (shader != null) {
            glDeleteTextures(whiteTexture);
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
